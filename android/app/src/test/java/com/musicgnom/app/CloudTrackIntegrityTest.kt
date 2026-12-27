package com.musicgnom.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudTrackIntegrityTest {
    private fun backup() = JSONObject("""
        {
          "track_count": 2, "playlist_count": 1,
          "payload": {
            "version": 2, "settings": {}, "selectedPlaylistId": "mix",
            "tracks": [
              {"importKey": "a", "title": "First", "fileName": "a.mp3", "duration": 120},
              {"importKey": "b", "title": "Second", "fileName": "b.mp3", "duration": 180}
            ],
            "playlists": [{"id": "mix", "name": "Both", "trackKeys": ["a", "b"]}]
          }
        }
    """)

    @Test fun matchingCountsDoNotHideAMissingTrack() {
        val row = backup()
        val tracks = row.getJSONObject("payload").getJSONArray("tracks")
        assertEquals(2, validatedCloudPayload(row).getJSONArray("tracks").length())
        tracks.put(1, JSONObject.NULL)
        assertEquals(row.getInt("track_count"), tracks.length())
        assertThrows(IllegalArgumentException::class.java) { validatedCloudPayload(row) }
    }

    @Test fun numericImportKeyCannotSilentlyReplaceAStringKey() {
        val row = backup()
        row.getJSONObject("payload").getJSONArray("tracks").getJSONObject(1).put("importKey", 7)
        assertThrows(IllegalArgumentException::class.java) { validatedCloudPayload(row) }
    }
}
