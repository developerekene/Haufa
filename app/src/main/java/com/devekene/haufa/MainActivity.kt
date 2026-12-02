package com.devekene.haufa

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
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
import com.devekene.haufa.notifications.HaufaNotificationHelper
import com.devekene.haufa.ui.screens.AuthScreen
import com.devekene.haufa.ui.screens.CallOverlayScreen
import com.devekene.haufa.ui.screens.ChatDetailScreen
import com.devekene.haufa.ui.screens.HomeScreen
import com.devekene.haufa.ui.screens.SettingsScreen
import com.devekene.haufa.ui.theme.HaufaTheme
import com.devekene.haufa.ui.viewmodel.ChatDetailViewModel
import com.devekene.haufa.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HaufaNotificationHelper.ensureChannels(this)
        val initialChatId = intent?.getStringExtra("open_chat_id")
        setContent {
            HaufaTheme {
                HaufaAppRoot(initialChatId = initialChatId)
            }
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
fun HaufaAppRoot(initialChatId: String? = null) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedHaufaNav(
                currentUserId = user.uid,
                initialChatId = initialChatId
            )
        }
    }
}

@Composable
private fun AuthenticatedHaufaNav(
    currentUserId: String,
    initialChatId: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()

    val mainViewModel: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId).apply {
                    firestoreSettings = firestoreSettings {
                        setLocalCacheSettings(persistentCacheSettings { })
                    }
                }
                val cacheDao = HaufaDatabase.getInstance(app).cacheDao()
                val prefs = PreferencesManager(app)
                val repo = HaufaRepository(db, Firebase.auth, cacheDao)
                MainViewModel(repo, prefs, app, currentUserId)
            }
        }
    )

    val myProfile by mainViewModel.myProfile.collectAsStateWithLifecycle()
    val activeCall by mainViewModel.activeCall.collectAsStateWithLifecycle()

    LaunchedEffect(initialChatId) {
        if (!initialChatId.isNullOrBlank()) {
            navController.navigate(HaufaRoutes.chat(initialChatId))
        }
    }

    val performSignOut: () -> Unit = {
        signOutUser(credentialManager = credentialManager, scope = scope)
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
