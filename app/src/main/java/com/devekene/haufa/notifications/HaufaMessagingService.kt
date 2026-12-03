package com.devekene.haufa.notifications

import android.util.Log
import com.devekene.haufa.R
import com.devekene.haufa.data.local.PreferencesManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

class HaufaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed")
        runCatching {
            if (FirebaseApp.getApps(applicationContext).isEmpty()) return
            val uid = Firebase.auth.currentUser?.uid ?: return
            val dbId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "fcmToken" to token,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val notificationsEnabled = runCatching {
            runBlocking { PreferencesManager(applicationContext).isNotificationsEnabled() }
        }.getOrDefault(true)
        if (!notificationsEnabled) return

        val data = message.data
        val title = message.notification?.title ?: data["senderName"] ?: data["title"] ?: "Haufa"
        val body = message.notification?.body ?: data["preview"] ?: data["body"] ?: "New message"
        val chatId = data["chatId"].orEmpty()
        val callId = data["callId"].orEmpty()
        val type = data["type"] ?: "MESSAGE"

        if (type.equals("CALL", ignoreCase = true)) {
            val notifId = if (callId.isNotBlank()) callId.hashCode() else (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
            HaufaNotificationHelper.showIncomingCallNotification(
                context = applicationContext,
                notificationId = notifId,
                callerName = title,
                callType = data["callType"] ?: "Voice",
                callId = callId
            )
        } else {
            // Avoid interrupting if the user is actively viewing this exact chat in the foreground
            val viewingThisChat = ActiveChatTracker.isAppInForeground &&
                chatId.isNotBlank() &&
                ActiveChatTracker.activeChatId == chatId
            if (viewingThisChat) return

            val notifId = if (chatId.isNotBlank()) chatId.hashCode() else (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
            HaufaNotificationHelper.showMessageNotification(
                context = applicationContext,
                notificationId = notifId,
                senderName = title,
                messagePreview = body,
                chatId = chatId
            )
        }
    }

    companion object {
        private const val TAG = "HaufaFCM"
    }
}
