package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueNavigationTest {
    @Test fun nextSkipsConsecutiveDuplicateSongInOneTap() {
        assertEquals(2, QueueNavigation.nextIndex(listOf("a", "a", "b"), 0, false))
        assertEquals(1, QueueNavigation.nextIndex(listOf("a", "b", "b"), 0, false))
    }

    @Test fun nextWrapsOnlyForRepeatAll() {
        assertNull(QueueNavigation.nextIndex(listOf("a", "b"), 1, false))
        assertEquals(0, QueueNavigation.nextIndex(listOf("a", "b"), 1, true))
        assertNull(QueueNavigation.nextIndex(listOf("a", "a"), 0, true))
    }

    @Test fun previousSkipsConsecutiveDuplicateSong() {
        assertEquals(0, QueueNavigation.previousIndex(listOf("a", "b", "b"), 2, false))
        assertEquals(2, QueueNavigation.previousIndex(listOf("a", "b", "c"), 0, true))
    }
}
