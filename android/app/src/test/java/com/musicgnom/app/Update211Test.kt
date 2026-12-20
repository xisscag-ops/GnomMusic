package com.musicgnom.app

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule

class Update211Test {
    @get:Rule val folder = TemporaryFolder()

    @Test fun migratedCoverSurvivesRenameAndSameTitlesStaySeparate() {
        val dir = folder.root
        val old = CoverArtPlugin.coverFile(dir, JSONArray(listOf("a","Песня")).toString(), ".v2.jpg")
        old.parentFile!!.mkdirs()
        old.writeText("cover")
        assertEquals("cover", CoverArtPlugin.trackFile(dir, "a", "Песня").readText())
        assertFalse(old.exists())
        assertEquals("cover", CoverArtPlugin.trackFile(dir, "a", "New").readText())
        assertFalse(CoverArtPlugin.trackFile(dir, "b", "Песня").exists())
    }

    @Test fun equalizerPreservesLegacyLevels() {
        assertArrayEquals(intArrayOf(9,9,5,-1,-2,2,2), EqualizerBands.read(JSONArray("[9,5,-1,-2,2]")))
        val gains = EqualizerBands.read(JSONArray("[-14,2,4,0,1,7,18]"))
        assertArrayEquals(intArrayOf(-12, 2, 4, 0, 1, 7, 12), gains)
        assertEquals(-12f, EqualizerBands.interpolate(30f, gains), .001f)
        assertEquals(7f, EqualizerBands.interpolate(14000f, gains), .001f)
        assertEquals(12f, EqualizerBands.interpolate(18000f, gains), .001f)
    }

    @Test fun emailProviderAndRegistrationErrorsAreDistinct() {
        assertTrue(EmailCode.providerError("email_provider_disabled", "")!!.contains("Вход"))
        assertTrue(EmailCode.providerError("signup_disabled", "")!!.contains("Регистрация"))
        assertTrue(EmailCode.providerError("email_address_not_authorized", "")!!.contains("участникам"))
        assertNull(EmailCode.providerError("otp_expired", "token expired"))
    }

    @Test fun emailRegistrationWithoutPassword() {
        val email = "test@example.com"
        val body = EmailCode.request(email)
        assertTrue(body.getBoolean("create_user"))
        assertFalse(body.has("password"))
        assertTrue(EmailCode.valid("012345"))
        assertTrue(EmailCode.valid("01234567"))
        assertFalse(EmailCode.valid("0123a5"))
        val verify = EmailCode.verify(email, "012345")
        assertEquals("email", verify.getString("type"))
        assertEquals("012345", verify.getString("token"))
    }

    @Test fun selectApkForInstalledSigner() {
        val version = "2.0.12"
        val regular = "GnomMusic-$version.apk"
        val other = "GnomMusic-$version-compat.apk"
        val assets = JSONArray()
        val list = JSONArray().put(json("tag_name" to "v$version", "assets" to assets, "prerelease" to true))
        for (name in listOf(regular, other)) {
            assets.put(json("name" to name, "digest" to "sha256:"+"a".repeat(64), "size" to 123,
                "browser_download_url" to "https://github.com/xisscag-ops/GnomMusic/releases/download/v$version/$name"))
        }
        assertTrue(AppRelease.parseList(list, "2.0.11", true).url.endsWith(other))
        assertTrue(AppRelease.parseList(list, "2.0.11", false).url.endsWith(regular))
        assets.remove(1)
        assertNull(AppRelease.parseList(list, "2.0.11", true))
    }
}
