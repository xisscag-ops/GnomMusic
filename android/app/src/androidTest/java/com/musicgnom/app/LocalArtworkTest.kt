package com.musicgnom.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocalArtworkTest {
    @Test fun coverLookupWorksWithAndroidRegexAndProviderJson() = runBlocking {
        val query = coverQuery("01. Лёд_-_Мой_май_(Slowed + Reverb)_[320 kbps]_{lightaudio.ru}.mp3", 180.0)
        assertEquals("лед мой май", query.term)
        val results = searchCovers(query, manual = false) { url ->
            if ("deezer" in url) """{"data":[]}"""
            else """{"results":[{"artistName":"Лед","trackName":"Мой май","artworkUrl100":"https://is1-ssl.mzstatic.com/100x100bb.jpg"}]}"""
        }
        assertEquals("https://is1-ssl.mzstatic.com/600x600bb.jpg", results.options.single().urls.first())
    }

    @Test fun exactSiblingImageIsUsedForLocalTrack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "local-artwork-${UUID.randomUUID()}")
        assertTrue(directory.mkdirs())
        val audio = File(directory, "track.mp3")
        val artwork = File(directory, "track.jpg")
        audio.writeBytes(byteArrayOf(1, 2, 3))
        val source = Bitmap.createBitmap(96, 96, Bitmap.Config.RGB_565)
        source.eraseColor(Color.rgb(35, 92, 161))
        try {
            artwork.outputStream().use { assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            val loaded = CoverArtPlugin.loadLocalArtworkBitmap(context, audio.absolutePath, "", 128)
            assertNotNull(loaded)
            val decoded = requireNotNull(loaded)
            assertTrue(decoded.width <= 128 && decoded.height <= 128)
            decoded.recycle()
        } finally {
            source.recycle()
            audio.delete()
            artwork.delete()
            directory.delete()
        }
    }
}
