package dev.antigravity.fluidengine.account

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.72 (K-09.4) · Il limite degli avvisi `CHANGED` verso lo Store, col tempo finto: una raffica costa una rilettura
 * subito e una alla fine dell'intervallo, coi `what` di tutti; nessun avviso si perde; avvisi distanti passano subito.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountNoticeGateTest {

  @Test fun unaRafficaDiventaDueRilettureENessunoSiPerde() = runTest {
    val gate = AccountNoticeGate(elapsed = { testScheduler.currentTime })
    val served = mutableListOf<Pair<Long, List<String>>>()
    val notices = (1..20).map { i ->
      launch { gate.deliver(listOf(if (i % 2 == 0) "appearance" else "grants")) { served += testScheduler.currentTime to it } }
    }
    notices.joinAll()
    assertEquals(2, served.size)
    assertEquals(2, gate.served)
    // Il primo subito, da solo.
    assertEquals(0L, served[0].first)
    assertEquals(listOf("grants"), served[0].second)
    // Gli altri diciannove insieme, un secondo dopo.
    assertEquals(AccountNoticeGate.MIN_INTERVAL_MILLIS, served[1].first)
    assertEquals(setOf("appearance", "grants"), served[1].second.toSet())
  }

  @Test fun avvisiDistantiPassanoSubito() = runTest {
    val gate = AccountNoticeGate(elapsed = { testScheduler.currentTime })
    val served = mutableListOf<Long>()
    gate.deliver(listOf("state")) { served += testScheduler.currentTime }
    advanceTimeBy(1_500)
    gate.deliver(listOf("places")) { served += testScheduler.currentTime }
    assertEquals(listOf(0L, 1_500L), served)
  }

  @Test fun unAvvisoVicinoAspettaLaFineDellIntervallo() = runTest {
    val gate = AccountNoticeGate(elapsed = { testScheduler.currentTime })
    val served = mutableListOf<Long>()
    gate.deliver(listOf("state")) { served += testScheduler.currentTime }
    advanceTimeBy(300)
    gate.deliver(listOf("appearance")) { served += testScheduler.currentTime }
    assertEquals(listOf(0L, 1_000L), served)
  }

  @Test fun unAvvisoSenzaWhatUnitoAdAltriRileggeLoStato() = runTest {
    val gate = AccountNoticeGate(elapsed = { testScheduler.currentTime })
    val served = mutableListOf<List<String>>()
    gate.deliver(emptyList()) { served += it }
    val later = listOf(
      launch { gate.deliver(emptyList()) { served += it } },
      launch { gate.deliver(listOf("share")) { served += it } },
    )
    later.joinAll()
    // Da solo resta vuoto (rileggi); unito a `share` diventa `share` più `state`.
    assertEquals(listOf(emptyList(), listOf("share", "state")), served)
  }
}
