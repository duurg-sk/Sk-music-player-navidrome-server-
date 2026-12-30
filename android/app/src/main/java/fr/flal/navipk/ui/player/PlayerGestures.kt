package fr.flal.navipk.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import fr.flal.navipk.api.coverArtUrl
import fr.flal.navipk.data.UiPrefs
import fr.flal.navipk.api.Song
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.ui.components.CachedArtworkImage
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

enum class SwipeAxis { HORIZONTAL, VERTICAL }

/** Where the current swipe is, so the player can draw it while the finger moves. */
class PlayerSwipeState {
    var axis by mutableStateOf(SwipeAxis.VERTICAL)
    val offset = Animatable(0f)
    var width by mutableFloatStateOf(1f)
    var height by mutableFloatStateOf(1f)
    /** Set while the new song slides in, when no preview should be drawn. */
    var entering by mutableStateOf(false)
    val extent get() = if (axis == SwipeAxis.HORIZONTAL) width else height

    /** The action configured for the direction the finger is currently pulling. */
    val action: String
        get() {
            val value = offset.value
            if (entering) return "entering"
            if (value == 0f) return "none"
            return actionFor(axis, value)
        }

    fun actionFor(axis: SwipeAxis, value: Float): String = when (axis) {
        SwipeAxis.HORIZONTAL -> if (value < 0) UiPrefs.swipeLeft else UiPrefs.swipeRight
        SwipeAxis.VERTICAL -> if (value < 0) UiPrefs.swipeUp else UiPrefs.swipeDown
    }
}

/** The song a "next" or "previous" swipe would land on, or null at the end of the queue. */
fun PlayerState.swipeTarget(action: String): Song? {
    val step = when (action) {
        "next" -> 1
        "previous" -> -1
        else -> return null
    }
    val index = currentIndex + step
    if (index in queue.indices) return queue[index]
    return if (repeatMode == Player.REPEAT_MODE_ALL && queue.size > 1) queue[(index + queue.size) % queue.size] else null
}

/**
 * Taps and swipes for the whole player. Buttons, sliders and scrolling lists handle their
 * own touches first; everything else lands here.
 */
fun Modifier.playerGestures(
    state: PlayerSwipeState,
    scope: CoroutineScope,
    playerState: State<PlayerState>,
    enabled: Boolean,
    run: State<(String) -> Unit>
): Modifier = if (!enabled) pointerInput(Unit) { detectTapGestures { } } else this
    .pointerInput(UiPrefs.doubleTap, UiPrefs.longPress) {
        detectTapGestures(
            onTap = { run.value(UiPrefs.tap) },
            onDoubleTap = if (UiPrefs.doubleTap == "none") null else ({ run.value(UiPrefs.doubleTap) }),
            onLongPress = if (UiPrefs.longPress == "none") null else ({ run.value(UiPrefs.longPress) })
        )
    }
    .pointerInput(Unit) {
        val velocity = VelocityTracker()
        var x = 0f
        var y = 0f
        var locked = false
        var settling: Job? = null
        detectDragGestures(
            onDragStart = {
                settling?.cancel()
                state.entering = false
                velocity.resetTracking()
                x = 0f
                y = 0f
                locked = false
                state.width = size.width.toFloat().coerceAtLeast(1f)
                state.height = size.height.toFloat().coerceAtLeast(1f)
                scope.launch { state.offset.snapTo(0f) }
            },
            onDragCancel = { settling = scope.launch { state.offset.animateTo(0f) } },
            onDragEnd = {
                val speed = velocity.calculateVelocity().let {
                    if (state.axis == SwipeAxis.HORIZONTAL) it.x else it.y
                }
                val distance = if (state.axis == SwipeAxis.HORIZONTAL) x else y
                val action = state.actionFor(state.axis, distance)
                val farEnough = abs(distance) >= state.extent * 0.22f ||
                    (abs(distance) >= 56.dp.toPx() && abs(speed) >= 800.dp.toPx() && sign(speed) == sign(distance))
                val direction = sign(distance)
                settling = scope.launch {
                    val target = playerState.value.swipeTarget(action)
                    val skip = action == "next" || action == "previous"
                    when {
                        !farEnough || action == "none" || (skip && target == null) -> state.offset.animateTo(0f)
                        skip -> {
                            state.offset.animateTo(direction * state.extent, tween(180))
                            run.value(action)
                            // The new song enters from the side the swipe was heading towards.
                            state.entering = true
                            state.offset.snapTo(-direction * state.extent * 0.35f)
                            state.offset.animateTo(0f, tween(220))
                            state.entering = false
                        }
                        action == "close" -> {
                            state.offset.animateTo(direction * state.extent, tween(220))
                            run.value(action)
                        }
                        action == "queue" -> {
                            state.offset.animateTo(direction * state.extent, tween(220))
                            run.value(action)
                            state.offset.snapTo(0f)
                        }
                        else -> {
                            run.value(action)
                            state.offset.animateTo(0f)
                        }
                    }
                }
            }
        ) { change, drag ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            x += drag.x
            y += drag.y
            if (!locked) {
                state.axis = if (abs(x) > abs(y)) SwipeAxis.HORIZONTAL else SwipeAxis.VERTICAL
                locked = true
            }
            val value = if (state.axis == SwipeAxis.HORIZONTAL) x else y
            scope.launch { state.offset.snapTo(value) }
        }
    }

/** Moves the whole player, revealing the app behind it. */
fun Modifier.followClose(state: PlayerSwipeState): Modifier = graphicsLayer {
    if (state.action == "close") {
        if (state.axis == SwipeAxis.HORIZONTAL) translationX = state.offset.value
        else translationY = state.offset.value
    }
}

/** Moves the now-playing content for every action except closing and opening the queue. */
fun Modifier.followSwipe(state: PlayerSwipeState, playerState: PlayerState): Modifier = graphicsLayer {
    val action = state.action
    val factor = when (action) {
        "close", "queue" -> 0f
        "next", "previous" -> if (playerState.swipeTarget(action) != null) 1f else 0.15f
        "entering" -> 1f
        "none" -> 0.08f
        else -> 0.25f
    }
    val shift = state.offset.value * factor
    if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
    if (factor == 1f) alpha = 1f - 0.5f * (abs(state.offset.value) / state.extent).coerceIn(0f, 1f)
}

/** What a swipe is about to do: the queue rising, the next song, or the action's name. */
@Composable
fun BoxScope.SwipePreview(state: PlayerSwipeState, playerState: PlayerState, labels: Map<String, String>) {
    val action by remember(state) { derivedStateOf { state.action } }
    when (action) {
        "queue" -> QueuePeek(state, playerState)
        "next", "previous" -> playerState.swipeTarget(action)?.let { SongPeek(state, it, action) }
        "none", "close", "entering" -> Unit
        else -> Text(
            labels[action].orEmpty(),
            color = OnPlayerPrimary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer { alpha = (abs(state.offset.value) / (state.extent * 0.22f)).coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(50))
                .background(NearBlack.copy(alpha = 0.85f))
                .padding(horizontal = 20.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun QueuePeek(state: PlayerSwipeState, playerState: PlayerState) {
    val upcoming = playerState.queue.drop(playerState.currentIndex + 1).take(8)
    Column(
        Modifier
            .fillMaxSize()
            // Slides in from the edge opposite the swipe, so an upward swipe pulls it up.
            .graphicsLayer {
                val value = state.offset.value
                val shift = value + if (value < 0) state.extent else -state.extent
                if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
            }
            .clip(RoundedCornerShape(24.dp))
            .background(NearBlack)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Up next", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (upcoming.isEmpty()) Text("Nothing else in the queue", color = TextSecondary)
        upcoming.forEach { SongRow(it) }
    }
}

@Composable
private fun BoxScope.SongPeek(state: PlayerSwipeState, song: Song, action: String) {
    Column(
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = 72.dp, start = 24.dp, end = 24.dp)
            .graphicsLayer {
                val value = state.offset.value
                val shift = value - sign(value) * state.extent
                if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
                alpha = (abs(value) / (state.extent * 0.3f)).coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(20.dp))
            .background(NearBlack.copy(alpha = 0.92f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(if (action == "next") "Next" else "Previous", color = AccentBlue, fontSize = 12.sp)
        SongRow(song)
    }
}

@Composable
private fun SongRow(song: Song) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CachedArtworkImage(
            imageUrl = song.coverArtUrl(200),
            cacheKey = "swipe-cover-" + (song.coverArt ?: song.id),
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(CardDark)
        )
        Column(Modifier.weight(1f)) {
            Text(song.title, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist ?: "Unknown artist", color = TextSecondary, fontSize = 12.sp, maxLines = 1)
        }
    }
}
