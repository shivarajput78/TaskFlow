package com.example.core.sync

import android.content.Context
import androidx.work.*
import com.example.TaskFlowApplication
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TaskFlowApplication ?: return Result.success()
        val container = app.container
        if (container.tokenStore.getAccessToken() == null) return Result.success()

        val pending = container.database.pendingSyncOpDao().getAllPending()
        if (pending.isEmpty()) return Result.success()

        var anyRetryableFailure = false
        for (op in pending) {
            val payload = runCatching { JSONObject(op.payloadJson) }.getOrNull() ?: continue
            val ok = when (op.opType) {
                "UPDATE_TASK" -> {
                    val body = buildMap<String, Any?> {
                        if (payload.has("status")) put("status", payload.getString("status"))
                        if (payload.has("priority")) put("priority", payload.getString("priority"))
                        if (payload.has("title")) put("title", payload.getString("title"))
                        if (payload.has("version")) put("version", payload.getInt("version"))
                    }
                    val resp = runCatching { container.api.updateTask(op.targetId, body) }.getOrNull()
                    if (resp?.isSuccessful == true) {
                        resp.body()?.data?.let { dto ->
                            container.database.taskDao().upsert(dto.toEntity(pendingSync = false))
                        }
                        true
                    } else if (resp?.code() == 409 || resp?.code() == 404 || resp?.code() == 403) {
                        // Drop unrecoverable/conflicted op after refreshing server state
                        runCatching {
                            container.api.getTask(op.targetId).body()?.data?.let { latest ->
                                container.database.taskDao().upsert(latest.toEntity(pendingSync = false))
                            }
                        }
                        true
                    } else {
                        false
                    }
                }
                else -> true
            }

            if (ok) {
                container.database.pendingSyncOpDao().deleteById(op.id)
            } else {
                container.database.pendingSyncOpDao().recordFailure(op.id, "Sync failed; will retry")
                anyRetryableFailure = true
            }
        }

        return if (anyRetryableFailure) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "taskflow_offline_sync"

        fun enqueue(context: Context) {
            if (!WorkManager.isInitialized()) {
                runCatching {
                    WorkManager.initialize(
                        context.applicationContext,
                        Configuration.Builder().build(),
                    )
                }
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
