package gg.neighbor.musedive.ui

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
import gg.neighbor.musedive.agent.PhoneAgent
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
fun PhoneModeScreen(onBack: () -> Unit, onProvider: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val store = remember { ProviderStore(context) }
    val scope = rememberCoroutineScope()

    val config = remember { store.load() }
    val preset = remember { Providers.byId(config.presetId) }
    val hasKey = remember { !preset.needsKey || store.hasKey(preset.id) }
    val accessibilityOn = remember { AccessibilityPhone(context).readiness().accessibility }

    var command by remember { mutableStateOf("") }
    val logLines = remember { mutableStateListOf<String>() }
    var job by remember { mutableStateOf<Job?>(null) }
    var running by remember { mutableStateOf(false) }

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
