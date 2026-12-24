package fr.flal.navipk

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
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.data.UpdateManager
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

    private fun configureArtworkLoader() {
        val appContext = applicationContext
        val networkDispatcher = Dispatcher().apply {
            // Navidrome recommends keeping concurrent cover-art requests at four or fewer.
            maxRequests = 4
            maxRequestsPerHost = 3
        }
        Coil.setImageLoader(
            ImageLoader.Builder(appContext)
                .okHttpClient {
                    OkHttpClient.Builder()
                        .dispatcher(networkDispatcher)
                        .build()
                }
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(java.io.File(appContext.cacheDir, "navipk-artwork"))
                        .maxSizeBytes(128L * 1024L * 1024L)
                        .build()
                }
                .build()
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferencesManager = PreferencesManager(this)
        AccentPalette.apply(preferencesManager.getAccentPreset())
        configureArtworkLoader()
        CacheManager.init(this, preferencesManager.getMaxCacheSizeMb())
        YouTubeLibraryManager.init(this)
        YoutubeClient.init()

        if (preferencesManager.isLoggedIn()) {
            SubsonicClient.configure(
                preferencesManager.getServerUrl(),
                preferencesManager.getUsername(),
                preferencesManager.getPassword()
            )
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
            NaviPKApp(preferencesManager)
        }
    }
}

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navTabs = listOf(
    NavTab("library", "Home", Icons.Default.Home),
    NavTab("search", "Search", Icons.Default.Search),
    NavTab("favorites", "Favorites", Icons.Default.Favorite),
    NavTab("playlists", "Playlists", Icons.Default.QueueMusic)
)

@Composable
fun NaviPKApp(preferencesManager: PreferencesManager) {
    val navController = rememberNavController()
    val playerState by PlayerManager.state.collectAsState()
    val startDestination = if (preferencesManager.isLoggedIn()) "library" else "login"
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }

    val updateState by UpdateManager.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
            "library" -> "sk music player"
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

        Scaffold(
            containerColor = NearBlack,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isLoggedIn && topBarTitle != null) {
                    SkTopBar(
                        title = topBarTitle,
                        showBack = currentRoute in listOf("settings", "downloads"),
                        onBack = if (currentRoute in listOf("settings", "downloads")) {
                            { navController.popBackStack() }
                        } else null,
                        onOpenSearch = if (currentRoute != "search") {
                            {
                                navController.navigate("search") {
                                    popUpTo(navController.graph.findStartDestination().id) {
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
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        if (playerState.currentSong != null) {
                            MiniPlayer(
                                playerState = playerState,
                                onExpand = { showFullPlayer = true }
                            )
                        }
                        NavigationBar(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp)
                                .clip(RoundedCornerShape(25.dp))
                                .border(1.dp, SkCardBorder, RoundedCornerShape(25.dp)),
                            containerColor = SurfaceDark,
                            tonalElevation = 0.dp
                        ) {
                            navTabs.forEach { tab ->
                                val selected = currentRoute == tab.route ||
                                    (tab.route == "library" && currentRoute in listOf(
                                        "album/{albumId}", "artists", "artist/{artistId}",
                                        "songs", "albums", "years"
                                    )) ||
                                    (tab.route == "playlists" && currentRoute in listOf("playlist/{playlistId}"))
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            tab.icon,
                                            contentDescription = tab.label,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            tab.label,
                                            fontSize = 10.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    },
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
                            navController.navigate("artists")
                        },
                        onSongsClick = {
                            navController.navigate("songs")
                        },
                        onAlbumsClick = {
                            navController.navigate("albums")
                        },
                        onYearsClick = {
                            navController.navigate("years")
                        },
                        onSearchClick = {
                            navController.navigate("search") {
                                popUpTo(navController.graph.findStartDestination().id) {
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
                        onNavigateToArtists = { navController.navigate("artists") { launchSingleTop = true } },
                        onNavigateToAlbums = { navController.navigate("albums") { launchSingleTop = true } },
                        onNavigateToYears = { navController.navigate("years") { launchSingleTop = true } },
                        onPlaySong = { song, queue ->
                            PlayerManager.playSong(song, queue)
                            showFullPlayer = true
                        }
                    )
                }

                composable("albums") {
                    AlbumsScreen(
                        onAlbumClick = { albumId -> navController.navigate("album/$albumId") },
                        onNavigateToSongs = { navController.navigate("songs") { launchSingleTop = true } },
                        onNavigateToArtists = { navController.navigate("artists") { launchSingleTop = true } },
                        onNavigateToYears = { navController.navigate("years") { launchSingleTop = true } }
                    )
                }

                composable("years") {
                    YearsScreen(
                        onNavigateToSongs = { navController.navigate("songs") { launchSingleTop = true } },
                        onNavigateToArtists = { navController.navigate("artists") { launchSingleTop = true } },
                        onNavigateToAlbums = { navController.navigate("albums") { launchSingleTop = true } },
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
                        onNavigateToSongs = { navController.navigate("songs") { launchSingleTop = true } },
                        onNavigateToAlbums = { navController.navigate("albums") { launchSingleTop = true } },
                        onNavigateToYears = { navController.navigate("years") { launchSingleTop = true } }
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
                        },
                        preferencesManager = preferencesManager
                    )
                }

                composable("settings") {
                    SettingsScreen(
                        preferencesManager = preferencesManager,
                        onOpenDownloads = {
                            navController.navigate("downloads") { launchSingleTop = true }
                        },
                        onLogout = {
                            preferencesManager.clear()
                            navController.navigate("login") {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }
        }

        if (showFullPlayer) {
            FullPlayerSheet(
                playerState = playerState,
                onDismiss = { showFullPlayer = false }
            )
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
