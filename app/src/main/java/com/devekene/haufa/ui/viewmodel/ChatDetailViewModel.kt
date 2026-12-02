package com.devekene.haufa.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devekene.haufa.crypto.Base64Codec
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.local.CachedMessageEntity
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.model.ChatMessage
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.DecryptedMessageUi
import com.devekene.haufa.data.model.DeliveryStatus
import com.devekene.haufa.data.model.MessageType
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.data.remote.HaufaRepository
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.utils.MediaUtils
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatDetailViewModel(
    private val repository: HaufaRepository,
    private val preferencesManager: PreferencesManager,
    private val appContext: Context,
    private val chatId: String,
    val currentUserId: String
) : ViewModel() {

    private val _identityKeyPair = MutableStateFlow<IdentityKeyPair?>(null)
    private val _replyTarget = MutableStateFlow<DecryptedMessageUi?>(null)
    val replyTarget: StateFlow<DecryptedMessageUi?> = _replyTarget.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    private val notifiedMessageIds = mutableSetOf<String>()

    val chatState: StateFlow<UiState<ChatRoom?>> = repository.observeChat(chatId)
        .map<ChatRoom?, UiState<ChatRoom?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapAndRethrowIfPureCancellation(error, "chat")
            emit(UiState.Error(root.message ?: "Unable to load chat"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val remoteMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeMessages(chatId, currentUserId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapAndRethrowIfPureCancellation(error, "messages")
                emit(UiState.Error(root.message ?: "Unable to load messages"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val cachedMessages = repository.observeCachedMessages(chatId, currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val messagesState: StateFlow<UiState<List<DecryptedMessageUi>>> = combine(
        chatState,
        remoteMessagesState,
        cachedMessages,
        _identityKeyPair
    ) { chatUi, msgUi, localCache, keys ->
        val chat = (chatUi as? UiState.Success)?.data
        when (msgUi) {
            is UiState.Loading -> {
                if (localCache.isNotEmpty()) {
                    UiState.Success(localCache.map { it.toDecryptedUi() })
                } else {
                    UiState.Loading
                }
            }
            is UiState.Error -> {
                if (localCache.isNotEmpty()) {
                    UiState.Success(localCache.map { it.toDecryptedUi() })
                } else {
                    msgUi
                }
            }
            is UiState.Success -> {
                val remoteMessages = msgUi.data
                val decryptedList = remoteMessages.map { msg ->
                    decryptMessageItem(msg, chat, keys)
                }
                // Cache decrypted items offline in Room
                if (decryptedList.isNotEmpty()) {
                    viewModelScope.launch {
                        repository.cacheDecryptedMessages(
                            uid = currentUserId,
                            chatId = chatId,
                            messages = decryptedList.map { item ->
                                CachedMessageEntity(
                                    id = item.id,
                                    chatId = chatId,
                                    ownerUid = currentUserId,
                                    senderId = item.senderId,
                                    senderName = item.senderName,
                                    messageType = item.messageType.name,
                                    decryptedText = item.text,
                                    mediaUriOrBase64 = item.mediaBytes?.let { Base64Codec.encode(it) },
                                    deliveryStatus = item.deliveryStatus.name,
                                    replyToPreview = item.replyToPreview,
                                    createdAtMillis = item.timestampMillis,
                                    pendingSync = false,
                                    edited = item.edited,
                                    deletedForAll = item.deletedForAll
                                )
                            }
                        )
                    }
                }
                // Mark unread incoming messages as READ & show local notification for newly arrived ones
                val unread = remoteMessages.filter {
                    it.senderId != currentUserId && currentUserId !in it.readBy
                }
                if (unread.isNotEmpty()) {
                    viewModelScope.launch {
                        repository.markMessagesAsRead(chatId, unread)
                    }
                    unread.lastOrNull()?.let { newest ->
                        if (notifiedMessageIds.add(newest.id)) {
                            val decryptedPreview = decryptedList.lastOrNull { it.id == newest.id }?.text
                                ?: "New encrypted message"
                            HaufaNotificationHelper.showMessageNotification(
                                context = appContext,
                                notificationId = newest.id.hashCode(),
                                senderName = newest.senderName,
                                messagePreview = decryptedPreview,
                                chatId = chatId
                            )
                        }
                    }
                }
                UiState.Success(decryptedList)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            _identityKeyPair.value = preferencesManager.getOrCreateIdentityKeyPair(
                currentUserId,
                repository.cryptoManager
            )
        }
    }

    fun setReplyTarget(target: DecryptedMessageUi?) {
        _replyTarget.value = target
    }

    fun sendTextMessage(text: String, senderName: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        val keys = _identityKeyPair.value ?: return
        val reply = _replyTarget.value
        _replyTarget.value = null
        viewModelScope.launch {
            _isSending.value = true
            repository.sendEncryptedTextMessage(
                chat = chat,
                senderName = senderName,
                identityKeyPair = keys,
                plaintext = text,
                replyToMessageId = reply?.id,
                replyToPreview = reply?.text?.take(120)
            ).onFailure { e ->
                _events.emit(e.localizedMessage ?: "Failed to send message")
            }
            _isSending.value = false
        }
    }

    fun sendImageMessage(uri: Uri, caption: String, senderName: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        val keys = _identityKeyPair.value ?: return
        viewModelScope.launch {
            _isSending.value = true
            val jpegBytes = MediaUtils.compressUriToJpegBytes(appContext, uri)
            if (jpegBytes == null) {
                _events.emit("Could not read selected image")
                _isSending.value = false
                return@launch
            }
            repository.sendEncryptedImageMessage(
                chat = chat,
                senderName = senderName,
                identityKeyPair = keys,
                caption = caption,
                jpegBytes = jpegBytes
            ).onFailure { e ->
                _events.emit(e.localizedMessage ?: "Failed to send encrypted photo")
            }
            _isSending.value = false
        }
    }

    fun deleteMessageForEveryone(messageId: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        val keys = _identityKeyPair.value ?: return
        viewModelScope.launch {
            repository.deleteMessageForEveryone(chat, messageId, keys)
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not delete message") }
        }
    }

    private fun decryptMessageItem(
        msg: ChatMessage,
        chat: ChatRoom?,
        keys: IdentityKeyPair?
    ): DecryptedMessageUi {
        val type = enumValues<MessageType>().firstOrNull { it.name == msg.messageType } ?: MessageType.TEXT
        val status = enumValues<DeliveryStatus>().firstOrNull { it.name == msg.deliveryStatus } ?: DeliveryStatus.SENT
        val millis = (msg.createdAt ?: msg.updatedAt ?: Timestamp.now()).toDate().time

        if (msg.deletedForAll) {
            return DecryptedMessageUi(
                id = msg.id,
                chatId = msg.chatId,
                senderId = msg.senderId,
                senderName = msg.senderName,
                messageType = type,
                text = "This message was deleted",
                ciphertextPreview = msg.ciphertext.take(36),
                mediaBytes = null,
                replyToMessageId = null,
                replyToPreview = null,
                deliveryStatus = status,
                edited = msg.edited,
                deletedForAll = true,
                timestampMillis = millis
            )
        }

        val senderPubKey = chat?.memberPublicKeys?.get(msg.senderId).orEmpty()
        val decryptedText = if (keys != null && senderPubKey.isNotBlank() && msg.ciphertext.isNotBlank()) {
            runCatching {
                repository.cryptoManager.decryptMessage(
                    ciphertextBase64 = msg.ciphertext,
                    ivBase64 = msg.iv,
                    encryptedKeys = msg.encryptedKeys,
                    myUid = currentUserId,
                    myPrivateKeyBase64 = keys.privateKeyBase64,
                    senderPublicKeyBase64 = senderPubKey
                )
            }.getOrElse { "🔒 Encrypted message (key rotated)" }
        } else {
            "🔒 Encrypted message"
        }

        val mediaBytes = if (
            keys != null &&
            senderPubKey.isNotBlank() &&
            !msg.mediaBase64.isNullOrBlank() &&
            !msg.mediaIv.isNullOrBlank()
        ) {
            runCatching {
                repository.cryptoManager.decryptMediaBytes(
                    cipherMediaBase64 = msg.mediaBase64,
                    mediaIvBase64 = msg.mediaIv,
                    encryptedKeys = msg.encryptedKeys,
                    myUid = currentUserId,
                    myPrivateKeyBase64 = keys.privateKeyBase64,
                    senderPublicKeyBase64 = senderPubKey
                )
            }.getOrNull()
        } else null

        return DecryptedMessageUi(
            id = msg.id,
            chatId = msg.chatId,
            senderId = msg.senderId,
            senderName = msg.senderName,
            messageType = type,
            text = decryptedText,
            ciphertextPreview = msg.ciphertext.take(44),
            mediaBytes = mediaBytes,
            replyToMessageId = msg.replyToMessageId,
            replyToPreview = msg.replyToPreview,
            deliveryStatus = status,
            edited = msg.edited,
            deletedForAll = msg.deletedForAll,
            timestampMillis = millis
        )
    }

    private fun CachedMessageEntity.toDecryptedUi(): DecryptedMessageUi {
        val type = enumValues<MessageType>().firstOrNull { it.name == messageType } ?: MessageType.TEXT
        val status = enumValues<DeliveryStatus>().firstOrNull { it.name == deliveryStatus } ?: DeliveryStatus.SENT
        val media = mediaUriOrBase64?.let { runCatching { Base64Codec.decode(it) }.getOrNull() }
        return DecryptedMessageUi(
            id = id,
            chatId = chatId,
            senderId = senderId,
            senderName = senderName,
            messageType = type,
            text = decryptedText,
            ciphertextPreview = "(Cached offline)",
            mediaBytes = media,
            replyToMessageId = null,
            replyToPreview = replyToPreview,
            deliveryStatus = status,
            edited = edited,
            deletedForAll = deletedForAll,
            timestampMillis = createdAtMillis,
            pendingSync = pendingSync
        )
    }

    private fun unwrapAndRethrowIfPureCancellation(error: Throwable, tag: String): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, "Error observing $tag", root)
        return root
    }

    companion object {
        private const val TAG = "ChatDetailVM"
    }
}
