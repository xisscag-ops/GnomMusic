package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files

class TimedLyricsTest {
    @Test fun noHighlightAndLegacySettingsSurviveUpgrade() {
        val settings = org.json.JSONObject()
        assertEquals(LyricHighlight.WORD, settings.lyricHighlight())
        settings.put("karaokeByWord", false)
        assertEquals(LyricHighlight.FILL, settings.lyricHighlight())
        settings.put("lyricHighlight", "OFF")
        assertEquals(LyricHighlight.OFF, org.json.JSONObject(settings.toString()).lyricHighlight())
    }

    @Test fun alignBothDirectionsAfterEarlierVocalsAndIgnoreContinuousSinging() {
        val scores = listOf(.6f, .7f, .01f, .01f, .01f, .44f, .5f)
        assertEquals(-750, lineCorrection(scores, 0, 2500))
        assertEquals(750, lineCorrection(scores, 0, 1000))
        assertEquals(0, lineCorrection(List(18) { .5f }, 0, 2500))
        assertEquals(0, lineCorrection(scores, 0, 5000))
        assertEquals(0, lineCorrection(scores.dropLast(1), 0, 2500))
    }

    @Test fun neighboringCuesRemainOrderedAndWordTimingFollowsPhrase() {
        val rows = parseLyrics("[00:01]First\n[00:04]One <00:05>two\n[00:06]Three\n[00:10]Four")
        val adjusted = alignLines(rows, mapOf(1 to 1900, 2 to -1700))
        assertEquals(listOf(1000L, 4800L, 5200L, 10000L), adjusted.map { it.startMs })
        assertEquals(5000L, adjusted[1].words[1].startMs)
        assertEquals(2, adjusted.lineAt(5200))
        assertEquals(1, adjusted.lineAt(5100))
        assertEquals(4000L, rows[1].startMs)
    }

    @Test fun wordsStayLitUntilTheLineChangesAndSeekBackwards() {
        val line = parseLyrics("[00:00]<00:00.50>First <00:01.50>second<00:02.50>").single()
        assertEquals(0, line.litWords(499))
        assertEquals(1, line.litWords(500))
        assertEquals(2, line.litWords(1500))
        assertEquals(2, line.litWords(3100))
        assertEquals(1, line.litWords(1000))
    }

    @Test fun onlyDelayOnSustainedLateVocals() {
        val quiet = List(12) { .01f }
        assertEquals(2000, vocalDelay(quiet + listOf(.25f, .42f), 500, 2000))
        assertEquals(0, vocalDelay(quiet + listOf(.6f, .02f), 500, 2000))
        assertEquals(0, vocalDelay(quiet + listOf(.2f, .21f), 500, 2000))
        assertEquals(0, vocalDelay(listOf(.6f, .7f) + quiet, 500, 2000))
        assertEquals(0, vocalDelay(quiet, 0, 0))
    }
    @Test fun fillIsContinuousAtWordEdgesAndStaysLit() {
        val line = parseLyrics("[00:00]<00:00.50>Test <00:01.50>two<00:02.50>").single()
        val widths = floatArrayOf(0f, 60f, 110f)
        assertEquals(0f, line.filledWidth(499, widths), .001f)
        assertEquals(30f, line.filledWidth(1000, widths), .001f)
        assertEquals(60f, line.filledWidth(1500, widths), .001f)
        assertTrue(line.filledWidth(1700, widths) in 60f..90f)
        assertEquals(110f, line.filledWidth(2490, widths), .001f)
        assertEquals(110f, line.filledWidth(8000, widths), .001f)
        assertEquals(15f, line.filledWidth(750, widths), .001f)
    }

    @Test fun explicitDurationCompensatesForDriftInBothDirections() {
        val lrc = "[length:03:00]\n[01:00]Тест <01:01>два<01:02>\n[02:00]Три"
        val slow = parseLyrics(lrc, trackMs = 198000)
        assertEquals(66000L, slow.first().startMs)
        assertEquals(67100L, slow.first().words[1].startMs)
        assertEquals(132000L, slow.last().startMs)
        assertEquals(108000L, parseLyrics(lrc, trackMs = 162000).last().startMs)
        assertEquals(120000L, parseLyrics(lrc, trackMs = 240000).last().startMs)
        assertEquals(122000L, parseLyrics("[02:00]Тест", trackMs = 183000, sourceMs = 180000).single().startMs)
    }

    @Test fun ordinaryLinesFollowLocalPaceAndRespectBreaks() {
        val rows = parseLyrics("[00:00]Я проверяю\n[00:03]Проба\n[00:05]Два\n[00:30]Три")
        assertTrue(rows.first().words[1].startMs in 1L..1499L)
        assertTrue(rows[2].endMs in 5500L..9000L)
        assertTrue(rows.last().endMs > rows.last().startMs)
        val negative = parseLyrics("[offset:+200]\n[00:00]Раз").single()
        assertTrue(negative.endMs in 1L..3000L)
    }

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
