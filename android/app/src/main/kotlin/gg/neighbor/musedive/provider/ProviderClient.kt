package gg.neighbor.musedive.provider

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal BYO-key chat client: one short message to the selected provider and
 * the reply text back. OpenAI-compatible + Ollama speak /chat/completions,
 * Anthropic speaks /v1/messages, Gemini speaks :generateContent. The key goes
 * only in the provider's auth header, never in the URL, logs, or error text.
 */
class ProviderClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build(),
) {
    /** Sends [prompt]; success carries the provider's reply, failure an honest reason. */
    suspend fun chat(
        preset: ProviderPreset,
        endpoint: String,
        model: String,
        apiKey: String?,
        prompt: String = TEST_PROMPT,
        system: String? = null,
        maxTokens: Int = 64,
    ): Result<String> = withContext(Dispatchers.IO) {
        Providers.validateEndpoint(endpoint)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
        if (model.isBlank()) return@withContext Result.failure(IllegalArgumentException("Model masih kosong."))
        val key = apiKey?.trim().orEmpty()
        if (preset.needsKey && key.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("API key ${preset.label} belum diisi."))
        }
        val request = buildRequest(preset, endpoint, model.trim(), key, prompt, system, maxTokens)
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = parseError(body)?.take(300) ?: body.take(300).ifBlank { response.message }
                    return@withContext Result.failure(
                        IOException("HTTP ${response.code} dari ${preset.label}: ${redact(detail, key)}"),
                    )
                }
                val reply = parseReply(preset.kind, body)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.failure(
                        IOException("${preset.label} menjawab tanpa teks yang bisa dibaca."),
                    )
                Result.success(reply.trim())
            }
        } catch (e: IOException) {
            Result.failure(IOException("Tidak bisa terhubung ke ${preset.label}: ${redact(e.message ?: e.javaClass.simpleName, key)}"))
        }
    }

    private fun buildRequest(
        preset: ProviderPreset,
        endpoint: String,
        model: String,
        key: String,
        prompt: String,
        system: String?,
        maxTokens: Int,
    ): Request {
        val url = Providers.chatUrl(preset, endpoint, model)
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        val payload = when (preset.kind) {
            ProviderKind.OPENAI_COMPAT, ProviderKind.OLLAMA -> {
                if (key.isNotEmpty()) builder.header("Authorization", "Bearer $key")
                val messages = JSONArray()
                if (!system.isNullOrBlank()) {
                    messages.put(JSONObject().put("role", "system").put("content", system))
                }
                messages.put(JSONObject().put("role", "user").put("content", prompt))
                JSONObject()
                    .put("model", model)
                    .put("messages", messages)
                    .put("max_tokens", maxTokens)
            }
            ProviderKind.ANTHROPIC -> {
                builder.header("x-api-key", key)
                builder.header("anthropic-version", "2023-06-01")
                JSONObject()
                    .put("model", model)
                    .put("max_tokens", maxTokens)
                    .apply { if (!system.isNullOrBlank()) put("system", system) }
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            }
            ProviderKind.GEMINI -> {
                builder.header("x-goog-api-key", key)
                JSONObject()
                    .apply {
                        if (!system.isNullOrBlank()) {
                            put(
                                "systemInstruction",
                                JSONObject().put(
                                    "parts",
                                    JSONArray().put(JSONObject().put("text", system)),
                                ),
                            )
                        }
                    }
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt)),
                            ),
                        ),
                    )
                    .put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens))
            }
        }
        return builder.post(payload.toString().toRequestBody(JSON)).build()
    }

    companion object {
        const val TEST_PROMPT = "Balas singkat saja: koneksi OsDive berhasil."
        private val JSON = "application/json; charset=utf-8".toMediaType()

        private fun redact(text: String, key: String): String =
            if (key.isEmpty()) text else text.replace(key, "***")

        /** Reply text out of a provider response body, or null when the shape is not recognised. */
        fun parseReply(kind: ProviderKind, body: String): String? = runCatching {
            val root = JSONObject(body)
            when (kind) {
                ProviderKind.OPENAI_COMPAT, ProviderKind.OLLAMA ->
                    root.optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.optString("content")
                ProviderKind.ANTHROPIC -> {
                    val blocks = root.optJSONArray("content")
                    buildString {
                        for (i in 0 until (blocks?.length() ?: 0)) {
                            val block = blocks?.optJSONObject(i) ?: continue
                            if (block.optString("type") == "text") append(block.optString("text"))
                        }
                    }.ifBlank { null }
                }
                ProviderKind.GEMINI ->
                    root.optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts")
                        ?.optJSONObject(0)?.optString("text")
            }?.takeIf { it.isNotBlank() }
        }.getOrNull()

        /** Provider error message out of an error body (OpenAI/Anthropic/Gemini shapes). */
        fun parseError(body: String): String? = runCatching {
            val root = JSONObject(body)
            root.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
                ?: root.optString("detail").takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
