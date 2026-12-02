@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.FluidGelPose
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.fluidGelPose
import dev.antigravity.fluidengine.ui.fluid.gelPose
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.findRootCoordinates
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareActions
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.ViewerSheet
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * F8.27 · Il visore in un foglio, col dito vero (eventi di tocco sulla vista, come sul tablet) e il vetro vero (verdetti
 * degli shader accettati: il gel del tasto premuto c'è solo così).
 *
 * - Il foglio è il modo di serie per aprire un file: la X in alto a sinistra, condividi in alto a destra, «i» in basso;
 *   niente indietro; il foglio sale fin sotto la barra di stato.
 * - La X chiude, e l'app lo sa a uscita finita.
 * - I gesti non si pestano: il dito in giù su una foto a 1× chiude, su una foto ingrandita la sposta, col pannello info
 *   aperto non chiude; il dito in su apre il pannello; di lato si sfoglia; un testo scorso non chiude, in cima sì.
 * - Condividi apre il foglio di condivisione dentro il foglio, con «Apri nell'app predefinita», che manda `ACTION_VIEW`
 *   quando un'altra app apre il file (F8.30: mai questa app, mai un intent a vuoto).
 * - La sovrapposizione di prima resta per chi la chiede.
 * - **I tasti agli angoli** (la richiesta di Alessio del 28/11): la X, condividi e «i», tenuti premuti e tirati verso
 *   l'angolo e fuori dallo schermo, restano interi dentro il foglio e dentro i suoi angoli arrotondati; senza il
 *   contenimento il gel sarebbe uscito (il riquadro «senza» lo dice, ed è la prova rossa).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p27ViewerSheetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidShareFiles.overrideUrisForTesting(null)
  }

  private fun show(form: FluidViewerPresentation = FluidViewerPresentation.Sheet) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            F8p27AttachmentsScene(onBack = {}, initialForm = form)
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(400) {
      if (condition()) return
      advance(32)
      Thread.sleep(2)
    }
    throw AssertionError("non è successo: $what")
  }

  // R5 (Opus 9 di `review/R5/w2`): il foglio si chiama col nome del file; «File» resta per un file senza informazioni.
  private val sheetPane = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in
      setOf("File") + F8p27Files.attachments.map { file -> file.name.substringBeforeLast('.') }
  }
  private fun pane(title: String) = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
  private fun sheetOpen() = nodes(sheetPane).isNotEmpty()
  private fun inSheet(matcher: SemanticsMatcher) = nodes(matcher and hasAnyAncestor(sheetPane))
  private fun button(label: String): Rect =
    inSheet(hasContentDescription(label)).filter { it.boundsInRoot.width > 0f }.maxBy { it.boundsInRoot.width }.boundsInRoot
  private fun title(text: String) = inSheet(hasText(text, substring = true)).isNotEmpty()

  private fun tap(at: Offset) {
    finger.down(at)
    advance(48)
    finger.up(at)
    Snapshot.sendApplyNotifications()
    advance(48)
  }

  private fun drag(from: Offset, to: Offset, millis: Long = 240, release: Boolean = true) {
    finger.down(from)
    advance(16)
    val steps = (millis / 16).toInt().coerceAtLeast(2)
    for (i in 1..steps) {
      finger.move(from + (to - from) * (i / steps.toFloat()))
      advance(16)
    }
    if (release) {
      finger.up(to)
      Snapshot.sendApplyNotifications()
    }
  }

  private fun open(id: String) {
    waitFor("la riga dell'allegato $id") { nodes(hasTestTag(F8p27Tags.attachment(id))).isNotEmpty() }
    tap(nodes(hasTestTag(F8p27Tags.attachment(id))).first().boundsInRoot.center)
    waitFor("il foglio") { sheetOpen() }
    advance(900)
  }

  private val width get() = view.width.toFloat()
  private val height get() = view.height.toFloat()

  @Test fun `il foglio e' il modo di serie, con la X a sinistra, condividi a destra e i in basso`() {
    show()
    open("lancio")
    assertTrue("il nome del file in cima", title("Lancio"))
    val close = button("Chiudi")
    val share = button("Condividi")
    val info = button("Informazioni")
    assertTrue("la X in alto a sinistra: $close", close.center.x < width / 3f && close.center.y < height / 8f)
    assertTrue("condividi in alto a destra: $share", share.center.x > width * 2f / 3f && share.center.y < height / 8f)
    assertTrue("«i» nella fila in basso: $info", info.center.y > height * 0.8f)
    assertTrue("niente indietro nel foglio", inSheet(hasContentDescription("Indietro")).isEmpty())
    val sheet = nodes(sheetPane).first().boundsInRoot
    assertTrue("il foglio sale fin sotto la barra di stato e arriva in fondo: $sheet", sheet.top < 40f && sheet.bottom >= height - 1f)
    assertEquals("a tutta larghezza", width, sheet.width, 1f)
    // Il vetro dei tasti in cima comincia 14 dp sotto il bordo del foglio (28 px a xhdpi), a 16 dp dal lato.
    assertEquals(28f, close.top - sheet.top, 6f)
  }

  @Test fun `la X chiude il foglio e l'app lo sa a uscita finita`() {
    show()
    open("lancio")
    tap(button("Chiudi").center)
    waitFor("il foglio chiuso") { !sheetOpen() }
    // La scena ha rimesso `open` a null: un altro tocco riapre il foglio (sull'altro file).
    open("diario")
    assertTrue(title("Diario di bordo"))
  }

  /**
   * Una foto vera per il telaio (`FluidViewerContent.Image`, quella che il visore ingrandisce), in un foglio di serie.
   * Il JPEG della galleria sotto Robolectric non arriva a essere una foto (nessuno zoom nella semantica): qui la foto è
   * un riquadro dipinto, 3:2, e il visore la tratta come ogni foto.
   */
  private fun showPhoto() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        var open by remember { mutableStateOf(true) }
        val photo = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF3A6EA5))) } }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            if (open) FluidFileViewer(
              count = 1,
              content = { photo },
              onDismissRequest = { open = false },
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)
    waitFor("il foglio") { sheetOpen() }
    advance(900)
  }

  private fun zoomState(): String? = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    .firstNotNullOfOrNull { node -> node.config.getOrNull(SemanticsProperties.StateDescription)?.takeIf { it.startsWith("Zoom") } }

  @Test fun `il dito in giu' su una foto a 1x chiude il foglio`() {
    showPhoto()
    assertEquals("una foto a 1x", "Zoom 100%", zoomState())
    val middle = Offset(width / 2f, height / 2f)
    drag(middle, middle + Offset(0f, 420f), millis = 200)
    waitFor("il foglio chiuso dal dito") { !sheetOpen() }
  }

  @Test fun `la foto ingrandita si sposta col dito e il foglio resta`() {
    showPhoto()
    val middle = Offset(width / 2f, height / 2f)
    // Lo zoom dall'azione «Ingrandisci» della foto (lo stesso gradino del doppio tocco, 2,5x): il doppio tocco col dito
    // finto dipende dai tempi del riconoscitore, e qui conta chi vince dopo, non come si ingrandisce.
    val photo = nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
      .firstOrNull { it.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Zoom") == true }
      ?: throw AssertionError("la foto non ha il suo zoom")
    val zoomIn = photo.config[SemanticsActions.CustomActions].first()
    compose.runOnUiThread { zoomIn.action() }
    Snapshot.sendApplyNotifications()
    advance(700)
    waitFor("la foto ingrandita") {
      nodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).any {
        it.config.getOrNull(SemanticsProperties.StateDescription)?.startsWith("Zoom 250") == true
      }
    }
    drag(middle, middle + Offset(0f, 420f), millis = 200)
    advance(900)
    assertTrue("lo spostamento della foto ingrandita vince sul foglio", sheetOpen())
  }

  @Test fun `il dito in su apre il pannello info, e col pannello aperto il dito in giu' non chiude`() {
    show()
    open("lancio")
    val low = Offset(width / 2f, height * 0.6f)
    drag(low, low - Offset(0f, 300f), millis = 200)
    waitFor("il pannello info") { nodes(pane("Informazioni")).isNotEmpty() }
    advance(600)
    val top = Offset(width / 2f, height * 0.25f)
    drag(top, top + Offset(0f, 320f), millis = 200)
    advance(900)
    assertTrue("il foglio resta aperto sotto il pannello", sheetOpen())
  }

  @Test fun `di lato si sfogliano gli allegati`() {
    show()
    // Dal file sconosciuto al testo, all'indietro: il PDF, sotto Robolectric, non si apre (FileDescriptor.getOwnerId$), e
    // una pagina di testo può tenersi lo scorrimento di lato delle righe lunghe.
    open("scena")
    val left = Offset(width * 0.15f, height / 2f)
    drag(left, left + Offset(width * 0.7f, 0f), millis = 200)
    waitFor("l'allegato prima") { title("Diario di bordo") }
    assertTrue(sheetOpen())
  }

  @Test fun `un testo scorso non chiude il foglio, in cima si'`() {
    val text = File(compose.activity.filesDir, "f8-27-prove/Giornale.txt").apply {
      parentFile!!.mkdirs()
      writeText((1..400).joinToString("\n") { "Riga $it del giornale di bordo" })
    }
    var opened by mutableStateOf(true)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            if (opened) {
              val files = rememberFluidViewerFiles(remember {
                listOf(FluidViewerFile(Uri.fromFile(text), text.name, "text/plain", text.length()))
              })
              FluidFileViewer(count = files.count, content = files::content, onDismissRequest = { opened = false })
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(900)
    finger = MaterialFinger(view)
    waitFor("il testo nel foglio") { sheetOpen() && inSheet(hasText("Riga 1 del", substring = true)).isNotEmpty() }
    fun firstLineTop(): Float? = inSheet(hasText("Riga 1 del", substring = true)).firstOrNull()?.boundsInRoot?.top
    val before = requireNotNull(firstLineTop())
    val middle = Offset(width / 2f, height * 0.55f)
    drag(middle, middle - Offset(0f, 700f), millis = 400)
    advance(900)
    val scrolled = firstLineTop()
    assertTrue("il testo è scorso: $before → $scrolled", scrolled == null || scrolled < before - 300f)
    drag(middle, middle + Offset(0f, 200f), millis = 400)
    advance(900)
    assertTrue("il dito in giù riporta su il testo, il foglio resta", sheetOpen())
    val back = firstLineTop()
    assertTrue("il testo è tornato un po' su, non in cima: $scrolled → $back", back == null || back < before - 50f)
    // In cima (il testo riportato su del tutto, a passi lenti), il dito in giù chiude.
    repeat(4) {
      drag(Offset(width / 2f, height * 0.3f), Offset(width / 2f, height * 0.3f + 180f), millis = 500)
      advance(500)
      if (!sheetOpen()) return@repeat
    }
    if (sheetOpen()) drag(middle, middle + Offset(0f, 420f), millis = 200)
    waitFor("in cima, il dito in giù chiude") { !sheetOpen() }
    compose.runOnIdle { assertFalse("l'app lo sa", opened) }
  }

  @Test fun `condividi apre il foglio di condivisione con Apri nell'app predefinita`() {
    org.robolectric.Robolectric.setupContentProvider(F8p10OtherApp::class.java, F8p10OtherApp.Authority)
    FluidShareFiles.overrideUrisForTesting { file ->
      Uri.parse("content://${F8p10OtherApp.Authority}/copia/${file.parentFile!!.name}/${Uri.encode(file.name)}")
    }
    // F8.30: «Apri nell'app predefinita» parte solo se un'altra app apre il file (mai un intent a vuoto): una galleria
    // finta apre le foto; il sample non le apre, quindi Android fa come sempre (l'ACTION_VIEW com'è).
    val gallery = android.content.ComponentName("com.altra.galleria", "com.altra.galleria.Foto")
    shadowOf(compose.activity.packageManager).apply {
      addActivityIfNotPresent(gallery)
      addIntentFilterForActivity(gallery, android.content.IntentFilter(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("image/jpeg")
      })
    }
    show()
    open("lancio")
    tap(button("Condividi").center)
    waitFor("il foglio di condivisione") { nodes(pane("Condividi")).isNotEmpty() }
    val row = FluidShareSheetRowTag(FluidShareActions.OpenInDefaultAppId)
    waitFor("la riga «Apri nell'app predefinita»") { nodes(hasTestTag(row)).isNotEmpty() }
    assertTrue(nodes(hasText("Apri nell'app predefinita")).isNotEmpty())
    tap(nodes(hasTestTag(row)).first().boundsInRoot.center)
    advance(300)
    val started = generateSequence { shadowOf(compose.activity).nextStartedActivity }.toList()
    val view = started.firstOrNull { it.action == Intent.ACTION_VIEW }
    assertNotNull("un ACTION_VIEW: ${started.map { it.action }}", view)
    assertEquals("content", view!!.data?.scheme)
    assertEquals("image/jpeg", view.type)
    assertTrue("col permesso di lettura", view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  @Test fun `l'intent dell'app predefinita e' ACTION_VIEW sull'Uri e sul tipo`() {
    val item = FluidShareItem.file(Uri.parse("content://prova/quaderno.pdf"), "Quaderno.pdf", "application/pdf")
    val intent = FluidShareActions.defaultAppIntent(item)!!
    assertEquals(Intent.ACTION_VIEW, intent.action)
    assertEquals("application/pdf", intent.type)
    assertEquals(item.uris.first(), intent.clipData!!.getItemAt(0).uri)
    assertFalse("non è il selettore: Android usa l'app di serie, o chiede", intent.action == Intent.ACTION_CHOOSER)
    assertEquals(null, FluidShareActions.defaultAppIntent(FluidShareItem.text("ciao")))
  }

  @Test fun `la sovrapposizione di prima resta per chi la chiede`() {
    show(FluidViewerPresentation.Overlay)
    waitFor("la riga") { nodes(hasTestTag(F8p27Tags.attachment("lancio"))).isNotEmpty() }
    tap(nodes(hasTestTag(F8p27Tags.attachment("lancio"))).first().boundsInRoot.center)
    advance(900)
    assertFalse("niente foglio", sheetOpen())
    assertTrue("il visore c'è", nodes(hasText("Lancio", substring = true)).isNotEmpty())
    assertTrue("niente X: la sovrapposizione ha il suo indietro",
      nodes(hasContentDescription("Chiudi")).none { it.boundsInRoot.top < height / 8f && it.boundsInRoot.left < width / 3f })
  }

  // --- I tasti agli angoli del foglio -------------------------------------------------------------------------------
  //
  // Dalla F7.35 la pressione comune tiene il vetro premuto dentro lo schermo e dentro la forma che lo ritaglia (il foglio
  // dichiara il suo `fluidPressClip`), e dalla F7.35b ci si posa e si schiaccia: il contenimento proprio del foglio del
  // visore (F8.27) non c'è più. Il vetro premuto si misura dalla posa vera della sua pressione (`gelPose`, quella che lo
  // shader riceve) attorno al posto fermo del vetro; la pressione la dà il nodo `fluidPressPlacement` della sua catena.
  // «Senza la tenuta» è la stessa pressione senza bordi (`fluidGelPose` senza spazio): il vetro di `d9a1c42`.

  /** La pressione di un vetro e il suo posto fermo, nella radice. */
  private class PressedGlass(val press: FluidPressState, val rest: Rect)

  /** Il vetro premibile più piccolo che contiene [at]. */
  private fun glassAt(at: Offset): PressedGlass {
    val found = LinkedHashMap<FluidPressState, LayoutCoordinates>()
    for (node in compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()) {
      var info: LayoutInfo? = node.layoutInfo
      while (info != null) {
        for (m in info.getModifierInfo()) {
          val element = m.modifier
          if (element.javaClass.simpleName != "FluidPressPlacementElement") continue
          val getter = element.javaClass.getDeclaredMethod("getPress").apply { isAccessible = true }
          found[getter.invoke(element) as FluidPressState] = m.coordinates
        }
        info = info.parentInfo
      }
    }
    return found.mapNotNull { (press, c) ->
      if (!c.isAttached) return@mapNotNull null
      val rest = c.findRootCoordinates().localBoundingBoxOf(c, clipBounds = false)
      if (rest.contains(at)) PressedGlass(press, rest) else null
    }.minByOrNull { it.rest.width * it.rest.height } ?: throw AssertionError("nessun vetro premibile sotto $at")
  }

  /** Il vetro disegnato di [pose] attorno al posto fermo [rest]: crescita, flessione, rigonfiamento e deriva. */
  private fun drawn(pose: FluidGelPose, rest: Rect): Rect {
    val hx = rest.width / 2f * pose.scaleX + abs(pose.tip.x)
    val hy = rest.height / 2f * pose.scaleY + abs(pose.tip.y)
    val c = rest.center + pose.drift
    return Rect(c.x - hx, c.y - hy, c.x + hx, c.y + hy)
  }

  /** Un tasto tirato: il vetro premuto e quello senza la tenuta (nel foglio), e le loro pose. */
  private class Pull(val pressed: Rect, val raw: Rect, val pose: FluidGelPose, val free: FluidGelPose)

  /** Tieni premuto [button] e tira il dito verso [direction] per [distance] px, oltre il bordo; il dito resta giù. */
  private fun holdAndPull(button: Rect, direction: Offset, distance: Float): Pull {
    val start = button.center
    val glass = glassAt(start)
    val sheet = nodes(sheetPane).first().boundsInRoot
    finger.down(start)
    advance(120)
    val steps = 30
    for (i in 1..steps) {
      finger.move(start + direction * (distance * i / steps))
      advance(16)
    }
    advance(400)
    val density = view.resources.displayMetrics.density
    val press = glass.press
    val w = glass.rest.width
    val h = glass.rest.height
    val pose = press.gelPose(w, h, density)
    // M2: la posa senza bordi nello stesso modo di seguire il dito della pressione (un tasto da solo: l'engine 3).
    val free = fluidGelPose(press.feedback, press.progress, press.lean, press.fingerSpeed, press.glow, w, h, density, false,
      follow = press.follow)
    val origin = Offset(-sheet.left, -sheet.top)
    val pull = Pull(drawn(pose, glass.rest).translate(origin), drawn(free, glass.rest).translate(origin), pose, free)
    finger.up(start + direction * distance)
    Snapshot.sendApplyNotifications()
    advance(600)
    return pull
  }

  /** Il raggio degli angoli in alto del foglio pagina; quelli in basso sono a zero (il display di Robolectric non ne ha). */
  private fun topRadius(): Float = FluidRadius.Sheet.value * view.resources.displayMetrics.density

  /** Il centro del tondo dell'angolo di [pressed] verso l'angolo in alto di centro [cx], se ci è dentro. */
  private fun capIn(pressed: Rect, sheetSize: Rect, cx: Float): Offset? {
    val radius = topRadius()
    val r = min(pressed.width, pressed.height) / 2f
    val left = cx < sheetSize.width / 2f
    val capX = if (left) pressed.left + r else pressed.right - r
    val capY = pressed.top + r
    return if ((if (left) capX < cx else capX > cx) && capY < radius) Offset(capX, capY) else null
  }

  /** Il primo modo in cui [pressed] esce dal foglio (dai lati o dagli angoli arrotondati), oltre [slack] px; null se sta dentro. */
  private fun exit(pressed: Rect, sheetSize: Rect, slack: Float): String? {
    if (pressed.left < -slack || pressed.top < -slack || pressed.right > sheetSize.width + slack ||
      pressed.bottom > sheetSize.height + slack) return "esce dai lati: $pressed in $sheetSize"
    val radius = topRadius()
    val r = min(pressed.width, pressed.height) / 2f
    for (cx in listOf(radius, sheetSize.width - radius)) {
      val cap = capIn(pressed, sheetSize, cx) ?: continue
      val reach = hypot(cap.x - cx, cap.y - radius) + r
      if (reach > radius + slack) return "esce dall'angolo arrotondato: $reach > $radius ($pressed)"
    }
    return null
  }

  /** Quanto manca a [pressed] per toccare il bordo del foglio, o l'arco del suo angolo, in px. */
  private fun gap(pressed: Rect, sheetSize: Rect): Float {
    var gap = minOf(pressed.left, pressed.top, sheetSize.width - pressed.right, sheetSize.height - pressed.bottom)
    val radius = topRadius()
    val r = min(pressed.width, pressed.height) / 2f
    for (cx in listOf(radius, sheetSize.width - radius)) {
      val cap = capIn(pressed, sheetSize, cx) ?: continue
      gap = min(gap, radius - (hypot(cap.x - cx, cap.y - radius) + r))
    }
    return gap
  }

  private fun assertInside(what: String, pressed: Rect, sheetSize: Rect) {
    val problem = exit(pressed, sheetSize, slack = 1f)
    assertTrue("$what dentro il foglio: $problem", problem == null)
  }

  @Test fun `la X, condividi e i tenuti premuti e tirati fuori restano interi dentro il foglio`() {
    show()
    open("lancio")
    val sheet = nodes(sheetPane).first().boundsInRoot
    val size = Rect(0f, 0f, sheet.width, sheet.height)

    // La X e condividi sono pezzi della barra: qui conta che la tenuta dei bordi (F7.35) li veda dentro il foglio e li
    // tenga dentro. La posa misurata è quella di un tasto a sé (deriva fino a tre quarti di lato): per un pezzo fuso, che
    // va meno lontano, è per eccesso. La prova rossa è il tasto a sé, sotto.
    val close = holdAndPull(button("Chiudi"), Offset(-0.7071f, -0.7071f), 420f)
    println("F8.27 X senza tenuta: ${close.raw} → ${exit(close.raw, size, 0f) ?: "dentro"}; premuta ${close.pressed}")
    assertInside("la X", close.pressed, size)

    val share = holdAndPull(button("Condividi"), Offset(0.7071f, -0.7071f), 420f)
    println("F8.27 condividi senza tenuta: ${share.raw} → ${exit(share.raw, size, 0f) ?: "dentro"}; premuto ${share.pressed}")
    assertInside("condividi", share.pressed, size)

    assertTrue("il foglio è ancora aperto (premere non chiude)", sheetOpen())

    // La fila in basso di un testo: «i» al bordo destro, il tasto più a sinistra (il menu del nome o la capsula del tipo)
    // al sinistro. Tirati di lato, verso il bordo. M2 (F7.36): i tasti della barra tengono il dito, e il dito in giù da un
    // tasto non porta più giù il foglio (`F7p36ToolbarDragTest`). Un tasto fuso nel suo gruppo va meno lontano (un quarto
    // di lato): qui conta che resti dentro.
    tap(button("Chiudi").center)
    waitFor("il foglio chiuso") { !sheetOpen() }
    open("diario")
    val info = holdAndPull(button("Informazioni"), Offset(1f, -0.1f), 520f)
    println("F8.27 «i» senza tenuta: ${info.raw} → ${exit(info.raw, size, 0f) ?: "dentro"}; premuta ${info.pressed}")
    assertInside("«i»", info.pressed, size)
    assertTrue("tirato di lato, «i» non sposta il foglio", sheetOpen())
    val left = inSheet(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
      .map { it.boundsInRoot }.filter { it.width > 0f && it.center.y > height * 0.85f }.minByOrNull { it.left }
      ?: throw AssertionError("la fila in basso non ha tasti")
    val leftPull = holdAndPull(left, Offset(-1f, -0.1f), 520f)
    println("F8.27 il tasto a sinistra in basso senza tenuta: ${leftPull.raw} → ${exit(leftPull.raw, size, 0f) ?: "dentro"}; " +
      "premuto ${leftPull.pressed}")
    assertInside("il tasto a sinistra in basso", leftPull.pressed, size)
    assertTrue("tirato di lato, il tasto a sinistra non sposta il foglio", sheetOpen())
  }

  /**
   * Un tasto di vetro **a sé** (come quello di Fluid Weather) negli angoli del foglio vero del visore. Il suo gel segue il
   * dito come nell'engine 3 (M2: deriva del 5% della strada, allungamento verso il dito) e cresce del 35%: tirato verso
   * l'angolo per 210 dp, senza la tenuta dei bordi
   * (`d9a1c42`) esce dal foglio o dal suo arco; con la tenuta (F7.35, F7.35b) resta intero dentro, **posato** sul bordo o
   * sull'arco, e **schiacciato** lungo la spinta, come gli altri tasti.
   */
  @Test fun `un tasto di vetro a se' nell'angolo del foglio senza la tenuta esce e con la tenuta si posa e si schiaccia`() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            ViewerSheet(onDismissRequest = {}, paneTitle = "File") {
              Box(Modifier.fillMaxSize()) {
                FluidGlassIconButton(onClick = {}, modifier = Modifier.padding(start = 16.dp, top = 14.dp)) {
                  FluidIcon(FluidIcons.Close, "Angolo")
                }
                FluidGlassIconButton(onClick = {}, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                  FluidIcon(FluidIcons.Close, "Angolo in basso")
                }
              }
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
    finger = MaterialFinger(view)
    waitFor("il foglio") { sheetOpen() }
    advance(900)
    val sheet = nodes(sheetPane).first().boundsInRoot
    val size = Rect(0f, 0f, sheet.width, sheet.height)
    for ((label, direction) in listOf("Angolo" to Offset(-0.7071f, -0.7071f), "Angolo in basso" to Offset(0.7071f, 0.7071f))) {
      val rest = nodes(hasContentDescription(label)).first().boundsInRoot
      val pull = holdAndPull(rest, direction, 420f)
      // Lungo la spinta (verso l'angolo) il vetro premuto è più stretto della posa senza bordi: il mezzo lato lungo u è
      // |F·u|, con F l'inversa della matrice della posa.
      fun along(p: FluidGelPose): Float {
        val fx = p.invYY * direction.x - p.invXY * direction.y
        val fy = -p.invXY * direction.x + p.invXX * direction.y
        return p.growth * hypot(fx, fy)
      }
      val squash = along(pull.pose) / along(pull.free)
      println("F8.27 tasto a sé «$label» senza tenuta: ${pull.raw} → ${exit(pull.raw, size, 0f) ?: "dentro"}; premuto ${pull.pressed}, " +
        "a ${"%.2f".format(gap(pull.pressed, size))} px dal bordo, lungo la spinta ${"%.3f".format(squash)}")
      assertTrue("senza la tenuta «$label» sarebbe uscito (d9a1c42): ${pull.raw}", exit(pull.raw, size, slack = 0f) != null)
      assertInside("«$label»", pull.pressed, size)
      assertTrue("«$label» posato sul bordo: ${gap(pull.pressed, size)} px", gap(pull.pressed, size) < 1f)
      assertTrue("«$label» schiacciato lungo la spinta: $squash", squash < 0.97f)
    }
  }
}

/** Il tag di una riga d'azione del foglio di condivisione ([dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags]). */
private fun FluidShareSheetRowTag(id: String): String = dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags.action(id)
