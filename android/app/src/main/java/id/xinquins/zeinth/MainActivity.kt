package id.xinquins.zeinth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

private val Bg = Color(0xFF0F0F23)
private val SurfaceCard = Color(0xFF1B1B30)
private val Accent = Color(0xFF22C55E)
private val Indigo = Color(0xFF4338CA)
private val Muted = Color(0xFF94A3B8)

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ZeinthGraph.init(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    background = Bg,
                    surface = SurfaceCard,
                    onBackground = Color(0xFFF8FAFC),
                    onSurface = Color(0xFFF8FAFC),
                ),
            ) {
                ZeinthApp()
            }
        }
    }
}

private enum class Tab { HOME, SEARCH, COLLECTION }

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
private fun ZeinthApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var language by remember { mutableStateOf(ZeinthGraph.store.language) }
    val s = stringsFor(language)
    var tab by remember { mutableStateOf(Tab.HOME) }
    var home by remember { mutableStateOf<HomeData?>(null) }
    var homeLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(ZeinthGraph.store.favorites()) }
    var recent by remember { mutableStateOf(ZeinthGraph.store.recent()) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf<String?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    val player by PlaybackService.uiState.collectAsState()

    fun loadHome(params: String? = null) {
        homeLoading = true
        error = null
        scope.launch {
            runCatching { ZeinthGraph.repository.home(params) }
                .onSuccess { home = it }
                .onFailure { error = it.message ?: s.error }
            homeLoading = false
        }
    }

    fun play(songs: List<Song>, index: Int) {
        val service = PlaybackService.instance
        if (service != null) service.playQueue(songs, index)
        else ContextCompat.startForegroundService(
            context,
            PlaybackService.playQueueIntent(context, songs, index),
        )
        recent = ZeinthGraph.store.recent()
    }

    fun startMix(seed: Song, radio: Boolean = false) {
        scope.launch {
            runCatching { ZeinthGraph.repository.mix(seed) }
                .onSuccess { songs ->
                    val start = songs.indexOfFirst { it.id == seed.id }.coerceAtLeast(0)
                    play(songs, start)
                    showNowPlaying = true
                }
                .onFailure { error = it.message ?: s.error }
        }
    }

    LaunchedEffect(Unit) { loadHome() }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            Column {
                player.current?.let { song ->
                    MiniPlayer(
                        song = song,
                        player = player,
                        s = s,
                        onOpen = { showNowPlaying = true },
                        onToggle = { PlaybackService.instance?.togglePlayPause() },
                        onNext = { PlaybackService.instance?.next() },
                    )
                }
                NavigationBar(containerColor = Color(0xFF15152B)) {
                    NavigationBarItem(
                        selected = tab == Tab.HOME,
                        onClick = { tab = Tab.HOME },
                        icon = { Icon(Icons.Filled.Home, contentDescription = s.home) },
                        label = { Text(s.home) },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.SEARCH,
                        onClick = { tab = Tab.SEARCH },
                        icon = { Icon(Icons.Filled.Search, contentDescription = s.search) },
                        label = { Text(s.search) },
                    )
                    NavigationBarItem(
                        selected = tab == Tab.COLLECTION,
                        onClick = {
                            tab = Tab.COLLECTION
                            favorites = ZeinthGraph.store.favorites()
                            recent = ZeinthGraph.store.recent()
                        },
                        icon = { Icon(Icons.Filled.LibraryMusic, contentDescription = s.collection) },
                        label = { Text(s.collection) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Bg, Bg)))
                .padding(padding),
        ) {
            when (tab) {
                Tab.HOME -> HomeScreen(
                    s = s,
                    language = language,
                    onLanguage = {
                        language = if (language == AppLanguage.ID) AppLanguage.EN else AppLanguage.ID
                        ZeinthGraph.store.language = language
                    },
                    home = home,
                    loading = homeLoading,
                    error = error,
                    favorites = favorites,
                    onRetry = { loadHome() },
                    onChip = { loadHome(it) },
                    onPlay = { songs, index -> play(songs, index) },
                    onMix = { startMix(it) },
                    onFavorite = { favorites = ZeinthGraph.store.toggleFavorite(it) },
                )
                Tab.SEARCH -> SearchScreen(
                    s = s,
                    query = query,
                    onQuery = { query = it },
                    results = results,
                    searching = searching,
                    favorites = favorites,
                    onSearch = {
                        if (query.isBlank()) return@SearchScreen
                        searching = true
                        error = null
                        scope.launch {
                            runCatching { ZeinthGraph.repository.search(query.trim()) }
                                .onSuccess { results = it }
                                .onFailure { error = it.message ?: s.error }
                            searching = false
                        }
                    },
                    onPlay = { songs, index -> play(songs, index) },
                    onMix = { startMix(it) },
                    onFavorite = { favorites = ZeinthGraph.store.toggleFavorite(it) },
                )
                Tab.COLLECTION -> CollectionScreen(
                    s = s,
                    favorites = favorites,
                    recent = recent,
                    language = language,
                    onLanguage = {
                        language = if (language == AppLanguage.ID) AppLanguage.EN else AppLanguage.ID
                        ZeinthGraph.store.language = language
                    },
                    onPlay = { songs, index -> play(songs, index) },
                    onMix = { startMix(it) },
                    onFavorite = { favorites = ZeinthGraph.store.toggleFavorite(it) },
                )
            }
            if (error != null && tab != Tab.HOME) {
                Text(
                    text = error ?: "",
                    color = Color(0xFFFCA5A5),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                )
            }
        }
    }

    if (showNowPlaying && player.current != null) {
        NowPlayingScreen(
            s = s,
            player = player,
            isFavorite = favorites.any { it.id == player.current?.id },
            onClose = { showNowPlaying = false },
            onToggle = { PlaybackService.instance?.togglePlayPause() },
            onNext = { PlaybackService.instance?.next() },
            onPrevious = { PlaybackService.instance?.previous() },
            onSeek = { PlaybackService.instance?.seekTo(it) },
            onShuffle = { PlaybackService.instance?.toggleShuffle() },
            onRepeat = { PlaybackService.instance?.cycleRepeat() },
            onQueue = { showQueue = true },
            onFavorite = {
                player.current?.let { favorites = ZeinthGraph.store.toggleFavorite(it) }
            },
            onRadio = { player.current?.let { startMix(it, radio = true) } },
            onLyrics = {
                val song = player.current ?: return@NowPlayingScreen
                lyrics = null
                showLyrics = true
                scope.launch {
                    lyrics = runCatching { ZeinthGraph.repository.lyrics(song) }.getOrNull() ?: s.noLyrics
                }
            },
        )
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = SurfaceCard) {
            Text(s.queue, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.height(520.dp)) {
                itemsIndexed(player.queue) { index, song ->
                    SongRow(
                        song = song,
                        s = s,
                        active = index == player.index,
                        favorite = favorites.any { it.id == song.id },
                        onPlay = {
                            PlaybackService.instance?.seekToIndex(index)
                            showQueue = false
                        },
                        onMix = { startMix(song) },
                        onFavorite = { favorites = ZeinthGraph.store.toggleFavorite(song) },
                    )
                }
            }
        }
    }

    if (showLyrics) {
        ModalBottomSheet(onDismissRequest = { showLyrics = false }, containerColor = SurfaceCard) {
            Text(s.lyrics, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.height(520.dp), contentPadding = PaddingValues(20.dp)) {
                item {
                    if (lyrics == null) CircularProgressIndicator(color = Accent)
                    else Text(lyrics ?: s.noLyrics, lineHeight = 26.sp)
                }
            }
        }
    }
}

@Composable
private fun Header(s: Strings, language: AppLanguage, onLanguage: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            Text("Z", color = Bg, fontWeight = FontWeight.Black, fontSize = 24.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Zeinth Music", fontWeight = FontWeight.Black, fontSize = 22.sp)
            Text(s.tagline, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilterChip(
            selected = false,
            onClick = onLanguage,
            label = { Text(if (language == AppLanguage.ID) "ID" else "EN") },
            leadingIcon = { Icon(Icons.Filled.Language, contentDescription = s.language, Modifier.size(18.dp)) },
        )
    }
}

@Composable
private fun HomeScreen(
    s: Strings,
    language: AppLanguage,
    onLanguage: () -> Unit,
    home: HomeData?,
    loading: Boolean,
    error: String?,
    favorites: List<Song>,
    onRetry: () -> Unit,
    onChip: (String?) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onMix: (Song) -> Unit,
    onFavorite: (Song) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Header(s, language, onLanguage) }
        item {
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Indigo),
            ) {
                Column(Modifier.padding(22.dp)) {
                    Icon(Icons.Filled.Waves, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(s.madeForYou, fontWeight = FontWeight.Black, fontSize = 26.sp)
                    Text("${s.mix} • ${s.radio} • ${s.cached}", color = Color(0xFFC7D2FE))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (!home?.chips.isNullOrEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(home?.chips.orEmpty()) { chip ->
                        FilterChip(selected = false, onClick = { onChip(chip.second) }, label = { Text(chip.first) })
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            }
        } else if (error != null && home == null) {
            item {
                Column(Modifier.padding(20.dp)) {
                    Text(error, color = Color(0xFFFCA5A5))
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetry) { Text(s.retry) }
                }
            }
        }
        home?.sections?.forEach { section ->
            item {
                Text(
                    section.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(section.songs.take(12)) { index, song ->
                        SongCard(song, onClick = { onPlay(section.songs, index) }, onMix = { onMix(song) }, s = s)
                    }
                }
            }
            itemsIndexed(section.songs.take(8)) { index, song ->
                SongRow(
                    song, s, false, favorites.any { it.id == song.id },
                    onPlay = { onPlay(section.songs, index) },
                    onMix = { onMix(song) },
                    onFavorite = { onFavorite(song) },
                )
            }
        }
    }
}

@Composable
private fun SearchScreen(
    s: Strings,
    query: String,
    onQuery: (String) -> Unit,
    results: List<Song>,
    searching: Boolean,
    favorites: List<Song>,
    onSearch: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onMix: (Song) -> Unit,
    onFavorite: (Song) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(s.search, fontWeight = FontWeight.Black, fontSize = 28.sp, modifier = Modifier.padding(20.dp))
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f),
                placeholder = { Text(s.searchHint) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = onSearch, shape = RoundedCornerShape(18.dp)) { Text(s.searchButton) }
        }
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp), color = Accent)
        LazyColumn(contentPadding = PaddingValues(vertical = 16.dp)) {
            itemsIndexed(results) { index, song ->
                SongRow(
                    song, s, false, favorites.any { it.id == song.id },
                    onPlay = { onPlay(results, index) },
                    onMix = { onMix(song) },
                    onFavorite = { onFavorite(song) },
                )
            }
        }
    }
}

@Composable
private fun CollectionScreen(
    s: Strings,
    favorites: List<Song>,
    recent: List<Song>,
    language: AppLanguage,
    onLanguage: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onMix: (Song) -> Unit,
    onFavorite: (Song) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Header(s, language, onLanguage) }
        item {
            Text(s.collection, fontWeight = FontWeight.Black, fontSize = 28.sp, modifier = Modifier.padding(20.dp))
            Text("${s.language}: ${if (language == AppLanguage.ID) "Indonesia" else "English"}", color = Muted, modifier = Modifier.padding(horizontal = 20.dp))
            Text(s.cached, color = Accent, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        if (favorites.isEmpty() && recent.isEmpty()) {
            item { Text(s.emptyCollection, color = Muted, modifier = Modifier.padding(20.dp)) }
        }
        if (favorites.isNotEmpty()) {
            item { Text(s.favorites, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(20.dp)) }
            itemsIndexed(favorites) { index, song ->
                SongRow(song, s, false, true, { onPlay(favorites, index) }, { onMix(song) }, { onFavorite(song) })
            }
        }
        if (recent.isNotEmpty()) {
            item { Text(s.recent, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(20.dp)) }
            itemsIndexed(recent) { index, song ->
                SongRow(
                    song, s, false, favorites.any { it.id == song.id },
                    { onPlay(recent, index) }, { onMix(song) }, { onFavorite(song) },
                )
            }
        }
    }
}

@Composable
private fun SongCard(song: Song, onClick: () -> Unit, onMix: () -> Unit, s: Strings) {
    Card(
        Modifier.width(150.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
    ) {
        Column(Modifier.padding(10.dp)) {
            Cover(song, Modifier.fillMaxWidth().height(130.dp), 16)
            Spacer(Modifier.height(10.dp))
            Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PlayArrow, contentDescription = s.play, tint = Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(s.mix, color = Accent, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onMix).padding(6.dp))
            }
        }
    }
}

@Composable
private fun SongRow(
    song: Song,
    s: Strings,
    active: Boolean,
    favorite: Boolean,
    onPlay: () -> Unit,
    onMix: () -> Unit,
    onFavorite: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song, Modifier.size(56.dp), 14)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = if (active) Accent else Color.White,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(song.artist, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onMix) {
            Icon(Icons.Filled.Radio, contentDescription = s.startRadio, tint = Muted)
        }
        IconButton(onClick = onFavorite) {
            Icon(
                if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = s.favorite,
                tint = if (favorite) Accent else Muted,
            )
        }
    }
}

@Composable
private fun Cover(song: Song, modifier: Modifier, radius: Int) {
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Indigo), contentAlignment = Alignment.Center) {
        if (song.thumbnail != null) {
            AsyncImage(
                model = song.thumbnail,
                contentDescription = song.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = Color.White)
        }
    }
}

@UnstableApi
@Composable
private fun MiniPlayer(
    song: Song,
    player: PlayerUiState,
    s: Strings,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(color = Color(0xFF1E1B4B), shadowElevation = 12.dp) {
        Column {
            val progress = if (player.durationMs > 0) player.positionMs.toFloat() / player.durationMs else 0f
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, color = Accent, modifier = Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(song, Modifier.size(48.dp), 12)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (player.isBuffering) CircularProgressIndicator(Modifier.size(24.dp), color = Accent, strokeWidth = 2.dp)
                IconButton(onClick = onToggle) {
                    Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (player.isPlaying) s.pause else s.play,
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Filled.SkipNext, contentDescription = s.next)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun NowPlayingScreen(
    s: Strings,
    player: PlayerUiState,
    isFavorite: Boolean,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onQueue: () -> Unit,
    onFavorite: () -> Unit,
    onRadio: () -> Unit,
    onLyrics: () -> Unit,
) {
    val song = player.current ?: return
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Indigo, Bg, Bg))).padding(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = s.close) }
                Text(s.nowPlaying, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onQueue) { Icon(Icons.Filled.QueueMusic, contentDescription = s.queue) }
            }
            Spacer(Modifier.height(18.dp))
            Cover(song, Modifier.fillMaxWidth().height(340.dp), 30)
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, fontWeight = FontWeight.Black, fontSize = 24.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = s.favorite,
                        tint = if (isFavorite) Accent else Color.White,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            val duration = player.durationMs.coerceAtLeast(1)
            Slider(
                value = player.positionMs.coerceIn(0, duration).toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..duration.toFloat(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(player.positionMs), color = Muted, fontSize = 12.sp)
                Text(formatTime(player.durationMs), color = Muted, fontSize = 12.sp)
            }
            player.error?.let { Text(it, color = Color(0xFFFCA5A5), fontSize = 13.sp) }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onShuffle) {
                    Icon(Icons.Filled.Shuffle, contentDescription = s.shuffle, tint = if (player.shuffle) Accent else Color.White)
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = s.previous, modifier = Modifier.size(36.dp))
                }
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(Accent).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (player.isBuffering) CircularProgressIndicator(color = Bg)
                    else Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (player.isPlaying) s.pause else s.play,
                        tint = Bg,
                        modifier = Modifier.size(38.dp),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = s.next, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = onRepeat) {
                    Icon(
                        if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = s.repeat,
                        tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) Color.White else Accent,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRadio, shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Filled.Radio, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.radio)
                }
                Button(onClick = onLyrics, shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.lyrics)
                }
                Button(onClick = onQueue, shape = RoundedCornerShape(18.dp)) {
                    Icon(Icons.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.queue)
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
