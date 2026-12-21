package dev.antigravity.fluidengine.wear.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R40 · FW-31 (`engine-wear-sync`) · `FluidWearSync.route` deve estrarre la coda del percorso con
 * `path.removePrefix(prefisso)` come fa `routeDeleted`, mai con `substringAfterLast('/')`: un percorso con segmenti
 * in più come `/fluid-wear/receipt/extra/ev-7` va ignorato e non deve chiudere `ev-7`.
 */
class R40FW31WearSyncPathPrefixTest {
  @get:Rule val folder = TemporaryFolder()

  private var now = 1_000_000L
  private val clock = { now }

  private fun watch() = FluidWearSync(FluidWearRole.Watch, FluidWearFileStore(folder.newFolder("watch")), clock) { "ev-7" }
  private fun phone() = FluidWearSync(FluidWearRole.Phone, FluidWearFileStore(folder.newFolder("phone")), clock)

  @Test fun `ricevuta con segmento extra nel percorso viene ignorata e non chiude l evento`() {
    val watch = watch()
    val event = watch.outbox.enqueue("azione")
    assertEquals("ev-7", event.id)
    val receipt = FluidWearReceipt(eventId = "ev-7", outcome = FluidWearReceiptOutcome.Refused, atMillis = now)

    val extra = watch.route("/fluid-wear/receipt/extra/ev-7", FluidWearFormat.encode(receipt))
    assertTrue("atteso Ignored per /fluid-wear/receipt/extra/ev-7, avuto $extra", extra is FluidWearRouted.Ignored)
    assertEquals(
      "ev-7 deve restare In coda e non diventare Non registrato",
      FluidWearDeliveryState.Queued,
      watch.outbox.get("ev-7")?.state,
    )

    // Il percorso esatto continua a chiudere l'evento.
    val valid = watch.route(FluidWearPaths.receipt("ev-7"), FluidWearFormat.encode(receipt))
    assertTrue("atteso DeliverySettled per il percorso esatto, avuto $valid", valid is FluidWearRouted.DeliverySettled)
    assertEquals(FluidWearDeliveryState.Refused, watch.outbox.get("ev-7")?.state)
  }

  @Test fun `stato ed evento con segmento extra nel percorso vengono ignorati`() {
    val watch = watch()
    val phone = phone()
    val status = FluidWearStatus("meteo", "Meteo", "22°", updatedAtMillis = now)
    assertTrue(
      "stato con segmento extra deve essere Ignored",
      watch.route("/fluid-wear/status/extra/meteo", FluidWearFormat.encode(status)) is FluidWearRouted.Ignored,
    )
    assertNull("lo stato non va salvato", watch.statuses.get("meteo"))

    val event = FluidWearEvent("ev-7", "preferito", "", now)
    assertTrue(
      "evento con segmento extra deve essere Ignored",
      phone.route("/fluid-wear/event/extra/ev-7", FluidWearFormat.encode(event)) is FluidWearRouted.Ignored,
    )
    assertNull("l'evento non va registrato", phone.inbox.receiptFor("ev-7"))

    // Anche un evento di versione futura su percorso con segmento extra va ignorato.
    val future = FluidWearFormat.encode(event).also { it[3] = 2 }
    assertTrue(
      "evento futuro con segmento extra deve essere Ignored",
      phone.route("/fluid-wear/event/extra/ev-7", future) is FluidWearRouted.Ignored,
    )
  }
}
