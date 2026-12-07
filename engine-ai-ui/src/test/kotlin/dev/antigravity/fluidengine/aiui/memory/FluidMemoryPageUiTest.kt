package dev.antigravity.fluidengine.aiui.memory

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h800dp-xxhdpi")
class FluidMemoryPageUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `si puo sbloccare un app anche dopo aver dimenticato tutti i suoi ricordi`() {
    val app = "dev.example.notes"
    val name = "App Note"
    val strings = FluidMemoryStrings()
    var blocked by mutableStateOf(setOf(app))
    val changes = mutableListOf<Pair<String, Boolean>>()
    val actions = FluidMemoryActions(
      add = {},
      correct = { _, _ -> },
      setPinned = { _, _ -> },
      forget = {},
      forgetAll = {},
      forgetFromApp = {},
      setAppBlocked = { pkg, value ->
        changes += pkg to value
        if (!value) blocked = blocked - pkg
      },
    )
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        FluidMemoryPage(
          memories = emptyList(),
          actions = actions,
          onBack = null,
          strings = strings,
          blockedApps = blocked,
          appLabel = { if (it == app) name else null },
        )
      }
    }

    compose.onNodeWithText(strings.sectionExcluded.uppercase()).assertIsDisplayed()
    compose.onNodeWithText(name).assertIsDisplayed()
    compose.onNodeWithText(strings.include).assertIsDisplayed()
    val unblock = compose.onNodeWithTag(FluidMemoryPageTags.blockApp(app))
    unblock.assertIsDisplayed().assertHasClickAction().performClick()
    compose.runOnIdle { assertEquals(listOf(app to false), changes) }
    unblock.assertDoesNotExist()
  }
}
