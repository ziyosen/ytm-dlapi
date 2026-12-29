package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Test

class MixSourceTest {
    @Test fun labelsAreHonest() {
        assertEquals("Mix akun YouTube ✓", mixSourceLabel(true, true, false))
        assertEquals("Mix anonim", mixSourceLabel(true, false, false))
        assertEquals("Mix anonim — sesi akun ditolak/kosong", mixSourceLabel(true, true, true))
        assertEquals("Mix YouTube Music cadangan (akun)", mixSourceLabel(false, true, false))
    }
    @Test fun skipOneTapSkipsDuplicates() {
        assertEquals(2, QueueNavigation.nextIndex(listOf("a", "a", "b"), 0, false))
        assertEquals(1, QueueNavigation.nextIndex(listOf("a", "b", "c"), 0, false))
    }
}
