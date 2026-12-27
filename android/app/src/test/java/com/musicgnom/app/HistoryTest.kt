package com.musicgnom.app

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    @Test fun timeUnitsKeepSecondsAndHoursBeyondOneDay() {
        assertEquals("0 ч 0 мин 59 с", listeningTime(59, true))
        assertEquals("1 ч 0 мин 0 с", listeningTime(3600, true))
        assertEquals("25 ч 5 мин 7 с", listeningTime(90307, true))
        assertEquals("1505 мин 7 с", listeningTime(90307, false))
        assertEquals("1:05", chartTime(3_907_000, true))
        assertEquals("65", chartTime(3_907_000, false))
        assertEquals("0:00", chartTime(0, true))
    }

    @Test fun splitAcrossMidnightAndYear() {
        val zone = ZoneId.of("Europe/Moscow")
        val date = LocalDate.of(2027, 1, 1)
        val end = date.atStartOfDay(zone).toInstant().toEpochMilli() + 12000
        assertEquals(mapOf(date.minusDays(1) to 18000L, date to 12000L), splitDays(end, 30000, zone))
        assertTrue(splitDays(end, 0, zone).isEmpty())
    }

    @Test fun periodsIncludeToday() {
        val today = LocalDate.of(2026, 12, 16)
        assertEquals(today, PeriodChoice.TODAY.start(today))
        assertEquals(today.minusDays(6), PeriodChoice.WEEK.start(today))
        assertEquals(LocalDate.of(2026, 11, 17), PeriodChoice.MONTH.start(today))
        assertNull(PeriodChoice.ALL.start(today))
    }

    @Test fun playerGuideNavigation() {
        val guide = PlayerGuide()
        assertNull(guide.current)
        guide.start(true)
        assertEquals(Hint.FEED, guide.current)
        guide.move(1)
        assertEquals(Hint.RECORD, guide.current)
        guide.move(0)
        assertEquals(Hint.FEED, guide.current)
        guide.move(guide.count)
        assertNull(guide.current)
        assertFalse(guide.automatic)
        guide.start(false, firstLaunch = true)
        assertTrue(guide.automatic)
        assertTrue(guide.emptyLibrary)
        guide.move(1)
        assertEquals(Hint.SEARCH, guide.current)
        guide.move(-1)
        assertNull(guide.current)
        guide.start(true)
        assertFalse(guide.automatic)
    }

    @Test fun expandedArtworkFitsWithoutZoom() {
        for (aspect in listOf(.6f, 1f, 1.8f)) {
            val normal = artworkFrame(300f, 340f, 355f, 620f, aspect, 1f, 0f)
            val full = artworkFrame(355f, 620f, 355f, 620f, aspect, 1f, 1f)
            assertTrue(full.left >= -.01f && full.right <= 355.01f)
            assertTrue(full.top >= 65.99f && full.bottom <= 476.01f)
            assertEquals(normal.height, full.height, .001f)
            assertEquals(aspect * full.height, full.width, 1f)
        }
    }

    @Test fun artworkSizeStaysFixedOnEveryFrameAndReversal() {
        for (aspect in listOf(.55f, 1f, 1.777f)) {
            val full = artworkFrame(993f, 1721f, 993f, 1721f, aspect, 2.625f, 1f)
            for (step in (0..100) + (100 downTo 35) + (35..70) + (70 downTo 0)) {
                val t = step / 100f
                val frame = artworkFrame(849f + (144 * t).toInt(), 987f + (734 * t).toInt(),
                    993f, 1721f, aspect, 2.625f, t)
                assertEquals(full.width, frame.width, .001f)
                assertEquals(full.height, frame.height, .001f)
            }
        }
    }

    @Test fun coversAlwaysHavePositiveSampling() {
        assertEquals(1, thumbnailSample(120, 120))
        assertEquals(1, thumbnailSample(384, 384))
        assertEquals(2, thumbnailSample(640, 480))
        assertEquals(16, thumbnailSample(3024, 4032))
    }

    @Test fun newsShownOnlyOnUpgrade() {
        assertFalse(shouldShowNews(firstLaunch = true, seen = 0, installed = 46))
        assertTrue(shouldShowNews(firstLaunch = false, seen = 0, installed = 46))
        assertFalse(shouldShowNews(false, 46, 46))
        assertTrue(shouldShowNews(false, 46, 47))
        assertTrue(shouldShowNews(false, 46, 50))
        assertFalse(shouldShowNews(false, 50, 46))
    }

    @Test fun termsChangeRequiresNewAcceptance() {
        val accepted = UserTerms.fingerprint("Редакция 1\nТекст")
        assertEquals(accepted, UserTerms.fingerprint("Редакция 1\r\nТекст\r\n"))
        assertNotEquals(accepted, UserTerms.fingerprint("Редакция 1\nИзменённый текст"))
        assertNotEquals(accepted, UserTerms.fingerprint("Редакция 2\nТекст"))
    }

    @Test fun siteNamesDetectedAndStripped() {
        for (text in listOf("muzfo.net", "MUZFO NET", "www.muzmo.ru", "music · su", "mp3party.net", "lightaudio.ru", "lightaudio ru", "LIGHT AUDIO RU", "audmix.net", "AUD MIX NET", "AudM1x\nNet", "Аudmiх NЕТ")) {
            assertTrue(text, CoverPlaceholder.hasSite(text))
        }
        assertFalse(CoverPlaceholder.hasSite("Lisa Ono — Sway It, Hula Girl"))
        assertFalse(cleanCoverTitle("Artist_Song_(muzfo.net).mp3").contains("muzfo"))
        assertEquals("Artist Song", cleanCoverTitle("Artist_Song.mp3"))
        assertEquals("Artist Song", cleanCoverTitle("Artist Song LIGHT AUDIO RU.mp3"))
        assertEquals("Artist Song", cleanCoverTitle("Artist Song AUD MIX NET.mp3"))
        assertFalse(CoverPlaceholder.hasSite("Audio Mix — Network"))
    }
}
