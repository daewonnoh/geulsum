package com.myreader.app.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeNeuralTtsTest {

    @Test
    fun generatesValidSecMsGecAndFormatsProsody() {
        val token = EdgeNeuralTtsClient.generateSecMsGec(1_700_000_000L)
        assertEquals(64, token.length)
        assertTrue(token.all { it in '0'..'9' || it in 'A'..'F' })

        assertEquals("+0%", EdgeNeuralTtsClient.formatRate(1.0f))
        assertEquals("+50%", EdgeNeuralTtsClient.formatRate(1.5f))
        assertEquals("-20%", EdgeNeuralTtsClient.formatRate(0.8f))

        assertEquals("+0Hz", EdgeNeuralTtsClient.formatPitch(1.0f))
        assertEquals("+5Hz", EdgeNeuralTtsClient.formatPitch(1.1f))
        assertEquals("A &amp; B &lt;tag&gt;", EdgeNeuralTtsClient.escapeXml("A & B <tag>"))
    }
}
