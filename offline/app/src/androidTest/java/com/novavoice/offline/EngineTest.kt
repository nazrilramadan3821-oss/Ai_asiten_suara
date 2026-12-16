package com.novavoice.offline

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Debug
import android.provider.Settings
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.novavoice.offline.engine.NovaVoiceEngine
import com.novavoice.offline.engine.Persona
import com.novavoice.offline.engine.wavToM4a
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/** Berjalan di perangkat/emulator Android dengan mode pesawat aktif. */
@RunWith(AndroidJUnit4::class)
class EngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun duration(file: File): Int = MediaPlayer().run {
        setDataSource(file.path)
        prepare()
        duration.also { release() }
    }

    @Test
    fun offlineEndToEnd() {
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0))
        assertEquals(
            PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission(Manifest.permission.INTERNET),
        )
        val engine = NovaVoiceEngine(context)
        assertTrue(engine.missingFiles().isEmpty())
        val dir = context.cacheDir

        // Teks kosong ditolak
        assertTrue(runCatching { engine.synthesize("  ", 0, 1f, 8, File(dir, "x.wav")) }.exceptionOrNull() is IllegalArgumentException)
        assertFalse(File(dir, "x.wav").exists())

        // Suara feminin dan maskulin
        val text = "Selamat pagi. Harga tiketnya Rp25.000, diskon 15%."
        val female = File(dir, "f.wav")
        val male = File(dir, "m.wav")
        val a = engine.synthesize(text, 0, 1f, 8, female)
        val b = engine.synthesize(text, 5, 1f, 8, male)
        assertTrue(a.audioSeconds > 2 && b.audioSeconds > 2)
        assertFalse(female.readBytes().contentEquals(male.readBytes()))
        assertTrue(duration(female) > 2000)

        // Teks panjang per bagian
        var parts = 0
        val long = File(dir, "long.wav")
        val c = engine.synthesize("Teknologi ini berjalan sepenuhnya di dalam ponsel Anda. ".repeat(12), 5, 1f, 5, long) { _, total -> parts = total }
        assertTrue(parts > 1)
        assertTrue(c.audioSeconds > 20)

        // Pembatalan menghapus berkas
        val cancelled = File(dir, "c.wav")
        assertTrue(runCatching { engine.synthesize(text, 0, 1f, 5, cancelled, isCancelled = { true }) }.exceptionOrNull() is CancellationException)
        assertFalse(cancelled.exists())

        // Karakter anak dan nada otomatis
        val kid = engine.synthesize("Hore, aku senang sekali! Tapi aku sedih kalau kamu pergi.", 0, 1f, 5, File(dir, "k.wav"), Persona.ANAK, null)
        assertTrue(kid.audioSeconds > 3)

        // Ekspor M4A
        val m4a = File(dir, "f.m4a")
        wavToM4a(female, m4a)
        assertTrue(duration(m4a) > 2000)

        val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        Log.i(
            "NovaVoiceHasil",
            "audio=${a.audioSeconds}/${b.audioSeconds}/${c.audioSeconds}s proses=${a.generateSeconds}/${b.generateSeconds}/${c.generateSeconds}s " +
                "PSS=${memory.totalPss / 1024}MB model=${engine.modelBytes() shr 20}MB",
        )
        engine.release()
    }
}
