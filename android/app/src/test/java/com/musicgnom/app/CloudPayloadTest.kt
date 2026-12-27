package com.musicgnom.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CloudPayloadTest {
    private fun snapshot() = JSONObject("""{
        "track_count":0,"playlist_count":1,
        "payload":{"version":2,"settings":{},"tracks":[],
            "playlists":[{"id":"p","name":"Travel","trackKeys":["not-on-phone"]}]}
    }""")

    private fun rejects(row: JSONObject) {
        assertThrows(IllegalArgumentException::class.java) { validatedCloudPayload(row) }
    }

    @Test fun incompletePayloadCannotReplaceLocalPlaylists() {
        rejects(snapshot().put("payload", JSONObject()))
        for (field in listOf("version", "settings", "tracks", "playlists")) {
            val row = snapshot()
            row.getJSONObject("payload").remove(field)
            rejects(row)
        }
        rejects(snapshot().put("track_count", 1))
        rejects(snapshot().put("playlist_count", 2))
    }

    @Test fun invalidSecondPlaylistRejectsTheEntireSnapshot() {
        for (bad in listOf("null", "{}", """{"id":"p","name":"Duplicate","trackKeys":[]}""",
            """{"id":"b","name":"B"}""", """{"id":"b","name":"B","trackKeys":[1]}""")) {
            val row = snapshot().put("playlist_count", 2)
            row.getJSONObject("payload").getJSONArray("playlists").put(JSONArray("[$bad]").get(0))
            rejects(row)
        }
    }

    @Test fun acceptsExplicitEmptyListsAndPendingTrackLinks() {
        val row = snapshot()
        val payload = row.getJSONObject("payload")
        assertSame(payload, validatedCloudPayload(row))
        payload.put("playlists", JSONArray())
        assertSame(payload, validatedCloudPayload(row.put("playlist_count", 0)))
    }
}
