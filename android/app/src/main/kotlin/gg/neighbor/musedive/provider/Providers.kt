package gg.neighbor.musedive.provider

import java.net.URI

/**
 * OsDive BYO-key provider presets — same provider families as DeskDive desktop
 * (deskdive.example.toml): DeepSeek, OpenAI-compatible (Codex/OpenCode/OpenRouter),
 * Anthropic (Claude), Gemini, Qwen, and local Ollama.
 * Coding-agent CLIs (Claude Code, Codex, OpenCode, Cursor, Antigravity, Copilot)
 * connect over MCP on desktop only; on Android the provider accounts above are
 * reached through their HTTP APIs with the user's own key (see ProviderClient).
 * Keys never leave the device except to the provider endpoint the user selected.
 */
enum class ProviderKind { OPENAI_COMPAT, ANTHROPIC, GEMINI, OLLAMA }

data class ProviderPreset(
    val id: String,
    val label: String,
    val kind: ProviderKind,
    val endpoint: String,
    val defaultModel: String,
    val apiKeyEnv: String,
    val needsKey: Boolean = true,
)

object Providers {
    val presets = listOf(
        ProviderPreset("deepseek", "DeepSeek", ProviderKind.OPENAI_COMPAT,
            "https://api.deepseek.com", "deepseek-chat", "DEEPSEEK_API_KEY"),
        ProviderPreset("openai", "OpenAI / Codex", ProviderKind.OPENAI_COMPAT,
            "https://api.openai.com/v1", "gpt-4o-mini", "OPENAI_API_KEY"),
        ProviderPreset("opencode", "OpenCode / OpenRouter", ProviderKind.OPENAI_COMPAT,
            "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", "OPENROUTER_API_KEY"),
        ProviderPreset("nvidia", "NVIDIA NIM (gratis)", ProviderKind.OPENAI_COMPAT,
            "https://integrate.api.nvidia.com/v1", "meta/llama-3.3-70b-instruct", "NVIDIA_API_KEY"),
        ProviderPreset("claude", "Claude (Anthropic)", ProviderKind.ANTHROPIC,
            "https://api.anthropic.com", "claude-sonnet-4-5", "ANTHROPIC_API_KEY"),
        ProviderPreset("gemini", "Gemini", ProviderKind.GEMINI,
            "https://generativelanguage.googleapis.com", "gemini-2.5-flash", "GEMINI_API_KEY"),
        ProviderPreset("qwen", "Qwen (DashScope)", ProviderKind.OPENAI_COMPAT,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", "DASHSCOPE_API_KEY"),
        ProviderPreset("ollama", "Ollama (local)", ProviderKind.OLLAMA,
            "http://127.0.0.1:11434", "llama3.1", "", needsKey = false),
        // Custom starts from a common OpenAI-compatible shape; both fields stay editable.
        ProviderPreset("custom", "Custom OpenAI-compatible", ProviderKind.OPENAI_COMPAT,
            "https://api.openai.com/v1", "gpt-4o-mini", "OPENAI_API_KEY"),
    )

    /**
     * Unknown ids (e.g. a preset removed in a newer build) fall back to the first
     * preset explicitly instead of crashing; the UI always shows the resolved
     * preset's label, so the fallback is visible, never silent.
     */
    fun byId(id: String): ProviderPreset = presets.firstOrNull { it.id == id } ?: presets.first()

    /** Request URL for [preset] against a (possibly user-edited) [endpoint] and [model]. */
    fun chatUrl(preset: ProviderPreset, endpoint: String = preset.endpoint, model: String = preset.defaultModel): String {
        val base = endpoint.trim().trimEnd('/')
        return when (preset.kind) {
            ProviderKind.OPENAI_COMPAT -> "$base/chat/completions"
            ProviderKind.OLLAMA ->
                if (base.endsWith("/v1")) "$base/chat/completions" else "$base/v1/chat/completions"
            ProviderKind.ANTHROPIC ->
                if (base.endsWith("/v1")) "$base/messages" else "$base/v1/messages"
            ProviderKind.GEMINI -> {
                val name = model.trim().removePrefix("models/")
                val root = if (base.endsWith("/v1beta")) base else "$base/v1beta"
                "$root/models/$name:generateContent"
            }
        }
    }

    fun isLoopbackHost(host: String?): Boolean =
        host != null && (host.equals("localhost", ignoreCase = true) || host == "127.0.0.1" || host == "::1")

    /**
     * Null when [endpoint] may be used, else an Indonesian reason. HTTPS is
     * required everywhere except loopback, so a local Ollama/custom server on
     * the phone itself may use plain HTTP but a key can never travel cleartext
     * to a remote host.
     */
    fun validateEndpoint(endpoint: String): String? {
        val trimmed = endpoint.trim()
        if (trimmed.isEmpty()) return "Endpoint masih kosong."
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return "Endpoint tidak valid."
        if (uri.userInfo != null) return "Endpoint tidak boleh berisi username/password."
        val host = uri.host ?: return "Endpoint harus berisi host, contoh https://api.deepseek.com"
        return when (uri.scheme?.lowercase()) {
            "https" -> null
            "http" -> if (isLoopbackHost(host)) null
                else "HTTP hanya boleh untuk server lokal di HP ini (127.0.0.1/localhost). Untuk server lain pakai HTTPS."
            else -> "Endpoint harus diawali https:// (atau http:// khusus server lokal)."
        }
    }
}
