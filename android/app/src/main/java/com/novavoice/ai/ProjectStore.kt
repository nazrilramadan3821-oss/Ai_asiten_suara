package com.novavoice.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Satu proyek audio. [file] kosong berarti dubbing masih diproses di server. */
data class Project(
    val id: String,
    val name: String,
    val kind: String,
    val file: String,
    val created: Long,
    val dubId: String = "",
    val lang: String = "",
)

/** Riwayat proyek disimpan di penyimpanan privat aplikasi. */
class ProjectStore(val dir: File) {
    private val index = File(dir, "projects.json")

    init {
        dir.mkdirs()
    }

    fun list(): List<Project> {
        if (!index.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(index.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Project(
                    o.getString("id"), o.getString("name"), o.getString("kind"), o.getString("file"),
                    o.getLong("created"), o.optString("dubId"), o.optString("lang"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun write(items: List<Project>) {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind).put("file", it.file)
                    .put("created", it.created).put("dubId", it.dubId).put("lang", it.lang),
            )
        }
        val tmp = File(dir, "projects.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(index)
    }

    fun save(project: Project) = write(listOf(project) + list().filter { it.id != project.id })

    fun rename(id: String, name: String) = write(list().map { if (it.id == id) it.copy(name = name) else it })

    fun delete(id: String) {
        list().find { it.id == id }?.let { if (it.file.isNotEmpty()) File(dir, it.file).delete() }
        write(list().filter { it.id != id })
    }
}
