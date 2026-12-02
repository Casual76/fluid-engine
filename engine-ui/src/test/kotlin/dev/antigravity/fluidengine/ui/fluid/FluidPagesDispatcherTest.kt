package dev.antigravity.fluidengine.ui.fluid

import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.67 (richiesta M-75 di Pampa Mail) in logica pura: il ramo del dispatcher delle pagine ([FluidPagesDispatcherOwner])
 * si spegne quando esce di composizione e si chiude **al giro dopo**, quando i gestori delle sotto-composizioni se ne sono
 * andati; e se uno resta, non fa cadere l'app. Il dispatcher di androidx.navigationevent 1.0.0 nudo cade
 * (`ConcurrentModificationException` in `dispose`): la prima prova lo fissa, per accorgersi quando androidx lo corregge.
 */
class FluidPagesDispatcherTest {

  private object Info : NavigationEventInfo()

  private class Back : NavigationEventHandler<Info>(Info, true) {
    var completed = 0
    override fun onBackCompleted() { completed++ }
  }

  private fun back(dispatcher: NavigationEventDispatcher) {
    val input = DirectNavigationEventInput()
    dispatcher.addInput(input)
    input.backStarted(NavigationEvent(touchX = 0f, touchY = 400f, progress = 0f, swipeEdge = NavigationEvent.EDGE_LEFT,
      frameTimeMillis = 16L))
    input.backCompleted()
    dispatcher.removeInput(input)
  }

  @Test fun `androidx navigationevent 1_0_0 cade chiudendo un dispatcher con due gestori ancora dentro`() {
    val parent = NavigationEventDispatcher()
    val pages = NavigationEventDispatcher(parent)
    pages.addHandler(Back())
    pages.addHandler(Back())
    assertThrows(ConcurrentModificationException::class.java) { pages.dispose() }
  }

  @Test fun `il ramo esce di composizione con due gestori dentro, si spegne e si chiude dopo di loro`() {
    val parent = NavigationEventDispatcher()
    val later = ArrayList<Runnable>()
    val owner = FluidPagesDispatcherOwner(parent) { later += it }
    val a = Back()
    val b = Back()
    owner.navigationEventDispatcher.addHandler(a)
    owner.navigationEventDispatcher.addHandler(b)

    owner.onForgotten()
    assertFalse("spento subito", owner.navigationEventDispatcher.isEnabled)
    assertEquals("la chiusura aspetta il giro dopo", 1, later.size)
    // Il back non arriva più ai gestori del ramo che esce.
    back(parent)
    assertEquals(0, a.completed + b.completed)

    // Le sotto-composizioni si smontano dopo: i loro gestori se ne vanno da soli, poi il ramo si chiude intero.
    a.remove()
    b.remove()
    later.forEach(Runnable::run)
    // Chiuso davvero: un dispatcher chiuso rifiuta un gestore nuovo.
    assertThrows(IllegalStateException::class.java) { owner.navigationEventDispatcher.addHandler(Back()) }
  }

  @Test fun `un gestore che resta non fa cadere la chiusura, e un ramo gia' chiuso dal padre nemmeno`() {
    val parent = NavigationEventDispatcher()
    val later = ArrayList<Runnable>()
    val owner = FluidPagesDispatcherOwner(parent) { later += it }
    owner.navigationEventDispatcher.addHandler(Back())
    owner.navigationEventDispatcher.addHandler(Back())
    owner.onForgotten()
    later.forEach(Runnable::run)

    val parent2 = NavigationEventDispatcher()
    val later2 = ArrayList<Runnable>()
    val owner2 = FluidPagesDispatcherOwner(parent2) { later2 += it }
    parent2.dispose()
    owner2.onAbandoned()
    later2.forEach(Runnable::run)
    assertTrue(later2.isNotEmpty())
  }

  @Test fun `uscire due volte chiude una volta sola`() {
    val later = ArrayList<Runnable>()
    val owner = FluidPagesDispatcherOwner(NavigationEventDispatcher()) { later += it }
    owner.onForgotten()
    owner.onAbandoned()
    assertEquals(1, later.size)
  }
}
