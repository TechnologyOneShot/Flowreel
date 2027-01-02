package com.flowreel.core.network.open

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * What an "open content" id points at. The ids the app passes around are our own strings; for open content they carry where the
 * thing lives, so no table of ids is needed:  pt:<host>:<uuid>  ptc:<channel>@<host>  ia:<identifier>  iac:<creator name>
 */
internal sealed interface OpenId {
    data class PeerTubeVideo(val host: String, val uuid: String) : OpenId
    data class PeerTubeChannel(val name: String, val host: String) : OpenId
    data class ArchiveItem(val identifier: String) : OpenId
    data class ArchiveCreator(val name: String) : OpenId
}

internal object OpenIds {
    private val hostRule = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")
    private val uuidRule = Regex("^[A-Za-z0-9_-]{6,64}$")
    private val channelRule = Regex("^[A-Za-z0-9_.-]{1,100}$")
    private val identifierRule = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,200}$")
    private val blockedSuffixes = listOf(".local", ".internal", ".localhost", ".lan", ".home", ".corp", ".test", ".invalid")

    /**
     * The id decides which server the app talks to, and a deep link can carry any id, so a host must look like a public DNS name:
     * no IP addresses, no single-label names (localhost, router), no private-network suffixes.
     */
    fun isSafeHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        if (h.length > 253 || !hostRule.matches(h)) return false
        if (blockedSuffixes.any { h.endsWith(it) }) return false
        if (h.all { it.isDigit() || it == '.' }) return false
        return true
    }

    fun peerTubeVideo(host: String, uuid: String) = "pt:$host:$uuid"
    fun peerTubeChannel(name: String, host: String) = "ptc:$name@$host"
    fun archiveItem(identifier: String) = "ia:$identifier"
    fun archiveCreator(name: String) = "iac:$name"

    fun parse(id: String): OpenId? {
        if (id.startsWith("pt:")) {
            val rest = id.removePrefix("pt:")
            val colon = rest.indexOf(':')
            if (colon <= 0 || colon >= rest.length - 1) return null
            val host = rest.substring(0, colon)
            val uuid = rest.substring(colon + 1)
            return if (isSafeHost(host) && uuidRule.matches(uuid)) OpenId.PeerTubeVideo(host.lowercase(Locale.ROOT), uuid) else null
        }
        if (id.startsWith("ptc:")) {
            val rest = id.removePrefix("ptc:")
            val at = rest.lastIndexOf('@')
            if (at <= 0 || at >= rest.length - 1) return null
            val name = rest.substring(0, at)
            val host = rest.substring(at + 1)
            return if (isSafeHost(host) && channelRule.matches(name)) OpenId.PeerTubeChannel(name, host.lowercase(Locale.ROOT)) else null
        }
        if (id.startsWith("ia:")) {
            val identifier = id.removePrefix("ia:")
            return if (identifierRule.matches(identifier)) OpenId.ArchiveItem(identifier) else null
        }
        if (id.startsWith("iac:")) {
            val name = id.removePrefix("iac:")
            return if (name.isNotBlank() && name.length <= 200) OpenId.ArchiveCreator(name) else null
        }
        return null
    }

    fun isOpen(id: String): Boolean = id.startsWith("pt:") || id.startsWith("ptc:") || id.startsWith("ia:") || id.startsWith("iac:")
}

internal object OpenTime {
    /** `2024-01-02T03:04:05.123Z` -> epoch milliseconds (UTC); 0 if it is missing or malformed. java.time needs API 26 and the app supports 24. */
    fun parseIsoMillis(text: String?): Long {
        if (text == null || text.length < 19) return 0L
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            format.isLenient = false
            format.parse(text.substring(0, 19))?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    /** Internet Archive `runtime`: `1:02:03`, `02:30` or plain seconds (`90.5`) -> milliseconds; 0 if unknown. */
    fun parseRuntimeMillis(text: String?): Long {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return 0L
        if (t.contains(':')) {
            var seconds = 0.0
            for (part in t.split(':')) {
                val v = part.trim().toDoubleOrNull() ?: return 0L
                seconds = seconds * 60.0 + v
            }
            return (seconds * 1000.0).toLong()
        }
        return ((t.toDoubleOrNull() ?: 0.0) * 1000.0).toLong()
    }
}

internal object OpenText {
    /** Descriptions arrive as HTML or Markdown-ish text; the app shows plain text. */
    fun plain(raw: String?, maxLength: Int = 2000): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>"), "\n").replace(Regex("<[^>]*>"), " ")
        s = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&")
        s = s.lines().joinToString("\n") { line -> line.trim().replace(Regex("\\s+"), " ") }.replace(Regex("\n{3,}"), "\n\n").trim()
        return if (s.length > maxLength) s.take(maxLength).trimEnd() + "\u2026" else s
    }
}

internal object OpenCategories {
    fun peerTubeIds(category: String?): List<Int> = when (category?.uppercase(Locale.ROOT)) {
        "MUSIC" -> listOf(1)
        "GAMING" -> listOf(7)
        "NEWS" -> listOf(11)
        "SPORTS" -> listOf(5)
        "LEARNING" -> listOf(12, 13, 15)
        else -> emptyList()
    }

    fun fromPeerTube(id: Int?): String = when (id) {
        1 -> "MUSIC"
        7 -> "GAMING"
        11 -> "NEWS"
        5 -> "SPORTS"
        12, 13, 15 -> "LEARNING"
        else -> "OTHER"
    }

    /** A Lucene sub-query on the Internet Archive's `subject` field, or null for "everything". */
    fun archiveSubjects(category: String?): String? = when (category?.uppercase(Locale.ROOT)) {
        "MUSIC" -> "subject:(music OR concert)"
        "GAMING" -> "subject:(\"video games\" OR gaming)"
        "NEWS" -> "subject:(news OR newsreel)"
        "SPORTS" -> "subject:(sports OR sport)"
        "LEARNING" -> "subject:(education OR tutorial OR lecture OR science)"
        else -> null
    }
}

internal data class ArchiveFile(val name: String, val format: String, val sizeBytes: Long)

internal object ArchiveFiles {
    /**
     * Which file of an Internet Archive item to stream. Only .mp4 is considered (what the player can open without extra modules).
     * Order of preference: the "h.264" derivative, then the "512Kb MPEG4" derivative (small, for slow links), then the original
     * "MPEG4", then the smallest other mp4. Empty files are ignored.
     */
    fun pickPlayable(files: List<ArchiveFile>): ArchiveFile? {
        val mp4 = files.filter { it.name.endsWith(".mp4", ignoreCase = true) && it.sizeBytes > 0 }
        if (mp4.isEmpty()) return null
        for (format in listOf("h.264", "512Kb MPEG4", "MPEG4")) {
            mp4.filter { it.format.equals(format, ignoreCase = true) }.minByOrNull { it.sizeBytes }?.let { return it }
        }
        return mp4.minByOrNull { it.sizeBytes }
    }

    fun downloadUrl(identifier: String, fileName: String): String {
        val encoded = fileName.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "https://archive.org/download/$identifier/$encoded"
    }
}

/**
 * Where the next page of a mixed PeerTube + Internet Archive list starts. Carried as the opaque page token the app already passes back.
 * [variant] picks how PeerTube is sorted (see [OpenSorts]); it is chosen at random for a new visit to the feed and then kept for its pages.
 */
internal data class OpenToken(val ptStart: Int, val iaPage: Int, val ptDone: Boolean, val iaDone: Boolean, val variant: Int = 0) {
    fun encode(): String = "$ptStart,$iaPage,${if (ptDone) 1 else 0},${if (iaDone) 1 else 0},$variant"

    companion object {
        const val VARIANTS = 5
        val FIRST = OpenToken(ptStart = 0, iaPage = 1, ptDone = false, iaDone = false)

        /** The first page of a NEW visit: a chosen way of sorting and starting place, so that refreshing shows something different. */
        fun fresh(variant: Int, ptStart: Int, iaPage: Int): OpenToken =
            OpenToken(ptStart.coerceAtLeast(0), iaPage.coerceAtLeast(1), ptDone = false, iaDone = false, variant = Math.floorMod(variant, VARIANTS))

        fun parse(text: String?): OpenToken {
            val p = text?.split(',') ?: return FIRST
            if (p.size != 4 && p.size != 5) return FIRST
            val start = p[0].toIntOrNull() ?: return FIRST
            val page = p[1].toIntOrNull() ?: return FIRST
            val variant = if (p.size == 5) (p[4].toIntOrNull() ?: return FIRST) else 0
            return OpenToken(start.coerceAtLeast(0), page.coerceAtLeast(1), p[2] == "1", p[3] == "1", Math.floorMod(variant, VARIANTS))
        }
    }
}

internal object OpenLanguage {
    const val HINDI = "hi"
    const val ENGLISH = "en"
    const val ANY = "any"

    fun normalize(setting: String?): String = when (setting?.trim()?.lowercase(Locale.ROOT)) {
        "hi", "hindi" -> HINDI
        "en", "english" -> ENGLISH
        else -> ANY
    }

    /** Language codes for PeerTube's `languageOneOf`; empty means no filter. */
    fun peerTubeCodes(setting: String?): List<String> = when (normalize(setting)) {
        HINDI -> listOf("hi")
        ENGLISH -> listOf("en")
        else -> emptyList()
    }

    /** A Lucene clause on the Internet Archive's `language` field (it holds the name or a code, depending on the uploader). */
    fun archiveClause(setting: String?): String? = when (normalize(setting)) {
        HINDI -> "language:(Hindi OR hin OR hi)"
        ENGLISH -> "language:(English OR eng OR en)"
        else -> null
    }
}

internal object OpenSorts {
    private val PEERTUBE = listOf("-trending", "-hot", "-publishedAt", "-views", "-likes")

    /** The sort for a feed visit, so that it is not the same list every time. */
    fun peerTube(variant: Int): String = PEERTUBE[Math.floorMod(variant, PEERTUBE.size)]
}

internal object OpenMerge {
    /** At most [max] items per key (for example per creator), in order: one channel cannot fill the whole feed. */
    fun <T> limitPerKey(items: List<T>, max: Int, key: (T) -> String): List<T> {
        val counts = HashMap<String, Int>()
        return items.filter { item ->
            val k = key(item)
            val n = (counts[k] ?: 0) + 1
            counts[k] = n
            n <= max
        }
    }

    /** a1, b1, a2, b2, ... — then whatever is left of the longer list. Duplicates (by [key]) keep their first place. */
    fun <T> interleave(a: List<T>, b: List<T>, key: (T) -> String): List<T> {
        val out = ArrayList<T>(a.size + b.size)
        val seen = HashSet<String>()
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            if (i < a.size && seen.add(key(a[i]))) out.add(a[i])
            if (i < b.size && seen.add(key(b[i]))) out.add(b[i])
        }
        return out
    }
}
