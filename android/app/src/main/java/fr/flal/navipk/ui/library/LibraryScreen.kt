package fr.flal.navipk.ui.library

import fr.flal.navipk.ui.components.appear
import fr.flal.navipk.data.UiPrefs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DiscFull
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.api.Album
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.RadioManager
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    onAlbumClick: (String) -> Unit,
    onArtistsClick: () -> Unit = {},
    onSongsClick: () -> Unit = {},
    onAlbumsClick: () -> Unit = {},
    onYearsClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { song, queue -> PlayerManager.playSong(song, queue) }
) {
    var recentAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var frequentAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var topSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isShuffling by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val pageSize = 40

    fun loadHome() {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                coroutineScope {
                    val newestDeferred = async {
                        SubsonicClient.getApi().getAlbumList2(type = "newest", size = pageSize, offset = 0)
                    }
                    val frequentDeferred = async {
                        runCatching {
                            SubsonicClient.getApi().getAlbumList2(type = "frequent", size = 10, offset = 0)
                        }.getOrNull()
                    }
                    val randomDeferred = async {
                        runCatching {
                            SubsonicClient.getApi().getRandomSongs(size = 10)
                        }.getOrNull()
                    }

                    val newest = newestDeferred.await().subsonicResponse.albumList2?.album ?: emptyList()
                    recentAlbums = newest
                    hasMore = newest.size >= pageSize

                    val freq = frequentDeferred.await()?.subsonicResponse?.albumList2?.album ?: emptyList()
                    frequentAlbums = if (freq.isNotEmpty()) freq else newest.take(6)

                    topSongs = randomDeferred.await()?.subsonicResponse?.randomSongs?.song ?: emptyList()
                }
            } catch (e: Exception) {
                errorMessage = e.localizedMessage ?: "Failed to load library"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadHome()
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisibleIndex = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalItems = gridState.layoutInfo.totalItemsCount
            hasMore && !isLoadingMore && !isLoading && totalItems > 0 && lastVisibleIndex >= totalItems - 6
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && recentAlbums.isNotEmpty()) {
            isLoadingMore = true
            try {
                val response = SubsonicClient.getApi().getAlbumList2(
                    type = "newest",
                    size = pageSize,
                    offset = recentAlbums.size
                )
                val loaded = response.subsonicResponse.albumList2?.album ?: emptyList()
                recentAlbums = recentAlbums + loaded
                hasMore = loaded.size >= pageSize
            } catch (_: Exception) {
            } finally {
                isLoadingMore = false
            }
        }
    }

    fun startDecadeMix(decadeStart: Int) {
        scope.launch {
            try {
                val res = SubsonicClient.getApi().getRandomSongs(200)
                val all = res.subsonicResponse.randomSongs?.song ?: emptyList()
                val era = all.filter { it.year != null && it.year in decadeStart until (decadeStart + 10) }
                val mix = if (era.isNotEmpty()) era.shuffled() else all.shuffled()
                if (mix.isNotEmpty()) {
                    PlayerManager.playSong(mix.first(), mix)
                }
            } catch (_: Exception) {}
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
    ) {
        when {
            isLoading -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = AccentBlue)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Loading albums from Navidrome...", fontSize = 12.sp, color = TextSecondary)
                }
            }

            errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(AccentRose.copy(alpha = 0.1f))
                            .border(1.dp, AccentRose.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                            .padding(24.dp)
                    ) {
                        Text(errorMessage ?: "Connection error", color = AccentRose, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { loadHome() },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Retry", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    state = gridState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().appear()
                ) {
                    topSongs.firstOrNull()?.let { featured ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .height(if (LocalConfiguration.current.screenHeightDp < 500) 140.dp else 220.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Brush.horizontalGradient(listOf(MixCardStart, MixCardEnd)))
                                    .border(1.dp, SkCardBorderStrong, RoundedCornerShape(24.dp))
                                    .clickable { onPlaySong(featured, topSongs) }
                            ) {
                                CachedArtworkImage(
                                    imageUrl = featured.coverArtUrl(500),
                                    cacheKey = "spotlight-hero-" + (featured.coverArt ?: featured.id),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC160B29), Color(0xFF160B29)))
                                ))
                                Column(
                                    Modifier.align(Alignment.BottomStart).padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Library spotlight", color = Color(0xFFD8C4FF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(featured.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(featured.artist ?: "Unknown artist", color = Color(0xFFE4D9F3), fontSize = 14.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                        Text("Play tracks", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                    // 1. Search Launcher Card (matches HomeScreen.tsx)
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(SurfaceVariantDark)
                                .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                                .clickable(onClick = onSearchClick)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AccentBlue.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = AccentBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Search songs, artists, albums...",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Explore Navidrome library & YouTube Music",
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(AccentEmerald.copy(alpha = 0.15f))
                                    .border(1.dp, AccentEmerald.copy(alpha = 0.3f), RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "SEARCH",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentEmerald
                                )
                            }
                        }
                    }

                    // 2. Quick Actions Pill Row
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Shuffle All Library gradient pill
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        Brush.horizontalGradient(listOf(AccentBlueDark, AccentIndigo))
                                    )
                                    .clickable(enabled = !isShuffling) {
                                        isShuffling = true
                                        scope.launch {
                                            try {
                                                val res = SubsonicClient.getApi().getRandomSongs(50)
                                                val songs = res.subsonicResponse.randomSongs?.song ?: emptyList()
                                                PlayerManager.shufflePlay(songs)
                                            } catch (_: Exception) {
                                            } finally {
                                                isShuffling = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                            ) {
                                if (isShuffling) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.Shuffle,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = "Shuffle All Library",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }

                            // Songs, artists, albums and years are reached through the Songs tab. Keep
                            // one way in for anyone whose bottom bar has none of them.
                            if (UiPrefs.tabs.split(",").none { it in listOf("songs", "albums", "artists") }) {
                                QuickNavPill("All Songs", Icons.Default.MusicNote, AccentIndigo, onSongsClick)
                            }
                        }
                    }

                    // 3. Instant Library Mixes Card
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    Brush.linearGradient(listOf(MixCardStart, MixCardEnd))
                                )
                                .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AccentPurpleLight.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = AccentPurpleLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Instant Library Mixes",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Auto-curated continuous mixes from your music",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MixTile(
                                    title = "Track Radio Mix",
                                    subtitle = topSongs.firstOrNull()?.let { "Based on ${it.title}" } ?: "Dynamic radio",
                                    icon = Icons.Default.Radio,
                                    accent = AccentPurpleLight,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        topSongs.firstOrNull()?.let { RadioManager.startRadio(it) }
                                    }
                                )
                                MixTile(
                                    title = "Artist Spotlight Mix",
                                    subtitle = topSongs.firstOrNull()?.artist ?: "Top artists mix",
                                    icon = Icons.Default.People,
                                    accent = AccentIndigo,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        scope.launch {
                                            val artist = topSongs.firstOrNull()?.artist
                                            if (!artist.isNullOrBlank()) {
                                                val res = runCatching {
                                                    SubsonicClient.getApi().search3(query = artist, artistCount = 1, albumCount = 0, songCount = 30)
                                                }.getOrNull()
                                                val songs = res?.subsonicResponse?.searchResult3?.song ?: emptyList()
                                                if (songs.isNotEmpty()) {
                                                    PlayerManager.shufflePlay(songs)
                                                    return@launch
                                                }
                                            }
                                            if (topSongs.isNotEmpty()) PlayerManager.shufflePlay(topSongs)
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MixTile(
                                    title = "2020s Decade Mix",
                                    subtitle = "Recent era releases",
                                    icon = Icons.Default.CalendarMonth,
                                    accent = AccentBlue,
                                    modifier = Modifier.weight(1f),
                                    onClick = { startDecadeMix(2020) }
                                )
                                MixTile(
                                    title = "2010s Decade Mix",
                                    subtitle = "Classic 2010s hits",
                                    icon = Icons.Default.CalendarMonth,
                                    accent = AccentEmerald,
                                    modifier = Modifier.weight(1f),
                                    onClick = { startDecadeMix(2010) }
                                )
                            }
                        }
                    }

                    // 4. Featured / Quick Pick Songs Section
                    if (topSongs.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(AccentAmber.copy(alpha = 0.15f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.LocalFireDepartment,
                                                contentDescription = null,
                                                tint = AccentAmber,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Quick Picks",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = "Fresh tracks from your library",
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(AccentAmber.copy(alpha = 0.15f))
                                            .border(1.dp, AccentAmber.copy(alpha = 0.3f), RoundedCornerShape(50))
                                            .clickable { onPlaySong(topSongs.first(), topSongs) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = Color(0xFFFCD34D),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Play All",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFFCD34D)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(CardDark)
                                        .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                                        .padding(6.dp)
                                ) {
                                    topSongs.take(6).forEachIndexed { idx, song ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { onPlaySong(song, topSongs) }
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextSecondary,
                                                modifier = Modifier.width(22.dp)
                                            )
                                            CachedArtworkImage(
                                                imageUrl = song.coverArtUrl(100),
                                                cacheKey = "song-cover-" + (song.coverArt ?: song.id) + "-100",
                                                contentDescription = song.title,
                                                modifier = Modifier.size(40.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(SurfaceVariantDark)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = song.title,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = listOfNotNull(song.artist, song.album)
                                                        .joinToString(" • ")
                                                        .ifBlank { "Unknown Artist" },
                                                    fontSize = 11.sp,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = { RadioManager.startRadio(song) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Radio,
                                                    contentDescription = "Start radio",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. Most Played Albums Horizontal Shelf
                    if (frequentAlbums.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(AccentIndigo.copy(alpha = 0.15f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.TrendingUp,
                                                contentDescription = null,
                                                tint = AccentIndigo,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Most Played Albums",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = "Your most frequently spun albums",
                                                fontSize = 11.sp,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${frequentAlbums.size} albums",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    frequentAlbums.forEach { album ->
                                        AlbumCard(
                                            album = album,
                                            onClick = { onAlbumClick(album.id) },
                                            modifier = Modifier.width(146.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 6. Recent Albums Header
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Recent Albums",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Newly added to your Navidrome music library",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                                Text(
                                    text = "${recentAlbums.size} albums",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    items(recentAlbums, key = { it.id }) { album ->
                        AlbumCard(
                            album = album,
                            onClick = { onAlbumClick(album.id) },
                            modifier = Modifier.animateItem()
                        )
                    }

                    if (isLoadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = AccentBlue
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickNavPill(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(TextPrimary.copy(alpha = 0.06f))
            .border(1.dp, SkCardBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFFE5E5E5),
            maxLines = 1
        )
    }
}

@Composable
private fun MixTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            fontSize = 10.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AlbumCard(album: Album, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(CardDark)
        ) {
            CachedArtworkImage(
                imageUrl = SubsonicClient.getCoverArtUrl(album.coverArt?.takeIf { it.isNotBlank() } ?: album.id, 300),
                cacheKey = "album-cover-" + (album.coverArt?.takeIf { it.isNotBlank() } ?: album.id) + "-300",
                contentDescription = album.name,
                modifier = Modifier.fillMaxSize(),
                fallbackImageUrl = album.coverArt?.takeIf { it.isNotBlank() && it != album.id }
                    ?.let { SubsonicClient.getCoverArtUrl(album.id, 300) }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = album.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.artist ?: "Unknown Artist",
            fontSize = 12.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (album.year != null && album.year > 0) {
            Text(
                text = "${album.year}",
                fontSize = 10.sp,
                color = TextMuted,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}
