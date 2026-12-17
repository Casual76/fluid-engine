@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.GlassRenderQuality
import dev.antigravity.fluidengine.ui.fluid.GlassScrollEdgeState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.glassScrollEdge
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScopeImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldLevers
import dev.antigravity.fluidengine.ui.glass.field.GlassScrollEdgeProfile
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

/**
 * F8.127 · **Il bordo dello scorrimento perdeva la sfocatura mentre si scorre** (Alessio, 6/12: «certe volte il blur
 * sparisce e succedono cose strane, come se venisse applicato tutto tranne il blur»; galleria e Pampa Mail).
 *
 * La causa: da F7.12 la striscia di [dev.antigravity.fluidengine.ui.fluid.FluidScrollEdge], quando il vetro è a ottica
 * Ridotta o Protetta e la pagina è in moto (`GlassRenderQuality.limitDecorations`), faceva **una passata sola, la
 * verticale**. Il velo, lo scurimento e la dissolvenza stanno in quella passata e restavano; la sfocatura diventava una
 * sfocatura **solo verticale**: le righe orizzontali del testo si allungano in su e in giù, le aste verticali e i bordi
 * di lato restano nitidi (le «cose strane»). L'ottica scende da sola con la termica moderata, il risparmio energetico,
 * i segnali che mancano all'avvio, i fotogrammi in ritardo durante il moto o una GPU di fascia bassa, e risale solo
 * alla posa con i segnali sani o dopo trenta secondi di moto buono: per questo «ogni tanto sì, ogni tanto no».
 *
 * Il contenuto delle prove sono **righe verticali** bianche e nere, larghe 4 px: una sfocatura vera (gaussiana nelle due
 * direzioni) le scioglie in grigio, una solo verticale le lascia com'erano, velate. Si misura il contrasto lungo una riga
 * di pixel in cima alla striscia, dove la sfocatura è più forte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w400dp-h800dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class F8p127ScrollEdgeBlurTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    // La diagnostica dei fotogrammi del vetro (`GlassFrameDiagnostics`, letta una volta per processo): la prova con la
    // leva ci legge quando la striscia si ricostruisce e con quante passate.
    ShadowLog.setLoggable(FrameTag, Log.VERBOSE)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    GlassFieldLevers.resetForTesting()
    ShadowLog.setLoggable(FrameTag, Log.INFO)
    ShadowLog.setLoggable(WarmTag, Log.INFO)
    FluidGlassResources.get(compose.activity).refresh()
    FluidGlassDiagnostics.resetForTesting()
  }

  // --- La catena da sola -----------------------------------------------------------------------------------------

  /** Lo scope degli effetti con la qualità che il nodo del vetro gli darebbe: ottica e moto. */
  private class QualityScope(
    override val optics: GlassOptics,
    override val inMotion: Boolean,
  ) : BackdropEffectScopeImpl(), GlassRenderQuality {
    override val shape: Shape = RectangleShape
  }

  /** Rende [root] col renderer di Robolectric (Skia sul processore) e dà la bitmap della GPU finta. */
  private fun render(root: RenderNode): Bitmap {
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    return render.invoke(null, root, root.width, root.height) as Bitmap
  }

  private fun bitmap(root: RenderNode): Bitmap = checkNotNull(render(root).copy(Bitmap.Config.ARGB_8888, false))

  /** La striscia in alto, larga [width] e alta [height] px a densità 1, sopra le righe verticali, con la qualità data. */
  private fun strip(optics: GlassOptics, moving: Boolean, width: Int = 256, height: Int = 120): Bitmap =
    bitmap(stripNode(optics, moving, width, height))

  /** Il nodo della striscia sopra le righe, pronto da rendere; [density] porta `controls` e `unit` in px. */
  private fun stripNode(optics: GlassOptics, moving: Boolean, width: Int, height: Int, density: Float = 1f): RenderNode {
    val scope = QualityScope(optics, moving)
    scope.density = density
    scope.size = Size(width.toFloat(), height.toFloat())
    val state: GlassScrollEdgeState = GlassScrollEdgeState()
    scope.apply {
      glassScrollEdge(
        state = state,
        profile = GlassScrollEdgeProfile.Soft,
        top = true,
        controls = ControlsDp.dp,
        unit = ControlsDp.dp,
        veil = Color.White,
        darkContent = 0f,
        amount = 1f,
        lean = true,
      )
    }
    val effect = checkNotNull(scope.renderEffect) { "la striscia non ha costruito una catena" }
    val content = RenderNode("righe").apply {
      setPosition(0, 0, width, height)
      val canvas = beginRecording()
      try {
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply { color = android.graphics.Color.BLACK }
        var x = 0
        while (x < width) {
          canvas.drawRect(x.toFloat(), 0f, (x + StripePx).toFloat(), height.toFloat(), paint)
          x += 2 * StripePx
        }
      } finally {
        endRecording()
      }
      setRenderEffect(effect.asAndroidRenderEffect())
    }
    return RenderNode("striscia").apply {
      setPosition(0, 0, width, height)
      val canvas = beginRecording()
      try {
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawRenderNode(content)
      } finally {
        endRecording()
      }
    }
  }

  /**
   * Il bordo deve sfocare in tutte e due le direzioni con ogni qualità del vetro, fermo e in moto. Sulla base (F7.12)
   * l'ottica Ridotta o Protetta in moto lasciava le righe verticali nitide sotto il velo.
   */
  @Test fun laStrisciaSfocaInOrizzontaleConOgniOtticaFermaEInMoto() {
    val cases = listOf(
      GlassOptics.Full to false, GlassOptics.Full to true,
      GlassOptics.Reduced to false, GlassOptics.Reduced to true,
      GlassOptics.Protected to false, GlassOptics.Protected to true,
    )
    val report = StringBuilder()
    val failures = mutableListOf<String>()
    for ((optics, moving) in cases) {
      val image = strip(optics, moving)
      val rows = TopRowsPx.map { y -> y to image.rowContrast(y, 64, 192) }
      val veil = image.rowMean(TopRowsPx.first(), 64, 192)
      report.append("F8.127 catena optics=$optics moto=$moving contrasto=")
        .append(rows.joinToString { (y, c) -> "y$y:$c" }).append(" media=").append(veil).append('\n')
      for ((y, contrast) in rows) {
        if (contrast > BlurredContrast) failures += "ottica $optics, moto=$moving, riga $y: contrasto $contrast"
      }
      // Il velo c'è sempre: la media della riga in cima sta sopra il grigio delle righe senza velo.
      assertTrue("ottica $optics, moto=$moving: il velo non c'è (media $veil)", veil > 140)
    }
    println(report)
    assertTrue("righe verticali nitide sotto il velo, cioè sfocatura solo verticale:\n${failures.joinToString("\n")}",
      failures.isEmpty())
  }

  /**
   * La leva di misura `FluidF8127EdgeOneAxis` rimette il difetto, e solo in moto a ottica ridotta: serve all'A/B dei tempi
   * sul dispositivo, quindi deve dare davvero la sola verticale (righe nitide sotto il velo) e lasciare il resto com'è.
   */
  @Test fun laLevaDiMisuraRimetteLaSolaVerticaleSoloInMotoRidotto() {
    GlassFieldLevers.edgeOneAxis = true
    val oneAxis = strip(GlassOptics.Reduced, moving = true)
    val still = strip(GlassOptics.Reduced, moving = false)
    val full = strip(GlassOptics.Full, moving = true)
    val contrast = { image: Bitmap -> TopRowsPx.map { image.rowContrast(it, 64, 192) } }
    println("F8.127 leva una passata: ridotta in moto=${contrast(oneAxis)} ferma=${contrast(still)} piena=${contrast(full)}")
    assertTrue("con la leva le righe devono restare nitide: ${contrast(oneAxis)}", contrast(oneAxis).all { it > 100 })
    assertTrue("ferma, la leva non conta: ${contrast(still)}", contrast(still).all { it <= BlurredContrast })
    assertTrue("a ottica piena, la leva non conta: ${contrast(full)}", contrast(full).all { it <= BlurredContrast })
    assertTrue("anche con la leva il velo resta", oneAxis.rowMean(TopRowsPx.first(), 64, 192) > 140)
  }

  /**
   * Quanto costa la seconda passata in moto a ottica ridotta, cioè quanto paga la correzione. Il renderer di Robolectric è
   * Skia sul processore: i millisecondi **non** sono quelli della GPU del tablet, conta il rapporto fra una passata e due
   * sulla striscia della taglia del Tab S9 in orizzontale (2560 px di larghezza, 24 + 46 + 64,4 dp di altezza a densità
   * 2,125 = 286 px). Le due catene si rendono a turno, dopo un riscaldamento, e si confrontano le mediane. Solo a richiesta
   * (`F8P127_COSTO=1` nell'ambiente della build): stampa i tempi e non decide niente.
   */
  @Test fun costoDellaSecondaPassataSullaStrisciaDelTablet() {
    assumeTrue("solo a richiesta: F8P127_COSTO=1", System.getenv("F8P127_COSTO") != null)
    val width = 2560
    val height = 286
    val density = 2.125f
    GlassFieldLevers.edgeOneAxis = true
    val one = stripNode(GlassOptics.Reduced, moving = true, width, height, density)
    GlassFieldLevers.edgeOneAxis = false
    val two = stripNode(GlassOptics.Reduced, moving = true, width, height, density)
    val still = stripNode(GlassOptics.Reduced, moving = false, width, height, density)
    val nodes = listOf("una passata (base, in moto)" to one, "due passate (F8.127, in moto)" to two, "due passate (ferma)" to still)
    val times = nodes.associate { it.first to mutableListOf<Double>() }
    repeat(Warmup) { nodes.forEach { (_, node) -> render(node).recycle() } }
    repeat(Rounds) {
      for ((name, node) in nodes) {
        val start = System.nanoTime()
        val image = render(node)
        times.getValue(name) += (System.nanoTime() - start) / 1e6
        image.recycle()
      }
    }
    val report = times.entries.joinToString("\n") { (name, list) ->
      val sorted = list.sorted()
      "F8.127 costo $name: mediana=%.1f ms p10=%.1f p90=%.1f".format(
        sorted[sorted.size / 2], sorted[sorted.size / 10], sorted[sorted.size * 9 / 10],
      )
    }
    println("F8.127 costo striscia ${width}x$height px, $Rounds giri:\n$report")
  }

  // --- La schermata vera ------------------------------------------------------------------------------------------

  private fun frames(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  /** La finestra vista dall'utente; due copie, perché la prima può essere l'attesa della lettura della memoria. */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    var image: Bitmap? = null
    repeat(2) {
      val copy = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, copy, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = copy
    }
    return checkNotNull(image)
  }

  /** La schermata aperta da [openScreen]: la lista, la qualità che `FluidScreen` dà al vetro e la misura del bordo. */
  private class ScreenRun(
    val list: LazyListState,
    val quality: () -> FluidGlassQuality?,
    val measure: (what: String) -> List<Int>,
    val dragUp: () -> Unit,
  )

  /**
   * Una `FluidScreen` col bordo in alto sopra una lista di righe verticali, il vetro a ottica Ridotta per la termica
   * moderata (la forzatura `FluidF7Warm` delle build di debug, la stessa di `GlassNodeCountTest`). Ferma, il bordo deve
   * sfocare: lo controlla qui, prima di dare la schermata alla prova.
   */
  private fun openScreen(): ScreenRun {
    compose.mainClock.autoAdvance = false
    lateinit var list: LazyListState
    var quality: FluidGlassQuality? = null
    compose.setContent {
      // I segnali di serie sono uno per processo, e Robolectric rimette l'orologio indietro a ogni prova: un timbro
      // lasciato da una pagina di una classe di prima terrebbe il vetro al minimo, cioè «in moto», anche da fermo (F7.32).
      CompositionLocalProvider(LocalRouteMotionSignals provides rememberRouteMotionSignals()) {
        FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
          list = rememberLazyListState()
          LaunchedEffect(Unit) { list.scrollToItem(6) }
          FluidScreen(title = "Bordo", listState = list, itemSpacing = 0.dp) {
            items(80) {
              quality = LocalFluidGlassQuality.current
              Box(
                Modifier.fillMaxWidth().height(64.dp).testTag("righe").background(Color.White).drawBehind {
                  var x = 0f
                  val w = StripePx.toFloat()
                  while (x < size.width) {
                    drawRect(Color.Black, Offset(x, 0f), Size(w, size.height))
                    x += 2 * w
                  }
                },
              )
            }
          }
        }
      }
    }
    frames(40)
    val resources = FluidGlassResources.get(compose.activity)
    val window = compose.activity.window
    ShadowLog.setLoggable(WarmTag, Log.VERBOSE)
    compose.runOnUiThread { resources.refresh() }
    frames(4)
    val optics: GlassOptics = resources.renderState(window).optics
    assertTrue("la termica moderata deve abbassare l'ottica (è $optics)", optics != GlassOptics.Full)

    val rows = compose.onAllNodesWithTag("righe").onFirst().fetchSemanticsNode().boundsInWindow
    val left = rows.left.toInt() + 8
    val right = minOf(rows.left.toInt() + 104, rows.right.toInt() - 8)
    // Una riga di pixel sotto la striscia in alto e sopra quella in basso: 300 px in verticale, 150 in orizzontale.
    val clear = window.decorView.height * 3 / 8
    val measure = { what: String ->
      val image = capture()
      val contrast = TopRowsPx.map { image.rowContrast(it, left, right) }
      val render = resources.renderState(window)
      println("F8.127 schermata $what finestra=${window.decorView.width}x${window.decorView.height} " +
        "optics=${render.optics} scorre=${render.scrolling} " +
        "motoFinestra=${render.windowMotion} qualità=${quality?.level} qualitàScorre=${quality?.scrolling} " +
        "lista=${list.isScrollInProgress} righe=$left..$right contrasto=$contrast " +
        "media=${image.rowMean(TopRowsPx.first(), left, right)} sotto=${image.rowContrast(clear, left, right)}")
      // Sotto la striscia le righe sono nitide: la misura vede le righe quando ci sono.
      assertTrue("$what: le righe sotto la striscia non si vedono", image.rowContrast(clear, left, right) > 200)
      contrast
    }
    val still = measure("ferma")
    assertTrue("ferma, il bordo non sfoca: $still", still.all { it <= BlurredContrast })
    val dragUp = {
      val first = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
      compose.onRoot().performTouchInput {
        down(Offset(centerX, height * 0.75f))
        repeat(6) { moveBy(Offset(0f, -30f)) }
      }
      frames(3)
      assertNotEquals("la lista non si è mossa", first, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
      assertTrue("la finestra non è in moto", resources.renderState(window).scrolling)
    }
    return ScreenRun(list, { quality }, measure, dragUp)
  }

  /**
   * Ferma il bordo sfoca; col dito che trascina la lista deve sfocare ancora (sulla base no); lasciato il dito, sfoca di
   * nuovo.
   */
  @Test fun nellaSchermataIlBordoSfocaAncheMentreIlDitoScorreSottoCarico() = blurWhileDragging()

  /**
   * M-127 di Pampa Mail (Galaxy S25, in orizzontale con la lista scorsa): nel video della sessione, mentre la lista
   * scorre, il mittente sotto «Posta in arrivo» diventa strisce verticali che salgono nella zona del titolo. È lo stesso
   * difetto (la sola passata verticale), e la stessa prova in orizzontale.
   */
  @Config(qualifiers = "w800dp-h400dp-land-mdpi")
  @Test fun inOrizzontaleIlBordoSfocaAncheMentreIlDitoScorre() = blurWhileDragging()

  private fun blurWhileDragging() {
    val screen = openScreen()
    screen.dragUp()
    val moving = screen.measure("col dito giù")
    compose.onRoot().performTouchInput { up() }
    frames(150)
    val after = screen.measure("dopo")

    assertTrue("col dito giù il bordo ha perso la sfocatura (righe verticali nitide sotto il velo): $moving",
      moving.all { it <= BlurredContrast })
    assertTrue("dopo lo scorrimento il bordo non sfoca: $after", after.all { it <= BlurredContrast })
  }

  /**
   * Con la leva di misura (il comportamento della base) la schermata perde la sfocatura col dito giù; poi, lasciato il
   * dito, la prova conta i fotogrammi finché la sfocatura torna e stampa i segnali del moto a ogni passo: è la misura del
   * «quando torna» del rapporto. Decide solo che la leva rimetta il difetto anche nella schermata vera.
   */
  @Test fun conLaLevaDiMisuraLaSchermataPerdeLaSfocaturaEPoiLaRiprende() {
    GlassFieldLevers.edgeOneAxis = true
    val screen = openScreen()
    val edgeBuilds = { ShadowLog.getLogsForTag(FrameTag).filter { "kind=scrollEdge " in it.msg } }
    val beforeDrag = edgeBuilds().size
    screen.dragUp()
    val moving = screen.measure("leva, col dito giù")
    val atUp = edgeBuilds().size
    compose.onRoot().performTouchInput { up() }
    var back = -1
    var waited = 0
    while (waited < ReturnFrames) {
      frames(ReturnStep)
      waited += ReturnStep
      val contrast = screen.measure("leva, $waited fotogrammi dopo il dito")
      if (contrast.all { it <= BlurredContrast }) {
        back = waited
        break
      }
    }
    println("F8.127 leva: la sfocatura torna ${if (back < 0) "mai entro $ReturnFrames" else "dopo $back"} fotogrammi " +
      "dal dito alzato")
    val builds = edgeBuilds()
    println("F8.127 leva: costruzioni della striscia ${builds.size} (diagnostica ${if (builds.isEmpty()) "spenta" else "accesa"}), " +
      "${atUp - beforeDrag} col dito giù, ${builds.size - atUp} dopo il dito; le ultime:" +
      builds.takeLast(8).joinToString("") { "\n  " + it.msg.substringAfter("kind=scrollEdge ") })
    assertTrue("con la leva il bordo col dito giù deve restare senza sfocatura orizzontale: $moving",
      moving.all { it > 100 })
  }

  // --- Misure -----------------------------------------------------------------------------------------------------

  /** Il contrasto lungo la riga [y], da [from] a [to] escluso: luma più alta meno più bassa, 0–255. */
  private fun Bitmap.rowContrast(y: Int, from: Int, to: Int): Int {
    var low = 255
    var high = 0
    for (x in from until to) {
      val luma = luma(getPixel(x, y))
      low = minOf(low, luma)
      high = maxOf(high, luma)
    }
    return high - low
  }

  private fun Bitmap.rowMean(y: Int, from: Int, to: Int): Int {
    var sum = 0
    for (x in from until to) sum += luma(getPixel(x, y))
    return sum / (to - from)
  }

  private fun luma(pixel: Int): Int =
    (android.graphics.Color.red(pixel) * 299 + android.graphics.Color.green(pixel) * 587 +
      android.graphics.Color.blue(pixel) * 114) / 1000

  private companion object {
    const val WarmTag = "FluidF7Warm"
    const val FrameTag = "FluidGlassFrame"

    /** I tasti alti 46 dp, il bordo dei tasti a 46 dp dalla cima (senza barra di stato): come `FluidScreen`. */
    const val ControlsDp = 46

    /** Righe larghe 4 px, periodo 8: la sfocatura vera in cima alla striscia (sigma 4–6 px) le porta quasi a zero. */
    const val StripePx = 4

    /** Le righe di pixel misurate, in cima alla striscia: la sfocatura è al 50–80% della piena (d da −0,8 a −0,5 H). */
    val TopRowsPx = listOf(8, 16, 22)

    /**
     * Sopra questo contrasto le righe si vedono ancora. Con le due passate restano pochi livelli (le righe sono sotto un
     * pixel di sfocatura dalla loro media); con la sola verticale ~160 (255 per il velo che lascia il 64%).
     */
    const val BlurredContrast = 40

    /** La misura del costo: giri di riscaldamento e giri contati, per ognuna delle tre catene. */
    const val Warmup = 5
    const val Rounds = 25

    /** La ricerca del ritorno della sfocatura con la leva: passi di 25 fotogrammi, fino a 20 s a 60 Hz. */
    const val ReturnStep = 25
    const val ReturnFrames = 1200
  }
}
