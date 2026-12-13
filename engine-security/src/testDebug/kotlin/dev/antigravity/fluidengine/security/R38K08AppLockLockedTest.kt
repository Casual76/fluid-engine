package dev.antigravity.fluidengine.security

import android.app.Application
import android.os.UserManager
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultLabels
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowUserManager

/** `ShadowUserManager` che conta le domande «il telefono è sbloccato?»: ognuna è un tentativo della cassaforte. */
@Implements(UserManager::class)
class R38K08CountingUserManager : ShadowUserManager() {
  @Implementation
  override fun isUserUnlocked(): Boolean {
    asked.incrementAndGet()
    return super.isUserUnlocked()
  }

  companion object {
    val asked = AtomicInteger()
  }
}

/**
 * R38 · K-08 · Il blocco dell'app su un telefono acceso e **non ancora sbloccato**: la cassaforte risponde
 * `VaultException.UserLocked`, che non è un guasto del Keystore. Il blocco non lo conta, non ripiega mai su «spento»,
 * l'app resta coperta, e dopo lo sblocco legge le impostazioni e chiede il PIN. La memoria normale è nascosta a mano come
 * fa Android (la cartella sparisce e al suo posto c'è un file). Solo dati sintetici.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [R38K08CountingUserManager::class])
class R38K08AppLockLockedTest {
  @get:Rule val tmp = TemporaryFolder()

  private val app: Application get() = RuntimeEnvironment.getApplication()
  private val users get() = shadowOf(app.getSystemService(UserManager::class.java))
  private val keystore = MemoryVaultKeystore()
  private lateinit var ce: File
  private lateinit var sealedAway: File

  @Before fun setUp() {
    ce = tmp.newFolder("ce")
    sealedAway = File(tmp.root, "ce-sigillata")
    users.setUserUnlocked(true)
  }

  private fun restartLocked() {
    users.setUserUnlocked(false)
    assertTrue(ce.renameTo(sealedAway))
    ce.writeText("")
  }

  private fun firstUnlock() {
    assertTrue(ce.delete())
    assertTrue(sealedAway.renameTo(ce))
    users.setUserUnlocked(true)
  }

  /** Un blocco nuovo sulla stessa cartella e lo stesso Keystore: un processo nuovo. */
  private fun TestScope.lock(): FluidAppLock {
    val vault = FluidVault.create(
      dir = File(ce, "fluid-vault/default"),
      keystore = keystore,
      labels = VaultLabels(),
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      io = StandardTestDispatcher(testScheduler),
      context = app,
    )
    return FluidAppLock(
      section = vault.section("fluid-lock-app", VaultAccess.Device()),
      vault = null,
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      pinIterations = 1_000,
      lockVaultOnLock = false,
      wallClock = { 1_800_000_000_000L + testScheduler.currentTime },
    ).also { runCurrent() }
  }

  @Test fun `da bloccato il blocco resta chiuso senza ripiego, e dopo lo sblocco chiede il PIN`() = runTest {
    val first = lock()
    first.setPin("2580".toCharArray())
    first.setEnabled(true)

    restartLocked()
    R38K08CountingUserManager.asked.set(0)
    val cold = lock()
    // Dieci minuti da bloccato: col ritmo dei guasti del Keystore l'ottavo tentativo cadeva a 61,5 s.
    advanceTimeBy(10 * 60_000L)
    runCurrent()
    assertTrue("almeno 8 tentativi: ${R38K08CountingUserManager.asked.get()}", R38K08CountingUserManager.asked.get() >= 8)
    assertEquals("l'app resta coperta, mai aperta", FluidAppLockState.Loading, cold.state.value)
    cold.onAppHidden()
    cold.onAppShown()
    assertEquals(FluidAppLockState.Loading, cold.state.value)

    firstUnlock()
    advanceTimeBy(2_000)
    runCurrent()
    assertEquals("dopo lo sblocco le impostazioni si leggono e il blocco è chiuso", FluidAppLockState.Locked, cold.state.value)
    assertTrue(cold.settings.value.enabled)
    assertTrue(cold.settings.value.hasPin)
    assertTrue(cold.checkPin("0000".toCharArray()) is FluidPinCheck.Wrong)
    assertEquals(FluidAppLockState.Locked, cold.state.value)
    assertEquals(FluidPinCheck.Correct, cold.checkPin("2580".toCharArray()))
    assertEquals(FluidAppLockState.Unlocked, cold.state.value)
  }

  @Test fun `un blocco spento resta coperto finche' da bloccato non si sa, poi si apre`() = runTest {
    lock().setEnabled(false)
    restartLocked()
    val cold = lock()
    advanceTimeBy(5 * 60_000L)
    runCurrent()
    assertEquals("nel dubbio chiuso", FluidAppLockState.Loading, cold.state.value)
    firstUnlock()
    advanceTimeBy(2_000)
    runCurrent()
    assertEquals(FluidAppLockState.Unlocked, cold.state.value)
    assertFalse(cold.settings.value.enabled)
  }
}
