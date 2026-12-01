package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.39 · Richiesta M-07 di Pampa Mail (§ 11.2, accessibilità): le zone della pillola costruita col DSL dicono a TalkBack
 * «scheda» e se sono quella scelta, come le schede del rail e come quelle della forma a elenco (che il `selected` lo
 * mettevano sul glifo, e il ruolo non l'avevano: un ruolo non sale da un figlio al nodo unito). Il tasto «Scrivi»
 * accanto alla pillola resta un pulsante, senza scelta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class F8p39TabZonesTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("mail")

  private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

  @Test
  fun leZoneDellaPillolaDslSonoSchedeEDiconoQualeEScelta() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val scroll = rememberFluidFloatingTabBarScrollConnection()
        Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
          FluidFloatingTabBar(
            selectedTabKey = selected,
            scrollConnection = scroll,
            modifier = Modifier.align(Alignment.BottomCenter),
          ) {
            tab(key = "mail", title = { Text("Posta") }, icon = { Icon(Icons.Rounded.Inbox, null) }, onClick = { selected = "mail" })
            tab(key = "search", title = { Text("Cerca") }, icon = { Icon(Icons.Rounded.Search, null) }, onClick = { selected = "search" })
            tab(key = "chat", title = { Text("Chat") }, icon = { Icon(Icons.Rounded.Forum, null) }, onClick = { selected = "chat" })
            standaloneTab(key = "write", icon = { Icon(Icons.Rounded.Edit, "Scrivi") }, onClick = {})
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Posta").assert(isTab).assertIsSelected()
    compose.onNodeWithText("Cerca").assert(isTab).assertIsNotSelected()
    compose.onNodeWithText("Chat").assert(isTab).assertIsNotSelected()
    compose.onNodeWithContentDescription("Scrivi")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))

    compose.onNodeWithText("Chat").performClick()
    compose.waitForIdle()
    assertEquals("chat", selected)
    compose.onNodeWithText("Chat").assert(isTab).assertIsSelected()
    compose.onNodeWithText("Posta").assert(isTab).assertIsNotSelected()
  }

  @Test
  fun ancheLaFormaAElencoDiceScheda() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val scroll = rememberFluidFloatingTabBarScrollConnection()
        Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
          FluidFloatingTabBar(
            items = listOf(
              FluidTabItem(route = "mail", label = "Posta", icon = Icons.Rounded.Inbox),
              FluidTabItem(route = "search", label = "Cerca", icon = Icons.Rounded.Search),
              FluidTabItem(route = "chat", label = "Chat", icon = Icons.Rounded.Forum),
            ),
            selectedRoute = selected,
            onSelect = { selected = it.route },
            scrollConnection = scroll,
            modifier = Modifier.align(Alignment.BottomCenter),
          )
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Posta").assert(isTab).assertIsSelected()
    compose.onNodeWithText("Chat").assert(isTab).assertIsNotSelected()
  }
}
