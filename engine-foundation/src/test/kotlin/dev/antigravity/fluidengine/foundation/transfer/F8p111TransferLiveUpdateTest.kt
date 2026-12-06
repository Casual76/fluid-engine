package dev.antigravity.fluidengine.foundation.transfer

import dev.antigravity.fluidengine.foundation.transfer.live.toLiveUpdate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.111 · E-81 di Pampa Archive anche nella notifica viva della coda: un lavoro che aspetta la persona (un conflitto, un
 * esito da controllare) non è in pausa, quindi la notifica non scrive «In pausa» davanti a «Serve una scelta». Una coda
 * con solo lavori in pausa, o che aspetta le condizioni, resta ferma come prima. Usa solo le API di prima: sulla base cade.
 */
class F8p111TransferLiveUpdateTest {
  private object Controls : FluidTransferControls {
    override fun pause(id: String) = error("La conversione non deve cambiare la coda")
    override fun resume(id: String) = error("La conversione non deve cambiare la coda")
    override fun retry(id: String) = error("La conversione non deve cambiare la coda")
    override fun force(id: String) = error("La conversione non deve cambiare la coda")
    override fun cancel(id: String) = error("La conversione non deve cambiare la coda")
    override fun clearFinished() = error("La conversione non deve cambiare la coda")
  }

  private fun item(state: FluidTransferState) =
    FluidTransferItem("ripristino", "Contratti", FluidTransferDirection.Restore, state, 0L, 9_000_000L)

  @Test fun `un conflitto o un esito da controllare non sono in pausa`() {
    assertFalse(FluidTransferOverview(listOf(item(FluidTransferState.Conflict))).toLiveUpdate(Controls).paused)
    assertFalse(FluidTransferOverview(listOf(item(FluidTransferState.Review))).toLiveUpdate(Controls).paused)
    // Un lavoro in pausa accanto a un conflitto: la notifica mostra il conflitto, che non è in pausa.
    assertFalse(FluidTransferOverview(listOf(item(FluidTransferState.Paused).copy(id = "altro"), item(FluidTransferState.Conflict)))
      .toLiveUpdate(Controls).paused)
  }

  @Test fun `una coda in pausa o in attesa resta ferma`() {
    assertTrue(FluidTransferOverview(listOf(item(FluidTransferState.Paused))).toLiveUpdate(Controls).paused)
    val waiting = item(FluidTransferState.Waiting).copy(waitingPhrase = "Collega il disco")
    assertTrue(FluidTransferOverview(listOf(waiting)).toLiveUpdate(Controls).paused)
  }
}
