package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLinkParserTest {
    @Test fun singleSong() {
        assertEquals(LinkTarget.Video("dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc"))
        assertEquals(LinkTarget.Video("dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("youtu.be/dQw4w9WgXcQ?t=3"))
    }
    @Test fun playlistAndMix() {
        assertEquals(LinkTarget.Playlist("PL1234567890abcdef", null, true),
            YouTubeLinkParser.parse("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertEquals(LinkTarget.Playlist("RDdQw4w9WgXcQ", "dQw4w9WgXcQ"),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ"))
        // Bos's Mix link shape: playlist?list=RD<seed> with no v= param.
        assertEquals(LinkTarget.Playlist("RDJsg6pqgEChY", null, true),
            YouTubeLinkParser.parse("https://youtube.com/playlist?list=RDJsg6pqgEChY&playnext=1&si=abc"))
    }
    @Test fun youtubeMainMixLink() {
        val t = YouTubeLinkParser.parse(
            "https://youtube.com/playlist?list=RDJsg6pqgEChY&playnext=1&si=YqUPuh6h-L1tCHRm")
            as LinkTarget.Playlist
        assertEquals("RDJsg6pqgEChY", t.playlistId)
        assertTrue(t.fromYouTubeMain)
    }
    @Test fun musicMixLinkStaysYtm() {
        val t = YouTubeLinkParser.parse(
            "https://music.youtube.com/watch?v=Jsg6pqgEChY&list=RDJsg6pqgEChY")
            as LinkTarget.Playlist
        assertFalse(t.fromYouTubeMain)
    }
    @Test fun bosMixShareLinkWithSiAndPlaynext() {
        // Bos build 54: watch link carrying list=RD.. plus share params
        // playnext=1 and si= must resolve to the Mix, not fail.
        assertEquals(LinkTarget.Playlist("RDJsg6pqgEChY", "Jsg6pqgEChY", true),
            YouTubeLinkParser.parse(
                "https://www.youtube.com/watch?v=Jsg6pqgEChY&list=RDJsg6pqgEChY&playnext=1&si=2Rvk8geO5Q5K_ChT"))
        // Param order flipped and HTML-escaped separators.
        assertEquals(LinkTarget.Playlist("RDJsg6pqgEChY", "Jsg6pqgEChY", true),
            YouTubeLinkParser.parse(
                "https://youtube.com/watch?list=RDJsg6pqgEChY&amp;v=Jsg6pqgEChY&amp;playnext=1&amp;si=abc-DEF_123"))
        // si= alone never turns a song link into a playlist.
        assertEquals(LinkTarget.Video("Jsg6pqgEChY"),
            YouTubeLinkParser.parse("https://youtu.be/Jsg6pqgEChY?si=2Rvk8geO5Q5K_ChT"))
    }
    @Test fun albumAndRejects() {
        assertEquals(LinkTarget.Album("MPREb_1234567890"),
            YouTubeLinkParser.parse("https://music.youtube.com/browse/MPREb_1234567890"))
        assertNull(YouTubeLinkParser.parse("hindia secukupnya"))
        assertNull(YouTubeLinkParser.parse("https://evil.example/watch?v=dQw4w9WgXcQ"))
    }
}
