package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-B1 · n. 13 · Il bordo elastico e il ciclo dell'aggiornamento guidati a mano, con un orologio di fotogrammi finto.
 * Vista di 1.000 px (asintoto 240), soglia 76, quota trattenuta 56. Le prime prove vengono dalla revisione indipendente
 * del terzo giro; [randomSequences] e' la guardia: 480 sequenze casuali dallo stesso seme.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R40B1RefreshEdgeStateTest {

  private class Rig(val ts: TestScope, scale: Float = 1f, val hz: Int = 60, inScreen: Boolean = true) {
    val clock = BroadcastFrameClock()
    val context = clock + object : MotionDurationScale { override val scaleFactor = scale }
    var calls = 0
    var busy = false
    var enabled = true
    val edge = FluidEdgeOverscrollState(reducedMotion = false).also {
      it.updateViewport(1_000f)
      it.refreshHoldPx = 56f
      it.refreshTriggerPx = 76f
      it.onRefresh = { calls++ }
    }
    private var nanos = ts.currentTime * 1_000_000L
    private var controller: Job? = null

    init { if (inScreen) attach() else pump() }

    fun attach() {
      controller = ts.backgroundScope.launch(context) { edge.runRefreshController() }
      pump()
    }

    fun pump() = repeat(3) { Snapshot.sendApplyNotifications(); ts.runCurrent() }

    fun waitMs(ms: Long) {
      val end = ts.currentTime + ms
      while (ts.currentTime < end) {
        val step = minOf(end - ts.currentTime, if (clock.hasAwaiters) 1_000L / hz else 50L)
        ts.advanceTimeBy(step)
        pump()
        nanos += step * 1_000_000L
        if (clock.hasAwaiters) { clock.sendFrame(nanos); pump() }
      }
    }

    fun frames(count: Int) = repeat(count) {
      nanos += 1_000_000_000L / hz
      ts.advanceTimeBy(nanos / 1_000_000L - ts.currentTime)
      pump()
      clock.sendFrame(nanos)
      pump()
    }

    fun sync(refreshing: Boolean = busy, on: Boolean = enabled) {
      enabled = on
      busy = refreshing
      edge.refreshTriggerPx = if (on) 76f else 0f
      edge.onRefresh = if (on) ({ calls++ }) else null
      edge.syncRefreshing(refreshing && on)
      pump()
    }

    fun drag(y: Float) {
      val delta = Offset(0f, y)
      val before = edge.onPreScroll(delta, User)
      edge.onPostScroll(before, delta - before, User)
      pump()
    }

    fun release(velocity: Float = 0f): Job = ts.backgroundScope.launch(context) {
      edge.onPreFling(Velocity(0f, velocity))
      edge.onPostFling(Velocity.Zero, Velocity(0f, velocity))
    }.also { pump() }

    fun tap() { edge.pointerHeld(true); edge.pointerHeld(false); pump() }
    fun rest() = edge.offsetPx == 0f && edge.refreshPhase == FluidRefreshPhase.Idle && !clock.hasAwaiters
    fun state() = "offset=${edge.offsetPx} fase=${edge.refreshPhase} fotogrammi=${clock.hasAwaiters} chiamate=$calls"
    fun assertRest(what: String) = assertTrue("$what: ${state()}", rest())
    fun stop() { controller?.cancel(); pump() }
  }

  // Difetto 1 · numeri finiti ------------------------------------------------------------------------------------------

  @Test
  fun `la curva resta finita anche per distanze enormi`() {
    for (raw in listOf(1e30f, Float.MAX_VALUE, Float.POSITIVE_INFINITY)) {
      assertEquals("grezza $raw", 72f, rubberBandTranslation(raw, 72f), 0.01f)
      assertEquals("grezza -$raw", -72f, signedRubberBandTranslation(-raw, 72f), 0.01f)
    }
  }

  @Test
  fun `al limite dell'elastico un altro pixel non fa saltare niente, nei due versi`() = runTest {
    for (sign in listOf(1f, -1f)) with(Rig(this)) {
      sync(on = false)
      edge.updateViewport(300f)
      release(sign * 5_500f)
      frames(4)
      val old = edge.offsetPx
      assertEquals("il lancio arriva al tetto", sign * 72f, old, 0.5f)
      drag(sign)
      assertEquals("un pixel in piu' verso fuori", old, edge.offsetPx, 1f)
      drag(-sign * 10f)
      assertEquals("il primo movimento inverso torna uno a uno", old - sign * 10f, edge.offsetPx, 1.1f)
      release()
      waitMs(900)
      assertRest("dopo il rilascio")
      stop()
    }
  }

  @Test
  fun `la vista che si accorcia sotto il tiro non sposta il contenuto, nei due versi`() = runTest {
    for (sign in listOf(1f, -1f)) for (height in listOf(600f, 300f)) with(Rig(this)) {
      sync(on = false)
      drag(sign * 400f)
      val old = edge.offsetPx
      edge.updateViewport(height)
      drag(sign)
      assertEquals("altezza $height, stesso verso", old, edge.offsetPx, 1f)
      drag(-sign * 5f)
      assertEquals("altezza $height, verso opposto", old - sign * 5f, edge.offsetPx, 1.1f)
      release()
      waitMs(900)
      assertRest("altezza $height")
      stop()
    }
  }

  @Test
  fun `spostamenti e velocita non numerici non entrano nella posizione`() = runTest {
    with(Rig(this)) {
      drag(40f)
      val old = edge.offsetPx
      edge.onPostScroll(Offset.Zero, Offset(0f, Float.NaN), User)
      edge.onPostScroll(Offset.Zero, Offset(0f, Float.POSITIVE_INFINITY), User)
      assertEquals(old, edge.offsetPx, 0f)
      release(Float.NaN)
      frames(3)
      assertTrue(state(), edge.offsetPx.isFinite())
      waitMs(900)
      assertRest("dopo una velocita' NaN")
      stop()
    }
  }

  // Difetto 2 · la richiesta si decide al rilascio ---------------------------------------------------------------------

  @Test
  fun `se onRefresh torna a dito fermo il rilascio oltre soglia chiede una volta`() = runTest {
    with(Rig(this)) {
      sync(on = false)
      drag(400f)
      sync(on = true)
      release()
      assertEquals(1, calls)
      stop()
    }
  }

  @Test
  fun `un rimbalzo oltre soglia non chiede niente, nemmeno se un tocco lo ferma`() = runTest {
    with(Rig(this)) {
      release(5_500f)
      frames(4)
      assertTrue("il lancio ha passato la soglia: ${state()}", edge.offsetPx > 76f)
      edge.pointerHeld(true)
      // Uno scorrimento orizzontale di un figlio consegna comunque il suo lancio, con velocita' verticale zero.
      edge.pointerHeld(false)
      release()
      waitMs(900)
      assertEquals(0, calls)
      assertRest("dopo il rimbalzo")
      stop()
    }
  }

  // Difetto 3 · l'app conferma o parte da sola col dito giu' -------------------------------------------------------------

  @Test
  fun `l app che parte da sola durante il tiro tiene lo spazio al rilascio senza una seconda richiesta`() = runTest {
    with(Rig(this)) {
      drag(400f)
      val held = edge.offsetPx
      sync(true)
      waitMs(500)
      assertEquals("niente si muove sotto il dito", held, edge.offsetPx, 0f)
      release()
      waitMs(900)
      assertEquals("nessuna richiesta doppia", 0, calls)
      assertEquals("lo spazio resta per il lavoro", 56f, edge.offsetPx, 0.01f)
      sync(false)
      waitMs(900)
      assertRest("a lavoro finito")
      stop()
    }
  }

  // Difetto 4 · endRefresh ---------------------------------------------------------------------------------------------

  @Test
  fun `endRefresh senza un aggiornamento non tocca l elastico sotto il dito`() = runTest {
    with(Rig(this, inScreen = false)) {
      sync(on = false)
      drag(100f)
      val held = edge.offsetPx
      backgroundScope.launch(context) { edge.endRefresh() }
      waitMs(800)
      assertEquals(held, edge.offsetPx, 0f)
    }
  }

  @Test
  fun `fuori da FluidScreen lo spazio aspetta endRefresh e poi il gesto si puo rifare`() = runTest {
    with(Rig(this, inScreen = false)) {
      drag(400f)
      release()
      waitMs(2_200)
      assertEquals(56f, edge.offsetPx, 0f)
      backgroundScope.launch(context) { edge.endRefresh() }
      pump()
      waitMs(800)
      assertRest("dopo endRefresh")
      drag(400f)
      release()
      assertEquals(2, calls)
    }
  }

  // Molle annullate, riprese, fermate ----------------------------------------------------------------------------------

  @Test
  fun `annullare il lancio dall esterno non lascia lo spazio aperto`() = runTest {
    for (inScreen in listOf(true, false)) with(Rig(this, inScreen = inScreen)) {
      drag(80f)
      val fling = release()
      frames(3)
      fling.cancel()
      waitMs(3_000)
      assertRest("inScreen=$inScreen")
      stop()
    }
  }

  @Test
  fun `un dito fermo su una molla in corsa la ferma, e al rilascio riprende`() = runTest {
    with(Rig(this)) {
      drag(400f)
      release()
      sync(true)
      waitMs(900)
      sync(false)
      frames(5)
      val caught = edge.offsetPx
      assertTrue("a meta' rientro: ${state()}", caught > 5f && caught < 50f)
      edge.pointerHeld(true)
      waitMs(600)
      assertEquals("niente si muove sotto un dito fermo", caught, edge.offsetPx, 0f)
      assertFalse("fermo non chiede fotogrammi per la lista", edge.offsetPx != caught)
      edge.pointerHeld(false)
      waitMs(900)
      assertRest("dopo il rilascio")
      assertEquals(1, calls)
      stop()
    }
  }

  @Test
  fun `il lavoro che finisce col dito giu aspetta il rilascio per chiudere lo spazio`() = runTest {
    with(Rig(this)) {
      drag(400f)
      release()
      sync(true)
      waitMs(900)
      edge.pointerHeld(true)
      sync(false)
      waitMs(600)
      assertEquals(56f, edge.offsetPx, 0f)
      edge.pointerHeld(false)
      waitMs(900)
      assertRest("dopo il rilascio")
      stop()
    }
  }

  @Test
  fun `si riprende una molla a meta senza salti`() = runTest {
    with(Rig(this)) {
      sync(on = false)
      drag(90f)
      release()
      frames(5)
      val old = edge.offsetPx
      drag(1f)
      assertEquals(old, edge.offsetPx, 1f)
      val taken = edge.offsetPx
      frames(4)
      assertEquals("la molla di prima non scrive piu'", taken, edge.offsetPx, 0f)
      release()
      waitMs(900)
      assertRest("alla fine")
      stop()
    }
  }

  @Test
  fun `riprendere lo spazio che si chiude dopo un aggiornamento permette di chiederne un altro`() = runTest {
    with(Rig(this)) {
      drag(400f)
      release()
      sync(true)
      waitMs(800)
      sync(false)
      frames(5)
      val old = edge.offsetPx
      drag(1f)
      assertEquals(old, edge.offsetPx, 1f)
      drag(400f)
      release()
      assertEquals(2, calls)
      waitMs(2_500)
      assertRest("mai confermato")
      stop()
    }
  }

  // Attesa della conferma ----------------------------------------------------------------------------------------------

  @Test
  fun `la conferma attorno al secondo a 60 e 120 Hz e con ogni scala finisce a riposo`() = runTest {
    for (hz in listOf(60, 120)) for (scale in listOf(0f, 1f, 10f)) for (delay in listOf(900L, 1_000L, 1_100L)) {
      with(Rig(this, scale, hz)) {
        val start = ts.currentTime
        drag(400f)
        release()
        frames((delay * hz / 1_000).toInt())
        if (ts.currentTime - start < delay) waitMs(delay - (ts.currentTime - start))
        if (delay < 1_000) assertEquals("hz=$hz scala=$scale", FluidRefreshPhase.AwaitingConfirmation, edge.refreshPhase)
        sync(true)
        frames(8)
        assertEquals(1, calls)
        sync(false)
        waitMs(9_000)
        assertRest("hz=$hz scala=$scale conferma=$delay")
        stop()
      }
    }
  }

  @Test
  fun `conferma lampo, richiesta ignorata e gesto tolto si chiudono tutti`() = runTest {
    with(Rig(this)) {
      drag(400f); release(); waitMs(75); sync(true); sync(false); waitMs(900)
      assertRest("conferma lampo")
      drag(400f); release(); waitMs(900)
      assertEquals("in attesa lo spazio e' trattenuto", 56f, edge.offsetPx, 0f)
      assertFalse("in attesa nessun fotogramma", clock.hasAwaiters)
      waitMs(1_100)
      assertRest("richiesta ignorata")
      drag(400f); release()
      assertEquals(3, calls)
      sync(on = false)
      waitMs(900)
      assertRest("gesto tolto durante l'attesa")
      stop()
    }
  }

  @Test
  fun `il secondo aggiornamento non eredita la scadenza del primo`() = runTest {
    with(Rig(this)) {
      drag(400f)
      release()
      waitMs(800)
      sync(on = false)
      sync(on = true)
      drag(400f)
      release()
      assertEquals(2, calls)
      waitMs(400)
      assertEquals(FluidRefreshPhase.AwaitingConfirmation, edge.refreshPhase)
      waitMs(1_500)
      assertRest("alla fine")
      stop()
    }
  }

  @Test
  fun `senza aggiornamento i due bordi e la pagina web che rivendica restano com erano`() = runTest {
    with(Rig(this)) {
      sync(on = false)
      for (d in listOf(-150f, 150f)) {
        edge.pointerHeld(true)
        drag(d)
        val held = edge.offsetPx
        assertTrue(held * d > 0f)
        waitMs(2_000)
        assertEquals(held, edge.offsetPx, 0f)
        edge.pointerHeld(false)
        release()
        waitMs(64)
        tap()
        waitMs(900)
        assertRest("bordo $d")
      }
      edge.nestedChildClaimsForward = true
      drag(-150f)
      assertRest("il resto in avanti e' del figlio")
      drag(100f)
      assertTrue(edge.offsetPx > 0f)
      release()
      waitMs(900)
      assertRest("in cima")
      assertEquals(0, calls)
      stop()
    }
  }

  // Giro 5 · dalla seconda revisione -------------------------------------------------------------------------------------

  @Test
  fun `gli ingressi pubblici non finiti non escono da nessuna parte`() = runTest {
    for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) with(Rig(this)) {
      val returned = edge.onPostFling(Velocity.Zero, Velocity(0f, bad))
      assertEquals("velocita' $bad resa al chiamante", 0f, returned.y, 0f)
      assertEquals(Offset.Zero, edge.onPreScroll(Offset(0f, bad), User))
      assertEquals(Offset.Zero, edge.onPostScroll(Offset.Zero, Offset(0f, bad), User))
      edge.refreshTriggerPx = bad
      drag(40f)
      assertEquals("soglia $bad: gesto spento", 0f, edge.refreshPull, 0f)
      drag(-40f)
      edge.refreshTriggerPx = 76f
      drag(400f)
      release()
      edge.refreshHoldPx = bad
      edge.setOnScreen(false)
      assertEquals("quota $bad: nessuno spazio trattenuto", 0f, edge.offsetPx, 0f)
      edge.updateViewport(bad)
      assertTrue(state(), edge.offsetPx.isFinite() && edge.indicatorAlpha.isFinite())
      stop()
    }
  }

  @Test
  fun `riattaccare lo scope alla stessa istanza non lascia molle sospese`() = runTest {
    for (mode in 0..3) with(Rig(this)) {
      drag(if (mode == 0) 80f else 400f)
      release()
      frames(3)
      if (mode == 2) { sync(true); sync(false) }
      if (mode == 3) sync(true)
      stop()
      attach()
      sync()
      waitMs(2_500)
      if (mode == 3) {
        assertEquals("il lavoro in corso tiene lo spazio", 56f, edge.offsetPx, 0f)
        sync(false)
        waitMs(900)
      }
      assertRest("caso $mode")
      stop()
    }
  }

  @Test
  fun `un rilascio che arriva dopo che la pagina si e nascosta non chiede niente`() = runTest {
    with(Rig(this)) {
      drag(400f)
      edge.onPreFling(Velocity.Zero)
      edge.setOnScreen(false)
      edge.setOnScreen(true)
      backgroundScope.launch(context) { edge.onPostFling(Velocity.Zero, Velocity.Zero) }
      waitMs(900)
      assertEquals(0, calls)
      assertRest("tornando")
      stop()
    }
  }

  @Test
  fun `piu ordini dell app nello stesso fotogramma, vince l ultimo`() = runTest {
    for (lastBusy in listOf(false, true)) with(Rig(this)) {
      drag(400f)
      release()
      sync(true); sync(false); sync(true); sync(lastBusy)
      waitMs(1_200)
      assertEquals(if (lastBusy) 56f else 0f, edge.offsetPx, 0f)
      assertEquals(1, calls)
      assertFalse(clock.hasAwaiters)
      sync(false)
      waitMs(900)
      assertRest("ultimo=$lastBusy")
      stop()
    }
  }

  @Test
  fun `la scadenza e la conferma tardiva col dito giu aspettano il rilascio`() = runTest {
    with(Rig(this)) {
      drag(400f)
      release()
      waitMs(880)
      edge.pointerHeld(true)
      waitMs(180)
      assertEquals(56f, edge.offsetPx, 0f)
      sync(true)
      edge.pointerHeld(false)
      waitMs(900)
      assertEquals(56f, edge.offsetPx, 0f)
      assertEquals(1f, edge.indicatorAlpha, 0f)
      sync(false)
      waitMs(900)
      assertRest("alla fine")
      stop()
    }
  }

  /** Tutte le coppie ordinate di 13 eventi, da sei punti di partenza: 1.014 combinazioni (seconda revisione). */
  @Test
  fun everyPairOfEvents() = runTest {
    val events = listOf(
      "conferma", "fine", "scadenza", "giu", "su", "altezza", "spegni", "accendi", "nascondi", "mostra", "sostituisci",
      "tira", "restituisci",
    )
    for (stage in 0..5) for (first in events) for (second in events) {
      var rig = Rig(this)
      var down = false
      var visible = true
      fun apply(event: String) {
        with(rig) {
          val before = calls
          when (event) {
            "conferma" -> sync(true)
            "fine" -> sync(false)
            "scadenza" -> waitMs(1_020)
            "giu" -> if (visible && !down) { edge.pointerHeld(true); down = true }
            "su" -> if (down) { edge.pointerHeld(false); down = false; release() }
            "altezza" -> edge.updateViewport(510f)
            "spegni" -> sync(on = false)
            "accendi" -> sync(on = true)
            "nascondi" -> { visible = false; down = false; edge.setOnScreen(false) }
            "mostra" -> { visible = true; edge.setOnScreen(true) }
            "sostituisci" -> {
              stop()
              rig = Rig(this@runTest)
              rig.edge.setOnScreen(visible)
              rig.sync(busy, enabled)
              down = false
            }
            "tira", "restituisci" -> if (visible) {
              if (!down) { down = true; edge.pointerHeld(true) }
              drag(if (event == "tira") 400f else -21f)
            }
          }
          pump()
          val what = "$stage $first $second $event ${state()}"
          assertTrue(what, edge.offsetPx.isFinite() && edge.indicatorAlpha in 0f..1f && edge.indicatorLevel in 0f..1f)
          assertTrue(what, calls == before || (event == "su" && !busy && enabled && calls == before + 1))
          if (!visible) {
            frames(2)
            assertFalse(what, edge.indicatorSpins || clock.hasAwaiters)
          }
        }
      }
      if (stage == 1) apply("tira")
      if (stage in 2..4) { apply("tira"); apply("su"); rig.frames(4) }
      if (stage in 3..4) apply("conferma")
      if (stage == 4) apply("fine")
      if (stage == 5) { rig.release(4_000f); rig.frames(4) }
      for (event in listOf(first, second, "mostra", "su", "fine", "accendi")) apply(event)
      with(rig) {
        waitMs(2_400)
        assertRest("$stage $first $second")
        val before = calls
        drag(440f)
        release()
        assertEquals("$stage $first $second: il gesto dopo", before + 1, calls)
        stop()
      }
    }
  }

  // Guardia ------------------------------------------------------------------------------------------------------------

  @Test
  fun randomSequences() = runTest {
    val rng = Random(194322697)
    val failures = sortedMapOf<String, Int>()
    repeat(480) { seq ->
      with(Rig(this, 1f, if (seq % 2 == 0) 60 else 120)) {
        val trace = mutableListOf<String>()
        fun bad(kind: String) {
          if (kind !in failures) println("primo $kind sequenza=$seq $trace ${state()}")
          failures[kind] = (failures[kind] ?: 0) + 1
        }
        var down = false
        var height = 1_000f
        var canArm = false
        fun up() {
          val velocity = listOf(-1_500f, 0f, 0f, 2_200f).random(rng)
          val before = calls
          val armed = canArm && enabled && !busy && edge.offsetPx >= 76f
          trace += "su$velocity"
          release(velocity)
          if (calls - before !in 0..1 || (calls != before && (!enabled || busy))) bad("richiesta di troppo")
          if (armed && calls == before) bad("richiesta persa")
          down = false
          canArm = false
        }
        repeat(30) {
          when (rng.nextInt(12)) {
            in 0..4 -> {
              val d = listOf(-230f, -15f, 1f, 40f, 300f).random(rng)
              val old = edge.offsetPx
              val held = edge.refreshPhase == FluidRefreshPhase.Refreshing ||
                edge.refreshPhase == FluidRefreshPhase.AwaitingConfirmation
              trace += "d$d"
              down = true
              drag(d)
              if (!held && d > 0f && old >= 0f && enabled && !busy) canArm = true
              if (abs(edge.offsetPx - old) > abs(d) + 0.01f) bad("salto oltre il dito")
            }
            5, 6 -> if (down) up() else {
              trace += "tocco"
              val old = edge.offsetPx
              val before = calls
              tap()
              if (edge.offsetPx != old || before != calls) bad("tocco")
            }
            7 -> { trace += "lavoro"; sync(!busy) }
            8 -> { trace += "gesto"; sync(on = !enabled) }
            9 -> {
              height = if (height == 1_000f) 600f else 1_000f
              trace += "altezza$height"
              edge.updateViewport(height)
            }
            else -> {
              val ms = listOf(16L, 80L, 900L, 1_100L).random(rng)
              trace += "t$ms"
              waitMs(ms)
            }
          }
          if (!edge.offsetPx.isFinite()) bad("non finito")
        }
        if (down) up()
        sync(refreshing = false, on = true)
        waitMs(2_500)
        tap()
        if (!rest()) bad("riposo")
        drag(450f)
        val before = calls
        release()
        if (calls != before + 1) bad("gesto dopo")
        waitMs(2_000)
        if (!rest()) bad("riposo dopo")
        stop()
      }
    }
    assertTrue(failures.toString(), failures.isEmpty())
  }

  private companion object {
    val User = NestedScrollSource.UserInput
  }
}
