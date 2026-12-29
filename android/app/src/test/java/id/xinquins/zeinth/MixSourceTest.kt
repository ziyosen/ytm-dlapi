package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun mixPrefixesClassifiedAndNeverRewritten() {
        assertEquals(MixKind.YOUR_MIX, mixKind("RDMM"))
        assertEquals(MixKind.SONG_RADIO, mixKind("RDAMVMJsg6pqgEChY"))
        assertEquals(MixKind.ARTIST_MIX, mixKind("RDEMabc"))
        assertEquals(MixKind.PLAYLIST_MIX, mixKind("RDAMPLabc"))
        assertEquals(MixKind.CURATED, mixKind("RDCLAK5uy_abc"))
        assertEquals(MixKind.LEGACY_VIDEO, mixKind("RDJsg6pqgEChY"))
        // Seed only where the prefix embeds one.
        assertEquals("Jsg6pqgEChY", mixSeed("RDAMVMJsg6pqgEChY", null))
        assertEquals("Jsg6pqgEChY", mixSeed("RDJsg6pqgEChY", null))
        assertNull(mixSeed("RDMM", null))
        assertNull(mixSeed("RDEMabc", null))
        assertNull(mixSeed("RDCLAK5uy_abc", null))
        assertEquals("Jsg6pqgEChY", mixSeed("RDMM", "Jsg6pqgEChY"))
    }
}
