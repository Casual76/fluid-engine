package dev.antigravity.fluidengine.foundation.transfer

import dev.antigravity.fluidengine.foundation.live.FluidLiveKind
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.transfer.live.TransferNotificationPhrases
import dev.antigravity.fluidengine.foundation.transfer.live.fluidTransferOutcome
import dev.antigravity.fluidengine.foundation.transfer.live.toLiveUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class F8p46TransferLiveUpdateTest {
  private val waiting = FluidTransferItem(
    id = "copia",
    title = "Foto",
    direction = FluidTransferDirection.Copy,
    state = FluidTransferState.Waiting,
    waitingPhrase = "Collega il disco",
  )

  @Test fun `la coda dell'app prepara l'attività viva con i soli modelli di foundation`() {
    val update = FluidTransferOverview(listOf(waiting)).toLiveUpdate(Controls, open = "archive://transfers")
    assertEquals("transfers", update.id)
    assertEquals(FluidLiveKind.Transfer, update.kind)
    assertEquals("Foto", update.title)
    assertEquals("Collega il disco", update.text)
    assertEquals("archive://transfers", update.open)
    assertTrue(update.paused)
    assertTrue(update.actions.isEmpty())
  }

  @Test fun `l'esito usa le parole scelte dall'app e conta solo il giro attuale`() {
    val phrases = TransferNotificationPhrases.english()
    val done = waiting.copy(state = FluidTransferState.Completed, finishedAtMillis = 2_000L)
    val oldFailure = waiting.copy(id = "prima", state = FluidTransferState.Failed, finishedAtMillis = 999L)
    val currentFailure = oldFailure.copy(finishedAtMillis = 1_000L)
    val overview = FluidTransferOverview(listOf(oldFailure, done))
    assertEquals(FluidLiveOutcome.succeeded("Copy complete: Foto"), fluidTransferOutcome(overview, 1_000L, phrases))
    assertEquals(FluidLiveOutcome.Silent, fluidTransferOutcome(overview, 2_001L, phrases))
    assertEquals(
      FluidLiveOutcome.failed("Copy failed: Foto"),
      fluidTransferOutcome(FluidTransferOverview(listOf(currentFailure, done)), 1_000L, phrases),
    )
  }

  private object Controls : FluidTransferControls {
    override fun pause(id: String) = error("La conversione non deve cambiare la coda")
    override fun resume(id: String) = error("La conversione non deve cambiare la coda")
    override fun retry(id: String) = error("La conversione non deve cambiare la coda")
    override fun force(id: String) = error("La conversione non deve cambiare la coda")
    override fun cancel(id: String) = error("La conversione non deve cambiare la coda")
    override fun clearFinished() = error("La conversione non deve cambiare la coda")
  }
}
