package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class TimedLyricsTest {
    @Test fun onlineMatchRequiresTimingCreditAndDuration() {
        val query = coverQuery("Артист - Проверка.mp3", 180.0)
        val raw = """[{"artistName":"Артист","trackName":"Проверка","duration":181,"syncedLyrics":"[00:02]A"}]"""
        assertEquals(2000L, matchLyrics(query, raw).single().startMs)
        assertTrue(matchLyrics(query, raw.replace("181", "199")).isEmpty())
        assertTrue(matchLyrics(query, raw.replace("Артист", "Другой")).isEmpty())
        assertTrue(matchLyrics(query, raw.replace("syncedLyrics", "plainLyrics")).isEmpty())
    }

    @Test fun ambiguousSearchDoesNotSelectANameSake() {
        val raw = """[{"artistName":"One","trackName":"Test","duration":120,"syncedLyrics":"[00:02]A"},
            {"artistName":"Two","trackName":"Test","duration":120,"syncedLyrics":"[00:02]B"}]"""
        assertTrue(matchLyrics(coverQuery("Test", 120.0), raw).isEmpty())
    }
    @Test fun resolvesRepeatedAndOutOfOrderLinesWhenSeekingEitherWay() {
        val lyrics = parseLyrics("\uFEFF[00:04.25][00:01.5]A\n[00:02.500]<00:02.51>B\n[00:03]\n[offset:+200]")
        assertEquals(listOf(1300L, 2300L, 2800L, 4050L), lyrics.map { it.startMs })
        assertEquals(listOf("A", "B", "", "A"), lyrics.map { it.text })
        assertEquals(-1, lyrics.lineAt(1299))
        assertEquals(0, lyrics.lineAt(1300))
        assertEquals(3, lyrics.lineAt(9000))
        assertEquals(1, lyrics.lineAt(2500))
        assertEquals(2, lyrics.lineAt(2800))
    }

    @Test fun rejectsUntimedMetadataAndOversizedInput() {
        assertTrue(parseLyrics("[ar:Artist]\n[00:99.1]Invalid\n[01:23.00]").isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            ByteArrayInputStream(ByteArray(256 * 1024 + 1)).readLyricsText()
        }
    }

    @Test fun usesLocalCopyBeforeSiblingAndSupportsCyrillic() {
        val dir = Files.createTempDirectory("gnom-lyrics").toFile()
        val song = Song("one/тест", "key", "Test", dir.resolve("demo.mp3").path, "", 60.0)
        val sibling = dir.resolve("demo.lrc")
        val chosen = lyricsFile(dir, song.id)
        try {
            sibling.writeText("[00:05]Тест", charset("windows-1251"))
            assertEquals("Тест", localLyrics(dir, song).single().text)
            chosen.parentFile!!.mkdirs()
            chosen.writeText("[00:01]Выбор")
            assertEquals("Выбор", localLyrics(dir, song).single().text)
            chosen.delete()
            assertTrue(sibling.exists())
        } finally {
            chosen.delete()
            chosen.parentFile!!.delete()
            sibling.delete()
            dir.delete()
        }
    }
}
