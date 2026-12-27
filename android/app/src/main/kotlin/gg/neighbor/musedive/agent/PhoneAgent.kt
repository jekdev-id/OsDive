package gg.neighbor.musedive.agent

import android.content.Context
import gg.neighbor.musedive.a11y.AccessibilityPhone
import gg.neighbor.musedive.core.command.GlobalAction
import gg.neighbor.musedive.core.command.PhoneActions
import gg.neighbor.musedive.core.command.RiskGate
import gg.neighbor.musedive.core.command.ScreenSnapshot
import gg.neighbor.musedive.core.command.TapKind
import gg.neighbor.musedive.core.command.TreeSignature
import gg.neighbor.musedive.provider.ProviderClient
import gg.neighbor.musedive.provider.ProviderStore
import gg.neighbor.musedive.provider.Providers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Mode HP Saja: the whole agent loop runs on this phone with the owner's own
 * BYO API key — no computer, no pairing. Each step reads the accessibility
 * text tree, asks the selected provider for exactly one JSON action, passes
 * it through RiskGate, then executes it via the same PhoneActions the pairing
 * link uses. Text only: no screenshot is sent to the provider. Stops on
 * done/ask, a RiskGate block, any provider/parse error, 15 steps, or cancel.
 */
class PhoneAgent(
    context: Context,
    private val log: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val phone: PhoneActions = AccessibilityPhone(appContext)
    private val store = ProviderStore(appContext)
    private val client = ProviderClient()

    suspend fun run(command: String) {
        val config = store.load()
        val preset = Providers.byId(config.presetId)
        val apiKey = store.apiKey(preset.id)
        if (preset.needsKey && apiKey.isNullOrBlank()) {
            log("API key ${preset.label} belum diisi. Buka layar Provider AI dulu, isi key, lalu Tes Koneksi.")
            return
        }
        if (!phone.readiness().accessibility) {
            log("Aksesibilitas OsDive belum aktif. Aktifkan dulu di Pengaturan > Aksesibilitas > OsDive, lalu coba lagi.")
            return
        }
        log("Mulai: \"$command\"")
        log("Provider: ${preset.label} · model ${config.model}. Pindah ke layar Home dulu; buka lagi OsDive untuk melihat log / menekan Stop.")
        phone.global(GlobalAction.HOME)
        delay(SETTLE_MS)

        val history = mutableListOf<String>()
        val repeatGuard = RepeatTapGuard()
        try {
            for (step in 1..MAX_STEPS) {
                currentCoroutineContext().ensureActive()
                val snapshot = phone.snapshot()
                if (snapshot == null) {
                    log("Langkah $step: layar tidak bisa dibaca (aksesibilitas mati?). Berhenti.")
                    return
                }
                val signature = TreeSignature.of(snapshot)
                repeatGuard.observe(signature)?.let { note ->
                    history += "catatan: $note"
                    log("Catatan: $note.")
                }
                log("Langkah $step/$MAX_STEPS: membaca layar ${snapshot.packageName ?: "?"} (${snapshot.items.size} teks), bertanya ke ${preset.label}…")
                val reply = client.chat(
                    preset = preset,
                    endpoint = config.endpoint,
                    model = config.model,
                    apiKey = apiKey,
                    prompt = userPrompt(command, step, snapshot, history),
                    system = SYSTEM_PROMPT,
                    maxTokens = 300,
                ).getOrElse {
                    log("Provider gagal: ${it.message ?: "sebab tidak diketahui"}. Berhenti, tidak mengulang buta.")
                    return
                }
                val action = AgentActionParser.parse(reply).getOrElse {
                    log("Balasan model tidak bisa dipakai (${it.message}): ${reply.take(200)}. Berhenti.")
                    return
                }
                when (action) {
                    is AgentAction.Done -> {
                        log("Selesai: ${action.message}")
                        return
                    }
                    is AgentAction.Ask -> {
                        log("Model bertanya / butuh kamu: ${action.message}")
                        log("Berhenti. Lakukan langkah itu manual, lalu jalankan perintah baru bila perlu.")
                        return
                    }
                    else -> Unit
                }
                if (action is AgentAction.Tap && repeatGuard.shouldStop(action.text)) {
                    log(
                        "$STOP_PREFIX Ketukan \"${action.text}\" sudah dicoba dan layar tidak berubah, " +
                            "jadi tidak kupencet lagi. Lakukan langkah itu manual, atau beri perintah yang lebih spesifik.",
                    )
                    return
                }
                val note = execute(action, snapshot)
                if (action is AgentAction.Tap && note.startsWith("Mengetuk")) {
                    repeatGuard.recordTap(action.text, signature)
                } else if (action !is AgentAction.Tap) {
                    repeatGuard.clear()
                }
                history += "langkah $step: $note"
                log(note)
                if (note.startsWith(STOP_PREFIX)) return
                delay(SETTLE_MS)
            }
            log("Batas $MAX_STEPS langkah tercapai, berhenti. Jalankan perintah lanjutan bila belum selesai.")
        } catch (e: CancellationException) {
            log("Dihentikan oleh kamu.")
            throw e
        }
    }

    /** Executes one action after RiskGate; returns the log/history note. */
    private suspend fun execute(action: AgentAction, snapshot: ScreenSnapshot): String {
        val screenTexts = snapshot.items.map { it.text }
        // Leaving a screen is always allowed, even from a payment app.
        when (action) {
            AgentAction.Back -> return if (phone.global(GlobalAction.BACK)) "Kembali (Back)." else "Back gagal dilakukan."
            AgentAction.Home -> return if (phone.global(GlobalAction.HOME)) "Ke layar Home." else "Home gagal dilakukan."
            else -> Unit
        }
        val targetText = when (action) {
            is AgentAction.Tap -> action.text
            is AgentAction.Type -> action.text
            is AgentAction.Open -> action.app
            else -> null
        }
        val visiblePayment = RiskGate.anyPaymentPackage(snapshot.visiblePackages)
        val verdict = RiskGate.assess(
            activePackage = visiblePayment ?: snapshot.packageName,
            targetText = targetText,
            screenTexts = screenTexts,
            passwordField = action is AgentAction.Type && phone.focusedField()?.password == true,
        )
        if (!verdict.allowed) {
            return "$STOP_PREFIX RiskGate menahan aksi ini (${verdict.decision}): ${verdict.reason}. " +
                "Lakukan langkah ini manual; OsDive tidak melanjutkannya."
        }
        return when (action) {
            is AgentAction.Tap -> {
                val item = TapPick.pick(snapshot.items, action.text)
                    ?: return "Teks \"${action.text}\" tidak ditemukan di layar; model diminta memilih teks lain."
                // Re-assess with the item actually picked: contains-matching can land on a
                // longer label ("Bayar sekarang") than the text the model asked for.
                val itemVerdict = RiskGate.assess(
                    activePackage = visiblePayment ?: snapshot.packageName,
                    targetText = item.text,
                    screenTexts = screenTexts,
                    passwordField = item.password,
                )
                if (!itemVerdict.allowed) {
                    return "$STOP_PREFIX RiskGate menahan ketukan ke \"${item.text}\" " +
                        "(${itemVerdict.decision}): ${itemVerdict.reason}. " +
                        "Lakukan langkah ini manual; OsDive tidak melanjutkannya."
                }
                val how = phone.tap(item.centerX, item.centerY, TapKind.Single, item)
                if (how != null) "Mengetuk \"${item.text}\"." else "Ketukan ke \"${item.text}\" gagal terkirim."
            }
            is AgentAction.Type -> typeText(action.text, snapshot)
            is AgentAction.Open -> {
                val apps = phone.launcherApps()
                val app = apps.firstOrNull { it.label.equals(action.app, ignoreCase = true) }
                    ?: apps.firstOrNull { it.label.contains(action.app, ignoreCase = true) }
                    ?: return "Aplikasi \"${action.app}\" tidak ditemukan di HP ini."
                val openVerdict = RiskGate.assess(activePackage = app.packageName)
                if (!openVerdict.allowed) {
                    return "$STOP_PREFIX RiskGate menahan membuka ${app.label}: ${openVerdict.reason}."
                }
                if (phone.launch(app)) "Membuka aplikasi ${app.label}." else "Gagal membuka ${app.label}."
            }
            is AgentAction.Swipe -> {
                val size = phone.displaySizeDp()
                val x = size.x / 2.0
                val fromY = if (action.direction == "up") size.y * 0.72 else size.y * 0.28
                val toY = if (action.direction == "up") size.y * 0.28 else size.y * 0.72
                if (phone.swipe(x, fromY, x, toY, 350)) {
                    "Geser ${if (action.direction == "up") "ke atas" else "ke bawah"}."
                } else {
                    "Geseran gagal dilakukan."
                }
            }
            else -> "Aksi tidak dijalankan."
        }
    }

    private suspend fun typeText(text: String, snapshot: ScreenSnapshot): String {
        var field = phone.focusedField()
        if (field == null) {
            // Tap the first editable field on screen, then look again. The field
            // itself goes through RiskGate first: its label/hint may say PIN/OTP
            // even when the model only asked to type.
            val fresh = phone.snapshot() ?: snapshot
            val editable = fresh.items.firstOrNull { it.editable && !it.password }
            if (editable != null) {
                val verdict = RiskGate.assess(
                    activePackage = RiskGate.anyPaymentPackage(fresh.visiblePackages) ?: fresh.packageName,
                    targetText = editable.text,
                    screenTexts = fresh.items.map { it.text },
                    passwordField = editable.password,
                )
                if (!verdict.allowed) {
                    return "$STOP_PREFIX RiskGate menahan mengetuk kolom \"${editable.text}\" " +
                        "(${verdict.decision}): ${verdict.reason}. Ketik manual."
                }
                phone.tap(editable.centerX, editable.centerY, TapKind.Single, editable)
                delay(SETTLE_MS)
                field = phone.focusedField()
            }
        }
        val target = field ?: return "Tidak ada kolom teks yang aktif; model diminta mengetuk kolomnya dulu."
        // Re-check after focus lands: tapping a field can reveal a password/PIN
        // field or a secret screen that was not there before.
        val now = phone.snapshot()
        val verdict = RiskGate.assess(
            activePackage = now?.let { RiskGate.anyPaymentPackage(it.visiblePackages) ?: it.packageName }
                ?: snapshot.packageName,
            screenTexts = now?.items?.map { it.text } ?: snapshot.items.map { it.text },
            passwordField = target.password,
        )
        if (!verdict.allowed) {
            return "$STOP_PREFIX RiskGate menahan mengetik (${verdict.decision}): ${verdict.reason}. Ketik manual."
        }
        val ok = phone.setText(target, text, text.length) ||
            phone.paste(target, text, replaceAll = true) ||
            phone.imeCommit(target, text, replaceAll = true)
        return if (ok) "Mengetik \"$text\"." else "Mengetik \"$text\" gagal; kolom tidak berubah."
    }

    private fun userPrompt(
        command: String,
        step: Int,
        snapshot: ScreenSnapshot,
        history: List<String>,
    ): String = buildString {
        appendLine("Perintah pengguna: $command")
        appendLine("Langkah $step dari maksimal $MAX_STEPS.")
        appendLine("Aplikasi aktif: ${snapshot.packageName ?: "tidak diketahui"}")
        if (history.isNotEmpty()) {
            appendLine("Riwayat langkah sebelumnya:")
            history.forEach { appendLine("- $it") }
        }
        appendLine("Teks yang terlihat di layar sekarang (pilih teks persis dari daftar ini untuk tap; penanda [tombol]/[saklar: nyala/mati]/[kolom] bukan bagian dari teks):")
        TapPick.promptLines(snapshot.items, MAX_SCREEN_TEXTS)
            .forEach { appendLine("- $it") }
        appendLine("Balas HANYA satu objek JSON aksi berikutnya.")
    }

    companion object {
        const val MAX_STEPS = 15
        private const val MAX_SCREEN_TEXTS = 120
        private const val SETTLE_MS = 1400L
        private const val STOP_PREFIX = "BERHENTI."

        const val SYSTEM_PROMPT = """Kamu agen pengendali HP Android. Kamu menerima perintah pengguna, aplikasi aktif, riwayat langkah, dan daftar teks yang terlihat di layar. Balas HANYA satu objek JSON, tanpa penjelasan, tanpa markdown, salah satu bentuk ini:
{"action":"tap","text":"<teks persis dari daftar layar>"}
{"action":"type","text":"<teks yang diketik ke kolom aktif>"}
{"action":"open","app":"<nama aplikasi>"}
{"action":"swipe","direction":"up"}
{"action":"swipe","direction":"down"}
{"action":"back"}
{"action":"home"}
{"action":"done","message":"<ringkasan hasil dalam Bahasa Indonesia>"}
{"action":"ask","message":"<pertanyaan untuk pengguna dalam Bahasa Indonesia>"}
Aturan: satu aksi per balasan. Untuk tap pakai teks persis dari daftar, tanpa penanda [tombol]/[saklar]/[kolom]. Untuk menyalakan atau mematikan fitur, ketuk saklarnya (teks berpenanda [saklar: nyala] atau [saklar: mati]), bukan judul halamannya. Jangan ulangi aksi yang riwayatnya bilang tidak mengubah layar; pilih aksi lain atau balas ask. Jangan pernah meminta atau mengetik PIN, OTP, password, atau kode verifikasi; bila layar memintanya, balas ask. Jangan melakukan pembayaran/transfer; bila perintah mengarah ke sana, balas ask. Bila perintah sudah tercapai, balas done. Bila buntu atau butuh keputusan pengguna, balas ask."""
    }
}
