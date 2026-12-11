package fr.flal.navipk.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.player.SmartAutoplayManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferencesManager: PreferencesManager,
    onLogout: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    var autoplayEnabled by remember { mutableStateOf(preferencesManager.isAutoplayEnabled()) }
    var autoQueueAllowed by remember { mutableStateOf(preferencesManager.isAutoQueueAdditionEnabled()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Server Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Navidrome Server",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = preferencesManager.getServerUrl(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "User: ${preferencesManager.getUsername()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = {
                            isTestingConnection = true
                            testResult = null
                            scope.launch {
                                val start = System.currentTimeMillis()
                                try {
                                    val res = SubsonicClient.getApi().ping()
                                    val elapsed = System.currentTimeMillis() - start
                                    if (res.subsonicResponse.status == "ok") {
                                        testSuccess = true
                                        testResult = "Connected successfully (${elapsed}ms) - Subsonic v${res.subsonicResponse.version}"
                                    } else {
                                        testSuccess = false
                                        testResult = "Server returned error: ${res.subsonicResponse.error?.message}"
                                    }
                                } catch (e: Exception) {
                                    testSuccess = false
                                    testResult = "Connection failed: ${e.localizedMessage}"
                                } finally {
                                    isTestingConnection = false
                                }
                            }
                        },
                        enabled = !isTestingConnection,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Test Connection")
                    }

                    if (testResult != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = testResult!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testSuccess == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Smart Autoplay Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Smart Autoplay (YouTube Music style)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Automatically identifies and enqueues similar songs from your Navidrome library when the queue ends.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Smart Autoplay", style = MaterialTheme.typography.bodyMedium)
                            Text("Continuous playback with recommendations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = autoplayEnabled,
                            onCheckedChange = {
                                autoplayEnabled = it
                                preferencesManager.setAutoplayEnabled(it)
                                SmartAutoplayManager.setAutoplayEnabled(it)
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic Queue Additions", style = MaterialTheme.typography.bodyMedium)
                            Text("Append recommended tracks before queue finishes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = autoQueueAllowed,
                            onCheckedChange = {
                                autoQueueAllowed = it
                                preferencesManager.setAutoQueueAdditionEnabled(it)
                                SmartAutoplayManager.setAutoQueueAdditionsAllowed(it)
                            }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    var saveToPlaylistEnabled by remember { mutableStateOf(preferencesManager.isSaveToPlaylistEnabled()) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save to Navidrome Playlist", style = MaterialTheme.typography.bodyMedium)
                            Text("Save recommendation batches to '{title} yt recommend'", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = saveToPlaylistEnabled,
                            onCheckedChange = {
                                saveToPlaylistEnabled = it
                                preferencesManager.setSaveToPlaylistEnabled(it)
                                SmartAutoplayManager.setSaveToPlaylistEnabled(it)
                            }
                        )
                    }
                }
            }

            // Account & Logout
            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ExitToApp, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }

            Text(
                text = "sk music player v1.0.0 • Based on NaviPK (MIT License)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}
