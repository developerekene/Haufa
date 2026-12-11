package com.devekene.haufa.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallMade
import androidx.compose.material.icons.filled.CallMissed
import androidx.compose.material.icons.filled.CallReceived
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devekene.haufa.R
import com.devekene.haufa.crypto.Base64Codec
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatSummaryUi
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.ContactItem
import com.devekene.haufa.data.model.DeliveryStatus
import com.devekene.haufa.data.model.StatusUpdate
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.ui.components.DeliveryTicks
import com.devekene.haufa.ui.components.HaufaAvatar
import com.devekene.haufa.ui.components.formatChatTimestamp
import com.devekene.haufa.ui.components.formatDuration
import com.devekene.haufa.ui.theme.HaufaBlueContainer
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaDangerRed
import com.devekene.haufa.ui.theme.HaufaOnlineGreen
import com.devekene.haufa.ui.theme.HaufaOutline
import com.devekene.haufa.ui.theme.HaufaTextPrimary
import com.devekene.haufa.ui.theme.HaufaTextSecondary
import com.devekene.haufa.ui.theme.JetBrainsMonoFamily
import com.devekene.haufa.ui.viewmodel.ChatFilterTab
import com.devekene.haufa.ui.viewmodel.MainViewModel

private enum class HomeTab(val label: String, val icon: ImageVector) {
    CHATS("Chats", Icons.AutoMirrored.Filled.Chat),
    UPDATES("Updates", Icons.Filled.RadioButtonChecked),
    CALLS("Calls", Icons.Filled.Call),
    CONTACTS("Contacts", Icons.Filled.Contacts)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenChat: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchOpen by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    var showNewChatDialog by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showAddContactDialog by remember { mutableStateOf(false) }
    var showStatusComposer by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusUpdate?>(null) }
    var verifyContactTarget by remember { mutableStateOf<ContactItem?>(null) }
    var chatContextTarget by remember { mutableStateOf<ChatSummaryUi?>(null) }

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val chatFilter by viewModel.chatFilter.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val contactsState by viewModel.contactsState.collectAsStateWithLifecycle()
    val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
    val callsState by viewModel.callsState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val statusPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.postStatus("Photo update", "#0A3D91", uri)
            }
        }
    )

    val tabs = HomeTab.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.White,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.White,
                        titleContentColor = HaufaBluePrimary
                    ),
                    title = {
                        if (searchOpen && selectedTab == 0) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { viewModel.updateSearchQuery(it) },
                                placeholder = { Text(stringResource(R.string.search_chats_hint)) },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFFF1F5F9),
                                    unfocusedContainerColor = Color(0xFFF1F5F9),
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("search_chats_input")
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = HaufaBluePrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "End-to-end encrypted",
                                    tint = HaufaBluePrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        if (selectedTab == 0) {
                            IconButton(
                                onClick = {
                                    if (searchOpen) viewModel.updateSearchQuery("")
                                    searchOpen = !searchOpen
                                },
                                modifier = Modifier.testTag("toggle_search_button")
                            ) {
                                Icon(
                                    imageVector = if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                                    contentDescription = "Search",
                                    tint = HaufaBluePrimary
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                statusPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("quick_camera_status_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Post photo status",
                                tint = HaufaBluePrimary
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("overflow_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More options",
                                    tint = HaufaBluePrimary
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = Color.White
                            ) {
                                DropdownMenuItem(
                                    text = { Text("New Group") },
                                    leadingIcon = { Icon(Icons.Filled.GroupAdd, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showCreateGroupDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Add Contact") },
                                    leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showAddContactDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenSettings()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Switch Profile", color = HaufaDangerRed) },
                                    onClick = {
                                        menuExpanded = false
                                        onSignOut()
                                    }
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWide) {
                    NavigationBar(
                        containerColor = Color.White,
                        tonalElevation = 2.dp
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(tab.icon, contentDescription = tab.label)
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HaufaBluePrimary,
                                    selectedTextColor = HaufaBluePrimary,
                                    indicatorColor = HaufaBlueContainer,
                                    unselectedIconColor = HaufaTextSecondary,
                                    unselectedTextColor = HaufaTextSecondary
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.label.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                when (tabs[selectedTab]) {
                    HomeTab.CHATS -> {
                        FloatingActionButton(
                            onClick = { showNewChatDialog = true },
                            containerColor = HaufaBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("new_chat_fab")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "New encrypted chat")
                        }
                    }
                    HomeTab.UPDATES -> {
                        FloatingActionButton(
                            onClick = { showStatusComposer = true },
                            containerColor = HaufaBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("new_status_fab")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Create text status")
                        }
                    }
                    HomeTab.CALLS -> {
                        FloatingActionButton(
                            onClick = { selectedTab = HomeTab.CONTACTS.ordinal },
                            containerColor = HaufaBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("new_call_fab")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = "Place encrypted call")
                        }
                    }
                    HomeTab.CONTACTS -> {
                        FloatingActionButton(
                            onClick = { showAddContactDialog = true },
                            containerColor = HaufaBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("add_contact_fab")
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = "Add contact")
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(
                        containerColor = Color.White,
                        modifier = Modifier
                            .fillMaxHeight()
                            .navigationBarsPadding()
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (tabs[selectedTab]) {
                        HomeTab.CHATS -> ChatsTabContent(
                            chatsState = chatsState,
                            selectedFilter = chatFilter,
                            currentUserId = viewModel.currentUserId,
                            onFilterSelected = viewModel::selectChatFilter,
                            onChatClick = { onOpenChat(it.chat.id) },
                            onChatLongClick = { chatContextTarget = it },
                            onCreateGroupClick = { showCreateGroupDialog = true },
                            onStartChatClick = { showNewChatDialog = true }
                        )
                        HomeTab.UPDATES -> UpdatesTabContent(
                            statusesState = statusesState,
                            onCreateTextStatus = { showStatusComposer = true },
                            onCreatePhotoStatus = {
                                statusPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onViewStatus = { viewingStatus = it }
                        )
                        HomeTab.CALLS -> CallsTabContent(
                            callsState = callsState,
                            currentUserId = viewModel.currentUserId,
                            onRedial = { call ->
                                val peerUid = if (call.callerId == viewModel.currentUserId) call.calleeId else call.callerId
                                val peerName = if (call.callerId == viewModel.currentUserId) call.calleeName else call.callerName
                                val type = enumValues<CallType>().firstOrNull { it.name == call.callType } ?: CallType.VOICE
                                viewModel.initiateCall(peerUid, peerName, "", type)
                            }
                        )
                        HomeTab.CONTACTS -> ContactsTabContent(
                            contactsState = contactsState,
                            onStartChat = { uid, name, pubKey ->
                                viewModel.openDirectChat(uid, name, pubKey, onOpenChat)
                            },
                            onStartCall = { uid, name, pubKey, type ->
                                viewModel.initiateCall(uid, name, pubKey, type)
                            },
                            onAddContactClick = { showAddContactDialog = true },
                            onDeleteContact = { contact ->
                                viewModel.deleteContact(contact)
                            },
                            onVerifySafetyNumber = { contact ->
                                verifyContactTarget = contact
                            }
                        )
                    }
                }
            }
        }
    }

    // --- DIALOGS ---

    if (showNewChatDialog) {
        val contacts = (contactsState as? UiState.Success)?.data.orEmpty()
        NewChatDialog(
            contacts = contacts,
            onDismiss = { showNewChatDialog = false },
            onSelectPeer = { uid, name, pubKey ->
                showNewChatDialog = false
                viewModel.openDirectChat(uid, name, pubKey, onOpenChat)
            },
            onCreateGroup = {
                showNewChatDialog = false
                showCreateGroupDialog = true
            },
            onAddContact = {
                showNewChatDialog = false
                showAddContactDialog = true
            }
        )
    }

    if (showCreateGroupDialog) {
        val contacts = (contactsState as? UiState.Success)?.data.orEmpty()
        CreateGroupDialog(
            contacts = contacts,
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { title, desc, selected ->
                showCreateGroupDialog = false
                viewModel.createGroupChat(title, desc, selected, onOpenChat)
            }
        )
    }

    if (showAddContactDialog) {
        AddContactDialog(
            onDismiss = { showAddContactDialog = false },
            onAdd = { name, phone, about ->
                showAddContactDialog = false
                viewModel.addContact(name, phone, about)
            }
        )
    }

    if (showStatusComposer) {
        StatusComposerDialog(
            onDismiss = { showStatusComposer = false },
            onPost = { caption, bgHex ->
                showStatusComposer = false
                viewModel.postStatus(caption, bgHex, null)
            }
        )
    }

    if (viewingStatus != null) {
        StatusViewerDialog(
            status = viewingStatus!!,
            onDismiss = { viewingStatus = null }
        )
    }

    if (verifyContactTarget != null) {
        val contact = verifyContactTarget!!
        val safetyCode = viewModel.computeSafetyNumber(contact.publicKeyBase64)
        AlertDialog(
            onDismissRequest = { verifyContactTarget = null },
            containerColor = Color.White,
            icon = { Icon(Icons.Filled.Security, contentDescription = null, tint = HaufaBluePrimary) },
            title = { Text("Verify ${contact.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Compare this 12-digit E2E safety number with ${contact.displayName} to confirm encryption:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        color = HaufaBlueContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = safetyCode,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily),
                            color = HaufaBluePrimary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.toggleVerifyContact(contact)
                        verifyContactTarget = null
                    }
                ) {
                    Text(if (contact.verifiedSecurityCode) "Mark Unverified" else "Mark Verified")
                }
            },
            dismissButton = {
                TextButton(onClick = { verifyContactTarget = null }) { Text("Close") }
            }
        )
    }

    if (chatContextTarget != null) {
        val target = chatContextTarget!!
        AlertDialog(
            onDismissRequest = { chatContextTarget = null },
            containerColor = Color.White,
            title = { Text(target.displayTitle) },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            viewModel.togglePinChat(target.chat)
                            chatContextTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.PushPin, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (target.isPinned) "Unpin Chat" else "Pin Chat")
                    }
                    TextButton(
                        onClick = {
                            viewModel.toggleMuteChat(target.chat)
                            chatContextTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.VolumeOff, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (target.isMuted) "Unmute Notifications" else "Mute Notifications")
                    }
                    TextButton(
                        onClick = {
                            viewModel.toggleArchiveChat(target.chat)
                            chatContextTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Archive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (target.isArchived) "Unarchive Chat" else "Archive Chat")
                    }
                    TextButton(
                        onClick = {
                            viewModel.deleteChat(target.chat)
                            chatContextTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = HaufaDangerRed)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Chat", color = HaufaDangerRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { chatContextTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ChatsTabContent(
    chatsState: UiState<List<ChatSummaryUi>>,
    selectedFilter: ChatFilterTab,
    currentUserId: String,
    onFilterSelected: (ChatFilterTab) -> Unit,
    onChatClick: (ChatSummaryUi) -> Unit,
    onChatLongClick: (ChatSummaryUi) -> Unit,
    onCreateGroupClick: () -> Unit,
    onStartChatClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatFilterTab.entries.forEach { tab ->
                val label = when (tab) {
                    ChatFilterTab.ALL -> "All"
                    ChatFilterTab.GROUPS -> "Groups"
                    ChatFilterTab.ARCHIVED -> "Archived"
                }
                FilterChip(
                    selected = selectedFilter == tab,
                    onClick = { onFilterSelected(tab) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = HaufaBlueContainer,
                        selectedLabelColor = HaufaBluePrimary
                    )
                )
            }
        }

        when (chatsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = HaufaBluePrimary)
                }
            }
            is UiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = chatsState.message,
                        color = HaufaDangerRed,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            is UiState.Success -> {
                if (chatsState.data.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            tint = HaufaBluePrimary.copy(alpha = 0.45f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No encrypted conversations yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Start a private 1-on-1 chat or create an encrypted group with your contacts.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HaufaTextSecondary
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onStartChatClick) {
                                Text("New Chat")
                            }
                            OutlinedButton(onClick = onCreateGroupClick) {
                                Text("New Group")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(chatsState.data, key = { it.chat.id }) { item ->
                            ChatRowItem(
                                item = item,
                                currentUserId = currentUserId,
                                onClick = { onChatClick(item) },
                                onLongClick = { onChatLongClick(item) }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                color = HaufaOutline.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRowItem(
    item: ChatSummaryUi,
    currentUserId: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val isGroup = item.chat.chatType == ChatType.GROUP.name
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_row_${item.chat.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HaufaAvatar(
            name = item.displayTitle,
            size = 52.dp,
            isGroup = isGroup,
            isOnline = !isGroup
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = HaufaTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatChatTimestamp(item.updatedAtMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = HaufaTextSecondary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.chat.lastMessageSenderId == currentUserId) {
                    DeliveryTicks(status = DeliveryStatus.READ)
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = item.decryptedLastMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HaufaTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.isMuted) {
                    Icon(
                        Icons.Filled.VolumeOff,
                        contentDescription = "Muted",
                        tint = HaufaTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                if (item.isPinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = HaufaBluePrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdatesTabContent(
    statusesState: UiState<List<StatusUpdate>>,
    onCreateTextStatus: () -> Unit,
    onCreatePhotoStatus: () -> Unit,
    onViewStatus: (StatusUpdate) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = HaufaBlueContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HaufaAvatar(name = "My Status", size = 50.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("My Status", style = MaterialTheme.typography.titleMedium, color = HaufaBluePrimary)
                        Text(
                            "Share encrypted text or photo updates",
                            style = MaterialTheme.typography.bodySmall,
                            color = HaufaTextSecondary
                        )
                    }
                    IconButton(onClick = onCreateTextStatus, modifier = Modifier.testTag("status_text_button")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Text status", tint = HaufaBluePrimary)
                    }
                    IconButton(onClick = onCreatePhotoStatus, modifier = Modifier.testTag("status_photo_button")) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = "Photo status", tint = HaufaBluePrimary)
                    }
                }
            }
        }

        item {
            Text(
                text = "Recent Updates",
                style = MaterialTheme.typography.labelLarge,
                color = HaufaTextSecondary
            )
        }

        when (statusesState) {
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = HaufaBluePrimary)
                    }
                }
            }
            is UiState.Error -> {
                item { Text(statusesState.message, color = HaufaDangerRed) }
            }
            is UiState.Success -> {
                if (statusesState.data.isEmpty()) {
                    item {
                        Text(
                            "No status updates from contacts yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HaufaTextSecondary
                        )
                    }
                } else {
                    items(statusesState.data, key = { it.id }) { status ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onViewStatus(status) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HaufaAvatar(name = status.userName, size = 48.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(status.userName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    status.caption.ifBlank { "Photo update" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HaufaTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatChatTimestamp(status.createdAtMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = HaufaTextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallsTabContent(
    callsState: UiState<List<CallRecord>>,
    currentUserId: String,
    onRedial: (CallRecord) -> Unit
) {
    when (callsState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = HaufaBluePrimary)
            }
        }
        is UiState.Error -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(callsState.message, color = HaufaDangerRed)
            }
        }
        is UiState.Success -> {
            if (callsState.data.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = null,
                        tint = HaufaBluePrimary.copy(alpha = 0.45f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No recent encrypted calls", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tap any contact or open a chat to start an end-to-end encrypted voice or video call.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HaufaTextSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(callsState.data, key = { it.id }) { call ->
                        val isOutgoing = call.callerId == currentUserId
                        val peerName = if (isOutgoing) call.calleeName else call.callerName
                        val isMissed = call.status == CallStatus.MISSED.name || call.status == CallStatus.DECLINED.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HaufaAvatar(name = peerName, size = 48.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(peerName, style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = when {
                                            isMissed -> Icons.Filled.CallMissed
                                            isOutgoing -> Icons.Filled.CallMade
                                            else -> Icons.Filled.CallReceived
                                        },
                                        contentDescription = null,
                                        tint = if (isMissed) HaufaDangerRed else HaufaOnlineGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    val durationLabel = if (call.durationSeconds > 0L) " • ${formatDuration(call.durationSeconds)}" else ""
                                    Text(
                                        text = "${call.status.lowercase().replaceFirstChar { it.uppercase() }}$durationLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HaufaTextSecondary
                                    )
                                }
                            }
                            IconButton(onClick = { onRedial(call) }) {
                                Icon(
                                    imageVector = if (call.callType == CallType.VIDEO.name) Icons.Filled.Videocam else Icons.Filled.Call,
                                    contentDescription = "Call back",
                                    tint = HaufaBluePrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsTabContent(
    contactsState: UiState<List<ContactItem>>,
    onStartChat: (uid: String, name: String, pubKey: String) -> Unit,
    onStartCall: (uid: String, name: String, pubKey: String, callType: CallType) -> Unit,
    onAddContactClick: () -> Unit,
    onDeleteContact: (ContactItem) -> Unit,
    onVerifySafetyNumber: (ContactItem) -> Unit
) {
    val contacts = (contactsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Saved Contacts (${contacts.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = HaufaBluePrimary
                )
                OutlinedButton(onClick = onAddContactClick) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Contact")
                }
            }
        }

        if (contacts.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                    border = BorderStroke(1.dp, HaufaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Contacts,
                            contentDescription = null,
                            tint = HaufaBluePrimary.copy(alpha = 0.5f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "No contacts saved yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Add contacts to start private chats, group conversations, and calls.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HaufaTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(onClick = onAddContactClick) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add First Contact")
                        }
                    }
                }
            }
        } else {
            items(contacts, key = { it.contactUid }) { contact ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, HaufaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onStartChat(contact.contactUid, contact.displayName, contact.publicKeyBase64) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HaufaAvatar(name = contact.displayName, size = 46.dp, isOnline = true)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contact.displayName, style = MaterialTheme.typography.titleMedium)
                                if (contact.verifiedSecurityCode) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        Icons.Filled.VerifiedUser,
                                        contentDescription = "Safety number verified",
                                        tint = HaufaBluePrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                contact.phoneNumber?.takeIf { it.isNotBlank() } ?: contact.about.ifBlank { "Available" },
                                style = MaterialTheme.typography.bodySmall,
                                color = HaufaTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onVerifySafetyNumber(contact) }) {
                            Icon(Icons.Filled.Security, contentDescription = "Verify safety number", tint = HaufaBluePrimary)
                        }
                        IconButton(onClick = { onStartCall(contact.contactUid, contact.displayName, contact.publicKeyBase64, CallType.VOICE) }) {
                            Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = HaufaBluePrimary)
                        }
                        IconButton(onClick = { onDeleteContact(contact) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove contact", tint = HaufaTextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewChatDialog(
    contacts: List<ContactItem>,
    onDismiss: () -> Unit,
    onSelectPeer: (uid: String, name: String, pubKey: String) -> Unit,
    onCreateGroup: () -> Unit,
    onAddContact: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Start Private Chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onCreateGroup,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Create New Group")
                }
                HorizontalDivider(color = HaufaOutline)
                if (contacts.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "No contacts yet. Add a contact to start a conversation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HaufaTextSecondary
                        )
                        Button(
                            onClick = onAddContact,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Contact")
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(contacts, key = { it.contactUid }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectPeer(contact.contactUid, contact.displayName, contact.publicKeyBase64)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HaufaAvatar(name = contact.displayName, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(contact.displayName, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun CreateGroupDialog(
    contacts: List<ContactItem>,
    onDismiss: () -> Unit,
    onCreate: (title: String, desc: String, selected: List<ContactItem>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("New Encrypted Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("group_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(200) },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (contacts.isNotEmpty()) {
                    Text("Select Participants", style = MaterialTheme.typography.labelMedium, color = HaufaBluePrimary)
                    LazyColumn(modifier = Modifier.height(160.dp)) {
                        items(contacts, key = { it.contactUid }) { contact ->
                            val checked = contact.contactUid in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedIds.remove(contact.contactUid)
                                        else selectedIds.add(contact.contactUid)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        if (it) selectedIds.add(contact.contactUid)
                                        else selectedIds.remove(contact.contactUid)
                                    }
                                )
                                Text(contact.displayName, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val members = contacts.filter { it.contactUid in selectedIds }
                    onCreate(title, description, members)
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text("Create Group")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddContactDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, phone: String?, about: String) -> Unit
) {
    var nameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var aboutInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Add Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(60) },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_contact_name_input")
                )
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it.take(30) },
                    label = { Text("Phone Number (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_contact_phone_input")
                )
                OutlinedTextField(
                    value = aboutInput,
                    onValueChange = { aboutInput = it.take(100) },
                    label = { Text("Note / About (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_contact_about_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(nameInput, phoneInput, aboutInput) },
                enabled = nameInput.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_contact_button")
            ) {
                Text("Save Contact")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StatusComposerDialog(
    onDismiss: () -> Unit,
    onPost: (caption: String, bgHex: String) -> Unit
) {
    var caption by remember { mutableStateOf("") }
    val palette = listOf("#0A3D91", "#0369A1", "#1E3A8A", "#0F766E", "#7C3AED")
    var selectedHex by remember { mutableStateOf(palette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Post Status Update") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(300) },
                    label = { Text("What's on your mind?") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("status_caption_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { hex ->
                        val color = Color(android.graphics.Color.parseColor(hex))
                        Surface(
                            onClick = { selectedHex = hex },
                            shape = CircleShape,
                            color = color,
                            border = if (selectedHex == hex) BorderStroke(3.dp, Color.Black) else null,
                            modifier = Modifier.size(32.dp)
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPost(caption, selectedHex) },
                enabled = caption.isNotBlank(),
                modifier = Modifier.testTag("post_status_button")
            ) {
                Text("Post")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StatusViewerDialog(
    status: StatusUpdate,
    onDismiss: () -> Unit
) {
    val bgColor = runCatching { Color(android.graphics.Color.parseColor(status.backgroundColorHex)) }
        .getOrDefault(HaufaBluePrimary)
    val imageBytes = remember(status.id, status.imageBase64) {
        status.imageBase64?.let { runCatching { Base64Codec.decode(it) }.getOrNull() }
    }
    val bmp = remember(imageBytes) {
        imageBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = bgColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .clickable { onDismiss() }
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    HaufaAvatar(name = status.userName, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(status.userName, color = Color.White, fontWeight = FontWeight.Bold)
                }

                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Status photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 48.dp)
                    )
                } else {
                    Text(
                        text = status.caption,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}
