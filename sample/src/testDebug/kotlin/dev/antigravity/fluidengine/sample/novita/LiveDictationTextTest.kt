package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationColors
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * K-14 · [FluidLiveDictationText] su un vero albero Compose, coi pixel: le righe che salgono, la parola colorata che
 * torna normale, la pressione e `onCommit`, TalkBack, il movimento ridotto, la scrittura da destra, il testo al 200 %,
 * la leggibilità sopra una luce vivace e il costo per fotogramma.
 *
 * A xhdpi un dp sono 2 px. I colori sono quelli di PampAI in `design/T15/NOTE.md` della tastiera; dove serve riconoscere
 * la parola nuova sui pixel il suo colore è un rosso pieno.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class LiveDictationTextTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var text by mutableStateOf("")
  private var colors by mutableStateOf(Light)
  private var halo by mutableStateOf(LightSheet)
  private var ground by mutableStateOf<Brush>(SolidColor(LightSheet))
  private var enabled by mutableStateOf(true)
  private var commits = 0

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /**
   * Un fotogramma disegnato davvero: sotto Robolectric la finestra non ridisegna da sola, quindi si registra la vista
   * in un RenderNode come fa il sistema (solo i nodi invalidati si registrano di nuovo), come `VoiceGlowSceneTest`.
   */
  private fun advanceDrawing(ms: Long) {
    var left = ms
    while (left > 0) {
      advance(16)
      compose.runOnUiThread {
        val view = compose.activity.window.decorView
        val node = android.graphics.RenderNode("frame").also { it.setPosition(0, 0, view.width, view.height) }
        val canvas = node.beginRecording()
        try {
          view.draw(canvas)
        } finally {
          node.endRecording()
          node.discardDisplayList()
        }
      }
      left -= 16
    }
  }

  private var lightDraws = 0

  private fun show(
    direction: LayoutDirection = LayoutDirection.Ltr,
    motion: FluidMotionPolicy = FluidMotionPolicy.Default,
    fontScale: Float = 1f,
    movingLight: Boolean = false,
    systemContrast: Float = FluidSystemContrast.Standard,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalLayoutDirection provides direction,
          LocalDensity provides Density(density.density, fontScale),
          LocalFluidMotionPolicy provides motion,
          LocalFluidSystemContrast provides systemContrast,
        ) {
          Box(Modifier.size(360.dp, 320.dp).background(ground).testTag(Zone)) {
            if (movingLight) MovingLight()
            FluidLiveDictationText(
              text = text, haloColor = halo, onCommit = { commits++ }, colors = colors, enabled = enabled,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }
    advance(64)
  }

  /** Una luce di prova che si muove a ogni fotogramma, sotto le parole. */
  @androidx.compose.runtime.Composable
  private fun MovingLight() {
    val shift by rememberInfiniteTransition(label = "luce").animateFloat(
      0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse), label = "luce",
    )
    Box(Modifier.fillMaxSize().drawBehind {
      lightDraws++
      drawRect(Brush.horizontalGradient(listOf(Color(0xFF2948E0), Color(0xFF12B3A1), Color(0xFF9466F0)), startX = -size.width * shift, endX = size.width * (2 - shift)))
    })
  }

  /** Con `LIVE_DICTATION_PROOFS` una cartella: le immagini delle prove, per guardarle. */
  private fun proof(image: Bitmap, name: String) {
    val root = System.getenv("LIVE_DICTATION_PROOFS") ?: return
    java.io.File(root, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
  private fun band(): Rect = compose.onNode(button).fetchSemanticsNode().boundsInWindow.let {
    Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
  }
  private fun zone(): Rect = compose.onNodeWithTag(Zone).fetchSemanticsNode().boundsInWindow.let {
    Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
  }
  private val px get() = compose.activity.resources.displayMetrics.density

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  /** I pixel di [image] dentro [area] che rispondono a [test]: (x, y). */
  private fun pixels(image: Bitmap, area: Rect, test: (Int) -> Boolean): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()
    for (y in max(0, area.top) until minOf(image.height, area.bottom)) for (x in max(0, area.left) until minOf(image.width, area.right)) {
      if (test(image.getPixel(x, y))) out += x to y
    }
    return out
  }

  private fun isInk(c: Int) = luminance(c) < .2
  private fun isRed(c: Int) = android.graphics.Color.red(c) > 170 && android.graphics.Color.green(c) < 90 && android.graphics.Color.blue(c) < 90

  // ---------------------------------------------------------------------------------------------------------------

  @Test fun `le righe di prima salgono e la quinta dal basso sfuma in alto`() {
    text = "uno\ndue\ntre\nquattro"
    show()
    advance(500)
    val b = band()
    val line = 30 * px
    val margin = 16 * px
    assertEquals("quattro righe e i margini", 4 * line + 2 * margin, b.height().toFloat(), 2f)
    val wide = Rect(zone().left, zone().top, zone().right, zone().bottom)
    val before = pixels(capture(), wide, ::isInk)
    val firstSlot = Rect(b.left, (b.top + margin).toInt(), b.right, (b.top + margin + line).toInt())
    assertTrue("«uno» si vede nella prima riga", pixels(capture(), firstSlot, ::isInk).size > 30)

    text = "uno\ndue\ntre\nquattro\ncinque"
    advance(16)
    val start = pixels(capture(), wide, ::isInk).maxOf { it.second }
    advance(80)
    val midImage = capture()
    proof(midImage, "salita-meta")
    val middle = pixels(midImage, wide, ::isInk).maxOf { it.second }
    advance(600)
    val endImage = capture()
    val end = pixels(endImage, wide, ::isInk)
    val last = end.maxOf { it.second }
    assertEquals("l'altezza resta di quattro righe", b.height(), band().height())
    assertTrue("la riga nuova entra dal basso: $start > $middle > $last", start > middle && middle > last)
    assertTrue("e sale di una riga circa: ${start - last}", start - last > line * .6f)
    assertTrue("l'ultima riga sta sopra il fondo dell'area", last < b.bottom - margin + 2)
    // Le parole stanno al centro in orizzontale, non appoggiate a sinistra.
    val centerX = (end.minOf { it.first } + end.maxOf { it.first }) / 2f
    assertEquals("le parole sono centrate", zone().exactCenterX(), centerX, 6 * px)
    // Sopra le quattro righe in vista non resta inchiostro: la riga uscita è sfumata del tutto.
    val above = Rect(zone().left, zone().top, zone().right, (b.top + margin - 2 * px).toInt())
    proof(endImage, "salita-fine")
    assertEquals("niente inchiostro sopra le quattro righe", 0, pixels(endImage, above, ::isInk).size)
    assertTrue(before.isNotEmpty())
  }

  @Test fun `la parola nuova e' colorata e torna normale dopo 0,9 s`() {
    colors = Light.copy(accent = Color.Red)
    text = "ciao a tutti"
    show()
    advance(1200)
    assertEquals("dopo 0,9 s nessuna parola è colorata", 0, pixels(capture(), zone(), ::isRed).size)
    text = "ciao a tutti quanti"
    advance(16)
    val fresh = pixels(capture(), zone(), ::isRed)
    assertTrue("la parola appena detta è colorata: ${fresh.size}", fresh.size > 60)
    val ink = pixels(capture(), zone(), ::isInk)
    assertTrue("ed è l'ultima, a destra delle altre", fresh.map { it.first }.average() > ink.map { it.first }.average())
    advance(560)
    assertTrue("a 0,6 s è ancora colorata", pixels(capture(), zone(), ::isRed).size > 60)
    advance(352)
    assertEquals("a 0,93 s è del colore delle altre", 0, pixels(capture(), zone(), ::isRed).size)
  }

  @Test fun `la pressione stringe le parole verso il dito, l'alone cresce, e al rilascio parte onCommit`() {
    text = "ciao"
    show()
    advance(1200)
    val b = band()
    val finger = Offset(b.width() / 2f + 120 * px, b.height() / 2f)
    val fx = (b.left + finger.x).toInt()
    val fy = (b.top + finger.y).toInt()
    fun width(image: Bitmap) = pixels(image, b, ::isInk).let { p -> p.maxOf { it.first } - p.minOf { it.first } + 1 }
    val idle = capture()
    val w0 = width(idle)
    val l0 = luminance(idle.getPixel(fx, fy))

    compose.onNode(button).performTouchInput { down(finger) }
    advance(16)
    val early = capture()
    advance(304)
    val full = capture()
    assertEquals("niente onCommit finché il dito è giù", 0, commits)
    val ratio = width(full).toFloat() / w0
    assertEquals("le parole al 97 %: $ratio", .97f, ratio, .015f)
    val lFull = luminance(full.getPixel(fx, fy))
    assertTrue("l'alone sotto il dito scurisce il foglio: $l0 > $lFull", l0 > lFull + .05)
    // Cresce: a 60 dp dal dito, dopo un fotogramma l'alone non c'è ancora, alla fine sì.
    val ox = fx - (60 * px).toInt()
    val ringIdle = luminance(idle.getPixel(ox, fy))
    val ringEarly = luminance(early.getPixel(ox, fy))
    val ringFull = luminance(full.getPixel(ox, fy))
    assertTrue("a 60 dp: $ringIdle, poi $ringEarly, poi $ringFull", abs(ringEarly - ringIdle) < .01 && ringFull < ringIdle - .02)
    // L'inchiostro al 14 % sopra il foglio, al centro dell'alone.
    val expected = luminance(mix(Light.ink, LightSheet, .14f))
    assertEquals("al centro l'inchiostro al 14 %", expected, lFull, .02)
    // A 90 dp il bordo dell'alone non scurisce più.
    val edge = luminance(full.getPixel(minOf(fx + (92 * px).toInt(), b.right - 1).coerceAtMost(zone().right - 1), fy))
    assertTrue(edge > lFull)

    compose.onNode(button).performTouchInput { up() }
    advance(16)
    assertEquals("al rilascio, onCommit", 1, commits)
    advance(400)
    val after = capture()
    assertEquals("le parole tornano intere", w0.toFloat(), width(after).toFloat(), 2f)
    assertEquals("l'alone se ne va", l0, luminance(after.getPixel(fx, fy)), .005)

    // Un dito che esce dall'area non inserisce niente.
    compose.onNode(button).performTouchInput {
      down(finger)
      moveBy(Offset(0f, -200 * px))
      up()
    }
    advance(400)
    assertEquals("il dito uscito non inserisce", 1, commits)
  }

  @Test fun `l'area che si tocca e' larga quanto il componente e alta quanto le righe, con 16 dp di margine`() {
    text = "che tempo farà domani"
    show()
    val b = band()
    assertEquals(zone().width(), b.width())
    assertEquals(30 * px + 32 * px, b.height().toFloat(), 2f)
    assertEquals("al centro dell'altezza", zone().centerY().toFloat(), b.exactCenterY(), 2f)
    // Un tocco nel margine, lontano dalle lettere, conta.
    compose.onNode(button).performTouchInput { down(Offset(8 * px, 6 * px)); up() }
    advance(32)
    assertEquals(1, commits)
  }

  @Test fun `TalkBack sente un pulsante con le parole e l'azione inserire cosi' com'e', senza regione viva`() {
    text = "che tempo farà domani a Firenze"
    show()
    val node = compose.onNode(button).fetchSemanticsNode()
    assertEquals(listOf("che tempo farà domani a Firenze"), node.config[SemanticsProperties.ContentDescription])
    assertEquals("inserire così com'è", node.config[SemanticsActions.OnClick].label)
    assertNull("niente regione viva: ogni parziale non deve parlare", node.config.getOrNull(SemanticsProperties.LiveRegion))
    text = "che tempo farà domani a Firenze sabato"
    advance(32)
    assertEquals(listOf("che tempo farà domani a Firenze sabato"), compose.onNode(button).fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
    compose.onNode(button).performSemanticsAction(SemanticsActions.OnClick)
    advance(16)
    assertEquals(1, commits)
    enabled = false
    advance(32)
    val off = compose.onNode(button).fetchSemanticsNode().config
    assertTrue(off.contains(SemanticsProperties.Disabled))
    assertFalse(off.contains(SemanticsActions.OnClick))
    text = ""
    enabled = true
    advance(32)
    assertEquals("senza parole non c'è niente da toccare", 0, compose.onAllNodes(button).fetchSemanticsNodes().size)
  }

  @Test fun `con Riduci movimento niente salita, niente colore e la pressione senza scala`() {
    colors = Light.copy(accent = Color.Red)
    text = "uno\ndue\ntre\nquattro"
    show(motion = FluidMotionPolicy(durationScale = 0f))
    advance(500)
    text = "uno\ndue\ntre\nquattro\ncinque"
    advance(16)
    val first = capture()
    val firstLow = pixels(first, zone(), ::isInk).maxOf { it.second }
    assertEquals("nessuna parola colorata", 0, pixels(first, zone(), ::isRed).size)
    advance(600)
    val settled = capture()
    assertEquals("la riga nuova è già al suo posto al primo fotogramma", pixels(settled, zone(), ::isInk).maxOf { it.second }, firstLow)
    val b = band()
    val margin = 16 * px
    val above = Rect(zone().left, zone().top, zone().right, (b.top + margin - 2 * px).toInt())
    assertEquals("la riga uscita resta sfumata, ferma", 0, pixels(settled, above, ::isInk).size)

    text = "ciao"
    advance(200)
    val bb = band()
    val finger = Offset(bb.width() / 2f + 120 * px, bb.height() / 2f)
    fun width(image: Bitmap) = pixels(image, bb, ::isInk).let { p -> p.maxOf { it.first } - p.minOf { it.first } + 1 }
    val idle = capture()
    val w0 = width(idle)
    compose.onNode(button).performTouchInput { down(finger) }
    advance(16)
    val pressed = capture()
    assertEquals("niente scala", w0, width(pressed))
    val fx = (bb.left + finger.x).toInt()
    val fy = (bb.top + finger.y).toInt()
    val l0 = luminance(idle.getPixel(fx, fy))
    val now = luminance(pressed.getPixel(fx, fy))
    advance(300)
    assertTrue("l'alone c'è subito", now < l0 - .02)
    assertEquals("e non cresce", now, luminance(capture().getPixel(fx, fy)), .005)
    compose.onNode(button).performTouchInput { up() }
    advance(16)
    assertEquals(1, commits)
  }

  @Test fun `da destra a sinistra la parola nuova e' la prima da sinistra`() {
    colors = Light.copy(accent = Color.Red)
    text = "שלום עולם יפה"
    show(direction = LayoutDirection.Rtl)
    advance(16)
    val image = capture()
    val red = pixels(image, zone(), ::isRed)
    val ink = pixels(image, zone(), ::isInk)
    assertTrue("le lettere ebraiche si disegnano: ${ink.size} ${red.size}", red.size > 30 && ink.size > 30)
    assertTrue("«יפה» è a sinistra", red.map { it.first }.average() < ink.map { it.first }.average())
    assertEquals(listOf("שלום עולם יפה"), compose.onNode(button).fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
  }

  @Test fun `al 200 per cento le righe crescono e l'area le segue senza tagliarle`() {
    text = "uno\ndue\ntre\nquattro\ncinque\nsei"
    show(fontScale = 2f)
    advance(600)
    val b = band()
    // Da Android 14 la scala del testo non è lineare: l'interlinea non raddoppia, ma cresce. Le righe restano quattro.
    val line = (b.height() - 32 * px) / 4f
    assertTrue("le righe crescono: ${line / px} dp", line > 30 * px * 1.25f)
    val image = capture()
    proof(image, "duecento")
    val ink = pixels(image, Rect(zone().left, 0, zone().right, image.height), ::isInk)
    assertTrue("l'ultima riga sta dentro l'area", ink.maxOf { it.second } <= b.bottom - 16 * px + 2)
    assertTrue("sopra le quattro righe niente", ink.minOf { it.second } >= b.top + 16 * px - 2 * px)
    assertTrue("e nessuna riga è tagliata ai lati", ink.minOf { it.first } > b.left && ink.maxOf { it.first } < b.right - 1)
    compose.onNode(button).performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(1, commits)
  }

  @Test fun `con il contrasto alto del sistema la parola nuova resta all'inchiostro pieno`() {
    colors = Light.copy(accent = Color.Red)
    text = "ciao a tutti quanti"
    show(systemContrast = FluidSystemContrast.High)
    advance(16)
    val image = capture()
    assertEquals("nessuna parola colorata col contrasto alto", 0, pixels(image, zone(), ::isRed).size)
    assertTrue("le parole ci sono all'inchiostro pieno", pixels(image, zone(), ::isInk).size > 100)
  }

  @Test fun `la scena nella galleria monta sopra la luce e al tocco inserisce le parole cosi' come sono`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) { NewElementsPageAt(onBack = {}, initial = "testo-dal-vivo") }
    }
    advance(900)
    compose.onNodeWithTag(LiveDictationTags.Zone).assertExists()
    val liveButton = hasAnyAncestor(hasTestTag(LiveDictationTags.Zone)) and button
    val node = compose.onNode(liveButton).fetchSemanticsNode()
    val spoken = node.config[SemanticsProperties.ContentDescription].single()
    assertTrue("le parole simulate arrivano: '$spoken'", spoken.startsWith("che"))
    proof(capture(), "scena-galleria")
    compose.onNode(liveButton).performSemanticsAction(SemanticsActions.OnClick)
    advance(120)
    val insertedNode = compose.onNodeWithTag(LiveDictationTags.Inserted).fetchSemanticsNode()
    val texts = insertedNode.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertTrue("la riga mostra il testo inserito: $texts vs '$spoken'", texts.any { spoken in it })
  }

  /**
   * La leggibilità sui pixel, sopra una luce di prova fatta di gradienti dei colori del fascio «Aurora di Aria» al
   * massimo: in chiaro il blu `#2948E0` (il caso peggiore di NOTE.md) e i suoi vicini, in scuro il centro bianco.
   * Come nel prototipo: il fondo che vede il testo è quello a 2 dp dalle lettere, e conta il 10 % dei punti più
   * scoperti. Le parole e la parola colorata devono stare a ≥ 3:1 (testo grande); senza alone, sullo stesso fondo, no.
   */
  @Test fun `con l'alone le parole restano a 3 a 1 sopra il fondo peggiore, chiaro e scuro`() {
    val report = StringBuilder()
    // I colori del fascio contro cui le parole senza niente non arrivano a 3:1 (in chiaro 2,59–3,48, la colorata 1,07–1,25;
    // in scuro 1,00–1,82, la colorata 1,03–1,73), in gradienti: il caso peggiore di NOTE.md su tutta la larghezza.
    val lightGround = Brush.horizontalGradient(listOf(0xFF2948E0, 0xFF2F55F0, 0xFF2948E0, 0xFF7B4DF0, 0xFF2948E0).map(::Color))
    val darkGround = Brush.horizontalGradient(listOf(0xFFFFFFFF, 0xFF4FF0D0, 0xFFFFFFFF, 0xFF35E0B8, 0xFFFFFFFF, 0xFF2FD6C3, 0xFFFFFFFF).map(::Color))
    text = "Domani a Firenze piove\nporto l'ombrello rosso"
    ground = lightGround
    show()
    for ((name, scheme) in listOf("chiaro" to Triple(Light, LightSheet, lightGround), "scuro" to Triple(Dark, DarkSheet, darkGround))) {
      val (palette, sheet, light) = scheme
      // Ogni giro riparte con una parola nuova: la colorata resta piena per tutte le catture (< 700 ms).
      text = if (name == "chiaro") "Domani a Firenze piove\nporto l'ombrello rosso" else "Domani a Firenze piove\nporto l'ombrello blu"
      ground = light; halo = sheet; colors = palette
      advance(32)
      val seen = capture()
      halo = Color.Transparent
      advance(32)
      val bare = capture()
      ground = SolidColor(Color.Black); colors = FluidLiveDictationColors(Color.White, Color.White, Color.Transparent)
      advance(32)
      val glyphs = capture()
      colors = FluidLiveDictationColors(Color.Transparent, Color.White, Color.Transparent)
      advance(32)
      val accentGlyphs = capture()
      ground = light; halo = sheet; colors = palette

      proof(seen, "leggibilita-$name")
      proof(bare, "senza-alone-$name")
      val area = zone()
      val ring = ringAt(glyphs, accentGlyphs, area, 2 * px)
      val inkWith = ring.filter { !it.accent }.map { contrast(palette.ink, seen.getPixel(it.x, it.y)) }.sorted()
      val accentWith = ring.filter { it.accent }.map { contrast(palette.accent, seen.getPixel(it.x, it.y)) }.sorted()
      val inkBare = ring.filter { !it.accent }.map { contrast(palette.ink, bare.getPixel(it.x, it.y)) }.sorted()
      fun p10(v: List<Double>) = v[(v.size * .10).toInt()]
      report.append("$name: parole p10 ${"%.2f".format(p10(inkWith))} min ${"%.2f".format(inkWith.first())}, colorata p10 ${"%.2f".format(p10(accentWith))} min ${"%.2f".format(accentWith.first())}, senza alone p10 ${"%.2f".format(p10(inkBare))} min ${"%.2f".format(inkBare.first())} (${inkWith.size} + ${accentWith.size} punti)\n")
      assertTrue("$name, parole: $report", p10(inkWith) >= 3.0)
      assertTrue("$name, parola colorata: $report", p10(accentWith) >= 3.0)
      assertTrue("$name, il fondo è davvero ostile senza alone: $report", p10(inkBare) < 3.0)
    }
    println("K-14 · leggibilità a 2 dp dalle lettere\n$report")
    System.getenv("LIVE_DICTATION_PROOFS")?.let { java.io.File(it, "leggibilita.txt").writeText(report.toString()) }
  }

  /**
   * Il costo: con le parole ferme e una luce che si muove sotto a ogni fotogramma il componente non misura, non
   * registra e non disegna niente; una riga nuova misura una volta e registra l'alone una volta, e la salita e il
   * ritorno del colore cambiano solo proprietà dei livelli.
   */
  @Test fun `con le parole ferme niente misure, registrazioni o disegni, anche sopra una luce che si muove`() {
    text = "uno\ndue\ntre\nquattro"
    show(movingLight = true)
    advanceDrawing(1200)
    FluidLiveDictationDiagnostics.reset()
    lightDraws = 0
    advanceDrawing(60 * 16)
    assertTrue("la luce sotto si ridisegna davvero: $lightDraws", lightDraws >= 55)
    val still = "ferme, 60 fotogrammi (luce ridisegnata $lightDraws volte): misure ${FluidLiveDictationDiagnostics.layouts}, registrazioni ${FluidLiveDictationDiagnostics.recordings}, disegni ${FluidLiveDictationDiagnostics.draws}"
    assertEquals(still, 0L, FluidLiveDictationDiagnostics.layouts)
    assertEquals(still, 0L, FluidLiveDictationDiagnostics.recordings)
    assertEquals(still, 0L, FluidLiveDictationDiagnostics.draws)

    text = "uno\ndue\ntre\nquattro\ncinque"
    advanceDrawing(400)
    val rise = "riga nuova e salita, 25 fotogrammi: misure ${FluidLiveDictationDiagnostics.layouts}, alone ${FluidLiveDictationDiagnostics.haloRecordings}, registrazioni ${FluidLiveDictationDiagnostics.recordings}, disegni ${FluidLiveDictationDiagnostics.draws}, " +
      "%.3f ms per disegno".format(FluidLiveDictationDiagnostics.drawNanos / 1e6 / max(1L, FluidLiveDictationDiagnostics.draws))
    assertEquals(rise, 1L, FluidLiveDictationDiagnostics.layouts)
    assertEquals(rise, 1L, FluidLiveDictationDiagnostics.haloRecordings)
    assertTrue(rise, FluidLiveDictationDiagnostics.recordings <= 3)
    assertTrue(rise, FluidLiveDictationDiagnostics.draws >= 10)

    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(700)
    val fade = "ritorno del colore: registrazioni ${FluidLiveDictationDiagnostics.recordings}, disegni ${FluidLiveDictationDiagnostics.draws}, " +
      "%.3f ms per disegno".format(FluidLiveDictationDiagnostics.drawNanos / 1e6 / max(1L, FluidLiveDictationDiagnostics.draws))
    assertEquals(fade, 0L, FluidLiveDictationDiagnostics.recordings)
    FluidLiveDictationDiagnostics.reset()
    advanceDrawing(60 * 16)
    assertEquals("di nuovo ferme", 0L, FluidLiveDictationDiagnostics.draws)
    println("K-14 · costo\n$still\n$rise\n$fade")
    System.getenv("LIVE_DICTATION_PROOFS")?.let { java.io.File(it, "costo.txt").writeText("$still\n$rise\n$fade\n") }
  }

  @Test fun `ripartenza da molte righe e salto multi-riga restano dentro l'area senza righe fantasma`() {
    val twelve = (1..12).joinToString("\n") { "riga $it" }
    text = twelve
    show()
    advance(500)
    // Ripartenza diretta 12 -> 1 riga senza stringa vuota: al primo fotogramma la parola deve essere visibile al centro.
    text = "ciao"
    advance(16)
    val b1 = band()
    val shrinkFrame1 = pixels(capture(), b1, ::isInk)
    assertTrue("ripartenza 12->1 visibile al fotogramma 1: ${shrinkFrame1.size}", shrinkFrame1.size > 40)
    advance(400)
    val shrinkSettled = pixels(capture(), b1, ::isInk)
    assertEquals(
      "ripartenza 12->1 già in posizione senza salto fuori riquadro",
      shrinkSettled.map { it.second }.average(),
      shrinkFrame1.map { it.second }.average(),
      3 * px.toDouble(),
    )

    // Salto improvviso 1 -> 12 righe: al primo fotogramma le ultime 4 righe sono visibili e niente righe mai viste sopra.
    text = twelve
    advance(16)
    val b12 = band()
    val burstImg = capture()
    val burstFrame1 = pixels(burstImg, b12, ::isInk)
    assertTrue("salto 1->12 visibile al fotogramma 1: ${burstFrame1.size}", burstFrame1.size > 200)
    val above = Rect(zone().left, zone().top, zone().right, (b12.top + 16 * px - 2 * px).toInt())
    assertEquals("nessuna riga leaving mai vista sopra le 4 righe", 0, pixels(burstImg, above, ::isInk).size)
  }

  @Test fun `in altezza adattata crescere da 1 a 2 righe non lancia una salita a vuoto`() {
    text = "uno"
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Box(Modifier.size(360.dp, 320.dp).background(ground).testTag(Zone)) {
          FluidLiveDictationText(
            text = text, haloColor = halo, onCommit = { commits++ }, colors = colors, enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
    advanceDrawing(1200)
    FluidLiveDictationDiagnostics.reset()
    text = "uno\ndue"
    // Con delta == 0 e nessuna riga in uscita, niente animazione di salita da 320 ms (solo il disegno della nuova parola).
    advanceDrawing(400)
    assertTrue(
      "attesi al più 2 disegni senza animazione di salita a vuoto, invece ${FluidLiveDictationDiagnostics.draws}",
      FluidLiveDictationDiagnostics.draws <= 2L,
    )
  }

  // ---------------------------------------------------------------------------------------------------------------

  private class RingPoint(val x: Int, val y: Int, val accent: Boolean)

  /**
   * I punti a [distance] px (± mezzo pixel) dalle lettere, con la lettera più vicina colorata o no. Le lettere sono i
   * pixel coperti per più di metà in [glyphs] (tutte le lettere in bianco sul nero) e [accentGlyphs] (solo la colorata).
   */
  private fun ringAt(glyphs: Bitmap, accentGlyphs: Bitmap, area: Rect, distance: Float): List<RingPoint> {
    val w = area.width()
    val h = area.height()
    val glyph = BooleanArray(w * h)
    val accent = BooleanArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      glyph[y * w + x] = luminance(glyphs.getPixel(area.left + x, area.top + y)) > .5
      accent[y * w + x] = luminance(accentGlyphs.getPixel(area.left + x, area.top + y)) > .5
    }
    val reach = (distance + 1).toInt()
    val out = ArrayList<RingPoint>()
    for (y in 0 until h) for (x in 0 until w) {
      if (glyph[y * w + x]) continue
      var best = Float.MAX_VALUE
      var bestAccent = false
      for (dy in -reach..reach) for (dx in -reach..reach) {
        val xx = x + dx
        val yy = y + dy
        if (xx !in 0 until w || yy !in 0 until h || !glyph[yy * w + xx]) continue
        val d = sqrt((dx * dx + dy * dy).toFloat())
        if (d < best) {
          best = d
          bestAccent = accent[yy * w + xx]
        }
      }
      if (abs(best - distance) <= .5f) out += RingPoint(area.left + x, area.top + y, bestAccent)
    }
    return out
  }

  private companion object {
    const val Zone = "zona"
    val LightSheet = Color(0xFFE4DFF4)
    val DarkSheet = Color(0xFF16141F)
    val Light = FluidLiveDictationColors(ink = Color(0xFF141925), accent = Color(0xFF5B3FE8), press = FluidLiveDictationDefaults.pressColor(Color(0xFF141925)))
    val Dark = FluidLiveDictationColors(ink = Color(0xFFFFFFFF), accent = Color(0xFFC9BCFF), press = FluidLiveDictationDefaults.pressColor(Color.White))

    fun channel(v: Int): Double = (v / 255.0).let { if (it <= .04045) it / 12.92 else ((it + .055) / 1.055).pow(2.4) }
    fun luminance(c: Int): Double =
      .2126 * channel(android.graphics.Color.red(c)) + .7152 * channel(android.graphics.Color.green(c)) + .0722 * channel(android.graphics.Color.blue(c))
    fun luminance(c: Color): Double = luminance(android.graphics.Color.argb(255, (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()))
    fun contrast(a: Color, b: Int): Double {
      val la = luminance(a)
      val lb = luminance(b)
      return (max(la, lb) + .05) / (minOf(la, lb) + .05)
    }
    fun mix(top: Color, bottom: Color, alpha: Float) = Color(
      top.red * alpha + bottom.red * (1 - alpha), top.green * alpha + bottom.green * (1 - alpha), top.blue * alpha + bottom.blue * (1 - alpha),
    )
  }
}
