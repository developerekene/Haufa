package com.devekene.haufa.crypto

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class IdentityKeyPair(
    val publicKeyBase64: String,
    val privateKeyBase64: String
)

data class EncryptedPayload(
    val ciphertextBase64: String,
    val ivBase64: String,
    val encryptedKeys: Map<String, String>
)

data class EncryptedMediaPayload(
    val cipherMediaBase64: String,
    val mediaIvBase64: String
)

/**
 * Real End-to-End Encryption engine using ECDH (secp256r1 / P-256) key exchange
 * combined with SHA-256 key derivation and AES-256-GCM authenticated encryption.
 *
 * Every message generates a fresh 256-bit Content Encryption Key (CEK). The CEK
 * encrypts the plaintext (and optional image payload), and is then individually
 * wrapped for each chat participant using ECDH shared secrets so both 1-on-1
 * and multi-member group chats remain strictly end-to-end encrypted.
 */
class E2ECryptoManager {

    private val secureRandom = SecureRandom()

    fun generateIdentityKeyPair(): IdentityKeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp: KeyPair = kpg.generateKeyPair()
        return IdentityKeyPair(
            publicKeyBase64 = Base64Codec.encode(kp.public.encoded),
            privateKeyBase64 = Base64Codec.encode(kp.private.encoded)
        )
    }

    fun decodePublicKey(base64: String): PublicKey {
        val bytes = Base64Codec.decode(base64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    fun decodePrivateKey(base64: String): PrivateKey {
        val bytes = Base64Codec.decode(base64)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    /**
     * Derives a 256-bit AES key between local private key and peer public key via ECDH + SHA-256.
     */
    fun deriveSharedAesKey(myPrivateKeyBase64: String, peerPublicKeyBase64: String): SecretKey {
        val myPriv = decodePrivateKey(myPrivateKeyBase64)
        val peerPub = decodePublicKey(peerPublicKeyBase64)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(myPriv)
        agreement.doPhase(peerPub, true)
        val sharedSecret = agreement.generateSecret()
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("haufa-e2e-v1".toByteArray(Charsets.UTF_8))
        val derivedBytes = digest.digest(sharedSecret)
        return SecretKeySpec(derivedBytes, "AES")
    }

    /**
     * Generates a deterministic 12-digit E2E Safety Number from two identity public keys
     * so users can verify chat & call authenticity in person or over voice.
     */
    fun computeSafetyNumber(publicKeyA: String, publicKeyB: String): String {
        val sorted = listOf(publicKeyA, publicKeyB).sorted()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${sorted[0]}:${sorted[1]}".toByteArray(Charsets.UTF_8))
        val digits = StringBuilder(12)
        for (i in 0 until 12) {
            val v = (digest[i].toInt() and 0xFF) % 10
            digits.append(v)
        }
        return digits.toString().chunked(4).joinToString(" ")
    }

    /**
     * Encrypts plaintext for a list of recipients (including sender) using a fresh AES-256-GCM key,
     * wrapping the message key for every member that has a valid public key.
     */
    fun encryptForMembers(
        plaintext: String,
        myUid: String,
        myPrivateKeyBase64: String,
        memberPublicKeys: Map<String, String>
    ): EncryptedPayload {
        val cek = generateMessageAesKey()
        val iv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, cek, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val wrappedKeys = wrapCekForMembers(cek, myUid, myPrivateKeyBase64, memberPublicKeys)
        return EncryptedPayload(
            ciphertextBase64 = Base64Codec.encode(ciphertext),
            ivBase64 = Base64Codec.encode(iv),
            encryptedKeys = wrappedKeys
        )
    }

    /**
     * Encrypts both text caption and binary image bytes under the same freshly generated CEK.
     */
    fun encryptMessageWithMedia(
        plaintext: String,
        mediaBytes: ByteArray,
        myUid: String,
        myPrivateKeyBase64: String,
        memberPublicKeys: Map<String, String>
    ): Pair<EncryptedPayload, EncryptedMediaPayload> {
        val cek = generateMessageAesKey()

        val textIv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
        val textCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        textCipher.init(Cipher.ENCRYPT_MODE, cek, GCMParameterSpec(GCM_TAG_BITS, textIv))
        val textCipherBytes = textCipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val mediaIv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
        val mediaCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        mediaCipher.init(Cipher.ENCRYPT_MODE, cek, GCMParameterSpec(GCM_TAG_BITS, mediaIv))
        val mediaCipherBytes = mediaCipher.doFinal(mediaBytes)

        val wrappedKeys = wrapCekForMembers(cek, myUid, myPrivateKeyBase64, memberPublicKeys)
        return EncryptedPayload(
            ciphertextBase64 = Base64Codec.encode(textCipherBytes),
            ivBase64 = Base64Codec.encode(textIv),
            encryptedKeys = wrappedKeys
        ) to EncryptedMediaPayload(
            cipherMediaBase64 = Base64Codec.encode(mediaCipherBytes),
            mediaIvBase64 = Base64Codec.encode(mediaIv)
        )
    }

    fun decryptMessage(
        ciphertextBase64: String,
        ivBase64: String,
        encryptedKeys: Map<String, String>,
        myUid: String,
        myPrivateKeyBase64: String,
        senderPublicKeyBase64: String
    ): String {
        val cek = unwrapCek(encryptedKeys, myUid, myPrivateKeyBase64, senderPublicKeyBase64)
        val iv = Base64Codec.decode(ivBase64)
        val cipherBytes = Base64Codec.decode(ciphertextBase64)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, cek, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return plainBytes.toString(Charsets.UTF_8)
    }

    fun decryptMediaBytes(
        cipherMediaBase64: String,
        mediaIvBase64: String,
        encryptedKeys: Map<String, String>,
        myUid: String,
        myPrivateKeyBase64: String,
        senderPublicKeyBase64: String
    ): ByteArray {
        val cek = unwrapCek(encryptedKeys, myUid, myPrivateKeyBase64, senderPublicKeyBase64)
        val iv = Base64Codec.decode(mediaIvBase64)
        val cipherBytes = Base64Codec.decode(cipherMediaBase64)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, cek, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }

    private fun generateMessageAesKey(): SecretKey {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256, secureRandom)
        return kg.generateKey()
    }

    private fun wrapCekForMembers(
        cek: SecretKey,
        myUid: String,
        myPrivateKeyBase64: String,
        memberPublicKeys: Map<String, String>
    ): Map<String, String> {
        val wrapped = mutableMapOf<String, String>()
        for ((uid, pubKeyBase64) in memberPublicKeys) {
            if (pubKeyBase64.isBlank()) continue
            runCatching {
                val sharedKey = deriveSharedAesKey(myPrivateKeyBase64, pubKeyBase64)
                val wrapIv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
                val wrapCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                wrapCipher.init(Cipher.ENCRYPT_MODE, sharedKey, GCMParameterSpec(GCM_TAG_BITS, wrapIv))
                val wrappedCek = wrapCipher.doFinal(cek.encoded)
                // Format: base64(iv):base64(wrappedCek)
                wrapped[uid] = "${Base64Codec.encode(wrapIv)}:${Base64Codec.encode(wrappedCek)}"
            }
        }
        // Always ensure sender has a wrapped entry if sender public key wasn't in map
        if (!wrapped.containsKey(myUid) && memberPublicKeys.containsKey(myUid)) {
            val selfPub = memberPublicKeys[myUid].orEmpty()
            if (selfPub.isNotBlank()) {
                val sharedKey = deriveSharedAesKey(myPrivateKeyBase64, selfPub)
                val wrapIv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
                val wrapCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                wrapCipher.init(Cipher.ENCRYPT_MODE, sharedKey, GCMParameterSpec(GCM_TAG_BITS, wrapIv))
                val wrappedCek = wrapCipher.doFinal(cek.encoded)
                wrapped[myUid] = "${Base64Codec.encode(wrapIv)}:${Base64Codec.encode(wrappedCek)}"
            }
        }
        return wrapped
    }

    private fun unwrapCek(
        encryptedKeys: Map<String, String>,
        myUid: String,
        myPrivateKeyBase64: String,
        senderPublicKeyBase64: String
    ): SecretKey {
        val entry = encryptedKeys[myUid]
            ?: throw IllegalStateException("No encrypted key found for user $myUid")
        val parts = entry.split(":")
        require(parts.size == 2) { "Malformed wrapped key envelope" }
        val wrapIv = Base64Codec.decode(parts[0])
        val wrappedCek = Base64Codec.decode(parts[1])

        val sharedKey = deriveSharedAesKey(myPrivateKeyBase64, senderPublicKeyBase64)
        val unwrapCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        unwrapCipher.init(Cipher.DECRYPT_MODE, sharedKey, GCMParameterSpec(GCM_TAG_BITS, wrapIv))
        val rawCek = unwrapCipher.doFinal(wrappedCek)
        return SecretKeySpec(rawCek, "AES")
    }

    companion object {
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
    }
}
