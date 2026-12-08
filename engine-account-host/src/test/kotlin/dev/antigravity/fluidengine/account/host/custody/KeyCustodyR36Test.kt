package dev.antigravity.fluidengine.account.host.custody

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * R36 · rev-r36-a-opus-01 · **K2 anche in lettura**: a cifratura partita il server vero non toglie mai l'ultima porta
 * fuori dai dispositivi (`last_door`). Uno stato che ne ha solo di dispositivi è un server ostile: ruotare sigillerebbe
 * l'epoca nuova solo per i telefoni, e il codice di recupero non aprirebbe più niente. Il telefono non lo usa.
 */
class KeyCustodyR36Test {

  /** Un account col codice di recupero, l'epoca 1 e la porta del dispositivo di questo telefono. */
  private fun account(): Triple<FakeKeysServer, KeyCustody, RecoveryCode> {
    val server = FakeKeysServer()
    val code = RecoveryCode.generate()
    val start = KeyCustody.start(server.accountId, listOf(DoorSecret.recovery(code)))
    server.postRecovery(code.auth, start.upload.doors.single())
    server.postEpoch(start.upload.epoch)
    val withDoor = start.custody.createDeviceDoor("dev_telefono", server.view())
    server.putDoor(withDoor.upload)
    return Triple(server, withDoor.custody, code)
  }

  private fun onlyDevices(v: KeysView) = v.copy(doors = v.doors.filter { it.kind == DoorKind.DEVICE })

  private fun tampered(block: () -> Any?): String = try {
    val got = block()
    fail("doveva essere rifiutato, invece: $got")
    ""
  } catch (e: CustodyTamperedException) {
    e.message!!
  }

  @Test
  fun `a cifratura partita, solo porte di dispositivi - scoperto prima di ruotare`() {
    val (server, phone, _) = account()
    // Lo stato onesto passa: c'è il codice di recupero.
    assertEquals(1, phone.verify(server.view()))
    server.tamper = ::onlyDevices
    assertTrue(server.view().doors.isNotEmpty())
    assertEquals(K2_MESSAGE, tampered { phone.verify(server.view()) })
    assertEquals(K2_MESSAGE, tampered { phone.rotate(server.view()).upload })
  }

  @Test
  fun `il rimettersi in pari in silenzio con la porta del dispositivo - senza porte esterne rifiutato`() {
    val (server, phone, code) = account()
    val tablet0 = KeyCustody.openWithDoor(server.accountId, server.view(), DoorSecret.recovery(code))
    val withDoor = tablet0.createDeviceDoor("dev_tablet", server.view())
    server.putDoor(withDoor.upload)
    val tablet = withDoor.custody
    server.postEpoch(phone.rotate(server.view()).upload)
    server.tamper = ::onlyDevices
    assertEquals(K2_MESSAGE, tampered { tablet.catchUp(server.view()).current })
    // Con lo stato onesto il tablet si rimette in pari, all'epoca vera.
    server.tamper = { it }
    assertEquals(2, tablet.catchUp(server.view()).current)
  }

  private companion object {
    const val K2_MESSAGE = "nessuna porta fuori dai dispositivi (K2)"
  }
}
