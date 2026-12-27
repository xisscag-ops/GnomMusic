package com.musicgnom.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoverBakingTest {
    @Test fun expiredAndLegacyMissesAreRetried() {
        val dir = folder.root
        CoverArtPlugin.markMiss(dir, "id", true)
        val marker = CoverArtPlugin.missFile(dir, "id")
        marker.setLastModified(System.currentTimeMillis() - 86401000L)
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "id", true))
        marker.writeText("1")
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "id", true))
    }

    @Test fun cleanTagsAndPreferExactMatch() {
        assertEquals("Lisa Ono", cleanCoverTitle("Lisa_Ono_320kbps.mp3"))
        val terms = setOf("lisa","ono","sway","girl","live")
        assertTrue(coverScore(terms, terms) > coverScore(terms, terms - "live"))
        assertTrue(coverScore(terms + "extra", terms - "live") > 0)
        assertEquals(0.0, coverScore(terms, setOf("lisa","ono")), 0.0)
    }

    @get:Rule val folder = TemporaryFolder()

    @Test fun bakedCoverHonorsAllowBakedToggleAndClearCachePreservesCustom() {
        val dir = folder.root
        val baked = CoverArtPlugin.coverFile(dir, "track-baked", ".v2.jpg")
        val current = CoverArtPlugin.coverFile(dir, "track-baked", ".v5.jpg")
        baked.parentFile!!.mkdirs()
        baked.writeBytes(ByteArray(2048) { 7 })
        current.writeBytes(ByteArray(1024) { 8 })

        val custom = CoverArtPlugin.customFile(dir, "track-custom")
        custom.writeBytes(ByteArray(1024) { 9 })

        // Baked cover visible only when baking is enabled
        assertEquals(current.absolutePath, CoverArtPlugin.existingCoverFile(dir, "track-baked", "Song A", true)?.absolutePath)
        assertNull(CoverArtPlugin.existingCoverFile(dir, "track-baked", "Song A", false))

        // Custom cover visible even when baking is disabled
        assertEquals(custom.absolutePath, CoverArtPlugin.existingCoverFile(dir, "track-custom", "Song B", true)?.absolutePath)
        assertEquals(custom.absolutePath, CoverArtPlugin.existingCoverFile(dir, "track-custom", "Song B", false)?.absolutePath)

        val stats = CoverArtPlugin.cacheStats(dir)
        assertEquals(2L, stats[0])
        assertEquals(3072L, stats[1])
        assertEquals(1L, stats[2])

        // Clearing automatic cache versions keeps .custom.jpg intact
        val deleted = CoverArtPlugin.clearBakedCache(dir)
        assertEquals(2, deleted)
        assertFalse(baked.exists())
        assertFalse(current.exists())
        assertTrue(custom.exists())
        assertEquals(0L, CoverArtPlugin.cacheStats(dir)[0])
        assertEquals(1L, CoverArtPlugin.cacheStats(dir)[2])
    }

    @Test fun missCacheDistinguishesOfflineAndOnlineChecks() {
        val dir = folder.root
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "t1", false))
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "t1", true))

        // Offline-only miss does not block future online lookup
        CoverArtPlugin.markMiss(dir, "t1", false)
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "t1", false))
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "t1", true))

        // Online miss upgrades marker; subsequent offline mark does not downgrade it
        CoverArtPlugin.markMiss(dir, "t1", true)
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "t1", true))
        CoverArtPlugin.markMiss(dir, "t1", false)
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "t1", true))

        // Clearing misses resets lookup state
        CoverArtPlugin.clearAllMisses(dir)
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "t1", false))
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "t1", true))
    }

    @Test fun legacyMissMarkersDoNotBlockTheVersionedLookup() {
        val dir = folder.root
        val marker = CoverArtPlugin.missFile(dir, "legacy")
        marker.parentFile!!.mkdirs()
        marker.writeText("Y")
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "legacy", false))
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "legacy", true))

        CoverArtPlugin.markMiss(dir, "legacy", false)
        assertEquals("2:N", marker.readText())
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "legacy", false))
        assertFalse(CoverArtPlugin.isKnownMiss(dir, "legacy", true))

        CoverArtPlugin.markMiss(dir, "legacy", true)
        assertEquals("2:Y", marker.readText())
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "legacy", false))
        assertTrue(CoverArtPlugin.isKnownMiss(dir, "legacy", true))
        CoverArtPlugin.markMiss(dir, "legacy", false)
        assertEquals("2:Y", marker.readText())
    }

    @Test fun deleteTrackCoversRemovesAllVariants() {
        val dir = folder.root
        val f1 = CoverArtPlugin.customFile(dir, "del")
        val f2 = CoverArtPlugin.coverFile(dir, "del", ".v2.jpg")
        val f3 = CoverArtPlugin.missFile(dir, "del")
        f1.parentFile!!.mkdirs()
        f1.writeText("c")
        f2.writeText("b")
        f3.writeText("1")

        CoverArtPlugin.deleteTrackCovers(dir, "del")
        assertFalse(f1.exists())
        assertFalse(f2.exists())
        assertFalse(f3.exists())
    }
}
