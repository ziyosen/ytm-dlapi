package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTransportTest {
    @Test
    fun notificationChannelIsPublicLockscreenV2() {
        // v2 channel: lockscreen visibility is fixed at creation time, the
        // old channel could hide transport controls on the lock screen.
        assertEquals("zeinth-playback-v2", PlaybackService.CHANNEL_ID)
    }
}
