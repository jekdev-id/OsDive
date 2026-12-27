package gg.neighbor.musedive.agent

import gg.neighbor.musedive.core.command.ScreenItem

/**
 * Pure tap targeting for Mode HP Saja: which on-screen text a model-chosen
 * tap really lands on, and how the screen list is shown to the model.
 *
 * A page title and a switch row often carry the same text ("Wi-Fi"); the
 * first text match used to win, so the cursor pressed the title and nothing
 * changed. Clickable/checkable items now outrank plain text at every tier.
 */
object TapPick {

    private fun ScreenItem.actionable() = clickable || checkable

    /** Exact+actionable, then exact, then contains+actionable, then contains. */
    fun pick(items: List<ScreenItem>, text: String): ScreenItem? {
        val wanted = text.trim()
        if (wanted.isEmpty()) return null
        return items.firstOrNull { it.actionable() && it.text.equals(wanted, ignoreCase = true) }
            ?: items.firstOrNull { it.text.equals(wanted, ignoreCase = true) }
            ?: items.firstOrNull { it.actionable() && it.text.contains(wanted, ignoreCase = true) }
            ?: items.firstOrNull { it.text.contains(wanted, ignoreCase = true) }
    }

    /** Marker shown to the model so it can tell a switch/button/field from a title. */
    fun marker(item: ScreenItem): String = when {
        item.checkable -> if (item.checked) "[saklar: nyala]" else "[saklar: mati]"
        item.editable -> "[kolom]"
        item.clickable -> "[tombol]"
        else -> ""
    }

    private fun rank(item: ScreenItem): Int = when {
        item.checkable -> 3
        item.clickable -> 2
        item.editable -> 1
        else -> 0
    }

    /**
     * One prompt line per distinct text. When the same text appears as both a
     * title and a switch/button, the actionable one wins the line, so the
     * switch is never dropped in favour of the title.
     */
    fun promptLines(items: List<ScreenItem>, max: Int): List<String> {
        val best = LinkedHashMap<String, ScreenItem>()
        for (item in items) {
            val text = item.text.trim()
            if (text.isEmpty()) continue
            val key = text.lowercase()
            val kept = best[key]
            if (kept == null || rank(item) > rank(kept)) best[key] = item
        }
        return best.values.take(max).map { item ->
            val marker = marker(item)
            if (marker.isEmpty()) item.text.trim() else "${item.text.trim()} $marker"
        }
    }
}

/**
 * Anti-double-press guard: remembers the last tap and the screen signature
 * from before it. If the next screen is identical, the tap changed nothing;
 * choosing the exact same tap again stops the loop instead of pressing the
 * same spot over and over.
 */
class RepeatTapGuard {
    private var lastText: String? = null
    private var lastSignature: Int? = null
    var screenUnchanged: Boolean = false
        private set

    /**
     * Call with each new screen signature before asking the model. Returns a
     * history note the first time an unchanged screen is detected, else null.
     */
    fun observe(signature: Int): String? {
        val text = lastText ?: return null
        if (signature == lastSignature) {
            if (screenUnchanged) return null
            screenUnchanged = true
            return "layar tidak berubah setelah ketukan \"$text\", jangan ulangi ketukan yang sama"
        }
        clear()
        return null
    }

    /** True when [actionText] repeats the tap that already changed nothing. */
    fun shouldStop(actionText: String): Boolean =
        screenUnchanged && lastText.equals(actionText.trim(), ignoreCase = true)

    fun recordTap(text: String, signatureBefore: Int) {
        lastText = text.trim()
        lastSignature = signatureBefore
        screenUnchanged = false
    }

    fun clear() {
        lastText = null
        lastSignature = null
        screenUnchanged = false
    }
}
