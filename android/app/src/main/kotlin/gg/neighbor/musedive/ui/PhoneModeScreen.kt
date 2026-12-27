package gg.neighbor.musedive.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import gg.neighbor.musedive.a11y.AccessibilityPhone
import gg.neighbor.musedive.agent.CursorOverlayService
import gg.neighbor.musedive.agent.CursorOverlayState
import gg.neighbor.musedive.agent.PhoneAgent
import gg.neighbor.musedive.agent.PhoneModeLaunch
import gg.neighbor.musedive.agent.WakeLog
import gg.neighbor.musedive.agent.WakeService
import gg.neighbor.musedive.provider.ProviderStore
import gg.neighbor.musedive.provider.Providers
import gg.neighbor.musedive.ui.theme.Key
import gg.neighbor.musedive.ui.theme.LocalPalette
import gg.neighbor.musedive.ui.theme.MuseType
import gg.neighbor.musedive.ui.theme.PageColumn
import gg.neighbor.musedive.ui.theme.PageTop
import gg.neighbor.musedive.ui.theme.Signal
import gg.neighbor.musedive.ui.theme.Space
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Mode HP Saja: jalankan perintah langsung dari HP ini pakai API key sendiri,
 * tanpa laptop/PC dan tanpa pairing. Log langkah tampil di sini; aksi
 * berisiko ditahan RiskGate dan diminta dilakukan manual.
 */
@Composable
fun PhoneModeScreen(
    onBack: () -> Unit,
    onProvider: () -> Unit,
    autoLaunch: Boolean = false,
    onAutoLaunchConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val store = remember { ProviderStore(context) }
    val scope = rememberCoroutineScope()

    val config = remember { store.load() }
    val preset = remember { Providers.byId(config.presetId) }
    val hasKey = remember { !preset.needsKey || store.hasKey(preset.id) }
    val accessibilityOn = remember { AccessibilityPhone(context).readiness().accessibility }

    val commandState = remember { mutableStateOf("") }
    var command by commandState
    val logLines = remember { mutableStateListOf<String>() }
    var job by remember { mutableStateOf<Job?>(null) }
    var running by remember { mutableStateOf(false) }

    // Perintah suara: hasil bicara hanya mengisi field Perintah, tidak
    // langsung jalan; Bos memeriksa lalu menekan Jalankan sendiri.
    val listeningState = remember { mutableStateOf(false) }
    var listening by listeningState
    val voiceStatusState = remember { mutableStateOf<String?>(null) }
    var voiceStatus by voiceStatusState
    var launchStatus by remember { mutableStateOf<String?>(null) }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context).also { speech ->
                speech.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listeningState.value = true
                        voiceStatusState.value = "Mendengarkan… ucapkan perintahmu."
                    }

                    override fun onBeginningOfSpeech() {
                        voiceStatusState.value = "Mendengarkan…"
                    }

                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        voiceStatusState.value = "Selesai mendengar, mengolah suara…"
                    }

                    override fun onError(error: Int) {
                        listeningState.value = false
                        voiceStatusState.value = voiceErrorText(error)
                    }

                    override fun onResults(results: Bundle?) {
                        listeningState.value = false
                        val heard = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (heard.isEmpty()) {
                            voiceStatusState.value = "Suara tidak terbaca. Coba lagi, lebih dekat ke mikrofon."
                        } else {
                            commandState.value = heard
                            voiceStatusState.value =
                                "Hasil suara masuk ke field Perintah. Periksa dulu, lalu pencet Jalankan."
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val heard = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (heard.isNotEmpty()) commandState.value = heard
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }
        } else {
            null
        }
    }
    DisposableEffect(Unit) {
        onDispose { recognizer?.destroy() }
    }

    fun startListening() {
        val speech = recognizer
        if (speech == null) {
            voiceStatus = "Pengenalan suara tidak tersedia di HP ini. Ketik perintahnya saja."
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan perintahmu")
        }
        listening = true
        voiceStatus = "Menyiapkan mikrofon…"
        speech.startListening(intent)
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            listening = false
            voiceStatus = "Izin mikrofon ditolak, perintah suara tidak bisa dipakai. " +
                "Izinkan di Pengaturan > Aplikasi > OsDive > Izin, atau ketik perintahnya."
        }
    }

    // Panggil "Dive": toggle default mati, foreground service mikrofon.
    val wakeRunning by WakeLog.running.collectAsState()
    val wakeLines by WakeLog.lines.collectAsState()

    fun startWake() {
        if (WakeService.start(context)) {
            voiceStatus = "Mode Panggil \"Dive\" nyala. Ucapkan \"Dive\" lalu perintahmu."
        } else {
            voiceStatus = "Mode Panggil \"Dive\" gagal dinyalakan. Periksa izin mikrofon OsDive."
        }
    }

    val wakePermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            startWake()
            if (Build.VERSION.SDK_INT >= 33 &&
                result[Manifest.permission.POST_NOTIFICATIONS] != true
            ) {
                voiceStatus = "Mode Panggil \"Dive\" nyala, tapi izin notifikasi ditolak: " +
                    "notifikasi \"mendengarkan panggilan\" mungkin tidak tampil. " +
                    "Matikan lewat toggle di sini."
            }
        } else {
            voiceStatus = "Izin mikrofon ditolak, mode Panggil \"Dive\" tidak bisa nyala. " +
                "Izinkan di Pengaturan > Aplikasi > OsDive > Izin."
        }
    }

    // Kursor selalu tampil + panel tanya jawab melayang, default mati.
    val cursorRunning by CursorOverlayState.running.collectAsState()
    val cursorLines by CursorOverlayState.lines.collectAsState()

    fun startCursor(openPanel: Boolean = false) {
        if (CursorOverlayService.start(context, openPanel = openPanel)) {
            voiceStatus = if (openPanel) {
                "Kursor OsDive tampil dan panel tanya jawab terbuka."
            } else {
                "Kursor OsDive tampil. Ketuk kursornya untuk tanya jawab, geser untuk memindah."
            }
        } else {
            voiceStatus = "Kursor gagal dinyalakan. Periksa izin tampil di atas aplikasi lain."
        }
    }

    val cursorPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        // Mic/notification denial does not block the cursor; panel mic just stays off.
        startCursor()
        if (result[Manifest.permission.RECORD_AUDIO] != true) {
            voiceStatus = "Kursor tampil, tapi izin mikrofon ditolak: tombol Mic di panel tidak bisa dipakai. " +
                "Ketik saja, atau izinkan di Pengaturan > Aplikasi > OsDive > Izin."
        }
    }

    // One tap from Home: cursor + Panggil "Dive" + panel popup together.
    // Permissions are asked in order (overlay, then mic + notifications);
    // a refusal never blocks the parts that can still run.
    fun launchInputs() = PhoneModeLaunch.Inputs(
        overlayGranted = Settings.canDrawOverlays(context),
        micGranted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED,
        notificationsGranted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED,
        providerReady = hasKey,
    )

    fun startAll() {
        val inputs = launchInputs()
        if (inputs.overlayGranted) startCursor(openPanel = true)
        if (inputs.micGranted) startWake()
        val lines = listOfNotNull(PhoneModeLaunch.readyLine(inputs)) +
            PhoneModeLaunch.statusLines(inputs)
        launchStatus = lines.joinToString("\n")
    }

    val launchPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        // Re-read the real grants; whatever was refused stays off, honestly.
        startAll()
    }

    fun askMicAndNotifications() {
        val needed = mutableListOf<String>()
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) needed += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) needed += Manifest.permission.POST_NOTIFICATIONS
        if (needed.isEmpty()) startAll() else launchPermissions.launch(needed.toTypedArray())
    }

    val overlaySettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // Back from Settings, granted or not: continue with mic + notifications.
        askMicAndNotifications()
    }

    fun launchAll() {
        if (!Settings.canDrawOverlays(context)) {
            launchStatus = "Izinkan dulu OsDive tampil di atas aplikasi lain di layar " +
                "Pengaturan yang terbuka. Kembali dari sana, kursor, panel, dan " +
                "Panggil \"Dive\" langsung dinyalakan. Menolak juga boleh: " +
                "Panggil \"Dive\" tetap dinyalakan tanpa kursor."
            overlaySettings.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ),
            )
        } else {
            askMicAndNotifications()
        }
    }

    LaunchedEffect(autoLaunch) {
        if (autoLaunch) {
            onAutoLaunchConsumed()
            launchAll()
        }
    }

    PageColumn {
        PageTop("Mode HP Saja", onBack)
        Text(
            "Tanpa laptop, tanpa pairing. OsDive membaca teks layar, bertanya ke " +
                "provider AI pilihanmu pakai API key kamu sendiri, lalu mengetuk / " +
                "mengetik / membuka aplikasi untukmu, maksimal ${PhoneAgent.MAX_STEPS} langkah. " +
                "Aksi bayar, transfer, PIN, OTP, dan password selalu ditahan dan harus kamu lakukan manual.",
            style = MuseType.body, color = palette.ink2,
        )
        Spacer(Modifier.height(Space.m))
        Key(
            "Nyalakan kursor + Dive + panel",
            onClick = { launchAll() },
            modifier = Modifier.fillMaxWidth(),
            fill = Signal.hero,
        )
        Spacer(Modifier.height(Space.s))
        Text(
            "Satu ketuk dari Home langsung menyalakan semuanya: kursor tampil di " +
                "layar, panel tanya jawab terbuka sebagai popup, dan Panggil \"Dive\" " +
                "mendengarkan. Tinggal ucapkan \"Dive\" lalu pertanyaan atau " +
                "perintahmu, atau ketik di panel. Toggle di bawah buat mematikan.",
            style = MuseType.body, color = palette.ink2,
        )
        launchStatus?.let { status ->
            Spacer(Modifier.height(Space.s))
            Text(status, style = MuseType.body, color = palette.ink)
        }
        Spacer(Modifier.height(Space.m))
        Text(
            "Provider terpilih: ${preset.label} · model ${config.model}",
            style = MuseType.headline, color = palette.ink,
        )
        if (!hasKey) {
            Spacer(Modifier.height(Space.s))
            Text(
                "API key ${preset.label} belum diisi, mode ini belum bisa jalan. " +
                    "Isi dulu di layar Provider AI, lalu Tes Koneksi.",
                style = MuseType.body, color = palette.ink,
            )
            Spacer(Modifier.height(Space.s))
            Key("Buka Provider AI", onProvider, Modifier.fillMaxWidth(), fill = Signal.hero)
        }
        if (!accessibilityOn) {
            Spacer(Modifier.height(Space.s))
            Text(
                "Aksesibilitas OsDive belum aktif. Aktifkan di Pengaturan > " +
                    "Aksesibilitas > OsDive supaya OsDive bisa membaca layar dan mengetuk.",
                style = MuseType.body, color = palette.ink,
            )
        }
        Spacer(Modifier.height(Space.l))

        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            label = { Text("Perintah") },
            placeholder = { Text("Contoh: buka WhatsApp lalu cari chat Budi") },
            supportingText = {
                Text("Sesudah Jalankan, HP pindah ke layar Home dan OsDive bekerja di aplikasi lain. Buka lagi OsDive untuk melihat log atau menekan Stop.")
            },
            enabled = !running,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s))
        Key(
            if (listening) "Mendengarkan… pencet untuk berhenti" else "Perintah suara",
            onClick = {
                if (listening) {
                    recognizer?.cancel()
                    listening = false
                    voiceStatus = "Mendengarkan dihentikan."
                } else if (
                    context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    startListening()
                } else {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            fill = if (listening) Signal.stop else null,
            enabled = !running,
        )
        voiceStatus?.let { status ->
            Spacer(Modifier.height(Space.s))
            Text(status, style = MuseType.body, color = palette.ink2)
        }
        Spacer(Modifier.height(Space.m))
        Text("Panggil \"Dive\"", style = MuseType.headline, color = palette.ink)
        Spacer(Modifier.height(Space.s))
        Text(
            "Nyalakan, lalu ucapkan \"Dive\" diikuti perintah, contoh: \"Dive, buka WhatsApp\". " +
                "Atau ucapkan \"Dive\" saja, lalu perintah berikutnya. Jujur: mikrofon aktif " +
                "terus selama mode ini nyala, makan baterai, dan ucapan dikirim ke layanan " +
                "pengenal suara HP (Google/Samsung) untuk diubah jadi teks, dan layanan " +
                "itu bisa memproses ucapanmu di cloud mereka. Tidak ada verifikasi " +
                "pembicara: siapa pun di dekat HP bisa memanggil \"Dive\" dan memberi " +
                "perintah, jadi matikan mode ini di tempat ramai. Ini bukan " +
                "wake-word hemat daya seperti Hai Google, dan bisa berhenti bila sistem " +
                "mematikan layanannya atau layar terkunci.",
            style = MuseType.body, color = palette.ink2,
        )
        Spacer(Modifier.height(Space.s))
        Key(
            if (wakeRunning) "Panggil \"Dive\": NYALA — pencet untuk matikan"
            else "Panggil \"Dive\": mati — pencet untuk nyalakan",
            onClick = {
                if (wakeRunning) {
                    WakeService.stop(context)
                    voiceStatus = "Mode Panggil \"Dive\" dimatikan, mikrofon lepas."
                } else {
                    val needed = mutableListOf<String>()
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                        PackageManager.PERMISSION_GRANTED
                    ) needed += Manifest.permission.RECORD_AUDIO
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) needed += Manifest.permission.POST_NOTIFICATIONS
                    if (needed.isEmpty()) startWake() else wakePermissions.launch(needed.toTypedArray())
                }
            },
            modifier = Modifier.fillMaxWidth(),
            fill = if (wakeRunning) Signal.hero else null,
        )
        if (wakeLines.isNotEmpty()) {
            Spacer(Modifier.height(Space.s))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                wakeLines.takeLast(8).forEach { line ->
                    Text(line, style = MuseType.mono, color = palette.ink)
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        Text("Kursor OsDive selalu tampil", style = MuseType.headline, color = palette.ink)
        Spacer(Modifier.height(Space.s))
        Text(
            "Kursor kecil selalu terlihat di atas aplikasi lain, bisa digeser ke tepi. " +
                "Ketuk kursor untuk panel tanya jawab melayang: Tanya untuk jawaban teks + " +
                "suara tanpa menggerakkan HP, Jalankan untuk perintah. Suara juga bisa penuh " +
                "tanpa sentuh: nyalakan Panggil \"Dive\", lalu \"Dive, apa itu inflasi?\" " +
                "dijawab dan dibacakan, \"Dive, buka WhatsApp\" dijalankan, \"Dive, berhenti\" " +
                "menghentikan. Butuh izin tampil di atas aplikasi lain. Android memblokir " +
                "overlay di sebagian layar perbankan/aman, itu keputusan sistem.",
            style = MuseType.body, color = palette.ink2,
        )
        Spacer(Modifier.height(Space.s))
        Key(
            if (cursorRunning) "Kursor selalu tampil: NYALA — pencet untuk matikan"
            else "Kursor selalu tampil: mati — pencet untuk nyalakan",
            onClick = {
                if (cursorRunning) {
                    CursorOverlayService.stop(context)
                    voiceStatus = "Kursor OsDive dimatikan."
                } else if (!Settings.canDrawOverlays(context)) {
                    voiceStatus = "Izinkan dulu OsDive tampil di atas aplikasi lain di layar " +
                        "Pengaturan yang terbuka, lalu kembali ke sini dan pencet tombol ini lagi."
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                } else {
                    val needed = mutableListOf<String>()
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                        PackageManager.PERMISSION_GRANTED
                    ) needed += Manifest.permission.RECORD_AUDIO
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
                    ) needed += Manifest.permission.POST_NOTIFICATIONS
                    if (needed.isEmpty()) startCursor() else cursorPermissions.launch(needed.toTypedArray())
                }
            },
            modifier = Modifier.fillMaxWidth(),
            fill = if (cursorRunning) Signal.hero else null,
        )
        if (cursorLines.isNotEmpty()) {
            Spacer(Modifier.height(Space.s))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                cursorLines.takeLast(8).forEach { line ->
                    Text(line, style = MuseType.mono, color = palette.ink)
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Key(
                if (running) "Sedang jalan…" else "Jalankan",
                onClick = {
                    val text = command.trim()
                    if (text.isEmpty()) {
                        logLines += "Perintah masih kosong."
                        return@Key
                    }
                    if (!hasKey) {
                        logLines += "API key ${preset.label} belum diisi. Buka Provider AI dulu."
                        return@Key
                    }
                    logLines.clear()
                    running = true
                    job = scope.launch {
                        try {
                            PhoneAgent(context) { line -> logLines += line }.run(text)
                        } finally {
                            running = false
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                fill = Signal.hero,
                enabled = !running,
            )
            Key(
                "Stop",
                onClick = { job?.cancel() },
                modifier = Modifier.weight(1f),
                fill = if (running) Signal.stop else null,
                enabled = running,
            )
        }

        if (logLines.isNotEmpty()) {
            Spacer(Modifier.height(Space.l))
            Text("Log langkah", style = MuseType.headline, color = palette.ink)
            Spacer(Modifier.height(Space.s))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                logLines.forEach { line ->
                    Text(line, style = MuseType.mono, color = palette.ink)
                }
            }
        }
        Spacer(Modifier.height(Space.l))
        Text(
            "Catatan jujur: yang dikirim ke provider hanya teks layar dan perintahmu, " +
                "tanpa screenshot. Ketukan berdasarkan teks yang terlihat, jadi tombol " +
                "bergambar tanpa teks bisa tidak ketemu. Model harus mendukung chat biasa.",
            style = MuseType.body, color = palette.ink2,
            modifier = Modifier.padding(bottom = Space.m),
        )
    }
}

/** Jujur Bahasa Indonesia untuk tiap kode error SpeechRecognizer. */
private fun voiceErrorText(error: Int): String = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH ->
        "Suara tidak dikenali. Coba lagi, ucapkan lebih jelas."
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
        "Tidak ada suara terdengar. Pencet Perintah suara lalu langsung bicara."
    SpeechRecognizer.ERROR_AUDIO ->
        "Mikrofon bermasalah. Periksa izin mikrofon OsDive, lalu coba lagi."
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
        "Izin mikrofon belum diberikan. Izinkan di Pengaturan > Aplikasi > OsDive > Izin."
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
        "Jaringan bermasalah, pengenalan suara butuh internet di HP ini. Coba lagi atau ketik perintahnya."
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
        "Pengenalan suara sedang sibuk. Tunggu sebentar, lalu coba lagi."
    SpeechRecognizer.ERROR_SERVER ->
        "Server pengenalan suara bermasalah. Coba lagi nanti, atau ketik perintahnya."
    else ->
        "Perintah suara gagal (kode $error). Coba lagi, atau ketik perintahnya."
}
