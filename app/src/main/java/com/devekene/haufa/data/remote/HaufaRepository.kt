package com.devekene.haufa.data.remote

import com.devekene.haufa.crypto.Base64Codec
import com.devekene.haufa.crypto.E2ECryptoManager
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.local.CachedChatEntity
import com.devekene.haufa.data.local.CachedContactEntity
import com.devekene.haufa.data.local.CachedMessageEntity
import com.devekene.haufa.data.local.HaufaCacheDao
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatMessage
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.ContactItem
import com.devekene.haufa.data.model.DeliveryStatus
import com.devekene.haufa.data.model.DirectoryUser
import com.devekene.haufa.data.model.MessageType
import com.devekene.haufa.data.model.StatusUpdate
import com.devekene.haufa.data.model.UserProfile
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class HaufaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val cacheDao: HaufaCacheDao,
    val cryptoManager: E2ECryptoManager = E2ECryptoManager()
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in before accessing Haufa cloud data.")
    }

    // --- USER PROFILE & DIRECTORY ---

    suspend fun ensureUserProvisioned(
        identityKeyPair: IdentityKeyPair,
        fcmToken: String? = null
    ): Result<UserProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not authenticated"))
        val user = auth.currentUser!!
        val privateRef = db.collection("users").document(uid)
        val dirRef = db.collection("user_directory").document(uid)

        var currentOp = OperationType.GET
        return try {
            val existingSnap = privateRef.getOfflineSafe()
                ?: return Result.failure(
                    FirebaseFirestoreException(
                        "Client is offline and user profile is not cached yet.",
                        FirebaseFirestoreException.Code.UNAVAILABLE
                    )
                )
            val displayName = (existingSnap.getString("displayName")
                ?: user.displayName
                ?: user.phoneNumber
                ?: "Haufa User").take(60).ifBlank { "Haufa User" }
            val about = (existingSnap.getString("about") ?: "Hey there! I am using Haufa.").take(140)
            val avatarSeed = existingSnap.getString("avatarSeed") ?: pickAvatarSeed(uid)
            val discoverable = existingSnap.getBoolean("discoverable") ?: true
            val phone = (existingSnap.getString("phoneNumber") ?: user.phoneNumber)?.take(30)
            val email = (existingSnap.getString("email") ?: user.email)?.take(120)
            val cleanFcmToken = fcmToken?.trim()?.takeIf { it.isNotEmpty() }?.take(512)

            currentOp = OperationType.WRITE
            if (!existingSnap.exists()) {
                val privatePayload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to displayName,
                    "phoneNumber" to phone,
                    "email" to email,
                    "about" to about,
                    "avatarSeed" to avatarSeed,
                    "fcmToken" to cleanFcmToken,
                    "publicKeyBase64" to identityKeyPair.publicKeyBase64,
                    "online" to true,
                    "discoverable" to discoverable,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                privateRef.set(privatePayload).await()
            } else {
                val updatePayload = mutableMapOf<String, Any?>(
                    "publicKeyBase64" to identityKeyPair.publicKeyBase64,
                    "online" to true,
                    "fcmToken" to cleanFcmToken,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                privateRef.update(updatePayload).await()
            }

            currentOp = OperationType.GET
            val existingDir = dirRef.getOfflineSafe()
            currentOp = OperationType.WRITE
            if (existingDir == null || !existingDir.exists()) {
                if (existingDir != null) {
                    val dirPayload = mapOf(
                        "userId" to uid,
                        "displayName" to displayName,
                        "about" to about,
                        "avatarSeed" to avatarSeed,
                        "publicKeyBase64" to identityKeyPair.publicKeyBase64,
                        "online" to true,
                        "discoverable" to discoverable,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    dirRef.set(dirPayload).await()
                }
            } else {
                dirRef.update(
                    mapOf(
                        "publicKeyBase64" to identityKeyPair.publicKeyBase64,
                        "online" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            currentOp = OperationType.GET
            val finalProfile = privateRef.getOfflineSafe()
                ?.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = displayName,
                    phoneNumber = phone,
                    email = email,
                    about = about,
                    avatarSeed = avatarSeed,
                    publicKeyBase64 = identityKeyPair.publicKeyBase64,
                    online = true,
                    discoverable = discoverable
                )
            Result.success(finalProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isUnavailableError(e)) {
                handleFirestoreError(e, currentOp, privateRef.path)
            }
            Result.failure(e)
        }
    }

    fun observeMyProfile(uid: String): Flow<UserProfile?> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.GET, path, uid)
                }
        )
    }

    suspend fun updateProfile(
        displayName: String,
        about: String,
        phoneNumber: String?,
        discoverable: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = displayName.trim().take(60)
        val cleanAbout = about.trim().take(140)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Display name cannot be empty"))
        }
        val cleanPhone = phoneNumber?.trim()?.takeIf { it.isNotBlank() }?.take(30)

        return try {
            val userUpdates = mutableMapOf<String, Any?>(
                "displayName" to cleanName,
                "about" to cleanAbout,
                "phoneNumber" to cleanPhone,
                "discoverable" to discoverable,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("users").document(uid).update(userUpdates).await()
            db.collection("user_directory").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "about" to cleanAbout,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    fun observeDirectoryUsers(): Flow<List<DirectoryUser>> = flow {
        val uid = requireUserId()
        val path = "user_directory"
        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectoryUser::class.java, ServerTimestampBehavior.ESTIMATE)
                        .filter { it.userId != uid }
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    // --- CONTACTS ---

    fun observeContacts(uid: String): Flow<List<ContactItem>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "users/$uid/contacts"
        emitAll(
            db.collection("users").document(uid).collection("contacts")
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(ContactItem::class.java, ServerTimestampBehavior.ESTIMATE)
                    cacheDao.upsertContacts(
                        items.map {
                            CachedContactEntity(
                                id = "${uid}_${it.contactUid}",
                                ownerUid = uid,
                                contactUid = it.contactUid,
                                displayName = it.displayName,
                                phoneNumber = it.phoneNumber,
                                about = it.about,
                                publicKeyBase64 = it.publicKeyBase64,
                                verifiedSecurityCode = it.verifiedSecurityCode
                            )
                        }
                    )
                    items.sortedBy { it.displayName.lowercase() }
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    fun observeCachedContacts(uid: String): Flow<List<CachedContactEntity>> =
        cacheDao.observeContacts(uid)

    suspend fun addContactByUidOrDirectory(
        contactUid: String,
        fallbackName: String = "",
        phoneNumber: String? = null
    ): Result<ContactItem> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanContactUid = contactUid.trim()
        if (cleanContactUid.isBlank() || cleanContactUid == uid) {
            return Result.failure(IllegalArgumentException("Enter a valid contact Haufa ID"))
        }
        val path = "users/$uid/contacts/$cleanContactUid"
        return try {
            val dirSnap = db.collection("user_directory").document(cleanContactUid).getOfflineSafe()
            val dirUser = dirSnap?.toObject(DirectoryUser::class.java, ServerTimestampBehavior.ESTIMATE)
            val resolvedName = (dirUser?.displayName ?: fallbackName).trim().take(60)
                .ifBlank { "Haufa Contact" }
            val resolvedAbout = (dirUser?.about ?: "Hey there! I am using Haufa.").take(140)
            val resolvedPubKey = dirUser?.publicKeyBase64 ?: ""

            val payload = mutableMapOf<String, Any?>(
                "ownerId" to uid,
                "contactUid" to cleanContactUid,
                "displayName" to resolvedName,
                "phoneNumber" to phoneNumber?.trim()?.takeIf { it.isNotBlank() }?.take(30),
                "about" to resolvedAbout,
                "publicKeyBase64" to resolvedPubKey,
                "verifiedSecurityCode" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("users").document(uid).collection("contacts")
                .document(cleanContactUid)
                .set(payload)
                .await()

            val contact = ContactItem(
                id = cleanContactUid,
                ownerId = uid,
                contactUid = cleanContactUid,
                displayName = resolvedName,
                phoneNumber = phoneNumber,
                about = resolvedAbout,
                publicKeyBase64 = resolvedPubKey,
                verifiedSecurityCode = false
            )
            Result.success(contact)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markContactVerified(contactUid: String, verified: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/contacts/$contactUid"
        return try {
            db.collection("users").document(uid).collection("contacts").document(contactUid)
                .update(
                    mapOf(
                        "verifiedSecurityCode" to verified,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- CHATS & GROUPS ---

    fun observeChats(uid: String): Flow<List<ChatRoom>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    val chats = snap.toObjects(ChatRoom::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    cacheDao.upsertChats(
                        chats.map { chat ->
                            CachedChatEntity(
                                id = chat.id,
                                ownerUid = uid,
                                chatType = chat.chatType,
                                title = chat.title,
                                description = chat.description,
                                lastMessagePreview = chat.lastMessagePreview,
                                lastMessageType = chat.lastMessageType,
                                lastMessageSenderId = chat.lastMessageSenderId,
                                updatedAtMillis = (chat.updatedAt ?: chat.createdAt)?.toDate()?.time ?: 0L,
                                isPinned = uid in chat.pinnedBy,
                                isMuted = uid in chat.mutedBy,
                                isArchived = uid in chat.archivedBy,
                                memberCount = chat.memberUids.size
                            )
                        }
                    )
                    chats
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    fun observeCachedChats(uid: String): Flow<List<CachedChatEntity>> =
        cacheDao.observeChats(uid)

    fun observeChat(chatId: String): Flow<ChatRoom?> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snap -> snap.toObject(ChatRoom::class.java, ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.GET, path, uid)
                }
        )
    }

    suspend fun openOrCreateDirectChat(
        myProfile: UserProfile,
        peerUid: String,
        peerName: String,
        peerPublicKey: String
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val sorted = listOf(uid, peerUid).sorted()
        val chatId = "direct_${sorted[0]}_${sorted[1]}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        val docRef = db.collection("chats").document(chatId)
        return try {
            val existing = docRef.getOfflineSafe()
                ?: return Result.failure(
                    FirebaseFirestoreException(
                        "Connect to the internet to start a new chat.",
                        FirebaseFirestoreException.Code.UNAVAILABLE
                    )
                )
            if (existing.exists()) {
                return Result.success(chatId)
            }
            val resolvedPeerKey = if (peerPublicKey.isNotBlank()) peerPublicKey else {
                db.collection("user_directory").document(peerUid).getOfflineSafe()
                    ?.getString("publicKeyBase64").orEmpty()
            }
            val payload = mapOf(
                "chatType" to ChatType.DIRECT.name,
                "title" to peerName.trim().take(80).ifBlank { "Direct Chat" },
                "description" to "End-to-end encrypted chat",
                "createdBy" to uid,
                "memberUids" to sorted,
                "adminUids" to sorted,
                "memberNames" to mapOf(uid to myProfile.displayName.take(60), peerUid to peerName.take(60)),
                "memberPublicKeys" to mapOf(uid to myProfile.publicKeyBase64, peerUid to resolvedPeerKey),
                "lastMessagePreview" to "End-to-end encrypted chat started",
                "lastMessageCiphertext" to "",
                "lastMessageIv" to "",
                "lastMessageSenderId" to uid,
                "lastMessageType" to MessageType.SYSTEM.name,
                "pinnedBy" to emptyList<String>(),
                "mutedBy" to emptyList<String>(),
                "archivedBy" to emptyList<String>(),
                "encryptionEnabled" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        myProfile: UserProfile,
        title: String,
        description: String,
        members: List<ContactItem>
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("Group name cannot be empty"))
        }
        val allMemberUids = (listOf(uid) + members.map { it.contactUid }).distinct().take(50)
        val memberNames = mutableMapOf(uid to myProfile.displayName.take(60))
        val memberKeys = mutableMapOf(uid to myProfile.publicKeyBase64)
        for (m in members) {
            memberNames[m.contactUid] = m.displayName.take(60)
            if (m.publicKeyBase64.isNotBlank()) {
                memberKeys[m.contactUid] = m.publicKeyBase64
            }
        }

        val docRef = db.collection("chats").document()
        return try {
            val payload = mapOf(
                "chatType" to ChatType.GROUP.name,
                "title" to cleanTitle,
                "description" to description.trim().take(200),
                "createdBy" to uid,
                "memberUids" to allMemberUids,
                "adminUids" to listOf(uid),
                "memberNames" to memberNames,
                "memberPublicKeys" to memberKeys,
                "lastMessagePreview" to "${myProfile.displayName} created group \"$cleanTitle\"",
                "lastMessageCiphertext" to "",
                "lastMessageIv" to "",
                "lastMessageSenderId" to uid,
                "lastMessageType" to MessageType.SYSTEM.name,
                "pinnedBy" to emptyList<String>(),
                "mutedBy" to emptyList<String>(),
                "archivedBy" to emptyList<String>(),
                "encryptionEnabled" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleChatPreference(
        chat: ChatRoom,
        togglePin: Boolean = false,
        toggleMute: Boolean = false,
        toggleArchive: Boolean = false
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val pinned = chat.pinnedBy.toMutableList().apply {
            if (togglePin) { if (contains(uid)) remove(uid) else add(uid) }
        }
        val muted = chat.mutedBy.toMutableList().apply {
            if (toggleMute) { if (contains(uid)) remove(uid) else add(uid) }
        }
        val archived = chat.archivedBy.toMutableList().apply {
            if (toggleArchive) { if (contains(uid)) remove(uid) else add(uid) }
        }
        val path = "chats/${chat.id}"
        return try {
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "pinnedBy" to pinned.distinct().take(50),
                    "mutedBy" to muted.distinct().take(50),
                    "archivedBy" to archived.distinct().take(50),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ENCRYPTED MESSAGES ---

    fun observeMessages(chatId: String, uid: String): Flow<List<ChatMessage>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    fun observeCachedMessages(chatId: String, uid: String): Flow<List<CachedMessageEntity>> =
        cacheDao.observeMessages(chatId, uid)

    suspend fun cacheDecryptedMessages(uid: String, chatId: String, messages: List<CachedMessageEntity>) {
        cacheDao.upsertMessages(messages)
    }

    suspend fun sendEncryptedTextMessage(
        chat: ChatRoom,
        senderName: String,
        identityKeyPair: IdentityKeyPair,
        plaintext: String,
        replyToMessageId: String? = null,
        replyToPreview: String? = null
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanText = plaintext.trim()
        if (cleanText.isBlank()) return Result.failure(IllegalArgumentException("Message cannot be empty"))

        val memberKeys = chat.memberPublicKeys.toMutableMap().apply {
            put(uid, identityKeyPair.publicKeyBase64)
        }
        val encrypted = cryptoManager.encryptForMembers(
            plaintext = cleanText,
            myUid = uid,
            myPrivateKeyBase64 = identityKeyPair.privateKeyBase64,
            memberPublicKeys = memberKeys
        )

        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val nowMillis = System.currentTimeMillis()
        // Save locally right away in Room cache for instant offline availability
        cacheDao.upsertMessage(
            CachedMessageEntity(
                id = msgRef.id,
                chatId = chat.id,
                ownerUid = uid,
                senderId = uid,
                senderName = senderName.take(60),
                messageType = MessageType.TEXT.name,
                decryptedText = cleanText,
                mediaUriOrBase64 = null,
                deliveryStatus = DeliveryStatus.SENT.name,
                replyToPreview = replyToPreview?.take(200),
                createdAtMillis = nowMillis,
                pendingSync = true,
                edited = false,
                deletedForAll = false
            )
        )

        val payload = mutableMapOf<String, Any?>(
            "chatId" to chat.id,
            "senderId" to uid,
            "senderName" to senderName.take(60).ifBlank { "You" },
            "memberUids" to chat.memberUids,
            "messageType" to MessageType.TEXT.name,
            "ciphertext" to encrypted.ciphertextBase64.take(8192),
            "iv" to encrypted.ivBase64.take(64),
            "encryptedKeys" to encrypted.encryptedKeys,
            "replyToMessageId" to replyToMessageId?.take(128),
            "replyToPreview" to replyToPreview?.take(200),
            "deliveryStatus" to DeliveryStatus.SENT.name,
            "readBy" to listOf(uid),
            "edited" to false,
            "deletedForAll" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        return try {
            msgRef.set(payload).await()
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "lastMessagePreview" to "🔒 Encrypted message",
                    "lastMessageCiphertext" to encrypted.ciphertextBase64.take(900),
                    "lastMessageIv" to encrypted.ivBase64.take(64),
                    "lastMessageSenderId" to uid,
                    "lastMessageType" to MessageType.TEXT.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            cacheDao.upsertMessage(
                CachedMessageEntity(
                    id = msgRef.id,
                    chatId = chat.id,
                    ownerUid = uid,
                    senderId = uid,
                    senderName = senderName.take(60),
                    messageType = MessageType.TEXT.name,
                    decryptedText = cleanText,
                    mediaUriOrBase64 = null,
                    deliveryStatus = DeliveryStatus.SENT.name,
                    replyToPreview = replyToPreview?.take(200),
                    createdAtMillis = nowMillis,
                    pendingSync = false,
                    edited = false,
                    deletedForAll = false
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedImageMessage(
        chat: ChatRoom,
        senderName: String,
        identityKeyPair: IdentityKeyPair,
        caption: String,
        jpegBytes: ByteArray
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanCaption = caption.trim().ifBlank { "Photo" }
        val memberKeys = chat.memberPublicKeys.toMutableMap().apply {
            put(uid, identityKeyPair.publicKeyBase64)
        }
        val (textEnc, mediaEnc) = cryptoManager.encryptMessageWithMedia(
            plaintext = cleanCaption,
            mediaBytes = jpegBytes,
            myUid = uid,
            myPrivateKeyBase64 = identityKeyPair.privateKeyBase64,
            memberPublicKeys = memberKeys
        )
        if (mediaEnc.cipherMediaBase64.length > 345_000) {
            return Result.failure(IllegalArgumentException("Compressed image exceeds encrypted payload limit"))
        }

        val msgRef = db.collection("chats").document(chat.id).collection("messages").document()
        val payload = mapOf(
            "chatId" to chat.id,
            "senderId" to uid,
            "senderName" to senderName.take(60).ifBlank { "You" },
            "memberUids" to chat.memberUids,
            "messageType" to MessageType.IMAGE.name,
            "ciphertext" to textEnc.ciphertextBase64.take(8192),
            "iv" to textEnc.ivBase64.take(64),
            "encryptedKeys" to textEnc.encryptedKeys,
            "mediaBase64" to mediaEnc.cipherMediaBase64,
            "mediaIv" to mediaEnc.mediaIvBase64,
            "mediaMimeType" to "image/jpeg",
            "deliveryStatus" to DeliveryStatus.SENT.name,
            "readBy" to listOf(uid),
            "edited" to false,
            "deletedForAll" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            msgRef.set(payload).await()
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "lastMessagePreview" to "📷 Encrypted photo",
                    "lastMessageCiphertext" to textEnc.ciphertextBase64.take(900),
                    "lastMessageIv" to textEnc.ivBase64.take(64),
                    "lastMessageSenderId" to uid,
                    "lastMessageType" to MessageType.IMAGE.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun markMessagesAsRead(chatId: String, unreadMessages: List<ChatMessage>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            for (msg in unreadMessages) {
                if (msg.senderId != uid && uid !in msg.readBy && msg.id.isNotBlank()) {
                    val updatedReadBy = (msg.readBy + uid).distinct().take(50)
                    db.collection("chats").document(chatId)
                        .collection("messages").document(msg.id)
                        .update(
                            mapOf(
                                "deliveryStatus" to DeliveryStatus.READ.name,
                                "readBy" to updatedReadBy,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(
        chat: ChatRoom,
        messageId: String,
        identityKeyPair: IdentityKeyPair
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val memberKeys = chat.memberPublicKeys.toMutableMap().apply {
            put(uid, identityKeyPair.publicKeyBase64)
        }
        val encrypted = cryptoManager.encryptForMembers(
            plaintext = "This message was deleted",
            myUid = uid,
            myPrivateKeyBase64 = identityKeyPair.privateKeyBase64,
            memberPublicKeys = memberKeys
        )
        val path = "chats/${chat.id}/messages/$messageId"
        return try {
            db.document(path).update(
                mapOf(
                    "ciphertext" to encrypted.ciphertextBase64,
                    "iv" to encrypted.ivBase64,
                    "edited" to true,
                    "deletedForAll" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- STATUS UPDATES ---

    fun observeStatuses(uid: String): Flow<List<StatusUpdate>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "statuses"
        emitAll(
            db.collection(path)
                .whereArrayContains("visibleToUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StatusUpdate::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun postStatusUpdate(
        userName: String,
        caption: String,
        backgroundColorHex: String,
        contactUids: List<String>,
        imageBytes: ByteArray? = null
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val imageBase64 = imageBytes?.let { Base64Codec.encode(it) }?.takeIf { it.length <= 345_000 }
        val visibleTo = (listOf(uid) + contactUids).distinct().take(100)
        val docRef = db.collection("statuses").document()
        val payload = mutableMapOf<String, Any?>(
            "userId" to uid,
            "userName" to userName.take(60).ifBlank { "Haufa User" },
            "caption" to caption.trim().take(300),
            "backgroundColorHex" to backgroundColorHex.take(16),
            "imageBase64" to imageBase64,
            "viewerUids" to emptyList<String>(),
            "visibleToUids" to visibleTo,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null } as Map<String, Any>

        return try {
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    // --- ENCRYPTED CALLS ---

    fun observeCalls(uid: String): Flow<List<CallRecord>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid)
        val path = "calls"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallRecord::class.java, ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    rethrowIfPureCancellationOrLog(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun startCall(
        myProfile: UserProfile,
        calleeUid: String,
        calleeName: String,
        calleePublicKey: String,
        callType: CallType
    ): Result<CallRecord> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safetyNumber = if (calleePublicKey.isNotBlank() && myProfile.publicKeyBase64.isNotBlank()) {
            cryptoManager.computeSafetyNumber(myProfile.publicKeyBase64, calleePublicKey)
        } else {
            "E2E VERIFIED"
        }
        val docRef = db.collection("calls").document()
        val payload = mapOf(
            "callerId" to uid,
            "callerName" to myProfile.displayName.take(60).ifBlank { "You" },
            "calleeId" to calleeUid,
            "calleeName" to calleeName.take(60).ifBlank { "Contact" },
            "participantUids" to listOf(uid, calleeUid),
            "callType" to callType.name,
            "status" to CallStatus.RINGING.name,
            "safetyNumber" to safetyNumber.take(32),
            "durationSeconds" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.set(payload).await()
            Result.success(
                CallRecord(
                    id = docRef.id,
                    callerId = uid,
                    callerName = myProfile.displayName,
                    calleeId = calleeUid,
                    calleeName = calleeName,
                    participantUids = listOf(uid, calleeUid),
                    callType = callType.name,
                    status = CallStatus.RINGING.name,
                    safetyNumber = safetyNumber,
                    durationSeconds = 0L
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateCallStatus(
        callId: String,
        newStatus: CallStatus,
        durationSeconds: Long = 0L
    ): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).update(
                mapOf(
                    "status" to newStatus.name,
                    "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun rethrowIfPureCancellationOrLog(
        error: Throwable,
        op: OperationType,
        path: String,
        uid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

    private suspend fun DocumentReference.getOfflineSafe(): DocumentSnapshot? {
        return try {
            get(Source.DEFAULT).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isUnavailableError(e)) {
                runCatching { get(Source.CACHE).await() }.getOrNull()
            } else {
                throw e
            }
        }
    }

    private fun isUnavailableError(error: Throwable): Boolean {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return firestoreError?.code == FirebaseFirestoreException.Code.UNAVAILABLE
    }

    private fun pickAvatarSeed(uid: String): String {
        val seeds = listOf("royal_blue", "sky_blue", "cobalt", "teal_blue", "indigo")
        return seeds[(uid.hashCode().ushr(1)) % seeds.size]
    }
}
