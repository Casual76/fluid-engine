package dev.antigravity.fluidengine.foundation.transfer

import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferCancelKey
import dev.antigravity.fluidengine.foundation.transfer.live.FluidTransferPauseKey
import dev.antigravity.fluidengine.foundation.transfer.live.TransferNotificationPhrases
import dev.antigravity.fluidengine.foundation.transfer.live.toLiveUpdate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.80 (E-52 di Pampa Archive) · i tasti della notifica viva guardano `canPause` e `canCancel` del lavoro, come la
 * pagina dei trasferimenti e la pillola. Prima «Pausa» e «Annulla» stavano su ogni lavoro in corso, anche su uno
 * spostamento nello stesso volume che non si ferma a metà.
 */
class F8p80TransferLiveActionsTest {
  private val phrases = TransferNotificationPhrases.english()

  private fun running(canPause: Boolean = true, canCancel: Boolean = true, state: FluidTransferState = FluidTransferState.Running) =
    FluidTransferItem("1", "x", FluidTransferDirection.Trash, state, canPause = canPause, canCancel = canCancel)

  private fun actions(item: FluidTransferItem) =
    FluidTransferOverview(listOf(item)).toLiveUpdate(Controls(), phrases).actions

  @Test fun `un lavoro che non si ferma non ha Pausa`() {
    val actions = actions(running(canPause = false))
    assertEquals(listOf("Cancel"), actions.map { it.label })
    assertEquals(listOf(FluidTransferCancelKey), actions.map { it.key })
    assertTrue(actions.single().destructive)
  }

  @Test fun `un lavoro che va finito non ha Annulla`() {
    val actions = actions(running(canCancel = false))
    assertEquals(listOf("Pause"), actions.map { it.label })
    assertEquals(listOf(FluidTransferPauseKey), actions.map { it.key })
  }

  @Test fun `un lavoro che non ammette niente non ha tasti`() {
    assertTrue(actions(running(canPause = false, canCancel = false)).isEmpty())
  }

  @Test fun `di serie ci sono tutti e due, nell'ordine di sempre, con le chiavi pubbliche`() {
    val actions = actions(running())
    assertEquals(listOf("Pause", "Cancel"), actions.map { it.label })
    assertEquals(listOf(FluidTransferPauseKey, FluidTransferCancelKey), actions.map { it.key })
    assertEquals("pause", FluidTransferPauseKey)
    assertEquals("cancel", FluidTransferCancelKey)
  }

  @Test fun `i tasti che restano chiamano i comandi del lavoro giusto`() {
    val controls = Controls()
    FluidTransferOverview(listOf(running(canPause = false))).toLiveUpdate(controls, phrases).actions.single().onClick()
    FluidTransferOverview(listOf(running(canCancel = false))).toLiveUpdate(controls, phrases).actions.single().onClick()
    assertEquals(listOf("cancel:1", "pause:1"), controls.calls)
  }

  @Test fun `senza un lavoro in corso non ci sono tasti, qualunque cosa ammetta`() {
    assertTrue(actions(running(state = FluidTransferState.Paused)).isEmpty())
    assertTrue(actions(running(state = FluidTransferState.Waiting)).isEmpty())
  }

  private class Controls : FluidTransferControls {
    val calls = mutableListOf<String>()
    override fun pause(id: String) { calls += "pause:$id" }
    override fun resume(id: String) = error("no")
    override fun retry(id: String) = error("no")
    override fun force(id: String) = error("no")
    override fun cancel(id: String) { calls += "cancel:$id" }
    override fun clearFinished() = error("no")
  }
}
