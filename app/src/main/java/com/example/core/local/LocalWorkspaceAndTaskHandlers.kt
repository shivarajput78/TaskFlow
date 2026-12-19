package com.example.core.local

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.core.network.RealtimeEvent
import com.example.core.network.SocketManager
import okhttp3.MultipartBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

internal class LocalResponse(val code: Int, val body: JSONObject)

internal class LocalDomainHelper(
    private val context: Context,
    private val db: SQLiteDatabase,
    private val socketManager: SocketManager?,
) {
    fun envelopeOk(data: Any?): JSONObject = JSONObject().apply {
        put("success", true)
        put("data", data ?: JSONObject.NULL)
    }

    fun envelopeErr(status: Int, code: String, message: String): LocalResponse = LocalResponse(
        status,
        JSONObject().apply {
            put("success", false)
            put(
                "error",
                JSONObject().apply {
                    put("code", code)
                    put("message", message)
                },
            )
        },
    )

    fun userJson(userId: String): JSONObject? {
        db.rawQuery(
            "SELECT id, email, full_name, job_title, timezone, email_verified, created_at FROM users WHERE id = ?",
            arrayOf(userId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return JSONObject().apply {
                put("id", c.getString(0))
                put("email", c.getString(1))
                put("fullName", c.getString(2))
                put("jobTitle", c.optStringOrNull(3) ?: JSONObject.NULL)
                put("timezone", c.getString(4))
                put("avatarUrl", JSONObject.NULL)
                put("emailVerified", c.getInt(5) == 1)
                put("createdAt", c.getString(6))
            }
        }
    }

    fun getMemberRole(workspaceId: String, userId: String): String? {
        db.rawQuery(
            "SELECT role FROM workspace_members WHERE workspace_id = ? AND user_id = ?",
            arrayOf(workspaceId, userId),
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    fun canWriteWorkspace(role: String?): Boolean =
        role == "OWNER" || role == "ADMIN" || role == "MEMBER"

    fun canAdminWorkspace(role: String?): Boolean =
        role == "OWNER" || role == "ADMIN"

    fun projectJson(projectId: String): JSONObject? {
        db.rawQuery(
            "SELECT id, workspace_id, owner_id, name, description, color_hex, icon, status, priority, updated_at FROM projects WHERE id = ?",
            arrayOf(projectId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            val total = scalarInt("SELECT COUNT(*) FROM tasks WHERE project_id = ? AND parent_task_id IS NULL", arrayOf(projectId))
            val done = scalarInt("SELECT COUNT(*) FROM tasks WHERE project_id = ? AND parent_task_id IS NULL AND status = 'DONE'", arrayOf(projectId))
            val pct = if (total == 0) 0 else ((done * 100.0) / total).toInt()
            return JSONObject().apply {
                put("id", c.getString(0))
                put("workspaceId", c.getString(1))
                put("ownerId", c.getString(2))
                put("name", c.getString(3))
                put("description", c.optStringOrNull(4) ?: JSONObject.NULL)
                put("colorHex", c.getString(5))
                put("icon", c.getString(6))
                put("status", c.getString(7))
                put("priority", c.getString(8))
                put("totalTasks", total)
                put("completedTasks", done)
                put("progressPercent", pct)
                put("updatedAt", c.getString(9))
            }
        }
    }

    fun taskJson(taskId: String, includeDetails: Boolean = false): JSONObject? {
        db.rawQuery(
            """
            SELECT id, workspace_id, project_id, parent_task_id, creator_id, title, description,
                   status, priority, position, version, due_date, estimated_minutes, actual_minutes, updated_at
            FROM tasks WHERE id = ?
            """.trimIndent(),
            arrayOf(taskId),
        ).use { c ->
            if (!c.moveToFirst()) return null
            val subTotal = scalarInt("SELECT COUNT(*) FROM tasks WHERE parent_task_id = ?", arrayOf(taskId))
            val subDone = scalarInt("SELECT COUNT(*) FROM tasks WHERE parent_task_id = ? AND status = 'DONE'", arrayOf(taskId))
            val assignees = JSONArray()
            db.rawQuery("SELECT user_id FROM task_assignees WHERE task_id = ?", arrayOf(taskId)).use { ac ->
                while (ac.moveToNext()) assignees.put(ac.getString(0))
            }
            return JSONObject().apply {
                put("id", c.getString(0))
                put("workspaceId", c.getString(1))
                put("projectId", c.getString(2))
                put("parentTaskId", c.optStringOrNull(3) ?: JSONObject.NULL)
                put("creatorId", c.getString(4))
                put("title", c.getString(5))
                put("description", c.optStringOrNull(6) ?: JSONObject.NULL)
                put("status", c.getString(7))
                put("priority", c.getString(8))
                put("position", c.getInt(9))
                put("version", c.getInt(10))
                put("dueDate", c.optStringOrNull(11) ?: JSONObject.NULL)
                put("estimatedMinutes", if (c.isNull(12)) JSONObject.NULL else c.getInt(12))
                put("actualMinutes", c.getInt(13))
                put("assigneeIds", assignees)
                put("labelIds", JSONArray())
                put("watcherIds", JSONArray())
                put("dependsOnTaskIds", JSONArray())
                put("subtaskCount", subTotal)
                put("completedSubtaskCount", subDone)
                put("updatedAt", c.getString(14))

                if (includeDetails) {
                    val subs = JSONArray()
                    db.rawQuery("SELECT id FROM tasks WHERE parent_task_id = ? ORDER BY position ASC", arrayOf(taskId)).use { sc ->
                        while (sc.moveToNext()) {
                            taskJson(sc.getString(0), false)?.let { subs.put(it) }
                        }
                    }
                    put("subtasks", subs)

                    val commentsArr = JSONArray()
                    db.rawQuery(
                        "SELECT id, task_id, author_id, body, created_at FROM comments WHERE task_id = ? ORDER BY created_at ASC",
                        arrayOf(taskId),
                    ).use { cc ->
                        while (cc.moveToNext()) {
                            val cid = cc.getString(0)
                            val reactions = JSONArray()
                            db.rawQuery(
                                "SELECT id, comment_id, user_id, emoji FROM comment_reactions WHERE comment_id = ?",
                                arrayOf(cid),
                            ).use { rc ->
                                while (rc.moveToNext()) {
                                    reactions.put(
                                        JSONObject().apply {
                                            put("id", rc.getString(0))
                                            put("commentId", rc.getString(1))
                                            put("userId", rc.getString(2))
                                            put("emoji", rc.getString(3))
                                        },
                                    )
                                }
                            }
                            commentsArr.put(
                                JSONObject().apply {
                                    put("id", cid)
                                    put("taskId", cc.getString(1))
                                    put("authorId", cc.getString(2))
                                    put("body", cc.getString(3))
                                    put("createdAt", cc.getString(4))
                                    put("author", userJson(cc.getString(2)) ?: JSONObject.NULL)
                                    put("reactions", reactions)
                                },
                            )
                        }
                    }
                    put("comments", commentsArr)

                    val attArr = JSONArray()
                    db.rawQuery(
                        "SELECT id, workspace_id, uploader_id, file_name, mime_type, size_bytes, created_at FROM attachments WHERE task_id = ? ORDER BY created_at DESC",
                        arrayOf(taskId),
                    ).use { atc ->
                        while (atc.moveToNext()) {
                            attArr.put(
                                JSONObject().apply {
                                    put("id", atc.getString(0))
                                    put("workspaceId", atc.getString(1))
                                    put("uploaderId", atc.getString(2))
                                    put("fileName", atc.getString(3))
                                    put("mimeType", atc.getString(4))
                                    put("sizeBytes", atc.getInt(5))
                                    put("createdAt", atc.getString(6))
                                },
                            )
                        }
                    }
                    put("attachments", attArr)

                    val actArr = JSONArray()
                    db.rawQuery(
                        "SELECT id, action, created_at, actor_id FROM activities WHERE task_id = ? ORDER BY created_at DESC LIMIT 20",
                        arrayOf(taskId),
                    ).use { ac ->
                        while (ac.moveToNext()) {
                            actArr.put(
                                JSONObject().apply {
                                    put("id", ac.getString(0))
                                    put("action", ac.getString(1))
                                    put("createdAt", ac.getString(2))
                                    put("actor", userJson(ac.getString(3)) ?: JSONObject.NULL)
                                },
                            )
                        }
                    }
                    put("activity", actArr)
                }
            }
        }
    }

    fun recordActivity(workspaceId: String, projectId: String?, taskId: String?, actorId: String, action: String) {
        val cv = ContentValues().apply {
            put("id", LocalCrypto.uuid())
            put("workspace_id", workspaceId)
            put("project_id", projectId)
            put("task_id", taskId)
            put("actor_id", actorId)
            put("action", action)
            put("created_at", LocalCrypto.isoNow())
        }
        db.insert("activities", null, cv)
    }

    fun createNotification(
        userId: String,
        workspaceId: String?,
        type: String,
        title: String,
        body: String,
        entityType: String?,
        entityId: String?,
    ) {
        val cv = ContentValues().apply {
            put("id", LocalCrypto.uuid())
            put("user_id", userId)
            put("workspace_id", workspaceId)
            put("type", type)
            put("title", title)
            put("body", body)
            put("entity_type", entityType)
            put("entity_id", entityId)
            put("is_read", 0)
            put("created_at", LocalCrypto.isoNow())
        }
        db.insert("notifications", null, cv)
        socketManager?.emitLocal(RealtimeEvent.NotificationReceived(title, body))
    }

    fun emitTaskUpdated(projectId: String) {
        socketManager?.emitLocal(RealtimeEvent.TaskUpdated(projectId))
    }

    fun emitCommentAdded(taskId: String) {
        socketManager?.emitLocal(RealtimeEvent.CommentAdded(taskId))
    }

    fun emitChatMessage(conversationId: String, senderName: String, body: String) {
        socketManager?.emitLocal(RealtimeEvent.ChatMessageReceived(conversationId, senderName, body))
    }

    fun scalarInt(sql: String, args: Array<String>): Int {
        db.rawQuery(sql, args).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun saveUploadedFile(workspaceId: String, taskId: String?, userId: String, part: MultipartBody.Part): LocalResponse {
        val disposition = part.headers?.get("Content-Disposition").orEmpty()
        val fileName = Regex("""filename="([^"]+)"""").find(disposition)?.groupValues?.get(1) ?: "upload.bin"
        val mimeType = part.body.contentType()?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream"
        val allowed = setOf(
            "image/png", "image/jpeg", "image/webp", "image/gif",
            "application/pdf", "text/plain", "text/csv",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        if (!allowed.contains(mimeType.lowercase(Locale.US))) {
            return envelopeErr(400, "UNSUPPORTED_FILE_TYPE", "Unsupported attachment type: $mimeType")
        }
        val buf = Buffer()
        part.body.writeTo(buf)
        val bytes = buf.readByteArray()
        if (bytes.size > 15 * 1024 * 1024) {
            return envelopeErr(400, "FILE_TOO_LARGE", "Attachment exceeds 15 MB limit")
        }

        val dir = File(context.filesDir, "local_attachments").apply { mkdirs() }
        val id = LocalCrypto.uuid()
        val dest = File(dir, "${id}_${fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
        dest.writeBytes(bytes)
        val now = LocalCrypto.isoNow()

        db.insert(
            "attachments",
            null,
            ContentValues().apply {
                put("id", id)
                put("workspace_id", workspaceId)
                put("task_id", taskId)
                put("uploader_id", userId)
                put("file_name", fileName)
                put("mime_type", mimeType)
                put("size_bytes", bytes.size)
                put("local_path", dest.absolutePath)
                put("created_at", now)
            },
        )
        recordActivity(workspaceId, null, taskId, userId, "Uploaded attachment $fileName")
        return LocalResponse(
            201,
            envelopeOk(
                JSONObject().apply {
                    put("id", id)
                    put("workspaceId", workspaceId)
                    put("uploaderId", userId)
                    put("fileName", fileName)
                    put("mimeType", mimeType)
                    put("sizeBytes", bytes.size)
                    put("createdAt", now)
                },
            ),
        )
    }

    private fun Cursor.optStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
}
