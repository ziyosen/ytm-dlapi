package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteToggleTest {
    private fun song(id: String) = Song(id, "Title $id", "Artist", null)

    @Test fun loveAddsToFavorites() {
        val out = FavoriteToggle.toggle(emptyList(), song("aaaaaaaaaaa"))
        assertEquals(listOf("aaaaaaaaaaa"), out.map { it.id })
    }

    @Test fun loveAgainRemovesFromFavorites() {
        val loved = FavoriteToggle.toggle(emptyList(), song("aaaaaaaaaaa"))
        val out = FavoriteToggle.toggle(loved, song("aaaaaaaaaaa"))
        assertTrue(out.isEmpty())
    }

    @Test fun newestLovedFirstAndNoDuplicates() {
        var favs = FavoriteToggle.toggle(emptyList(), song("aaaaaaaaaaa"))
        favs = FavoriteToggle.toggle(favs, song("bbbbbbbbbbb"))
        assertEquals(listOf("bbbbbbbbbbb", "aaaaaaaaaaa"), favs.map { it.id })
        favs = FavoriteToggle.toggle(favs, song("bbbbbbbbbbb"))
        assertEquals(listOf("aaaaaaaaaaa"), favs.map { it.id })
    }
}
