package com.devekene.haufa.notifications

import android.util.Log
import com.devekene.haufa.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class HaufaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed")
        runCatching {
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
        val data = message.data
        val title = message.notification?.title ?: data["senderName"] ?: "Haufa"
        val body = message.notification?.body ?: data["preview"] ?: "New encrypted message"
        val chatId = data["chatId"] ?: ""
        val type = data["type"] ?: "MESSAGE"

        if (type == "CALL") {
            HaufaNotificationHelper.showIncomingCallNotification(
                context = applicationContext,
                notificationId = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
                callerName = title,
                callType = data["callType"] ?: "Voice"
            )
        } else {
            HaufaNotificationHelper.showMessageNotification(
                context = applicationContext,
                notificationId = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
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
