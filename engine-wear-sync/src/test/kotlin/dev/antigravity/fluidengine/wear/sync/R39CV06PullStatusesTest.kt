package dev.antigravity.fluidengine.wear.sync

import android.net.Uri
import com.google.android.gms.common.api.GoogleApi
import com.google.android.gms.common.api.Status
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataItemAsset
import com.google.android.gms.wearable.DataItemBuffer
import com.google.android.gms.wearable.PutDataRequest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39CV06PullStatusesTest {
  private val store = FluidWearMemoryStore()
  private val watch = FluidWearSync(FluidWearRole.Watch, store)
  private val old = FluidWearStatus("voti", "Voti", "8", updatedAtMillis = 10)
  private val fresh = old.copy(key = "compiti", title = "Compiti", value = "3")

  private fun item(status: FluidWearStatus, key: String = status.key) =
    FluidWearDataLayer.requestFor(FluidWearPaths.status(key), FluidWearFormat.encode(status))

  // DataMap vera, trasporto locale. Il DataHolder nativo di Play services non gira sulla JVM.
  private fun buffer(vararg requests: PutDataRequest, code: Int = 0): DataItemBuffer {
    val items: List<DataItem> = requests.map { request ->
      object : DataItem {
        override fun getUri(): Uri = request.uri
        override fun getData(): ByteArray? = request.data
        override fun getAssets(): Map<String, DataItemAsset> = emptyMap()
        override fun setData(data: ByteArray?) = error("sola lettura")
        override fun freeze(): DataItem = this
        override fun isDataValid() = true
      }
    }
    return mockk<DataItemBuffer> {
      every { status } returns Status(code)
      every { count } returns items.size
      every { iterator() } answers { items.toMutableList().iterator() }
      every { release() } returns Unit
    }
  }

  private fun pull(result: DataItemBuffer, duringRead: () -> Unit = {}): Int = runBlocking {
    val client = Reader { duringRead(); Tasks.forResult(result) }
    FluidWearDataLayer(client, watch).pullStatuses().also { verify(exactly = 1) { result.release() } }
  }

  @Test fun ilPullCompletoToglieSoloGliAssentiAncheSuDisco() {
    watch.statuses.put(old)
    watch.statuses.put(fresh)
    val next = fresh.copy(value = "4", updatedAtMillis = 11)
    assertEquals(2, pull(buffer(item(next))))
    assertEquals(mapOf(next.key to next), FluidWearSync(FluidWearRole.Watch, store).statuses.statuses.value)
    assertEquals(0, pull(buffer(item(fresh)))) // più vecchio, ma presente
    assertEquals(next, watch.statuses.get(next.key))
  }

  @Test fun logoutConElencoVuotoERipetizione() {
    watch.statuses.put(old)
    assertEquals(1, pull(buffer()))
    assertTrue(watch.statuses.statuses.value.isEmpty())
    assertEquals(0, pull(buffer()))
  }

  @Test fun erroreDelTrasportoNonCancella() {
    watch.statuses.put(old)
    val client = Reader { Tasks.forException(IllegalStateException("offline")) }
    val failure = runCatching { runBlocking { FluidWearDataLayer(client, watch).pullStatuses() } }
    assertEquals("offline", failure.exceptionOrNull()?.message)
    assertEquals(old, watch.statuses.get(old.key))
  }

  @Test fun esitoNegativoNelBufferNonCancella() {
    watch.statuses.put(old)
    assertEquals(0, pull(buffer(code = 8)))
    assertEquals(old, watch.statuses.get(old.key))
  }

  @Test fun messaggioIlleggibileOChiaveDiscordanteNonAutorizzaRimozioni() {
    watch.statuses.put(old)
    val bad = FluidWearDataLayer.requestFor(FluidWearPaths.status("rotto"), byteArrayOf(1))
    for (broken in listOf(bad, item(fresh, "altro"), PutDataRequest.create(FluidWearPaths.status("vuoto")))) {
      pull(buffer(item(fresh), broken))
      assertEquals(old, watch.statuses.get(old.key))
      assertEquals(fresh, watch.statuses.get(fresh.key))
    }
  }

  @Test fun nonCancellaLeNotificheArrivateDuranteLaLettura() {
    watch.statuses.put(old)
    val update = old.copy(updatedAtMillis = 20)
    val obsolete = old.copy(key = "scaduto")
    watch.statuses.put(obsolete)
    assertEquals(1, pull(buffer()) {
      watch.statuses.put(update)
      watch.statuses.put(fresh)
    })
    assertEquals(setOf(update, fresh), watch.statuses.statuses.value.values.toSet())
  }

  @Test fun ilDocumentoSegueAggiornamentiERitiro() {
    val rich = fresh.copy(payload = """{"v":1,"ore":[8,9]}""")
    assertEquals(1, pull(buffer(item(rich), item(fresh.copy(updatedAtMillis = 2)))))
    assertEquals(rich, FluidWearSync(FluidWearRole.Watch, store).statuses.get(rich.key))
    assertEquals(1, pull(buffer()))
    assertTrue(FluidWearSync(FluidWearRole.Watch, store).statuses.statuses.value.isEmpty())
  }

  @Test fun menoElementiDelPrevistoNonBastanoPerCancellare() {
    watch.statuses.put(old)
    val partial = buffer(item(fresh))
    every { partial.count } returns 2
    assertEquals(1, pull(partial))
    assertEquals(old, watch.statuses.get(old.key))
  }

  @Test fun unRitiroDuranteLaLetturaNonVieneAnnullato() {
    watch.statuses.put(old)
    assertEquals(0, pull(buffer(item(old))) { watch.statuses.remove(old.key) })
    assertTrue(watch.statuses.statuses.value.isEmpty())
  }

  private class Reader(private val read: () -> Task<DataItemBuffer>) :
    DataClient(RuntimeEnvironment.getApplication(), GoogleApi.Settings.DEFAULT_SETTINGS) {
    override fun getDataItems(uri: Uri, filterType: Int): Task<DataItemBuffer> {
      assertEquals("wear://*/fluid-wear/status/", uri.toString())
      assertEquals(FILTER_PREFIX, filterType)
      return read()
    }

    override fun putDataItem(request: PutDataRequest) = error("put")
    override fun getDataItem(uri: Uri) = error("get")
    override fun getDataItems() = error("get")
    override fun getDataItems(uri: Uri) = error("get")
    override fun deleteDataItems(uri: Uri) = error("delete")
    override fun deleteDataItems(uri: Uri, filterType: Int) = error("delete")
    override fun getFdForAsset(asset: Asset) = error("asset")
    override fun getFdForAsset(asset: DataItemAsset) = error("asset")
    override fun addListener(listener: OnDataChangedListener) = error("listener")
    override fun addListener(listener: OnDataChangedListener, uri: Uri, filterType: Int) = error("listener")
    override fun removeListener(listener: OnDataChangedListener) = error("listener")
  }
}
