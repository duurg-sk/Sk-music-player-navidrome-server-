package fr.flal.navipk.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

const val MOTION_MS = 280

/** Screens opened from another screen slide in from the side; tabs fade and grow into place. */
private fun isDetail(route: String?) = route != null &&
    (route.contains('{') || route == "settings" || route == "downloads")

fun screenEnter(from: String?, to: String?): EnterTransition =
    if (isDetail(to)) slideInHorizontally(tween(MOTION_MS)) { it } + fadeIn(tween(MOTION_MS))
    else if (isDetail(from)) fadeIn(tween(MOTION_MS))
    else fadeIn(tween(MOTION_MS)) + scaleIn(tween(MOTION_MS), initialScale = 0.94f)

fun screenExit(to: String?): ExitTransition =
    if (isDetail(to)) slideOutHorizontally(tween(MOTION_MS)) { -it / 4 } + fadeOut(tween(MOTION_MS))
    else fadeOut(tween(MOTION_MS / 2))

fun screenPopEnter(from: String?): EnterTransition =
    if (isDetail(from)) slideInHorizontally(tween(MOTION_MS)) { -it / 4 } + fadeIn(tween(MOTION_MS))
    else fadeIn(tween(MOTION_MS))

fun screenPopExit(from: String?): ExitTransition =
    if (isDetail(from)) slideOutHorizontally(tween(MOTION_MS)) { it } + fadeOut(tween(MOTION_MS))
    else fadeOut(tween(MOTION_MS / 2))

/** Content that has just loaded rises and fades into view. */
@Composable
fun Modifier.appear(): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(MOTION_MS)) }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 32.dp.toPx()
    }
}
