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

/** Bos matrix 2026-12-29: Beranda, link Mix, link playlist, link
 *  tunggal must ALL work. Every share shape YouTube produces. */
class YouTubeLinkMatrixTest {
    private val v = "Jsg6pqgEChY"
    @Test fun singleSongEveryShape() {
        val expected = LinkTarget.Video(v)
        listOf(
            "https://www.youtube.com/watch?v=$v",
            "https://youtube.com/watch?v=$v&si=abc-DEF_123",
            "https://m.youtube.com/watch?v=$v&feature=share",
            "https://music.youtube.com/watch?v=$v&si=abc",
            "https://youtu.be/$v",
            "https://youtu.be/$v?si=2Rvk8geO5Q5K_ChT&t=42",
            "youtu.be/$v",
            "www.youtube.com/watch?v=$v",
            "https://www.youtube.com/shorts/$v",
            "https://www.youtube.com/shorts/$v?si=abc&feature=share",
            "https://www.youtube.com/live/$v?si=abc",
            "https://www.youtube.com/embed/$v",
            "dengerin ini https://youtu.be/$v?si=abc enak",
        ).forEach { assertEquals(it, expected, YouTubeLinkParser.parse(it)) }
    }
    @Test fun playlistEveryShape() {
        val pl = "PL1234567890abcdef"
        assertEquals(LinkTarget.Playlist(pl, null, true),
            YouTubeLinkParser.parse("https://www.youtube.com/playlist?list=$pl"))
        assertEquals(LinkTarget.Playlist(pl, null, true),
            YouTubeLinkParser.parse("https://youtube.com/playlist?list=$pl&si=abc&playnext=1"))
        assertEquals(LinkTarget.Playlist(pl, v, true),
            YouTubeLinkParser.parse("https://www.youtube.com/watch?v=$v&list=$pl&index=3"))
        assertEquals(LinkTarget.Playlist(pl, v, false),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=$v&list=$pl"))
        assertEquals(LinkTarget.Playlist(pl, v, true),
            YouTubeLinkParser.parse("https://youtu.be/$v?list=$pl&si=abc"))
        assertEquals(LinkTarget.Playlist(pl, null, false),
            YouTubeLinkParser.parse("https://music.youtube.com/browse/VL$pl"))
    }
    @Test fun mixEveryShape() {
        val rd = "RD$v"
        assertEquals(LinkTarget.Playlist(rd, v, true),
            YouTubeLinkParser.parse("https://www.youtube.com/watch?v=$v&list=$rd&playnext=1&si=2Rvk8geO5Q5K_ChT"))
        assertEquals(LinkTarget.Playlist(rd, null, true),
            YouTubeLinkParser.parse("https://youtube.com/playlist?list=$rd&playnext=1&si=abc"))
        assertEquals(LinkTarget.Playlist(rd, v, false),
            YouTubeLinkParser.parse("https://music.youtube.com/watch?v=$v&list=$rd"))
        assertEquals(LinkTarget.Playlist("RDMM", null, true),
            YouTubeLinkParser.parse("https://www.youtube.com/playlist?list=RDMM"))
    }
    @Test fun albumAndNonLinks() {
        assertEquals(LinkTarget.Album("MPREb_1234567890"),
            YouTubeLinkParser.parse("https://music.youtube.com/browse/MPREb_1234567890?si=abc"))
        assertNull(YouTubeLinkParser.parse("hindia secukupnya"))
        assertNull(YouTubeLinkParser.parse("https://evil.example/watch?v=$v&list=RD$v"))
        assertNull(YouTubeLinkParser.parse("https://www.youtube.com/watch?si=abc"))
    }
}
