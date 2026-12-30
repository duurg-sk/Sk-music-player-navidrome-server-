package fr.flal.navipk.ui.search

import fr.flal.navipk.ui.components.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import fr.flal.navipk.data.CacheManager
import fr.flal.navipk.data.LyricsHit
import fr.flal.navipk.data.MusicLibrary
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import fr.flal.navipk.api.*
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.ui.library.SongItem
import fr.flal.navipk.ui.library.formatDuration
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

@Composable
fun SearchScreen(
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var artists by remember { mutableStateOf<List<Artist>>(emptyList()) }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var retryTrigger by remember { mutableIntStateOf(0) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchSource by rememberSaveable { mutableStateOf("navidrome") }
    var ytSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var lyricHits by remember { mutableStateOf<List<LyricsHit>>(emptyList()) }
    val lyricsRevision by MusicLibrary.revision.collectAsState()
    val downloadedIds by CacheManager.cachedSongIds.collectAsState()
    var isResolvingUrls by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    // Lyrics are searched on the device, so matches appear even when the server is unreachable.
    LaunchedEffect(query, searchSource, lyricsRevision) {
        val term = query.trim()
        if (term.length < 2 || searchSource != "navidrome") {
            lyricHits = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        lyricHits = try {
            MusicLibrary.searchLyrics(term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(query, searchSource, retryTrigger) {
        val term = query.trim()
        if (term.isBlank()) {
            artists = emptyList()
            albums = emptyList()
            songs = emptyList()
            ytSongs = emptyList()
            searchError = null
            hasSearched = false
            isLoading = false
            return@LaunchedEffect
        }

        // Debounce typing so a request runs shortly after the user pauses.
        delay(350)
        isLoading = true
        hasSearched = true
        searchError = null
        artists = emptyList()
        albums = emptyList()
        songs = emptyList()
        ytSongs = emptyList()

        try {
            if (searchSource == "youtube") {
                ytSongs = YoutubeClient.search(term)
            } else {
                val response = SubsonicClient.getApi().search3(term)
                val body = response.subsonicResponse
                if (body.status != "ok") {
                    throw IllegalStateException(body.error?.message ?: "The music server rejected the search.")
                }
                val result = body.searchResult3
                artists = result?.artist.orEmpty()
                albums = result?.album.orEmpty()
                songs = result?.song.orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline: fall back to title, artist and album matches in the saved library.
            val offline = if (searchSource == "navidrome") {
                runCatching {
                    MusicLibrary.cachedSongs().filter { s ->
                        listOfNotNull(s.title, s.artist, s.album).any { it.contains(term, ignoreCase = true) }
                    }.take(30)
                }.getOrDefault(emptyList())
            } else emptyList()
            if (offline.isNotEmpty()) songs = offline
            else searchError = e.localizedMessage ?: "Search failed. Check your connection and try again."
        } finally {
            if (currentCoroutineContext().isActive) isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Search Input Row matching preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    isLoading = it.isNotBlank()
                    hasSearched = it.isNotBlank()
                    searchError = null
                },
                placeholder = {
                    Text("Search songs, artists, albums...", fontSize = 13.sp, color = TextMuted)
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(18.dp))
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { retryTrigger++ }),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            query = ""
                            artists = emptyList()
                            albums = emptyList()
                            songs = emptyList()
                            ytSongs = emptyList()
                            hasSearched = false
                            searchError = null
                            isLoading = false
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceVariantDark,
                    unfocusedContainerColor = SurfaceVariantDark,
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = SkCardBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )

            Box(
                modifier = Modifier
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentBlueDark)
                    .clickable { retryTrigger++ }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Source toggle chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = searchSource == "navidrome",
                onClick = { searchSource = "navidrome" },
                label = { Text("Navidrome Library") },
                leadingIcon = {
                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = AccentBlueDark,
                    selectedLabelColor = Color.White,
                    selectedLeadingIconColor = Color.White
                )
            )
            FilterChip(
                selected = searchSource == "youtube",
                onClick = { searchSource = "youtube" },
                label = { Text("YouTube Music") },
                leadingIcon = {
                    Icon(Icons.Default.OndemandVideo, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = AccentRose,
                    selectedLabelColor = Color.White,
                    selectedLeadingIconColor = Color.White
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading && lyricHits.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentBlue)
                    }
                }
                searchError != null && lyricHits.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("Search failed", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(searchError ?: "Something went wrong", fontSize = 13.sp, color = TextSecondary)
                        TextButton(onClick = { retryTrigger++ }) {
                            Text("Try again", color = AccentBlue)
                        }
                    }
                }
                !hasSearched -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (searchSource == "youtube") "Search for music on YouTube"
                            else "Search for artists, albums, or songs",
                            fontSize = 14.sp,
                            color = TextSecondary
                        )
                    }
                }
                searchSource == "youtube" && ytSongs.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No results for \"$query\"",
                            fontSize = 14.sp,
                            color = TextSecondary
                        )
                    }
                }
                searchSource == "navidrome" && artists.isEmpty() && albums.isEmpty() && songs.isEmpty() &&
                    lyricHits.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No results for \"$query\"",
                            fontSize = 14.sp,
                            color = TextSecondary
                        )
                    }
                }
                searchSource == "youtube" -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .appear()
                            .clip(RoundedCornerShape(22.dp))
                            .background(CardDark)
                            .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                    ) {
                        item {
                            Text(
                                "Songs",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                            )
                        }
                        items(ytSongs) { song ->
                            SongItem(
                                song = song,
                                trackNumber = 0,
                                showThumbnail = true,
                                onClick = {
                                    scope.launch {
                                        isResolvingUrls = true
                                        try {
                                            ytSongs.map { s ->
                                                async(Dispatchers.IO) {
                                                    try { YoutubeClient.getStreamUrl(s.youtubeId) } catch (_: Exception) {}
                                                }
                                            }.awaitAll()
                                            onPlaySong(song, ytSongs)
                                        } finally {
                                            isResolvingUrls = false
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .appear()
                            .clip(RoundedCornerShape(22.dp))
                            .background(CardDark)
                            .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
                    ) {
                        if (artists.isNotEmpty()) {
                            item {
                                Text(
                                    "Artists",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentBlue,
                                    modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                                )
                            }
                            items(artists) { artist ->
                                ListItem(
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = TextPrimary,
                                        supportingColor = TextSecondary
                                    ),
                                    headlineContent = { Text(artist.name) },
                                    supportingContent = {
                                        artist.albumCount?.let { Text("$it albums") }
                                    },
                                    modifier = Modifier.clickable { onArtistClick(artist.id) }
                                )
                            }
                        }

                        if (albums.isNotEmpty()) {
                            item {
                                Text(
                                    "Albums",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentIndigo,
                                    modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                                )
                            }
                            items(albums) { album ->
                                ListItem(
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = TextPrimary,
                                        supportingColor = TextSecondary
                                    ),
                                    headlineContent = {
                                        Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        album.artist?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    },
                                    leadingContent = {
                                        AsyncImage(
                                            model = album.coverArt?.let { SubsonicClient.getCoverArtUrl(it, 100) },
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    },
                                    modifier = Modifier.clickable { onAlbumClick(album.id) }
                                )
                            }
                        }

                        if (songs.isNotEmpty()) {
                            item {
                                Text(
                                    "Songs",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentEmerald,
                                    modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                                )
                            }
                            items(songs) { song ->
                                ListItem(
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = TextPrimary,
                                        supportingColor = TextSecondary
                                    ),
                                    headlineContent = {
                                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        Text(
                                            listOfNotNull(song.artist, song.album).joinToString(" • "),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingContent = {
                                        AsyncImage(
                                            model = song.coverArtUrl(100),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    },
                                    trailingContent = { SongTrailing(song, song.id in downloadedIds) },
                                    modifier = Modifier.clickable {
                                        onPlaySong(song, songs)
                                    }
                                )
                            }
                        }

                        if (lyricHits.isNotEmpty()) {
                            item {
                                Text(
                                    "Lyrics",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentBlue,
                                    modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp)
                                )
                            }
                            items(lyricHits, key = { "lyrics:" + it.song.id }) { hit ->
                                ListItem(
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color.Transparent,
                                        headlineColor = TextPrimary,
                                        supportingColor = TextSecondary
                                    ),
                                    headlineContent = {
                                        Text(hit.song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        Column {
                                            hit.song.artist?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                            Text(
                                                highlighted(hit, AccentBlue),
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    leadingContent = {
                                        AsyncImage(
                                            model = hit.song.coverArtUrl(100),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    },
                                    trailingContent = { SongTrailing(hit.song, hit.song.id in downloadedIds) },
                                    modifier = Modifier.clickable {
                                        onPlaySong(hit.song, lyricHits.map { it.song })
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (isResolvingUrls) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentBlue)
                }
            }
        }
    }
}

@Composable
private fun SongTrailing(song: Song, downloaded: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (downloaded) {
            Icon(
                Icons.Default.DownloadDone,
                contentDescription = "Downloaded",
                tint = AccentEmerald,
                modifier = Modifier.size(16.dp)
            )
        }
        song.duration?.let {
            Text(formatDuration(it), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

/** The matching lyric excerpt with the matched words emphasised. */
private fun highlighted(hit: LyricsHit, color: Color): AnnotatedString = buildAnnotatedString {
    var text = hit.match.excerpt
    // Start near the first match so it is not cut off in long lines.
    val first = hit.match.highlights.firstOrNull()?.first ?: 0
    var cut = 0
    if (first > 40) {
        cut = text.lastIndexOf(' ', first - 20).coerceAtLeast(0)
        text = "…" + text.substring(cut)
        cut -= 1
    }
    append(text)
    for (range in hit.match.highlights) {
        val start = range.first - cut
        val end = range.last + 1 - cut
        if (start >= 0 && end <= text.length) {
            addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), start, end)
        }
    }
}
