package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.novita.R39TabletSearchScene
import dev.antigravity.fluidengine.sample.novita.R39TitleBandSection
import dev.antigravity.fluidengine.sample.novita.R39TitleBandTags
import dev.antigravity.fluidengine.sample.novita.NewElementSections
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import org.junit.After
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
 * R39 · **E-155** (Pampa Archive, 14/12) · Il titolo grande «Cerca» sul Tab S9 in orizzontale (2560 × 1600 px a 340 dpi,
 * cioè 1205 × 753 dp) mentre la barra laterale si apre dalla capsula in alto.
 *
 * La scena del sample (`R39TabletSearchScene`, «Elementi nuovi» → R39): `FluidAdaptiveNavigation` con `searchBarContent` e
 * `FluidTabSearchActivation.SearchTabSelection`, `FluidTabPages` col modificatore `fluidChromePages()`, e la scheda «Cerca»
 * come `FluidScreen(title = "Cerca", search = null)` con la fila dei chip in cima. Toccando ☰ la fascia sopra le pagine
 * (`pageBand`, la capsula e il campo) si stringe a ogni fotogramma, e la colonna della pagina si restringe.
 *
 * Ogni fotogramma, nell'ordine del dispositivo (la consegna degli stati, la composizione e il layout, il disegno): dove sta la
 * fila dei chip (il layout di quel fotogramma) e dove sta l'**inchiostro** del titolo nella finestra copiata, nel riquadro fra
 * il campo della ricerca e i chip, per tutta la larghezza della pagina. Il titolo deve stare **fermo rispetto ai chip**:
 * lo stesso scarto a sinistra (allineato con loro) e la stessa distanza sopra di loro che ha a riposo, mai sopra la fila;
 * e a corsa finita, col pannello aperto, allineato a sinistra con lo spazio di serie. I numeri e qualche fotogramma vanno
 * in `build/r39-e155/<caso>/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi")
class R39E155TitleBandTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  private fun show(inHost: Boolean, healthy: Boolean) {
    // Il vetro nuovo, come sul dispositivo, ma senza i programmi a otto lastre: il compilatore AGSL di Robolectric li
    // rifiuta («program is too large») e la prima copia della finestra cadeva. Le lastre della barra restano `Liquid`.
    if (healthy) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true, refusing = TooLargeForRobolectric)
    else FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        R39TabletSearchScene(onBack = {}, inHost = inHost)
      }
    }
    R39Pixels.settle(compose)
  }

  private fun deviceFrame(): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    return R39Pixels.copyWindow(compose.activity)
  }

  private fun heading(): SemanticsNode? =
    compose.onAllNodes(hasText("Cerca") and isHeading(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()

  private fun chips(): Rect? =
    compose.onAllNodes(hasTestTag(R39TitleBandTags.Chips), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  /**
   * Il tasto indietro della schermata, allargato di 8 dp per l'ombra: sta nello stesso riquadro del titolo, e si sposta
   * con la colonna della pagina più dei chip (a riposo è sul bordo della finestra, a pannello aperto accanto al pannello).
   * Nella prima versione della prova entrava nell'inchiostro e lo scarto misurato era il suo.
   */
  private fun backButton(image: Bitmap): List<android.graphics.Rect> {
    val pad = 8 * density
    return compose.onAllNodes(hasContentDescription("Indietro"), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }
      .map { R39Pixels.rect(it.left - pad, it.top - pad, it.right + pad, it.bottom + pad, image) }
  }

  /** Il fondo del campo della ricerca in cima alla pagina, o null. */
  private fun fieldBottom(): Float? = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
    .maxOfOrNull { it.boundsInRoot.bottom }

  private class Frame(
    val index: Int,
    val chips: Rect,
    val anchor: Rect?,
    val ink: R39Pixels.Ink?,
    val dx: Int?,
    val dy: Int?,
    val countRatio: Float,
    /** Come [dx], per il bordo destro dell'inchiostro. */
    val dxRight: Int? = null,
  ) {
    override fun toString() = "f%02d chip=(%.1f, %.1f) titolo(layout)=%s inchiostro=%s dx=%s dy=%s pixel=%.3f dxdestra=%s".format(
      index, chips.left, chips.top, anchor?.let { "(%.1f, %.1f)".format(it.left, it.top) } ?: "-", ink ?: "nessuno",
      dx?.toString() ?: "-", dy?.toString() ?: "-", countRatio, dxRight?.toString() ?: "-",
    )
  }

  private class Rest(val dx: Int, val dy: Int, val count: Int, val background: Int, val dxRight: Int)

  private fun measure(index: Int, image: Bitmap, rest: Rest?): Pair<Frame, Rest?> {
    val chips = chips() ?: error("f$index: la fila dei chip non c'è")
    val title = heading()
    val pane = title?.let(R39Pixels::scrollPane)
    val d = density
    // Il riquadro: fra il fondo del campo della ricerca (o 130 dp sopra i chip) e la cima dei chip, per la pagina intera.
    val top = max(fieldBottom()?.plus(3 * d) ?: 0f, chips.top - 130 * d)
    val area = R39Pixels.rect(pane?.left ?: 0f, top, pane?.right ?: image.width.toFloat(), chips.top - 1f, image)
    val background = rest?.background ?: R39Pixels.background(image, area)
    val found = R39Pixels.ink(image, area, background, exclude = backButton(image))
    val dx = found?.let { it.left - chips.left.toInt() }
    val dxRight = found?.let { it.right - chips.left.toInt() }
    val dy = found?.let { chips.top.toInt() - it.bottom }
    val frame = Frame(
      index, chips, title?.boundsInRoot, found,
      dx = if (rest == null || dx == null) dx else dx - rest.dx,
      dy = if (rest == null || dy == null) dy else dy - rest.dy,
      countRatio = if (rest == null || found == null) (if (found == null) 0f else 1f) else found.count / rest.count.toFloat(),
      dxRight = if (rest == null || dxRight == null) dxRight else dxRight - rest.dxRight,
    )
    return frame to if (rest == null && found != null) Rest(dx!!, dy!!, found.count, background, dxRight!!) else null
  }

  private fun run(label: String, change: () -> Unit): Pair<List<Frame>, Frame> {
    val out = File("build/r39-e155/$label").apply { mkdirs() }
    R39Pixels.copyWindow(compose.activity)
    val restImage = R39Pixels.copyWindow(compose.activity) ?: error("$label: la finestra non si copia")
    val (restFrame, rest) = measure(0, restImage, null)
    File(out, "riposo.png").outputStream().use { restImage.compress(Bitmap.CompressFormat.PNG, 100, it) }
    restImage.recycle()
    requireNotNull(rest) { "$label: a riposo il titolo non ha inchiostro. $restFrame" }
    val log = StringBuilder().appendLine("riposo $restFrame fondo=${rest.background} dx=${rest.dx} dy=${rest.dy}")
    change()
    val frames = ArrayList<Frame>()
    for (i in 1..Frames) {
      val image = deviceFrame() ?: error("$label: la finestra non si copia al fotogramma $i")
      val (frame, _) = measure(i, image, rest)
      frames += frame
      log.appendLine(frame.toString())
      if (i % 8 == 1) File(out, "f%02d.png".format(i)).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
      image.recycle()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    R39Pixels.settle(compose, 1_500)
    R39Pixels.copyWindow(compose.activity)
    val endImage = R39Pixels.copyWindow(compose.activity) ?: error("$label: la finestra non si copia a riposo")
    val (end, _) = measure(99, endImage, rest)
    File(out, "fine.png").outputStream().use { endImage.compress(Bitmap.CompressFormat.PNG, 100, it) }
    endImage.recycle()
    log.appendLine("a regime $end")
    File(out, "fotogrammi.txt").writeText(log.toString())
    println("R39 E-155 $label: ${out.absolutePath}\n$log")
    return frames to end
  }

  /**
   * Il titolo al suo posto ma tagliato da sinistra da qualcosa disegnato sopra: il bordo destro e la distanza dai chip sono
   * quelli di riposo, il sinistro è più in là e i pixel sono meno. Succede col vetro di riserva al primo fotogramma della
   * chiusura: la colonna della pagina è già a sinistra, il pannello laterale si disegna ancora intero sopra di lei (sopra
   * il titolo e sopra i chip) e si ritira dal fotogramma dopo. Non è il titolo che si sposta: si conta a parte.
   */
  private fun covered(f: Frame): Boolean = f.ink != null && abs(f.dy ?: 99) <= MaxShiftPx &&
    abs(f.dxRight ?: 99) <= MaxShiftPx && (f.dx ?: 0) > MaxShiftPx && f.countRatio < 1f

  private fun wrong(f: Frame): Boolean = when {
    f.ink == null -> true
    abs(f.dy ?: 99) > MaxShiftPx -> true
    covered(f) -> false
    else -> abs(f.dx ?: 99) > MaxShiftPx || abs(f.countRatio - 1f) > MaxInkChange
  }

  private fun check(label: String, frames: List<Frame>, end: Frame) {
    val bad = frames.filter(::wrong)
    val hidden = frames.filter(::covered)
    if (hidden.isNotEmpty()) println("R39 E-155 $label: titolo coperto (al suo posto) in ${hidden.size} fotogrammi:\n" + hidden.joinToString("\n"))
    assertTrue(
      "$label: il titolo non resta fermo sui chip in ${bad.size} fotogrammi su ${frames.size}:\n" + bad.joinToString("\n"),
      bad.isEmpty(),
    )
    assertTrue("$label: il titolo resta coperto per ${hidden.size} fotogrammi:\n" + hidden.joinToString("\n"), hidden.size <= MaxCoveredFrames)
    assertTrue("$label, a regime: il titolo non è allineato ai chip o è troppo vicino. $end", !wrong(end) && !covered(end))
  }

  private fun openAndClose(name: String, inHost: Boolean, healthy: Boolean) {
    show(inHost, healthy)
    val (opening, opened) = run("$name-apre") { compose.onNodeWithContentDescription("Pannello laterale").performClick() }
    val (closing, closed) = run("$name-chiude") { compose.onNodeWithContentDescription("Chiudi il pannello").performClick() }
    check("$name, aprendo la barra laterale", opening, opened)
    check("$name, chiudendo la barra laterale", closing, closed)
  }

  @Test fun `la scena sta negli elementi nuovi`() {
    assertTrue(NewElementSections.contains(R39TitleBandSection))
  }

  @Test fun `pagina da sola, vetro nuovo - il titolo resta fermo sui chip`() =
    openAndClose("sola-nuovo", inHost = false, healthy = true)

  @Test fun `pagina da sola, vetro di riserva - il titolo resta fermo sui chip`() =
    openAndClose("sola-riserva", inHost = false, healthy = false)

  @Test fun `dentro un host, vetro nuovo - il titolo resta fermo sui chip`() =
    openAndClose("host-nuovo", inHost = true, healthy = true)

  private companion object {
    /** Lo scarto concesso: due pixel (meno di un dp a 340 dpi). */
    const val MaxShiftPx = 2

    /** Quanto possono cambiare i pixel dell'inchiostro: la stessa copia, appena spostata. */
    const val MaxInkChange = 0.15f

    const val Frames = 64

    /** Quanti fotogrammi il pannello che si ritira può coprire il titolo (al suo posto): uno, visto col vetro di riserva. */
    const val MaxCoveredFrames = 2

    val TooLargeForRobolectric = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString")
  }
}
