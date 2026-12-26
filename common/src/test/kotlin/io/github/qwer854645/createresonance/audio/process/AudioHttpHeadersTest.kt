package io.github.qwer854645.createresonance.audio.process

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class AudioHttpHeadersTest {
    @Test fun `separates original headers and default user agent`() {
        val text = formatAudioHttpHeaders(linkedMapOf("Referer" to "https://example.test/", "Cookie" to "session=value"))
        assertTrue(text.startsWith("Referer: https://example.test/\r\nCookie: session=value\r\nUser-Agent: "))
        assertTrue(text.endsWith("\r\n"))
    }

    @Test fun `preserves extractor user agent regardless of casing`() {
        assertEquals("user-agent: Custom Agent\r\n", formatAudioHttpHeaders(mapOf("user-agent" to "Custom Agent")))
    }
}
