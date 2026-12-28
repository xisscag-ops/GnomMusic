package com.musicgnom.app

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*
import org.tensorflow.lite.Interpreter

private const val RATE = 16000
private const val WINDOW = 15600
private const val STEP = 4000

// Each YAMNet window spans 975 ms. Require quiet vocal scores around the cue,
// followed by multiple consistent detections. Never advance an existing cue.
internal fun vocalDelay(scores: List<Float>, windowStartMs: Long, cueMs: Long): Int {
    for (i in 0 until scores.lastIndex) {
        if (scores[i] < .16f || scores[i + 1] < .16f) continue
        val offset = windowStartMs + i * 250L + 500L - cueMs
        if (i < 2 || offset !in 750L..9000L || scores.take(i - 1).any { it >= .1f }) return 0
        if (maxOf(scores[i], scores[i+1]) < .30f) return 0
        return offset.toInt()
    }
    return 0
}

// Changes in vocal confidence after a pause are stronger evidence than volume.
// Matching is limited to the neighbourhood of this cue, never the adjacent verse.
internal fun lineCorrection(scores: List<Float>, start: Long, cue: Long): Int {
    var best = Long.MAX_VALUE
    for (i in 2 until scores.lastIndex) {
        if (scores[i-2] >= .10f || scores[i-1] >= .16f ||
            minOf(scores[i], scores[i+1]) < .16f || maxOf(scores[i], scores[i+1]) < .30f) continue
        val delta = start + i * 250L + 500L - cue
        if (kotlin.math.abs(delta) < kotlin.math.abs(best)) best = delta
    }
    return if (kotlin.math.abs(best) in 250L..2000L) best.toInt() else 0
}

internal fun alignLines(rows: List<LyricLine>, offsets: Map<Int, Int>): List<LyricLine> {
    if (offsets.isEmpty()) return rows
    val times = rows.mapIndexed { i, row ->
        val prev = rows.getOrNull(i - 1)?.startMs
        val next = rows.getOrNull(i + 1)?.startMs
        val early = if (prev == null) 2000L else (row.startMs - prev) * 2 / 5
        val late = if (next == null) 2000L else (next - row.startMs) * 2 / 5
        row.startMs + (offsets[i] ?: 0).toLong().coerceIn(-early, late)
    }
    return rows.mapIndexed { i, row ->
        val start = times[i]
        val next = times.getOrNull(i + 1) ?: Long.MAX_VALUE
        if (row.words.isEmpty()) return@mapIndexed row
        val end = if (rows.getOrNull(i + 1)?.startMs == row.endMs) next
            else minOf(next, row.endMs + (start - row.startMs))
        if (start == row.startMs && end == row.endMs) return@mapIndexed row
        val duration = (row.endMs - row.startMs).coerceAtLeast(1L)
        row.copy(startMs = start, endMs = end, words = row.words.map {
            it.copy(startMs = start + (it.startMs - row.startMs) * (end - start) / duration)
        })
    }
}

internal class VocalStart {
    private data class Key(val song: Song, val cue: Long, val intro: Boolean)
    private val cache = android.util.LruCache<Key, Int>(1024)
    private val worker = Dispatchers.IO.limitedParallelism(1)

    suspend fun follow(context: Context, song: Song, rows: List<LyricLine>,
        position: () -> Long, update: (Int, List<LyricLine>) -> Unit) {
        val first = rows.indexOfFirst { it.words.isNotEmpty() }
        if (first < 0) return
        val app = context.applicationContext
        withContext(worker) {
            var detector: Interpreter? = null
            val input = ByteBuffer.allocateDirect(WINDOW * 4).order(ByteOrder.nativeOrder())
            val output = Array(1) { FloatArray(521) }
            val offsets = mutableMapOf<Int, Int>()
            suspend fun measure(cue: Long, intro: Boolean): Int {
                val key = Key(song, cue, intro)
                cache.get(key)?.let { return it }
                val start = (cue - if (intro) 1500L else 3250L).coerceAtLeast(0)
                val audio = decodeIntro(app, song, start, cue + if (intro) 10250L else 3000L)
                if (audio.size < WINDOW) return 0
                val scores = ArrayList<Float>()
                if (audio.any { kotlin.math.abs(it) > .001f }) {
                    val engine = detector ?: run {
                        val bytes = app.resources.openRawResource(R.raw.yamnet).use { it.readBytes() }
                        val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
                        model.put(bytes).rewind()
                        Interpreter(model, Interpreter.Options().setNumThreads(1)).also { detector = it }
                    }
                    val samples = input.asFloatBuffer()
                    for (i in 0..audio.size - WINDOW step STEP) {
                        currentCoroutineContext().ensureActive()
                        samples.clear()
                        samples.put(audio, i, WINDOW)
                        input.rewind()
                        engine.run(input, output)
                        val s = output[0]
                        val voice = maxOf(s[24], s[25], s[27], s[29], s[30], s[31], s[0] * .6f)
                        scores.add(voice)
                        if (intro && scores.size >= 2 && voice >= .16f && scores[scores.lastIndex - 1] >= .16f) break
                    }
                }
                val result = if (intro) vocalDelay(scores, start, cue) else lineCorrection(scores, start, cue)
                cache.put(key, result)
                return result
            }
            try {
                val cue = rows[first].words.first().startMs.coerceAtLeast(0)
                // A later phrase must not be mistaken for a delayed introduction.
                val following = rows.drop(first + 1).firstOrNull { it.words.isNotEmpty() }?.startMs
                val base = measure(cue, true).takeIf { following == null || cue + it < following - 500L } ?: 0
                val done = BooleanArray(rows.size)
                if (base != 0) done[first] = true
                withContext(Dispatchers.Main) { update(base, rows) }
                // Follow seeking and only precompute upcoming lines while karaoke is visible.
                while (isActive) {
                    val now = withContext(Dispatchers.Main) { position() } - base
                    val from = rows.lineAt(now).coerceAtLeast(first)
                    val i = (from..rows.lastIndex).firstOrNull {
                        !done[it] && rows[it].words.isNotEmpty()
                    }
                    if (i == null) {
                        if (rows.indices.none { !done[it] && rows[it].words.isNotEmpty() }) break
                        delay(750)
                        continue
                    }
                    val at = rows[i].words.first().startMs
                    if (at > now + 15000) {
                        delay(750)
                        continue
                    }
                    done[i] = true
                    val delta = measure((at + base).coerceAtLeast(0), false)
                    if (delta != 0) {
                        offsets[i] = delta
                        val revised = alignLines(rows, offsets)
                        withContext(Dispatchers.Main) {
                            // Never rewind a phrase that has already started playing.
                            if (position() - base < minOf(rows[i].startMs, revised[i].startMs) || position() == 0L)
                                update(base, revised)
                            else offsets.remove(i)
                        }
                    }
                    delay(40)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Inaccessible or unsupported media keeps the original LRC timing.
            } catch (_: LinkageError) {
                // The device cannot run the local model.
            } finally {
                detector?.close()
            }
        }
    }
}

// Decode a small interval independently of playback, using source timestamps so
// seeking to a preceding sync frame does not move the estimated onset.
private suspend fun decodeIntro(context: Context, song: Song, start: Long, end: Long): FloatArray {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    val pcm = FloatArray(((end - start) * 16).toInt())
    var written = 0
    try {
        if (File(song.path).isFile) extractor.setDataSource(song.path)
        else {
            val uri = Uri.parse(song.uri)
            require(uri.scheme == "content")
            extractor.setDataSource(context, uri, null)
        }
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        if (start > 0) extractor.seekTo(start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        var rate = 0
        var channels = 0
        fun configure(f: MediaFormat) {
            rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            require(rate in 8000..192000 && channels in 1..8)
            require(!f.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
        }
        configure(format)
        fun append(buffer: ByteBuffer, ptsUs: Long) {
            val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            val frames = shorts.remaining() / channels
            val base = (ptsUs - start * 1000) * RATE / 1000000.0
            val first = maxOf(written, kotlin.math.ceil(base).toInt())
            val limit = minOf(pcm.size, kotlin.math.ceil(base + frames.toDouble() * RATE / rate).toInt())
            for (i in first until limit) {
                val frame = ((i - base) * rate / RATE).toInt().coerceIn(0, frames - 1)
                var sample = 0
                for (ch in 0 until channels) sample += shorts.get(frame * channels + ch)
                pcm[i] = sample / (32768f * channels)
            }
            written = maxOf(written, limit)
        }
        val deadline = SystemClock.elapsedRealtime() + 5000
        if (mime == "audio/raw") {
            val raw = ByteBuffer.allocateDirect(512 * 1024)
            while (written < pcm.size && SystemClock.elapsedRealtime() < deadline) {
                currentCoroutineContext().ensureActive()
                raw.clear()
                val count = extractor.readSampleData(raw, 0)
                if (count < 0) break
                raw.position(0).limit(count)
                append(raw, extractor.sampleTime)
                if (!extractor.advance()) break
            }
        } else {
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var eos = false
            while (written < pcm.size && SystemClock.elapsedRealtime() < deadline) {
                currentCoroutineContext().ensureActive()
                val slot = if (eos) -1 else codec.dequeueInputBuffer(2000)
                if (slot >= 0) {
                    val pts = extractor.sampleTime
                    val count = if (pts < 0 || pts > end * 1000) -1
                        else extractor.readSampleData(requireNotNull(codec.getInputBuffer(slot)), 0)
                    eos = count < 0
                    codec.queueInputBuffer(slot, 0, count.coerceAtLeast(0), pts.coerceAtLeast(0),
                        if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!eos) extractor.advance()
                }
                val out = codec.dequeueOutputBuffer(info, 2000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) configure(codec.outputFormat)
                if (out >= 0) {
                    if (info.size > 0) append(requireNotNull(codec.getOutputBuffer(out)), info.presentationTimeUs)
                    codec.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
        return pcm.copyOf(written)
    } finally {
        try { decoder?.release() } finally { extractor.release() }
    }
}
