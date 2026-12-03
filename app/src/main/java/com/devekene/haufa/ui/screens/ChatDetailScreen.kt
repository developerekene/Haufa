package com.devekene.haufa.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devekene.haufa.R
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.ChatType
import com.devekene.haufa.data.model.DecryptedMessageUi
import com.devekene.haufa.data.model.MessageType
import com.devekene.haufa.data.model.UiState
import com.devekene.haufa.ui.components.DeliveryTicks
import com.devekene.haufa.ui.components.HaufaAvatar
import com.devekene.haufa.ui.components.formatMessageTime
import com.devekene.haufa.ui.theme.HaufaBlueContainer
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaChatWallpaper
import com.devekene.haufa.ui.theme.HaufaIncomingBubble
import com.devekene.haufa.ui.theme.HaufaOutgoingBubble
import com.devekene.haufa.ui.theme.HaufaOutline
import com.devekene.haufa.ui.theme.HaufaTextPrimary
import com.devekene.haufa.ui.theme.HaufaTextSecondary
import com.devekene.haufa.ui.theme.JetBrainsMonoFamily
import com.devekene.haufa.ui.viewmodel.ChatDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatDetailViewModel,
    currentUserName: String,
    safetyNumberProvider: (String) -> String,
    onBack: () -> Unit,
    onStartCall: (peerUid: String, peerName: String, peerPublicKey: String, callType: CallType) -> Unit
) {
    BackHandler { onBack() }

    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val replyTarget by viewModel.replyTarget.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var inspectedMessage by remember { mutableStateOf<DecryptedMessageUi?>(null) }
    var zoomedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showSecurityDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.sendImageMessage(uri, inputText, currentUserName)
                inputText = ""
            }
        }
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val chat = (chatState as? UiState.Success)?.data
    val isGroup = chat?.chatType == ChatType.GROUP.name
    val peerUid = chat?.memberUids?.firstOrNull { it != viewModel.currentUserId }.orEmpty()
    val displayTitle = when {
        chat == null -> "Encrypted Chat"
        isGroup -> chat.title
        else -> chat.memberNames[peerUid]?.takeIf { it.isNotBlank() } ?: chat.title
    }
    val peerPubKey = chat?.memberPublicKeys?.get(peerUid).orEmpty()

    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        containerColor = HaufaChatWallpaper,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.White,
                    titleContentColor = HaufaTextPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to chats",
                            tint = HaufaBluePrimary
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showSecurityDialog = true }
                    ) {
                        HaufaAvatar(
                            name = displayTitle,
                            size = 40.dp,
                            isGroup = isGroup,
                            isOnline = !isGroup
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isGroup) "${chat?.memberUids?.size ?: 1} participants • 🔒 E2E"
                                else "🔒 End-to-end encrypted",
                                style = MaterialTheme.typography.bodySmall,
                                color = HaufaBluePrimary,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    if (!isGroup && peerUid.isNotBlank()) {
                        IconButton(
                            onClick = { onStartCall(peerUid, displayTitle, peerPubKey, CallType.VIDEO) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Videocam,
                                contentDescription = "Start encrypted video call",
                                tint = HaufaBluePrimary
                            )
                        }
                        IconButton(
                            onClick = { onStartCall(peerUid, displayTitle, peerPubKey, CallType.VOICE) },
                            modifier = Modifier.testTag("chat_voice_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Call,
                                contentDescription = "Start encrypted voice call",
                                tint = HaufaBluePrimary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showSecurityDialog = true },
                        modifier = Modifier.testTag("chat_security_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = "Verify encryption safety code",
                            tint = HaufaBluePrimary
                        )
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                if (replyTarget != null) {
                    Surface(
                        color = HaufaBlueContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Reply,
                                contentDescription = null,
                                tint = HaufaBluePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = replyTarget?.senderName.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HaufaBluePrimary
                                )
                                Text(
                                    text = replyTarget?.text.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.setReplyTarget(null) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(26.dp),
                        color = Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, HaufaOutline)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("attach_image_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddPhotoAlternate,
                                    contentDescription = "Share encrypted photo",
                                    tint = HaufaBluePrimary
                                )
                            }
                            TextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.type_message_hint),
                                        color = HaufaTextSecondary
                                    )
                                },
                                maxLines = 4,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("message_text_input")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = {
                            if (inputText.isNotBlank() && !isSending) {
                                val text = inputText
                                inputText = ""
                                viewModel.sendTextMessage(text, currentUserName)
                            }
                        },
                        shape = CircleShape,
                        color = HaufaBluePrimary,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("send_message_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send encrypted message",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (val state = messagesState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = HaufaBluePrimary
                    )
                }
                is UiState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = state.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                is UiState.Success -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = HaufaBlueContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .widthIn(max = 360.dp)
                                        .padding(bottom = 6.dp)
                                        .clickable { showSecurityDialog = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = HaufaBluePrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.e2e_notice),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HaufaBluePrimary
                                        )
                                    }
                                }
                            }
                        }

                        items(state.data, key = { it.id }) { msg ->
                            val isMine = msg.senderId == viewModel.currentUserId
                            MessageBubble(
                                message = msg,
                                isMine = isMine,
                                showSenderName = isGroup && !isMine,
                                onLongClick = { inspectedMessage = msg },
                                onImageClick = { bytes -> zoomedImageBytes = bytes }
                            )
                        }
                    }
                }
            }
        }
    }

    if (inspectedMessage != null) {
        val msg = inspectedMessage!!
        AlertDialog(
            onDismissRequest = { inspectedMessage = null },
            containerColor = Color.White,
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Encrypted Message Preview:",
                        style = MaterialTheme.typography.labelMedium,
                        color = HaufaBluePrimary
                    )
                    Surface(
                        color = Color(0xFFF1F5F9),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg.ciphertextPreview.ifBlank { "(Cached locally)" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setReplyTarget(msg)
                        inspectedMessage = null
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reply")
                }
            },
            dismissButton = {
                Row {
                    if (msg.senderId == viewModel.currentUserId && !msg.deletedForAll) {
                        TextButton(
                            onClick = {
                                viewModel.deleteMessageForEveryone(msg.id)
                                inspectedMessage = null
                            }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { inspectedMessage = null }) {
                        Text("Close")
                    }
                }
            }
        )
    }

    if (showSecurityDialog) {
        val code = if (!isGroup && peerPubKey.isNotBlank()) safetyNumberProvider(peerPubKey) else "Group E2E Active"
        AlertDialog(
            onDismissRequest = { showSecurityDialog = false },
            containerColor = Color.White,
            icon = { Icon(Icons.Filled.Security, contentDescription = null, tint = HaufaBluePrimary) },
            title = { Text("End-to-End Encryption") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Messages, images, and calls in \"$displayTitle\" are end-to-end encrypted. Only people in this chat can read or listen to them.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        color = HaufaBlueContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Safety Number",
                                style = MaterialTheme.typography.labelMedium,
                                color = HaufaBluePrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = code,
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily),
                                color = HaufaTextPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSecurityDialog = false }) { Text("Done") }
            }
        )
    }

    if (zoomedImageBytes != null) {
        val bmp = remember(zoomedImageBytes) {
            BitmapFactory.decodeByteArray(zoomedImageBytes, 0, zoomedImageBytes!!.size)
        }
        Dialog(onDismissRequest = { zoomedImageBytes = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black
            ) {
                Box(modifier = Modifier.padding(8.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Zoomed encrypted image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { zoomedImageBytes = null }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: DecryptedMessageUi,
    isMine: Boolean,
    showSenderName: Boolean,
    onLongClick: () -> Unit,
    onImageClick: (ByteArray) -> Unit
) {
    val bubbleColor = if (isMine) HaufaOutgoingBubble else HaufaIncomingBubble
    val alignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart
    val shape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (isMine) 16.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 16.dp
    )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            shadowElevation = if (isMine) 0.dp else 1.dp,
            border = if (isMine) null else BorderStroke(1.dp, HaufaOutline),
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .combinedClickable(
                    onClick = {
                        if (message.mediaBytes != null) onImageClick(message.mediaBytes)
                    },
                    onLongClick = onLongClick
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSenderName) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        color = HaufaBluePrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                if (!message.replyToPreview.isNullOrBlank()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = message.replyToPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = HaufaTextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (message.messageType == MessageType.IMAGE && message.mediaBytes != null) {
                    val bmp = remember(message.id, message.mediaBytes.size) {
                        BitmapFactory.decodeByteArray(message.mediaBytes, 0, message.mediaBytes.size)
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Encrypted shared photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontStyle = if (message.deletedForAll) FontStyle.Italic else FontStyle.Normal
                    ),
                    color = if (message.deletedForAll) HaufaTextSecondary else HaufaTextPrimary
                )

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (message.pendingSync) {
                        Text(
                            text = "Offline queued",
                            fontSize = 10.sp,
                            color = HaufaTextSecondary
                        )
                    }
                    Text(
                        text = formatMessageTime(message.timestampMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = HaufaTextSecondary
                    )
                    if (isMine) {
                        DeliveryTicks(status = message.deliveryStatus)
                    }
                }
            }
        }
    }
}
