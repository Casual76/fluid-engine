@file:Suppress("DEPRECATION")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.account.ui.FluidQuickReply
import dev.antigravity.fluidengine.account.ui.FluidWordsChangedNotice
import dev.antigravity.fluidengine.map.FluidGeoPoint
import dev.antigravity.fluidengine.map.FluidMapPlace
import dev.antigravity.fluidengine.map.FluidMapPlaceCard
import dev.antigravity.fluidengine.sample.ControlsTab
import dev.antigravity.fluidengine.sample.MaterialTab
import dev.antigravity.fluidengine.sample.buttons.ButtonStylesPage
import dev.antigravity.fluidengine.sample.catalog.LongListsDemo
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAmbientCanvas
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidHero
import dev.antigravity.fluidengine.ui.fluid.FluidHeroBand
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Star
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
 * R5 C9 · Le scelte di Alessio del 29/11 (domande 8 e 9): i tasti pieni, tinti e rossi sono capsule come quelli di vetro, e
 * i disegni decorativi (puntini, barre, onde…) non si disegnano piu' ne' dietro le pagine ne' nella card e nella fascia in
 * alto. Resta lo sfondo sfumato dell'accento.
 *
 * Le prove leggono i pixel; le catture (formato telefono, chiaro e scuro) vanno in `sample/build/reports/c9/` per il
 * rapporto, prima e dopo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class C9FormeEFondaliTest : R4EgPhoneBase() {
  private val out: File = File("build/reports/c9").apply { mkdirs() }

  private fun save(shot: Bitmap, name: String) {
    File(out, "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  // --- 1. le forme dei tasti ---------------------------------------------------------------------------------------------

  private fun rgbDistance(a: Int, b: Int): Int =
    abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) + abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) + abs((a and 0xFF) - (b and 0xFF))

  /**
   * Il pixel sulla diagonale dell'angolo in alto a sinistra, a 0,115 dell'altezza dal bordo: fuori da una capsula (la
   * si lascia a 0,146 dell'altezza: 6,2 dp per un tasto da 42, 7,3 per uno da 50, 4,7 per il piccolo da 32), dentro un
   * angolo da 12 o 14 dp (lo si lascia a 3,5 e 4,1 dp; il punto e' a 4,8 e 5,75). Vero se e' il fondo bianco della prova.
   */
  private fun cornerIsGround(image: Bitmap, tag: String): Pair<Boolean, String> {
    val b: Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val d = b.height * 0.115f
    val corner = image.getPixel((b.left + d).toInt(), (b.top + d).toInt())
    // Il colore del tasto: sul bordo alto, a mezza altezza dall'inizio (fuori dalla scritta, dentro ogni forma).
    val fill = image.getPixel((b.left + b.height / 2f).toInt(), (b.top + 3f * px).toInt())
    val ground = android.graphics.Color.WHITE
    val toGround = rgbDistance(corner, ground)
    val toFill = rgbDistance(corner, fill)
    return (toGround < toFill) to "$tag: angolo ${"%08x".format(corner)}, tasto ${"%08x".format(fill)} (dal fondo $toGround, dal tasto $toFill)"
  }

  @Composable
  private fun ButtonsOnWhite() {
    Column(
      Modifier.fillMaxSize().background(Color.White).padding(24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      FluidButton("Tinta", {}, Modifier.testTag("c9-tinta"), style = FluidButtonStyle.Tinted)
      FluidButton("Elimina", {}, Modifier.testTag("c9-elimina"), style = FluidButtonStyle.Destructive)
      FluidButton("Pulsante grande", {}, Modifier.testTag("c9-grande"), style = FluidButtonStyle.Tinted, size = FluidButtonSize.Large, fillWidth = true)
      FluidButton("Principale", {}, Modifier.testTag("c9-principale"))
      FluidButton("Grande pieno", {}, Modifier.testTag("c9-grande-pieno"), size = FluidButtonSize.Large, fillWidth = true)
      FluidButton("Piccolo", {}, Modifier.testTag("c9-piccolo"), style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small)
    }
  }

  @Test
  fun `i tasti tinti, rossi e grandi sono capsule`() {
    val problems = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount(null, dark) { ButtonsOnWhite() }
      val shot = capture()
      save(shot, "prova-angoli-${theme(dark)}")
      // Il tasto pieno ha l'ombra del vetro tinto: l'angolo si legge sui tasti col fondo pieno.
      for (tag in listOf("c9-tinta", "c9-elimina", "c9-grande", "c9-piccolo")) {
        val (ground, line) = cornerIsGround(shot, tag)
        println("C9 ${theme(dark)} $line")
        if (!ground) problems += "${theme(dark)} $line"
      }
    }
    assertTrue("angoli a rettangolo:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  // --- 2. i disegni del fondale ------------------------------------------------------------------------------------------

  /** Quanti pixel cambiano fra due catture (un canale oltre 3 livelli), nel riquadro [area] della finestra. */
  private fun changed(a: Bitmap, b: Bitmap, area: Rect = Rect(0f, 0f, a.width.toFloat(), a.height.toFloat())): Int {
    var n = 0
    for (y in area.top.toInt() until area.bottom.toInt().coerceAtMost(a.height)) {
      for (x in area.left.toInt() until area.right.toInt().coerceAtMost(a.width)) {
        val p = a.getPixel(x, y)
        val q = b.getPixel(x, y)
        if (abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)) > 3 || abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) > 3 ||
          abs((p and 0xFF) - (q and 0xFF)) > 3) n++
      }
    }
    return n
  }

  @Test
  fun `il fondale delle pagine e' solo lo sfondo sfumato, senza disegni`() {
    val problems = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount(null, dark) { FluidAmbientCanvas(FluidAmbient(tone = FluidHeroTone.Secondary, motif = FluidHeroMotif.Glow, showMotif = false)) }
      val plain = capture()
      save(plain, "fondale-solo-sfumato-${theme(dark)}")
      for (motif in FluidHeroMotif.entries) {
        mount(null, dark) { FluidAmbientCanvas(FluidAmbient(tone = FluidHeroTone.Secondary, motif = motif)) }
        val shot = capture()
        if (motif == FluidHeroMotif.Dots || motif == FluidHeroMotif.Cards) save(shot, "fondale-${motif.name.lowercase()}-${theme(dark)}")
        val n = changed(plain, shot)
        println("C9 fondale ${theme(dark)} $motif: $n pixel diversi dallo sfondo sfumato")
        if (n > 0) problems += "${theme(dark)} $motif: $n pixel"
      }
    }
    assertTrue("il fondale ha ancora dei disegni:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  @Composable
  private fun HeroAndBand(motif: FluidHeroMotif) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
      FluidHero(
        tone = FluidHeroTone.Primary, motif = motif, eyebrow = "Media", value = "8,25", title = "Matematica",
        description = "Tre voti nell'ultimo mese", icon = FluidIcons.Star,
      )
      FluidHeroBand(tone = FluidHeroTone.Tertiary, motif = motif, eyebrow = "Fascia", value = "12", label = "assenze", icon = FluidIcons.Star)
    }
  }

  @Test
  fun `la card e la fascia in alto non hanno il disegno nell'angolo`() {
    val problems = ArrayList<String>()
    for (dark in listOf(false, true)) {
      // Il riferimento: l'alone (`Glow`), che fino a R5 era l'unico «motivo» senza forme, e ora niente.
      mount(null, dark) { HeroAndBand(FluidHeroMotif.Glow) }
      val glow = capture()
      for (motif in listOf(FluidHeroMotif.Cards, FluidHeroMotif.Dots, FluidHeroMotif.Bars)) {
        mount(null, dark) { HeroAndBand(motif) }
        val shot = capture()
        if (motif == FluidHeroMotif.Cards) save(shot, "card-e-fascia-${theme(dark)}")
        val n = changed(glow, shot)
        println("C9 card e fascia ${theme(dark)} $motif: $n pixel diversi")
        if (n > 0) problems += "${theme(dark)} $motif: $n pixel"
      }
    }
    assertTrue("la card o la fascia hanno ancora il disegno:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  // --- 3. le catture per il rapporto -------------------------------------------------------------------------------------

  /** Una cattura che non riesce non ferma le altre: lo si scrive e si va avanti. */
  private fun shoot(name: String, failures: MutableList<String>, dark: Boolean, after: () -> Unit = {}, content: @Composable () -> Unit) {
    try {
      mount(null, dark, content = content)
      after()
      advance(900)
      save(capture(), "$name-${theme(dark)}")
    } catch (t: Throwable) {
      failures += "$name ${theme(dark)}: ${t.javaClass.simpleName} ${t.message?.lineSequence()?.firstOrNull()}"
    }
  }

  private fun scrollToKey(key: Any) {
    compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToKey(key)
    advance(400)
  }

  /**
   * La card «Stili e taglie» dei Controlli (`TouchLab.touchButtonStyles`) coi suoi stessi componenti, piu' il tasto grande
   * a tutta riga e «Annulla» di «Lacune» (`GapsDemo`): la pagina intera dei Controlli, fatta scorrere fin li', in
   * Robolectric si ferma su uno shader troppo grande («program is too large»).
   */
  @Composable
  private fun StylesAndSizes(segmented: Boolean) {
    FluidScreen(
      title = "Controlli",
      subtitle = "Dal tasto premuto ai controlli a gesto, alla luce e all'accessibilita' del vetro.",
      ambient = FluidAmbient(tone = FluidHeroTone.Secondary, motif = FluidHeroMotif.Dots),
    ) {
      item(key = "h") { FluidSectionHeader(title = "Stili e taglie") }
      item(key = "card") {
        FluidCard {
          if (segmented) {
            FluidSegmentedControl(options = FluidGlassSize.entries, selected = FluidGlassSize.Regular, onSelect = {}, label = { it.name })
          }
          CompositionLocalProvider(LocalFluidGlassSize provides FluidGlassSize.Regular) {
            FluidGlassButton(text = "Vetro", onClick = {})
            FluidGlassButton(text = "Limpido", style = FluidGlassButtonStyle.Clear, onClick = {})
            FluidGlassButton(text = "Prominente", style = FluidGlassButtonStyle.Prominent, onClick = {})
          }
          FluidButton(text = "Principale", onClick = {})
          FluidButton(text = "Tinta", style = FluidButtonStyle.Tinted, onClick = {})
          FluidButton(text = "Piccolo", style = FluidButtonStyle.Plain, size = FluidButtonSize.Small, onClick = {})
          FluidButton(text = "Elimina", style = FluidButtonStyle.Destructive, onClick = {})
          FluidButton(text = "Pulsante grande, 50 dp", onClick = {}, size = FluidButtonSize.Large, fillWidth = true)
          FluidButton(text = "Annulla", onClick = {}, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Large, fillWidth = true)
        }
      }
    }
  }

  @Test
  fun `catture delle pagine della galleria`() {
    val failures = ArrayList<String>()
    for (dark in listOf(false, true)) {
      shoot("controlli-cima", failures, dark) { ControlsTab(bottomInset = 0.dp) }
      shoot("stili-e-taglie", failures, dark) { StylesAndSizes(segmented = true) }
      shoot("stili-e-taglie-senza-segmentato", failures, dark) { StylesAndSizes(segmented = false) }
      shoot("liste-lunghe", failures, dark) { LongListsDemo() }
      shoot("stili-dei-tasti", failures, dark) { ButtonStylesPage(bottomInset = 0.dp, onBack = {}) }
      shoot("materiale-fascia", failures, dark, after = { scrollToKey("band-header") }) { MaterialTab(bottomInset = 0.dp) }
    }
    println("C9 catture non riuscite: $failures")
    assertTrue("nessuna cattura riuscita", failures.size < 10)
  }

  @Composable
  private fun PageWithSheet(sheet: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
      FluidScreen(title = "Note", subtitle = "Una pagina con un foglio aperto", ambient = FluidAmbient(FluidHeroTone.Primary, FluidHeroMotif.Cards)) {
        item(key = "a") { FluidSectionHeader(title = "Oggi") }
        item(key = "b") { FluidCard { Text("Tre note nuove, una condivisa con Marco.") } }
      }
      sheet()
    }
  }

  @Test
  fun `catture dei tasti dell'engine`() {
    val failures = ArrayList<String>()
    for (dark in listOf(false, true)) {
      shoot("foglio-tasti-larghi", failures, dark) {
        PageWithSheet {
          FluidGlassSheet(visible = true, onDismissRequest = {}, detents = setOf(FluidSheetDetent.Medium), paneTitle = "Esporta") {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Esporta la nota", style = MaterialTheme.typography.titleLarge)
              Text("Il PDF resta sul telefono finche' non lo condividi.", color = MaterialTheme.colorScheme.onSurfaceVariant)
              FluidButton(text = "Continua", onClick = {}, size = FluidButtonSize.Large, fillWidth = true)
              FluidButton(text = "Annulla", onClick = {}, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Large, fillWidth = true)
              FluidButton(text = "Elimina la bozza", onClick = {}, style = FluidButtonStyle.Destructive, size = FluidButtonSize.Large, fillWidth = true)
            }
          }
        }
      }
      shoot("account-parole-e-rispondi", failures, dark) {
        PageWithSheet {
          Column(Modifier.fillMaxWidth().padding(top = 300.dp, start = 16.dp, end = 16.dp)) {
            FluidWordsChangedNotice(name = "Marco", byThem = true, onCompare = {}, onDismiss = {})
          }
          FluidQuickReply(visible = true, to = "Marco", quoted = "Ci vediamo alle 18 davanti alla biblioteca", onSend = {}, onDismissRequest = {})
        }
      }
      shoot("luogo-tre-tasti", failures, dark) {
        PageWithSheet {
          FluidGlassSheet(visible = true, onDismissRequest = {}, detents = setOf(FluidSheetDetent.Medium), paneTitle = "Luogo") {
            FluidMapPlaceCard(
              FluidMapPlace("Piazza della Signoria", FluidGeoPoint(43.76956, 11.25581), subtitle = "Firenze · 38 foto"),
              onDirections = {}, onShare = {}, onCopy = {},
            )
          }
        }
      }
    }
    println("C9 catture non riuscite: $failures")
    assertTrue("nessuna cattura riuscita", failures.size < 6)
  }

  @Test
  fun `catture delle scene coi tasti pieni`() {
    val failures = ArrayList<String>()
    val scenes = listOf(
      "benvenuto", "permessi", "blocco-app", "chiavi-pampai", "ricordi-pagina", "pampai-errori", "sync-conflitto",
      "notifiche-non-arrivano", "trasferimenti",
    )
    for (dark in listOf(false, true)) {
      for (scene in scenes) {
        try {
          mount(scene, dark)
          advance(900)
          save(capture(), "scena-$scene-${theme(dark)}")
        } catch (t: Throwable) {
          failures += "$scene ${theme(dark)}: ${t.javaClass.simpleName} ${t.message?.lineSequence()?.firstOrNull()}"
        }
      }
    }
    println("C9 scene non riuscite: $failures")
    assertTrue("nessuna scena riuscita", failures.size < scenes.size * 2)
  }
}
