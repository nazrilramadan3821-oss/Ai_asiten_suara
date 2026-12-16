package com.novavoice.ai.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.novavoice.ai.AppViewModel
import com.novavoice.ai.Screen

private val TITLES = mapOf(
    Screen.LOGIN to "NOVAVOICE AI", Screen.HOME to "NOVAVOICE AI", Screen.TTS to "Text to Speech",
    Screen.VOICES to "Voice Library", Screen.DESIGN to "Voice Design", Screen.CLONE to "Voice Cloning",
    Screen.DUB to "AI Dubbing", Screen.STUDIO to "Audio Studio",
)

@Composable
fun NovaApp(model: AppViewModel) {
    val screen = model.screen
    BackHandler(enabled = screen != Screen.HOME && screen != Screen.LOGIN) { model.go(Screen.HOME) }
    LaunchedEffect(Unit) { if (model.screen != Screen.LOGIN) model.refresh() }

    Scaffold(
        topBar = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 36.dp, end = 8.dp)) {
                if (screen != Screen.HOME && screen != Screen.LOGIN) {
                    TextButton(onClick = { model.go(Screen.HOME) }) { Text("← Kembali") }
                }
                Text(TITLES.getValue(screen), Modifier.padding(8.dp), style = MaterialTheme.typography.titleLarge, color = Purple)
            }
        },
        bottomBar = {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                model.busy?.let {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(it)
                }
                model.message?.let { message ->
                    Panel {
                        Text(message)
                        Row {
                            model.retry?.let { retry -> TextButton(onClick = retry) { Text("Coba lagi") } }
                            TextButton(onClick = { model.message = null }) { Text("Tutup") }
                        }
                    }
                }
            }
        },
    ) { padding ->
        key(screen) {
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (screen) {
                    Screen.LOGIN -> Login(model)
                    Screen.HOME -> Home(model)
                    Screen.TTS -> Tts(model)
                    Screen.VOICES -> Voices(model)
                    Screen.DESIGN -> Design(model)
                    Screen.CLONE -> Clone(model)
                    Screen.DUB -> Dub(model)
                    Screen.STUDIO -> Studio(model)
                }
            }
        }
    }
}

@Composable
private fun Login(model: AppViewModel) {
    var url by rememberSaveable { mutableStateOf(model.serverUrl) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    val ready = model.busy == null && url.isNotBlank() && user.length >= 3 && password.length >= 8
    Field(url, "Alamat server (https://...)") { url = it }
    Field(user, "Nama pengguna (min. 3)") { user = it }
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Kata sandi (min. 8)") },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
    )
    Field(invite, "Kode undangan (hanya untuk daftar)") { invite = it }
    Button(onClick = { model.login(url, user, password, invite, false) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Masuk") }
    OutlinedButton(
        onClick = { model.login(url, user, password, invite, true) },
        Modifier.fillMaxWidth(), enabled = ready && invite.isNotBlank(),
    ) { Text("Daftar akun baru") }
}

@Composable
private fun Home(model: AppViewModel) {
    val a = model.account
    Panel {
        Text("Kuota bulan ini")
        Text("${a.used} / ${a.limit} karakter · ${a.dubsUsed} / ${a.dubLimit} dubbing")
        if (a.limit > 0) LinearProgressIndicator(progress = { a.used.toFloat() / a.limit }, modifier = Modifier.fillMaxWidth())
    }
    listOf(
        Triple(Screen.TTS, "Text to Speech", "Ubah teks menjadi suara natural"),
        Triple(Screen.DESIGN, "Voice Design", "Buat suara dari deskripsi"),
        Triple(Screen.VOICES, "Voice Library", "Pilih dan coba karakter suara"),
        Triple(Screen.STUDIO, "Audio Studio", "Riwayat dan hasil audio"),
        Triple(Screen.CLONE, "Voice Cloning", "Suara Anda sendiri, dengan persetujuan"),
        Triple(Screen.DUB, "AI Dubbing", "Alih bahasa audio dan video"),
    ).forEach { (target, title, subtitle) ->
        Card(onClick = { model.go(target) }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Blue)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Row {
        TextButton(onClick = { model.refresh() }) { Text("Muat ulang") }
        TextButton(onClick = { model.logout() }) { Text("Keluar") }
    }
}

@Composable
private fun Tts(model: AppViewModel) {
    Field(model.text, "Tulis teks di sini", lines = 5) { model.text = it.take(20000) }
    val remaining = model.account.limit - model.account.used
    Text("Perkiraan pemakaian: ${model.text.trim().length} karakter (sisa $remaining)")
    OutlinedButton(onClick = { model.go(Screen.VOICES) }) {
        Text("Suara: ${model.selectedVoice?.name ?: "belum dipilih"}  ›")
    }
    Text("Gaya bicara")
    Chips(listOf("santai", "formal", "narasi", "berita", "cerita", "iklan").map { it to it.replaceFirstChar(Char::uppercase) }, model.style) {
        model.style = it
    }
    Consent(model.manual, "Atur kecepatan, intonasi, dan ekspresi sendiri") { model.manual = it }
    if (model.manual) {
        Text("Kecepatan ${"%.2f".format(model.speed)}x")
        Slider(model.speed, { model.speed = it }, valueRange = 0.7f..1.2f)
        Text("Stabilitas (rendah = intonasi lebih hidup): ${"%.2f".format(model.stability)}")
        Slider(model.stability, { model.stability = it })
        Text("Ekspresi: ${"%.2f".format(model.expression)}")
        Slider(model.expression, { model.expression = it })
    }
    if (model.account.v3) {
        Text("Model")
        Chips(listOf("eleven_multilingual_v2" to "Multilingual v2", "eleven_v3" to "v3 (lebih ekspresif)"), model.model) {
            model.model = it
        }
    }
    Text("Format")
    Chips(listOf("mp3" to "MP3", "wav" to "WAV"), model.format) { model.format = it }
    Button(
        onClick = { model.generate() }, Modifier.fillMaxWidth(),
        enabled = model.busy == null && model.text.isNotBlank() && model.text.trim().length <= remaining,
    ) { Text("Buat audio") }
    model.result?.takeIf { it.kind == "tts" }?.let { ProjectCard(model, it) }
}

@Composable
private fun Voices(model: AppViewModel) {
    var gender by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf("") }
    Chips(listOf("" to "Semua", "male" to "Laki-laki", "female" to "Perempuan"), gender) { gender = it }
    Chips(listOf("" to "Semua usia", "young" to "Anak muda", "middle_aged" to "Dewasa", "old" to "Tua"), age) { age = it }
    if (model.account.clone) OutlinedButton(onClick = { model.go(Screen.CLONE) }) { Text("+ Kloning suara sendiri") }
    val list = model.voices.filter { (gender.isEmpty() || it.gender == gender) && (age.isEmpty() || it.age == age) }
    if (list.isEmpty()) Text("Belum ada suara yang cocok.")
    list.forEach { voice ->
        Panel {
            Text(voice.name + if (voice.mine) "  (milik Anda)" else "", style = MaterialTheme.typography.titleSmall)
            val info = listOf(voice.gender, voice.age, voice.description).filter { it.isNotBlank() }.joinToString(" · ")
            if (info.isNotEmpty()) Text(info, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    model.selectedVoice = voice
                    model.go(Screen.TTS)
                }) { Text(if (model.selectedVoice?.id == voice.id) "✓ Dipakai" else "Pakai") }
                if (voice.previewUrl.isNotEmpty()) {
                    OutlinedButton(onClick = { model.toggle(voice.previewUrl) }) {
                        Text(if (model.playingKey == voice.previewUrl && model.playing) "⏸ Jeda" else "▶ Coba")
                    }
                }
                if (voice.mine) TextButton(onClick = { model.deleteVoice(voice) }) { Text("Hapus") }
            }
        }
    }
}

@Composable
private fun Design(model: AppViewModel) {
    if (!model.account.design) {
        Text("Penyedia suara di server ini tidak mendukung Voice Design.")
        return
    }
    var description by rememberSaveable { mutableStateOf("") }
    var sample by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    Field(description, "Deskripsi suara (min. 20 karakter)", lines = 3) { description = it.take(1000) }
    Text("Contoh: suara perempuan Indonesia yang lembut, natural, ramah, cocok untuk narasi video.", style = MaterialTheme.typography.bodySmall)
    Field(sample, "Teks contoh (kosong = otomatis, atau 100-1000 karakter)", lines = 3) { sample = it.take(1000) }
    Button(
        onClick = { model.design(description, sample) },
        enabled = model.busy == null && description.trim().length >= 20 && (sample.isBlank() || sample.trim().length >= 100),
    ) { Text("Buat pratinjau (memakai kuota)") }
    if (model.previews.isNotEmpty()) Field(name, "Nama suara untuk disimpan") { name = it.take(60) }
    model.previews.forEachIndexed { i, preview ->
        Panel {
            Text("Pratinjau ${i + 1}")
            Player(model, preview.file)
            Button(
                onClick = { model.saveDesign(preview, name, description) },
                enabled = model.busy == null && name.isNotBlank() && description.trim().length >= 20,
            ) { Text("Simpan suara ini") }
        }
    }
}

@Composable
private fun Clone(model: AppViewModel) {
    if (!model.account.clone) {
        Text("Penyedia suara di server ini tidak mendukung Voice Cloning.")
        return
    }
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var speaker by rememberSaveable { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.sample = it }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) model.startRecording() else model.message = "Izin mikrofon ditolak."
    }
    Text("Rekam 1-2 menit di tempat hening, atau pilih berkas audio. Biasanya butuh paket ElevenLabs berbayar.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            when {
                model.recording -> model.stopRecording()
                ok -> model.startRecording()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }) { Text(if (model.recording) "■ Selesai" else "● Rekam") }
        OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !model.recording) { Text("Pilih berkas") }
    }
    model.sample?.let { Text("Sampel: ${model.fileName(it)}") }
    Field(name, "Nama suara") { name = it.take(60) }
    Field(speaker, "Nama pemilik suara") { speaker = it.take(80) }
    Consent(consent, "Saya menyatakan ini suara saya sendiri, atau saya punya izin jelas dari pemiliknya. Pernyataan ini dicatat di server.") {
        consent = it
    }
    Button(
        onClick = { model.cloneVoice(name, speaker) },
        enabled = model.busy == null && consent && model.sample != null && name.isNotBlank() && speaker.trim().length >= 2,
    ) { Text("Buat model suara") }
}

@Composable
private fun Dub(model: AppViewModel) {
    if (!model.account.dub) {
        Text("Penyedia suara di server ini tidak mendukung Dubbing.")
        return
    }
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var lang by rememberSaveable { mutableStateOf("en") }
    var consent by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri = it }
    Text("Penyelarasan waktu dilakukan oleh ElevenLabs. Dubbing memakai banyak kredit; mulai dari klip pendek.")
    OutlinedButton(onClick = { picker.launch(arrayOf("audio/*", "video/*")) }) { Text("Pilih audio/video") }
    uri?.let { Text(model.fileName(it)) }
    Text("Bahasa tujuan")
    Chips(
        listOf(
            "id" to "Indonesia", "en" to "Inggris", "ja" to "Jepang", "ko" to "Korea", "zh" to "Mandarin", "ar" to "Arab",
            "es" to "Spanyol", "fr" to "Prancis", "de" to "Jerman", "hi" to "Hindi", "ms" to "Melayu", "pt" to "Portugis",
        ),
        lang,
    ) { lang = it }
    Consent(consent, "Saya berhak memakai dan mengalihbahasakan file ini.") { consent = it }
    Button(
        onClick = { uri?.let { model.startDub(it, lang) } },
        enabled = model.busy == null && consent && uri != null,
    ) { Text("Mulai dubbing") }
    model.result?.takeIf { it.kind == "dub" }?.let {
        Text("Pratinjau hasil (tekan Unduh untuk mengekspor)")
        ProjectCard(model, it)
    }
}

@Composable
private fun Studio(model: AppViewModel) {
    if (model.projects.isEmpty()) Text("Belum ada proyek. Buat audio pertama Anda di Text to Speech.")
    model.projects.forEach { project -> key(project.id) { ProjectCard(model, project) } }
}
