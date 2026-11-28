package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.custody.EpochKind
import dev.antigravity.fluidengine.account.host.custody.FakeKeysServer
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.custody.TransferQr
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.AccountServerException
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import java.io.File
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferDoorR4Test {
  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  private inner class Phone(keys: FakeKeysServer) {
    val fake = FakeAccountHttp(keys)
    private val web = MockWebServer().apply { dispatcher = fake; start(); servers += this }
    private val base = web.url("/").toString().trimEnd('/')
    private val client = AccountServerClient(base, "1.10.0")
    private val vault = MemoryCustodyVault()
    private val dir = tmp.newFolder()
    val keyring = CustodyKeyring(vault, File(dir, "chiavi"))
    private val deviceKey = SoftwareDeviceKey()
    private val session = AccountSession(client, base, SessionStore(vault, File(dir, "sessione")), deviceKey, TokenCache({ 0L }), keyring, AppPolicy())
    val doorId = "device:${fake.deviceId}"

    init { session.adopt(fake.login(deviceKey.publicJwk), "Alessio", "com.pampa.store") }

    fun service(ring: CustodyKeyring = keyring) = CustodyService(
      client, session, ring, AppPolicy(), { fake.accountId }, deviceId = { fake.deviceId },
    )

    fun reopenedKeyring() = CustodyKeyring(vault, File(dir, "chiavi"))
  }

  @Test fun `il QR riesce anche se la porta richiede una nuova prova forte`() = pickupWithDeferredDoor(403, "reauth_required")

  @Test fun `il QR riesce anche se il server non risponde alla scrittura della porta`() = pickupWithDeferredDoor(503, "unavailable")

  private fun pickupWithDeferredDoor(status: Int, code: String) = runBlocking<Unit> {
    val keys = FakeKeysServer()
    val old = Phone(keys).service()
    val start = old.startEncryption(RecoveryCode.generate())
    val new = Phone(keys)
    val receiver = new.service()
    val offer = receiver.beginTransfer()
    old.confirmTransfer(TransferQr.parse(offer.qr)!!)
    new.fake.refuseOnce["PUT /v1/keys/doors/${new.doorId}"] = status to code

    val got = try {
      receiver.pollTransfer(offer)
    } catch (e: AccountServerException) {
      assertEquals(status, e.status)
      assertEquals(code, e.code)
      assertTrue(new.keyring.hasCustody)
      assertEquals("taken", keys.transferState(offer.transferId))
      throw AssertionError("Il QR fallisce dopo aver già salvato la custodia e confermato il ritiro", e)
    }

    assertNotNull(got)
    assertEquals(start.epochs, got!!.epochs)
    assertTrue(receiver.appKey("dev.pampa.pampai", AppKeyPurpose.APP) is AppKeyOutcome.Ok)
    assertEquals("taken", keys.transferState(offer.transferId))
    assertEquals(1, keys.transferConfirmations)
    assertNull(keys.honestView().door(new.doorId))

    val reopened = new.reopenedKeyring()
    assertNull(reopened.loadCustody()!!.deviceDoorId)
    val retry = new.service(reopened)
    assertEquals(new.doorId, retry.ensureDeviceDoor().deviceDoorId)
    assertNotNull(keys.honestView().door(new.doorId))
    val rotated = old.rotate(EpochKind.NORMAL)
    assertEquals(rotated.current, retry.catchUp().current)
  }
}
