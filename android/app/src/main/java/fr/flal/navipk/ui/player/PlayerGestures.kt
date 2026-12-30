package fr.flal.navipk.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import fr.flal.navipk.data.UiPrefs
import fr.flal.navipk.api.Song
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.sign

val settleSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

enum class SwipeAxis { HORIZONTAL, VERTICAL }

/** Where the current swipe is, so the player can draw it while the finger moves. */
class PlayerSwipeState {
    var axis by mutableStateOf(SwipeAxis.VERTICAL)
    val offset = Animatable(0f)
    var width by mutableFloatStateOf(1f)
    var height by mutableFloatStateOf(1f)
    /** The song being skipped to, held still while the player catches up. */
    var committed by mutableStateOf<Song?>(null)
    val extent get() = if (axis == SwipeAxis.HORIZONTAL) width else height

    /** The action configured for the direction the finger is currently pulling. */
    val action: String
        get() {
            val value = offset.value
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
    run: State<(String) -> Unit>,
    openQueue: State<suspend (Float) -> Unit>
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
                state.committed = null
                velocity.resetTracking()
                x = 0f
                y = 0f
                locked = false
                state.width = size.width.toFloat().coerceAtLeast(1f)
                state.height = size.height.toFloat().coerceAtLeast(1f)
                scope.launch { state.offset.snapTo(0f) }
            },
            onDragCancel = { settling = scope.launch { state.offset.animateTo(0f, settleSpring) } },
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
                        !farEnough || action == "none" || (skip && target == null) ->
                            state.offset.animateTo(0f, settleSpring, speed)
                        skip -> {
                            state.committed = target
                            state.offset.animateTo(direction * state.extent, settleSpring, speed)
                            val from = playerState.value.currentIndex
                            run.value(action)
                            // The preview is already in place, so wait for the real song before swapping.
                            withTimeoutOrNull(600) {
                                snapshotFlow { playerState.value.currentIndex }.first { it != from }
                            }
                            state.offset.snapTo(0f)
                            state.committed = null
                        }
                        action == "close" -> {
                            state.offset.animateTo(direction * state.extent, settleSpring, speed)
                            run.value(action)
                        }
                        action == "queue" -> {
                            // Hand over to the queue sheet exactly where the finger left it.
                            openQueue.value((abs(state.offset.value) / state.extent).coerceIn(0f, 1f))
                            state.offset.snapTo(0f)
                        }
                        else -> {
                            run.value(action)
                            state.offset.animateTo(0f, settleSpring)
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

/** Nudges the screen for actions that have no animation of their own. */
fun Modifier.followSwipe(state: PlayerSwipeState, playerState: PlayerState): Modifier = graphicsLayer {
    val action = state.action
    val factor = when (action) {
        "close", "queue" -> 0f
        "next", "previous" -> 0f
        "none" -> 0.08f
        else -> 0.25f
    }
    val shift = state.offset.value * factor
    if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
}

/**
 * Keeps the current song under the finger with the next or previous one right beside it,
 * like turning pages.
 */
@Composable
fun SwipePages(
    state: PlayerSwipeState,
    playerState: PlayerState,
    modifier: Modifier = Modifier,
    page: @Composable (Song?) -> Unit
) {
    val neighbour by remember(state, playerState) {
        derivedStateOf {
            val action = state.action
            if (action != "next" && action != "previous") null
            else state.committed ?: playerState.swipeTarget(action)
        }
    }
    Box(
        modifier.graphicsLayer {
            val action = state.action
            if (action == "next" || action == "previous") {
                // Only resist when there is no song in that direction.
                val shift = state.offset.value * if (neighbour != null) 1f else 0.15f
                if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
            }
        },
        contentAlignment = Alignment.Center
    ) {
        page(playerState.currentSong)
        neighbour?.let { song ->
            Box(
                Modifier.matchParentSize().graphicsLayer {
                    val shift = -sign(state.offset.value) * state.extent
                    if (state.axis == SwipeAxis.HORIZONTAL) translationX = shift else translationY = shift
                },
                contentAlignment = Alignment.Center
            ) { page(song) }
        }
    }
}

/** Shows the name of an action that has nothing else to preview. */
@Composable
fun BoxScope.SwipeLabel(state: PlayerSwipeState, labels: Map<String, String>) {
    val label by remember(state) { derivedStateOf { labels[state.action] } }
    label?.let {
        Text(
            it,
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
