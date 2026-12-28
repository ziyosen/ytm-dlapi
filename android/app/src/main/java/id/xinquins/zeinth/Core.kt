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
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.metrolist.innertubex.pages.home
import com.metrolist.innertubex.pages.lyricsForVideo
import com.metrolist.innertubex.pages.searchPage
import com.metrolist.innertubex.pages.watchQueue
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import org.json.JSONArray
import org.json.JSONObject

class ZeinthApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ZeinthGraph.init(this)
    }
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
        fun fromJson(o: JSONObject): Song = Song(
            id = o.getString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            thumbnail = o.optString("thumbnail").ifBlank { null },
            durationSeconds = if (o.isNull("durationSeconds")) null else o.optInt("durationSeconds").takeIf { it > 0 },
        )
    }
}

data class HomeSection(val title: String, val songs: List<Song>)
data class HomeData(val chips: List<Pair<String, String?>>, val sections: List<HomeSection>)

data class Strings(
    val home: String, val search: String, val collection: String, val tagline: String,
    val searchHint: String, val searchButton: String, val loading: String, val retry: String,
    val favorites: String, val recent: String, val emptyCollection: String, val queue: String,
    val nowPlaying: String, val lyrics: String, val noLyrics: String, val mix: String,
    val radio: String, val language: String, val cached: String, val play: String,
    val pause: String, val next: String, val previous: String, val shuffle: String,
    val repeat: String, val favorite: String, val error: String, val madeForYou: String,
    val startMix: String, val startRadio: String, val close: String,
)

fun stringsFor(language: AppLanguage): Strings = when (language) {
    AppLanguage.ID -> Strings(
        "Beranda", "Cari", "Koleksi", "Musik sat-set, langsung dari HP kamu",
        "Cari lagu, artis, atau album", "Cari", "Memuat…", "Coba lagi",
        "Favorit", "Terakhir diputar", "Belum ada lagu tersimpan. Ketuk hati pada lagu untuk menyimpannya.",
        "Antrean", "Sedang diputar", "Lirik", "Lirik tidak tersedia untuk lagu ini.",
        "Mix", "Radio", "Bahasa", "Cache perangkat aktif", "Putar", "Jeda",
        "Berikutnya", "Sebelumnya", "Acak", "Ulangi", "Favorit", "Ada yang gagal",
        "Buat kamu", "Mulai Mix", "Mulai Radio", "Tutup",
    )
    AppLanguage.EN -> Strings(
        "Home", "Search", "Collection", "Fast music, straight from your phone",
        "Search songs, artists, or albums", "Search", "Loading…", "Retry",
        "Favorites", "Recently played", "No saved songs yet. Tap the heart on a song to save it.",
        "Queue", "Now playing", "Lyrics", "Lyrics are not available for this song.",
        "Mix", "Radio", "Language", "Device cache on", "Play", "Pause",
        "Next", "Previous", "Shuffle", "Repeat", "Favorite", "Something failed",
        "Made for you", "Start Mix", "Start Radio", "Close",
    )
}

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("zeinth", Context.MODE_PRIVATE)

    var language: AppLanguage
        get() = if (prefs.getString("language", "id") == "en") AppLanguage.EN else AppLanguage.ID
        set(value) { prefs.edit().putString("language", value.code).apply() }

    fun favorites(): List<Song> = readSongs("favorites")
    fun recent(): List<Song> = readSongs("recent")

    fun toggleFavorite(song: Song): List<Song> {
        val current = favorites().toMutableList()
        if (!current.removeAll { it.id == song.id }) current.add(0, song)
        writeSongs("favorites", current)
        return current
    }

    fun addRecent(song: Song): List<Song> {
        val current = recent().filterNot { it.id == song.id }.toMutableList()
        current.add(0, song)
        val trimmed = current.take(50)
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
    lateinit var store: LocalStore
        private set
    lateinit var repository: MusicRepository
        private set

    fun init(context: Context) {
        if (::repository.isInitialized) return
        val app = context.applicationContext
        store = LocalStore(app)
        repository = MusicRepository(app)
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

    suspend fun search(query: String): List<Song> =
        innerTube.searchPage(query, SearchFilter.SONGS).items
            .mapNotNull { it.toSongOrNull() }
            .distinctBy { it.id }

    /** Mix/Radio: YouTube Music watch queue seeded by one song, like the web Mix. */
    suspend fun mix(seed: Song): List<Song> {
        val queue = innerTube.watchQueue(videoId = seed.id)
        val songs = queue.items.items.map { it.toSong() }.distinctBy { it.id }
        return if (songs.any { it.id == seed.id }) songs else listOf(seed) + songs
    }

    suspend fun lyrics(song: Song): String? = innerTube.lyricsForVideo(song.id)?.text

    suspend fun resolve(songId: String): ExtractedStream =
        streams.extract(songId, ContentHints(wantVideo = false, sabrFirst = false))
            ?: throw IllegalStateException("No playable stream for $songId")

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
