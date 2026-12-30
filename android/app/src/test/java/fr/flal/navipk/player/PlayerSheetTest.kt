package fr.flal.navipk.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import fr.flal.navipk.api.Song
import fr.flal.navipk.ui.player.MiniPlayer
import fr.flal.navipk.ui.player.PlayerSheetHost
import fr.flal.navipk.ui.player.PlayerSheetState
import fr.flal.navipk.ui.player.opensPlayer
import fr.flal.navipk.ui.player.rememberPlayerSheetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the real song bar the way a finger would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp", application = android.app.Application::class)
class PlayerSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var sheet: PlayerSheetState

    private fun show() {
        val song = SONG
        // The bar polls playback and scrolls its title forever, so time is stepped by hand.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            sheet = rememberPlayerSheetState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.align(Alignment.BottomCenter).opensPlayer(sheet)) {
                    MiniPlayer(PlayerState(currentSong = song, queue = listOf(song))) { sheet.open() }
                }
                PlayerSheetHost(sheet) { Text("player") }
            }
        }
        step()
    }

    private fun step() {
        compose.mainClock.advanceTimeBy(2_000)
    }

    @Test
    fun tappingTheBarOpensThePlayer() {
        show()
        compose.onNodeWithText("Test song").performClick()
        step()
        assertTrue(sheet.isOpen)
        assertEquals(1f, sheet.shown, 0.02f)
    }

    @Test
    fun swipingTheBarUpOpensThePlayerAgainAfterClosing() {
        show()
        repeat(2) {
            compose.onNodeWithText("Test song").performTouchInput { swipeUp(startY = bottom, endY = bottom - 600f) }
            step()
            assertTrue(sheet.isOpen)
            assertEquals(1f, sheet.shown, 0.02f)
            compose.runOnIdle { sheet.close() }
            step()
            assertFalse(sheet.isVisible)
        }
    }

    private companion object {
        val SONG = Song(id = "1", title = "Test song")
    }
}
