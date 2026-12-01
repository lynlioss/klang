package app.lynli.klang.podcasts

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lynli.klang.MusicState
import app.lynli.klang.ui.KlangTheme
import app.lynli.klang.ui.OnboardingScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PodcastOnboardingTest {
    @get:Rule val compose = createComposeRule()
    @Test fun podcastSwitchAddsAndRemovesTheRealNavigationDestination() {
        compose.setContent {
            var state by remember { mutableStateOf(MusicState()) }
            KlangTheme("light", false) {
                OnboardingScreen(state, {}, {}, {}, { enabled ->
                    state = state.copy(podcastPreferences = state.podcastPreferences.copy(enabled = enabled))
                }, {})
            }
        }
        compose.onNodeWithText("Continue for now").performClick()
        compose.onNodeWithText("A space for podcasts").assertIsDisplayed()
        compose.onNodeWithText("Podcasts", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Enable podcasts").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Podcasts", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Enable podcasts").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Podcasts", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }
}
