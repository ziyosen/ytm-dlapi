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
        assertEquals(
            "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com",
            YOUTUBE_LOGIN_URL,
        )
    }

    @Test fun blockedSignInUrlsDetectedForFallback() {
        assertTrue(isLoginBlockedUrl("https://accounts.google.com/signin/rejected?x=1"))
        assertTrue(isLoginBlockedUrl("https://accounts.google.com/o/oauth2/error?error=disallowed_useragent"))
        assertFalse(isLoginBlockedUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"))
        assertFalse(isLoginBlockedUrl("https://music.youtube.com/"))
    }
}
