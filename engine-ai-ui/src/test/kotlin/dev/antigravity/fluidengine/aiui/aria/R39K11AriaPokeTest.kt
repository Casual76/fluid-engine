package dev.antigravity.fluidengine.aiui.aria

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Method
import java.time.Duration
import kotlin.math.abs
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
 * R39 · K-11 (Fluid Keyboard) · La Perla viva nella tastiera, con due parametri pubblici in coda a [FluidAriaMark].
 *
 * - **`poke`, il tuffo a richiesta.** A ogni cambio del valore la Perla fa il tuffo una volta (la piccola che si tuffa
 *   nella grande e riesce), con le regole del tuffo di «Chiedi ad Aria» (`LocalAriaPearlCue`): il valore con cui nasce
 *   non conta, col movimento ridotto o fuori dallo schermo niente tuffo (e nessun tuffo vecchio quando torna in vista).
 *   Il contatore interno continua a funzionare, e i due cambiati nello stesso fotogramma fanno un tuffo solo.
 * - **`breathe`, il respiro esplicito.** Con `true` anche la Perla piccola respira a riposo senza il gradino alto del
 *   vetro (i Samsung senza sfocatura non ci arrivano mai), allo stesso ritmo della grande, coi passi segnati come vita
 *   d'ambiente; col movimento ridotto no. Di serie (`false`) tutto com'era. Il costo misurato col banco dei bilanci è
 *   in `R39K11BreathCostTest` (sample), accanto a `F9p15cBreathCostTest`.
 *
 * Un tuffo si conta così: `AriaPearlSim.cueing` passa da falso a vero (dura mezzo secondo). Il gesto del turno, a
 * riposo, non lo accende: lo accende solo un tuffo chiesto da fuori.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class R39K11AriaPokeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val pearls = ArrayList<AriaPearl>()
  private val probe: (AriaPearl) -> Unit = { pearl -> if (pearl !in pearls) pearls.add(pearl) }
  private var scene by mutableStateOf<(@Composable () -> Unit)?>(null)
  private var started = false
  private val window = RenderNode("perla • finestra")

  @Before fun programs() {
    compose.mainClock.autoAdvance = false
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = false
  }

  @After fun restore() {
    FluidGlassDiagnostics.forceAmbientForTesting(null)
    FluidGlassDiagnostics.resetForTesting()
    window.discardDisplayList()
  }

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

  private fun show(content: @Composable () -> Unit) {
    pearls.clear()
    scene = content
    if (!started) {
      started = true
      compose.setContent {
        val current = scene ?: return@setContent
        key(current) {
          FluidTheme(settings = EngineSettings(themeMode = ThemeMode.DARK)) {
            CompositionLocalProvider(LocalAriaStage provides remember { AriaStage() }, LocalAriaPearlProbe provides probe) {
              Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { current() }
            }
          }
        }
      }
    }
    advance(160)
    draw()
    advance(64)
  }

  /** I tuffi visti in [ms] millisecondi, un fotogramma per volta: ogni volta che `cueing` si accende. */
  private fun dives(pearl: AriaPearl, ms: Long): Int {
    var count = 0
    var was = pearl.sim.cueing
    var left = ms
    while (left > 0) {
      advance(16)
      val now = pearl.sim.cueing
      if (now && !was) count++
      was = now
      left -= 16
    }
    return count
  }

  // ------------------------------------------------------------------------------------------------ poke

  @Test fun `a ogni cambio di poke la Perla fa il tuffo una volta`() {
    var poke by mutableStateOf<Any?>(0)
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, poke = poke) }
    val pearl = pearls.single()
    advance(600)
    assertEquals("senza cambi nessun tuffo", 0, dives(pearl, 800))
    poke = 1
    assertEquals("un cambio, un tuffo", 1, dives(pearl, 900))
    assertFalse("il tuffo dura mezzo secondo", pearl.sim.cueing)
    poke = 2
    assertEquals("un altro cambio, un altro tuffo", 1, dives(pearl, 900))
    // Un valore uguale (equals) non è un cambio: un oggetto nuovo con lo stesso contenuto non tuffa di nuovo.
    poke = "tasto"
    assertEquals(1, dives(pearl, 900))
    poke = String(charArrayOf('t', 'a', 's', 't', 'o'))
    assertEquals("lo stesso valore (equals) non fa un altro tuffo", 0, dives(pearl, 900))
    // Anche null è un valore: da un testo a null è un cambio.
    poke = null
    assertEquals(1, dives(pearl, 900))
  }

  @Test fun `il valore con cui la Perla nasce non fa un tuffo`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, poke = 41) }
    val pearl = pearls.single()
    assertFalse("alla nascita nessun tuffo vecchio", pearl.sim.cueing)
    assertEquals("alla nascita nessun tuffo vecchio", 0, dives(pearl, 1_200))
  }

  @Test fun `col movimento ridotto poke non fa il tuffo e non chiede passi`() {
    var poke by mutableIntStateOf(0)
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, poke = poke)
      }
    }
    val pearl = pearls.single()
    advance(300)
    poke = 1
    assertEquals("col movimento ridotto niente tuffo", 0, dives(pearl, 900))
    poke = 2
    assertEquals(0, dives(pearl, 900))
    assertEquals("col movimento ridotto nessun passo", 0, pearl.steps)
  }

  @Test fun `fuori dallo schermo poke non fa il tuffo, e tornata in vista non ne fa uno vecchio`() {
    var poke by mutableIntStateOf(0)
    var away by mutableStateOf(true)
    show {
      FluidAriaMark(
        FluidAriaState.Idle, Modifier.offset(y = if (away) 3000.dp else 100.dp), size = FluidAriaMarkDefaults.Small,
        poke = poke,
      )
    }
    val pearl = pearls.single()
    advance(300)
    poke = 1
    assertEquals("fuori dallo schermo niente tuffo", 0, dives(pearl, 600))
    away = false
    assertEquals("tornata in vista non recupera il tuffo perso", 0, dives(pearl, 900))
    poke = 2
    assertEquals("in vista il cambio dopo fa il suo tuffo", 1, dives(pearl, 900))
  }

  @Test fun `il tuffo di Chiedi ad Aria continua, e i due insieme nello stesso fotogramma fanno un tuffo solo`() {
    var poke by mutableIntStateOf(0)
    var cue by mutableIntStateOf(0)
    show {
      CompositionLocalProvider(LocalAriaPearlCue provides cue) {
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Medium, poke = poke)
      }
    }
    val pearl = pearls.single()
    advance(600)
    cue = 1
    assertEquals("il contatore interno fa ancora il suo tuffo", 1, dives(pearl, 900))
    poke = 1
    assertEquals("poke fa il suo", 1, dives(pearl, 900))
    // Cambiati insieme, nello stesso fotogramma: un tuffo, non due di fila.
    Snapshot.withMutableSnapshot {
      cue = 2
      poke = 2
    }
    assertEquals("i due insieme fanno un tuffo solo", 1, dives(pearl, 1_200))
  }

  @Test fun `di serie poke e null e la Perla non tuffa da sola`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small) }
    val pearl = pearls.single()
    // Quattordici secondi: due gesti del turno (uno dei quattro è il tuffo «naturale»), ma nessun tuffo chiesto.
    assertEquals(0, dives(pearl, 14_000))
  }

  // ------------------------------------------------------------------------------------------------ breathe

  @Test fun `breathe vero fa respirare la Perla piccola senza il gradino alto del vetro`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, breathe = true) }
    val pearl = pearls.single()
    val ambient = checkNotNull(pearl.ambient)
    assertFalse("la prova non gira sul gradino più alto del vetro", ambient.allowed)
    assertTrue("il respiro arriva alla simulazione", pearl.sim.breathing)
    advance(2_000)
    val before = pearl.steps
    val marked = ambient.markedFrames
    advance(1_500)
    val steps = pearl.steps - before
    assertTrue("con breathe, sul gradino basso, in un secondo e mezzo ha fatto $steps passi: respira piano", steps in 22..60)
    assertTrue("e sono passi del respiro", pearl.breaths > 0)
    assertEquals("ogni passo del respiro è segnato come vita d'ambiente", steps, ambient.markedFrames - marked)
  }

  @Test fun `di serie la Perla piccola sul gradino basso dorme fra un gesto e l'altro, com'era`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small) }
    val pearl = pearls.single()
    assertFalse(pearl.sim.breathing)
    advance(600)
    val asleep = pearl.steps
    advance(600)
    assertEquals("di serie, sul gradino basso, a riposo dorme", asleep, pearl.steps)
    assertEquals(0, pearl.breaths)
  }

  @Test fun `breathe ha lo stesso ritmo del respiro della Perla grande`() {
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, breathe = true) }
    val small = pearls.single()
    advance(2_000)
    val smallBefore = small.breaths
    advance(3_000)
    val smallBreaths = small.breaths - smallBefore
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Large) }
    val large = pearls.single()
    advance(2_000)
    val largeBefore = large.breaths
    advance(3_000)
    val largeBreaths = large.breaths - largeBefore
    assertTrue("la grande respira ($largeBreaths passi)", largeBreaths > 40)
    // Gli stessi tre secondi, fuori dai gesti del turno (6,5 s): lo stesso numero di passi del respiro, a meno di due.
    assertTrue(
      "stesso ritmo: piccola con breathe $smallBreaths passi, grande $largeBreaths",
      abs(smallBreaths - largeBreaths) <= 2,
    )
  }

  @Test fun `breathe col movimento ridotto non fa un passo`() {
    show {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
        FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, breathe = true)
      }
    }
    advance(1_500)
    assertEquals(0, pearls.single().steps)
    assertEquals(0, pearls.single().ambient!!.markedFrames)
  }

  @Test fun `breathe resta solo a riposo, in finito da piccola tre segnali e poi ferma`() {
    var state by mutableStateOf(FluidAriaState.Idle)
    show { FluidAriaMark(state, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, breathe = true) }
    val pearl = pearls.single()
    advance(2_000)
    assertTrue("a riposo con breathe respira", pearl.breaths > 0)
    state = FluidAriaState.Done
    advance(200)
    val marked = pearl.ambient!!.markedFrames
    advance(14_000)
    assertEquals("in «finito» nessun passo è di solo respiro", marked, pearl.ambient!!.markedFrames)
    val steps = pearl.steps
    advance(3_000)
    assertEquals("dopo i tre segnali «finito» è fermo", steps, pearl.steps)
  }

  @Test fun `breathe falso e il gradino alto del vetro respira come prima`() {
    FluidGlassDiagnostics.forceAmbientForTesting(true)
    show { FluidAriaMark(FluidAriaState.Idle, Modifier.padding(40.dp), size = FluidAriaMarkDefaults.Small, breathe = false) }
    val pearl = pearls.single()
    advance(2_000)
    val before = pearl.steps
    advance(1_500)
    assertTrue("sul gradino alto respira anche senza breathe", (pearl.steps - before) in 22..60)
  }

  // ------------------------------------------------------------------------------------------------ firme

  private val owner = Class.forName("dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkKt")

  /**
   * I nove parametri veri della R38: `state`, `modifier`, `size` (un `Dp`, cioè un `float`), `level`, `backdrop`,
   * `animated`, `announce`, `strings`, `shadow`. Il nome del metodo ha il suffisso del `Dp` (`FluidAriaMark-…`).
   */
  private val r38Params: List<Class<*>> = listOf(
    FluidAriaState::class.java, Modifier::class.java, Float::class.javaPrimitiveType!!, Function0::class.java,
    GlassBackdropState::class.java, Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!,
    FluidAriaStrings::class.java, FluidAriaShadow::class.java,
  )

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun marks(): List<Method> =
    owner.declaredMethods.filter { it.name == "FluidAriaMark" || it.name.startsWith("FluidAriaMark-") }

  @Test fun `la firma R38 di FluidAriaMark resta nel bytecode, pubblica e statica, con Composer e maschere`() {
    val r38 = marks().filter { realParams(it) == r38Params }
    assertEquals("un solo metodo con la firma R38: ${marks().map { "${it.name}${realParams(it)}" }}", 1, r38.size)
    val method = r38.single()
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
    val all = method.parameterTypes.toList()
    assertEquals(Composer::class.java, all[r38Params.size])
    val tail = all.drop(r38Params.size + 1)
    assertTrue("dopo il Composer solo int: $tail", tail.size >= 2 && tail.all { it == Int::class.javaPrimitiveType })
    // Nascosta per il sorgente, presente per il bytecode: è la `@Deprecated(level = HIDDEN)`.
    assertEquals("la firma R38 è deprecata e nascosta", DeprecationLevel.HIDDEN, method.getAnnotation(Deprecated::class.java)?.level)
  }

  @Test fun `la firma nuova porta poke e breathe in coda`() {
    val next = marks().filter { realParams(it) == r38Params + Any::class.java + Boolean::class.javaPrimitiveType!! }
    assertEquals("un solo metodo con la firma nuova: ${marks().map { "${it.name}${realParams(it)}" }}", 1, next.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(next.single().modifiers))
    assertEquals("la firma nuova non è deprecata", null, next.single().getAnnotation(Deprecated::class.java))
  }
}
