package dev.antigravity.fluidengine.security

import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · M-159 (Pampa Mail F6.6 C5 · ALTA sicurezza): `onAppHidden()` prima salvava solo `hiddenAt` senza bloccare né
 * avviare un timer, lasciando `state.value == Unlocked` finché il processo viveva in background. Qui si verificano
 * blocco immediato (`Duration.ZERO`), timer cancellabile (`timeout > 0`), `allowLeaving(within)` valido e scaduto
 * senza consumo prematuro, `isLockedNow()` deterministico anche a timer congelati (Doze), rientro anticipato e
 * cancellazione pulita del timer su `close()` / `unlock()` / `onAppShown()`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R38M159AppLockBackgroundTest {
  @get:Rule val tmp = TemporaryFolder()

  private val keystore = MemoryVaultKeystore()
  private val dir by lazy { tmp.newFolder("vault") }
  private lateinit var vault: FluidVault

  private fun TestScope.createLock(
    clock: () -> Long = { testScheduler.currentTime },
    lockScope: CoroutineScope = backgroundScope,
  ): FluidAppLock {
    vault = FluidVault.create(
      dir = dir,
      keystore = keystore,
      clock = clock,
      scope = backgroundScope,
      io = StandardTestDispatcher(testScheduler),
    )
    return FluidAppLock.forTests(
      section = vault.section("fluid-lock-app", VaultAccess.Device()),
      clock = clock,
      scope = lockScope,
      vault = vault,
    ).also { runCurrent() }
  }

  @Test fun `con timeout Subito onAppHidden blocca subito in background e chiude la cassaforte`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(Duration.ZERO)
    val notes = vault.section("note")
    notes.values.putString("k", "segreto")
    assertTrue(notes.isOpen)
    assertFalse(lock.isLockedNow())

    lock.onAppHidden()
    assertEquals("M-159: con Subito deve bloccarsi subito in background", FluidAppLockState.Locked, lock.state.value)
    assertTrue(lock.isLockedNow())
    assertFalse("la cassaforte deve chiudersi subito in background", notes.isOpen)
    assertEquals(1, lock.lockCount)

    // Al rientro successivo non incrementa una seconda volta lockCount.
    lock.onAppShown()
    assertEquals(FluidAppLockState.Locked, lock.state.value)
    assertEquals(1, lock.lockCount)
  }

  @Test fun `con timeout maggiore di zero il timer blocca in background allo scadere`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(5.minutes)

    lock.onAppHidden()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
    assertFalse(lock.isLockedNow())

    advanceTimeBy(5.minutes.inWholeMilliseconds - 1L)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
    assertFalse(lock.isLockedNow())

    advanceTimeBy(1L)
    runCurrent()
    assertEquals("M-159: allo scadere del timeout deve bloccarsi in background", FluidAppLockState.Locked, lock.state.value)
    assertTrue(lock.isLockedNow())
    assertEquals(1, lock.lockCount)
  }

  @Test fun `rientro prima della scadenza annulla il timer e non blocca mai dopo`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(5.minutes)

    lock.onAppHidden()
    advanceTimeBy(4.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    lock.onAppShown()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Anche molto tempo dopo il rientro, il vecchio timer è stato annullato e non deve bloccare l'app aperta.
    advanceTimeBy(10.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
    assertFalse(lock.isLockedNow())
    assertEquals(0, lock.lockCount)
  }

  @Test fun `allowLeaving valido protegge in background senza essere consumato da isLockedNow e blocca alla scadenza`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(Duration.ZERO)
    lock.allowLeaving(within = 1.minutes)

    lock.onAppHidden()
    assertEquals("allowLeaving valido impedisce il blocco immediato", FluidAppLockState.Unlocked, lock.state.value)
    assertFalse("isLockedNow dentro la finestra di allowLeaving torna false", lock.isLockedNow())

    // Chiamate ripetute a isLockedNow() durante allowLeaving NON devono consumare leaveUntil prematuramente.
    advanceTimeBy(30_000L)
    runCurrent()
    assertFalse(lock.isLockedNow())
    assertFalse(lock.isLockedNow())
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Al limite esatto (now == leaveUntil) il permesso è ancora valido.
    advanceTimeBy(30_000L)
    runCurrent()
    assertFalse(lock.isLockedNow())
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // 1 ms dopo la scadenza di allowLeaving il timer blocca automaticamente in background.
    advanceTimeBy(1L)
    runCurrent()
    assertEquals("alla scadenza di allowLeaving deve bloccarsi in background", FluidAppLockState.Locked, lock.state.value)
    assertTrue(lock.isLockedNow())
    assertEquals(1, lock.lockCount)
  }

  @Test fun `allowLeaving valido non consumato da isLockedNow consente ancora il rientro senza blocco`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(Duration.ZERO)
    lock.allowLeaving(within = 2.minutes)

    lock.onAppHidden()
    advanceTimeBy(60_000L)
    runCurrent()
    assertFalse(lock.isLockedNow())
    assertFalse(lock.isLockedNow())

    // Rientro entro i 2 minuti: resta sbloccata.
    lock.onAppShown()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
    assertEquals(0, lock.lockCount)

    // Alla scadenza dei 2 minuti (ormai rientrata) il timer è stato annullato.
    advanceTimeBy(5.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
  }

  @Test fun `isLockedNow a timer congelato tipo Doze blocca deterministicamente appena il clock supera il timeout`() = runTest {
    var frozenClock = 1_000L
    val lock = createLock(clock = { frozenClock })
    lock.setEnabled(true)
    lock.setTimeout(5.minutes)
    val secret = vault.section("segreti")
    secret.values.putString("token", "abc")
    assertTrue(secret.isOpen)

    lock.onAppHidden()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Simula Doze: il clock avanza ma il testScheduler (i timer di coroutine) resta completamente congelato!
    frozenClock += 5.minutes.inWholeMilliseconds - 1L
    assertFalse(lock.isLockedNow())
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    frozenClock += 1L
    assertTrue("M-159: isLockedNow() deve bloccare anche con timer congelati (Doze)", lock.isLockedNow())
    assertEquals(FluidAppLockState.Locked, lock.state.value)
    assertFalse("isLockedNow() deve chiudere la cassaforte quando blocca", secret.isOpen)
    assertEquals(1, lock.lockCount)

    // Se poi i timer si scongelano, il job è già stato cancellato e non blocca una seconda volta.
    advanceTimeBy(10.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(1, lock.lockCount)
  }

  @Test fun `close cancella il timer in background senza leak ne' blocchi tardivi`() = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    val ownJob = SupervisorJob()
    val ownScope = CoroutineScope(ownJob + dispatcher)
    val lock = createLock(lockScope = ownScope)
    lock.setEnabled(true)
    lock.setTimeout(1.minutes)

    lock.onAppHidden()
    assertTrue("deve esserci il timer attivo su ownScope", ownJob.children.any { it.isActive })

    lock.close()
    advanceTimeBy(5.minutes.inWholeMilliseconds)
    runCurrent()
    assertFalse("dopo close() nessun job deve restare attivo", ownJob.isActive)
    assertEquals("dopo close() il timer annullato non deve bloccare", FluidAppLockState.Unlocked, lock.state.value)
    assertEquals(0, lock.lockCount)
  }

  @Test fun `nuova onAppHidden e unlock annullano il timer precedente`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(1.minutes)

    lock.onAppHidden()
    advanceTimeBy(40_000L)
    runCurrent()
    // Seconda onAppHidden sposta la scadenza di 1 minuto da adesso.
    lock.onAppHidden()
    advanceTimeBy(30_000L)
    runCurrent()
    assertEquals("il primo timer deve essere stato sostituito", FluidAppLockState.Unlocked, lock.state.value)

    // unlock() cancella anche il secondo timer.
    lock.unlock()
    advanceTimeBy(5.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
    assertEquals(0, lock.lockCount)
  }

  @Test fun `setTimeout ridotto in background riprogramma il timer e blocca alla nuova scadenza`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(5.minutes)

    lock.onAppHidden()
    advanceTimeBy(30_000L)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Riduce il timeout da 5 minuti a 1 minuto mentre l'app è in background: deve riprogrammare il timer a +30 s.
    lock.setTimeout(1.minutes)
    advanceTimeBy(29_999L)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    advanceTimeBy(1L)
    runCurrent()
    assertEquals("F-3: il timer riprogrammato deve bloccare a 1 minuto", FluidAppLockState.Locked, lock.state.value)
    assertTrue(lock.isLockedNow())
    assertEquals(1, lock.lockCount)
  }

  @Test fun `setTimeout ridotto in background sotto il tempo gia' trascorso blocca subito`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(5.minutes)
    val secret = vault.section("segreti-timeout")
    secret.values.putString("k", "v")
    assertTrue(secret.isOpen)

    lock.onAppHidden()
    advanceTimeBy(2.minutes.inWholeMilliseconds)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Il nuovo timeout (1 min) è già scaduto rispetto ai 2 min in background: blocca immediatamente!
    lock.setTimeout(1.minutes)
    assertEquals("F-3: se il nuovo timeout è già scaduto deve bloccare subito", FluidAppLockState.Locked, lock.state.value)
    assertFalse("deve chiudere subito anche la cassaforte", secret.isOpen)
    assertEquals(1, lock.lockCount)
  }

  @Test fun `unlock dopo onAppHidden con allowLeaving consuma il permesso per l'uscita successiva`() = runTest {
    val lock = createLock()
    lock.setEnabled(true)
    lock.setTimeout(Duration.ZERO)
    lock.allowLeaving(within = 10.minutes)

    lock.onAppHidden()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)

    // Sblocco sintetico prima di onAppShown(): deve comunque azzerare il permesso già speso per l'uscita precedente.
    lock.lock()
    assertEquals(FluidAppLockState.Locked, lock.state.value)
    lock.unlock()
    lock.onAppShown()

    // Alla nuova uscita successiva il vecchio allowLeaving non deve più valere.
    lock.onAppHidden()
    assertEquals("F-3: unlock() deve consumare allowLeaving già speso in background", FluidAppLockState.Locked, lock.state.value)
  }

  @Test fun `isLockedNow torna false durante Loading come documentato`() = runTest {
    val v = FluidVault.create(
      dir = dir,
      keystore = keystore,
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      io = StandardTestDispatcher(testScheduler),
    )
    // Senza runCurrent() load() non ha ancora completato: stato Loading.
    val lock = FluidAppLock.forTests(
      section = v.section("fluid-lock-loading", VaultAccess.Device()),
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      vault = v,
    )
    assertEquals(FluidAppLockState.Loading, lock.state.value)
    assertFalse("durante Loading isLockedNow() torna false", lock.isLockedNow())
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, lock.state.value)
  }
}
