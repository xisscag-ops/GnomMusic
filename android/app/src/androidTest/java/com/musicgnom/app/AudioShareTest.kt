package com.musicgnom.app

import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioShareTest {
    @Test fun attachmentKeepsTitleAndArtworkAtEveryRateWithoutChangingSource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File(context.cacheDir, "Private title.wav")
        val rate = 44100
        val bytes = rate * 2 * 2
        val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(bytes)
        }.array()
        source.writeBytes(wav)
        val trackId = java.util.UUID.randomUUID().toString()
        val cover = CoverArtPlugin.customFile(context.filesDir, trackId)
        cover.parentFile!!.mkdirs()
        val image = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        cover.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        image.recycle()
        try {
            for (speed in listOf(0.5, 1.0, 1.25, 1.5)) {
                val file = AudioShareExporter.export(context, source.path, "", speed, trackId, "Тест — Ёж")
                verify(file, 2000 / speed)
                if (speed == 1.0) {
                    val remuxed = AudioShareExporter.export(context, file.path, "", 1.0, "", "")
                    verify(remuxed, 2000.0)
                    remuxed.delete()
                }
                file.delete()
            }
            assertArrayEquals(wav, source.readBytes())
        } finally {
            source.delete()
            cover.delete()
        }
    }

    private fun verify(file: File, expectedMs: Double) {
        assertEquals("Тест — Ёж.m4a", file.name)
        val metadata = MediaMetadataRetriever()
        try {
            metadata.setDataSource(file.path)
            assertEquals("Тест — Ёж", metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            val cover = requireNotNull(metadata.embeddedPicture)
            val art = BitmapFactory.decodeByteArray(cover, 0, cover.size)
            assertEquals(96, art.width)
            assertTrue(android.graphics.Color.blue(art.getPixel(0, 0)) > 240)
            art.recycle()
            val actual = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toDouble()
            assertEquals(expectedMs, actual, 90.0) // Allow AAC priming and final frame padding.
        } finally {
            metadata.release()
        }
    }
}
