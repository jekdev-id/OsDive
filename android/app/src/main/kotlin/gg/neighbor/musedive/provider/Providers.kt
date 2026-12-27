package gg.neighbor.musedive.provider

/**
 * OsDive BYO-key provider presets — same provider families as DeskDive desktop
 * (deskdive.example.toml): DeepSeek, OpenAI-compatible (Codex/OpenCode/OpenRouter),
 * Anthropic (Claude Code), Gemini, Qwen, and local Ollama.
 * Coding-agent CLIs (Claude Code, Codex, OpenCode, Cursor, Antigravity, Copilot)
 * connect over MCP on desktop; on Android the same accounts are reached through
 * their HTTP APIs with the user's own key. Keys never leave the device except
 * to the provider endpoint the user selected.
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
            "https://api.openai.com/v1", "", "OPENAI_API_KEY"),
        ProviderPreset("opencode", "OpenCode / OpenRouter", ProviderKind.OPENAI_COMPAT,
            "https://openrouter.ai/api/v1", "", "OPENROUTER_API_KEY"),
        ProviderPreset("claude", "Claude (Anthropic)", ProviderKind.ANTHROPIC,
            "https://api.anthropic.com", "", "ANTHROPIC_API_KEY"),
        ProviderPreset("gemini", "Gemini", ProviderKind.GEMINI,
            "https://generativelanguage.googleapis.com", "", "GEMINI_API_KEY"),
        ProviderPreset("qwen", "Qwen (DashScope)", ProviderKind.OPENAI_COMPAT,
            "https://dashscope.aliyuncs.com/compatible-mode/v1", "", "DASHSCOPE_API_KEY"),
        ProviderPreset("ollama", "Ollama (local)", ProviderKind.OLLAMA,
            "http://127.0.0.1:11434", "", "", needsKey = false),
        ProviderPreset("custom", "Custom OpenAI-compatible", ProviderKind.OPENAI_COMPAT,
            "", "", "OPENAI_API_KEY"),
    )

    fun byId(id: String): ProviderPreset = presets.firstOrNull { it.id == id } ?: presets.first()

    /** Chat-completions URL for OpenAI-compatible and Ollama providers. */
    fun chatUrl(preset: ProviderPreset): String {
        val base = preset.endpoint.trimEnd('/')
        return if (preset.kind == ProviderKind.OLLAMA) "$base/v1/chat/completions"
        else "$base/chat/completions"
    }
}
