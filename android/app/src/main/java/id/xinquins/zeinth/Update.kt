package id.xinquins.zeinth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import org.json.JSONArray

/**
 * In-app update check against Bos's own GitHub releases.
 *
 * Safety rules (official Android unknown-sources flow + GitHub REST releases):
 * - Only api.github.com / github.com/ziyosen/ytm-dlapi release URLs are trusted.
 * - Nothing downloads until the user taps Update.
 * - The APK's SHA-256 must match SHA256SUMS.txt from the same release before
 *   the system installer is opened. Mismatch = file deleted, no install.
 * - Installation is never silent: Android's installer UI and, on Android 8+,
 *   the per-app "Install unknown apps" grant decide.
 */
data class UpdateInfo(
    val tag: String,
    val buildNumber: Int,
    val apkName: String,
    val apkUrl: String,
    val apkSize: Long,
    val sumsUrl: String,
)

object UpdateChecker {
    private const val RELEASES_API =
        "https://api.github.com/repos/ziyosen/ytm-dlapi/releases?per_page=10"
    private const val TAG_PREFIX = "zeinth-android-v"

    /** Pure helpers, unit-tested. */
    fun buildNumberOf(tag: String): Int? =
        tag.substringAfterLast('-').toIntOrNull()

    /**
     * GitHub's releases list is NOT guaranteed newest-first (observed
     * 2026-12-28: build 8 listed before build 29), so the newest Zeinth
     * release must be chosen by highest build number across the whole
     * list, never by position.
     */
    fun newestTag(tags: List<String>): String? =
        tags.filter { it.startsWith(TAG_PREFIX) }
            .maxByOrNull { buildNumberOf(it) ?: -1 }

    fun isTrustedDownloadUrl(url: String): Boolean {
        val u = runCatching { URL(url) }.getOrNull() ?: return false
        return u.protocol == "https" && u.host == "github.com" &&
            u.path.startsWith("/ziyosen/ytm-dlapi/releases/download/")
    }

    fun pickApkName(names: List<String>, supportedAbis: List<String>): String? {
        for (abi in supportedAbis) {
            names.firstOrNull { it.endsWith("-$abi.apk") }?.let { return it }
        }
        return names.firstOrNull { it.endsWith("-universal.apk") }
    }

    /** SHA256SUMS.txt lines look like "<hash>  dist/<name>.apk". */
    fun expectedHash(sumsText: String, apkName: String): String? {
        for (line in sumsText.lineSequence()) {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size >= 2 && parts[1].substringAfterLast('/') == apkName) {
                return parts[0].lowercase().takeIf { it.matches(Regex("[0-9a-f]{64}")) }
            }
        }
        return null
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun getText(url: String, maxBytes: Int): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ZeinthHubMusic-Android")
        }
        try {
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val bytes = conn.inputStream.use { it.readBytes() }
            check(bytes.size <= maxBytes) { "response too large" }
            return bytes.toString(Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Returns the newest Zeinth release if it was published after this copy
     * was installed (so a just-updated app does not nag), else null.
     */
    fun check(context: Context): UpdateInfo? {
        val installedAt = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val releases = JSONArray(getText(RELEASES_API, 512 * 1024))
        // Pick highest build number; list order is unreliable and an old
        // release first must not hide a newer one behind it.
        var release: org.json.JSONObject? = null
        var bestBuild = -1
        for (i in 0 until releases.length()) {
            val candidate = releases.getJSONObject(i)
            val candidateTag = candidate.optString("tag_name")
            if (!candidateTag.startsWith(TAG_PREFIX) || candidate.optBoolean("draft")) continue
            val build = buildNumberOf(candidateTag) ?: continue
            if (build > bestBuild) {
                bestBuild = build
                release = candidate
            }
        }
        val newest = release ?: return null
        run {
            val tag = newest.optString("tag_name")
            val publishedAt = runCatching {
                Instant.parse(newest.optString("published_at")).toEpochMilli()
            }.getOrDefault(0L)
            // 2-minute grace for clock skew between GitHub and the phone.
            if (publishedAt <= installedAt + 120_000) return null
            val assets = newest.optJSONArray("assets") ?: return null
            val byName = mutableMapOf<String, Pair<String, Long>>()
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                if (asset.optString("state") != "uploaded") continue
                byName[asset.optString("name")] =
                    asset.optString("browser_download_url") to asset.optLong("size")
            }
            val apkName = pickApkName(byName.keys.toList(), Build.SUPPORTED_ABIS.toList())
                ?: return null
            val (apkUrl, apkSize) = byName.getValue(apkName)
            val sumsUrl = byName["SHA256SUMS.txt"]?.first ?: return null
            if (!isTrustedDownloadUrl(apkUrl) || !isTrustedDownloadUrl(sumsUrl)) return null
            return UpdateInfo(
                tag = tag,
                buildNumber = buildNumberOf(tag) ?: 0,
                apkName = apkName,
                apkUrl = apkUrl,
                apkSize = apkSize,
                sumsUrl = sumsUrl,
            )
        }
        return null
    }

    /**
     * Downloads the APK (only ever called from the Update button), verifies
     * SHA-256 against the release's SHA256SUMS.txt, and returns the file.
     * Throws on any mismatch; the bad file is deleted.
     */
    fun downloadVerified(context: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File {
        require(isTrustedDownloadUrl(info.apkUrl) && isTrustedDownloadUrl(info.sumsUrl))
        val expected = expectedHash(getText(info.sumsUrl, 64 * 1024), info.apkName)
            ?: error("checksum not found")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, info.apkName)
        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "ZeinthHubMusic-Android")
        }
        try {
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.apkSize
            var done = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) onProgress(((done * 100) / total).toInt().coerceIn(0, 100))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (sha256Hex(target) != expected) {
            target.delete()
            error("checksum mismatch")
        }
        return target
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** Opens the system "Install unknown apps" screen for this app. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Hands the verified APK to Android's installer UI (never silent). */
    fun openInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
