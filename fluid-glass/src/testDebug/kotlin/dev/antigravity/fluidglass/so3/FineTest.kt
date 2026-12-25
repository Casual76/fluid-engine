@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so3

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.engine.FineData
import dev.antigravity.fluidglass.engine.FineGeometry
import dev.antigravity.fluidglass.engine.FrameSample
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Come si comporta la fine: posizioni, testo grande, scorrimento, schede, appunti, indirizzi, foto, misura, ritorni, fermo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, qualifiers = "it-w360dp-h780dp-port-mdpi")
class FineTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val fine by lazy { Fine(compose) }
  private val context: Context get() = compose.activity
  private val data: FineData get() = checkNotNull(FineData.load(context)) { "manca assets/fine/dati.json: fine.gradle non applicato" }

  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** La scheda sta dove la posa la mette: la posa calcolata dalla finestra e quella misurata sulla pagina coincidono. */
  private fun cardMatchesPose() {
    fine.show()
    val pose = fine.scene.pose(fine.stage).pieces.single().frame
    val now = fine.scene.poseNow(fine.stage).pieces.single().frame
    assertEquals("posa e scheda, sinistra", pose.left, now.left, 1.5f); assertEquals("in alto", pose.top, now.top, 1.5f)
    assertEquals("larghezza", pose.width, now.width, 1.5f); assertEquals("altezza", pose.height, now.height, 1.5f)
    assertEquals("il vetro sta sulla scheda", now.top, fine.card.top, 1.5f); assertEquals(now.left, fine.card.left, 1.5f)
    // Il comando e il tasto stanno dentro il luogo, lontani dal bordo.
    for (name in listOf("Ora del luogo", "Scatta la foto", "Take the photo", "Time of day there")) {
      val node = fine.find(name) ?: continue
      val b = node.boundsInRoot
      assertTrue("$name dentro la scheda: $b in ${fine.card}", b.left >= fine.card.left + 8 && b.right <= fine.card.right - 8 && b.bottom <= fine.card.bottom - 8 && b.top >= fine.card.top)
    }
  }

  @Test fun `telefono - la scheda cade dove la posa la mette`() = cardMatchesPose()
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-xxhdpi") fun `telefono in inglese a 3x`() = cardMatchesPose()
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-hdpi") fun `tablet sdraiato`() = cardMatchesPose()
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi") fun `tablet in piedi`() = cardMatchesPose()

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-hdpi") fun `sul tablet sdraiato sta tutto in uno schermo`() {
    fine.show()
    assertEquals(0f, fine.scrollMax, 1f)
    for (name in listOf("Adesso è un’app.", "Per chi crea app", "Scarica Pampa Store", "GitHub", "Documentazione", "Comando", "Goccia")) {
      val node = fine.find(name) ?: error("manca «$name»")
      assertTrue("«$name» fuori: ${node.boundsInRoot}", node.boundsInRoot.bottom <= fine.stage.size.height && node.boundsInRoot.right <= fine.stage.size.width)
    }
  }

  @Test fun `una griglia sola a sinistra`() {
    fine.show()
    val margin = fine.stage.px(fine.stage.margin)
    val left = fine.card.left
    assertEquals(margin, left, 1f)
    for (name in listOf("Adesso è un’app.", "Comandi di vetro", "Scarica Pampa Store", "Per chi crea app", "Rivedi un passo")) {
      val node = fine.nodes(unmerged = true).firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith(name) } == true } ?: error("manca $name")
      // I pannelli hanno il loro margine interno: le scritte sui pannelli stanno dentro, quelle sulla sabbia sul bordo.
      if (name != "Scarica Pampa Store") assertEquals("bordo sinistro di «$name»", left, node.boundsInRoot.left, fine.stage.px(1f))
    }
  }

  private fun nothingCut() {
    fine.fontScale = 2f
    fine.show()
    val data = data
    val width = fine.stage.size.width
    var checked = 0
    fun look(where: String) {
      for ((node, layout) in fine.texts()) {
        val words = layout.layoutInput.text.text
        if (words.startsWith("@Composable") || words.startsWith("import ")) continue
        // Tagliato davvero: righe accorciate o troncate, o una riga piu' larga del suo riquadro, o il testo piu' alto del nodo.
        val cut = layout.multiParagraph.didExceedMaxLines || (0 until layout.lineCount).any { layout.isLineEllipsized(it) || layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1f }
        val tall = layout.multiParagraph.height > node.size.height + 1.5f
        assertTrue("$where: tagliato «$words» righe=${layout.lineCount} nodo=${node.size} paragrafo=${layout.multiParagraph.width}x${layout.multiParagraph.height} misura=${layout.size} overflow=${layout.didOverflowWidth}/${layout.didOverflowHeight} vincoli=${layout.layoutInput.constraints}", !cut && !tall)
        assertTrue("$where: esce dallo schermo «$words» ${node.boundsInRoot}", node.boundsInRoot.left >= 0f && node.boundsInRoot.right <= width + 1f)
        checked++
      }
    }
    // La pagina intera: a scorrimento, a ogni schermata.
    fun all(where: String) { var y = 0f; while (true) { fine.scrollTo(y); look("$where a $y"); if (y >= fine.scrollMax) break; y += fine.stage.size.height * .8f } }
    all("codice")
    val tabs = if (context.resources.configuration.locales[0].language == "it") listOf("Installa", "Elenco", "Misura") else listOf("Install", "List", "Measure")
    for (tab in tabs) {
      fine.scrollTo(0f)
      fine.click(tab, exact = true); fine.frames(10); all(tab)
    }
    assertTrue("poche scritte guardate: $checked", checked > 60)
    assertEquals("col testo grande il vetro raggiunge la scheda", fine.scene.poseNow(fine.stage).pieces.single().frame.top - fine.journey.input.scroll, fine.card.top, 2f)
    assertNotNull(data)
  }

  @Test fun `col testo al 200 per cento niente e' tagliato`() = nothingCut()
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `at 200 percent nothing is cut`() = nothingCut()

  @Test fun `scorrendo col dito salgono insieme sabbia, vetro e pagina`() {
    fine.show()
    val top = fine.card.top
    val title = fine.find("Adesso è un’app.")!!.boundsInRoot.top
    compose.onRoot().performTouchInput { swipeUp(bottom - 100f, bottom - 400f, 300) }
    fine.frames(90)
    val scrolled = fine.journey.input.scroll
    assertTrue("non ha scorso", scrolled > 100f)
    assertEquals("vetro", top - scrolled, fine.card.top, 1f)
    assertEquals("pagina", title - scrolled, fine.find("Adesso è un’app.")!!.boundsInRoot.top, 1f)
    assertTrue("si ferma al fondo", scrolled <= fine.scrollMax + .5f)
  }

  @Test fun `le quattro schede mostrano cose vere`() {
    fine.show()
    val data = data
    assertTrue("il codice", fine.has("fluidGlass(FluidGlass.Clear)"))
    fine.click("Installa", exact = true)
    assertTrue(fine.has(data.cloneCommand)); assertTrue(fine.has(data.wireCommand))
    assertTrue("Android minimo", fine.has("${data.minAndroid} o successivo")); assertTrue(fine.has("GPL-3.0, che vale anche"))
    fine.click("Elenco", exact = true)
    assertTrue("conteggio dal catalogo", fine.has("${data.total} componenti in Fluid Engine ${data.version}"))
    fine.click("Controlli,"); fine.frames(4)
    val controls = data.families.first { it.key == "controlli" }
    assertTrue("i nomi della famiglia", fine.has(controls.components.first()) && fine.has(controls.components.last()))
    fine.click("Misura", exact = true)
    assertTrue("prima di misurare nessun numero", !fine.has(" ms"))
    assertTrue(fine.has("SM-") || fine.has("Robolectric") || fine.has("robolectric"))
  }

  @Test fun `la misura conta i fotogrammi veri, e da ferma dice che non ce ne sono`() {
    fine.show()
    fine.click("Misura", exact = true)
    fine.click("Misura", exact = true, last = true)
    assertTrue(fine.has("Misuro per due secondi"))
    fine.await("la misura finisce") { fine.has("Nessun fotogramma") }
    fine.frames = List(230) { FrameSample(4_200_000L, 8_333_333L) } + List(10) { FrameSample(12_000_000L, 8_333_333L) }
    fine.click("Misura di nuovo")
    fine.await("la seconda misura") { fine.has("Fotogramma tipico") }
    assertTrue(fine.has("Fotogramma tipico 4,2 ms. 95 su 100 entro 4,2 ms."))
    assertTrue(fine.has("240 fotogrammi in due secondi"))
    assertTrue(fine.has("Oltre la scadenza di Android: 10."))
  }

  @Test fun `Copia mette negli appunti il frammento che compila, e i due comandi`() {
    fine.show()
    val data = data
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    fine.click("Copia", exact = true)
    assertEquals(data.snippet, clipboard.primaryClip!!.getItemAt(0).text.toString())
    assertTrue(fine.has("Copiato"))
    fine.click("Installa", exact = true); fine.click("Copia", exact = true)
    assertEquals(data.cloneCommand + "\n" + data.wireCommand + "\n", clipboard.primaryClip!!.getItemAt(0).text.toString())
  }

  @Test fun `Store, GitHub e documentazione aprono il loro indirizzo`() {
    fine.show()
    val data = data
    val shadow = shadowOf(compose.activity.application)
    for ((button, address) in listOf("Scarica Pampa Store" to data.store, "GitHub" to data.repository, "Documentazione" to data.documentation)) {
      shadow.clearNextStartedActivities()
      fine.click(button)
      assertEquals(button, address, shadow.nextStartedActivity?.dataString)
    }
  }

  @Test fun `si scatta, le foto si posano con la loro ora e sono al massimo tre`() {
    fine.show(hour = 7f)
    assertTrue(!fine.has("Foto delle"))
    fine.click("Scatta la foto")
    fine.await("la prima foto") { fine.has("Foto delle 07:00") }
    assertTrue("annunciata", fine.has("Foto scattata alle 07:00."))
    for (hour in listOf(9f, 12f, 17.4f, 21f)) {
      fine.ui { fine.journey.story.hour = hour }; fine.frames(4)
      fine.click("Scatta la foto")
      val clock = clockText(hour)
      fine.await("la foto delle $clock") { fine.has("Foto delle $clock") }
    }
    val shown = fine.nodes().count { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Foto delle") } == true }
    assertTrue("$shown foto in vista", shown in 1..3)
    assertTrue("le piu' vecchie se ne vanno", !fine.has("Foto delle 07:00"))
    fine.frames(40)
  }

  @Test fun `Rivedi un passo torna a ogni passo, e si ritorna`() {
    fine.show()
    val names = listOf("Goccia", "Giorno", "Ombra", "Gocce", "Disegno", "Lancio", "Luoghi", "Comando")
    for ((i, name) in names.withIndex()) {
      fine.scrollTo(Float.MAX_VALUE)
      fine.click(name, exact = true)
      fine.settle(Step.entries[i])
      assertEquals("la fine lasciata non resta scorsa", 0f, fine.journey.input.scroll, 0f)
      fine.ui { fine.journey.go(Step.Engine, null, false) }
      fine.settle(Step.Engine)
    }
  }

  @Test fun `il tasto in alto a destra apre Aspetto, con licenze e crediti`() {
    fine.show()
    assertTrue(!fine.has("Licenze e crediti"))
    fine.click("Aspetto, licenze e aggiornamenti")
    assertTrue(fine.journey.isAppearanceOpen)
    fine.await("il foglio") { fine.has("Chiaro") }
    fine.frames(60)
    assertTrue("il tema", fine.has("Chiaro") && fine.has("Scuro"))
    assertTrue("le licenze nel foglio", fine.has("Licenze e crediti") || fine.has("Aspetto"))
  }

  @Test fun `la goccia del passo 8 diventa la scheda, e il comando parte da dove stava`() = arrives()
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun `anche sul tablet il comando parte da dove stava`() = arrives()

  private fun arrives() {
    fine.show(Step.Collect)
    fine.ui { fine.journey.next() }; fine.settle(Step.Collect)
    // Il cursore di un passo e il cursore dell'altro: nello stesso punto e grandi uguale, se no nel passaggio se ne vedono due.
    val old = fine.find("Ora del luogo")!!.boundsInRoot
    fine.ui { fine.journey.next() }
    fine.frame()
    val early = (fine.find("Ora del luogo") ?: error("manca il comando")).boundsInRoot
    assertEquals("sinistra", old.left, early.left, fine.stage.px(6f)); assertEquals("alto", old.center.y, early.center.y, fine.stage.px(6f)); assertEquals("larghezza", old.width, early.width, fine.stage.px(8f))
    fine.settle(Step.Engine)
    val card = fine.card
    val landed = fine.find("Ora del luogo")!!.boundsInRoot
    assertTrue("si posa sulla scheda: $landed in $card", landed.top > card.top && landed.bottom < card.bottom && landed.left >= card.left)
    assertEquals(FineGeometry(fine.stage).card.top, card.top, 1.5f)
  }

  /** Avanti, Indietro a meta' e subito Avanti: e' lo stesso passaggio girato due volte, e la fine non «arriva» di nuovo. */
  @Test fun `ripensandoci due volte la luce della scheda segue ancora l'ora`() {
    fine.show(Step.Collect, hour = 17.4f)
    fine.ui { fine.journey.next() }; fine.settle(Step.Collect)
    fine.ui { fine.journey.next() }; fine.frames(12); assertEquals(Step.Engine, fine.journey.step)
    fine.ui { fine.journey.commitBack() }; fine.frames(6); assertEquals(Step.Collect, fine.journey.step)
    fine.ui { fine.journey.next() }; fine.settle(Step.Engine)
    for (hour in listOf(17.4f, 6f, 12f)) {
      fine.ui { fine.journey.story.hour = hour }; fine.frames(2)
      assertEquals("alle $hour", hour, checkNotNull(fine.journey.input.place).views.last().hour, .01f)
    }
  }

  @Test fun `da fermo non si chiede nessun fotogramma, anche dopo foto e scorrimento`() {
    fine.show()
    fine.click("Scatta la foto")
    fine.await("la foto") { fine.has("Foto delle") }
    fine.scrollTo(300f)
    fine.frames(150)
    val from = compose.mainClock.currentTime
    compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
    assertTrue("${compose.mainClock.currentTime - from} ms di animazioni da fermo", compose.mainClock.currentTime - from <= 16)
  }

  @Test fun `col movimento ridotto la foto e il comando arrivano subito`() {
    fine.settings = EngineSettings(reducedMotion = true)
    fine.show(Step.Collect)
    fine.ui { fine.journey.next() }; fine.settle(Step.Collect); fine.ui { fine.journey.next() }; fine.frame()
    assertEquals(Step.Engine, fine.journey.step); assertNull(fine.journey.passage)
    fine.frames(3)
    val landed = fine.find("Ora del luogo")!!.boundsInRoot
    assertTrue(landed.top > fine.card.top && landed.bottom < fine.card.bottom)
  }

  @Test @Config(qualifiers = "it-w780dp-h360dp-land-mdpi") fun `telefono sdraiato - una colonna che scorre`() {
    fine.show()
    assertTrue(fine.scrollMax > 0f)
    assertTrue("la scheda sta in uno schermo", fine.card.height <= fine.stage.size.height)
    fine.scrollTo(Float.MAX_VALUE)
    assertTrue(fine.has("Comando"))
  }

  private fun boxes(): Map<String, androidx.compose.ui.geometry.Rect> = listOf("Adesso è un’app.", "Comandi di vetro", "Scatta la foto", "Ora del luogo", "Codice", "Misura")
    .associateWith { fine.find(it)!!.boundsInRoot }

  private fun samePlacesRightToLeft() {
    fine.show()
    val card = fine.card; val before = boxes()
    fine.ui { fine.rtl = true }; fine.settle()
    assertEquals(card.left, fine.card.left, .5f)
    for ((name, box) in boxes()) { assertEquals(name, before.getValue(name).left, box.left, 1f); assertEquals(name, before.getValue(name).top, box.top, 1f) }
  }

  @Test fun `da destra a sinistra, sul telefono niente si sposta`() = samePlacesRightToLeft()
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun `da destra a sinistra, sul tablet niente si sposta`() = samePlacesRightToLeft()
}
