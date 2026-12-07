@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMenuLayerProbe
import dev.antigravity.fluidengine.ui.fluid.FluidMenuProbeFrame
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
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
 * F8.128 · M-123 di Pampa Mail (= M-115 visto sul Samsung S25): «Archivia» dal menu contestuale col vetro liquido, e un
 * pezzo di vetro del menu resta sopra la riga che sale. Nel video `B4-selezione.mp4` il menu si chiude rientrando nella
 * card della riga; Mail toglie la riga ~150 ms dopo la scelta (il giro dall'archivio alla lista), la card se ne va subito
 * (F8.109), ma la coda del ritorno del menu, un disco di vetro vuoto da 110 a 38 px, resta ferma per 66 ms dov'era la
 * card, sopra la riga che le scorre sotto (108,273–108,339 s).
 *
 * Al PC non si vedeva: la prova di F8.109 conta i pixel rossi della card (il vetro liquido in Robolectric non si disegna), e
 * le prove tolgono la riga nel momento della scelta. Qui il vetro sano è forzato e la riga esce coi tempi del telefono:
 * 150 ms dopo la scelta. La sonda del layer dice in ogni fotogramma quanto vetro disegna il menu (`window`) e quanto si
 * vedono le sue voci (`inkAlpha`). Il difetto è il **vetro vuoto**: acceso (> 0,02) dopo il fotogramma in cui le voci se
 * ne sono andate (≤ 0,004). Sulla base le voci erano via a 192 ms dalla scelta e il vetro restava acceso fino a 256 ms.
 * - **Riga tolta a metà chiusura** (il S25): nessun vetro vuoto dopo la rimozione.
 * - **Riga che resta** (V10 sull'emulatore di Mail, dove l'archiviazione arriva dopo la fine della chiusura): dopo
 *   l'inchiostro restava un riquadro sfocato e vuoto sopra le righe già nitide, poi un disco scuro sopra il testo. Il vetro
 *   c'è finché le voci sono ferme, e non resta mai senza di loro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-mdpi")
class F8p128MenuOrphanGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val mails = mutableStateListOf<Int>()
  private lateinit var host: FluidGlassModalHostState
  private val frames = ArrayList<FluidMenuProbeFrame>()
  private var diagnosticsWere = false

  @Before fun start() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidMenuLayerProbe.onFrame = { frames += it }
  }

  @After fun stop() {
    FluidMenuLayerProbe.onFrame = null
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun step(ms: Int) {
    repeat(ms / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Mail(id: Int) {
    FluidListRow(
      title = "Mail $id",
      subtitle = "Un messaggio della casella",
      leading = { Box(Modifier.size(19.dp).background(if (id == 3) Color.Red else Color.Gray)) },
      onClick = {},
      // Come in Mail: la scelta chiede l'archiviazione, e la riga esce dopo, quando la lista torna dall'archivio.
      contextActions = { listOf(FluidContextAction("Archivia", onClick = {})) },
    )
  }

  private fun show() {
    mails.clear()
    mails.addAll(0 until 12)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val chrome = rememberFluidChromeController()
      val scrollToTop = remember { FluidScrollToTopBus() }
      val modals = rememberFluidGlassModalHostState()
      host = modals
      val fallback = rememberGlassBackdrop()
      val backdrop = chrome.activeBackdrop.value ?: fallback
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            ProvideFluidChrome(controller = chrome, bottomInset = 0.dp, scrollToTop = scrollToTop) {
              Box(Modifier.fillMaxSize().fluidChromePages().fluidGlassModalObscured()) {
                LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = PaddingValues(16.dp)) {
                  fluidGroupedItems(items = mails, key = { "mail-$it" }) { id -> Mail(id) }
                }
              }
            }
            FluidGlassModalHost(state = modals, backdrop = backdrop)
          }
        }
      }
    }
    step(256)
  }

  private fun row(text: String): Rect? = compose.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull()?.let {
    Rect(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width, it.positionInRoot.y + it.size.height)
  }

  /** Apre il menu della terza mail col tocco lungo, lo lascia aperto e sceglie «Archivia»: torna al primo fotogramma chiuso. */
  private fun openAndArchive() {
    val at = row("Mail 3")!!.center
    compose.onRoot().performTouchInput { down(at) }
    var waited = 0
    while (compose.onAllNodesWithText("Archivia").fetchSemanticsNodes().isEmpty()) {
      step(16)
      waited += 16
      assertTrue("il menu non si apre", waited < 2_000)
    }
    compose.onRoot().performTouchInput { up() }
    step(1_200)
    assertTrue("il menu col vetro liquido", frames.lastOrNull()?.backdrop != null)
    val target = compose.onNodeWithText("Archivia").fetchSemanticsNode().boundsInRoot.center
    frames.clear()
    compose.onRoot().performTouchInput {
      down(target)
      up()
    }
    waited = 0
    while (frames.none { !it.visible }) {
      step(16)
      waited += 16
      assertTrue("la scelta non chiude il menu", waited < 1_000)
    }
  }

  private fun FluidMenuProbeFrame.ms(from: FluidMenuProbeFrame) = (nanos - from.nanos) / 1_000_000

  /** I fotogrammi di [closing] col vetro del menu acceso dopo quello in cui le sue voci se ne sono andate. Null: le voci restano. */
  private fun emptyGlass(closing: List<FluidMenuProbeFrame>): List<FluidMenuProbeFrame>? {
    val gone = closing.indexOfFirst { it.inkAlpha <= 0.004f }
    if (gone < 0) return null
    return closing.drop(gone + 1).filter { it.window > 0.02f }
  }

  private fun List<FluidMenuProbeFrame>.describe(pick: FluidMenuProbeFrame) = joinToString {
    "${it.ms(pick)} ms vetro ${"%.3f".format(it.window)} voci ${"%.3f".format(it.inkAlpha)} goccia ${it.drawn.width.toInt()}x${it.drawn.height.toInt()}"
  }

  @Test fun `la riga esce a meta chiusura e il vetro del menu non resta sopra la riga che sale`() {
    show()
    openAndArchive()
    val pick = frames.first { !it.visible }
    // Il giro dall'archivio alla lista del telefono: la riga esce 150 ms dopo la scelta.
    step(144)
    val before = frames.last()
    val removedAt = frames.size
    compose.runOnIdle { mails.remove(3) }
    val rising = ArrayList<Rect?>()
    repeat(30) {
      step(16)
      rising += row("Mail 4")
    }
    val after = frames.drop(removedAt).filter { !it.visible }
    println(
      "F8p128MenuOrphanGlass riga tolta a ${before.ms(pick)} ms dalla scelta: vetro ${before.window} " +
        "dove ${before.drawn}; dopo: " + after.describe(pick) + "; riga che sale ${rising.take(6)}",
    )
    assertTrue("la riga tolta non è uscita", 3 !in mails)
    assertTrue("il caso del telefono non si è dato: alla rimozione il vetro era già spento (${before.window})",
      before.window > 0.02f)
    assertTrue("il menu deve chiudersi dopo la rimozione", after.size >= 2)
    val empty = emptyGlass(frames.filter { !it.visible })
    assertTrue("le voci del menu se ne vanno", empty != null)
    assertTrue(
      "il vetro del menu resta acceso e vuoto sopra la riga che sale: " + empty!!.describe(pick),
      empty.isEmpty(),
    )
    assertTrue("il menu si chiude fino in fondo (${after.last().window})", after.last().window <= 0.02f)
    compose.runOnIdle { assertTrue("niente resta in scena", !host.isOnScreen) }
  }

  @Test fun `la riga resta e il vetro del menu se ne va con le sue voci, senza un riquadro vuoto sopra le righe`() {
    show()
    openAndArchive()
    val pick = frames.first { !it.visible }
    step(600)
    val closing = frames.filter { !it.visible }
    val early = closing.filter { it.ms(pick) <= 50 }
    println("F8p128MenuOrphanGlass riga che resta: " + closing.describe(pick))
    assertTrue("la riga resta nella lista", 3 in mails)
    assertTrue("finché le voci sono ferme il vetro c'è e crolla con loro: ${early.map { it.window }}",
      early.isNotEmpty() && early.all { it.window > 0.5f })
    val empty = emptyGlass(closing)
    assertTrue("le voci del menu se ne vanno", empty != null)
    assertTrue(
      "dopo le voci il vetro del menu resta acceso, vuoto sopra le righe: " + empty!!.describe(pick),
      empty.isEmpty(),
    )
    val last = closing.last()
    assertTrue("il menu si chiude fino in fondo (${last.window})", last.window <= 0.02f)
    compose.runOnIdle { assertTrue("niente resta in scena", !host.isOnScreen) }
  }
}
