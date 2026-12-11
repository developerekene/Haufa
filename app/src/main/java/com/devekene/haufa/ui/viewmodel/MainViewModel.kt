package com.devekene.haufa.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.local.HaufaRepository
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatSummaryUi
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.ContactItem
import com.devekene.haufa.data.model.StatusUpdate
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.data.model.UserProfile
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

enum class ChatFilterTab { ALL, GROUPS, ARCHIVED }

class MainViewModel(
    private val repository: HaufaRepository,
    private val preferencesManager: PreferencesManager,
    private val appContext: Context,
    val currentUserId: String
) : ViewModel() {

    private val _identityKeyPair = MutableStateFlow<IdentityKeyPair?>(null)
    val identityKeyPair: StateFlow<IdentityKeyPair?> = _identityKeyPair.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilterTab.ALL)
    val chatFilter: StateFlow<ChatFilterTab> = _chatFilter.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events = _events.asSharedFlow()

    private val _activeCall = MutableStateFlow<CallRecord?>(null)
    val activeCall: StateFlow<CallRecord?> = _activeCall.asStateFlow()

    val notificationsEnabled: StateFlow<Boolean> = preferencesManager.notificationsEnabledFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val readReceiptsEnabled: StateFlow<Boolean> = preferencesManager.readReceiptsEnabledFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val myProfile: StateFlow<UserProfile?> = repository.observeMyProfile(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val chatsState: StateFlow<UiState<List<ChatSummaryUi>>> = combine(
        repository.observeChats(currentUserId),
        _searchQuery,
        _chatFilter
    ) { chats, query, filter ->
        val mapped = chats.map { chat ->
            val displayTitle = resolveChatDisplayTitle(chat)
            ChatSummaryUi(
                chat = chat,
                displayTitle = displayTitle,
                decryptedLastMessage = chat.lastMessagePreview.ifBlank { "Tap to chat" },
                isPinned = chat.isPinned,
                isMuted = chat.isMuted,
                isArchived = chat.isArchived,
                updatedAtMillis = chat.updatedAtMillis
            )
        }.sortedWith(
            compareByDescending<ChatSummaryUi> { it.isPinned }
                .thenByDescending { it.updatedAtMillis }
        )
        UiState.Success(applyChatFilters(mapped, query, filter)) as UiState<List<ChatSummaryUi>>
    }
        .catch { error -> emit(UiState.Error(error.message ?: "Unable to load chats")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val contactsState: StateFlow<UiState<List<ContactItem>>> = repository.observeContacts(currentUserId)
        .map<List<ContactItem>, UiState<List<ContactItem>>> { UiState.Success(it) }
        .catch { error -> emit(UiState.Error(error.message ?: "Unable to load contacts")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val statusesState: StateFlow<UiState<List<StatusUpdate>>> = repository.observeStatuses(currentUserId)
        .map<List<StatusUpdate>, UiState<List<StatusUpdate>>> { UiState.Success(it) }
        .catch { error -> emit(UiState.Error(error.message ?: "Unable to load status updates")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val callsState: StateFlow<UiState<List<CallRecord>>> = repository.observeCalls(currentUserId)
        .map<List<CallRecord>, UiState<List<CallRecord>>> { UiState.Success(it) }
        .catch { error -> emit(UiState.Error(error.message ?: "Unable to load calls")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            val kp = preferencesManager.getOrCreateIdentityKeyPair(currentUserId, repository.cryptoManager)
            _identityKeyPair.value = kp
            val existing = repository.createOrEnsureProfile(
                userId = currentUserId,
                displayName = "",
                phoneNumber = null,
                about = "",
                publicKeyBase64 = kp.publicKeyBase64
            )
            if (existing.publicKeyBase64.isBlank()) {
                repository.createOrEnsureProfile(
                    userId = currentUserId,
                    displayName = existing.displayName,
                    phoneNumber = existing.phoneNumber,
                    about = existing.about,
                    publicKeyBase64 = kp.publicKeyBase64
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectChatFilter(filter: ChatFilterTab) {
        _chatFilter.value = filter
    }

    fun openDirectChat(
        peerUid: String,
        peerName: String,
        peerPublicKey: String,
        onChatReady: (String) -> Unit
    ) {
        val profile = currentProfileFallback()
        viewModelScope.launch {
            repository.openOrCreateDirectChat(profile, peerUid, peerName, peerPublicKey)
                .onSuccess { chatId -> onChatReady(chatId) }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to start chat") }
        }
    }

    fun createGroupChat(
        title: String,
        description: String,
        selectedMembers: List<ContactItem>,
        onGroupCreated: (String) -> Unit
    ) {
        val profile = currentProfileFallback()
        viewModelScope.launch {
            repository.createGroupChat(profile, title, description, selectedMembers)
                .onSuccess { chatId ->
                    _events.emit("Group \"$title\" created")
                    onGroupCreated(chatId)
                }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to create group") }
        }
    }

    fun addContact(name: String, phone: String?, about: String = "") {
        viewModelScope.launch {
            repository.addLocalContact(currentUserId, name, phone, about)
                .onSuccess { contact -> _events.emit("Added ${contact.displayName} to contacts") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not add contact") }
        }
    }

    fun deleteContact(contact: ContactItem) {
        viewModelScope.launch {
            repository.deleteContact(currentUserId, contact.contactUid)
                .onSuccess { _events.emit("Removed ${contact.displayName}") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not remove contact") }
        }
    }

    fun toggleVerifyContact(contact: ContactItem) {
        viewModelScope.launch {
            val next = !contact.verifiedSecurityCode
            repository.markContactVerified(currentUserId, contact.contactUid, next)
                .onSuccess {
                    _events.emit(
                        if (next) "Safety code verified for ${contact.displayName}"
                        else "Verification reset for ${contact.displayName}"
                    )
                }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Verification update failed") }
        }
    }

    fun computeSafetyNumber(peerPublicKey: String): String {
        val myPub = _identityKeyPair.value?.publicKeyBase64.orEmpty()
        if (myPub.isBlank() || peerPublicKey.isBlank()) return "Unavailable"
        return repository.cryptoManager.computeSafetyNumber(myPub, peerPublicKey)
    }

    fun togglePinChat(chat: ChatRoom) {
        viewModelScope.launch {
            repository.toggleChatPreference(chat, togglePin = true)
        }
    }

    fun toggleMuteChat(chat: ChatRoom) {
        viewModelScope.launch {
            repository.toggleChatPreference(chat, toggleMute = true)
        }
    }

    fun toggleArchiveChat(chat: ChatRoom) {
        viewModelScope.launch {
            repository.toggleChatPreference(chat, toggleArchive = true)
        }
    }

    fun deleteChat(chat: ChatRoom) {
        viewModelScope.launch {
            repository.deleteChat(chat.id)
                .onSuccess { _events.emit("Chat deleted") }
        }
    }

    fun postStatus(caption: String, bgHex: String, imageUri: Uri?) {
        val userName = myProfile.value?.displayName ?: "Haufa User"
        viewModelScope.launch {
            val imageBytes = if (imageUri != null) {
                MediaUtils.compressUriToJpegBytes(appContext, imageUri)
            } else null
            repository.postStatusUpdate(currentUserId, userName, caption, bgHex, imageBytes)
                .onSuccess { _events.emit("Status update saved") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not post status") }
        }
    }

    fun deleteStatus(status: StatusUpdate) {
        viewModelScope.launch {
            repository.deleteStatus(status.id)
                .onSuccess { _events.emit("Status removed") }
        }
    }

    fun initiateCall(
        calleeUid: String,
        calleeName: String,
        calleePublicKey: String,
        callType: CallType
    ) {
        val profile = currentProfileFallback()
        viewModelScope.launch {
            repository.startCall(profile, calleeUid, calleeName, calleePublicKey, callType)
                .onSuccess { call -> _activeCall.value = call }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to start call") }
        }
    }

    fun acceptActiveCall() {
        val call = _activeCall.value ?: return
        viewModelScope.launch {
            repository.updateCallStatus(call.id, CallStatus.CONNECTED)
                .onSuccess { _activeCall.value = call.copy(status = CallStatus.CONNECTED.name) }
        }
    }

    fun endActiveCall(durationSeconds: Long) {
        val call = _activeCall.value ?: return
        val nextStatus = if (durationSeconds <= 0L && call.status == CallStatus.RINGING.name) {
            CallStatus.MISSED
        } else {
            CallStatus.ENDED
        }
        viewModelScope.launch {
            repository.updateCallStatus(call.id, nextStatus, durationSeconds)
            _activeCall.value = null
        }
    }

    fun updateProfile(displayName: String, about: String, phone: String?) {
        viewModelScope.launch {
            repository.updateProfile(currentUserId, displayName, about, phone)
                .onSuccess { _events.emit("Profile saved") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to save profile") }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setNotificationsEnabled(enabled) }
    }

    fun setReadReceiptsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setReadReceiptsEnabled(enabled) }
    }

    private fun currentProfileFallback(): UserProfile {
        return myProfile.value ?: UserProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = "Haufa User",
            publicKeyBase64 = _identityKeyPair.value?.publicKeyBase64.orEmpty()
        )
    }

    private fun resolveChatDisplayTitle(chat: ChatRoom): String {
        if (chat.chatType == ChatType.GROUP.name) return chat.title
        val peerEntry = chat.memberNames.entries.firstOrNull { it.key != currentUserId }
        return peerEntry?.value?.takeIf { it.isNotBlank() } ?: chat.title
    }

    private fun applyChatFilters(
        items: List<ChatSummaryUi>,
        query: String,
        filter: ChatFilterTab
    ): List<ChatSummaryUi> {
        val q = query.trim().lowercase()
        return items.filter { item ->
            val matchesTab = when (filter) {
                ChatFilterTab.ALL -> !item.isArchived
                ChatFilterTab.GROUPS -> !item.isArchived && item.chat.chatType == ChatType.GROUP.name
                ChatFilterTab.ARCHIVED -> item.isArchived
            }
            val matchesQuery = q.isEmpty() ||
                item.displayTitle.lowercase().contains(q) ||
                item.decryptedLastMessage.lowercase().contains(q)
            matchesTab && matchesQuery
        }
    }
}
