package com.devekene.haufa.data.local

import com.devekene.haufa.crypto.E2ECryptoManager
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatMessage
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.ContactItem
import com.devekene.haufa.data.model.DeliveryStatus
import com.devekene.haufa.data.model.MessageType
import com.devekene.haufa.data.model.StatusUpdate
import com.devekene.haufa.data.model.UserProfile
import com.devekene.haufa.crypto.Base64Codec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class HaufaRepository(
    private val dao: HaufaDao,
    val cryptoManager: E2ECryptoManager = E2ECryptoManager()
) {

    fun observeMyProfile(userId: String): Flow<UserProfile?> =
        dao.observeProfile(userId).map { it?.toModel() }

    suspend fun createOrEnsureProfile(
        userId: String,
        displayName: String,
        phoneNumber: String?,
        about: String,
        publicKeyBase64: String
    ): UserProfile {
        val now = System.currentTimeMillis()
        val existing = dao.getProfile(userId)
        val cleanName = displayName.trim().ifBlank { existing?.displayName ?: "Haufa User" }
        val cleanAbout = about.trim().ifBlank { existing?.about ?: "Hey there! I am using Haufa." }
        val cleanPhone = phoneNumber?.trim()?.takeIf { it.isNotBlank() } ?: existing?.phoneNumber
        val entity = LocalProfileEntity(
            userId = userId,
            displayName = cleanName,
            phoneNumber = cleanPhone,
            about = cleanAbout,
            avatarSeed = existing?.avatarSeed ?: "blue",
            publicKeyBase64 = publicKeyBase64.ifBlank { existing?.publicKeyBase64.orEmpty() },
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now
        )
        dao.upsertProfile(entity)
        return entity.toModel()
    }

    suspend fun updateProfile(
        userId: String,
        displayName: String,
        about: String,
        phoneNumber: String?
    ): Result<Unit> = runCatching {
        val existing = dao.getProfile(userId)
        val now = System.currentTimeMillis()
        dao.upsertProfile(
            LocalProfileEntity(
                userId = userId,
                displayName = displayName.trim().ifBlank { "Haufa User" },
                phoneNumber = phoneNumber?.trim()?.takeIf { it.isNotBlank() },
                about = about.trim().ifBlank { "Hey there! I am using Haufa." },
                avatarSeed = existing?.avatarSeed ?: "blue",
                publicKeyBase64 = existing?.publicKeyBase64.orEmpty(),
                createdAtMillis = existing?.createdAtMillis ?: now,
                updatedAtMillis = now
            )
        )
    }

    fun observeContacts(ownerUid: String): Flow<List<ContactItem>> =
        dao.observeContacts(ownerUid).map { list -> list.map { it.toModel() } }

    suspend fun addLocalContact(
        ownerUid: String,
        displayName: String,
        phoneNumber: String?,
        about: String
    ): Result<ContactItem> = runCatching {
        val cleanName = displayName.trim()
        require(cleanName.isNotBlank()) { "Please enter a contact name" }
        val contactUid = "contact_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val contactKeys = cryptoManager.generateIdentityKeyPair()
        val now = System.currentTimeMillis()
        val entity = LocalContactEntity(
            id = contactId(ownerUid, contactUid),
            ownerUid = ownerUid,
            contactUid = contactUid,
            displayName = cleanName,
            phoneNumber = phoneNumber?.trim()?.takeIf { it.isNotBlank() },
            about = about.trim().ifBlank { "Available" },
            publicKeyBase64 = contactKeys.publicKeyBase64,
            verifiedSecurityCode = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertContact(entity)
        entity.toModel()
    }

    suspend fun deleteContact(ownerUid: String, contactUid: String): Result<Unit> = runCatching {
        dao.deleteContact(contactId(ownerUid, contactUid))
    }

    suspend fun markContactVerified(
        ownerUid: String,
        contactUid: String,
        verified: Boolean
    ): Result<Unit> = runCatching {
        val existing = dao.getContact(contactId(ownerUid, contactUid))
            ?: error("Contact not found")
        dao.upsertContact(
            existing.copy(
                verifiedSecurityCode = verified,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    fun observeChats(ownerUid: String): Flow<List<ChatRoom>> =
        dao.observeChats(ownerUid).map { list -> list.map { it.toModel() } }

    fun observeChat(chatId: String): Flow<ChatRoom?> =
        dao.observeChat(chatId).map { it?.toModel() }

    suspend fun openOrCreateDirectChat(
        ownerProfile: UserProfile,
        peerUid: String,
        peerName: String,
        peerPublicKey: String
    ): Result<String> = runCatching {
        val chatId = "dm_${listOf(ownerProfile.userId, peerUid).sorted().joinToString("_")}"
        val existing = dao.getChat(chatId)
        val resolvedPeerKey = peerPublicKey.ifBlank {
            cryptoManager.generateIdentityKeyPair().publicKeyBase64
        }
        val now = System.currentTimeMillis()
        if (existing != null) {
            val updatedKeys = existing.memberPublicKeys.toMutableMap().apply {
                put(ownerProfile.userId, ownerProfile.publicKeyBase64)
                put(peerUid, resolvedPeerKey)
            }
            val updatedNames = existing.memberNames.toMutableMap().apply {
                put(ownerProfile.userId, ownerProfile.displayName)
                put(peerUid, peerName)
            }
            dao.upsertChat(
                existing.copy(
                    memberNames = updatedNames,
                    memberPublicKeys = updatedKeys
                )
            )
            return@runCatching chatId
        }
        val chat = LocalChatEntity(
            id = chatId,
            ownerUid = ownerProfile.userId,
            chatType = ChatType.DIRECT.name,
            title = peerName.ifBlank { "Private Chat" },
            description = "",
            createdBy = ownerProfile.userId,
            memberUids = listOf(ownerProfile.userId, peerUid),
            memberNames = mapOf(
                ownerProfile.userId to ownerProfile.displayName,
                peerUid to peerName.ifBlank { "Haufa Contact" }
            ),
            memberPublicKeys = mapOf(
                ownerProfile.userId to ownerProfile.publicKeyBase64,
                peerUid to resolvedPeerKey
            ),
            lastMessagePreview = "Tap to start chatting",
            lastMessageType = MessageType.SYSTEM.name,
            lastMessageSenderId = "",
            isPinned = false,
            isMuted = false,
            isArchived = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertChat(chat)
        chatId
    }

    suspend fun createGroupChat(
        ownerProfile: UserProfile,
        title: String,
        description: String,
        members: List<ContactItem>
    ): Result<String> = runCatching {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotBlank()) { "Please enter a group name" }
        val now = System.currentTimeMillis()
        val chatId = "grp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val memberUids = (listOf(ownerProfile.userId) + members.map { it.contactUid }).distinct()
        val memberNames = buildMap {
            put(ownerProfile.userId, ownerProfile.displayName)
            members.forEach { put(it.contactUid, it.displayName) }
        }
        val memberKeys = buildMap {
            put(ownerProfile.userId, ownerProfile.publicKeyBase64)
            members.forEach {
                val pub = it.publicKeyBase64.ifBlank { cryptoManager.generateIdentityKeyPair().publicKeyBase64 }
                put(it.contactUid, pub)
            }
        }
        val entity = LocalChatEntity(
            id = chatId,
            ownerUid = ownerProfile.userId,
            chatType = ChatType.GROUP.name,
            title = cleanTitle,
            description = description.trim(),
            createdBy = ownerProfile.userId,
            memberUids = memberUids,
            memberNames = memberNames,
            memberPublicKeys = memberKeys,
            lastMessagePreview = "Group created",
            lastMessageType = MessageType.SYSTEM.name,
            lastMessageSenderId = ownerProfile.userId,
            isPinned = false,
            isMuted = false,
            isArchived = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertChat(entity)
        chatId
    }

    suspend fun toggleChatPreference(
        chat: ChatRoom,
        togglePin: Boolean = false,
        toggleMute: Boolean = false,
        toggleArchive: Boolean = false
    ): Result<Unit> = runCatching {
        val existing = dao.getChat(chat.id) ?: return@runCatching
        dao.upsertChat(
            existing.copy(
                isPinned = if (togglePin) !existing.isPinned else existing.isPinned,
                isMuted = if (toggleMute) !existing.isMuted else existing.isMuted,
                isArchived = if (toggleArchive) !existing.isArchived else existing.isArchived
            )
        )
    }

    suspend fun deleteChat(chatId: String): Result<Unit> = runCatching {
        dao.deleteMessagesForChat(chatId)
        dao.deleteChat(chatId)
    }

    fun observeMessages(chatId: String, ownerUid: String): Flow<List<ChatMessage>> =
        dao.observeMessages(chatId, ownerUid).map { list -> list.map { it.toModel() } }

    suspend fun sendEncryptedTextMessage(
        ownerUid: String,
        chat: ChatRoom,
        senderName: String,
        identityKeyPair: IdentityKeyPair,
        plaintext: String,
        replyToMessageId: String? = null,
        replyToPreview: String? = null
    ): Result<Unit> = runCatching {
        val cleanText = plaintext.trim()
        require(cleanText.isNotBlank()) { "Cannot send an empty message" }
        val keysMap = chat.memberPublicKeys.toMutableMap().apply {
            put(ownerUid, identityKeyPair.publicKeyBase64)
        }
        val payload = cryptoManager.encryptForMembers(
            plaintext = cleanText,
            myUid = ownerUid,
            myPrivateKeyBase64 = identityKeyPair.privateKeyBase64,
            memberPublicKeys = keysMap
        )
        val now = System.currentTimeMillis()
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val msgEntity = LocalMessageEntity(
            id = msgId,
            chatId = chat.id,
            ownerUid = ownerUid,
            senderId = ownerUid,
            senderName = senderName,
            messageType = MessageType.TEXT.name,
            ciphertext = payload.ciphertextBase64,
            iv = payload.ivBase64,
            encryptedKeys = payload.encryptedKeys,
            mediaBase64 = null,
            mediaIv = null,
            mediaMimeType = null,
            replyToMessageId = replyToMessageId,
            replyToPreview = replyToPreview,
            deliveryStatus = DeliveryStatus.READ.name,
            edited = false,
            deletedForAll = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertMessage(msgEntity)
        val existingChat = dao.getChat(chat.id)
        if (existingChat != null) {
            dao.upsertChat(
                existingChat.copy(
                    memberPublicKeys = keysMap,
                    lastMessagePreview = cleanText.take(80),
                    lastMessageType = MessageType.TEXT.name,
                    lastMessageSenderId = ownerUid,
                    updatedAtMillis = now
                )
            )
        }
    }

    suspend fun sendEncryptedImageMessage(
        ownerUid: String,
        chat: ChatRoom,
        senderName: String,
        identityKeyPair: IdentityKeyPair,
        caption: String,
        jpegBytes: ByteArray
    ): Result<Unit> = runCatching {
        val cleanCaption = caption.trim().ifBlank { "Photo" }
        val keysMap = chat.memberPublicKeys.toMutableMap().apply {
            put(ownerUid, identityKeyPair.publicKeyBase64)
        }
        val (textPayload, mediaPayload) = cryptoManager.encryptMessageWithMedia(
            plaintext = cleanCaption,
            mediaBytes = jpegBytes,
            myUid = ownerUid,
            myPrivateKeyBase64 = identityKeyPair.privateKeyBase64,
            memberPublicKeys = keysMap
        )
        val now = System.currentTimeMillis()
        val msgId = "img_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val msgEntity = LocalMessageEntity(
            id = msgId,
            chatId = chat.id,
            ownerUid = ownerUid,
            senderId = ownerUid,
            senderName = senderName,
            messageType = MessageType.IMAGE.name,
            ciphertext = textPayload.ciphertextBase64,
            iv = textPayload.ivBase64,
            encryptedKeys = textPayload.encryptedKeys,
            mediaBase64 = mediaPayload.cipherMediaBase64,
            mediaIv = mediaPayload.mediaIvBase64,
            mediaMimeType = "image/jpeg",
            replyToMessageId = null,
            replyToPreview = null,
            deliveryStatus = DeliveryStatus.READ.name,
            edited = false,
            deletedForAll = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertMessage(msgEntity)
        val existingChat = dao.getChat(chat.id)
        if (existingChat != null) {
            dao.upsertChat(
                existingChat.copy(
                    memberPublicKeys = keysMap,
                    lastMessagePreview = "Photo: $cleanCaption".take(80),
                    lastMessageType = MessageType.IMAGE.name,
                    lastMessageSenderId = ownerUid,
                    updatedAtMillis = now
                )
            )
        }
    }

    suspend fun deleteMessageForEveryone(
        ownerUid: String,
        chat: ChatRoom,
        messageId: String
    ): Result<Unit> = runCatching {
        val existing = dao.getMessage(messageId) ?: return@runCatching
        val now = System.currentTimeMillis()
        dao.upsertMessage(
            existing.copy(
                deletedForAll = true,
                mediaBase64 = null,
                mediaIv = null,
                updatedAtMillis = now
            )
        )
        val existingChat = dao.getChat(chat.id)
        if (existingChat != null && existingChat.lastMessageSenderId == ownerUid) {
            dao.upsertChat(
                existingChat.copy(
                    lastMessagePreview = "Message deleted",
                    updatedAtMillis = now
                )
            )
        }
    }

    fun observeStatuses(ownerUid: String): Flow<List<StatusUpdate>> =
        dao.observeStatuses(ownerUid).map { list -> list.map { it.toModel() } }

    suspend fun postStatusUpdate(
        ownerUid: String,
        userName: String,
        caption: String,
        bgHex: String,
        imageBytes: ByteArray?
    ): Result<Unit> = runCatching {
        val now = System.currentTimeMillis()
        val entity = LocalStatusEntity(
            id = "status_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            ownerUid = ownerUid,
            userId = ownerUid,
            userName = userName.ifBlank { "Haufa User" },
            caption = caption.trim(),
            backgroundColorHex = bgHex,
            imageBase64 = imageBytes?.let { Base64Codec.encode(it) },
            createdAtMillis = now
        )
        dao.upsertStatus(entity)
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> = runCatching {
        dao.deleteStatus(statusId)
    }

    fun observeCalls(ownerUid: String): Flow<List<CallRecord>> =
        dao.observeCalls(ownerUid).map { list -> list.map { it.toModel() } }

    suspend fun startCall(
        ownerProfile: UserProfile,
        calleeUid: String,
        calleeName: String,
        calleePublicKey: String,
        callType: CallType
    ): Result<CallRecord> = runCatching {
        val now = System.currentTimeMillis()
        val safetyCode = if (ownerProfile.publicKeyBase64.isNotBlank() && calleePublicKey.isNotBlank()) {
            cryptoManager.computeSafetyNumber(ownerProfile.publicKeyBase64, calleePublicKey)
        } else {
            "Private Call"
        }
        val entity = LocalCallEntity(
            id = "call_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            ownerUid = ownerProfile.userId,
            callerId = ownerProfile.userId,
            callerName = ownerProfile.displayName,
            calleeId = calleeUid,
            calleeName = calleeName.ifBlank { "Haufa Contact" },
            callType = callType.name,
            status = CallStatus.CONNECTED.name,
            safetyNumber = safetyCode,
            durationSeconds = 0L,
            createdAtMillis = now
        )
        dao.upsertCall(entity)
        entity.toModel()
    }

    suspend fun updateCallStatus(
        callId: String,
        status: CallStatus,
        durationSeconds: Long = 0L
    ): Result<Unit> = runCatching {
        val existing = dao.getCall(callId) ?: return@runCatching
        dao.upsertCall(
            existing.copy(
                status = status.name,
                durationSeconds = durationSeconds
            )
        )
    }

    private fun contactId(ownerUid: String, contactUid: String) = "${ownerUid}__$contactUid"
}

private fun LocalProfileEntity.toModel() = UserProfile(
    id = userId,
    userId = userId,
    displayName = displayName,
    phoneNumber = phoneNumber,
    about = about,
    avatarSeed = avatarSeed,
    publicKeyBase64 = publicKeyBase64,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun LocalContactEntity.toModel() = ContactItem(
    id = id,
    ownerId = ownerUid,
    contactUid = contactUid,
    displayName = displayName,
    phoneNumber = phoneNumber,
    about = about,
    publicKeyBase64 = publicKeyBase64,
    verifiedSecurityCode = verifiedSecurityCode,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun LocalChatEntity.toModel() = ChatRoom(
    id = id,
    chatType = chatType,
    title = title,
    description = description,
    createdBy = createdBy,
    memberUids = memberUids,
    memberNames = memberNames,
    memberPublicKeys = memberPublicKeys,
    lastMessagePreview = lastMessagePreview,
    lastMessageSenderId = lastMessageSenderId,
    lastMessageType = lastMessageType,
    isPinned = isPinned,
    isMuted = isMuted,
    isArchived = isArchived,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun LocalMessageEntity.toModel() = ChatMessage(
    id = id,
    chatId = chatId,
    senderId = senderId,
    senderName = senderName,
    messageType = messageType,
    ciphertext = ciphertext,
    iv = iv,
    encryptedKeys = encryptedKeys,
    mediaBase64 = mediaBase64,
    mediaIv = mediaIv,
    mediaMimeType = mediaMimeType,
    replyToMessageId = replyToMessageId,
    replyToPreview = replyToPreview,
    deliveryStatus = deliveryStatus,
    edited = edited,
    deletedForAll = deletedForAll,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

private fun LocalStatusEntity.toModel() = StatusUpdate(
    id = id,
    userId = userId,
    userName = userName,
    caption = caption,
    backgroundColorHex = backgroundColorHex,
    imageBase64 = imageBase64,
    createdAtMillis = createdAtMillis
)

private fun LocalCallEntity.toModel() = CallRecord(
    id = id,
    callerId = callerId,
    callerName = callerName,
    calleeId = calleeId,
    calleeName = calleeName,
    callType = callType,
    status = status,
    safetyNumber = safetyNumber,
    durationSeconds = durationSeconds,
    createdAtMillis = createdAtMillis
)
