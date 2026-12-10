package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.host.custody.DoorSecret
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.server.AccountServerException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R37 · ST-10 · Il «Ricomincia» (`CustodyService.reset`) che il server rifiuta **per sempre** non lascia più il lavoro in
 * sospeso: un 4xx definitivo (per esempio `409 epoch_changed`, quando un altro dispositivo ruota la chiave nello stesso
 * momento, o `409 no_recovery_code`) chiude il sospeso, e `createRecoveryCode` e `startEncryption` non sono più
 * bloccate. Restano com'erano, col sospeso intatto e lo stesso corpo con la stessa chiave d'idempotenza alla ripresa, gli
 * errori che passano: `reauth_required`, `202 waiting`, `401`, `429`, i 5xx e un 409 che non dice di essere definitivo.
 */
class CustodyResetPendingR37Test {
  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  private val resetKey = "POST /v1/keys/reset"

  private fun doors() = listOf(DoorSecret.prf("credential", PampaCrypto.random(32), synced = true))

  /** Un telefono con la cifratura partita e il codice di recupero già scritto. */
  private fun started(): R2Phone = runBlocking {
    R2Phone(tmp, servers).also { p ->
      p.signIn()
      p.custody.startEncryption(RecoveryCode.generate())
      p.custody.recoveryCodeSeen()
    }
  }

  /** Il prossimo `POST /v1/keys/reset` riceve questa risposta d'errore e il server non fa niente. */
  private fun R2Phone.refuseReset(status: Int, code: String, reason: String? = null) {
    if (reason == null) fake.refuseOnce[resetKey] = status to code else fake.refuseOnceWithReason[resetKey] = Triple(status, code, reason)
  }

  private fun label(status: Int, code: String, reason: String?) = "$status $code${reason?.let { "/$it" }.orEmpty()}"

  @Test
  fun `409 epoch_changed - un altro dispositivo ruota la chiave mentre il Ricomincia aspetta - il sospeso si libera`() = runBlocking {
    val p = started()
    val doors = doors()
    // Il primo invio non arriva (503): il lavoro resta salvato, pronto a ripartire.
    p.refuseReset(503, "unavailable")
    assertTrue(runCatching { p.custody.reset(doors) }.exceptionOrNull() is AccountServerException)
    assertNotNull(p.keyring.loadPending())
    // Nel frattempo un altro dispositivo ruota la chiave: l'epoca 2 del Ricomincia non è più «la prossima».
    p.custody.rotate()
    val e = runCatching { p.custody.reset(doors) }.exceptionOrNull()
    assertTrue("era $e", e is AccountServerException && e.status == 409 && e.reason == "epoch_changed")
    assertNull("il 409 è definitivo: il sospeso se ne va", p.keyring.loadPending())
    assertNull(p.custody.pendingRecoveryCode())
    // Il resto della custodia non è più bloccato...
    val code = p.custody.createRecoveryCode()
    assertEquals(code, p.custody.pendingRecoveryCode())
    p.custody.recoveryCodeSeen()
    // ...e un Ricomincia nuovo parte da capo, sull'epoca di adesso.
    assertEquals(3, p.custody.reset(doors).current)
    assertNull(p.keyring.loadPending())
  }

  @Test
  fun `409 epoch_changed - startEncryption non e' piu' bloccata dal ripristino chiuso`() = runBlocking {
    val p = started()
    p.refuseReset(409, "conflict", "epoch_changed")
    assertTrue(runCatching { p.custody.reset(doors()) }.exceptionOrNull() is AccountServerException)
    assertNull(p.keyring.loadPending())
    // La cifratura è già partita: `startEncryption` non muore più sul «c'è un ripristino delle chiavi da completare».
    val e = runCatching { p.custody.startEncryption(RecoveryCode.generate()) }.exceptionOrNull()
    assertTrue("era $e", e !is IllegalStateException || e.message?.contains("ripristino") != true)
  }

  @Test
  fun `i 4xx definitivi liberano il sospeso e l'errore esce lo stesso`() = runBlocking {
    val cases = listOf(
      Triple(409, "conflict", "no_recovery_code"),
      Triple(409, "conflict", "epoch_changed"),
      Triple(409, "conflict", "seals_mismatch"),
      Triple(400, "bad_request", null),
      Triple(403, "forbidden", null),
      Triple(404, "not_found", null),
      Triple(410, "gone", null),
      Triple(413, "too_large", null),
    )
    for ((status, code, reason) in cases) {
      val p = started()
      p.refuseReset(status, code, reason)
      val e = runCatching { p.custody.reset(doors()) }.exceptionOrNull()
      assertTrue("${label(status, code, reason)}: era $e", e is AccountServerException && e.status == status && e.code == code && e.reason == reason)
      assertNull("${label(status, code, reason)}: il sospeso se ne va", p.keyring.loadPending())
      // E la custodia di prima è intatta: il Ricomincia rifiutato non ha cambiato niente.
      assertEquals(1, p.keyring.loadCustody()!!.current)
    }
  }

  @Test
  fun `gli errori che passano lasciano il sospeso, e la ripresa rimanda lo stesso corpo con la stessa chiave`() = runBlocking {
    val cases = listOf(
      Triple(401, "unauthorized", null),
      Triple(403, "reauth_required", null),
      Triple(429, "rate_limited", null),
      Triple(202, "waiting", null),
      Triple(426, "store_outdated", null),
      Triple(500, "internal", null),
      Triple(503, "unavailable", null),
      // Un 409 che non dice di essere definitivo (per esempio «c'è già un'azione in attesa») resta com'era.
      Triple(409, "conflict", null),
      Triple(409, "conflict", "pending_action"),
    )
    for ((status, code, reason) in cases) {
      val name = label(status, code, reason)
      val p = started()
      val doors = doors()
      p.refuseReset(status, code, reason)
      val e = runCatching { p.custody.reset(doors) }.exceptionOrNull()
      assertTrue("$name: era $e", e is AccountServerException && e.status == status)
      val pending = checkNotNull(p.keyring.loadPending()) { "$name: il sospeso non doveva andare" }.requests.single()
      assertEquals("/v1/keys/reset", pending.path)
      // Finché c'è, blocca il resto, come prima.
      assertTrue("$name", runCatching { p.custody.createRecoveryCode() }.exceptionOrNull() is IllegalStateException)
      assertNotNull("$name: la createRecoveryCode rifiutata non toglie il sospeso", p.keyring.loadPending())
      // La ripresa è lo stesso lavoro: stesso corpo, stessa chiave d'idempotenza.
      assertEquals("$name", 2, p.service().reset(doors).current)
      assertNull("$name", p.keyring.loadPending())
      val sent = p.fake.recorded.filter { it.path == "/v1/keys/reset" }
      assertEquals("$name: rifiutato e poi ripreso", 2, sent.size)
      assertTrue("$name", sent.all { pending.idempotencyKey in it.headers && it.body == pending.body.toString() })
    }
  }
}
