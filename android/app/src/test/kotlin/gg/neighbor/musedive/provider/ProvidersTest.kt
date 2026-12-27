package gg.neighbor.musedive.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric supplies a real org.json for the parse tests; no network, no real keys.
@RunWith(RobolectricTestRunner::class)
class ProvidersTest {
    @Test fun presetsCoverDeskDiveFamilies() {
        val ids = Providers.presets.map { it.id }
        assertTrue(ids.containsAll(listOf("deepseek", "openai", "opencode", "claude", "gemini", "qwen", "ollama", "custom")))
    }

    @Test fun everyPresetHasModelAndEndpoint() {
        Providers.presets.forEach { preset ->
            assertTrue("${preset.id} model", preset.defaultModel.isNotBlank())
            assertTrue("${preset.id} endpoint", preset.endpoint.isNotBlank())
            assertNull("${preset.id} endpoint valid", Providers.validateEndpoint(preset.endpoint))
        }
    }

    @Test fun ollamaNeedsNoKey() { assertFalse(Providers.byId("ollama").needsKey) }

    @Test fun unknownIdFallsBackVisiblyToFirst() {
        assertEquals(Providers.presets.first().id, Providers.byId("tidak-ada").id)
    }

    @Test fun chatUrlsPerKind() {
        assertEquals("https://api.deepseek.com/chat/completions", Providers.chatUrl(Providers.byId("deepseek")))
        assertEquals("https://api.openai.com/v1/chat/completions", Providers.chatUrl(Providers.byId("openai")))
        assertEquals("https://openrouter.ai/api/v1/chat/completions", Providers.chatUrl(Providers.byId("opencode")))
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            Providers.chatUrl(Providers.byId("qwen")),
        )
        assertEquals("http://127.0.0.1:11434/v1/chat/completions", Providers.chatUrl(Providers.byId("ollama")))
        assertEquals("https://api.anthropic.com/v1/messages", Providers.chatUrl(Providers.byId("claude")))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            Providers.chatUrl(Providers.byId("gemini")),
        )
    }

    @Test fun chatUrlsWithEditedEndpointAndModel() {
        val ollama = Providers.byId("ollama")
        assertEquals(
            "http://localhost:11434/v1/chat/completions",
            Providers.chatUrl(ollama, "http://localhost:11434/v1/"),
        )
        val claude = Providers.byId("claude")
        assertEquals(
            "https://proxy.example.com/v1/messages",
            Providers.chatUrl(claude, "https://proxy.example.com/v1"),
        )
        val gemini = Providers.byId("gemini")
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-pro:generateContent",
            Providers.chatUrl(gemini, gemini.endpoint, "models/gemini-2.5-pro"),
        )
        val custom = Providers.byId("custom")
        assertEquals(
            "https://llm.example.com/v1/chat/completions",
            Providers.chatUrl(custom, "https://llm.example.com/v1/"),
        )
    }

    @Test fun endpointValidation() {
        assertNull(Providers.validateEndpoint("https://api.deepseek.com"))
        assertNull(Providers.validateEndpoint("http://127.0.0.1:11434"))
        assertNull(Providers.validateEndpoint("http://localhost:8080/v1"))
        assertNotNull(Providers.validateEndpoint("http://api.deepseek.com"))
        assertNotNull(Providers.validateEndpoint("http://192.168.1.10:11434"))
        assertNotNull(Providers.validateEndpoint(""))
        assertNotNull(Providers.validateEndpoint("bukan-url"))
        assertNotNull(Providers.validateEndpoint("ftp://example.com"))
        assertNotNull(Providers.validateEndpoint("https://user:pass@example.com"))
    }

    @Test fun parseOpenAiReply() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"koneksi OsDive berhasil"}}]}"""
        assertEquals("koneksi OsDive berhasil", ProviderClient.parseReply(ProviderKind.OPENAI_COMPAT, body))
        assertEquals("koneksi OsDive berhasil", ProviderClient.parseReply(ProviderKind.OLLAMA, body))
    }

    @Test fun parseAnthropicReply() {
        val body = """{"content":[{"type":"text","text":"koneksi "},{"type":"text","text":"berhasil"}]}"""
        assertEquals("koneksi berhasil", ProviderClient.parseReply(ProviderKind.ANTHROPIC, body))
    }

    @Test fun parseGeminiReply() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"koneksi OsDive berhasil"}]}}]}"""
        assertEquals("koneksi OsDive berhasil", ProviderClient.parseReply(ProviderKind.GEMINI, body))
    }

    @Test fun parseReplyRejectsGarbage() {
        assertNull(ProviderClient.parseReply(ProviderKind.OPENAI_COMPAT, "bukan json"))
        assertNull(ProviderClient.parseReply(ProviderKind.ANTHROPIC, """{"content":[]}"""))
        assertNull(ProviderClient.parseReply(ProviderKind.GEMINI, """{"candidates":[]}"""))
    }

    @Test fun parseProviderErrors() {
        assertEquals(
            "Invalid API key",
            ProviderClient.parseError("""{"error":{"message":"Invalid API key","type":"auth"}}"""),
        )
        assertEquals(
            "model not found",
            ProviderClient.parseError("""{"error":{"code":404,"message":"model not found"}}"""),
        )
        assertNull(ProviderClient.parseError("bukan json"))
    }
}
