package com.novavoice.offline

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.util.Log
import com.novavoice.offline.engine.Mood
import com.novavoice.offline.engine.NovaVoiceEngine
import com.novavoice.offline.engine.Persona
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** NOVAVOICE sebagai mesin suara Android, sepenuhnya offline. */
class NovaTtsService : TextToSpeechService() {
    private lateinit var engine: NovaVoiceEngine

    @Volatile
    private var stopped = false

    override fun onCreate() {
        // Harus sebelum super.onCreate(), yang sudah memanggil fungsi bahasa.
        engine = NovaVoiceEngine.shared(this)
        engine.keepLoaded = true
        super.onCreate()
        Thread { runCatching { engine.warmUp() }.onFailure { Log.e(NovaVoiceEngine.TAG, "pemanasan gagal", it) } }.start()
    }

    override fun onDestroy() {
        stopped = true
        engine.keepLoaded = false
        super.onDestroy()
        Thread { engine.release() }.start()
    }

    private fun indonesian(lang: String?) = lang?.lowercase(Locale.ROOT) in listOf("ind", "id", "in")

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int = when {
        !indonesian(lang) -> TextToSpeech.LANG_NOT_SUPPORTED
        country.isNullOrEmpty() -> TextToSpeech.LANG_AVAILABLE
        else -> TextToSpeech.LANG_COUNTRY_AVAILABLE
    }

    override fun onGetLanguage(): Array<String> = arrayOf("ind", "IDN", "")

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int =
        onIsLanguageAvailable(lang, country, variant)

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        val prefs = getSharedPreferences("suara", 0)
        // Aplikasi pemanggil (mis. NIKO) boleh memilih suara sendiri; kalau tidak, pakai pilihan di aplikasi ini.
        val diminta = request.params?.getInt("com.novavoice.offline.sid", -1) ?: -1
        val sid = (if (diminta in 0..9) diminta else prefs.getInt("sid", 0)).coerceIn(0, 9)
        val persona = Persona.entries[prefs.getInt("persona", 0).coerceIn(0, Persona.entries.size - 1)]
        val speed = request.speechRate / 100f
        val pitch = request.pitch / 100f
        // Jika pemanggil sudah mengatur nada/kecepatan sendiri, jangan ditumpuk dengan nada otomatis.
        val mood = if (request.speechRate == 100 && request.pitch == 100) null else Mood.NETRAL
        val start = System.currentTimeMillis()
        var started = false
        try {
            engine.stream(request.charSequenceText.toString(), sid, speed, persona, pitch, mood, { stopped }) { samples, rate ->
                if (!started) {
                    started = true
                    Log.i(NovaVoiceEngine.TAG, "bunyi pertama setelah ${System.currentTimeMillis() - start} ms")
                    if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return@stream false
                }
                val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                samples.forEach { bytes.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
                val data = bytes.array()
                var offset = 0
                while (offset < data.size && !stopped) {
                    val length = minOf(callback.maxBufferSize, data.size - offset)
                    if (callback.audioAvailable(data, offset, length) != TextToSpeech.SUCCESS) return@stream false
                    offset += length
                }
                !stopped
            }
            if (!started) callback.start(44100, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
        } catch (e: Throwable) {
            Log.e(NovaVoiceEngine.TAG, "sintesis gagal", e)
            callback.error()
        }
    }
}
