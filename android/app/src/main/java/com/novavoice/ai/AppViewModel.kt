package com.novavoice.ai

import android.app.Application
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Screen { LOGIN, HOME, TTS, VOICES, DESIGN, CLONE, DUB, STUDIO }

data class Voice(
    val id: String, val name: String, val gender: String, val age: String,
    val description: String, val previewUrl: String, val mine: Boolean,
)

data class Preview(val id: String, val file: File)

data class Account(
    val used: Int = 0, val limit: Int = 0, val dubsUsed: Int = 0, val dubLimit: Int = 0,
    val design: Boolean = false, val clone: Boolean = false, val dub: Boolean = false, val v3: Boolean = false,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("novavoice", 0)
    val api = Api(prefs.getString("url", "")!!, prefs.getString("token", "")!!)
    private val store = ProjectStore(File(app.filesDir, "audio"))
    private val temp = File(app.cacheDir, "temp").apply { mkdirs() }

    var screen by mutableStateOf(if (api.token.isEmpty()) Screen.LOGIN else Screen.HOME)
    var busy by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var retry by mutableStateOf<(() -> Unit)?>(null)
        private set
    var account by mutableStateOf(Account())
        private set
    var voices by mutableStateOf<List<Voice>>(emptyList())
        private set
    var selectedVoice by mutableStateOf<Voice?>(null)
    var projects by mutableStateOf(store.list())
        private set
    var result by mutableStateOf<Project?>(null)
        private set
    var previews by mutableStateOf<List<Preview>>(emptyList())
        private set

    // Isian layar TTS disimpan di sini agar tidak hilang saat pindah layar.
    var text by mutableStateOf("")
    var style by mutableStateOf("santai")
    var speed by mutableStateOf(1f)
    var stability by mutableStateOf(0.5f)
    var expression by mutableStateOf(0.3f)
    var manual by mutableStateOf(false)
    var model by mutableStateOf("eleven_multilingual_v2")
    var format by mutableStateOf("mp3")

    var serverUrl: String
        get() = api.baseUrl
        set(value) {
            api.baseUrl = value.trim()
        }

    // ---- Pemutar audio ----
    private var player: MediaPlayer? = null
    var playingKey by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set

    fun position(): Float = player?.let { p ->
        runCatching { if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }.getOrDefault(0f)
    } ?: 0f

    /** Putar/jeda/lanjutkan. [source] boleh path lokal atau URL pratinjau. */
    fun toggle(source: String) {
        val current = player
        if (current != null && playingKey == source) {
            if (current.isPlaying) current.pause() else current.start()
            playing = current.isPlaying
            return
        }
        stop()
        val p = MediaPlayer()
        player = p
        playingKey = source
        try {
            p.setDataSource(source)
            p.setOnPreparedListener {
                it.start()
                playing = true
            }
            p.setOnCompletionListener { playing = false }
            p.setOnErrorListener { _, _, _ ->
                message = "Audio tidak bisa diputar."
                stop()
                true
            }
            p.prepareAsync()
        } catch (e: Exception) {
            message = "Audio tidak bisa diputar."
            stop()
        }
    }

    fun replay(source: String) {
        if (playingKey == source && player != null) {
            player?.seekTo(0)
            player?.start()
            playing = true
        } else {
            toggle(source)
        }
    }

    fun stop() {
        player?.release()
        player = null
        playingKey = null
        playing = false
    }

    override fun onCleared() {
        stop()
        recorder?.release()
    }

    // ---- Kerangka tugas jaringan ----
    private fun task(label: String, work: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        message = null
        retry = null
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Terjadi kesalahan."
                if (e is ApiException && e.status == 401 && screen != Screen.LOGIN) {
                    logout()
                } else if (screen != Screen.LOGIN) {
                    retry = { task(label, work) }
                }
            } finally {
                busy = null
            }
        }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private suspend fun loadAccount() {
        val j = io { api.json("GET", "/me") }
        val f = j.getJSONObject("features")
        account = Account(
            j.getInt("used"), j.getInt("limit"), j.getInt("dubsUsed"), j.getInt("dubLimit"),
            f.getBoolean("design"), f.getBoolean("clone"), f.getBoolean("dub"),
            f.getJSONArray("models").toString().contains("eleven_v3"),
        )
    }

    private suspend fun loadVoices() {
        val array = io { api.json("GET", "/voices") }.getJSONArray("voices")
        voices = (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Voice(
                o.getString("id"), o.getString("name"), o.optString("gender"), o.optString("age"),
                o.optString("description"), o.optString("previewUrl"), o.optBoolean("mine"),
            )
        }
        selectedVoice = voices.find { it.id == selectedVoice?.id } ?: voices.firstOrNull()
    }

    fun refresh() = task("Memuat data...") {
        loadAccount()
        loadVoices()
    }

    fun login(url: String, user: String, password: String, invite: String, register: Boolean) =
        task(if (register) "Mendaftar..." else "Masuk...") {
            serverUrl = url
            api.token = ""
            val body = JSONObject().put("username", user.trim()).put("password", password).put("inviteCode", invite.trim())
            val token = io { api.json("POST", if (register) "/auth/register" else "/auth/login", body) }.getString("token")
            api.token = token
            prefs.edit().putString("url", serverUrl).putString("token", token).apply()
            screen = Screen.HOME
            loadAccount()
            loadVoices()
        }

    fun logout() {
        stop()
        api.token = ""
        prefs.edit().remove("token").apply()
        screen = Screen.LOGIN
    }

    fun go(target: Screen) {
        stop()
        retry = null
        message = null
        screen = target
    }

    private fun addProject(project: Project) {
        store.save(project)
        projects = store.list()
    }

    fun generate() {
        val voice = selectedVoice ?: run {
            message = "Pilih suara dulu."
            return
        }
        stop()
        task("Membuat audio...") {
            val body = JSONObject().put("text", text.trim()).put("voiceId", voice.id).put("style", style)
                .put("model", model).put("format", format)
            if (manual) body.put("speed", speed.toDouble()).put("stability", stability.toDouble()).put("expression", expression.toDouble())
            val id = UUID.randomUUID().toString()
            val file = io { api.media("POST", "/tts", body, store.dir, id) }
            val project = Project(id, text.trim().take(40), "tts", file.name, System.currentTimeMillis())
            addProject(project)
            result = project
            loadAccount()
        }
    }

    fun design(description: String, sample: String) = task("Merancang suara...") {
        stop()
        val body = JSONObject().put("description", description.trim())
        if (sample.isNotBlank()) body.put("text", sample.trim())
        val array = io { api.json("POST", "/voice-design", body) }.getJSONArray("previews")
        previews = io {
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val file = File(temp, "preview-${UUID.randomUUID()}.mp3")
                file.writeBytes(Base64.decode(o.getString("audioBase64"), Base64.DEFAULT))
                Preview(o.getString("previewId"), file)
            }
        }
        loadAccount()
    }

    fun saveDesign(preview: Preview, name: String, description: String) = task("Menyimpan suara...") {
        val body = JSONObject().put("name", name.trim()).put("description", description.trim()).put("previewId", preview.id)
        val id = io { api.json("POST", "/voice-design/save", body) }.getString("id")
        loadVoices()
        selectedVoice = voices.find { it.id == id } ?: selectedVoice
        message = "Suara \"$name\" tersimpan di Voice Library."
    }

    fun deleteVoice(voice: Voice) = task("Menghapus suara...") {
        io { api.json("DELETE", "/voices/${voice.id}") }
        loadVoices()
    }

    // ---- Berkas pilihan pengguna ----
    fun fileName(uri: Uri): String =
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && i >= 0) c.getString(i) else null
        } ?: uri.lastPathSegment ?: "berkas"

    private fun mimeOf(uri: Uri): String =
        getApplication<Application>().contentResolver.getType(uri)
            ?: if (uri.path.orEmpty().endsWith(".m4a")) "audio/mp4" else "application/octet-stream"

    private fun openUri(uri: Uri) = getApplication<Application>().contentResolver.openInputStream(uri)
        ?: throw ApiException("Berkas tidak bisa dibuka.")

    // ---- Perekam untuk voice cloning ----
    private var recorder: MediaRecorder? = null
    var recording by mutableStateOf(false)
        private set
    var sample by mutableStateOf<Uri?>(null)

    fun startRecording() {
        stop()
        val app = getApplication<Application>()
        val file = File(temp, "rekaman.m4a")
        try {
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(app) else MediaRecorder()
            recorder = r
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128000)
            r.setOutputFile(file.path)
            r.prepare()
            r.start()
            recording = true
            sample = null
        } catch (e: Exception) {
            recorder?.release()
            recorder = null
            message = "Tidak bisa merekam: ${e.message}"
        }
    }

    fun stopRecording() {
        val ok = runCatching { recorder?.stop() }.isSuccess
        recorder?.release()
        recorder = null
        recording = false
        if (ok) sample = Uri.fromFile(File(temp, "rekaman.m4a")) else message = "Rekaman gagal, coba lagi."
    }

    fun cloneVoice(name: String, speaker: String) {
        val uri = sample ?: return
        task("Mengkloning suara...") {
            val path = "/voice-clone?consent=true&name=${api.encode(name.trim())}" +
                "&speaker=${api.encode(speaker.trim())}&fileName=${api.encode(fileName(uri))}"
            val j = io { api.upload(path, mimeOf(uri), openUri(uri)) }
            loadVoices()
            message = if (j.optBoolean("requiresVerification")) {
                "Suara dibuat, tetapi penyedia meminta verifikasi di situs ElevenLabs sebelum bisa dipakai."
            } else {
                "Suara \"$name\" berhasil dibuat."
            }
        }
    }

    // ---- Dubbing ----
    fun startDub(uri: Uri, targetLang: String) = task("Mengunggah untuk dubbing...") {
        val name = fileName(uri)
        val path = "/dub?consent=true&targetLang=$targetLang&fileName=${api.encode(name)}"
        val dubId = io { api.upload(path, mimeOf(uri), openUri(uri)) }.getString("id")
        val project = Project(
            UUID.randomUUID().toString(), "$name ($targetLang)", "dub", "",
            System.currentTimeMillis(), dubId, targetLang,
        )
        addProject(project)
        // Job sudah dibuat: kegagalan setelah ini tidak boleh memicu unggah (dan biaya) ulang.
        try {
            loadAccount()
            waitDub(project)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "${e.message} Cek lagi lewat Audio Studio."
        }
    }

    fun checkDub(project: Project) = task("Memeriksa dubbing...") { waitDub(project) }

    /** Menunggu maksimal ±10 menit; jika belum selesai, bisa dilanjutkan dari Audio Studio. */
    private suspend fun waitDub(project: Project) {
        for (attempt in 1..120) {
            val j = io { api.json("GET", "/dub/${project.dubId}") }
            when (j.getString("status")) {
                "dubbed" -> {
                    busy = "Mengunduh hasil..."
                    val file = io { api.media("GET", "/dub/${project.dubId}/audio?lang=${project.lang}", null, store.dir, project.id) }
                    val done = project.copy(file = file.name)
                    addProject(done)
                    result = done
                    return
                }
                "failed" -> throw ApiException("Dubbing gagal. ${j.optString("error")}")
            }
            busy = "Dubbing diproses... (${attempt * 5} dtk)"
            delay(5_000)
        }
        message = "Masih diproses. Cek lagi nanti di Audio Studio."
    }

    // ---- Audio Studio ----
    fun fileOf(project: Project) = File(store.dir, project.file)

    fun rename(project: Project, name: String) {
        if (name.isBlank()) return
        store.rename(project.id, name.trim())
        projects = store.list()
        if (result?.id == project.id) result = result?.copy(name = name.trim())
    }

    fun delete(project: Project) {
        stop()
        if (project.dubId.isNotEmpty()) {
            task("Menghapus...") {
                try {
                    io { api.json("DELETE", "/dub/${project.dubId}") }
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                removeLocal(project)
            }
        } else {
            removeLocal(project)
        }
    }

    private fun removeLocal(project: Project) {
        store.delete(project.id)
        projects = store.list()
        if (result?.id == project.id) result = null
    }

    fun download(project: Project) = task("Menyimpan ke Download...") {
        io { exportToDownloads(getApplication(), fileOf(project), project.name) }
        message = "Tersimpan di folder Download/NovaVoice."
    }
}
