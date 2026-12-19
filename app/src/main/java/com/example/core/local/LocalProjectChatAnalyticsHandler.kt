package com.example.core.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal class LocalProjectChatAnalyticsHandler(
    private val db: SQLiteDatabase,
    private val h: LocalDomainHelper,
) {
    fun handle(
        method: String,
        segments: List<String>,
        query: Map<String, String>,
        body: JSONObject,
        userId: String,
    ): LocalResponse? {
        val resource = segments.getOrNull(2) ?: return null

        // Workspace-scoped projects, tasks, conversations, analytics, search
        if (resource == "workspaces" && segments.size >= 5) {
            val wsId = segments[3]
            val role = h.getMemberRole(wsId, userId)
                ?: return h.envelopeErr(403, "FORBIDDEN", "Not a workspace member")
            val sub = segments[4]

            if (sub == "projects") {
                return when (method) {
                    "GET" -> {
                        val arr = JSONArray()
                        db.rawQuery("SELECT id FROM projects WHERE workspace_id = ? ORDER BY updated_at DESC", arrayOf(wsId)).use { c ->
                            while (c.moveToNext()) h.projectJson(c.getString(0))?.let { arr.put(it) }
                        }
                        LocalResponse(200, h.envelopeOk(arr))
                    }
                    "POST" -> {
                        if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                        val name = body.optString("name").trim()
                        if (name.length < 2) return h.envelopeErr(400, "VALIDATION_ERROR", "Project name required")
                        val pid = LocalCrypto.uuid()
                        val now = LocalCrypto.isoNow()
                        db.insert(
                            "projects",
                            null,
                            ContentValues().apply {
                                put("id", pid)
                                put("workspace_id", wsId)
                                put("owner_id", userId)
                                put("name", name)
                                put("description", body.optString("description").trim().ifBlank { null })
                                put("color_hex", body.optString("colorHex", "#2563EB"))
                                put("icon", body.optString("icon", "folder"))
                                put("status", "ACTIVE")
                                put("priority", body.optString("priority", "MEDIUM"))
                                put("updated_at", now)
                            },
                        )
                        h.recordActivity(wsId, pid, null, userId, "Created project $name")
                        LocalResponse(201, h.envelopeOk(h.projectJson(pid)))
                    }
                    else -> null
                }
            }

            if (sub == "tasks" && method == "GET") {
                val arr = JSONArray()
                db.rawQuery(
                    "SELECT id FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL ORDER BY updated_at DESC",
                    arrayOf(wsId),
                ).use { c ->
                    while (c.moveToNext()) h.taskJson(c.getString(0), false)?.let { arr.put(it) }
                }
                return LocalResponse(200, h.envelopeOk(arr))
            }

            if (sub == "conversations") {
                return when (method) {
                    "GET" -> {
                        val arr = JSONArray()
                        db.rawQuery(
                            "SELECT id, workspace_id, project_id, type, name, updated_at FROM conversations WHERE workspace_id = ? ORDER BY updated_at DESC",
                            arrayOf(wsId),
                        ).use { c ->
                            while (c.moveToNext()) {
                                val cid = c.getString(0)
                                val lastMsg = db.rawQuery(
                                    "SELECT id, body, created_at FROM messages WHERE conversation_id = ? ORDER BY created_at DESC LIMIT 1",
                                    arrayOf(cid),
                                ).use { mc ->
                                    if (mc.moveToFirst()) {
                                        JSONObject().apply {
                                            put("id", mc.getString(0))
                                            put("body", mc.getString(1))
                                            put("createdAt", mc.getString(2))
                                        }
                                    } else null
                                }
                                arr.put(
                                    JSONObject().apply {
                                        put("id", cid)
                                        put("workspaceId", c.getString(1))
                                        put("projectId", if (c.isNull(2)) JSONObject.NULL else c.getString(2))
                                        put("type", c.getString(3))
                                        put("name", if (c.isNull(4)) JSONObject.NULL else c.getString(4))
                                        put("unreadCount", 0)
                                        put("memberIds", JSONArray().put(userId))
                                        put("lastMessage", lastMsg ?: JSONObject.NULL)
                                        put("updatedAt", c.getString(5))
                                    },
                                )
                            }
                        }
                        LocalResponse(200, h.envelopeOk(arr))
                    }
                    "POST" -> {
                        val type = body.optString("type", "CHANNEL")
                        val name = if (body.isNull("name")) null else body.optString("name").trim().ifBlank { null }
                        val cid = LocalCrypto.uuid()
                        val now = LocalCrypto.isoNow()
                        db.insert(
                            "conversations",
                            null,
                            ContentValues().apply {
                                put("id", cid)
                                put("workspace_id", wsId)
                                put("type", type)
                                put("name", name ?: "Team Channel")
                                put("updated_at", now)
                            },
                        )
                        db.insert(
                            "conversation_members",
                            null,
                            ContentValues().apply {
                                put("conversation_id", cid)
                                put("user_id", userId)
                            },
                        )
                        LocalResponse(
                            201,
                            h.envelopeOk(
                                JSONObject().apply {
                                    put("id", cid)
                                    put("workspaceId", wsId)
                                    put("type", type)
                                    put("name", name ?: "Team Channel")
                                    put("unreadCount", 0)
                                    put("memberIds", JSONArray().put(userId))
                                    put("updatedAt", now)
                                },
                            ),
                        )
                    }
                    else -> null
                }
            }

            if (sub == "analytics" && method == "GET") {
                return buildAnalytics(wsId, query["projectId"], userId)
            }

            if (sub == "search" && method == "GET") {
                val q = "%${query["q"].orEmpty().trim().lowercase(Locale.US)}%"
                val projects = JSONArray()
                db.rawQuery(
                    "SELECT id FROM projects WHERE workspace_id = ? AND lower(name) LIKE ?",
                    arrayOf(wsId, q),
                ).use { c -> while (c.moveToNext()) h.projectJson(c.getString(0))?.let { projects.put(it) } }

                val tasks = JSONArray()
                db.rawQuery(
                    "SELECT id FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL AND (lower(title) LIKE ? OR lower(coalesce(description,'')) LIKE ?)",
                    arrayOf(wsId, q, q),
                ).use { c -> while (c.moveToNext()) h.taskJson(c.getString(0), false)?.let { tasks.put(it) } }

                val members = JSONArray()
                db.rawQuery(
                    """
                    SELECT wm.role, wm.user_id FROM workspace_members wm
                    JOIN users u ON u.id = wm.user_id
                    WHERE wm.workspace_id = ? AND (lower(u.full_name) LIKE ? OR lower(u.email) LIKE ?)
                    """.trimIndent(),
                    arrayOf(wsId, q, q),
                ).use { c ->
                    while (c.moveToNext()) {
                        members.put(
                            JSONObject().apply {
                                put("role", c.getString(0))
                                put("user", h.userJson(c.getString(1)))
                            },
                        )
                    }
                }
                return LocalResponse(
                    200,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("projects", projects)
                            put("tasks", tasks)
                            put("members", members)
                        },
                    ),
                )
            }
        }

        // /projects/{projectId}...
        if (resource == "projects" && segments.size >= 4) {
            val pid = segments[3]
            val wsId = db.rawQuery("SELECT workspace_id FROM projects WHERE id = ?", arrayOf(pid)).use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: return h.envelopeErr(404, "NOT_FOUND", "Project not found")
            val role = h.getMemberRole(wsId, userId)
                ?: return h.envelopeErr(403, "FORBIDDEN", "Access denied")

            if (segments.size == 4) {
                return when (method) {
                    "GET" -> LocalResponse(200, h.envelopeOk(h.projectJson(pid)))
                    "PATCH" -> {
                        if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                        db.execSQL(
                            "UPDATE projects SET status = coalesce(?, status), updated_at = ? WHERE id = ?",
                            arrayOf(body.optString("status").ifBlank { null }, LocalCrypto.isoNow(), pid),
                        )
                        LocalResponse(200, h.envelopeOk(h.projectJson(pid)))
                    }
                    "DELETE" -> {
                        if (!h.canAdminWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Admin role required")
                        db.delete("projects", "id = ?", arrayOf(pid))
                        LocalResponse(200, h.envelopeOk(JSONObject().put("deleted", true)))
                    }
                    else -> null
                }
            }

            if (segments.size == 5 && segments[4] == "activity" && method == "GET") {
                val arr = JSONArray()
                db.rawQuery(
                    "SELECT id, action, created_at, actor_id FROM activities WHERE project_id = ? ORDER BY created_at DESC LIMIT 30",
                    arrayOf(pid),
                ).use { c ->
                    while (c.moveToNext()) {
                        arr.put(
                            JSONObject().apply {
                                put("id", c.getString(0))
                                put("action", c.getString(1))
                                put("createdAt", c.getString(2))
                                put("actor", h.userJson(c.getString(3)) ?: JSONObject.NULL)
                            },
                        )
                    }
                }
                return LocalResponse(200, h.envelopeOk(arr))
            }

            if (segments.size == 5 && segments[4] == "tasks") {
                return when (method) {
                    "GET" -> {
                        val arr = JSONArray()
                        db.rawQuery(
                            "SELECT id FROM tasks WHERE project_id = ? AND parent_task_id IS NULL ORDER BY position ASC, updated_at DESC",
                            arrayOf(pid),
                        ).use { c -> while (c.moveToNext()) h.taskJson(c.getString(0), false)?.let { arr.put(it) } }
                        LocalResponse(200, h.envelopeOk(arr))
                    }
                    "POST" -> {
                        if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                        val title = body.optString("title").trim()
                        if (title.isBlank()) return h.envelopeErr(400, "VALIDATION_ERROR", "Task title is required")
                        val tid = LocalCrypto.uuid()
                        val now = LocalCrypto.isoNow()
                        db.insert(
                            "tasks",
                            null,
                            ContentValues().apply {
                                put("id", tid)
                                put("workspace_id", wsId)
                                put("project_id", pid)
                                put("creator_id", userId)
                                put("title", title)
                                put("description", if (body.isNull("description")) null else body.optString("description").trim().ifBlank { null })
                                put("status", body.optString("status", "TODO"))
                                put("priority", body.optString("priority", "MEDIUM"))
                                put("position", 0)
                                put("version", 1)
                                put("due_date", if (body.isNull("dueDate")) null else body.optString("dueDate").ifBlank { null })
                                if (!body.isNull("estimatedMinutes")) put("estimated_minutes", body.optInt("estimatedMinutes"))
                                put("actual_minutes", 0)
                                put("updated_at", now)
                            },
                        )
                        val assignees = body.optJSONArray("assigneeIds")
                        if (assignees != null) {
                            for (i in 0 until assignees.length()) {
                                db.insertWithOnConflict(
                                    "task_assignees",
                                    null,
                                    ContentValues().apply { put("task_id", tid); put("user_id", assignees.getString(i)) },
                                    SQLiteDatabase.CONFLICT_IGNORE,
                                )
                            }
                        }
                        h.recordActivity(wsId, pid, tid, userId, "Created task \"$title\"")
                        h.emitTaskUpdated(pid)
                        LocalResponse(201, h.envelopeOk(h.taskJson(tid, false)))
                    }
                    else -> null
                }
            }
        }

        // /tasks/{taskId}...
        if (resource == "tasks" && segments.size >= 4) {
            val tid = segments[3]
            val taskRow = db.rawQuery("SELECT workspace_id, project_id, version, title, description, status, priority FROM tasks WHERE id = ?", arrayOf(tid)).use {
                if (!it.moveToFirst()) null else Triple(it.getString(0), it.getString(1), it.getInt(2))
            } ?: return h.envelopeErr(404, "NOT_FOUND", "Task not found")
            val (wsId, pid, currentVersion) = taskRow
            val role = h.getMemberRole(wsId, userId)
                ?: return h.envelopeErr(403, "FORBIDDEN", "Access denied")

            if (segments.size == 4) {
                return when (method) {
                    "GET" -> LocalResponse(200, h.envelopeOk(h.taskJson(tid, true)))
                    "PATCH" -> {
                        if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                        if (body.has("version") && body.optInt("version") != currentVersion) {
                            return h.envelopeErr(409, "CONFLICT", "Task modified by another session; refresh and retry")
                        }
                        val cv = ContentValues().apply {
                            if (body.has("title") && body.optString("title").isNotBlank()) put("title", body.optString("title").trim())
                            if (body.has("description")) put("description", if (body.isNull("description")) null else body.optString("description").trim().ifBlank { null })
                            if (body.has("status")) put("status", body.optString("status"))
                            if (body.has("priority")) put("priority", body.optString("priority"))
                            if (body.has("actualMinutes")) put("actual_minutes", body.optInt("actualMinutes"))
                            put("version", currentVersion + 1)
                            put("updated_at", LocalCrypto.isoNow())
                        }
                        db.update("tasks", cv, "id = ?", arrayOf(tid))
                        h.recordActivity(wsId, pid, tid, userId, "Updated task")
                        h.emitTaskUpdated(pid)
                        LocalResponse(200, h.envelopeOk(h.taskJson(tid, false)))
                    }
                    "DELETE" -> {
                        if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                        db.delete("tasks", "id = ?", arrayOf(tid))
                        h.emitTaskUpdated(pid)
                        LocalResponse(200, h.envelopeOk(JSONObject().put("deleted", true)))
                    }
                    else -> null
                }
            }

            if (segments.size == 5 && segments[4] == "duplicate" && method == "POST") {
                if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                val orig = h.taskJson(tid, false) ?: return h.envelopeErr(404, "NOT_FOUND", "Task not found")
                val newId = LocalCrypto.uuid()
                val now = LocalCrypto.isoNow()
                db.insert(
                    "tasks",
                    null,
                    ContentValues().apply {
                        put("id", newId)
                        put("workspace_id", wsId)
                        put("project_id", pid)
                        put("creator_id", userId)
                        put("title", "${orig.getString("title")} (Copy)")
                        put("description", orig.optString("description").ifBlank { null })
                        put("status", orig.optString("status", "TODO"))
                        put("priority", orig.optString("priority", "MEDIUM"))
                        put("version", 1)
                        put("updated_at", now)
                    },
                )
                h.emitTaskUpdated(pid)
                return LocalResponse(201, h.envelopeOk(h.taskJson(newId, false)))
            }

            if (segments.size == 5 && segments[4] == "subtasks" && method == "POST") {
                if (!h.canWriteWorkspace(role)) return h.envelopeErr(403, "FORBIDDEN", "Read-only role")
                val subId = LocalCrypto.uuid()
                val title = body.optString("title").trim()
                db.insert(
                    "tasks",
                    null,
                    ContentValues().apply {
                        put("id", subId)
                        put("workspace_id", wsId)
                        put("project_id", pid)
                        put("parent_task_id", tid)
                        put("creator_id", userId)
                        put("title", title)
                        put("status", "TODO")
                        put("priority", "MEDIUM")
                        put("version", 1)
                        put("updated_at", LocalCrypto.isoNow())
                    },
                )
                h.emitTaskUpdated(pid)
                return LocalResponse(201, h.envelopeOk(h.taskJson(subId, false)))
            }

            if (segments.size == 5 && segments[4] == "comments" && method == "POST") {
                val commentBody = body.optString("body").trim()
                if (commentBody.isBlank()) return h.envelopeErr(400, "VALIDATION_ERROR", "Comment cannot be empty")
                val cid = LocalCrypto.uuid()
                val now = LocalCrypto.isoNow()
                db.insert(
                    "comments",
                    null,
                    ContentValues().apply {
                        put("id", cid)
                        put("task_id", tid)
                        put("author_id", userId)
                        put("body", commentBody)
                        put("created_at", now)
                    },
                )
                h.emitCommentAdded(tid)
                return LocalResponse(
                    201,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("id", cid)
                            put("taskId", tid)
                            put("authorId", userId)
                            put("body", commentBody)
                            put("createdAt", now)
                            put("author", h.userJson(userId))
                            put("reactions", JSONArray())
                        },
                    ),
                )
            }
        }

        if (resource == "comments" && segments.size == 5 && segments[4] == "reactions" && method == "POST") {
            val cid = segments[3]
            val emoji = body.optString("emoji").trim()
            val exists = h.scalarInt(
                "SELECT COUNT(*) FROM comment_reactions WHERE comment_id = ? AND user_id = ? AND emoji = ?",
                arrayOf(cid, userId, emoji),
            ) > 0
            if (exists) {
                db.delete("comment_reactions", "comment_id = ? AND user_id = ? AND emoji = ?", arrayOf(cid, userId, emoji))
            } else {
                db.insert(
                    "comment_reactions",
                    null,
                    ContentValues().apply {
                        put("id", LocalCrypto.uuid())
                        put("comment_id", cid)
                        put("user_id", userId)
                        put("emoji", emoji)
                    },
                )
            }
            return LocalResponse(200, h.envelopeOk(JSONObject().put("toggled", true)))
        }

        if (resource == "attachments" && segments.size == 5 && segments[4] == "download-url" && method == "GET") {
            val attId = segments[3]
            db.rawQuery(
                "SELECT id, workspace_id, uploader_id, file_name, mime_type, size_bytes, local_path, created_at FROM attachments WHERE id = ?",
                arrayOf(attId),
            ).use { c ->
                if (!c.moveToFirst()) return h.envelopeErr(404, "NOT_FOUND", "Attachment not found")
                val wsId = c.getString(1)
                h.getMemberRole(wsId, userId) ?: return h.envelopeErr(403, "FORBIDDEN", "Access denied")
                val localPath = c.getString(6)
                val att = JSONObject().apply {
                    put("id", c.getString(0))
                    put("workspaceId", wsId)
                    put("uploaderId", c.getString(2))
                    put("fileName", c.getString(3))
                    put("mimeType", c.getString(4))
                    put("sizeBytes", c.getInt(5))
                    put("createdAt", c.getString(7))
                }
                return LocalResponse(
                    200,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("url", "file://$localPath")
                            put("expiresInSeconds", 300)
                            put("attachment", att)
                        },
                    ),
                )
            }
        }

        if (resource == "conversations" && segments.size == 5) {
            val cid = segments[3]
            val wsId = db.rawQuery("SELECT workspace_id FROM conversations WHERE id = ?", arrayOf(cid)).use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: return h.envelopeErr(404, "NOT_FOUND", "Conversation not found")
            h.getMemberRole(wsId, userId) ?: return h.envelopeErr(403, "FORBIDDEN", "Access denied")

            return when {
                segments[4] == "messages" && method == "GET" -> {
                    val arr = JSONArray()
                    db.rawQuery(
                        "SELECT id, conversation_id, sender_id, body, created_at FROM messages WHERE conversation_id = ? ORDER BY created_at DESC LIMIT 80",
                        arrayOf(cid),
                    ).use { c ->
                        while (c.moveToNext()) {
                            arr.put(
                                JSONObject().apply {
                                    put("id", c.getString(0))
                                    put("conversationId", c.getString(1))
                                    put("senderId", c.getString(2))
                                    put("body", c.getString(3))
                                    put("createdAt", c.getString(4))
                                    put("sender", h.userJson(c.getString(2)))
                                },
                            )
                        }
                    }
                    LocalResponse(200, h.envelopeOk(arr))
                }
                segments[4] == "messages" && method == "POST" -> {
                    val msgBody = body.optString("body").trim()
                    if (msgBody.isBlank()) return h.envelopeErr(400, "VALIDATION_ERROR", "Message cannot be empty")
                    val mid = LocalCrypto.uuid()
                    val now = LocalCrypto.isoNow()
                    db.insert(
                        "messages",
                        null,
                        ContentValues().apply {
                            put("id", mid)
                            put("conversation_id", cid)
                            put("sender_id", userId)
                            put("body", msgBody)
                            put("created_at", now)
                        },
                    )
                    db.execSQL("UPDATE conversations SET updated_at = ? WHERE id = ?", arrayOf(now, cid))
                    val sender = h.userJson(userId)
                    h.emitChatMessage(cid, sender?.optString("fullName") ?: "Teammate", msgBody)
                    LocalResponse(
                        201,
                        h.envelopeOk(
                            JSONObject().apply {
                                put("id", mid)
                                put("conversationId", cid)
                                put("senderId", userId)
                                put("body", msgBody)
                                put("createdAt", now)
                                put("sender", sender)
                            },
                        ),
                    )
                }
                segments[4] == "read" && method == "POST" ->
                    LocalResponse(200, h.envelopeOk(JSONObject().put("read", true)))
                else -> null
            }
        }

        if (resource == "notifications") {
            return handleNotifications(method, segments, body, userId)
        }

        return null
    }

    private fun handleNotifications(method: String, segments: List<String>, body: JSONObject, userId: String): LocalResponse? {
        if (segments.size == 3 && method == "GET") {
            val arr = JSONArray()
            db.rawQuery(
                "SELECT id, user_id, workspace_id, type, title, body, entity_type, entity_id, is_read, created_at FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT 60",
                arrayOf(userId),
            ).use { c ->
                while (c.moveToNext()) {
                    arr.put(
                        JSONObject().apply {
                            put("id", c.getString(0))
                            put("userId", c.getString(1))
                            put("workspaceId", if (c.isNull(2)) JSONObject.NULL else c.getString(2))
                            put("type", c.getString(3))
                            put("title", c.getString(4))
                            put("body", c.getString(5))
                            put("entityType", if (c.isNull(6)) JSONObject.NULL else c.getString(6))
                            put("entityId", if (c.isNull(7)) JSONObject.NULL else c.getString(7))
                            put("isRead", c.getInt(8) == 1)
                            put("createdAt", c.getString(9))
                        },
                    )
                }
            }
            val unread = h.scalarInt("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = 0", arrayOf(userId))
            return LocalResponse(
                200,
                h.envelopeOk(JSONObject().apply { put("items", arr); put("unreadCount", unread) }),
            )
        }

        if (segments.size == 5 && segments[4] == "read" && method == "PATCH") {
            val nid = segments[3]
            db.execSQL("UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?", arrayOf(nid, userId))
            db.rawQuery(
                "SELECT id, user_id, workspace_id, type, title, body, entity_type, entity_id, is_read, created_at FROM notifications WHERE id = ?",
                arrayOf(nid),
            ).use { c ->
                if (!c.moveToFirst()) return h.envelopeErr(404, "NOT_FOUND", "Notification not found")
                return LocalResponse(
                    200,
                    h.envelopeOk(
                        JSONObject().apply {
                            put("id", c.getString(0))
                            put("userId", c.getString(1))
                            put("workspaceId", if (c.isNull(2)) JSONObject.NULL else c.getString(2))
                            put("type", c.getString(3))
                            put("title", c.getString(4))
                            put("body", c.getString(5))
                            put("entityType", if (c.isNull(6)) JSONObject.NULL else c.getString(6))
                            put("entityId", if (c.isNull(7)) JSONObject.NULL else c.getString(7))
                            put("isRead", true)
                            put("createdAt", c.getString(9))
                        },
                    ),
                )
            }
        }

        if (segments.size == 4 && segments[3] == "read-all" && method == "POST") {
            db.execSQL("UPDATE notifications SET is_read = 1 WHERE user_id = ?", arrayOf(userId))
            return LocalResponse(200, h.envelopeOk(JSONObject().put("updated", true)))
        }

        if (segments.size == 4 && segments[3] == "preferences") {
            if (method == "PATCH") {
                val cv = ContentValues().apply {
                    if (body.has("pushEnabled")) put("push_enabled", if (body.optBoolean("pushEnabled")) 1 else 0)
                    if (body.has("emailEnabled")) put("email_enabled", if (body.optBoolean("emailEnabled")) 1 else 0)
                    if (body.has("taskAssigned")) put("task_assigned", if (body.optBoolean("taskAssigned")) 1 else 0)
                    if (body.has("mentions")) put("mentions", if (body.optBoolean("mentions")) 1 else 0)
                    if (body.has("comments")) put("comments", if (body.optBoolean("comments")) 1 else 0)
                    if (body.has("dueSoon")) put("due_soon", if (body.optBoolean("dueSoon")) 1 else 0)
                    if (body.has("chatMessages")) put("chat_messages", if (body.optBoolean("chatMessages")) 1 else 0)
                }
                if (cv.size() > 0) db.update("notification_prefs", cv, "user_id = ?", arrayOf(userId))
            }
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
            return LocalResponse(200, h.envelopeOk(prefs))
        }

        if (segments.size == 4 && segments[3] == "devices" && method == "POST") {
            return LocalResponse(200, h.envelopeOk(JSONObject().put("registered", true)))
        }

        return null
    }

    private fun buildAnalytics(wsId: String, projectId: String?, userId: String): LocalResponse {
        val filterSql = if (projectId != null) "AND project_id = ?" else ""
        val baseArgs = if (projectId != null) arrayOf(wsId, projectId) else arrayOf(wsId)

        val totalTasks = h.scalarInt("SELECT COUNT(*) FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL $filterSql", baseArgs)
        val completedTasks = h.scalarInt("SELECT COUNT(*) FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL AND status = 'DONE' $filterSql", baseArgs)
        val activeProjects = h.scalarInt("SELECT COUNT(*) FROM projects WHERE workspace_id = ? AND status = 'ACTIVE'", arrayOf(wsId))
        val createdByMe = h.scalarInt(
            "SELECT COUNT(*) FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL AND creator_id = ? $filterSql",
            if (projectId != null) arrayOf(wsId, userId, projectId) else arrayOf(wsId, userId),
        )
        val assignedToMe = h.scalarInt(
            """
            SELECT COUNT(*) FROM tasks t
            LEFT JOIN task_assignees ta ON ta.task_id = t.id
            WHERE t.workspace_id = ? AND t.parent_task_id IS NULL AND (ta.user_id = ? OR t.creator_id = ?) $filterSql
            """.trimIndent(),
            if (projectId != null) arrayOf(wsId, userId, userId, projectId) else arrayOf(wsId, userId, userId),
        )

        val statusDist = JSONObject()
        db.rawQuery(
            "SELECT status, COUNT(*) FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL $filterSql GROUP BY status",
            baseArgs,
        ).use { c -> while (c.moveToNext()) statusDist.put(c.getString(0), c.getInt(1)) }

        val priorityDist = JSONObject()
        db.rawQuery(
            "SELECT priority, COUNT(*) FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL $filterSql GROUP BY priority",
            baseArgs,
        ).use { c -> while (c.moveToNext()) priorityDist.put(c.getString(0), c.getInt(1)) }

        val projProgress = JSONArray()
        db.rawQuery("SELECT id FROM projects WHERE workspace_id = ?", arrayOf(wsId)).use { c ->
            while (c.moveToNext()) {
                val pj = h.projectJson(c.getString(0)) ?: continue
                projProgress.put(
                    JSONObject().apply {
                        put("projectId", pj.getString("id"))
                        put("name", pj.getString("name"))
                        put("colorHex", pj.getString("colorHex"))
                        put("status", pj.getString("status"))
                        put("totalTasks", pj.getInt("totalTasks"))
                        put("completedTasks", pj.getInt("completedTasks"))
                        put("progressPercent", pj.getInt("progressPercent"))
                    },
                )
            }
        }

        val myTasks = JSONArray()
        db.rawQuery(
            "SELECT id FROM tasks WHERE workspace_id = ? AND parent_task_id IS NULL $filterSql ORDER BY updated_at DESC LIMIT 8",
            baseArgs,
        ).use { c -> while (c.moveToNext()) h.taskJson(c.getString(0), false)?.let { myTasks.put(it) } }

        val workload = JSONArray()
        db.rawQuery("SELECT wm.user_id, wm.role, u.full_name FROM workspace_members wm JOIN users u ON u.id = wm.user_id WHERE wm.workspace_id = ?", arrayOf(wsId)).use { c ->
            while (c.moveToNext()) {
                val uid = c.getString(0)
                val count = h.scalarInt("SELECT COUNT(*) FROM tasks WHERE workspace_id = ? AND creator_id = ? AND parent_task_id IS NULL", arrayOf(wsId, uid))
                val doneCount = h.scalarInt("SELECT COUNT(*) FROM tasks WHERE workspace_id = ? AND creator_id = ? AND parent_task_id IS NULL AND status = 'DONE'", arrayOf(wsId, uid))
                workload.put(
                    JSONObject().apply {
                        put("userId", uid)
                        put("fullName", c.getString(2))
                        put("role", c.getString(1))
                        put("assignedCount", count)
                        put("completedCount", doneCount)
                    },
                )
            }
        }

        val activity = JSONArray()
        db.rawQuery(
            "SELECT id, action, created_at, actor_id FROM activities WHERE workspace_id = ? ORDER BY created_at DESC LIMIT 12",
            arrayOf(wsId),
        ).use { c ->
            while (c.moveToNext()) {
                activity.put(
                    JSONObject().apply {
                        put("id", c.getString(0))
                        put("action", c.getString(1))
                        put("createdAt", c.getString(2))
                        put("actor", h.userJson(c.getString(3)) ?: JSONObject.NULL)
                    },
                )
            }
        }

        val summary = JSONObject().apply {
            put("totalTasks", totalTasks)
            put("assignedToMeCount", assignedToMe)
            put("createdByMeCount", createdByMe)
            put("upcomingDeadlinesCount", 0)
            put("overdueTasksCount", 0)
            put("completedTasksCount", completedTasks)
            put("activeProjectsCount", activeProjects)
        }

        return LocalResponse(
            200,
            h.envelopeOk(
                JSONObject().apply {
                    put("summary", summary)
                    put("statusDistribution", statusDist)
                    put("priorityDistribution", priorityDist)
                    put("teamWorkload", workload)
                    put("projectProgress", projProgress)
                    put("myTasks", myTasks)
                    put("upcomingDeadlines", JSONArray())
                    put("overdueTasks", JSONArray())
                    put("recentActivity", activity)
                },
            ),
        )
    }
}
