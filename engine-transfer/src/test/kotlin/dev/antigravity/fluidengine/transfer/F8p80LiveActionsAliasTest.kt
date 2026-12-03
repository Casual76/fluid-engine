package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferCancelKey
import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferPauseKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.80 (E-52 di Pampa Archive) · il ripiego deprecato `toLiveUpdate` di `engine-transfer` passa da quello di
 * `engine-foundation`, quindi anche lui mette «Pausa» e «Annulla» solo se il lavoro li ammette. La prova di fondo, con
 * tutti i casi, è `F8p80TransferLiveActionsTest` in `engine-foundation`.
 */
// Usa il nome storico per verificare che segua la correzione.
@Suppress("DEPRECATION")
class F8p80LiveActionsAliasTest {
  private val phrases = TransferNotificationPhrases.english()

  private object Controls : FluidTransferControls {
    override fun pause(id: String) {}
    override fun resume(id: String) {}
    override fun retry(id: String) {}
    override fun force(id: String) {}
    override fun cancel(id: String) {}
    override fun clearFinished() {}
  }

  private fun item(canPause: Boolean = true, canCancel: Boolean = true) =
    FluidTransferItem("1", "x", FluidTransferDirection.Trash, FluidTransferState.Running, canPause = canPause, canCancel = canCancel)

  private fun keys(item: FluidTransferItem) =
    FluidTransferOverview(listOf(item)).toLiveUpdate(Controls, phrases).actions.map { it.key }

  @Test fun `il ripiego deprecato non mette Pausa su un lavoro che non si ferma`() {
    assertEquals(listOf(FluidTransferCancelKey), keys(item(canPause = false)))
  }

  @Test fun `il ripiego deprecato non mette Annulla su un lavoro che va finito, e niente se non ammette niente`() {
    assertEquals(listOf(FluidTransferPauseKey), keys(item(canCancel = false)))
    assertTrue(keys(item(canPause = false, canCancel = false)).isEmpty())
  }

  @Test fun `il ripiego deprecato di serie ha tutti e due i tasti`() {
    assertEquals(listOf(FluidTransferPauseKey, FluidTransferCancelKey), keys(item()))
  }
}
