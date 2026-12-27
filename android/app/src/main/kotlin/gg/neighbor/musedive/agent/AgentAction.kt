package gg.neighbor.musedive.agent

import org.json.JSONObject

/** One step the BYO-key model may ask for in Mode HP Saja (phone-only mode). */
sealed class AgentAction {
    data class Tap(val text: String) : AgentAction()
    data class Type(val text: String) : AgentAction()
    data class Open(val app: String) : AgentAction()
    data class Swipe(val direction: String) : AgentAction() // "up" or "down"
    data object Back : AgentAction()
    data object Home : AgentAction()
    data class Done(val message: String) : AgentAction()
    data class Ask(val message: String) : AgentAction()
}

/**
 * Pure parser for the model's reply: exactly one JSON object, tolerating a
 * markdown code fence or short prose around it. Anything else is rejected so
 * the loop stops instead of guessing.
 */
object AgentActionParser {
    fun parse(raw: String): Result<AgentAction> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return Result.failure(IllegalArgumentException("balasan model bukan JSON aksi"))
        }
        val obj = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("JSON aksi dari model rusak"))
        fun field(name: String) = obj.optString(name).trim().takeIf { it.isNotEmpty() }
        val action = when (obj.optString("action").trim().lowercase()) {
            "tap" -> field("text")?.let { AgentAction.Tap(it) }
            "type" -> field("text")?.let { AgentAction.Type(it) }
            "open" -> field("app")?.let { AgentAction.Open(it) }
            "swipe" -> field("direction")?.lowercase()
                ?.takeIf { it == "up" || it == "down" }
                ?.let { AgentAction.Swipe(it) }
            "back" -> AgentAction.Back
            "home" -> AgentAction.Home
            "done" -> AgentAction.Done(field("message") ?: "Selesai.")
            "ask" -> field("message")?.let { AgentAction.Ask(it) }
            else -> null
        }
        return action?.let { Result.success(it) }
            ?: Result.failure(IllegalArgumentException("aksi model tidak dikenal atau field kosong"))
    }
}
