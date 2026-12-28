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

    @Test fun noSapisidNoHash() {
        assertNull(CookieStore.sapisidHash("VISITOR=abc", "https://music.youtube.com", 1L))
    }
}
