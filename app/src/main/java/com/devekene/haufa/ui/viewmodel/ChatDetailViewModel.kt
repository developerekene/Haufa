package com.devekene.haufa.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.local.HaufaRepository
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.model.ChatMessage
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.DecryptedMessageUi
import com.devekene.haufa.data.model.DeliveryStatus
import com.devekene.haufa.data.model.MessageType
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.utils.MediaUtils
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

    val chatState: StateFlow<UiState<ChatRoom?>> = repository.observeChat(chatId)
        .map<ChatRoom?, UiState<ChatRoom?>> { UiState.Success(it) }
        .catch { error -> emit(UiState.Error(error.message ?: "Unable to load chat")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val localMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeMessages(chatId, currentUserId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error -> emit(UiState.Error(error.message ?: "Unable to load messages")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val messagesState: StateFlow<UiState<List<DecryptedMessageUi>>> = combine(
        chatState,
        localMessagesState,
        _identityKeyPair
    ) { chatUi, msgUi, keys ->
        val chat = (chatUi as? UiState.Success)?.data
        when (msgUi) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> msgUi
            is UiState.Success -> {
                val decryptedList = msgUi.data.map { msg ->
                    decryptMessageItem(msg, chat, keys)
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
                ownerUid = currentUserId,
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
                ownerUid = currentUserId,
                chat = chat,
                senderName = senderName,
                identityKeyPair = keys,
                caption = caption,
                jpegBytes = jpegBytes
            ).onFailure { e ->
                _events.emit(e.localizedMessage ?: "Failed to send photo")
            }
            _isSending.value = false
        }
    }

    fun deleteMessageForEveryone(messageId: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.deleteMessageForEveryone(currentUserId, chat, messageId)
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not delete message") }
        }
    }

    private fun decryptMessageItem(
        msg: ChatMessage,
        chat: ChatRoom?,
        keys: IdentityKeyPair?
    ): DecryptedMessageUi {
        val type = enumValues<MessageType>().firstOrNull { it.name == msg.messageType } ?: MessageType.TEXT
        val status = enumValues<DeliveryStatus>().firstOrNull { it.name == msg.deliveryStatus } ?: DeliveryStatus.READ
        val millis = msg.createdAtMillis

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

        val senderPubKey = chat?.memberPublicKeys?.get(msg.senderId)
            ?: keys?.publicKeyBase64.orEmpty()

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
            }.getOrElse { "Encrypted message" }
        } else {
            "Encrypted message"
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
}
