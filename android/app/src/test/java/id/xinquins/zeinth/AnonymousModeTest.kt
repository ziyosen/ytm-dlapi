package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnonymousModeTest {
    @Test fun legacyCleanupTargetsOnlyOldLoginStorage() {
        // The cleanup must keep targeting the exact storage used by
        // login builds, without touching favorites/history/language.
        assertEquals("zeinth-cookie", LegacySessionCleanup.PREFS)
        assertEquals("zeinth-cookie-key", LegacySessionCleanup.KEY_ALIAS)
    }

    @Test fun anonymousShellIgnoresIdentityFields() {
        val page = """{"LOGGED_IN":true,"VISITOR_DATA":"abc\u003d","DATASYNC_ID":"123||456","SESSION_INDEX":0,"INNERTUBE_CONTEXT_CLIENT_VERSION":"2.20261229.00.00","INNERTUBE_CONTEXT_HL":"id","INNERTUBE_CONTEXT_GL":"ID"}"""
        val shell = parseAnonymousShell(page)
        assertEquals("abc=", shell.visitorData)
        assertEquals("2.20261229.00.00", shell.clientVersion)
        assertEquals("id", shell.hl)
        assertEquals("ID", shell.gl)
    }

    @Test fun webContextHasNoAccountIdentity() {
        val context = webContext("visitor", "2.20261229.00.00", "id", "ID")
        assertFalse(context.has("user"))
        assertEquals("WEB", context.getJSONObject("client").getString("clientName"))
        assertEquals("visitor", context.getJSONObject("client").getString("visitorData"))
    }

    @Test fun errorsNeverSuggestLogin() {
        val shown = friendlyError(RuntimeException("HTTP 403"))
        assertTrue(shown.contains("anonim"))
        assertFalse(shown.contains("Masuk"))
        assertFalse(shown.contains("akun"))
    }

    @Test fun serializationErrorBecomesShortIndonesian() {
        val raw = IllegalStateException(
            "Fail to prepare request body for sending. The body type is: class " +
                "com.metrolist.innertubex.models.body.BrowseBody (Kotlin reflection is not available), " +
                "with Content-Type: application/json. If you expect serialized body, please check " +
                "that you have installed the corresponding plugin(like `ContentNegotiation`)",
        )
        val shown = friendlyError(raw)
        assertEquals("gagal menyiapkan permintaan, coba Muat ulang", shown)
        assertTrue(shown.length < 80)
    }
}
