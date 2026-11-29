package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * F8.33 · E-06 di Pampa Archive: l'archivio si riapre dopo una ripresa (lo stesso file o niente), si estraggono solo le
 * voci scelte, e l'estrazione non si fida del decodificatore. Sul JVM libarchive non si carica: qui il decodificatore è
 * uno ZIP **ingenuo di proposito** ([NaiveZipDecoder]: niente controlli su percorsi, pesi o limiti), e gli archivi di
 * prova, piccoli e ostili, nascono dentro la prova. Zip slip, zip bomb (dichiarata, bugiarda, senza peso), troppe voci,
 * nomi doppi, la password che manca o è sbagliata, il RAR protetto, il file cambiato fra una ripresa e l'altra,
 * l'annullamento a metà. Il ripiego vero dei 7z cifrati (Commons Compress) gira anche lui.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p33ArchiveExtractionTest {
  private lateinit var dir: File
  private lateinit var out: File

  @Before fun setUp() {
    dir = Files.createTempDirectory(RuntimeEnvironment.getApplication().cacheDir.toPath(), "f8p33-").toFile()
    out = File(dir, "destinazione").apply { mkdirs() }
  }

  @After fun tearDown() {
    dir.deleteRecursively()
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Zip slip
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `zip slip - i percorsi che escono restano fuori e niente si scrive fuori dalla destinazione`() = runBlocking<Unit> {
    val zip = zip("slip.zip", "buono.txt" to "ok", "../fuori.txt" to "no", "/assoluto.txt" to "no",
      "a/../../fuori2.txt" to "no", "..\\fuori3.txt" to "no", "c:/disco.txt" to "no")
    open(zip).use { archive ->
      assertEquals(listOf("buono.txt"), archive.entries.map { it.path })
      assertEquals(5, archive.skippedUnsafe)
      archive.extract(target = FluidArchiveTarget.directory(out))
      // Un percorso inventato dall'app non c'è nell'elenco: niente da estrarre.
      failure(FluidArchiveProblem.Changed) {
        archive.extract(listOf(FluidArchiveEntry("../fuori.txt", 2)), target = FluidArchiveTarget.directory(out))
      }
    }
    assertEquals(setOf("buono.txt"), tree(out))
    assertTrue("niente accanto alla destinazione: ${dir.list()?.toList()}", dir.listFiles()!!.none { it.name.startsWith("fuori") })
    // La cartella stessa controlla di nuovo, anche chiamata da sola.
    val target = FluidArchiveTarget.directory(out)
    for (path in listOf("../fuori.txt", "/assoluto.txt", "a/../../fuori.txt")) {
      val problem = try {
        target.open(FluidArchiveEntry(path, 2))?.close()
        null
      } catch (e: ArchiveReadFailure) {
        e.problem
      }
      assertEquals(path, ArchiveProblem.Unsafe, problem)
    }
  }

  @Test fun `zip slip - un collegamento che c'era gia' nella destinazione non porta fuori`() = runBlocking<Unit> {
    val outside = File(dir, "altrove").apply { mkdirs() }
    val link = File(out, "collegamento")
    val made = runCatching { Files.createSymbolicLink(link.toPath(), outside.toPath()) }.isSuccess
    assumeTrue("questo disco non crea collegamenti simbolici", made)
    val zip = zip("link.zip", "collegamento/dentro.txt" to "no")
    open(zip).use { archive ->
      failure(FluidArchiveProblem.Unsafe) { archive.extract(target = FluidArchiveTarget.directory(out)) }
    }
    assertEquals(emptyList<String>(), outside.list()!!.toList())
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Zip bomb e troppe voci
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `zip bomb dichiarata - si ferma prima di aprire un'uscita`() = runBlocking<Unit> {
    val zip = zipBytes("bomba.zip", "zeri.bin" to ByteArray(5 * 1024 * 1024))
    assertTrue("pochi KB compressi: ${zip.length()}", zip.length() < 64 * 1024)
    open(zip).use { archive ->
      failure(FluidArchiveProblem.Limit) { archive.extract(target = FluidArchiveTarget.directory(out)) }
    }
    assertEquals(emptySet<String>(), tree(out))
  }

  @Test fun `zip bomb che mente sul peso - si ferma al primo byte di troppo e non lascia niente`() = runBlocking<Unit> {
    val zip = zipBytes("bugiarda.zip", "zeri.bin" to ByteArray(5 * 1024 * 1024))
    open(zip, NaiveZipDecoder(zip, declared = mapOf("zeri.bin" to 100L))).use { archive ->
      assertEquals(100L, archive.entries.single().sizeBytes)
      failure(FluidArchiveProblem.Broken) { archive.extract(target = FluidArchiveTarget.directory(out)) }
    }
    assertEquals(emptySet<String>(), tree(out))
  }

  @Test fun `zip bomb senza peso dichiarato - si ferma al limite e non lascia niente`() = runBlocking<Unit> {
    val zip = zipBytes("senza-peso.zip", "zeri.bin" to ByteArray(5 * 1024 * 1024))
    open(zip, NaiveZipDecoder(zip, declared = mapOf("zeri.bin" to null))).use { archive ->
      assertNull(archive.entries.single().sizeBytes)
      failure(FluidArchiveProblem.Limit) { archive.extract(target = FluidArchiveTarget.directory(out)) }
    }
    assertEquals(emptySet<String>(), tree(out))
  }

  @Test fun `troppe voci - l'archivio non si estrae`() = runBlocking<Unit> {
    val zip = zip("tante.zip", *Array(51) { "voce-$it.txt" to "x" })
    open(zip, limits = FluidArchiveLimits(maxEntries = 50)).use { archive ->
      assertEquals(FluidArchiveProblem.Limit, archive.problem)
      failure(FluidArchiveProblem.Limit) { archive.extract(target = FluidArchiveTarget.directory(out)) }
    }
    assertEquals(emptySet<String>(), tree(out))
  }

  @Test fun `limiti alzati dall'app - un file grande e onesto passa`() = runBlocking<Unit> {
    val zip = zipBytes("grande.zip", "video.bin" to ByteArray(3 * 1024 * 1024) { (it % 251).toByte() })
    open(zip, limits = FluidArchiveLimits(maxEntryBytes = 8L shl 20, maxTotalBytes = 8L shl 20, maxRatio = 1_000)).use {
      it.extract(target = FluidArchiveTarget.directory(out))
    }
    assertEquals(3L * 1024 * 1024, File(out, "video.bin").length())
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Nomi doppi
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `nomi doppi nell'archivio - restano fuori tutti e due, e si dice quanti`() = runBlocking<Unit> {
    val zip = zip("doppi.zip", "Nota.txt" to "uno", "nota.txt" to "due", "x" to "file", "x/y.txt" to "dentro", "z.txt" to "z")
    open(zip).use { archive ->
      assertEquals(listOf("x/y.txt", "z.txt"), archive.entries.map { it.path })
      assertEquals(3, archive.skippedDuplicates)
      archive.extract(target = FluidArchiveTarget.directory(out))
      failure(FluidArchiveProblem.Changed) {
        archive.extract(listOf(FluidArchiveEntry("Nota.txt", 3)), target = FluidArchiveTarget.directory(out))
      }
    }
    assertEquals(setOf("x/y.txt", "z.txt"), tree(out))
  }

  @Test fun `nomi gia' usati nella destinazione - rinomina, sostituisce o salta, e mai un file a meta'`() = runBlocking<Unit> {
    val zip = zip("conflitti.zip", "z.txt" to "nuovo", "c/d.txt" to "dentro")
    File(out, "z.txt").writeText("vecchio")
    open(zip).use { it.extract(target = FluidArchiveTarget.directory(out, FluidArchiveConflict.Rename)) }
    assertEquals("vecchio", File(out, "z.txt").readText())
    assertEquals("nuovo", File(out, "z (2).txt").readText())

    open(zip).use { it.extract(target = FluidArchiveTarget.directory(out, FluidArchiveConflict.Rename)) }
    assertEquals("nuovo", File(out, "z (3).txt").readText())
    assertEquals("dentro", File(out, "c/d (2).txt").readText())

    val skipped = open(zip).use { it.extract(target = FluidArchiveTarget.directory(out, FluidArchiveConflict.Skip)) }
    assertEquals(listOf("z.txt", "c/d.txt"), skipped.skipped.map { it.path })
    assertEquals("vecchio", File(out, "z.txt").readText())

    open(zip).use { it.extract(target = FluidArchiveTarget.directory(out, FluidArchiveConflict.Replace)) }
    assertEquals("nuovo", File(out, "z.txt").readText())
    assertTrue("nessun file a metà: ${tree(out)}", tree(out).none { it.endsWith(".fluid-part") })
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Solo alcune voci
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `solo alcune voci - le scelte, con l'avanzamento voce per voce`() = runBlocking<Unit> {
    val zip = zip("scelte.zip", "a.txt" to "a", "b.txt" to "bb", "c/d.txt" to "ddd")
    val steps = mutableListOf<FluidArchiveProgress>()
    val result = open(zip).use { archive ->
      val chosen = archive.entries.filter { it.path != "a.txt" }
      archive.extract(chosen, target = FluidArchiveTarget.directory(out)) { steps += it }
    }
    assertEquals(setOf("b.txt", "c/d.txt"), tree(out))
    assertEquals(listOf("b.txt", "c/d.txt"), result.completed.map { it.path })
    assertEquals(5L, result.writtenBytes)
    assertEquals(listOf(0, 1, 2), steps.map { it.completedFiles })
    assertEquals(listOf(null, "b.txt", "c/d.txt"), steps.map { it.current?.path })
    assertTrue(steps.all { it.totalFiles == 2 })
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Password e RAR protetto
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `password - senza o sbagliata non si scrive niente, giusta si estrae tutto`() = runBlocking<Unit> {
    val zip = zip("cifrato.zip", "chiaro.txt" to "chiaro", "segreto.enc" to "segreto")
    open(zip).use { archive ->
      assertTrue(archive.needsPassword())
      assertFalse(archive.needsPassword(archive.entries.filter { !it.encrypted }))
      failure(FluidArchiveProblem.PasswordNeeded) { archive.extract(target = FluidArchiveTarget.directory(out)) }
      assertEquals(emptySet<String>(), tree(out))
      failure(FluidArchiveProblem.WrongPassword) {
        archive.extract(password = "sbagliata".toCharArray(), target = FluidArchiveTarget.directory(out))
      }
      assertEquals(emptySet<String>(), tree(out))
      assertFalse(archive.checkPassword("sbagliata".toCharArray()))
      assertTrue(archive.checkPassword("giusta".toCharArray()))
      archive.extract(password = "giusta".toCharArray(), target = FluidArchiveTarget.directory(out))
    }
    assertEquals(setOf("chiaro.txt", "segreto.enc"), tree(out))
  }

  @Test fun `RAR protetto - lo dice chiaro e non scrive niente`() = runBlocking<Unit> {
    val zip = zip("protetto.rar.zip", "prima.txt" to "uno", "seconda.txt" to "due")
    open(zip, NaiveZipDecoder(zip, protection = ArchiveProtection.Rar)).use { archive ->
      assertEquals(FluidArchiveProblem.RarProtected, archive.problem)
      val error = failure(FluidArchiveProblem.RarProtected) { archive.extract(target = FluidArchiveTarget.directory(out)) }
      assertEquals("Questo archivio RAR protetto non si apre qui", error.phrase)
      val forTransfers = error.transferFailure()
      assertEquals(FluidTransferFailure.Unsupported, forTransfers.kind)
      assertEquals("Questo archivio RAR protetto non si apre qui", forTransfers.phrase)
    }
    assertEquals(emptySet<String>(), tree(out))
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Riprese
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `ripresa - lo stesso file si riapre e si finisce, un file cambiato no`() = runBlocking<Unit> {
    val zip = zip("ripresa.zip", "a.txt" to "uno", "b.txt" to "due")
    val day = 1_764_000_000_000L
    zip.setLastModified(day)
    // La prima volta: si salva l'impronta, si estrae una voce, poi il processo «muore».
    val saved = open(zip).use { archive ->
      archive.extract(archive.entries.take(1), target = FluidArchiveTarget.directory(out))
      archive.fingerprint.encode()
    }
    val expected = FluidArchiveFingerprint.decode(saved) ?: error("impronta illeggibile: $saved")
    assertEquals(zip.length(), expected.sizeBytes)
    assertEquals(day, expected.modifiedAtMillis)

    // La ripresa con lo stesso file: si finisce.
    open(zip, expected = expected).use { archive ->
      archive.extract(archive.entries.filter { it.path == "b.txt" }, target = FluidArchiveTarget.directory(out))
    }
    assertEquals(setOf("a.txt", "b.txt"), tree(out))

    // Lo stesso nome, lo stesso peso e la stessa data, ma un contenuto diverso: è un altro file.
    zip("ripresa.zip", "a.txt" to "uno", "b.txt" to "tre")
    zip.setLastModified(day)
    assertEquals(expected.sizeBytes, zip.length())
    failure(FluidArchiveProblem.Changed) { open(zip, expected = expected).close() }

    // Una data diversa basta, e anche una revisione diversa.
    zip("ripresa.zip", "a.txt" to "uno", "b.txt" to "due")
    zip.setLastModified(day + 60_000L)
    failure(FluidArchiveProblem.Changed) { open(zip, expected = expected).close() }
    zip.setLastModified(day)
    val v1 = open(zip, revision = "v1").use { it.fingerprint }
    open(zip, revision = "v1", expected = v1).close()
    failure(FluidArchiveProblem.Changed) { open(zip, revision = "v2", expected = v1).close() }
  }

  @Test fun `l'impronta si salva e si rilegge, anche con una revisione strana`() {
    val print = FluidArchiveFingerprint(123L, 456L, "rev;con\tcose=strane", "a".repeat(64))
    assertEquals(print, FluidArchiveFingerprint.decode(print.encode()))
    assertEquals(FluidArchiveFingerprint(null, null, null, "b".repeat(64)),
      FluidArchiveFingerprint.decode(FluidArchiveFingerprint(null, null, null, "b".repeat(64)).encode()))
    assertNull(FluidArchiveFingerprint.decode("non è un'impronta"))
    assertNull(FluidArchiveFingerprint.decode("fa1;1;2;;corta"))
    // Una data che il provider non dice più non basta a dire che il file è cambiato; l'impronta del contenuto sì.
    assertTrue(print.matches(print.copy(modifiedAtMillis = null)))
    assertFalse(print.matches(print.copy(contents = "c".repeat(64))))
    assertFalse(print.matches(print.copy(sizeBytes = 124L)))
  }

  @Test fun `annullare a meta' toglie la voce a meta' e lascia quelle finite`() = runBlocking<Unit> {
    val zip = zipBytes("annulla.zip", "piccolo.txt" to "ciao".toByteArray(),
      "grande.bin" to ByteArray(2 * 1024 * 1024) { (it % 253).toByte() })
    open(zip, limits = FluidArchiveLimits(maxRatio = 1_000)).use { archive ->
      val directory = FluidArchiveTarget.directory(out)
      lateinit var job: Job
      val target = object : FluidArchiveTarget {
        override suspend fun open(entry: FluidArchiveEntry): OutputStream? = directory.open(entry)?.let { stream ->
          if (entry.path != "grande.bin") stream else object : FilterOutputStream(stream) {
            override fun write(b: ByteArray, off: Int, len: Int) {
              stream.write(b, off, len)
              job.cancel()
            }
          }
        }
        override suspend fun completed(entry: FluidArchiveEntry) = directory.completed(entry)
        override suspend fun abandoned(entry: FluidArchiveEntry) = directory.abandoned(entry)
      }
      val running = async(Dispatchers.IO, start = CoroutineStart.LAZY) { archive.extract(target = target) }
      job = running
      running.start()
      running.join()
      assertTrue(running.isCancelled)
    }
    assertEquals(setOf("piccolo.txt"), tree(out))
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Il ripiego vero dei 7z cifrati (Commons Compress)
  // ------------------------------------------------------------------------------------------------------------------

  @Test fun `7z con l'elenco cifrato - la password si chiede, sbagliata non scrive, giusta estrae`() = runBlocking<Unit> {
    assumeTrue(SevenZipAes.available)
    val file = File(dir, "intestazioni.7z").apply { writeBytes(File("src/androidTest/assets/7z-intestazioni.7z").readBytes()) }
    val listed = ArchiveIndex("7z", null, file.length(), emptyList(), ArchiveProtection.SevenZipHeaders, null,
      sevenZipFallback = true)
    val decoder = object : ArchiveDecoder {
      override suspend fun index(encoding: ArchiveEncoding) = listed
      override suspend fun extract(items: List<ArchiveItem>, encoding: ArchiveEncoding, password: CharArray?,
        write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit) = fail("i 7z cifrati passano dal ripiego")
    }
    val source = FluidViewerSource.of(file)
    openArchive(source, true, ArchiveFormat.SevenZip, decoder, null, null, FluidArchiveLimits(), FluidArchiveStrings()).use { archive ->
      assertTrue(archive.needsPasswordToList)
      assertNull(archive.problem)
      failure(FluidArchiveProblem.PasswordNeeded) { archive.extract(target = FluidArchiveTarget.directory(out)) }
      failure(FluidArchiveProblem.WrongPassword) { archive.unlock("sbagliata".toCharArray()) }
      archive.unlock("archivio-prova".toCharArray())
      assertFalse(archive.needsPasswordToList)
      assertTrue(archive.entries.isNotEmpty())
      failure(FluidArchiveProblem.WrongPassword) {
        archive.extract(password = "sbagliata".toCharArray(), target = FluidArchiveTarget.directory(out))
      }
      assertEquals(emptySet<String>(), tree(out))
      val result = archive.extract(password = "archivio-prova".toCharArray(), target = FluidArchiveTarget.directory(out))
      assertEquals(archive.entries.map { it.path }.toSet(), tree(out))
      for (entry in result.completed) assertEquals(entry.path, entry.sizeBytes, File(out, entry.path).length())
    }
  }

  // ------------------------------------------------------------------------------------------------------------------
  // Attrezzi
  // ------------------------------------------------------------------------------------------------------------------

  private suspend fun open(
    file: File,
    decoder: ArchiveDecoder = NaiveZipDecoder(file),
    limits: FluidArchiveLimits = FluidArchiveLimits(),
    revision: String? = null,
    expected: FluidArchiveFingerprint? = null,
  ): FluidArchive = openArchive(FluidViewerSource.of(file), true, ArchiveFormat.Zip, decoder, revision, expected, limits,
    FluidArchiveStrings())

  private suspend fun failure(expected: FluidArchiveProblem, block: suspend () -> Unit): FluidArchiveException {
    try {
      block()
    } catch (e: FluidArchiveException) {
      assertEquals(e.message, expected, e.problem)
      return e
    }
    fail("doveva fermarsi con $expected")
    error("non arriva")
  }

  private fun zip(name: String, vararg entries: Pair<String, String>): File =
    zipBytes(name, *entries.map { it.first to it.second.toByteArray() }.toTypedArray())

  private fun zipBytes(name: String, vararg entries: Pair<String, ByteArray>): File {
    val file = File(dir, name)
    ZipOutputStream(file.outputStream()).use { zip ->
      for ((path, bytes) in entries) {
        zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
        zip.write(bytes)
        zip.closeEntry()
      }
    }
    return file
  }

  /** I file sotto [root], con i percorsi relativi in avanti. */
  private fun tree(root: File): Set<String> = root.walkTopDown().filter { it.isFile }
    .map { it.relativeTo(root).invariantSeparatorsPath }.toSet()
}

/**
 * Un decodificatore ZIP sul JVM, **ingenuo di proposito**: prende i percorsi come sono, si fida dei pesi che gli si
 * dicono ([declared]) e non conta niente. Simula la cifratura (le voci `.enc`, con la password «giusta») e la protezione
 * di un RAR ([protection]), come libarchive la riporta.
 */
internal class NaiveZipDecoder(
  private val file: File,
  private val declared: Map<String, Long?> = emptyMap(),
  private val protection: ArchiveProtection = ArchiveProtection.None,
) : ArchiveDecoder {
  override suspend fun index(encoding: ArchiveEncoding): ArchiveIndex = ZipFile(file).use { zip ->
    val items = zip.entries().toList().mapIndexed { ordinal, entry ->
      val folder = entry.isDirectory
      ArchiveItem(ordinal, entry.name.trimEnd('/'), if (folder) ArchiveKind.Folder else ArchiveKind.File,
        if (folder) null else if (entry.name in declared) declared[entry.name] else entry.size.takeIf { it >= 0 },
        entry.time / 1000, encrypted = entry.name.endsWith(".enc"))
    }
    val encrypted = items.any { it.encrypted }
    ArchiveIndex("ZIP", null, file.length(), items, if (encrypted) ArchiveProtection.Entries else protection, null)
  }

  override suspend fun extract(
    items: List<ArchiveItem>,
    encoding: ArchiveEncoding,
    password: CharArray?,
    write: suspend (ArchiveItem, suspend (OutputStream) -> Unit) -> Unit,
  ) = ZipFile(file).use { zip ->
    val entries = zip.entries().toList()
    for (item in items.sortedBy { it.ordinal }) {
      val entry = entries[item.ordinal]
      if (item.encrypted) {
        if (password == null) throw ArchiveProblem.Locked.error()
        if (String(password) != "giusta") throw ArchiveProblem.WrongPassword.error()
      }
      write(item) { sink ->
        zip.getInputStream(entry).use { input ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            sink.write(buffer, 0, n)
          }
        }
      }
    }
  }
}
