package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceCatalog
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceFile
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePack
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · pacchetto 10 dopo la revisione · R2 (prova del revisore capovolta): il consenso nuovo coi dati mobili riprende
 * da dove era uno scaricamento in attesa del Wi-Fi o in pausa, senza buttare il file a meta'.
 */
class R38P10RevisioneMobileDataTest {
  private val folder = Files.createTempDirectory("r38-p10-mobile").toFile()

  @After fun tearDown() { folder.deleteRecursively() }

  @Test fun `il consenso coi dati mobili tiene il file a meta' e riprende`() = runBlocking {
    for (state in listOf(FluidTransferState.Waiting, FluidTransferState.Paused)) {
      val root = File(folder, "res-${state.name}")
      val file = FluidResourceFile("model.bin", "b".repeat(64), 600_000_000L, "https://example.org/rev/model.bin")
      val pack = FluidResourcePack("model", "Modello", "1", "Apache-2.0", listOf(file))
      val request = FluidTransferRequest.download(
        url = file.url, target = File(root, file.sha256), title = "Modello", id = "fluid-resource:${file.sha256}",
        subtitle = file.path, expectedBytes = file.sizeBytes, sha256 = file.sha256, wifiOnly = true, tag = "fluid-resource",
        maxIntegrityRetries = 1,
      )
      root.mkdirs()
      val part = FluidTransfers.partFile(request).apply { writeBytes(ByteArray(4096)) } // «400 MB» gia' scaricati col Wi-Fi
      val store = InMemoryFluidTransferStore()
      store.save(FluidTransferRecord(request, state = state, bytesDone = 4096L, createdAtMillis = 1L))
      val transfers = FluidTransfers(
        store = store,
        conditions = { FluidConditions(online = true, connected = true, metered = true) },
        config = FluidTransferConfig(),
        dispatcher = Dispatchers.IO,
        conditionChanges = null,
      )
      try {
        transfers.settle()
        assertTrue(part.exists())
        val packs = FluidResourcePacks(FluidResourceCatalog(listOf(pack)), root, transfers, freeSpace = { Long.MAX_VALUE / 4 })
        packs.install("model", FluidResourceConsent.givenByUser(700_000_000L, mobileData = true))
        transfers.settle()
        val item = transfers.item(request.id)!!
        assertTrue("da ${state.name}: il file a meta' resta", part.exists())
        assertEquals(4096L, part.length())
        assertEquals("da ${state.name}: l'avanzamento resta", 4096L, item.bytesDone)
        assertFalse(item.wifiOnly)
        assertEquals("da ${state.name}: riparte", FluidTransferState.Queued, item.state)
      } finally {
        transfers.close()
      }
    }
  }
}
