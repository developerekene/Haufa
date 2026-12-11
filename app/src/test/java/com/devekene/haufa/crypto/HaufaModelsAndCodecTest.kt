package com.devekene.haufa.crypto

import com.devekene.haufa.data.model.ChatMessage
import com.devekene.haufa.data.model.ChatRoom
import com.devekene.haufa.data.model.UserProfile
import com.devekene.haufa.ui.components.formatDuration
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HaufaModelsAndCodecTest {

    @Test
    fun `base64 codec encodes and decodes arbitrary binary payloads`() {
        val sample = "Haufa-E2E-Test-Payload-🚀".toByteArray(Charsets.UTF_8)
        val encoded = Base64Codec.encode(sample)
        val decoded = Base64Codec.decode(encoded)
        assertArrayEquals(sample, decoded)
    }

    @Test
    fun `base64 codec handles empty array`() {
        assertEquals("", Base64Codec.encode(ByteArray(0)))
        assertEquals(0, Base64Codec.decode("").size)
    }

    @Test
    fun `formatDuration renders mm ss consistently`() {
        assertEquals("00:00", formatDuration(0L))
        assertEquals("01:05", formatDuration(65L))
        assertEquals("12:30", formatDuration(750L))
    }

    @Test
    fun `local models provide clean defaults`() {
        val user = UserProfile()
        val chat = ChatRoom()
        val msg = ChatMessage()

        assertEquals("", user.id)
        assertEquals("Hey there! I am using Haufa.", user.about)
        assertEquals("DIRECT", chat.chatType)
        assertEquals("", msg.id)
        assertEquals("READ", msg.deliveryStatus)
    }
}
