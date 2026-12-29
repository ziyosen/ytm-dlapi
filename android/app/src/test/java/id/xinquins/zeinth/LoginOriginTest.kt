package id.xinquins.zeinth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginOriginTest {
    @Test fun sessionCaptureOnlyOnYouTubeMusicOrWww() {
        assertTrue(isYouTubeSessionOrigin("https://music.youtube.com/"))
        assertTrue(isYouTubeSessionOrigin("https://www.youtube.com/watch?v=x"))
        assertFalse(isYouTubeSessionOrigin("https://accounts.google.com/ServiceLogin"))
        assertFalse(isYouTubeSessionOrigin("https://music.youtube.com.evil.example/"))
        assertFalse(isYouTubeSessionOrigin("https://evil.example/?u=music.youtube.com"))
        assertFalse(isYouTubeSessionOrigin("not a url"))
    }
}
