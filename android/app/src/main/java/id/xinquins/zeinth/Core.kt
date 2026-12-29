package id.xinquins.zeinth

import android.app.Application
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import java.security.KeyStore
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import org.json.JSONArray
import org.json.JSONObject

class ZeinthApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        LegacySessionCleanup.clear(this)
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

/** Home is always anonymous: Zeinth has no login/account session. */
data class HomeData(
    val chips: List<Pair<String, String?>>,
    val sections: List<HomeSection>,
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
        "Tempel link YouTube/Spotify: lagu, playlist, album, Mix", "Putar semua", "Dari link", "lagu", "Pengaturan",
    )
    AppLanguage.EN -> Strings(
        "Home", "Search", "History", "Fast music, straight from your phone",
        "Search songs or paste a link", "Search", "Loading…", "Retry",
        "Favorites", "Recently played", "No saved songs yet. Tap the heart on a song to save it.",
        "Queue", "Now playing",
        "Mix", "Language", "Device cache on", "Play", "Pause",
        "Next", "Previous", "Shuffle", "Repeat", "Favorite", "Something failed",
        "Made for you", "Start Mix", "Close",
        "Paste a YouTube/Spotify song, playlist, album, or Mix link", "Play all", "From link", "songs", "Settings",
    )
}

/** What a pasted YouTube / YouTube Music link points at. */
sealed interface LinkTarget {
    data class Video(val videoId: String, val playlistId: String? = null) : LinkTarget
    data class Playlist(val playlistId: String, val videoId: String? = null, val fromYouTubeMain: Boolean = false) : LinkTarget
    data class Album(val browseId: String) : LinkTarget
    data class Spotify(val kind: String, val id: String) : LinkTarget
}

data class SearchOutcome(
    val title: String? = null,
    val subtitle: String? = null,
    val songs: List<Song> = emptyList(),
    val startIndex: Int = 0,
    val fromLink: Boolean = false,
    val sourceLabel: String? = null,
)

/** Honest Mix source: anonymous WEB generator or anonymous YTM fallback. */
data class MixResult(val songs: List<Song>, val sourceLabel: String)

internal fun mixSourceLabel(fromWeb: Boolean): String =
    if (fromWeb) "Mix anonim" else "Mix YouTube Music cadangan (anonim)"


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

/**
 * Spotify links Bos pastes: open.spotify.com/track|playlist|album/<id>
 * (also /intl-xx/ and /embed/ forms, ?si= share params) and
 * spotify:track:<id> URIs. Spotube pattern, written our own way:
 * Spotify supplies metadata only; playback is matched on YouTube.
 * No Spotify account, no client secret, nothing stored.
 */
object SpotifyLinkParser {
    private val uriRegex = Regex("""spotify:(track|playlist|album):([A-Za-z0-9]{10,})""", RegexOption.IGNORE_CASE)
    private val urlRegex = Regex(
        """(?:https?://)?open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(track|playlist|album)/([A-Za-z0-9]{10,})""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(input: String): LinkTarget.Spotify? {
        val cleaned = input.trim().replace("&amp;", "&")
        uriRegex.find(cleaned)?.let {
            return LinkTarget.Spotify(it.groupValues[1].lowercase(), it.groupValues[2])
        }
        urlRegex.find(cleaned)?.let {
            return LinkTarget.Spotify(it.groupValues[1].lowercase(), it.groupValues[2])
        }
        return null
    }
}

data class SpotifyTrack(
    val title: String,
    val artist: String,
    val durationSeconds: Int? = null,
    val cover: String? = null,
)

data class SpotifyEntity(
    val name: String?,
    val subtitle: String?,
    val tracks: List<SpotifyTrack>,
)

/**
 * Parses Spotify's public embed page __NEXT_DATA__ JSON. The embed
 * entity carries name/subtitle/coverArt and, for playlist/album, a
 * trackList (first 100 tracks) of title/subtitle/duration. Pure
 * function so the shape is unit-tested without network.
 */
internal fun parseSpotifyEmbed(html: String): SpotifyEntity? {
    val json = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1) ?: return null
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
    fun findEntity(node: Any?, depth: Int): JSONObject? {
        if (depth > 8) return null
        return when (node) {
            is JSONObject -> {
                val entity = node.optJSONObject("entity")
                if (entity != null && (entity.has("trackList") || entity.has("title") || entity.has("name"))) entity
                else node.keys().asSequence().firstNotNullOfOrNull { findEntity(node.opt(it), depth + 1) }
            }
            is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { findEntity(node.opt(it), depth + 1) }
            else -> null
        }
    }
    val entity = findEntity(root, 0) ?: return null
    fun coverOf(o: JSONObject?): String? {
        val sources = o?.optJSONObject("coverArt")?.optJSONArray("sources") ?: return null
        var best: String? = null
        for (i in 0 until sources.length()) {
            val url = sources.optJSONObject(i)?.optString("url")?.takeIf { it.startsWith("https://") }
            if (url != null) best = url
        }
        return best
    }
    fun trackOf(o: JSONObject, fallbackCover: String?): SpotifyTrack? {
        val title = o.optString("title").ifBlank { o.optString("name") }
        if (title.isBlank()) return null
        val artist = o.optString("subtitle").ifBlank {
            val artists = o.optJSONArray("artists")
            if (artists == null) "" else buildString {
                for (i in 0 until artists.length()) {
                    val name = artists.optJSONObject(i)?.optString("name").orEmpty()
                    if (name.isNotBlank()) { if (isNotEmpty()) append(", "); append(name) }
                }
            }
        }
        val durationMs = o.optLong("duration", 0L)
        return SpotifyTrack(
            title = title,
            artist = artist.ifBlank { "Spotify" },
            durationSeconds = (durationMs / 1000).toInt().takeIf { it > 0 },
            cover = coverOf(o) ?: fallbackCover,
        )
    }
    val entityCover = coverOf(entity)
    val list = entity.optJSONArray("trackList")
    val tracks = if (list != null && list.length() > 0) {
        (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let { t -> trackOf(t, entityCover) } }
    } else {
        listOfNotNull(trackOf(entity, entityCover))
    }
    if (tracks.isEmpty()) return null
    return SpotifyEntity(
        name = entity.optString("name").ifBlank { entity.optString("title") }.takeIf { it.isNotBlank() },
        subtitle = entity.optString("subtitle").takeIf { it.isNotBlank() },
        tracks = tracks,
    )
}

/** Anonymous access token Spotify embeds in its public pages, if present. */
internal fun parseSpotifyAnonymousToken(html: String): String? =
    Regex(""""accessToken"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
        ?.takeIf { it.length > 20 }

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

/**
 * One-way cleanup for builds that had YouTube login.
 *
 * Bos removed login entirely: no account UI, no stored session, and no
 * cookie is attached to Beranda/Cari/Mix/playback. On every start this
 * deletes the old encrypted-session preferences and its Keystore key,
 * then clears the WebView cookie jar/storage in the background so a
 * previous Google session cannot linger or be reused. Favorites,
 * history, language, cache, playback, and update data are untouched.
 * Idempotent and best-effort: a device without a WebView provider must
 * still start normally.
 */
object LegacySessionCleanup {
    internal const val PREFS = "zeinth-cookie"
    internal const val KEY_ALIAS = "zeinth-cookie-key"

    fun clear(context: Context) {
        val app = context.applicationContext
        // Synchronous: the encrypted session must be gone before any
        // repository request can be made. commit() (not apply()) so the
        // deletion is durable even if the process dies right after.
        runCatching {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
        runCatching { app.deleteSharedPreferences(PREFS) }
        runCatching {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
        // WebView provider init can be slow on low-RAM phones; the jar is
        // never read by this build, so clear it off the startup path.
        // Repeated on each launch until it succeeds.
        Thread({
            runCatching {
                CookieManager.getInstance().removeAllCookies {
                    runCatching { CookieManager.getInstance().flush() }
                }
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
        }, "zeinth-session-cleanup").apply { isDaemon = true }.start()
    }
}

object ZeinthGraph {
    private lateinit var appContext: Context

    // Lazy: Application.onCreate must stay light so the first frame is not delayed
    // by Ktor/InnerTube construction. First access happens from UI work, not startup.
    val store: LocalStore by lazy { LocalStore(appContext) }
    val repository: MusicRepository by lazy { MusicRepository() }

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
    }
}

/** Short user-facing reason; never dump a raw stack-style message. */
internal fun friendlyError(error: Throwable): String {
    val msg = error.message.orEmpty()
    return when {
        msg.contains("prepare request body") || msg.contains("ContentNegotiation") ->
            "gagal menyiapkan permintaan, coba Muat ulang"
        msg.contains("401") || msg.contains("403") ->
            "permintaan anonim ditolak YouTube, coba Muat ulang"
        error is java.io.IOException -> "jaringan bermasalah, coba Muat ulang"
        else -> msg.lineSequence().firstOrNull()?.take(100)?.takeIf { it.isNotBlank() }
            ?: "ada yang bermasalah, coba Muat ulang"
    }
}


internal const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/** Anonymous page-shell fields only. Identity fields that may be
 *  present in YouTube's page are deliberately never parsed/stored. */
internal data class AnonymousShell(
    val visitorData: String?,
    val clientVersion: String?,
    val hl: String?,
    val gl: String?,
)

internal fun parseAnonymousShell(page: String): AnonymousShell {
    fun cfg(key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(page)?.groupValues?.get(1)
            ?.replace("\u003d", "=")?.replace("\u0026", "&")
            ?.takeIf { it.isNotBlank() }
    return AnonymousShell(
        visitorData = cfg("VISITOR_DATA"),
        clientVersion = cfg("INNERTUBE_CONTEXT_CLIENT_VERSION") ?: cfg("INNERTUBE_CLIENT_VERSION"),
        hl = cfg("INNERTUBE_CONTEXT_HL"),
        gl = cfg("INNERTUBE_CONTEXT_GL"),
    )
}


internal fun webContext(
    visitor: String?, version: String? = null,
    hl: String? = null, gl: String? = null,
): JSONObject =
    JSONObject().put("client", JSONObject()
        .put("clientName", "WEB").put("clientVersion", version ?: "2.20241202.01.00")
        .put("hl", hl ?: "id").put("gl", gl ?: "ID").apply { visitor?.let { put("visitorData", it) } })


class MusicRepository {
    // Anonymous only. No login, no stored cookie, and no Authorization
    // header is ever attached. ContentNegotiation is still installed
    // exactly like InnerTubeX's own client so typed InnerTube bodies
    // (home/search/Mix/link) serialize correctly.
    private val httpClient = HttpClient(OkHttp) {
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
    // Second fully anonymous extractor: playback keeps a fallback path
    // without ever needing an account session.
    private val anonStreams by lazy {
        extractor(HttpClient(OkHttp) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        })
    }

    suspend fun home(params: String? = null, forceRefresh: Boolean = false): HomeData =
        homeInner(params, forceRefresh)

    private suspend fun homeInner(params: String? = null, forceRefresh: Boolean = false): HomeData {
        // forceRefresh is kept for the UI retry path; anonymous home has
        // no session to resync.
        val page = innerTube.home(params)
        val sections = page.sections.mapNotNull { section ->
            val songs = section.items.mapNotNull { it.toSongOrNull() }.distinctBy { it.id }
            if (songs.isEmpty()) null else HomeSection(section.title ?: "Zeinth", songs)
        }
        return HomeData(page.chips.map { it.title to it.params }, sections)
    }

    suspend fun search(query: String): List<Song> = searchInner(query)

    private suspend fun searchInner(query: String): List<Song> {
        // Bos compares against YouTube main search, not YouTube Music:
        // YTM SONGS filter ranks/filters differently (same root cause as
        // the youtube.com Mix mismatch). Use WEB client search first,
        // preserving YouTube's own order; YTM is only a fallback.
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

    /** Mix button: anonymous YouTube-main WEB Mix first (same generator
     *  family as the youtube.com Mix Bos compares against, but without
     *  any account personalization); YouTube Music watchQueue fallback. */
    suspend fun mix(seed: Song): MixResult {
        val main = runCatching { youtubeMainMix(seed.id, "RDAMVM" + seed.id) }
            .getOrNull()?.takeIf { it.isNotEmpty() }
        if (main != null) return MixResult(main, mixSourceLabel(true))
        val queue = innerTube.watchQueue(videoId = seed.id)
        val raw = queue.items.items.map { it.toSong() }.distinctBy { it.id }
        return MixResult(raw, mixSourceLabel(false))
    }

    /** Search box entry point: pasted links resolve anonymously to
     *  their songs; plain text searches as before. */
    suspend fun searchInput(input: String): SearchOutcome {
        SpotifyLinkParser.parse(input)?.let { return spotifyOutcome(it) }
        val target = YouTubeLinkParser.parse(input)
            ?: return spotifySearchOutcome(input.trim())
        return searchLinkInner(target)
    }

    /**
     * Plain-text search via Spotify's catalog first (Spotube pattern:
     * Spotify metadata, YouTube playback), matched track by track.
     * Uses only the anonymous token from Spotify's public embed page;
     * if that route is unavailable, falls back to YouTube search so
     * Cari never breaks. The source is labelled honestly.
     */
    private suspend fun spotifySearchOutcome(query: String): SearchOutcome {
        val tracks = runCatching { spotifyCatalogSearch(query) }.getOrNull().orEmpty()
        if (tracks.isNotEmpty()) {
            val songs = matchSpotifyTracks(tracks)
            if (songs.isNotEmpty()) {
                return SearchOutcome(
                    title = "Spotify",
                    subtitle = "Hasil Spotify • diputar dari YouTube",
                    songs = songs,
                    fromLink = true,
                    sourceLabel = "Spotify",
                )
            }
        }
        return SearchOutcome(songs = search(query))
    }

    private var spotifyToken: Pair<Long, String>? = null

    private suspend fun spotifyAnonymousToken(): String? {
        spotifyToken?.let { (at, token) ->
            if (System.currentTimeMillis() - at < 25 * 60_000L) return token
        }
        // Any public embed page carries an anonymous session token.
        val html = httpClient.get("https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M") {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val token = parseSpotifyAnonymousToken(html) ?: return null
        spotifyToken = System.currentTimeMillis() to token
        return token
    }

    private suspend fun spotifyCatalogSearch(query: String): List<SpotifyTrack> {
        val token = spotifyAnonymousToken() ?: return emptyList()
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val json = httpClient.get(
            "https://api.spotify.com/v1/search?q=$encoded&type=track&limit=20&market=ID",
        ) {
            header("Authorization", "Bearer $token")
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val items = JSONObject(json).optJSONObject("tracks")?.optJSONArray("items")
            ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val title = item.optString("name").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val artists = item.optJSONArray("artists")
            val artist = if (artists == null) "Spotify" else buildString {
                for (j in 0 until artists.length()) {
                    val name = artists.optJSONObject(j)?.optString("name").orEmpty()
                    if (name.isNotBlank()) { if (isNotEmpty()) append(", "); append(name) }
                }
            }.ifBlank { "Spotify" }
            val images = item.optJSONObject("album")?.optJSONArray("images")
            val cover = images?.optJSONObject(0)?.optString("url")
                ?.takeIf { it.startsWith("https://") }
            SpotifyTrack(
                title = title,
                artist = artist,
                durationSeconds = (item.optLong("duration_ms", 0L) / 1000).toInt().takeIf { it > 0 },
                cover = cover,
            )
        }
    }

    /** Spotify track/playlist/album link via the public embed page. */
    private suspend fun spotifyOutcome(target: LinkTarget.Spotify): SearchOutcome {
        val html = httpClient.get("https://open.spotify.com/embed/${target.kind}/${target.id}") {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val entity = parseSpotifyEmbed(html)
            ?: throw ZeinthException("Link Spotify tidak terbaca — pastikan playlist/lagunya publik")
        val songs = matchSpotifyTracks(entity.tracks.take(100))
        if (songs.isEmpty()) throw ZeinthException("Lagu Spotify tidak ketemu pasangannya di YouTube")
        val kindLabel = when (target.kind) {
            "track" -> "Lagu Spotify"
            "album" -> "Album Spotify"
            else -> "Playlist Spotify"
        }
        val capped = if (entity.tracks.size >= 100) " • 100 lagu pertama" else ""
        return SearchOutcome(
            title = entity.name ?: kindLabel,
            subtitle = listOfNotNull(entity.subtitle, "$kindLabel • diputar dari YouTube$capped")
                .joinToString(" • "),
            songs = songs,
            fromLink = true,
            sourceLabel = "Spotify",
        )
    }

    /**
     * Match Spotify metadata to playable YouTube songs, in order, with
     * bounded parallelism so a 100-track playlist does not fire 100
     * searches at once. Spotify title/artist/cover are kept (Spotube
     * pattern); only the playable id comes from YouTube.
     */
    private suspend fun matchSpotifyTracks(tracks: List<SpotifyTrack>): List<Song> = coroutineScope {
        val gate = Semaphore(6)
        tracks.map { track ->
            async {
                gate.withPermit {
                    withTimeoutOrNull(20_000) {
                        runCatching { matchSpotifyTrack(track) }.getOrNull()
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun matchSpotifyTrack(track: SpotifyTrack): Song? {
        val page = innerTube.searchPage("${track.artist} ${track.title}", SearchFilter.SONGS)
        val candidates = page.items.mapNotNull { it.toSongOrNull() }
        if (candidates.isEmpty()) return null
        fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ")
            .split(' ').filter { it.length > 2 }.toSet()
        val wantTitle = norm(track.title)
        val wantArtist = norm(track.artist)
        val best = candidates.maxByOrNull { song ->
            var score = 0
            score += norm(song.title).intersect(wantTitle).size * 3
            score += norm(song.artist).intersect(wantArtist).size * 2
            val want = track.durationSeconds
            val got = song.durationSeconds
            if (want != null && got != null) {
                val diff = kotlin.math.abs(want - got)
                score += when {
                    diff <= 3 -> 5
                    diff <= 8 -> 3
                    diff <= 20 -> 1
                    else -> -4
                }
            }
            score
        } ?: return null
        return Song(
            id = best.id,
            title = track.title,
            artist = track.artist,
            thumbnail = track.cover ?: best.thumbnail,
            durationSeconds = track.durationSeconds ?: best.durationSeconds,
        )
    }

    private suspend fun searchLinkInner(target: LinkTarget): SearchOutcome {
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
            is LinkTarget.Spotify -> spotifyOutcome(target)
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
            val fromWeb = !webMix.isNullOrEmpty()
            val songs = webMix?.takeIf { it.isNotEmpty() }
                ?: innerTube.watchQueue(videoId = seed, playlistId = target.playlistId)
                    .items.items.map { it.toSong() }.distinctBy { it.id }
            if (songs.isEmpty()) throw ZeinthException("Mix dari link kosong — coba lagi atau buka Mix dari lagu lain")
            val label = mixSourceLabel(fromWeb) + " • " + mixKindLabel(target.playlistId)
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
    private suspend fun youtubeMainMix(seed: String?, playlistId: String): List<Song> {
        val shellUrl = if (seed != null)
            "https://www.youtube.com/watch?v=$seed&list=$playlistId&playnext=1"
        else "https://www.youtube.com/playlist?list=$playlistId"
        val page = httpClient.get(shellUrl) {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
            ?: throw IllegalStateException("Kunci YouTube tidak ditemukan")
        val shell = parseAnonymousShell(page)
        val visitor = shell.visitorData
        val version = shell.clientVersion
        val body = JSONObject()
            .put("context", webContext(visitor, version, shell.hl, shell.gl))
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
                .put("context", webContext(visitor, version, shell.hl, shell.gl))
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
        return out.distinctBy { it.id }
    }


    private suspend fun youtubeWebShell(pageUrl: String): Pair<String, String?> {
        val page = httpClient.get(pageUrl) {
            header("User-Agent", DESKTOP_UA)
            header("Accept-Language", "id-ID")
        }.bodyAsText()
        val key = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
            ?: throw IllegalStateException("Kunci YouTube tidak ditemukan")
        val visitor = parseAnonymousShell(page).visitorData
        return key to visitor
    }

    /** YouTube-main search (WEB client), order preserved as YouTube ranks it. */
    private suspend fun youtubeMainSearch(query: String): List<Song> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val (key, visitor) = youtubeWebShell("https://www.youtube.com/results?search_query=$encoded")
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
        // Playback is anonymous. Each extractor attempt is bounded so a
        // hung request cannot strand the song at 0:00; the second
        // anonymous extractor is only a transient-failure fallback.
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
