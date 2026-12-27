package gg.neighbor.musedive.agent

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as Params
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import gg.neighbor.musedive.R
import gg.neighbor.musedive.provider.ProviderStore
import gg.neighbor.musedive.provider.Providers
import gg.neighbor.musedive.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Shared on/off state + log for the always-on cursor, read by Mode HP Saja. */
object CursorOverlayState {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun setRunning(value: Boolean) {
        _running.value = value
    }

    fun add(line: String) {
        _lines.value = CursorPanelLogic.appendLog(_lines.value, line)
    }
}

/**
 * "Kursor OsDive selalu tampil": a small draggable cursor overlay (same
 * orange arrow as the tap cursor) that stays over other apps. Tap it for a
 * floating Q&A panel: "Tanya" chats with the selected provider and speaks
 * the answer, "Jalankan" runs PhoneAgent + RiskGate. While a command runs
 * the panel hides so it never covers the tap target or enters the screen
 * snapshot the model reads; the tap cursor still shows each touch.
 *
 * Needs the draw-over-other-apps permission (SYSTEM_ALERT_WINDOW), asked
 * honestly from Mode HP Saja. Android itself blocks overlays over some
 * banking/secure screens; that is the system's call, not ours to bypass.
 */
class CursorOverlayService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val density get() = resources.displayMetrics.density
    private fun dp(value: Int): Int = (value * density).toInt()

    private var cursorView: CursorView? = null
    private var cursorParams: Params? = null
    private var panelView: LinearLayout? = null
    private var panelParams: Params? = null
    private var panelOpen = false

    private lateinit var input: EditText
    private lateinit var logText: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var micButton: Button
    private lateinit var askButton: Button
    private lateinit var runButton: Button
    private lateinit var stopButton: Button
    private lateinit var speakStopButton: Button
    private lateinit var providerWarning: TextView
    private lateinit var providerButton: Button

    private val history = mutableListOf<CursorPanelLogic.Turn>()
    private var logLines: List<String> = emptyList()
    private var job: Job? = null
    private var busy = false
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCursor()
        if (!Settings.canDrawOverlays(this)) {
            CursorOverlayState.add(
                "Izin tampil di atas aplikasi lain belum diberikan, kursor tidak bisa tampil. " +
                    "Izinkan dari layar Mode HP Saja.",
            )
            stopSelf()
            return
        }
        CursorOverlayState.setRunning(true)
        showCursor()
        CursorOverlayState.add("Kursor OsDive tampil. Ketuk kursor untuk tanya jawab, geser untuk memindah.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            // One-tap Mode HP Saja: cursor up, panel popup open right away.
            ACTION_OPEN_PANEL -> if (cursorView != null) showPanel()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        recognizer?.destroy()
        recognizer = null
        OsDiveSpeaker.stop()
        hidePanel()
        cursorView?.let { runCatching { windows.removeViewImmediate(it) } }
        cursorView = null
        scope.cancel()
        CursorOverlayState.setRunning(false)
        super.onDestroy()
    }

    // ---------- cursor window ----------

    private fun showCursor() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val size = dp(CURSOR_DP)
        val fx = CursorPanelLogic.clampFraction(prefs.getFloat(KEY_FX, 1f))
        val fy = CursorPanelLogic.clampFraction(prefs.getFloat(KEY_FY, 0.35f))
        val params = Params(
            size, size, overlayType(),
            Params.FLAG_NOT_FOCUSABLE or Params.FLAG_NOT_TOUCH_MODAL or Params.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8) + (fx * (screenW - size - dp(16)).coerceAtLeast(1)).toInt()
            y = dp(8) + (fy * (screenH - size - dp(112)).coerceAtLeast(1)).toInt()
            title = "Kursor OsDive"
        }
        val view = CursorView(this)
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        attachDrag(view, params)
        try {
            windows.addView(view, params)
            cursorView = view
            cursorParams = params
        } catch (_: Exception) {
            CursorOverlayState.add("Kursor gagal ditampilkan. Periksa izin tampil di atas aplikasi lain.")
            stopSelf()
        }
    }

    private fun attachDrag(view: View, params: Params) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moving = false
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moving = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (moving || dx * dx + dy * dy > slop * slop) {
                        moving = true
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        params.x = (startX + dx.toInt()).coerceIn(0, (screenW - params.width).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(0, (screenH - params.height).coerceAtLeast(0))
                        runCatching { windows.updateViewLayout(view, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moving) {
                        // Rest snapped to the nearer edge, position remembered.
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        params.x = CursorPanelLogic.snapEdgeX(params.x, screenW, params.width, dp(8))
                        runCatching { windows.updateViewLayout(view, params) }
                        val usableW = (screenW - params.width - dp(16)).coerceAtLeast(1)
                        val usableH = (screenH - params.height - dp(112)).coerceAtLeast(1)
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putFloat(KEY_FX, CursorPanelLogic.clampFraction((params.x - dp(8)).toFloat() / usableW))
                            .putFloat(KEY_FY, CursorPanelLogic.clampFraction((params.y - dp(8)).toFloat() / usableH))
                            .apply()
                    } else {
                        if (panelOpen) hidePanel() else showPanel()
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** Same orange arrow as the tap cursor (MuseCursor), resting in a soft disc. */
    private class CursorView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
        private val arrow = Path().apply {
            moveTo(0f, 0f)
            lineTo(4f, 25f)
            lineTo(10f, 19f)
            lineTo(15f, 29f)
            lineTo(20f, 26f)
            lineTo(15f, 16f)
            lineTo(24f, 15f)
            close()
        }

        override fun onDraw(canvas: Canvas) {
            val density = resources.displayMetrics.density
            val side = width.toFloat()
            paint.style = Paint.Style.FILL
            paint.color = 0xCC1C1C1E.toInt()
            canvas.drawCircle(side / 2, side / 2, side / 2 - 2 * density, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * density
            paint.color = 0xFFFF5B14.toInt()
            canvas.drawCircle(side / 2, side / 2, side / 2 - 2 * density, paint)
            canvas.translate(side / 2 - 12 * density, side / 2 - 15 * density)
            canvas.scale(density, density)
            paint.strokeWidth = 2.5f
            paint.color = Color.WHITE
            canvas.drawPath(arrow, paint)
            paint.style = Paint.Style.FILL
            paint.color = 0xFFE5532D.toInt()
            canvas.drawPath(arrow, paint)
        }
    }

    // ---------- floating Q&A panel ----------

    private fun showPanel() {
        if (panelOpen) return
        if (panelView == null) buildPanel()
        val view = panelView ?: return
        val screenW = resources.displayMetrics.widthPixels
        val params = Params(
            minOf((screenW * 0.92).toInt(), dp(420)), Params.WRAP_CONTENT, overlayType(),
            Params.FLAG_NOT_TOUCH_MODAL or Params.FLAG_WATCH_OUTSIDE_TOUCH or Params.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(24)
            softInputMode = Params.SOFT_INPUT_ADJUST_RESIZE
            title = "Tanya OsDive"
        }
        try {
            windows.addView(view, params)
            panelParams = params
            panelOpen = true
            refreshProviderWarning()
            refreshLog()
        } catch (_: Exception) {
            CursorOverlayState.add("Panel tanya jawab gagal dibuka. Periksa izin tampil di atas aplikasi lain.")
        }
    }

    private fun hidePanel() {
        if (!panelOpen) return
        panelView?.let { runCatching { windows.removeViewImmediate(it) } }
        panelOpen = false
    }

    private fun buildPanel() {
        val root = object : LinearLayout(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    hidePanel()
                    return true
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xF21C1C1E.toInt())
                setStroke(dp(1), 0xFF3A3A3C.toInt())
            }
            elevation = dp(8).toFloat()
        }

        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        titleRow.addView(TextView(this).apply {
            text = "Tanya OsDive"
            textSize = 17f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        titleRow.addView(panelButton("Tutup") { hidePanel() })
        root.addView(titleRow)

        providerWarning = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFFFB020.toInt())
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        root.addView(providerWarning)
        providerButton = panelButton("Isi API key di Provider AI") { openProvider() }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        root.addView(providerButton)

        logText = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFE8E8EA.toInt())
            setPadding(0, dp(8), 0, dp(8))
        }
        logScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(170),
            )
            addView(logText)
        }
        root.addView(logScroll)

        input = EditText(this).apply {
            hint = "Tulis pertanyaan atau perintah…"
            setHintTextColor(0xFF9A9AA0.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 3
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xFF2C2C2E.toInt())
                setStroke(dp(1), 0xFF48484A.toInt())
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        root.addView(input)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        micButton = panelButton("Mic") { toggleMic() }
        askButton = panelButton("Tanya") { ask() }
        runButton = panelButton("Jalankan", hero = true) { runCommand() }
        row.addView(micButton, weighted())
        row.addView(askButton, weighted())
        row.addView(runButton, weighted())
        root.addView(row)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        speakStopButton = panelButton("Berhenti bicara") { OsDiveSpeaker.stop() }
        stopButton = panelButton("Stop perintah") { job?.cancel() }
        row2.addView(speakStopButton, weighted())
        row2.addView(stopButton, weighted())
        root.addView(row2)

        root.addView(TextView(this).apply {
            text = "Tanya = jawaban teks + suara, HP tidak digerakkan. " +
                "Jalankan = OsDive menggerakkan HP, aksi bayar/PIN/OTP tetap ditahan."
            textSize = 12f
            setTextColor(0xFF9A9AA0.toInt())
            setPadding(0, dp(10), 0, 0)
        })
        panelView = root
        refreshButtons()
    }

    private fun weighted() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        .apply { marginEnd = dp(6) }

    private fun panelButton(label: String, hero: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(if (hero) Color.BLACK else Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (hero) 0xFFFF5B14.toInt() else 0xFF2C2C2E.toInt())
            }
            setOnClickListener { onClick() }
        }

    private fun refreshButtons() {
        if (!::askButton.isInitialized) return
        askButton.isEnabled = !busy
        runButton.isEnabled = !busy
        stopButton.isEnabled = busy
        micButton.text = if (listening) "Mendengarkan…" else "Mic"
    }

    private fun log(line: String) {
        logLines = CursorPanelLogic.appendLog(logLines, line)
        CursorOverlayState.add(line)
        refreshLog()
    }

    private fun refreshLog() {
        if (!::logText.isInitialized) return
        logText.text = if (logLines.isEmpty()) {
            "Halo, aku OsDive. Tanya apa saja, atau beri perintah untuk menggerakkan HP."
        } else {
            logLines.joinToString("\n")
        }
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- actions ----------

    /** Selected preset label when its API key is still missing, else null. */
    private fun missingKeyLabel(): String? {
        val store = ProviderStore(applicationContext)
        val preset = Providers.byId(store.load().presetId)
        return if (preset.needsKey && !store.hasKey(preset.id)) preset.label else null
    }

    private fun refreshProviderWarning() {
        if (!::providerWarning.isInitialized) return
        val label = missingKeyLabel()
        if (label == null) {
            providerWarning.visibility = View.GONE
            providerButton.visibility = View.GONE
        } else {
            providerWarning.text =
                "API key $label belum diisi. Tanya dan Jalankan belum bisa bekerja " +
                    "sampai key diisi dan Tes Koneksi berhasil."
            providerWarning.visibility = View.VISIBLE
            providerButton.visibility = View.VISIBLE
        }
    }

    private fun openProvider() {
        hidePanel()
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_PROVIDER, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            log("Gagal membuka Provider AI. Buka OsDive lalu pencet Provider AI.")
        }
    }

    /** Honest stop instead of a silent provider failure when no key is saved. */
    private fun providerBlocked(): Boolean {
        val label = missingKeyLabel() ?: return false
        refreshProviderWarning()
        log("API key $label belum diisi, jadi belum bisa bekerja. Pencet tombol Provider AI di panel ini.")
        return true
    }

    private fun ask() {
        val question = input.text.toString().trim()
        if (question.isEmpty()) {
            log("Tulis pertanyaannya dulu, atau pencet Mic.")
            return
        }
        if (busy || providerBlocked()) return
        busy = true
        refreshButtons()
        log("Kamu: $question")
        input.text.clear()
        job = scope.launch {
            try {
                AssistantChat.ask(applicationContext, history.toList(), question)
                    .onSuccess { answer ->
                        history += CursorPanelLogic.Turn(true, question)
                        history += CursorPanelLogic.Turn(false, answer)
                        log("OsDive: $answer")
                        OsDiveSpeaker.speak(applicationContext, answer, onUnavailable = { log(it) })
                    }
                    .onFailure { log("Gagal bertanya: ${it.message ?: "sebab tidak diketahui"}") }
            } finally {
                busy = false
                refreshButtons()
            }
        }
    }

    private fun runCommand() {
        val command = input.text.toString().trim()
        if (command.isEmpty()) {
            log("Tulis perintahnya dulu, atau pencet Mic.")
            return
        }
        if (busy || providerBlocked()) return
        busy = true
        refreshButtons()
        log("Perintah: $command")
        input.text.clear()
        // Panel must not cover the tap target nor enter the model's snapshot.
        hidePanel()
        var lastLine = ""
        job = scope.launch {
            try {
                PhoneAgent(applicationContext) { line ->
                    lastLine = line
                    log(line)
                }.run(command)
                if (lastLine.isNotBlank()) {
                    OsDiveSpeaker.speak(applicationContext, lastLine, onUnavailable = { log(it) })
                }
            } finally {
                busy = false
                refreshButtons()
                // Reopen with the final log visible; cursor tap closes it again.
                showPanel()
            }
        }
    }

    private fun toggleMic() {
        if (listening) {
            recognizer?.cancel()
            listening = false
            refreshButtons()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            log(
                "Izin mikrofon belum diberikan. Buka OsDive > Mode HP Saja, " +
                    "pencet Perintah suara sekali untuk mengizinkan, lalu kembali ke sini.",
            )
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            log("Pengenalan suara tidak tersedia di HP ini. Ketik saja.")
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(micListener)
            }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        listening = true
        refreshButtons()
        log("Mendengarkan… ucapkan pertanyaan atau perintahmu.")
        runCatching { recognizer?.startListening(intent) }.onFailure {
            listening = false
            refreshButtons()
            log("Mikrofon gagal dimulai. Coba lagi.")
        }
    }

    private val micListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            listening = false
            refreshButtons()
            log("Suara tidak terbaca (kode $error). Coba lagi, atau ketik saja.")
        }

        override fun onResults(results: Bundle?) {
            listening = false
            refreshButtons()
            val heard = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (heard.isEmpty()) {
                log("Suara tidak terbaca. Coba lagi, lebih dekat ke mikrofon.")
            } else {
                input.setText(heard)
                input.setSelection(heard.length)
                log("Hasil suara masuk. Pencet Tanya untuk jawaban, Jalankan untuk menggerakkan HP.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val heard = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (heard.isNotEmpty()) input.setText(heard)
        }
    }

    // ---------- foreground notification ----------

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) Params.TYPE_APPLICATION_OVERLAY else Params.TYPE_PHONE

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Kursor OsDive", NotificationManager.IMPORTANCE_LOW)
                .apply { setSound(null, null) },
        )
    }

    private fun startForegroundCursor() {
        val openApp = PendingIntent.getActivity(
            this, 31, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 32, Intent(this, CursorOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_talk)
            .setContentTitle("Kursor OsDive tampil")
            .setContentText("Ketuk kursor untuk tanya jawab. Geser untuk memindah.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_talk), "Matikan", stop,
                ).build(),
            )
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val ACTION_STOP = "gg.neighbor.musedive.CURSOR_STOP"
        const val ACTION_OPEN_PANEL = "gg.neighbor.musedive.CURSOR_OPEN_PANEL"
        private const val CHANNEL = "cursor"
        private const val NOTIFICATION_ID = 6
        private const val CURSOR_DP = 56
        private const val PREFS = "cursor_overlay"
        private const val KEY_FX = "fx"
        private const val KEY_FY = "fy"

        fun start(context: Context, openPanel: Boolean = false): Boolean =
            runCatching {
                val intent = Intent(context, CursorOverlayService::class.java)
                if (openPanel) intent.action = ACTION_OPEN_PANEL
                context.startForegroundService(intent)
            }.isSuccess

        fun stop(context: Context) {
            context.stopService(Intent(context, CursorOverlayService::class.java))
        }
    }
}
