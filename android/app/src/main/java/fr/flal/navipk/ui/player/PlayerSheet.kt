package fr.flal.navipk.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * How far the player has grown out of the song bar: 0 is closed, 1 fills the screen. This is
 * the only record of whether the player is open, so it cannot disagree with what is shown.
 */
class PlayerSheetState(private val scope: CoroutineScope, startOpen: Boolean) {
    private val progress = Animatable(if (startOpen) 1f else 0f)
    var isOpen by mutableStateOf(startOpen)
        private set

    /** How far a closing swipe inside the player has pulled it back, from 0 to 1. */
    var pulledBack by mutableFloatStateOf(0f)

    /** The song bar and the area the player covers, both in root coordinates. */
    var barBounds by mutableStateOf(Rect.Zero)
    var hostBounds by mutableStateOf(Rect.Zero)

    val shown: Float get() = progress.value * (1f - pulledBack)
    val isVisible by derivedStateOf { isOpen || progress.value > 0f }

    /** Distance from the song bar to the top of the screen. */
    val travel: Float
        get() = (barBounds.top - hostBounds.top).takeIf { barBounds != Rect.Zero && it > 0f }
            ?: hostBounds.height.coerceAtLeast(1f)

    fun open() {
        isOpen = true
        pulledBack = 0f
        scope.launch { progress.animateTo(1f, settleSpring) }
    }

    fun close() {
        isOpen = false
        val from = shown
        scope.launch {
            progress.snapTo(from)
            pulledBack = 0f
            progress.animateTo(0f, settleSpring)
        }
    }

    internal fun dragTo(value: Float) {
        scope.launch { progress.snapTo(value.coerceIn(0f, 1f)) }
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    var wasOpen by rememberSaveable { mutableStateOf(false) }
    val state = remember { PlayerSheetState(scope, wasOpen) }
    LaunchedEffect(state.isOpen) { wasOpen = state.isOpen }
    return state
}

/** Put on the song bar: swiping it up pulls the player out of it. */
fun Modifier.opensPlayer(state: PlayerSheetState): Modifier = this
    .onGloballyPositioned {
        val bounds = it.boundsInRoot()
        if (bounds.height > 0f) state.barBounds = bounds
    }
    .pointerInput(state) {
        val velocity = VelocityTracker()
        var travelled = 0f
        detectVerticalDragGestures(
            onDragStart = {
                velocity.resetTracking()
                travelled = 0f
            },
            onDragCancel = { state.close() },
            onDragEnd = {
                val speed = velocity.calculateVelocity().y
                val flungUp = speed < -800.dp.toPx()
                val draggedFar = -travelled > state.travel * 0.2f && speed < 800.dp.toPx()
                if (flungUp || draggedFar) state.open() else state.close()
            }
        ) { change, amount ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            travelled += amount
            state.dragTo(-travelled / state.travel)
        }
    }

/** Draws [content] as a card that grows from the song bar to the whole screen. */
@Composable
fun PlayerSheetHost(state: PlayerSheetState, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().onGloballyPositioned {
            val position = it.positionInRoot()
            state.hostBounds = Rect(position, Size(it.size.width.toFloat(), it.size.height.toFloat()))
        }
    ) {
        if (state.isVisible) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val shown = state.shown.coerceIn(0f, 1f)
                    if (shown >= 1f) return@graphicsLayer
                    val host = state.hostBounds
                    val bar = if (state.barBounds == Rect.Zero) {
                        Rect(0f, size.height - 80.dp.toPx(), size.width, size.height)
                    } else {
                        state.barBounds.translate(-host.left, -host.top)
                    }
                    val left = lerp(bar.left, 0f, shown)
                    val top = lerp(bar.top, 0f, shown)
                    val right = lerp(bar.right, size.width, shown)
                    val bottom = lerp(bar.bottom, size.height, shown)
                    translationY = top
                    alpha = (shown * 4f).coerceAtMost(1f)
                    clip = true
                    shape = CardShape(left, right, bottom - top, 24.dp.toPx() * (1f - shown))
                }
            ) { content() }
        }
    }
}

private data class CardShape(val left: Float, val right: Float, val height: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(left, 0f, right, height, CornerRadius(corner)))
}
