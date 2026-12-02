@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.richtext.FluidRichTextDocument
import dev.antigravity.fluidengine.richtext.FluidRichTextEditor
import dev.antigravity.fluidengine.richtext.FluidRichTextListKind
import dev.antigravity.fluidengine.richtext.FluidRichTextParagraphStyle
import dev.antigravity.fluidengine.richtext.FluidRichTextState
import dev.antigravity.fluidengine.richtext.RichTextDecorations
import dev.antigravity.fluidengine.richtext.buildFluidRichText
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidRangeSlider
import dev.antigravity.fluidengine.ui.fluid.FluidRangeSliderDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.navigation.FluidPageNavigator
import dev.antigravity.fluidengine.ui.navigation.rememberFluidModalAddressQueue
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4, i ritocchi di Muse che si vedono solo coi componenti veri: il cursore a due maniglie al contrario letto da
 * TalkBack (W3 21), i numeri di un elenco oltre il 1024° (W3 28) e la coda dei link ripristinata da una lista vuota
 * (W4 2).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R4RitUiTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var host: View

  @Composable
  private fun Harness(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      host = LocalView.current
      val modals = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
        LocalFluidGlassModalHostState provides modals,
      ) {
        Box(Modifier.fillMaxSize()) { content() }
      }
    }
  }

  @Test fun `con un intervallo al contrario TalkBack legge lo stesso punto sulle due maniglie`() {
    compose.setContent {
      Harness { FluidRangeSlider(value = 2f..8f, onValueChange = {}, valueRange = 10f..0f, modifier = Modifier.fillMaxWidth().padding(16.dp)) }
    }
    compose.waitForIdle()
    for (name in listOf(FluidRangeSliderDefaults.StartDescription, FluidRangeSliderDefaults.EndDescription)) {
      val info = compose.onNode(hasContentDescription(name), useUnmergedTree = true)
        .fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
      assertEquals("$name, valore", 10f, info.current, 0f)
      assertEquals("$name, inizio dell'intervallo", 10f, info.range.start, 0f)
      assertEquals("$name, fine dell'intervallo", 10f, info.range.endInclusive, 0f)
    }
  }

  private fun longList(items: Int): FluidRichTextDocument = buildFluidRichText {
    repeat(items) { paragraph(FluidRichTextParagraphStyle(list = FluidRichTextListKind.Numbered)) { append("voce numero $it") } }
  }

  /** Un disegno del campo forzato, su una tela software (come in `FluidRichTextR2UiTest`). */
  private fun drawNow() {
    compose.runOnIdle { host.draw(Canvas(Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888))) }
  }

  @Test fun `in fondo a un elenco di millecinquecento voci i numeri si misurano una volta`() {
    val state = FluidRichTextState(longList(1_500))
    compose.setContent {
      Harness { FluidRichTextEditor(state = state, modifier = Modifier.height(600.dp), contentDescription = "Corpo") }
    }
    compose.onNode(hasSetTextAction() and hasContentDescription("Corpo")).performClick()
    compose.waitForIdle()
    // Si scorre tutto l'elenco a salti, dall'inizio: la memoria dei segni si riempie prima di arrivare in fondo.
    val length = state.document.text.length
    val start = compose.runOnIdle { RichTextDecorations.markerMeasures }
    for (step in 0..120) {
      compose.runOnIdle { state.select(TextRange((length.toLong() * step / 120).toInt())) }
      compose.waitForIdle()
      drawNow()
    }
    val walked = compose.runOnIdle { RichTextDecorations.markerMeasures } - start
    assertTrue("il giro ha misurato $walked segni: non basta a riempire la memoria", walked > 1_100)
    val before = compose.runOnIdle { RichTextDecorations.markerMeasures }
    repeat(3) { drawNow() }
    val again = compose.runOnIdle { RichTextDecorations.markerMeasures } - before
    assertEquals("a campo fermo in fondo all'elenco i segni si rimisurano", 0L, again)
  }

  @Test fun `la coda dei link ripristinata da una lista vuota e' vuota`() {
    var restored: Any? = null
    compose.setContent {
      Harness {
        val nav = rememberNavController()
        val navigator = remember { FluidPageNavigator() }
        val empty = remember {
          val real = SaveableStateRegistry(null) { true }
          object : SaveableStateRegistry by real {
            override fun consumeRestored(key: String): Any = ArrayList<Any>()
          }
        }
        CompositionLocalProvider(LocalSaveableStateRegistry provides empty) {
          restored = rememberFluidModalAddressQueue(nav, navigator, null)
        }
      }
    }
    compose.waitForIdle()
    assertNotNull(restored)
  }
}
