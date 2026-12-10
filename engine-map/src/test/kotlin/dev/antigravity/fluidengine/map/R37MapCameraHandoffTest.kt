package dev.antigravity.fluidengine.map

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · FW-15 punto 1 · La camera chiesta **prima** che il motore colleghi la mappa vera.
 *
 * Con MapLibre la `MapView` arriva dopo il montaggio (`getMapAsync`): un `moveTo` o un `animateTo` chiesto in mezzo
 * andava allo stato e non alla mappa. Al collegamento il motore diceva la camera della mappa (quella iniziale), e:
 * - un `moveTo` o un volo gia' finito si perdeva (lo stato tornava alla camera iniziale);
 * - un volo ancora in corsa continuava **solo nello stato**: `state.camera` arrivava al bersaglio, la mappa restava
 *   ferma, e segnaposto e `geoAt` usavano una camera che non era quella visibile.
 *
 * Qui il motore e' una mappa finta che fa come MapLibre: [FakeMap.jump] sposta la sua camera e la dice allo stato,
 * [FakeMap.bind] e' il collegamento nell'ordine del motore (prima `attach`, poi la camera della mappa allo stato). Usa
 * solo le API di prima: sulla base cade.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R37MapCameraHandoffTest {
  private val start = FluidMapCamera(FluidGeoPoint(43.77310, 11.25560), 10.0)
  private val target = FluidMapCamera(FluidGeoPoint(45.46420, 9.19000), 13.0)

  /** Il ritmo dei fotogrammi di Compose sul tempo finto della prova: un fotogramma ogni 16 ms. */
  private class TickClock(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      delay(16)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  /** La mappa finta: la sua camera ([camera]) e' quella che si vede. */
  private class FakeMap(var camera: FluidMapCamera, private val state: FluidMapState) : FluidMapCameraDriver {
    val jumps = mutableListOf<FluidMapCamera>()

    override fun jump(camera: FluidMapCamera) {
      jumps += camera
      this.camera = camera
      state.report(camera, byGesture = false)
    }

    override suspend fun fly(camera: FluidMapCamera, durationMillis: Int) {
      delay(durationMillis.toLong())
      jump(camera)
    }

    /** Il collegamento, come `FluidMapLibreEngine`: lo stato prende il conducente, poi sente la camera della mappa. */
    fun bind() {
      state.attach(this)
      state.report(camera, byGesture = false)
    }

    /** Il dito sposta la mappa a [to]. */
    fun drag(to: FluidMapCamera) {
      camera = to
      state.reportGesture(true)
      state.report(to, byGesture = true)
    }
  }

  private fun assertSame(expected: FluidMapCamera, actual: FluidMapCamera, what: String) {
    assertEquals("$what: latitudine", expected.center.latitude, actual.center.latitude, 1e-6)
    assertEquals("$what: longitudine", expected.center.longitude, actual.center.longitude, 1e-6)
    assertEquals("$what: zoom", expected.zoom, actual.zoom, 1e-6)
    assertEquals("$what: direzione", expected.bearing, actual.bearing, 1e-6)
  }

  @Test
  fun `un moveTo prima del collegamento porta la mappa al bersaglio e lo stato coincide`() {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    state.moveTo(target)
    map.bind()
    assertSame(target, map.camera, "la mappa")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `un animateTo gia' finito prima del collegamento porta la mappa al bersaglio`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceUntilIdle()
    map.bind()
    assertSame(target, map.camera, "la mappa")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `un animateTo in corsa al collegamento continua sulla mappa, con lo stato sempre uguale alla mappa`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val flight = launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    map.bind()
    // Subito dopo il collegamento la mappa e' dove il volo era arrivato, non piu' sulla camera iniziale.
    assertNotEquals("la mappa si e' mossa", start, map.camera)
    assertSame(map.camera, state.camera, "lo stato e la mappa al collegamento")
    // A ogni fotogramma del volo lo stato e la mappa coincidono.
    repeat(10) {
      advanceTimeBy(16)
      runCurrent()
      assertSame(map.camera, state.camera, "lo stato e la mappa durante il volo")
    }
    advanceUntilIdle()
    assertTrue(flight.isCompleted)
    assertSame(target, map.camera, "la mappa all'arrivo")
    assertSame(map.camera, state.camera, "lo stato e la mappa all'arrivo")
  }

  @Test
  fun `un animateTo annullato a meta' prima del collegamento non porta la mappa al bersaglio intero`() = runTest {
    // Revisione R37: l'`animateTo` senza mappa collegata lasciava il bersaglio in sospeso anche quando il volo veniva
    // annullato (l'app esce dalla pagina, un altro lavoro lo ferma): al collegamento la mappa saltava all'arrivo di un
    // volo che nessuno voleva piu' finire.
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val flight = launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    val stoppedAt = state.camera
    assertNotEquals("il volo si e' mosso", start, stoppedAt)
    flight.cancelAndJoin()
    advanceUntilIdle()

    map.bind()
    assertTrue("la mappa non salta al bersaglio: ${map.jumps}", map.jumps.none { it == target })
    assertNotEquals("la mappa non e' al bersaglio", target, map.camera)
    // Resta dov'era arrivato il volo quando e' stato annullato, e lo stato coincide con la mappa.
    assertSame(stoppedAt, map.camera, "la mappa dove il volo si e' fermato")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `un animateTo annullato subito prima del collegamento non muove la mappa dalla camera di prima`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val flight = launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    runCurrent() // il volo e' partito, nessun fotogramma ancora
    flight.cancelAndJoin()
    map.bind()
    assertNotEquals("la mappa non e' al bersaglio", target, map.camera)
    assertSame(start, map.camera, "la mappa dove era")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `un animateTo fermato da un altro animateTo lascia il bersaglio dell'ultimo`() = runTest {
    // L'interruzione di un volo da parte di un altro non e' un annullamento da cancellare: il bersaglio in sospeso e' del nuovo.
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val clock = TickClock(testScheduler)
    launch(clock) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    val other = FluidMapCamera(FluidGeoPoint(40.85, 14.27), 12.0)
    launch(clock) { state.animateTo(other, 300) }
    advanceUntilIdle()
    map.bind()
    assertSame(other, map.camera, "la mappa va all'ultimo bersaglio")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `un animateTo annullato dopo un moveTo successivo non tocca il moveTo`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val flight = launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    val other = FluidMapCamera(FluidGeoPoint(40.85, 14.27), 12.0)
    state.moveTo(other)
    flight.cancelAndJoin()
    advanceUntilIdle()
    map.bind()
    assertSame(other, map.camera, "la mappa va al moveTo")
    assertSame(map.camera, state.camera, "lo stato e la mappa")
  }

  @Test
  fun `il dito che prende la mappa durante il volo passato alla mappa lo ferma`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    map.bind()
    val dragged = FluidMapCamera(FluidGeoPoint(41.9, 12.5), 8.0)
    map.drag(dragged)
    advanceUntilIdle()
    assertSame(dragged, map.camera, "la mappa resta dove l'ha messa il dito")
    assertSame(dragged, state.camera, "lo stato resta dove l'ha messa il dito")
  }

  @Test
  fun `un comando dopo il collegamento vince sul volo passato alla mappa`() = runTest {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    val clock = TickClock(testScheduler)
    launch(clock) { state.animateTo(target, 450) }
    advanceTimeBy(160)
    runCurrent()
    map.bind()
    val other = FluidMapCamera(FluidGeoPoint(40.85, 14.27), 12.0)
    state.moveTo(other)
    advanceUntilIdle()
    assertSame(other, map.camera, "la mappa va all'ultimo comando")
    assertSame(other, state.camera, "lo stato va all'ultimo comando")
  }

  @Test
  fun `la mappa che si stacca e si ricollega a meta' volo lo riprende, e un volo fermato dal dito non torna`() = runTest {
    val state = FluidMapState(start)
    val first = FakeMap(start, state)
    launch(TickClock(testScheduler)) { state.animateTo(target, 450) }
    advanceTimeBy(100)
    runCurrent()
    first.bind()
    advanceTimeBy(64)
    runCurrent()
    state.detach(first)
    advanceTimeBy(64)
    runCurrent()
    val second = FakeMap(first.camera, state)
    second.bind()
    assertSame(second.camera, state.camera, "lo stato e la mappa nuova al collegamento")
    advanceUntilIdle()
    assertSame(target, second.camera, "la mappa nuova arriva al bersaglio")

    // Il dito ferma il volo; la mappa si stacca e si ricollega: niente salto verso il bersaglio vecchio.
    state.detach(second)
    val other = FluidMapCamera(FluidGeoPoint(40.85, 14.27), 12.0)
    launch(TickClock(testScheduler)) { state.animateTo(other, 450) }
    advanceTimeBy(100)
    runCurrent()
    val third = FakeMap(second.camera, state)
    third.bind()
    val dragged = FluidMapCamera(FluidGeoPoint(41.9, 12.5), 8.0)
    third.drag(dragged)
    state.detach(third)
    val fourth = FakeMap(dragged, state)
    fourth.bind()
    advanceUntilIdle()
    assertTrue("nessun salto: ${fourth.jumps}", fourth.jumps.isEmpty())
    assertSame(dragged, state.camera, "lo stato resta dove l'ha messa il dito")
  }

  @Test
  fun `senza nessuna richiesta il collegamento non muove la mappa`() {
    val state = FluidMapState(start)
    val map = FakeMap(start, state)
    map.bind()
    assertTrue("nessun salto: ${map.jumps}", map.jumps.isEmpty())
    assertSame(start, map.camera, "la mappa")
    assertSame(start, state.camera, "lo stato")
  }

  @Test
  fun `la richiesta passata alla mappa non si ripete al collegamento dopo`() {
    val state = FluidMapState(start)
    val first = FakeMap(start, state)
    state.moveTo(target)
    first.bind()
    state.detach(first)
    val second = FakeMap(target, state)
    second.bind()
    assertTrue("nessun salto sulla seconda mappa: ${second.jumps}", second.jumps.isEmpty())
  }
}
