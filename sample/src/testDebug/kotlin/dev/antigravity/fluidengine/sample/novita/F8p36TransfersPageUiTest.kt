package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHost
import dev.antigravity.fluidengine.ui.fluid.activity.toLiveUpdate
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteSweep
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferActivity
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferFailureAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferLabels
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.fluid.transfer.LocalFluidTransferLabels
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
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
 * F8.36 · E-14 di Pampa Archive nella pagina vera, al formato telefono (411 dp) e col **testo al 200%**: le righe delle
 * operazioni nuove, dell'operazione dell'app, delle attese dell'app, del conflitto e dell'esito da controllare restano nella
 * loro colonna (R6-C1 non si disfa), TalkBack legge il nome pieno e la frase d'attesa, «Scegli» e «Controlla» aprono il
 * foglio dell'app, e la pillola (con la notifica viva che la specchia) dice l'operazione e l'attesa.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi", fontScale = 2.0f)
class F8p36TransfersPageUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private class Controls : FluidTransferControls {
    val calls = ArrayList<String>()
    override fun pause(id: String) { calls += "pause:$id" }
    override fun resume(id: String) { calls += "resume:$id" }
    override fun retry(id: String) { calls += "retry:$id" }
    override fun force(id: String) { calls += "force:$id" }
    override fun cancel(id: String) { calls += "cancel:$id" }
    override fun clearFinished() { calls += "clear" }
  }

  private val labels = FluidTransferLabels(operations = listOf(F8p36Shred))
  private val all = f8p36Items()

  @Test fun `al 200 per cento ogni riga resta nella sua colonna`() {
    val chunks = all.chunked(2)
    var chunk by mutableStateOf(0)
    host { FluidTransfersPage(chunks[chunk], Controls()) }
    val failures = ArrayList<String>()
    for (index in chunks.indices) {
      chunk = index
      advance(1500)
      val image = capture()
      for (item in chunks[index]) {
        val row = bounds(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, FluidTransferTags.row(item.id)))
        val column = bounds(SemanticsMatcher("la colonna di ${item.id}") { n ->
          n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith(item.title + ",") }
        })
        val background = image.getPixel((column.right + 2f).toInt(), (row.top + 3f).toInt())
        val button = compose.onAllNodes(hasTestTag(FluidTransferTags.action(item.id)), useUnmergedTree = true)
          .fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        val outside = if (button != null) {
          ink(image, Rect(column.right + 1f, column.top, button.left - 1f, column.bottom), background) +
            ink(image, Rect(button.right + 1f, column.top, row.right - 1f, column.bottom), background)
        } else {
          ink(image, Rect(column.right + 1f, column.top, row.right - 1f, column.bottom), background)
        }
        println("F8p36 riga ${item.id}: colonna ${column.left.toInt()}..${column.right.toInt()} px, " +
          "tasto ${button?.let { "${it.left.toInt()}..${it.right.toInt()}" } ?: "-"}, inchiostro fuori colonna $outside px")
        if (outside > 0) failures += "${item.id} ($outside px)"
        assertTrue("${item.id}: la riga sta nello schermo", row.right <= view.width + 0.5f)
      }
    }
    assertTrue("il testo esce dalla colonna col testo al 200%: $failures", failures.isEmpty())
  }

  @Test fun `TalkBack legge il nome pieno, la frase d'attesa e il plurale dell'app`() {
    var chunk by mutableStateOf(listOf<FluidTransferItem>())
    host { FluidTransfersPage(chunk, Controls()) }
    fun spoken(id: String): String {
      chunk = listOf(all.single { it.id == id })
      advance(600)
      return text(FluidTransferTags.row(id))
    }
    val trash = spoken("cestino")
    assertTrue(trash, trash.startsWith("Foto 2025, Eliminazione nel cestino, Eliminazione · 25%, 30 di 120 file"))
    val nas = spoken("nas")
    assertTrue(nas, "Non sei a casa" in nas)
    val usb = spoken("chiavetta")
    assertTrue(usb, "Chiavetta scollegata" in usb)
    val shred = spoken("distruggi")
    assertTrue(shred, shred.startsWith("Vecchi estratti conto, Distruzione sicura, Distrutti per sempre"))
    val review = spoken("controlla")
    assertTrue(review, "Da controllare" in review && "Il NAS non ha confermato" in review)
  }

  @Test fun `Controlla è un pulsante con un proprio bersaglio`() {
    val item = all.single { it.id == "controlla" }
    val opened = ArrayList<String>()
    host { FluidTransfersPage(listOf(item), Controls(), onOpen = { opened += it.id }) }
    val button = compose.onNode(hasText("Controlla") and hasClickAction())
    val minimumPx = 48 * view.resources.displayMetrics.density
    assertTrue(button.fetchSemanticsNode().boundsInRoot.height >= minimumPx)
    button.performClick()
    assertEquals(listOf(item.id), opened)
  }

  @Test
  @Config(qualifiers = "it-rIT-w900dp-h800dp-mdpi", fontScale = 1f)
  fun `la pillola lascia il titolo Trasferimenti nella barra`() {
    val item = all.single { it.id == "controlla" }
    val activities = FluidActivityHostState()
    host {
      FluidActivityHost(activities) {
        FluidTransferActivity(activities, FluidTransferOverview(listOf(item)), Controls())
        FluidPageHost(stack = listOf("trasferimenti"), onBack = {}) {
          FluidTransfersPage(List(20) { item.copy(id = "review-$it") }, Controls(), onBack = {})
        }
      }
    }
    advance(900)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
    advance(900)
    val pill = compose.onNode(hasContentDescription(item.title) and hasClickAction()).fetchSemanticsNode().boundsInRoot
    val titles = compose.onAllNodes(hasText("Trasferimenti"), useUnmergedTree = true)
      .fetchSemanticsNodes().map { it.boundsInRoot }
    // La copia grande può ancora avere dei limiti ritagliati dentro la barra mentre si aggancia.
    val docked = titles.firstOrNull { it.width > 0f && it.height > 0f && it.center.y in pill.top..pill.bottom && !it.overlaps(pill) }
    assertTrue("la pillola è a fine barra: $pill", pill.left > view.width / 2f)
    assertTrue("il titolo è nella barra fuori dalla pillola: $titles, $pill", docked != null)
  }

  @Test fun `Scegli e Controlla aprono il foglio dell'app, anche da TalkBack`() {
    val controls = Controls()
    val opened = ArrayList<String>()
    host {
      FluidTransfersPage(all.filter { it.id == "conflitto" || it.id == "controlla" }, controls, onOpen = { opened += it.id })
    }
    advance(800)
    assertEquals(listOf("Scegli", "Annulla"), talkBack("conflitto"))
    assertEquals(emptyList<String>(), talkBack("controlla"))
    tap(FluidTransferTags.action("conflitto"))
    tap(FluidTransferTags.action("controlla"))
    assertEquals(listOf("conflitto", "controlla"), opened)
    // L'azione di TalkBack fa lo stesso, e non c'è un «Apri» doppione.
    node(FluidTransferTags.row("conflitto")).let { row ->
      val actions = ArrayList<androidx.compose.ui.semantics.CustomAccessibilityAction>()
      fun walk(n: SemanticsNode) {
        n.config.getOrNull(SemanticsActions.CustomActions)?.let(actions::addAll)
        n.children.forEach(::walk)
      }
      walk(row)
      compose.runOnUiThread { actions.first { it.label == "Scegli" }.action() }
    }
    assertEquals(listOf("conflitto", "controlla", "conflitto"), opened)
    assertTrue("nessun comando della coda", controls.calls.isEmpty())
  }

  @Test fun `non riuscito apre il dettaglio se richiesto e riprova dal suo tasto`() {
    val item = all.first().copy(state = FluidTransferState.Failed)
    val controls = Controls()
    val opened = ArrayList<String>()
    var openFailed by mutableStateOf(false)
    host {
      if (openFailed) {
        FluidTransfersPage(listOf(item), controls, openFailed = true) { opened += it.id }
      } else {
        FluidTransfersPage(listOf(item), controls) { opened += it.id }
      }
    }
    advance(800)
    val row = FluidTransferTags.row(item.id)
    assertEquals(listOf("Riprova"), talkBack(item.id))
    tap(row)
    assertTrue(opened.isEmpty())

    openFailed = true
    advance(800)
    assertEquals(listOf("Riprova", "Apri"), talkBack(item.id))
    tap(row)
    assertEquals(listOf(item.id), opened)
    tap(FluidTransferTags.action(item.id))
    assertEquals(listOf("retry:${item.id}"), controls.calls)
    assertEquals(listOf(item.id), opened)
  }

  @Test fun `il tasto dichiarato dall'app e Riprova invocano comandi distinti`() {
    val item = all.first().copy(state = FluidTransferState.Failed)
    val controls = Controls()
    val access = ArrayList<String>()
    val opened = ArrayList<String>()
    host {
      FluidTransfersPage(
        listOf(item), controls,
        failureAction = { failed -> FluidTransferFailureAction("Dai l’accesso") { access += failed.id } },
        openFailed = true,
        onOpen = { opened += it.id },
      )
    }
    val button = compose.onAllNodes(hasText("Dai l’accesso"), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("il pulsante visibile nella riga non riuscita", 1, button.size)
    tapAt(button.single().boundsInRoot)
    assertEquals(listOf(item.id), access)
    assertEquals(emptyList<String>(), controls.calls)
    assertEquals(emptyList<String>(), opened)

    tap(FluidTransferTags.action(item.id))
    val row = node(FluidTransferTags.row(item.id)).boundsInRoot
    tapAt(Rect(row.left, row.top, row.left + row.width / 5f, row.bottom))
    assertEquals(listOf("retry:${item.id}"), controls.calls)
    assertEquals(listOf(item.id), opened)
    assertEquals(listOf(item.id), access)
  }

  @Test fun `TalkBack offre e attiva una sola volta l'azione dell'app`() {
    val item = all.first().copy(state = FluidTransferState.Failed)
    val access = ArrayList<String>()
    host {
      FluidTransfersPage(listOf(item), Controls(), failureAction = { failed ->
        FluidTransferFailureAction("Dai l’accesso") { access += failed.id }
      })
    }
    assertEquals(listOf("Riprova", "Dai l’accesso"), talkBack(item.id))
    val actions = node(FluidTransferTags.row(item.id)).children
      .flatMap { it.config.getOrNull(SemanticsActions.CustomActions).orEmpty() }
    val action = actions.single { it.label == "Dai l’accesso" }
    compose.runOnUiThread { assertTrue(action.action()) }
    assertEquals(listOf(item.id), access)
    assertTrue(compose.onAllNodes(hasText("Dai l’accesso")).fetchSemanticsNodes().isEmpty())
  }

  @Test fun `al 200 percento le azioni vanno a capo e le etichette restano intere`() {
    val item = all.first().copy(state = FluidTransferState.Failed)
    val label = "Dai l’accesso alla cartella di origine"
    host {
      FluidTransfersPage(listOf(item), Controls(), failureAction = { FluidTransferFailureAction(label) {} })
    }
    fun textNode(text: String): SemanticsNode {
      val nodes = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()
      assertEquals("etichetta visibile: $text", 1, nodes.size)
      val node = nodes.single()
      val layouts = ArrayList<TextLayoutResult>()
      compose.runOnUiThread { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts) }
      val layout = layouts.single()
      val lastLine = layout.lineCount - 1
      assertTrue("etichetta vuota: $text", lastLine >= 0)
      assertEquals("le righe contengono tutto il testo di «$text»", text.length, layout.getLineEnd(lastLine))
      // I bordi delle righe misurano il testo disegnato. Il paragrafo può essere più largo per l'arrotondamento.
      val bounds = node.boundsInRoot
      for (line in 0..lastLine) {
        val left = layout.getLineLeft(line)
        val right = layout.getLineRight(line)
        val bottom = layout.getLineBottom(line)
        assertTrue("«$text» riga ${line + 1} ai bordi $left..$right, $bottom nel riquadro $bounds",
          !layout.isLineEllipsized(line) && left >= -1f && right <= bounds.width + 1f && bottom <= bounds.height + 1f)
      }
      println("F8.121 «$text» al 200%: ${layout.lineCount} righe nel riquadro ${bounds.width} × ${bounds.height} px, " +
        "hasVisualOverflow=${layout.hasVisualOverflow}")
      return node
    }
    val grant = textNode(label).boundsInRoot
    val retry = textNode("Riprova").boundsInRoot
    val row = node(FluidTransferTags.row(item.id)).boundsInRoot
    assertTrue("i due tasti sono sulla stessa linea", retry.bottom < grant.top)
    assertTrue("l'azione esce dalla riga", grant.left >= row.left && grant.right <= row.right && grant.bottom <= row.bottom)
  }

  @Test fun `senza azione la riga resta uguale e il resolver riguarda solo i falliti`() {
    val failed = all.first().copy(state = FluidTransferState.Failed)
    val completed = failed.copy(id = "completato", state = FluidTransferState.Completed)
    val controls = Controls()
    val resolved = mutableSetOf<String>()
    var useResolver by mutableStateOf(false)
    val items = listOf(failed, completed)
    host {
      if (useResolver) {
        FluidTransfersPage(items, controls, failureAction = {
          resolved += it.id
          if (it.id == completed.id) FluidTransferFailureAction("Azione fuori posto") {} else null
        })
      } else {
        FluidTransfersPage(items, controls)
      }
    }
    val row = FluidTransferTags.row(failed.id)
    val retry = FluidTransferTags.action(failed.id)
    val oldRow = node(row).boundsInRoot
    val oldButton = node(retry).boundsInRoot
    val oldSpeech = text(row)

    useResolver = true
    advance(600)
    assertEquals(oldRow, node(row).boundsInRoot)
    assertEquals(oldButton, node(retry).boundsInRoot)
    assertEquals(oldSpeech, text(row))
    assertEquals(listOf("Riprova"), talkBack(failed.id))
    assertTrue(talkBack(completed.id).isEmpty())
    assertEquals(setOf(failed.id), resolved)
    tap(retry)
    assertEquals(listOf("retry:${failed.id}"), controls.calls)
  }

  @Test fun `la pillola e la notifica che la specchia dicono l'operazione e l'attesa`() {
    val activities = FluidActivityHostState()
    var overview by mutableStateOf(FluidTransferOverview(listOf(all.single { it.id == "cestino" })))
    host { FluidTransferActivity(activities, overview, Controls()) }
    advance(300)
    var shown = activities.current!!
    assertSame(FluidIcons.Delete, shown.icon)
    assertEquals("Foto 2025", shown.title)
    assertEquals("Eliminazione in corso", shown.detail)
    assertEquals("Eliminazione in corso", shown.toLiveUpdate().text)

    overview = FluidTransferOverview(listOf(all.single { it.id == "nas" }))
    advance(300)
    shown = activities.current!!
    assertEquals("Non sei a casa", shown.detail)
    assertEquals("Non sei a casa", shown.toLiveUpdate().text)

    overview = FluidTransferOverview(listOf(all.single { it.id == "distruggi" }.copy(
      state = dev.antigravity.fluidengine.foundation.transfer.FluidTransferState.Running, finishedAtMillis = null)))
    advance(300)
    shown = activities.current!!
    assertSame("l'icona dell'operazione dell'app", FluidIcons.DeleteSweep, shown.icon)
    assertEquals("Distruzione in corso", shown.detail)

    overview = FluidTransferOverview(listOf(all.single { it.id == "conflitto" }))
    advance(300)
    shown = activities.current!!
    assertEquals("Serve una scelta", shown.detail)
    assertTrue("un conflitto non offre «Riprendi»: ${shown.actions.map { it.label }}", shown.actions.none { it.label == "Riprendi" })
  }

  private fun host(content: @androidx.compose.runtime.Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modal = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modal, LocalFluidTransferLabels provides labels) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = modal, backdrop = null)
          }
        }
      }
    }
    advance(300)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun node(tag: String): SemanticsNode = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()

  private fun bounds(matcher: SemanticsMatcher): Rect =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

  /** Le parole sotto [tag], testi e descrizioni. */
  private fun text(tag: String): String {
    val texts = ArrayList<String>()
    fun walk(n: SemanticsNode) {
      n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts += it.text }
      n.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { texts += it }
      n.children.forEach(::walk)
    }
    walk(node(tag))
    return texts.joinToString(" ")
  }

  /** Le azioni di TalkBack della riga [id]. */
  private fun talkBack(id: String): List<String> {
    val actions = ArrayList<String>()
    fun walk(n: SemanticsNode) {
      n.config.getOrNull(SemanticsActions.CustomActions)?.forEach { actions += it.label }
      n.children.forEach(::walk)
    }
    walk(node(FluidTransferTags.row(id)))
    return actions
  }

  private fun tap(tag: String) {
    tapAt(node(tag).boundsInRoot)
  }

  private fun tapAt(bounds: Rect) {
    val finger = MaterialFinger(view)
    val at = bounds.center
    finger.down(at)
    advance(80)
    finger.up(at)
    advance(500)
  }

  /** La finestra disegnata su una tela (come le catture della review R6). */
  private fun capture(): Bitmap {
    val root = view.rootView
    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    compose.runOnUiThread { root.draw(Canvas(bitmap)) }
    return bitmap
  }

  /** I pixel di [area] che non sono il fondo [background] (l'inchiostro di un testo). */
  private fun ink(bitmap: Bitmap, area: Rect, background: Int): Int {
    var count = 0
    val l = area.left.toInt().coerceAtLeast(0)
    val r = area.right.toInt().coerceAtMost(bitmap.width)
    val t = area.top.toInt().coerceAtLeast(0)
    val b = area.bottom.toInt().coerceAtMost(bitmap.height)
    for (y in t until b) for (x in l until r) {
      val c = bitmap.getPixel(x, y)
      val d = maxOf(abs(Color.red(c) - Color.red(background)), abs(Color.green(c) - Color.green(background)),
        abs(Color.blue(c) - Color.blue(background)))
      if (d > 48) count++
    }
    return count
  }
}
