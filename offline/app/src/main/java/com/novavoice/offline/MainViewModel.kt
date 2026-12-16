package com.novavoice.offline

import android.app.Application
import android.content.ContentValues
import android.media.MediaPlayer
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.novavoice.offline.engine.Mood
import com.novavoice.offline.engine.NovaVoiceEngine
import com.novavoice.offline.engine.Persona
import com.novavoice.offline.engine.VOICES
import com.novavoice.offline.engine.VoicePreset
import com.novavoice.offline.engine.wavToM4a
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ModelStatus { BELUM, MEMUAT, SIAP, GAGAL }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val engine = NovaVoiceEngine.shared(app)
    private val prefs = app.getSharedPreferences("suara", 0)
    private val dir = File(app.filesDir, "hasil").apply { mkdirs() }

    var text by mutableStateOf("")
    // Karakter suara ini juga dipakai layanan suara untuk aplikasi lain.
    private var voiceState by mutableStateOf(VOICES[prefs.getInt("sid", 0).coerceIn(0, 9)])
    var voice: VoicePreset
        get() = voiceState
        set(value) {
            voiceState = value
            prefs.edit().putInt("sid", value.sid).apply()
        }
    var speed by mutableStateOf(1f)
    private var personaState by mutableStateOf(Persona.entries[prefs.getInt("persona", 0).coerceIn(0, Persona.entries.size - 1)])
    var persona: Persona
        get() = personaState
        set(value) {
            personaState = value
            prefs.edit().putInt("persona", value.ordinal).apply()
        }
    /** null = Otomatis mengikuti teks. */
    var mood by mutableStateOf<Mood?>(null)
    var steps by mutableStateOf(8)
    var status by mutableStateOf(ModelStatus.BELUM)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var generating by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var history by mutableStateOf(listFiles())
        private set
    var playing by mutableStateOf<String?>(null)
        private set
    var paused by mutableStateOf(false)
        private set

    private var job: Job? = null
    private var player: MediaPlayer? = null

    val info: String
        get() {
            val m = engine.memory()
            val results = dir.listFiles().orEmpty().sumOf { it.length() }
            return "Model ${engine.modelBytes() shr 20} MB · Hasil audio ${results shr 20} MB · " +
                "RAM ${m.totalMem shr 20} MB (kosong ${m.availMem shr 20} MB) · " +
                "Penyimpanan kosong ${getApplication<Application>().filesDir.usableSpace shr 20} MB"
        }

    init {
        loadModel()
    }

    private fun listFiles() = dir.listFiles().orEmpty().filter { it.extension == "wav" }.sortedByDescending { it.lastModified() }

    fun title(file: File): String = File(dir, file.nameWithoutExtension + ".txt").let {
        if (it.exists()) it.readText() else file.nameWithoutExtension
    }

    fun loadModel() {
        if (status == ModelStatus.MEMUAT) return
        status = ModelStatus.MEMUAT
        viewModelScope.launch {
            status = try {
                withContext(Dispatchers.Default) { engine.load() }
                ModelStatus.SIAP
            } catch (e: Throwable) {
                message = describe(e)
                ModelStatus.GAGAL
            }
        }
    }

    private fun describe(e: Throwable) = when (e) {
        is OutOfMemoryError -> "Memori HP tidak cukup. Tutup aplikasi lain lalu coba lagi."
        else -> e.message ?: "Terjadi kesalahan."
    }

    fun generate() {
        if (job?.isActive == true) return
        if (text.isBlank()) {
            message = "Teks kosong. Tulis sesuatu dulu."
            return
        }
        stop()
        message = null
        generating = true
        busy = "Menyiapkan..."
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val target = File(dir, "suara-$stamp.wav")
        val input = text
        job = viewModelScope.launch {
            try {
                val stats = withContext(Dispatchers.Default) {
                    engine.synthesize(input, voice.sid, speed, steps, target, persona, mood, { !isActive() }) { done, total ->
                        busy = "Membuat suara... ${done}/${total} bagian"
                    }
                }
                status = ModelStatus.SIAP
                File(dir, "suara-$stamp.txt").writeText("${voice.label} · ${persona.label} · ${mood?.label ?: "Otomatis"}: ${input.trim().take(60)}")
                message = "Selesai: ${"%.1f".format(stats.audioSeconds)} dtk audio dalam ${"%.1f".format(stats.generateSeconds)} dtk."
            } catch (e: CancellationException) {
                target.delete()
                message = "Dibatalkan."
            } catch (e: Throwable) {
                target.delete()
                message = describe(e)
            } finally {
                busy = null
                generating = false
                history = listFiles()
            }
        }
    }

    private fun isActive() = job?.isCancelled != true

    fun cancel() {
        job?.cancel()
        busy = "Menghentikan..."
    }

    fun toggle(file: File) {
        val current = player
        if (current != null && playing == file.name) {
            if (paused) current.start() else current.pause()
            paused = !paused
            return
        }
        stop()
        try {
            player = MediaPlayer().apply {
                setDataSource(file.path)
                prepare()
                setOnCompletionListener { this@MainViewModel.stop() }
                start()
            }
            playing = file.name
        } catch (e: Exception) {
            message = "Audio tidak bisa diputar."
            stop()
        }
    }

    fun stop() {
        player?.release()
        player = null
        playing = null
        paused = false
    }

    fun delete(file: File) {
        stop()
        file.delete()
        File(dir, file.nameWithoutExtension + ".txt").delete()
        history = listFiles()
    }

    fun export(file: File, m4a: Boolean) {
        if (busy != null) return
        busy = "Mengekspor..."
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { copyToDownloads(file, m4a) }
                message = "Tersimpan di Download/NovaVoice."
            } catch (e: Throwable) {
                message = "Gagal mengekspor: ${describe(e)}"
            } finally {
                busy = null
            }
        }
    }

    private fun copyToDownloads(wav: File, m4a: Boolean) {
        val app = getApplication<Application>()
        val source = if (m4a) File(app.cacheDir, wav.nameWithoutExtension + ".m4a").also { wavToM4a(wav, it) } else wav
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
                put(MediaStore.MediaColumns.MIME_TYPE, if (m4a) "audio/mp4" else "audio/wav")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NovaVoice")
            }
            val resolver = app.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Folder Download tidak bisa ditulis.")
            try {
                resolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } finally {
            if (m4a) source.delete()
        }
    }

    /** Dipanggil saat sistem kekurangan memori: lepaskan model bila sedang menganggur. */
    fun trimMemory() {
        if (job?.isActive != true && !engine.keepLoaded && status == ModelStatus.SIAP) {
            status = ModelStatus.BELUM
            viewModelScope.launch(Dispatchers.Default) { engine.release() }
        }
    }

    override fun onCleared() {
        stop()
        job?.cancel()
        if (!engine.keepLoaded) Thread { engine.release() }.start()
    }
}
