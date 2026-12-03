package com.devekene.haufa.notifications

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.devekene.haufa.R
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatType
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager background sync that checks Firestore for incoming calls and messages
 * even when the user has closed or backgrounded Haufa.
 */
class HaufaBackgroundSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (ActiveChatTracker.isAppInForeground) return Result.success()
        if (FirebaseApp.getApps(applicationContext).isEmpty()) return Result.success()

        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank()) return Result.success()

        val prefs = PreferencesManager(applicationContext)
        if (!prefs.isNotificationsEnabled()) return Result.success()
        if (!HaufaNotificationHelper.hasNotificationPermission(applicationContext)) return Result.success()

        return runCatching {
            val dbId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)

            // 1. Check incoming ringing calls for this user
            val notifiedCalls = prefs.getNotifiedCallIds(uid)
            val callsSnap = db.collection("calls")
                .whereArrayContains("participantUids", uid)
                .get()
                .await()
            val incomingCalls = callsSnap.toObjects(CallRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.calleeId == uid && it.status == CallStatus.RINGING.name && it.id.isNotBlank() }

            for (call in incomingCalls) {
                if (call.id !in notifiedCalls) {
                    HaufaNotificationHelper.showIncomingCallNotification(
                        context = applicationContext,
                        notificationId = call.id.hashCode(),
                        callerName = call.callerName,
                        callType = call.callType,
                        callId = call.id
                    )
                    prefs.markCallNotified(uid, call.id)
                }
            }

            // 2. Check chats with newer messages from another user
            val lastNotifiedMs = prefs.getLastNotifiedMessageMs(uid)
            var newestSeenMs = lastNotifiedMs
            val chatsSnap = db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val chats = chatsSnap.toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            for (chat in chats) {
                if (uid in chat.mutedBy) continue
                val msgMs = (chat.updatedAt ?: chat.createdAt)?.toDate()?.time ?: 0L
                if (msgMs > lastNotifiedMs && chat.lastMessageSenderId.isNotBlank() && chat.lastMessageSenderId != uid) {
                    val senderTitle = if (chat.chatType == ChatType.GROUP.name) {
                        chat.title.ifBlank { "Group Chat" }
                    } else {
                        chat.memberNames[chat.lastMessageSenderId] ?: chat.title.ifBlank { "Haufa" }
                    }
                    HaufaNotificationHelper.showMessageNotification(
                        context = applicationContext,
                        notificationId = chat.id.hashCode(),
                        senderName = senderTitle,
                        messagePreview = chat.lastMessagePreview.ifBlank { "New message" },
                        chatId = chat.id
                    )
                    if (msgMs > newestSeenMs) newestSeenMs = msgMs
                }
            }
            if (newestSeenMs > lastNotifiedMs) {
                prefs.setLastNotifiedMessageMs(uid, newestSeenMs)
            }
            Result.success()
        }.getOrElse { e ->
            Log.w(TAG, "Background notification check deferred: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "HaufaBgSync"
        private const val WORK_NAME = "haufa_background_notification_sync"

        fun schedule(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<HaufaBackgroundSyncWorker>(
                    15, TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
