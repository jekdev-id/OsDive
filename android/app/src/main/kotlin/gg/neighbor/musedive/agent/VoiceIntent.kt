package gg.neighbor.musedive.agent

/** What a spoken "Dive, ..." utterance wants: an answer, phone action, stop, or clarification. */
sealed interface VoiceIntent {
    data class Question(val text: String) : VoiceIntent
    data class Action(val text: String) : VoiceIntent
    data object Stop : VoiceIntent
    data class Ambiguous(val text: String) : VoiceIntent
}

/**
 * Pure first-word intent rules for voice, no extra provider call just to
 * classify. Clear question words answer by chat + TTS and never move the
 * phone; clear action verbs go to PhoneAgent + RiskGate; anything else is
 * Ambiguous and the owner is asked back instead of guessing with his phone.
 */
object VoiceIntentClassifier {

    private val stopPhrases = setOf(
        "berhenti", "stop", "diam", "batalkan", "batal", "sudah berhenti", "berhenti bicara",
    )

    private val questionStarts = listOf(
        "apa", "apakah", "siapa", "kapan", "berapa", "kenapa", "mengapa",
        "bagaimana", "gimana", "jelaskan", "ceritakan", "buatkan", "tuliskan",
        "sebutkan", "terjemahkan", "ringkaskan", "ringkas", "artikan",
        "di mana", "dimana", "dari mana", "ke mana", "kemana",
        "cari tahu", "carikan info", "menurutmu", "menurut kamu",
    )

    private val actionStarts = listOf(
        "buka", "bukakan", "ketuk", "pencet", "tekan", "klik", "ketik",
        "kirim", "kirimkan", "nyalakan", "matikan", "hidupkan", "aktifkan",
        "nonaktifkan", "geser", "scroll", "kembali", "pulang", "telepon",
        "hubungi", "putar", "mainkan", "pasang", "atur", "cari di",
        "carikan di", "lihat di", "pergi ke", "masuk ke", "keluar dari",
        "tutup", "hapus", "pilih", "centang", "foto", "rekam",
    )

    fun classify(raw: String): VoiceIntent {
        val text = raw.trim().trim('.', '!', ',')
        if (text.isEmpty()) return VoiceIntent.Ambiguous(raw.trim())
        val lower = text.lowercase()
        if (lower in stopPhrases || lower.startsWith("berhenti ") || lower.startsWith("stop ")) {
            return VoiceIntent.Stop
        }
        val question = questionStarts.any { lower == it || lower.startsWith("$it ") }
        val action = actionStarts.any { lower == it || lower.startsWith("$it ") }
        return when {
            action && !question -> VoiceIntent.Action(text)
            question && !action -> VoiceIntent.Question(text)
            // A trailing question mark with no action verb is a question.
            !action && text.endsWith("?") -> VoiceIntent.Question(text)
            else -> VoiceIntent.Ambiguous(text)
        }
    }

    /** Answer to "Itu pertanyaan atau perintah?": true = question, false = action, null = unclear. */
    fun clarificationAnswer(raw: String): Boolean? {
        val lower = raw.trim().lowercase().trim('.', '!', ',')
        return when {
            lower.contains("pertanyaan") || lower.contains("tanya") || lower.contains("jawab") -> true
            lower.contains("perintah") || lower.contains("jalankan") || lower.contains("lakukan") -> false
            else -> null
        }
    }
}
