package id.xinquins.zeinth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Headphones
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Neumorphism Soft UI dark, one theme for the whole app (Bos 2026-12-29):
// same base colour everywhere, depth from soft light/dark gradients + borders.
// Rows use gradient+border only (no per-row shadow) so scrolling stays light.
private val Bg = Color(0xFF14141B)
private val SurfaceCard = Color(0xFF1B1B24)
private val Accent = Color(0xFFF5C86B)
private val Violet = Color(0xFFB388FF)
private val Indigo = Color(0xFF1E1E28)
private val Muted = Color(0xFFB8B4C7)
private val NeuLight = Color(0xFF262633)
private val NeuDark = Color(0xFF0E0E14)
private val NeuBorder = Color(0xFF323242)

private fun Modifier.neuRaised(radius: Int = 20): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .background(Brush.linearGradient(listOf(NeuLight, NeuDark)))
    .border(1.dp, NeuBorder, RoundedCornerShape(radius.dp))

private fun Modifier.neuInset(radius: Int = 18): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .background(Brush.linearGradient(listOf(NeuDark, Color(0xFF1D1D28))))
    .border(1.dp, Color(0xFF2A2A38), RoundedCornerShape(radius.dp))

@Composable
private fun NeuButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.heightIn(min = 48.dp).neuRaised(18)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ZeinthGraph.init(this)
        setContent {
            ZeinthTheme { ZeinthApp() }
        }
    }
}

@Composable
private fun ZeinthTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = SurfaceCard,
            surfaceVariant = Indigo,
            secondary = Violet,
            onBackground = Color(0xFFF8FAFC),
            onSurface = Color(0xFFF8FAFC),
        ),
        content = content,
    )
}

/**
 * Bos's exact ZeinthHub Music logo file (ZEINTHHUB, double H intentional),
 * decoded byte-for-byte at build time; not redrawn in Compose.
 */
@Composable
private fun ZeinthLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.zeinthhub_logo),
        contentDescription = "Zeinth Music",
        modifier = modifier.clip(RoundedCornerShape(28)),
        contentScale = ContentScale.Crop,
    )
}

private enum class Tab { HOME, SEARCH, COLLECTION, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
private fun ZeinthApp() {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var language by remember { mutableStateOf(ZeinthGraph.store.language) }
    val s = stringsFor(language)
    var tabName by rememberSaveable { mutableStateOf(Tab.HOME.name) }
    val tab = Tab.valueOf(tabName)
    var showSplash by remember { mutableStateOf(true) }
    var home by remember { mutableStateOf<HomeData?>(null) }
    var homeLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var outcome by remember { mutableStateOf<SearchOutcome?>(null) }
    var searching by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(ZeinthGraph.store.favorites()) }
    var recent by remember { mutableStateOf(ZeinthGraph.store.recent()) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var selectedChip by remember { mutableStateOf<String?>(null) }
    var homeJob by remember { mutableStateOf<Job?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var mixJob by remember { mutableStateOf<Job?>(null) }
    var mixNotice by remember { mutableStateOf<String?>(null) }
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    val player by PlaybackService.uiState.collectAsState()
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }

    fun loadHome(params: String? = null, forceRefresh: Boolean = false) {
        homeJob?.cancel()
        homeLoading = true
        error = null
        homeJob = scope.launch {
            runCatching { ZeinthGraph.repository.home(params, forceRefresh) }
                .onSuccess { home = it }
                .onFailure {
                    if (it !is kotlinx.coroutines.CancellationException)
                        error = (it as? ZeinthException)?.message ?: s.error
                }
            homeLoading = false
        }
    }

    fun play(songs: List<Song>, index: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            (context as? ComponentActivity)?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        }
        runCatching {
            val service = PlaybackService.instance
            if (service != null) service.playQueue(songs, index)
            else ContextCompat.startForegroundService(
                context,
                PlaybackService.playQueueIntent(context, songs, index),
            )
        }.onFailure { error = s.error }
        recent = ZeinthGraph.store.recent()
    }

    fun startMix(seed: Song) {
        mixJob?.cancel()
        mixJob = scope.launch {
            runCatching { ZeinthGraph.repository.mix(seed) }
                .onSuccess { result ->
                    val songs = result.songs
                    mixNotice = result.sourceLabel
                    val start = songs.indexOfFirst { it.id == seed.id }.coerceAtLeast(0)
                    play(songs, start)
                    showNowPlaying = true
                }
                .onFailure { if (it !is kotlinx.coroutines.CancellationException) error = s.error }
        }
    }

    fun startUpdate(info: UpdateInfo) {
        if (updateProgress != null) return
        updateError = null
        if (!UpdateChecker.canInstall(context)) {
            updateError = if (language == AppLanguage.ID)
                "Izinkan \"Install unknown apps\" untuk Zeinth Music, lalu ketuk Update lagi."
            else
                "Allow \"Install unknown apps\" for Zeinth Music, then tap Update again."
            runCatching { UpdateChecker.openInstallPermissionSettings(context) }
            return
        }
        updateProgress = 0
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    UpdateChecker.downloadVerified(context, info) { percent ->
                        scope.launch { updateProgress = percent }
                    }
                }
            }.onSuccess { apk ->
                updateProgress = null
                runCatching { UpdateChecker.openInstaller(context, apk) }
                    .onFailure { updateError = s.error }
            }.onFailure {
                updateProgress = null
                updateError = if (language == AppLanguage.ID)
                    "Update gagal diunduh/diverifikasi. Coba lagi nanti."
                else
                    "Update download/verification failed. Try again later."
            }
        }
    }

    fun checkUpdateManual() {
        if (updateChecking) return
        updateChecking = true
        updateMessage = null
        updateError = null
        // Manual check always overrides an earlier "Nanti" dismissal.
        context.getSharedPreferences("zeinth-update", 0).edit().remove("dismissedTag").apply()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { UpdateChecker.check(context) }
            }
            updateChecking = false
            result.onSuccess { found ->
                if (found != null) {
                    updateInfo = found
                } else {
                    updateMessage = if (language == AppLanguage.ID)
                        "Sudah versi terbaru."
                    else
                        "You are on the latest version."
                }
            }.onFailure {
                updateMessage = if (language == AppLanguage.ID)
                    "Gagal cek update. Coba lagi nanti."
                else
                    "Update check failed. Try again later."
            }
        }
    }

    // Keyboard only when Bos taps a field: no autofocus anywhere, and any
    // retained focus is cleared on tab change / player open so the keyboard
    // cannot pop up by itself when returning to Cari or Riwayat.
    LaunchedEffect(tabName, showNowPlaying) { focusManager.clearFocus(force = true) }
    // Bos: typing in WhatsApp then returning must not restore the search/
    // cookie field focus (and its keyboard). Clear focus on every resume;
    // keyboard then only appears when Bos taps a field himself.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_PAUSE) {
                focusManager.clearFocus(force = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        loadHome()
        delay(750)
        showSplash = false
        // Quiet update check: banner only, never auto-downloads.
        val found = withContext(Dispatchers.IO) {
            runCatching { UpdateChecker.check(context) }.getOrNull()
        }
        val dismissed = context.getSharedPreferences("zeinth-update", 0)
            .getString("dismissedTag", null)
        if (found != null && found.tag != dismissed) updateInfo = found
    }

    if (showSplash) {
        SplashScreen(s)
        return
    }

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
                NavigationBar(containerColor = Color(0xFF17171F), tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = tab == Tab.HOME,
                        onClick = { tabName = Tab.HOME.name },
                        icon = { Icon(Icons.Filled.Home, contentDescription = s.home) },
                        label = { Text(s.home) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = NeuLight, unselectedIconColor = Muted, unselectedTextColor = Muted),
                    )
                    NavigationBarItem(
                        selected = tab == Tab.SEARCH,
                        onClick = { tabName = Tab.SEARCH.name },
                        icon = { Icon(Icons.Filled.Search, contentDescription = s.search) },
                        label = { Text(s.search) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = NeuLight, unselectedIconColor = Muted, unselectedTextColor = Muted),
                    )
                    NavigationBarItem(
                        selected = tab == Tab.COLLECTION,
                        onClick = {
                            tabName = Tab.COLLECTION.name
                            favorites = ZeinthGraph.store.favorites()
                            recent = ZeinthGraph.store.recent()
                        },
                        icon = { Icon(Icons.Filled.History, contentDescription = s.collection) },
                        label = { Text(s.collection) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = NeuLight, unselectedIconColor = Muted, unselectedTextColor = Muted),
                    )
                    NavigationBarItem(
                        selected = tab == Tab.SETTINGS,
                        onClick = { tabName = Tab.SETTINGS.name },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = s.settings) },
                        label = { Text(s.settings) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = NeuLight, unselectedIconColor = Muted, unselectedTextColor = Muted),
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(Bg)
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
                    selectedChip = selectedChip,
                    loading = homeLoading,
                    error = error,
                    favorites = favorites,
                    onRetry = { loadHome(forceRefresh = true) },
                    onChip = { selectedChip = it; loadHome(it) },
                    onPlay = { songs, index -> play(songs, index) },
                    onMix = { startMix(it) },
                    onFavorite = { favorites = ZeinthGraph.store.toggleFavorite(it) },
                )
                Tab.SEARCH -> SearchScreen(
                    s = s,
                    query = query,
                    onQuery = { query = it },
                    outcome = outcome,
                    searching = searching,
                    favorites = favorites,
                    onSearch = {
                        if (query.isBlank()) return@SearchScreen
                        searchJob?.cancel()
                        searching = true
                        error = null
                        searchJob = scope.launch {
                            runCatching { ZeinthGraph.repository.searchInput(query.trim()) }
                                .onSuccess { outcome = it }
                                .onFailure {
                                    if (it !is kotlinx.coroutines.CancellationException)
                                        error = (it as? ZeinthException)?.message ?: s.error
                                }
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
                Tab.SETTINGS -> SettingsScreen(
                    s = s,
                    language = language,
                    onLanguage = {
                        language = if (language == AppLanguage.ID) AppLanguage.EN else AppLanguage.ID
                        ZeinthGraph.store.language = language
                    },
                    onCheckUpdate = { checkUpdateManual() },
                    updateChecking = updateChecking,
                    updateMessage = updateMessage,
                    onCookieChanged = { loadHome(forceRefresh = true) },
                )
            }
            updateInfo?.let { info ->
                Card(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.dp, NeuBorder),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            if (language == AppLanguage.ID)
                                "Versi baru tersedia (build ${info.buildNumber})"
                            else
                                "New version available (build ${info.buildNumber})",
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (language == AppLanguage.ID)
                                "Ketuk Update untuk mengunduh dan memasang versi terbaru."
                            else
                                "Tap Update to download and install the latest version.",
                            color = Muted,
                            fontSize = 13.sp,
                        )
                        updateProgress?.let { percent ->
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("$percent%", color = Muted, fontSize = 12.sp)
                        }
                        updateError?.let { message ->
                            Spacer(Modifier.height(6.dp))
                            Text(message, color = Color(0xFFFCA5A5), fontSize = 13.sp)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Text(
                                if (language == AppLanguage.ID) "Nanti" else "Later",
                                color = Muted,
                                modifier = Modifier
                                    .clickable {
                                        context.getSharedPreferences("zeinth-update", 0)
                                            .edit().putString("dismissedTag", info.tag).apply()
                                        updateInfo = null
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                            Button(
                                onClick = { startUpdate(info) },
                                enabled = updateProgress == null,
                            ) {
                                Text(if (language == AppLanguage.ID) "Update" else "Update")
                            }
                        }
                    }
                }
            }
            mixNotice?.let { notice ->
                Text(
                    text = notice,
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp)
                        .clickable { mixNotice = null }.padding(horizontal = 14.dp, vertical = 8.dp),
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
            isFavorite = favoriteIds.contains(player.current?.id),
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
        )
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = SurfaceCard) {
            Text(s.queue, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(20.dp))
            LazyColumn(Modifier.height(520.dp)) {
                itemsIndexed(player.queue, key = { index, song -> "$index-${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                            .neuRaised(16).clickable {
                            PlaybackService.instance?.seekToIndex(index)
                            showQueue = false
                        }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${index + 1}",
                            color = if (index == player.index) Accent else Muted,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.width(36.dp))
                        Cover(song, Modifier.size(48.dp), 10)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.title,
                                fontWeight = if (index == player.index) FontWeight.Bold else FontWeight.Normal,
                                color = if (index == player.index) Accent else Color.White,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (index == player.index) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Accent)
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun SplashScreen(s: Strings) {
    Box(
        Modifier.fillMaxSize().background(Bg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZeinthLogo(Modifier.size(250.dp))
            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(8, 16, 24, 16, 10).forEachIndexed { index, height ->
                    Box(
                        Modifier.width(5.dp).height(height.dp).clip(RoundedCornerShape(3.dp))
                            .background(listOf(Accent, Violet, Accent, Violet, Accent)[index]),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(s.tagline, color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Header(s: Strings, language: AppLanguage, onLanguage: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ZeinthLogo(Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append("ZEINTH")
                    withStyle(SpanStyle(brush = Brush.horizontalGradient(listOf(Accent, Violet)))) { append(" MUSIC") }
                },
                fontWeight = FontWeight.Black,
                fontSize = 22.sp,
            )
            Text(s.tagline, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        NeuButton(onClick = onLanguage) {
            Icon(Icons.Filled.Language, contentDescription = s.language, tint = Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (language == AppLanguage.ID) "ID" else "EN", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeScreen(
    s: Strings,
    language: AppLanguage,
    onLanguage: () -> Unit,
    home: HomeData?,
    selectedChip: String?,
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
        // Honest source indicator + force refresh: Bos logged in but
        // Beranda stayed generic because the anonymous fallback served
        // it silently (build 54). Say which source this is.
        if (home != null && !loading) {
            item(key = "home-source", contentType = "header") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            home.fromAccount ->
                                if (language == AppLanguage.ID) "Beranda akun YouTube ✓"
                                else "Your YouTube account home ✓"
                            home.accountRejected ->
                                if (language == AppLanguage.ID)
                                    "Beranda anonim — sesi ditolak: ${home.accountError ?: "coba Muat ulang"}"
                                else "Anonymous home — account session rejected, try Refresh"
                            else ->
                                if (language == AppLanguage.ID) "Beranda anonim"
                                else "Anonymous home"
                        },
                        color = if (home.fromAccount) Accent else Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    NeuButton(onClick = onRetry) {
                        Text(
                            if (language == AppLanguage.ID) "Muat ulang" else "Refresh",
                            color = Accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        )
                    }
                }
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
                    NeuButton(onClick = onRetry) { Text(s.retry, color = Accent, fontWeight = FontWeight.Bold) }
                }
            }
        }
        val banned = listOf("stasiun", "dengarkan bersama", "listen together", "mulai", "rilis baru", "rilis terbaru", "new release")
        val sections = home?.sections.orEmpty().filter { sec -> banned.none { sec.title.lowercase().contains(it) } }
        val favoriteIds = favorites.mapTo(HashSet()) { it.id }
        sections.forEachIndexed { sectionIndex, section ->
            val title = if (sectionIndex == 0) {
                if (language == AppLanguage.ID) "Mix lagu" else "Song mix"
            } else section.title
            item(key = "home-header-$sectionIndex-${section.title}", contentType = "header") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    NeuButton(onClick = { onPlay(section.songs, 0) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp)); Text(s.playAll, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
            itemsIndexed(section.songs.take(8), key = { index, song -> "home-$sectionIndex-$index-${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                SongRow(song, s, false, favoriteIds.contains(song.id),
                    onPlay = { onPlay(section.songs, index) }, onMix = { onMix(song) }, onFavorite = { onFavorite(song) })
            }
        }
    }
}

@Composable
private fun SearchScreen(
    s: Strings,
    query: String,
    onQuery: (String) -> Unit,
    outcome: SearchOutcome?,
    searching: Boolean,
    favorites: List<Song>,
    onSearch: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onMix: (Song) -> Unit,
    onFavorite: (Song) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ZeinthLogo(Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Zeinth Music", fontWeight = FontWeight.Black, fontSize = 20.sp)
                Text(s.search, color = Muted, fontSize = 13.sp)
            }
        }
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f),
                placeholder = { Text(s.searchHint) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = NeuDark, unfocusedContainerColor = NeuDark,
                    focusedBorderColor = Accent, unfocusedBorderColor = NeuBorder,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus(force = true); onSearch() }),
            )
            Spacer(Modifier.width(10.dp))
            NeuButton(onClick = { focusManager.clearFocus(force = true); onSearch() }) { Text(s.searchButton, color = Accent, fontWeight = FontWeight.Bold) }
        }
        Text(s.linkHint, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Accent)
        val results = outcome?.songs.orEmpty()
        val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
            if (outcome?.fromLink == true && results.isNotEmpty()) {
                item(key = "link-header", contentType = "header") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).neuRaised(20).padding(16.dp)) {
                        Text(outcome.title ?: s.fromLink, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(outcome.subtitle, "${results.size} ${s.songsCount}").joinToString(" • "),
                            color = Muted, fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            NeuButton(onClick = { onPlay(results, outcome.startIndex) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp)); Text(s.playAll, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            NeuButton(onClick = { onMix(results[outcome.startIndex.coerceIn(results.indices)]) }) {
                                Icon(Icons.Filled.Headphones, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp)); Text(s.mix, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            itemsIndexed(results, key = { index, song -> "$index-${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                SongRow(
                    song, s, false, favoriteIds.contains(song.id),
                    onPlay = { onPlay(results, index) },
                    onMix = { onMix(song) },
                    onFavorite = { onFavorite(song) },
                )
            }
        }
    }
}


/** Optional YouTube account in Pengaturan (ArchiveTune pattern, own
 *  code): login in a WebView on youtube.com, capture cookie jar +
 *  datasync/visitor/authUser automatically. No paste-cookie, no
 *  password ever reaches Zeinth; logged out = fully anonymous. */
@Composable
private fun AccountSection(language: AppLanguage, onCookieChanged: () -> Unit = {}) {
    val ctx = LocalContext.current
    val id = language == AppLanguage.ID
    var saved by remember { mutableStateOf(CookieStore.has(ctx)) }
    var message by remember { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<Boolean?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun verify() {
        checking = true
        scope.launch {
            try {
                active = ZeinthGraph.repository.cookieAccountActive()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                active = false
            } finally {
                checking = false
            }
        }
    }
    LaunchedEffect(saved) { if (saved) verify() else active = null }
    if (showLogin) {
        YouTubeLoginDialog(
            id = id,
            onDismiss = { showLogin = false },
            onLoggedIn = { cookie, session ->
                showLogin = false
                val captured = CookieStore.saveLogin(ctx, cookie, session)
                // Bos choice 2026-12-29: keep the WebView jar so Google
                // recognises this device next login (wiping it forced a
                // fresh slow 2FA every time). Jar is wiped only on
                // Keluar. Flush so it survives process death.
                flushCookiesAsync()
                if (captured) {
                    saved = true
                    onCookieChanged(); verify()
                    message = if (id) "Berhasil masuk. Beranda dimuat ulang, coba Mix lagi."
                    else "Signed in. Home reloaded, try Mix again."
                } else {
                    message = if (id) "Login belum terbaca, coba lagi ya."
                    else "Login was not captured, please try again."
                }
            },
        )
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).neuRaised(20).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable { expanded = !expanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (id) "Akun YouTube" else "YouTube account", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    when {
                        checking && id -> "Opsional • mengecek akun…"
                        checking -> "Optional • checking account…"
                        saved && active == true && id -> "Opsional • akun terdeteksi ✓"
                        saved && active == true -> "Optional • account detected ✓"
                        saved && active == false && id -> "Opsional • tersimpan, akun belum terdeteksi"
                        saved && active == false -> "Optional • saved, account not detected yet"
                        saved && id -> "Opsional • tersimpan di perangkat ini"
                        saved -> "Optional • saved on this device"
                        id -> "Opsional • belum masuk"
                        else -> "Optional • not signed in"
                    },
                    color = if (saved) Accent else Muted, fontSize = 12.sp,
                )
            }
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (id) "Buka tutup akun" else "Expand account",
                tint = Accent,
            )
        }
        if (expanded) {
            Text(
                if (id) "Opsional. Masuk dengan akun YouTube kamu agar Beranda, pencarian, dan Mix makin sesuai seleramu. Sesi tersimpan aman di perangkat ini dan tidak dikirim ke server kami"
                else "Optional. Sign in with your YouTube account so Home, search, and Mix match your taste better. The session is stored safely on this device and never sent to our server",
                color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                if (id) "Risiko: akun bisa kena batasan YouTube. Boleh tidak masuk, aplikasi tetap jalan anonim."
                else "Risk: YouTube may restrict the account. You may stay signed out; the app stays anonymous.",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp),
            )
            Row(Modifier.padding(bottom = 10.dp)) {
                Button(
                    onClick = { showLogin = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (id) "Masuk YouTube" else "Sign in to YouTube") }
                Spacer(Modifier.width(10.dp))
                TextButton(
                    onClick = {
                        CookieStore.clear(ctx)
                        CookieManager.getInstance().removeAllCookies(null)
                        flushCookiesAsync()
                        WebStorage.getInstance().deleteAllData()
                        saved = false; active = null; onCookieChanged()
                        message = if (id) "Sudah keluar, sesi dihapus dari HP ini."
                        else "Signed out, session removed from this phone."
                    },
                    enabled = saved,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (id) "Keluar" else "Sign out") }
            }
        }
        message?.let { Text(it, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp)) }
    }
}

/** ArchiveTune/InnerTune login pattern (own code): start at Google
 *  ServiceLogin continuing to music.youtube.com, with the WebView's
 *  DEFAULT user agent. Build 53 used a desktop Windows UA on
 *  www.youtube.com; that mismatch (Android WebView claiming Windows)
 *  is what Google rejected as "browser or app may not be secure".
 *  Same Google account as regular YouTube, and the music shell is
 *  where DATASYNC_ID/VISITOR_DATA come from. File access off. */
// Proven on Bos phone (build 54/62/66): short chain straight to music.
// Build 67's longer www-signin desktop chain coincided with stuck 2FA.
internal const val YOUTUBE_LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com%2F"


/** CookieManager.flush() does disk I/O and blocks the calling thread
 *  (kotlin-footguns webview). On Bos's low-RAM phone flushing on the
 *  main thread froze the 2FA page; always flush in background. */
private val cookieFlushExecutor =
    java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "zeinth-cookie-flush").apply { isDaemon = true }
    }
internal fun flushCookiesAsync() {
    runCatching { cookieFlushExecutor.execute { runCatching { CookieManager.getInstance().flush() } } }
}

/** intent:// deep-links in the Google chain: extract the HTTPS
 *  browser fallback (ArchiveTune pattern) instead of silently
 *  stranding the page. Returns null when there is no safe fallback. */
internal fun intentFallbackUrl(url: String): String? {
    if (!url.startsWith("intent://", true)) return null
    val frag = url.substringAfter("#Intent;", "")
    if (frag.isBlank()) return null
    for (part in frag.split(';')) {
        if (part.startsWith("S.browser_fallback_url=")) {
            val raw = part.removePrefix("S.browser_fallback_url=")
            val decoded = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrNull() ?: return null
            val uri = runCatching { java.net.URI(decoded) }.getOrNull() ?: return null
            if ((uri.scheme == "https" || uri.scheme == "http") && isAllowedLoginHost(uri.host)) return decoded
            return null
        }
    }
    return null
}

/** Google's rejected-sign-in landing paths, for a clear fallback. */
/** Echo pattern: mask the embedded-WebView signature ("; wv" and
 *  "Version/x.y") so Google 2FA runs like a real browser and does
 *  not crawl/reject. */
internal fun cleanWebViewUa(ua: String): String =
    ua.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+\\s*"), "")

internal fun isLoginBlockedUrl(url: String): Boolean =
    url.contains("/signin/rejected") || url.contains("disallowed_useragent")

/** Session capture (evaluateJavascript reading ytcfg) only ever runs on
 *  YouTube's own music/www origin, never on a Google/intermediate page
 *  in the login chain (amanah: user sessions must not be spoofable). */
internal fun isYouTubeSessionOrigin(url: String): Boolean {
    val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
    return host == "music.youtube.com" || host == "www.youtube.com"
}

/** Hosts the Google sign-in chain may navigate through (Echo pattern).
 *  Build <=60 silently blocked googleapis/googlevideo/g.co navigations,
 *  which can strand the 2FA challenge page mid-redirect. */
internal fun isAllowedLoginHost(host: String?): Boolean {
    val h = host?.lowercase() ?: return false
    if (h == "g.co") return true
    return listOf(
        "google.com", "youtube.com", "gstatic.com",
        "googleusercontent.com", "googleapis.com", "googlevideo.com",
    ).any { h == it || h.endsWith(".$it") }
}

/** 2FA stall watchdog: Google prompt page polls in-page; if no
 *  navigation happens for this long on accounts.google.com the user
 *  gets a reload/anonymous escape instead of waiting forever. */
internal const val LOGIN_STALL_MS = 75_000L
internal fun isLoginStalled(lastNavigationMs: Long, nowMs: Long, currentUrl: String?): Boolean =
    currentUrl?.contains("accounts.google.com") == true &&
        nowMs - lastNavigationMs >= LOGIN_STALL_MS

/** Capture gate: SAPISID jar plus page identity. Do not require
 *  LOGGED_IN alone: the music shell can expose DATASYNC_ID before
 *  (or without) that flag, and Bos build 62 only captured after
 *  tapping a song forced another navigation. Polling below retries
 *  on the already-open music page, no tap/close/reopen needed. */
internal const val CAPTURE_GATE_WAIT_MS = 8_000L
internal fun shouldCaptureSession(
    jar: String, session: CookieStore.PageSession?,
    waitedMs: Long = CAPTURE_GATE_WAIT_MS, manual: Boolean = false,
): Boolean {
    val hasSapisid = jar.contains("SAPISID=") || jar.contains("__Secure-3PAPISID=")
    if (!hasSapisid) return false
    // ArchiveTune gate: LOGIN_INFO + a SAPISID variant is a complete
    // session. Build 67 also demanded SID/HSID/SSID, which may never
    // be readable from the music/www origin, so capture was held
    // 4-8s and login felt stuck after Google had already finished.
    if (jar.contains("LOGIN_INFO=")) return true
    // Page identity proves the account even if LOGIN_INFO lags.
    if (session?.loggedIn == true && !session.dataSyncId.isNullOrBlank()) return true
    if (session?.loggedIn == true) return true
    if (!session?.dataSyncId.isNullOrBlank()) return true
    // Last resort only: never hang login waiting for a cookie name.
    return manual || waitedMs >= CAPTURE_GATE_WAIT_MS
}
@Composable
private fun YouTubeLoginDialog(
    id: Boolean,
    onDismiss: () -> Unit,
    onLoggedIn: (String, CookieStore.PageSession?) -> Unit,
) {
    var blocked by remember { mutableStateOf(false) }
    var loginWebView by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableStateOf(0) }
    var lastNavigationMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var stalled by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf<String?>(null) }
    var sapisidSeenMs by remember { mutableStateOf<Long?>(null) }
    var rendererGone by remember { mutableStateOf(false) }
    var webViewGen by remember { mutableStateOf(0) }
    fun attemptCapture(view: WebView?, manual: Boolean = false) {
        if (captured || view == null) return
        val url = view.url ?: return
        if (!isYouTubeSessionOrigin(url)) return
        val jar = listOf(
            "https://music.youtube.com", "https://www.youtube.com",
        ).mapNotNull { CookieManager.getInstance().getCookie(it) }
            .joinToString("; ")
        if (!jar.contains("SAPISID=") && !jar.contains("__Secure-3PAPISID=")) return
        val now = System.currentTimeMillis()
        if (sapisidSeenMs == null) sapisidSeenMs = now
        val waited = now - (sapisidSeenMs ?: now)
        view.evaluateJavascript(
            "(function(){try{var c=window.ytcfg||{};var d=Object.assign({},(window.yt&&window.yt.config_)||{},c.data_||{});" +
                "var g=function(k){try{return c.get?c.get(k):d[k]}catch(e){return d[k]}};" +
                "return JSON.stringify({LOGGED_IN:!!g('LOGGED_IN'),VISITOR_DATA:g('VISITOR_DATA')||''," +
                "DATASYNC_ID:g('DATASYNC_ID')||'',SESSION_INDEX:g('SESSION_INDEX')});}catch(e){return ''}})()",
        ) { raw ->
            if (captured) return@evaluateJavascript
            val page = raw?.trim('"')?.replace("\\\"", "\"").orEmpty()
            val session = page.takeIf { it.isNotBlank() }
                ?.let { CookieStore.parsePageSession(it) }
            if (shouldCaptureSession(jar, session, waited, manual)) {
                captured = true
                onLoggedIn(jar, session)
            }
        }
    }
    // Returning from the Google prompt notification must restart the
    // page's JS polling timers, or the 2FA page waits forever.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, loginWebView) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                loginWebView?.onResume()
                loginWebView?.resumeTimers()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                // Persist jar before switching to Google notification.
                flushCookiesAsync()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(loginWebView) {
        while (true) {
            delay(5_000)
            val wv = loginWebView ?: continue
            stalled = isLoginStalled(lastNavigationMs, System.currentTimeMillis(), wv.url)
        }
    }
    // Existing-session path: ServiceLogin can land straight on the
    // music SPA, where onPageFinished fires before ytcfg is ready
    // (or not again at all). Poll capture until it succeeds so the
    // user never has to tap a song / close / reopen to be captured.
    LaunchedEffect(loginWebView) {
        while (!captured) {
            delay(1_000)
            attemptCapture(loginWebView)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = if (id) "Tutup" else "Close", modifier = Modifier.size(30.dp))
                    }
                    Text(
                        if (id) "Masuk YouTube" else "Sign in to YouTube",
                        fontWeight = FontWeight.Bold, fontSize = 17.sp,
                        modifier = Modifier.weight(1f),
                    )
                    // Fixed header slot (Metrolist pattern): manual finish
                    // is always in the same place, so the WebView layout
                    // never jumps when reaching YouTube. Enabled only on
                    // a YouTube origin where capture is allowed.
                    TextButton(
                        onClick = { attemptCapture(loginWebView, manual = true) },
                        enabled = isYouTubeSessionOrigin(currentUrl.orEmpty()),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(if (id) "Selesai masuk" else "Complete sign-in") }
                }
                if (blocked) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            if (id) "Google menolak login di jendela ini. Coba lagi, atau lanjut anonim saja, aplikasi tetap jalan."
                            else "Google refused sign-in in this window. Try again, or continue anonymously; the app still works.",
                            color = Muted, fontSize = 13.sp,
                        )
                        Row {
                            Button(onClick = { blocked = false; loginWebView?.loadUrl(YOUTUBE_LOGIN_URL) }) {
                                Text(if (id) "Coba lagi" else "Try again")
                            }
                            Spacer(Modifier.width(10.dp))
                            TextButton(onClick = onDismiss) {
                                Text(if (id) "Lanjut anonim" else "Continue anonymously")
                            }
                        }
                    }
                }
                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = Accent,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (stalled && !blocked) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            if (id) "Verifikasi lama? Ketuk Ya di notifikasi Google, lalu tunggu sebentar. Kalau tetap macet, muat ulang halaman ini atau pilih Coba cara lain di halaman Google."
                            else "Verification taking long? Tap Yes on the Google notification, then wait a moment. If it stays stuck, reload this page or choose Try another way on Google's page.",
                            color = Muted, fontSize = 13.sp,
                        )
                        Row {
                            Button(onClick = {
                                stalled = false
                                lastNavigationMs = System.currentTimeMillis()
                                loginWebView?.reload()
                            }) { Text(if (id) "Muat ulang" else "Reload") }
                            Spacer(Modifier.width(10.dp))
                            TextButton(onClick = onDismiss) {
                                Text(if (id) "Lanjut anonim" else "Continue anonymously")
                            }
                        }
                    }
                }
                if (rendererGone) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            if (id) "Halaman login tertutup sistem. Coba lagi ya."
                            else "The sign-in page was closed by the system. Please retry.",
                            color = Muted, fontSize = 13.sp,
                        )
                        Button(onClick = { rendererGone = false; webViewGen++ }) {
                            Text(if (id) "Coba lagi" else "Retry")
                        }
                    }
                }
                if (!rendererGone) androidx.compose.runtime.key(webViewGen) { AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { if (loginWebView === it) loginWebView = null; flushCookiesAsync(); it.stopLoading(); it.destroy() },
                    factory = { context ->
                        WebView(context).apply {
                            loginWebView = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.databaseEnabled = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            // Default WebView UA (Archive/Aura/InnerTune; build 54 login
                            // succeeded on Bos phone). UA-clean from build 58 coincided
                            // with slow 2FA, so it is reverted.
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    if (scheme != "http" && scheme != "https") {
                                        // Google chain deep-link: load its HTTPS
                                        // fallback instead of silently stopping.
                                        intentFallbackUrl(request.url.toString())?.let { view.loadUrl(it) }
                                        return true
                                    }
                                    return !isAllowedLoginHost(request.url.host)
                                }
                                override fun onRenderProcessGone(
                                    view: WebView,
                                    detail: android.webkit.RenderProcessGoneDetail,
                                ): Boolean {
                                    rendererGone = true
                                    return true
                                }
                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                    loadProgress = 0
                                    currentUrl = url
                                    lastNavigationMs = System.currentTimeMillis()
                                    stalled = false
                                }
                                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                    currentUrl = url
                                    lastNavigationMs = System.currentTimeMillis()
                                }
                                override fun onPageFinished(view: WebView, url: String) {
                                    currentUrl = url
                                    lastNavigationMs = System.currentTimeMillis()
                                    // Persist trust cookies even if app is
                                    // closed mid-verification.
                                    if (url.contains("accounts.google.com"))
                                        flushCookiesAsync()
                                    if (isLoginBlockedUrl(url)) { blocked = true; return }
                                    attemptCapture(view)
                                }
                            }
                            // Do NOT clear cookies (Aura/InnerTune pattern): clearing forced
                            // a fresh 2FA challenge on every login open and verification
                            // crawled. Existing Google session lets ServiceLogin continue
                            // straight to YouTube; Keluar still wipes the jar.
                            loadUrl(YOUTUBE_LOGIN_URL)
                        }
                    },
                ) }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    s: Strings,
    language: AppLanguage,
    onLanguage: () -> Unit,
    onCheckUpdate: () -> Unit,
    updateChecking: Boolean,
    updateMessage: String?,
    onCookieChanged: () -> Unit = {},
) {
    var crash by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { crash = withContext(Dispatchers.IO) { CrashLog.last(ctx) } }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Header(s, language, onLanguage) }
        item {
            Text(s.settings, fontWeight = FontWeight.Black, fontSize = 28.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Text("${s.language}: ${if (language == AppLanguage.ID) "Indonesia" else "English"}",
                color = Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        item { AccountSection(language, onCookieChanged) }
        item {
            NeuButton(
                onClick = onCheckUpdate,
                enabled = !updateChecking,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp),
            ) {
                Text(
                    when {
                        updateChecking && language == AppLanguage.ID -> "Mengecek update..."
                        updateChecking -> "Checking for updates..."
                        language == AppLanguage.ID -> "Cek update"
                        else -> "Check for updates"
                    },
                    color = Accent, fontWeight = FontWeight.Bold,
                )
            }
            updateMessage?.let {
                Text(it, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
            }
            crash?.let { Text(it.take(4000), color = Color(0xFFFCA5A5), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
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
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    var showFavorites by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Header(s, language, onLanguage) }
        item {
            Text(s.collection, fontWeight = FontWeight.Black, fontSize = 28.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.heightIn(min = 48.dp)
                        .then(if (!showFavorites) Modifier.neuInset(16) else Modifier.neuRaised(16))
                        .clickable { showFavorites = false }.padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(s.recent, color = if (!showFavorites) Accent else Color.White, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.heightIn(min = 48.dp)
                        .then(if (showFavorites) Modifier.neuInset(16) else Modifier.neuRaised(16))
                        .clickable { showFavorites = true }.padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.favorites, color = if (showFavorites) Accent else Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (!showFavorites) {
            if (recent.isEmpty()) {
                item { Text(s.emptyCollection, color = Muted, modifier = Modifier.padding(20.dp)) }
            }
            itemsIndexed(recent, key = { index, song -> "recent-$index-${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                SongRow(song, s, false, favoriteIds.contains(song.id),
                    { onPlay(recent, index) }, { onMix(song) }, { onFavorite(song) })
            }
        } else {
            if (favorites.isEmpty()) {
                item { Text(s.favorites, color = Muted, modifier = Modifier.padding(20.dp)) }
            }
            itemsIndexed(favorites, key = { index, song -> "fav-$index-${song.id}" }, contentType = { _, _ -> "song" }) { index, song ->
                SongRow(song, s, false, true, { onPlay(favorites, index) }, { onMix(song) }, { onFavorite(song) })
            }
        }
    }
}

@Composable
private fun SongCard(song: Song, onClick: () -> Unit, onMix: () -> Unit, s: Strings) {
    Card(
        Modifier.width(144.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Bg),
    ) {
        Column {
            Cover(song, Modifier.fillMaxWidth().aspectRatio(1f), 12)
            Spacer(Modifier.height(10.dp))
            Text(song.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.heightIn(min = 48.dp).clickable(onClick = onMix).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Headphones, contentDescription = s.startMix, tint = Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(s.mix, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .neuRaised(18).clickable(onClick = onPlay).padding(horizontal = 12.dp, vertical = 10.dp),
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
            Icon(Icons.Filled.Headphones, contentDescription = s.startMix, tint = Muted)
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
private fun Cover(song: Song, modifier: Modifier, radius: Int, px: Int = 320, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Indigo), contentAlignment = Alignment.Center) {
        if (song.thumbnail != null) {
            // Ask Google/Coil for a small thumb, not the full-size artwork: scrolling stays light.
            val url = remember(song.thumbnail, px) { sizedThumbnail(song.thumbnail, px) }
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context).data(url).size(Size(px, px)).crossfade(false).build()
                },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = scale,
            )
        } else {
            Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = Color.White)
        }
    }
}

private val ThumbSizeRegex = Regex("=w\\d+-h\\d+")
private val HqThumbRegex = Regex("/hqdefault\\.jpg")
private val MaxResThumbRegex = Regex("/maxresdefault\\.jpg")

private fun sizedThumbnail(url: String, px: Int): String =
    if (px > 320) {
        // Now Playing: keep 16:9 video thumbs at 16:9, do not force square.
        url.replace(ThumbSizeRegex, "=w$px-h${px * 9 / 16}")
            .replace(Regex("/mqdefault\\.jpg"), "/hqdefault.jpg")
    } else {
        url.replace(ThumbSizeRegex, "=w$px-h$px")
            .replace(HqThumbRegex, "/mqdefault.jpg")
            .replace(MaxResThumbRegex, "/mqdefault.jpg")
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
    Surface(color = Color(0xFF1B1B24), shadowElevation = 12.dp) {
        Column {
            val positionMs by PlaybackService.positionMs.collectAsState()
            val progress = if (player.durationMs > 0) positionMs.toFloat() / player.durationMs else 0f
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
) {
    val song = player.current ?: return
    Surface(Modifier.fillMaxSize(), color = Bg) {
        // YTM-style balance (Bos reference 2026-12-28): cover sits in the
        // middle, controls below it, queue as small text at bottom center.
        // Weighted spacers share the empty space instead of dumping it all
        // under the controls. No like/comment/save/share buttons.
        // Full iPod-style neumorphism panel (Bos sample), down chevron
        // to minimise instead of an X; queue stays under the start time.
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(14.dp).shadow(18.dp, RoundedCornerShape(36.dp))
                .clip(RoundedCornerShape(36.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF1D1D27), Color(0xFF101016))))
                .border(1.dp, Color(0xFF30303E), RoundedCornerShape(36.dp))
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = s.close, modifier = Modifier.size(32.dp))
                }
                Text(
                    s.nowPlaying, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(56.dp))
            }
            Spacer(Modifier.weight(1f))
            val isVideoThumb = song.thumbnail?.contains("ytimg.com/vi/") == true ||
                song.thumbnail?.contains("default.jpg") == true
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (isVideoThumb) {
                    // YouTube video thumbnail is 16:9; showing it square with
                    // Crop zoomed/cropped Bos's cover. Normal YTM size, calm.
                    Cover(song, Modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(16f / 9f), 16, px = 800, scale = ContentScale.Fit)
                } else {
                    Cover(song, Modifier.widthIn(max = 420.dp).fillMaxWidth(0.82f).aspectRatio(1f), 16, px = 800, scale = ContentScale.Fit)
                }
            }
            Spacer(Modifier.height(28.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(song.title, fontWeight = FontWeight.Black, fontSize = 24.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(song.artist, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Spacer(Modifier.height(14.dp))
            val duration = player.durationMs.coerceAtLeast(1)
            val positionMs by PlaybackService.positionMs.collectAsState()
            var scrub by remember(song.id) { mutableFloatStateOf(-1f) }
            Slider(
                value = if (scrub >= 0f) scrub else positionMs.coerceIn(0, duration).toFloat(),
                onValueChange = { scrub = it },
                onValueChangeFinished = { if (scrub >= 0f) onSeek(scrub.toLong()); scrub = -1f },
                valueRange = 0f..duration.toFloat(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(if (scrub >= 0f) scrub.toLong() else positionMs), color = Muted, fontSize = 12.sp)
                Text(formatTime(player.durationMs), color = Muted, fontSize = 12.sp)
            }
            // Bos: ANTREAN under the start time (left), big touch target.
            Row(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.heightIn(min = 52.dp).neuRaised(16)
                        .clickable(onClick = onQueue)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.QueueMusic, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            s.queue.uppercase(),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        )
                    }
                }
            }
            player.error?.let { Text(it, color = Color(0xFFFCA5A5), fontSize = 13.sp) }
            Spacer(Modifier.height(10.dp))
            // Neumorphism Soft UI dark click wheel (Bos pattern, own drawing):
            // shuffle top, previous left, next right, play/pause bottom,
            // favorite center. Clear white/accent icon contrast.
            Box(
                Modifier.size(264.dp).shadow(18.dp, CircleShape).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF23232E), Color(0xFF121218))))
                    .border(1.dp, Color(0xFF343442), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(108.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF0E0E14), Color(0xFF1B1B24))))
                        .border(1.dp, Color(0xFF2C2C38), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = onFavorite, modifier = Modifier.size(56.dp)) {
                        Icon(
                            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = s.favorite,
                            tint = if (isFavorite) Accent else Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onShuffle, modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).size(56.dp)) {
                    Icon(Icons.Filled.Shuffle, contentDescription = s.shuffle,
                        tint = if (player.shuffle) Accent else Color.White, modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = onPrevious, modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = s.previous, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = onNext, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = s.next, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(56.dp)
                        .clip(CircleShape).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (player.isBuffering) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp))
                    else Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (player.isPlaying) s.pause else s.play,
                        tint = Color.White, modifier = Modifier.size(36.dp),
                    )
                }
            }
            IconButton(onClick = onRepeat) {
                Icon(
                    if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = s.repeat,
                    tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) Muted else Accent,
                )
            }
            Spacer(Modifier.weight(1.15f))
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
