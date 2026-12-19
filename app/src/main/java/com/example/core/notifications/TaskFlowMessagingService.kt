package com.example.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.TaskFlowApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TaskFlowMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as? TaskFlowApplication ?: return
        if (app.container.tokenStore.getAccessToken() != null) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    app.container.api.registerDeviceToken(mapOf("token" to token, "platform" to "ANDROID"))
                }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "TaskFlow"
        val body = message.notification?.body ?: message.data["body"] ?: "You have a new update"
        showNotification(applicationContext, title, body)
    }

    companion object {
        const val CHANNEL_ID = "taskflow_updates"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "TaskFlow Collaboration Updates",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Task assignments, mentions, deadlines, and team chat alerts"
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun showNotification(context: Context, title: String, body: String) {
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .build()
            nm.notify(System.currentTimeMillis().toInt(), notif)
        }
    }
}
