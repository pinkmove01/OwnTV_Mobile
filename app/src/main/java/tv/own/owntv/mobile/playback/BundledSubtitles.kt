package tv.own.owntv.mobile.playback

import android.util.Log
import java.io.File
import java.util.Locale
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.player.ExternalSubtitleSource
import tv.own.owntv.player.OwnTVPlayer

/**
 * Reads the phone's own subtitle folder — `/storage/emulated/0/Download/자막` (and the other names
 * people give it: `/sdcard/Download/자막`, `/storage/emulated/0/Download/Subtitles`) — and picks the
 * one file that fits the film or episode playing.
 *
 * This is the mobile app's own copy of the folder matching the TV fork added for the same request
 * (OwnTV): streaming VOD never goes through the "Find in folder" SAF picker, so the subtitle sitting
 * next to the user's other downloads has to be found by path. The rule is the one the phone's own
 * naming uses:
 *
 *   drop the extension -> drop ASCII punctuation ` ()[]{}.,;:!?_~` -> lowercase (hyphens and Korean
 *   stay as they are).
 *
 * Duplicate keys keep one file: the larger, then the shorter name. Candidate keys are tried in this
 * order: the cleaned title with its year (`TitleNormalizer`), the provider's raw title, the cleaned
 * title alone. Episodes only accept a file carrying their own season/episode code (`S01E03`, `s1e3`,
 * `1x03`), never another episode's. A film accepts an exact key, otherwise a partial one (the item's
 * year preferred, then a key with a year, then the longest key); a tie attaches nothing.
 */
object BundledSubtitles {
    private const val TAG = "SubMatch"

    /** Where a user keeps subtitles on a phone; the first folder with a readable match wins. */
    private val FOLDERS = listOf(
        "/storage/emulated/0/Download/자막",
        "/sdcard/Download/자막",
        "/storage/emulated/0/Download/Subtitles",
    )
    private val EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "sub", "smi")
    private const val MAX_BYTES = 8L * 1024 * 1024
    private val STRIP = " ()[]{}.,;:!?_~".toCharArray()
    private val YEAR = Regex("(19|20)\\d{2}")

    /**
     * The subtitle file that fits [title] — [season]/[episode] only for an episode. Null when no
     * folder is readable (no All-files access), nothing matches, or the match is ambiguous.
     */
    fun match(
        title: String?,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
    ): File? {
        if (title.isNullOrBlank()) return null
        val keys = candidateKeys(title, year)
        if (keys.isEmpty()) return null
        var anyFolder = false
        for (folder in FOLDERS) {
            val dir = File(folder)
            if (!dir.isDirectory) continue
            val index = index(dir)
            if (index.isEmpty()) continue
            anyFolder = true
            if (season != null && episode != null) {
                val file = matchEpisode(index, keys, season, episode) ?: continue
                Log.i(TAG, "EPISODE $title S${season}E$episode -> ${file.name}")
                return file
            }
            for (key in keys) {
                val hit = resolve(index, key, year) ?: continue
                val (file, kind) = hit
                Log.i(TAG, "$kind $title -> ${file.name}")
                return file
            }
        }
        if (!anyFolder) Log.i(TAG, "자막 폴더 없음/권한 없음") else Log.i(TAG, "NOMATCH $title")
        return null
    }

    /** How a matched file is handed to the player: the file's own name as the track label, local. */
    fun externalSub(file: File): OwnTVPlayer.ExternalSub =
        OwnTVPlayer.ExternalSub(
            path = file.absolutePath,
            title = file.nameWithoutExtension,
            lang = null,
            source = ExternalSubtitleSource.LOCAL,
        )

    /** Normalized key -> one file: the larger, then the shorter name on a size tie. */
    private fun index(dir: File): Map<String, File> {
        val out = HashMap<String, File>()
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return out
        files.forEach { f ->
            if (!f.isFile) return@forEach
            if (f.extension.lowercase(Locale.ROOT) !in EXTENSIONS) return@forEach
            val length = f.length()
            if (length <= 0L || length > MAX_BYTES) return@forEach
            val k = normalize(f.nameWithoutExtension)
            if (k.isEmpty()) return@forEach
            val cur = out[k]
            when {
                cur == null -> out[k] = f
                length > cur.length() -> out[k] = f
                length == cur.length() && f.name.length < cur.name.length -> out[k] = f
            }
        }
        return out
    }

    /**
     * Title keys to try, best first:
     *   1) cleaned title + year  ("The Matrix (1999)" -> thematrix1999)
     *   2) the provider's raw title
     *   3) cleaned title alone
     */
    private fun candidateKeys(title: String, year: Int?): List<String> {
        val cleaned = runCatching { TitleNormalizer.normalize(title) }.getOrNull()
        val query = cleaned?.query?.takeIf { it.isNotBlank() }
        val y = year ?: cleaned?.year
        val out = LinkedHashSet<String>()
        if (query != null && y != null) out.add(normalize(query) + y.toString())
        val raw = normalize(title)
        if (raw.isNotEmpty()) out.add(raw)
        if (query != null) {
            val q = normalize(query)
            if (q.isNotEmpty()) out.add(q)
        }
        out.remove("")
        return out.toList()
    }

    private fun matchEpisode(index: Map<String, File>, keys: List<String>, season: Int, episode: Int): File? {
        val codes = listOf(
            String.format(Locale.ROOT, "s%02de%02d", season, episode),
            String.format(Locale.ROOT, "s%de%d", season, episode),
            String.format(Locale.ROOT, "%dx%02d", season, episode),
        )
        for (key in keys) {
            for (code in codes) index[key + code]?.let { return it }
        }
        // "쇼제목.S01E03.en.srt" — the code is followed by a language or release tag. A tie attaches nothing.
        val cands = index.filterKeys { k -> keys.any { k.startsWith(it) } && codes.any { k.contains(it) } }
        if (cands.isEmpty()) return null
        if (cands.size == 1) return cands.values.first()
        val shortest = cands.keys.minOf { it.length }
        val best = cands.filterKeys { it.length == shortest }
        if (best.size == 1) return best.values.first()
        Log.i(TAG, "AMBIGUOUS episode (${cands.size}개) -> 자동 첨부 안 함")
        return null
    }

    /** EXACT -> PARTIAL (the item's year first, then a year in the key, then the longest key). Tie = null. */
    private fun resolve(index: Map<String, File>, key: String, year: Int?): Pair<File, String>? {
        index[key]?.let { return it to "EXACT" }

        val cands = index.filterKeys { it.contains(key) || key.contains(it) }
        if (cands.isEmpty()) return null
        if (cands.size == 1) return cands.values.first() to "PARTIAL"

        // Prefer a candidate carrying the playing item's year ("The Matrix" vs "...Reloaded").
        if (year != null) {
            val withCtxYear = cands.filterKeys { it.contains(year.toString()) }
            if (withCtxYear.size == 1) return withCtxYear.values.first() to "PARTIAL"
            if (withCtxYear.isNotEmpty()) return pickLongest(withCtxYear)?.let { it to "PARTIAL" }
        }

        val withYear = cands.filterKeys { YEAR.containsMatchIn(it) }
        val pool = if (withYear.isNotEmpty()) withYear else cands
        if (pool.size == 1) return pool.values.first() to "PARTIAL"

        pickLongest(pool)?.let { return it to "PARTIAL" }

        Log.i(TAG, "AMBIGUOUS $key (${pool.size}개) -> 자동 첨부 안 함")
        return null
    }

    private fun pickLongest(pool: Map<String, File>): File? {
        val longest = pool.keys.maxOf { it.length }
        val best = pool.filterKeys { it.length == longest }
        return if (best.size == 1) best.values.first() else null
    }

    /** ASCII punctuation removed, everything else (Korean included) kept, lowercased. */
    private fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s.lowercase(Locale.ROOT)) {
            if (c.code > 127) { sb.append(c); continue }
            if (STRIP.contains(c)) continue
            sb.append(c)
        }
        return sb.toString()
    }
}
