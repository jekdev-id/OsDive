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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import gg.neighbor.musedive.provider.ProviderClient
import gg.neighbor.musedive.provider.ProviderConfig
import gg.neighbor.musedive.provider.ProviderPreset
import gg.neighbor.musedive.provider.ProviderStore
import gg.neighbor.musedive.provider.Providers
import gg.neighbor.musedive.ui.theme.Key
import gg.neighbor.musedive.ui.theme.LocalPalette
import gg.neighbor.musedive.ui.theme.MuseType
import gg.neighbor.musedive.ui.theme.PageColumn
import gg.neighbor.musedive.ui.theme.PageTop
import gg.neighbor.musedive.ui.theme.Signal
import gg.neighbor.musedive.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Provider AI (BYO key): pick a preset, edit model/endpoint, paste the owner's
 * own API key, save it encrypted on this phone, and prove the connection with
 * one short message. The saved key is never shown again; leaving the field
 * blank keeps the stored key.
 */
@Composable
fun ProviderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val store = remember { ProviderStore(context) }
    val client = remember { ProviderClient() }
    val scope = rememberCoroutineScope()

    var preset by remember { mutableStateOf(Providers.byId(store.load().presetId)) }
    var model by remember { mutableStateOf(store.load().model) }
    var endpoint by remember { mutableStateOf(store.load().endpoint) }
    var apiKey by remember { mutableStateOf("") }
    var hasSavedKey by remember { mutableStateOf(store.hasKey(preset.id)) }
    var status by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun select(next: ProviderPreset) {
        preset = next
        val saved = store.configFor(next)
        model = saved.model
        endpoint = saved.endpoint
        apiKey = ""
        hasSavedKey = store.hasKey(next.id)
        status = null
        reply = null
    }

    fun config() = ProviderConfig(preset.id, model.trim(), endpoint.trim())

    fun save(): Boolean {
        Providers.validateEndpoint(endpoint)?.let {
            status = it
            return false
        }
        if (model.isBlank()) {
            status = "Model masih kosong."
            return false
        }
        store.save(config(), apiKey)
        hasSavedKey = store.hasKey(preset.id)
        apiKey = ""
        status = "Tersimpan. API key terenkripsi di HP ini dan tidak ditampilkan lagi."
        return true
    }

    PageColumn {
        PageTop("Provider AI", onBack)
        Text(
            "Pakai API key kamu sendiri. Kunci disimpan terenkripsi di HP ini, " +
                "hanya dikirim ke endpoint provider yang kamu pilih.",
            style = MuseType.body, color = palette.ink2,
        )
        Spacer(Modifier.height(Space.l))

        Text("Provider", style = MuseType.headline, color = palette.ink)
        Spacer(Modifier.height(Space.s))
        Providers.presets.chunked(2).forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                row.forEach { item ->
                    Key(
                        item.label,
                        onClick = { select(item) },
                        modifier = Modifier.weight(1f),
                        fill = if (item.id == preset.id) Signal.hero else null,
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(Space.m))

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.m))
        OutlinedTextField(
            value = endpoint,
            onValueChange = { endpoint = it },
            label = { Text("Endpoint") },
            supportingText = {
                Text("HTTPS wajib. HTTP hanya untuk server lokal di HP ini (Ollama).")
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.m))
        if (preset.needsKey) {
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API key ${preset.label}") },
                placeholder = { Text(if (hasSavedKey) "Sudah tersimpan — kosongkan bila tidak diganti" else "Tempel API key di sini") },
                supportingText = {
                    Text(
                        if (hasSavedKey) "Kunci tersimpan tidak ditampilkan lagi. Isi hanya untuk mengganti."
                        else "Kunci tidak pernah ditampilkan lagi setelah disimpan.",
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            if (hasSavedKey) {
                Spacer(Modifier.height(Space.s))
                Key("Hapus API key tersimpan", onClick = {
                    store.clearKey(preset.id)
                    hasSavedKey = false
                    status = "API key ${preset.label} dihapus dari HP ini."
                })
            }
        } else {
            Text(
                "Ollama lokal tidak butuh API key. Pastikan Ollama jalan di HP ini " +
                    "dan modelnya sudah terunduh.",
                style = MuseType.body, color = palette.ink2,
            )
        }
        Spacer(Modifier.height(Space.l))

        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Key(
                "Simpan", onClick = { save() },
                modifier = Modifier.fillMaxWidth(), fill = Signal.hero,
            )
            Key(
                if (busy) "Menghubungi ${preset.label}…" else "Tes Koneksi",
                onClick = {
                    if (!save()) return@Key
                    busy = true
                    reply = null
                    status = "Mengirim pesan tes ke ${preset.label}…"
                    val chosen = preset
                    val chosenConfig = config()
                    scope.launch {
                        val result = client.chat(
                            preset = chosen,
                            endpoint = chosenConfig.endpoint,
                            model = chosenConfig.model,
                            apiKey = store.apiKey(chosen.id),
                        )
                        busy = false
                        result.fold(
                            onSuccess = {
                                status = "Koneksi berhasil. Balasan ${chosen.label}:"
                                reply = it
                            },
                            onFailure = {
                                status = "Koneksi gagal: ${it.message ?: "sebab tidak diketahui"}"
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
        }

        status?.let {
            Spacer(Modifier.height(Space.l))
            Text(it, style = MuseType.body, color = palette.ink)
        }
        reply?.let {
            Spacer(Modifier.height(Space.s))
            Text(it, style = MuseType.headline, color = palette.ink)
        }
    }
}
