package com.devekene.haufa

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.devekene.haufa.data.local.HaufaDatabase
import com.devekene.haufa.data.local.HaufaRepository
import com.devekene.haufa.data.local.LocalChatEntity
import com.devekene.haufa.data.local.LocalMessageEntity
import com.devekene.haufa.data.model.CallType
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
    private lateinit var repository: HaufaRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, HaufaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = HaufaRepository(db.haufaDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app resources configure Haufa name locally`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Haufa", context.getString(R.string.app_name))
    }

    @Test
    fun `local room database persists chats, contacts, encrypted messages, statuses, and calls`() = runTest {
        val dao = db.haufaDao()
        val myKeys = repository.cryptoManager.generateIdentityKeyPair()
        val profile = repository.createOrEnsureProfile(
            userId = "local_u1",
            displayName = "Ekene",
            phoneNumber = "+15550001111",
            about = "Building Haufa",
            publicKeyBase64 = myKeys.publicKeyBase64
        )
        val contactResult = repository.addLocalContact("local_u1", "Ada", "+15552223333", "Friend")
        assertTrue(contactResult.isSuccess)
        val contact = contactResult.getOrThrow()

        val chatResult = repository.openOrCreateDirectChat(
            ownerProfile = profile,
            peerUid = contact.contactUid,
            peerName = contact.displayName,
            peerPublicKey = contact.publicKeyBase64
        )
        assertTrue(chatResult.isSuccess)
        val chatId = chatResult.getOrThrow()

        val chat = dao.getChat(chatId)
        assertEquals("Ada", chat?.title)

        repository.sendEncryptedTextMessage(
            ownerUid = "local_u1",
            chat = repository.observeChat(chatId).first()!!,
            senderName = "Ekene",
            identityKeyPair = myKeys,
            plaintext = "Hello locally!"
        )
        val messages = repository.observeMessages(chatId, "local_u1").first()
        assertEquals(1, messages.size)
        val decrypted = repository.cryptoManager.decryptMessage(
            ciphertextBase64 = messages.first().ciphertext,
            ivBase64 = messages.first().iv,
            encryptedKeys = messages.first().encryptedKeys,
            myUid = "local_u1",
            myPrivateKeyBase64 = myKeys.privateKeyBase64,
            senderPublicKeyBase64 = myKeys.publicKeyBase64
        )
        assertEquals("Hello locally!", decrypted)

        repository.postStatusUpdate("local_u1", "Ekene", "Local status", "#0A3D91", null)
        assertEquals(1, repository.observeStatuses("local_u1").first().size)

        val call = repository.startCall(profile, contact.contactUid, contact.displayName, contact.publicKeyBase64, CallType.VOICE)
        assertTrue(call.isSuccess)
        assertEquals(1, repository.observeCalls("local_u1").first().size)
    }

    @Test
    fun `auth screen renders local profile setup and enables button when name entered`() {
        composeTestRule.setContent {
            HaufaTheme {
                AuthScreen(onSetupComplete = { _, _, _ -> })
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("display_name_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("local_continue_button").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("display_name_input").performTextInput("Ekene")
        composeTestRule.onNodeWithTag("local_continue_button").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `main activity launches cleanly without crashing`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(!activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
