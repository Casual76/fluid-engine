@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.glass.field.installGlassLiquidProfileOverride
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * R39 · FY-82 (Fluidify, collaudo Tab S9 del 15/12) · **Il testo della riga sotto si leggeva attraverso il menu, il foglio
 * a metà e la pillola della barra.**
 *
 * La scena è il caso della segnalazione: una lista ad alto contrasto (testo nero da 17 sp su bianco) e sopra, col vetro
 * vero (`Liquid`, Robolectric con la grafica nativa, catture PixelCopy), i tre vetri come li chiede l'engine:
 * - il **menu** (`Modal`, `panelOptics(compact = true)`, la pellicola del pannello con dentro lo scrim, come la finestra
 *   del menu contestuale in `FluidMenuLayer`);
 * - il **foglio a metà** (`Modal`, `panelOptics()`, `panelTint()`, come `FluidGlassModalSheet`), largo quanto la finestra;
 * - la **pillola** della barra in basso (`Floating`, `floatingTint()`).
 *
 * **La diagnosi** ([diagnosiCampioneSfocaturaPellicola]) separa le tre cause della richiesta, con i numeri nel file
 * `build/reports/r39-fy82/diagnosi.txt`:
 * - il **campione di pagina**: su una scacchiera, il 50% della transizione nero→bianco dentro ogni vetro contro la
 *   posizione vera del gradino, fermo e dopo uno scorrimento di 24 dp (spostamento del campione);
 * - il **filtro di sfocatura**: la sigma effettiva (10–90% / 2,563) contro quella dichiarata dalla ricetta;
 * - la **pellicola**: quanto dettaglio delle lettere passa col vetro di serie, senza sfocatura (solo velo e pellicola) e
 *   senza velo (solo sfocatura).
 *
 * **La scelta di Alessio (D-1 = A)**: menu e fogli più smerigliati, così sotto si vedono colori e forme e non parole; la
 * pillola resta com'è. [menuEFoglioNonLascianoLeggereLeParole] e [laPillolaRestaComEra] ne sono la soglia. PNG prima e
 * dopo in `build/reports/r39-fy82/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w480dp-h800dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39FY82GlassLegibilityTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-fy82")
  private var warmUpWas = true

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    installGlassLiquidProfileOverride(null)
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  // --- La scena --------------------------------------------------------------------------------------------------

  /** Un vetro della scena: dove sta (dp della finestra), con che forma, ruolo, ottica e tinta. */
  private class Pane(
    val name: String,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val shape: Shape,
    val role: GlassRole,
    val optics: GlassOptics,
    /** Quanto stare lontani dal bordo per misurare (la banda della lente), in dp. */
    val insetX: Float,
    val insetY: Float,
  ) {
    val cx get() = x + w / 2f
    val cy get() = y + h / 2f
  }

  private val menu = Pane("menu", 110f, 40f, 260f, 220f, RoundedCornerShape(26.dp), GlassRole.Modal,
    GlassDefaults.panelOptics(compact = true), insetX = 44f, insetY = 44f)
  private val pill = Pane("pillola", 90f, 300f, 300f, 64f, FluidCapsuleShape, GlassRole.Floating,
    GlassDefaults.optics(GlassRole.Floating), insetX = 48f, insetY = 18f)
  private val sheet = Pane("foglio", 0f, 420f, 480f, 380f, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
    GlassRole.Modal, GlassDefaults.panelOptics(), insetX = 48f, insetY = 48f)
  private val panes = listOf(menu, pill, sheet)

  /** La pellicola del menu contestuale: quella del pannello con dentro lo scrim (`FluidMenuLayer`, il 12% di nero). */
  @Composable private fun menuTint(): GlassTint =
    GlassDefaults.panelTint().let { it.copy(overlay = it.overlay.compositeOver(Color.Black.copy(alpha = 0.12f))) }

  @Composable private fun tintOf(pane: Pane, filmOff: Boolean): GlassTint {
    val tint = when (pane) {
      menu -> menuTint()
      pill -> GlassDefaults.floatingTint()
      else -> GlassDefaults.panelTint()
    }
    // Senza pellicola: una pellicola fissa trasparente prende il posto del velo (vedi `glassRecipe`).
    return if (filmOff) tint.copy(overlay = Color.Transparent, mode = GlassTintMode.Fixed) else tint
  }

  /** La configurazione di una ripresa: niente vetro (il testo nudo), il vetro di serie, o di serie senza un pezzo. */
  private enum class Look { Bare, Shipped, NoBlur, NoFilm }

  private fun profileFor(look: Look): GlassLiquidProfile? = when (look) {
    Look.NoBlur -> GlassLiquidProfile.Shipped.copy(frost = GlassLiquidProfile.Shipped.frost.copy(blur = 0.dp))
    Look.NoFilm -> GlassLiquidProfile.Shipped.copy(
      lightVeil = GlassLiquidProfile.Shipped.lightVeil.copy(color = Color.Transparent, adapt = 0f),
    )
    else -> null
  }

  private val bounds = HashMap<String, Rect>()

  /** La pagina di testo: righe da 34 dp, testo nero da 17 sp su bianco. */
  @Composable private fun TextPage(modifier: Modifier) {
    Column(modifier.background(Color.White)) {
      repeat(26) { i ->
        BasicText(
          text = "Riga ${i + 1} · Il testo sotto il vetro si legge ancora? Brano, artista, album",
          style = TextStyle(color = Color.Black, fontSize = 17.sp),
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Clip,
          modifier = Modifier.fillMaxWidth().height(34.dp).padding(start = 12.dp, top = 6.dp),
        )
      }
    }
  }

  /** La scacchiera: per ogni vetro due quadranti neri attorno al suo centro, su bianco. Alta 1000 dp, per scorrere. */
  @Composable private fun CheckerPage(modifier: Modifier) {
    val density = LocalDensity.current
    Canvas(modifier.background(Color.White)) {
      fun px(v: Float) = with(density) { v.dp.toPx() }
      for (p in panes) {
        val top = if (p === sheet) 395f else if (p === pill) 296f else 10f
        val bottom = if (p === menu) 292f else if (p === pill) 398f else 1000f
        drawRect(Color.Black, Offset(px(p.x - 30f), px(top)), Size(px(p.cx - (p.x - 30f)), px(p.cy - top)))
        drawRect(Color.Black, Offset(px(p.cx), px(p.cy)), Size(px(p.x + p.w + 30f - p.cx), px(bottom - p.cy)))
      }
    }
  }

  @Composable private fun Scene(look: Look, checker: Boolean, scroll: ScrollState) {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      val page = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize().background(Color.White)) {
        Box(Modifier.fillMaxSize().glassBackdropSource(page)) {
          Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            if (checker) CheckerPage(Modifier.fillMaxWidth().height(1000.dp)) else TextPage(Modifier.fillMaxWidth())
          }
        }
        if (look != Look.Bare) {
          for (p in panes) {
            Box(
              Modifier
                .offset(p.x.dp, p.y.dp)
                .size(p.w.dp, p.h.dp)
                .onGloballyPositioned { bounds[p.name] = it.boundsInWindow() }
                .glassSurface(
                  state = page,
                  tint = tintOf(p, filmOff = look == Look.NoFilm),
                  shape = p.shape,
                  role = p.role,
                  optics = p.optics,
                ),
            )
          }
        }
      }
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /** Un disegno vero della finestra ogni 64 ms: la sorgente si registra, la sonda legge. */
  private fun settle(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(64)
      R39GlassLegibilityBench.capture(compose.activity.window).recycle()
      left -= 64
    }
  }

  private fun shot(name: String): Bitmap {
    R39GlassLegibilityBench.capture(compose.activity.window).recycle()
    advance(48)
    return R39GlassLegibilityBench.capture(compose.activity.window, out, name)
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  /** Dove si misura dentro [p], in pixel della finestra: lontano dalla lente. */
  private fun inner(p: Pane): Rect {
    val d = density
    return Rect((p.x + p.insetX) * d, (p.y + p.insetY) * d, (p.x + p.w - p.insetX) * d, (p.y + p.h - p.insetY) * d)
  }

  private val detailRadiusPx get() = (3f * density).roundToInt()

  /** Le righe da mediare nella soglia di [menuEFoglioNonLascianoLeggereLeParole]: 4 dp. */
  private val letterRowsPx get() = (4f * density).roundToInt()

  /**
   * Le quattro riprese della pagina di testo (nudo, di serie, senza sfocatura, senza pellicola), e per ogni vetro la
   * frazione di dettaglio delle lettere che passa. Una composizione sola: [Look] cambia con un `key`, e il profilo del
   * materiale si installa prima che le lastre rinascano. [rowsPx] è la media delle righe della misura (vedi
   * `R39GlassLegibilityBench.detail`): 1 per la diagnosi, [letterRowsPx] per la soglia.
   */
  private fun textDetail(looks: List<Look>, tag: String, rowsPx: Int = 1): Map<Look, Map<String, Float>> {
    var current by mutableIntStateOf(0)
    val scroll = ScrollState(0)
    installGlassLiquidProfileOverride(profileFor(looks[0]))
    compose.setContent { key(current) { Scene(looks[current], checker = false, scroll = scroll) } }
    val result = LinkedHashMap<Look, Map<String, Float>>()
    var bare: Map<String, Float>? = null
    for ((index, look) in looks.withIndex()) {
      if (index > 0) {
        installGlassLiquidProfileOverride(profileFor(look))
        compose.runOnUiThread { current = index }
      }
      settle(1_500)
      val image = shot("$tag-testo-${look.name.lowercase()}")
      val detail = panes.associate { it.name to R39GlassLegibilityBench.detail(image, inner(it), detailRadiusPx, rowsPx) }
      if (look == Look.Bare) bare = detail
      result[look] = detail
      image.recycle()
    }
    val reference = checkNotNull(bare) { "la prima ripresa dev'essere il testo nudo" }
    return result.mapValues { (_, d) -> d.mapValues { (name, v) -> v / reference.getValue(name) } }
  }

  // --- Le prove --------------------------------------------------------------------------------------------------

  /**
   * La diagnosi: le tre cause della richiesta con i numeri (vedi la classe). Le soglie qui sono quelle dei **difetti
   * veri**: il campione al suo posto (entro 1,5 px, e che segue lo scorrimento) e la sfocatura che arriva a quella
   * dichiarata (almeno il 75% della sigma della ricetta). Quanto si legge è delle prove sotto.
   */
  @Test fun diagnosiCampioneSfocaturaPellicola() {
    val report = StringBuilder("R39 · FY-82 · diagnosi (finestra 480 × 800 dp, densità $density)\n\n")
    val fractions = textDetail(listOf(Look.Bare, Look.Shipped, Look.NoBlur, Look.NoFilm), "diagnosi")
    report.append("Dettaglio delle lettere che passa (1 = come senza vetro):\n")
    for ((look, values) in fractions) {
      report.append("  ${look.name.padEnd(8)} ").append(values.entries.joinToString { (k, v) -> "$k ${"%.3f".format(v)}" })
        .append('\n')
    }
    File(out, "diagnosi.txt").writeText(report.toString())
  }

  /**
   * Il campione e la sfocatura effettiva, sulla scacchiera, fermo e dopo 24 dp di scorrimento.
   *
   * La posizione del campione non si legge dal punto a metà di un bordo solo: la sfocatura e la pellicola non sono
   * lineari nel tono, e il punto a metà scivola di un paio di pixel verso il lato nero (sulla base: il foglio a 477 con
   * il nero a sinistra, a 481,9 col nero a destra). Uno spostamento vero del campione sposta il bordo dalla stessa parte
   * qualunque sia il verso. Quindi:
   * - in orizzontale la scacchiera è fatta perché, dopo 24 dp, la riga misurata cada nel quadrante opposto (il verso del
   *   bordo si gira): la posizione è la media delle due misure, e deve stare entro 1,5 px dal bordo vero;
   * - in verticale il verso non cambia: il bordo misurato deve **seguire lo scorrimento** (spostarsi di 24 dp) entro
   *   1,5 px. La pillola è esclusa: è troppo bassa, e dopo 24 dp il bordo esce dalla sua finestra.
   */
  @Test fun campioneAlSuoPostoESfocaturaPiena() {
    val report = StringBuilder("R39 · FY-82 · campione e sfocatura (densità $density)\n")
    val scroll = ScrollState(0)
    installGlassLiquidProfileOverride(null)
    compose.setContent { Scene(Look.Shipped, checker = true, scroll = scroll) }
    settle(1_500)
    val failures = mutableListOf<String>()
    val across = LinkedHashMap<String, MutableList<R39GlassLegibilityBench.EdgeProfile>>()
    val down = LinkedHashMap<String, MutableList<R39GlassLegibilityBench.EdgeProfile>>()
    val scrolls = listOf(0f, 24f)
    for (scrolledDp in scrolls) {
      if (scrolledDp > 0f) {
        compose.runOnUiThread { scroll.dispatchRawDelta(scrolledDp * density) }
        settle(1_500)
      }
      val image = shot("scacchiera-${scrolledDp.roundToInt()}dp")
      val d = density
      for (p in panes) {
        val b = bounds.getValue(p.name)
        val recipe = glassRecipe(role = p.role, widthDp = b.width / d, heightDp = b.height / d, darkSide = false,
          optics = p.optics)
        val declared = R39GlassLegibilityBench.sigmaForRadiusPx(recipe.blurDp * d)
        // In orizzontale: una riga sopra il centro (fermo: nero a sinistra; dopo lo scorrimento: nero a destra).
        val rowY = ((p.cy - (if (p === pill) 8f else 16f)) * d).roundToInt()
        val h = R39GlassLegibilityBench.edgeProfile(image, rowY, ((p.cx - 60f) * d).roundToInt(),
          ((p.cx + 60f) * d).roundToInt())
        // In verticale: una colonna a sinistra del centro (nero sopra il bordo, bianco sotto), spostata dallo scorrimento.
        val colX = ((p.cx - 50f) * d).roundToInt()
        val reach = if (p === pill) 14f else 60f
        val edgeY = (p.cy - scrolledDp) * d
        val v = verticalProfile(image, colX, ((p.cy - reach) * d).roundToInt(), ((p.cy + reach) * d).roundToInt())
        across.getOrPut(p.name) { mutableListOf() } += h
        down.getOrPut(p.name) { mutableListOf() } += v
        report.append("${p.name} scorrimento=${scrolledDp}dp: sigma dichiarata ${"%.2f".format(declared)} px " +
          "(raggio ${"%.2f".format(recipe.blurDp)} dp, cattura ${"%.2f".format(recipe.captureScale)})\n")
          .append("  orizzontale $h, gradino a ${"%.1f".format(p.cx * d)}\n")
          .append("  verticale $v, gradino a ${"%.1f".format(edgeY)}\n")
        if (h.sigmaPx < 0.75f * declared) {
          failures += "${p.name}: sigma effettiva ${h.sigmaPx} px contro ${declared} dichiarata (scorrimento $scrolledDp dp)"
        }
      }
      image.recycle()
    }
    report.append("\nPosizione del campione (indipendente dal verso del bordo):\n")
    for (p in panes) {
      val (rest, moved) = across.getValue(p.name)
      val flipped = (rest.low < rest.high) != (moved.low < moved.high)
      check(flipped) { "${p.name}: la scacchiera non gira il verso del bordo orizzontale: il banco è sbagliato" }
      val center = (rest.x50 + moved.x50) / 2f
      val offX = center - p.cx * density
      report.append("  ${p.name}: orizzontale %+.2f px dal bordo vero (scivolamento del tono %.2f px)".format(
        offX, abs(rest.x50 - moved.x50) / 2f))
      if (abs(offX) > 1.5f) failures += "${p.name}: campione spostato di $offX px in orizzontale"
      if (p !== pill) {
        val (vRest, vMoved) = down.getValue(p.name)
        val followed = (vRest.x50 - vMoved.x50) / density
        val missed = (vRest.x50 - vMoved.x50) - scrolls[1] * density
        report.append("; in verticale segue lo scorrimento di %.2f dp su %.0f (%+.2f px)".format(followed, scrolls[1], missed))
        if (abs(missed) > 1.5f) failures += "${p.name}: il campione non segue lo scorrimento ($missed px)"
      }
      report.append('\n')
    }
    File(out, "campione.txt").writeText(report.toString())
    assertTrue("difetti del campione o della sfocatura:\n${failures.joinToString("\n")}\n$report", failures.isEmpty())
  }

  /** La transizione lungo la colonna [x] fra [y0] e [y1], come [R39GlassLegibilityBench.edgeProfile]. */
  private fun verticalProfile(shot: Bitmap, x: Int, y0: Int, y1: Int): R39GlassLegibilityBench.EdgeProfile {
    val h = y1 - y0
    val column = IntArray(h)
    val rotated = Bitmap.createBitmap(h, 7, Bitmap.Config.ARGB_8888)
    for (dx in -3..3) {
      shot.getPixels(column, 0, 1, x + dx, y0, 1, h)
      rotated.setPixels(column, 0, h, 0, dx + 3, h, 1)
    }
    val profile = R39GlassLegibilityBench.edgeProfile(rotated, 3, 0, h)
    rotated.recycle()
    return R39GlassLegibilityBench.EdgeProfile(profile.x10 + y0, profile.x50 + y0, profile.x90 + y0, profile.low, profile.high)
  }

  /**
   * D-1 = A · Menu e foglio a metà: sotto si vedono colori e forme, non parole. Il dettaglio delle lettere che passa,
   * misurato con le righe mediate a gruppi di [letterRowsPx] (4 dp, meno dell'altezza di una lettera: vedi
   * `R39GlassLegibilityBench.detail`), resta sotto [ModalDetailMax] di quello del testo nudo.
   */
  @Test fun menuEFoglioNonLascianoLeggereLeParole() {
    val fractions = textDetail(listOf(Look.Bare, Look.Shipped), "soglia", rowsPx = letterRowsPx).getValue(Look.Shipped)
    File(out, "soglia.txt").writeText(panes.joinToString("\n") { p ->
      "${p.name} lettere ${"%.4f".format(fractions[p.name])} (righe mediate a $letterRowsPx px)"
    } + "\n")
    for (p in listOf(menu, sheet)) {
      val v = fractions.getValue(p.name)
      assertTrue("${p.name}: passa il ${"%.2f".format(v * 100)}% del dettaglio delle lettere (soglia " +
        "${"%.2f".format(ModalDetailMax * 100)}%): $fractions", v <= ModalDetailMax)
    }
  }

  /** D-1 = A · La pillola resta com'era: il dettaglio che passa resta fra [PillDetailMin] e [PillDetailMax]. */
  @Test fun laPillolaRestaComEra() {
    val v = textDetail(listOf(Look.Bare, Look.Shipped), "pillola").getValue(Look.Shipped).getValue(pill.name)
    File(out, "pillola.txt").writeText("pillola ${"%.4f".format(v)}\n")
    assertTrue("pillola: passa il ${"%.1f".format(v * 100)}% del dettaglio (atteso fra " +
      "${"%.1f".format(PillDetailMin * 100)}% e ${"%.1f".format(PillDetailMax * 100)}%)", v in PillDetailMin..PillDetailMax)
  }

  private companion object {
    /**
     * Le lettere che passano dal menu e dal foglio, con le righe mediate a 4 dp. Sulla base `2f13ea06d`, col vetro di
     * serie, lo 0,87% (menu) e lo 0,54% (foglio) del testo nudo, e lì le parole si leggevano (collaudo Tab S9). Una
     * sfocatura gaussiana ideale col raggio nuovo del menu, più il gradino degli 8 bit, ne lascia lo 0,26%: si chiede
     * sotto lo 0,35%, meno di due terzi del foglio di prima e poco sopra quel pavimento.
     */
    const val ModalDetailMax = 0.0035f
    /** La pillola com'era: sulla base passa l'1,11% del dettaglio; si tiene fra lo 0,89% e l'1,39% (±20%). */
    const val PillDetailMin = 0.0089f
    const val PillDetailMax = 0.0139f
  }
}
