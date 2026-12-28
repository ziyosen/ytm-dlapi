package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkParserTest {
    @Test fun singleSong() {
        assertEquals(LinkTarget.Video("dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc"))
        assertEquals(LinkTarget.Video("dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("youtu.be/dQw4w9WgXcQ?t=3"))
    }
    @Test fun playlistAndMix() {
        assertEquals(LinkTarget.Playlist("PL1234567890abcdef"),
            YouTubeLinkParser.parse("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertEquals(LinkTarget.Playlist("RDdQw4w9WgXcQ", "dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ"))
    }
    @Test fun albumAndRejects() {
        assertEquals(LinkTarget.Album("MPREb_1234567890"),
            YouTubeLinkParser.parse("https://music.youtube.com/browse/MPREb_1234567890"))
        assertNull(YouTubeLinkParser.parse("hindia secukupnya"))
        assertNull(YouTubeLinkParser.parse("https://evil.example/watch?v=dQw4w9WgXcQ"))
    }
}
