@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.composer.composerAttachmentAsksTrayRoom
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * F8.27c · La X di una **foto** allegata ha il bersaglio nell'angolo, e si allarga verso fuori. Sul Tab S9 (28/11, finestra
 * R8 di F8.27b) nelle scene «Messaggio» e «Aria» toccare la foto nel mezzo la toglieva: il bersaglio da 48 dp della X stava
 * tutto dentro la miniatura da 64 dp, angolo in alto a destra, e ne copriva il 56%, centro compreso. La foto si apriva solo
 * dalla striscia di 16 dp a sinistra o in basso.
 *
 * Col dito vero (eventi di tocco sulla vista):
 * - il centro della foto, e i punti attorno (anche verso la X, fin quasi al suo disegno), la aprono e non la tolgono;
 * - la X è un tasto da 48 dp che sporge di 16 dp a destra e sopra la foto; il suo bersaglio è il cerchio inscritto, col
 *   centro 8 dp dentro l'angolo: i suoi punti tolgono la foto, dentro e fuori dal riquadro; gli angoli del tasto oltre il
 *   cerchio no (quello verso il centro apre la foto);
 * - il riquadro vicino non entra nel bersaglio (il suo bordo apre lui), e due X vicine non si toccano;
 * - in un'app da destra a sinistra tutto si specchia;
 * - il cerchio della X resta dov'era, e TalkBack legge le stesse cose (il riquadro col nome, la X «Togli …»);
 * - nelle scene vere «Messaggio» e «Aria»: il tocco nel mezzo della foto la apre nel foglio del visore; la X toglie la
 *   foto anche dal vetro sopra di lei (il vassoio, anche quello che scorre, non la taglia) e dallo spazio a destra, e il
 *   riquadro accanto comincia dopo il bersaglio;
 * - la scelta B di Alessio (28/11): con gli allegati il campo tiene 16 dp di vetro sopra le foto, e la X toglie anche 12 dp
 *   sopra la foto, fra il suo bordo e quello del vetro. **Il rosso è nella stessa build**: con l'interruttore delle prove
 *   `composerAttachmentAsksTrayRoom` spento (com'era prima: 6 dp di vetro) lo stesso tocco non arriva.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p27cPhotoRemoveTargetUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun show(direction: LayoutDirection = LayoutDirection.Ltr, content: @Composable () -> Unit) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals, LocalLayoutDirection provides direction) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(600)
  }

  private val density: Float get() = view.resources.displayMetrics.density

  /** I confini di un nodo in dp, nelle coordinate della radice. */
  private fun SemanticsNode.dp(): Rect = boundsInRoot.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }

  /** Un punto in dp, nelle coordinate della radice, in pixel per il dito. */
  private fun px(x: Float, y: Float) = Offset(x * density, y * density)

  /**
   * L'unico nodo (albero unito) che si chiama esattamente [description], e solo così: un nodo che unisce i figli (il
   * campo) porta anche i nomi di chi non è un tasto suo.
   */
  private fun node(description: String): SemanticsNode =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

  private fun exists(description: String): Boolean =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().isNotEmpty()

  /** Un tocco breve col dito vero, nelle coordinate della radice. */
  private fun tapAt(at: Offset) {
    val finger = MaterialFinger(view)
    finger.down(at)
    advance(48)
    finger.up(at)
    Snapshot.sendApplyNotifications()
    advance(400)
  }

  private fun overlaps(a: Rect, b: Rect): Boolean =
    a.left < b.right - 0.5f && b.left < a.right - 0.5f && a.top < b.bottom - 0.5f && b.top < a.bottom - 0.5f

  @Composable
  private fun Photo(label: String, color: Color, removed: MutableList<String>, opened: MutableList<String>) {
    FluidComposerAttachment(label, onRemove = { removed += label }, onOpen = { opened += label },
      style = FluidComposerAttachmentStyle.Photo) { Box(Modifier.fillMaxSize().background(color)) }
  }

  /** Il vassoio di prova: due foto e un documento, a 6 dp come nelle scene della galleria. */
  private fun showTray(direction: LayoutDirection, removed: MutableList<String>, opened: MutableList<String>) = show(direction) {
    Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 80.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Photo("Foto 1", Color(0xFF4A6FA5), removed, opened)
      Photo("Foto 2", Color(0xFF6FA54A), removed, opened)
      FluidComposerAttachment("Documento 3", onRemove = { removed += "Documento 3" }, onOpen = { opened += "Documento 3" },
        style = FluidComposerAttachmentStyle.File) { Box(Modifier.fillMaxSize().background(Color.White)) }
    }
  }

  /** Il tocco in [at] (dp) apre [open] e non toglie niente, oppure toglie [remove] e non apre niente. */
  private fun expectTap(what: String, at: Offset, removed: MutableList<String>, opened: MutableList<String>,
                        open: String? = null, remove: String? = null) {
    val r = removed.size
    val o = opened.size
    tapAt(px(at.x, at.y))
    assertEquals("$what (${at.x}, ${at.y} dp): tolti", listOfNotNull(remove), removed.drop(r))
    assertEquals("$what (${at.x}, ${at.y} dp): aperti", listOfNotNull(open), opened.drop(o))
  }

  /** Il centro del cerchio del bersaglio della X: 8 dp dentro l'angolo della foto, sulla diagonale (verso [end]). */
  private fun targetCenter(tile: Rect, rtl: Boolean = false) =
    Offset(if (rtl) tile.left + 8f else tile.right - 8f, tile.top + 8f)

  private fun Offset.distanceTo(other: Offset): Float = (this - other).getDistance()

  @Test fun `il centro della foto la apre, e la X ha il bersaglio nell'angolo che sporge verso fuori`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    showTray(LayoutDirection.Ltr, removed, opened)
    val tile = node("Foto 1").dp()
    val c = tile.center
    // Il difetto del tablet: il centro, e i punti attorno (anche verso la X, fin quasi al suo disegno), aprono la foto.
    expectTap("il centro della foto", c, removed, opened, open = "Foto 1")
    for ((dx, dy) in listOf(5f to -5f, -12f to -12f, 12f to 12f, -12f to 12f, 0f to -14f, 14f to 0f)) {
      expectTap("vicino al centro", Offset(c.x + dx, c.y + dy), removed, opened, open = "Foto 1")
    }
    // (A 10 dp dai bordi: gli angoli del riquadro sono tondi, 12 dp, e il ritaglio vale anche per il tocco.)
    expectTap("l'angolo in basso a destra della foto", Offset(tile.right - 10f, tile.bottom - 10f), removed, opened, open = "Foto 1")

    // La X: un tasto da 48 dp, nell'angolo in alto a destra, che sporge di 16 dp a destra e sopra; il suo bersaglio è il
    // cerchio inscritto, col centro 8 dp dentro l'angolo della foto.
    val x = node("Togli Foto 1").dp()
    assertEquals("il bersaglio della X è largo 48 dp", 48f, x.width, 0.5f)
    assertEquals("il bersaglio della X è alto 48 dp", 48f, x.height, 0.5f)
    assertEquals("sporge a destra della foto di 16 dp: $x, foto $tile", 16f, x.right - tile.right, 0.5f)
    assertEquals("sporge sopra la foto di 16 dp: $x, foto $tile", 16f, tile.top - x.top, 0.5f)
    val t = targetCenter(tile)
    assertEquals("il cerchio del bersaglio è centrato nel tasto", x.center.x, t.x, 0.5f)
    assertEquals("il cerchio del bersaglio è centrato nel tasto", x.center.y, t.y, 0.5f)
    assertTrue("il centro della foto resta fuori dal bersaglio, con margine: ${c.distanceTo(t)}", c.distanceTo(t) >= 24f + 9f)
    // Il cerchio della X (22 dp a 5 dp dall'angolo) sta tutto nel bersaglio.
    val disc = Offset(tile.right - 16f, tile.top + 16f)
    assertTrue("il cerchio della X sta nel bersaglio: ${disc.distanceTo(t)} + 11", disc.distanceTo(t) + 11f <= 24f)
    // I punti del cerchio a 21 dp dal suo centro tolgono la foto, dentro e fuori dal riquadro.
    expectTap("il cerchio della X", disc, removed, opened, remove = "Foto 1")
    val r = 21f
    val d = r / kotlin.math.sqrt(2f)
    for ((name, dx, dy) in listOf(
      Triple("sopra la foto", 0f, -r), Triple("a destra della foto", r, 0f), Triple("fuori, in diagonale", d, -d),
      Triple("dentro la foto, a sinistra", -r, 0f), Triple("dentro la foto, sotto", 0f, r),
      Triple("dentro la foto, verso il centro", -d, d),
    )) expectTap("la X, $name", Offset(t.x + dx, t.y + dy), removed, opened, remove = "Foto 1")
    // Gli angoli del tasto fuori dal cerchio non sono della X: quello fuori dalla foto non fa niente, quello dentro apre.
    expectTap("l'angolo del tasto fuori, oltre il cerchio", Offset(x.right - 2f, x.top + 2f), removed, opened)
    expectTap("l'angolo del tasto verso il centro, oltre il cerchio", Offset(x.left + 2f, x.bottom - 2f), removed, opened,
      open = "Foto 1")

    // I vicini: la foto accanto non entra nel bersaglio (il suo bordo apre lei), e le due X non si toccano.
    val next = node("Foto 2").dp()
    val nextX = node("Togli Foto 2").dp()
    assertFalse("la X della prima foto non entra nella seconda: $x, $next", overlaps(x, next))
    assertFalse("le due X non si toccano: $x, $nextX", overlaps(x, nextX))
    // Il bordo sinistro della foto accanto, all'altezza della X della prima (sotto la curva dell'angolo tondo).
    expectTap("il bordo sinistro della foto accanto", Offset(next.left + 4f, next.top + 20f), removed, opened,
      open = "Foto 2")
    val nextT = targetCenter(next)
    expectTap("la X della foto accanto, a sinistra fuori dal disegno", Offset(nextT.x - r, nextT.y), removed, opened,
      remove = "Foto 2")
    val document = node("Documento 3").dp()
    assertFalse("la X della seconda foto non entra nel documento: $nextX, $document", overlaps(nextX, document))

    // TalkBack come prima: il riquadro col nome (un tasto che apre), la X «Togli …» (un tasto che toglie).
    val tileNode = node("Foto 1")
    assertTrue("il riquadro apre", SemanticsActions.OnClick in tileNode.config)
    assertEquals(Role.Button, tileNode.config.getOrNull(SemanticsProperties.Role))
    val xNode = node("Togli Foto 1")
    assertTrue("la X toglie", SemanticsActions.OnClick in xNode.config)
    assertEquals(Role.Button, xNode.config.getOrNull(SemanticsProperties.Role))
  }

  @Test fun `da destra a sinistra la X sta in alto a sinistra e sporge verso sinistra`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    showTray(LayoutDirection.Rtl, removed, opened)
    val tile = node("Foto 1").dp()
    val x = node("Togli Foto 1").dp()
    expectTap("il centro della foto", tile.center, removed, opened, open = "Foto 1")
    assertEquals("sporge a sinistra della foto di 16 dp: $x, foto $tile", 16f, tile.left - x.left, 0.5f)
    assertEquals("sporge sopra la foto di 16 dp: $x, foto $tile", 16f, tile.top - x.top, 0.5f)
    val t = targetCenter(tile, rtl = true)
    expectTap("la X, a sinistra fuori dalla foto", Offset(t.x - 21f, t.y), removed, opened, remove = "Foto 1")
    expectTap("il cerchio della X", Offset(tile.left + 16f, tile.top + 16f), removed, opened, remove = "Foto 1")
    val next = node("Foto 2").dp()
    assertFalse("la X della prima foto non entra nella seconda: $x, $next", overlaps(x, next))
  }

  @Test fun `in un vassoio senza posto cede lo spazio della X, e la foto resta quadrata`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    // 150 dp: la prima foto con il suo spazio (80), 6 dp, e per la seconda ne restano 64.
    show {
      Row(Modifier.padding(start = 24.dp, top = 80.dp).width(150.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Photo("Foto 1", Color(0xFF4A6FA5), removed, opened)
        Photo("Foto 2", Color(0xFF6FA54A), removed, opened)
      }
    }
    val first = node("Foto 1").dp()
    val second = node("Foto 2").dp()
    assertEquals("la prima foto è larga 64 dp", 64f, first.width, 0.5f)
    assertEquals("la seconda foto, senza il suo spazio, è larga 64 dp", 64f, second.width, 0.5f)
    assertEquals("ed è alta 64 dp", 64f, second.height, 0.5f)
    assertEquals("la seconda comincia dopo lo spazio della prima", first.right + 16f + 6f, second.left, 0.5f)
  }

  @Test fun `il cerchio della X resta nell'angolo della foto, e accanto non si disegna niente`() {
    val photo = Color(0xFF4A6FA5)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
          Row(Modifier.padding(start = 24.dp, top = 80.dp)) {
            FluidComposerAttachment("Foto 1", onRemove = {}, onOpen = {}, style = FluidComposerAttachmentStyle.Photo) {
              Box(Modifier.fillMaxSize().background(photo))
            }
          }
        }
      }
    }
    compose.waitForIdle()
    // Nelle coordinate della finestra, come la fotografia di `PixelCopy`.
    val tile = node("Foto 1").boundsInWindow.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }
    val screen = capture()
    fun at(x: Float, y: Float): Int = screen.getPixel((x * density).roundToInt(), (y * density).roundToInt())
    fun close(a: Int, b: Int, tolerance: Int = 12) =
      listOf(16, 8, 0).all { s -> abs(((a shr s) and 0xFF) - ((b shr s) and 0xFF)) <= tolerance }
    fun sum(c: Int) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
    // Il cerchio da 22 dp a 5 dp dal bordo alto e da quello destro: il suo centro a 16 dp dall'angolo. Sopra il centro,
    // fra i bracci della X, c'è il velo scuro sulla foto.
    val veil = at(tile.right - 16f, tile.top + 9f)
    assertTrue("il velo del cerchio è scuro sulla foto: %08x".format(veil), sum(veil) < sum(photo.toArgb()) * 0.7f)
    assertTrue("al centro del cerchio la X bianca: %08x".format(at(tile.right - 16f, tile.top + 16f)),
      sum(at(tile.right - 16f, tile.top + 16f)) > 450)
    // Fuori dal cerchio, nell'angolo, la foto; e nello spazio della X a destra della foto niente (il fondo bianco).
    assertTrue("la foto sotto il cerchio", close(at(tile.right - 16f, tile.top + 34f), photo.toArgb()))
    assertTrue("la foto a sinistra del cerchio", close(at(tile.right - 34f, tile.top + 16f), photo.toArgb()))
    assertTrue("a destra della foto il fondo", close(at(tile.right + 10f, tile.top + 16f), Color.White.toArgb()))
    assertTrue("sopra la foto il fondo", close(at(tile.right - 16f, tile.top - 10f), Color.White.toArgb()))
  }

  /** La finestra intera, con `PixelCopy` (come `FluidComposerAttachmentUiTest`). */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, AndroidRect(0, 0, decor.width, decor.height), bitmap, { result = it },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  // --- Le scene vere ---------------------------------------------------------------------------------------------------

  /**
   * Il foglio del visore: «File» finché il visore non ha letto il file, poi il suo nome («Lancio» per la foto, «Quaderno di
   * campo» per il PDF), come in `F8p27bAttachmentTapUiTest`. F8.34 (29/11): prima la prova cercava solo «File» e cadeva
   * quando la lettura arrivava prima del controllo; sulla base `83ae922` cadeva così il caso «Messaggio», col foglio aperto.
   */
  private val sheet = SemanticsMatcher("il foglio del visore") {
    it.config.getOrNull(SemanticsProperties.PaneTitle) in setOf("File", "Lancio", "Eileen Collins", "Quaderno di campo")
  }

  private fun sheetOpen(): Boolean = compose.onAllNodes(sheet, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun click(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  /** I file delle scene si preparano in sottofondo: l'allegato si apre (ha `onOpen`) quando il suo file è pronto. */
  private fun waitUntilOpens(label: String) {
    fun opens() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label) }
    var tries = 0
    while (!opens() && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    assertTrue("«$label» si apre (il suo file è pronto)", opens())
  }

  /** «Messaggio»: il campo aperto, «+» due volte (la foto e il documento). */
  private fun openMessageWithAttachments() {
    show { DynamicElementsPage(onBack = {}, initial = DynamicScene.MessageComposer) }
    val field = compose.onAllNodes(hasText("Messaggio") or hasContentDescription("Messaggio")).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }
    click(field)
    repeat(2) {
      click(compose.onAllNodes(hasContentDescription("Aggiungi un allegato")).fetchSemanticsNodes()
        .first { SemanticsActions.OnClick in it.config })
    }
    assertTrue("la foto nel vassoio", exists("Foto 1"))
    assertTrue("il documento nel vassoio", exists("Documento 2"))
    waitUntilOpens("Foto 1")
    advance(600)
  }

  @Test fun `Messaggio - il tocco nel mezzo della foto la apre nel foglio del visore`() {
    openMessageWithAttachments()
    tapAt(px(node("Foto 1").dp().center.x, node("Foto 1").dp().center.y))
    advance(600)
    assertTrue("la foto resta nel vassoio", exists("Foto 1"))
    assertTrue("si è aperto il foglio del visore", sheetOpen())
    assertTrue("il campo resta", compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
  }

  @Test fun `Messaggio - la X toglie la foto anche da sopra, nel vetro del vassoio`() {
    openMessageWithAttachments()
    val tile = node("Foto 1").dp()
    // Sopra la foto, nel vetro del vassoio: 4 dp sopra il suo bordo, sulla verticale del centro del bersaglio (c'era anche
    // prima della scelta B, coi 6 dp di vetro sopra le foto).
    tapAt(px(tile.right - 8f, tile.top - 4f))
    assertFalse("la foto è tolta dal punto sopra di lei", exists("Foto 1"))
    assertTrue("il documento resta", exists("Documento 2"))
    assertFalse("nessun foglio aperto", sheetOpen())
  }

  @Test fun `Messaggio - la X toglie la foto dallo spazio a destra, e il documento comincia dopo`() {
    openMessageWithAttachments()
    val tile = node("Foto 1").dp()
    val document = node("Documento 2").dp()
    assertTrue("il documento comincia dopo il bersaglio della X: foto $tile, documento $document",
      document.left >= tile.right + 16f - 0.5f)
    // Lo spazio a destra della foto, all'altezza del centro del bersaglio.
    tapAt(px(tile.right + 12f, tile.top + 8f))
    assertFalse("la foto è tolta dallo spazio a destra", exists("Foto 1"))
    assertTrue("il documento resta", exists("Documento 2"))
  }

  /** «Aria»: «Aggiungi» mette nel vassoio la foto e il PDF. */
  private fun openAssistantWithAttachments() {
    show { DynamicElementsPage(onBack = {}, initial = DynamicScene.AssistantComposer) }
    click(compose.onAllNodes(hasContentDescription("Aggiungi") and hasClickAction()).fetchSemanticsNodes().first())
    advance(900)
    waitUntilOpens("Pianta del secondo piano")
    advance(900)
  }

  @Test fun `Aria - il tocco nel mezzo della foto la apre nel foglio del visore`() {
    openAssistantWithAttachments()
    val tile = node("Pianta del secondo piano").dp()
    tapAt(px(tile.center.x, tile.center.y))
    advance(600)
    assertTrue("la foto resta nel vassoio", exists("Pianta del secondo piano"))
    assertTrue("si è aperto il foglio del visore", sheetOpen())
  }

  @Test fun `Aria - la X toglie la foto da sopra e da destra, nel vassoio che scorre`() {
    openAssistantWithAttachments()
    val tile = node("Pianta del secondo piano").dp()
    val pdf = node("Quaderno di campo").dp()
    assertTrue("il PDF comincia dopo il bersaglio della X: foto $tile, PDF $pdf", pdf.left >= tile.right + 16f - 0.5f)
    // Il vassoio di «Aria» scorre di lato: il suo ritaglio non deve tagliare la parte della X sopra la foto.
    tapAt(px(tile.right - 8f, tile.top - 4f))
    assertFalse("gli allegati sono tolti (la scena toglie foto e PDF insieme)", exists("Pianta del secondo piano"))
    assertFalse("nessun foglio aperto", sheetOpen())
  }

  /**
   * F8.27c, B (Alessio, 28/11): sopra la foto, fra il suo bordo e il bordo del vetro, la X toglie. Il punto è 12 dp sopra la
   * foto, sulla verticale del centro del bersaglio: dentro il cerchio (a 20 dp dal suo centro) e dentro i 16 dp di vetro
   * che il vassoio ora tiene sopra gli allegati; prima il vetro finiva 6 dp sopra la foto e lì il tocco non arrivava.
   */
  private fun tapAboveThePhoto(label: String) {
    val tile = node(label).dp()
    tapAt(px(tile.right - 8f, tile.top - 12f))
  }

  /** Com'era prima della scelta B: l'allegato non chiede vetro sopra di sé (l'interruttore delle prove). */
  private fun withoutTrayRoom(block: () -> Unit) {
    composerAttachmentAsksTrayRoom = false
    try {
      block()
    } finally {
      composerAttachmentAsksTrayRoom = true
    }
  }

  @Test fun `Messaggio - sopra la foto, fra il suo bordo e il bordo del vetro, la X toglie`() {
    openMessageWithAttachments()
    tapAboveThePhoto("Foto 1")
    assertFalse("la foto è tolta dal punto 12 dp sopra di lei", exists("Foto 1"))
    assertTrue("il documento resta", exists("Documento 2"))
    assertFalse("nessun foglio aperto", sheetOpen())
  }

  @Test fun `Messaggio - com'era prima, senza vetro sopra la foto, lo stesso tocco non arriva`() = withoutTrayRoom {
    openMessageWithAttachments()
    tapAboveThePhoto("Foto 1")
    assertTrue("senza il vetro sopra, il tocco 12 dp sopra la foto non la toglie", exists("Foto 1"))
  }

  @Test fun `Aria - sopra la foto, fra il suo bordo e il bordo del vetro, la X toglie`() {
    openAssistantWithAttachments()
    tapAboveThePhoto("Pianta del secondo piano")
    assertFalse("gli allegati sono tolti (la scena toglie foto e PDF insieme)", exists("Pianta del secondo piano"))
    assertFalse("nessun foglio aperto", sheetOpen())
  }

  @Test fun `Aria - com'era prima, senza vetro sopra la foto, lo stesso tocco non arriva`() = withoutTrayRoom {
    openAssistantWithAttachments()
    tapAboveThePhoto("Pianta del secondo piano")
    assertTrue("senza il vetro sopra, il tocco 12 dp sopra la foto non la toglie", exists("Pianta del secondo piano"))
  }
}
