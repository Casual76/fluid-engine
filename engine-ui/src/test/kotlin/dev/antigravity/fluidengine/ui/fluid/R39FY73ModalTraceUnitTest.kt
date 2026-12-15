package dev.antigravity.fluidengine.ui.fluid

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R39 · FY-73 · Le sezioni `Trace` asincrone dei modali, lette su un tracciatore finto.
 *
 * Ogni voce dell'host apre, con un suo identificativo (il `cookie` della sezione asincrona):
 * - `fluid.modal.open` dalla richiesta di apertura a quella di chiusura;
 * - `fluid.modal.firstFrame` dalla richiesta di apertura al primo fotogramma disegnato;
 * - `fluid.modal.close` dalla richiesta di chiusura alla fine dell'uscita (quando la voce non è più sullo schermo).
 * Ogni sezione aperta si chiude, una volta sola, con lo stesso nome e lo stesso identificativo; a tracciamento spento non
 * parte nessuna chiamata (né di inizio né di fine).
 */
class R39FY73ModalTraceUnitTest {

  private class Recorder(var on: Boolean = true) : FluidModalTrace.Backend {
    val calls = ArrayList<String>()
    override val enabled: Boolean get() = on
    override fun begin(name: String, cookie: Int) { calls += "+$name#$cookie" }
    override fun end(name: String, cookie: Int) { calls += "-$name#$cookie" }
  }

  private val recorder = Recorder()
  private lateinit var previous: FluidModalTrace.Backend

  @Before fun start() {
    previous = FluidModalTrace.backend
    FluidModalTrace.backend = recorder
  }

  @After fun stop() {
    FluidModalTrace.backend = previous
  }

  /** Le chiamate senza il numero, per leggere l'ordine. */
  private fun names() = recorder.calls.map { it.substringBefore('#') }

  private fun cookies() = recorder.calls.map { it.substringAfter('#').toInt() }.toSet()

  /** Ogni inizio ha la sua fine, una volta sola, e niente finisce senza essere cominciato. */
  private fun assertPaired() {
    val running = HashSet<String>()
    for (call in recorder.calls) {
      val key = call.drop(1)
      if (call.startsWith("+")) assertTrue("cominciata due volte: $key in ${recorder.calls}", running.add(key))
      else assertTrue("finita senza essere cominciata: $key in ${recorder.calls}", running.remove(key))
    }
    assertTrue("sezioni rimaste aperte: $running in ${recorder.calls}", running.isEmpty())
  }

  @Test fun `apertura, primo fotogramma, chiusura e fine dell'uscita - tre sezioni in coppia con lo stesso identificativo`() {
    val entry = FluidGlassModalEntry()
    entry.visible = true
    assertEquals(listOf("+${FluidModalTrace.Open}", "+${FluidModalTrace.FirstFrame}"), names())
    entry.lifted = true
    entry.trace.firstFrameDrawn()
    entry.trace.firstFrameDrawn() // un secondo fotogramma non chiude niente
    entry.visible = false
    entry.lifted = false
    assertEquals(
      listOf(
        "+${FluidModalTrace.Open}", "+${FluidModalTrace.FirstFrame}", "-${FluidModalTrace.FirstFrame}",
        "-${FluidModalTrace.Open}", "+${FluidModalTrace.Close}", "-${FluidModalTrace.Close}",
      ),
      names(),
    )
    assertEquals("un identificativo solo per le tre sezioni", 1, cookies().size)
    assertPaired()
  }

  @Test fun `due modali hanno identificativi diversi, anche aperti insieme`() {
    val first = FluidGlassModalEntry()
    val second = FluidGlassModalEntry()
    first.visible = true
    second.visible = true
    first.trace.firstFrameDrawn()
    second.trace.firstFrameDrawn()
    second.visible = false
    first.visible = false
    assertEquals(2, cookies().size)
    assertPaired()
  }

  @Test fun `chiuso prima del primo fotogramma - il primo fotogramma si chiude con l'apertura`() {
    val entry = FluidGlassModalEntry()
    entry.visible = true
    entry.lifted = true
    entry.visible = false
    entry.lifted = false
    assertEquals(
      listOf(
        "+${FluidModalTrace.Open}", "+${FluidModalTrace.FirstFrame}", "-${FluidModalTrace.FirstFrame}",
        "-${FluidModalTrace.Open}", "+${FluidModalTrace.Close}", "-${FluidModalTrace.Close}",
      ),
      names(),
    )
    assertPaired()
  }

  @Test fun `riaperto mentre esce - la chiusura finisce e la nuova apertura ha un identificativo nuovo`() {
    val entry = FluidGlassModalEntry()
    entry.visible = true
    entry.lifted = true
    entry.trace.firstFrameDrawn()
    entry.visible = false
    entry.visible = true // l'uscita non è finita: lifted resta vero
    entry.trace.firstFrameDrawn()
    entry.visible = false
    entry.lifted = false
    assertEquals(2, cookies().size)
    assertPaired()
  }

  @Test fun `una voce chiusa senza essere mai salita - la chiusura comincia e finisce subito`() {
    val entry = FluidGlassModalEntry()
    entry.visible = true
    entry.trace.firstFrameDrawn()
    entry.visible = false
    assertEquals(
      listOf(
        "+${FluidModalTrace.Open}", "+${FluidModalTrace.FirstFrame}", "-${FluidModalTrace.FirstFrame}",
        "-${FluidModalTrace.Open}", "+${FluidModalTrace.Close}", "-${FluidModalTrace.Close}",
      ),
      names(),
    )
    assertPaired()
  }

  @Test fun `una voce tolta dall'host a modale aperto chiude le sue sezioni`() {
    val host = FluidGlassModalHostState()
    val entry = FluidGlassModalEntry()
    host.register(entry)
    entry.visible = true
    entry.lifted = true
    host.unregister(entry)
    assertPaired()
    // E una voce tolta mentre esce chiude la chiusura.
    val other = FluidGlassModalEntry()
    host.register(other)
    other.visible = true
    other.lifted = true
    other.trace.firstFrameDrawn()
    other.visible = false
    host.unregister(other)
    assertPaired()
  }

  @Test fun `a tracciamento spento nessuna chiamata`() {
    recorder.on = false
    val entry = FluidGlassModalEntry()
    entry.visible = true
    entry.lifted = true
    entry.trace.firstFrameDrawn()
    entry.visible = false
    entry.lifted = false
    val host = FluidGlassModalHostState()
    host.register(entry)
    entry.visible = true
    host.unregister(entry)
    assertEquals(emptyList<String>(), recorder.calls)
  }

  @Test fun `acceso a modale gia' aperto - si chiude solo quello che si e' aperto`() {
    recorder.on = false
    val entry = FluidGlassModalEntry()
    entry.visible = true
    entry.lifted = true
    recorder.on = true
    entry.trace.firstFrameDrawn()
    entry.visible = false
    entry.lifted = false
    // Niente fine di `open` o di `firstFrame` mai cominciate; la chiusura sì, perché il tracciamento ora è acceso.
    assertEquals(listOf("+${FluidModalTrace.Close}", "-${FluidModalTrace.Close}"), names())
    assertPaired()
  }

  @Test fun `i nomi delle sezioni`() {
    assertEquals("fluid.modal.open", FluidModalTrace.Open)
    assertEquals("fluid.modal.firstFrame", FluidModalTrace.FirstFrame)
    assertEquals("fluid.modal.close", FluidModalTrace.Close)
    assertNotEquals(FluidModalTrace.Open, FluidModalTrace.Close)
  }
}
