package dev.antigravity.fluidengine.sharein

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.util.function.Consumer
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · E-172, E-163 · La sfumatura «c'è altro» al pixel: in fondo alla fascia si vede il materiale del foglio, quello che
 * c'è subito oltre, e in cima il contenuto; in mezzo si passa dall'uno all'altro.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w750dp-h1100dp-xhdpi")
class R39ShareMoreFadeTest(private val theme: ThemeMode, private val blur: Boolean) {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun show(direction: LayoutDirection = LayoutDirection.Ltr, count: Int = 8, named: Boolean = false) {
    val activity = compose.activity
    val manager = object : WindowManager by activity.windowManager {
      override fun isCrossWindowBlurEnabled() = blur
      override fun addCrossWindowBlurEnabledListener(callback: Consumer<Boolean>) = callback.accept(blur)
      override fun removeCrossWindowBlurEnabledListener(callback: Consumer<Boolean>) = Unit
    }
    val context = object : ContextWrapper(activity) {
      override fun getSystemService(name: String): Any? = if (name == Context.WINDOW_SERVICE) manager else super.getSystemService(name)
    }
    val files = (1..count).map { FluidIncomingFile(Uri.parse("content://share.example/$it"), "application/pdf", "Vacanza al mare con tutta la famiglia $it.pdf", 5_000_000L) }
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Files(files)
      copies = files.map { FluidCopiedFile(it, File(requireNotNull(it.name)), null) }
      phase = FluidShareInPhase.Ready
    }
    val targets = (1..14).map { FluidShareInDestination("$it", "Cartella $it") }
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false), systemBars = false) {
        Box(Modifier.fillMaxSize().background(if (theme == ThemeMode.LIGHT) Color.White else Color.Black)) {
          CompositionLocalProvider(LocalContext provides context, LocalLayoutDirection provides direction) {
            FluidShareInSheet(state, targets, { _, _ -> }, {}, "Archivio", editableName = named)
          }
        }
      }
    }
    compose.waitForIdle()
    // La barra dei gesti: sotto l'elenco resta del foglio da confrontare.
    insets()
  }

  private fun insets(keyboard: Int = 0) {
    val insets = WindowInsetsCompat.Builder()
      .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
      .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
      .setVisible(WindowInsetsCompat.Type.systemBars(), true)
      .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0)
      .build()
    compose.runOnIdle {
      ViewCompat.dispatchApplyWindowInsets(compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), insets)
    }
    compose.waitForIdle()
  }

  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow

  private fun <T> pixels(read: (Bitmap) -> T): T {
    val view = compose.activity.window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    try {
      var result = -1
      PixelCopy.request(compose.activity.window, image, { result = it }, Handler(Looper.getMainLooper()))
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals(PixelCopy.SUCCESS, result)
      return read(image)
    } finally {
      image.recycle()
    }
  }

  /** Il canale più lontano fra due pixel. */
  private fun gap(a: Int, b: Int): Int = maxOf(
    abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
    abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
    abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
  )

  /** [line] va dal contenuto al foglio: il primo è fuori dalla fascia, l'ultimo è il primo pixel oltre il contenuto. */
  private fun check(name: String, line: List<Int>) {
    val content = line.first()
    val panel = line.last()
    val steps = line.dropLast(1).map { gap(it, panel) }
    println("$name $theme sfocatura=$blur · contenuto-foglio ${gap(content, panel)}, ultimo ${steps.last()}, passi $steps")
    assertTrue("il contenuto si distingue dal foglio: ${gap(content, panel)}", gap(content, panel) >= 6)
    assertTrue("stacco in fondo alla sfumatura: ${steps.last()}", steps.last() <= 2)
    val middle = steps[steps.size / 2]
    assertTrue("a metà si vede sfumare: $steps", middle in 1 until steps.first())
    assertTrue("la sfumatura scende sempre: $steps", steps.zipWithNext().all { (a, b) -> b <= a + 1 })
  }

  @Test fun inFondoAlleRigheSiVedeIlFoglio() {
    show()
    val cue = bounds(FluidShareInTags.MoreRows)
    // Dentro il gruppo, fra il bordo e il testo: 16 dp di margine del foglio e 8 nel gruppo.
    val x = cue.left.toInt() + 48
    pixels { image -> check("righe", (cue.top.toInt() - 1..cue.bottom.toInt() + 1).filter { it != cue.bottom.toInt() }.map { image.getPixel(x, it) }) }
  }

  /** Le schede non hanno un fondo: si guarda l'inchiostro, colonna per colonna, dal contenuto verso il bordo. */
  private fun filesFade(direction: LayoutDirection) {
    show(direction)
    val cue = bounds(FluidShareInTags.MoreFiles)
    val inward = (cue.left.toInt() until cue.right.toInt()).let { if (direction == LayoutDirection.Ltr) it.toList() else it.reversed() }
    val beyond = if (direction == LayoutDirection.Ltr) cue.right.toInt() + 2 else cue.left.toInt() - 3
    pixels { image ->
      val ink = inward.map { x -> (cue.top.toInt() until cue.bottom.toInt()).maxOf { y -> gap(image.getPixel(x, y), image.getPixel(beyond, y)) } }
      println("file $direction $theme sfocatura=$blur · $ink")
      val full = ink.take(ink.size / 2).max()
      assertTrue("in cima alla fascia c'è del testo: $ink", full >= 40)
      assertTrue("stacco in fondo alla sfumatura: $ink", ink.last() <= 2)
      assertTrue("verso il bordo il testo svanisce: $ink", ink.takeLast(ink.size / 8).max() <= full / 4)
    }
  }

  @Test fun allaFineDeiFileSiVedeIlFoglio() = filesFade(LayoutDirection.Ltr)
  @Test fun daDestraASinistraLaSfumaturaEDallAltraParte() = filesFade(LayoutDirection.Rtl)

  /** Quanto si stacca il testo del campo «Nome» dal suo fondo, sulla riga di mezzo. */
  private fun nameInk(): Int {
    val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInWindow
    val y = field.center.y.toInt()
    return pixels { image ->
      (y - 8..y + 8).maxOf { row ->
        (field.left.toInt() until field.right.toInt()).map { image.getPixel(it, row) }.let { line -> line.maxOf { gap(it, line.last()) } }
      }
    }
  }

  /** Telefono di lato con la tastiera aperta: del foglio si vede quasi solo il campo, e mentre ci si scrive si legge intero. */
  @Test @Config(qualifiers = "it-w800dp-h360dp-land-xhdpi") fun ilCampoDelNomeSiLeggeConLaTastieraAperta() {
    show(count = 1, named = true)
    compose.onNode(hasSetTextAction()).performScrollTo().performClick()
    compose.waitForIdle()
    val full = nameInk()
    insets(keyboard = 360)
    compose.waitForIdle()
    val typing = nameInk()
    val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInWindow
    println("campo $theme sfocatura=$blur · $field · inchiostro $full, con la tastiera $typing")
    assertTrue("c'è altro sotto, quindi la sfumatura c'è", compose.onAllNodesWithTag(FluidShareInTags.MoreRows).fetchSemanticsNodes().isNotEmpty())
    assertTrue("il testo del campo è sbiadito: $typing su $full", typing >= full * 0.95f)
  }

  companion object {
    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{0} sfocatura {1}")
    fun scenes(): List<Array<Any>> = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED)
      .flatMap { theme -> listOf(true, false).map { blur -> arrayOf<Any>(theme, blur) } }
  }
}
