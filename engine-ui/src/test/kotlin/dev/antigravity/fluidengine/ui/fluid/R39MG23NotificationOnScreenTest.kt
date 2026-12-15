package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · MG-23 (MyCloud Gallery) · `FluidNotificationHostState.isOnScreen`: l'app sa se un avviso è a schermo senza tenere
 * uno stato suo che lo copia.
 *
 * «A schermo» vuol dire: una scheda disegnata da un host attivo (quella che `show` conta come presentata), dal primo
 * fotogramma fino a quando comincia a uscire. Non lo è una scheda in coda, né una in scena che nessuno ha ancora visto
 * (finestra senza fuoco), né una che sta uscendo. Si legge da Compose come uno stato: chi lo legge si ricompone quando cambia.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R39MG23NotificationOnScreenTest {

  private fun TestScope.started(active: Boolean = true): FluidNotificationHostState {
    val state = FluidNotificationHostState()
    state.setHostActive(active)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      state.runQueue(recommendedTimeout = { 2_000L }, monotonicTimeMillis = { testScheduler.currentTime })
    }
    return state
  }

  private val notice = FluidNotification(id = "upload", title = "Caricamento", message = "Foto caricate")

  @Test fun daQuandoSiVedeAQuandoCominciaAUscire() = runTest {
    val state = started()
    assertFalse("nessun avviso", state.isOnScreen)
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(notice) }
    runCurrent()
    assertFalse("in scena ma non ancora disegnato", state.isOnScreen)
    state.markPresented(notice.id)
    runCurrent()
    assertTrue("disegnato da un host attivo", state.isOnScreen)
    state.dismissCurrent()
    runCurrent()
    assertFalse("comincia a uscire", state.isOnScreen)
    state.markExitCompleted(notice.id)
    runCurrent()
    assertFalse(state.isOnScreen)
  }

  @Test fun unHostSenzaFuocoNonLoMostra() = runTest {
    val state = started(active = false)
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(notice) }
    runCurrent()
    state.markPresented(notice.id)
    runCurrent()
    assertFalse("la finestra non ha il fuoco: nessuno lo vede", state.isOnScreen)
    state.setHostActive(true)
    state.markPresented(notice.id)
    runCurrent()
    assertTrue(state.isOnScreen)
  }

  @Test fun loStessoIdRipubblicatoParteDaCapo() = runTest {
    val state = started()
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(notice) }
    runCurrent()
    state.markPresented(notice.id)
    state.dismissCurrent()
    runCurrent()
    state.markExitCompleted(notice.id)
    runCurrent()
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(notice) }
    runCurrent()
    assertFalse("di nuovo in scena, ma il nuovo giro non è ancora disegnato", state.isOnScreen)
    state.markPresented(notice.id)
    runCurrent()
    assertTrue(state.isOnScreen)
  }

  @Test fun siOsservaDaCompose() = runTest {
    val state = started()
    val seen = mutableListOf<Boolean>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      snapshotFlow { state.isOnScreen }.distinctUntilChanged().collect { seen += it }
    }
    runCurrent()
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(notice) }
    runCurrent()
    state.markPresented(notice.id)
    Snapshot.sendApplyNotifications()
    runCurrent()
    state.dismissCurrent()
    runCurrent()
    Snapshot.sendApplyNotifications()
    runCurrent()
    assertEquals("chi lo legge in Compose vede ogni cambio", listOf(false, true, false), seen)
  }
}
