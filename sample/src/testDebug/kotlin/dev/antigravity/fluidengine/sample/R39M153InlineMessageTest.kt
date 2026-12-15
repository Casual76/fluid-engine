package dev.antigravity.fluidengine.sample

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-153 (Pampa Mail). `FluidInlineMessage` senza `leading` disegna un'icona di serie per tono (informazione, avviso,
 * errore, successo; nessuna per `Neutral` e `Primary`) nella piastrella del tono, letta da TalkBack col nome del tono.
 * Chi passa `leading` vede come prima; `statusIcon = false` la spegne.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class R39M153InlineMessageTest {
  @get:Rule val compose = createComposeRule()

  private var density = 1f

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        density = androidx.compose.ui.platform.LocalDensity.current.density
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxWidth()) { content() }
        }
      }
    }
    compose.waitForIdle()
  }

  private val names = listOf("Informazione", "Avviso", "Errore", "Successo")

  private fun count(description: String): Int =
    compose.onAllNodesWithContentDescription(description, useUnmergedTree = true).fetchSemanticsNodes().size

  @Test
  fun `ogni tono con un segno ha l'icona di serie, e TalkBack ne legge il nome`() {
    show {
      Column {
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Info)
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Warning)
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Danger)
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Success)
      }
    }
    for (name in names) assertEquals("l'icona «$name»", 1, count(name))
  }

  @Test
  fun `il tono di serie e l'informazione, con la sua icona`() {
    show { FluidInlineMessage(message = "Una cosa") }
    assertEquals(1, count("Informazione"))
    assertEquals(0, count("Avviso") + count("Errore") + count("Successo"))
  }

  @Test
  fun `Neutral e Primary non hanno icona di serie`() {
    show {
      Column {
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Neutral)
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Primary)
      }
    }
    for (name in names) assertEquals("niente «$name»", 0, count(name))
  }

  @Test
  fun `chi passa leading vede come prima, senza l'icona di serie`() {
    show {
      FluidInlineMessage(
        message = "Una cosa",
        tone = FluidTone.Warning,
        leading = { Box(Modifier.size(19.dp).testTag("mio")) },
      )
    }
    compose.onNodeWithTag("mio", useUnmergedTree = true).assertExists()
    for (name in names) assertEquals("niente «$name»", 0, count(name))
  }

  @Test
  fun `statusIcon falso spegne l'icona di serie`() {
    show { FluidInlineMessage(message = "Una cosa", tone = FluidTone.Danger, statusIcon = false) }
    for (name in names) assertEquals("niente «$name»", 0, count(name))
  }

  @Test
  fun `il messaggio con l'icona e piu alto di quello senza, di una piastrella da 32 dp al piu`() {
    show {
      Column {
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Warning, modifier = Modifier.testTag("con"))
        FluidInlineMessage(message = "Una cosa", tone = FluidTone.Warning, statusIcon = false, modifier = Modifier.testTag("senza"))
      }
    }
    val con = compose.onNodeWithTag("con").fetchSemanticsNode().boundsInRoot.height / density
    val senza = compose.onNodeWithTag("senza").fetchSemanticsNode().boundsInRoot.height / density
    assertTrue("con $con dp, senza $senza dp", con > senza)
    assertTrue("la riga cresce al piu' fino alla piastrella: con $con dp", con - senza <= 32f)
  }

  @Test
  fun `l'icona sta nella piastrella da 19 dp al centro di una da 32 dp`() {
    show { FluidInlineMessage(message = "Una cosa", tone = FluidTone.Warning, title = "Rete lenta") }
    val icon = compose.onNodeWithContentDescription("Avviso", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertEquals(19f, icon.width / density, 0.6f)
    assertEquals(19f, icon.height / density, 0.6f)
  }

  @Test
  fun `un messaggio toccabile porta l'icona nel suo bersaglio`() {
    var taps = 0
    show { FluidInlineMessage(message = "Una cosa", tone = FluidTone.Danger, onClick = { taps++ }, action = "Riprova") }
    compose.onNodeWithContentDescription("Errore").assertExists()
    compose.onNodeWithContentDescription("Errore").performClick()
    assertEquals(1, taps)
  }

  @Test
  fun `senza lingua scelta le parole del tono sono quelle del telefono, in inglese su un telefono inglese`() {
    show {
      CompositionLocalProvider(LocalFluidLanguage provides FluidLanguage.English) {
        Column {
          FluidInlineMessage(message = "One thing", tone = FluidTone.Info)
          FluidInlineMessage(message = "One thing", tone = FluidTone.Warning)
          FluidInlineMessage(message = "One thing", tone = FluidTone.Danger)
          FluidInlineMessage(message = "One thing", tone = FluidTone.Success)
        }
      }
    }
    for (name in listOf("Information", "Warning", "Error", "Success")) assertEquals("l'icona «$name»", 1, count(name))
  }

  @Test
  fun `le parole del tono - la lista italiana, quella inglese e le risorse dicono le stesse cose`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    // `Config(qualifiers = "it-…")`: le risorse sono quelle italiane.
    assertEquals(FluidToneStrings.of(FluidLanguage.Italian), FluidToneStrings.fromResources(context.resources))
    assertEquals("Informazione", FluidToneStrings.of(FluidLanguage.Italian).information)
    assertEquals("Avviso", FluidToneStrings.of(FluidLanguage.Italian).warning)
    assertEquals("Errore", FluidToneStrings.of(FluidLanguage.Italian).error)
    assertEquals("Successo", FluidToneStrings.of(FluidLanguage.Italian).success)
    assertEquals("Warning", FluidToneStrings.of(FluidLanguage.English).warning)
    assertEquals(FluidToneStrings.english(), FluidToneStrings.of(FluidLanguage.English))
  }

  @Test
  @Config(qualifiers = "en-w360dp-h640dp-xhdpi")
  fun `le risorse inglesi dicono quello che dice la lista inglese`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(FluidToneStrings.english(), FluidToneStrings.fromResources(context.resources))
  }
}
