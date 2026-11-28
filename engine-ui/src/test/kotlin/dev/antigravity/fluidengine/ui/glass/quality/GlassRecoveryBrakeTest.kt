package dev.antigravity.fluidengine.ui.glass.quality

import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Full
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Reduced
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F7.26h2 · **Il freno della risalita** (review R4, D-2, la scelta A di Alessio). Sopra i 60 Hz una finestra buona ammette
 * due ritardi dell'app su 120 (F7.26g), e una cattiva ne vuole quattro: un telefono che sta fra il 2 e il 3 % di scatti
 * risaliva dopo trenta secondi di moto, a Pieno tornava a quattro su 120 e riscendeva, ogni mezzo minuto. Il freno: se dopo
 * una risalita coi fotogrammi il vetro riscende entro un minuto, la risalita dopo vuole il doppio del tempo di moto (fino a
 * otto volte); una risalita che regge più di un minuto lo toglie.
 */
class GlassRecoveryBrakeTest {
  private val mib = 1_048_576L
  private val gib = 1024 * mib
  private val capable = GlassDeviceCapacity(8 * gib, 512 * mib, 512, false, 34, true)
  private val cool = GlassConditions(2 * gib, 256 * mib, false, 0.4, GlassThermal.Light, false)
  private val period = 8_333_333L
  private val second = 1_000_000_000L

  private inner class Run {
    val policy = GlassQualityPolicy(capable, cool, Full, Full).also { it.onWindow(0, true, false, 0, period) }
    var now = 0L
    var frame = 0L
    /** I secondi di moto dall'inizio: le risalite e le discese si contano su questi. */
    var motionNs = 0L
    val rises = ArrayList<Long>()
    val drops = ArrayList<Long>()
    val optics get() = policy.decision.optics

    /**
     * Un gesto di [seconds] secondi a 120 Hz e la posa. [lateEvery] dà ogni quanti fotogrammi uno è in ritardo per l'app
     * (0 = nessuno), sparsi, mai due di fila; [burst] aggiunge in fondo quattro ritardi di fila (la discesa rapida).
     */
    fun gesture(seconds: Int, lateEvery: (GlassOptics) -> Int = { 0 }, burst: Boolean = false): GlassQualityReason? {
      policy.onWindow(now, true, true, 0, period)
      fun frame(late: Boolean) {
        now += period
        motionNs += period
        frame++
        val total = if (late) 2 * period else period / 2
        val before = optics
        policy.onFrame(now, now, total, period, total, GlassFrameEvidence.MeasuredApp)
        if (optics < before) drops += motionNs
      }
      repeat((seconds * second / period).toInt()) {
        val every = lateEvery(optics)
        frame(every > 0 && frame % every == 0L)
      }
      if (burst) repeat(4) { frame(true) }
      val before = optics
      val reason = policy.onWindow(now, true, false, 0, period)
      if (optics > before) rises += motionNs
      now += second
      return reason
    }
  }

  private fun Long.s() = "%.1f s".format(this / 1e9)

  /** A Pieno 4 ritardi su 120 (3,3 %: la finestra cattiva), sotto 2 su 120 (1,7 %: la finestra buona a 120 Hz). */
  private val edge: (GlassOptics) -> Int = { if (it == Full) 30 else 60 }

  @Test fun unTelefonoAlConfineNonOscillaOgniMezzoMinuto() {
    val r = Run()
    repeat(60) { r.gesture(10, edge) }
    println("F726H2 | al confine, 10 minuti di moto | risalite ${r.rises.map { it.s() }} | discese ${r.drops.map { it.s() }}")
    assertTrue("in dieci minuti il vetro deve essere sceso almeno una volta: ${r.drops}", r.drops.isNotEmpty())
    assertTrue("in dieci minuti non più di cinque risalite, erano ${r.rises.size}", r.rises.size <= 5)
    // Dopo ogni ricaduta entro il minuto la risalita vuole il doppio del moto: 30 s, poi 60, poi 120.
    for (i in 1 until minOf(3, r.rises.size)) {
      val fall = r.drops.last { it < r.rises[i] }
      val wanted = 30L * (1L shl i) * second
      assertTrue("la risalita ${i + 1} dopo ${(r.rises[i] - fall).s()} di moto, ne voleva ${wanted.s()}",
        r.rises[i] - fall >= wanted)
    }
  }

  /**
   * F7.26h2 (review R4, Muse, smistamento P1): **un cambio di frequenza non azzera i trenta secondi.** Un telefono a
   * frequenza adattiva (60/90/120 Hz) o il Tab S9, che da fermo scende a 30 Hz, cambia frequenza fra un gesto e l'altro.
   * Fino a F7.26h ogni cambio apriva un'epoca nuova, e con gesti di dieci secondi il vetro sceso non risaliva mai; col
   * freno (fino a quattro minuti) ancora peggio.
   */
  @Test fun unCambioDiFrequenzaFraUnGestoELAltroNonAzzeraITrentaSecondi() {
    val r = Run()
    r.gesture(2, burst = true)
    assertEquals(Reduced, r.optics)
    r.now += 6 * second
    var rose = -1
    for (i in 1..6) {
      // A riposo lo schermo scende a 60 Hz; al gesto torna a 120.
      r.policy.onWindow(r.now, true, false, 0, 16_666_667L)
      r.now += 2 * second
      if (r.gesture(11) == GlassQualityReason.SettledRecovery && rose < 0) rose = i
    }
    println("F726H2 | frequenza che cambia a ogni pausa | risalita al gesto $rose | ${r.policy.describeFrames()}")
    assertEquals("trenta secondi di moto in gesti da undici, con la frequenza che cambia fra l'uno e l'altro: la risalita al terzo", 3, rose)
    assertEquals(Full, r.optics)
  }

  @Test fun ilFrenoRaddoppiaDopoUnaRicadutaESiTogliePerUnaRisalitaCheRegge() {
    val r = Run()
    // Una discesa rapida da Pieno, poi trenta secondi buoni: la prima risalita come sempre.
    r.gesture(2, burst = true)
    assertEquals(Reduced, r.optics)
    r.now += 6 * second
    assertEquals(GlassQualityReason.SettledRecovery, r.gesture(31))
    assertEquals(Full, r.optics)
    // Ricade dopo dieci secondi: la risalita dopo vuole sessanta secondi di moto, non trenta.
    r.now += 6 * second
    r.gesture(10, burst = true)
    assertEquals(Reduced, r.optics)
    r.now += 6 * second
    assertNull("dopo una ricaduta entro il minuto trenta secondi non bastano", r.gesture(31))
    assertEquals(Reduced, r.optics)
    assertEquals(GlassQualityReason.SettledRecovery, r.gesture(31))
    assertEquals(Full, r.optics)
    // Questa volta regge: settanta secondi a Pieno senza ritardi, poi una discesa. Il freno si toglie.
    repeat(7) { r.gesture(10) }
    assertEquals(Full, r.optics)
    r.gesture(2, burst = true)
    assertEquals(Reduced, r.optics)
    r.now += 6 * second
    assertEquals("dopo una risalita che ha retto bastano di nuovo trenta secondi", GlassQualityReason.SettledRecovery, r.gesture(31))
    assertEquals(Full, r.optics)
  }
}
