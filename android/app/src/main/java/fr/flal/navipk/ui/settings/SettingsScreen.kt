package fr.flal.navipk.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.api.SubsonicClient
import fr.flal.navipk.data.PreferencesManager
import fr.flal.navipk.player.SmartAutoplayManager
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.PlaybackReportDiagnostics
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    preferencesManager: PreferencesManager,
    onLogout: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val playbackReports by PlaybackReportDiagnostics.entries.collectAsState()
    val refillStatus by SmartAutoplayManager.lastRefillSummary.collectAsState()
    val isRefilling by SmartAutoplayManager.isFetchingAutoplay.collectAsState()
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }

    var autoplayEnabled by remember { mutableStateOf(preferencesManager.isAutoplayEnabled()) }
    var autoQueueAllowed by remember { mutableStateOf(preferencesManager.isAutoQueueAdditionEnabled()) }
    var saveToPlaylistEnabled by remember { mutableStateOf(preferencesManager.isSaveToPlaylistEnabled()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Server Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark)
                .border(1.dp, SkCardBorderStrong, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Navidrome Server",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AccentBlue
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "sk Music Cloud Server",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
            Text(
                text = "User: ${preferencesManager.getUsername()}",
                fontSize = 12.sp,
                color = TextSecondary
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
                                testResult = "Connected (${elapsed}ms) - Subsonic v${res.subsonicResponse.version}"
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
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlueDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isTestingConnection) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Test Connection")
            }

            if (testResult != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = testResult!!,
                    fontSize = 12.sp,
                    color = if (testSuccess == true) AccentEmerald else AccentRose
                )
            }
        }

        // Navidrome playback report diagnostics
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark)
                .border(1.dp, SkCardBorderStrong, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "ListenBrainz / Playback diagnostics",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AccentBlue
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "This app reports playback to Navidrome. Navidrome then forwards eligible plays to ListenBrainz.",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Text("Navidrome player ID: ${PlaybackReportDiagnostics.CLIENT_ID}", fontSize = 13.sp, color = TextPrimary)
            Text(
                text = "User-Agent: ${PlaybackReportDiagnostics.USER_AGENT}",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Important: In your Navidrome web settings, open the Players section for this user and enable external scrobbling for the NaviPK player. This setting is separate from Symfonium.",
                fontSize = 12.sp,
                color = AccentAmber
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (playbackReports.isEmpty()) {
                    "No playback report captured yet. Play a Navidrome song for at least 30 seconds, then return here."
                } else {
                    "Latest report: ${playbackReports.last().state} — ${playbackReports.last().result}"
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (playbackReports.lastOrNull()?.result == "ACCEPTED") AccentEmerald else TextPrimary
            )
            Text(
                text = "Captured reports: ${playbackReports.size} (latest 100 kept during this app session)",
                fontSize = 11.sp,
                color = TextSecondary
            )
            playbackReports.takeLast(5).asReversed().forEach { entry ->
                Text(
                    text = entry.asLine(),
                    fontSize = 10.sp,
                    color = if (entry.result == "ACCEPTED") AccentEmerald else AccentRose,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Playback diagnostics", PlaybackReportDiagnostics.exportText())
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Copy diagnostics")
                }
                OutlinedButton(
                    onClick = { PlaybackReportDiagnostics.clear() },
                    modifier = Modifier.weight(1f),
                    enabled = playbackReports.isNotEmpty()
                ) {
                    Text("Clear")
                }
            }
        }

        // Smart Autoplay Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceVariantDark)
                .border(1.dp, SkCardBorderStrong, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "Smart Autoplay (YouTube Music style)",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = AccentPurpleLight
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Automatically finds and enqueues matching songs from your Navidrome library when the queue gets low.",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Enable Smart Autoplay", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("Continuous playback with recommendations", fontSize = 12.sp, color = TextSecondary)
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

            Spacer(Modifier.height(10.dp))
            Text("Autoplay diagnostics", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(
                text = refillStatus ?: "No refill has been attempted in this session.",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { PlayerManager.requestAutoplayRefill() },
                enabled = !isRefilling,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRefilling) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Run Smart Autoplay test now")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = SkCardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Automatic Queue Additions", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("Append recommended tracks before queue finishes", fontSize = 12.sp, color = TextSecondary)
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

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = SkCardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Save to Navidrome Playlist", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
                    Text("Save recommendation batches to '{title} yt recommend'", fontSize = 12.sp, color = TextSecondary)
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

        // Account & Logout
        Button(
            onClick = onLogout,
            colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Sign Out", fontWeight = FontWeight.SemiBold)
        }

        Text(
            text = "sk music player • Powered by Navidrome & YouTube Music Autoplay",
            fontSize = 11.sp,
            color = TextMuted,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}
