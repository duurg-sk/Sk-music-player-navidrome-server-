package fr.flal.navipk.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.Playlist
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.api.youtube.YoutubeClient
import fr.flal.navipk.data.YouTubeLibraryManager
import fr.flal.navipk.data.YouTubePlaylist
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen(
    onPlaylistClick: (String) -> Unit
) {
    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }
    var ytPlaylistToDelete by remember { mutableStateOf<YouTubePlaylist?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    val ytPlaylists by YouTubeLibraryManager.playlists.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(refreshTrigger) {
        isLoading = true
        try {
            val response = SubsonicClient.getApi().getPlaylists()
            playlists = response.subsonicResponse.playlists?.playlist ?: emptyList()
        } catch (_: Exception) {
        } finally {
            isLoading = false
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = { showCreateDialog = false; newPlaylistName = "" },
            title = { Text("New Playlist", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newPlaylistName.trim()
                        if (name.isNotEmpty()) {
                            showCreateDialog = false
                            newPlaylistName = ""
                            scope.launch {
                                try {
                                    val response = SubsonicClient.getApi().createPlaylist(name)
                                    if (response.subsonicResponse.status == "ok") {
                                        snackbarHostState.showSnackbar("Playlist \"$name\" created")
                                        refreshTrigger++
                                    } else {
                                        snackbarHostState.showSnackbar(
                                            "Error: ${response.subsonicResponse.error?.message ?: "unknown"}"
                                        )
                                    }
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar("Error: ${e.localizedMessage}")
                                }
                            }
                        }
                    }
                ) { Text("Create", color = AccentBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false; newPlaylistName = "" }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    playlistToDelete?.let { playlist ->
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = { playlistToDelete = null },
            title = { Text("Delete Playlist", color = TextPrimary) },
            text = { Text("Delete \"${playlist.name}\"?", color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        playlistToDelete = null
                        scope.launch {
                            try {
                                val response = SubsonicClient.getApi().deletePlaylist(playlist.id)
                                if (response.subsonicResponse.status == "ok") {
                                    snackbarHostState.showSnackbar("Playlist deleted")
                                    refreshTrigger++
                                } else {
                                    snackbarHostState.showSnackbar(
                                        "Error: ${response.subsonicResponse.error?.message ?: "unknown"}"
                                    )
                                }
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("Error: ${e.localizedMessage}")
                            }
                        }
                    }
                ) { Text("Delete", color = AccentRose) }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    ytPlaylistToDelete?.let { playlist ->
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = { ytPlaylistToDelete = null },
            title = { Text("Delete Playlist", color = TextPrimary) },
            text = { Text("Delete \"${playlist.name}\"?", color = TextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        ytPlaylistToDelete = null
                        YouTubeLibraryManager.deletePlaylist(playlist.id)
                        scope.launch {
                            snackbarHostState.showSnackbar("Playlist deleted")
                        }
                    }
                ) { Text("Delete", color = AccentRose) }
            },
            dismissButton = {
                TextButton(onClick = { ytPlaylistToDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = {
                if (!isImporting) {
                    showImportDialog = false
                    importUrl = ""
                }
            },
            title = { Text("Import YouTube Playlist", color = TextPrimary) },
            text = {
                Column {
                    OutlinedTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        label = { Text("Playlist URL") },
                        singleLine = true,
                        enabled = !isImporting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isImporting) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AccentBlue)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Importing...", color = TextSecondary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = importUrl.trim()
                        if (url.isNotEmpty()) {
                            isImporting = true
                            scope.launch {
                                try {
                                    val result = YoutubeClient.getPlaylistSongs(url)
                                    val pl = YouTubeLibraryManager.createPlaylist(result.name)
                                    YouTubeLibraryManager.addSongsToPlaylist(pl.id, result.songs)
                                    showImportDialog = false
                                    importUrl = ""
                                    snackbarHostState.showSnackbar(
                                        "\"${result.name}\" imported (${result.songs.size} tracks)"
                                    )
                                } catch (e: Exception) {
                                    snackbarHostState.showSnackbar(
                                        "Error: ${e.localizedMessage ?: "import failed"}"
                                    )
                                } finally {
                                    isImporting = false
                                }
                            }
                        }
                    },
                    enabled = !isImporting && importUrl.isNotBlank()
                ) { Text("Import", color = AccentBlue) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showImportDialog = false; importUrl = "" },
                    enabled = !isImporting
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Scaffold(
        containerColor = NearBlack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = AccentBlueDark,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create playlist")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(NearBlack)
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.QueueMusic, contentDescription = null, tint = AccentBlue)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Your Playlists",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, SkCardBorderStrong, RoundedCornerShape(10.dp))
                        .clickable { showImportDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import YouTube", fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentBlue)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (playlists.isNotEmpty()) {
                        item {
                            Text(
                                "Navidrome",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentBlue,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                    items(playlists) { playlist ->
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = Color(0xFF12121A),
                                headlineColor = TextPrimary,
                                supportingColor = TextSecondary
                            ),
                            headlineContent = { Text(playlist.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = {
                                Text("${playlist.songCount ?: 0} tracks")
                            },
                            trailingContent = {
                                IconButton(onClick = { playlistToDelete = playlist }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete",
                                        tint = AccentRose
                                    )
                                }
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, SkCardBorder, RoundedCornerShape(12.dp))
                                .clickable { onPlaylistClick(playlist.id) }
                        )
                    }
                    if (ytPlaylists.isNotEmpty()) {
                        item {
                            Text(
                                "Local Playlists",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentPurpleLight,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                    }
                    items(ytPlaylists, key = { it.id }) { playlist ->
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = Color(0xFF12121A),
                                headlineColor = TextPrimary,
                                supportingColor = TextSecondary
                            ),
                            headlineContent = { Text(playlist.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = {
                                Text("${playlist.songs.size} tracks")
                            },
                            trailingContent = {
                                IconButton(onClick = { ytPlaylistToDelete = playlist }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete",
                                        tint = AccentRose
                                    )
                                }
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, SkCardBorder, RoundedCornerShape(12.dp))
                                .clickable { onPlaylistClick(playlist.id) }
                        )
                    }
                }
            }
        }
    }
}
