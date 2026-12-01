package dev.antigravity.fluidengine.account.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class PampaChatIdsTest {
  @Test
  fun `vettore M46 con seme finto e ingressi pubblici fissi`() {
    val seed = ByteArray(32) { it.toByte() }
    val root = ByteArray(32) { (32 + it).toByte() }
    val group = "QEFCQ0RFRkdISUpLTE1OTw"
    val secret = PampaChatIds.deriveSecret(seed)

    // Verificato indipendentemente con HKDF e HMAC-SHA256 della libreria standard di Python.
    assertArrayEquals(hex("291a12e5dd5758248fa72058749cdb71${""}91df8c40d0344df772dbda5fc50d2e7c"), secret)
    assertEquals("wwSvjKijTBO823O3aBoTEw", PampaChatIds.pid(secret, root))
    assertEquals("Y8MKRTBPVbmNLe6daKn5kw", PampaChatIds.directCid(secret, root))
    assertEquals("dEEOtxq3jokb7SrhUD03ag", PampaChatIds.groupCid(secret, group))
    assertEquals("6ynBGgS3WQg1gBJwLqBCNg", PampaChatIds.persona(secret))
    val descriptor = PampaChatIds.serviceKey(secret, PampaChatIds.SEAL_DESCRIPTOR)
    assertArrayEquals(hex("8520f54e066d2c061273aa6055d121e9d${""}828909e0304e5e8a18b17ae70a34a8e"), descriptor)
    assertFalse(descriptor.contentEquals(PampaChatIds.serviceKey(secret, "other-service")))
  }

  @Test
  fun `rifiuta radici corte e scritture alternative dell'id di gruppo`() {
    val secret = PampaChatIds.deriveSecret(ByteArray(32))
    assertThrows(IllegalArgumentException::class.java) { PampaChatIds.pid(secret, ByteArray(5)) }
    assertThrows(IllegalArgumentException::class.java) { PampaChatIds.directCid(secret, ByteArray(16)) }
    assertThrows(IllegalArgumentException::class.java) { PampaChatIds.groupCid(secret, "QEFCQ0RFRkdISUpLTE1OTw==") }
    assertThrows(IllegalArgumentException::class.java) { PampaChatIds.serviceKey(secret, "../pid") }
  }

  private fun hex(text: String): ByteArray =
    text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
