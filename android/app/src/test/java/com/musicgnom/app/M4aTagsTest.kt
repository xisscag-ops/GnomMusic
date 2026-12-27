package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class M4aTagsTest {
    @Test fun fastStartTaggingKeepsEveryAudioOffset() {
        val file = File.createTempFile("tags", ".m4a")
        try {
            val movie = byteArrayOf(0, 0, 0, 8, 109, 118, 104, 100)
            val audio = byteArrayOf(8, 16, 24, 32)
            val original = ByteBuffer.allocate(28)
                .putInt(16).put("moov".toByteArray()).put(movie)
                .putInt(12).put("mdat".toByteArray()).put(audio).array()
            file.writeBytes(original)
            M4aTags.write(file, "Тест", "", "", null)
            val result = file.readBytes()
            assertEquals("free", String(result, 4, 4))
            assertArrayEquals(original.copyOfRange(16, 28), result.copyOfRange(16, 28))
            assertEquals("moov", String(result, 32, 4))
            assertEquals(result.size - 28, ByteBuffer.wrap(result).getInt(28))
            assertArrayEquals(movie, result.copyOfRange(36, 44))
        } finally {
            file.delete()
        }
    }

    @Test fun nameCannotChangeTheExportDirectory() {
        val clean = M4aTags.filename("../путь/тест")
        assertFalse(clean.contains("/"))
        assertTrue(clean.endsWith(".m4a"))
        assertTrue(M4aTags.filename("🎵".repeat(90)).toByteArray().size <= 255)
    }
}
