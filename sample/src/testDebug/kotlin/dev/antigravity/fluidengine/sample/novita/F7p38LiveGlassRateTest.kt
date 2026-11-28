@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.RenderNode
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F7.38 · La pagina degli sfondi vivi più leggera: quante volte al secondo il vetro della pagina vede cambiare lo sfondo.
 *
 * Sul Tab S9 (tablet-r8, 28/11) la pagina «sfondi vivi» perdeva circa 245 fotogrammi su 390 in 10 s: a ogni passo dello
 * sfondo (30 al secondo) la sorgente che il vetro campiona si ridisegnava, e con lei tutto il vetro della pagina (cinque
 * catture nei gruppi e nel segmentato, il corpo della lista che le contiene, la barra): circa 30 passate di filtri e due
 * strati a schermo intero rifatti, 10 ms di RenderThread a fotogramma con la CPU fredda fra un passo e l'altro.
 *
 * La misura qui è quella che si può fare al PC: quante volte al secondo si ridisegna, a pagina ferma, la sorgente dello
 * sfondo che il vetro campiona (le revisioni del canvas della pagina, `LocalFluidCanvasBackdrop`), nella stessa pagina
 * della scena (`FluidScreen` con l'aurora viva, il segmentato e i gruppi di vetro). Prima della correzione era una per
 * passo visibile; dopo, il vetro rilegge lo sfondo un passo su tre (10 Hz), mentre lo sfondo che si vede resta a 30 Hz.
 * Il totale delle sorgenti ridisegnate (`FluidGlassProbeDiagnostics`) si stampa e basta: al PC qualcos'altro nel corpo si
 * ridisegna 4–6 volte al secondo, prima e dopo uguale.
 *
 * Il tema, in Robolectric, legge l'animazione del sistema come spenta (il movimento ridotto) e lo sfondo starebbe fermo:
 * la scena si monta col movimento di serie, come sul telefono. E la finestra, al PC, non si disegna da sola: a ogni
 * fotogramma la si disegna su un canvas hardware, come fa il banco dei bilanci (`BalanceHarness.draw`), se no i layer non
 * si registrano di nuovo e non c'è niente da contare.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p38LiveGlassRateTest : R4EgPhoneBase() {

  private var canvas: GlassBackdropState? = null

  /** La pagina della scena «sfondi vivi», com'è in `F8p11Scenes.LiveScene`, con la sorgente del canvas a portata. */
  private fun mountLive(dark: Boolean) = mount(null, dark) {
    CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy.Default) {
      FluidScreen(
        title = "Ti diamo il benvenuto",
        subtitle = "F7.38 · sfondi-vivi · Aurora",
        onBack = {},
        ambient = FluidAmbient(FluidHeroTone.PrimaryToSecondary, FluidHeroMotif.Glow, live = FluidLiveBackground.Aurora),
      ) {
        item(key = "scelta") {
          val source = LocalFluidCanvasBackdrop.current
          SideEffect { canvas = source }
          FluidSegmentedControl(
            options = listOf(0, 1, 2), selected = 0, onSelect = {}, modifier = Modifier.fillMaxWidth(),
            label = { listOf("Aurora", "Onde", "Stelle")[it] },
          )
        }
        item(key = "vetro") {
          FluidListGroup(glass = true) {
            FluidListRow(title = "La pagina vuota dell'assistente", subtitle = "Chiedimi qualcosa")
            FluidListDivider()
            FluidListRow(title = "Un onboarding", subtitle = "Lo sfondo resta dietro, lentissimo")
          }
        }
      }
    }
  }

  private val display = RenderNode("f7-38")

  /** [millis] di fotogrammi da 16 ms, ognuno disegnato. */
  private fun drawn(millis: Long) {
    var left = millis
    while (left > 0) {
      advance(16)
      compose.runOnUiThread {
        val view = compose.activity.window.decorView
        display.setPosition(0, 0, view.width, view.height)
        val canvas = display.beginRecording()
        try {
          view.draw(canvas)
        } finally {
          display.endRecording()
        }
      }
      left -= 16
    }
  }

  /** Le revisioni al secondo della sorgente del canvas; stampa anche il totale delle sorgenti ridisegnate. */
  private fun sourceRedrawsPerSecond(dark: Boolean): Double {
    mountLive(dark)
    drawn(500)
    val layer = checkNotNull(canvas?.layerBackdrop) { "la pagina non ha un canvas registrato" }
    val start = layer.revision
    val all = FluidGlassProbeDiagnostics.totalSourceRedraws
    drawn(2_000)
    println("F7.38 ${theme(dark)}: tutte le sorgenti ridisegnate ${(FluidGlassProbeDiagnostics.totalSourceRedraws - all) / 2.0} al secondo")
    return (layer.revision - start) / 2.0
  }

  @Test fun ilVetroRileggeLoSfondoVivoAlPiuDieciVolteAlSecondo() {
    val light = sourceRedrawsPerSecond(dark = false)
    val dark = sourceRedrawsPerSecond(dark = true)
    println("F7.38 la sorgente del canvas rifatta a pagina ferma: chiaro $light al secondo, scuro $dark al secondo")
    // Coi fotogrammi da 16 ms della prova lo sfondo fa 20–30 passi al secondo; il vetro ne deve vedere uno su tre. Zero
    // vorrebbe dire uno sfondo fermo, cioè una prova che non misura niente.
    assertTrue("chiaro: il vetro rilegge lo sfondo $light volte al secondo (fra 4 e 12)", light in 4.0..12.0)
    assertTrue("scuro: il vetro rilegge lo sfondo $dark volte al secondo (fra 4 e 12)", dark in 4.0..12.0)
  }
}

/**
 * F7.38 · Le catture della pagina «sfondi vivi» prima e dopo, in chiaro e in scuro, ferma (movimento ridotto: la posa di
 * riposo) e viva (lo stesso istante dell'orologio della prova). Le immagini vanno in `sample/build/reports/f7-38/`: il
 * confronto fra le due corse lo fa lo strumento del rapporto (`sessioni/f7-38/strumenti/confronta.py`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class F7p38LiveCapturesTest : R4EgPhoneBase() {
  private val out = File("build/reports/f7-38").apply { mkdirs() }

  private fun save(shot: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test fun catturePrimaEDopo() {
    for (dark in listOf(false, true)) {
      mount("sfondi-vivi", dark, reduced = true)
      advance(800)
      save(capture(), "sfondi-vivi-ferma-${theme(dark)}")
      mount(null, dark) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy.Default) {
          NewElementsPageAt(onBack = {}, initial = "sfondi-vivi")
        }
      }
      advance(3_000)
      save(capture(), "sfondi-vivi-viva-${theme(dark)}")
    }
  }
}
