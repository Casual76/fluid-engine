package dev.antigravity.fluidengine.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C2 · Il motivo che MapLibre dà per una fotografia fallita finisce nel registro (`adb logcat -s FluidMap`), ed è un
 * testo della libreria: può portare l'indirizzo di una tessera (zoom, riga e colonna dicono dove) o una coordinata.
 * `fluidMapLogReason` lo ripulisce: il filtro dei dati personali per gli indirizzi, e qui le coordinate e le tessere `z/x/y`.
 * Il motivo che non ha niente di personale resta com'è: serve a capire cosa è andato storto.
 */
class R7c2MapLogReasonTest {
  @Test
  fun `un motivo senza dati resta com'e`() {
    assertEquals("Failed to load style", fluidMapLogReason("Failed to load style"))
    assertEquals("senza motivo", fluidMapLogReason(null))
    assertEquals("senza motivo", fluidMapLogReason("   "))
  }

  @Test
  fun `l'indirizzo di una tessera perde il percorso e i parametri`() {
    val reason = fluidMapLogReason("HTTP status code 404, https://tiles.openfreemap.org/planet/20260101_001001_pt/14/8700/5800.pbf?key=segreto")
    assertTrue(reason, reason.startsWith("HTTP status code 404"))
    assertTrue("il dominio resta, dice chi ha risposto: $reason", reason.contains("tiles.openfreemap.org"))
    for (secret in listOf("8700", "5800", "20260101", "key=", "segreto")) assertFalse("«$secret» in: $reason", reason.contains(secret))
  }

  @Test
  fun `le coordinate e le tessere scritte nel testo non restano`() {
    val coordinates = fluidMapLogReason("centro 43.76956,11.25581 non valido")
    assertFalse(coordinates, coordinates.contains("43.76956"))
    assertFalse(coordinates, coordinates.contains("11.25581"))
    assertTrue(coordinates, coordinates.contains("non valido"))
    val tile = fluidMapLogReason("la tessera 5/16/11 non arriva")
    assertFalse(tile, tile.contains("16/11"))
    assertTrue(tile, tile.contains("non arriva"))
  }

  @Test
  fun `una riga sola e corta`() {
    val reason = fluidMapLogReason("uno\ndue\r\n   tre " + "x".repeat(400))
    assertTrue(reason, reason.startsWith("uno due tre x"))
    assertFalse(reason, reason.contains("\n"))
    assertEquals(160, reason.length)
  }
}
