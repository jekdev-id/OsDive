package gg.neighbor.musedive.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvidersTest {
    @Test fun presetsCoverDeskDiveFamilies() {
        val ids = Providers.presets.map { it.id }
        assertTrue(ids.containsAll(listOf("deepseek", "openai", "opencode", "claude", "gemini", "qwen", "ollama")))
    }
    @Test fun ollamaNeedsNoKey() { assertFalse(Providers.byId("ollama").needsKey) }
    @Test fun chatUrls() {
        assertEquals("https://api.deepseek.com/chat/completions", Providers.chatUrl(Providers.byId("deepseek")))
        assertEquals("http://127.0.0.1:11434/v1/chat/completions", Providers.chatUrl(Providers.byId("ollama")))
    }
}
