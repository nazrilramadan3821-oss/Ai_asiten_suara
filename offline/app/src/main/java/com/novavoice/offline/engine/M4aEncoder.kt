package com.novavoice.offline.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Mengompres WAV buatan [WavWriter] menjadi M4A (AAC) memakai encoder bawaan Android. */
fun wavToM4a(wav: File, target: File) {
    RandomAccessFile(wav, "r").use { input ->
        val header = ByteArray(44).also { input.readFully(it) }
        val rate = ByteBuffer.wrap(header, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        var started = false
        var ok = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val output = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = output
            val info = MediaCodec.BufferInfo()
            val chunk = ByteArray(4096)
            var sent = 0L
            var inputDone = false
            var track = -1
            var idle = 0
            while (true) {
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buffer = codec.getInputBuffer(i)!!.apply { clear() }
                        val n = input.read(chunk, 0, minOf(chunk.size, buffer.remaining()))
                        val time = sent / 2 * 1_000_000 / rate
                        if (n <= 0) {
                            codec.queueInputBuffer(i, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buffer.put(chunk, 0, n)
                            codec.queueInputBuffer(i, 0, n, time, 0)
                            sent += n
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = output.addTrack(codec.outputFormat)
                    output.start()
                    started = true
                } else if (o >= 0) {
                    idle = 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        output.writeSampleData(track, codec.getOutputBuffer(o)!!, info)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (inputDone) {
                    check(++idle < 500) { "Encoder M4A tidak merespons." }
                }
            }
            output.stop()
            ok = true
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (!ok && started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            if (!ok) target.delete()
        }
    }
}
