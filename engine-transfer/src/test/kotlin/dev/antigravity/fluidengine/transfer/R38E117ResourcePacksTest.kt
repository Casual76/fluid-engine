package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceCatalog
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceFile
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePack
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePackState
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · E-117 (Pampa Archive) · I pacchetti di risorse sopra la coda dei trasferimenti, contro un server locale finto:
 * nessuno scaricamento senza consenso, un'impronta sbagliata mai caricata, lo spazio, «togli», la pulizia e la verifica
 * all'uso. Solo dati sintetici.
 */
class R38E117ResourcePacksTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private lateinit var root: File
  private val requests = CopyOnWriteArrayList<RecordedRequest>()
  private val opened = ArrayList<FluidTransfers>()
  private var conditions = FluidConditions(online = true, connected = true)

  /** I contenuti veri dei file, per percorso sul server. */
  private val bodies = HashMap<String, ByteArray>()

  /** I percorsi per cui il server da' un file sbagliato (stesso peso, byte diversi). */
  private val corrupt = HashSet<String>()

  private val engineA = Random(1).nextBytes(48 * 1024)
  private val engineB = Random(2).nextBytes(24 * 1024)
  private val shared = Random(3).nextBytes(8 * 1024)

  @Before fun setUp() {
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        requests += request
        val path = request.path!!.substringBefore('?')
        val body = bodies[path] ?: return MockResponse().setResponseCode(404)
        val sent = if (path in corrupt) body.copyOf().also { it[0] = (it[0] + 1).toByte() } else body
        return MockResponse().setBody(Buffer().write(sent))
      }
    }
    server.start()
    folder = Files.createTempDirectory("e117").toFile()
    root = File(folder, "fluid-resources")
    bodies["/rev/a.bin"] = engineA
    bodies["/rev/b.bin"] = engineB
    bodies["/rev/shared.bin"] = shared
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private fun file(path: String, body: ByteArray) = FluidResourceFile(path, sha(body), body.size.toLong(), server.url("/rev/$path").toString())

  private fun packA() = FluidResourcePack("convertitore", "Motori del convertitore", "1", "GPL-2.0-only", listOf(file("a.bin", engineA), file("shared.bin", shared)))
  private fun packB() = FluidResourcePack("pdf", "Motore PDF", "1", "Apache-2.0", listOf(file("b.bin", engineB), file("shared.bin", shared)))

  private fun queue(): FluidTransfers = FluidTransfers(
    store = InMemoryFluidTransferStore(),
    conditions = { conditions },
    config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
    dispatcher = Dispatchers.IO,
    conditionChanges = null,
  ).also(opened::add)

  private fun packs(
    transfers: FluidTransfers,
    catalog: FluidResourceCatalog = FluidResourceCatalog(listOf(packA(), packB())),
    free: Long = Long.MAX_VALUE / 4,
  ) = FluidResourcePacks(catalog, root, transfers, freeSpace = { free })

  private suspend fun FluidTransfers.drain() {
    repeat(6) {
      settle()
      runQueue()
    }
    settle()
  }

  @Test fun `nessuno scaricamento senza consenso`() = runBlocking {
    val transfers = queue()
    val packs = packs(transfers)
    // Guardare lo stato e chiedere i file non scarica niente.
    assertEquals(FluidResourcePackState.Missing, packs.status("convertitore").state)
    assertNull(packs.files("convertitore"))
    // Un consenso che copre meno del peso vero: rifiutato, e niente in coda.
    val tooSmall = packs.install("convertitore", FluidResourceConsent.givenByUser(acceptedBytes = engineA.size.toLong()))
    assertEquals(FluidResourceInstall.Consent, tooSmall.refusal)
    assertEquals((engineA.size + shared.size).toLong(), tooSmall.bytesToDownload)
    val all = packs.installAll(FluidResourceConsent.givenByUser(acceptedBytes = (engineA.size + shared.size).toLong()))
    assertEquals("scarica tutto chiede il peso di tutto", FluidResourceInstall.Consent, all.refusal)
    assertEquals((engineA.size + engineB.size + shared.size).toLong(), all.bytesToDownload)
    transfers.drain()
    assertTrue(transfers.items.value.isEmpty())
    assertEquals(0, requests.size)
    assertFalse(root.listFiles().orEmpty().any { it.isFile })
  }

  @Test fun `col consenso scarica tutto, una volta sola il file in comune, e i file si aprono`() = runBlocking {
    val transfers = queue()
    val packs = packs(transfers)
    val result = packs.installAll(FluidResourceConsent.givenByUser(acceptedBytes = 1_000_000L))
    assertTrue(result.started)
    assertEquals(3, result.transferIds.size)
    transfers.settle()
    assertTrue("senza i dati mobili si aspetta il Wi-Fi", transfers.items.value.all { it.wifiOnly })
    transfers.drain()
    assertEquals(3, requests.size)
    assertEquals(FluidResourcePackState.Ready, packs.status("convertitore").state)
    assertEquals(FluidResourcePackState.Ready, packs.status("pdf").state)
    val files = packs.files("convertitore")!!
    assertArrayEquals(engineA, files.file("a.bin").readBytes())
    assertEquals(sha(engineA), files.file("a.bin").name)
    assertEquals(File(root, sha(shared)), files.file("shared.bin"))
    // Gia' tutto: nessun trasferimento nuovo.
    assertTrue(packs.install("pdf", FluidResourceConsent.givenByUser(1L)).alreadyReady)
  }

  @Test fun `con i dati mobili nel consenso non aspetta il Wi-Fi, senza si'`() = runBlocking {
    conditions = FluidConditions(online = true, connected = true, metered = true)
    val transfers = queue()
    val packs = packs(transfers)
    packs.install("convertitore", FluidResourceConsent.givenByUser(acceptedBytes = 1_000_000L))
    transfers.drain()
    assertEquals(0, requests.size)
    assertEquals(FluidResourcePackState.Downloading, packs.status("convertitore").state)
    // La persona accetta i dati mobili: quello che aspettava il Wi-Fi riparte senza.
    packs.install("convertitore", FluidResourceConsent.givenByUser(acceptedBytes = 1_000_000L, mobileData = true))
    transfers.drain()
    assertTrue(transfers.items.value.none { it.wifiOnly })
    assertEquals(FluidResourcePackState.Ready, packs.status("convertitore").state)
    packs.install("pdf", FluidResourceConsent.givenByUser(acceptedBytes = 1_000_000L, mobileData = true))
    transfers.drain()
    assertEquals(FluidResourcePackState.Ready, packs.status("pdf").state)
    assertEquals("il file in comune non si riscarica", 3, requests.size)
  }

  @Test fun `togli un pacchetto che aspetta cancella anche lo scaricamento in comune non usato da altri`() = runBlocking {
    conditions = FluidConditions(online = true, connected = true, metered = true)
    val transfers = queue()
    val packs = packs(transfers)
    packs.install("convertitore", FluidResourceConsent.givenByUser(acceptedBytes = 1_000_000L))
    transfers.settle()
    assertEquals(2, transfers.items.value.size)
    packs.remove("convertitore")
    transfers.settle()
    assertTrue(transfers.items.value.isEmpty())
  }

  @Test fun `un'impronta sbagliata dal server non arriva mai nel deposito`() = runBlocking {
    corrupt += "/rev/a.bin"
    val transfers = queue()
    val packs = packs(transfers)
    packs.install("convertitore", FluidResourceConsent.givenByUser(1_000_000L))
    transfers.drain()
    assertEquals("un solo nuovo tentativo da zero (E-122)", 2, requests.count { it.path == "/rev/a.bin" })
    assertFalse(File(root, sha(engineA)).exists())
    assertEquals(FluidResourcePackState.Failed, packs.status("convertitore").state)
    assertNull(packs.files("convertitore"))
    // Il server si corregge: con un consenso nuovo riparte da capo (replaceFailed) e arriva.
    corrupt.clear()
    assertTrue(packs.install("convertitore", FluidResourceConsent.givenByUser(1_000_000L)).started)
    transfers.drain()
    assertEquals(FluidResourcePackState.Ready, packs.status("convertitore").state)
  }

  @Test fun `la verifica all'uso toglie un file rovinato e non lo da' mai`() = runBlocking {
    val transfers = queue()
    val packs = packs(transfers)
    packs.install("convertitore", FluidResourceConsent.givenByUser(1_000_000L))
    transfers.drain()
    assertNotNull(packs.files("convertitore"))
    // Un byte cambiato sul disco, stesso peso.
    val blob = File(root, sha(engineA))
    blob.writeBytes(engineA.copyOf().also { it[100] = (it[100] + 1).toByte() })
    assertEquals(FluidResourcePackState.Ready, packs.status("convertitore").state)
    assertNull(packs.files("convertitore"))
    assertFalse(blob.exists())
    assertEquals(FluidResourcePackState.Damaged, packs.status("convertitore").state)
    assertEquals(listOf("a.bin"), packs.status("convertitore").missing)
  }

  @Test fun `la verifica veloce si fida solo del segno dell'ultima verifica intera`() = runBlocking {
    val transfers = queue()
    val packs = packs(transfers)
    packs.install("pdf", FluidResourceConsent.givenByUser(1_000_000L))
    transfers.drain()
    // Senza una verifica intera prima, la veloce fa quella intera.
    assertNotNull(packs.files("pdf", fullCheck = false))
    assertTrue(File(root, "${sha(engineB)}.ok").exists())
    assertNotNull(packs.files("pdf", fullCheck = false))
    // Riscritto dopo (data diversa): il segno non torna, si rilegge e si scopre.
    val blob = File(root, sha(engineB))
    blob.writeBytes(engineB.copyOf().also { it[0] = (it[0] + 1).toByte() })
    blob.setLastModified(blob.lastModified() + 5_000L)
    assertNull(packs.files("pdf", fullCheck = false))
    assertFalse(blob.exists())
  }

  @Test fun `lo spazio che manca si dice prima di scaricare`() = runBlocking {
    val transfers = queue()
    val needed = (engineA.size + shared.size).toLong()
    val packs = packs(transfers, free = needed + FluidResourcePacks.DefaultMarginBytes - 1)
    val result = packs.install("convertitore", FluidResourceConsent.givenByUser(1_000_000L))
    assertEquals(FluidResourceInstall.Space, result.refusal)
    assertEquals(needed, result.bytesToDownload)
    transfers.drain()
    assertEquals(0, requests.size)
    assertTrue(packs(queue(), free = needed + FluidResourcePacks.DefaultMarginBytes).install("convertitore", FluidResourceConsent.givenByUser(1_000_000L)).started)
  }

  @Test fun `togli lascia il file che serve a un altro pacchetto pronto`() = runBlocking {
    val transfers = queue()
    val packs = packs(transfers)
    packs.installAll(FluidResourceConsent.givenByUser(1_000_000L))
    transfers.drain()
    val freed = packs.remove("convertitore")
    assertEquals(engineA.size.toLong(), freed)
    assertFalse(File(root, sha(engineA)).exists())
    assertTrue(File(root, sha(shared)).exists())
    assertEquals(FluidResourcePackState.Missing, packs.status("convertitore").state)
    assertEquals(FluidResourcePackState.Ready, packs.status("pdf").state)
    assertEquals(shared.size.toLong(), packs.remove("pdf") - engineB.size)
    assertTrue(root.listFiles().orEmpty().none { it.length() > 0 && !it.name.endsWith(".ok") })
  }

  @Test fun `la pulizia toglie quello che il catalogo non usa piu'`() = runBlocking {
    val transfers = queue()
    packs(transfers).installAll(FluidResourceConsent.givenByUser(1_000_000L))
    transfers.drain()
    // Un pezzo a meta' rimasto di un file che il catalogo non ha piu', e un file estraneo che non e' un'impronta.
    val stray = File(root, "${"e".repeat(64)}.3f2a9c41d07b.part").apply { writeBytes(ByteArray(10)) }
    val foreign = File(root, "LEGGIMI.txt").apply { writeText("dell'app") }
    // La versione nuova dell'app non ha piu' il convertitore.
    val next = packs(transfers, catalog = FluidResourceCatalog(listOf(packB())))
    val freed = next.prune()
    assertEquals(engineA.size + 10L, freed)
    assertFalse(File(root, sha(engineA)).exists())
    assertFalse(stray.exists())
    assertTrue("non e' un'impronta: non si tocca", foreign.exists())
    assertTrue(File(root, sha(shared)).exists())
    assertEquals(FluidResourcePackState.Ready, next.status("pdf").state)
    transfers.settle()
    assertTrue(transfers.items.value.none { it.id.endsWith(sha(engineA)) })
  }
}
