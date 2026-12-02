package dev.antigravity.fluidengine.sample.bottom

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.dynamic.DynamicElementsPage
import dev.antigravity.fluidengine.sample.dynamic.DynamicScene
import dev.antigravity.fluidengine.sample.dynamic.SelectionSceneTags
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * F8.76 · M-88 di Pampa Mail: dalla R18 la capsula delle azioni della selezione, sul telefono, era **senza vetro**: le
 * azioni di [FluidSelectionActions.mail] prendevano il posto della pillola, strette al centro, come icone nude sopra la
 * lista (`r18-telefono-chiaro-selezione-capsula.png` di Mail). Sulla R17 corta il vetro c'era.
 *
 * La pagina sotto la barra è un colore pieno e saturo ([PageColor]): dove c'è il vetro il pixel cambia (la tinta del
 * vetro, chiara in chiaro e scura in scuro, la rifrazione, il bordo), dove non c'è resta la pagina. Si guarda una striscia
 * in cima a ogni tasto delle azioni, sopra l'icona (dentro il vetro, lontano dai bordi tondi e dai glifi), e la si
 * confronta riga per riga con la pagina **accanto**, alla stessa altezza e fuori dal vetro (in scuro il fondo della pagina
 * scurisce verso la barra: il confronto alla stessa riga lo toglie). La differenza media (somma dei tre canali) è 0 senza
 * vetro e da 24 in su col vetro (il vetro scuro sul verde è il più vicino alla pagina). Il controllo: la stessa misura
 * sulla pagina nuda, più in alto, dà ~0. Le catture in `sample/build/catture-f8p76/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xhdpi")
class F8p76SelectionGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val selection = FluidSelectionState<Int>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun capture(rect: Rect): Bitmap {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(),
      rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    return bitmap
  }

  private fun save(name: String, rect: Rect) {
    val dir = File("build/catture-f8p76").apply { mkdirs() }
    val bitmap = capture(rect)
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
  }

  private val window: Rect get() {
    val view = compose.activity.window.decorView
    return Rect(0f, 0f, view.width.toFloat(), view.height.toFloat())
  }

  /** Il basso della finestra: la barra (o la barra delle azioni) e un po' di pagina sopra. */
  private val bottom: Rect get() = window.let { Rect(it.left, it.bottom - 220 * density, it.right, it.bottom) }

  private val density get() = compose.activity.resources.displayMetrics.density

  /** La striscia in cima a un tasto: dentro il vetro, sopra il glifo, lontano dai bordi tondi. */
  private fun strip(button: Rect, shiftUp: Float = 0f): Rect = Rect(
    button.left + button.width * 0.25f, button.top + button.height * 0.06f - shiftUp,
    button.right - button.width * 0.25f, button.top + button.height * 0.22f - shiftUp,
  )

  /**
   * Quanto [rect] si stacca dalla pagina della colonna [referenceX] (fuori dal vetro), riga per riga: la media della
   * somma delle differenze dei tre canali. 0 dove la striscia è pagina nuda.
   */
  private fun contrast(rect: Rect, referenceX: Float): Float {
    val strip = capture(rect)
    val reference = capture(Rect(referenceX, rect.top, referenceX + 1f, rect.bottom))
    var total = 0L
    for (y in 0 until minOf(strip.height, reference.height)) {
      val r = reference.getPixel(0, y)
      for (x in 0 until strip.width) {
        val p = strip.getPixel(x, y)
        total += abs((p shr 16 and 0xff) - (r shr 16 and 0xff)) + abs((p shr 8 and 0xff) - (r shr 8 and 0xff)) +
          abs((p and 0xff) - (r and 0xff))
      }
    }
    val mean = total.toFloat() / (strip.width * minOf(strip.height, reference.height)).coerceAtLeast(1)
    strip.recycle()
    reference.recycle()
    return mean
  }

  /**
   * Il vetro nuovo come su un dispositivo sano, tranne i programmi a otto lastre (i gruppi della barra in alto in
   * selezione): il compilatore AGSL di Robolectric li rifiuta («program is too large») e la `PixelCopy` cadeva. Le
   * lastre semplici, come i pannelli della tab bar, restano `Liquid`. Vedi `F8p60AudioPlayButtonTest`.
   */
  private fun glass(liquid: Boolean) {
    if (liquid) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"))
    else FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  private val toolbar: FluidToolbarScope.() -> Unit = {
    if (selection.isActive) {
      selection(selection, 1, null, { selection.clear() },
        actions = FluidSelectionActions.mail(onDelete = {}, onArchive = {}, onMarkRead = {}))
    } else {
      selectButton({ selection.select(7) })
    }
  }

  @Composable private fun Page() {
    FluidScreen(title = "Posta", toolbar = toolbar) {
      item { Box(Modifier.fillMaxWidth().height(2400.dp).background(PageColor)) }
    }
  }

  private fun direct(mode: ThemeMode, folded: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
        val chrome = rememberFluidChromeController()
        ProvideFluidChrome(chrome, 80.dp, remember { FluidScrollToTopBus() }) {
          Box(Modifier.fillMaxSize()) {
            Page()
            FluidFloatingTabBar(selectedTabKey = "posta",
              scrollConnection = rememberFluidFloatingTabBarScrollConnection(initialIsInline = folded),
              modifier = Modifier.align(Alignment.BottomCenter).testTag("navigazione"),
              backdrop = chrome.activeBackdrop.value ?: rememberGlassBackdrop()) {
              tab("posta", { Text("Posta") }, { FluidIcon(FluidIcons.Home, null) }, {})
              tab("album", { Text("Album") }, { FluidIcon(FluidIcons.GridView, null) }, {})
              standaloneTab("star", { FluidIcon(FluidIcons.Favorite, "Preferito") }, FluidTabRole.Prominent, {})
            }
          }
        }
      }
    }
  }

  private fun adaptive(mode: ThemeMode) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
        FluidAdaptiveNavigation(listOf(FluidTabItem("posta", "Posta", FluidIcons.Home),
          FluidTabItem("album", "Album", FluidIcons.GridView)), "posta", {}) {
          FluidListDetailScaffold(ambient = null, list = { Page() }, detail = { Text("Dettaglio") })
        }
      }
    }
  }

  /** Entra in selezione e misura la striscia di vetro di ogni tasto delle azioni. */
  private fun actionsStandOnGlass(tag: String, liquid: Boolean, reference: (List<Rect>) -> Float = ::besideTheGlass,
    open: () -> Unit) {
    glass(liquid)
    open()
    advance(800)
    save("$tag-prima", bottom)
    compose.onNodeWithContentDescription("Seleziona").performClick()
    // Il viaggio dura 535 ms: tre fermi a metà strada, per le catture.
    for (i in 1..3) { advance(160); save("$tag-viaggio-$i", bottom) }
    advance(320)
    save("$tag-selezione", bottom)
    val buttons = listOf("Segna come letti", "Archivia", "Elimina").map {
      compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInWindow
    }
    val x = reference(buttons)
    for ((label, button) in listOf("Segna come letti", "Archivia", "Elimina").zip(buttons)) {
      val bare = contrast(strip(button, shiftUp = 3f * button.height), x)
      val glass = contrast(strip(button), x)
      println("F8.76 $tag «$label» ${button.left.roundToInt()}…${button.right.roundToInt()} × " +
        "${button.top.roundToInt()}…${button.bottom.roundToInt()} px: pagina nuda ${"%.1f".format(bare)}, " +
        "sotto il tasto ${"%.1f".format(glass)}")
      assertTrue("$tag «$label»: il controllo sulla pagina nuda dà ~0 (${"%.1f".format(bare)})", bare < 4f)
      assertTrue("$tag «$label»: sotto il tasto c'è il vetro (differenza dalla pagina ${"%.1f".format(glass)}, " +
        "senza vetro 0)", glass > 10f)
    }
  }

  /** La pagina a sinistra della capsula, a una volta e mezza l'altezza dei tasti: fuori dal vetro e dalla sua ombra. */
  private fun besideTheGlass(buttons: List<Rect>): Float = buttons.minOf { it.left } - 1.5f * buttons.first().height

  /** Col rail le azioni stanno ai due capi della barra della lista: la pagina nello spazio flessibile fra i gruppi. */
  private fun betweenTheGroups(buttons: List<Rect>): Float = (buttons[0].right + buttons[1].left) / 2f

  @Test fun direttaChiaro() = actionsStandOnGlass("diretta-chiaro", liquid = true) { direct(ThemeMode.LIGHT, false) }

  @Test fun direttaScuro() = actionsStandOnGlass("diretta-scuro", liquid = true) { direct(ThemeMode.DARK, false) }

  @Test fun direttaRipiegata() = actionsStandOnGlass("diretta-ripiegata", liquid = true) { direct(ThemeMode.LIGHT, true) }

  @Test fun direttaVetroDiPrima() = actionsStandOnGlass("diretta-classic", liquid = false) { direct(ThemeMode.LIGHT, false) }

  @Test fun adattivaChiaro() = actionsStandOnGlass("adattiva-chiaro", liquid = true) { adaptive(ThemeMode.LIGHT) }

  @Test fun adattivaScuro() = actionsStandOnGlass("adattiva-scuro", liquid = true) { adaptive(ThemeMode.DARK) }

  /** Il tablet: col rail le azioni stanno nella barra in basso della lista, coi vetri loro (non si trasforma niente). */
  @Test @Config(qualifiers = "it-w800dp-h900dp-xhdpi")
  fun tabletColRail() = actionsStandOnGlass("tablet-rail", liquid = true, reference = ::betweenTheGroups) {
    adaptive(ThemeMode.LIGHT)
  }

  /** La galleria («Elementi dinamici» › «Posta in arrivo»): solo le catture, chiaro e scuro, per il rapporto. */
  private fun gallery(tag: String, mode: ThemeMode) {
    glass(liquid = true)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = mode) }) {
        DynamicElementsPage(onBack = {}, initial = DynamicScene.SelectionMail)
      }
    }
    advance(800)
    save("$tag-prima", window)
    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
    compose.onNodeWithTag(SelectionSceneTags.message(1)).performClick()
    advance(400)
    save("$tag-selezione", window)
  }

  @Test fun galleriaChiaro() = gallery("galleria-chiaro", ThemeMode.LIGHT)

  @Test fun galleriaScuro() = gallery("galleria-scuro", ThemeMode.DARK)

  private companion object {
    val PageColor = Color(0xFF1E883C)
  }
}
