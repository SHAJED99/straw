package io.github.shajed99.straw.pipeline

import io.github.shajed99.straw.bridge.media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtInfoTest {
    @Test fun parsesVideoIgnoringUnknownKeysAndNulls() {
        val info = YtInfo.parse("""
            {"id":"abc","title":"T","duration":12.5,"extractor_key":"Youtube","unknown":{"a":1},
             "height":null,"formats":[{"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2",
             "abr":129.5,"filesize":null,"height":null,"language_preference":10,"audio_channels":2,"extra":[1]}],
             "subtitles":{"en":[{"ext":"vtt","name":"English"}]},"_has_drm":null}
        """.trimIndent())
        assertEquals("abc", info.id)
        assertEquals(12.5, info.duration!!, 0.0)
        assertEquals("mp4a.40.2", info.formats.single().acodec)
        assertEquals(10, info.formats.single().languagePreference)
        assertNull(info.hasDrm)
        assertFalse(info.isPlaylist)
        assertEquals("English", info.subtitles.getValue("en").single().name)
    }

    @Test fun parsesFlatPlaylist() {
        val info = YtInfo.parse("""
            {"_type":"playlist","id":"PL1","title":"List","extractor_key":"YoutubeTab","playlist_count":120,
             "entries":[{"url":"https://x/1","id":"1","title":"One","availability":"public","ie_key":"Youtube"},
                        {"url":"https://x/2","id":"2","title":"Two","availability":"private"}]}
        """.trimIndent())
        assertTrue(info.isPlaylist)
        assertEquals(120, info.playlistCount)
        assertEquals(listOf("public", "private"), info.entries!!.map { it.availability })
    }

    /** The title becomes a file name; an address may hold a key. */
    @Test fun aVideoWithoutATitleIsCalledByItsSite() {
        val url = "https://videos.example.org/v?key=abc"
        for (title in listOf(null, " ")) assertEquals("videos.example.org", YtInfo(type = "playlist", id = "1", title = title).media(url, "t", false).title)
        assertEquals("Clip", YtInfo(type = "playlist", id = "1", title = "Clip").media(url, "t", false).title)
    }
}
