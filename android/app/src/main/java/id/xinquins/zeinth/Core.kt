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
import io.ktor.client.engine.okhttp.OkHttp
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
data class HomeData(val chips: List<Pair<String, String?>>, val sections: List<HomeSection>)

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
)

fun stringsFor(language: AppLanguage): Strings = when (language) {
    AppLanguage.ID -> Strings(
        "Beranda", "Cari", "Koleksi", "Musik sat-set, langsung dari HP kamu",
        "Cari lagu atau tempel link", "Cari", "Memuat…", "Coba lagi",
        "Favorit", "Terakhir diputar", "Belum ada lagu tersimpan. Ketuk hati pada lagu untuk menyimpannya.",
        "Antrean", "Sedang diputar",
        "Mix", "Bahasa", "Cache perangkat aktif", "Putar", "Jeda",
        "Berikutnya", "Sebelumnya", "Acak", "Ulangi", "Favorit", "Ada yang gagal",
        "Buat kamu", "Mulai Mix", "Tutup",
        "Tempel link lagu, playlist, album, atau Mix juga bisa", "Putar semua", "Dari link", "lagu",
    )
    AppLanguage.EN -> Strings(
        "Home", "Search", "Collection", "Fast music, straight from your phone",
        "Search songs or paste a link", "Search", "Loading…", "Retry",
        "Favorites", "Recently played", "No saved songs yet. Tap the heart on a song to save it.",
        "Queue", "Now playing",
        "Mix", "Language", "Device cache on", "Play", "Pause",
        "Next", "Previous", "Shuffle", "Repeat", "Favorite", "Something failed",
        "Made for you", "Start Mix", "Close",
        "Paste a song, playlist, album, or Mix link too", "Play all", "From link", "songs",
    )
}

/** What a pasted YouTube / YouTube Music link points at. */
sealed interface LinkTarget {
    data class Video(val videoId: String, val playlistId: String? = null) : LinkTarget
    data class Playlist(val playlistId: String, val videoId: String? = null) : LinkTarget
    data class Album(val browseId: String) : LinkTarget
}

data class SearchOutcome(
    val title: String? = null,
    val subtitle: String? = null,
    val songs: List<Song> = emptyList(),
    val startIndex: Int = 0,
    val fromLink: Boolean = false,
)

/**
 * Parses links Bos pastes into search: watch?v=, youtu.be/, shorts/, live/,
 * playlist?list=, watch?list=RD.. (Mix), browse/MPREb.. (album).
 * Only YouTube hosts are accepted; anything else stays a normal search.
 */
object YouTubeLinkParser {
    private val urlRegex = Regex("""https?://[^\s<>"']+|(?:www\.|m\.|music\.)?youtube\.com/[^\s<>"']+|youtu\.be/[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val idRegex = Regex("""[A-Za-z0-9_-]{6,}""")

    fun parse(input: String): LinkTarget? {
        val raw = urlRegex.find(input.trim())?.value?.trimEnd('.', ',', ')', ']', '"', '\'') ?: return null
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
        val list = valid(params["list"])
        val video = valid(params["v"])
        if (isShort) {
            val id = valid(segments.firstOrNull()) ?: return null
            return if (list != null) LinkTarget.Playlist(list, id) else LinkTarget.Video(id)
        }
        return when (segments.firstOrNull()?.lowercase()) {
            "watch" -> when {
                video != null && list != null -> LinkTarget.Playlist(list, video)
                video != null -> LinkTarget.Video(video)
                list != null -> LinkTarget.Playlist(list)
                else -> null
            }
            "playlist" -> list?.let { LinkTarget.Playlist(it, video) }
            "shorts", "live", "embed", "v" -> valid(segments.getOrNull(1))?.let {
                if (list != null) LinkTarget.Playlist(list, it) else LinkTarget.Video(it)
            }
            "browse" -> valid(segments.getOrNull(1))?.let { browse ->
                when {
                    browse.startsWith("MPRE") -> LinkTarget.Album(browse)
                    browse.startsWith("VL") -> LinkTarget.Playlist(browse.removePrefix("VL"), video)
                    else -> null
                }
            }
            else -> null
        }
    }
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
        val current = favorites().toMutableList()
        if (!current.removeAll { it.id == song.id }) current.add(0, song)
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

class MusicRepository(context: Context) {
    private val httpClient = HttpClient(OkHttp)
    private val innerTube = InnerTube(httpClient = httpClient)
    // InnerTubeX v0.14.0 (the latest release) exposes InnerTubeExtractor;
    // YouTubeStreams/WebViewTokenProvider only exist on its unreleased main.
    private val streams = run {
        val configStore = RemotePlayerConfigStore(httpClient, PlayerConfigRepository.disabled())
        val cipher = YouTubeCipherService(httpClient, configStore)
        InnerTubeExtractor(
            YtConfigParserImpl(httpClient, innerTube, configStore, cipherService = cipher),
            cipher,
            innerTube,
        )
    }

    suspend fun home(params: String? = null): HomeData {
        val page = innerTube.home(params)
        val sections = page.sections.mapNotNull { section ->
            val songs = section.items.mapNotNull { it.toSongOrNull() }.distinctBy { it.id }
            if (songs.isEmpty()) null else HomeSection(section.title ?: "Zeinth", songs)
        }
        return HomeData(page.chips.map { it.title to it.params }, sections)
    }

    suspend fun search(query: String): List<Song> {
        // Keep YouTube Music's own ranking/order; pull continuation pages so
        // results match what Bos sees on YouTube instead of a short first page.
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

    /** Mix: YouTube Music watch queue seeded by one song, like the web Mix. */
    suspend fun mix(seed: Song): List<Song> {
        val queue = innerTube.watchQueue(videoId = seed.id)
        val songs = queue.items.items.map { it.toSong() }.distinctBy { it.id }
        return if (songs.any { it.id == seed.id }) songs else listOf(seed) + songs
    }

    /** Search box entry point: pasted links resolve to their songs, text searches as before. */
    suspend fun searchInput(input: String): SearchOutcome {
        val target = YouTubeLinkParser.parse(input)
            ?: return SearchOutcome(songs = search(input.trim()))
        return when (target) {
            is LinkTarget.Video -> {
                val queue = innerTube.watchQueue(videoId = target.videoId)
                val songs = queue.items.items.map { it.toSong() }.distinctBy { it.id }
                if (songs.isEmpty()) throw IllegalStateException("Link lagu tidak menghasilkan lagu yang bisa diputar")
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
                    ?: throw IllegalStateException("Album dari link tidak ditemukan")
                var songs = page.songs.map { it.toSong() }
                var continuation = page.songsContinuation
                var guard = 0
                while (continuation != null && guard++ < 5 && songs.size < 300) {
                    val more = innerTube.moreItems(continuation)
                    songs = songs + more.items.mapNotNull { it.toSongOrNull() }
                    continuation = more.continuation
                }
                songs = songs.distinctBy { it.id }
                if (songs.isEmpty()) throw IllegalStateException("Album dari link kosong")
                SearchOutcome(page.album.title, page.album.artists.joinToString(", ") { it.name }, songs, fromLink = true)
            }
        }
    }

    private suspend fun playlistOutcome(target: LinkTarget.Playlist): SearchOutcome {
        val isMix = target.playlistId.startsWith("RD")
        if (isMix) {
            // Mix link youtube.com/playlist?list=RD<videoId> has no v= param:
            // the seed video id is the RD suffix. Passing only playlistId
            // returned a different list than YouTube, so seed explicitly.
            val seed = target.videoId ?: target.playlistId.removePrefix("RD")
                .takeIf { it.length == 11 && it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            val queue = innerTube.watchQueue(videoId = seed, playlistId = target.playlistId)
            val songs = queue.items.items.map { it.toSong() }.distinctBy { it.id }
            if (songs.isEmpty()) throw IllegalStateException("Mix dari link kosong")
            return SearchOutcome(
                title = "Mix",
                songs = songs,
                startIndex = seed?.let { id -> songs.indexOfFirst { it.id == id } }?.coerceAtLeast(0) ?: 0,
                fromLink = true,
            )
        }
        val page = innerTube.playlistPage(target.playlistId)
            ?: throw IllegalStateException("Playlist dari link tidak ditemukan atau privat")
        var songs = page.items.items.mapNotNull { it.toSongOrNull() }
        var continuation = page.items.continuation
        var guard = 0
        while (continuation != null && guard++ < 10 && songs.size < 500) {
            val more = innerTube.moreItems(continuation)
            songs = songs + more.items.mapNotNull { it.toSongOrNull() }
            continuation = more.continuation
        }
        // Keep playlist order and duplicates Bos put there; only drop exact repeats from paging overlap.
        songs = songs.distinctBy { it.id }
        if (songs.isEmpty()) throw IllegalStateException("Playlist dari link kosong")
        return SearchOutcome(
            title = page.playlist.title,
            subtitle = page.playlist.author?.name ?: page.countText,
            songs = songs,
            startIndex = target.videoId?.let { id -> songs.indexOfFirst { it.id == id } }?.coerceAtLeast(0) ?: 0,
            fromLink = true,
        )
    }

    private val resolvedCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, ExtractedStream>>()

    suspend fun resolve(songId: String): ExtractedStream {
        resolvedCache[songId]?.let { (at, stream) ->
            if (System.currentTimeMillis() - at < 30 * 60_000L) return stream
        }
        val stream = streams.extract(songId, ContentHints(wantVideo = false, sabrFirst = false))
            ?: throw IllegalStateException("No playable stream for $songId")
        if (resolvedCache.size > 64) resolvedCache.clear()
        resolvedCache[songId] = System.currentTimeMillis() to stream
        return stream
    }

    /** Drop a cached resolve so a retry fetches a fresh stream URL (expired
     *  googlevideo URLs are a common cause of mid-song player errors). */
    fun invalidate(songId: String) { resolvedCache.remove(songId) }

    suspend fun prewarm() = runCatching { streams.prewarm() }

    private fun YTItem.toSongOrNull(): Song? = (this as? SongItem)?.toSong()

    private fun SongItem.toSong(): Song = Song(
        id = id,
        title = title,
        artist = artists.joinToString(", ") { it.name }.ifBlank { "YouTube Music" },
        thumbnail = thumbnail,
        durationSeconds = durationSeconds,
    )
}
