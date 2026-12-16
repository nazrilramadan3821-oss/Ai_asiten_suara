package com.novavoice.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun projectsCanBeSavedRenamedAndDeleted() {
        val store = ProjectStore(folder.root)
        val audio = File(folder.root, "a.mp3").apply { writeText("x") }
        store.save(Project("1", "Awal", "tts", audio.name, 1L))
        store.rename("1", "Baru")
        assertEquals("Baru", ProjectStore(folder.root).list().single().name)
        store.delete("1")
        assertTrue(store.list().isEmpty())
        assertFalse(audio.exists())
    }

    @Test
    fun waveformBarsAreNormalised() {
        assertEquals(listOf(0.5f, 1f), toBars(listOf(0.1f, 0.2f, 0.4f, 0.3f), 2))
        assertEquals(4, toBars(listOf(0.5f), 4).size)
        assertTrue(toBars(emptyList(), 4).isEmpty())
    }

    @Test(expected = ApiException::class)
    fun plainHttpIsRejected() {
        Api("http://contoh.test", "").json("GET", "/me")
    }
}
