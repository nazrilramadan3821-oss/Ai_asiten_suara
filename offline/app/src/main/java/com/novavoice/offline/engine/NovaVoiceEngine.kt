package com.novavoice.offline.engine

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/** Suara preset model Supertonic 3. Gender dipastikan dari pengukuran tinggi nada. */
data class VoicePreset(val sid: Int, val label: String, val female: Boolean)

val VOICES = (0..9).map { VoicePreset(it, if (it < 5) "Feminin ${it + 1}" else "Maskulin ${it - 4}", it < 5) }

data class Stats(val audioSeconds: Float, val generateSeconds: Float)

class NotEnoughMemory(message: String) : Exception(message)

/**
 * NOVAVOICE TTS Engine: normalisasi teks -> pemotongan -> model neural Supertonic 3 (ONNX,
 * lewat sherpa-onnx; tokenisasi, decoder, dan vocoder ada di dalamnya) -> WAV.
 * Tidak satu pun langkah memakai jaringan. Fungsi-fungsi ini blocking: jangan panggil di UI thread.
 */
class NovaVoiceEngine(private val context: Context) {
    private var tts: OfflineTts? = null

    val isLoaded get() = tts != null

    /** true selama layanan suara dipakai aplikasi lain: model jangan dilepas agar jawaban cepat. */
    @Volatile
    var keepLoaded = false

    /** Memuat model dan menjalankan satu sintesis pendek agar permintaan pertama tidak lambat. */
    @Synchronized
    fun warmUp() {
        load()
        tts!!.generateWithConfig("Halo.", GenerationConfig(sid = 0, numSteps = 2, extra = mapOf("lang" to "id")))
    }

    /**
     * Sintesis mengalir: [sink] menerima audio per potongan begitu selesai, sehingga pemutaran bisa
     * dimulai sebelum seluruh teks jadi. Potongan pertama sengaja pendek untuk memperkecil jeda.
     */
    @Synchronized
    fun stream(
        text: String,
        sid: Int,
        speed: Float,
        persona: Persona,
        pitch: Float,
        mood: Mood?,
        isCancelled: () -> Boolean,
        sink: (FloatArray, Int) -> Boolean,
    ) {
        val segments = shortStart(planSegments(TextNormalizer.normalize(text), mood))
        load()
        val engine = tts!!
        val rate = engine.sampleRate()
        for ((chunk, tone) in segments) {
            if (isCancelled()) return
            if (chunk.text.none { it.isLetterOrDigit() }) continue
            val total = (persona.pitch * tone.pitch * pitch).coerceIn(0.75f, 1.4f)
            val audio = engine.generateWithConfig(
                chunk.text,
                GenerationConfig(
                    sid = sid,
                    speed = (speed * persona.speed * tone.speed / total).coerceIn(0.6f, 1.7f),
                    // 3 langkah: lebih cepat di HP daripada 5, dengan sedikit penurunan kehalusan.
                    numSteps = 3,
                    extra = mapOf("lang" to "id"),
                ),
            )
            if (isCancelled()) return
            if (!sink(shiftPitch(audio.samples, total, tone.gain), rate)) return
            val pause = (chunk.pauseMs * tone.pause).toInt()
            if (pause > 0 && !sink(FloatArray(rate * pause / 1000), rate)) return
        }
    }

    private val files = listOf(
        "duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx",
        "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin",
    )

    fun missingFiles(): List<String> {
        val present = context.assets.list(DIR).orEmpty().toSet()
        return files.filterNot { it in present }
    }

    fun modelBytes(): Long = files.sumOf { name ->
        runCatching { context.assets.openFd("$DIR/$name").use { it.length } }.getOrDefault(0L)
    }

    fun memory(): ActivityManager.MemoryInfo = ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }

    @Synchronized
    fun load() {
        if (tts != null) return
        val missing = missingFiles()
        check(missing.isEmpty()) { "Model belum terpasang di APK ini: ${missing.joinToString()}" }
        val info = memory()
        if (info.lowMemory || info.availMem < MIN_FREE_BYTES) {
            throw NotEnoughMemory(
                "RAM kosong hanya ${info.availMem shr 20} MB, butuh sekitar ${MIN_FREE_BYTES shr 20} MB. " +
                    "Tutup aplikasi lain lalu coba lagi.",
            )
        }
        val model = OfflineTtsSupertonicModelConfig(
            durationPredictor = "$DIR/${files[0]}",
            textEncoder = "$DIR/${files[1]}",
            vectorEstimator = "$DIR/${files[2]}",
            vocoder = "$DIR/${files[3]}",
            ttsJson = "$DIR/${files[4]}",
            unicodeIndexer = "$DIR/${files[5]}",
            voiceStyle = "$DIR/${files[6]}",
        )
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        val start = System.currentTimeMillis()
        tts = OfflineTts(
            context.assets,
            OfflineTtsConfig(model = OfflineTtsModelConfig(supertonic = model, numThreads = threads)),
        )
        Log.i(TAG, "model dimuat dalam ${System.currentTimeMillis() - start} ms, thread=$threads")
    }

    @Synchronized
    fun release() {
        tts?.release()
        tts = null
    }

    /** Membuat WAV di [target]. Berkas dihapus jika gagal atau dibatalkan. */
    @Synchronized
    fun synthesize(
        text: String,
        sid: Int,
        speed: Float,
        steps: Int,
        target: File,
        persona: Persona = Persona.ASLI,
        mood: Mood? = Mood.NETRAL,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Stats {
        val segments = planSegments(TextNormalizer.normalize(text), mood)
        require(segments.any { s -> s.chunk.text.any { it.isLetterOrDigit() } }) { "Teks kosong. Tulis sesuatu dulu." }
        load()
        val engine = tts!!
        val rate = engine.sampleRate()
        val start = System.currentTimeMillis()
        var ok = false
        val writer = WavWriter(target, rate)
        try {
            segments.forEachIndexed { index, (chunk, tone) ->
                if (isCancelled()) throw CancellationException("Dibatalkan")
                onProgress(index, segments.size)
                if (chunk.text.none { it.isLetterOrDigit() }) return@forEachIndexed
                // Tanpa callback JNI: lambda Kotlin 2.x tidak ditemukan oleh kode native.
                // Pembatalan diperiksa di antara potongan (maks. 220 karakter).
                val audio = engine.generateWithConfig(
                    chunk.text,
                    GenerationConfig(sid = sid, speed = modelSpeed(speed, persona, tone), numSteps = steps, extra = mapOf("lang" to "id")),
                )
                if (isCancelled()) throw CancellationException("Dibatalkan")
                check(audio.samples.isNotEmpty()) { "Model tidak menghasilkan audio." }
                writer.write(shiftPitch(audio.samples, persona.pitch * tone.pitch, tone.gain))
                writer.silence((chunk.pauseMs * tone.pause).toInt())
            }
            onProgress(segments.size, segments.size)
            ok = true
        } finally {
            writer.close()
            if (!ok) target.delete()
        }
        val stats = Stats(writer.samples.toFloat() / rate, (System.currentTimeMillis() - start) / 1000f)
        Log.i(TAG, "audio=${stats.audioSeconds}s proses=${stats.generateSeconds}s potongan=${segments.size} sid=$sid karakter=$persona nada=${mood ?: segments.map { it.mood }}")
        return stats
    }

    companion object {
        @Volatile
        private var instance: NovaVoiceEngine? = null

        /** Satu model untuk layar aplikasi dan layanan suara, supaya RAM tidak terpakai dua kali. */
        fun shared(context: Context): NovaVoiceEngine =
            instance ?: synchronized(this) { instance ?: NovaVoiceEngine(context.applicationContext).also { instance = it } }

        const val TAG = "NovaVoice"
        const val DIR = "model"
        const val MIN_FREE_BYTES = 500L * 1024 * 1024
    }
}
