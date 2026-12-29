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

    @Test fun authorizationHasAllHashes() {
        val auth = CookieStore.authorization(
            "SAPISID=a/b; __Secure-1PAPISID=c/d; __Secure-3PAPISID=e/f",
            "https://www.youtube.com", 1700000000L,
        )
        assertNotNull(auth)
        assertTrue(auth!!.contains("SAPISIDHASH 1700000000_"))
        assertTrue(auth.contains("SAPISID1PHASH 1700000000_"))
        assertTrue(auth.contains("SAPISID3PHASH 1700000000_"))
    }

    @Test fun normalizeStripsNewlinesAndPrefix() {
        val n = CookieStore.normalize("Cookie: SAPISID=a/b=\n; HSID=x; PREF=f6=40000000&tz=Asia.Jakarta")
        assertNotNull(n)
        assertFalse(n!!.contains("\n"))
        assertTrue(n.contains("SAPISID=a/b="))
        assertTrue(n.contains("PREF=f6=40000000&tz=Asia.Jakarta"))
    }

    @Test fun normalizeRejectsNoSapisid() {
        assertNull(CookieStore.normalize("VISITOR=abc; HSID=x"))
    }

    @Test fun noSapisidNoHash() {
        assertNull(CookieStore.sapisidHash("VISITOR=abc", "https://music.youtube.com", 1L))
    }

    @Test fun parsePageSessionLoggedIn() {
        val page = """{"LOGGED_IN":true,"VISITOR_DATA":"abc\u003d","DATASYNC_ID":"123||456","SESSION_INDEX":0}"""
        val s = CookieStore.parsePageSession(page)
        assertTrue(s.loggedIn)
        assertEquals("abc=", s.visitorData)
        assertEquals("123||456", s.dataSyncId)
        assertEquals("0", s.authUser)
    }

    @Test fun normalizeWebViewJar() {
        // CookieManager jar from www + music merged: duplicates dropped.
        val n = CookieStore.normalize("SAPISID=a/b; HSID=x; SAPISID=a/b; __Secure-3PAPISID=c/d")
        assertNotNull(n)
        assertEquals(1, n!!.split(";").count { it.trim().startsWith("SAPISID=") })
        assertTrue(n.contains("__Secure-3PAPISID=c/d"))
    }

    @Test fun parseLoginJsSession() {
        val s = CookieStore.parsePageSession(
            "{\"LOGGED_IN\":true,\"VISITOR_DATA\":\"v1\",\"DATASYNC_ID\":\"999||111\",\"SESSION_INDEX\":0}",
        )
        assertTrue(s.loggedIn)
        assertEquals("999||111", s.dataSyncId)
        assertEquals("v1", s.visitorData)
    }

    @Test fun parsePageSessionAnonymous() {
        val s = CookieStore.parsePageSession("""{"LOGGED_IN":false,"VISITOR_DATA":"xyz"}""")
        assertFalse(s.loggedIn)
        assertNull(s.dataSyncId)
    }
}
