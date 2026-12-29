package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyLinkTest {
    @Test fun trackLink() {
        val t = SpotifyLinkParser.parse("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=abc")
        assertEquals(LinkTarget.Spotify("track", "4uLU6hMCjMI75M1A2tKUQC"), t)
    }
    @Test fun playlistIntlEmbedUri() {
        assertEquals("playlist", SpotifyLinkParser.parse(
            "https://open.spotify.com/intl-id/playlist/37i9dQZF1DX4UtSsGT1Sbe?si=x")?.kind)
        assertEquals("album", SpotifyLinkParser.parse(
            "https://open.spotify.com/embed/album/1ATL5GLyefJaxhQzSPVrLX")?.kind)
        assertEquals(LinkTarget.Spotify("track", "4uLU6hMCjMI75M1A2tKUQC"),
            SpotifyLinkParser.parse("spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
    }
    @Test fun rejectsForeignAndPlainText() {
        assertNull(SpotifyLinkParser.parse("pasrah arneta"))
        assertNull(SpotifyLinkParser.parse("https://evil.example/track/4uLU6hMCjMI75M1A2tKUQC"))
        assertNull(SpotifyLinkParser.parse("https://open.spotify.com/artist/4uLU6hMCjMI75M1A2tKUQC"))
    }
    @Test fun embedPlaylistParse() {
        val html = """<html><script id="__NEXT_DATA__" type="application/json">
        {"props":{"pageProps":{"state":{"data":{"entity":{
          "type":"playlist","name":"All Out 80s","subtitle":"Spotify",
          "coverArt":{"sources":[{"url":"https://i.scdn.co/image/cover"}]},
          "trackList":[
            {"uri":"spotify:track:aaa","title":"Heaven","subtitle":"Bryan Adams","duration":243000},
            {"uri":"spotify:track:bbb","title":"Africa","subtitle":"TOTO","duration":295000}
          ]}}}}}}
        </script></html>"""
        val entity = parseSpotifyEmbed(html)!!
        assertEquals("All Out 80s", entity.name)
        assertEquals(2, entity.tracks.size)
        assertEquals("Heaven", entity.tracks[0].title)
        assertEquals("Bryan Adams", entity.tracks[0].artist)
        assertEquals(243, entity.tracks[0].durationSeconds)
        assertEquals("https://i.scdn.co/image/cover", entity.tracks[0].cover)
    }
    @Test fun embedTrackParseAndToken() {
        val html = """<script id="__NEXT_DATA__" type="application/json">
        {"props":{"pageProps":{"state":{"settings":{"session":{"accessToken":"BQ1234567890abcdefghij"}},
        "data":{"entity":{"type":"track","title":"Pasrah","subtitle":"Arneta Julia","duration":210000,
        "coverArt":{"sources":[{"url":"https://i.scdn.co/image/x"}]}}}}}}}
        </script>"""
        val entity = parseSpotifyEmbed(html)!!
        assertEquals(1, entity.tracks.size)
        assertEquals("Pasrah", entity.tracks[0].title)
        assertTrue(parseSpotifyAnonymousToken(html)!!.startsWith("BQ"))
    }
}
