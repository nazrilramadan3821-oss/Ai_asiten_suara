package com.novavoice.offline

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Menyambung lewat API TextToSpeech Android, sama seperti aplikasi lain, dan mengukur jedanya. */
@RunWith(AndroidJUnit4::class)
class TtsServiceTest {
    @Test
    fun otherAppsCanSpeakThroughNovaVoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = CountDownLatch(1)
        var status = TextToSpeech.ERROR
        val tts = TextToSpeech(context, { status = it; ready.countDown() }, context.packageName)
        assertTrue(ready.await(60, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.SUCCESS, status)

        fun latency(text: String): Long {
            val started = CountDownLatch(1)
            val done = CountDownLatch(1)
            var failed = false
            var first = 0L
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {
                    first = System.currentTimeMillis()
                    started.countDown()
                }
                override fun onDone(id: String) = done.countDown()
                @Deprecated("Deprecated in Java")
                override fun onError(id: String) {
                    failed = true
                    started.countDown()
                    done.countDown()
                }
            })
            val begin = System.currentTimeMillis()
            assertEquals(TextToSpeech.SUCCESS, tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "u$begin"))
            assertTrue(started.await(60, TimeUnit.SECONDS))
            assertTrue(done.await(90, TimeUnit.SECONDS))
            assertTrue(!failed)
            return first - begin
        }

        val first = latency("Halo, aku NIKO.")
        val short = latency("Siap, ada yang bisa aku bantu?")
        val long = latency("Baik, aku jelaskan pelan-pelan ya. " + "Bumi berputar mengelilingi matahari selama satu tahun. ".repeat(3))
        Log.i("NovaVoiceHasil", "jeda bunyi pertama: awal=${first}ms pendek=${short}ms panjang=${long}ms")
        tts.shutdown()
    }
}
