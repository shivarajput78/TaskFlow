package com.example.core.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal class LocalAuthWorkspaceHandler(
    private val db: SQLiteDatabase,
    private val h: LocalDomainHelper,
) {
    fun handleAuth(method: String, segments: List<String>, body: JSONObject, userId: String?, token: String?): LocalResponse? {
        if (segments.size < 3 || segments[2] != "auth") return null
        val action = segments.getOrNull(3) ?: return h.envelopeErr(404, "NOT_FOUND", "Unknown auth route")

        return when {
            method == "POST" && action == "register" -> {
                val email = body.optString("email").trim().lowercase(Locale.US)
                val password = body.optString("password")
                val fullName = body.optString("fullName").trim()
                val jobTitle = body.optString("jobTitle").trim().ifBlank { null }
                val deviceName = body.optString("deviceName", "TaskFlow Android")
                if (email.isBlank() || password.length < 8 || fullName.length < 2) {
                    return h.envelopeErr(400, "VALIDATION_ERROR", "Valid name, email, and 8+ character password required")
                }
                val exists = h.scalarInt("SELECT COUNT(*) FROM users WHERE email = ?", arrayOf(email)) > 0
                if (exists) {
                    return h.envelopeErr(409, "EMAIL_IN_USE", "An account with this email already exists")
                }
                val uid = LocalCrypto.uuid()
                val now = LocalCrypto.isoNow()
                val verificationToken = LocalCrypto.randomToken("verify")
                db.insert(
                    "users",
                    null,
                    ContentValues().apply {
                        put("id", uid)
                        put("email", email)
                        put("full_name", fullName)
                        put("job_title", jobTitle)
                        put("timezone", "UTC")
                        put("password_hash", LocalCrypto.hashPassword(password))
                        put("email_verified", 0)
                        put("verification_token", verificationToken)
                        put("created_at", now)
                    },
                )
                db.insert("notification_prefs", null, ContentValues().apply { put("user_id", uid) })
                h.createNotification(
                    userId = uid,
                    workspaceId = null,
                    type = "SYSTEM",
                    title = "Welcome to TaskFlow",
                    body = "Your local TaskFlow account is ready. Create a workspace to get started.",
                    entityType = null,
                    entityId = null,
                )
                issueSession(uid, deviceName, verificationToken)
            }

            method == "POST" && action == "login" -> {
                val email = body.optString("email").trim().lowercase(Locale.US)
                val password = body.optString("password")
                val deviceName = body.optString("deviceName", "TaskFlow Android")
                db.rawQuery("SELECT id, password_hash FROM users WHERE email = ?", arrayOf(email)).use { c ->
                    if (!c.moveToFirst()) return h.envelopeErr(401, "INVALID_CREDENTIALS", "Invalid email or password")
                    val uid = c.getString(0)
                    val hash = c.getString(1)
                    if (!LocalCrypto.verifyPassword(password, hash)) {
                        return h.envelopeErr(401, "INVALID_CREDENTIALS", "Invalid email or password")
                    }
                    issueSession(uid, deviceName, null)
                }
            }

            method == "POST" && action == "refresh" -> {
                val rt = body.optString("refreshToken")
                db.rawQuery(
                    "SELECT id, user_id, device_name, revoked FROM sessions WHERE refresh_token = ?",
                    arrayOf(rt),
                ).use { c ->
                    if (!c.moveToFirst()) return h.envelopeErr(401, "INVALID_TOKEN", "Session expired or invalid")
                    val sid = c.getString(0)
                    val uid = c.getString(1)
                    val device = c.getString(2)
                    val revoked = c.getInt(3) == 1
                    if (revoked) {
                        db.execSQL("UPDATE sessions SET revoked = 1 WHERE user_id = ?", arrayOf(uid))
                        return h.envelopeErr(401, "TOKEN_REUSE", "Refresh token reuse detected; sessions revoked")
                    }
                    db.execSQL("UPDATE sessions SET revoked = 1 WHERE id = ?", arrayOf(sid))
                    issueSession(uid, device, null)
                }
            }

            method == "POST" && action == "logout" -> {
                val rt = body.optString("refreshToken")
                if (rt.isNotBlank()) {
                    db.execSQL("UPDATE sessions SET revoked = 1 WHERE refresh_token = ?", arrayOf(rt))
                } else if (token != null) {
                    db.execSQL("UPDATE sessions SET revoked = 1 WHERE access_token = ?", arrayOf(token))
                }
                LocalResponse(200, h.envelopeOk(JSONObject().put("loggedOut", true)))
            }

            method == "POST" && action == "logout-all" -> {
                val uid = userId ?: return h.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                db.execSQL("UPDATE sessions SET revoked = 1 WHERE user_id = ?", arrayOf(uid))
                LocalResponse(200, h.envelopeOk(JSONObject().put("loggedOut", true)))
            }

            method == "POST" && action == "verify-email" -> {
                val vToken = body.optString("token").trim()
                db.rawQuery("SELECT id FROM users WHERE verification_token = ?", arrayOf(vToken)).use { c ->
                    if (!c.moveToFirst()) return h.envelopeErr(400, "INVALID_TOKEN", "Invalid verification token")
                    val uid = c.getString(0)
                    db.execSQL("UPDATE users SET email_verified = 1, verification_token = NULL WHERE id = ?", arrayOf(uid))
                }
                LocalResponse(200, h.envelopeOk(JSONObject().put("verified", true)))
            }

            method == "POST" && action == "forgot-password" -> {
                val email = body.optString("email").trim().lowercase(Locale.US)
                var resetToken: String? = null
                db.rawQuery("SELECT id FROM users WHERE email = ?", arrayOf(email)).use { c ->
                    if (c.moveToFirst()) {
                        resetToken = LocalCrypto.randomToken("reset")
                        db.execSQL("UPDATE users SET reset_token = ? WHERE id = ?", arrayOf(resetToken, c.getString(0)))
                    }
                }
                LocalResponse(
                    200,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("sent", true)
                            if (resetToken != null) put("resetToken", resetToken)
                        },
                    ),
                )
            }

            method == "POST" && action == "reset-password" -> {
                val rToken = body.optString("token").trim()
                val newPw = body.optString("newPassword")
                if (newPw.length < 8) return h.envelopeErr(400, "VALIDATION_ERROR", "Password too short")
                db.rawQuery("SELECT id FROM users WHERE reset_token = ?", arrayOf(rToken)).use { c ->
                    if (!c.moveToFirst()) return h.envelopeErr(400, "INVALID_TOKEN", "Invalid reset token")
                    val uid = c.getString(0)
                    db.execSQL(
                        "UPDATE users SET password_hash = ?, reset_token = NULL WHERE id = ?",
                        arrayOf(LocalCrypto.hashPassword(newPw), uid),
                    )
                    db.execSQL("UPDATE sessions SET revoked = 1 WHERE user_id = ?", arrayOf(uid))
                }
                LocalResponse(200, h.envelopeOk(JSONObject().put("reset", true)))
            }

            method == "POST" && action == "change-password" -> {
                val uid = userId ?: return h.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                val cur = body.optString("currentPassword")
                val next = body.optString("newPassword")
                db.rawQuery("SELECT password_hash FROM users WHERE id = ?", arrayOf(uid)).use { c ->
                    if (!c.moveToFirst() || !LocalCrypto.verifyPassword(cur, c.getString(0))) {
                        return h.envelopeErr(400, "INVALID_PASSWORD", "Current password is incorrect")
                    }
                }
                db.execSQL("UPDATE users SET password_hash = ? WHERE id = ?", arrayOf(LocalCrypto.hashPassword(next), uid))
                LocalResponse(200, h.envelopeOk(JSONObject().put("changed", true)))
            }

            method == "GET" && action == "sessions" -> {
                val uid = userId ?: return h.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                val arr = JSONArray()
                db.rawQuery(
                    "SELECT id, device_name, ip_address, created_at, expires_at FROM sessions WHERE user_id = ? AND revoked = 0 ORDER BY created_at DESC",
                    arrayOf(uid),
                ).use { c ->
                    while (c.moveToNext()) {
                        arr.put(
                            JSONObject().apply {
                                put("id", c.getString(0))
                                put("deviceName", c.getString(1))
                                put("ipAddress", c.getString(2))
                                put("createdAt", c.getString(3))
                                put("expiresAt", c.getString(4))
                            },
                        )
                    }
                }
                LocalResponse(200, h.envelopeOk(arr))
            }

            method == "DELETE" && action == "sessions" && segments.size == 5 -> {
                val uid = userId ?: return h.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                db.execSQL("UPDATE sessions SET revoked = 1 WHERE id = ? AND user_id = ?", arrayOf(segments[4], uid))
                LocalResponse(200, h.envelopeOk(JSONObject().put("revoked", true)))
            }

            else -> h.envelopeErr(404, "NOT_FOUND", "Unknown auth endpoint")
        }
    }

    fun handleUsers(method: String, segments: List<String>, body: JSONObject, userId: String): LocalResponse? {
        if (segments.size != 4 || segments[2] != "users" || segments[3] != "me") return null
        return when (method) {
            "GET" -> {
                val user = h.userJson(userId) ?: return h.envelopeErr(404, "NOT_FOUND", "User not found")
                val prefs = JSONObject()
                db.rawQuery(
                    "SELECT push_enabled, email_enabled, task_assigned, mentions, comments, due_soon, chat_messages FROM notification_prefs WHERE user_id = ?",
                    arrayOf(userId),
                ).use { c ->
                    if (c.moveToFirst()) {
                        prefs.put("pushEnabled", c.getInt(0) == 1)
                        prefs.put("emailEnabled", c.getInt(1) == 1)
                        prefs.put("taskAssigned", c.getInt(2) == 1)
                        prefs.put("mentions", c.getInt(3) == 1)
                        prefs.put("comments", c.getInt(4) == 1)
                        prefs.put("dueSoon", c.getInt(5) == 1)
                        prefs.put("chatMessages", c.getInt(6) == 1)
                    }
                }
                LocalResponse(200, h.envelopeOk(JSONObject().apply { put("user", user); put("preferences", prefs) }))
            }
            "PATCH" -> {
                val fullName = body.optString("fullName").trim()
                val jobTitle = if (body.isNull("jobTitle")) null else body.optString("jobTitle").trim().ifBlank { null }
                db.update(
                    "users",
                    ContentValues().apply {
                        if (fullName.length >= 2) put("full_name", fullName)
                        put("job_title", jobTitle)
                    },
                    "id = ?",
                    arrayOf(userId),
                )
                LocalResponse(200, h.envelopeOk(h.userJson(userId)))
            }
            "DELETE" -> {
                db.delete("users", "id = ?", arrayOf(userId))
                LocalResponse(200, h.envelopeOk(JSONObject().put("deleted", true)))
            }
            else -> null
        }
    }

    fun handleWorkspaces(method: String, segments: List<String>, body: JSONObject, userId: String): LocalResponse? {
        if (segments.size < 3 || segments[2] != "workspaces") return null

        // GET /workspaces
        if (segments.size == 3 && method == "GET") {
            val arr = JSONArray()
            db.rawQuery(
                """
                SELECT w.id, w.name, w.slug, w.description, w.owner_id, wm.role, w.updated_at
                FROM workspaces w
                JOIN workspace_members wm ON wm.workspace_id = w.id
                WHERE wm.user_id = ?
                ORDER BY w.name ASC
                """.trimIndent(),
                arrayOf(userId),
            ).use { c ->
                while (c.moveToNext()) {
                    arr.put(
                        JSONObject().apply {
                            put("id", c.getString(0))
                            put("name", c.getString(1))
                            put("slug", c.getString(2))
                            put("description", if (c.isNull(3)) JSONObject.NULL else c.getString(3))
                            put("ownerId", c.getString(4))
                            put("myRole", c.getString(5))
                            put("updatedAt", c.getString(6))
                        },
                    )
                }
            }
            return LocalResponse(200, h.envelopeOk(arr))
        }

        // POST /workspaces
        if (segments.size == 3 && method == "POST") {
            val name = body.optString("name").trim()
            if (name.length < 2) return h.envelopeErr(400, "VALIDATION_ERROR", "Workspace name required")
            val desc = if (body.isNull("description")) null else body.optString("description").trim().ifBlank { null }
            val wsId = LocalCrypto.uuid()
            val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-') + "-" + wsId.take(4)
            val now = LocalCrypto.isoNow()
            db.insert(
                "workspaces",
                null,
                ContentValues().apply {
                    put("id", wsId)
                    put("name", name)
                    put("slug", slug)
                    put("description", desc)
                    put("owner_id", userId)
                    put("updated_at", now)
                },
            )
            db.insert(
                "workspace_members",
                null,
                ContentValues().apply {
                    put("id", LocalCrypto.uuid())
                    put("workspace_id", wsId)
                    put("user_id", userId)
                    put("role", "OWNER")
                    put("joined_at", now)
                },
            )
            return LocalResponse(
                201,
                h.envelopeOk(
                    JSONObject().apply {
                        put("id", wsId)
                        put("name", name)
                        put("slug", slug)
                        put("description", desc ?: JSONObject.NULL)
                        put("ownerId", userId)
                        put("myRole", "OWNER")
                        put("updatedAt", now)
                    },
                ),
            )
        }

        // GET /workspaces/invitations/mine
        if (segments.size == 5 && segments[3] == "invitations" && segments[4] == "mine" && method == "GET") {
            val email = db.rawQuery("SELECT email FROM users WHERE id = ?", arrayOf(userId)).use {
                if (it.moveToFirst()) it.getString(0) else ""
            }
            val arr = JSONArray()
            db.rawQuery(
                """
                SELECT i.id, i.workspace_id, w.name, i.email, i.role, i.status, i.expires_at, i.token
                FROM invitations i JOIN workspaces w ON w.id = i.workspace_id
                WHERE lower(i.email) = lower(?) AND i.status = 'PENDING'
                """.trimIndent(),
                arrayOf(email),
            ).use { c ->
                while (c.moveToNext()) {
                    arr.put(
                        JSONObject().apply {
                            put("id", c.getString(0))
                            put("workspaceId", c.getString(1))
                            put("workspaceName", c.getString(2))
                            put("email", c.getString(3))
                            put("role", c.getString(4))
                            put("status", c.getString(5))
                            put("expiresAt", c.getString(6))
                            put("token", c.getString(7))
                        },
                    )
                }
            }
            return LocalResponse(200, h.envelopeOk(arr))
        }

        // POST /workspaces/invitations/{token}/accept|reject
        if (segments.size == 6 && segments[3] == "invitations" && method == "POST") {
            val token = segments[4]
            val action = segments[5]
            db.rawQuery("SELECT id, workspace_id, role FROM invitations WHERE token = ? AND status = 'PENDING'", arrayOf(token)).use { c ->
                if (!c.moveToFirst()) return h.envelopeErr(404, "NOT_FOUND", "Invitation not found")
                val invId = c.getString(0)
                val wsId = c.getString(1)
                val role = c.getString(2)
                if (action == "accept") {
                    db.insertWithOnConflict(
                        "workspace_members",
                        null,
                        ContentValues().apply {
                            put("id", LocalCrypto.uuid())
                            put("workspace_id", wsId)
                            put("user_id", userId)
                            put("role", role)
                            put("joined_at", LocalCrypto.isoNow())
                        },
                        SQLiteDatabase.CONFLICT_IGNORE,
                    )
                    db.execSQL("UPDATE invitations SET status = 'ACCEPTED' WHERE id = ?", arrayOf(invId))
                    return LocalResponse(200, h.envelopeOk(JSONObject().put("status", "ACCEPTED")))
                } else {
                    db.execSQL("UPDATE invitations SET status = 'REJECTED' WHERE id = ?", arrayOf(invId))
                    return LocalResponse(200, h.envelopeOk(JSONObject().put("status", "REJECTED")))
                }
            }
        }

        val wsId = segments.getOrNull(3) ?: return null
        val role = h.getMemberRole(wsId, userId)
            ?: return h.envelopeErr(403, "FORBIDDEN", "Not a member of this workspace")

        if (segments.size == 4 && method == "PATCH") {
            if (!h.canAdminWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Admin role required")
            val name = body.optString("name").trim()
            val desc = if (body.isNull("description")) null else body.optString("description").trim().ifBlank { null }
            val now = LocalCrypto.isoNow()
            db.update(
                "workspaces",
                ContentValues().apply {
                    if (name.isNotBlank()) put("name", name)
                    put("description", desc)
                    put("updated_at", now)
                },
                "id = ?",
                arrayOf(wsId),
            )
            db.rawQuery("SELECT id, name, slug, description, owner_id, updated_at FROM workspaces WHERE id = ?", arrayOf(wsId)).use { c ->
                if (c.moveToFirst()) {
                    return LocalResponse(
                        200,
                        h.envelopeOk(
                            JSONObject().apply {
                                put("id", c.getString(0))
                                put("name", c.getString(1))
                                put("slug", c.getString(2))
                                put("description", if (c.isNull(3)) JSONObject.NULL else c.getString(3))
                                put("ownerId", c.getString(4))
                                put("myRole", role)
                                put("updatedAt", c.getString(5))
                            },
                        ),
                    )
                }
            }
        }

        if (segments.size == 5 && segments[4] == "leave" && method == "POST") {
            if (role == "OWNER") return h.envelopeErr(400, "OWNER_CANNOT_LEAVE", "Workspace owner cannot leave")
            db.delete("workspace_members", "workspace_id = ? AND user_id = ?", arrayOf(wsId, userId))
            return LocalResponse(200, h.envelopeOk(JSONObject().put("left", true)))
        }

        if (segments.size == 5 && segments[4] == "members" && method == "GET") {
            val arr = JSONArray()
            db.rawQuery(
                "SELECT id, workspace_id, user_id, role, joined_at FROM workspace_members WHERE workspace_id = ?",
                arrayOf(wsId),
            ).use { c ->
                while (c.moveToNext()) {
                    arr.put(
                        JSONObject().apply {
                            put("id", c.getString(0))
                            put("workspaceId", c.getString(1))
                            put("role", c.getString(3))
                            put("joinedAt", c.getString(4))
                            put("online", c.getString(2) == userId)
                            put("user", h.userJson(c.getString(2)) ?: JSONObject.NULL)
                        },
                    )
                }
            }
            return LocalResponse(200, h.envelopeOk(arr))
        }

        if (segments.size == 6 && segments[4] == "members") {
            if (!h.canAdminWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Admin role required")
            val targetUid = segments[5]
            return if (method == "PATCH") {
                val newRole = body.optString("role", "MEMBER")
                db.execSQL(
                    "UPDATE workspace_members SET role = ? WHERE workspace_id = ? AND user_id = ?",
                    arrayOf(newRole, wsId, targetUid),
                )
                LocalResponse(200, h.envelopeOk(JSONObject().put("role", newRole)))
            } else if (method == "DELETE") {
                db.delete("workspace_members", "workspace_id = ? AND user_id = ?", arrayOf(wsId, targetUid))
                LocalResponse(200, h.envelopeOk(JSONObject().put("removed", true)))
            } else null
        }

        if (segments.size == 5 && segments[4] == "invitations") {
            if (!h.canAdminWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Admin role required")
            if (method == "POST") {
                val email = body.optString("email").trim().lowercase(Locale.US)
                val invRole = body.optString("role", "MEMBER")
                val id = LocalCrypto.uuid()
                val invToken = LocalCrypto.randomToken("inv")
                val expiresAt = LocalCrypto.isoNow(7L * 24 * 3600 * 1000)
                db.insert(
                    "invitations",
                    null,
                    ContentValues().apply {
                        put("id", id)
                        put("workspace_id", wsId)
                        put("email", email)
                        put("role", invRole)
                        put("status", "PENDING")
                        put("token", invToken)
                        put("expires_at", expiresAt)
                    },
                )
                return LocalResponse(
                    201,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("id", id)
                            put("workspaceId", wsId)
                            put("email", email)
                            put("role", invRole)
                            put("status", "PENDING")
                            put("expiresAt", expiresAt)
                            put("token", invToken)
                        },
                    ),
                )
            }
        }

        return null
    }

    private fun issueSession(userId: String, deviceName: String, verificationToken: String?): LocalResponse {
        val accessToken = LocalCrypto.randomToken("at")
        val refreshToken = LocalCrypto.randomToken("rt")
        val now = LocalCrypto.isoNow()
        val expires = LocalCrypto.isoNow(30L * 24 * 3600 * 1000)
        db.insert(
            "sessions",
            null,
            ContentValues().apply {
                put("id", LocalCrypto.uuid())
                put("user_id", userId)
                put("access_token", accessToken)
                put("refresh_token", refreshToken)
                put("device_name", deviceName)
                put("ip_address", "127.0.0.1")
                put("revoked", 0)
                put("created_at", now)
                put("expires_at", expires)
            },
        )
        return LocalResponse(
            200,
            h.envelopeOk(
                JSONObject().apply {
                    put("user", h.userJson(userId))
                    put("accessToken", accessToken)
                    put("refreshToken", refreshToken)
                    put("expiresInSeconds", 86400)
                    put("verificationToken", verificationToken ?: JSONObject.NULL)
                },
            ),
        )
    }
}
