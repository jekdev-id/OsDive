package gg.neighbor.musedive.agent

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One shared Indonesian TTS voice for the cursor panel and Panggil Dive.
 * Honest failure: if the phone has no TTS engine or no Indonesian voice,
 * [speak] reports it through [onUnavailable] and the answer stays text-only.
 */
object OsDiveSpeaker {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var indonesian = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    private var onDone: (() -> Unit)? = null

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    fun speak(context: Context, text: String, onUnavailable: (String) -> Unit = {}, done: () -> Unit = {}) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            done()
            return
        }
        main.post {
            ensureEngine(context.applicationContext, onUnavailable)
            if (ready) {
                if (!indonesian) {
                    onUnavailable(
                        "Suara Bahasa Indonesia tidak tersedia di HP ini, jawaban hanya tampil sebagai teks.",
                    )
                    done()
                } else {
                    utter(clean, done)
                }
            } else {
                // Engine still warming up; the init callback speaks or reports.
                pending = clean to done
                pendingUnavailable = onUnavailable
            }
        }
    }

    private var pendingUnavailable: (String) -> Unit = {}

    private fun ensureEngine(context: Context, onUnavailable: (String) -> Unit) {
        if (tts != null) return
        tts = TextToSpeech(context) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale("id", "ID"))
                    indonesian = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                    ready = true
                    tts?.setOnUtteranceProgressListener(listener)
                    val queued = pending
                    pending = null
                    if (queued != null) {
                        if (indonesian) {
                            utter(queued.first) { queued.second?.invoke() }
                        } else {
                            pendingUnavailable(
                                "Suara Bahasa Indonesia tidak tersedia di HP ini, jawaban hanya tampil sebagai teks.",
                            )
                            queued.second?.invoke()
                        }
                    }
                } else {
                    tts?.shutdown()
                    tts = null
                    val queued = pending
                    pending = null
                    pendingUnavailable(
                        "Mesin suara (TTS) tidak tersedia di HP ini, jawaban hanya tampil sebagai teks.",
                    )
                    queued?.second?.invoke()
                }
            }
        }
    }

    private fun utter(text: String, done: () -> Unit) {
        onDone = done
        _speaking.value = true
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
        if (result != TextToSpeech.SUCCESS) {
            _speaking.value = false
            onDone = null
            done()
        }
    }

    fun stop() {
        main.post {
            tts?.stop()
            if (_speaking.value) {
                _speaking.value = false
                val callback = onDone
                onDone = null
                callback?.invoke()
            }
            pending = null
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finish()
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finish()
        override fun onError(utteranceId: String?, errorCode: Int) = finish()

        private fun finish() {
            main.post {
                _speaking.value = false
                val callback = onDone
                onDone = null
                callback?.invoke()
            }
        }
    }

    private const val UTTERANCE_ID = "osdive-answer"
}
