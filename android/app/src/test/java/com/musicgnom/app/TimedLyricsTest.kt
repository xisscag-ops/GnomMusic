package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class TimedLyricsTest {
    @Test fun translationUsesTimeInsteadOfRowNumber() {
        val english = parseLyrics("[00:01]First\n[00:04]Second\n[00:07]Third")
        val russian = parseLyrics("[00:01.20]Первый\n[00:07]Третий")
        assertEquals(listOf("Первый", null, "Третий"), english.withRussian(russian).map { it.translation })
        val both = parseLyrics("[00:01]Тест\n[00:01]Test")
        assertEquals("Test", both.single().text)
        assertEquals("Тест", both.single().translation)
    }

    @Test fun pairedSearchKeepsOriginalAndTranslation() {
        val raw = """[{"artistName":"Artist","trackName":"Test","duration":180,"syncedLyrics":"[00:02]Проверка"},
            {"artistName":"Artist","trackName":"Test","duration":180,"syncedLyrics":"[00:02]Test"}]"""
        val line = matchLyrics(coverQuery("Artist - Test.mp3", 180.0), raw).single()
        assertEquals("Test", line.text)
        assertEquals("Проверка", line.translation)
    }
    @Test fun wordAnchorsFollowOffsetsRepeatsAndSeeks() {
        val rows = parseLyrics("[offset:+100]\n[00:02][00:12]<00:02.30>Тест <00:03.10>два<00:03.90>")
        assertEquals("Тест два", rows.first().text)
        assertEquals(-1, rows.first().wordAt(2199))
        assertEquals(1, rows.first().wordAt(3000))
        assertEquals(0, rows.first().wordAt(2200))
        assertEquals(-1, rows.first().wordAt(3800))
        assertEquals(1, rows.last().wordAt(13000))
        assertEquals("два", rows.last().text.substring(rows.last().words[1].range))
    }

    @Test fun ordinaryLinesSpreadWordsUntilNextTimestamp() {
        val rows = parseLyrics("[00:01]Раз   два\n[00:05]Тест")
        assertEquals(0, rows.first().wordAt(2999))
        assertEquals(1, rows.first().wordAt(3000))
        assertEquals(-1, rows.first().wordAt(5000))
    }

    @Test fun preferRussianOrEnglishWithOriginalAsFallback() {
        val query = coverQuery("Artist - Test.mp3", 180.0)
        val original = """{"artistName":"Artist","trackName":"Test","duration":180,"syncedLyrics":"[00:02]テスト"}"""
        assertEquals("テスト", matchLyrics(query, "[$original]").single().text)
        for (text in listOf("Проверка", "Test")) {
            val second = original.replace("テスト", text).replace("180", "181")
            assertEquals(text, matchLyrics(query, "[$original,$second]").single().text)
        }
    }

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
