package com.novavoice.ai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.novavoice.ai.AppViewModel
import com.novavoice.ai.Project
import com.novavoice.ai.waveform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

val Purple = Color(0xFF8B5CF6)
val Blue = Color(0xFF3B82F6)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Purple, onPrimary = Color.White, secondary = Blue,
            secondaryContainer = Color(0xFF312A63), background = Color(0xFF0B0B18),
            surface = Color(0xFF12111F), surfaceVariant = Color(0xFF1C1A30),
        ),
        content = content,
    )
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
fun Field(value: String, label: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines,
    )
}

@Composable
fun Consent(checked: Boolean, text: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** Pemutar dengan gelombang suara asli dari berkas. */
@Composable
fun Player(model: AppViewModel, file: File) {
    val bars by produceState(emptyList<Float>(), file.path) {
        value = withContext(Dispatchers.Default) { waveform(file) }
    }
    val active = model.playingKey == file.path
    var progress by remember(file.path) { mutableFloatStateOf(0f) }
    LaunchedEffect(active, model.playing) {
        while (active && model.playing) {
            progress = model.position()
            delay(80)
        }
        progress = if (active) model.position() else 0f
    }
    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
        val step = size.width / maxOf(bars.size, 1)
        bars.forEachIndexed { i, v ->
            val h = maxOf(3f, v * size.height)
            drawRoundRect(
                color = if (i.toFloat() / bars.size < progress) Blue else Purple.copy(alpha = 0.5f),
                topLeft = Offset(i * step, (size.height - h) / 2),
                size = Size(step * 0.65f, h),
                cornerRadius = CornerRadius(step),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { model.toggle(file.path) }) {
            Text(if (active && model.playing) "⏸ Jeda" else if (active) "▶ Lanjut" else "▶ Putar")
        }
        OutlinedButton(onClick = { model.replay(file.path) }) { Text("↻ Ulangi") }
    }
}

@Composable
fun ProjectCard(model: AppViewModel, project: Project) {
    var renaming by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    Panel {
        Text(project.name, style = MaterialTheme.typography.titleSmall)
        when {
            project.file.isEmpty() -> Button(onClick = { model.checkDub(project) }) { Text("Periksa status dubbing") }
            project.file.endsWith(".mp4") -> VideoPreview(model.fileOf(project))
            else -> Player(model, model.fileOf(project))
        }
        Row {
            if (project.file.isNotEmpty()) TextButton(onClick = { model.download(project) }) { Text("Unduh") }
            TextButton(onClick = { renaming = project.name }) { Text("Ganti nama") }
            TextButton(onClick = { confirmDelete = true }) { Text("Hapus") }
        }
    }
    renaming?.let { name ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Ganti nama") },
            text = { Field(name, "Nama proyek") { renaming = it } },
            confirmButton = {
                TextButton(onClick = {
                    model.rename(project, name)
                    renaming = null
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Batal") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus proyek?") },
            text = { Text("\"${project.name}\" akan dihapus permanen dari aplikasi.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    model.delete(project)
                }) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } },
        )
    }
}
