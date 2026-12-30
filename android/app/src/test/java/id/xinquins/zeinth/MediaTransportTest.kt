package id.xinquins.zeinth

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTransportTest {
    @Test
    fun externalControlsArePreviousPlayPauseNext() {
        assertEquals(
            listOf(
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_TO_NEXT,
            ),
            MediaTransport.commands,
        )
    }
}
