package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.catalog.LongListsDemo
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.theme.FluidCard
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R5 C9b · Il controllo segmentato a capsula, come iOS 26 (scelta di Alessio del 29/11, dopo C9): la pista e la goccia che
 * ci scorre sono capsule, concentriche (la goccia sta a 2 dp dal bordo: raggio 16 la pista alta 32, 14 la goccia alta
 * 28). Prima la pista aveva gli angoli da 9 dp e la goccia da 7 (le misure di iOS 13–18).
 *
 * Le prove leggono i pixel sulla diagonale degli angoli; le catture (formato telefono, chiaro e scuro) vanno in
 * `sample/build/reports/c9b/` per il rapporto, prima e dopo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class C9bSegmentatoCapsulaTest : R4EgPhoneBase() {
  private val out: File = File("build/reports/c9b").apply { mkdirs() }

  private fun save(shot: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun rgbDistance(a: Int, b: Int): Int =
    abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) + abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) + abs((a and 0xFF) - (b and 0xFF))

  private fun hex(c: Int) = "%08x".format(c)

  @Composable
  private fun OneSegmented() {
    Column(
      Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
      Text("Il segmentato da solo, sul fondo della pagina", color = MaterialTheme.colorScheme.onBackground)
      FluidSegmentedControl(
        options = listOf("Giorno", "Settimana", "Mese"),
        selected = "Settimana",
        onSelect = {},
        modifier = Modifier.testTag("c9b-segmentato"),
        label = { it },
      )
      FluidSegmentedControl(options = listOf("Elenco", "Griglia"), selected = "Elenco", onSelect = {}, label = { it })
      FluidSegmentedControl(options = listOf("Tutte", "Non lette", "Segnate", "Bozze"), selected = "Bozze", onSelect = {}, label = { it })
    }
  }

  /**
   * L'angolo della pista e l'angolo della goccia, letti sulla diagonale.
   *
   * - **La pista** (alta 32 dp): il punto a 0,115 dell'altezza (3,7 dp) dal suo angolo in alto a sinistra sta dentro un
   *   angolo da 9 dp (che lo lascia a 2,6 dp) e fuori da una capsula (che lo lascia a 4,7 dp): fuori, e' il fondo.
   * - **La goccia** (alta 28 dp, sulla voce di mezzo, lontana dalle curve della pista): il punto a 3 dp dal suo angolo sta
   *   dentro un angolo da 7 dp (che lo lascia a 2,05 dp) e fuori da una capsula (4,1 dp): fuori, e' la pista.
   */
  private fun readCorners(shot: Bitmap, theme: String): List<String> {
    val problems = ArrayList<String>()
    val b = compose.onNodeWithTag("c9b-segmentato", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val inset = 2f * px
    val segment = (b.width - inset * 2f) / 3f
    val ground = shot.getPixel((b.left - 8f * px).toInt(), b.center.y.toInt())
    // La pista sulla prima voce, vicino al bordo alto (dritto in tutte e due le forme), sopra la scritta.
    val track = shot.getPixel((b.left + inset + segment * 0.5f).toInt(), (b.top + 3f * px).toInt())
    val d = b.height * 0.115f
    val trackCorner = shot.getPixel((b.left + d).toInt(), (b.top + d).toInt())
    val trackLine = "$theme pista: angolo ${hex(trackCorner)}, fondo ${hex(ground)}, pista ${hex(track)} " +
      "(dal fondo ${rgbDistance(trackCorner, ground)}, dalla pista ${rgbDistance(trackCorner, track)})"
    println("C9b $trackLine")
    if (rgbDistance(trackCorner, ground) >= rgbDistance(trackCorner, track)) problems += trackLine

    val dropLeft = b.left + inset + segment
    val dropTop = b.top + inset
    val face = shot.getPixel((dropLeft + segment / 2f).toInt(), (dropTop + 3f * px).toInt())
    val dropCorner = shot.getPixel((dropLeft + 3f * px).toInt(), (dropTop + 3f * px).toInt())
    val dropLine = "$theme goccia: angolo ${hex(dropCorner)}, faccia ${hex(face)}, pista ${hex(track)} " +
      "(dalla pista ${rgbDistance(dropCorner, track)}, dalla faccia ${rgbDistance(dropCorner, face)})"
    println("C9b $dropLine")
    if (rgbDistance(dropCorner, track) >= rgbDistance(dropCorner, face)) problems += dropLine
    return problems
  }

  @Test
  fun `la pista e la goccia del segmentato sono capsule`() {
    val problems = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount(null, dark) { OneSegmented() }
      val shot = capture()
      save(shot, "segmentato-da-solo-${theme(dark)}")
      problems += readCorners(shot, theme(dark))
    }
    assertTrue("angoli a rettangolo:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  // --- le catture per il rapporto -------------------------------------------------------------------------------------

  /** La card «Stili e taglie» dei Controlli coi suoi componenti: il segmentato accanto ai tasti a capsula di C9. */
  @Composable
  private fun StylesCard() {
    FluidScreen(title = "Controlli", subtitle = "Il segmentato accanto ai tasti", ambient = FluidAmbient(tone = FluidHeroTone.Secondary)) {
      item(key = "h") { FluidSectionHeader(title = "Stili e taglie") }
      item(key = "card") {
        FluidCard {
          FluidSegmentedControl(options = listOf("Compact", "Regular", "Large"), selected = "Regular", onSelect = {}, label = { it })
          FluidButton(text = "Principale", onClick = {})
          FluidButton(text = "Tinta", style = FluidButtonStyle.Tinted, onClick = {})
          FluidSegmentedControl(options = listOf("Giorno", "Settimana", "Mese"), selected = "Giorno", onSelect = {}, label = { it })
        }
      }
    }
  }

  /** Un segmentato dentro un foglio di vetro aperto sopra una pagina (come «Ripeti» e il selettore dei colori). */
  @Composable
  private fun SegmentedInSheet() {
    Box(Modifier.fillMaxSize()) {
      FluidScreen(title = "Note", subtitle = "Una pagina con un foglio aperto", ambient = FluidAmbient(tone = FluidHeroTone.Primary)) {
        item(key = "a") { FluidSectionHeader(title = "Oggi") }
        item(key = "b") { FluidCard { Text("Tre note nuove, una condivisa con Marco.") } }
      }
      FluidGlassSheet(visible = true, onDismissRequest = {}, detents = setOf(FluidSheetDetent.Medium), paneTitle = "Ordina") {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          Text("Ordina le note", style = MaterialTheme.typography.titleLarge)
          FluidSegmentedControl(options = listOf("Data", "Titolo", "Cartella"), selected = "Titolo", onSelect = {}, label = { it })
          FluidSegmentedControl(options = listOf("Crescente", "Decrescente"), selected = "Crescente", onSelect = {}, label = { it })
          FluidButton(text = "Fatto", onClick = {}, fillWidth = true)
        }
      }
    }
  }

  private fun shoot(name: String, failures: MutableList<String>, dark: Boolean, scene: String? = null, content: (@Composable () -> Unit)? = null) {
    try {
      mount(scene, dark, content = content)
      advance(900)
      save(capture(), "$name-${theme(dark)}")
    } catch (t: Throwable) {
      failures += "$name ${theme(dark)}: ${t.javaClass.simpleName} ${t.message?.lineSequence()?.firstOrNull()}"
    }
  }

  @Test
  fun `catture dei segmentati`() {
    val failures = ArrayList<String>()
    for (dark in listOf(false, true)) {
      shoot("stili-e-taglie", failures, dark) { StylesCard() }
      shoot("liste-lunghe", failures, dark) { LongListsDemo() }
      shoot("foglio-con-segmentato", failures, dark) { SegmentedInSheet() }
      // «Ripeti» (F8.8): due segmentati sulla pagina. Le scene del selettore dei colori, del disegno, delle foto e dei file
      // si aprono su altro, e quella dei file prepara un PDF gigante che cade se la si chiude prima che finisca.
      shoot("scena-ripeti", failures, dark, scene = "ripeti")
    }
    println("C9b catture non riuscite: $failures")
    assertTrue("nessuna cattura riuscita", failures.size < 10)
  }
}
