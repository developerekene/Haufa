package com.devekene.haufa.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ChatType { DIRECT, GROUP }
enum class MessageType { TEXT, IMAGE, CALL, SYSTEM }
enum class DeliveryStatus { SENT, DELIVERED, READ }
enum class CallType { VOICE, VIDEO }
enum class CallStatus { RINGING, CONNECTED, ENDED, MISSED, DECLINED }

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String? = null,
    val email: String? = null,
    val about: String = "Hey there! I am using Haufa.",
    val avatarSeed: String = "blue",
    val fcmToken: String? = null,
    val publicKeyBase64: String = "",
    val online: Boolean = true,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val about: String = "Hey there! I am using Haufa.",
    val avatarSeed: String = "blue",
    val publicKeyBase64: String = "",
    val online: Boolean = true,
    val discoverable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ContactItem(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val contactUid: String = "",
    val displayName: String = "",
    val phoneNumber: String? = null,
    val about: String = "",
    val publicKeyBase64: String = "",
    val verifiedSecurityCode: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val chatType: String = ChatType.DIRECT.name,
    val title: String = "",
    val description: String = "",
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberPublicKeys: Map<String, String> = emptyMap(),
    val lastMessagePreview: String = "",
    val lastMessageCiphertext: String = "",
    val lastMessageIv: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageType: String = MessageType.TEXT.name,
    val pinnedBy: List<String> = emptyList(),
    val mutedBy: List<String> = emptyList(),
    val archivedBy: List<String> = emptyList(),
    val encryptionEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = MessageType.TEXT.name,
    val ciphertext: String = "",
    val iv: String = "",
    val encryptedKeys: Map<String, String> = emptyMap(),
    val mediaBase64: String? = null,
    val mediaIv: String? = null,
    val mediaMimeType: String? = null,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val deliveryStatus: String = DeliveryStatus.SENT.name,
    val readBy: List<String> = emptyList(),
    val edited: Boolean = false,
    val deletedForAll: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusUpdate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val caption: String = "",
    val backgroundColorHex: String = "#0A3D91",
    val imageBase64: String? = null,
    val viewerUids: List<String> = emptyList(),
    val visibleToUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallRecord(
    @DocumentId val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val participantUids: List<String> = emptyList(),
    val callType: String = CallType.VOICE.name,
    val status: String = CallStatus.RINGING.name,
    val safetyNumber: String = "",
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DecryptedMessageUi(
    val id: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val messageType: MessageType,
    val text: String,
    val ciphertextPreview: String,
    val mediaBytes: ByteArray?,
    val replyToMessageId: String?,
    val replyToPreview: String?,
    val deliveryStatus: DeliveryStatus,
    val edited: Boolean,
    val deletedForAll: Boolean,
    val timestampMillis: Long,
    val pendingSync: Boolean = false
)

data class ChatSummaryUi(
    val chat: ChatRoom,
    val displayTitle: String,
    val decryptedLastMessage: String,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val isArchived: Boolean,
    val updatedAtMillis: Long
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
