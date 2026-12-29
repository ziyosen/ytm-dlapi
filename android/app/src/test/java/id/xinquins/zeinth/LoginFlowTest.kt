package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginFlowTest {
    @Test fun loginStartsAtGoogleServiceLoginContinuingToMusic() {
        // ArchiveTune pattern: ServiceLogin -> music.youtube.com shell,
        // where DATASYNC_ID/VISITOR_DATA are read. Same Google account
        // as regular YouTube.
        assertTrue(YOUTUBE_LOGIN_URL.contains("passive=true"))
        assertTrue(YOUTUBE_LOGIN_URL.contains("service=youtube"))
    }

    @Test fun webViewUaCleanedLikeEcho() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Redmi A3 Build/UP1A; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/120.0 Mobile Safari/537.36"
        val clean = cleanWebViewUa(raw)
        assertFalse(clean.contains("; wv"))
        assertFalse(clean.contains("Version/"))
        assertTrue(clean.contains("Chrome/120.0"))
    }

    @Test fun blockedSignInUrlsDetectedForFallback() {
        assertTrue(isLoginBlockedUrl("https://accounts.google.com/signin/rejected?x=1"))
        assertTrue(isLoginBlockedUrl("https://accounts.google.com/o/oauth2/error?error=disallowed_useragent"))
        assertFalse(isLoginBlockedUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"))
        assertFalse(isLoginBlockedUrl("https://music.youtube.com/"))
    }
}

class LoginStallTest {
    @Test fun loginChainHostsAllowed() {
        // Echo host pattern: the 2FA redirect chain may pass through
        // googleapis/googlevideo/g.co; build <=60 blocked those.
        assertTrue(isAllowedLoginHost("accounts.google.com"))
        assertTrue(isAllowedLoginHost("music.youtube.com"))
        assertTrue(isAllowedLoginHost("youtubei.googleapis.com"))
        assertTrue(isAllowedLoginHost("rr1---sn.googlevideo.com"))
        assertTrue(isAllowedLoginHost("g.co"))
        assertFalse(isAllowedLoginHost("google.com.evil.example"))
        assertFalse(isAllowedLoginHost("evilgoogle.com"))
        assertFalse(isAllowedLoginHost(null))
    }

    @Test fun stallOnlyOnGoogleChallengeAfterTimeout() {
        val t0 = 1_000_000L
        assertFalse(isLoginStalled(t0, t0 + 10_000, "https://accounts.google.com/signin/challenge"))
        assertTrue(isLoginStalled(t0, t0 + LOGIN_STALL_MS, "https://accounts.google.com/signin/challenge"))
        assertFalse(isLoginStalled(t0, t0 + LOGIN_STALL_MS * 4, "https://music.youtube.com/"))
        assertFalse(isLoginStalled(t0, t0 + LOGIN_STALL_MS * 4, null))
    }
}

class CaptureSessionTest {
    private fun session(loggedIn: Boolean, sync: String?) =
        CookieStore.PageSession(loggedIn, "visitor", sync, "0")

    @Test fun capturesExistingSessionWithoutLoggedInFlag() {
        // Bos build 62: straight to music, Beranda stayed anonymous
        // until a song tap; datasync alone must be enough.
        assertTrue(shouldCaptureSession("SAPISID=x; HSID=y", session(false, "123")))
    }

    @Test fun capturesLoggedInWithoutDatasync() {
        assertTrue(shouldCaptureSession("SAPISID=x", session(true, null)))
    }

    @Test fun rejectsAnonymousJar() {
        assertFalse(shouldCaptureSession("VISITOR=abc", session(true, "123")))
    }

    @Test fun capturesAuthJarBeforeIdentityReady() {
        assertTrue(shouldCaptureSession("SAPISID=x", session(false, null)))
        assertTrue(shouldCaptureSession("SAPISID=x", null))
    }
}

class CaptureGateTest {
    private val full = "SAPISID=a; SID=b; HSID=c; SSID=d; LOGIN_INFO=e"
    @Test fun completeJarCapturesImmediately() {
        assertTrue(shouldCaptureSession(full, null, waitedMs = 0))
        assertTrue(CookieStore.missingCoreCookies(full).isEmpty())
    }
    @Test fun incompleteJarWaitsThenCaptures() {
        assertFalse(shouldCaptureSession("SAPISID=a", null, waitedMs = 0))
        assertTrue(shouldCaptureSession("SAPISID=a", null, waitedMs = CAPTURE_GATE_WAIT_MS))
        assertTrue(shouldCaptureSession("SAPISID=a", null, waitedMs = 0, manual = true))
    }
    @Test fun probeClassification() {
        assertEquals(SessionProbe.VALID, classifySessionProbe(200, """{"logged_in":"1"}"""))
        assertEquals(SessionProbe.INVALID, classifySessionProbe(401, ""))
        assertEquals(SessionProbe.INVALID, classifySessionProbe(200, """{"logged_in":"0"}"""))
        assertEquals(SessionProbe.UNKNOWN, classifySessionProbe(403, ""))
        assertEquals(SessionProbe.UNKNOWN, classifySessionProbe(200, "{}"))
    }
}
