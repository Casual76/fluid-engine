package dev.antigravity.fluidengine.ui.page

import androidx.compose.runtime.BroadcastFrameClock
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventInput
import dev.antigravity.fluidengine.ui.page.FluidPageHostState.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Un gesto indietro vale per le due pagine che la persona vede. Se sotto la cima la pagina sparisce o diventa un'altra, il
 * gesto si annulla e `onBack` non parte per nessuna strada: dito, sistema, chiusura verticale, dispatcher. Il caso che ha
 * fatto nascere queste prove: `[A, B]` che diventa `[B]` col dito giù, e il rilascio che svuotava la pila dell'app.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FluidPageBackPairTest {
  private val clock = BroadcastFrameClock()
  private val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher() + clock)
  private var time = 0L
  private var backs = 0
  private var settled = 0
  private var style = FluidPageTransition.Slide
  private val separated = mutableListOf<List<Any>>()
  private val state = FluidPageHostState().also {
    it.scope = scope
    it.width = 1000f
    it.height = 2000f
    it.windowWidth = 1000f
    it.hostRightInWindow = 1000f
    it.transitionOf = { style }
    it.onBack = { backs++ }
    it.onSettled = { settled++ }
    it.onTransitionStart = { pages -> separated += pages }
  }

  @After fun close() {
    scope.cancel()
    state.releaseSources()
  }

  private fun frame() {
    time += 8_333_333L
    clock.sendFrame(time)
  }

  private fun toRest(each: () -> Unit = {}) {
    repeat(600) {
      if (!state.isMoving) return
      frame()
      each()
    }
    throw AssertionError("la molla non si è fermata")
  }

  private fun restOn(vararg pages: Any) {
    state.onStack(pages.toList())
    state.pendingPlacement?.let(state::pagePlaced)
    toRest()
    backs = 0
    settled = 0
    separated.clear()
  }

  /** Il dito tiene la cima di [pages] a [travel] px. */
  private fun hold(vararg pages: Any, travel: Float = 500f, direction: Int = 1): Int {
    restOn(*pages)
    val token = checkNotNull(state.beginDrag(direction))
    state.dragTo(token, travel)
    return token
  }

  /** Da qui in poi la pagina torna a casa da sola, senza mai allontanarsi, e nessuno chiama l'app. */
  private fun assertComesHome(top: Any, below: Any?) {
    assertFalse("il dito non la tiene più", state.isInteractive)
    var last = state.travelPx
    toRest {
      assertTrue("torna verso casa: ${state.travelPx} dopo $last", state.travelPx <= last + 0.001f)
      last = state.travelPx
    }
    assertEquals(Phase.Idle, state.phase)
    assertEquals(top, state.upper)
    assertEquals(below, state.lower)
    assertEquals(0f, state.travelPx, 0f)
    assertEquals("onBack", 0, backs)
    assertEquals("a riposo una volta", 1, settled)
  }

  // --- Il dito dentro l'app ------------------------------------------------------------------------

  @Test fun `la pila che si accorcia sotto il dito annulla il gesto`() {
    for (direction in listOf(1, -1)) for (transition in FluidPageTransition.entries) {
      state.layoutDirectionSign = direction
      style = transition
      val token = hold("A", "B", travel = 700f, direction = direction)
      state.onStack(listOf("B"))
      assertEquals("$transition verso $direction", Phase.Cancelling, state.phase)
      assertEquals("nessun salto", 700f, state.travelPx, 0f)
      assertEquals(direction, state.direction)
      // Il dito è ancora giù: né i suoi passi né il rilascio, lento o lanciato, muovono più niente.
      state.dragTo(token, 950f)
      assertEquals(700f, state.travelPx, 0f)
      state.release(token, 0f)
      state.release(token, 5000f)
      state.release(token, 5000f, decided = true)
      assertEquals(Phase.Cancelling, state.phase)
      assertComesHome("B", null)
      state.layoutDirectionSign = 1
    }
  }

  @Test fun `un altra pagina subito sotto annulla il gesto`() {
    for (stack in listOf(listOf("C", "B"), listOf("A", "C", "B"), listOf("Z", "B"))) {
      val token = hold("A", "B")
      state.onStack(stack)
      state.release(token, 5000f)
      assertEquals("$stack", Phase.Cancelling, state.phase)
      assertComesHome("B", stack[stack.size - 2])
    }
  }

  @Test fun `quello che cambia piu in basso lascia continuare il gesto`() {
    for (stack in listOf(listOf("X", "B", "C"), listOf("B", "C"), listOf("A", "X", "B", "C"), listOf("X", "Y", "Z", "B", "C"))) {
      val token = hold("A", "B", "C", travel = 300f)
      state.onStack(stack)
      assertTrue("$stack", state.isDragging(token))
      assertTrue(state.isInteractive)
      state.dragTo(token, 600f)
      assertEquals(600f, state.travelPx, 0f)
      assertEquals("B", state.lower)
      state.release(token, 0f)
      assertEquals(Phase.Committing, state.phase)
      assertEquals("$stack", 1, backs)
      state.onStack(stack.dropLast(1))
      toRest()
      assertEquals("B", state.upper)
      assertEquals("$stack", 1, backs)
    }
  }

  @Test fun `un rilascio doppio chiama l app una volta sola`() {
    val token = hold("A", "B")
    state.release(token, 1000f)
    state.release(token, 1000f)
    state.release(token, 0f, decided = true)
    state.systemCommit(token, 1000f)
    assertEquals(1, backs)
    state.onStack(listOf("A"))
    toRest()
    assertEquals(1, backs)
  }

  @Test fun `una pagina gia in ritorno cambia sotto e nessuno la conferma piu`() {
    val token = hold("A", "B")
    state.release(token, 0f, decided = false)
    repeat(3) { frame() }
    val at = state.travelPx
    val speed = state.velocity
    assertTrue(speed < 0f)
    state.onStack(listOf("B"))
    assertEquals("la molla continua", at, state.travelPx, 0f)
    assertEquals(speed, state.velocity, 0f)
    // Il sistema che conferma dopo un annullo dedotto: qui sotto non c'è più niente da aprire.
    state.systemCommit(token, 3000f)
    assertEquals(Phase.Cancelling, state.phase)
    assertComesHome("B", null)
  }

  @Test fun `se dopo la conferma l app cambia la pagina sotto invece della cima lei torna subito`() {
    val token = hold("A", "B")
    state.release(token, 0f)
    assertEquals(1, backs)
    repeat(3) { frame() }
    val at = state.travelPx
    state.onStack(listOf("B"))
    assertEquals(Phase.Cancelling, state.phase)
    assertEquals(at, state.travelPx, 0f)
    toRest()
    assertEquals("B", state.upper)
    assertEquals(1, backs)
    assertEquals(1, settled)
  }

  @Test fun `col movimento ridotto l annullo si posa subito`() {
    state.reducedMotion = true
    val token = hold("A", "B")
    state.onStack(listOf("B"))
    assertEquals(Phase.Idle, state.phase)
    assertEquals(0f, state.travelPx, 0f)
    state.release(token, 5000f, decided = true)
    assertEquals(0, backs)
    assertEquals(1, settled)
  }

  @Test fun `dopo l annullo un dito nuovo conferma solo quello che vede`() {
    hold("A", "B")
    state.onStack(listOf("C", "B"))
    repeat(2) { frame() }
    assertTrue(state.canGrab())
    val again = checkNotNull(state.beginDrag(1))
    assertEquals("C", state.lower)
    assertEquals("C", state.to)
    state.dragTo(again, 600f)
    state.release(again, 0f)
    assertEquals(1, backs)
    state.onStack(listOf("C"))
    toRest()

    hold("A", "B")
    state.onStack(listOf("B"))
    repeat(2) { frame() }
    assertFalse("sotto non c'è niente", state.canGrab())
    assertNull(state.beginDrag(1))
    assertComesHome("B", null)
  }

  /** La pagina in cima se ne va con la sua corsa, senza tornare indietro, e sotto resta [top]. */
  private fun assertLeaves(top: Any, calls: Int) {
    var last = state.travelPx
    toRest {
      if (!state.isMoving) return@toRest
      assertTrue("continua a uscire: ${state.travelPx} dopo $last", state.travelPx >= last - 0.001f)
      last = state.travelPx
    }
    assertEquals(top, state.upper)
    assertEquals("onBack", calls, backs)
    assertEquals("a riposo una volta", 1, settled)
  }

  @Test fun `una pila riordinata dall app toglie la cima senza chiamare l app`() {
    for (returning in listOf(false, true)) {
      val token = hold("A", "B")
      if (returning) state.release(token, 0f, decided = false)
      state.onStack(listOf("B", "A"))
      assertEquals("B adesso è la radice: ritorno $returning", 0, backs)
      state.release(token, 5000f)
      state.systemCommit(token, 5000f)
      assertLeaves("A", calls = 0)
    }
    // La stessa risposta a un gesto confermato: una chiamata, e la pagina che esce non torna a farsi vedere.
    val token = hold("A", "B")
    state.onBack = {
      backs++
      state.onStack(listOf("B", "A"))
    }
    state.release(token, 5000f)
    assertLeaves("A", calls = 1)
  }

  @Test fun `la pagina scoperta al posto di un altra si prepara come le altre`() {
    hold("A", "B")
    assertEquals(listOf(listOf<Any>("B", "A")), separated)
    state.onStack(listOf("C", "B"))
    assertEquals(listOf(listOf<Any>("B", "A"), listOf<Any>("B", "C")), separated)
    toRest()
    hold("A", "B")
    state.onStack(listOf("B"))
    assertEquals("nessuna pagina nuova", listOf(listOf<Any>("B", "A")), separated)
  }

  // --- La stessa pagina, un oggetto nuovo ----------------------------------------------------------

  /** Come una `NavBackStackEntry`: uguale solo a se stessa, con la chiave nell'id. */
  private class Entry(val id: String) {
    override fun toString() = id
  }

  @Test fun `una voce ricreata con la stessa chiave non annulla niente`() {
    state.keyOf = { page -> (page as Entry).id }
    val a = Entry("a")
    val b = Entry("b")
    val token = hold(a, b)
    for ((below, top) in listOf(Entry("a") to b, Entry("a") to Entry("b"), Entry("a") to Entry("b"))) {
      state.onStack(listOf(below, top))
      assertTrue(state.isDragging(token))
      assertEquals(500f, state.travelPx, 0f)
      assertSame(below, state.lower)
      assertSame(top, state.upper)
      assertSame(below, state.to)
    }
    state.dragTo(token, 600f)
    state.release(token, 0f)
    assertEquals(1, backs)
  }

  @Test fun `una voce nuova con un altra chiave e un altra pagina`() {
    state.keyOf = { page -> (page as Entry).id }
    val b = Entry("b")
    val c = Entry("c")
    val token = hold(Entry("a"), b)
    state.onStack(listOf(c, b))
    state.release(token, 5000f)
    assertComesHome(b, c)
  }

  // --- La risposta attraverso il gestore -----------------------------------------------------------

  @Test fun `annullato il gesto il dispatcher non riceve nessun indietro`() {
    val handler = FluidPageBackHandler(state).apply { isBackEnabled = true }
    var dispatched = 0
    state.backHandler = handler
    state.dispatchBack = {
      dispatched++
      state.requestBack()
    }
    val token = hold("A", "B")
    state.onStack(listOf("B"))
    state.release(token, 5000f)
    assertEquals(0, dispatched)
    assertComesHome("B", null)

    // La stessa strada, con le pagine al loro posto, risponde una volta.
    val good = hold("A", "B")
    handler.isBackEnabled = true
    state.release(good, 5000f)
    assertEquals(1, dispatched)
    assertEquals(1, backs)
  }

  @Test fun `un gestore dell app che cambia la pila non trova una seconda conferma`() {
    state.backHandler = FluidPageBackHandler(state).apply { isBackEnabled = true }
    var handled = 0
    state.dispatchBack = { handled++ }
    val token = hold("A", "B")
    state.release(token, 0f)
    assertEquals(1, handled)
    assertEquals(Phase.Cancelling, state.phase)
    state.onStack(listOf("B"))
    state.release(token, 5000f)
    state.systemCommit(token, 5000f)
    assertEquals(1, handled)
    assertComesHome("B", null)
  }

  // --- Il gesto di sistema -------------------------------------------------------------------------

  private var closedTheApp = 0

  private inner class SystemGesture(private val edge: Int = NavigationEvent.EDGE_LEFT) : NavigationEventInput() {
    val handler = FluidPageBackHandler(state)
    private val dispatcher = NavigationEventDispatcher { closedTheApp++ }.also {
      it.addInput(this)
      it.addHandler(handler)
      state.backHandler = handler
      state.refreshBackEnabled()
    }
    private var at = 100L

    private fun event(x: Float, progress: Float) = NavigationEvent(
      swipeEdge = edge, touchX = x, touchY = 300f, progress = progress, frameTimeMillis = at.also { at += 8L },
    )

    fun start(x: Float) = dispatchOnBackStarted(event(x, 0f))
    fun move(x: Float, progress: Float) = dispatchOnBackProgressed(event(x, progress))
    fun complete() = dispatchOnBackCompleted()
    fun cancel() = dispatchOnBackCancelled()
    fun dispose() = dispatcher.dispose()
  }

  /** Come l'host: la pila nuova, poi il gestore. */
  private fun hostStack(vararg pages: Any) {
    state.onStack(pages.toList())
    state.refreshBackEnabled()
  }

  @Test fun `il gesto di sistema annullato non toglie la pagina e non chiude l app`() {
    for ((edge, sign) in listOf(NavigationEvent.EDGE_LEFT to 1, NavigationEvent.EDGE_RIGHT to -1)) {
      restOn("A", "B")
      val system = SystemGesture(edge)
      fun x(travel: Float) = if (sign > 0) travel else 1000f - travel
      system.start(x(10f))
      system.move(x(600f), 0.6f)
      assertEquals(600f, state.travelPx, 0.01f)
      hostStack("B")
      assertEquals(Phase.Cancelling, state.phase)
      system.move(x(800f), 0.8f)
      assertEquals("il dito non la muove più", 600f, state.travelPx, 0.01f)
      assertTrue("il gesto è ancora dell'host: spento adesso, il sistema chiuderebbe l'app", system.handler.isBackEnabled)
      system.complete()
      assertFalse("finito il gesto non c'è più niente da togliere", system.handler.isBackEnabled)
      assertEquals("l'app non si chiude al posto della pagina", 0, closedTheApp)
      assertComesHome("B", null)
      // Un indietro nuovo, dalla radice, è di nuovo del sistema.
      system.complete()
      assertEquals(1, closedTheApp)
      assertEquals(0, backs)
      closedTheApp = 0
      system.dispose()
    }
  }

  @Test fun `il gesto di sistema annullato dal sistema libera il gestore`() {
    restOn("A", "B")
    val system = SystemGesture()
    system.start(10f)
    system.move(600f, 0.6f)
    hostStack("B")
    assertTrue(system.handler.isBackEnabled)
    system.cancel()
    assertFalse(system.handler.isBackEnabled)
    assertComesHome("B", null)
    system.dispose()
  }

  @Test fun `lo stesso dito del sistema non riprende la pagina dopo l annullo`() {
    for (inferred in listOf(false, true)) {
      restOn("A", "B")
      val system = SystemGesture()
      system.start(10f)
      system.move(600f, 0.6f)
      // Il progresso cala a dito fermo nel punto più lontano: l'host deduce l'annullo prima che il sistema lo dica.
      if (inferred) for (progress in listOf(0.5f, 0.4f, 0.3f)) system.move(600f, progress)
      assertEquals(if (inferred) Phase.Cancelling else Phase.Dragging, state.phase)
      hostStack("C", "B")
      // Il dito c'era ancora, trema, il progresso cala e poi riparte: non deve ricominciare un gesto.
      for (progress in listOf(0.29f, 0.28f, 0.27f, 0.26f)) system.move(600f, progress)
      system.move(700f, 0.7f)
      system.move(800f, 0.8f)
      assertEquals("dedotto: $inferred", Phase.Cancelling, state.phase)
      system.complete()
      assertComesHome("B", "C")
      assertEquals(0, closedTheApp)
      system.dispose()
    }
  }

  @Test fun `il gesto di sistema continua se cambia solo quello che sta piu in basso`() {
    restOn("A", "B", "C")
    val system = SystemGesture()
    system.start(10f)
    system.move(400f, 0.4f)
    hostStack("X", "B", "C")
    system.move(600f, 0.6f)
    assertEquals(600f, state.travelPx, 0.01f)
    system.complete()
    assertEquals(1, backs)
    assertEquals(0, closedTheApp)
    system.dispose()
  }

  @Test fun `un gesto di sistema che l host non ha potuto prendere non chiude l app`() {
    restOn("A", "B", "C")
    hostStack("A", "B")
    assertEquals(Phase.Popping, state.phase)
    val system = SystemGesture()
    system.start(10f)
    hostStack("B")
    assertTrue(system.handler.isBackEnabled)
    system.complete()
    assertEquals(0, closedTheApp)
    assertEquals(0, backs)
    system.dispose()
  }

  @Test fun `un gesto di sistema cominciato durante un uscita non chiude la pagina aperta dopo`() {
    for (after in listOf(listOf("B", "D"), listOf("A", "B", "D"), listOf("A", "D"))) {
      restOn("A", "B", "C")
      hostStack("A", "B")
      assertEquals(Phase.Popping, state.phase)
      val system = SystemGesture()
      system.start(10f)
      system.move(300f, 0.3f)
      hostStack(*after.toTypedArray())
      system.complete()
      assertEquals("$after", 0, backs)
      assertEquals(0, closedTheApp)
      // Finito quel gesto, l'indietro che viene dopo è di nuovo della pagina davanti.
      system.complete()
      assertEquals("$after", 1, backs)
      system.dispose()
    }
  }

  @Test fun `due indietro di fila tolgono due pagine come sempre`() {
    // Il secondo comincia mentre la prima pagina esce, e l'app può averla tolta un momento dopo.
    for (late in listOf(false, true)) {
      restOn("A", "B", "C")
      val system = SystemGesture()
      system.start(10f)
      system.move(600f, 0.6f)
      system.complete()
      assertEquals(1, backs)
      if (!late) hostStack("A", "B")
      system.start(10f)
      system.move(300f, 0.3f)
      if (late) hostStack("A", "B")
      system.complete()
      assertEquals("tolta tardi: $late", 2, backs)
      system.dispose()
    }
  }

  @Test fun `annullato e posato lo stesso dito non riprende altre pagine`() {
    for (reduced in listOf(true, false)) {
      for ((before, after) in listOf(
        listOf("A", "B") to listOf("C", "B"),
        listOf("A", "B") to listOf("A", "B", "D"),
        listOf("Z", "A", "B") to listOf("Z", "A"),
      )) {
        state.reducedMotion = reduced
        restOn(*before.toTypedArray())
        val system = SystemGesture()
        system.start(10f)
        system.move(600f, 0.6f)
        for (progress in listOf(0.5f, 0.4f, 0.3f)) system.move(600f, progress)
        toRest()
        assertEquals("annullo dedotto e posato", Phase.Idle, state.phase)
        hostStack(*after.toTypedArray())
        state.pendingPlacement?.let(state::pagePlaced)
        toRest()
        system.move(700f, 0.7f)
        system.move(800f, 0.8f)
        assertFalse("$before poi $after, ridotto $reduced", state.isInteractive)
        system.complete()
        assertEquals("$before poi $after, ridotto $reduced", 0, backs)
        assertEquals(after.last(), state.upper)
        assertEquals(0, closedTheApp)
        system.dispose()
      }
    }
  }

  // --- In verticale --------------------------------------------------------------------------------

  private fun pull(vararg pages: Any, travel: Float = 900f): Int {
    state.dismissOf = { FluidPageDismiss.Down }
    restOn(*pages)
    val token = checkNotNull(state.beginVertical(null))
    state.moveVertical(token, travel, 800f)
    assertEquals(travel, state.travelPx, 0.01f)
    return token
  }

  @Test fun `la chiusura verticale si annulla col dito giu`() {
    for (stack in listOf(listOf("B"), listOf("C", "B"))) {
      val token = pull("A", "B")
      state.onStack(stack)
      assertEquals(Phase.VerticalSettling, state.phase)
      assertEquals("nessun salto", 900f, state.travelPx, 0.01f)
      state.moveVertical(token, 500f, 4000f)
      assertEquals(900f, state.travelPx, 0.01f)
      state.releaseVertical(token, 9000f)
      state.releaseVertical(token, 9000f, decision = true)
      assertComesHome("B", stack.getOrNull(stack.size - 2))
    }
  }

  @Test fun `la chiusura verticale si annulla anche dopo il rilascio finche l app non lo sa`() {
    val token = pull("A", "B")
    state.releaseVertical(token, 2000f)
    repeat(3) { frame() }
    assertEquals("in verticale onBack parte a corsa finita", 0, backs)
    val at = state.travelPx
    state.onStack(listOf("B"))
    assertEquals(at, state.travelPx, 0f)
    toRest()
    assertEquals("B", state.upper)
    assertEquals(0, backs)
    assertEquals(1, settled)
  }

  @Test fun `una pila riordinata durante la chiusura verticale non chiama l app`() {
    for (released in listOf(false, true)) {
      val token = pull("A", "B")
      if (released) state.releaseVertical(token, 2000f)
      state.onStack(listOf("B", "A"))
      state.releaseVertical(token, 9000f)
      assertLeaves("A", calls = 0)
    }
  }

  @Test fun `una chiusura verticale rilasciata vale anche se la voce viene ricreata`() {
    state.keyOf = { page -> (page as Entry).id }
    val a = Entry("a")
    val token = pull(a, Entry("b"))
    state.releaseVertical(token, 2000f)
    repeat(3) { frame() }
    state.onStack(listOf(a, Entry("b")))
    state.onBack = {
      backs++
      state.onStack(listOf(a))
    }
    assertLeaves(a, calls = 1)
  }

  @Test fun `la chiusura verticale continua se cambia piu in basso`() {
    val token = pull("A", "B", "C")
    state.onStack(listOf("B", "C"))
    assertTrue(state.isDragging(token))
    state.releaseVertical(token, 2000f)
    state.onStack(listOf("X", "B", "C"))
    state.onBack = {
      backs++
      state.onStack(listOf("X", "B"))
    }
    toRest()
    assertEquals(1, backs)
    assertEquals("B", state.upper)
  }

  @Test fun `dopo l annullo verticale la radice non si riprende per chiuderla`() {
    pull("A", "B")
    state.onStack(listOf("B"))
    repeat(2) { frame() }
    assertFalse(state.canRetakeVertical)
    assertFalse(state.canDismissDown)
    assertNull(state.beginVertical(null))
    assertComesHome("B", null)
  }

  @Test fun `un apertura col dito rimasta senza pagina sotto finisce di aprirsi`() {
    style = FluidPageTransition.Expand
    restOn("A")
    val token = checkNotNull(state.beginVertical { state.onStack(listOf("A", "B")) })
    state.moveVertical(token, -300f, -200f)
    assertEquals(Phase.Dragging, state.phase)
    state.onStack(listOf("B"))
    // Un'apertura lasciata presto si chiude, e chiudersi vuol dire togliere la pagina.
    state.releaseVertical(token, 3000f)
    assertComesHome("B", null)
  }
}
