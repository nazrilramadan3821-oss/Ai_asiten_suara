package com.novavoice.offline

import com.novavoice.offline.engine.TextNormalizer.normalize
import com.novavoice.offline.engine.TextNormalizer.terbilang
import com.novavoice.offline.engine.WavWriter
import com.novavoice.offline.engine.chunkText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreTest {
    @Test
    fun numbers() {
        assertEquals("seribu seratus sebelas", terbilang(1111))
        assertEquals("seratus ribu", terbilang(100_000))
        assertEquals("dua juta lima", terbilang(2_000_005))
    }

    @Test
    fun indonesianFormats() {
        assertEquals("dua puluh lima ribu rupiah", normalize("Rp25.000"))
        assertEquals("tujuh belas Agustus dua ribu dua puluh enam", normalize("17/08/2026"))
        assertEquals("pukul delapan lewat lima menit", normalize("pukul 08.05"))
        assertEquals("tiga koma lima kilometer", normalize("3,5 km"))
        assertEquals("tiga sampai lima kilogram", normalize("3-5 kg"))
        assertEquals("lima belas persen", normalize("15%"))
        assertEquals("nol delapan satu dua", normalize("0812"))
        assertEquals("yang dan lain-lain", normalize("yg dll"))
    }

    @Test
    fun longTextIsSplit() {
        val chunks = chunkText("Ini satu kalimat. ".repeat(100), 100)
        assertTrue(chunks.all { it.text.length <= 100 })
        assertEquals(0, chunks.last().pauseMs)
        assertTrue(chunkText("   \n  ").isEmpty())
        assertTrue(chunkText("a".repeat(500), 100).all { it.text.length <= 100 })
    }

    @Test
    fun wavHeader() {
        val file = File.createTempFile("nova", ".wav")
        WavWriter(file, 44100).use { it.write(floatArrayOf(0f, 1f, -1f)) }
        assertEquals(50L, file.length())
        assertEquals("RIFF", file.readBytes().copyOf(4).decodeToString())
        file.delete()
    }
}
