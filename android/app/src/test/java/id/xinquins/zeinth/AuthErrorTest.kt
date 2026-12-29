package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthErrorTest {
    @Test fun serializationErrorBecomesShortIndonesian() {
        val raw = IllegalStateException(
            "Fail to prepare request body for sending. The body type is: class " +
                "com.metrolist.innertubex.models.body.BrowseBody (Kotlin reflection is not available), " +
                "with Content-Type: application/json. If you expect serialized body, please check " +
                "that you have installed the corresponding plugin(like `ContentNegotiation`)",
        )
        val shown = friendlyAuthError(raw)
        assertEquals("gagal menyiapkan permintaan akun, coba Muat ulang", shown)
        assertTrue(shown.length < 80)
    }

    @Test fun rejectedSessionSuggestsRelogin() {
        assertTrue(friendlyAuthError(RuntimeException("HTTP 403")).contains("Masuk YouTube"))
    }

    @Test fun unknownErrorIsTruncatedToOneShortLine() {
        val shown = friendlyAuthError(RuntimeException("x".repeat(500) + "\nsecond line"))
        assertTrue(shown.length <= 100)
        assertTrue(!shown.contains("second"))
    }
}
