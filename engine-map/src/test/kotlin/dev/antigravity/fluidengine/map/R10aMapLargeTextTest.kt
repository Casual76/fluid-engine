package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A · La mappa col testo di sistema grande (turno A sul Tab S9, 29/11, formato telefono 411 dp a 420 dpi).
 *
 * - La scheda di un luogo: al 200% «Indicazioni» diventava «Indicazi…» e le scritte di «Indicazioni» e «Condividi»
 *   toccavano la curva della capsula. L'etichetta deve restare intera e dentro la capsula, lontana dalla curva.
 * - I crediti sulla mappa: al 130–200% andavano su due righe, sopra i nomi dei luoghi. Una riga sola.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R10aMapLargeTextTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val santaCroce = FluidGeoPoint(43.76870, 11.26220)
  private val px get() = compose.activity.resources.displayMetrics.density

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides FluidSketchMapEngine()) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              content()
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    var t = 0L
    while (t < 1_000) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      t += 16
    }
    compose.waitForIdle()
  }

  private fun layoutOf(node: SemanticsNode): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  /** Vero se il punto ([x], [y]) sta dentro la capsula [b], ad almeno [inset] pixel dal suo bordo. */
  private fun insideCapsule(b: Rect, x: Float, y: Float, inset: Float): Boolean {
    val r = b.height / 2f
    val cx = x.coerceIn(b.left + r, b.right - r)
    val dx = x - cx
    val dy = y - b.center.y
    val room = r - inset
    return room > 0f && dx * dx + dy * dy <= room * room
  }

  /** L'etichetta [label] del tasto [tag]: intera, su una riga, e coi quattro angoli della sua riga dentro la capsula. */
  private fun assertLabelInsideCapsule(tag: String, label: String, scale: Float) {
    val button = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    val node = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
    val layout = layoutOf(node)
    assertEquals("«$label» a $scale su una riga", 1, layout.lineCount)
    assertFalse("«$label» a $scale intera, senza puntini", layout.isLineEllipsized(0))
    val b = node.boundsInRoot
    // La riga è centrata (`TextAlign.Center`): le sue ascisse nel paragrafo non sono quelle del nodo, che è largo quanto
    // il testo. Si prende la larghezza della riga, centrata sul nodo.
    val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
    val line = Rect(b.center.x - lineWidth / 2f, b.top + layout.getLineTop(0), b.center.x + lineWidth / 2f, b.top + layout.getLineBottom(0))
    val corners = listOf(line.topLeft, line.topRight, line.bottomLeft, line.bottomRight)
    val out = corners.filterNot { insideCapsule(button, it.x, it.y, inset = 1f * px) }
    assertTrue(
      "«$label» a $scale: la riga $line tocca la curva della capsula $button (angoli fuori: $out)",
      out.isEmpty(),
    )
  }

  private fun placeCard() = show {
    Box(Modifier.fillMaxWidth()) {
      FluidMapPlaceCard(FluidMapPlace("Santa Croce", santaCroce, subtitle = "Firenze · 2 foto"), onDirections = {})
    }
  }

  @Test
  @Config(fontScale = 2f)
  fun alDuecentoPerCentoLeEtichetteDeiTastiSonoIntereEDentroLaCapsula() {
    placeCard()
    assertLabelInsideCapsule(FluidMapPlaceTags.Directions, "Indicazioni", 2f)
    assertLabelInsideCapsule(FluidMapPlaceTags.Share, "Condividi", 2f)
  }

  @Test
  @Config(fontScale = 1.3f)
  fun alCentotrentaPerCentoLeEtichetteDeiTastiStannoDentroLaCapsula() {
    placeCard()
    assertLabelInsideCapsule(FluidMapPlaceTags.Directions, "Indicazioni", 1.3f)
    assertLabelInsideCapsule(FluidMapPlaceTags.Share, "Condividi", 1.3f)
  }

  @Test
  fun alCentoPerCentoLeEtichetteStannoSottoLIconaEDentroLaCapsula() {
    placeCard()
    assertLabelInsideCapsule(FluidMapPlaceTags.Directions, "Indicazioni", 1f)
    assertLabelInsideCapsule(FluidMapPlaceTags.Share, "Condividi", 1f)
    // Come in F8.26c: sul telefono l'etichetta sta sotto l'icona.
    val button = compose.onNodeWithTag(FluidMapPlaceTags.Directions).fetchSemanticsNode().boundsInRoot
    val label = compose.onNodeWithText("Indicazioni", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    assertTrue("sotto l'icona", label.center.y > button.center.y)
  }

  /** Le righe dei crediti che la mappa sceglie nel telefono da 411 dp (i comandi accanto, 8 dp a sinistra, il vetro). */
  private fun creditLines(): Pair<String, Int> {
    var chosen = "" to 0
    show {
      val measurer = rememberTextMeasurer()
      val density = LocalDensity.current
      val width = with(density) { (411.dp - 8.dp - 72.dp - 16.dp).roundToPx() }
      val style = TextStyle(fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
      val text = fluidMapAttributionText(FluidMapStyles.OpenFreeMapAttribution, width, style, measurer, density)
      chosen = text to measurer.measure(text, style, constraints = Constraints(maxWidth = width), density = density).lineCount
    }
    return chosen
  }

  @Test
  @Config(fontScale = 2f)
  fun alDuecentoPerCentoICreditiStannoSuUnaRiga() {
    val (text, lines) = creditLines()
    assertEquals("«$text»", 1, lines)
    assertTrue("«$text» tiene OpenStreetMap", text.contains("OpenStreetMap"))
  }

  @Test
  @Config(fontScale = 1.3f)
  fun alCentotrentaPerCentoICreditiStannoSuUnaRiga() {
    val (text, lines) = creditLines()
    assertEquals("«$text»", 1, lines)
    assertTrue("«$text» tiene OpenStreetMap", text.contains("OpenStreetMap"))
  }

  /** I crediti seguono il testo di sistema fino al 130%: oltre, la loro densità resta a 1,3. */
  @Test
  fun laScrittaDeiCreditiCresceAlPiuFinoAlCentotrentaPerCento() {
    val big = Density(2.625f, 2f)
    assertEquals(1.3f, fluidMapAttributionDensity(big).fontScale, 1e-4f)
    assertEquals(2.625f, fluidMapAttributionDensity(big).density, 1e-4f)
    val normal = Density(2.625f, 1f)
    assertTrue("sotto il tetto resta quella dello schermo", fluidMapAttributionDensity(normal) === normal)
  }

  /** Il posto del segnaposto nella mappa ferma della cartolina copre pallino e punta, con 4 dp di margine. */
  @Test
  fun ilPostoDelSegnapostoNellaCartolinaCopreIlPallinoELaPunta() {
    val reserve = postcardPinReserve()
    assertEquals((FluidMapPinDefaults.Balloon + 8.dp).value, reserve.width.value, 0.01f)
    assertEquals((FluidMapPinDefaults.Balloon + FluidMapPinDefaults.Tail + 4.dp).value, reserve.height.value, 0.01f)
  }
}
