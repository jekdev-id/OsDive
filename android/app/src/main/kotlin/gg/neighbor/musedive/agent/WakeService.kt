package gg.neighbor.musedive.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import gg.neighbor.musedive.R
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

/**
 * Shared state/log for the "Dive" wake mode, read by the Mode HP Saja screen.
 * Only wake/command events are logged; ordinary speech heard while waiting
 * for the phrase is never recorded here.
 */
object WakeLog {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun setRunning(value: Boolean) {
        _running.value = value
    }

    fun add(line: String) {
        _lines.value = (_lines.value + line).takeLast(60)
    }
}

/**
 * "Panggil Dive": a foreground service that keeps the microphone open and
 * re-runs SpeechRecognizer (id-ID) in a loop, waiting for an utterance that
 * starts with "Dive". Honest limits: this is not a low-power DSP wake word
 * like "Hai Google"; it costs battery, sends speech to the phone's speech
 * recognition service (Google/Samsung) to become text, can be killed by the
 * system or throttled by the STT service, and Android may refuse the
 * microphone while the screen is locked. Default off; the owner toggles it.
 */
class WakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var stopped = false
    private var awaitingCommandUntil = 0L
    private var commandJob: Job? = null
    private val chatHistory = mutableListOf<CursorPanelLogic.Turn>()
    private var pendingAmbiguous: String? = null
    private var pendingAmbiguousUntil = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundWithMic()
        WakeLog.setRunning(true)
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            WakeLog.add("Pengenalan suara tidak tersedia di HP ini; mode Panggil Dive berhenti.")
            stopSelf()
            return
        }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
        }
        WakeLog.add("Mode Panggil \"Dive\" nyala. Ucapkan \"Dive\" lalu perintahmu.")
        handler.post { listen() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            WakeLog.add("Mode Panggil \"Dive\" dimatikan.")
            stopSelf()
        }
        // Not sticky: if the system kills us, Android may refuse a background
        // microphone restart anyway; the owner toggles it on again manually.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        OsDiveSpeaker.stop()
        commandJob?.cancel()
        scope.cancel()
        WakeLog.setRunning(false)
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Panggil Dive", NotificationManager.IMPORTANCE_LOW)
                .apply { setSound(null, null) },
        )
    }

    private fun startForegroundWithMic() {
        val notification = notification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 21, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 22, Intent(this, WakeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_talk)
            .setContentTitle("OsDive mendengarkan panggilan")
            .setContentText("Ucapkan \"Dive\" lalu perintahmu. Mikrofon aktif selama mode ini nyala.")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "Ucapkan \"Dive\" lalu perintahmu, contoh: \"Dive, buka WhatsApp\". " +
                        "Mikrofon aktif terus selama mode ini nyala dan ucapan dikirim ke " +
                        "layanan pengenal suara HP untuk diubah jadi teks.",
                ),
            )
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_talk), "Matikan", stop,
                ).build(),
            )
            .build()
    }

    private fun listen() {
        if (stopped || listening) return
        val speech = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
        }
        listening = true
        runCatching { speech.startListening(intent) }
            .onFailure {
                listening = false
                scheduleRestart(RESTART_BUSY_MS)
            }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (stopped) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ listen() }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            listening = false
            if (stopped) return
            val delay = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> RESTART_QUIET_MS
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> RESTART_BUSY_MS
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> RESTART_NETWORK_MS
                else -> RESTART_HARD_MS
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                error == SpeechRecognizer.ERROR_AUDIO
            ) {
                WakeLog.add("Mikrofon tidak bisa dipakai (izin/audio). Mode Panggil Dive menunggu, periksa izin mikrofon OsDive.")
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            if (stopped) return
            val alternatives = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                .orEmpty()
            handleUtterances(alternatives)
            scheduleRestart(RESTART_QUIET_MS)
        }
    }

    private fun handleUtterances(alternatives: List<String>) {
        val now = System.currentTimeMillis()
        // While TTS speaks, recognizer results are gated: only an explicit
        // "Dive, berhenti" acts, everything else is treated as our own echo.
        if (OsDiveSpeaker.speaking.value) {
            for (heard in alternatives) {
                val parsed = WakePhrase.parse(heard)
                if (parsed is WakeParse.Command &&
                    VoiceIntentClassifier.classify(parsed.text) is VoiceIntent.Stop
                ) {
                    stopEverything()
                    return
                }
            }
            return
        }
        // Answer to "Itu pertanyaan atau perintah?"
        val pending = pendingAmbiguous
        if (pending != null && now < pendingAmbiguousUntil) {
            val heard = alternatives.firstOrNull()?.trim().orEmpty()
            val answerText = when (val parsed = WakePhrase.parse(heard)) {
                is WakeParse.Command -> parsed.text
                else -> heard
            }
            when (VoiceIntentClassifier.clarificationAnswer(answerText)) {
                true -> {
                    pendingAmbiguous = null
                    askQuestion(pending)
                    return
                }
                false -> {
                    pendingAmbiguous = null
                    runAction(pending)
                    return
                }
                null -> {
                    pendingAmbiguous = null
                    WakeLog.add("Jawaban tidak jelas, \"$pending\" tidak dijalankan. Ucapkan \"Dive\" lalu ulangi.")
                    speak("Jawaban tidak jelas, tidak kujalankan. Ucapkan Dive lalu ulangi.")
                    return
                }
            }
        }
        if (now < awaitingCommandUntil) {
            val heard = alternatives.firstOrNull()?.trim().orEmpty()
            if (heard.isNotEmpty()) {
                awaitingCommandUntil = 0L
                // "Dive" again plus command still counts as the command.
                val command = when (val parsed = WakePhrase.parse(heard)) {
                    is WakeParse.Command -> parsed.text
                    WakeParse.WakeOnly -> {
                        awaitingCommandUntil = now + AWAIT_COMMAND_MS
                        WakeLog.add("Ya? Ucapkan perintahnya.")
                        return
                    }
                    WakeParse.NotWake -> heard
                }
                runCommand(command)
                return
            }
        }
        // First alternative that starts with the wake phrase wins; ordinary
        // speech without it is ignored and never logged.
        for (heard in alternatives) {
            when (val parsed = WakePhrase.parse(heard)) {
                is WakeParse.Command -> {
                    runCommand(parsed.text)
                    return
                }
                WakeParse.WakeOnly -> {
                    awaitingCommandUntil = now + AWAIT_COMMAND_MS
                    WakeLog.add("Ya? Ucapkan perintahnya.")
                    return
                }
                WakeParse.NotWake -> Unit
            }
        }
    }

    /**
     * Full voice routing without touching the phone: a question is answered
     * by chat + TTS and never moves the phone, an action verb runs
     * PhoneAgent + RiskGate, unclear intent is asked back, never guessed.
     */
    private fun runCommand(command: String) {
        when (val intent = VoiceIntentClassifier.classify(command)) {
            is VoiceIntent.Stop -> stopEverything()
            is VoiceIntent.Question -> askQuestion(intent.text)
            is VoiceIntent.Action -> runAction(intent.text)
            is VoiceIntent.Ambiguous -> {
                if (commandJob?.isActive == true) {
                    WakeLog.add("Panggilan \"${intent.text}\" diabaikan: perintah sebelumnya masih jalan.")
                    return
                }
                pendingAmbiguous = intent.text
                pendingAmbiguousUntil = System.currentTimeMillis() + AWAIT_COMMAND_MS
                WakeLog.add("\"${intent.text}\" — itu pertanyaan atau perintah? Jawab \"pertanyaan\" atau \"perintah\".")
                CursorOverlayState.add("Dive: \"${intent.text}\" — pertanyaan atau perintah?")
                speak("Itu pertanyaan atau perintah?")
            }
        }
    }

    private fun askQuestion(question: String) {
        if (commandJob?.isActive == true) {
            WakeLog.add("Pertanyaan \"$question\" diabaikan: perintah sebelumnya masih jalan.")
            return
        }
        WakeLog.add("Pertanyaan suara: \"$question\"")
        CursorOverlayState.add("Kamu: $question")
        commandJob = scope.launch {
            AssistantChat.ask(applicationContext, chatHistory.toList(), question)
                .onSuccess { answer ->
                    chatHistory += CursorPanelLogic.Turn(true, question)
                    chatHistory += CursorPanelLogic.Turn(false, answer)
                    WakeLog.add("OsDive: $answer")
                    CursorOverlayState.add("OsDive: $answer")
                    speak(answer)
                }
                .onFailure {
                    val reason = "Gagal menjawab: ${it.message ?: "sebab tidak diketahui"}"
                    WakeLog.add(reason)
                    CursorOverlayState.add(reason)
                    speak(reason)
                }
        }
    }

    private fun runAction(command: String) {
        if (commandJob?.isActive == true) {
            WakeLog.add("Panggilan \"$command\" diabaikan: perintah sebelumnya masih jalan.")
            return
        }
        WakeLog.add("Perintah suara: \"$command\"")
        CursorOverlayState.add("Perintah: $command")
        var lastLine = ""
        commandJob = scope.launch {
            PhoneAgent(applicationContext) { line ->
                lastLine = line
                WakeLog.add(line)
                CursorOverlayState.add(line)
            }.run(command)
            if (lastLine.isNotBlank()) speak(lastLine)
        }
    }

    private fun stopEverything() {
        OsDiveSpeaker.stop()
        val wasRunning = commandJob?.isActive == true
        commandJob?.cancel()
        pendingAmbiguous = null
        WakeLog.add(if (wasRunning) "Berhenti. Perintah dihentikan." else "Berhenti bicara.")
        CursorOverlayState.add("Berhenti.")
    }

    private fun speak(text: String) {
        OsDiveSpeaker.speak(applicationContext, text, onUnavailable = { WakeLog.add(it) })
    }

    companion object {
        const val ACTION_STOP = "gg.neighbor.musedive.WAKE_STOP"
        private const val CHANNEL = "wake"
        private const val NOTIFICATION_ID = 5
        private const val AWAIT_COMMAND_MS = 15_000L
        private const val RESTART_QUIET_MS = 600L
        private const val RESTART_BUSY_MS = 2_000L
        private const val RESTART_NETWORK_MS = 5_000L
        private const val RESTART_HARD_MS = 10_000L

        fun start(context: Context): Boolean =
            runCatching {
                context.startForegroundService(Intent(context, WakeService::class.java))
            }.isSuccess

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeService::class.java))
        }
    }
}
