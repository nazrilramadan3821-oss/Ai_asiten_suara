package com.novavoice.offline.engine

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Menulis WAV 16-bit mono secara bertahap, sehingga teks panjang tidak menumpuk di RAM. */
class WavWriter(file: File, private val rate: Int) : Closeable {
    private val out = RandomAccessFile(file, "rw").apply {
        setLength(0)
        write(ByteArray(44))
    }
    private var bytes = 0
    var samples = 0
        private set

    fun write(data: FloatArray) {
        val buffer = ByteBuffer.allocate(data.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.forEach { buffer.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        out.write(buffer.array())
        bytes += data.size * 2
        samples += data.size
    }

    fun silence(ms: Int) = write(FloatArray(rate * ms / 1000))

    override fun close() {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        h.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(bytes)
        out.seek(0)
        out.write(h.array())
        out.close()
    }
}
