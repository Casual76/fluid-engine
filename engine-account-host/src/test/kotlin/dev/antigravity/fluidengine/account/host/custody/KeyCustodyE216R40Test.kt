package dev.antigravity.fluidengine.account.host.custody

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.host.AccountSession
import dev.antigravity.fluidengine.account.host.AppPolicy
import dev.antigravity.fluidengine.account.host.CustodyService
import dev.antigravity.fluidengine.account.host.FakeAccountHttp
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * R40 · E-216 · `KeyCustody.openWithDoor` deve esporre un'eccezione tipizzata ([CustodyWrongDoorSecretException],
 * sottoclasse di [CustodyTamperedException] per compatibilità sorgente e binaria) quando la porta `recovery` (o un'altra
 * porta) è presente e strutturalmente integra ma appartiene a un codice/segreto diverso, distinguendola da porta
 * mancante, busta/porta corrotta o errore di decifratura generico.
 */
class KeyCustodyE216R40Test {

  private fun accountWithTwoEpochs(): Triple<FakeKeysServer, KeyCustody, RecoveryCode> {
    val server = FakeKeysServer()
    val code = RecoveryCode.generate()
    val start = KeyCustody.start(server.accountId, listOf(DoorSecret.recovery(code)))
    server.postRecovery(code.auth, start.upload.doors.single())
    server.postEpoch(start.upload.epoch)
    val rotated = start.custody.rotate(server.view())
    server.postEpoch(rotated.upload)
    return Triple(server, rotated.custody, code)
  }

  private fun assertNotWrongSecretTampered(label: String, block: () -> Any?) {
    try {
      val got = block()
      fail("$label: doveva lanciare CustodyTamperedException, invece: $got")
    } catch (e: CustodyWrongDoorSecretException) {
      fail("$label: non doveva essere classificato come codice sbagliato, invece era $e (${e.message})")
    } catch (_: CustodyTamperedException) {
      // Atteso: errore di integrità / porta mancante / decifratura, distinto dal codice sbagliato.
    }
  }

  @Test
  fun `porta recovery integra con codice sbagliato - CustodyWrongDoorSecretException`() {
    val (server, _, _) = accountWithTwoEpochs()
    val wrong = RecoveryCode.generate()
    try {
      KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      fail("doveva lanciare CustodyWrongDoorSecretException")
    } catch (e: CustodyWrongDoorSecretException) {
      assertTrue("resta sottoclasse di CustodyTamperedException", CustodyTamperedException::class.java.isInstance(e))
      assertEquals(DoorSecret.RECOVERY_DOOR, e.doorId)
      assertEquals(DoorKind.RECOVERY, e.doorKind)
      assertEquals("la pubblica della porta non è quella del mio segreto (K8)", e.message)
    }
  }

  @Test
  fun `codice di recupero giusto su porta integra - apre regolarmente tutte le epoche`() {
    val (server, phone, code) = accountWithTwoEpochs()
    val opened = KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(code))
    assertEquals(setOf(1, 2), opened.epochs)
    assertArrayEquals(phone.cd(1), opened.cd(1))
    assertArrayEquals(phone.cd(2), opened.cd(2))
  }

  @Test
  fun `porta recovery mancante - CustodyTamperedException distinta dal codice sbagliato`() {
    val (server, phone, _) = accountWithTwoEpochs()
    val prfDoor = phone.buildDoor(DoorSecret.prf("cred1", PampaCrypto.random(32), synced = true), server.view())
    server.putDoor(prfDoor)
    server.deleteDoor(DoorSecret.RECOVERY_DOOR)

    assertNotWrongSecretTampered("porta mancante") {
      KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(RecoveryCode.generate()))
    }
  }

  @Test
  fun `porta o busta recovery corrotta - sempre distinta da CustodyWrongDoorSecretException`() {
    val wrong = RecoveryCode.generate()

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(pub = "###non-base64###") }
      assertNotWrongSecretTampered("pub non base64") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(pub = PampaBase64.encode(ByteArray(10) { 1 })) }
      assertNotWrongSecretTampered("pub troncata") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(pub = PampaBase64.encode(ByteArray(32))) }
      assertNotWrongSecretTampered("pub X25519 debole (tutti zero)") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(salt = PampaBase64.encode(ByteArray(4) { 9 })) }
      assertNotWrongSecretTampered("salt lunghezza errata") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(seals = emptyList()) }
      assertNotWrongSecretTampered("porta senza sigilli") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { d ->
        d.copy(seals = d.seals.map { if (it.epoch == 1) it.copy(sealed = PampaBase64.encode(ByteArray(20))) else it })
      }
      assertNotWrongSecretTampered("sigillo troncato con codice sbagliato") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(tag = PampaBase64.encode(ByteArray(12))) }
      assertNotWrongSecretTampered("tag troncato") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, _) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(check = "###rotto###") }
      assertNotWrongSecretTampered("check corrotto") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    run {
      val (server, _, code) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { d ->
        d.copy(
          seals = d.seals.map { s ->
            if (s.epoch == 1) {
              val raw = PampaBase64.decode(s.sealed)
              raw[raw.lastIndex] = (raw[raw.lastIndex].toInt() xor 0xff).toByte()
              s.copy(sealed = PampaBase64.encode(raw))
            } else {
              s
            }
          },
        )
      }
      assertNotWrongSecretTampered("busta HPKE corrotta con codice giusto") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(code))
      }
    }

    run {
      val (server, _, code) = accountWithTwoEpochs()
      server.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(check = PampaBase64.encode(PampaCrypto.random(32))) }
      assertNotWrongSecretTampered("check K9 falso con codice giusto") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(code))
      }
    }
  }

  @Test
  fun `porta prf integra con uscita PRF diversa - CustodyWrongDoorSecretException con kind PRF`() {
    val (server, phone, _) = accountWithTwoEpochs()
    val prfDoor = phone.buildDoor(DoorSecret.prf("cred1", PampaCrypto.random(32), synced = true), server.view())
    server.putDoor(prfDoor)

    try {
      KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.prf("cred1", PampaCrypto.random(32), synced = true))
      fail("doveva lanciare CustodyWrongDoorSecretException")
    } catch (e: CustodyWrongDoorSecretException) {
      assertEquals("prf:cred1", e.doorId)
      assertEquals(DoorKind.PRF, e.doorKind)
    }
  }

  @Test
  fun `CustodyService openWithDoor propaga CustodyWrongDoorSecretException senza salvare la custodia`() = runBlocking {
    val dir = createTempDirectory("r40-e216").toFile()
    val fake = FakeAccountHttp()
    val web = MockWebServer().apply { dispatcher = fake; start() }
    try {
      val base = web.url("/").toString().trimEnd('/')
      val client = AccountServerClient(base, "1.10.0")
      val vault = MemoryCustodyVault()
      val keyring = CustodyKeyring(vault, File(dir, "k"))
      val deviceKey = SoftwareDeviceKey()
      val session = AccountSession(client, base, SessionStore(vault, File(dir, "s")), deviceKey, TokenCache({ 0L }), keyring, AppPolicy())
      session.adopt(fake.login(deviceKey.publicJwk), "Alessio", AppPolicy.STORE)
      val service = CustodyService(client, session, keyring, AppPolicy(), { fake.accountId })

      val good = RecoveryCode.generate()
      service.startEncryption(good)

      // Nuovo dispositivo (nessuna custodia locale) prova con un codice sbagliato.
      val freshDir = File(dir, "fresh")
      val freshKeyring = CustodyKeyring(MemoryCustodyVault(), freshDir)
      val freshService = CustodyService(client, session, freshKeyring, AppPolicy(), { fake.accountId })
      try {
        freshService.openWithDoor(DoorSecret.recovery(RecoveryCode.generate()))
        fail("doveva propagare CustodyWrongDoorSecretException")
      } catch (e: CustodyWrongDoorSecretException) {
        assertEquals(DoorSecret.RECOVERY_DOOR, e.doorId)
        assertEquals(DoorKind.RECOVERY, e.doorKind)
      }
      assertFalse("con codice sbagliato non salva la custodia", freshKeyring.hasCustody)

      // Con il codice giusto apre regolarmente.
      val opened = freshService.openWithDoor(DoorSecret.recovery(good))
      assertEquals(1, opened.current)
      assertTrue(freshKeyring.hasCustody)
    } finally {
      web.shutdown()
      dir.deleteRecursively()
    }
  }

  // ── R40 · E-216 (revisione giro 1): 5 falsi positivi chiusi ──────────────────────────────────────────────────────

  @Test
  fun `catchUp e CustodyService openWithDoor con custodia locale - pub sostituita con tag K8 falso esce come CustodyTamperedException`() = runBlocking {
    val (server, phone, code) = accountWithTwoEpochs()
    val withDevice = phone.createDeviceDoor("dev_locale", server.view())
    server.putDoor(withDevice.upload)
    val local = withDevice.custody

    // 1a. Il server sostituisce recovery.pub (con una pubblica X25519 valida ma estranea), invalidando tag K8 rispetto a CD_1 locale.
    val evilRecoveryPub = PampaBase64.encode(X25519KeyPair.random().publicKey)
    val tamperedRecoveryView = server.view().let { v ->
      v.copy(doors = v.doors.map { if (it.doorId == DoorSecret.RECOVERY_DOOR) it.copy(pub = evilRecoveryPub) else it })
    }
    assertNotWrongSecretTampered("catchUp recovery.pub sostituita con tag K8 falso") {
      local.catchUp(tamperedRecoveryView, DoorSecret.recovery(code))
    }

    // 1b. Il server sostituisce device:<id>.pub (con una pubblica X25519 valida ma estranea), invalidando tag K8 rispetto a CD_1 locale.
    val evilDevicePub = PampaBase64.encode(X25519KeyPair.random().publicKey)
    val tamperedDeviceView = server.view().let { v ->
      v.copy(doors = v.doors.map { if (it.doorId == withDevice.upload.doorId) it.copy(pub = evilDevicePub) else it })
    }
    assertNotWrongSecretTampered("catchUp silenzioso device.pub sostituita con tag K8 falso") {
      local.catchUp(tamperedDeviceView)
    }

    // 1c. Il server manda un'epoca più vecchia di quella locale insieme a una pubblica estranea.
    val rollbackView = server.view().let { v ->
      v.copy(
        epoch = 1,
        epochs = v.epochs.filter { it.epoch == 1 },
        doors = v.doors.map { d ->
          val base = d.copy(seals = d.seals.filter { it.epoch == 1 })
          if (d.doorId == DoorSecret.RECOVERY_DOOR) base.copy(pub = evilRecoveryPub) else base
        },
      )
    }
    assertNotWrongSecretTampered("catchUp con rollback epoca del server") {
      local.catchUp(rollbackView, DoorSecret.recovery(RecoveryCode.generate()))
    }

    // 1d. Anche attraverso CustodyService.openWithDoor quando la custodia locale è già presente.
    val dir = createTempDirectory("r40-e216-catchup").toFile()
    val fake = FakeAccountHttp()
    val web = MockWebServer().apply { dispatcher = fake; start() }
    try {
      val base = web.url("/").toString().trimEnd('/')
      val client = AccountServerClient(base, "1.10.0")
      val vault = MemoryCustodyVault()
      val keyring = CustodyKeyring(vault, File(dir, "k"))
      val deviceKey = SoftwareDeviceKey()
      val session = AccountSession(client, base, SessionStore(vault, File(dir, "s")), deviceKey, TokenCache({ 0L }), keyring, AppPolicy())
      session.adopt(fake.login(deviceKey.publicJwk), "Alessio", AppPolicy.STORE)
      val service = CustodyService(client, session, keyring, AppPolicy(), { fake.accountId })

      val good = RecoveryCode.generate()
      service.startEncryption(good)
      fake.keys.corruptDoor(DoorSecret.RECOVERY_DOOR) { it.copy(pub = evilRecoveryPub) }
      assertNotWrongSecretTampered("CustodyService.openWithDoor con pub manomessa e custodia locale") {
        runBlocking { service.openWithDoor(DoorSecret.recovery(good)) }
      }
    } finally {
      web.shutdown()
      dir.deleteRecursively()
    }
  }

  @Test
  fun `sigillo HPKE di 80 byte tutti a zero - distinto da CustodyWrongDoorSecretException`() {
    val (server, _, _) = accountWithTwoEpochs()
    val zeroSeal = PampaBase64.encode(ByteArray(80))
    server.corruptDoor(DoorSecret.RECOVERY_DOOR) { d ->
      d.copy(seals = d.seals.map { if (it.epoch == 1) it.copy(sealed = zeroSeal) else it })
    }
    assertNotWrongSecretTampered("sigillo HPKE di 80 byte tutti a zero") {
      KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(RecoveryCode.generate()))
    }
  }

  @Test
  fun `doorId duplicati in view doors - distinto da CustodyWrongDoorSecretException`() {
    val (server, _, code) = accountWithTwoEpochs()
    val honest = server.view()
    val realRecovery = honest.door(DoorSecret.RECOVERY_DOOR)!!
    val fakeFirst = realRecovery.copy(pub = PampaBase64.encode(X25519KeyPair.random().publicKey))
    val dupView = honest.copy(doors = listOf(fakeFirst, realRecovery))

    assertNotWrongSecretTampered("doorId recovery duplicato") {
      KeyCustody.openWithDoor(server.accountId, dupView, DoorSecret.recovery(code))
    }
  }

  @Test
  fun `altre porte corrotte in view doors con tag illeggibile o tagEpoch superato - distinto da CustodyWrongDoorSecretException`() {
    val wrong = RecoveryCode.generate()

    // Caso A: un'altra porta (prf) ha tag illeggibile.
    run {
      val (server, phone, _) = accountWithTwoEpochs()
      server.putDoor(phone.buildDoor(DoorSecret.prf("cred1", PampaCrypto.random(32), synced = true), server.view()))
      server.corruptDoor("prf:cred1") { it.copy(tag = "###tag-illeggibile###") }
      assertNotWrongSecretTampered("altra porta con tag illeggibile") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }

    // Caso B: dopo una rotazione LOST (reference=3), un'altra porta ha tagEpoch < reference.
    run {
      val (server, phone, _) = accountWithTwoEpochs()
      server.putDoor(phone.buildDoor(DoorSecret.prf("cred1", PampaCrypto.random(32), synced = true), server.view()))
      val lost = phone.rotate(server.view(), EpochKind.LOST)
      server.postEpoch(lost.upload)
      server.corruptDoor("prf:cred1") { it.copy(tagEpoch = 1) }
      assertNotWrongSecretTampered("altra porta con tagEpoch < reference") {
        KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(wrong))
      }
    }
  }

  @Test
  fun `catena fittizia con epoch 0 - distinto da CustodyWrongDoorSecretException`() {
    val (server, _, _) = accountWithTwoEpochs()
    val real = server.view().door(DoorSecret.RECOVERY_DOOR)!!
    val epoch0Seal = SealInfo(0, real.seals.first().sealed)
    val dummyView = KeysView(
      epoch = 0,
      root = 0,
      reference = 0,
      epochs = listOf(EpochInfo(0, EpochKind.FIRST, null)),
      doors = listOf(real.copy(tagEpoch = 0, seals = listOf(epoch0Seal))),
    )
    assertNotWrongSecretTampered("catena fittizia con epoch 0") {
      KeyCustody.openWithDoor(server.accountId, dummyView, DoorSecret.recovery(RecoveryCode.generate()))
    }
  }
}
