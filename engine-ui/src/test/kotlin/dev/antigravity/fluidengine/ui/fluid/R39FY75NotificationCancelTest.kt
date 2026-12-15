package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · FY-75 (Fluidify, `SessionNotice.kt`) · `FluidNotificationHostState.cancel(id)`.
 *
 * Il caso di Fluidify: «Sessione scaduta» entra in coda dietro un altro avviso, la sessione rientra prima che tocchi a lei,
 * e l'app non vuole il lampo di un avviso già falso. Con `cancel`:
 * - **in coda** la scheda non compare mai: chi la aspettava con `show` riceve `Rejected` (non è stata presentata), chi con
 *   `showForResult` riceve `Dismissed`; lo stesso id si può pubblicare di nuovo, ed è una scheda nuova;
 * - **a schermo** fa come `dismissCurrent()`: esce con l'animazione di sempre, esito `Dismissed`;
 * - **in scena ma non ancora disegnata** (l'host non è attivo, la finestra senza fuoco) non compare: anche questa è «non
 *   ancora comparsa»;
 * - un id che non c'è, o una scheda già in uscita, non cambia niente e risponde `false`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R39FY75NotificationCancelTest {

  private fun TestScope.started(active: Boolean = true): FluidNotificationHostState {
    val state = FluidNotificationHostState()
    state.setHostActive(active)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      state.runQueue(recommendedTimeout = { 60_000L }, monotonicTimeMillis = { testScheduler.currentTime })
    }
    return state
  }

  private val first = FluidNotification(id = "download", title = "Download", message = "Brano scaricato")
  private val expired = FluidNotification(id = "session-expired", title = "Sessione", message = "Sessione scaduta")
  private val third = FluidNotification(id = "sync", title = "Sync", message = "Libreria aggiornata")

  @Test fun inCodaNonCompareMai() = runTest {
    val state = started()
    val shownIds = mutableListOf<String>()
    val firstDelivery = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(first) }
    val expiredDelivery = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(expired) }
    val expiredResult = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.showForResult(expired) }
    val thirdDelivery = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(third) }
    runCurrent()
    assertEquals(first, state.currentNotification)
    state.markPresented(first.id)
    runCurrent()
    assertEquals(FluidNotificationDelivery.Presented, firstDelivery.await())

    // La sessione rientra mentre «Sessione scaduta» aspetta il suo turno.
    assertTrue("una scheda in coda si ritira", state.cancel(expired.id))
    runCurrent()
    assertEquals("chi aspettava la consegna sa che non è stata mostrata", FluidNotificationDelivery.Rejected, expiredDelivery.await())
    assertEquals("chi aspettava l'esito la vede chiusa", FluidNotificationResult.Dismissed, expiredResult.await())
    assertEquals("la scheda a schermo non si tocca", first, state.currentNotification)

    // L'avviso a schermo finisce: dopo viene la terza, mai «Sessione scaduta».
    state.dismissCurrent()
    runCurrent()
    state.presentation.notification?.id?.let(shownIds::add)
    state.markExitCompleted(first.id)
    runCurrent()
    state.presentation.notification?.id?.let(shownIds::add)
    assertEquals(third, state.currentNotification)
    state.markPresented(third.id)
    runCurrent()
    assertEquals(FluidNotificationDelivery.Presented, thirdDelivery.await())
    assertFalse("«Sessione scaduta» non è mai entrata in scena: $shownIds", expired.id in shownIds)
  }

  @Test fun loStessoIdDopoIlRitiroEUnaSchedaNuova() = runTest {
    val state = started()
    backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(first) }
    val old = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(expired) }
    runCurrent()
    state.markPresented(first.id)
    assertTrue(state.cancel(expired.id))
    runCurrent()
    assertEquals(FluidNotificationDelivery.Rejected, old.await())

    // La sessione scade davvero: lo stesso id rientra e non si attacca alla richiesta ritirata.
    val again = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(expired) }
    runCurrent()
    state.dismissCurrent()
    runCurrent()
    state.markExitCompleted(first.id)
    runCurrent()
    assertEquals(expired, state.currentNotification)
    state.markPresented(expired.id)
    runCurrent()
    assertEquals(FluidNotificationDelivery.Presented, again.await())
  }

  @Test fun aSchermoFaComeDismissCurrent() = runTest {
    val state = started()
    val result = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.showForResult(expired) }
    val next = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(third) }
    runCurrent()
    state.markPresented(expired.id)
    runCurrent()
    assertEquals(expired, state.currentNotification)

    assertTrue("la scheda a schermo si chiude", state.cancel(expired.id))
    runCurrent()
    assertEquals(FluidNotificationResult.Dismissed, result.await())
    assertNull("esce come con dismissCurrent", state.currentNotification)
    assertEquals("e l'uscita è quella di sempre: il contenuto resta finché l'animazione non finisce", expired, state.presentation.notification)
    state.markExitCompleted(expired.id)
    runCurrent()
    assertEquals(third, state.currentNotification)
    state.markPresented(third.id)
    runCurrent()
    assertEquals(FluidNotificationDelivery.Presented, next.await())
  }

  @Test fun inScenaMaNonAncoraDisegnataNonCompare() = runTest {
    // La finestra non ha il fuoco: la scheda è la prossima, ma nessuno l'ha ancora vista.
    val state = started(active = false)
    val delivery = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.show(expired) }
    runCurrent()
    assertEquals(expired.id, state.presentation.notification?.id)

    assertTrue(state.cancel(expired.id))
    runCurrent()
    assertEquals("mai presentata", FluidNotificationDelivery.Rejected, delivery.await())
    assertNull(state.currentNotification)

    // La finestra torna attiva: la scheda ritirata non compare per un istante.
    state.setHostActive(true)
    state.markPresented(expired.id)
    state.markExitCompleted(expired.id)
    runCurrent()
    advanceTimeBy(5_000L)
    runCurrent()
    assertNull(state.currentNotification)
  }

  @Test fun unIdCheNonCeNonCambiaNiente() = runTest {
    val state = started()
    assertFalse("coda vuota", state.cancel("nessuna"))
    val result = backgroundScope.async(UnconfinedTestDispatcher(testScheduler)) { state.showForResult(first) }
    runCurrent()
    state.markPresented(first.id)
    runCurrent()
    assertFalse("un altro id", state.cancel("nessuna"))
    assertEquals(first, state.currentNotification)
    state.dismissCurrent()
    runCurrent()
    assertEquals(FluidNotificationResult.Dismissed, result.await())
    assertFalse("già in uscita: niente da ritirare", state.cancel(first.id))
    Snapshot.sendApplyNotifications()
  }
}
