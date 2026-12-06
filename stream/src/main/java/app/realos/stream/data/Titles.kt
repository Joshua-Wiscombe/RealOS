package app.realos.stream.data

import java.text.DateFormat
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/** Cleans up the names IPTV providers use ("EN - The Movie (2021) [4K]") into display titles. */
object Titles {
    private val prefix = Regex(
        """^\s*(?:\[[^\]]{1,12}\]|\|[^|]{1,12}\||(?:4K|UHD|FHD|HD|NF|AMZ|DSNP|HMAX|ATVP)\s*[-|:]\s*|[A-Z]{2,3}(?:\s*[-|:]\s+|\s+[-|]\s*))\s*"""
    )
    private val trailingGroup = Regex("""\s*[(\[]([^()\[\]]{1,18})[)\]]\s*$""")
    private val dashYear = Regex("""\s+[-–]\s+((?:19|20)\d{2})\s*$""")
    private val bareYear = Regex("""(?:19|20)\d{2}""")
    private val episodeCode = Regex("""^.*?\bS\d{1,3}\s*E\d{1,4}\b\s*[-:–|]?\s*""", RegexOption.IGNORE_CASE)
    private val wordStart = Regex("""(^|[^\p{L}\p{N}'])(\p{L})""")
    private val marks = Regex("""\p{Mn}+""")
    private const val EDGE = " -–|:•"

    fun clean(raw: String): Pair<String, String?> {
        var s = removePrefix(raw.trim())
        var year: String? = null
        while (true) {
            val m = trailingGroup.find(s) ?: break
            val rest = s.substring(0, m.range.first).trim()
            if (rest.isEmpty()) break
            val inner = m.groupValues[1]
            if (year == null && inner.length == 4) year = yearIn(inner)
            s = rest
        }
        if (year == null) {
            dashYear.find(s)?.let {
                year = it.groupValues[1]
                s = s.substring(0, it.range.first)
            }
        }
        s = s.trim { it in EDGE }
        return (s.ifEmpty { raw }) to year
    }

    fun channel(raw: String): String = removePrefix(raw.trim()).trim { it in EDGE }.ifEmpty { raw }

    fun isSeparator(raw: String): Boolean {
        val s = raw.trim()
        return listOf("###", "---", "===", "***", "▬", "•••", "~~~").any { s.startsWith(it) }
    }

    fun yearIn(s: String): String? = bareYear.find(s)?.value

    /** "ACTION MOVIES" -> "Action Movies", keeping short codes such as UK, US, HD, 4K. */
    fun categoryName(raw: String): String {
        val s = raw.trim()
        if (s.count { it.isLetter() } <= 3 || s != s.uppercase()) return s
        val small = setOf("THE", "AND", "FOR", "NEW", "ALL", "TOP", "OF", "IN", "ON", "BY")
        return s.split(" ").joinToString(" ") { w ->
            if (w.length <= 3 && w !in small) w
            else wordStart.replace(w.lowercase()) { it.groupValues[1] + it.groupValues[2].uppercase() }
        }
    }

    fun episodeTitle(raw: String?, number: Int): String {
        val r = raw?.trim().orEmpty()
        if (r.isEmpty()) return "Episode $number"
        return episodeCode.replace(r, "").trim { it in " -–|:" }.ifEmpty { "Episode $number" }
    }

    /** Lowercased, accent-free, punctuation turned into single spaces. Used for search and matching. */
    fun searchKey(s: String): String {
        val folded = marks.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "").lowercase()
        val out = StringBuilder(folded.length)
        var lastSpace = true
        for (ch in folded) {
            if (ch.isLetterOrDigit()) {
                out.append(ch)
                lastSpace = false
            } else if (!lastSpace) {
                out.append(' ')
                lastSpace = true
            }
        }
        if (out.endsWith(' ')) out.setLength(out.length - 1)
        return out.toString()
    }

    private fun removePrefix(s: String): String {
        val m = prefix.find(s) ?: return s
        if (m.range.first != 0) return s
        return s.substring(m.range.last + 1).ifEmpty { s }
    }
}

object Fmt {
    fun duration(secs: Int?): String? {
        if (secs == null || secs <= 0) return null
        val h = secs / 3600
        val m = (secs % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${maxOf(1, m)}m"
    }

    fun remaining(secs: Double): String {
        val m = (secs / 60).toInt()
        return if (m >= 60) "${m / 60}h ${m % 60}m left" else "${maxOf(1, m)}m left"
    }

    fun rating(r: Double?): String? = if (r == null || r <= 0) null else String.format(Locale.US, "%.1f", minOf(r, 10.0))

    fun time(epochMs: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))

    fun date(epochMs: Long): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(epochMs))

    fun count(n: Int, word: String): String = "${NumberFormat.getInstance().format(n)} $word${if (n == 1) "" else "s"}"

    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
    }

    fun ago(epochMs: Long): String {
        val mins = (System.currentTimeMillis() - epochMs) / 60_000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "$mins min ago"
            mins < 48 * 60 -> "${mins / 60} h ago"
            else -> "${mins / 1440} days ago"
        }
    }
}

/** Providers send odd image URLs: empty strings, spaces, protocol-relative links. */
fun lenientUrl(s: String?): String? {
    var t = s?.trim().orEmpty()
    if (t.isEmpty()) return null
    if (t.startsWith("//")) t = "http:$t"
    if (!t.lowercase().startsWith("http")) return null
    return t.replace(" ", "%20")
}

fun stableHash(s: String): Int {
    var h = 5381L
    for (c in s) h = ((h shl 5) + h + c.code) and 0x7fffffff
    return h.toInt()
}
