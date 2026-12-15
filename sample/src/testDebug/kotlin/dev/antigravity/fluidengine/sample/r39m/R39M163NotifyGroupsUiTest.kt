package dev.antigravity.fluidengine.sample.r39m

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageTags
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02), primo punto. Le impostazioni delle notifiche con un centro finto: i canali con un
 * `group` si raccolgono sotto l'intestazione del gruppo (due account con canali omonimi, due intestazioni), e senza gruppi la
 * pagina è quella di prima. Usa solo la firma di prima: serve a vedere la prova rossa sul codice della R38.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R39M163NotifyGroupsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun themed(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
  }

  private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

  private fun top(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

  private fun bottom(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.bottom

  private fun headerTop(text: String): Float = compose.onAllNodesWithText(text).fetchSemanticsNodes().single().boundsInRoot.top

  private fun headerBottom(text: String): Float = compose.onAllNodesWithText(text).fetchSemanticsNodes().single().boundsInRoot.bottom

  @Test fun `due account con canali omonimi, due intestazioni, e ogni canale sta sotto la sua`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}) }
    // I titoli delle sezioni sono in maiuscolo (FluidSectionHeader).
    compose.onAllNodesWithText("MARIO").assertCountEquals(1)
    compose.onAllNodesWithText("GIULIA").assertCountEquals(1)
    compose.onAllNodesWithText("COSA ARRIVA").assertCountEquals(0)
    assertTrue("sono titoli per TalkBack", compose.onAllNodesWithText("MARIO").fetchSemanticsNodes().single()
      .config.contains(SemanticsProperties.Heading))
    val mario = headerBottom("MARIO")
    val giulia = headerTop("GIULIA")
    assertTrue("i canali di Mario stanno sotto «Mario»", top(FluidNotifyPageTags.channel("a:msg")) >= mario)
    assertTrue(top(FluidNotifyPageTags.channel("a:agenda")) >= mario)
    assertTrue("e sopra «Giulia»", bottom(FluidNotifyPageTags.channel("a:agenda")) <= giulia)
    assertTrue("i canali di Giulia sotto «Giulia»", top(FluidNotifyPageTags.channel("b:msg")) >= headerBottom("GIULIA"))
    assertTrue(top(FluidNotifyPageTags.channel("b:agenda")) >= headerBottom("GIULIA"))
    // Due «Messaggi» e due «Agenda»: ognuno dice di chi e' dall'intestazione sopra.
    assertEquals(2, count("Messaggi"))
  }

  @Test fun `senza gruppi la pagina e' quella di prima, una sola intestazione «Cosa arriva»`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(listOf(r39mChannel("voti", "Voti"), r39mChannel("circ", "Circolari"))), onBack = {}) }
    compose.onAllNodesWithText("COSA ARRIVA").assertCountEquals(1)
    assertTrue(top(FluidNotifyPageTags.channel("voti")) >= headerBottom("COSA ARRIVA"))
    assertTrue(top(FluidNotifyPageTags.channel("circ")) > top(FluidNotifyPageTags.channel("voti")))
  }

  @Test fun `i canali senza gruppo restano sotto «Cosa arriva», poi un'intestazione per gruppo`() {
    val channels = listOf(
      r39mChannel("a:msg", "Messaggi", "Mario"), r39mChannel("promemoria", "Promemoria"), r39mChannel("b:msg", "Messaggi", "Giulia"),
    )
    themed { FluidNotificationSettingsPage(center = R39MCenter(channels), onBack = {}) }
    compose.onAllNodesWithText("COSA ARRIVA").assertCountEquals(1)
    val first = headerBottom("COSA ARRIVA")
    assertTrue(top(FluidNotifyPageTags.channel("promemoria")) >= first)
    assertTrue("«Mario» viene dopo i canali senza gruppo", headerTop("MARIO") >= bottom(FluidNotifyPageTags.channel("promemoria")))
    assertTrue(headerTop("GIULIA") >= bottom(FluidNotifyPageTags.channel("a:msg")))
    assertTrue(top(FluidNotifyPageTags.channel("b:msg")) >= headerBottom("GIULIA"))
  }

  @Test fun `col riepilogo acceso i canali del riepilogo dicono il loro gruppo`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS, digest = true), onBack = {}) }
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("NEL RIEPILOGO · MARIO"))
    compose.onAllNodesWithText("NEL RIEPILOGO · MARIO").assertCountEquals(1)
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("NEL RIEPILOGO · GIULIA"))
    compose.onAllNodesWithText("NEL RIEPILOGO · GIULIA").assertCountEquals(1)
    // Ogni interruttore sta sotto l'intestazione del suo gruppo: due «Messaggi» che non si possono confondere.
    assertTrue(top(FluidNotifyPageTags.digestChannel("b:msg")) >= headerBottom("NEL RIEPILOGO · GIULIA"))
  }
}
