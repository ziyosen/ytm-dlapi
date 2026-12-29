package id.xinquins.zeinth

import android.app.Application
import android.content.Context
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.pages.SearchFilter
import com.metrolist.innertubex.pages.albumPage
import com.metrolist.innertubex.pages.moreItems
import com.metrolist.innertubex.pages.playlistPage
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.metrolist.innertubex.pages.home
import com.metrolist.innertubex.pages.moreSearchResults
import com.metrolist.innertubex.pages.searchPage
import com.metrolist.innertubex.pages.watchQueue
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

class ZeinthApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        ZeinthGraph.init(this)
    }
}

/** Local-only crash log (no network, no secrets) so Bos can show Keira why it stopped. */
object CrashLog {
    @Volatile private var installed = false
    fun install(context: Context) {
        if (installed) return; installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val file = java.io.File(app.filesDir, "crash.log")
                if (file.length() > 64_000) file.delete()
                file.appendText(
                    "\n--- ${java.util.Date()} thread=${thread.name} ---\n" +
                        android.util.Log.getStackTraceString(error).replace(Regex("https?://\\S+"), "[url]").take(8_000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
    fun last(context: Context): String? = runCatching {
        val file = java.io.File(context.filesDir, "crash.log")
        if (!file.exists()) return@runCatching null
        // Show the HEAD of the last crash (exception type + first frames);
        // the tail is only touch-dispatch frames and hides the cause.
        java.io.RandomAccessFile(file, "r").use { raf ->
            val length = minOf(raf.length(), 16_000L)
            raf.seek(raf.length() - length)
            val bytes = ByteArray(length.toInt())
            raf.readFully(bytes)
            val text = String(bytes, Charsets.UTF_8)
            text.substringAfterLast("\n--- ").take(2_500)
        }
    }.getOrNull()
    fun clear(context: Context) { runCatching { java.io.File(context.filesDir, "crash.log").delete() } }
}

enum class AppLanguage(val code: String) { ID("id"), EN("en") }

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnail: String? = null,
    val durationSeconds: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist)
        .put("thumbnail", thumbnail ?: JSONObject.NULL)
        .put("durationSeconds", durationSeconds ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): Song {
            // PlaybackService is exported for the media session, so queue JSON
            // is untrusted input: validate the id and cap every field.
            val id = o.getString("id")
            require(id.matches(Regex("[A-Za-z0-9_-]{6,20}"))) { "bad song id" }
            return Song(
                id = id,
                title = o.optString("title").take(200),
                artist = o.optString("artist").take(200),
                thumbnail = o.optString("thumbnail").takeIf { it.startsWith("https://") }?.take(500),
                durationSeconds = if (o.isNull("durationSeconds")) null else o.optInt("durationSeconds").takeIf { it in 1..86_400 },
            )
        }
    }
}

data class HomeSection(val title: String, val songs: List<Song>)

/** fromAccount: shelves really came from the signed-in session.
 *  accountRejected: a session exists but YouTube refused it, so the
 *  anonymous fallback served this home (Bos: "Beranda tetap beda" —
 *  the UI must say so instead of silently showing generic shelves). */
data class HomeData(
    val chips: List<Pair<String, String?>>,
    val sections: List<HomeSection>,
    val fromAccount: Boolean = false,
    val accountRejected: Boolean = false,
    val accountError: String? = null,
)

/** User-facing failure with a specific Indonesian reason; the UI shows
 *  this message instead of the generic "Ada yang gagal". */
class ZeinthException(message: String) : Exception(message)

data class Strings(
    val home: String, val search: String, val collection: String, val tagline: String,
    val searchHint: String, val searchButton: String, val loading: String, val retry: String,
    val favorites: String, val recent: String, val emptyCollection: String, val queue: String,
    val nowPlaying: String, val mix: String,
    val language: String, val cached: String, val play: String,
    val pause: String, val next: String, val previous: String, val shuffle: String,
    val repeat: String, val favorite: String, val error: String, val madeForYou: String,
    val startMix: String, val close: String,
    val linkHint: String, val playAll: String, val fromLink: String, val songsCount: String,
    val settings: String,
)

fun stringsFor(language: AppLanguage): Strings = when (language) {
    AppLanguage.ID -> Strings(
        "Beranda", "Cari", "Riwayat", "Musik sat-set, langsung dari HP kamu",
        "Cari lagu atau tempel link", "Cari", "Memuat…", "Coba lagi",
        "Favorit", "Terakhir diputar", "Belum ada lagu tersimpan. Ketuk hati pada lagu untuk menyimpannya.",
        "Antrean", "Sedang diputar",
        "Mix", "Bahasa", "Cache perangkat aktif", "Putar", "Jeda",
        "Berikutnya", "Sebelumnya", "Acak", "Ulangi", "Favorit", "Ada yang gagal",
        "Buat kamu", "Mulai Mix", "Tutup",
        "Tempel link lagu, playlist, album, atau Mix juga bisa", "Putar semua", "Dari link", "lagu", "Pengaturan",
    )
    AppLanguage.EN -> Strings(
        "Home", "Search", "History", "Fast music, straight from your phone",
        "Search songs or paste a link", "Search", "Loading…", "Retry",
        "Favorites", "Recently played", "No saved songs yet. Tap the heart on a song to save it.",
        "Queue", "Now playing",
        "Mix", "Language", "Device cache on", "Play", "Pause",
        "Next", "Previous", "Shuffle", "Repeat", "Favorite", "Something failed",
        "Made for you", "Start Mix", "Close",
        "Paste a song, playlist, album, or Mix link too", "Play all", "From link", "songs", "Settings",
    )
}

/** What a pasted YouTube / YouTube Music link points at. */
sealed interface LinkTarget {
    data class Video(val videoId: String, val playlistId: String? = null) : LinkTarget
    data class Playlist(val playlistId: String, val videoId: String? = null, val fromYouTubeMain: Boolean = false) : LinkTarget
    data class Album(val browseId: String) : LinkTarget
}

data class SearchOutcome(
    val title: String? = null,
    val subtitle: String? = null,
    val songs: List<Song> = emptyList(),
    val startIndex: Int = 0,
    val fromLink: Boolean = false,
    val sourceLabel: String? = null,
)

/** Honest Mix source: account WEB, anonymous, or YTM fallback. */
data class MixResult(val songs: List<Song>, val sourceLabel: String)

internal fun mixSourceLabel(fromWeb: Boolean, account: Boolean, anonFallback: Boolean): String = when {
    anonFallback -> "Mix anonim — sesi akun ditolak/kosong"
    fromWeb && account -> "Mix akun YouTube ✓"
    fromWeb -> "Mix anonim"
    account -> "Mix YouTube Music cadangan (akun)"
    else -> "Mix YouTube Music cadangan (anonim)"
}


/** Mix list prefixes have distinct generators; never rewrite one into
 *  another (Gemini/NewPipe pattern): RDMM/RDTM = Your Mix (music),
 *  RDAMVM<videoId> = song radio, RDEM.. = artist mix, RDAMPL.. =
 *  playlist mix, RDCLAK.. = curated finite playlist (not radio),
 *  RD<videoId> = legacy video mix. The playlistId from the link is
 *  always sent to YouTube exactly as pasted. */
internal enum class MixKind { YOUR_MIX, SONG_RADIO, ARTIST_MIX, PLAYLIST_MIX, CURATED, LEGACY_VIDEO, OTHER_RD }
internal fun mixKind(playlistId: String): MixKind = when {
    playlistId == "RDMM" || playlistId == "RDTM" -> MixKind.YOUR_MIX
    playlistId.startsWith("RDAMVM") -> MixKind.SONG_RADIO
    playlistId.startsWith("RDAMPL") -> MixKind.PLAYLIST_MIX
    playlistId.startsWith("RDCLAK") -> MixKind.CURATED
    playlistId.startsWith("RDEM") -> MixKind.ARTIST_MIX
    playlistId.startsWith("RD") && playlistId.length == 13 -> MixKind.LEGACY_VIDEO
    else -> MixKind.OTHER_RD
}
/** Seed video only where the prefix actually embeds one. */
internal fun mixSeed(playlistId: String, videoId: String?): String? {
    if (videoId != null) return videoId
    val suffix = when (mixKind(playlistId)) {
        MixKind.SONG_RADIO -> playlistId.removePrefix("RDAMVM")
        MixKind.LEGACY_VIDEO -> playlistId.removePrefix("RD")
        else -> return null
    }
    return suffix.takeIf { it.length == 11 && it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}
internal fun mixKindLabel(playlistId: String): String = when (mixKind(playlistId)) {
    MixKind.YOUR_MIX -> "Your Mix"
    MixKind.SONG_RADIO -> "Mix lagu"
    MixKind.ARTIST_MIX -> "Mix artis"
    MixKind.PLAYLIST_MIX -> "Mix playlist"
    MixKind.CURATED -> "Playlist pilihan"
    MixKind.LEGACY_VIDEO -> "Mix lagu"
    MixKind.OTHER_RD -> "Mix"
}

/**
 * Parses links Bos pastes into search: watch?v=, youtu.be/, shorts/, live/,
 * playlist?list=, watch?list=RD.. (Mix), browse/MPREb.. (album).
 * Only YouTube hosts are accepted; anything else stays a normal search.
 */
object YouTubeLinkParser {
    private val urlRegex = Regex("""https?://[^\s<>"']+|(?:www\.|m\.|music\.)?youtube\.com/[^\s<>"']+|youtu\.be/[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val idRegex = Regex("""[A-Za-z0-9_-]{6,}""")

    fun parse(input: String): LinkTarget? {
        // Shared links may arrive HTML-escaped (&amp;) and carry share
        // params (si=, playnext=1, feature=share) that must be ignored,
        // not break the v=/list= extraction (Bos's Mix link, build 54).
        val cleaned = input.trim().replace("&amp;", "&").replace("&#38;", "&")
        val raw = urlRegex.find(cleaned)?.value?.trimEnd('.', ',', ')', ']', '"', '\'') ?: return null
        val withScheme = if (raw.startsWith("http", true)) raw else "https://$raw"
        val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val isShort = host == "youtu.be"
        if (!isShort && host !in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")) return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        val params = uri.rawQuery.orEmpty().split('&').mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i) to
                runCatching { java.net.URLDecoder.decode(it.substring(i + 1), "UTF-8") }.getOrDefault(it.substring(i + 1))
        }.toMap()
        fun valid(id: String?) = id?.takeIf { idRegex.matches(it) }
        // Mix system lists (RDMM, RDTM) are only 4 chars; the generic
        // 6+ id rule silently dropped them (matrix test, build 56).
        val list = params["list"]?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{4,}")) }
        val fromMain = host != "music.youtube.com"
        val video = valid(params["v"])
        if (isShort) {
            val id = valid(segments.firstOrNull()) ?: return null
            return if (list != null) LinkTarget.Playlist(list, id, fromMain) else LinkTarget.Video(id)
        }
        return when (segments.firstOrNull()?.lowercase()) {
            "watch" -> when {
                video != null && list != null -> LinkTarget.Playlist(list, video, fromMain)
                video != null -> LinkTarget.Video(video)
                list != null -> LinkTarget.Playlist(list, null, fromMain)
                else -> null
            }
            "playlist" -> list?.let { LinkTarget.Playlist(it, video, fromMain) }
            "shorts", "live", "embed", "v" -> valid(segments.getOrNull(1))?.let {
                if (list != null) LinkTarget.Playlist(list, it, fromMain) else LinkTarget.Video(it)
            }
            "browse" -> valid(segments.getOrNull(1))?.let { browse ->
                when {
                    browse.startsWith("MPRE") -> LinkTarget.Album(browse)
                    browse.startsWith("VL") -> LinkTarget.Playlist(browse.removePrefix("VL"), video, fromMain)
                    else -> null
                }
            }
            else -> null
        }
    }
}

/** Love toggle: loved song enters Favorit, tapping love again removes it.
 *  Pure logic so the sync Bos asked for is unit-tested. */
object FavoriteToggle {
    fun toggle(current: List<Song>, song: Song): List<Song> =
        if (current.any { it.id == song.id }) current.filterNot { it.id == song.id }
        else listOf(song) + current.filterNot { it.id == song.id }
}

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("zeinth", Context.MODE_PRIVATE)
    private var favoritesCache: List<Song>? = null
    private var recentCache: List<Song>? = null

    var language: AppLanguage
        get() = if (prefs.getString("language", "id") == "en") AppLanguage.EN else AppLanguage.ID
        set(value) { prefs.edit().putString("language", value.code).apply() }

    fun favorites(): List<Song> = favoritesCache ?: readSongs("favorites").also { favoritesCache = it }
    fun recent(): List<Song> = recentCache ?: readSongs("recent").also { recentCache = it }

    fun toggleFavorite(song: Song): List<Song> {
        val current = FavoriteToggle.toggle(favorites(), song)
        favoritesCache = current
        writeSongs("favorites", current)
        return current
    }

    fun addRecent(song: Song): List<Song> {
        val current = recent().filterNot { it.id == song.id }.toMutableList()
        current.add(0, song)
        val trimmed = current.take(50)
        recentCache = trimmed
        writeSongs("recent", trimmed)
        return trimmed
    }

    private fun readSongs(key: String): List<Song> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        List(array.length()) { Song.fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun writeSongs(key: String, songs: List<Song>) {
        val array = JSONArray()
        songs.forEach { array.put(it.toJson()) }
        prefs.edit().putString(key, array.toString()).apply()
    }
}

/** Optional manual YouTube cookie: encrypted on this phone only, never sent
 *  to a Zeinth server. Without a cookie the app stays fully anonymous. */
object CookieStore {
    private const val PREFS = "zeinth-cookie"
    private const val KEY_ALIAS = "zeinth-cookie-key"
    @Volatile private var cached: String? = null
    @Volatile private var cachedSession: PageSession? = null
    @Volatile private var loaded = false
    /** Set during anonymous fallback retry so a rejected session can
     *  never poison Cari/Beranda/Mix (build 50 "Ada yang gagal"). */
    @Volatile var suppressed: Boolean = false

    fun has(context: Context): Boolean = load(context) != null

    /** Canonical "k=v; k=v" form: pasted cookies may carry newlines or a
     *  "Cookie:" prefix, and a raw newline in a header value makes OkHttp
     *  throw on every YouTube request (that surfaced as "Source error").
     *  Values may contain '=' and '/' (SAPISID does), so split on the
     *  first '=' of each ';' pair only. */
    internal fun normalize(raw: String): String? {
        val cleaned = raw.replace(Regex("(?i)^\\s*cookie\\s*:"), "")
            .replace('\r', ' ').replace('\n', ' ')
        val pairs = cleaned.split(';').mapNotNull { part ->
            val p = part.trim()
            val i = p.indexOf('=')
            if (i <= 0) null else p.substring(0, i).trim() to p.substring(i + 1).trim()
        }.filter { it.first.isNotBlank() && it.second.isNotBlank() }
            .associateBy { it.first }.values.toList()
        if (pairs.none { it.first == "SAPISID" || it.first == "__Secure-3PAPISID" }) return null
        return pairs.joinToString("; ") { "${it.first}=${it.second}" }
    }

    internal fun parse(cookie: String): Map<String, String> =
        cookie.split(';').mapNotNull { part ->
            val p = part.trim(); val i = p.indexOf('=')
            if (i <= 0) null else p.substring(0, i).trim() to p.substring(i + 1).trim()
        }.toMap()

    fun save(context: Context, raw: String): Boolean = runCatching {
        val cookie = normalize(raw) ?: return false
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val body = cipher.doFinal(cookie.toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("cookie", stored).apply()
        cached = cookie; loaded = true
        true
    }.getOrDefault(false)

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        cached = null; cachedSession = null; loaded = true; suppressed = false
    }

    /** WebView-login session (ArchiveTune pattern, own code): cookie jar
     *  plus datasync/visitor/authUser captured from YouTube's own page,
     *  encrypted together on this phone only. */
    fun saveLogin(context: Context, rawCookie: String, session: PageSession?): Boolean = runCatching {
        val cookie = normalize(rawCookie) ?: return false
        // Music shell may give DATASYNC_ID without LOGGED_IN flag;
        // that identity only exists for a signed-in account.
        val session = session?.copy(
            loggedIn = session.loggedIn || !session.dataSyncId.isNullOrBlank(),
        )
        val json = JSONObject()
            .put("cookie", cookie)
            .put("loggedIn", session?.loggedIn ?: false)
            .put("visitorData", session?.visitorData ?: JSONObject.NULL)
            .put("dataSyncId", session?.dataSyncId ?: JSONObject.NULL)
            .put("authUser", session?.authUser ?: JSONObject.NULL)
            .toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val body = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("session", stored).remove("cookie").apply()
        cached = cookie; cachedSession = session; loaded = true; suppressed = false
        true
    }.getOrDefault(false)

    fun loadSession(context: Context): PageSession? {
        load(context)
        return cachedSession
    }

    fun load(context: Context): String? {
        if (loaded) return cached
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun decrypt(stored: String): String {
            val all = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
            return String(cipher.doFinal(all.copyOfRange(12, all.size)), Charsets.UTF_8)
        }
        cached = runCatching {
            prefs.getString("session", null)?.let { stored ->
                val json = JSONObject(decrypt(stored))
                cachedSession = PageSession(
                    loggedIn = json.optBoolean("loggedIn"),
                    visitorData = json.optString("visitorData").takeIf { it.isNotBlank() && it != "null" },
                    dataSyncId = json.optString("dataSyncId").substringBefore("||").takeIf { it.isNotBlank() && it != "null" },
                    authUser = json.optString("authUser").takeIf { it.isNotBlank() && it != "null" },
                )
                return@runCatching json.optString("cookie").takeIf { it.isNotBlank() }
            }
            // Legacy pasted cookie from builds 45-50 still honoured until
            // the user logs out; the paste UI itself is gone.
            prefs.getString("cookie", null)?.let { decrypt(it) }
        }.getOrNull()
        loaded = true
        return cached
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun hash(value: String, origin: String, nowSeconds: Long): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$nowSeconds $value $origin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${nowSeconds}_$digest"
    }

    internal fun sapisidHash(cookie: String, origin: String, nowSeconds: Long): String? {
        val map = parse(cookie)
        val sapisid = map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: return null
        return "SAPISIDHASH " + hash(sapisid, origin, nowSeconds)
    }

    /** Full Authorization like a real browser/ytmusicapi: SAPISIDHASH plus
     *  the 1P/3P variants. Sending only SAPISIDHASH left www.youtube.com
     *  treating the request as anonymous, so Mix stayed generic. */
    internal fun authorization(cookie: String, origin: String, nowSeconds: Long): String? {
        val map = parse(cookie)
        val parts = mutableListOf<String>()
        map["SAPISID"]?.let { parts += "SAPISIDHASH " + hash(it, origin, nowSeconds) }
        map["__Secure-1PAPISID"]?.let { parts += "SAPISID1PHASH " + hash(it, origin, nowSeconds) }
        map["__Secure-3PAPISID"]?.let { parts += "SAPISID3PHASH " + hash(it, origin, nowSeconds) }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    /** Session identity YouTube embeds in its own page shell (ytcfg).
     *  Paste-cookie alone was not enough: WEB_REMIX browse/next only
     *  honour the account when the InnerTube session also carries
     *  visitorData + dataSyncId (onBehalfOfUser) + authUser, the same
     *  trio WebView-login apps capture from the login shell. We read
     *  them from music.youtube.com using the saved cookie itself, so
     *  no WebView/password is needed. Values are never logged. */
    data class PageSession(
        val loggedIn: Boolean,
        val visitorData: String?,
        val dataSyncId: String?,
        val authUser: String?,
        val clientVersion: String? = null,
        val hl: String? = null,
        val gl: String? = null,
    )

    internal fun parsePageSession(page: String): PageSession {
        fun cfg(key: String): String? =
            Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(page)?.groupValues?.get(1)
                ?.replace("\\u003d", "=")?.replace("\\u0026", "&")
                ?.takeIf { it.isNotBlank() }
        val authUser = Regex("\"SESSION_INDEX\"\\s*:\\s*\"?([0-9]+)").find(page)?.groupValues?.get(1)
        return PageSession(
            loggedIn = Regex("\"LOGGED_IN\"\\s*:\\s*true").containsMatchIn(page),
            visitorData = cfg("VISITOR_DATA"),
            dataSyncId = cfg("DATASYNC_ID")?.substringBefore("||")?.takeIf { it.isNotBlank() },
            authUser = authUser,
            clientVersion = cfg("INNERTUBE_CONTEXT_CLIENT_VERSION") ?: cfg("INNERTUBE_CLIENT_VERSION"),
            hl = cfg("INNERTUBE_CONTEXT_HL"),
            gl = cfg("INNERTUBE_CONTEXT_GL"),
        )
    }

    /** Core session cookie names a complete jar carries (BitChord/
     *  SimpMusic pattern). Names only; values are never logged. */
    internal fun missingCoreCookies(jar: String): List<String> {
        val map = parse(jar)
        val missing = mutableListOf<String>()
        if (map["SAPISID"].isNullOrBlank() && map["__Secure-3PAPISID"].isNullOrBlank())
            missing += "SAPISID"
        // ArchiveTune completeness: LOGIN_INFO + SAPISID variant.
        // SID/HSID/SSID are Google-domain cookies that may not be
        // readable from music/www; demanding them held capture 4-8s.
        if (map["LOGIN_INFO"].isNullOrBlank()) missing += "LOGIN_INFO"
        return missing
    }

    internal fun isYouTubeHost(host: String): Boolean =
        host == "youtube.com" || host.endsWith(".youtube.com")

    /** Origin must match the host: www requests with a music Origin made
     *  YouTube treat the cookie as anonymous (Mix stayed generic). */
    internal fun originForHost(host: String): String =
        if (host == "music.youtube.com") "https://music.youtube.com"
        else "https://www.youtube.com"

    /** Attaches the cookie only to YouTube hosts; anonymous otherwise. */
    fun okHttpClient(context: Context): OkHttpClient {
        val app = context.applicationContext
        return OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val cookie = if (suppressed) null else load(app)
            // Never attach the cookie to the player endpoint: the resolver
            // uses non-WEB clients there, and cookie+SAPISIDHASH on those
            // requests broke playback ("Source error") after Bos saved a
            // cookie. Cookie is for Beranda/search/Mix personalization;
            // stream resolve stays anonymous, googlevideo gets no cookie.
            val isPlayer = request.url.encodedPath.contains("/youtubei/v1/player")
            if (cookie == null || isPlayer || !isYouTubeHost(request.url.host)) {
                chain.proceed(request)
            } else {
                val origin = originForHost(request.url.host)
                val builder = request.newBuilder()
                    .header("Cookie", cookie)
                    .header("Origin", origin)
                    .header("X-Origin", origin)
                    .apply {
                        if (request.header("Referer") == null) header("Referer", "$origin/")
                        // Never hardcode AuthUser 0: wrong index = wrong
                        // account's Beranda/Mix. Send only captured index.
                        cachedSession?.authUser?.takeIf { it.isNotBlank() }
                            ?.let { header("X-Goog-AuthUser", it) }
                    }
                authorization(cookie, origin, System.currentTimeMillis() / 1000)?.let {
                    builder.header("Authorization", it)
                }
                chain.proceed(builder.build())
            }
        }).build()
    }
}

object ZeinthGraph {
    private lateinit var appContext: Context

    // Lazy: Application.onCreate must stay light so the first frame is not delayed
    // by Ktor/InnerTube construction. First access happens from UI work, not startup.
    val store: LocalStore by lazy { LocalStore(appContext) }
    val repository: MusicRepository by lazy { MusicRepository(appContext) }

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
    }
}

/** Short user-facing reason; never dump a raw stack-style message
 *  (build 58 showed Bos a full Ktor serialization paragraph). */
internal fun friendlyAuthError(error: Throwable): String {
    val msg = error.message.orEmpty()
    return when {
        msg.contains("prepare request body") || msg.contains("ContentNegotiation") ->
            "gagal menyiapkan permintaan akun, coba Muat ulang"
        msg.contains("401") || msg.contains("403") ->
            "sesi akun ditolak YouTube, coba Masuk YouTube lagi"
        error is java.io.IOException -> "jaringan bermasalah, coba Muat ulang"
        else -> msg.lineSequence().firstOrNull()?.take(100)?.takeIf { it.isNotBlank() }
            ?: "sesi akun bermasalah, coba Muat ulang"
    }
}


internal const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

enum class SessionProbe { VALID, INVALID, UNKNOWN }

/** FEmusic_home answers 200 for guests; FEmusic_mixed_for_you is
 *  login-only (SimpMusic pattern). 401 = session rejected. 403 or a
 *  missing flag is UNKNOWN, never proof to force logout. */
internal fun classifySessionProbe(status: Int, body: String): SessionProbe = when {
    status == 401 -> SessionProbe.INVALID
    status in 200..299 && Regex("\"logged_in\"\\s*:\\s*\"1\"").containsMatchIn(body) -> SessionProbe.VALID
    status in 200..299 && Regex("\"logged_in\"\\s*:\\s*\"0\"").containsMatchIn(body) -> SessionProbe.INVALID
    else -> SessionProbe.UNKNOWN
}

class MusicRepository(context: Context) {
    // Optional cookie interceptor only touches *.youtube.com; no cookie = anonymous.
    // InnerTubeX v0.14.0: its anonymous client installs ContentNegotiation
    // itself, but its authenticated client is httpClient.config{...} and
    // inherits ours. Without the plugin here every logged-in typed body
    // (BrowseBody home, NextBody Mix, SearchBody) dies client-side with
    // "Fail to prepare request body ... Kotlin reflection is not
    // available" before anything is sent (Bos build 58 screenshot), so
    // Beranda silently fell back anonymous. Install it exactly like
    // InnerTubeX's own anonymous client does.
    private val httpClient = HttpClient(OkHttp) {
        engine { preconfigured = CookieStore.okHttpClient(context) }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }
    private val innerTube = InnerTube(httpClient = httpClient)
    // InnerTubeX v0.14.0 (the latest release) exposes InnerTubeExtractor;
    // YouTubeStreams/WebViewTokenProvider only exist on its unreleased main.
    private fun extractor(client: HttpClient): InnerTubeExtractor {
        val tube = InnerTube(httpClient = client)
        val configStore = RemotePlayerConfigStore(client, PlayerConfigRepository.disabled())
        val cipher = YouTubeCipherService(client, configStore)
        return InnerTubeExtractor(
            YtConfigParserImpl(client, tube, configStore, cipherService = cipher),
            cipher,
            tube,
        )
    }
    private val streams = extractor(httpClient)
    // Fully anonymous twin: if anything cookie-related ever breaks a
    // resolve, playback falls back here instead of failing the song.
    private val anonStreams by lazy {
        extractor(HttpClient(OkHttp) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        })
    }
    private val appContext = context.applicationContext

    fun hasCookie(): Boolean = CookieStore.has(appContext)

    @Volatile private var sessionSyncedFor: String? = null
    @Volatile private var accountActive = false
    @Volatile private var webDataSyncId: String? = null
    @Volatile private var musicSession: CookieStore.PageSession? = null
    @Volatile private var lastAuthError: String? = null

    /** Root cause build 49: cookie only rode the OkHttp interceptor,
     *  while InnerTubeX session stayed anonymous (cookie/dataSyncId
     *  unset, useLoginForBrowse=false), so browse/next context had no
     *  onBehalfOfUser and Beranda/Mix stayed generic. Sync the real
     *  session identity before home/search/Mix. */
    private suspend fun syncCookieSession(force: Boolean = false) {
        if (CookieStore.suppressed) {
            innerTube.cookie = null; innerTube.useLoginForBrowse = false; innerTube.dataSyncId = null
            return
        }
        val cookie = CookieStore.load(appContext)
        if (cookie == null) {
            innerTube.cookie = null
            innerTube.useLoginForBrowse = false
            innerTube.dataSyncId = null
            sessionSyncedFor = null; accountActive = false; webDataSyncId = null
            return
        }
        if (!force && sessionSyncedFor == cookie) return
        innerTube.cookie = cookie
        innerTube.useLoginForBrowse = true
        val stored = CookieStore.loadSession(appContext)
        if (stored != null && !stored.dataSyncId.isNullOrBlank()) {
            musicSession = stored
            stored.visitorData?.let { innerTube.visitorData = it }
            innerTube.dataSyncId = stored.dataSyncId
            stored.authUser?.let { innerTube.authUser = it }
            webDataSyncId = stored.dataSyncId
            accountActive = true
            sessionSyncedFor = cookie
            return
        }
        val session = runCatching {
            val page = httpClient.get("https://music.youtube.com/") {
                header("User-Agent", DESKTOP_UA)
                header("Accept-Language", "id-ID")
            }.bodyAsText()
            CookieStore.parsePageSession(page)
        }.getOrNull()
        if (session != null) {
            musicSession = session
            session.visitorData?.let { innerTube.visitorData = it }
            innerTube.dataSyncId = session.dataSyncId
            session.authUser?.let { innerTube.authUser = it }
            webDataSyncId = session.dataSyncId
            // Honest indicator: only claim account detected when the
            // page shell itself says logged in AND gave a dataSyncId.
            accountActive = session.loggedIn && !session.dataSyncId.isNullOrBlank()
        } else {
            accountActive = false
        }
        sessionSyncedFor = cookie
    }

    /** Safe account check; also (re)syncs the InnerTube session. */
    suspend fun cookieAccountActive(): Boolean {
        if (!hasCookie()) return false
        syncCookieSession(force = true)
        if (!accountActive) return false
        // Prove it on a login-only endpoint; unknown keeps shell verdict.
        return when (probeMixedForYou()) {
            SessionProbe.VALID -> true
            SessionProbe.INVALID -> {
                accountActive = false
                lastAuthError = "sesi akun ditolak YouTube, coba Masuk YouTube lagi"
                false
            }
            SessionProbe.UNKNOWN -> true
        }
    }

    private suspend fun probeMixedForYou(): SessionProbe = runCatching {
        val session = musicSession
        val body = JSONObject()
            .put("context", JSONObject()
                .put("client", JSONObject()
                    .put("clientName", "WEB_REMIX")
                    .put("clientVersion", session?.clientVersion ?: "1.20241202.01.00")
                    .put("hl", session?.hl ?: "id").put("gl", session?.gl ?: "ID")
                    .apply { session?.visitorData?.let { put("visitorData", it) } })
                .apply {
                    session?.dataSyncId?.takeIf { it.isNotBlank() }?.let {
                        put("user", JSONObject().put("onBehalfOfUser", it))
                    }
                })
            .put("browseId", "FEmusic_mixed_for_you")
        val response = withTimeoutOrNull(15_000) {
            httpClient.post("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header("User-Agent", DESKTOP_UA)
                session?.visitorData?.let { header("X-Goog-Visitor-Id", it) }
                setBody(body.toString())
            }
        } ?: return SessionProbe.UNKNOWN
        classifySessionProbe(response.status.value, response.bodyAsText())
    }.getOrDefault(SessionProbe.UNKNOWN)

    /** Auth first; any failure/empty result retries fully anonymous so
     *  a rejected/expired session never breaks Cari/Beranda/Mix/link.
     *  Returns the value plus whether the anonymous retry served it. */
    private suspend fun <T> withAnonFallbackTracked(
        empty: (T) -> Boolean,
        block: suspend () -> T,
    ): Pair<T, Boolean> {
        val first = runCatching { block() }
        if (first.isSuccess && !empty(first.getOrThrow())) { lastAuthError = null; return first.getOrThrow() to false }
        lastAuthError = first.exceptionOrNull()?.let { friendlyAuthError(it) }
            ?: "hasil akun kosong"
        if (!hasCookie()) return first.getOrThrow() to false
        CookieStore.suppressed = true
        innerTube.cookie = null; innerTube.useLoginForBrowse = false; innerTube.dataSyncId = null
        try {
            return block() to true
        } catch (anonError: Exception) {
            if (anonError is kotlinx.coroutines.CancellationException) throw anonError
            throw ZeinthException(
                "Sesi akun ditolak YouTube dan jalur anonim juga gagal: " +
                    friendlyAuthError(anonError),
            )
        } finally {
            CookieStore.suppressed = false
            sessionSyncedFor = null
        }
    }

    private suspend fun <T> withAnonFallback(empty: (T) -> Boolean, block: suspend () -> T): T =
        withAnonFallbackTracked(empty, block).first

    suspend fun home(params: String? = null, forceRefresh: Boolean = false): HomeData {
        val (data, servedAnon) = withAnonFallbackTracked(empty = { it.sections.isEmpty() }) {
            homeInner(params, forceRefresh)
        }
        val loggedIn = hasCookie()
        return data.copy(
            fromAccount = loggedIn && !servedAnon && accountActive,
            accountRejected = loggedIn && servedAnon,
            accountError = if (loggedIn && servedAnon) lastAuthError else null,
        )
    }

    private suspend fun homeInner(params: String? = null, forceRefresh: Boolean = false): HomeData {
        syncCookieSession(force = forceRefresh)
        val page = innerTube.home(params)
        val sections = page.sections.mapNotNull { section ->
            val songs = section.items.mapNotNull { it.toSongOrNull() }.distinctBy { it.id }
            if (songs.isEmpty()) null else HomeSection(section.title ?: "Zeinth", songs)
        }
        return HomeData(page.chips.map { it.title to it.params }, sections)
    }

    suspend fun search(query: String): List<Song> =
        withAnonFallback(empty = { it.isEmpty() }) { searchInner(query) }

    private suspend fun searchInner(query: String): List<Song> {
        // Bos compares against YouTube main search, not YouTube Music:
        // YTM SONGS filter ranks/filters differently (same root cause as
        // the youtube.com Mix mismatch). Use WEB client search first,
        // preserving YouTube's own order; YTM is only a fallback.
        syncCookieSession()
        val main = runCatching { youtubeMainSearch(query) }.getOrNull()
        if (!main.isNullOrEmpty()) return main
        val page = innerTube.searchPage(query, SearchFilter.SONGS)
        var songs = page.items.mapNotNull { it.toSongOrNull() }
        var continuation = page.continuation
        var guard = 0
        while (continuation != null && guard++ < 3 && songs.size < 100) {
            val more = runCatching { innerTube.moreSearchResults(continuation) }.getOrNull() ?: break
            songs = songs + more.items.mapNotNull { it.toSongOrNull() }
            continuation = more.continuation
        }
        return songs.distinctBy { it.id }
    }

    /** Mix button: YouTube-main WEB Mix first (same generator as the
     *  youtube.com Mix Bos compares against, cookie-personalized when a
     *  cookie is saved); YouTube Music watchQueue only as fallback. */
    suspend fun mix(seed: Song): MixResult {
        val (inner, servedAnon) = withAnonFallbackTracked(empty = { it.songs.isEmpty() }) { mixInner(seed) }
        return if (servedAnon) inner.copy(sourceLabel = mixSourceLabel(true, false, true)) else inner
    }

    private suspend fun mixInner(seed: Song): MixResult {
        syncCookieSession()
        val account = hasCookie() && accountActive && !CookieStore.suppressed
        val main = runCatching { youtubeMainMix(seed.id, "RDAMVM" + seed.id) }
            .getOrNull()?.takeIf { it.songs.isNotEmpty() }
        if (main != null) {
            // Honest label: account only if www shell itself was logged in.
            return MixResult(main.songs, mixSourceLabel(true, account && main.accountServed, false))
        }
        val queue = innerTube.watchQueue(videoId = seed.id)
        val raw = queue.items.items.map { it.toSong() }.distinctBy { it.id }
        return MixResult(raw, mixSourceLabel(false, account, false))
    }

    /** Search box entry point: pasted links resolve to their songs, text searches as before.
     *  Link paths get the same anonymous fallback as Cari/Beranda/Mix:
     *  build 54 left them unguarded, so a rejected session turned Bos's
     *  Mix link into "Ada yang gagal" with no retry. */
    suspend fun searchInput(input: String): SearchOutcome {
        val target = YouTubeLinkParser.parse(input)
            ?: return SearchOutcome(songs = search(input.trim()))
        val (outcome, servedAnon) = withAnonFallbackTracked(empty = { it.songs.isEmpty() }) { searchLinkInner(target) }
        return if (servedAnon && outcome.sourceLabel != null)
            outcome.copy(sourceLabel = mixSourceLabel(true, false, true),
                subtitle = mixSourceLabel(true, false, true))
        else outcome
    }

    private suspend fun searchLinkInner(target: LinkTarget): SearchOutcome {
        syncCookieSession()
        return when (target) {
            is LinkTarget.Video -> {
                val queue = innerTube.watchQueue(videoId = target.videoId)
                val songs = queue.items.items.map { it.toSong() }.distinctBy { it.id }
                if (songs.isEmpty()) throw ZeinthException("Link lagu tidak menghasilkan lagu yang bisa diputar")
                SearchOutcome(
                    title = songs.firstOrNull { it.id == target.videoId }?.title,
                    songs = songs,
                    startIndex = songs.indexOfFirst { it.id == target.videoId }.coerceAtLeast(0),
                    fromLink = true,
                )
            }
            is LinkTarget.Playlist -> playlistOutcome(target)
            is LinkTarget.Album -> {
                val page = innerTube.albumPage(target.browseId)
                    ?: throw ZeinthException("Album dari link tidak ditemukan")
                var songs = page.songs.map { it.toSong() }
                var continuation = page.songsContinuation
                var guard = 0
                while (continuation != null && guard++ < 5 && songs.size < 300) {
                    val more = innerTube.moreItems(continuation)
                    songs = songs + more.items.mapNotNull { it.toSongOrNull() }
                    continuation = more.continuation
                }
                songs = songs.distinctBy { it.id }
                if (songs.isEmpty()) throw ZeinthException("Album dari link kosong")
                SearchOutcome(page.album.title, page.album.artists.joinToString(", ") { it.name }, songs, fromLink = true)
            }
        }
    }

    private suspend fun playlistOutcome(target: LinkTarget.Playlist): SearchOutcome {
        val kind = mixKind(target.playlistId)
        // RDCLAK is a curated finite playlist, not a radio: serve the
        // playlist itself, in order, never as an endless Mix.
        if (target.playlistId.startsWith("RD") && kind != MixKind.CURATED) {
            val seed = mixSeed(target.playlistId, target.videoId)
            // PlaylistId sent exactly as pasted; prefix never rewritten.
            // WEB generator first (youtube.com Mix), watchQueue fallback.
            val webMix = runCatching { youtubeMainMix(seed, target.playlistId) }.getOrNull()
            val fromWeb = !webMix?.songs.isNullOrEmpty()
            val songs = webMix?.songs?.takeIf { it.isNotEmpty() }
                ?: innerTube.watchQueue(videoId = seed, playlistId = target.playlistId)
                    .items.items.map { it.toSong() }.distinctBy { it.id }
            if (songs.isEmpty()) throw ZeinthException("Mix dari link kosong — coba lagi atau buka Mix dari lagu lain")
            val account = hasCookie() && accountActive && !CookieStore.suppressed
            // Honest label: account only when the www shell itself was
            // logged in; a YTM fallback never claims WEB account Mix.
            val label = mixSourceLabel(fromWeb, account && (webMix?.accountServed == true), false) +
                " • " + mixKindLabel(target.playlistId)
            return SearchOutcome(
                title = mixKindLabel(target.playlistId),
                subtitle = label,
                songs = songs,
                startIndex = seed?.let { id -> songs.indexOfFirst { it.id == id } }?.coerceAtLeast(0) ?: 0,
                fromLink = true,
                sourceLabel = label,
            )
        }
        val page = innerTube.playlistPage(target.playlistId)
            ?: throw ZeinthException("Playlist dari link tidak ditemukan atau privat")
        var songs = page.items.items.mapNotNull { it.toSongOrNull() }
        var continuation = page.items.continuation
        var guard = 0
        while (continuation != null && guard++ < 10 && songs.size < 500) {
            val more = innerTube.moreItems(continuation)
            songs = songs + more.items.mapNotNull { it.toSongOrNull() }
            continuation = more.continuation
        }
        songs = songs.distinctBy { it.id }
        if (songs.isEmpty()) throw ZeinthException("Playlist dari link kosong")
        return SearchOutcome(
            title = page.playlist.title,
            subtitle = page.playlist.author?.name ?: page.countText,
            songs = songs,
            startIndex = target.videoId?.let { id -> songs.indexOfFirst { it.id == id } }?.coerceAtLeast(0) ?: 0,
            fromLink = true,
        )
    }


    /** YouTube-main Mix panel (WEB client) for youtube.com RD links. */
    private data class WebMix(val songs: List<Song>, val accountServed: Boolean)
    private suspend fun youtubeMainMix(seed: String?, playlistId: String): WebMix {
        val shellUrl = if (seed != null)
            "https://www.youtube.com/watch?v=$seed&list=$playlistId&playnext=1"
        else "https://www.youtube.com/playlist?list=$playlistId"
        val page = httpClient.get(shellUrl) {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
            ?: throw IllegalStateException("Kunci YouTube tidak ditemukan")
        // Authenticated page shell carries the account-linked
        // visitorData + DATASYNC_ID; both belong in the context
        // (dropping them made Mix generic despite the cookie).
        val shell = CookieStore.parsePageSession(page)
        val visitor = shell.visitorData
        val version = Regex("\"INNERTUBE_CONTEXT_CLIENT_VERSION\":\"([^\"]+)\"")
            .find(page)?.groupValues?.get(1)
        // Visitor+datasync from the SAME www shell; onBehalf only when
        // that shell is really logged in (never during anon fallback).
        val datasync = if (!CookieStore.suppressed && shell.loggedIn) shell.dataSyncId else null
        val body = JSONObject()
            .put("context", webContext(visitor, datasync, version, shell.hl, shell.gl))
            .apply { if (seed != null) put("videoId", seed) }
            .put("playlistId", playlistId).put("params", "wAEB")
        val json = httpClient.post("https://www.youtube.com/youtubei/v1/next?key=$key&prettyPrint=false") {
            contentType(ContentType.Application.Json)
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
            header("Referer", shellUrl)
            visitor?.let { header("X-Goog-Visitor-Id", it) }
            setBody(body.toString())
        }.bodyAsText()
        val out = mutableListOf<Song>()
        fun textOf(o: JSONObject?): String {
            if (o == null) return ""
            o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
            val runs = o.optJSONArray("runs") ?: return ""
            return buildString { for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty()) }
        }
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("playlistPanelVideoRenderer")?.let { r ->
                        val id = r.optString("videoId")
                        if (id.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                            val artist = textOf(r.optJSONObject("longBylineText"))
                                .ifBlank { textOf(r.optJSONObject("shortBylineText")) }
                            val thumb = r.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                                ?.let { it.optJSONObject(it.length() - 1)?.optString("url") }
                            out += Song(id, textOf(r.optJSONObject("title")), artist, thumb)
                        }
                    }
                    node.keys().forEach { walk(node.opt(it)) }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(JSONObject(json))
        // One continuation page, original order preserved.
        val token = Regex("\"continuation\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
        if (token != null && out.size < 50) runCatching {
            val moreBody = JSONObject()
                .put("context", webContext(visitor, datasync, version, shell.hl, shell.gl))
                .put("continuation", token)
            val more = httpClient.post("https://www.youtube.com/youtubei/v1/next?key=$key&prettyPrint=false") {
                contentType(ContentType.Application.Json)
                header("User-Agent", DESKTOP_UA)
                header("Referer", shellUrl)
                visitor?.let { header("X-Goog-Visitor-Id", it) }
                setBody(moreBody.toString())
            }.bodyAsText()
            walk(JSONObject(more))
        }
        return WebMix(out.distinctBy { it.id }, datasync != null)
    }


    private suspend fun youtubeWebSession(pageUrl: String): Pair<String, String?> {
        val page = httpClient.get(pageUrl) {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
            ?: throw IllegalStateException("Kunci YouTube tidak ditemukan")
        val visitor = CookieStore.parsePageSession(page).visitorData
        return key to visitor
    }

    internal fun webContext(
        visitor: String?, dataSyncId: String? = webDataSyncId, version: String? = null,
        hl: String? = null, gl: String? = null,
    ): JSONObject =
        JSONObject().put("client", JSONObject()
            .put("clientName", "WEB").put("clientVersion", version ?: "2.20241202.01.00")
            .put("hl", hl ?: "id").put("gl", gl ?: "ID").apply { visitor?.let { put("visitorData", it) } })
            .apply {
                dataSyncId?.takeIf { it.isNotBlank() }?.let {
                    put("user", JSONObject().put("onBehalfOfUser", it))
                }
            }

    /** YouTube-main search (WEB client), order preserved as YouTube ranks it. */
    private suspend fun youtubeMainSearch(query: String): List<Song> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val (key, visitor) = youtubeWebSession("https://www.youtube.com/results?search_query=$encoded")
        val body = JSONObject().put("context", webContext(visitor)).put("query", query)
        val json = httpClient.post("https://www.youtube.com/youtubei/v1/search?key=$key&prettyPrint=false") {
            contentType(ContentType.Application.Json)
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
            visitor?.let { header("X-Goog-Visitor-Id", it) }
            setBody(body.toString())
        }.bodyAsText()
        val out = mutableListOf<Song>()
        fun textOf(o: JSONObject?): String {
            if (o == null) return ""
            o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
            o.optString("content").takeIf { it.isNotBlank() }?.let { return it }
            val runs = o.optJSONArray("runs") ?: return ""
            return buildString { for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty()) }
        }
        fun thumbOf(r: JSONObject): String? =
            r.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?.let { it.optJSONObject(it.length() - 1)?.optString("url") }
                ?: r.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
                    ?.optJSONObject("image")?.optJSONArray("sources")
                    ?.let { it.optJSONObject(it.length() - 1)?.optString("url") }
        fun durationOf(r: JSONObject): Int? {
            val text = textOf(r.optJSONObject("lengthText"))
            val parts = text.split(":").mapNotNull { it.toIntOrNull() }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> null
            }
        }
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("videoRenderer")?.let { r ->
                        val id = r.optString("videoId")
                        val title = textOf(r.optJSONObject("title"))
                        if (id.matches(Regex("[A-Za-z0-9_-]{11}")) && title.isNotBlank()) {
                            val artist = textOf(r.optJSONObject("ownerText"))
                                .ifBlank { textOf(r.optJSONObject("longBylineText")) }
                                .ifBlank { textOf(r.optJSONObject("shortBylineText")) }
                            out += Song(id, title, artist.ifBlank { "YouTube" }, thumbOf(r), durationOf(r))
                        }
                    }
                    node.keys().forEach { walk(node.opt(it)) }
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(JSONObject(json))
        return out.distinctBy { it.id }.take(50)
    }

    private val resolvedCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, ExtractedStream>>()

    suspend fun resolve(songId: String): ExtractedStream {
        resolvedCache[songId]?.let { (at, stream) ->
            if (System.currentTimeMillis() - at < 30 * 60_000L) return stream
        }
        val hints = ContentHints(wantVideo = false, sabrFirst = false)
        // Playback never needs the account. Bos after login: RELA
        // stuck loading 0:00 - the authenticated extractor ran
        // first with no timeout, so a hung cookie-bearing request
        // never reached the anonymous fallback. Anonymous first,
        // each attempt bounded, account path only as last resort.
        val stream = withTimeoutOrNull(15_000) {
            runCatching { anonStreams.extract(songId, hints) }.getOrNull()
        } ?: withTimeoutOrNull(15_000) {
            runCatching { streams.extract(songId, hints) }.getOrNull()
        } ?: throw IllegalStateException("No playable stream for $songId")
        if (resolvedCache.size > 64) resolvedCache.clear()
        resolvedCache[songId] = System.currentTimeMillis() to stream
        return stream
    }

    /** Drop a cached resolve so a retry fetches a fresh stream URL (expired
     *  googlevideo URLs are a common cause of mid-song player errors). */
    fun invalidate(songId: String) { resolvedCache.remove(songId) }

    suspend fun prewarm() = runCatching { anonStreams.prewarm() }

    private fun YTItem.toSongOrNull(): Song? = (this as? SongItem)?.toSong()

    private fun SongItem.toSong(): Song = Song(
        id = id,
        title = title,
        artist = artists.joinToString(", ") { it.name }.ifBlank { "YouTube Music" },
        thumbnail = thumbnail,
        durationSeconds = durationSeconds,
    )
}
