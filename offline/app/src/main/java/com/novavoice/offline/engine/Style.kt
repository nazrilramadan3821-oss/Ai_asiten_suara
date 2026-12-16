package com.novavoice.offline.engine

/** Efek karakter: menaikkan/menurunkan tinggi nada suara dasar. Bukan model suara baru. */
enum class Persona(val label: String, val pitch: Float, val speed: Float) {
    ASLI("Asli", 1f, 1f),
    ANAK("Anak-anak", 1.28f, 1f),
    REMAJA("Remaja", 1.1f, 1.02f),
    BERAT("Dewasa berat", 0.9f, 0.97f),
    LANSIA("Kakek/Nenek", 0.94f, 0.85f),
}

/** Nada bicara: kombinasi kecepatan, tinggi nada, volume, dan panjang jeda. */
enum class Mood(val label: String, val speed: Float, val pitch: Float, val gain: Float, val pause: Float) {
    NETRAL("Netral", 1f, 1f, 1f, 1f),
    CERIA("Ceria", 1.08f, 1.05f, 1f, 0.8f),
    SEDIH("Sedih", 0.84f, 0.95f, 0.75f, 1.7f),
    MARAH("Marah", 1.12f, 0.97f, 1.25f, 0.7f),
    TENANG("Tenang", 0.9f, 0.98f, 0.85f, 1.4f),
    SEMANGAT("Semangat", 1.15f, 1.04f, 1.15f, 0.7f),
}

private val keywords = mapOf(
    Mood.SEDIH to "sedih|menangis|tangis|air mata|duka|berduka|kehilangan|meninggal|wafat|kecewa|menyesal|maaf|rindu|kangen|sepi|sendirian|sakit hati|terluka|perpisahan|hancur|putus asa",
    Mood.MARAH to "marah|kesal|jengkel|benci|muak|kurang ajar|keterlaluan|diam kamu|pergi kamu|dasar|brengsek|geram",
    Mood.CERIA to "senang|gembira|bahagia|hore|yeay|asyik|seru|lucu|haha|hehe|wkwk|terima kasih|selamat ulang tahun|cinta|suka sekali",
    Mood.SEMANGAT to "semangat|ayo|mari kita|diskon|promo|gratis|buruan|jangan lewatkan|dapatkan sekarang|luar biasa|juara|menang",
    Mood.TENANG to "tenang|santai|perlahan|tarik napas|rileks|damai|hening|selamat malam|selamat tidur|meditasi",
).mapValues { Regex("""(?<![\p{L}])(?:${it.value})(?![\p{L}])""", RegexOption.IGNORE_CASE) }

/** Tebakan berbasis kata kunci dan tanda baca; tidak memahami makna atau sindiran. */
fun detectMood(sentence: String): Mood {
    val scores = keywords.mapValues { it.value.findAll(sentence).count() }
    val best = scores.maxByOrNull { it.value }
    if (best != null && best.value > 0) return best.key
    return if (sentence.trimEnd().endsWith("!")) Mood.SEMANGAT else Mood.NETRAL
}

data class Segment(val chunk: Chunk, val mood: Mood)

/** [mood] null = Otomatis: tiap kalimat dinilai sendiri, lalu kalimat bernada sama digabung. */
fun planSegments(text: String, mood: Mood?): List<Segment> {
    val segments = mutableListOf<Segment>()
    for (paragraph in text.split(Regex("""\n+""")).filter { it.isNotBlank() }) {
        val groups = mutableListOf<Pair<Mood, String>>()
        if (mood != null) {
            groups.add(mood to paragraph)
        } else {
            for (sentence in paragraph.trim().split(Regex("""(?<=[.!?])\s+"""))) {
                val m = detectMood(sentence)
                val last = groups.lastOrNull()
                if (last?.first == m) groups[groups.lastIndex] = m to "${last.second} $sentence" else groups.add(m to sentence)
            }
        }
        for ((i, group) in groups.withIndex()) {
            val chunks = chunkText(group.second)
            chunks.forEachIndexed { j, c ->
                val pause = if (j < chunks.lastIndex) c.pauseMs else if (i < groups.lastIndex) 350 else 550
                segments.add(Segment(c.copy(pauseMs = pause), group.first))
            }
        }
    }
    if (segments.isNotEmpty()) {
        segments[segments.lastIndex] = segments.last().let { it.copy(chunk = it.chunk.copy(pauseMs = 0)) }
    }
    return segments
}

/** Memecah potongan pertama yang panjang supaya bunyi pertama cepat keluar. */
fun shortStart(segments: List<Segment>, max: Int = 70): List<Segment> {
    val first = segments.firstOrNull() ?: return segments
    val text = first.chunk.text
    if (text.length <= max) return segments
    val head = text.substring(0, max)
    var cut = maxOf(head.lastIndexOf(", "), head.lastIndexOf(". ")) + 1
    if (cut < 20) cut = head.lastIndexOf(' ')
    if (cut <= 0) return segments
    return listOf(
        Segment(Chunk(text.substring(0, cut).trim(), 0), first.mood),
        Segment(Chunk(text.substring(cut).trim(), first.chunk.pauseMs), first.mood),
    ) + segments.drop(1)
}

/** Mengubah tinggi nada dengan resampling. Durasi ikut berubah, jadi dikompensasi lewat [modelSpeed]. */
fun shiftPitch(samples: FloatArray, pitch: Float, gain: Float = 1f): FloatArray {
    if (samples.isEmpty()) return samples
    val size = (samples.size / pitch).toInt()
    return FloatArray(size) { i ->
        val position = i * pitch
        val a = position.toInt().coerceAtMost(samples.lastIndex)
        val b = (a + 1).coerceAtMost(samples.lastIndex)
        ((samples[a] + (samples[b] - samples[a]) * (position - a)) * gain).coerceIn(-1f, 1f)
    }
}

/** Kecepatan yang diminta ke model agar hasil akhir sesuai setelah [shiftPitch]. */
fun modelSpeed(user: Float, persona: Persona, mood: Mood): Float =
    (user * persona.speed * mood.speed / (persona.pitch * mood.pitch)).coerceIn(0.6f, 1.7f)
