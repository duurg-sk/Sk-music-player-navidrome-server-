package fr.flal.navipk.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import fr.flal.navipk.player.PlayerState
import fr.flal.navipk.ui.theme.NearBlack
import kotlinx.coroutines.launch

/**
 * The queue as a sheet over the player. It can be pulled down to close from its header, or
 * from the list once the list is scrolled to the top.
 *
 * [shown] is how much of it is visible, from 0 to 1.
 */
@Composable
fun QueueSheet(
    playerState: PlayerState,
    shown: Animatable<Float, *>,
    visible: () -> Float,
    onSettle: (open: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var height by remember { mutableFloatStateOf(1f) }
    val settle by rememberUpdatedState(onSettle)

    fun drag(pixels: Float) {
        scope.launch { shown.snapTo((shown.value - pixels / height).coerceIn(0f, 1f)) }
    }

    val connection = remember {
        object : NestedScrollConnection {
            // While the sheet is part way down, moving up restores it before the list scrolls.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f || shown.value >= 1f) return Offset.Zero
                drag(available.y)
                return Offset(0f, available.y)
            }

            // Whatever the list cannot use when pulled down moves the sheet.
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                drag(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (shown.value >= 1f) return Velocity.Zero
                settle(shown.value > 0.75f && available.y < 1000f)
                return available
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                height = size.height.coerceAtLeast(1f)
                translationY = (1f - visible()) * size.height
            }
            .background(NearBlack)
            .nestedScroll(connection)
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                val velocity = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { velocity.resetTracking() },
                    onDragCancel = { settle(true) },
                    onDragEnd = {
                        val speed = velocity.calculateVelocity().y
                        settle(speed < 800.dp.toPx() && (shown.value > 0.75f || speed < -800.dp.toPx()))
                    }
                ) { change, amount ->
                    change.consume()
                    velocity.addPosition(change.uptimeMillis, change.position)
                    drag(amount)
                }
            }
    ) {
        QueueScreen(playerState = playerState, onBack = { settle(false) })
    }
}
