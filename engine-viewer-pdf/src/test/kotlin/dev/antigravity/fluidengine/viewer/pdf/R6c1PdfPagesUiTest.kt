package dev.antigravity.fluidengine.viewer.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/**
 * R6 · W1 (Opus), difetti 1, 2, 6 e 7 del PDF nel preset delle pagine, con le sorgenti finte di [PdfPagesPresetUiTest]
 * (PDFium sulla JVM non c'è). Telefono 411 dp, xxhdpi.
 *
 * - 1: dopo lo zoom, e dopo che la finestra cambia larghezza senza ricreazione (una rotazione con `configChanges`, la
 *   finestra divisa), la presa lunga seleziona la parola sotto il dito.
 * - 2: il menu «Copia | Seleziona tutto» resta intero nello schermo, almeno 8 dp dentro, come quello di «Leggi testo».
 * - 6: «Copia il testo» su un PDF lungo copia i primi 200.000 caratteri e lo dice; su uno scansito dice che non c'è testo.
 * - 7: mentre la colonna scorre, una pagina già in vista non si ricompone a ogni pagina che entra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c1PdfPagesUiTest {
  @get:Rule val compose = createComposeRule()

  @OptIn(InternalComposeTracingApi::class)
  @After fun stop() = Composer.setTracer(null)

  /** Tre pagine A4, [text] su una riga della prima, da [left] della pagina con un carattere ogni [step]. */
  private class OneLinePdf(private val text: String, private val left: Float, private val step: Float) : FluidPageSource, FluidPageText {
    override val count: Int get() = 3
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      if (index != 0) return FluidPageTextLayout.Empty
      val boxes = FloatArray(text.length * 4)
      for (i in text.indices) {
        val l = left + i * step
        boxes[i * 4] = l; boxes[i * 4 + 1] = 0.15f; boxes[i * 4 + 2] = l + step * 0.9f; boxes[i * 4 + 3] = 0.19f
      }
      return FluidPageTextLayout(text, boxes)
    }
  }

  /** Dieci pagine da 30.000 caratteri ciascuna: 300.000 in tutto, oltre il tetto di «Copia il testo». */
  private class LongPdf : FluidPageSource, FluidPageText {
    override val count: Int get() = 10
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      val text = page(index)
      return FluidPageTextLayout(text, FloatArray(text.length * 4))
    }

    companion object {
      fun page(index: Int): String {
        val raw = ("Pagina${index + 1} " + "parola ".repeat(5_000)).substring(0, 30_000)
        return if (raw.last() == ' ') raw.dropLast(1) + "x" else raw
      }
    }
  }

  /** Un PDF scansito: le pagine ci sono, il testo no. */
  private class ScannedPdf : FluidPageSource, FluidPageText {
    override val count: Int get() = 3
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
    override suspend fun pageText(index: Int): FluidPageTextLayout = FluidPageTextLayout.Empty
  }

  /** Ottanta pagine basse e larghe (una striscia): in vista ce ne stanno una ventina, come un PDF ridotto a miniature. */
  private open class Strips : FluidPageSource {
    val measured = java.util.Collections.synchronizedSet(LinkedHashSet<Int>())
    override val count: Int get() = 80
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int): IntSize {
      measured += index
      return IntSize(595, 50)
    }
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
  }

  /** Le stesse strisce col testo vero (il PDF di engine-viewer-pdf): le pagine ricevono le capacità del documento. */
  private class StripsWithText : Strips(), FluidPageText {
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      val text = "Riga ${index + 1}"
      val boxes = FloatArray(text.length * 4)
      for (i in text.indices) {
        boxes[i * 4] = 0.1f + i * 0.03f; boxes[i * 4 + 1] = 0.3f; boxes[i * 4 + 2] = 0.12f + i * 0.03f; boxes[i * 4 + 3] = 0.7f
      }
      return FluidPageTextLayout(text, boxes)
    }
  }

  /** Conta le volte che il corpo di `ViewerPage` (FluidPagesPreset.kt) gira davvero: le ricomposizioni saltate no. */
  @OptIn(InternalComposeTracingApi::class)
  private class PageTracer : CompositionTracer {
    var pages = 0
    override fun isTraceInProgress(): Boolean = true
    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
      if (info.startsWith("dev.antigravity.fluidengine.ui.fluid.viewer.ViewerPage (")) pages++
    }
    override fun traceEventEnd() = Unit
  }

  private var viewerWidth by mutableStateOf(411.dp)

  private fun show(content: FluidViewerContent, notifications: Boolean = false) {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidNotificationHostState()
        CompositionLocalProvider(
          LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) {} },
          LocalFluidNotificationHostState provides host.takeIf { notifications },
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().width(viewerWidth)) {
              FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo("relazione.pdf", "application/pdf", 4218)) }) {
                FluidFileViewer(count = 1, onBack = {}, content = { content }, modifier = Modifier.fillMaxSize())
              }
            }
            if (notifications) FluidNotificationHost(state = host, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    advance(1500)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(80) {
      if (condition()) return
      advance(100)
      Thread.sleep(5)
    }
    assertTrue("non arriva: $what", condition())
  }

  private fun texts(text: String) = compose.onAllNodesWithText(text, substring = false).fetchSemanticsNodes()
  private fun described(description: String) = compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes()

  private fun textNode(text: String) = SemanticsMatcher("il testo della pagina") { n ->
    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
  }

  private fun clipboard() = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
  private fun copied(): String? = clipboard().primaryClip?.getItemAt(0)?.text?.toString()

  private fun click(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun rootWidth(): Int = compose.onRoot().fetchSemanticsNode().size.width

  private fun menuItem(label: String) = texts(label).firstOrNull {
    SemanticsActions.OnClick in it.config && it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == label
  }

  /** Il menu della selezione sta intero nello schermo, almeno 8 dp dentro i due bordi (tutte le sue voci). */
  private fun assertMenuInside(what: String) {
    val margin = (8 * 3) - 1 // 8 dp a xxhdpi, meno un pixel di arrotondamento
    val root = rootWidth()
    val items = listOfNotNull(menuItem("Copia"), menuItem("Seleziona tutto"), menuItem("Condividi"))
    assertTrue("$what: le voci del menu (${items.size})", items.size >= 2)
    val left = items.minOf { it.positionInRoot.x }
    val right = items.maxOf { it.positionInRoot.x + it.size.width }
    println("R6C1 $what: schermo $root px, menu $left..$right px")
    assertTrue("$what: il menu esce a sinistra ($left px)", left >= margin)
    assertTrue("$what: il menu esce a destra ($right px su $root)", right <= root - margin)
  }

  private fun zoomIn() {
    val zoomable = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
      .firstOrNull { n -> n.config[SemanticsActions.CustomActions].any { it.label == "Ingrandisci" } }
    val action = zoomable?.config?.get(SemanticsActions.CustomActions)?.first { it.label == "Ingrandisci" }
    assertTrue("«Ingrandisci» per TalkBack", action != null)
    compose.runOnUiThread { action!!.action() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private fun zoomState(): String? = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }.firstOrNull { it.startsWith("Zoom") }

  /**
   * La presa lunga nel punto ([fx], [fy]) della pagina che dice [phrase], in coordinate della finestra. Non con le misure
   * di `performTouchInput` sul nodo: quelle sono della parte del nodo che si vede, e una pagina ingrandita esce dallo
   * schermo (a 400% il 21% della parte visibile non è la «a» di «gatto», è il bianco sopra la riga).
   */
  private fun longPressOnPage(phrase: String, fx: Float, fy: Float) {
    val node = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first()
    val at = node.positionInRoot + Offset(node.size.width * fx, node.size.height * fy)
    println("R6C1 presa lunga a $at (pagina ${node.size}, in ${node.positionInRoot})")
    compose.onRoot().performTouchInput { longClick(at) }
    advance(900)
  }

  /**
   * Un tocco breve sulla pagina, come chi la tocca prima di ingrandirla (le barre, o il pizzico stesso, che passa dallo
   * strato del testo): il gesto dello strato parte al primo tocco e da lì tiene le misure che aveva. Senza questo tocco
   * il gesto partirebbe solo alla presa lunga, già con le misure nuove, e il difetto non si vedrebbe. Poi più del doppio
   * tocco del visore.
   */
  private fun tapOnPage(phrase: String) {
    val node = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first()
    val at = node.positionInRoot + Offset(node.size.width * 0.5f, node.size.height * 0.5f)
    compose.onRoot().performTouchInput { click(at) }
    advance(1000)
  }

  /** La pagina a 400% con «Il gatto dorme sul divano.» in alto a sinistra: «gatto» si vede, il resto della riga no. */
  private fun zoomedCat(): String {
    val phrase = "Il gatto dorme sul divano."
    show(FluidViewerContent.Pages(OneLinePdf(phrase, 0.1f, 0.025f)))
    waitFor("il testo") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    val before = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first().size
    tapOnPage(phrase)
    repeat(2) { zoomIn() }
    assertEquals("Zoom 400%", zoomState())
    waitFor("lo strato del testo ingrandito") {
      compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().firstOrNull()?.size?.width?.let { it > before.width * 3 } == true
    }
    return phrase
  }

  @Test fun `dopo lo zoom la presa lunga seleziona la parola sotto il dito`() {
    val phrase = zoomedCat()
    clipboard().setPrimaryClip(ClipData.newPlainText("", "vuoto"))
    // La «a» di «gatto» (carattere 4): a 400% è in vista, a 979 px da sinistra.
    longPressOnPage(phrase, 0.1f + 4 * 0.025f + 0.011f, 0.17f)
    waitFor("il menu della selezione dopo lo zoom") { menuItem("Copia") != null }
    click(menuItem("Copia")!!)
    assertEquals("dopo lo zoom la presa lunga su «gatto» copia «gatto»", "gatto", copied())
  }

  @Test fun `dopo lo zoom il menu della selezione resta intero nello schermo`() {
    val phrase = zoomedCat()
    longPressOnPage(phrase, 0.1f + 4 * 0.025f + 0.011f, 0.17f)
    waitFor("il menu della selezione dopo lo zoom") { menuItem("Copia") != null }
    // Il centro di «gatto» a 400% cade verso il bordo destro del telefono: il menu si sposta e resta dentro lo schermo.
    assertMenuInside("a 400%")
  }

  @Test fun `quando la finestra cambia larghezza senza ricreazione la presa lunga seleziona la parola sotto il dito`() {
    val phrase = "Il gatto dorme sul divano."
    show(FluidViewerContent.Pages(OneLinePdf(phrase, 0.1f, 0.025f)))
    waitFor("il testo") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    val wide = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first().size
    tapOnPage(phrase)
    // Come una rotazione in un'app con `configChanges` o la finestra divisa: la stessa composizione, un'altra larghezza.
    viewerWidth = 300.dp
    Snapshot.sendApplyNotifications()
    advance(900)
    waitFor("lo strato del testo più stretto") {
      compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().firstOrNull()?.size?.width?.let { it < wide.width } == true
    }
    clipboard().setPrimaryClip(ClipData.newPlainText("", "vuoto"))
    longPressOnPage(phrase, 0.1f + 4 * 0.025f + 0.011f, 0.17f)
    waitFor("il menu della selezione nella finestra più stretta") { menuItem("Copia") != null }
    click(menuItem("Copia")!!)
    assertEquals("nella finestra più stretta la presa lunga su «gatto» copia «gatto»", "gatto", copied())
  }

  // --- Difetto 2 ----------------------------------------------------------------------------------------------------

  @Test fun `il menu della selezione vicino al bordo destro resta intero nello schermo`() {
    val phrase = "Totale da pagare entro il mese"
    show(FluidViewerContent.Pages(OneLinePdf(phrase, 0.40f, 0.019f)))
    waitFor("il testo") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    // «mese», l'ultima parola della riga (caratteri 26..29), vicino al bordo destro della pagina.
    longPressOnPage(phrase, 0.40f + 27 * 0.019f + 0.008f, 0.17f)
    waitFor("il menu") { menuItem("Seleziona tutto") != null }
    assertMenuInside("«mese» in fondo alla riga")
    click(menuItem("Copia")!!)
    assertEquals("mese", copied())
  }

  // --- Scelta di Alessio del 30/11: la selezione del PDF è quella di «Leggi testo» -----------------------------------

  private fun nodesWithTag(tag: String) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag),
    useUnmergedTree = true).fetchSemanticsNodes()

  private fun describedUnmerged(description: String) = compose.onAllNodes(SemanticsMatcher("descritto «$description»") { n ->
    n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
  }, useUnmergedTree = true).fetchSemanticsNodes()

  @Test fun `nel PDF la selezione e' quella di Leggi testo - il menu di vetro con Condividi e niente maniglie di prima`() {
    val phrase = "Il gatto dorme sul divano."
    show(FluidViewerContent.Pages(OneLinePdf(phrase, 0.1f, 0.025f)))
    waitFor("il testo") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    longPressOnPage(phrase, 0.1f + 4 * 0.025f + 0.011f, 0.17f)
    waitFor("il menu della selezione") { menuItem("Copia") != null }
    // Il menu comune di engine-ui (quello di «Leggi testo»), con il suo tag di serie: la capsula di vetro.
    assertTrue("il menu di vetro di «Leggi testo» (tag «fluid:selezione:menu»)", nodesWithTag("fluid:selezione:menu").isNotEmpty())
    assertTrue("«Condividi» nel menu", menuItem("Condividi") != null)
    // Le maniglie di prima erano due nodi col nome per TalkBack; quelle di iOS di «Leggi testo» sono disegnate.
    assertTrue("niente maniglie di prima", describedUnmerged("Inizio della selezione").isEmpty() && describedUnmerged("Fine della selezione").isEmpty())
    // «Condividi» passa il testo scelto alle altre app, come in «Leggi testo».
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    while (shadowOf(app).nextStartedActivity != null) Unit
    click(menuItem("Condividi")!!)
    val chooser = shadowOf(app).nextStartedActivity
    assertEquals(android.content.Intent.ACTION_CHOOSER, chooser?.action)
    @Suppress("DEPRECATION")
    val send = chooser?.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)
    assertEquals(android.content.Intent.ACTION_SEND, send?.action)
    assertEquals("gatto", send?.getStringExtra(android.content.Intent.EXTRA_TEXT))
  }

  @Test fun `nel PDF la maniglia a sbarra della fine allarga la selezione`() {
    val phrase = "Il gatto dorme sul divano."
    show(FluidViewerContent.Pages(OneLinePdf(phrase, 0.1f, 0.025f)))
    waitFor("il testo") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    longPressOnPage(phrase, 0.1f + 4 * 0.025f + 0.011f, 0.17f)
    waitFor("il menu della selezione") { menuItem("Copia") != null }
    advance(1000)
    // La maniglia della fine di iOS: la sbarra lungo il lato destro di «gatto» (carattere 7, che finisce a 0,2975 della
    // pagina), presa a metà riga. Il dito la porta sulla «e» di «dorme» (carattere 13).
    val node = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first()
    val from = node.positionInRoot + Offset(node.size.width * (0.1f + 7 * 0.025f + 0.025f * 0.9f), node.size.height * 0.17f)
    val to = node.positionInRoot + Offset(node.size.width * (0.1f + 13 * 0.025f + 0.011f), node.size.height * 0.17f)
    compose.onRoot().performTouchInput {
      down(from)
      for (i in 1..10) moveTo(from + (to - from) * (i / 10f))
      up()
    }
    advance(900)
    waitFor("il menu dopo la maniglia") { menuItem("Copia") != null }
    click(menuItem("Copia")!!)
    assertEquals("la maniglia della fine porta la selezione a «gatto dorme»", "gatto dorme", copied())
  }

  // --- Difetto 6 ----------------------------------------------------------------------------------------------------

  private fun copyAllText() {
    waitFor("«•••»") { described("Altro").any { SemanticsActions.OnClick in it.config } }
    click(described("Altro").first { SemanticsActions.OnClick in it.config })
    waitFor("«Copia il testo» nel menu") { texts("Copia il testo").any { SemanticsActions.OnClick in it.config } }
    click(texts("Copia il testo").first { SemanticsActions.OnClick in it.config })
    advance(900)
  }

  @Test fun `copia il testo di un PDF lungo copia i primi 200000 caratteri e lo dice`() {
    show(FluidViewerContent.Pages(LongPdf()))
    clipboard().setPrimaryClip(ClipData.newPlainText("", "vuoto"))
    copyAllText()
    val expected = (0 until 10).joinToString("\n\n") { LongPdf.page(it) }.take(200_000)
    val got = copied()
    println("R6C1 copia lunga: ${got?.length} caratteri, avviso «${ShadowToast.getTextOfLatestToast()}»")
    assertEquals("i primi 200.000 caratteri negli appunti", 200_000, got?.length)
    assertTrue("dall'inizio del documento", got == expected)
    assertEquals("la frase per la persona (senza la notifica dell'app: il Toast)",
      "Il testo è troppo lungo: copiato fino a pagina 7 di 10.", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `copia il testo di un PDF scansito dice che non c'e' testo da copiare`() {
    show(FluidViewerContent.Pages(ScannedPdf()), notifications = true)
    clipboard().setPrimaryClip(ClipData.newPlainText("", "vuoto"))
    copyAllText()
    waitFor("la notifica «Questo documento non ha testo da copiare.»") {
      compose.onAllNodes(hasText("Questo documento non ha testo da copiare."), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals("gli appunti restano com'erano", "vuoto", copied())
  }

  // --- Difetto 7 ----------------------------------------------------------------------------------------------------

  @OptIn(InternalComposeTracingApi::class)
  private fun pageCompositionsWhileScrolling(source: Strips): Pair<Int, Int> {
    show(FluidViewerContent.Pages(source))
    advance(600)
    val list = SemanticsMatcher("la colonna delle pagine") { n ->
      n.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Zoom") == true
    }
    val step = 22f * 3f
    compose.onAllNodes(list)[0].performTouchInput { down(Offset(width / 2f, height * 0.75f)) }
    // Oltre la soglia del trascinamento e dentro lo scorrimento (le pagine passano all'anteprima): poi si conta.
    repeat(4) {
      compose.onAllNodes(list)[0].performTouchInput { moveBy(Offset(0f, -step)) }
      advance(48)
    }
    val tracer = PageTracer()
    Composer.setTracer(tracer)
    source.measured.clear()
    repeat(24) {
      compose.onAllNodes(list)[0].performTouchInput { moveBy(Offset(0f, -step)) }
      advance(48)
    }
    val pages = tracer.pages
    val entered = source.measured.size
    Composer.setTracer(null)
    compose.onAllNodes(list)[0].performTouchInput { up() }
    advance(600)
    return pages to entered
  }

  @Test fun `scorrendo le pagine gia' in vista non si ricompongono a ogni pagina che entra`() {
    val (pages, entered) = pageCompositionsWhileScrolling(Strips())
    println("R6C1 scorrimento senza testo: $pages composizioni di ViewerPage, $entered pagine entrate")
    assertTrue("lo scorrimento fa entrare pagine nuove ($entered)", entered >= 8)
    // Ogni pagina che entra si compone, riceve la misura e la resa, diventa «in vista»: qualche volta a testa. Una
    // ventina di pagine in vista ricomposte a ogni pagina che entra sarebbero più di 20 a testa.
    assertTrue("$pages composizioni di ViewerPage per $entered pagine entrate", pages <= 6 * entered + 12)
  }

  @Test fun `scorrendo un PDF col testo le pagine gia' in vista non si ricompongono a ogni pagina che entra`() {
    val (pages, entered) = pageCompositionsWhileScrolling(StripsWithText())
    println("R6C1 scorrimento col testo: $pages composizioni di ViewerPage, $entered pagine entrate")
    assertTrue("lo scorrimento fa entrare pagine nuove ($entered)", entered >= 8)
    assertTrue("$pages composizioni di ViewerPage per $entered pagine entrate", pages <= 6 * entered + 12)
  }
}
