package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageChrome
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-82 (PampAI) · Sottotitolo della barra col titolo in linea (`FluidToolbarTitleMode.Inline`):
 * - spento di serie (`inlineSubtitle = false`) invariato (firma precedente di `FluidToolbarScope.title` conservata
 *   con `@Deprecated(HIDDEN)`);
 * - acceso (`inlineSubtitle = true`): il sottotitolo resta visibile sotto il titolo su una riga (anche in
 *   `FluidPageHost`, `FluidPageChrome` e col testo grande al 200% / RTL) e titolo e sottotitolo si leggono insieme
 *   in TalkBack;
 * - slot opzionale piccolo per un'icona accanto al titolo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R38P82InlineSubtitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long = 320) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  @Test fun `FluidToolbarScope title aggiunge opzione esplicita inlineSubtitle e icon e mantiene la firma a 6 parametri`() {
    val methods = FluidToolbarScope::class.java.declaredMethods
      .filter { it.name == "title" && !it.name.endsWith("\$default") }
      .map { it.parameterTypes.toList() }
    val newest = methods.maxByOrNull { it.size }!!
    assertTrue("la firma nuova deve avere inlineSubtitle e icon (8 parametri), trovati ${newest.size}", newest.size == 8)
    assertEquals("il settimo parametro è inlineSubtitle: Boolean", java.lang.Boolean.TYPE, newest[6])
    assertEquals("l'ottavo parametro è lo slot opzionale icona", Function2::class.java, newest[7])
    assertTrue("la firma precedente a 6 parametri resta nel bytecode (@Deprecated HIDDEN)", methods.any { it.size == 6 })
  }

  @Test fun `spento di serie invariato - in FluidPageHost senza opzione il sottotitolo di FluidScreen non compare nella barra`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidPageHost(stack = listOf("chat"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          FluidScreen(
            title = "Aria",
            subtitle = "Temporanea",
            toolbar = { title(FluidToolbarTitleMode.Inline) },
            modifier = Modifier.fillMaxSize(),
          ) {
            item { Text("Ciao") }
          }
        }
      }
    }
    advance()
    // Comportamento di serie invariato: senza inlineSubtitle = true in FluidPageHost il sottotitolo non appare.
    assertTrue(compose.onAllNodes(hasText("Temporanea"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    // E anche al 200% di testo senza opzione il sottotitolo nella barra resta nascosto (MG-05).
  }

  @Test fun `spento di serie al 200 percento non mostra il sottotitolo nella barra e non fonde la semantica`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, 2f)) {
          FluidScreen(
            title = "Aria",
            toolbar = { title(FluidToolbarTitleMode.Inline, subtitle = "Temporanea") },
            modifier = Modifier.fillMaxSize(),
          ) {
            item { Text("Ciao") }
          }
        }
      }
    }
    advance()
    assertTrue(compose.onAllNodes(hasText("Temporanea"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    assertTrue(
      "di serie titolo e sottotitolo non sono fusi in un solo nodo",
      compose.onAllNodes(hasText("Aria") and hasText("Temporanea"), useUnmergedTree = false).fetchSemanticsNodes().isEmpty(),
    )
  }

  @Test fun `con inlineSubtitle acceso in FluidPageHost il sottotitolo e' su una riga e fuso col titolo per TalkBack`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidPageHost(stack = listOf("chat"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          FluidScreen(
            title = "Piano vacanze",
            subtitle = "Continuata da Estate 2026",
            toolbar = {
              title(
                mode = FluidToolbarTitleMode.Inline,
                inlineSubtitle = true,
                icon = { Box(Modifier.size(14.dp).testTag("branch-icon")) },
              )
            },
            modifier = Modifier.fillMaxSize(),
          ) {
            item { Text("Messaggio") }
          }
        }
      }
    }
    advance()

    // Semantica unita: TalkBack legge titolo e sottotitolo insieme in un unico nodo di intestazione!
    val merged = compose.onAllNodes(
      hasText("Piano vacanze") and hasText("Continuata da Estate 2026"),
      useUnmergedTree = false,
    ).fetchSemanticsNodes()
    assertEquals("titolo e sottotitolo fusi in un solo nodo per TalkBack", 1, merged.size)
    assertNotNull("il blocco fuso è marcato heading()", merged.single().config.getOrNull(SemanticsProperties.Heading))

    // Sottotitolo visibile in una sola riga sotto il titolo + icona ramo presente accanto al titolo.
    val titleNode = compose.onNode(hasText("Piano vacanze"), useUnmergedTree = true).fetchSemanticsNode()
    val subNode = compose.onNode(hasText("Continuata da Estate 2026"), useUnmergedTree = true).fetchSemanticsNode()
    val iconNode = compose.onNode(hasTestTag("branch-icon"), useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    subNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
    assertEquals("il sottotitolo resta su una sola riga", 1, layouts.first().lineCount)
    assertTrue("il sottotitolo sta sotto il titolo", subNode.boundsInRoot.center.y > titleNode.boundsInRoot.center.y)
    assertTrue("l'icona opzionale sta accanto al titolo", iconNode.boundsInRoot.right <= titleNode.boundsInRoot.left + 1f)
  }

  @Test fun `con inlineSubtitle acceso al 200 percento e in RTL ar-SA resta leggibile su una riga dentro la barra`() {
    val density = compose.activity.resources.displayMetrics.density
    val rowPx = FluidScreenDefaults.ControlRowHeight.value * density

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val base = LocalDensity.current
        CompositionLocalProvider(
          LocalDensity provides Density(base.density, 2f),
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          FluidScreen(
            title = "المحادثة",
            subtitle = "مؤقتة",
            toolbar = {
              title(
                mode = FluidToolbarTitleMode.Inline,
                inlineSubtitle = true,
                icon = { Box(Modifier.size(14.dp).testTag("rtl-branch-icon")) },
              )
            },
            modifier = Modifier.fillMaxSize(),
          ) {
            item { Text("مرحبا") }
          }
        }
      }
    }
    advance()

    val merged = compose.onAllNodes(hasText("المحادثة") and hasText("مؤقتة"), useUnmergedTree = false).fetchSemanticsNodes()
    assertEquals("anche al 200% e in RTL titolo e sottotitolo sono fusi per TalkBack", 1, merged.size)
    val titleBox = compose.onNode(hasText("المحادثة"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val subBox = compose.onNode(hasText("مؤقتة"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val iconBox = compose.onNode(hasTestTag("rtl-branch-icon"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("al 200% titolo e sottotitolo non si sovrappongono ($titleBox / $subBox)", subBox.top >= titleBox.bottom - 2f)
    assertTrue("al 200% restano dentro la riga della barra ($subBox <= $rowPx)", subBox.bottom <= rowPx + 2f)
    assertTrue("in RTL l'icona sta sul bordo d'inizio (a destra del titolo)", iconBox.left >= titleBox.right - 1f)
  }

  @Test fun `in FluidPageChrome inlineSubtitle e icon mostrano sottotitolo su una riga con semantica unita`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidPageChrome(
          title = "Chat provvisoria",
          toolbar = {
            title(
              mode = FluidToolbarTitleMode.Inline,
              subtitle = "Temporanea",
              inlineSubtitle = true,
              icon = { Box(Modifier.size(14.dp).testTag("chrome-icon")) },
            )
          },
        )
      }
    }
    advance()

    val merged = compose.onAllNodes(
      hasText("Chat provvisoria") and hasText("Temporanea"),
      useUnmergedTree = false,
    ).fetchSemanticsNodes()
    assertEquals("in FluidPageChrome titolo e sottotitolo sono fusi per TalkBack", 1, merged.size)
    assertTrue(compose.onAllNodes(hasTestTag("chrome-icon"), useUnmergedTree = true).fetchSemanticsNodes().size == 1)
  }

  @Test fun `R-1 FluidScreen con onBack conserva inlineSubtitle e icon sia standalone sia in FluidPageHost`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidScreen(
          title = "Aria",
          subtitle = "Temporanea",
          onBack = {},
          toolbar = {
            title(
              mode = FluidToolbarTitleMode.Inline,
              inlineSubtitle = true,
              icon = { Box(Modifier.size(14.dp).testTag("back-branch-icon")) },
            )
          },
          modifier = Modifier.fillMaxSize(),
        ) {
          item { Text("Ciao") }
        }
      }
    }
    advance()

    val merged = compose.onAllNodes(
      hasText("Aria") and hasText("Temporanea"),
      useUnmergedTree = false,
    ).fetchSemanticsNodes()
    assertEquals("con onBack != null titolo e sottotitolo restano fusi in un solo nodo TalkBack", 1, merged.size)
    assertEquals(
      "con onBack != null l'icona accanto al titolo resta presente",
      1,
      compose.onAllNodes(hasTestTag("back-branch-icon"), useUnmergedTree = true).fetchSemanticsNodes().size,
    )
    val subBox = compose.onNode(hasText("Temporanea"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("con onBack != null il sottotitolo ha altezza visibile: $subBox", subBox.height > 0f)
  }

  @Test fun `R-5 con inlineSubtitle e menu selettore titolo e sottotitolo restano entrambi visibili nella riga`() {
    val density = compose.activity.resources.displayMetrics.density
    val rowPx = FluidScreenDefaults.ControlRowHeight.value * density
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val modalHost = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modalHost) {
          Box(Modifier.fillMaxSize()) {
            FluidPageHost(stack = listOf("chat"), onBack = {}, modifier = Modifier.fillMaxSize()) {
              FluidScreen(
                title = "Modello Pro",
                onBack = {},
                toolbar = {
                  title(
                    mode = FluidToolbarTitleMode.Inline,
                    subtitle = "Temporanea",
                    inlineSubtitle = true,
                    menu = { listOf(FluidContextAction(label = "Cambia modello", onClick = {})) },
                  )
                },
                modifier = Modifier.fillMaxSize(),
              ) {
                item { Text("Messaggio") }
              }
            }
            FluidGlassModalHost(state = modalHost, backdrop = null)
          }
        }
      }
    }
    advance()

    val merged = compose.onAllNodes(
      hasText("Modello Pro") and hasText("Temporanea"),
      useUnmergedTree = false,
    ).fetchSemanticsNodes()
    assertEquals("con menu selettore titolo e sottotitolo sono fusi in un solo nodo cliccabile", 1, merged.size)
    // Con statusBar = 0 dp in Robolectric, il 1 dp sopra y=0 viene tagliato da boundsInRoot (47 dp visibili);
    // `size.height` misura il bersaglio reale della colonna (48 dp completi, come su dispositivo con barra di stato).
    assertTrue("il bersaglio cliccabile titolo+sottotitolo è almeno 48 dp (${merged.single().size.height / density} dp)",
      merged.single().size.height >= (48f * density - 1f).toInt())

    val titleBox = compose.onNode(hasText("Modello Pro"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val subBox = compose.onNode(hasText("Temporanea"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("con menu selettore il sottotitolo non viene schiacciato a 0x0: $subBox", subBox.width > 0f && subBox.height > 0f)
    assertTrue("il sottotitolo sta sotto il titolo ($titleBox / $subBox)", subBox.top >= titleBox.bottom - 2f)
    assertTrue("il sottotitolo resta dentro la riga della barra ($subBox <= $rowPx)", subBox.bottom <= rowPx + 2f)

    // Il tocco sul blocco titolo+sottotitolo apre il menu selettore.
    compose.onNode(hasText("Modello Pro") and hasText("Temporanea"), useUnmergedTree = false).performClick()
    advance(400)
    assertTrue(
      "toccando il titolo+sottotitolo il menu selettore si apre",
      compose.onAllNodes(hasText("Cambia modello"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
    )
  }
}
