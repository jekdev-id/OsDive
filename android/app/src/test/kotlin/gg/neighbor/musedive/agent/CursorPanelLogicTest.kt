package gg.neighbor.musedive.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorPanelLogicTest {
    @Test fun cursorSnapsToNearerEdge() {
        assertEquals(16, CursorPanelLogic.snapEdgeX(40, 1080, 140, 16))
        assertEquals(1080 - 140 - 16, CursorPanelLogic.snapEdgeX(900, 1080, 140, 16))
    }

    @Test fun fractionClampedOnScreen() {
        assertEquals(0f, CursorPanelLogic.clampFraction(-0.5f))
        assertEquals(1f, CursorPanelLogic.clampFraction(1.5f))
        assertEquals(0.35f, CursorPanelLogic.clampFraction(0.35f))
    }

    @Test fun logStaysBounded() {
        val lines = (1..100).fold(emptyList<String>()) { acc, i ->
            CursorPanelLogic.appendLog(acc, "baris $i", maxLines = 80)
        }
        assertEquals(80, lines.size)
        assertEquals("baris 21", lines.first())
        assertEquals("baris 100", lines.last())
    }

    @Test fun chatPromptKeepsRecentHistoryOnly() {
        val history = (1..10).map { CursorPanelLogic.Turn(it % 2 == 1, "turn $it") }
        val prompt = CursorPanelLogic.chatPrompt(history, "apa kabar?", maxTurns = 4)
        assertTrue(prompt.contains("turn 10"))
        assertTrue(!prompt.contains("turn 6"))
        assertTrue(prompt.endsWith("Pertanyaan pengguna: apa kabar?"))
    }
}
