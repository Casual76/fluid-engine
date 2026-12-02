package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import dev.antigravity.fluidengine.foundation.EngineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.66 (K-04 della Fluid Keyboard) · L'aptica del tasto: un colpo per tasto che non si fonde con gli
 * altri, un passo per la ripetizione del Cancella, la forza regolabile con il suo ripiego a forza fissa.
 *
 * Il vibratore e' finto, come in `FluidHapticsTest`: si prova cosa il motore chiede, non cosa si sente.
 */
private class KeyPort(
  override val hasVibrator: Boolean = true,
  private val primitives: Set<Int> = HapticPrimitive.all.toSet(),
  override val hasAmplitudeControl: Boolean = false,
  override var powerSave: Boolean = false,
) : HapticPort {
  /** Un colpo d'ampiezza chiesto al vibratore: durata, ampiezza (1-255), uso «notifica». */
  data class OneShot(val durationMillis: Int, val amplitude: Int, val attention: Boolean)

  val compositions = mutableListOf<List<HapticPrimitiveStep>>()
  val attentions = mutableListOf<Boolean>()
  val platforms = mutableListOf<HapticFeedbackType>()
  val oneShots = mutableListOf<OneShot>()
  var oneShotSucceeds = true
  override val systemHapticsEnabled: Boolean = true

  override fun supportedPrimitives(ids: IntArray): Set<Int> = ids.filter { it in primitives }.toSet()

  override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean {
    compositions += steps
    attentions += attention
    return true
  }

  override fun vibrateOneShot(durationMillis: Int, amplitude: Int, attention: Boolean): Boolean {
    if (!oneShotSucceeds) return false
    oneShots += OneShot(durationMillis, amplitude, attention)
    return true
  }

  override fun platform(type: HapticFeedbackType) {
    platforms += type
  }
}

class FluidKeyHapticsTest {

  private val keyTap = FluidHapticEvent.KeyTap
  private val keyRepeat = FluidHapticEvent.KeyRepeat

  private fun scaleOf(event: FluidHapticEvent): Float = FluidHapticPatterns.composition(event).single().scale

  // -- Un colpo per tasto -----------------------------------------------------------------------------

  @Test
  fun `dieci tasti a 40 ms suonano dieci volte`() {
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    repeat(10) {
      haptics.play(keyTap)
      now += 40
    }
    assertEquals(10, port.compositions.size)
    assertTrue(port.compositions.all { it == FluidHapticPatterns.composition(keyTap) })
    assertTrue(port.platforms.isEmpty())
  }

  @Test
  fun `a scrittura velocissima ogni tasto suona, senza pavimento`() {
    var now = 0L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    // Due pollici: un tasto ogni 15 ms. Il motore non ne scarta nessuno; se il vibratore non li separa
    // e' cosa sua, e il colpo piu' recente vince.
    repeat(20) {
      haptics.play(keyTap)
      now += 15
    }
    assertEquals(20, port.compositions.size)
  }

  @Test
  fun `il Tap di sempre a 40 ms ne perde la meta' e per questo il tasto ha un evento suo`() {
    // Non cambia: e' la ragione per cui K-04 esiste. Un Tap fa parte dei fondibili, e dieci a 40 ms
    // suonano alle 0, 80, 160, 240 e 320 ms: cinque.
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    repeat(10) {
      haptics.play(FluidHapticEvent.Tap)
      now += 40
    }
    assertEquals(5, port.compositions.size)
  }

  @Test
  fun `un tasto non si fonde con un tocco vicino e non lo fa fondere`() {
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    // Un Tap e subito dopo un tasto: suonano tutti e due.
    haptics.play(FluidHapticEvent.Tap)
    now += 10
    haptics.play(keyTap)
    assertEquals(2, port.compositions.size)
    // Un tasto non arma la rete dei 70 ms: un Tap 10 ms dopo un tasto suona (il Tap di prima e' a 200 ms).
    now += 200
    haptics.play(keyTap)
    now += 10
    haptics.play(FluidHapticEvent.Tap)
    assertEquals(4, port.compositions.size)
    assertEquals(FluidHapticPatterns.composition(FluidHapticEvent.Tap), port.compositions.last())
  }

  @Test
  fun `il tasto e' leggero e corto, e il suo ripiego e' la costante del tasto`() {
    assertTrue(keyTap !in FluidHapticPatterns.coalescible)
    assertFalse(keyTap.continuous)
    assertTrue(keyTap in FluidHapticPatterns.controlEvents)
    assertTrue(keyTap in FluidHapticPatterns.keyEvents)
    // Un colpo solo, un TICK, piu' leggero di un Tap e piu' forte dell'ultimo dei tick.
    assertEquals(HapticPrimitive.TICK, FluidHapticPatterns.composition(keyTap).single().id)
    assertTrue(scaleOf(keyTap) <= scaleOf(FluidHapticEvent.Tap))
    assertTrue(scaleOf(keyTap) > scaleOf(FluidHapticEvent.DragTick))
    assertTrue(FluidHapticPatterns.durationMillis(keyTap) <= 20)
    assertEquals(HapticFeedbackType.KeyboardTap, FluidHapticPatterns.fallback(keyTap))
  }

  // -- La ripetizione del Cancella --------------------------------------------------------------------

  @Test
  fun `il Cancella ripetuto suona al piu' una volta ogni 50 ms`() {
    var now = 0L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    // Mezzo secondo di richieste, una ogni 10 ms: ne passano dieci (a 0, 50, 100... 450 ms).
    repeat(50) {
      haptics.play(keyRepeat)
      now += 10
    }
    assertEquals(10, port.compositions.size)
    assertEquals(50L, FluidHapticsImpl.KEY_REPEAT_MIN_GAP_MILLIS)
  }

  @Test
  fun `a 49 ms la ripetizione non suona, a 50 ms si`() {
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    haptics.play(keyRepeat)
    now += 49
    haptics.play(keyRepeat)
    assertEquals(1, port.compositions.size)
    now += 1
    haptics.play(keyRepeat)
    assertEquals(2, port.compositions.size)
  }

  @Test
  fun `il passo della ripetizione e' suo, un tasto in mezzo non lo sposta e non ne e' fermato`() {
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    haptics.play(keyRepeat) // 0
    now += 10
    haptics.play(keyTap) // 10: suona, la ripetizione non lo tiene
    now += 10
    haptics.play(keyRepeat) // 20: ancora dentro i 50 ms del passo
    assertEquals(2, port.compositions.size)
    now += 30
    haptics.play(keyRepeat) // 50: il passo e' passato, e il tasto non l'ha rinnovato
    assertEquals(3, port.compositions.size)
    // E la ripetizione non arma la rete dei 70 ms: un Tap subito dopo suona.
    now += 5
    haptics.play(FluidHapticEvent.Tap)
    assertEquals(4, port.compositions.size)
  }

  @Test
  fun `la ripetizione e' un continuo piu' leggero del tasto, e in risparmio energetico sparisce`() {
    assertTrue(keyRepeat.continuous)
    assertTrue(keyRepeat in FluidHapticPatterns.controlEvents)
    assertTrue(keyRepeat in FluidHapticPatterns.keyEvents)
    assertTrue(scaleOf(keyRepeat) <= scaleOf(keyTap))
    assertTrue(FluidHapticPatterns.durationMillis(keyRepeat) <= 20)
    assertEquals(HapticFeedbackType.SegmentFrequentTick, FluidHapticPatterns.fallback(keyRepeat))

    // Il tasto che si scrive resta in risparmio energetico (e' cio' che l'utente sta facendo); quello
    // che si ripete sparisce, come ogni tick continuo dell'engine.
    val saving = KeyPort(powerSave = true)
    val haptics = FluidHapticsImpl(saving, enabled = { true })
    haptics.play(keyRepeat)
    assertTrue(saving.compositions.isEmpty() && saving.platforms.isEmpty())
    haptics.play(keyTap)
    assertEquals(1, saving.compositions.size)
  }

  // -- Come gli altri eventi: interruttore, vibratore, impostazioni di sistema ------------------------

  @Test
  fun `l'interruttore dell'app e l'assenza del vibratore zittiscono i due eventi, come per gli altri`() {
    var on = false
    val port = KeyPort(hasAmplitudeControl = true, primitives = emptySet())
    val haptics = FluidHapticsImpl(port, enabled = { on }, strength = { 2f })
    haptics.play(keyTap)
    haptics.play(keyRepeat)
    assertTrue(port.compositions.isEmpty() && port.platforms.isEmpty() && port.oneShots.isEmpty())
    on = true
    haptics.play(keyTap)
    assertEquals(1, port.oneShots.size)

    val noVibrator = KeyPort(hasVibrator = false, hasAmplitudeControl = true)
    val silent = FluidHapticsImpl(noVibrator, enabled = { true }, strength = { 2f })
    silent.play(keyTap)
    silent.play(keyRepeat)
    assertTrue(noVibrator.compositions.isEmpty() && noVibrator.platforms.isEmpty() && noVibrator.oneShots.isEmpty())
    assertEquals(FluidHapticEngine.Off, silent.engine)
  }

  @Test
  fun `i due eventi partono con l'uso tocco, quello che le impostazioni di sistema filtrano`() {
    // Come i controlli: l'uso «notifica» e' solo delle allerte. Il cancello sul feedback tattile e
    // «Riduci movimento» non si leggono qui, come per ogni altro evento: lo filtra il sistema.
    val port = KeyPort(hasAmplitudeControl = true)
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { 2f })
    haptics.play(keyTap)
    haptics.play(FluidHapticEvent.Tap)
    assertEquals(listOf(false, false), port.attentions)

    val bare = KeyPort(primitives = emptySet(), hasAmplitudeControl = true)
    val regulated = FluidHapticsImpl(bare, enabled = { true }, strength = { 2f })
    regulated.play(keyTap)
    regulated.play(keyRepeat)
    assertEquals(listOf(false, false), bare.oneShots.map { it.attention })
  }

  // -- La forza ---------------------------------------------------------------------------------------

  @Test
  fun `la forza di serie non cambia niente, al bit`() {
    var now = 1_000L
    val port = KeyPort()
    val plain = FluidHapticsImpl(port, enabled = { true }, clock = { now })
    val explicit = FluidHapticsImpl(port, enabled = { true }, clock = { now }, strength = { EngineHapticsStrength.Default })
    FluidHapticEvent.entries.filter { it !in FluidHapticPatterns.platformOnly }.forEach { event ->
      // Un momento per evento: le reti (70 ms, 40 ms, 50 ms) non c'entrano con quello che si prova qui.
      now += 1_000
      port.compositions.clear()
      plain.play(event)
      val a = port.compositions.toList()
      port.compositions.clear()
      explicit.play(event)
      assertEquals("$event", a, port.compositions.toList())
      assertEquals("$event", listOf(FluidHapticPatterns.composition(event)), a)
    }
  }

  @Test
  fun `la forza arriva alla composizione, colpo per colpo, con i ritardi intatti`() {
    var strength = 0.5f
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now }, strength = { strength })

    haptics.play(keyTap)
    assertEquals(scaleOf(keyTap) * 0.5f, port.compositions.last().single().scale, 1e-6f)

    // Letta a ogni evento: cambiarla dalle impostazioni vale subito.
    strength = 2f
    now += 100
    haptics.play(keyTap)
    assertEquals(scaleOf(keyTap) * 2f, port.compositions.last().single().scale, 1e-6f)

    // Piu' colpi: ognuno scalato, il ritardo fra l'uno e l'altro e il tipo di primitiva restano.
    strength = 0.5f
    now += 100
    haptics.play(FluidHapticEvent.Success)
    val success = FluidHapticPatterns.composition(FluidHapticEvent.Success)
    assertEquals(
      success.map { it.copy(scale = it.scale * 0.5f) },
      port.compositions.last(),
    )
  }

  @Test
  fun `la forza non esce mai da 0-1, e le allerte non si attenuano`() {
    var now = 1_000L
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now }, strength = { 2f })
    haptics.play(FluidHapticEvent.AlertAlarm)
    // L'allarme e' gia' a 1: non sale, e non scende neanche con la forza al minimo.
    assertEquals(FluidHapticPatterns.composition(FluidHapticEvent.AlertAlarm), port.compositions.last())
    now += 200
    haptics.play(FluidHapticEvent.Confirm)
    assertTrue(port.compositions.last().all { it.scale in 0f..1f })
    assertEquals(1f, port.compositions.last().single().scale, 0f) // 0,7 x 2, tagliato a 1

    val weak = KeyPort()
    val quiet = FluidHapticsImpl(weak, enabled = { true }, strength = { EngineHapticsStrength.Min })
    quiet.play(FluidHapticEvent.AlertWatch)
    assertEquals(FluidHapticPatterns.composition(FluidHapticEvent.AlertWatch), weak.compositions.single())
  }

  @Test
  fun `un valore matto si riporta nei limiti`() {
    assertEquals(EngineHapticsStrength.Default, EngineHapticsStrength.coerce(Float.NaN), 0f)
    assertEquals(EngineHapticsStrength.Min, EngineHapticsStrength.coerce(0f), 0f)
    assertEquals(EngineHapticsStrength.Min, EngineHapticsStrength.coerce(-3f), 0f)
    assertEquals(EngineHapticsStrength.Max, EngineHapticsStrength.coerce(40f), 0f)
    assertEquals(EngineHapticsStrength.Max, EngineHapticsStrength.coerce(Float.POSITIVE_INFINITY), 0f)
    assertEquals(1.3f, EngineHapticsStrength.coerce(1.3f), 0f)
    assertEquals(EngineSettings().hapticsStrength, EngineHapticsStrength.Default, 0f)

    // Il motore le riporta da solo: una forza fuori scala non fa un colpo fuori scala.
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { Float.NaN })
    haptics.play(keyTap)
    assertEquals(FluidHapticPatterns.composition(keyTap), port.compositions.single())
  }

  @Test
  fun `la grana dell'engine segue la forza, quella di LibrePods e' la costante di sistema`() {
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { 1_000L }, strength = { 0.5f })
    haptics.grain(0.4f, FluidHapticGrainStyle.Fluid)
    assertEquals(listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.2f)), port.compositions.single())
    haptics.grain(1f, FluidHapticGrainStyle.LibrePods)
    assertEquals(listOf(HapticFeedbackType.SegmentFrequentTick), port.platforms)
  }

  @Test
  fun `i tre colpi del tasto che cresce restano la costante di sistema, la forza non li tocca`() {
    val port = KeyPort()
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { 2f })
    listOf(FluidHapticEvent.PressDown, FluidHapticEvent.PressRelease, FluidHapticEvent.PressClick).forEach { haptics.play(it) }
    assertEquals(
      listOf(HapticFeedbackType.SegmentFrequentTick, HapticFeedbackType.Reject, HapticFeedbackType.ContextClick),
      port.platforms,
    )
    assertTrue(port.compositions.isEmpty())
  }

  // -- Il ripiego: ampiezza dove si puo', forza fissa altrove -----------------------------------------

  @Test
  fun `senza primitive ne' ampiezza la forza e' fissa, sempre la costante del tasto`() {
    val port = KeyPort(primitives = emptySet(), hasAmplitudeControl = false)
    var strength = 0.5f
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { strength })
    assertEquals(FluidHapticStrengthControl.Fixed, haptics.info().strengthControl)
    assertEquals(FluidHapticStrengthControl.Fixed, haptics.strengthControl)
    haptics.play(keyTap)
    strength = 2f
    haptics.play(keyTap)
    strength = 1f
    haptics.play(keyTap)
    assertEquals(List(3) { HapticFeedbackType.KeyboardTap }, port.platforms)
    assertTrue(port.oneShots.isEmpty() && port.compositions.isEmpty())
  }

  @Test
  fun `con l'ampiezza e senza primitive la forza regola un colpo solo, e a forza di serie resta la costante`() {
    val port = KeyPort(primitives = emptySet(), hasAmplitudeControl = true)
    var strength = 2f
    var now = 1_000L
    val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now }, strength = { strength })
    assertEquals(FluidHapticStrengthControl.Amplitude, haptics.info().strengthControl)
    assertEquals(FluidHapticStrengthControl.Amplitude, haptics.strengthControl)
    assertTrue(haptics.info().hasAmplitudeControl)

    haptics.play(keyTap)
    val loud = FluidHapticPatterns.keyAmplitude(keyTap, 2f)
    assertEquals(KeyPort.OneShot(FluidHapticsImpl.KEY_ONE_SHOT_MILLIS, loud, attention = false), port.oneShots.last())
    // 0,4 x 2 = 0,8 su 255: l'ampiezza e' la forza del colpo disegnato, moltiplicata.
    assertEquals(Math.round(scaleOf(keyTap) * 2f * 255f), loud)

    strength = 0.5f
    now += 100
    haptics.play(keyTap)
    val soft = FluidHapticPatterns.keyAmplitude(keyTap, 0.5f)
    assertEquals(soft, port.oneShots.last().amplitude)
    assertTrue(soft in 1 until loud)

    // La ripetizione e' piu' leggera del tasto, a parita' di forza.
    now += 100
    haptics.play(keyRepeat)
    assertTrue(port.oneShots.last().amplitude <= soft)

    // Forza di serie: nessun ritocco, la costante di sistema (quella che il telefono ha tarato per i tasti).
    strength = 1f
    now += 100
    val before = port.oneShots.size
    haptics.play(keyTap)
    assertEquals(before, port.oneShots.size)
    assertEquals(listOf(HapticFeedbackType.KeyboardTap), port.platforms)
    assertTrue(port.compositions.isEmpty())
  }

  @Test
  fun `l'ampiezza sta sempre fra 1 e 255`() {
    listOf(keyTap, keyRepeat).forEach { event ->
      listOf(EngineHapticsStrength.Min, 0.75f, 1f, 1.5f, EngineHapticsStrength.Max, Float.NaN, 99f).forEach { strength ->
        val amplitude = FluidHapticPatterns.keyAmplitude(event, strength)
        assertTrue("$event x $strength = $amplitude", amplitude in 1..255)
      }
    }
  }

  @Test
  fun `l'ampiezza e' solo dei tasti, gli altri eventi, senza primitive, restano la costante`() {
    val port = KeyPort(primitives = emptySet(), hasAmplitudeControl = true)
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { 2f })
    haptics.play(FluidHapticEvent.Tap)
    assertEquals(listOf(HapticFeedbackType.VirtualKey), port.platforms)
    assertTrue(port.oneShots.isEmpty())
  }

  @Test
  fun `se il colpo regolato non parte resta la costante, mai il silenzio`() {
    val port = KeyPort(primitives = emptySet(), hasAmplitudeControl = true)
    port.oneShotSucceeds = false
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { 2f })
    haptics.play(keyTap)
    assertTrue(port.oneShots.isEmpty())
    assertEquals(listOf(HapticFeedbackType.KeyboardTap), port.platforms)
  }

  @Test
  fun `con le primitive la forza e' la composizione, e il motore non passa dall'ampiezza`() {
    val port = KeyPort(hasAmplitudeControl = true)
    val haptics = FluidHapticsImpl(port, enabled = { true }, strength = { 2f })
    assertEquals(FluidHapticStrengthControl.Composition, haptics.info().strengthControl)
    // Il registro che avvolge il motore dice la stessa cosa, e un'implementazione di prima (di serie) e' a forza fissa.
    assertEquals(FluidHapticStrengthControl.Composition, FluidHapticTrace(clock = { 0L }).wrap(haptics).strengthControl)
    assertEquals(FluidHapticStrengthControl.Fixed, NoOpFluidHaptics.strengthControl)
    haptics.play(keyTap)
    assertEquals(1, port.compositions.size)
    assertTrue(port.oneShots.isEmpty() && port.platforms.isEmpty())
  }

  @Test
  fun `senza vibratore non c'e' forza da regolare`() {
    val haptics = FluidHapticsImpl(KeyPort(hasVibrator = false, hasAmplitudeControl = true), enabled = { true })
    assertEquals(FluidHapticStrengthControl.Fixed, haptics.info().strengthControl)
  }

  // -- Il vocabolario e il registro -------------------------------------------------------------------

  @Test
  fun `i due eventi sono in coda al vocabolario e gli ordinali di prima non si spostano`() {
    val entries = FluidHapticEvent.entries
    assertEquals(listOf(keyTap, keyRepeat), entries.takeLast(2))
    // I tre colpi del tasto che cresce stanno subito prima, dove erano.
    assertEquals(FluidHapticEvent.PressClick, entries[entries.size - 3])
    assertEquals(FluidHapticEvent.PressRelease, entries[entries.size - 4])
    assertEquals(FluidHapticEvent.PressDown, entries[entries.size - 5])
    assertEquals(FluidHapticEvent.DragTick, entries[entries.size - 6])
    assertEquals(0, FluidHapticEvent.Tap.ordinal)
  }

  @Test
  fun `senza primitive i due eventi ricadono sul colpo piu' leggero di fabbrica`() {
    assertEquals(PredefinedHaptic.Tick, predefinedHapticFor(FluidHapticPatterns.fallback(keyTap)))
    assertEquals(PredefinedHaptic.Tick, predefinedHapticFor(FluidHapticPatterns.fallback(keyRepeat)))
  }

  @Test
  fun `non servono primitive nuove, il motore resta in composizione dove lo era`() {
    // Il TICK c'e' gia' nel vocabolario: aggiungere i due eventi non abbassa nessun telefono a `Platform`.
    assertTrue(HapticPrimitive.TICK in FluidHapticPatterns.primitivesUsed.toList())
    val before = FluidHapticEvent.entries.filter { it != keyTap && it != keyRepeat }
      .flatMap { FluidHapticPatterns.composition(it).map { step -> step.id } }.distinct().toSet()
    assertEquals(before, FluidHapticPatterns.primitivesUsed.toSet())
  }

  @Test
  fun `il registro stima il tasto sempre suonato e la ripetizione col suo passo`() {
    var now = 1_000L
    val trace = FluidHapticTrace(capacity = 32, clock = { now })
    val traced = trace.wrap(
      object : FluidHaptics {
        override val engine = FluidHapticEngine.Composition
        override fun play(event: FluidHapticEvent) = Unit
      },
    )
    // Tre tasti nello stesso istante: nessuno fuso. Un Tap subito dopo: nemmeno lui, il tasto non arma.
    repeat(3) { traced.play(keyTap) }
    now += 5
    traced.play(FluidHapticEvent.Tap)
    // La ripetizione: a 0 suona, a 49 e' scartata, a 50 suona.
    now += 100
    traced.play(keyRepeat)
    now += 49
    traced.play(keyRepeat)
    now += 1
    traced.play(keyRepeat)

    assertEquals(
      listOf(
        FluidHapticTraceOutcome.Played, FluidHapticTraceOutcome.Played, FluidHapticTraceOutcome.Played,
        FluidHapticTraceOutcome.Played,
        FluidHapticTraceOutcome.Played, FluidHapticTraceOutcome.Dropped, FluidHapticTraceOutcome.Played,
      ),
      trace.entries.map { it.outcome },
    )
  }
}
