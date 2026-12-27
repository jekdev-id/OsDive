package gg.neighbor.musedive.agent

import android.content.Context
import gg.neighbor.musedive.provider.ProviderClient
import gg.neighbor.musedive.provider.ProviderStore
import gg.neighbor.musedive.provider.Providers

/**
 * "Tanya" mode shared by the cursor panel and Panggil Dive voice: chat with
 * the owner's selected BYO-key provider, answer in Indonesian, and never
 * move the phone. Failures come back as honest Indonesian reasons.
 */
object AssistantChat {

    const val SYSTEM_PROMPT =
        "Kamu OsDive, asisten suara di HP pengguna. Jawab dalam Bahasa Indonesia yang " +
            "singkat, jelas, dan ramah, maksimal sekitar 4 kalimat kecuali pengguna minta " +
            "lebih panjang, karena jawabanmu akan dibacakan dengan suara. Kamu tidak " +
            "menggerakkan HP dalam mode tanya ini; bila pengguna ingin HP digerakkan, " +
            "sarankan ucapkan perintah aksi seperti \"Dive, buka WhatsApp\". Jangan pernah " +
            "meminta PIN, OTP, password, atau kode verifikasi."

    suspend fun ask(
        context: Context,
        history: List<CursorPanelLogic.Turn>,
        question: String,
    ): Result<String> {
        val store = ProviderStore(context.applicationContext)
        val config = store.load()
        val preset = Providers.byId(config.presetId)
        return ProviderClient().chat(
            preset = preset,
            endpoint = config.endpoint,
            model = config.model,
            apiKey = store.apiKey(preset.id),
            prompt = CursorPanelLogic.chatPrompt(history, question),
            system = SYSTEM_PROMPT,
            maxTokens = 500,
        )
    }
}
