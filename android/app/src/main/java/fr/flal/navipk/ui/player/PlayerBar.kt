package fr.flal.navipk.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.player.PlayerManager
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MiniPlayer(
    playerState: PlayerState,
    onExpand: () -> Unit
) {
    val song = playerState.currentSong ?: return
    var progress by remember { mutableFloatStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()
    val dragOffsetX = remember { Animatable(0f) }
    val swipeThreshold = 100f

    LaunchedEffect(playerState.isPlaying, playerState.currentSong) {
        while (true) {
            val pos = PlayerManager.getCurrentPosition()
            val dur = PlayerManager.getDuration().coerceAtLeast(1L)
            progress = pos.toFloat() / dur.toFloat()
            delay(500)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) }
            .clip(RoundedCornerShape(22.dp))
            .background(CardDark.copy(alpha = 0.97f))
            .border(1.dp, SkCardBorder, RoundedCornerShape(22.dp))
            .pointerInput(song.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        coroutineScope.launch {
                            val currentOffset = dragOffsetX.value
                            if (currentOffset < -swipeThreshold) {
                                PlayerManager.next()
                            } else if (currentOffset > swipeThreshold) {
                                PlayerManager.previous()
                            }
                            dragOffsetX.animateTo(0f, spring())
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch {
                            dragOffsetX.animateTo(0f, spring())
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        coroutineScope.launch {
                            dragOffsetX.snapTo((dragOffsetX.value + dragAmount).coerceIn(-240f, 240f))
                        }
                    }
                )
            }
            .clickable {
                if (abs(dragOffsetX.value) < 10f) {
                    onExpand()
                }
            }
    ) {
        Column {
            // Gradient progress bar matching preview PlayerBar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(Brush.horizontalGradient(listOf(AccentBlue, AccentIndigo)))
                )
            }

            Row(
                modifier = Modifier
                    .height(68.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CachedArtworkImage(
                    imageUrl = song.coverArtUrl(120),
                    cacheKey = "player-cover-" + (song.coverArt ?: song.id) + "-120",
                    contentDescription = song.title,
                    modifier = Modifier.size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceVariantDark)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = song.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = song.artist ?: "Unknown Artist",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }

                if (playerState.isBuffering || playerState.isLoadingYoutube || playerState.isRetryingPlayback) {
                    Box(
                        modifier = Modifier.size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(AccentBlue)
                            .clickable { PlayerManager.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = NearBlack
                        )
                    }
                } else {
                    Crossfade(
                        targetState = playerState.isPlaying,
                        label = "playPause"
                    ) { isPlaying ->
                        Box(
                            modifier = Modifier.size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(AccentBlue)
                                .clickable { PlayerManager.togglePlayPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = NearBlack,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = { PlayerManager.next() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = TextSecondary
                    )
                }
            }
        }
    }
}
