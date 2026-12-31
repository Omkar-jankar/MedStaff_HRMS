package com.example.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.core.AppConfig
import com.example.models.NotificationConstants
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Phase 27 compatible FCM service.
 *
 * IMPORTANT (Firebase Spark Free limitation):
 * - Remote / scheduled push delivery requires a trusted backend server (e.g. Cloud Functions
 *   on Blaze or external backend with Admin SDK) which is currently `NOT_CONFIGURED`.
 * - No server credentials are stored in Android code.
 * - In-app notifications operate independently via Firestore + Room offline caching.
 */
class MedStaffMessagingService : FirebaseMessagingService() {

    override fun onCreate() {
        super.onCreate()
        ensureDefaultChannel()
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Remote push backend is NOT_CONFIGURED on Spark Free; do not log raw token or expose secrets.
        Log.i(TAG, "FCM token refreshed (remote push backend=${NotificationConstants.PUSH_BACKEND_STATUS})")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: return
        val body = message.notification?.body ?: message.data["body"] ?: return
        showLocalAlertIfPermitted(title, body, message.messageId?.hashCode() ?: (System.currentTimeMillis().toInt()))
    }

    private fun showLocalAlertIfPermitted(title: String, body: String, notificationId: Int) {
        ensureDefaultChannel()
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val builder = NotificationCompat.Builder(this, AppConfig.FCM_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.take(120))
            .setContentText(body.take(500))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(500)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
        runCatching { manager.notify(notificationId, builder.build()) }
    }

    private fun ensureDefaultChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                AppConfig.FCM_CHANNEL_ID,
                "Hospital HRMS Alerts",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "In-app and push alerts for announcements, attendance, leave, payroll, and HR updates"
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "MedStaffFCM"
        const val PUSH_STATUS: String = NotificationConstants.PUSH_BACKEND_STATUS
    }
}
