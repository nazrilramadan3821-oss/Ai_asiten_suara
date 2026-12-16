package com.novavoice.offline.engine

/** Tahap 1 mesin: menyiapkan teks Bahasa Indonesia (angka, tanggal, jam, uang, singkatan). */
object TextNormalizer {
    private val units = listOf("nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas")
    private val months = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember",
    )

    fun terbilang(n: Long): String = when {
        n < 0 -> "minus " + terbilang(-n)
        n < 12 -> units[n.toInt()]
        n < 20 -> units[(n - 10).toInt()] + " belas"
        n < 100 -> units[(n / 10).toInt()] + " puluh" + tail(n % 10)
        n < 200 -> "seratus" + tail(n - 100)
        n < 1_000 -> units[(n / 100).toInt()] + " ratus" + tail(n % 100)
        n < 2_000 -> "seribu" + tail(n - 1_000)
        n < 1_000_000 -> terbilang(n / 1_000) + " ribu" + tail(n % 1_000)
        n < 1_000_000_000 -> terbilang(n / 1_000_000) + " juta" + tail(n % 1_000_000)
        n < 1_000_000_000_000 -> terbilang(n / 1_000_000_000) + " miliar" + tail(n % 1_000_000_000)
        n < 1_000_000_000_000_000 -> terbilang(n / 1_000_000_000_000) + " triliun" + tail(n % 1_000_000_000_000)
        else -> digits(n.toString())
    }

    private fun tail(rest: Long) = if (rest == 0L) "" else " " + terbilang(rest)

    private fun digits(s: String) = s.filter { it.isDigit() }.map { units[it - '0'] }.joinToString(" ")

    /** Bilangan gaya Indonesia: titik = pemisah ribuan, koma = desimal. */
    private fun number(raw: String): String {
        val parts = raw.split(",", limit = 2)
        val whole = parts[0].replace(".", "")
        val spoken = if ((whole.length > 1 && whole.startsWith("0")) || whole.length > 15) {
            digits(whole)
        } else {
            terbilang(whole.toLong())
        }
        return if (parts.size == 2) "$spoken koma ${digits(parts[1])}" else spoken
    }

    private const val NUM = """(?:\d{1,3}(?:\.\d{3})+|\d+)(?:,\d+)?"""

    private val abbreviations = listOf(
        "dll" to "dan lain-lain", "dsb" to "dan sebagainya", "dst" to "dan seterusnya", "yg" to "yang",
        "dgn" to "dengan", "utk" to "untuk", "tdk" to "tidak", "sdh" to "sudah", "blm" to "belum",
    ).map { (short, long) -> Regex("""\b$short\b\.?""", RegexOption.IGNORE_CASE) to long }

    private val titles = listOf("Dr." to "Doktor", "Prof." to "Profesor", "Jl." to "Jalan", "No." to "Nomor")

    private val measures = mapOf(
        "km/jam" to "kilometer per jam", "km" to "kilometer", "cm" to "sentimeter", "mm" to "milimeter",
        "m" to "meter", "kg" to "kilogram", "gr" to "gram", "ml" to "mililiter", "°C" to "derajat Celsius",
        "GB" to "gigabyte", "MB" to "megabyte",
    )

    fun normalize(input: String): String {
        var t = input.replace(Regex("""[*_#`~<>|\[\]{}]"""), " ")
        // Buang emoji dan simbol gambar yang tidak bisa diucapkan.
        t = t.replace(Regex("""[\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]"""), " ")
        abbreviations.forEach { (regex, long) -> t = regex.replace(t, long) }
        titles.forEach { (short, long) -> t = t.replace(short, "$long ") }

        // Tanggal dd/mm/yyyy atau dd-mm-yyyy
        t = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](\d{4})\b""").replace(t) {
            val (d, m, y) = it.destructured
            if (m.toInt() in 1..12 && d.toInt() in 1..31) {
                "${terbilang(d.toLong())} ${months[m.toInt() - 1]} ${terbilang(y.toLong())}"
            } else {
                it.value
            }
        }
        // Jam: "pukul 08.30" atau "08:30"
        t = Regex("""(?i)\b(pukul|jam)\s+([01]?\d|2[0-3])[.:]([0-5]\d)\b""").replace(t) {
            val (word, h, m) = it.destructured
            "$word ${clock(h, m)}"
        }
        t = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""").replace(t) { clock(it.groupValues[1], it.groupValues[2]) }
        // Rentang: 3-5 -> tiga sampai lima
        t = Regex("""(?<![\d-])(?!0\d)(\d+)\s?[-–]\s?(\d+)(?![\d-])""").replace(t) { "${it.groupValues[1]} sampai ${it.groupValues[2]}" }
        // Uang
        t = Regex("""\bRp\.?\s?($NUM)(\s+(?:ribu|juta|miliar|triliun))?""").replace(t) {
            "${number(it.groupValues[1])}${it.groupValues[2]} rupiah"
        }
        t = Regex("""(?:US)?\$\s?($NUM)""").replace(t) { "${number(it.groupValues[1])} dolar" }
        t = Regex("""($NUM)\s?%""").replace(t) { "${number(it.groupValues[1])} persen" }
        t = Regex("""\bke-(\d{1,9})\b""").replace(t) { "ke" + terbilang(it.groupValues[1].toLong()).let { w -> if (w == "satu") " satu" else " $w" } }
        t = Regex("""($NUM)\s?(km/jam|km|cm|mm|m|kg|gr|ml|°C|GB|MB)(?![\p{L}\d])""").replace(t) {
            "${number(it.groupValues[1])} ${measures.getValue(it.groupValues[2])}"
        }
        // Nomor telepon dan sejenisnya dibaca per angka.
        t = Regex("""\+?\b0\d{2,}(?:[- ]\d{3,})*\b""").replace(t) { digits(it.value) }
        t = Regex(NUM).replace(t) { " ${number(it.value)} " }
        t = t.replace("&", " dan ").replace("=", " sama dengan ").replace("+", " tambah ").replace("@", " at ")
        return t.replace(Regex("""[ \t]+"""), " ").replace(Regex(""" +([.,!?;:])"""), "$1").trim()
    }

    private fun clock(h: String, m: String): String {
        val hour = terbilang(h.toLong())
        return when {
            m == "00" -> hour
            m.startsWith("0") -> "$hour lewat ${terbilang(m.toLong())} menit"
            else -> "$hour ${terbilang(m.toLong())}"
        }
    }
}
