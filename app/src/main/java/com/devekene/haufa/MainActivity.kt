package com.devekene.haufa

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.devekene.haufa.data.local.HaufaDatabase
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.data.remote.HaufaRepository
import com.devekene.haufa.data.remote.authStateFlow
import com.devekene.haufa.data.remote.signOutUser
import com.devekene.haufa.notifications.ActiveChatTracker
import com.devekene.haufa.notifications.HaufaBackgroundSyncWorker
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.ui.screens.AuthScreen
import com.devekene.haufa.ui.screens.CallOverlayScreen
import com.devekene.haufa.ui.screens.ChatDetailScreen
import com.devekene.haufa.ui.screens.HomeScreen
import com.devekene.haufa.ui.screens.SettingsScreen
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaOutline
import com.devekene.haufa.ui.theme.HaufaTextSecondary
import com.devekene.haufa.ui.theme.HaufaTheme
import com.devekene.haufa.ui.viewmodel.ChatDetailViewModel
import com.devekene.haufa.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {
    private var pendingChatId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching { HaufaNotificationHelper.ensureChannels(this) }
        pendingChatId = intent?.getStringExtra("open_chat_id")
        setContent {
            HaufaTheme {
                HaufaAppRoot(
                    initialChatId = pendingChatId,
                    onInitialChatHandled = { pendingChatId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val chatId = intent.getStringExtra("open_chat_id")
        if (!chatId.isNullOrBlank()) {
            pendingChatId = chatId
        }
    }
}

private object HaufaRoutes {
    const val HOME = "home"
    const val CHAT = "chat/{chatId}"
    const val SETTINGS = "settings"
    fun chat(chatId: String) = "chat/$chatId"
}

@Composable
fun HaufaAppRoot(
    initialChatId: String? = null,
    onInitialChatHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> ActiveChatTracker.isAppInForeground = true
                Lifecycle.Event.ON_STOP -> ActiveChatTracker.isAppInForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ActiveChatTracker.isAppInForeground = false
        }
    }

    val appContext = remember(context) { context.applicationContext ?: context }
    var initAttempt by remember { mutableStateOf(0) }
    val firebaseInitError = remember(appContext, initAttempt) {
        checkOrInitializeFirebase(appContext)
    }
    if (firebaseInitError != null) {
        FirebaseNotConfiguredScreen(
            packageName = appContext.packageName,
            diagnostic = firebaseInitError,
            onRetry = { initAttempt += 1 }
        )
        return
    }

    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedHaufaNav(
                currentUserId = user.uid,
                initialChatId = initialChatId,
                onInitialChatHandled = onInitialChatHandled
            )
        }
    }
}

private fun checkOrInitializeFirebase(appContext: android.content.Context): String? {
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return null
    return try {
        val defaultInit = FirebaseApp.initializeApp(appContext)
        if (defaultInit != null || FirebaseApp.getApps(appContext).isNotEmpty()) {
            return null
        }
        val options = FirebaseOptions.fromResource(appContext)
        if (options == null) {
            "Firebase resource values (google_app_id / project_id) were not compiled into this APK for package '${appContext.packageName}'."
        } else {
            FirebaseApp.initializeApp(appContext, options)
            if (FirebaseApp.getApps(appContext).isNotEmpty()) null
            else "FirebaseApp.initializeApp returned null for package '${appContext.packageName}'."
        }
    } catch (e: Exception) {
        "Firebase init failed (${e::class.java.simpleName}): ${e.localizedMessage ?: "unknown error"}"
    }
}

@Composable
private fun FirebaseNotConfiguredScreen(
    packageName: String,
    diagnostic: String,
    onRetry: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        color = Color.White
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_haufa_handshake_1796254381116),
                    contentDescription = "Haufa logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(20.dp))
                )
                Text(
                    text = "Firebase Setup Required",
                    style = MaterialTheme.typography.headlineMedium,
                    color = HaufaBluePrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = diagnostic,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HaufaTextSecondary,
                    textAlign = TextAlign.Center
                )
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                    border = BorderStroke(1.dp, HaufaOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "1. Place google-services.json (matching $packageName) directly inside the app/ folder.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "2. Run Build > Clean Project, then Build > Rebuild Project in Android Studio (or regenerate the APK).",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "3. Uninstall any older build from your device before installing the new APK.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(onClick = onRetry) {
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedHaufaNav(
    currentUserId: String,
    initialChatId: String?,
    onInitialChatHandled: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val navController = rememberNavController()

    val mainViewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId).apply {
                    runCatching {
                        firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(persistentCacheSettings { })
                        }
                    }
                }
                val cacheDao = HaufaDatabase.getInstance(app).cacheDao()
                val prefs = PreferencesManager(app)
                val repo = HaufaRepository(db, Firebase.auth, cacheDao)
                MainViewModel(repo, prefs, app, currentUserId)
            }
        }
    )

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            mainViewModel.setNotificationsEnabled(granted)
        }
    )

    LaunchedEffect(currentUserId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !HaufaNotificationHelper.hasNotificationPermission(context)
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val myProfile by mainViewModel.myProfile.collectAsStateWithLifecycle()
    val activeCall by mainViewModel.activeCall.collectAsStateWithLifecycle()

    LaunchedEffect(initialChatId) {
        if (!initialChatId.isNullOrBlank()) {
            navController.navigate(HaufaRoutes.chat(initialChatId)) {
                launchSingleTop = true
            }
            onInitialChatHandled()
        }
    }

    val performSignOut: () -> Unit = {
        HaufaBackgroundSyncWorker.cancel(context)
        runCatching { FirebaseMessaging.getInstance().unsubscribeFromTopic("user_$currentUserId") }
        if (credentialManager != null) {
            signOutUser(credentialManager = credentialManager, scope = scope)
        } else {
            runCatching { Firebase.auth.signOut() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = HaufaRoutes.HOME
        ) {
            composable(HaufaRoutes.HOME) {
                HomeScreen(
                    viewModel = mainViewModel,
                    onOpenChat = { chatId ->
                        navController.navigate(HaufaRoutes.chat(chatId))
                    },
                    onOpenSettings = {
                        navController.navigate(HaufaRoutes.SETTINGS)
                    },
                    onSignOut = performSignOut
                )
            }

            composable(
                route = HaufaRoutes.CHAT,
                arguments = listOf(navArgument("chatId") { type = NavType.StringType })
            ) { backStackEntry ->
                val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
                DisposableEffect(chatId) {
                    ActiveChatTracker.activeChatId = chatId
                    onDispose {
                        if (ActiveChatTracker.activeChatId == chatId) {
                            ActiveChatTracker.activeChatId = null
                        }
                    }
                }
                val detailViewModel: ChatDetailViewModel = viewModel(
                    key = "${currentUserId}_$chatId",
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY])
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            val cacheDao = HaufaDatabase.getInstance(app).cacheDao()
                            val prefs = PreferencesManager(app)
                            val repo = HaufaRepository(db, Firebase.auth, cacheDao)
                            ChatDetailViewModel(repo, prefs, app, chatId, currentUserId)
                        }
                    }
                )
                ChatDetailScreen(
                    viewModel = detailViewModel,
                    currentUserName = myProfile?.displayName ?: "Haufa User",
                    safetyNumberProvider = { peerKey -> mainViewModel.computeSafetyNumber(peerKey) },
                    onBack = { navController.popBackStack() },
                    onStartCall = { peerUid, peerName, peerPubKey, callType ->
                        mainViewModel.initiateCall(peerUid, peerName, peerPubKey, callType)
                    }
                )
            }

            composable(HaufaRoutes.SETTINGS) {
                SettingsScreen(
                    viewModel = mainViewModel,
                    onBack = { navController.popBackStack() },
                    onSignOut = performSignOut
                )
            }
        }

        if (activeCall != null) {
            CallOverlayScreen(
                call = activeCall!!,
                currentUserId = currentUserId,
                onAcceptCall = { mainViewModel.acceptActiveCall() },
                onEndCall = { duration -> mainViewModel.endActiveCall(duration) }
            )
        }
    }
}
