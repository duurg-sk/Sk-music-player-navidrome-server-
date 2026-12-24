package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Song
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.ui.components.LibrarySection
import fr.flal.navipk.ui.components.LibrarySegmentedSwitcher
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun YearsScreen(
    onNavigateToSongs: () -> Unit,
    onNavigateToArtists: () -> Unit,
    onNavigateToAlbums: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit
) {
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedDecade by remember { mutableStateOf<Int?>(null) }
    var expandedYears by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        scope.launch {
            isLoading = true
            try {
                val res = runCatching {
                    SubsonicClient.getApi().search3(
                        query = "",
                        artistCount = 0,
                        albumCount = 0,
                        songCount = 2000
                    )
                }.getOrNull()
                val fetched = res?.subsonicResponse?.searchResult3?.song.orEmpty()
                songs = if (fetched.isNotEmpty()) {
                    fetched
                } else {
                    SubsonicClient.getApi().getRandomSongs(500).subsonicResponse.randomSongs?.song.orEmpty()
                }
            } catch (_: Exception) {
            } finally {
                isLoading = false
            }
        }
    }

    val yearGroups = remember(songs) {
        songs
            .filter { it.year != null && it.year in 1900..2099 }
            .groupBy { it.year!! }
            .toSortedMap(compareByDescending { it })
    }

    val decades = remember(yearGroups) {
        yearGroups.keys.map { (it / 10) * 10 }.distinct().sortedDescending()
    }

    val visibleYears = remember(yearGroups, selectedDecade) {
        val dec = selectedDecade
        if (dec == null) yearGroups.keys.toList()
        else yearGroups.keys.filter { it in dec until (dec + 10) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        LibrarySegmentedSwitcher(
            active = LibrarySection.YEARS,
            onNavigateToSongs = onNavigateToSongs,
            onNavigateToArtists = onNavigateToArtists,
            onNavigateToAlbums = onNavigateToAlbums,
            onNavigateToYears = {}
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(AccentAmber, AccentRose))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = Color.White)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Songs by Year",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "${yearGroups.size} release years indexed",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Decade chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val allSelected = selectedDecade == null
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (allSelected) AccentAmber else Color.White.copy(alpha = 0.06f))
                    .clickable { selectedDecade = null }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "All Decades (${yearGroups.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (allSelected) Color.Black else TextSecondary
                )
            }
            decades.forEach { dec ->
                val isSelected = selectedDecade == dec
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) AccentAmber else Color.White.copy(alpha = 0.06f))
                        .clickable { selectedDecade = if (isSelected) null else dec }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "${dec}s",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) Color.Black else TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentAmber)
                }
            }
            visibleYears.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No dated songs found", color = TextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleYears, key = { it }) { year ->
                        val yearSongs = yearGroups[year].orEmpty()
                        val isExpanded = year in expandedYears || visibleYears.size <= 3

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceVariantDark)
                                .border(1.dp, SkCardBorder, RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedYears = if (year in expandedYears) {
                                            expandedYears - year
                                        } else {
                                            expandedYears + year
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AccentAmber.copy(alpha = 0.15f))
                                            .border(1.dp, AccentAmber.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("YEAR", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = AccentAmber)
                                        Text("$year", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "$year",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${yearSongs.size} songs",
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AccentAmber)
                                            .clickable {
                                                if (yearSongs.isNotEmpty()) {
                                                    onPlaySong(yearSongs.first(), yearSongs)
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Play", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                    }

                                    IconButton(
                                        onClick = { PlayerManager.shufflePlay(yearSongs) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }

                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = TextSecondary
                                    )
                                }
                            }

                            if (isExpanded) {
                                HorizontalDivider(color = SkCardBorder)
                                yearSongs.forEachIndexed { idx, song ->
                                    SongItem(
                                        song = song,
                                        trackNumber = idx + 1,
                                        showThumbnail = true,
                                        onClick = { onPlaySong(song, yearSongs) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
