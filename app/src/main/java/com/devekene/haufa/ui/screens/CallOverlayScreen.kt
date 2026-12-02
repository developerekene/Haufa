package com.devekene.haufa.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.devekene.haufa.data.model.CallRecord
import com.devekene.haufa.data.model.CallStatus
import com.devekene.haufa.data.model.CallType
import com.devekene.haufa.ui.components.HaufaAvatar
import com.devekene.haufa.ui.components.formatDuration
import com.devekene.haufa.ui.theme.HaufaBlueBright
import com.devekene.haufa.ui.theme.HaufaBlueDark
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaDangerRed
import com.devekene.haufa.ui.theme.HaufaOnlineGreen
import com.devekene.haufa.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

@Composable
fun CallOverlayScreen(
    call: CallRecord,
    currentUserId: String,
    onAcceptCall: () -> Unit,
    onEndCall: (durationSeconds: Long) -> Unit
) {
    val context = LocalContext.current
    val isIncoming = call.calleeId == currentUserId && call.status == CallStatus.RINGING.name
    val peerName = if (call.callerId == currentUserId) call.calleeName else call.callerName

    var isMuted by remember { mutableStateOf(false) }
    var isSpeaker by remember { mutableStateOf(call.callType == CallType.VIDEO.name) }
    var isVideoEnabled by remember { mutableStateOf(call.callType == CallType.VIDEO.name) }
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> micGranted = granted }
    )

    LaunchedEffect(Unit) {
        if (!micGranted) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(call.status) {
        if (call.status == CallStatus.CONNECTED.name) {
            while (true) {
                delay(1000L)
                elapsedSeconds += 1L
            }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(HaufaBlueDark, HaufaBluePrimary, Color(0xFF0A2E5C))
                )
            )
            .safeDrawingPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "End-to-end encrypted ${call.callType.lowercase()} call",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "Safety Code: ${call.safetyNumber}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.scale(if (call.status == CallStatus.RINGING.name) pulseScale else 1f)) {
                    HaufaAvatar(name = peerName, size = 112.dp)
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = when {
                        isIncoming -> "Incoming ${call.callType.lowercase()} call..."
                        call.status == CallStatus.CONNECTED.name -> formatDuration(elapsedSeconds)
                        else -> "Ringing..."
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )

                if (!micGranted) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Microphone permission needed for live audio",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }

            if (isIncoming) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CallCircleAction(
                        icon = Icons.Filled.CallEnd,
                        label = "Decline",
                        containerColor = HaufaDangerRed,
                        testTag = "decline_call_button",
                        onClick = { onEndCall(0L) }
                    )
                    CallCircleAction(
                        icon = Icons.Filled.Call,
                        label = "Accept",
                        containerColor = HaufaOnlineGreen,
                        testTag = "accept_call_button",
                        onClick = onAcceptCall
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CallCircleAction(
                            icon = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (isMuted) "Unmute" else "Mute",
                            containerColor = if (isMuted) Color.White else HaufaBlueBright.copy(alpha = 0.45f),
                            iconTint = if (isMuted) HaufaBluePrimary else Color.White,
                            testTag = "mute_call_button",
                            onClick = { isMuted = !isMuted }
                        )
                        CallCircleAction(
                            icon = if (isVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            label = "Video",
                            containerColor = if (isVideoEnabled) Color.White else HaufaBlueBright.copy(alpha = 0.45f),
                            iconTint = if (isVideoEnabled) HaufaBluePrimary else Color.White,
                            testTag = "video_toggle_button",
                            onClick = { isVideoEnabled = !isVideoEnabled }
                        )
                        CallCircleAction(
                            icon = Icons.Filled.VolumeUp,
                            label = "Speaker",
                            containerColor = if (isSpeaker) Color.White else HaufaBlueBright.copy(alpha = 0.45f),
                            iconTint = if (isSpeaker) HaufaBluePrimary else Color.White,
                            testTag = "speaker_call_button",
                            onClick = { isSpeaker = !isSpeaker }
                        )
                    }

                    CallCircleAction(
                        icon = Icons.Filled.CallEnd,
                        label = "End Call",
                        containerColor = HaufaDangerRed,
                        testTag = "end_call_button",
                        onClick = { onEndCall(elapsedSeconds) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallCircleAction(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    iconTint: Color = Color.White,
    testTag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = containerColor,
            modifier = Modifier
                .size(64.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White
        )
    }
}
