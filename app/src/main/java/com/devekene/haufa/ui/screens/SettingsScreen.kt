package com.devekene.haufa.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.ui.components.HaufaAvatar
import com.devekene.haufa.ui.theme.HaufaBlueContainer
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaDangerRed
import com.devekene.haufa.ui.theme.HaufaOutline
import com.devekene.haufa.ui.theme.HaufaTextSecondary
import com.devekene.haufa.ui.theme.JetBrainsMonoFamily
import com.devekene.haufa.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onSignOut: () -> Unit
) {
    BackHandler { onBack() }

    val profile by viewModel.myProfile.collectAsStateWithLifecycle()
    val keys by viewModel.identityKeyPair.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val readReceiptsEnabled by viewModel.readReceiptsEnabled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var nameInput by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var aboutInput by remember(profile?.about) { mutableStateOf(profile?.about ?: "Hey there! I am using Haufa.") }
    var phoneInput by remember(profile?.phoneNumber) { mutableStateOf(profile?.phoneNumber ?: "") }
    var discoverable by remember(profile?.discoverable) { mutableStateOf(profile?.discoverable ?: true) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.setNotificationsEnabled(granted)
            if (!granted) {
                scope.launch { snackbarHostState.showSnackbar("Enable notification permission in system settings for alerts.") }
            }
        }
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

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
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = HaufaBluePrimary
                        )
                    }
                },
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                    border = BorderStroke(1.dp, HaufaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HaufaAvatar(name = nameInput.ifBlank { "H" }, size = 60.dp, isOnline = true)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile?.displayName ?: "Haufa User",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = profile?.email ?: profile?.phoneNumber ?: viewModel.currentUserId,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HaufaTextSecondary
                                )
                            }
                        }

                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it.take(60) },
                            label = { Text("Display Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_name_input")
                        )

                        OutlinedTextField(
                            value = aboutInput,
                            onValueChange = { aboutInput = it.take(140) },
                            label = { Text("About") },
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_about_input")
                        )

                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it.take(30) },
                            label = { Text("Phone Number (optional)") },
                            placeholder = { Text("+15551234567") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_phone_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Discoverable in Directory", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Allow contacts to find your public key",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HaufaTextSecondary
                                )
                            }
                            Switch(
                                checked = discoverable,
                                onCheckedChange = { discoverable = it }
                            )
                        }

                        Button(
                            onClick = {
                                viewModel.updateProfile(nameInput, aboutInput, phoneInput, discoverable)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_profile_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Profile")
                        }
                    }
                }

                // Shareable Haufa ID & Public Key
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = HaufaBlueContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Key, contentDescription = null, tint = HaufaBluePrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Your Haufa ID & E2E Public Key",
                                style = MaterialTheme.typography.titleMedium,
                                color = HaufaBluePrimary
                            )
                        }
                        Text(
                            text = "Share your Haufa ID so friends can add you and verify your ECDH P-256 identity key:",
                            style = MaterialTheme.typography.bodySmall,
                            color = HaufaTextSecondary
                        )
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = viewModel.currentUserId,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(viewModel.currentUserId))
                                        scope.launch { snackbarHostState.showSnackbar("Haufa ID copied") }
                                    },
                                    modifier = Modifier.testTag("copy_haufa_id_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy Haufa ID", tint = HaufaBluePrimary)
                                }
                            }
                        }
                        Text(
                            text = "Key Fingerprint: ${keys?.publicKeyBase64?.take(32) ?: "Generating..."}...",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = HaufaBluePrimary
                        )
                    }
                }

                // Notifications & Offline Storage
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, HaufaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, tint = HaufaBluePrimary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Push Notifications", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Alert on new encrypted messages & calls",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HaufaTextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = notificationsEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !HaufaNotificationHelper.hasNotificationPermission(context)
                                    ) {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        viewModel.setNotificationsEnabled(enable)
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Read Receipts (Blue Ticks)", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Send and view double-blue read checkmarks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HaufaTextSecondary
                                )
                            }
                            Switch(
                                checked = readReceiptsEnabled,
                                onCheckedChange = { viewModel.setReadReceiptsEnabled(it) }
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Storage, contentDescription = null, tint = HaufaBluePrimary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Offline Storage Active", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Room local database + Firestore offline persistence enabled",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HaufaTextSecondary
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, HaufaDangerRed),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HaufaDangerRed),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
