package com.musicgnom.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

internal data class WordCue(val startMs: Long, val range: IntRange)
internal data class LyricLine(val startMs: Long, val text: String,
    val words: List<WordCue> = emptyList(), val endMs: Long = Long.MAX_VALUE,
    val translation: String? = null) {
    fun litWords(ms: Long): Int = if (ms >= endMs) words.size else wordAt(ms) + 1

    fun wordAt(ms: Long): Int {
        if (ms >= endMs) return -1
        val i = words.binarySearchBy(ms) { it.startMs }
        return if (i >= 0) i else -i - 2
    }

    // Interpolate across measured text advances, including any intervening space.
    fun filledWidth(ms: Long, advances: FloatArray): Float {
        if (words.isEmpty() || ms < words.first().startMs) return 0f
        if (ms >= endMs) return advances.last()
        val i = wordAt(ms).coerceAtLeast(0)
        val start = words[i].startMs
        val end = words.getOrNull(i + 1)?.startMs ?: endMs
        val duration = (end - start).coerceAtLeast(1L)
        // Leave the whole phrase lit briefly before the next one replaces it.
        val hold = if (i == words.lastIndex) minOf(90L, duration / 6) else 0L
        val fraction = ((ms - start).toFloat() / (duration - hold)).coerceIn(0f, 1f)
        return advances[i] + (advances[i + 1] - advances[i]) * fraction
    }
}

private const val stamp = """(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?"""
private val timeTag = Regex("\\[$stamp]")
private val wordTime = Regex("<$stamp>")
private val lengthTag = Regex("(?i)\\[length:\\s*$stamp\\s*]")
private val token = Regex("""\S+""")
private val offsetTag = Regex("""(?i)\[offset:\s*([+-]?\d{1,8})\s*]""")

private fun MatchResult.millis(): Long {
    val (minutes, seconds, fraction) = destructured
    return (minutes.toLong() * 60 + seconds.toLong()) * 1000 + fraction.padEnd(3, '0').toLong()
}

private data class RawLine(val body: String, val shift: Long, val translation: String? = null)

internal enum class LyricScript { LATIN, RUSSIAN, OTHER }

internal fun lyricScript(texts: Sequence<String>): LyricScript {
    var latin = 0
    var russian = 0
    var total = 0
    for (text in texts) for (c in text) {
        if (!c.isLetter()) continue
        total++
        when (c) {
            in 'а'..'я', in 'А'..'Я', 'ё', 'Ё' -> russian++
            in 'a'..'z', in 'A'..'Z' -> latin++
        }
    }
    return when {
        total == 0 -> LyricScript.OTHER
        russian * 10 >= total * 7 -> LyricScript.RUSSIAN
        latin * 10 >= total * 7 -> LyricScript.LATIN
        else -> LyricScript.OTHER
    }
}

internal fun List<LyricLine>.script() = lyricScript(asSequence().map { it.text })

internal fun List<LyricLine>.withRussian(russian: List<LyricLine>): List<LyricLine> {
    if (russian.isEmpty() || script() != LyricScript.LATIN || russian.script() != LyricScript.RUSSIAN) return this
    // Match by time, never by row number: translations can omit whole passages.
    val paired = mutableMapOf<Int, LyricLine>()
    for (row in russian) {
        if (row.text.isBlank()) continue
        val before = lineAt(row.startMs)
        val i = (before..before + 1).filter { it in indices }.minByOrNull {
            kotlin.math.abs(this[it].startMs - row.startMs)
        } ?: continue
        val delta = kotlin.math.abs(this[i].startMs - row.startMs)
        if (delta > 750 || this[i].text.isBlank()) continue
        val old = paired[i]
        if (old == null || delta < kotlin.math.abs(this[i].startMs - old.startMs)) paired[i] = row
    }
    return mapIndexed { i, row -> paired[i]?.let { row.copy(translation = it.text) } ?: row }
}

// A short connecting word typically takes less time than a multi-syllable word.
// Only estimate inside gaps; explicit LRC cues always delimit the interval.
private fun vocalUnits(text: String, range: IntRange): Int {
    var vowels = 0
    var latinVowel = false
    for (i in range) {
        val c = text[i].lowercaseChar()
        val latin = c in "aeiouy"
        if ((latin && !latinVowel) || c in "аеёиоуыэюя") vowels++
        latinVowel = latin
    }
    return 1 + vowels.coerceIn(1, 7)
}

private fun RawLine.timed(start: Long, next: Long, scale: Double, typicalUnit: Long): LyricLine {
    val marks = mutableListOf<Pair<Int, Long>>()
    val plain = StringBuilder()
    var cursor = 0
    for (tag in wordTime.findAll(body)) {
        plain.append(body, cursor, tag.range.first)
        marks += plain.length to ((tag.millis() + shift) * scale).roundToLong()
        cursor = tag.range.last + 1
    }
    val text = plain.append(body, cursor, body.length).toString().trimEnd()
    val tokens = token.findAll(text).map { it.range }.toList()
    if (tokens.isEmpty()) return LyricLine(start, "")
    val units = IntArray(tokens.size + 1)
    for (j in tokens.indices) units[j + 1] = units[j] + vocalUnits(text, tokens[j])
    // Keep absolute Enhanced LRC anchors. Interpolate only the gaps between them.
    val anchors = sortedMapOf(0 to start)
    var i = 0
    for ((pos, time) in marks) {
        while (i < tokens.size && tokens[i].last < pos) i++
        if (i < tokens.size && pos > tokens[i].first) continue
        if (time in start..next && (time > anchors.getValue(anchors.lastKey()) || i == 0)) anchors[i] = time
    }
    if (tokens.size !in anchors) {
        val remaining = units.last() - units[anchors.lastKey()]
        val last = anchors.getValue(anchors.lastKey())
        val estimate = (remaining * typicalUnit).coerceAtLeast(1200L)
        anchors[tokens.size] = if (next != Long.MAX_VALUE && next - last <= maxOf(5000L, 2 * estimate))
            next else last + estimate
    }
    val cues = ArrayList<WordCue>(tokens.size)
    for ((a, b) in anchors.entries.zipWithNext()) {
        val count = units[b.key] - units[a.key]
        for (j in a.key until b.key) {
            cues.add(WordCue(a.value + (b.value - a.value) * (units[j] - units[a.key]) / count, tokens[j]))
        }
    }
    return LyricLine(start, text, cues, anchors.getValue(tokens.size), translation)
}

internal fun parseLyrics(text: String, trackMs: Long = 0, sourceMs: Long = 0): List<LyricLine> {
    val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val declared = lengthTag.find(text)?.millis()
    val reference = declared ?: sourceMs
    // Catalogue durations are rounded and editions may have different trailing silence.
    // Ignore small discrepancies and implausible ratios. Playback speed is already
    // reflected in the player's media clock and must not be applied a second time.
    val ratio = if (reference > 0) trackMs.toDouble() / reference else 1.0
    val scale = when {
        declared != null && ratio in .8..1.25 -> ratio
        reference >= 60000 && abs(reference - trackMs) >= 1500 && ratio in .96..1.04 -> ratio
        else -> 1.0
    }
    val rows = sortedMapOf<Long, RawLine>()
    var expandedSize = 0
    for (raw in text.lineSequence()) {
        val line = raw.trim().removePrefix("\uFEFF")
        if (line.length > 1024 || !line.startsWith('[')) continue
        val times = timeTag.findAll(line).take(32).toList()
        if (times.isEmpty()) continue
        val body = line.substring(times.last().range.last + 1).trim()
        val base = times.first().millis()
        expandedSize += body.length * times.size
        if (expandedSize > MAX_LRC_BYTES) return emptyList()
        for (match in times) {
            val ms = match.millis() - offset
            val old = rows[ms]
            if (old != null && body.isEmpty()) continue
            val fresh = RawLine(body, ms - base)
            if (old == null) rows[ms] = fresh else {
                val a = old.body.replace(wordTime, "").trim()
                val b = body.replace(wordTime, "").trim()
                val first = lyricScript(sequenceOf(a))
                val second = lyricScript(sequenceOf(b))
                rows[ms] = when {
                    first == LyricScript.LATIN && second == LyricScript.RUSSIAN -> old.copy(translation = b)
                    second == LyricScript.LATIN && first == LyricScript.RUSSIAN -> fresh.copy(translation = a)
                    else -> fresh
                }
            }
        }
        if (rows.size > 4096) return emptyList()
    }
    val entries = rows.entries.toList()
    val starts = entries.map { (it.key * scale).roundToLong() }
    // Local median resists instrumental gaps and follows changes between verse and chorus.
    val rates = entries.mapIndexed { i, entry ->
        val duration = (starts.getOrNull(i + 1) ?: return@mapIndexed null) - starts[i]
        val plain = entry.value.body.replace(wordTime, "")
        val units = token.findAll(plain).sumOf { vocalUnits(plain, it.range) }
        if (units > 0 && duration in 300L..12000L) (duration / units).coerceIn(100L, 800L) else null
    }
    return entries.mapIndexed { index, (_, row) ->
        val nearby = rates.subList(maxOf(0, index - 4), minOf(rates.size, index + 5)).filterNotNull().sorted()
        val typical = nearby.getOrNull(nearby.size / 2) ?: 350L
        val end = starts.getOrNull(index + 1) ?: trackMs.takeIf { it > 0 && it > starts[index] } ?: Long.MAX_VALUE
        row.timed(starts[index], end, scale, typical)
    }.takeIf { lines -> lines.any { it.text.isNotBlank() } }.orEmpty()
}

internal fun List<LyricLine>.lineAt(positionMs: Long): Int {
    val index = binarySearchBy(positionMs) { it.startMs }
    return if (index >= 0) index else -index - 2
}

internal const val MAX_LRC_BYTES = 256 * 1024

internal fun InputStream.readLyricsText(): String {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(bytes.size() + count <= MAX_LRC_BYTES) { "Файл LRC больше 256 КБ" }
        bytes.write(buffer, 0, count)
    }
    val raw = bytes.toByteArray()
    val utf8 = raw.toString(Charsets.UTF_8)
    return when {
        raw.size >= 2 && (raw[0].toInt() == -1 && raw[1].toInt() == -2 ||
            raw[0].toInt() == -2 && raw[1].toInt() == -1) -> raw.toString(Charsets.UTF_16)
        '\uFFFD' in utf8 -> raw.toString(charset("windows-1251"))
        else -> utf8
    }
}

internal fun lyricsFile(files: File, id: String) =
    File(File(files, "lyrics"), UUID.nameUUIDFromBytes(id.toByteArray()).toString() + ".lrc")

internal fun localLyrics(files: File, song: Song, cached: List<LyricLine> = emptyList()): List<LyricLine> {
    val saved = lyricsFile(files, song.id)
    val source = File(song.path)
    val candidates = mutableListOf(saved)
    if (source.isAbsolute && source.nameWithoutExtension.isNotBlank()) {
        for (ext in listOf("lrc", "LRC")) candidates += File(source.parentFile, source.nameWithoutExtension + "." + ext)
    }
    fun read(file: File): List<LyricLine>? {
        if (!file.isFile || file.length() !in 1..MAX_LRC_BYTES.toLong()) return null
        return runCatching { file.inputStream().use { parseLyrics(it.readLyricsText(), (song.seconds * 1000).toLong()) } }
            .getOrNull()?.takeIf { it.isNotEmpty() }
    }
    val rows = candidates.firstNotNullOfOrNull(::read) ?: cached
    if (rows.isEmpty() || rows.script() != LyricScript.LATIN) return rows
    val translation = read(translationFile(files, song.id))
        ?: (if (source.isAbsolute) read(File(source.parentFile, source.nameWithoutExtension + ".ru.lrc")) else null)
    return rows.withRussian(translation.orEmpty())
}

internal fun translationFile(files: File, id: String) = lyricsFile(files, id).let {
    File(it.parentFile, it.nameWithoutExtension + ".ru.lrc")
}
