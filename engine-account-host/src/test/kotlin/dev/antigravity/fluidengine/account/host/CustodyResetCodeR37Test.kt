package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.host.custody.DoorSecret
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.server.AccountServerException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R37 · ST-11 · Il codice di recupero nel «Ricomincia». Lo Store passa a `CustodyService.reset(doors, code)` il codice
 * che ha messo fra le porte: il lavoro in sospeso lo tiene con la richiesta, e `pendingRecoveryCode()` lo ridà dopo
 * un'attesa di sicurezza (`202 waiting`) o un riavvio, **senza** un secondo `createRecoveryCode()`. La firma di prima,
 * `reset(doors)`, resta, e funziona come prima.
 */
class CustodyResetCodeR37Test {
  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  private val resetKey = "POST /v1/keys/reset"

  /** Un telefono con la cifratura partita e il codice di recupero già scritto. */
  private fun started(): R2Phone = runBlocking {
    R2Phone(tmp, servers).also { p ->
      p.signIn()
      p.custody.startEncryption(RecoveryCode.generate())
      p.custody.recoveryCodeSeen()
    }
  }

  @Test
  fun `dopo l'attesa di sicurezza il codice del Ricomincia e' ancora li, anche dopo un riavvio, senza un secondo createRecoveryCode`() = runBlocking {
    val p = started()
    val code = RecoveryCode.generate()
    val doors = listOf(DoorSecret.recovery(code))
    p.fake.refuseOnce[resetKey] = 202 to "waiting"
    val e = runCatching { p.custody.reset(doors, code) }.exceptionOrNull()
    assertTrue("era $e", e is AccountServerException && e.isWaiting)
    assertEquals(code, p.custody.pendingRecoveryCode())
    // Lo Store riavviato: un servizio nuovo sugli stessi file ritrova lo stesso codice.
    val again = p.service()
    assertEquals(code, again.pendingRecoveryCode())
    // Il Ricomincia a metà blocca ancora il resto: il codice non si ottiene con un altro createRecoveryCode.
    assertTrue(runCatching { again.createRecoveryCode() }.exceptionOrNull() is IllegalStateException)
    assertTrue(runCatching { again.startEncryption(RecoveryCode.generate()) }.exceptionOrNull() is IllegalStateException)
    assertEquals(code, again.pendingRecoveryCode())
    // La ripresa, anche con la firma di prima, è lo stesso lavoro, e il codice apre la chiave nuova.
    assertEquals(2, again.reset(doors).current)
    assertNull(again.pendingRecoveryCode())
    assertNull(p.keyring.loadPending())
    assertArrayEquals(p.keyring.loadCustody()!!.cd(2), p.opens(code).cd(2))
    // Al server è arrivata la porta del codice, mai il codice.
    val wire = p.fake.recorded.filter { it.path == "/v1/keys/reset" }.map { it.body }
    assertTrue(wire.isNotEmpty() && wire.none { code.display in it || code.auth in it })
  }

  @Test
  fun `il Ricomincia riuscito al primo colpo non lascia il codice in sospeso`() = runBlocking {
    val p = started()
    val code = RecoveryCode.generate()
    assertEquals(2, p.custody.reset(listOf(DoorSecret.recovery(code)), code).current)
    assertNull(p.custody.pendingRecoveryCode())
    assertNull(p.keyring.loadPending())
  }

  @Test
  fun `con la firma di prima il sospeso del Ricomincia non porta nessun codice`() = runBlocking {
    val p = started()
    p.fake.refuseOnce[resetKey] = 202 to "waiting"
    val doors = listOf(DoorSecret.prf("credential", PampaCrypto.random(32), synced = true))
    assertTrue(runCatching { p.custody.reset(doors) }.exceptionOrNull().let { it is AccountServerException && it.isWaiting })
    assertNull(p.custody.pendingRecoveryCode())
    assertNull(p.keyring.loadPending()!!.code)
    assertEquals(2, p.custody.reset(doors).current)
  }

  @Test
  fun `alla ripresa vale il codice salvato, non quello di adesso`() = runBlocking {
    val p = started()
    val code = RecoveryCode.generate()
    val doors = listOf(DoorSecret.recovery(code))
    p.fake.refuseOnce[resetKey] = 202 to "waiting"
    assertTrue(runCatching { p.custody.reset(doors, code) }.isFailure)
    // Un altro codice alla ripresa non cambia il lavoro già salvato (le sue porte sono quelle di prima).
    val other = RecoveryCode.generate()
    val resumed = p.service()
    assertEquals(2, resumed.reset(doors, other).current)
    assertNotEquals(other, code)
    assertArrayEquals(p.keyring.loadCustody()!!.cd(2), p.opens(code).cd(2))
    assertNull(p.keyring.loadPending())
  }

  @Test
  fun `un codice che non e' di nessuna porta non parte e non si salva`() = runBlocking {
    val p = started()
    val doors = listOf(DoorSecret.prf("credential", PampaCrypto.random(32), synced = true))
    val e = runCatching { p.custody.reset(doors, RecoveryCode.generate()) }.exceptionOrNull()
    assertTrue("era $e", e is IllegalArgumentException)
    assertNull(p.keyring.loadPending())
    assertTrue(p.fake.recorded.none { it.path == "/v1/keys/reset" })
    assertEquals(1, p.keyring.loadCustody()!!.current)
    // E col codice giusto, subito dopo, il Ricomincia parte.
    val code = RecoveryCode.generate()
    assertEquals(2, p.custody.reset(listOf(DoorSecret.recovery(code)), code).current)
  }

  @Test
  fun `il codice nel Ricomincia non cambia i 4xx definitivi - chiudono il sospeso, e con lui il codice`() = runBlocking {
    val p = started()
    val code = RecoveryCode.generate()
    p.fake.refuseOnceWithReason[resetKey] = Triple(409, "conflict", "epoch_changed")
    val e = runCatching { p.custody.reset(listOf(DoorSecret.recovery(code)), code) }.exceptionOrNull()
    assertTrue("era $e", e is AccountServerException && e.reason == "epoch_changed")
    assertNull(p.custody.pendingRecoveryCode())
    assertNull(p.keyring.loadPending())
    assertFalse(p.custody.pendingRecoveryCode() == code)
  }

  @Test
  fun `le firme di prima restano visibili al bytecode e quella nuova e' un'aggiunta`() {
    val shapes = CustodyService::class.java.methods.filter { it.name == "reset" }.map { it.parameterTypes.map { t -> t.simpleName } }
    assertTrue(shapes.toString(), listOf("List", "Continuation") in shapes)
    assertTrue(shapes.toString(), listOf("List", "RecoveryCode", "Continuation") in shapes)
  }
}
