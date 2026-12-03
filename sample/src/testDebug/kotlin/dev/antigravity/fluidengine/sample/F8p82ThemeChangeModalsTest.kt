@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassMenuButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
 * F8.82 · Un menu o un modale dell'engine aperto durante un cambio di tema **resta aperto** e cambia colori sul posto, come
 * i menu di iOS quando cambia l'aspetto.
 *
 * Nelle riprese del 2/12 sul Tab S9 (F3.4b, scena 5), disinstallando Pampa Store col menu dell'avatar aperto, Mail passava
 * da scura a chiara (il tema segue lo Store) e il menu si chiudeva da solo. Qui la stessa barra della Posta (l'avatar con
 * `item(…, menu)`, F8.67) e l'host dei modali **dentro** il tema, come in Mail; il tema cambia come lo cambia lo Store:
 * lo Store se ne va (da scuro col vetro dello Store a chiaro senza vetro), torna lo scuro, cambia l'accento, il vetro va e
 * viene, il testo si ingrandisce e torna, il contrasto alto.
 *
 * Dopo ogni cambio, **in ogni fotogramma**, il pannello aperto è lo stesso (la stessa voce dell'host, visibile) e la sua
 * voce sta allo stesso posto (un pannello che si chiude e si riapre ripartirebbe dall'ancora). Il menu dell'avatar si
 * guarda anche coi pixel: in scuro è scuro, in chiaro è chiaro (cambia colori sul posto). Poi gli altri menu e modali
 * dell'engine: il menu «Altro» della barra, `FluidGlassMenuButton`, `FluidAlert` e `FluidGlassSheet`.
 */
// La prova legge le parole italiane di serie dell'engine («Altro»): Robolectric di serie è in en-US.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class F8p82ThemeChangeModalsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var modals: FluidGlassModalHostState

  /** Mail con lo Store: scura, l'accento e il vetro dello Store. */
  private val withStore = EngineSettings(
    themeMode = ThemeMode.DARK, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET,
    customAccentName = "#0a6bff", glassPreference = 0.3f,
  )

  /** Mail senza lo Store: il tema di sempre (qui chiaro, il sistema di Robolectric), niente vetro né accento dello Store. */
  private val withoutStore = EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)

  private var settings by mutableStateOf(withStore)
  private var alert by mutableStateOf(false)
  private var sheet by mutableStateOf(false)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Int) = repeat((ms + 15) / 16) { frame() }

  private fun accounts(): List<FluidContextAction> = listOf(
    FluidContextAction("Tutti gli account") {},
    FluidContextAction("Casella di prova") {},
  )

  @Composable
  private fun Avatar() = Box(Modifier.size(32.dp).background(Color(0xFF8A8F3C), CircleShape))

  /** La Posta di Mail: la barra dichiarata, l'host dei modali dentro il tema, e i modali che la prova apre. */
  private fun show(toolbar: FluidToolbarScope.() -> Unit, extra: @Composable () -> Unit = {}) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = settings) {
        val host = rememberFluidGlassModalHostState()
        modals = host
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Posta", toolbar = toolbar) {
              items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
            }
            extra()
            if (alert) {
              FluidAlert(
                onDismissRequest = { alert = false },
                title = "Eliminare la casella?",
                message = "Le mail restano sul server.",
                actions = listOf(FluidAlertAction("Annulla", { alert = false }), FluidAlertAction("Elimina", { alert = false })),
              )
            }
            FluidGlassSheet(visible = sheet, onDismissRequest = { sheet = false }, paneTitle = "Sincronizzazione") {
              Text("Aggiornato adesso", Modifier.padding(24.dp))
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    advance(900)
  }

  private fun node(name: String): SemanticsNode {
    val found = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes()
    return found.firstOrNull { SemanticsActions.OnClick in it.config }
      ?: error("TalkBack non trova un pulsante «$name»")
  }

  private fun tap(node: SemanticsNode) {
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    advance(900)
  }

  /** Il riquadro di [text] adesso, o null se non c'è. */
  private fun boundsOf(text: String): Rect? = compose.onAllNodes(
    hasText(text, substring = true) or hasContentDescription(text, substring = true), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** La luce media (0–255) di un riquadro della finestra. */
  private fun light(box: Rect): Float {
    val bitmap = window()
    val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
    val width = box.width.toInt().coerceIn(1, bitmap.width - left)
    val height = box.height.toInt().coerceIn(1, bitmap.height - top)
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, left, top, width, height)
    bitmap.recycle()
    return pixels.map { c -> 0.2126f * ((c shr 16) and 0xFF) + 0.7152f * ((c shr 8) and 0xFF) + 0.0722f * (c and 0xFF) }.average().toFloat()
  }

  /** I cambi del tema, come li fa lo Store: da dove si parte ([withStore]) a dove si arriva. */
  private val changes: List<Pair<String, EngineSettings>> = listOf(
    "lo Store se ne va (da scura col vetro dello Store a chiara senza)" to withoutStore,
    "torna lo scuro" to withoutStore.copy(themeMode = ThemeMode.DARK),
    "cambia l'accento" to withoutStore.copy(themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "#ff9500"),
    "arriva il vetro dello Store" to withoutStore.copy(themeMode = ThemeMode.DARK, glassPreference = 0.3f),
    "il vetro se ne va, e torna il chiaro" to withoutStore,
    "il testo al 130%" to withoutStore.copy(textScale = 1.3f),
    "il testo torna al 100%" to withoutStore,
    "il contrasto alto" to withoutStore.copy(highContrast = true),
    "torna lo Store" to withStore,
  )

  private class Broken(val change: String, val frame: Int, val why: String) {
    override fun toString() = "$change, fotogramma ${frame + 1}: $why"
  }

  /**
   * Con un pannello aperto che mostra [text], fa ogni cambio di [changes] e guarda 20 fotogrammi da lì: [text] c'è in ogni
   * fotogramma, la voce dell'host aperta prima è ancora lei e visibile, e [text] resta allo stesso posto (entro 2 px; non
   * quando cambia la grandezza del testo, che ingrandisce le righe e quindi sposta le scritte). Torna i fotogrammi rotti.
   * Se il pannello si chiudesse e si riaprisse, ripartirebbe dalla sua sorgente: non sarebbe allo stesso posto, e la voce
   * dell'host sarebbe un'altra. [onLight] è chiamata a riposo dopo ogni cambio, col tema scuro o no.
   */
  private fun survive(text: String, onLight: ((change: String, dark: Boolean) -> Unit)? = null): List<Broken> {
    val broken = ArrayList<Broken>()
    val entry = modals.entries.firstOrNull { it.visible }
    for ((change, next) in changes) {
      val before = boundsOf(text)
      assertTrue("prima di «$change» «$text» è aperto", before != null)
      val resized = next.textScale != settings.textScale
      compose.runOnUiThread { settings = next }
      for (i in 0 until 20) {
        frame()
        val now = boundsOf(text)
        when {
          now == null -> broken += Broken(change, i, "«$text» non c'è più")
          !resized && (kotlin.math.abs(now.top - before!!.top) > 2f || kotlin.math.abs(now.left - before.left) > 2f) ->
            broken += Broken(change, i, "«$text» si è spostato da $before a $now")
        }
        if (entry != null && (modals.entries.none { it === entry } || !entry.visible)) {
          broken += Broken(change, i, "il pannello dell'host non è più quello aperto")
        }
      }
      onLight?.invoke(change, next.themeMode == ThemeMode.DARK)
    }
    return broken
  }

  @Test fun `il menu dell'avatar resta aperto e cambia colori sul posto a ogni cambio di tema`() {
    show({
      button("cartelle", FluidIcons.Menu, "Cartelle", onClick = {}, placement = FluidToolbarPlacement.Navigation)
      item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = ::accounts) { Avatar() }
    })
    tap(node("Account"))
    assertTrue("il menu dell'avatar è aperto", boundsOf("Tutti gli account") != null)
    val lights = ArrayList<String>()
    var wrongSide = ""
    val broken = survive("Tutti gli account") { change, dark ->
      val row = boundsOf("Tutti gli account") ?: return@survive
      val value = light(row)
      val shown = "%.0f".format(value)
      lights += "$change: $shown"
      if (dark && value > 110f || !dark && value < 150f) wrongSide += "\n$change: luce $shown in ${if (dark) "scuro" else "chiaro"}"
    }
    assertTrue("il menu dell'avatar si è chiuso o spostato in ${broken.size} fotogrammi:\n${broken.joinToString("\n")}", broken.isEmpty())
    assertTrue("il menu non ha i colori del tema:$wrongSide\n${lights.joinToString("\n")}", wrongSide.isEmpty())
  }

  @Test fun `il menu Altro della barra e quello di FluidGlassMenuButton restano aperti a ogni cambio di tema`() {
    show({
      overflow {
        button("segna", FluidIcons.Menu, "Segna tutte come lette", onClick = {})
        button("vuota", FluidIcons.Menu, "Vuota il cestino", onClick = {})
      }
    }) {
      Box(Modifier.fillMaxSize().padding(bottom = 120.dp), contentAlignment = Alignment.BottomCenter) {
        FluidGlassMenuButton(
          actions = { listOf(FluidContextAction("Ordina per data") {}, FluidContextAction("Ordina per mittente") {}) },
          onClick = {},
          text = "Ordina",
        )
      }
    }
    tap(node("Altro"))
    val overflow = survive("Vuota il cestino")
    assertTrue("il menu «Altro» si è chiuso o spostato in ${overflow.size} fotogrammi:\n${overflow.joinToString("\n")}", overflow.isEmpty())
    // Chiuso quello, si apre il menu del tasto (la pressione lunga: l'azione che TalkBack offre).
    compose.runOnUiThread { modals.dismissTop() }
    advance(900)
    val button = compose.onAllNodesWithText("Ordina").fetchSemanticsNodes().first { SemanticsActions.OnLongClick in it.config }
    compose.runOnUiThread { button.config[SemanticsActions.OnLongClick].action?.invoke() }
    advance(900)
    val menu = survive("Ordina per mittente")
    assertTrue("il menu di FluidGlassMenuButton si è chiuso o spostato in ${menu.size} fotogrammi:\n${menu.joinToString("\n")}", menu.isEmpty())
  }

  @Test fun `l'avviso e il foglio di vetro restano aperti, fermi, a ogni cambio di tema`() {
    show({ button("cartelle", FluidIcons.Menu, "Cartelle", onClick = {}, placement = FluidToolbarPlacement.Navigation) })
    compose.runOnUiThread { alert = true }
    advance(900)
    val alerts = survive("Le mail restano sul server")
    assertTrue("l'avviso si è chiuso o spostato in ${alerts.size} fotogrammi:\n${alerts.joinToString("\n")}", alerts.isEmpty())
    compose.runOnUiThread { alert = false }
    advance(900)
    compose.runOnUiThread { sheet = true }
    advance(1_200)
    val sheets = survive("Aggiornato adesso")
    assertTrue("il foglio si è chiuso o spostato in ${sheets.size} fotogrammi:\n${sheets.joinToString("\n")}", sheets.isEmpty())
  }
}
