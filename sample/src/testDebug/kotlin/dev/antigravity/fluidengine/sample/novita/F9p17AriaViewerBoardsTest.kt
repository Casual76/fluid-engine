package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNote
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * F9.17 · Le catture di «Chiedi ad Aria» sopra un file, per le tavole: il visore vero con **una foto vera** (il lancio
 * della galleria) e **un PDF finto** (al PC il motore dei PDF non c'è: sei pagine bianche con le righe), nel foglio e a
 * tutto schermo, in chiaro e in scuro, in formato telefono (412 × 915 dp, xhdpi). Vanno in `sample/build/f9p17-pixels/`
 * (o in `F9P17_TAVOLE`).
 *
 * Ogni cattura controlla anche la sua misura: il campo sopra la capsula, la riga del perché sopra la capsula. C'è anche
 * **il ripiego** che Pampa Archive voleva provare (una `Box` attorno al visore, la superficie accanto), per vederlo
 * accanto allo slot: lì il campo finisce sopra la capsula degli strumenti.
 *
 * Il vetro al PC è quello di ripiego (i verdetti degli shader sono rifiutati: col vetro vero il contenitore fuso della
 * superficie non si disegna in Robolectric): le distanze sono quelle vere, la resa del vetro si guarda sul dispositivo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p17AriaViewerBoardsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("F9P17_TAVOLE") ?: "build/f9p17-pixels")
  private var dark by mutableStateOf(false)
  private var epoch by mutableIntStateOf(0)
  private var keyboardDp by mutableIntStateOf(0)
  private var root: View? = null

  private lateinit var aria: FluidAskAriaState
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  private var unavailable by mutableStateOf<FluidAskAriaUnavailable?>(null)

  private val question = "Che cosa c'è in questo file?"
  private fun reading(photo: Boolean) = FluidAskAriaTurn("prova", question, FluidAriaState.UsingTools, status = if (photo) "Guardo la foto…" else "Leggo il file…")
  private fun done(photo: Boolean) = FluidAskAriaTurn(
    "prova", question, FluidAriaState.Done, answer = if (photo) F9p17PhotoAnswer else F9p17NotesAnswer, workMillis = 3200,
    notes = listOf(FluidAskAriaNote(if (photo) "Aria ha guardato la foto «Lancio.jpg»" else "Aria ha letto le 6 pagine di «Quaderno di campo.pdf»", FluidAskAriaNoteKind.Info)),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  private fun insets(imeDp: Int = keyboardDp) {
    compose.runOnUiThread {
      keyboardDp = imeDp
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 48, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeDp * 2))
        .setVisible(WindowInsetsCompat.Type.ime(), imeDp > 0)
        .build()
      root?.let { ViewCompat.dispatchApplyWindowInsets(it, bars) }
    }
    advance(600)
  }

  private fun settle() {
    insets()
    advance(1800)
  }

  private fun shot(name: String) {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    try {
      // Due copie: in Robolectric la finestra si disegna solo qui, e il primo disegno di un vetro grande può non avere
      // ancora la sua cattura. La seconda copia è quella buona.
      repeat(2) { pass ->
        var status = PixelCopy.ERROR_UNKNOWN
        compose.runOnUiThread {
          PixelCopy.request(window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { status = it }, Handler(Looper.getMainLooper()))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, status)
        if (pass == 0) advance(64)
      }
      File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } finally {
      bitmap.recycle()
    }
  }

  /** Sei pagine bianche con un titolo e delle righe: il posto del PDF, che al PC non si può aprire davvero. */
  private class PaperPages : FluidPageSource {
    override val count = 6

    override suspend fun size(index: Int) = IntSize(595, 842)

    override suspend fun render(index: Int, target: IntSize): ImageBitmap {
      val bitmap = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(bitmap)
      canvas.drawColor(android.graphics.Color.WHITE)
      val ink = Paint().apply { color = android.graphics.Color.rgb(48, 52, 62) }
      val soft = Paint().apply { color = android.graphics.Color.rgb(176, 181, 194) }
      val w = target.width.toFloat()
      val h = target.height.toFloat()
      canvas.drawRect(w * 0.10f, h * 0.08f, w * 0.62f, h * 0.105f, ink)
      var y = h * 0.16f
      var line = 0
      while (y < h * 0.9f) {
        val end = if (line % 5 == 4) 0.55f else 0.90f
        canvas.drawRect(w * 0.10f, y, w * end, y + h * 0.009f, soft)
        y += h * (if (line % 5 == 4) 0.05f else 0.028f)
        line++
      }
      return bitmap.asImageBitmap()
    }
  }

  private val names = listOf("Lancio.jpg", "Quaderno di campo.pdf")

  @Composable
  private fun Viewer(sheet: Boolean, slot: Boolean, start: Int, overlay: @Composable BoxScope.(GlassBackdropState) -> Unit) {
    val state = aria
    val paper = remember { FluidViewerContent.Pages(PaperPages()) }
    val photo = remember {
      FluidViewerContent.Image(1.5f) {
        Image(painterResource(R.drawable.viewer_rocket), null, Modifier.fillMaxSize().testTag("foto"), contentScale = ContentScale.Crop)
      }
    }
    val content: (Int) -> FluidViewerContent = { if (it == 0) photo else paper }
    // Il posto della goccia: un tasto della barra del visore, con la Perla dentro.
    val toolbar: FluidToolbarScope.(Int) -> Unit = {
      item("aria", "Chiedi ad Aria", onClick = { state.onHome() }) { FluidAskAriaHomeMark(state, announce = false, unavailable = unavailable) }
    }
    val tools: FluidViewerToolsScope.() -> Unit = { tool("annota", FluidIcons.Edit, "Annota") { Box(Modifier.fillMaxSize()) } }
    FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo(names[it])) }) {
      val viewer: @Composable (@Composable BoxScope.(GlassBackdropState) -> Unit) -> Unit = { inside ->
        if (sheet) {
          FluidFileViewer(2, initial = start, content = content, toolbar = toolbar, tools = tools, onBack = {}, onDismissRequest = {},
            presentation = FluidViewerPresentation.Sheet, overlay = inside)
        } else {
          FluidFileViewer(2, initial = start, content = content, toolbar = toolbar, tools = tools, onBack = {}, overlay = inside)
        }
      }
      if (slot) {
        viewer(overlay)
      } else {
        // Il ripiego di Pampa Archive: una scatola attorno al visore con un fondale dell'app, e la superficie accanto.
        val glass = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(glass)) { viewer {} }
          overlay(glass)
        }
      }
    }
  }

  private fun mount(sheet: Boolean, start: Int, slot: Boolean = true) {
    compose.setContent {
      val settings = remember(dark) { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }
      FluidTheme(settings) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().testTag("schermo")) {
            key(epoch) {
              // La pagina dell'app sotto il foglio.
              Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF101115) else Color(0xFFEFEFF4)))
              val state = rememberFluidAskAriaState()
              aria = state
              Viewer(sheet, slot, start) { glass ->
                FluidAskAria(state = state, turn = turn, backdrop = glass, onSend = {}, onCopy = {}, onContinue = {},
                  suggestions = listOf("Che cosa c'è in questo file?", "Riassumilo"))
              }
            }
            FluidGlassModalHost(state = host, backdrop = null)
            // La tastiera finta sta sopra tutto, come quella vera: anche sopra il foglio, che lo disegna l'host dei modali.
            if (keyboardDp > 0) {
              Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(keyboardDp.dp).background(if (dark) Color(0xFF1B1D24) else Color(0xFFDDE1EA)))
            }
          }
        }
      }
    }
    advance(400)
    insets(0)
    advance(1500)
  }

  private val px: Float get() = root!!.resources.displayMetrics.density
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun described(label: String): List<SemanticsNode> = compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes()

  /** La cima della capsula in basso: il tasto dello strumento. */
  private fun capsuleTop(): Float = described("Annota").first().boundsInRoot.top

  private fun call() {
    compose.onAllNodesWithContentDescription("Chiedi ad Aria").onFirst().performClick()
    advance(900)
    settle()
  }

  private fun hideControls() {
    val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions), useUnmergedTree = true).fetchSemanticsNodes()
    val action = nodes.flatMap { it.config[SemanticsActions.CustomActions] }.first { it.label == "Nascondi controlli" }
    compose.runOnUiThread { action.action() }
    advance(1200)
    settle()
  }

  /** Lo stesso stato in chiaro e in scuro: per lo scuro il visore rinasce da capo e i passi si rifanno. */
  private fun both(name: String, sheet: Boolean, start: Int, slot: Boolean = true, steps: () -> Unit, check: () -> Unit = {}) {
    fun reset() {
      turn = null
      unavailable = null
      keyboardDp = 0
    }
    reset()
    dark = false
    mount(sheet, start, slot)
    steps()
    settle()
    check()
    shot("$name-chiaro")
    compose.runOnUiThread {
      reset()
      dark = true
      epoch++
    }
    advance(400)
    insets(0)
    advance(1500)
    steps()
    settle()
    check()
    shot("$name-scuro")
  }

  private fun aboveCapsule(tag: String) {
    val glass = bounds(tag)
    val top = capsuleTop()
    assertTrue("sopra la capsula degli strumenti: il fondo ${glass.bottom / px} dp, la cima del tasto ${top / px} dp", glass.bottom <= top + 1f)
  }

  @Test fun `1 - nel foglio, una foto - il campo sopra la capsula`() = both("1-foto-foglio-campo", sheet = true, start = 0,
    steps = { call() }, check = { aboveCapsule(FluidAskAriaTags.Glass) })

  @Test fun `2 - nel foglio, una foto - il campo sopra la tastiera`() = both("2-foto-foglio-tastiera", sheet = true, start = 0,
    steps = {
      call()
      insets(imeDp = 300)
    },
    check = { assertEquals(308f, (bounds("schermo").bottom - bounds(FluidAskAriaTags.Glass).bottom) / px, 0.6f) })

  @Test fun `3 - nel foglio, una foto - la risposta nello stesso vetro`() = both("3-foto-foglio-risposta", sheet = true, start = 0,
    steps = {
      turn = done(photo = true)
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = {
      assertTrue(exists(FluidAskAriaTags.Answer))
      aboveCapsule(FluidAskAriaTags.Glass)
    })

  @Test fun `4 - a tutto schermo, un PDF - Aria legge il file`() = both("4-pdf-schermo-legge", sheet = false, start = 1,
    steps = {
      turn = reading(photo = false)
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = {
      assertTrue(exists(FluidAskAriaTags.Pill))
      aboveCapsule(FluidAskAriaTags.Glass)
    })

  @Test fun `5 - a tutto schermo, un PDF - la risposta`() = both("5-pdf-schermo-risposta", sheet = false, start = 1,
    steps = {
      turn = done(photo = false)
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = { aboveCapsule(FluidAskAriaTags.Glass) })

  @Test fun `6 - le barre nascoste - la superficie resta dov'è`() {
    var before: Rect? = null
    both("6-pdf-schermo-barre-nascoste", sheet = false, start = 1,
      steps = {
        turn = done(photo = false)
        Snapshot.sendApplyNotifications()
        advance(400)
        call()
        before = bounds(FluidAskAriaTags.Glass)
        hideControls()
      },
      check = {
        assertTrue("le barre sono nascoste", described("Annota").isEmpty())
        assertEquals("la superficie non salta", before, bounds(FluidAskAriaTags.Glass))
      })
  }

  @Test fun `7 - la goccia spenta - PampAI manca`() = both("7-spenta-installa", sheet = true, start = 0,
    steps = {
      unavailable = FluidAskAriaUnavailable("PampAI non c'è", "Installa PampAI") {}
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = {
      assertFalse("il campo non si apre", aria.isOpen)
      assertTrue(exists(FluidAskAriaTags.UnavailableAction))
      aboveCapsule(FluidAskAriaTags.Unavailable)
    })

  @Test fun `8 - la goccia spenta - un file della cartella sicura`() = both("8-spenta-cartella-sicura", sheet = false, start = 1,
    steps = {
      unavailable = FluidAskAriaUnavailable("Aria non legge i file della cartella sicura")
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = {
      assertFalse(aria.isOpen)
      assertFalse("niente da fare: nessun tasto", exists(FluidAskAriaTags.UnavailableAction))
      aboveCapsule(FluidAskAriaTags.Unavailable)
    })

  @Test fun `9 - il ripiego a confronto - il campo finisce sopra la capsula`() = both("9-ripiego-campo-sulla-capsula", sheet = false, start = 1, slot = false,
    steps = {
      turn = done(photo = false)
      Snapshot.sendApplyNotifications()
      advance(400)
      call()
    },
    check = {
      // Qui non c'è lo slot: la superficie si appoggia al fondo dello schermo, dove sta la capsula.
      val glass = bounds(FluidAskAriaTags.Glass)
      assertTrue("col ripiego il campo copre la capsula: il fondo ${glass.bottom / px} dp, la cima del tasto ${capsuleTop() / px} dp", glass.bottom > capsuleTop())
    })
}
