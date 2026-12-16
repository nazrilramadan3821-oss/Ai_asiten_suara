package com.novavoice.ai

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs

/** Meringkas daftar amplitudo menjadi [bars] batang bernilai 0..1. */
fun toBars(samples: List<Float>, bars: Int): List<Float> {
    if (samples.isEmpty() || bars <= 0) return emptyList()
    val result = (0 until bars).map { i ->
        val from = (i.toLong() * samples.size / bars).toInt()
        val to = maxOf(from + 1, ((i + 1).toLong() * samples.size / bars).toInt())
        samples.subList(from, minOf(to, samples.size)).maxOrNull() ?: 0f
    }
    val peak = result.maxOrNull() ?: 0f
    return if (peak > 0f) result.map { it / peak } else result
}

/** Membaca gelombang suara asli dari berkas audio dengan mendekodenya. */
fun waveform(file: File, bars: Int = 56): List<Float> = runCatching {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(file.path)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
        }
        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        extractor.selectTrack(track)
        val peaks = ArrayList<Float>()
        // WAV sudah berupa PCM, tidak perlu dekoder.
        if (mime == "audio/raw") {
            file.inputStream().use { input ->
                input.skip(44)
                val buffer = ByteArray(2048)
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 1) break
                    var max = 0
                    for (i in 0 until n - 1 step 2) {
                        val v = (buffer[i + 1].toInt() shl 8) or (buffer[i].toInt() and 0xff)
                        max = maxOf(max, abs(v))
                    }
                    peaks.add(max / 32768f)
                }
            }
            return@runCatching toBars(peaks, bars)
        }
        val decoder = MediaCodec.createDecoderByType(mime)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            if (!inputDone) {
                val i = decoder.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val size = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = decoder.dequeueOutputBuffer(info, 5_000)
            if (o >= 0) {
                val pcm = decoder.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                var max = 0
                while (pcm.hasRemaining()) max = maxOf(max, abs(pcm.get().toInt()))
                peaks.add(max / 32768f)
                decoder.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        toBars(peaks, bars)
    } finally {
        runCatching { codec?.stop() }
        codec?.release()
        extractor.release()
    }
}.getOrDefault(emptyList())

/** Menyalin hasil ke folder Download/NovaVoice. Tidak butuh izin penyimpanan (Android 10+). */
fun exportToDownloads(context: Context, file: File, title: String) {
    val safe = title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "novavoice" }.take(60)
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "$safe.${file.extension}")
        put(
            MediaStore.MediaColumns.MIME_TYPE,
            when (file.extension) {
                "wav" -> "audio/wav"
                "mp4" -> "video/mp4"
                else -> "audio/mpeg"
            },
        )
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NovaVoice")
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("Tidak bisa membuat berkas di folder Download.")
    try {
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}
