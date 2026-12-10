package dev.antigravity.fluidengine.viewer.archive

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * R38 · E-129 di Pampa Archive (VIS-30/D-40): quando la famiglia ha `onExtract`/`onExtractAll`, l'estrazione la fa l'app
 * col suo motore, e i limiti del visore ([FluidArchiveLimits]: peso per voce, peso totale, rapporto, numero di voci) non la
 * fermano più prima di chiamarla. Restano i controlli di sicurezza (percorsi, collegamenti, file speciali, nomi doppi, la
 * password che manca) e restano i limiti dell'anteprima di una voce. Senza `onExtract` l'elenco resta quello di oggi.
 *
 * Le prove usano la pagina vera ([FluidArchiveFamily.openSession]) con uno ZIP letto sul JVM ([NaiveZipDecoder]): niente
 * controlli suoi, quindi ogni limite che resta è dell'engine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E129AppExtractTest {
  private val context = RuntimeEnvironment.getApplication()
  private val kit = R38ArchiveKit("r38e129")
  private lateinit var dir: File
  private val requests = mutableListOf<FluidArchiveExtraction>()
  private val appManaged = FluidArchiveFamily(FluidArchiveStrings(), onExtract = { requests += it })

  @Before fun setUp() {
    dir = Files.createTempDirectory(context.cacheDir.toPath(), "r38e129-").toFile()
  }

  @After fun tearDown() {
    kit.uninstall()
    dir.deleteRecursively()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Oltre i limiti di serie, con onExtract: la richiesta arriva all'app
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `10001 voci arrivano tutte a onExtract`() {
    val zip = r38Zip(File(dir, "tante.zip"), *Array(ArchiveMaxEntries + 1) { "voce-$it.txt" to byteArrayOf('x'.code.toByte()) })
    kit.install(appManaged)
    val document = kit.open(context, zip)
    val session = kit.session(document)
    assertNull("l'elenco non si ferma a 10.000", session.index.problem)
    assertEquals(ArchiveMaxEntries + 1, session.index.tree.extractable.size)
    assertTrue(session.canExport)
    session.requestExport()
    session.r38Settle()
    assertNull("nessun problema: ${session.problem}", session.problem)
    val request = requests.single()
    assertTrue(request.whole)
    assertEquals(ArchiveMaxEntries + 1, request.files.size)
    document.close()
  }

  @Test fun `oltre 512 MB dichiarati e oltre 128 MB per voce la richiesta arriva, con onExtractAll`() {
    val zip = r38Zip(File(dir, "grande.zip"), "a.mkv" to ByteArray(8), "b.mkv" to ByteArray(8), "c.mkv" to ByteArray(8))
    val big = 200L * 1024 * 1024
    kit.decoder = { file, _ -> NaiveZipDecoder(file, declared = mapOf("a.mkv" to big, "b.mkv" to big, "c.mkv" to big)) }
    kit.install(FluidArchiveFamily(onExtractAll = { requests += it }))
    val document = kit.open(context, zip)
    val session = kit.session(document)
    assertNull(session.index.problem)
    session.requestExport()
    session.r38Settle()
    assertNull("nessun problema: ${session.problem}", session.problem)
    assertEquals(listOf(big, big, big), requests.single().files.map { it.sizeBytes })
    document.close()
  }

  @Test fun `un rapporto oltre 200 a 1 arriva a onExtract, anche scelto a mano`() {
    val zip = r38Zip(File(dir, "bomba.zip"), "zeri.bin" to ByteArray(5 * 1024 * 1024), "nota.txt" to "ciao".toByteArray())
    assertTrue("pochi KB compressi: ${zip.length()}", zip.length() < 64 * 1024)
    kit.install(appManaged)
    val document = kit.open(context, zip)
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    assertNull("«Estrai tutto»: ${session.problem}", session.problem)
    assertEquals(listOf("zeri.bin", "nota.txt"), requests.last().files.map { it.path })
    // «Estrai 1 voce».
    session.startSelection()
    session.toggle(session.index.items.first { it.path == "zeri.bin" })
    session.requestExtractSelected()
    session.r38Settle()
    assertNull("«Estrai 1 voce»: ${session.problem}", session.problem)
    assertEquals(2, requests.size)
    assertFalse(requests.last().whole)
    assertEquals(listOf("zeri.bin"), requests.last().files.map { it.path })
    document.close()
  }

  @Test fun `con l'estrazione dell'app il decodificatore elenca senza i tetti di peso e rapporto`() {
    val zip = r38Zip(File(dir, "elenco.zip"), "a.txt" to ByteArray(1))
    kit.install(appManaged)
    kit.open(context, zip).close()
    val listing = checkNotNull(kit.lastListing)
    assertEquals(Long.MAX_VALUE, listing.maxEntryBytes)
    assertEquals(Long.MAX_VALUE, listing.maxTotalBytes)
    assertEquals(Long.MAX_VALUE, listing.maxRatio)
    assertEquals(ArchiveListingCeiling, listing.maxEntries)
    // Un'app che ha alzato il numero oltre il tetto della memoria lo tiene.
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = {}, limits = FluidArchiveLimits(maxEntries = 300_000)))
    kit.open(context, zip).close()
    assertEquals(300_000, checkNotNull(kit.lastListing).maxEntries)
    // Senza estrazione dell'app, i limiti dell'app (o quelli di serie) e basta.
    val own = FluidArchiveLimits(maxEntryBytes = 1024)
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), limits = own))
    kit.open(context, zip).close()
    assertEquals(own, kit.lastListing)
  }

  @Test fun `il budget senza tetti accetta pesi enormi e non trabocca`() {
    val budget = ArchiveBudget(1024, null)
    budget.addEntry(Long.MAX_VALUE / 2)
    budget.checkRead(Long.MAX_VALUE / 2)
    budget.addEntry(Long.MAX_VALUE / 2)
    // Un peso negativo resta un errore anche senza tetti.
    try {
      budget.addEntry(-1)
      fail("un peso negativo deve fermarsi")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
    // Oltre Long.MAX_VALUE in tutto non si va.
    try {
      budget.addEntry(Long.MAX_VALUE / 2 + 10)
      fail("il totale non trabocca")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Senza onExtract: resta tutto com'era
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `senza onExtract 10001 voci restano fermate al limite`() {
    val zip = r38Zip(File(dir, "tante.zip"), *Array(ArchiveMaxEntries + 1) { "voce-$it.txt" to byteArrayOf('x'.code.toByte()) })
    kit.install(FluidArchiveFamily(FluidArchiveStrings()))
    val document = kit.open(context, zip)
    val session = kit.session(document)
    assertEquals(ArchiveProblem.Limit, session.index.problem)
    assertEquals(ArchiveMaxEntries, session.index.items.size)
    assertFalse(session.canExport)
    assertFalse(session.canSelect)
    assertEquals(FluidArchiveLimits(), kit.lastListing)
    document.close()
  }

  @Test fun `l'archivio aperto da FluidArchive tiene i suoi limiti`() = runBlocking<Unit> {
    val zip = r38Zip(File(dir, "bomba.zip"), "zeri.bin" to ByteArray(5 * 1024 * 1024))
    val out = File(dir, "fuori").apply { mkdirs() }
    openArchive(dev.antigravity.fluidengine.viewer.FluidViewerSource.of(zip), true, ArchiveFormat.Zip, NaiveZipDecoder(zip),
      null, null, FluidArchiveLimits(), FluidArchiveStrings()).use { archive ->
      try {
        archive.extract(target = FluidArchiveTarget.directory(out))
        fail("FluidArchive tiene i limiti")
      } catch (e: FluidArchiveException) {
        assertEquals(FluidArchiveProblem.Limit, e.problem)
      }
    }
  }

  // ------------------------------------------------------------------------------------------------------------------
  // I controlli di sicurezza restano anche con onExtract
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `percorsi che escono, collegamenti e file speciali non arrivano all'app`() {
    val items = listOf(
      ArchiveItem(0, "buono.txt", ArchiveKind.File, 1, null),
      ArchiveItem(1, "../fuori.txt", ArchiveKind.File, 1, null),
      ArchiveItem(2, "/assoluto.txt", ArchiveKind.File, 1, null),
      ArchiveItem(3, "collegamento", ArchiveKind.Link, null, null),
      ArchiveItem(4, "fifo", ArchiveKind.Special, null, null),
      ArchiveItem(5, "Buono.TXT", ArchiveKind.File, 1, null),
      ArchiveItem(6, "altro.txt", ArchiveKind.File, 1, null),
    )
    kit.decoder = { _, _ -> R38ListedDecoder(ArchiveIndex("ZIP", null, 100, items, ArchiveProtection.None, null)) }
    kit.install(appManaged)
    val document = kit.open(context, r38Zip(File(dir, "ostile.zip"), "x" to ByteArray(1)))
    val session = kit.session(document)
    assertEquals(2, session.index.hiddenPaths)
    session.requestExport()
    session.r38Settle()
    assertNull(session.problem)
    // Solo i file regolari con un nome unico: né i percorsi che escono, né il collegamento, né il file speciale, né i due
    // nomi uguali senza le maiuscole.
    assertEquals(listOf("altro.txt"), requests.single().files.map { it.path })
    document.close()
  }

  @Test fun `il preflight dell'app dice Unsafe a percorsi, collegamenti, file speciali e doppioni`() {
    val index = ArchiveIndex("ZIP", null, 100, listOf(
      ArchiveItem(0, "buono.txt", ArchiveKind.File, 1, null),
      ArchiveItem(1, "collegamento", ArchiveKind.Link, null, null),
      ArchiveItem(2, "fifo", ArchiveKind.Special, null, null),
      ArchiveItem(3, "cartella/dentro.txt", ArchiveKind.File, 1, null),
    ), ArchiveProtection.None, null)
    val hostile = listOf(
      listOf(ArchiveItem(9, "../x", ArchiveKind.File, 1, null)),
      listOf(ArchiveItem(9, "/x", ArchiveKind.File, 1, null)),
      listOf(index.items[1]),
      listOf(index.items[2]),
      listOf(index.items[1].copy(kind = ArchiveKind.File)),
      listOf(index.items[0], index.items[0]),
    )
    for (items in hostile) {
      try {
        ArchiveGuard.preflight(index, items, null, null)
        fail("doveva fermarsi: $items")
      } catch (e: ArchiveReadFailure) {
        assertEquals(items.toString(), ArchiveProblem.Unsafe, e.problem)
      }
    }
    // E un file onesto da 10 GiB, oltre ogni limite di serie, passa.
    val huge = index.copy(items = listOf(ArchiveItem(0, "disco.img", ArchiveKind.File, 10L shl 30, null)))
    ArchiveGuard.preflight(huge, huge.items, null, null)
    // Una voce cifrata vuole sempre la password.
    val locked = index.copy(items = listOf(ArchiveItem(0, "segreto.txt", ArchiveKind.File, 1, null, encrypted = true)))
    try {
      ArchiveGuard.preflight(locked, locked.items, null, null)
      fail("senza password")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Locked, e.problem)
    }
  }

  @Test fun `un RAR protetto resta fermo anche con onExtract`() {
    val zip = r38Zip(File(dir, "rar.zip"), "a.txt" to "a".toByteArray())
    kit.decoder = { file, _ -> NaiveZipDecoder(file, protection = ArchiveProtection.Rar) }
    kit.install(appManaged)
    val document = kit.open(context, zip)
    val session = kit.session(document)
    assertFalse(session.canExport)
    assertFalse(session.canSelect)
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // L'anteprima resta coi limiti
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `l'anteprima di una voce oltre 128 MB dichiarati non parte`() {
    val zip = r38Zip(File(dir, "grande.zip"), "film.mkv" to ByteArray(8))
    kit.decoder = { file, _ -> NaiveZipDecoder(file, declared = mapOf("film.mkv" to 200L * 1024 * 1024)) }
    kit.install(appManaged)
    val document = kit.open(context, zip)
    val session = kit.session(document)
    val item = session.index.items.single()
    assertFalse(session.canOpen(item))
    session.requestOpen(item)
    session.r38Settle()
    assertNull(session.preview)
    document.close()
  }

  @Test fun `l'anteprima di una voce a 1000 a 1 si ferma al limite, e la stessa voce arriva all'app`() {
    val zip = r38Zip(File(dir, "bomba.zip"), "zeri.txt" to ByteArray(5 * 1024 * 1024))
    kit.install(appManaged)
    val document = kit.open(context, zip)
    val session = kit.session(document)
    val item = session.index.items.single()
    session.requestOpen(item)
    session.r38Settle()
    assertNull("l'anteprima non si apre", session.preview)
    assertEquals(ArchiveProblem.Limit, session.problem)
    session.requestExport()
    session.r38Settle()
    assertEquals(listOf("zeri.txt"), requests.single().files.map { it.path })
    document.close()
  }

  @Test fun `l'anteprima senza peso dichiarato si ferma al limite della voce`() {
    val zip = r38Zip(File(dir, "senza-peso.zip"), "zeri.txt" to ByteArray(3 * 1024 * 1024))
    kit.decoder = { file, _ -> NaiveZipDecoder(file, declared = mapOf("zeri.txt" to null)) }
    kit.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { requests += it },
      limits = FluidArchiveLimits(maxEntryBytes = 1024 * 1024)))
    val document = kit.open(context, zip)
    val session = kit.session(document)
    session.requestOpen(session.index.items.single())
    session.r38Settle()
    assertNull(session.preview)
    assertEquals(ArchiveProblem.Limit, session.problem)
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Il tetto della memoria dell'elenco
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `oltre il tetto della memoria l'elenco si ferma e non si estrae`() {
    // Revisione R38, bloccante 1: con un elenco letto in parte i doppioni e i nomi di cartella dopo il tetto non si vedono,
    // quindi la pagina non offre l'estrazione, né per intero né a voci scelte (come nella R37). Resta «Apri con…».
    val items = List(ArchiveListingCeiling + 1) { ArchiveItem(it, "v$it", ArchiveKind.File, 1, null) }
    kit.decoder = { _, _ -> R38ListedDecoder(ArchiveIndex("ZIP", null, 10L shl 20, items, ArchiveProtection.None, null)) }
    kit.install(appManaged)
    val document = kit.open(context, r38Zip(File(dir, "enorme.zip"), "x" to ByteArray(1)))
    val session = kit.session(document)
    assertEquals(ArchiveProblem.Limit, session.index.problem)
    assertEquals(ArchiveListingCeiling, session.index.items.size)
    assertFalse("l'elenco è incompleto: «Estrai tutto» no", session.canExport)
    assertFalse("e nemmeno le voci scelte", session.canSelect)
    session.requestExport()
    session.r38Settle()
    assertTrue(requests.isEmpty())
    document.close()
  }
}
