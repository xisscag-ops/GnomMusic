package com.musicgnom.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID

internal data class LyricLine(val startMs: Long, val text: String)

private val timeTag = Regex("""\[(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
private val wordTime = Regex("""<\d{1,4}:[0-5]\d(?:[.:]\d{1,3})?>""")
private val offsetTag = Regex("""(?i)\[offset:\s*([+-]?\d{1,8})\s*]""")

internal fun parseLyrics(text: String): List<LyricLine> {
    val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val rows = sortedMapOf<Long, String>()
    for (raw in text.lineSequence()) {
        val line = raw.trim().removePrefix("\uFEFF")
        if (line.length > 1024 || !line.startsWith('[')) continue
        val times = timeTag.findAll(line).take(32).toList()
        if (times.isEmpty()) continue
        val body = line.substring(times.last().range.last + 1).replace(wordTime, "").trim()
        for (match in times) {
            val (minutes, seconds, fraction) = match.destructured
            val ms = (minutes.toLong() * 60 + seconds.toLong()) * 1000 + fraction.padEnd(3, '0').toLong() - offset
            if (body.isNotEmpty() || ms !in rows) rows[ms] = body
        }
        if (rows.size > 4096) return emptyList()
    }
    if (rows.values.none { it.isNotBlank() }) return emptyList()
    return rows.map { LyricLine(it.key, it.value) }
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

internal fun localLyrics(files: File, song: Song): List<LyricLine> {
    val saved = lyricsFile(files, song.id)
    val source = File(song.path)
    val candidates = mutableListOf(saved)
    if (source.isAbsolute && source.nameWithoutExtension.isNotBlank()) {
        for (ext in listOf("lrc", "LRC")) candidates += File(source.parentFile, source.nameWithoutExtension + "." + ext)
    }
    for (file in candidates) {
        if (!file.isFile || file.length() !in 1..MAX_LRC_BYTES.toLong()) continue
        val rows = runCatching { file.inputStream().use { parseLyrics(it.readLyricsText()) } }.getOrNull()
        if (!rows.isNullOrEmpty()) return rows
    }
    return emptyList()
}
