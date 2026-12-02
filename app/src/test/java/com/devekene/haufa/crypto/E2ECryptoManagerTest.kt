package com.devekene.haufa.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class E2ECryptoManagerTest {

    private val crypto = E2ECryptoManager()

    @Test
    fun `1-on-1 message encryption and decryption round trip succeeds`() {
        val alice = crypto.generateIdentityKeyPair()
        val bob = crypto.generateIdentityKeyPair()
        val memberKeys = mapOf(
            "alice" to alice.publicKeyBase64,
            "bob" to bob.publicKeyBase64
        )

        val secretMessage = "Hey Bob, meeting at 4 PM! 🔒"
        val encrypted = crypto.encryptForMembers(
            plaintext = secretMessage,
            myUid = "alice",
            myPrivateKeyBase64 = alice.privateKeyBase64,
            memberPublicKeys = memberKeys
        )

        assertNotEquals(secretMessage, encrypted.ciphertextBase64)

        val bobDecrypted = crypto.decryptMessage(
            ciphertextBase64 = encrypted.ciphertextBase64,
            ivBase64 = encrypted.ivBase64,
            encryptedKeys = encrypted.encryptedKeys,
            myUid = "bob",
            myPrivateKeyBase64 = bob.privateKeyBase64,
            senderPublicKeyBase64 = alice.publicKeyBase64
        )
        assertEquals(secretMessage, bobDecrypted)

        val aliceDecrypted = crypto.decryptMessage(
            ciphertextBase64 = encrypted.ciphertextBase64,
            ivBase64 = encrypted.ivBase64,
            encryptedKeys = encrypted.encryptedKeys,
            myUid = "alice",
            myPrivateKeyBase64 = alice.privateKeyBase64,
            senderPublicKeyBase64 = alice.publicKeyBase64
        )
        assertEquals(secretMessage, aliceDecrypted)
    }

    @Test
    fun `group chat encryption allows all group members and blocks outsiders`() {
        val alice = crypto.generateIdentityKeyPair()
        val bob = crypto.generateIdentityKeyPair()
        val carol = crypto.generateIdentityKeyPair()
        val eve = crypto.generateIdentityKeyPair()

        val groupKeys = mapOf(
            "alice" to alice.publicKeyBase64,
            "bob" to bob.publicKeyBase64,
            "carol" to carol.publicKeyBase64
        )

        val groupMessage = "Welcome to Haufa Engineering Group!"
        val encrypted = crypto.encryptForMembers(
            plaintext = groupMessage,
            myUid = "alice",
            myPrivateKeyBase64 = alice.privateKeyBase64,
            memberPublicKeys = groupKeys
        )

        assertEquals(
            groupMessage,
            crypto.decryptMessage(
                encrypted.ciphertextBase64,
                encrypted.ivBase64,
                encrypted.encryptedKeys,
                "bob",
                bob.privateKeyBase64,
                alice.publicKeyBase64
            )
        )
        assertEquals(
            groupMessage,
            crypto.decryptMessage(
                encrypted.ciphertextBase64,
                encrypted.ivBase64,
                encrypted.encryptedKeys,
                "carol",
                carol.privateKeyBase64,
                alice.publicKeyBase64
            )
        )

        assertThrows(IllegalStateException::class.java) {
            crypto.decryptMessage(
                encrypted.ciphertextBase64,
                encrypted.ivBase64,
                encrypted.encryptedKeys,
                "eve",
                eve.privateKeyBase64,
                alice.publicKeyBase64
            )
        }
    }

    @Test
    fun `encrypted image media bytes decrypt identically`() {
        val alice = crypto.generateIdentityKeyPair()
        val bob = crypto.generateIdentityKeyPair()
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 0xD9.toByte())

        val (textEnc, mediaEnc) = crypto.encryptMessageWithMedia(
            plaintext = "Check out this photo",
            mediaBytes = fakeJpeg,
            myUid = "alice",
            myPrivateKeyBase64 = alice.privateKeyBase64,
            memberPublicKeys = mapOf("alice" to alice.publicKeyBase64, "bob" to bob.publicKeyBase64)
        )

        val decryptedBytes = crypto.decryptMediaBytes(
            cipherMediaBase64 = mediaEnc.cipherMediaBase64,
            mediaIvBase64 = mediaEnc.mediaIvBase64,
            encryptedKeys = textEnc.encryptedKeys,
            myUid = "bob",
            myPrivateKeyBase64 = bob.privateKeyBase64,
            senderPublicKeyBase64 = alice.publicKeyBase64
        )
        assertArrayEquals(fakeJpeg, decryptedBytes)
    }

    @Test
    fun `safety number is symmetric regardless of key order`() {
        val alice = crypto.generateIdentityKeyPair()
        val bob = crypto.generateIdentityKeyPair()

        val codeAB = crypto.computeSafetyNumber(alice.publicKeyBase64, bob.publicKeyBase64)
        val codeBA = crypto.computeSafetyNumber(bob.publicKeyBase64, alice.publicKeyBase64)

        assertEquals(codeAB, codeBA)
        assertEquals(14, codeAB.length) // "XXXX XXXX XXXX"
    }
}
