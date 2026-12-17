package dev.antigravity.fluidengine.ui.glass.quality

import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Full
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Protected
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Reduced
import org.junit.Assert.*
import org.junit.Test

/**
 * CV-05 · Mezz'ora di movimento a 90 Hz, con una posa ogni quattro secondi. Le pause si passano a parte: la regola guarda
 * il tempo di movimento, e quanto si resta a leggere fra un gesto e l'altro non deve cambiare niente.
 */
class R39CV05RisalitaTest {
  private val phone = GlassDeviceCapacity(5_905_580_032L, 256L shl 20, 256, false, gpu = GlassGpuClass.Low)
  private val cool = GlassConditions(1L shl 30, 200L shl 20, false, 0.2, GlassThermal.None, false)
  private val period = 11_111_111L

  private inner class Run(val policy: GlassQualityPolicy = GlassQualityPolicy(phone, cool, Full)) {
    var now = 1_000_000_000L
    var motion = 0L
    val rises = mutableListOf<Long>()
    val level get() = policy.decision.optics

    init { policy.onWindow(now, true, false, 0, period) }

    fun frame(late: Boolean) {
      now += period
      motion += period
      val work = if (late) 20_000_000L else 6_000_000L
      policy.onFrame(now + 1, now, work, 16_000_000L, work, GlassFrameEvidence.MeasuredApp)
    }

    /** [slow] un fotogramma sì e uno no (finestre cattive). [load] decide fotogramma per fotogramma. */
    fun gesture(seconds: Int = 4, slow: Boolean = false, pause: Int = 1, load: (Int) -> Boolean = { slow && it % 2 == 0 }) {
      policy.onWindow(now, true, true, 0, period)
      repeat(90 * seconds) { frame(load(it)) }
      now += 10
      val before = level
      policy.onWindow(now, true, false, 0, period)
      if (level > before) rises += motion
      now += pause * 1_000_000_000L
    }

    /** Un inciampo solo: tre fotogrammi in ritardo di fila dentro un gesto per il resto buono. */
    fun stumble() = gesture { it in 100..102 }
  }

  @Test fun inMezzOraUnaSolaProvaSeRidottoNonRegge() {
    val r = Run()
    repeat(450) { r.gesture(slow = r.level != Protected) }
    println("CV05 Ridotto instabile, salite a ${r.rises.map { it / 1e9 }} s")
    assertEquals(1, r.rises.size)
    assertTrue(r.rises.single() in 240_000_000_000L..244_000_000_000L)
    assertEquals(Protected, r.level)
  }

  @Test fun chiReggeSaleEPuoRestareAPieno() {
    val r = Run()
    repeat(60) { r.gesture() }
    assertEquals(Protected, r.level)
    r.gesture()
    assertEquals(Reduced, r.level)
    repeat(389) { r.gesture() }
    println("CV05 Ridotto stabile, salite a ${r.rises.map { it / 1e9 }} s")
    assertEquals(2, r.rises.size)
    assertTrue(r.rises.last() - r.rises.first() in 30_000_000_000L..34_000_000_000L)
    assertEquals(Full, r.level)
  }

  @Test fun ilCaloreELeRilettureNonBrucianoLaProva() {
    val r = Run()
    r.gesture(241)
    assertEquals(Reduced, r.level)
    r.policy.updateConditions(r.now, cool.copy(thermal = GlassThermal.SevereOrWorse))
    assertEquals(Protected, r.level)
    r.gesture(8, slow = true)
    r.policy.updateCapacity(r.now, phone)
    r.policy.updateConditions(r.now, cool)
    r.gesture(1)
    assertEquals(Reduced, r.level)
    r.gesture(31)
    assertEquals(Full, r.level)
  }

  @Test fun ilRifiutoValePerFinestreAperteEFutureMaNonPerIlProssimoProcesso() {
    val trial = GlassLowGpuTrial()
    fun window() = Run(GlassQualityPolicy(phone, cool, Full, Full, trial))
    val first = window()
    val other = window()
    other.gesture(239)
    first.gesture(241)
    first.gesture(8, slow = true)
    assertTrue(trial.refused)
    for (r in listOf(other, window())) {
      r.gesture(300)
      assertEquals(Protected, r.level)
      assertTrue(r.rises.isEmpty())
    }
    val fresh = Run()
    fresh.gesture(241)
    assertEquals(Reduced, fresh.level)
  }

  @Test fun ilRitornoDaUnSegnaleNonApreUnAltroMinutoDiProva() {
    val r = Run()
    r.gesture(241)
    r.now += 61_000_000_000L
    r.policy.updateConditions(r.now, cool.copy(lowMemory = true))
    assertEquals(Protected, r.level)
    r.now += 6_000_000_000L
    r.policy.updateConditions(r.now, cool)
    r.gesture(1)
    assertEquals(Reduced, r.level)
    // Un minuto di lettura non è un minuto retto: il movimento sopra Protetto è di un secondo.
    r.gesture(8, slow = true)
    assertEquals(Protected, r.level)
    r.gesture(300)
    assertEquals(Protected, r.level)
  }

  @Test fun nessunaPausaRiapreLaProva() {
    for (pause in listOf(1, 5, 20, 45, 58, 59, 60, 61, 90, 120)) {
      val halves = Run()
      repeat(450) { halves.gesture(slow = halves.level != Protected, pause = pause) }
      // Tutti i fotogrammi in ritardo: la discesa arriva dopo tre, e somiglia a un inciampo. Vale una seconda prova.
      val all = Run()
      repeat(450) { all.gesture(pause = pause) { all.level != Protected } }
      println("CV05 pausa $pause s, salite ${halves.rises.map { it / 1e9 }} e ${all.rises.map { it / 1e9 }}")
      assertEquals("pausa $pause", 1, halves.rises.size)
      assertEquals("pausa $pause", 2, all.rises.size)
      assertTrue(all.rises[1] - all.rises[0] >= 240_000_000_000L)
      assertEquals(Protected, halves.level)
      assertEquals(Protected, all.level)
    }
  }

  @Test fun ilCrolloDopoPienoChiudeLaProva() {
    for (pause in listOf(1, 20, 58, 61, 120)) for (whole in listOf(false, true)) {
      val r = Run()
      var falling = false
      repeat(900) {
        r.gesture(pause = pause) { i ->
          falling = r.level == Full || falling && r.level != Protected
          falling && (whole || i % 2 == 0)
        }
      }
      println("CV05 crollo da Pieno, pausa $pause s, tutti=$whole: ${r.rises.map { it / 1e9 }}")
      assertTrue("pausa $pause: ${r.rises}", r.rises.size <= if (whole) 4 else 2)
      // Nell'ultima mezz'ora di movimento non ci prova più.
      assertTrue("pausa $pause: ${r.rises}", r.rises.last() < 1_800_000_000_000L)
      assertTrue(r.level < Full)
    }
  }

  @Test fun reggereUnPocoNonBastaARiprovareSempre() {
    for (hold in listOf(10, 61, 90, 200)) for (pause in listOf(1, 61)) {
      val r = Run()
      var risen = 0L
      repeat(900) {
        r.gesture(pause = pause) { i ->
          if (r.level == Protected) risen = r.motion
          r.level != Protected && r.motion - risen > hold * 1_000_000_000L && i % 2 == 0
        }
      }
      println("CV05 regge $hold s, pausa $pause s: ${r.rises.map { it / 1e9 }}")
      assertEquals("regge $hold", 1, r.rises.count { it < 244_000_000_000L })
      // Se aveva fatto in tempo a salire a Pieno può tentare un'altra volta solo Ridotto, mai all'infinito.
      assertTrue("regge $hold: ${r.rises}", r.rises.size <= 3 && r.rises.last() < 900_000_000_000L)
      assertEquals(Protected, r.level)
    }
  }

  @Test fun chiReggeRidottoMaNonPienoSiFermaARidotto() {
    for (pause in listOf(1, 61, 120)) {
      val r = Run()
      repeat(450) { r.gesture(pause = pause) { i -> r.level == Full && i % 2 == 0 } }
      assertEquals("pausa $pause: ${r.rises}", 2, r.rises.size)
      assertEquals(Reduced, r.level)
      // Nemmeno un avviso di memoria, quando passa, lo riporta a Pieno.
      r.policy.updateConditions(r.now, cool.copy(lowMemory = true))
      assertEquals(Protected, r.level)
      r.now += 6_000_000_000L
      r.policy.updateConditions(r.now, cool)
      repeat(60) { r.gesture(pause = pause) }
      assertEquals(Reduced, r.level)
    }
  }

  @Test fun unInciampoSoloNonCondannaChiRegge() {
    for (pause in listOf(1, 61)) {
      val r = Run()
      repeat(61) { r.gesture(pause = pause) }
      assertEquals(Reduced, r.level)
      r.stumble()
      assertEquals(Protected, r.level)
      // Non torna su dopo trenta secondi: rifà i quattro minuti, poi sale come prima.
      repeat(58) { r.gesture(pause = pause) }
      assertEquals(Protected, r.level)
      repeat(20) { r.gesture(pause = pause) }
      assertEquals(Full, r.level)
    }
  }

  @Test fun gliInciampiSparsiNonCondannanoChiRegge() {
    for (every in listOf(5, 8, 15)) {
      val r = Run()
      var above = 0
      // Tre ore di movimento, con un inciampo ogni [every] minuti passati sopra Protetto.
      repeat(2700) {
        if (r.level != Protected) above++
        if (r.level != Protected && above % (every * 15) == 0) r.stumble() else r.gesture()
      }
      println("CV05 inciampo ogni $every min: sopra Protetto ${above / 27}% del movimento, salite ${r.rises.size}")
      assertTrue("ogni $every min: $above", above > 2700 / 2)
      repeat(90) { r.gesture() }
      assertEquals(Full, r.level)
    }
  }

  @Test fun gliInciampiSiContanoPerTutteLeFinestre() {
    val trial = GlassLowGpuTrial()
    repeat(2) {
      assertFalse(trial.refused)
      val r = Run(GlassQualityPolicy(phone, cool, Full, Full, trial))
      r.gesture(241)
      assertEquals(Reduced, r.level)
      r.stumble()
      assertEquals(Protected, r.level)
    }
    assertTrue(trial.refused)
  }

  /** La finestra sparisce e torna sullo stesso schermo: un messaggio, la Home, un'altra app. */
  private fun Run.leave(seconds: Int = 5, display: Int = 0) {
    policy.onWindow(now, false, false, 0, period)
    now += seconds * 1_000_000_000L
    policy.onWindow(now, true, false, display, period)
  }

  @Test fun uscireUnAttimoNonRiportaIQuattroMinutiAZero() {
    val r = Run()
    // Cinquanta secondi di movimento per volta, poi via dall'app: prima non saliva mai.
    repeat(4) { r.gesture(50); r.leave() }
    assertEquals(Protected, r.level)
    r.gesture(38)
    assertEquals(Protected, r.level)
    r.gesture(6)
    assertEquals(Reduced, r.level)
  }

  @Test fun alRitornoServonoAncoraTreFinestreBuone() {
    val r = Run()
    r.gesture(239)
    r.leave()
    // Il tempo c'è, ma del vetro appena tornato si è visto troppo poco.
    r.gesture(3)
    assertEquals(Protected, r.level)
    r.gesture(5)
    assertEquals(Reduced, r.level)
  }

  @Test fun uscireNonAzzeraNemmenoLaTenuta() {
    val trial = GlassLowGpuTrial()
    val r = Run(GlassQualityPolicy(phone, cool, Full, Reduced, trial))
    r.gesture(241)
    repeat(5) { r.gesture(50); r.leave() }
    r.gesture(8, slow = true)
    // Quattro minuti retti sopra Protetto, anche se a pezzi: la discesa non chiude la prova.
    assertEquals(Protected, r.level)
    assertFalse(trial.refused)
  }

  @Test fun unAltroSchermoRicominciaDaCapo() {
    val r = Run()
    r.gesture(239)
    r.policy.onWindow(r.now, false, false, 0, period)
    r.policy.onWindow(r.now, true, false, 1, period)
    r.policy.onWindow(r.now, true, false, 0, period)
    r.gesture(200)
    assertEquals(Protected, r.level)
  }

  @Test fun leAltreFasceRicomincianoComePrima() {
    for (gpu in listOf(GlassGpuClass.Unknown, GlassGpuClass.Mid)) {
      val r = Run(GlassQualityPolicy(phone.copy(gpu = gpu), cool, Full))
      r.gesture(29)
      r.leave()
      r.gesture(29)
      assertEquals(Reduced, r.level)
      r.gesture(5)
      assertEquals(Full, r.level)
    }
    val off = Run(GlassQualityPolicy(phone, cool, Full, Full, GlassLowGpuTrial(enabled = false)))
    off.gesture(29)
    off.leave()
    off.gesture(29)
    assertEquals(Protected, off.level)
  }

  @Test fun dopoIlRifiutoUnAvvisoDiMemoriaNonRiportaSu() {
    val trial = GlassLowGpuTrial()
    val r = Run(GlassQualityPolicy(phone, cool, Full, Full, trial))
    r.gesture(241)
    assertEquals(Reduced, r.level)
    // Un'altra finestra ha scoperto che Ridotto non regge. Questa resta dov'è finché niente la tocca.
    trial.refuse()
    r.gesture(8)
    assertEquals(Reduced, r.level)
    r.policy.updateConditions(r.now, cool.copy(lowMemory = true))
    assertEquals(Protected, r.level)
    r.now += 6_000_000_000L
    r.policy.updateConditions(r.now, cool)
    // Né alla posa, né mentre la finestra non si vede.
    r.gesture(8)
    assertEquals(Protected, r.level)
    r.policy.onWindow(r.now, false, false, 0, period)
    r.policy.riseUnseen(r.now)
    assertEquals(Protected, r.level)
    assertTrue(r.policy.decision.allowPrefetch)
  }

  @Test fun spentoMantieneITrentaSecondiEIlFrenoProgressivo() {
    val r = Run(GlassQualityPolicy(phone, cool, Full, Full, GlassLowGpuTrial(enabled = false)))
    r.gesture(31)
    assertEquals(Reduced, r.level)
    r.gesture(8, slow = true)
    assertEquals(Protected, r.level)
    r.gesture(31)
    assertEquals(Protected, r.level)
    r.gesture(31)
    assertEquals(Reduced, r.level)
  }

  @Test fun ilRifiutoNonSiApplicaAlleAltreClassi() {
    val trial = GlassLowGpuTrial().apply { refuse() }
    for (gpu in listOf(GlassGpuClass.Unknown, GlassGpuClass.Mid, GlassGpuClass.High)) {
      val r = Run(GlassQualityPolicy(phone.copy(gpu = gpu), cool, Full, Full, trial))
      assertEquals(Reduced, r.level)
      r.gesture(31)
      assertEquals(Full, r.level)
    }
  }
}
