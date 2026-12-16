package com.novavoice.offline

import android.content.ComponentCallbacks2
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.novavoice.offline.engine.Mood
import com.novavoice.offline.engine.Persona
import com.novavoice.offline.engine.VOICES

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val colors = darkColorScheme(
            primary = Color(0xFF8B5CF6), onPrimary = Color.White, secondary = Color(0xFF3B82F6),
            background = Color(0xFF0B0B18), surface = Color(0xFF0B0B18), surfaceVariant = Color(0xFF1C1A30),
            secondaryContainer = Color(0xFF312A63),
        )
        setContent { MaterialTheme(colors) { Surface(Modifier.fillMaxSize()) { Screen(model) } } }
    }

    override fun onStop() {
        super.onStop()
        model.stop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) model.trimMemory()
    }
}

@Composable
private fun Screen(model: MainViewModel) {
    var about by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().systemBarsPadding().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("NOVAVOICE AI", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            val status = when (model.status) {
                ModelStatus.SIAP -> "● Model siap (offline)"
                ModelStatus.MEMUAT -> "◌ Memuat model..."
                ModelStatus.GAGAL -> "✕ Model gagal dimuat"
                ModelStatus.BELUM -> "○ Model belum dimuat (dimuat saat membuat suara)"
            }
            Text(status, color = MaterialTheme.colorScheme.secondary)
            if (model.status == ModelStatus.GAGAL) TextButton(onClick = { model.loadModel() }) { Text("Coba muat lagi") }
        }
        item {
            OutlinedTextField(
                model.text, { model.text = it.take(20_000) }, Modifier.fillMaxWidth(),
                label = { Text("Tulis teks Bahasa Indonesia") }, minLines = 5, maxLines = 10,
            )
            Text("${model.text.length}/20000 karakter", style = MaterialTheme.typography.bodySmall)
        }
        items(listOf(true, false)) { female ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VOICES.filter { it.female == female }.forEach { v ->
                    FilterChip(model.voice == v, { model.voice = v }, { Text(v.label) })
                }
            }
        }
        item {
            Text("Karakter (efek tinggi nada)")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Persona.entries.forEach { p -> FilterChip(model.persona == p, { model.persona = p }, { Text(p.label) }) }
            }
            Text("Nada bicara")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(model.mood == null, { model.mood = null }, { Text("Otomatis") })
                Mood.entries.forEach { m -> FilterChip(model.mood == m, { model.mood = m }, { Text(m.label) }) }
            }
            if (model.mood == null) {
                Text("Nada ditebak per kalimat dari kata dan tanda baca.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Text("Kecepatan ${"%.2f".format(model.speed)}x")
            Slider(model.speed, { model.speed = it }, valueRange = 0.7f..1.4f)
            Text("Kualitas")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5 to "Cepat", 8 to "Seimbang", 12 to "Halus").forEach { (value, label) ->
                    FilterChip(model.steps == value, { model.steps = value }, { Text(label) })
                }
            }
        }
        item {
            if (model.generating) {
                OutlinedButton(onClick = { model.cancel() }, Modifier.fillMaxWidth()) { Text("■ Hentikan") }
            } else {
                Button(
                    onClick = { model.generate() }, Modifier.fillMaxWidth(),
                    enabled = model.busy == null && model.status != ModelStatus.MEMUAT,
                ) { Text("Generate Voice") }
            }
            model.busy?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                Text(it)
            }
            model.message?.let { Text(it, Modifier.padding(top = 8.dp)) }
        }
        item { Text("Riwayat", style = MaterialTheme.typography.titleMedium) }
        if (model.history.isEmpty()) item { Text("Belum ada audio.") }
        items(model.history, key = { it.name }) { file ->
            val active = model.playing == file.name
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(model.title(file))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { model.toggle(file) }) {
                            Text(if (!active) "▶ Putar" else if (model.paused) "▶ Lanjut" else "⏸ Jeda")
                        }
                        OutlinedButton(onClick = { model.stop() }, enabled = active) { Text("■ Stop") }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { model.export(file, false) }) { Text("Ekspor WAV") }
                        TextButton(onClick = { model.export(file, true) }) { Text("Ekspor M4A") }
                        TextButton(onClick = { model.delete(file) }) { Text("Hapus") }
                    }
                }
            }
        }
        item {
            Text("Aplikasi lain (mis. NIKO) bisa memakai suara dan karakter yang dipilih di sini.", style = MaterialTheme.typography.bodySmall)
            Text(model.info, style = MaterialTheme.typography.bodySmall)
            Text("Ekspor MP3 belum didukung. Voice cloning tidak tersedia.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { about = !about }) { Text("Lisensi dan aturan pemakaian") }
            if (about) Text(LICENSES, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private const val LICENSES =
    "Model suara: Supertonic 3 (c) Supertone Inc., lisensi BigScience OpenRAIL-M: " +
        "huggingface.co/Supertone/supertonic-3/blob/main/LICENSE\n" +
        "Lisensi itu melarang antara lain: meniru orang tanpa izin, menipu atau menyebarkan informasi palsu, " +
        "melecehkan, melanggar hukum, dan menyebarkan hasil AI tanpa memberi tahu bahwa itu buatan mesin.\n" +
        "Runtime: sherpa-onnx (Apache-2.0), ONNX Runtime (MIT)."
