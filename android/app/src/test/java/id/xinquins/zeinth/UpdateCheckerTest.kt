package id.xinquins.zeinth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun buildNumberFromTag() {
        assertEquals(20, UpdateChecker.buildNumberOf("zeinth-android-v0.2.0-20"))
        assertNull(UpdateChecker.buildNumberOf("zeinth-android-v0.2.0"))
    }

    @Test
    fun newestTagIgnoresListOrder() {
        // Real API order 2026-12-28: build 8 first, then 29, 21, 20...
        val tags = listOf(
            "zeinth-android-v0.2.0-8",
            "zeinth-android-v0.2.0-29",
            "zeinth-android-v0.2.0-21",
            "other-v99",
        )
        assertEquals("zeinth-android-v0.2.0-29", UpdateChecker.newestTag(tags))
        assertNull(UpdateChecker.newestTag(listOf("other-v1")))
    }

    @Test
    fun onlyOwnGitHubReleaseUrlsAreTrusted() {
        assertTrue(
            UpdateChecker.isTrustedDownloadUrl(
                "https://github.com/ziyosen/ytm-dlapi/releases/download/zeinth-android-v0.2.0-21/zeinth-music-0.2.0-arm64-v8a.apk",
            ),
        )
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://github.com/evil/ytm-dlapi/releases/download/x/a.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("http://github.com/ziyosen/ytm-dlapi/releases/download/x/a.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://example.com/a.apk"))
    }

    @Test
    fun picksMatchingAbiThenUniversal() {
        val names = listOf(
            "zeinth-music-0.2.0-armeabi-v7a.apk",
            "zeinth-music-0.2.0-arm64-v8a.apk",
            "zeinth-music-0.2.0-universal.apk",
            "SHA256SUMS.txt",
        )
        assertEquals(
            "zeinth-music-0.2.0-arm64-v8a.apk",
            UpdateChecker.pickApkName(names, listOf("arm64-v8a", "armeabi-v7a")),
        )
        assertEquals(
            "zeinth-music-0.2.0-armeabi-v7a.apk",
            UpdateChecker.pickApkName(names, listOf("armeabi-v7a")),
        )
        assertEquals(
            "zeinth-music-0.2.0-universal.apk",
            UpdateChecker.pickApkName(names, listOf("x86_64")),
        )
    }

    @Test
    fun parsesSha256SumsWithDistPrefix() {
        val hash = "a".repeat(64)
        val sums = "$hash  dist/zeinth-music-0.2.0-arm64-v8a.apk\n" +
            "${"b".repeat(64)}  dist/zeinth-music-0.2.0-universal.apk\n"
        assertEquals(hash, UpdateChecker.expectedHash(sums, "zeinth-music-0.2.0-arm64-v8a.apk"))
        assertNull(UpdateChecker.expectedHash(sums, "zeinth-music-0.2.0-armeabi-v7a.apk"))
    }
}
