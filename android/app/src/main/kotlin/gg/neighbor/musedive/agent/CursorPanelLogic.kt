package gg.neighbor.musedive.agent

/**
 * Pure logic for the always-on cursor + floating Q&A panel, kept free of
 * Android types so it is unit-testable on the JVM.
 */
object CursorPanelLogic {

    /** One chat turn in the panel's "Tanya" mode. */
    data class Turn(val fromOwner: Boolean, val text: String)

    /** Cursor position as a fraction of the usable screen, clamped on screen. */
    fun clampFraction(value: Float): Float = value.coerceIn(0f, 1f)

    /**
     * Where the cursor rests after a drag: snapped to the nearer screen edge
     * (with [marginPx] breathing room) so it stays out of the way.
     */
    fun snapEdgeX(xPx: Int, screenWidthPx: Int, viewWidthPx: Int, marginPx: Int): Int {
        val maxX = (screenWidthPx - viewWidthPx - marginPx).coerceAtLeast(marginPx)
        val center = xPx + viewWidthPx / 2
        return if (center < screenWidthPx / 2) marginPx else maxX
    }

    /** Keep the panel log bounded; oldest lines drop first. */
    fun appendLog(lines: List<String>, line: String, maxLines: Int = 80): List<String> =
        (lines + line).takeLast(maxLines)

    /**
     * Prompt for "Tanya" mode: short rolling history plus the new question.
     * Tanya never moves the phone; the system prompt in the service says so.
     */
    fun chatPrompt(history: List<Turn>, question: String, maxTurns: Int = 6): String = buildString {
        val recent = history.takeLast(maxTurns)
        if (recent.isNotEmpty()) {
            appendLine("Percakapan sebelumnya:")
            recent.forEach { turn ->
                appendLine(if (turn.fromOwner) "Pengguna: ${turn.text}" else "OsDive: ${turn.text}")
            }
            appendLine()
        }
        append("Pertanyaan pengguna: ${question.trim()}")
    }
}
