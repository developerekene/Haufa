package com.devekene.haufa.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devekene.haufa.crypto.IdentityKeyPair
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatSummaryUi
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.ContactItem
import com.devekene.haufa.data.model.DirectoryUser
import com.devekene.haufa.data.model.StatusUpdate
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.data.model.UserProfile
import com.devekene.haufa.data.remote.HaufaRepository
import com.devekene.haufa.notifications.ActiveChatTracker
import com.devekene.haufa.notifications.HaufaBackgroundSyncWorker
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.utils.MediaUtils
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class ChatFilterTab { ALL, GROUPS, ARCHIVED }

@OptIn(ExperimentalCoroutinesApi::class)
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

    private val _syncGeneration = MutableStateFlow(0)

    val notificationsEnabled: StateFlow<Boolean> = preferencesManager.notificationsEnabledFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val readReceiptsEnabled: StateFlow<Boolean> = preferencesManager.readReceiptsEnabledFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val myProfile: StateFlow<UserProfile?> = _syncGeneration
        .flatMapLatest {
            repository.observeMyProfile(currentUserId)
                .catch { error ->
                    unwrapAndRethrowIfPureCancellation(error, "profile")
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val rawChatsState: StateFlow<UiState<List<ChatRoom>>> = _syncGeneration
        .flatMapLatest {
            repository.observeChats(currentUserId)
                .map<List<ChatRoom>, UiState<List<ChatRoom>>> { UiState.Success(it) }
                .catch { error ->
                    val root = unwrapAndRethrowIfPureCancellation(error, "chats")
                    val firestoreCode = (root as? FirebaseFirestoreException)?.code
                    val friendlyMessage = if (firestoreCode == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        "Firestore permissions denied. Publish the project's firestore.rules in Firebase Console > Firestore Database > Rules, then tap Retry."
                    } else {
                        root.message ?: "Unable to sync chats"
                    }
                    emit(UiState.Error(friendlyMessage))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val cachedChats = repository.observeCachedChats(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val chatsState: StateFlow<UiState<List<ChatSummaryUi>>> = combine(
        rawChatsState,
        cachedChats,
        _searchQuery,
        _chatFilter,
        _identityKeyPair
    ) { remoteState, localCache, query, filter, keys ->
        when (remoteState) {
            is UiState.Loading -> {
                if (localCache.isNotEmpty()) {
                    val mapped = localCache.map { cached ->
                        ChatSummaryUi(
                            chat = ChatRoom(
                                id = cached.id,
                                chatType = cached.chatType,
                                title = cached.title,
                                description = cached.description,
                                lastMessagePreview = cached.lastMessagePreview,
                                lastMessageType = cached.lastMessageType,
                                lastMessageSenderId = cached.lastMessageSenderId
                            ),
                            displayTitle = cached.title,
                            decryptedLastMessage = cached.lastMessagePreview,
                            isPinned = cached.isPinned,
                            isMuted = cached.isMuted,
                            isArchived = cached.isArchived,
                            updatedAtMillis = cached.updatedAtMillis
                        )
                    }
                    UiState.Success(applyChatFilters(mapped, query, filter))
                } else {
                    UiState.Loading
                }
            }
            is UiState.Error -> {
                if (localCache.isNotEmpty()) {
                    val mapped = localCache.map { cached ->
                        ChatSummaryUi(
                            chat = ChatRoom(
                                id = cached.id,
                                chatType = cached.chatType,
                                title = cached.title,
                                description = cached.description,
                                lastMessagePreview = cached.lastMessagePreview,
                                lastMessageType = cached.lastMessageType,
                                lastMessageSenderId = cached.lastMessageSenderId
                            ),
                            displayTitle = cached.title,
                            decryptedLastMessage = cached.lastMessagePreview,
                            isPinned = cached.isPinned,
                            isMuted = cached.isMuted,
                            isArchived = cached.isArchived,
                            updatedAtMillis = cached.updatedAtMillis
                        )
                    }
                    UiState.Success(applyChatFilters(mapped, query, filter))
                } else {
                    remoteState
                }
            }
            is UiState.Success -> {
                val mapped = remoteState.data.map { chat ->
                    val displayTitle = resolveChatDisplayTitle(chat)
                    val millis = (chat.updatedAt ?: chat.createdAt ?: Timestamp(0, 0)).toDate().time
                    ChatSummaryUi(
                        chat = chat,
                        displayTitle = displayTitle,
                        decryptedLastMessage = chat.lastMessagePreview.ifBlank { "End-to-end encrypted" },
                        isPinned = currentUserId in chat.pinnedBy,
                        isMuted = currentUserId in chat.mutedBy,
                        isArchived = currentUserId in chat.archivedBy,
                        updatedAtMillis = millis
                    )
                }.sortedWith(
                    compareByDescending<ChatSummaryUi> { it.isPinned }
                        .thenByDescending { it.updatedAtMillis }
                )
                UiState.Success(applyChatFilters(mapped, query, filter))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val contactsState: StateFlow<UiState<List<ContactItem>>> = _syncGeneration
        .flatMapLatest {
            repository.observeContacts(currentUserId)
                .map<List<ContactItem>, UiState<List<ContactItem>>> { UiState.Success(it) }
                .catch { error ->
                    val root = unwrapAndRethrowIfPureCancellation(error, "contacts")
                    emit(UiState.Error(root.message ?: "Unable to load contacts"))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val directoryState: StateFlow<UiState<List<DirectoryUser>>> = _syncGeneration
        .flatMapLatest {
            repository.observeDirectoryUsers()
                .map<List<DirectoryUser>, UiState<List<DirectoryUser>>> { UiState.Success(it) }
                .catch { error ->
                    val root = unwrapAndRethrowIfPureCancellation(error, "user_directory")
                    emit(UiState.Error(root.message ?: "Unable to load directory"))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val statusesState: StateFlow<UiState<List<StatusUpdate>>> = _syncGeneration
        .flatMapLatest {
            repository.observeStatuses(currentUserId)
                .map<List<StatusUpdate>, UiState<List<StatusUpdate>>> { UiState.Success(it) }
                .catch { error ->
                    val root = unwrapAndRethrowIfPureCancellation(error, "statuses")
                    emit(UiState.Error(root.message ?: "Unable to load status updates"))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val callsState: StateFlow<UiState<List<CallRecord>>> = _syncGeneration
        .flatMapLatest {
            repository.observeCalls(currentUserId)
                .map<List<CallRecord>, UiState<List<CallRecord>>> { calls ->
                    val incomingRinging = calls.firstOrNull {
                        it.calleeId == currentUserId && it.status == CallStatus.RINGING.name
                    }
                    if (incomingRinging != null && _activeCall.value?.id != incomingRinging.id) {
                        _activeCall.value = incomingRinging
                        if (notificationsEnabled.value) {
                            HaufaNotificationHelper.showIncomingCallNotification(
                                context = appContext,
                                notificationId = incomingRinging.id.hashCode(),
                                callerName = incomingRinging.callerName,
                                callType = incomingRinging.callType
                            )
                        }
                    } else if (_activeCall.value != null) {
                        val updated = calls.firstOrNull { it.id == _activeCall.value?.id }
                        if (updated != null) {
                            if (updated.status in listOf(
                                    CallStatus.ENDED.name,
                                    CallStatus.DECLINED.name,
                                    CallStatus.MISSED.name
                                )
                            ) {
                                _activeCall.value = null
                            } else {
                                _activeCall.value = updated
                            }
                        }
                    }
                    UiState.Success(calls)
                }
                .catch { error ->
                    val root = unwrapAndRethrowIfPureCancellation(error, "calls")
                    emit(UiState.Error(root.message ?: "Unable to load calls"))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        initializeIdentityAndProfile()
        HaufaBackgroundSyncWorker.schedule(appContext)
        startNotificationWatchers()
    }

    private fun initializeIdentityAndProfile() {
        viewModelScope.launch {
            val kp = preferencesManager.getOrCreateIdentityKeyPair(currentUserId, repository.cryptoManager)
            _identityKeyPair.value = kp
            val fcmToken = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
            runCatching {
                FirebaseMessaging.getInstance().subscribeToTopic("user_$currentUserId").await()
            }
            for (attempt in 1..3) {
                if (runCatching { Firebase.auth.currentUser?.uid }.getOrNull() != currentUserId) break
                val result = repository.ensureUserProvisioned(kp, fcmToken)
                if (result.isSuccess) break
                val err = result.exceptionOrNull()
                val fsCode = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()?.code
                Log.w(TAG, "Profile provisioning deferred (attempt $attempt): ${err?.message}")
                if (fsCode == FirebaseFirestoreException.Code.PERMISSION_DENIED) break
                if (attempt < 3) delay(4000L * attempt)
            }
        }
    }

    fun retryCloudSync() {
        _syncGeneration.value += 1
        initializeIdentityAndProfile()
    }

    private fun startNotificationWatchers() {
        // Reuse shared rawChatsState in viewModelScope so notifications trigger without opening a duplicate listener
        viewModelScope.launch {
            var initializedBaseline = false
            var lastSeenMs = preferencesManager.getLastNotifiedMessageMs(currentUserId)
            rawChatsState.collect { state ->
                if (state !is UiState.Success) return@collect
                val chats = state.data
                if (runCatching { Firebase.auth.currentUser?.uid }.getOrNull() != currentUserId) return@collect
                val latestChatMs = chats.maxOfOrNull { (it.updatedAt ?: it.createdAt)?.toDate()?.time ?: 0L } ?: 0L
                if (!initializedBaseline) {
                    initializedBaseline = true
                    if (lastSeenMs == 0L && latestChatMs > 0L) {
                        lastSeenMs = latestChatMs
                        preferencesManager.setLastNotifiedMessageMs(currentUserId, latestChatMs)
                        return@collect
                    }
                }
                if (!notificationsEnabled.value) {
                    if (latestChatMs > lastSeenMs) {
                        lastSeenMs = latestChatMs
                        preferencesManager.setLastNotifiedMessageMs(currentUserId, latestChatMs)
                    }
                    return@collect
                }
                var newestNotified = lastSeenMs
                for (chat in chats) {
                    if (currentUserId in chat.mutedBy) continue
                    val msgMs = (chat.updatedAt ?: chat.createdAt)?.toDate()?.time ?: 0L
                    if (msgMs > lastSeenMs &&
                        chat.lastMessageSenderId.isNotBlank() &&
                        chat.lastMessageSenderId != currentUserId
                    ) {
                        val viewingThisChat = ActiveChatTracker.isAppInForeground &&
                            ActiveChatTracker.activeChatId == chat.id
                        if (!viewingThisChat) {
                            val senderTitle = if (chat.chatType == ChatType.GROUP.name) {
                                chat.title.ifBlank { "Group Chat" }
                            } else {
                                chat.memberNames[chat.lastMessageSenderId] ?: chat.title.ifBlank { "Haufa" }
                            }
                            HaufaNotificationHelper.showMessageNotification(
                                context = appContext,
                                notificationId = chat.id.hashCode(),
                                senderName = senderTitle,
                                messagePreview = chat.lastMessagePreview.ifBlank { "New message" },
                                chatId = chat.id
                            )
                        }
                        if (msgMs > newestNotified) newestNotified = msgMs
                    }
                }
                if (newestNotified > lastSeenMs) {
                    lastSeenMs = newestNotified
                    preferencesManager.setLastNotifiedMessageMs(currentUserId, newestNotified)
                }
            }
        }

        // Reuse shared callsState in viewModelScope so incoming call alerts fire in background without duplicate listeners
        viewModelScope.launch {
            callsState.collect { state ->
                if (state !is UiState.Success) return@collect
                val calls = state.data
                if (runCatching { Firebase.auth.currentUser?.uid }.getOrNull() != currentUserId) return@collect
                val incoming = calls.firstOrNull {
                    it.calleeId == currentUserId && it.status == CallStatus.RINGING.name
                }
                if (incoming != null && notificationsEnabled.value) {
                    val alreadyNotified = incoming.id in preferencesManager.getNotifiedCallIds(currentUserId)
                    if (!alreadyNotified && !ActiveChatTracker.isAppInForeground) {
                        HaufaNotificationHelper.showIncomingCallNotification(
                            context = appContext,
                            notificationId = incoming.id.hashCode(),
                            callerName = incoming.callerName,
                            callType = incoming.callType,
                            callId = incoming.id
                        )
                        preferencesManager.markCallNotified(currentUserId, incoming.id)
                    }
                }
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
        val profile = myProfile.value ?: UserProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = "Haufa User",
            publicKeyBase64 = _identityKeyPair.value?.publicKeyBase64.orEmpty()
        )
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
        val profile = myProfile.value ?: UserProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = "Haufa User",
            publicKeyBase64 = _identityKeyPair.value?.publicKeyBase64.orEmpty()
        )
        viewModelScope.launch {
            repository.createGroupChat(profile, title, description, selectedMembers)
                .onSuccess { chatId ->
                    _events.emit("Encrypted group \"$title\" created")
                    onGroupCreated(chatId)
                }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to create group") }
        }
    }

    fun addContact(contactUid: String, fallbackName: String, phone: String?) {
        viewModelScope.launch {
            repository.addContactByUidOrDirectory(contactUid, fallbackName, phone)
                .onSuccess { contact -> _events.emit("Added ${contact.displayName} to contacts") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not add contact") }
        }
    }

    fun toggleVerifyContact(contact: ContactItem) {
        viewModelScope.launch {
            val next = !contact.verifiedSecurityCode
            repository.markContactVerified(contact.contactUid, next)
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

    fun postStatus(caption: String, bgHex: String, imageUri: Uri?) {
        val contacts = (contactsState.value as? UiState.Success)?.data.orEmpty()
        val contactUids = contacts.map { it.contactUid }
        val userName = myProfile.value?.displayName ?: "Haufa User"
        viewModelScope.launch {
            val imageBytes = if (imageUri != null) {
                MediaUtils.compressUriToJpegBytes(appContext, imageUri)
            } else null
            repository.postStatusUpdate(userName, caption, bgHex, contactUids, imageBytes)
                .onSuccess { _events.emit("Status update posted") }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Could not post status") }
        }
    }

    fun initiateCall(
        calleeUid: String,
        calleeName: String,
        calleePublicKey: String,
        callType: CallType
    ) {
        val profile = myProfile.value ?: UserProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = "Haufa User",
            publicKeyBase64 = _identityKeyPair.value?.publicKeyBase64.orEmpty()
        )
        viewModelScope.launch {
            repository.startCall(profile, calleeUid, calleeName, calleePublicKey, callType)
                .onSuccess { call -> _activeCall.value = call }
                .onFailure { e -> _events.emit(e.localizedMessage ?: "Failed to place call") }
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
        val nextStatus = when {
            call.status == CallStatus.RINGING.name && call.calleeId == currentUserId -> CallStatus.DECLINED
            call.status == CallStatus.RINGING.name -> CallStatus.MISSED
            else -> CallStatus.ENDED
        }
        viewModelScope.launch {
            repository.updateCallStatus(call.id, nextStatus, durationSeconds)
            _activeCall.value = null
        }
    }

    fun updateProfile(displayName: String, about: String, phone: String?, discoverable: Boolean) {
        viewModelScope.launch {
            repository.updateProfile(displayName, about, phone, discoverable)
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
        private const val TAG = "MainViewModel"
    }
}
