package dev.antigravity.fluidengine.aiui.aria

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RenderNode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPearl
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassWarmUpState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * F9.15 · La Perla montata: quello che il nucleo ([AriaPearlSimTest]) non vede. TalkBack (lo stato a parole, una volta
 * per cambio e mai a ogni fotogramma), la pausa quando non si vede, «Riduci movimento», la regola dell'unica Perla
 * animata, la lente solo dove serve, e il ripiego a sagome dove non c'è AGSL.
 *
 * F9.15b · I due programmi della goccia sono sorgenti del vetro dell'engine (`GlassPearlShaders.kt`, in `engine-ui`): qui
 * li prova la **sonda vera** del vetro, senza ganci di casa, col compilatore della prova. Lo Skia di Robolectric li
 * compila per intero, otto pezzi su otto (i programmi a otto pezzi delle lastre invece li rifiuta per taglia, «program
 * is too large»): lo controllano le prove che leggono il verdetto. Qui le lambda di disegno girano (un canvas hardware
 * che registra), ma niente viene rasterizzato: i pixel dello shader vero li disegna il banco sul PC (`perla_banco.py`,
 * con skia), dalle stesse pose; quelli del ripiego a sagome, che non ha shader, si guardano qui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class FluidAriaMarkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val pearls = ArrayList<AriaPearl>()
  private val probe: (AriaPearl) -> Unit = { pearl -> if (pearl !in pearls) pearls.add(pearl) }
  private var scene by mutableStateOf<(@Composable () -> Unit)?>(null)
  private var dark by mutableStateOf(true)
  private var started = false
  private val window = RenderNode("perla • finestra")

  @Before fun programs() {
    compose.mainClock.autoAdvance = false
    // La sonda vera, senza i verdetti di un'altra prova. Il riscaldamento spento: è un fotogramma fuori schermo a
    // finestra ferma, che con queste prove non c'entra; lo accende la prova che lo guarda.
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun restore() {
    FluidGlassDiagnostics.resetForTesting()
    window.discardDisplayList()
  }

  /** Un fotogramma per volta: l'orologio avanza, gli stati scritti si consegnano, il looper gira. */
  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
    Snapshot.sendApplyNotifications()
  }

  /** Disegna la finestra su un canvas hardware: le lambda di disegno girano, niente viene rasterizzato. */
  private fun draw() = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    window.setPosition(0, 0, view.width, view.height)
    val canvas = window.beginRecording()
    try {
      view.draw(canvas)
    } finally {
      window.endRecording()
    }
  }

  private fun show(drawn: Boolean = true, content: @Composable () -> Unit) {
    pearls.clear()
    scene = content
    if (!started) {
      started = true
      compose.setContent {
        val current = scene ?: return@setContent
        key(current) {
          FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
            // Una scena delle Perle per prova: quella di serie è del processo, e una prova non deve ereditarla da un'altra.
            CompositionLocalProvider(LocalAriaStage provides remember { AriaStage() }, LocalAriaPearlProbe provides probe) {
              Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { current() }
            }
          }
        }
      }
    }
    advance(160)
    if (drawn) {
      draw()
      advance(64)
    }
  }

  private fun description(tag: String): String? =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

  // ------------------------------------------------------------------------------------------------ TalkBack

  @Test fun `TalkBack sente lo stato a parole, una frase per stato`() {
    var state by mutableStateOf(FluidAriaState.Idle)
    show { FluidAriaMark(state, Modifier.testTag("perla"), size = 36.dp) }
    val strings = FluidAriaStrings()
    for (next in FluidAriaState.entries) {
      state = next
      advance(96)
      assertEquals(strings.describe(next), description("perla"))
      val live = compose.onNodeWithTag("perla").fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion)
      // A riposo il nome non si annuncia da solo; quello che Aria fa sì, e con garbo (non interrompe chi sta parlando).
      if (next == FluidAriaState.Idle) assertNull("a riposo non è una regione viva", live) else assertEquals(LiveRegionMode.Polite, live)
    }
    assertEquals("Aria", strings.describe(FluidAriaState.Idle))
    assertEquals("Aria is thinking", FluidAriaStrings.english().describe(FluidAriaState.Thinking))
  }

  @Test fun `con un testo accanto la Perla tace`() {
    show { FluidAriaMark(FluidAriaState.Thinking, Modifier.testTag("perla"), size = 24.dp, announce = false) }
    val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
    assertTrue("TalkBack non deve trovare niente da leggere: ${all.map { it.config }}", all.isEmpty())
  }

  @Test fun `mentre si muove non manda eventi a TalkBack, e ne manda quando cambia lo stato`() {
    val manager = compose.activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val shadow = shadowOf(manager)
    shadow.setEnabled(true)
    shadow.setTouchExplorationEnabled(true)
    shadow.setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo()))
    var state by mutableStateOf(FluidAriaState.Thinking)
    show { FluidAriaMark(state, Modifier.testTag("perla").padding(40.dp), size = 96.dp) }
    val pearl = pearls.single()
    advance(400)
    val before = pearl.steps
    val quietFrom = shadow.sentAccessibilityEvents.size
    // Tre secondi di orbite: un passo a fotogramma, e nessun evento.
    var framesWithEvents = 0
    repeat(180) {
      val had = shadow.sentAccessibilityEvents.size
      advance(16)
      draw()
      if (shadow.sentAccessibilityEvents.size > had) framesWithEvents++
    }
    assertTrue("la Perla non si è mossa (${pearl.steps - before} passi)", pearl.steps - before >= 150)
    val moving = shadow.sentAccessibilityEvents.drop(quietFrom)
    val contentEvents = moving.count { it.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED }
    assertEquals("eventi di contenuto mentre la Perla si muove (fotogrammi con eventi: $framesWithEvents)", 0, contentEvents)
    // Lo stato cambia: adesso sì, e una volta sola (qualche evento nello stesso rinnovo, non uno a fotogramma).
    val changeFrom = shadow.sentAccessibilityEvents.size
    state = FluidAriaState.Answering
    var changedFrames = 0
    repeat(120) {
      val had = shadow.sentAccessibilityEvents.size
      advance(16)
      draw()
      if (shadow.sentAccessibilityEvents.size > had) changedFrames++
    }
    assertEquals("Aria sta scrivendo la risposta", description("perla"))
    assertTrue("al cambio di stato TalkBack non ha saputo niente", shadow.sentAccessibilityEvents.size > changeFrom)
    assertTrue("al cambio di stato gli eventi arrivano in $changedFrames fotogrammi su 120: deve essere un rinnovo solo", changedFrames <= 3)
  }

  // ------------------------------------------------------------------------------------------------ il costo

  @Test fun `mentre si muove ridisegna solo se stessa`() {
    var neighbour = 0
    show {
      // Un pannello con uno strato suo, come una pagina o una barra: dentro, la Perla e un vicino che conta i suoi disegni.
      Box(Modifier.padding(40.dp).graphicsLayer()) {
        Box(Modifier.size(200.dp).drawBehind { neighbour++ })
        FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(50.dp), size = 96.dp)
      }
    }
    val pearl = pearls.single()
    repeat(20) {
      advance(16)
      draw()
    }
    val drawn = neighbour
    val steps = pearl.steps
    repeat(120) {
      advance(16)
      draw()
    }
    assertTrue("la Perla non si è mossa", pearl.steps - steps >= 100)
    // La goccia ha uno strato suo: i suoi 120 passi non registrano di nuovo lo strato del pannello, e il vicino non si ridisegna.
    assertEquals("il vicino si è ridisegnato mentre la Perla si muoveva", drawn, neighbour)
  }

  @Test fun `si muove solo quando si vede`() {
    var away by mutableStateOf(true)
    show {
      // Fuori dallo schermo: la finestra è alta 900 dp.
      FluidAriaMark(FluidAriaState.Thinking, Modifier.offset(y = if (away) 3000.dp else 100.dp), size = 96.dp)
    }
    val pearl = pearls.single()
    advance(1_000)
    assertEquals("fuori dallo schermo non deve fare un passo", 0, pearl.steps)
    away = false
    advance(1_000)
    val seen = pearl.steps
    assertTrue("in vista deve muoversi ($seen passi in un secondo)", seen >= 40)
    // La pagina va in secondo piano: il ciclo si ferma, e riparte quando torna.
    compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    advance(200)
    val paused = pearl.steps
    advance(1_000)
    assertEquals("con la pagina ferma non deve fare un passo", paused, pearl.steps)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    advance(1_000)
    assertTrue("tornata in primo piano deve ripartire", pearl.steps > paused + 30)
  }

  @Test fun `a riposo e in finito da piccola dorme fra un gesto e l'altro`() {
    var state by mutableStateOf(FluidAriaState.Idle)
    show { FluidAriaMark(state, Modifier.padding(40.dp), size = 24.dp) }
    val pearl = pearls.single()
    advance(500)
    // Tredici secondi, due gesti: la finestra del gesto dura un secondo e mezzo, il resto è sonno.
    val before = pearl.steps
    advance(13_000)
    val steps = pearl.steps - before
    val frames = 13_000 / 16
    assertTrue("a riposo da piccola ha fatto $steps passi in $frames fotogrammi: deve dormire fra i gesti", steps < frames * 45 / 100)
    assertTrue("a riposo da piccola non ha mai fatto un gesto ($steps passi)", steps > 40)
    state = FluidAriaState.Done
    advance(4_000)
    // In «finito», da piccola, la goccia accesa batte ogni due secondi e mezzo: fra un battito e l'altro dorme.
    val arrived = pearl.steps
    advance(8_000)
    val beats = pearl.steps - arrived
    assertTrue("in «finito» da piccola ha fatto $beats passi in 500 fotogrammi: deve dormire fra i battiti", beats < 500 * 55 / 100)
    assertTrue("in «finito» da piccola non ha mai battuto ($beats passi)", beats > 30)
    // E si sveglia subito quando lo stato cambia.
    val asleep = pearl.steps
    state = FluidAriaState.Thinking
    advance(500)
    assertTrue(pearl.steps > asleep + 15)
  }

  @Test fun `con Riduci movimento non fa un passo e la posa cambia subito`() {
    var state by mutableStateOf(FluidAriaState.Idle)
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
        FluidAriaMark(state, Modifier.padding(40.dp), size = 96.dp)
      }
    }
    val pearl = pearls.single()
    advance(1_000)
    assertEquals(0, pearl.steps)
    for (next in listOf(FluidAriaState.Thinking, FluidAriaState.Listening, FluidAriaState.Error)) {
      state = next
      advance(32)
      val still = AriaPearlSim(next, AriaPearlSize.Large).also { it.still = true; it.snap() }
      for (j in still.p.indices) assertEquals("$next, canale $j: la posa ferma deve arrivare subito", still.p[j], pearl.sim.p[j], 1.0e-4f)
      assertEquals("$next: nessun passo", 0, pearl.steps)
    }
  }

  @Test fun `una Perla non animata e ferma nella sua posa`() {
    show { FluidAriaMark(FluidAriaState.Answering, Modifier.padding(40.dp), size = 36.dp, animated = false) }
    val pearl = pearls.single()
    advance(2_000)
    assertEquals(0, pearl.steps)
    val still = AriaPearlSim(FluidAriaState.Answering, AriaPearlSize.Medium).also { it.still = true; it.snap() }
    for (j in still.p.indices) assertEquals(still.p[j], pearl.sim.p[j], 1.0e-4f)
  }

  @Test fun `di due Perle animate si muove solo l'ultima arrivata`() {
    var second by mutableStateOf(false)
    show {
      Column(Modifier.padding(40.dp)) {
        FluidAriaMark(FluidAriaState.Thinking, Modifier.testTag("prima"), size = 36.dp)
        if (second) FluidAriaMark(FluidAriaState.Answering, Modifier.testTag("seconda").padding(top = 40.dp), size = 96.dp)
      }
    }
    val first = pearls.single()
    advance(600)
    assertTrue("da sola, la prima si muove", first.steps > 20)
    second = true
    // La prima va alla posa ferma del suo stato (qualche fotogramma di molle) e poi sta.
    advance(2_500)
    assertEquals(2, pearls.size)
    val other = pearls.first { it !== first }
    val firstSettled = first.steps
    val otherBefore = other.steps
    advance(1_500)
    assertEquals("con un'altra Perla in pagina la prima deve restare ferma", firstSettled, first.steps)
    assertTrue("l'ultima arrivata si muove", other.steps - otherBefore > 60)
    val still = AriaPearlSim(FluidAriaState.Thinking, AriaPearlSize.Medium).also { it.still = true; it.snap() }
    for (j in still.p.indices) assertEquals("la prima è alla posa ferma, canale $j", still.p[j], first.sim.p[j], 0.01f)
    // Quando l'ultima esce, la prima riprende.
    second = false
    advance(1_000)
    assertTrue("uscita la seconda, la prima riprende", first.steps > firstSettled + 30)
  }

  // ------------------------------------------------------------------------------------------------ la materia

  @Test fun `la lente c'e solo da media in su e solo se c'e qualcosa da piegare`() {
    var side by mutableStateOf(96.dp)
    var withBackdrop by mutableStateOf(true)
    var reduce by mutableStateOf(false)
    show {
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surface))
      CompositionLocalProvider(LocalFluidReduceTransparency provides reduce) {
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(60.dp), size = side, backdrop = if (withBackdrop) backdrop else null)
      }
    }
    val pearl = pearls.single()
    assertTrue("da grande, con un fondale, la lente c'è", pearl.lens)
    draw()
    assertTrue("su Android 13 e oltre la goccia è lo shader", pearl.painter.shaded)
    val verdicts = FluidGlassDiagnostics.shaderVerdicts
    assertTrue("il compilatore della prova deve accettare la lente: $verdicts", verdicts.containsKey("GlassPearlLensShaderString") && verdicts["GlassPearlLensShaderString"] == null)
    side = 36.dp
    advance(64)
    assertTrue("da media la lente c'è", pearl.lens)
    side = 24.dp
    advance(64)
    assertFalse("da piccola la lente non si monta: niente cattura", pearl.lens)
    side = 20.dp
    advance(64)
    assertFalse(pearl.lens)
    side = 96.dp
    withBackdrop = false
    advance(64)
    assertFalse("senza fondale non c'è niente da piegare", pearl.lens)
    withBackdrop = true
    reduce = true
    advance(64)
    assertFalse("con «Riduci trasparenza» la goccia non piega lo sfondo", pearl.lens)
    assertTrue("con «Riduci trasparenza» la tinta copre", pearl.uniforms.tint >= AriaPearlUniforms.DenseTint)
  }

  @Test fun `disegna solo il riquadro dei pezzi`() {
    val side = 96 * 2f
    val box = side * 1.5f
    // Senza niente fuori dalla sagoma (né luce, né alone, né pezzi accesi) il rettangolo dipinto è il riquadro dei
    // pezzi: per le colonne dell'ascolto meno del quadrato del segno.
    show { FluidAriaMark(FluidAriaState.Listening, Modifier.padding(80.dp), size = 96.dp, animated = false, shadow = FluidAriaShadow(0f, 0f, 0f, 0f)) }
    draw()
    val bare = pearls.single().painter.lastRect
    assertTrue("non ha disegnato niente", bare.width > 0f && bare.height > 0f)
    assertTrue("ha dipinto ${bare.width} × ${bare.height} px su un segno da $side: deve bastare il riquadro dei pezzi", bare.width * bare.height < side * side)
    // Con un pezzo acceso (la punta della penna) il rettangolo prende anche il suo alone, ma resta ben dentro il margine.
    show { FluidAriaMark(FluidAriaState.Answering, Modifier.padding(80.dp), size = 96.dp, animated = false, shadow = FluidAriaShadow(0f, 0f, 0f, 0f)) }
    draw()
    val rect = pearls.single().painter.lastRect
    assertTrue("ha dipinto ${rect.width} × ${rect.height} px, il margine intero è $box", rect.width * rect.height < box * box * 0.7f)
    // Con l'alone (su scuro, da grande) il rettangolo si allarga, ma mai oltre una volta e mezza il lato.
    show { FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(80.dp), size = 96.dp, animated = false, shadow = FluidAriaShadow.OfLight) }
    draw()
    val wide = pearls.single().painter.lastRect
    assertTrue(wide.width <= side * 1.5f + 2f && wide.height <= side * 1.5f + 2f)
  }

  @Test fun `senza AGSL restano le sagome colorate`() {
    // Il compilatore del dispositivo rifiuta ogni sorgente: il gancio di prova del vetro, lo stesso per tutto l'engine.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    try {
      show {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surface))
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(60.dp), size = 96.dp, backdrop = backdrop, animated = false)
      }
      val pearl = pearls.single()
      draw()
      assertFalse("senza AGSL la lente non si monta", pearl.lens)
      assertFalse("senza AGSL il pittore deve usare le sagome", pearl.painter.shaded)
      // La tavola per la consegna: ogni stato in tre misure, su scuro e su chiaro, com'è senza AGSL.
      writeShapesBoard()
      // I pixel delle sagome, su una tela software: il ripiego non ha shader, quindi qui si vede davvero.
      for (state in FluidAriaState.entries) for (size in listOf(24.dp, 36.dp, 96.dp)) {
        val image = shapes(state, size, backdropLum = AriaPearl.DarkBackdrop)
        val pixels = image.toPixelMap()
        var covered = 0
        var red = 0
        var blue = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
          val c = pixels[x, y]
          if (c.alpha < 0.5f) continue
          covered++
          if (c.red > c.blue + 0.15f) red++
          if (c.blue > c.red + 0.05f) blue++
        }
        val share = covered.toFloat() / (pixels.width * pixels.height)
        assertTrue("$state a $size: la sagoma copre il ${(share * 100).toInt()}% del riquadro", share > 0.03f && share < 0.75f)
        if (state == FluidAriaState.Error) {
          assertTrue("$state a $size: l'errore deve essere rosso ($red su $covered)", red > covered * 6 / 10)
        } else {
          assertTrue("$state a $size: i colori di Aria sono blu e viola ($blue su $covered)", blue > covered * 6 / 10)
        }
        // Gli angoli del riquadro sono vuoti: la sagoma sta nel suo quadrato.
        assertEquals(0f, pixels[0, 0].alpha, 0.01f)
        assertEquals(0f, pixels[pixels.width - 1, pixels.height - 1].alpha, 0.01f)
      }
    } finally {
      FluidGlassDiagnostics.resetForTesting()
    }
  }

  /**
   * Scrive `build/aria-tavole/ripiego-sagome-<fondo>.png`: i sette stati a 96, 36 e 24 dp nel disegno senza AGSL, sul
   * fondo scuro e su quello chiaro. Sono i pixel veri del pittore, non una simulazione.
   */
  private fun writeShapesBoard() {
    val sides = listOf(96.dp, 36.dp, 24.dp)
    val cell = 300
    for ((name, lum, ground) in listOf(Triple("scuro", AriaPearl.DarkBackdrop, 0xFF0E111C.toInt()), Triple("chiaro", AriaPearl.LightBackdrop, 0xFFF1F3F9.toInt()))) {
      val board = Bitmap.createBitmap(cell * sides.size, cell * FluidAriaState.entries.size, Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(board)
      canvas.drawColor(ground)
      FluidAriaState.entries.forEachIndexed { row, state ->
        sides.forEachIndexed { column, side ->
          val image = shapes(state, side, lum).asAndroidBitmap()
          canvas.drawBitmap(image, column * cell + (cell - image.width) / 2f, row * cell + (cell - image.height) / 2f, null)
        }
      }
      val folder = File("build/aria-tavole").apply { mkdirs() }
      File(folder, "ripiego-sagome-$name.png").outputStream().use { board.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }

  /** La posa ferma di [state] disegnata a sagome su una tela software, in un riquadro largo una volta e mezza il lato. */
  private fun shapes(state: FluidAriaState, side: Dp, backdropLum: Float): ImageBitmap {
    val density = 2f
    val sidePx = side.value * density
    val boxPx = (sidePx * 1.5f).toInt()
    val sim = AriaPearlSim(state, AriaPearlSize.of(side.value)).also { it.still = true; it.snap() }
    val u = AriaPearlUniforms()
    u.fill(sim, AriaPearlOptics().set(side.value), density, backdropLum, 0f, 0f, 0f, 0f, dense = false)
    val image = ImageBitmap(boxPx, boxPx)
    val painter = AriaPearlPainter()
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), Size(boxPx.toFloat(), boxPx.toFloat())) {
      with(painter) { drawPearl(u, sidePx) }
    }
    assertFalse(painter.shaded)
    return image
  }

  // ------------------------------------------------------------------------------------------------ F9.15b, dopo la review

  @Test fun `i due shader sono nell'elenco della sonda e nel riscaldamento del vetro`() {
    val names = FluidGlassDiagnostics.shaderSourceNames
    assertTrue("la goccia non è fra le sorgenti che la sonda dell'engine prova: $names", "GlassPearlBodyShaderString" in names)
    assertTrue("la lente non è fra le sorgenti che la sonda dell'engine prova: $names", "GlassPearlLensShaderString" in names)
    val families = FluidGlassDiagnostics.warmUp.associate { it.family to it.programs }
    assertEquals("il corpo ha la sua famiglia di riscaldamento: $families", listOf("GlassPearlBodyShaderString"), families["Pearl"])
    assertEquals("la lente ha la sua, chiesta solo da chi la monta: $families", listOf("GlassPearlLensShaderString"), families["PearlLens"])
  }

  @Test fun `la sonda si chiede in composizione e mai nel disegno, e la lente solo a chi la monta`() {
    FluidGlassDiagnostics.resetForTesting()
    show(drawn = false) { FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(40.dp), size = 24.dp) }
    val asked = FluidGlassDiagnostics.shaderVerdicts
    assertTrue("prima del primo disegno il verdetto del corpo deve esserci già: $asked", asked.containsKey("GlassPearlBodyShaderString"))
    assertNull("il compilatore della prova accetta il corpo", asked["GlassPearlBodyShaderString"])
    draw()
    advance(64)
    draw()
    assertTrue("la Perla piccola è disegnata con lo shader", pearls.single().painter.shaded)
    assertFalse(
      "una Perla piccola non ha lente: la sua sorgente non va nemmeno compilata",
      FluidGlassDiagnostics.shaderVerdicts.containsKey("GlassPearlLensShaderString"),
    )
  }

  @Test fun `quando il lato gira il colore sfuma, non cambia di colpo`() {
    dark = true
    show { FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(40.dp), size = 96.dp) }
    val pearl = pearls.single()
    advance(400)
    draw()
    assertEquals(AriaPearl.DarkBackdrop, pearl.uniforms.lum, 0.001f)
    // Il vetro attorno gira lato (qui il tema, che è lo stesso segnale): la goccia ci arriva sfumando.
    dark = false
    var previous = pearl.uniforms.lum
    var biggest = 0f
    val seen = ArrayList<Float>()
    repeat(40) {
      advance(16)
      draw()
      val now = pearl.uniforms.lum
      biggest = max(biggest, abs(now - previous))
      if (now != previous) seen += now
      previous = now
    }
    assertEquals("dopo il passaggio il lato è quello chiaro", AriaPearl.LightBackdrop, pearl.uniforms.lum, 0.001f)
    assertTrue("il lato è cambiato di $biggest in un fotogramma solo (i passi: $seen)", biggest < 0.2f)
    assertTrue("il passaggio ha ${seen.size} passi: deve essere una sfumatura", seen.size >= 8)
  }

  @Test fun `nel ripiego lo scossone e un ovale, non una lapide`() {
    run {
      val density = 2f
      val sidePx = 192f * density
      val unit = sidePx / 2f
      val boxPx = (sidePx * 1.5f).toInt()
      val sim = AriaPearlSim(FluidAriaState.Error, AriaPearlSize.Large).also { it.still = true; it.snap() }
      val u = AriaPearlUniforms()
      u.fill(sim, AriaPearlOptics().set(192f), density, AriaPearl.DarkBackdrop, 0f, 0f, 0f, 0f, dense = false)
      val image = ImageBitmap(boxPx, boxPx)
      val painter = AriaPearlPainter()
      CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), Size(boxPx.toFloat(), boxPx.toFloat())) {
        with(painter) { drawPearl(u, sidePx) }
      }
      assertFalse(painter.shaded)
      // La goccia grande dello scossone (il pezzo 0) è più larga che alta; la piccola è il pezzo 1.
      val middle = boxPx / 2f + u.shake * unit
      val cx = middle + u.pieces[0] * unit
      val cy = boxPx / 2f + u.pieces[1] * unit
      val hw = u.pieces[2] * unit
      val hh = u.pieces[3] * unit
      assertTrue("la goccia dello scossone deve essere più larga che alta ($hw × $hh)", hw > hh * 1.05f)
      val sx = middle + u.pieces[4] * unit
      val sy = boxPx / 2f + u.pieces[5] * unit
      val sr = max(u.pieces[6], u.pieces[7]) * unit + 2f
      val pixels = image.toPixelMap()
      var inside = 0
      var outside = 0
      for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
        if (pixels[x, y].alpha < 0.5f) continue
        val px = x + 0.5f
        val py = y + 0.5f
        if ((px - sx) * (px - sx) + (py - sy) * (py - sy) <= sr * sr) continue
        val nx = (px - cx) / (hw + 0.75f)
        val ny = (py - cy) / (hh + 0.75f)
        if (nx * nx + ny * ny > 1f) outside++ else inside++
      }
      println("Scossone nel ripiego: $inside pixel dentro l'ovale, $outside fuori.")
      assertTrue("la goccia non c'è ($inside pixel)", inside > 10_000)
      assertTrue("$outside pixel della goccia stanno fuori dal suo ovale: ha ancora i tratti dritti della capsula", outside < 80)
    }
    // La regola, pura: quasi tondo è un ovale (i due raggi sono i due mezzi lati), lungo è una capsula, in mezzo una
    // via di mezzo senza scatti.
    val oval = AriaPearlPainter.ariaShapeLongRadius(62f, 57f, 57f)
    assertEquals("lo scossone (0,62 × 0,57) è un ovale", 62f, oval, 0.001f)
    assertEquals("anche più alto che largo", 62f, AriaPearlPainter.ariaShapeLongRadius(57f, 62f, 57f), 0.001f)
    assertEquals("un cerchio resta un cerchio", 40f, AriaPearlPainter.ariaShapeLongRadius(40f, 40f, 40f), 0.001f)
    assertEquals("una riga della risposta resta una capsula", 9f, AriaPearlPainter.ariaShapeLongRadius(60f, 9f, 9f), 0.001f)
    assertEquals("una colonna dell'ascolto resta una capsula", 8f, AriaPearlPainter.ariaShapeLongRadius(8f, 40f, 8f), 0.001f)
    var previous = AriaPearlPainter.ariaShapeLongRadius(10f, 10f, 10f)
    var width = 10f
    while (width < 30f) {
      width += 0.25f
      val now = AriaPearlPainter.ariaShapeLongRadius(width, 10f, 10f)
      assertTrue("una riga che si allunga non cambia forma di scatto (a $width: $previous → $now)", abs(now - previous) < 0.9f)
      previous = now
    }
  }

  @Test fun `una Perla che dorme si sveglia per sfumare il lato e poi torna a dormire`() {
    dark = true
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = 24.dp) }
    val pearl = pearls.single()
    advance(2_600)
    val asleep = pearl.steps
    advance(320)
    assertEquals("a riposo, da piccola, fra un gesto e l'altro dorme", asleep, pearl.steps)
    dark = false
    advance(640)
    draw()
    val faded = pearl.steps - asleep
    assertEquals(AriaPearl.LightBackdrop, pearl.uniforms.lum, 0.001f)
    assertTrue("per sfumare il lato bastano i fotogrammi di tre decimi di secondo: ne ha fatti $faded", faded in 12..30)
    val after = pearl.steps
    advance(480)
    assertEquals("finita la sfumatura torna a dormire", after, pearl.steps)
  }

  @Test fun `una Perla ferma cambia lato subito, senza fotogrammi`() {
    dark = true
    show {
      Column {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(20.dp), size = 96.dp)
        }
        FluidAriaMark(FluidAriaState.Listening, Modifier.padding(20.dp), size = 36.dp, animated = false)
      }
    }
    assertEquals(2, pearls.size)
    dark = false
    advance(32)
    draw()
    for (pearl in pearls) {
      assertEquals("con «Riduci movimento» o non animata il lato arriva subito", AriaPearl.LightBackdrop, pearl.uniforms.lum, 0.001f)
      assertEquals("e senza un passo", 0, pearl.steps)
    }
  }

  @Test fun `la Perla chiede il riscaldamento del corpo, e quello della lente solo se ne ha una`() {
    FluidGlassDiagnostics.warmUpEnabled = true
    fun warm(family: String) = FluidGlassDiagnostics.warmUp.first { it.family == family }
    assertEquals(FluidGlassWarmUpState.Idle, warm("Pearl").state)
    assertEquals(FluidGlassWarmUpState.Idle, warm("PearlLens").state)
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = 24.dp, animated = false) }
    println("Riscaldamento dopo una Perla piccola: ${warm("Pearl")}; ${warm("PearlLens")}")
    assertTrue("una Perla piccola deve aver chiesto il riscaldamento del corpo: ${warm("Pearl")}", warm("Pearl").state != FluidGlassWarmUpState.Idle)
    assertEquals("una Perla piccola non ha lente, e non la fa scaldare", FluidGlassWarmUpState.Idle, warm("PearlLens").state)
    show {
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.surface))
      FluidAriaMark(FluidAriaState.Idle, Modifier.padding(60.dp), size = 96.dp, backdrop = backdrop, animated = false)
    }
    assertTrue("la lente c'è", pearls.single().lens)
    println("Riscaldamento dopo una Perla grande con la lente: ${warm("Pearl")}; ${warm("PearlLens")}")
    assertTrue("una Perla con la lente deve aver chiesto anche quella: ${warm("PearlLens")}", warm("PearlLens").state != FluidGlassWarmUpState.Idle)
    // A finestra ferma il riscaldamento fa i suoi due disegni fuori schermo, uno per programma: devono riuscire.
    var rounds = 0
    while (rounds < 40 && warm("PearlLens").state.let { it == FluidGlassWarmUpState.Waiting || it == FluidGlassWarmUpState.Running }) {
      advance(160)
      rounds++
    }
    println("Riscaldamento a finestra ferma, dopo $rounds giri: ${warm("Pearl")}; ${warm("PearlLens")}")
    assertEquals("il disegno fuori schermo del corpo: ${warm("Pearl")}", FluidGlassWarmUpState.Done, warm("Pearl").state)
    assertEquals(listOf("GlassPearlBodyShaderString"), warm("Pearl").warmed)
    assertEquals("il disegno fuori schermo della lente: ${warm("PearlLens")}", FluidGlassWarmUpState.Done, warm("PearlLens").state)
    assertEquals(listOf("GlassPearlLensShaderString"), warm("PearlLens").warmed)
  }

  @Test fun `chi sa che Aria arrivera puo chiedere il riscaldamento prima`() {
    FluidGlassDiagnostics.warmUpEnabled = true
    fun warm(family: String) = FluidGlassDiagnostics.warmUp.first { it.family == family }
    show { FluidAriaWarmUp() }
    assertTrue("nessuna Perla in scena", pearls.isEmpty())
    assertTrue("il corpo è stato chiesto: ${warm("Pearl")}", warm("Pearl").state != FluidGlassWarmUpState.Idle)
    assertEquals(FluidGlassWarmUpState.Idle, warm("PearlLens").state)
  }

  @Test fun `nel ripiego finito da piccola ha la goccia bianca e un anello attorno`() {
    val density = 4f
    val sidePx = 24f * density
    val unit = sidePx / 2f
    val boxPx = (sidePx * 1.5f).toInt()
    for (lum in listOf(AriaPearl.DarkBackdrop, AriaPearl.LightBackdrop)) {
      val sim = AriaPearlSim(FluidAriaState.Done, AriaPearlSize.Small).also { it.still = true; it.snap() }
      val u = AriaPearlUniforms()
      u.fill(sim, AriaPearlOptics().set(24f), density, lum, 0f, 0f, 0f, 0f, dense = false)
      val image = ImageBitmap(boxPx, boxPx)
      val painter = AriaPearlPainter()
      CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), Size(boxPx.toFloat(), boxPx.toFloat())) {
        with(painter) { drawPearl(u, sidePx) }
      }
      assertFalse(painter.shaded)
      val pixels = image.toPixelMap()
      val bx = boxPx / 2f + u.pieces[0] * unit
      val by = boxPx / 2f + u.pieces[1] * unit
      val cx = boxPx / 2f + u.pieces[4] * unit
      val cy = boxPx / 2f + u.pieces[5] * unit
      val away = kotlin.math.sqrt((cx - bx) * (cx - bx) + (cy - by) * (cy - by))
      val ux = (cx - bx) / away
      val uy = (cy - by) / away
      // Dal centro della goccia piccola verso fuori: la goccia, il vuoto, l'anello, il vuoto.
      val passes = ArrayList<Float>()
      var inside = pixels[cx.toInt(), cy.toInt()].alpha >= 0.5f
      var s = 0f
      while (s < 0.7f * unit) {
        s += 0.5f
        val x = (cx + ux * s).toInt()
        val y = (cy + uy * s).toInt()
        if (x !in 0 until pixels.width || y !in 0 until pixels.height) break
        val now = pixels[x, y].alpha >= 0.5f
        if (now != inside) passes += s
        inside = now
      }
      assertEquals("lato $lum: goccia, vuoto, anello, vuoto (passaggi a $passes px)", 3, passes.size)
      // La goccia piccola è bianca piena al centro: un segno che si legge senza movimento.
      val core = pixels[cx.toInt(), cy.toInt()]
      assertTrue("lato $lum: il centro della goccia piccola deve essere bianco ($core)", core.red > 0.9f && core.green > 0.9f && core.blue > 0.9f)
    }
  }

  // ------------------------------------------------------------------------------------------------ F9.15c, le scelte del 30/11

  @Test fun `sul gradino alto del vetro la Perla respira anche da media e da piccola, sugli altri dorme`() {
    for (side in listOf(24.dp, 36.dp)) {
      // Il gradino della prova non è il più alto (un dispositivo che la tabella del vetro non conosce parte Ridotto):
      // a riposo dorme fra un gesto e l'altro, com'era.
      show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = side) }
      val pearl = pearls.single()
      val ambient = checkNotNull(pearl.ambient)
      assertFalse("la prova non gira sul gradino più alto del vetro", ambient.allowed)
      advance(600)
      val asleep = pearl.steps
      advance(600)
      assertEquals("a $side, su un gradino basso, a riposo dorme", asleep, pearl.steps)
      assertEquals(0, pearl.breaths)
      assertEquals(0, ambient.markedFrames)
      // Il gradino più alto: respira piano, e ogni passo è segnato come vita d'ambiente.
      FluidGlassDiagnostics.forceAmbientForTesting(true)
      advance(300)
      assertTrue(ambient.allowed)
      val before = pearl.steps
      val marked = ambient.markedFrames
      advance(1_500)
      val steps = pearl.steps - before
      assertTrue("a $side, sul gradino alto, in un secondo e mezzo ha fatto $steps passi: il respiro va piano", steps in 22..60)
      assertEquals("a $side: ogni passo del respiro va segnato come vita d'ambiente", steps, ambient.markedFrames - marked)
      // Il gradino scende, o arriva il risparmio energetico: si posa e torna a dormire.
      FluidGlassDiagnostics.forceAmbientForTesting(false)
      advance(500)
      assertFalse(ambient.allowed)
      val rest = pearl.steps
      advance(600)
      assertEquals("a $side: tolta la vita d'ambiente torna a dormire", rest, pearl.steps)
      FluidGlassDiagnostics.forceAmbientForTesting(null)
    }
  }

  @Test fun `da grande respira su ogni gradino, e anche i suoi passi sono vita d'ambiente`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = 96.dp) }
    val pearl = pearls.single()
    val ambient = checkNotNull(pearl.ambient)
    assertFalse(ambient.allowed)
    advance(300)
    val before = pearl.steps
    val marked = ambient.markedFrames
    advance(1_500)
    val steps = pearl.steps - before
    assertTrue("da grande respira anche su un gradino basso ($steps passi)", steps in 22..60)
    assertEquals("il respiro non deve tenere la finestra in moto: i suoi passi sono segnati", steps, ambient.markedFrames - marked)
  }

  @Test fun `in finito da media e da piccola non respira nemmeno sul gradino alto, tre segnali e poi ferma`() {
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    for (side in listOf(24.dp, 36.dp)) {
      var state by mutableStateOf(FluidAriaState.Idle)
      show { FluidAriaMark(state, Modifier.padding(40.dp), size = side) }
      val pearl = pearls.single()
      advance(600)
      assertTrue("a $side, a riposo sul gradino alto, respira", pearl.breaths > 0)
      state = FluidAriaState.Done
      advance(200)
      val marked = pearl.ambient!!.markedFrames
      // L'arrivo e i tre segnali, uno ogni due secondi e sei decimi: in quattordici secondi è tutto finito.
      advance(14_000)
      assertEquals("a $side: in «finito» nessun passo è di solo respiro", marked, pearl.ambient!!.markedFrames)
      val steps = pearl.steps
      advance(3_000)
      assertEquals("a $side: dopo i tre segnali «finito» è fermo, anche sul gradino alto", steps, pearl.steps)
    }
  }

  @Test fun `mentre lavora i passi non sono vita d'ambiente`() {
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    show { FluidAriaMark(FluidAriaState.Thinking, Modifier.padding(40.dp), size = 24.dp) }
    val pearl = pearls.single()
    advance(1_000)
    assertTrue("mentre pensa si muove a ogni fotogramma", pearl.steps >= 50)
    assertEquals("un moto vero non si segna: è la pagina che si muove", 0, pearl.ambient!!.markedFrames)
  }

  @Test fun `con Riduci movimento non respira nemmeno sul gradino alto`() {
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = 24.dp)
      }
    }
    advance(1_500)
    assertEquals(0, pearls.single().steps)
    assertEquals(0, pearls.single().ambient!!.markedFrames)
  }

  @Test fun `il respiro non ricompone niente e ridisegna solo la Perla`() {
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    var compositions = 0
    var neighbour = 0
    val counting: (AriaPearl) -> Unit = { pearl ->
      compositions++
      probe(pearl)
    }
    show {
      CompositionLocalProvider(LocalAriaPearlProbe provides counting) {
        // Un pannello con uno strato suo, come una barra: dentro, la Perla piccola e un vicino che conta i suoi disegni.
        Box(Modifier.padding(40.dp).graphicsLayer()) {
          Box(Modifier.size(120.dp).drawBehind { neighbour++ })
          FluidAriaMark(FluidAriaState.Idle, Modifier.padding(30.dp), size = 24.dp)
        }
      }
    }
    val pearl = pearls.single()
    advance(600)
    draw()
    val composed = compositions
    val drawn = neighbour
    val steps = pearl.steps
    repeat(90) {
      advance(16)
      draw()
    }
    assertTrue("non ha respirato (${pearl.steps - steps} passi)", pearl.steps - steps >= 20)
    assertEquals("mentre respira la Perla non si ricompone", composed, compositions)
    assertEquals("e chi le sta accanto non si ridisegna", drawn, neighbour)
  }

  @Test fun `con Riduci movimento finito da piccola e la goccia bianca con l'anello`() {
    var side by mutableStateOf(24.dp)
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
        FluidAriaMark(FluidAriaState.Done, Modifier.padding(40.dp), size = side)
      }
    }
    val pearl = pearls.single()
    draw()
    assertEquals("nessun passo: è una posa ferma", 0, pearl.steps)
    val u = pearl.uniforms
    assertEquals("la goccia piccola è bianca piena", 1f, u.solid, 0.001f)
    assertEquals("ed è accesa", 1f, u.shapes[1 * 4 + 3], 0.001f)
    // L'anello è il pezzo 5: un cerchio col foro, attorno alla goccia piccola, con un vuoto in mezzo.
    val dot = u.pieces[1 * 4 + 2]
    val outer = u.pieces[5 * 4 + 2]
    val hole = u.shapes[5 * 4 + 2]
    assertEquals("l'anello ha il centro della goccia", u.pieces[1 * 4], u.pieces[5 * 4], 0.001f)
    assertEquals(u.pieces[1 * 4 + 1], u.pieces[5 * 4 + 1], 0.001f)
    assertTrue("goccia $dot, foro $hole, anello $outer", hole > dot + 0.07f && outer > hole + 0.09f)
    // Da media «finito» resta quello di prima: niente bianco pieno.
    side = 36.dp
    advance(64)
    draw()
    assertEquals(0f, pearl.uniforms.solid, 0.001f)
  }

  // ------------------------------------------------------------------------------------------------ l'icona

  @Test fun `l'icona di Aria e adattiva e ha lo strato per le icone a tema`() {
    val context = compose.activity
    val icon = context.getDrawable(R.mipmap.fluid_aria_launcher)
    assertTrue("l'icona deve essere adattiva: $icon", icon is AdaptiveIconDrawable)
    icon as AdaptiveIconDrawable
    assertTrue("manca lo sfondo", icon.background != null)
    assertTrue("manca la goccia", icon.foreground != null)
    assertTrue("manca lo strato in un colore solo, per le icone a tema", icon.monochrome != null)
    // La goccia è un'immagine (resa dallo shader), con la trasparenza attorno; la sagoma è vettoriale.
    val front = context.getDrawable(R.drawable.fluid_aria_launcher_foreground)
    assertTrue("lo strato davanti deve essere un'immagine: $front", front is BitmapDrawable)
    val bitmap = (front as BitmapDrawable).bitmap
    assertEquals("uno strato di icona adattiva è quadrato", bitmap.width, bitmap.height)
    assertEquals("l'angolo dello strato davanti è trasparente", 0, bitmap.getPixel(2, 2) ushr 24)
    // Al centro della goccia grande (45,95; 62,05 su 108) lo strato è pieno.
    val x = (bitmap.width * 45.95f / 108f).toInt()
    val y = (bitmap.height * 62.05f / 108f).toInt()
    assertEquals("al centro della goccia lo strato davanti è pieno", 255, bitmap.getPixel(x, y) ushr 24)
    // Il segno in un colore solo, per le notifiche: 24 dp.
    val mono = context.getDrawable(R.drawable.fluid_aria_mark_mono)!!
    val dp = context.resources.displayMetrics.density
    assertEquals((24 * dp).toInt(), mono.intrinsicWidth)
    assertEquals((24 * dp).toInt(), mono.intrinsicHeight)
  }

  @Test fun `lo shader della goccia e uno per processo, e su un rifiuto non c'e`() {
    assertTrue("col compilatore della prova la Perla è di vetro", FluidGlassPearl.bodyUsable())
    val shader = FluidGlassPearl.bodyShader()
    assertTrue("lo shader è l'istanza condivisa del processo", shader != null && shader === FluidGlassPearl.bodyShader())
    assertEquals("i pezzi della simulazione sono quelli che i due programmi sanno fondere", FluidGlassPearl.Pieces, AriaPieces)
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    assertFalse(FluidGlassPearl.bodyUsable())
    assertFalse(FluidGlassPearl.lensUsable())
    assertNull("su un rifiuto non c'è nessuno shader da usare", FluidGlassPearl.bodyShader())
  }
}
