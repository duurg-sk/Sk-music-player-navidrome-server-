package fr.flal.navipk

import fr.flal.navipk.ui.components.screenEnter
import fr.flal.navipk.ui.components.screenExit
import fr.flal.navipk.ui.components.screenPopEnter
import fr.flal.navipk.ui.components.screenPopExit
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import fr.flal.navipk.ui.player.settleSpring
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.Artwork
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.MusicLibrary
import fr.flal.navipk.data.SmartWork
import fr.flal.navipk.player.StreamCache
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.data.UpdateManager
import fr.flal.navipk.data.UiPrefs
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.components.SkTopBar
import fr.flal.navipk.ui.library.*
import fr.flal.navipk.ui.login.LoginScreen
import fr.flal.navipk.ui.player.FullPlayerSheet
import fr.flal.navipk.ui.player.MiniPlayer
import fr.flal.navipk.ui.search.SearchScreen
import fr.flal.navipk.ui.settings.SettingsScreen
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var preferencesManager: PreferencesManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferencesManager = PreferencesManager(this)
        ThemeMode.set(preferencesManager.getThemeMode())
        UiPrefs.init(this)
        AccentPalette.apply(UiPrefs.accent)
        Artwork.install(this, preferencesManager.getArtworkCacheMb())
        CacheManager.init(this)
        StreamCache.init(this, preferencesManager)
        YouTubeLibraryManager.init(this)
        YoutubeClient.init()

        if (preferencesManager.isLoggedIn()) {
            SubsonicClient.configure(
                preferencesManager.getServerUrl(),
                preferencesManager.getUsername(),
                preferencesManager.getPassword()
            )
            startSmartFeatures(this, preferencesManager)
            fr.flal.navipk.player.SmartAutoplayManager.setAutoplayEnabled(preferencesManager.isAutoplayEnabled())
            fr.flal.navipk.player.SmartAutoplayManager.setAutoQueueAdditionsAllowed(preferencesManager.isAutoQueueAdditionEnabled())
            fr.flal.navipk.player.SmartAutoplayManager.setSaveToPlaylistEnabled(preferencesManager.isSaveToPlaylistEnabled())
        }

        // Configure Navidrome credentials before attaching playback listeners. If a
        // service is already playing after an Activity recreation, its first state
        // callback can immediately submit a playback report.
        PlayerManager.connect(this)

        lifecycleScope.launch {
            UpdateManager.checkForUpdate(BuildConfig.VERSION_NAME)
        }

        enableEdgeToEdge()
        setContent {
            val light = ThemeMode.isLight
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            NaviPKApp(preferencesManager)
        }
    }
}

/** Opens the account's local library and schedules background work after sign-in. */
private fun startSmartFeatures(context: Context, preferences: PreferencesManager) {
    MusicLibrary.open(context, preferences.getServerUrl(), preferences.getUsername())
    CacheManager.resumePendingDownloads()
    SmartWork.schedule(context, preferences)
    SmartWork.indexLyrics(context, userRequested = false)
    SmartWork.scheduleLyricsIndex(context)
}

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val allTabs = listOf(
    NavTab("library", "Home", Icons.Default.Home),
    NavTab("search", "Search", Icons.Default.Search),
    NavTab("favorites", "Favorites", Icons.Default.Favorite),
    NavTab("playlists", "Playlists", Icons.Default.QueueMusic),
    NavTab("downloads", "Downloads", Icons.Default.Download),
    NavTab("albums", "Albums", Icons.Default.Album),
    NavTab("artists", "Artists", Icons.Default.Person),
    NavTab("songs", "Songs", Icons.Default.MusicNote)
)

@Composable
fun NaviPKApp(preferencesManager: PreferencesManager) {
    val navController = rememberNavController()

    // Library tabs replace each other so repeated browsing never builds a stack.
    fun openLibrarySection(route: String) {
        navController.navigate(route) {
            popUpTo("library") { inclusive = false }
            launchSingleTop = true
        }
    }
    val playerState by PlayerManager.state.collectAsState()
    val startDestination = if (preferencesManager.isLoggedIn()) "library" else "login"
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }

    val updateState by UpdateManager.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // How far the player sits below the screen: 0 is open, 1 is hidden.
    val playerHidden = remember { Animatable(if (showFullPlayer) 0f else 1f) }
    var draggingPlayer by remember { mutableStateOf(false) }
    val windowHeight by rememberUpdatedState(LocalContext.current.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f))
    LaunchedEffect(showFullPlayer, draggingPlayer) {
        if (draggingPlayer) return@LaunchedEffect
        if (showFullPlayer) playerHidden.animateTo(0f, settleSpring) else playerHidden.snapTo(1f)
    }
    val miniPlayerDrag = Modifier.pointerInput(Unit) {
        val velocity = VelocityTracker()
        var travelled = 0f
        fun finish(open: Boolean) {
            scope.launch {
                if (!open) {
                    playerHidden.animateTo(1f, settleSpring)
                    showFullPlayer = false
                }
                draggingPlayer = false
            }
        }
        detectVerticalDragGestures(
            onDragStart = {
                velocity.resetTracking()
                travelled = 0f
                draggingPlayer = true
                showFullPlayer = true
            },
            onDragCancel = { finish(false) },
            onDragEnd = {
                val speed = velocity.calculateVelocity().y
                finish(speed < -800.dp.toPx() || (-travelled > windowHeight * 0.22f && speed < 800.dp.toPx()))
            }
        ) { change, amount ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            travelled += amount
            scope.launch { playerHidden.snapTo((1f + travelled / windowHeight).coerceIn(0f, 1f)) }
        }
    }

    NaviPKTheme {
        val release = updateState.release
        if (release != null && release.tagName != preferencesManager.getDismissedVersion()) {
            UpdateDialog(
                releaseName = release.name.ifBlank { release.tagName },
                releaseNotes = release.body,
                downloadProgress = updateState.downloadProgress,
                isDownloading = updateState.isDownloading,
                onUpdate = { scope.launch { UpdateManager.downloadAndInstall(context) } },
                onLater = { UpdateManager.dismiss() },
                onIgnore = {
                    preferencesManager.setDismissedVersion(release.tagName)
                    UpdateManager.dismiss()
                }
            )
        }
        val isLoggedIn = currentRoute != null && currentRoute != "login"

        val topBarTitle = when (currentRoute) {
            "library" -> "Listen Now"
            "songs" -> "All Songs"
            "artists" -> "All Artists"
            "albums" -> "All Albums"
            "years" -> "Songs by Year"
            "favorites" -> "Favorites"
            "playlists" -> "Playlists"
            "downloads" -> "Downloads & Cache"
            "settings" -> "Settings"
            else -> null
        }

        val navTabs = UiPrefs.tabs.split(",").mapNotNull { r -> allTabs.find { it.route == r } }
        val showLabels = UiPrefs.tabLabels == "on"

        fun selectMainTab(route: String) {
            if (route == "library") {
                navController.popBackStack("library", inclusive = false)
            } else {
                navController.navigate(route) {
                    popUpTo("library") { inclusive = false }
                    launchSingleTop = true
                }
            }
        }
        fun isTabSelected(route: String): Boolean = currentRoute == route ||
            (route == "library" && navTabs.none { it.route == currentRoute } && currentRoute in listOf(
                "album/{albumId}", "artists", "artist/{artistId}", "songs", "albums", "years"
            )) || (route == "playlists" && currentRoute == "playlist/{playlistId}")

        BoxWithConstraints(Modifier.fillMaxSize().displayCutoutPadding()) {
        val useRail = maxWidth > maxHeight && maxWidth >= 480.dp
        Row(Modifier.fillMaxSize()) {
        if (isLoggedIn && useRail) {
            NavigationRail(
                modifier = Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding(),
                containerColor = SurfaceDark
            ) {
                navTabs.forEach { tab ->
                    NavigationRailItem(
                        selected = isTabSelected(tab.route),
                        onClick = { selectMainTab(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = if (showLabels) { { Text(tab.label, fontSize = 10.sp) } } else null,
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = AccentBlue,
                            selectedTextColor = TextPrimary,
                            indicatorColor = CardDark,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        }
        Scaffold(
            modifier = Modifier.weight(1f),
            containerColor = NearBlack,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isLoggedIn && topBarTitle != null) {
                    SkTopBar(
                        title = topBarTitle,
                        compact = useRail,
                        showBack = currentRoute in listOf("settings", "downloads"),
                        onBack = if (currentRoute in listOf("settings", "downloads")) {
                            { navController.popBackStack() }
                        } else null,
                        onOpenSearch = if (currentRoute != "search") {
                            {
                                navController.navigate("search") {
                                    popUpTo("library") {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        } else null,
                        onOpenSettings = if (currentRoute != "settings") {
                            {
                                navController.navigate("settings") {
                                    launchSingleTop = true
                                }
                            }
                        } else null
                    )
                }
            },
            bottomBar = {
                if (isLoggedIn) {
                    Column(
                        modifier = Modifier
                            .background(Color.Transparent)
                            .navigationBarsPadding()
                    ) {
                        AnimatedVisibility(
                            visible = playerState.currentSong != null,
                            enter = slideInVertically { it } + expandVertically() + fadeIn(),
                            exit = slideOutVertically { it } + shrinkVertically() + fadeOut()
                        ) {
                            Box(miniPlayerDrag) {
                                MiniPlayer(
                                    playerState = playerState,
                                    onExpand = { showFullPlayer = true }
                                )
                            }
                        }
                        if (!useRail) NavigationBar(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                            containerColor = SurfaceDark,
                            tonalElevation = 0.dp
                        ) {
                            navTabs.forEach { tab ->
                                val selected = isTabSelected(tab.route)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectMainTab(tab.route) },
                                    icon = {
                                        Icon(
                                            tab.icon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    },
                                    label = if (!showLabels) null else { {
                                        Text(
                                            tab.label,
                                            fontSize = 10.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    } },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AccentBlue,
                                        selectedTextColor = TextPrimary,
                                        indicatorColor = CardDark,
                                        unselectedIconColor = TextSecondary,
                                        unselectedTextColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = startDestination,
                enterTransition = { screenEnter(initialState.destination.route, targetState.destination.route) },
                exitTransition = { screenExit(targetState.destination.route) },
                popEnterTransition = { screenPopEnter(initialState.destination.route) },
                popExitTransition = { screenPopExit(initialState.destination.route) },
                modifier = Modifier
                    .fillMaxSize()
                    .background(NearBlack)
                    .padding(padding)
            ) {
                composable("login") {
                    LoginScreen(
                        initialServerUrl = preferencesManager.getServerUrl().ifBlank { PreferencesManager.DEFAULT_SERVER_URL },
                        initialUsername = preferencesManager.getUsername(),
                        onLoginSuccess = { serverUrl, username, password ->
                            // Configure the Subsonic API immediately after an in-session login.
                            // MainActivity.onCreate() only handles credentials that were already
                            // saved before launch; without this, autoplay/library requests run
                            // with an unconfigured SubsonicClient until the next app restart.
                            preferencesManager.save(serverUrl, username, password)
                            SubsonicClient.configure(serverUrl, username, password)
                            startSmartFeatures(context, preferencesManager)
                            fr.flal.navipk.player.SmartAutoplayManager.setAutoplayEnabled(
                                preferencesManager.isAutoplayEnabled()
                            )
                            fr.flal.navipk.player.SmartAutoplayManager.setAutoQueueAdditionsAllowed(
                                preferencesManager.isAutoQueueAdditionEnabled()
                            )
                            fr.flal.navipk.player.SmartAutoplayManager.setSaveToPlaylistEnabled(
                                preferencesManager.isSaveToPlaylistEnabled()
                            )
                            navController.navigate("library") {
                                popUpTo("login") { inclusive = true }
                            }
                        }
                    )
                }

                composable("library") {
                    LibraryScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate("album/$albumId")
                        },
                        onArtistsClick = {
                            openLibrarySection("artists")
                        },
                        onSongsClick = {
                            openLibrarySection("songs")
                        },
                        onAlbumsClick = {
                            openLibrarySection("albums")
                        },
                        onYearsClick = {
                            openLibrarySection("years")
                        },
                        onSearchClick = {
                            navController.navigate("search") {
                                popUpTo("library") {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("songs") {
                    SongsScreen(
                        onNavigateToArtists = { openLibrarySection("artists") },
                        onNavigateToAlbums = { openLibrarySection("albums") },
                        onNavigateToYears = { openLibrarySection("years") },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("albums") {
                    AlbumsScreen(
                        onAlbumClick = { albumId -> navController.navigate("album/$albumId") },
                        onNavigateToSongs = { openLibrarySection("songs") },
                        onNavigateToArtists = { openLibrarySection("artists") },
                        onNavigateToYears = { openLibrarySection("years") }
                    )
                }

                composable("years") {
                    YearsScreen(
                        onNavigateToSongs = { openLibrarySection("songs") },
                        onNavigateToArtists = { openLibrarySection("artists") },
                        onNavigateToAlbums = { openLibrarySection("albums") },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable(
                    "album/{albumId}",
                    arguments = listOf(navArgument("albumId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val albumId = backStackEntry.arguments?.getString("albumId") ?: return@composable
                    AlbumDetailScreen(
                        albumId = albumId,
                        onBack = { navController.popBackStack() },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("artists") {
                    ArtistsScreen(
                        onBack = { navController.popBackStack() },
                        onArtistClick = { artistId ->
                            navController.navigate("artist/$artistId")
                        },
                        onNavigateToSongs = { openLibrarySection("songs") },
                        onNavigateToAlbums = { openLibrarySection("albums") },
                        onNavigateToYears = { openLibrarySection("years") }
                    )
                }

                composable(
                    "artist/{artistId}",
                    arguments = listOf(navArgument("artistId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val artistId = backStackEntry.arguments?.getString("artistId") ?: return@composable
                    ArtistDetailScreen(
                        artistId = artistId,
                        onBack = { navController.popBackStack() },
                        onAlbumClick = { albumId ->
                            navController.navigate("album/$albumId")
                        }
                    )
                }

                composable("playlists") {
                    PlaylistsScreen(
                        onPlaylistClick = { playlistId ->
                            navController.navigate("playlist/$playlistId")
                        }
                    )
                }

                composable(
                    "playlist/{playlistId}",
                    arguments = listOf(navArgument("playlistId") { type = NavType.StringType })
                ) { backStackEntry ->
                    val playlistId = backStackEntry.arguments?.getString("playlistId") ?: return@composable
                    PlaylistDetailScreen(
                        playlistId = playlistId,
                        onBack = { navController.popBackStack() },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("search") {
                    SearchScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate("album/$albumId")
                        },
                        onArtistClick = { artistId ->
                            navController.navigate("artist/$artistId")
                        },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("favorites") {
                    FavoritesScreen(
                        onAlbumClick = { albumId ->
                            navController.navigate("album/$albumId")
                        },
                        onArtistClick = { artistId ->
                            navController.navigate("artist/$artistId")
                        },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("downloads") {
                    DownloadsScreen(
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("settings") {
                    SettingsScreen(
                        preferencesManager = preferencesManager,
                        onOpenDownloads = {
                            navController.navigate("downloads") { launchSingleTop = true }
                        },
                        onLogout = {
                            SmartWork.cancelAll(context)
                            preferencesManager.clear()
                            navController.navigate("login") {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }
        }
        }
        if (showFullPlayer) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = playerHidden.value * size.height }) {
                FullPlayerSheet(
                    playerState = playerState,
                    // The back button and arrow slide the player away before removing it.
                    onDismiss = {
                        scope.launch {
                            playerHidden.animateTo(1f, settleSpring)
                            showFullPlayer = false
                        }
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun UpdateDialog(
    releaseName: String,
    releaseNotes: String,
    downloadProgress: Float,
    isDownloading: Boolean,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
    onIgnore: () -> Unit
) {
    AlertDialog(
        containerColor = CardDark,
        onDismissRequest = { if (!isDownloading) onLater() },
        title = { Text("Update Available", color = TextPrimary) },
        text = {
            Column {
                Text("Version: $releaseName", color = TextSecondary)
                if (releaseNotes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(releaseNotes, color = TextSecondary)
                }
                if (isDownloading) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = AccentBlue
                    )
                }
            }
        },
        confirmButton = {
            if (!isDownloading) {
                TextButton(onClick = onUpdate) { Text("Update", color = AccentBlue) }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                Row {
                    TextButton(onClick = onIgnore) { Text("Ignore version", color = TextSecondary) }
                    TextButton(onClick = onLater) { Text("Later", color = TextSecondary) }
                }
            }
        }
    )
}
