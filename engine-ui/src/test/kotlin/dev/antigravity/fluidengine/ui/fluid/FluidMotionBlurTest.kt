package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMemory
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMotion
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarResolved
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarMetrics
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarModel
import dev.antigravity.fluidengine.ui.fluid.toolbar.fluidToolbarTint
import dev.antigravity.fluidengine.ui.fluid.toolbar.resolveFluidToolbar
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-AF · La sfocatura dei tasti che il piano sposta: la curva, l'inseguimento, chi si sposta e chi no, la manopola
 * `barmotion`. I pixel veri stanno in `R39AfBarMotionBlurTest` (sample).
 */
class FluidMotionBlurTest {
  private val noop: () -> Unit = {}

  @After fun backToShipped() {
    FluidMotionBlurTuning.apply(null)
  }

  @Test fun `la manopola legge off, soft e strong, e senza manopola torna di serie`() {
    assertEquals(FluidMotionBlurStrength.Soft, FluidMotionBlurTuning.strength)
    assertEquals(FluidMotionBlurStrength.Strong, FluidMotionBlurTuning.parse(mapOf(" BarMotion " to " Strong ")))
    assertNull(FluidMotionBlurTuning.parse(mapOf("barmotion" to "boh")))
    assertNull(FluidMotionBlurTuning.parse(mapOf("barkeep" to "soft")))
    assertEquals(mapOf("barmotion" to "off"), FluidMotionBlurTuning.apply(mapOf("barmotion" to "off")))
    assertEquals(FluidMotionBlurStrength.Off, FluidMotionBlurTuning.strength)
    assertEquals(emptyMap<String, String>(), FluidMotionBlurTuning.apply(mapOf("barmotion" to "boh")))
    assertEquals(FluidMotionBlurStrength.Soft, FluidMotionBlurTuning.strength)
    assertEquals(FluidMotionBlurStrength.entries.map { it.name.lowercase() }, FluidMotionBlurTuning.Values)
  }

  @Test fun `la sigma cresce con la velocita, non supera la forza e da fermi e zero`() {
    assertEquals(0f, fluidMotionBlurOf(0f), 0f)
    var previous = 0f
    for (speed in 10..3000 step 10) {
      val sigma = fluidMotionBlurOf(speed.toFloat())
      assertTrue("cresce a $speed", sigma > previous)
      assertTrue(sigma < FluidMotionBlurDefaults.Peak)
      assertEquals("il verso non conta", sigma, fluidMotionBlurOf(-speed.toFloat()), 0f)
      previous = sigma
    }
    // Piano è in proporzione: il doppio della velocità dà il doppio della sfocatura.
    val slow = FluidMotionBlurDefaults.FullSpeedDp / 20f
    assertEquals(2f, fluidMotionBlurOf(2f * slow) / fluidMotionBlurOf(slow), 0.02f)
    assertEquals(0f, fluidMotionBlurOf(Float.NaN), 0f)
  }

  @Test fun `due sfocature in fila danno la piu grande, mai la somma`() {
    for (wanted in listOf(0f, 1f, 3f, 5f)) for (own in listOf(0f, 1f, 3f, 5f)) {
      val shown = hypot(own, fluidMotionBlurExtra(wanted, own))
      assertEquals("$wanted con $own", maxOf(wanted, own), shown, 1e-4f)
    }
  }

  /** Un viaggio di [distance] dp in [ms], con partenza e arrivo morbidi. */
  private fun path(t: Double, ms: Double, distance: Float): Float {
    val u = (t / ms).coerceIn(0.0, 1.0)
    return (distance * u * u * (3 - 2 * u)).toFloat()
  }

  @Test fun `parte nitido, si sfoca nel verso del moto correndo e arriva nitido, a 60 e a 120 Hz`() {
    val peaks = listOf(1000.0 / 60, 1000.0 / 120).map { frame ->
      val blur = FluidMotionBlur()
      var t = 0.0
      var peak = 0f
      var before = 0f
      blur.step(0f, 0f, 0.0, moving = true)
      assertTrue("al primo fotogramma non c'è ancora una velocità", blur.sharp)
      while (t < 700.0) {
        t += frame
        blur.step(path(t, 450.0, 58f), 0f, t, moving = true)
        assertTrue("di traverso meno", blur.y <= blur.x)
        assertTrue("nessuno scatto: $before → ${blur.x}", abs(blur.x - before) < FluidMotionBlurDefaults.Peak * 0.3f)
        before = blur.x
        peak = maxOf(peak, blur.x)
      }
      assertTrue("arriva nitido", blur.sharp)
      peak
    }
    assertTrue("si vede: ${peaks[0]}", peaks[0] > FluidMotionBlurDefaults.Peak * 0.3f)
    assertEquals("la stessa a 60 e a 120 Hz", peaks[0], peaks[1], FluidMotionBlurDefaults.Peak * 0.05f)
  }

  @Test fun `in verticale la sfocatura e verticale`() {
    val blur = FluidMotionBlur()
    for (frame in 0..12) blur.step(0f, frame * 5f, frame * 16.0, moving = true)
    assertTrue(blur.y > blur.x * 2f)
  }

  @Test fun `lo stesso istante due volte non cambia niente`() {
    val blur = FluidMotionBlur()
    for (frame in 0..5) blur.step(frame * 5f, 0f, frame * 16.0, moving = true)
    val x = blur.x
    repeat(3) { blur.step(25f, 0f, 80.0, moving = true) }
    assertEquals(x, blur.x, 0f)
  }

  @Test fun `un viaggio invertito a meta non fa saltare la sfocatura`() {
    val blur = FluidMotionBlur()
    var x = 0f
    for (frame in 0..10) { x = frame * 6f; blur.step(x, 0f, frame * 16.0, moving = true) }
    var before = blur.x
    assertTrue(before > 0f)
    for (frame in 11..20) {
      x -= 6f
      blur.step(x, 0f, frame * 16.0, moving = true)
      assertEquals("al fotogramma $frame", before, blur.x, FluidMotionBlurDefaults.Peak * 0.1f)
      before = blur.x
    }
  }

  @Test fun `chi smette di muoversi da solo torna nitido piano, e un viaggio finito riparte da zero`() {
    val blur = FluidMotionBlur()
    for (frame in 0..10) blur.step(frame * 6f, 0f, frame * 16.0, moving = true)
    val moving = blur.x
    blur.step(66f, 0f, 11 * 16.0, moving = false)
    assertTrue("non di colpo", blur.x > moving * 0.3f && blur.x < moving)
    for (frame in 12..40) blur.step(frame * 6f, 0f, frame * 16.0, moving = false)
    assertTrue(blur.sharp)
    for (frame in 41..50) blur.step(frame * 6f, 0f, frame * 16.0, moving = true)
    blur.rest()
    assertTrue(blur.sharp)
    blur.step(500f, 0f, 0.0, moving = true)
    assertTrue("il salto fra due viaggi non è una velocità", blur.sharp)
  }

  @Test fun `con la manopola spenta niente sfocatura, con strong di piu`() {
    fun peak(value: String?): Float {
      FluidMotionBlurTuning.apply(value?.let { mapOf("barmotion" to it) })
      val blur = FluidMotionBlur()
      for (frame in 0..20) blur.step(frame * 5f, 0f, frame * 16.0, moving = true)
      return blur.x
    }
    assertEquals(0f, peak("off"), 0f)
    assertEquals(FluidMotionBlurDefaults.StrongGain, peak("strong") / peak(null), 0.01f)
  }

  private val slot = Rect(100f, 0f, 146f, 46f)

  @Test fun `un pezzo si sposta solo se cambia il suo posto di riposo, a misura uguale`() {
    val travel = FluidGlassContentTravel()
    travel.start(null, slot, retarget = false)
    assertFalse("chi nasce non si sposta", travel.moves)
    travel.start(slot, slot, retarget = false)
    assertFalse("chi resta no, anche se il vetro rincula", travel.moves)
    travel.start(slot, slot.translate(0.4f, 0f), retarget = false)
    assertFalse("un arrotondamento non è un viaggio", travel.moves)
    travel.start(slot, slot.translate(-58f, 0f), retarget = false)
    assertTrue(travel.moves)
    travel.start(slot.translate(-58f, 0f), Rect(0f, 0f, 92f, 46f), retarget = false)
    assertFalse("chi cambia larghezza ha le sue regole", travel.moves)
  }

  @Test fun `un viaggio interrotto resta uno spostamento finche non si posa`() {
    val travel = FluidGlassContentTravel()
    travel.start(slot, slot.translate(-58f, 0f), retarget = false)
    travel.start(travel.home, travel.home!!, retarget = true)
    assertTrue(travel.moves)
    travel.start(travel.home, travel.home!!, retarget = false)
    assertFalse("dopo la posa, un cambio che lo lascia dov'è non lo sfoca", travel.moves)
  }

  private fun resolve(block: FluidToolbarScope.() -> Unit): FluidToolbarResolved {
    val model = fluidToolbarModel(buildFluidToolbar(null, block), textWidthDp = { 0f },
      tintOf = { fluidToolbarTint(it, Color.Blue, Color.Red) })
    return resolveFluidToolbar(model, 400f, metrics = fluidToolbarMetrics())
  }

  private fun bar(plus: Boolean) = resolve {
    back(onClick = noop)
    button("cerca", FluidIcons.Search, "Cerca", onClick = noop)
    spacer()
    button("aggiorna", FluidIcons.Check, "Aggiorna", onClick = noop)
    if (plus) primary("nuovo", FluidIcons.Add, "Nuovo", onClick = noop)
  }

  @Test fun `nella barra viaggia chi cambia posto, e l'indietro comune no`() {
    val memory = FluidToolbarMemory()
    memory.update(bar(false), FluidToolbarMotion.Full)
    memory.update(bar(true), FluidToolbarMotion.Full)
    assertTrue(memory.transfers.getValue("aggiorna").travels)
    assertTrue(memory.transfers.getValue("cerca").travels)
    assertTrue("l'indietro non si sfoca mai", memory.transfers.values.none { it.startItem.role.name == "Back" && it.travels })
  }

  @Test fun `col movimento ridotto nella barra non viaggia niente`() {
    val memory = FluidToolbarMemory()
    memory.update(bar(false), FluidToolbarMotion.Reduced)
    memory.update(bar(true), FluidToolbarMotion.Reduced)
    assertTrue(memory.transfers.values.none { it.travels })
  }
}
