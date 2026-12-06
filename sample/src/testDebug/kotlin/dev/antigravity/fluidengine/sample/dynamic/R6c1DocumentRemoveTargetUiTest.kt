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
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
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
 * R6-C1, scelta di Alessio del 30/11/2026 (domanda 3 della review R6 W1 di Opus): **la X di un documento nel vassoio degli
 * allegati è quella di una foto**, come Messaggi di iOS: il cerchio scuro da 22 dp con la X bianca nell'angolo in alto a
 * destra (a 5 dp dai bordi), e il bersaglio da 48 dp della foto (F8.27c): un cerchio col centro 8 dp dentro l'angolo, che
 * sporge di 16 dp a destra e sopra. Prima un documento aveva una X nuda in fondo alla riga, col bersaglio dentro il
 * riquadro. Il centro del documento lo apre, il nome non passa sotto il cerchio, il vicino non entra nel bersaglio.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class R6c1DocumentRemoveTargetUiTest {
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
          Box(Modifier.fillMaxSize().background(Color.White)) {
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

  private fun SemanticsNode.dp(): Rect = boundsInRoot.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }

  private fun px(x: Float, y: Float) = Offset(x * density, y * density)

  private fun node(description: String): SemanticsNode =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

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

  private fun expectTap(what: String, at: Offset, removed: MutableList<String>, opened: MutableList<String>,
                        open: String? = null, remove: String? = null) {
    val r = removed.size
    val o = opened.size
    tapAt(px(at.x, at.y))
    assertEquals("$what (${at.x}, ${at.y} dp): tolti", listOfNotNull(remove), removed.drop(r))
    assertEquals("$what (${at.x}, ${at.y} dp): aperti", listOfNotNull(open), opened.drop(o))
  }

  private fun Offset.distanceTo(other: Offset): Float = (this - other).getDistance()

  /** Un documento col nome lungo (va su due righe) e, accanto, una foto. */
  private fun showTray(direction: LayoutDirection, removed: MutableList<String>, opened: MutableList<String>) = show(direction) {
    Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 80.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      FluidComposerAttachment(Document, onRemove = { removed += Document }, onOpen = { opened += Document },
        style = FluidComposerAttachmentStyle.File) { Box(Modifier.fillMaxSize().background(Color(0xFFE8E2D6))) }
      FluidComposerAttachment("Foto 2", onRemove = { removed += "Foto 2" }, onOpen = { opened += "Foto 2" },
        style = FluidComposerAttachmentStyle.Photo) { Box(Modifier.fillMaxSize().background(Color(0xFF4A6FA5))) }
    }
  }

  @Test fun `la X di un documento sta nell'angolo come quella di una foto, col bersaglio che sporge verso fuori`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    showTray(LayoutDirection.Ltr, removed, opened)
    val tile = node(Document).dp()
    val x = node("Togli $Document").dp()
    assertEquals("il bersaglio della X è largo 48 dp", 48f, x.width, 0.5f)
    assertEquals("il bersaglio della X è alto 48 dp", 48f, x.height, 0.5f)
    assertEquals("sporge a destra del documento di 16 dp: $x, documento $tile", 16f, x.right - tile.right, 0.5f)
    assertEquals("sporge sopra il documento di 16 dp: $x, documento $tile", 16f, tile.top - x.top, 0.5f)
    val t = Offset(tile.right - 8f, tile.top + 8f)
    assertEquals("il cerchio del bersaglio è centrato nel tasto", x.center.x, t.x, 0.5f)
    assertEquals("il cerchio del bersaglio è centrato nel tasto", x.center.y, t.y, 0.5f)

    // Il nome, anche su due righe, si ferma prima del cerchio della X (22 dp a 5 dp dal bordo destro).
    val name = compose.onAllNodesWithText(Document, useUnmergedTree = true).fetchSemanticsNodes().single().dp()
    assertTrue("il nome passa sotto il cerchio della X: $name, documento $tile", name.right <= tile.right - 27f + 0.5f)

    // Il centro, e il nome, aprono il documento; il cerchio e il bersaglio fuori dal riquadro lo tolgono.
    expectTap("il centro del documento", tile.center, removed, opened, open = Document)
    expectTap("il nome", name.center, removed, opened, open = Document)
    val disc = Offset(tile.right - 16f, tile.top + 16f)
    expectTap("il cerchio della X", disc, removed, opened, remove = Document)
    expectTap("la X, sopra il documento", Offset(t.x, t.y - 21f), removed, opened, remove = Document)
    expectTap("la X, a destra del documento", Offset(t.x + 21f, t.y), removed, opened, remove = Document)

    // La foto accanto non entra nel bersaglio, e le due X non si toccano.
    val photo = node("Foto 2").dp()
    assertFalse("la X del documento non entra nella foto: $x, $photo", overlaps(x, photo))
    assertFalse("le due X non si toccano", overlaps(x, node("Togli Foto 2").dp()))
    expectTap("il bordo sinistro della foto accanto", Offset(photo.left + 4f, photo.top + 20f), removed, opened, open = "Foto 2")

    // TalkBack: il riquadro col nome (un tasto che apre), poi la X «Togli …» (un tasto che toglie).
    val tileNode = node(Document)
    assertTrue("il riquadro apre", SemanticsActions.OnClick in tileNode.config)
    val xNode = node("Togli $Document")
    assertTrue("la X toglie", SemanticsActions.OnClick in xNode.config)
    assertEquals(Role.Button, xNode.config.getOrNull(SemanticsProperties.Role))
  }

  @Test fun `da destra a sinistra la X del documento sta in alto a sinistra e sporge verso sinistra`() {
    val removed = mutableListOf<String>()
    val opened = mutableListOf<String>()
    showTray(LayoutDirection.Rtl, removed, opened)
    val tile = node(Document).dp()
    val x = node("Togli $Document").dp()
    assertEquals("sporge a sinistra del documento di 16 dp: $x, documento $tile", 16f, tile.left - x.left, 0.5f)
    assertEquals("sporge sopra il documento di 16 dp: $x, documento $tile", 16f, tile.top - x.top, 0.5f)
    expectTap("il cerchio della X", Offset(tile.left + 16f, tile.top + 16f), removed, opened, remove = Document)
    expectTap("il centro del documento", tile.center, removed, opened, open = Document)
  }

  @Test fun `il cerchio della X del documento e' scuro con la X bianca, come sopra una foto`() {
    val well = Color(0xFFE8E2D6)
    // Come la prova dei pixel della foto (F8.27c): l'orologio che va da sé, e la fotografia di `PixelCopy`.
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
          Row(Modifier.padding(start = 24.dp, top = 80.dp)) {
            FluidComposerAttachment(Document, onRemove = {}, onOpen = {}, style = FluidComposerAttachmentStyle.File) {
              Box(Modifier.fillMaxSize().background(well))
            }
          }
        }
      }
    }
    compose.waitForIdle()
    val tile = node(Document).boundsInWindow.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }
    val screen = capture()
    fun at(x: Float, y: Float): Int = screen.getPixel((x * density).roundToInt(), (y * density).roundToInt())
    fun sum(c: Int) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
    fun close(a: Int, b: Int, tolerance: Int = 12) =
      listOf(16, 8, 0).all { s -> abs(((a shr s) and 0xFF) - ((b shr s) and 0xFF)) <= tolerance }
    // Sopra il centro del cerchio, fra i bracci della X, il velo scuro; al centro la X bianca.
    val veil = at(tile.right - 16f, tile.top + 9f)
    assertTrue("il velo del cerchio è scuro sul documento: %08x".format(veil), sum(veil) < 3 * 0x80)
    assertTrue("al centro del cerchio la X bianca: %08x".format(at(tile.right - 16f, tile.top + 16f)),
      sum(at(tile.right - 16f, tile.top + 16f)) > 450)
    // Nello spazio della X a destra del riquadro e sopra di lui niente: il fondo bianco.
    assertTrue("a destra del documento il fondo", close(at(tile.right + 10f, tile.top + 16f), Color.White.toArgb()))
    assertTrue("sopra il documento il fondo", close(at(tile.right - 16f, tile.top - 10f), Color.White.toArgb()))
  }

  /** La finestra intera, con `PixelCopy` (come `F8p27cPhotoRemoveTargetUiTest`). */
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

  private companion object {
    const val Document = "Relazione di laboratorio sul primo trimestre.pdf"
  }
}
