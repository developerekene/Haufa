package com.devekene.haufa

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.devekene.haufa.data.local.CachedChatEntity
import com.devekene.haufa.data.local.CachedMessageEntity
import com.devekene.haufa.data.local.HaufaDatabase
import com.devekene.haufa.ui.screens.AuthScreen
import com.devekene.haufa.ui.theme.HaufaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HaufaRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var db: HaufaDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(context)
        }
        db = Room.inMemoryDatabaseBuilder(context, HaufaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app resources configure Haufa name and named firestore database`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Haufa", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }

    @Test
    fun `offline room cache stores and queries chats and pending outbox messages`() = runTest {
        val dao = db.cacheDao()
        dao.upsertChats(
            listOf(
                CachedChatEntity(
                    id = "chat_1",
                    ownerUid = "u1",
                    chatType = "GROUP",
                    title = "Haufa Team",
                    description = "Design sync",
                    lastMessagePreview = "Ready!",
                    lastMessageType = "TEXT",
                    lastMessageSenderId = "u1",
                    updatedAtMillis = 1000L,
                    isPinned = true,
                    isMuted = false,
                    isArchived = false,
                    memberCount = 3
                )
            )
        )
        dao.upsertMessage(
            CachedMessageEntity(
                id = "msg_offline_1",
                chatId = "chat_1",
                ownerUid = "u1",
                senderId = "u1",
                senderName = "Ekene",
                messageType = "TEXT",
                decryptedText = "Queued while offline",
                mediaUriOrBase64 = null,
                deliveryStatus = "SENT",
                replyToPreview = null,
                createdAtMillis = 1500L,
                pendingSync = true,
                edited = false,
                deletedForAll = false
            )
        )

        val chats = dao.observeChats("u1").first()
        val outbox = dao.getPendingOutboxMessages("u1")
        assertEquals(1, chats.size)
        assertEquals("Haufa Team", chats.first().title)
        assertEquals(1, outbox.size)
        assertEquals("Queued while offline", outbox.first().decryptedText)
    }

    @Test
    fun `auth screen renders Google sign-in and reveals Phone OTP inputs`() {
        composeTestRule.setContent {
            HaufaTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("toggle_phone_auth_button").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_number_input").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("send_otp_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `main activity launches cleanly without crashing`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(!activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
