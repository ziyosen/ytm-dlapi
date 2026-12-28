package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieStoreTest {
    @Test fun youtubeHostsOnly() {
        assertTrue(CookieStore.isYouTubeHost("music.youtube.com"))
        assertTrue(CookieStore.isYouTubeHost("youtube.com"))
        assertFalse(CookieStore.isYouTubeHost("example.com"))
        assertFalse(CookieStore.isYouTubeHost("notyoutube.com"))
    }

    @Test fun sapisidHashFromCookie() {
        val hash = CookieStore.sapisidHash(
            "VISITOR=abc; SAPISID=secretvalue; HSID=x",
            "https://music.youtube.com",
            1700000000L,
        )
        assertNotNull(hash)
        assertTrue(hash!!.startsWith("SAPISIDHASH 1700000000_"))
        assertEquals(40, hash.substringAfter('_').length)
    }

    @Test fun originMatchesHost() {
        assertEquals("https://www.youtube.com", CookieStore.originForHost("www.youtube.com"))
        assertEquals("https://www.youtube.com", CookieStore.originForHost("youtube.com"))
        assertEquals("https://www.youtube.com", CookieStore.originForHost("m.youtube.com"))
        assertEquals("https://music.youtube.com", CookieStore.originForHost("music.youtube.com"))
    }

    @Test fun sapisidHashDiffersPerOrigin() {
        val cookie = "SAPISID=secretvalue"
        val www = CookieStore.sapisidHash(cookie, CookieStore.originForHost("www.youtube.com"), 1700000000L)
        val music = CookieStore.sapisidHash(cookie, CookieStore.originForHost("music.youtube.com"), 1700000000L)
        assertNotNull(www); assertNotNull(music)
        assertTrue(www != music)
    }

    @Test fun noSapisidNoHash() {
        assertNull(CookieStore.sapisidHash("VISITOR=abc", "https://music.youtube.com", 1L))
    }
}
