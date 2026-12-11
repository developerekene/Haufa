package com.devekene.haufa.data.model

enum class ChatType { DIRECT, GROUP }
enum class MessageType { TEXT, IMAGE, CALL, SYSTEM }
enum class DeliveryStatus { SENT, DELIVERED, READ }
enum class CallType { VOICE, VIDEO }
enum class CallStatus { RINGING, CONNECTED, ENDED, MISSED, DECLINED }

data class UserProfile(
    val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String? = null,
    val about: String = "Hey there! I am using Haufa.",
    val avatarSeed: String = "blue",
    val publicKeyBase64: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class ContactItem(
    val id: String = "",
    val ownerId: String = "",
    val contactUid: String = "",
    val displayName: String = "",
    val phoneNumber: String? = null,
    val about: String = "",
    val publicKeyBase64: String = "",
    val verifiedSecurityCode: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class ChatRoom(
    val id: String = "",
    val chatType: String = ChatType.DIRECT.name,
    val title: String = "",
    val description: String = "",
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberPublicKeys: Map<String, String> = emptyMap(),
    val lastMessagePreview: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageType: String = MessageType.TEXT.name,
    val isPinned: Boolean = false,
    val isMuted: Boolean = false,
    val isArchived: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class ChatMessage(
    val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val messageType: String = MessageType.TEXT.name,
    val ciphertext: String = "",
    val iv: String = "",
    val encryptedKeys: Map<String, String> = emptyMap(),
    val mediaBase64: String? = null,
    val mediaIv: String? = null,
    val mediaMimeType: String? = null,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val deliveryStatus: String = DeliveryStatus.READ.name,
    val edited: Boolean = false,
    val deletedForAll: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
)

data class StatusUpdate(
    val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val caption: String = "",
    val backgroundColorHex: String = "#0A3D91",
    val imageBase64: String? = null,
    val createdAtMillis: Long = 0L
)

data class CallRecord(
    val id: String = "",
    val callerId: String = "",
    val callerName: String = "",
    val calleeId: String = "",
    val calleeName: String = "",
    val callType: String = CallType.VOICE.name,
    val status: String = CallStatus.CONNECTED.name,
    val safetyNumber: String = "",
    val durationSeconds: Long = 0L,
    val createdAtMillis: Long = 0L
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
    val timestampMillis: Long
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
