package fr.flal.navipk.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    playerState: PlayerState,
    onBack: () -> Unit,
    isOverlay: Boolean = false
) {
    val queue = playerState.queue
    val currentIndex = playerState.currentIndex
    val savedQueues by fr.flal.navipk.player.PhaseTwoManager.mediaQueues.collectAsState()
    val activeQueueId by fr.flal.navipk.player.PhaseTwoManager.activeMediaQueueId.collectAsState()
    var showMediaQueues by remember { mutableStateOf(false) }
    var renameQueueId by remember { mutableStateOf<String?>(null) }
    var renameValue by remember { mutableStateOf("") }

    val containerColor = if (isOverlay) Color.Transparent else NearBlack
    val contentColor = if (isOverlay) OnPlayerPrimary else TextPrimary
    val secondaryColor = if (isOverlay) OnPlayerSecondary else TextSecondary
    val primaryColor = AccentBlue

    Scaffold(
        containerColor = containerColor,
        contentColor = contentColor,
        topBar = {
            TopAppBar(
                title = { Text("Queue (${queue.size})", color = contentColor) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = contentColor,
                    navigationIconContentColor = contentColor
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = contentColor
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showMediaQueues = true }) {
                        Icon(
                            Icons.Default.QueueMusic,
                            contentDescription = "Media queues",
                            tint = primaryColor
                        )
                    }
                    FilterChip(
                        selected = playerState.isAutoplayEnabled,
                        onClick = { PlayerManager.toggleAutoplay() },
                        label = {
                            Text(
                                if (playerState.isAutoplayEnabled) "Autoplay ON" else "Autoplay OFF",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            )
        }
    ) { padding ->
        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Queue is empty",
                    style = MaterialTheme.typography.bodyLarge,
                    color = secondaryColor
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                itemsIndexed(queue) { index, song ->
                    val isCurrent = index == currentIndex
                    ListItem(
                        colors = ListItemDefaults.colors(
                            containerColor = Color.Transparent,
                            headlineColor = if (isCurrent) primaryColor else contentColor,
                            supportingColor = secondaryColor,
                            leadingIconColor = if (isCurrent) primaryColor else secondaryColor,
                            trailingIconColor = secondaryColor
                        ),
                        headlineContent = {
                            Text(
                                text = song.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        supportingContent = {
                            Text(
                                text = song.artist ?: "Unknown Artist",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingContent = {
                            if (isCurrent) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = "Now playing"
                                )
                            } else {
                                Text(
                                    "${index + 1}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = secondaryColor
                                )
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (index > 0) {
                                    IconButton(
                                        onClick = { PlayerManager.moveInQueue(index, index - 1) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            modifier = Modifier.size(24.dp),
                                            tint = secondaryColor
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(40.dp))
                                }
                                if (index < queue.size - 1) {
                                    IconButton(
                                        onClick = { PlayerManager.moveInQueue(index, index + 1) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            modifier = Modifier.size(24.dp),
                                            tint = secondaryColor
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(40.dp))
                                }
                                if (!isCurrent) {
                                    IconButton(
                                        onClick = { PlayerManager.removeFromQueue(index) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove",
                                            modifier = Modifier.size(20.dp),
                                            tint = secondaryColor
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(40.dp))
                                }
                            }
                        },
                        modifier = Modifier.clickable { PlayerManager.playAtIndex(index) }
                    )
                }
            }
        }
    }
    if (showMediaQueues) {
        AlertDialog(
            containerColor = if (isOverlay) CardDark else SurfaceDark,
            onDismissRequest = { showMediaQueues = false },
            title = { Text("Media queues", color = contentColor) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Your recent listening sessions are saved separately. Switching restores each queue's position and playback modes.",
                        color = secondaryColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (savedQueues.isEmpty()) {
                        Text("No saved queues yet.", color = secondaryColor)
                    }
                    savedQueues.forEach { saved ->
                        val active = saved.id == activeQueueId
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    if (!active) PlayerManager.switchMediaQueue(saved.id)
                                    showMediaQueues = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(
                                        saved.name + if (active) "  ·  Active" else "",
                                        color = if (active) primaryColor else contentColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${saved.snapshot.songs.size} tracks · ${saved.snapshot.songs.getOrNull(saved.snapshot.currentIndex)?.title.orEmpty()}",
                                        color = secondaryColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(onClick = {
                                renameQueueId = saved.id
                                renameValue = saved.name
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "Rename queue", tint = secondaryColor)
                            }
                            if (!active) {
                                IconButton(onClick = {
                                    fr.flal.navipk.player.PhaseTwoManager.deleteMediaQueue(saved.id)
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete queue", tint = secondaryColor)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMediaQueues = false }) { Text("Close", color = primaryColor) }
            }
        )
    }

    val queueToRename = renameQueueId
    if (queueToRename != null) {
        AlertDialog(
            containerColor = CardDark,
            onDismissRequest = { renameQueueId = null },
            title = { Text("Rename queue") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text("Queue name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    fr.flal.navipk.player.PhaseTwoManager.renameMediaQueue(queueToRename, renameValue)
                    renameQueueId = null
                }) { Text("Save", color = AccentBlue) }
            },
            dismissButton = {
                TextButton(onClick = { renameQueueId = null }) { Text("Cancel") }
            }
        )
    }

}
