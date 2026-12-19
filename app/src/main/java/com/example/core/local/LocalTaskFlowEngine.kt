package com.example.core.local

import android.content.Context
import com.example.core.network.SocketManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject

class LocalTaskFlowEngine(
    context: Context,
    socketManager: SocketManager? = null,
) {
    private val dbHelper = LocalEngineDb(context.applicationContext)
    private val db get() = dbHelper.writableDatabase
    private val helper = LocalDomainHelper(context.applicationContext, db, socketManager)
    private val authWorkspaceHandler = LocalAuthWorkspaceHandler(db, helper)
    private val domainHandler = LocalProjectChatAnalyticsHandler(db, helper)
    private val lock = Any()

    fun handle(request: Request): Response = synchronized(lock) {
        val segments = request.url.pathSegments.filter { it.isNotBlank() }
        val method = request.method.uppercase()
        val query = buildMap<String, String> {
            for (name in request.url.queryParameterNames) {
                request.url.queryParameter(name)?.let { put(name, it) }
            }
        }

        val bearerToken = request.header("Authorization")
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.removePrefix("Bearer ")
            ?.trim()

        val authUserId = bearerToken?.let { tok ->
            db.rawQuery(
                "SELECT user_id FROM sessions WHERE access_token = ? AND revoked = 0",
                arrayOf(tok),
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }

        val localRes = runCatching {
            if (segments == listOf("health")) {
                return@runCatching LocalResponse(200, helper.envelopeOk(JSONObject().put("status", "ok").put("mode", "on-device")))
            }

            // Multipart attachment upload
            val reqBody = request.body
            if (method == "POST" && segments == listOf("api", "v1", "attachments", "upload") && reqBody is MultipartBody) {
                val uid = authUserId ?: return@runCatching helper.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                var wsId = ""
                var taskId: String? = null
                var filePart: MultipartBody.Part? = null
                for (part in reqBody.parts) {
                    val disp = part.headers?.get("Content-Disposition").orEmpty()
                    when {
                        disp.contains("""name="workspaceId"""") -> {
                            val b = Buffer()
                            part.body.writeTo(b)
                            wsId = b.readUtf8().trim()
                        }
                        disp.contains("""name="taskId"""") -> {
                            val b = Buffer()
                            part.body.writeTo(b)
                            taskId = b.readUtf8().trim().ifBlank { null }
                        }
                        disp.contains("""name="file"""") -> filePart = part
                    }
                }
                if (filePart == null || wsId.isBlank()) {
                    return@runCatching helper.envelopeErr(400, "VALIDATION_ERROR", "Missing file or workspaceId")
                }
                val role = helper.getMemberRole(wsId, uid)
                    ?: return@runCatching helper.envelopeErr(403, "FORBIDDEN", "Not a workspace member")
                if (!helper.canWriteWorkspace(role)) {
                    return@runCatching helper.envelopeErr(403, "FORBIDDEN", "Read-only role")
                }
                return@runCatching helper.saveUploadedFile(wsId, taskId, uid, filePart)
            }

            val jsonBody = readJsonBody(request)
            if (segments.size >= 3 && segments[0] == "api" && segments[1] == "v1") {
                authWorkspaceHandler.handleAuth(method, segments, jsonBody, authUserId, bearerToken)?.let {
                    return@runCatching it
                }
                val uid = authUserId ?: return@runCatching helper.envelopeErr(401, "UNAUTHORIZED", "Authentication required")
                authWorkspaceHandler.handleUsers(method, segments, jsonBody, uid)?.let { return@runCatching it }
                authWorkspaceHandler.handleWorkspaces(method, segments, jsonBody, uid)?.let { return@runCatching it }
                domainHandler.handle(method, segments, query, jsonBody, uid)?.let { return@runCatching it }
            }

            helper.envelopeErr(404, "NOT_FOUND", "Endpoint not found: /$segments")
        }.getOrElse { err ->
            helper.envelopeErr(500, "INTERNAL_ERROR", err.message ?: "Local engine error")
        }

        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(localRes.code)
            .message(if (localRes.code in 200..299) "OK" else "Error")
            .body(localRes.body.toString().toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun readJsonBody(request: Request): JSONObject {
        val body = request.body ?: return JSONObject()
        val buffer = Buffer()
        body.writeTo(buffer)
        val raw = buffer.readUtf8().trim()
        if (raw.isEmpty()) return JSONObject()
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }
}
