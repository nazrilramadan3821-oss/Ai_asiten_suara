package com.novavoice.offline.engine

/** Potongan teks beserta lamanya jeda (milidetik) setelahnya. */
data class Chunk(val text: String, val pauseMs: Int)

/** Memecah teks panjang di batas paragraf, kalimat, koma, lalu spasi. */
fun chunkText(text: String, max: Int = 220): List<Chunk> {
    val out = mutableListOf<Chunk>()
    for (paragraph in text.split(Regex("""\n+""")).map { it.trim() }.filter { it.isNotEmpty() }) {
        var current = ""
        fun flush(pause: Int) {
            if (current.isNotEmpty()) out.add(Chunk(current, pause))
            current = ""
        }
        for (sentence in paragraph.split(Regex("""(?<=[.!?;])\s+"""))) {
            var rest = sentence.trim()
            if (current.isNotEmpty() && current.length + rest.length + 1 > max) flush(300)
            while (rest.length > max) {
                val head = rest.substring(0, max)
                var cut = head.lastIndexOf(", ") + 1
                if (cut < max / 3) cut = head.lastIndexOf(' ')
                if (cut <= 0) cut = max
                out.add(Chunk(rest.substring(0, cut).trim(), 150))
                rest = rest.substring(cut).trim()
            }
            current = if (current.isEmpty()) rest else "$current $rest"
        }
        flush(550)
    }
    if (out.isNotEmpty()) out[out.lastIndex] = out.last().copy(pauseMs = 0)
    return out
}
