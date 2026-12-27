package gg.neighbor.musedive.agent

/** What one recognized utterance means for the "Dive" wake mode. */
sealed class WakeParse {
    /** Ordinary speech: not addressed to OsDive, ignore it (and never log it). */
    data object NotWake : WakeParse()

    /** Just "Dive": the next utterance is the command. */
    data object WakeOnly : WakeParse()

    /** "Dive, buka WhatsApp": run this command now. */
    data class Command(val text: String) : WakeParse()
}

/**
 * Pure wake-phrase parsing. The phrase is just "Dive" at the very start of
 * the utterance, tolerating common Indonesian STT spellings (daif, daiv).
 * "dive" in the middle of an ordinary sentence never triggers.
 */
object WakePhrase {
    private val WAKE_AT_START = Regex(
        """^\s*(?:dive|daif|daiv)\b[\s,.:;!?-]*""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(utterance: String): WakeParse {
        val match = WAKE_AT_START.find(utterance) ?: return WakeParse.NotWake
        val rest = utterance.substring(match.range.last + 1).trim()
        return if (rest.isEmpty()) WakeParse.WakeOnly else WakeParse.Command(rest)
    }
}
