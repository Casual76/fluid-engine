package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipFile

/**
 * R38 · la revisione di E-129…E-133 (NON PRONTO su `f6560875`, due bloccanti e sette minori):
 * - un elenco **letto in parte** (oltre il tetto della memoria, un peso negativo) non si estrae più, né per intero né a voci
 *   scelte: i controlli sui doppioni e sui nomi di cartella vedrebbero solo la parte letta (decisione dell'orchestratore);
 * - i nomi hanno un budget di caratteri ([R38E129ListingMemoryTest]);
 * - la prova della password si ferma a [ArchivePasswordProbeBytes] decompressi;
 * - l'anteprima di una voce piccola dopo una grande funziona (i limiti valgono solo per la voce scelta);
 * - lo sblocco dell'elenco di un 7z cifrato segue i limiti dell'elenco dell'app;
 * - la copia della password è azzerata anche quando la callback lancia;
 * - [FluidArchiveExtraction.fitsWriteTo] dice se la richiesta sta nei limiti di `writeTo`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E129ReviewTest {
  private val context = RuntimeEnvironment.getApplication()
  private val kit = R38ArchiveKit("r38rev")
  private lateinit var dir: File
  private val requests = mutableListOf<FluidArchiveExtraction>()

  @Before fun setUp() {
    dir = Files.createTempDirectory(context.cacheDir.toPath(), "r38rev-").toFile()
  }

  @After fun tearDown() {
    kit.uninstall()
    dir.deleteRecursively()
  }

  private fun appFamily(limits: FluidArchiveLimits = FluidArchiveLimits(), onRequest: suspend (FluidArchiveExtraction) -> Unit = {}) =
    FluidArchiveFamily(FluidArchiveStrings(), onExtract = { requests += it; onRequest(it) }, limits = limits)

  // ------------------------------------------------------------------------------------------------------------------
  // Bloccante 1: un elenco letto in parte non si estrae
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `un doppione oltre il tetto non arriva all'app - l'elenco in parte non si estrae`() {
    val items = List(ArchiveListingCeiling + 1) { ArchiveItem(it, "v$it", ArchiveKind.File, 1, null) } +
      listOf(ArchiveItem(ArchiveListingCeiling + 1, "V7", ArchiveKind.File, 1, null),
        ArchiveItem(ArchiveListingCeiling + 2, "v8/dentro.txt", ArchiveKind.File, 1, null))
    kit.decoder = { _, _ -> R38ListedDecoder(ArchiveIndex("ZIP", null, 10L shl 20, items, ArchiveProtection.None, null)) }
    kit.install(appFamily())
    val document = kit.open(context, r38Zip(File(dir, "enorme.zip"), "x" to ByteArray(1)))
    val session = kit.session(document)
    assertEquals(ArchiveProblem.Limit, session.index.problem)
    assertFalse("niente «Estrai tutto»", session.canExport)
    assertFalse("niente «Seleziona»", session.canSelect)
    // Anche forzando la selezione, niente arriva all'app.
    session.startSelection()
    session.toggle(session.index.items[7])
    session.toggle(session.index.items[8])
    session.requestExtractSelected()
    session.requestExport()
    session.r38Settle()
    assertTrue("all'app: ${requests.map { r -> r.files.map { it.path } }}", requests.isEmpty())
    document.close()
  }

  @Test fun `un elenco fermato da un peso negativo non si estrae`() {
    // Il lettore nativo ferma l'elenco con Limit su un peso negativo: le voci lette restano, il problema anche.
    val items = listOf(ArchiveItem(0, "a.txt", ArchiveKind.File, 1, null), ArchiveItem(1, "b.txt", ArchiveKind.File, 1, null))
    kit.decoder = { _, _ -> R38ListedDecoder(ArchiveIndex("ZIP", null, 100, items, ArchiveProtection.None, ArchiveProblem.Limit)) }
    kit.install(appFamily())
    val document = kit.open(context, r38Zip(File(dir, "negativo.zip"), "x" to ByteArray(1)))
    val session = kit.session(document)
    assertFalse(session.canExport)
    assertFalse(session.canSelect)
    try {
      ArchiveGuard.preflight(session.index, session.index.items.take(1), null, null)
      fail()
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Minore 5: l'anteprima di una voce piccola dopo una grande
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `l'anteprima di una nota dopo una voce oltre 128 MiB si apre`() {
    val zip = r38Zip(File(dir, "misto.zip"), "film.mkv" to ByteArray(8), "nota.txt" to "ciao".toByteArray())
    kit.decoder = { file, _ -> LimitedZipDecoder(file, mapOf("film.mkv" to 200L * 1024 * 1024)) }
    kit.install(appFamily())
    val document = kit.open(context, zip)
    val session = kit.session(document)
    session.requestOpen(session.index.items.single { it.path == "nota.txt" })
    session.r38Settle()
    assertNull("nessun problema: ${session.problem}", session.problem)
    assertNotNull("l'anteprima della nota si apre", session.preview)
    session.dismissPreview()
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Minore 9: lo sblocco dell'elenco di un 7z cifrato segue i limiti dell'elenco
  // ------------------------------------------------------------------------------------------------------------------

  private fun lockedSevenZip(): Pair<File, ArchiveIndex> {
    val file = File(dir, "intestazioni.7z").apply { writeBytes(File("src/androidTest/assets/7z-intestazioni.7z").readBytes()) }
    return file to ArchiveIndex("7z", null, file.length(), emptyList(), ArchiveProtection.SevenZipHeaders, null,
      sevenZipFallback = true)
  }

  @Test fun `SevenZipAes unlock tiene i limiti del visore e lascia passare quelli dell'app`() = runBlocking<Unit> {
    assumeTrue(SevenZipAes.available)
    val (file, listed) = lockedSevenZip()
    val tiny = FluidArchiveLimits(maxEntryBytes = 1, maxEntries = 1)
    try {
      SevenZipAes.unlock(FluidViewerSource.of(file), listed, "archivio-prova".toCharArray(), tiny)
      fail("coi limiti del visore si ferma")
    } catch (e: ArchiveReadFailure) {
      assertEquals(ArchiveProblem.Limit, e.problem)
    }
    val unlocked = SevenZipAes.unlock(FluidViewerSource.of(file), listed, "archivio-prova".toCharArray(),
      ArchiveGuard.listing(tiny, appManaged = true))
    assertTrue(unlocked.items.isNotEmpty())
  }

  @Test fun `la pagina sblocca un 7z cifrato coi limiti dell'app e lo passa all'app`() {
    assumeTrue(SevenZipAes.available)
    val (file, listed) = lockedSevenZip()
    kit.decoder = { _, _ -> R38ListedDecoder(listed) }
    kit.install(appFamily(FluidArchiveLimits(maxEntryBytes = 1, maxEntries = 1)))
    val document = kit.open(context, file)
    val session = kit.session(document)
    assertTrue(session.canUnlockHeaders)
    session.requestUnlock()
    session.submitPassword("archivio-prova".toCharArray())
    session.r38Settle()
    assertNull("sblocco: ${session.problem}", session.problem)
    assertTrue(session.index.items.isNotEmpty())
    session.requestExport()
    session.r38Settle()
    assertNull("richiesta: ${session.problem}", session.problem)
    assertEquals(session.index.tree.extractable.map { it.path }, requests.single().files.map { it.path })
    assertFalse("oltre i limiti di writeTo", requests.single().fitsWriteTo)
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Minore 3: la prova della password si ferma presto
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `la prova della password non legge tutta una voce da 2 GiB prima di chiamare l'app`() {
    val size = 2L shl 30
    val read = AtomicLong()
    var readAtCallback = -1L
    val index = ArchiveIndex("ZIP", null, 1L shl 20,
      listOf(ArchiveItem(0, "film.enc", ArchiveKind.File, size, null, encrypted = true)), ArchiveProtection.Entries, null)
    kit.decoder = { _, _ ->
      object : ArchiveDecoder {
        override suspend fun index(encoding: ArchiveEncoding) = index
        override suspend fun extract(items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray?,
          write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit) {
          if (password == null || String(password) != "giusta") throw ArchiveProblem.WrongPassword.error()
          val chunk = ByteArray(1 shl 20)
          for (item in items) write(item) { out ->
            var left = item.bytes!!
            while (left > 0) {
              val n = minOf(left, chunk.size.toLong()).toInt()
              out.write(chunk, 0, n)
              read.addAndGet(n.toLong())
              left -= n
            }
          }
        }
      }
    }
    kit.install(appFamily { readAtCallback = read.get() })
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "x" to ByteArray(1)))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("giusta".toCharArray())
    session.r38Settle()
    assertNull("nessun problema: ${session.problem}", session.problem)
    assertTrue("letti prima della callback: $readAtCallback", readAtCallback in 1..ArchivePasswordProbeBytes + (1 shl 20))
    // Sbagliata: il decodificatore lo dice subito, e l'app non è chiamata.
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Minore 9: la password azzerata anche con un'eccezione
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `la copia della password e' azzerata anche quando la callback lancia`() {
    kit.install(appFamily { throw java.io.IOException("foglio rotto") })
    val document = kit.open(context, r38Zip(File(dir, "cifrato.zip"), "segreto.enc" to "s".toByteArray()))
    val session = kit.session(document)
    session.requestExport()
    session.r38Settle()
    session.submitPassword("giusta".toCharArray())
    session.r38Settle()
    val done = requests.single()
    assertNull(done.password())
    val kept = FluidArchiveExtraction::class.java.getDeclaredField("secret").apply { isAccessible = true }.get(done) as CharArray
    assertTrue(kept.isNotEmpty() && kept.all { it == '\u0000' })
    assertEquals(ArchiveProblem.Unreadable, session.problem)
    assertFalse(done.accepted())
    document.close()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Minore 6: fitsWriteTo
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `fitsWriteTo dice se la richiesta sta nei limiti di writeTo`() {
    kit.install(appFamily())
    val first = kit.open(context, r38Zip(File(dir, "piccolo.zip"), "a.txt" to "a".toByteArray()))
    val small = kit.session(first)
    small.requestExport()
    small.r38Settle()
    assertTrue(requests.last().fitsWriteTo)
    val second = kit.open(context, r38Zip(File(dir, "bomba.zip"), "zeri.bin" to ByteArray(5 * 1024 * 1024)))
    val bomb = kit.session(second)
    bomb.requestExport()
    bomb.r38Settle()
    assertFalse("1.000:1 è oltre i 200:1 di writeTo", requests.last().fitsWriteTo)
    assertTrue("toString: ${requests.last()}", "fitsWriteTo=false" in requests.last().toString())
    first.close()
    second.close()
  }

  private fun fail(message: String = "doveva fermarsi"): Nothing = throw AssertionError(message)
}

/**
 * Uno ZIP sul JVM che, come il lettore nativo, conta i pesi dichiarati di **tutte** le voci fino a quella chiesta (anche
 * quelle saltate) contro i limiti che gli si danno; [declared] i pesi che dichiara (veri o no).
 */
internal class LimitedZipDecoder(private val file: File, private val declared: Map<String, Long>) : ArchiveDecoder {
  private val naive = NaiveZipDecoder(file, declared.mapValues { it.value })

  override suspend fun index(encoding: ArchiveEncoding): ArchiveIndex = naive.index(encoding)

  override suspend fun extract(items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit) = extract(items, encoding, password, FluidArchiveLimits(), write)

  override suspend fun extract(items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray?, limits: FluidArchiveLimits,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit) {
    val all = ZipFile(file).use { zip -> zip.entries().toList().map { it.name to (declared[it.name] ?: it.size) } }
    val budget = ArchiveBudget(file.length(), limits)
    val last = items.maxOf { it.ordinal }
    for ((ordinal, entry) in all.withIndex()) {
      if (ordinal > last) break
      budget.checkRead(entry.second)
      if (items.none { it.ordinal == ordinal }) budget.addEntry(entry.second)
    }
    naive.extract(items, encoding, password, write)
  }
}
