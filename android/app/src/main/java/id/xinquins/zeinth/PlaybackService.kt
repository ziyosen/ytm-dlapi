package id.xinquins.zeinth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.ServiceInfo
import android.os.Build
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSessionService
import com.metrolist.innertubex.extraction.ExtractedStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray

data class PlayerUiState(
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
) {
    val current: Song? get() = queue.getOrNull(index)
}

@UnstableApi
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private var cache: SimpleCache? = null
    private var prefetchJob: Job? = null
    private var retries = 0
    private var retryForId: String? = null
    private var retryJob: Job? = null
    @Volatile private var pendingIndex: Int? = null

    override fun onCreate() {
        super.onCreate()
        ZeinthGraph.init(this)
        // Claim foreground immediately: startForegroundService() gives ~5s before
        // ForegroundServiceDidNotStartInTimeException. Stream resolve can take
        // longer, so post a placeholder now; Media3 replaces it (same id 1001).
        startForegroundPlaceholder()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)
        val simpleCache = runCatching {
            SimpleCache(
                File(cacheDir, "zeinth-audio-cache"),
                LeastRecentlyUsedCacheEvictor(256L * 1024 * 1024),
                androidx.media3.database.StandaloneDatabaseProvider(this),
            )
        }.getOrNull()
        cache = simpleCache
        val cacheFactory = if (simpleCache != null) {
            CacheDataSource.Factory()
                .setCache(simpleCache)
                .setUpstreamDataSourceFactory(httpFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else httpFactory
        val resolvingFactory = ResolvingDataSource.Factory(cacheFactory) { spec ->
            if (spec.uri.scheme != "zeinth") return@Factory spec
            val songId = spec.uri.lastPathSegment ?: throw IOException("Missing song id")
            val playable: ExtractedStream = try {
                runBlocking(Dispatchers.IO) { ZeinthGraph.repository.resolve(songId) }
            } catch (error: Exception) {
                // ExoPlayer turns IOException into a playback error; a raw runtime
                // exception here could kill the app instead of showing retry UI.
                throw IOException("Could not resolve stream for $songId", error)
            }
            if (playable.sabrBootstrap != null || playable.audioUrl.startsWith("sabr://")) {
                throw IOException("SABR-only stream is not supported in Zeinth Android v1 yet")
            }
            if (!playable.audioUrl.startsWith("https://")) {
                throw IOException("Refusing non-HTTPS stream")
            }
            spec.buildUpon()
                .setUri(Uri.parse(playable.audioUrl))
                .setKey(songId)
                .setHttpRequestHeaders(playable.headers)
                .build()
        }
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                publish()
                if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    if (pendingIndex == player.currentMediaItemIndex) pendingIndex = null
                    retries = 0
                    retryForId = null
                    state.value.current?.let { ZeinthGraph.store.addRecent(it) }
                    prefetchNext()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.e("Zeinth", "player error ${error.errorCodeName}")
                val current = state.value.current
                if (current != null && retryForId != current.id) {
                    retryForId = current.id
                    retries = 0
                }
                if (current != null && retries < 3) {
                    ZeinthGraph.repository.invalidate(current.id)
                    retries += 1
                    val attempt = retries
                    retryJob?.cancel()
                    retryJob = scope.launch {
                        delay(attempt * 2_000L)
                        // Anti-skip, same as web: retry this song, never jump away by ourselves.
                        if (instance === this@PlaybackService && ::player.isInitialized) {
                            runCatching {
                                player.seekTo(player.currentMediaItemIndex, player.currentPosition)
                                player.prepare()
                                player.play()
                            }
                        }
                    }
                    state.value = state.value.copy(error = null, isBuffering = true)
                } else {
                    player.pause()
                    state.value = state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        // Never show raw ExoPlayer text ("Source error")
                        // to Bos/users; plain Indonesian instead.
                        error = "Lagu gagal diputar. Coba lagi ya.",
                    )
                }
            }
        })
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Real media notification: cover/title/artist + prev/play-pause/next
        // from Media3, instead of the placeholder staying forever.
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(1001)
            .setChannelId(CHANNEL_ID)
            .build()
        // Small icon must be an alpha-mask vector, not the bitmap logo.
        provider.setSmallIcon(R.drawable.ic_launcher_monochrome)
        setMediaNotificationProvider(provider)
        // Keep the media card (and its transport controls) visible while
        // buffering/idle instead of falling back to the placeholder.
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)
        mediaSession = MediaSession.Builder(this, player)
            .setId("zeinth")
            .setSessionActivity(sessionActivity)
            // No setMediaButtonPreferences: Media3 source (1.11.2
            // MediaSessionLegacyStub) strips ACTION_SKIP_TO_PREVIOUS/NEXT
            // from the platform PlaybackState when SLOT_BACK/FORWARD custom
            // buttons exist, and Android 13+ SystemUI derives its buttons
            // from that state. Default provider already adds
            // prev/play-pause/next in compact view.
            // Load remote artworkUri into the notification cover.
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader.Builder(this).build()))
            .build()
        // Root cause of placeholder-only notification: UI talks to this
        // service directly and no MediaController ever connects, so
        // onGetSession() is never called and MediaSessionService never
        // learned about the session to post/update the media notification
        // (cover/title/artist/prev/play-pause/next). Register it explicitly.
        addSession(mediaSession!!)
        triggerNotificationUpdate()
        instance = this
        scope.launch {
            while (true) {
                // Position ticks must not recompose lists: separate flow, read only by mini/now-playing.
                if (::player.isInitialized) position.value = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0)
                delay(1_000)
            }
        }
        scope.launch(Dispatchers.IO) { runCatching { ZeinthGraph.repository.prewarm() } }
    }

    private fun startForegroundPlaceholder() {
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                val manager = getSystemService(NotificationManager::class.java)
                // New channel id: lockscreen visibility is fixed at channel
                // creation, the old channel could hide transport controls
                // on the lock screen (HyperOS). Public = controls visible.
                val channel = NotificationChannel(CHANNEL_ID, "Zeinth Music", NotificationManager.IMPORTANCE_LOW)
                channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                manager?.createNotificationChannel(channel)
            }
            val openApp = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION") Notification.Builder(this)
            }
            val playing = state.value.isPlaying || state.value.isBuffering
            val notification = builder
                .setContentTitle(state.value.current?.title ?: "Zeinth Music")
                .setContentText(state.value.current?.artist ?: "Siap memutar musik")
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentIntent(openApp)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOngoing(true)
                // Placeholder must carry the same transport controls: it is
                // what the user sees until Media3 replaces it, and on some
                // devices it stayed visible with no skip/pause at all.
                .addAction(notificationAction(R.drawable.ic_media_previous, "Sebelumnya", ACTION_PREVIOUS, 11))
                .addAction(
                    notificationAction(
                        if (playing) R.drawable.ic_media_pause else R.drawable.ic_media_play,
                        if (playing) "Jeda" else "Putar",
                        ACTION_TOGGLE,
                        12,
                    ),
                )
                .addAction(notificationAction(R.drawable.ic_media_next, "Berikutnya", ACTION_NEXT, 13))
                .build()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1001, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(1001, notification)
            }
        }
    }

    private fun notificationAction(iconRes: Int, title: String, action: String, requestCode: Int): Notification.Action {
        val pending = PendingIntent.getService(
            this,
            requestCode,
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, iconRes), title, pending).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Only claim foreground before a session exists; re-posting the
        // placeholder later overwrote Media3's media notification.
        if (mediaSession == null) startForegroundPlaceholder()
        when (intent?.action) {
            ACTION_TOGGLE -> { togglePlayPause(); triggerNotificationUpdate() }
            ACTION_NEXT -> { next(); triggerNotificationUpdate() }
            ACTION_PREVIOUS -> { previous(); triggerNotificationUpdate() }
        }
        if (intent?.action == ACTION_PLAY_QUEUE) {
            val songs = runCatching {
                val array = JSONArray(intent.getStringExtra(EXTRA_QUEUE) ?: "[]")
                List(minOf(array.length(), 500)) { Song.fromJson(array.getJSONObject(it)) }
            }.getOrDefault(emptyList())
            val index = intent.getIntExtra(EXTRA_INDEX, 0)
            if (songs.isNotEmpty()) playQueue(songs, index)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep the service (and queue) alive when the task is swiped away,
        // also while paused: stopping here left the reopened app with a
        // dead mini-player whose unpause button did nothing.
        if (!::player.isInitialized || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        prefetchJob?.cancel()
        runCatching { mediaSession?.release() }
        if (::player.isInitialized) runCatching { player.release() }
        runCatching { cache?.release() }
        scope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun playQueue(songs: List<Song>, index: Int) {
        if (songs.isEmpty() || !::player.isInitialized) return
        val items = songs.map { song ->
            MediaItem.Builder()
                .setMediaId(song.id)
                .setUri(Uri.parse("zeinth://song/${song.id}"))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setDisplayTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumArtist(song.artist)
                        .setSubtitle(song.artist)
                        .setArtworkUri(song.thumbnail?.replace(Regex("=w\\d+-h\\d+"), "=w512-h512")?.let(Uri::parse))
                        .setIsPlayable(true)
                        .build(),
                )
                .build()
        }
        retries = 0
        retryForId = null; retryJob?.cancel(); pendingIndex = null
        state.value = state.value.copy(queue = songs, index = index.coerceIn(0, songs.lastIndex), error = null)
        player.setMediaItems(items, index.coerceIn(0, songs.lastIndex), 0)
        player.prepare()
        player.play()
        triggerNotificationUpdate()
        ZeinthGraph.store.addRecent(songs[index.coerceIn(0, songs.lastIndex)])
        prefetchNext()
    }

    fun togglePlayPause() {
        if (!::player.isInitialized) return
        runCatching {
            when {
                player.isPlaying -> player.pause()
                // Stuck paused after error/idle/ended: play() alone does
                // nothing, the player must be prepared again. This was the
                // "close app, reopen, then unpause works" lifecycle bug.
                player.playerError != null ||
                    player.playbackState == Player.STATE_IDLE ||
                    player.playbackState == Player.STATE_ENDED -> {
                    retryJob?.cancel(); retries = 0; retryForId = null
                    if (player.mediaItemCount > 0) {
                        player.seekTo(player.currentMediaItemIndex, player.currentPosition)
                        player.prepare()
                    }
                    player.play()
                    state.value = state.value.copy(error = null)
                }
                else -> player.play()
            }
            publish()
            triggerNotificationUpdate()
        }
    }
    fun next() {
        if (!::player.isInitialized) return
        runCatching {
            // Cancel error-retry: it could seek back and eat the tap
            // (Bos: skip needed 2 taps).
            retryJob?.cancel(); retries = 0; retryForId = null
            if (player.shuffleModeEnabled) {
                player.seekToNextMediaItem()
            } else {
                // Base on the desired (pending/state) index, not only
                // ExoPlayer's async index: publish() used to overwrite
                // the target back to the old song before transition.
                val base = pendingIndex ?: state.value.index.takeIf { it >= 0 }
                    ?: player.currentMediaItemIndex
                val target = QueueNavigation.nextIndex(
                    state.value.queue.map { it.id },
                    base,
                    player.repeatMode == Player.REPEAT_MODE_ALL,
                )
                if (target != null) {
                    pendingIndex = target
                    state.value = state.value.copy(index = target, error = null)
                    player.seekTo(target, 0)
                    if (player.playbackState == Player.STATE_IDLE ||
                        player.playbackState == Player.STATE_ENDED) player.prepare()
                }
            }
            player.play()
        }
    }
    fun previous() {
        if (!::player.isInitialized) return
        runCatching {
            retryJob?.cancel(); retries = 0; retryForId = null
            if (player.currentPosition > 3_000) {
                player.seekTo(0)
            } else if (player.shuffleModeEnabled) {
                player.seekToPreviousMediaItem()
            } else {
                val target = QueueNavigation.previousIndex(
                    state.value.queue.map { it.id },
                    pendingIndex ?: state.value.index.takeIf { it >= 0 } ?: player.currentMediaItemIndex,
                    player.repeatMode == Player.REPEAT_MODE_ALL,
                )
                if (target != null) {
                    pendingIndex = target
                    state.value = state.value.copy(index = target, error = null)
                    player.seekTo(target, 0)
                    player.play()
                }
            }
        }
    }
    fun seekTo(positionMs: Long) { if (::player.isInitialized) runCatching { player.seekTo(positionMs) } }
    fun seekToIndex(index: Int) {
        if (!::player.isInitialized) return
        runCatching {
            player.seekTo(index, 0)
            player.play()
        }
    }
    fun toggleShuffle() { if (::player.isInitialized) runCatching { player.shuffleModeEnabled = !player.shuffleModeEnabled; publish() } }
    fun cycleRepeat() {
        if (!::player.isInitialized) return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        publish()
    }

    private fun publish() {
        if (!::player.isInitialized) return
        runCatching { publishUnsafe() }
    }

    private fun publishUnsafe() {
        val old = state.value
        val next = old.copy(
            index = if (old.queue.isEmpty()) -1
                else (pendingIndex ?: player.currentMediaItemIndex).coerceIn(0, old.queue.lastIndex),
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                ?: ((old.current?.durationSeconds ?: 0) * 1000L),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
        if (next != old) state.value = next
    }

    private fun prefetchNext() {
        prefetchJob?.cancel()
        val snapshot = state.value
        val upcoming = listOf(snapshot.index + 1)
            .mapNotNull { snapshot.queue.getOrNull(it) }
        if (upcoming.isEmpty()) return
        prefetchJob = scope.launch(Dispatchers.IO) {
            delay(4_000)
            for (song in upcoming) {
                runCatching {
                    val playable = ZeinthGraph.repository.resolve(song.id)
                    if (playable.sabrBootstrap != null || !playable.audioUrl.startsWith("https://")) {
                        return@runCatching
                    }
                    val urlAndHeaders = playable.audioUrl to playable.headers
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse(urlAndHeaders.first))
                        .setKey(song.id)
                        .setHttpRequestHeaders(urlAndHeaders.second)
                        .setLength(512L * 1024)
                        .build()
                    val dataSource = CacheDataSource.Factory()
                        .setCache(cache ?: return@runCatching)
                        .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory())
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .createDataSource()
                    CacheWriter(dataSource, spec, null, null).cache()
                }
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "zeinth-playback-v2"
        const val ACTION_PLAY_QUEUE = "id.xinquins.zeinth.PLAY_QUEUE"
        const val ACTION_TOGGLE = "id.xinquins.zeinth.TOGGLE"
        const val ACTION_NEXT = "id.xinquins.zeinth.NEXT"
        const val ACTION_PREVIOUS = "id.xinquins.zeinth.PREVIOUS"
        const val EXTRA_QUEUE = "queue"
        const val EXTRA_INDEX = "index"
        private val state = MutableStateFlow(PlayerUiState())
        val uiState: StateFlow<PlayerUiState> = state.asStateFlow()
        private val position = MutableStateFlow(0L)
        val positionMs: StateFlow<Long> = position.asStateFlow()
        var instance: PlaybackService? = null
            private set

        fun playQueueIntent(context: android.content.Context, songs: List<Song>, index: Int): Intent {
            val array = JSONArray()
            songs.forEach { array.put(it.toJson()) }
            return Intent(context, PlaybackService::class.java)
                .setAction(ACTION_PLAY_QUEUE)
                .putExtra(EXTRA_QUEUE, array.toString())
                .putExtra(EXTRA_INDEX, index)
        }
    }
}

internal object QueueNavigation {
    fun nextIndex(ids: List<String>, current: Int, repeatAll: Boolean): Int? {
        if (ids.isEmpty() || current !in ids.indices) return null
        val currentId = ids[current]
        for (i in current + 1 until ids.size) if (ids[i] != currentId) return i
        if (repeatAll) for (i in 0 until current) if (ids[i] != currentId) return i
        return null
    }

    fun previousIndex(ids: List<String>, current: Int, repeatAll: Boolean): Int? {
        if (ids.isEmpty() || current !in ids.indices) return null
        val currentId = ids[current]
        for (i in current - 1 downTo 0) if (ids[i] != currentId) return i
        if (repeatAll) for (i in ids.lastIndex downTo current + 1) if (ids[i] != currentId) return i
        return null
    }
}

