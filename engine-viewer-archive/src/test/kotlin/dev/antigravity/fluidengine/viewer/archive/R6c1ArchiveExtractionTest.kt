package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * R6-C1 (`review/R6/w1/sol.md` 2) · Due estrazioni nella stessa cartella non si cancellano il lavoro. Prima la seconda,
 * aprendo la sua voce, toglieva «il file a metà lasciato da un processo ucciso» cercandolo per nome: era quello della prima,
 * ancora viva. La prima si fermava con un errore e restava solo il file della seconda, anche con «Rinomina». Ora i file a
 * metà sono di un lavoro, e si toglie solo quello di un lavoro che non c'è più (nessuno lo tiene: né un lavoro di questo
 * processo, né il lucchetto di un altro processo).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R6c1ArchiveExtractionTest {
  private lateinit var dir: File
  private lateinit var out: File

  @Before fun setUp() {
    dir = Files.createTempDirectory(RuntimeEnvironment.getApplication().cacheDir.toPath(), "r6c1-").toFile()
    out = File(dir, "destinazione").apply { mkdirs() }
  }

  @After fun tearDown() {
    dir.deleteRecursively()
  }

  @Test fun `due lavori intrecciati nella stessa cartella con Rinomina tengono tutti e due i file`() = runBlocking<Unit> {
    val one = zip("uno.zip", "README.txt" to "primo progetto", "uno.txt" to "solo nel primo")
    val two = zip("due.zip", "README.txt" to "secondo progetto")
    val first = FluidArchiveTarget.directory(out)
    val second = FluidArchiveTarget.directory(out)
    val written = CompletableDeferred<Unit>()
    val resume = CompletableDeferred<Unit>()
    // Il primo lavoro scrive README.txt per intero e si ferma prima di pubblicarlo; intanto il secondo fa tutto il suo.
    val paused = object : FluidArchiveTarget {
      override suspend fun open(entry: FluidArchiveEntry): OutputStream? = first.open(entry)
      override suspend fun completed(entry: FluidArchiveEntry) {
        if (entry.path == "README.txt") {
          written.complete(Unit)
          resume.await()
        }
        first.completed(entry)
      }
      override suspend fun abandoned(entry: FluidArchiveEntry) = first.abandoned(entry)
    }
    coroutineScope {
      val running = async(Dispatchers.IO) { open(one).use { it.extract(target = paused) } }
      withTimeout(10_000) { written.await() }
      open(two).use { it.extract(target = second) }
      resume.complete(Unit)
      running.await()
    }
    assertEquals(setOf("README.txt", "README (2).txt", "uno.txt"), tree(out))
    assertEquals(setOf("primo progetto", "secondo progetto"),
      setOf(File(out, "README.txt").readText(), File(out, "README (2).txt").readText()))
    assertTrue("nessun file a metà: ${hidden(out)}", hidden(out).isEmpty())
  }

  @Test fun `il file a meta' di un lavoro che non c'e' piu' si toglie, quello tenuto da un altro processo no`() = runBlocking<Unit> {
    // Un processo ucciso a metà di una voce: il file nascosto resta, nessuno lo tiene.
    val stale = File(out, ".README.txt.0123456789abcdef.fluid-part").apply { writeText("a metà") }
    // Un lavoro vivo di un altro processo: il suo file a metà ha il lucchetto (qui lo tiene la prova).
    val held = File(out, ".LEGGIMI.txt.fedcba9876543210.fluid-part").apply { writeText("in corso") }
    FileChannel.open(held.toPath(), StandardOpenOption.WRITE).use { channel ->
      val lock = channel.lock()
      try {
        open(zip("ripresa.zip", "README.txt" to "intero", "LEGGIMI.txt" to "anche lui"))
          .use { it.extract(target = FluidArchiveTarget.directory(out)) }
        assertFalse("il file a metà abbandonato è rimasto", stale.exists())
        assertTrue("il file a metà di un lavoro vivo è stato tolto", held.exists())
      } finally {
        lock.release()
      }
    }
    assertEquals("intero", File(out, "README.txt").readText())
    assertEquals("anche lui", File(out, "LEGGIMI.txt").readText())
  }

  private suspend fun open(file: File): FluidArchive = openArchive(FluidViewerSource.of(file), true, ArchiveFormat.Zip,
    NaiveZipDecoder(file), null, null, FluidArchiveLimits(), FluidArchiveStrings())

  private fun zip(name: String, vararg entries: Pair<String, String>): File {
    val file = File(dir, name)
    ZipOutputStream(file.outputStream()).use { zip ->
      for ((path, text) in entries) {
        zip.putNextEntry(ZipEntry(path).apply { time = 1_764_000_000_000L })
        zip.write(text.toByteArray())
        zip.closeEntry()
      }
    }
    return file
  }

  /** I file visibili sotto [root], con i percorsi relativi in avanti. */
  private fun tree(root: File): Set<String> = root.walkTopDown().filter { it.isFile && !it.name.startsWith(".") }
    .map { it.relativeTo(root).invariantSeparatorsPath }.toSet()

  private fun hidden(root: File): List<String> = root.walkTopDown().filter { it.isFile && it.name.endsWith(".fluid-part") }
    .map { it.name }.toList()
}
