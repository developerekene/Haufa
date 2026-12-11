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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.devekene.haufa.data.local.HaufaRepository
import com.devekene.haufa.data.local.PreferencesManager
import com.devekene.haufa.notifications.ActiveChatTracker
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.ui.screens.AuthScreen
import com.devekene.haufa.ui.screens.CallOverlayScreen
import com.devekene.haufa.ui.screens.ChatDetailScreen
import com.devekene.haufa.ui.screens.HomeScreen
import com.devekene.haufa.ui.screens.SettingsScreen
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaTheme
import com.devekene.haufa.ui.viewmodel.ChatDetailViewModel
import com.devekene.haufa.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import java.util.UUID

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

private const val SESSION_LOADING = "__SESSION_LOADING__"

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
    val prefs = remember(appContext) { PreferencesManager(appContext) }
    val db = remember(appContext) { HaufaDatabase.getInstance(appContext) }
    val repository = remember(db) { HaufaRepository(db.haufaDao()) }
    val scope = rememberCoroutineScope()

    val sessionUserId by prefs.currentUserIdFlow().collectAsStateWithLifecycle(initialValue = SESSION_LOADING)
    var isCreatingProfile by remember { mutableStateOf(false) }

    when {
        sessionUserId == SESSION_LOADING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = HaufaBluePrimary)
            }
        }
        sessionUserId.isNullOrBlank() -> {
            AuthScreen(
                isCreatingProfile = isCreatingProfile,
                onSetupComplete = { name, phone, about ->
                    isCreatingProfile = true
                    scope.launch {
                        val userId = "local_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        val keys = prefs.getOrCreateIdentityKeyPair(userId, repository.cryptoManager)
                        repository.createOrEnsureProfile(
                            userId = userId,
                            displayName = name,
                            phoneNumber = phone,
                            about = about,
                            publicKeyBase64 = keys.publicKeyBase64
                        )
                        prefs.setCurrentUserId(userId)
                        isCreatingProfile = false
                    }
                }
            )
        }
        else -> {
            val activeUserId = sessionUserId!!
            key(activeUserId) {
                LocalHaufaNav(
                    currentUserId = activeUserId,
                    initialChatId = initialChatId,
                    onInitialChatHandled = onInitialChatHandled,
                    onSignOut = {
                        scope.launch {
                            prefs.setCurrentUserId(null)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LocalHaufaNav(
    currentUserId: String,
    initialChatId: String?,
    onInitialChatHandled: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    val mainViewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dao = HaufaDatabase.getInstance(app).haufaDao()
                val prefs = PreferencesManager(app)
                val repo = HaufaRepository(dao)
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
                    onSignOut = onSignOut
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
                            val dao = HaufaDatabase.getInstance(app).haufaDao()
                            val prefs = PreferencesManager(app)
                            val repo = HaufaRepository(dao)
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
                    onSignOut = onSignOut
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
