package com.musicgnom.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs

private val noise = Regex("""(?i)\.(?:mp3|flac|m4a|ogg|opus|wav|aac|wma|aiff)\b|\b(?:96|128|160|192|224|256|320)\s*(?:kbps|kbit/s|кбит/с)\b|\b(?:official\s+(?:music\s+)?(?:video|audio)|lyrics? video)\b""")
private val edits = Regex("""(?i)\b(?:slowed(?:\s*(?:\+|&|and)?\s*reverb)?|sped\s*up|nightcore|bass\s*boosted)\s*$""")
private val emptyBrackets = Regex("""\(\s*\)|\[\s*\]|\{\s*\}""")
private val leadingNumber = Regex("""^(?:\d{1,2}\s*[.)]\s*|0\d\s+)(?=\S)""")
private val breaks = Regex("""[^\p{L}\p{N}]+""")
private val latinMarks = Regex("""(?<=[a-z])\p{M}+""")
private val spaces = Regex("""\s+""")
private val feat = Regex("""(?i)\s*[(\[]?\b(?:ft|feat|featuring)\.?\s+.*""")
private val splitArtist = Regex("""\s+[-–—]\s+""")
private val collaborators = Regex("""(?i),\s*|\s+(?:&|x|и)\s+""")
private val invalidTags = setOf("unknown", "unknown artist", "unknown album", "неизвестный исполнитель", "неизвестен", "various artists")
private val versions = setOf("караоке", "кавер", "ремикс", "tribute", "karaoke", "cover", "instrumental", "live", "remix", "acoustic")

internal fun cleanCoverTitle(title: String): String = CoverPlaceholder.stripDomains(title.take(300).replace('_', ' '))
    .replace(noise, " ").replace(emptyBrackets, " ").replace(spaces, " ").trim()
    .replace(leadingNumber, "").trim(' ', '-', '–', '—')

private fun String.folded() = Normalizer.normalize(lowercase().replace('ё', 'е'), Normalizer.Form.NFD)
    .replace(latinMarks, "").let { Normalizer.normalize(it, Normalizer.Form.NFC) }
    .replace(breaks, " ").trim()

private fun String.mainCredit() = replace(feat, "").trim().ifBlank { this }
private fun String.words() = split(' ').filter(String::isNotBlank).toSet()
private fun String.tag() = cleanCoverTitle(this).takeUnless { it.folded() in invalidTags }.orEmpty()

internal fun coverScore(words: Set<String>, candidate: Set<String>): Double {
    val common = candidate.intersect(words).size
    if (common == 0 || (common == 1 && words.size > 1)) return 0.0
    if (common < words.size * 0.8 && (common < words.size * 0.65 || common < 3 || common < candidate.size * 0.8)) return 0.0
    return 2.0 * common / (words.size + candidate.size)
}

internal data class CoverQuery(val artist: String, val title: String, val album: String, val seconds: Double) {
    val text = listOf(artist, title).filter(String::isNotBlank).joinToString(" - ")
    val artistName = artist.mainCredit().folded()
    val trackName = title.trackName()
    val term = "$artistName $trackName".trim()
}

private fun String.trackName() = mainCredit().folded().let { it.replace(edits, "").trim().ifBlank { it } }

// Only artist and title are sent. Album and duration break ties on the device.
internal fun coverQuery(display: String, seconds: Double, tags: Array<String> = emptyArray()): CoverQuery {
    val name = cleanCoverTitle(display)
    val artist = tags.getOrNull(0)?.tag().orEmpty()
    val title = tags.getOrNull(1)?.tag().orEmpty()
    val album = tags.getOrNull(2)?.tag().orEmpty()
    val parts = name.split(splitArtist, limit = 2)
    if (parts.size == 2 && parts[0].tag().isNotBlank() && parts[1].tag().isNotBlank()) {
        return CoverQuery(parts[0], parts[1].removePrefix(parts[0] + " - "), album, seconds)
    }
    if (artist.isNotEmpty() && title.isNotEmpty()) {
        val track = title.removePrefix("$artist - ").trim()
        return CoverQuery(artist, track, album, seconds)
    }
    val track = title.ifBlank { parts.last() }
    return if (artist.isNotBlank() && !track.folded().startsWith(artist.folded() + " ")) {
        CoverQuery(artist, track, album, seconds)
    } else CoverQuery("", track, album, seconds)
}

internal data class CoverOption(
    val artist: String, val title: String, val album: String, val seconds: Double, val urls: List<String>,
)

internal data class CoverResults(val options: List<CoverOption>, val complete: Boolean)

private fun String.isCoverUrl(): Boolean {
    val url = toHttpUrlOrNull() ?: return false
    return url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
        (url.host.endsWith(".dzcdn.net") || url.host.endsWith(".mzstatic.com"))
}

private fun parseCovers(json: String, deezer: Boolean): List<CoverOption> {
    val rows = JSONObject(json).getJSONArray(if (deezer) "data" else "results").rows()
    return rows.mapNotNull { item ->
        val album = item.optJSONObject("album")
        val urls = if (deezer) {
            listOf("cover_big", "cover_xl", "cover_medium").map { album?.text(it).orEmpty() }
        } else {
            val art = item.text("artworkUrl100")
            listOf(art.replace("100x100", "600x600"), art)
        }.distinct().filter { it.isCoverUrl() }
        val title = item.text(if (deezer) "title" else "trackName")
        if (urls.isEmpty() || title.isBlank()) return@mapNotNull null
        if (deezer) CoverOption(item.optJSONObject("artist")?.text("name").orEmpty(), title,
            album?.text("title").orEmpty(), item.optDouble("duration", 0.0), urls)
        else CoverOption(item.text("artistName"), title, item.text("collectionName"),
            item.optDouble("trackTimeMillis", 0.0) / 1000, urls)
    }
}

private data class RankedCover(val option: CoverOption, val score: Double, val reliable: Boolean, val titleOnly: Boolean)

private fun CoverQuery.rank(option: CoverOption): RankedCover {
    val candidateArtist = option.artist.mainCredit().folded()
    val candidateTitle = option.title.trackName()
    val candidate = "$candidateArtist $candidateTitle".trim()
    val exactTitle = term == candidateTitle
    val hasArtist = artistName.isNotBlank()
    val artistAgrees = if (hasArtist) {
        artistName == candidateArtist || artist.mainCredit().split(collaborators, 2).first().folded() == candidateArtist
    } else candidateArtist.isNotBlank() && term.startsWith("$candidateArtist ")
    val titleOnly = !hasArtist && exactTitle
    val albumAgrees = album.isNotBlank() && album.folded() == option.album.folded()
    val delta = if (seconds > 0 && option.seconds > 0) abs(seconds - option.seconds) else null
    val unwanted = (candidate.words() - term.words()).any { it in versions }
    val similarity = coverScore(term.words(), candidate.words())
    val exact = term == candidate && artistAgrees
    val matchingTitle = hasArtist && trackName == candidateTitle
    val reliable = candidateArtist.isNotBlank() && candidateTitle.isNotBlank() && !unwanted && (exact ||
        artistAgrees && matchingTitle ||
        titleOnly && (albumAgrees || (delta != null && delta <= 3)))
    val score = similarity + (if (exact) 1.0 else if (titleOnly) 0.6 else 0.0) +
        (if (albumAgrees) 0.45 else 0.0) + (if (artistAgrees) 0.25 else 0.0) +
        (if (delta == null) 0.0 else if (delta <= 3) 0.18 else if (delta > 15) -0.15 else 0.0) -
        (if (unwanted) 1.0 else 0.0)
    return RankedCover(option, score, reliable, titleOnly && !albumAgrees)
}

internal suspend fun searchCovers(
    query: CoverQuery, manual: Boolean, get: suspend (String) -> String,
): CoverResults {
    if (query.term.length < 2) return CoverResults(emptyList(), true)
    val q = URLEncoder.encode(query.term, "UTF-8")
    suspend fun catalog(region: String): List<RankedCover>? {
        currentCoroutineContext().ensureActive()
        val deezer = region == "deezer"
        val url = if (deezer) "https://api.deezer.com/search?q=$q&limit=12"
            else "https://itunes.apple.com/search?term=$q&country=$region&entity=song&limit=12"
        return try {
            parseCovers(get(url), deezer).map { query.rank(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    val (deezer, apple) = coroutineScope {
        val first = async { catalog("deezer") }
        val second = async { catalog("RU") }
        first.await() to second.await()
    }
    val ranked = (deezer.orEmpty() + apple.orEmpty()).toMutableList()
    var complete = deezer != null && apple != null
    // US is a fallback for tracks missing in the regional catalog.
    if (ranked.none { it.reliable }) {
        val extra = catalog("US")
        if (extra != null) ranked += extra else complete = false
    }
    val eligible = ranked.filter { manual || it.reliable }
    val ambiguous = !manual && eligible.map { it.option.artist.folded() }.distinct().size > 1
    val choices = eligible.filterNot { ambiguous && it.titleOnly }
        .sortedByDescending { it.score }.distinctBy { it.option.urls.first() }.map { it.option }
    return CoverResults(choices.take(if (manual) 8 else 4), complete)
}

// Give another release/provider a chance before trying smaller copies of the same image.
internal suspend fun <T : Any> List<CoverOption>.firstUsable(load: suspend (String) -> T?): T? {
    val urls = flatMap { it.urls.take(1) } + flatMap { it.urls.drop(1) }
    for (url in urls.distinct().take(6)) {
        currentCoroutineContext().ensureActive()
        load(url)?.let { return it }
    }
    return null
}
