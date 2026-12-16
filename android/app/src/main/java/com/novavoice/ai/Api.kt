package com.novavoice.ai

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(message: String, val status: Int = 0) : IOException(message)

/** Klien backend NOVAVOICE. Semua fungsi bersifat blocking: panggil dari Dispatchers.IO. */
class Api(var baseUrl: String, var token: String) {

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun open(method: String, path: String): HttpURLConnection {
        if (!baseUrl.startsWith("https://")) throw ApiException("Alamat server harus diawali https://")
        val c = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20_000
        c.readTimeout = 600_000
        c.instanceFollowRedirects = false
        if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        return c
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code in 200..299) return
        val body = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val message = runCatching { JSONObject(body).getString("error") }.getOrNull()
            ?: if (code in 300..399 || code == 404) {
                "Server tidak bisa dijangkau. Pastikan Codespace aktif dan port 8787 diatur Public."
            } else {
                "Server menjawab dengan kode $code."
            }
        throw ApiException(message, code)
    }

    fun json(method: String, path: String, body: JSONObject? = null): JSONObject {
        val c = open(method, path)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(c)
            val text = c.inputStream.bufferedReader().use { it.readText() }
            return runCatching { JSONObject(text) }.getOrElse { throw ApiException("Jawaban server tidak dikenali.") }
        } finally {
            c.disconnect()
        }
    }

    /** Mengirim berkas mentah (rekaman, video) dan menerima JSON. */
    fun upload(path: String, mime: String, source: InputStream): JSONObject {
        val c = open("POST", path)
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", mime)
            c.setChunkedStreamingMode(64 * 1024)
            c.outputStream.use { out -> source.use { it.copyTo(out) } }
            check(c)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    /** Mengunduh audio/video ke [dir]; mengembalikan berkas dengan ekstensi sesuai tipe. */
    fun media(method: String, path: String, body: JSONObject?, dir: File, baseName: String): File {
        val c = open(method, path)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            check(c)
            val type = c.contentType.orEmpty()
            val ext = when {
                type.startsWith("video") -> "mp4"
                type.contains("wav") -> "wav"
                else -> "mp3"
            }
            val file = File(dir, "$baseName.$ext")
            try {
                c.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
            } catch (e: IOException) {
                file.delete()
                throw e
            }
            return file
        } finally {
            c.disconnect()
        }
    }
}
