package gg.neighbor.musedive.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric supplies a real org.json; no network, no real keys.
@RunWith(RobolectricTestRunner::class)
class AgentActionParserTest {
    @Test fun parsesEveryAction() {
        assertEquals(AgentAction.Tap("Kirim"), AgentActionParser.parse("""{"action":"tap","text":"Kirim"}""").getOrThrow())
        assertEquals(AgentAction.Type("halo"), AgentActionParser.parse("""{"action":"type","text":"halo"}""").getOrThrow())
        assertEquals(AgentAction.Open("WhatsApp"), AgentActionParser.parse("""{"action":"open","app":"WhatsApp"}""").getOrThrow())
        assertEquals(AgentAction.Swipe("up"), AgentActionParser.parse("""{"action":"swipe","direction":"up"}""").getOrThrow())
        assertEquals(AgentAction.Back, AgentActionParser.parse("""{"action":"back"}""").getOrThrow())
        assertEquals(AgentAction.Home, AgentActionParser.parse("""{"action":"home"}""").getOrThrow())
        assertEquals(AgentAction.Done("beres"), AgentActionParser.parse("""{"action":"done","message":"beres"}""").getOrThrow())
        assertEquals(AgentAction.Ask("yang mana?"), AgentActionParser.parse("""{"action":"ask","message":"yang mana?"}""").getOrThrow())
    }

    @Test fun toleratesCodeFenceAndProse() {
        val fenced = "```json\n{\"action\":\"tap\",\"text\":\"Cari\"}\n```"
        assertEquals(AgentAction.Tap("Cari"), AgentActionParser.parse(fenced).getOrThrow())
        val prose = "Baik, ini aksinya: {\"action\":\"swipe\",\"direction\":\"down\"} semoga membantu"
        assertEquals(AgentAction.Swipe("down"), AgentActionParser.parse(prose).getOrThrow())
    }

    @Test fun rejectsGarbageAndUnknown() {
        assertTrue(AgentActionParser.parse("maaf saya tidak bisa").isFailure)
        assertTrue(AgentActionParser.parse("{bukan json}").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"hapus_semua"}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"tap"}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"tap","text":"  "}""").isFailure)
        assertTrue(AgentActionParser.parse("""{"action":"swipe","direction":"kiri"}""").isFailure)
        assertTrue(AgentActionParser.parse("").isFailure)
    }
}
