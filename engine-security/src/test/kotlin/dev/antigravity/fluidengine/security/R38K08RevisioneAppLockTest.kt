package dev.antigravity.fluidengine.security

import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultCipherOp
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultKeystore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · K-08 · Dalla revisione indipendente del pacchetto 11 (rilievo 1, rossa su `e5250bc8`), tenuta fra le prove.
 *
 * Il blocco dell'app acceso, un processo che parte prima del primo sblocco (Direct Boot, per esempio perché l'app ha un
 * servizio di tastiera `directBootAware` e crea `FluidAppLock` nell'`Application`). La cassaforte risponde
 * `VaultException.UserLocked` (qui dal Keystore finto: sulla strada vera viene da `readRecord`, prima del Keystore, e
 * arriva a `FluidAppLock.load` per la stessa via, `values.getString` → `withKey`). Atteso: il blocco resta coperto e
 * acceso. Con la scelta «UserLocked è un Unavailable(KeystoreError)» dopo otto tentativi (~61,5 s) `load` ripiega sulle
 * impostazioni di serie: blocco spento per tutta la vita del processo, anche dopo lo sblocco.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R38K08RevisioneAppLockTest {
  @get:Rule val tmp = TemporaryFolder()

  private val keystore = MemoryVaultKeystore()
  private val dir by lazy { tmp.newFolder("vault") }

  private fun TestScope.lock(storage: VaultKeystore = keystore): FluidAppLock {
    val vault = FluidVault.create(
      dir = dir,
      keystore = storage,
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      io = StandardTestDispatcher(testScheduler),
    )
    return FluidAppLock(
      section = vault.section("fluid-lock-app", VaultAccess.Device()),
      vault = null,
      clock = { 1_000_000L },
      scope = backgroundScope,
      pinIterations = 1_000,
      lockVaultOnLock = false,
      wallClock = { 1_800_000_000_000L },
    ).also { runCurrent() }
  }

  @Test fun `prima del primo sblocco il blocco acceso resta acceso e coperto`() = runTest {
    lock().setEnabled(true)
    var userUnlocked = false
    val directBoot = object : VaultKeystore by keystore {
      override fun aesDecrypt(alias: String, iv: ByteArray): VaultCipherOp {
        if (!userUnlocked) throw VaultException.UserLocked()
        return keystore.aesDecrypt(alias, iv)
      }
    }
    val cold = lock(directBoot)
    assertEquals(FluidAppLockState.Loading, cold.state.value)

    // Il telefono resta sulla schermata di blocco per due minuti dopo l'accensione.
    advanceTimeBy(120_000)
    runCurrent()
    val during = cold.state.value
    val enabledDuring = cold.settings.value.enabled

    // Il primo sblocco: la cassaforte risponde di nuovo.
    userUnlocked = true
    advanceTimeBy(120_000)
    runCurrent()

    assertTrue(
      "da bloccato: stato $during, enabled=$enabledDuring; dopo lo sblocco: stato ${cold.state.value}, " +
        "enabled=${cold.settings.value.enabled}",
      cold.settings.value.enabled && cold.state.value == FluidAppLockState.Locked,
    )
  }
}
