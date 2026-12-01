package dev.antigravity.fluidengine.viewer.pdf

import android.system.ErrnoException
import android.system.OsConstants
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.31c · Il PDF da un descrittore proxy (il NAS e la cassaforte di Pampa Archive), le regole provate sulla JVM:
 * - la guardia conta il tempo **senza leggere**, non il tempo totale: un file lento non è un PDF ostile;
 * - una lettura che fallisce per un attimo si ritenta; la revoca (`EACCES`) no;
 * - PDFium legge da blocchi in memoria (meno giri fino al fornitore), ma la prova «si legge ancora?» va al file.
 *
 * Il processo isolato e il binder veri sono nelle prove sul dispositivo (`FluidPdfDeviceTest`, `F8p31cProxyDeviceTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p31cPdfReadTest {
  private val limits = PdfGuard.Limits(idleMillis = 30_000, stalledReadMillis = 90_000, callMillis = 300_000)

  @Test
  fun `the guard stops an engine that spins without reading, as before`() {
    assertEquals(0, PdfGuard.verdict(now = 50_000, busySince = 0, readingSince = 0, lastProgress = 0, limits = limits))
    assertEquals(0, PdfGuard.verdict(now = 29_000, busySince = 0 + 1, readingSince = 0, lastProgress = 0, limits = limits))
    assertEquals(PdfProtocol.ExitReason.Idle, PdfGuard.verdict(now = 31_002, busySince = 1, readingSince = 0, lastProgress = 0, limits = limits))
    // Ha letto all'inizio, poi gira a vuoto: conta dall'ultima lettura.
    assertEquals(PdfProtocol.ExitReason.Idle, PdfGuard.verdict(now = 70_001, busySince = 1, readingSince = 0, lastProgress = 40_000, limits = limits))
    assertFalse(PdfGuard.slowFile(PdfProtocol.ExitReason.Idle))
  }

  @Test
  fun `a slow file that keeps reading is not mistaken for a hostile one`() {
    // La regola di F8.31 (30 s in tutto) avrebbe fermato il motore qui: 2 minuti di letture lente, una ogni 5 s.
    for (now in 31_000L..120_000L step 5_000L) {
      assertEquals("a $now ms", 0, PdfGuard.verdict(now, busySince = 1, readingSince = 0, lastProgress = now - 4_000, limits = limits))
    }
    // Dentro una lettura lunga (il NAS che risponde dopo 15 s, ritentato): non è il motore che gira a vuoto.
    assertEquals(0, PdfGuard.verdict(now = 80_000, busySince = 1, readingSince = 10_000, lastProgress = 9_000, limits = limits))
  }

  @Test
  fun `a read that never comes back and a call that never ends are the file's fault`() {
    assertEquals(PdfProtocol.ExitReason.StalledRead,
      PdfGuard.verdict(now = 100_001, busySince = 1, readingSince = 10_000, lastProgress = 9_000, limits = limits))
    assertEquals(PdfProtocol.ExitReason.TooLong,
      PdfGuard.verdict(now = 300_002, busySince = 1, readingSince = 0, lastProgress = 300_000, limits = limits))
    assertTrue(PdfGuard.slowFile(PdfProtocol.ExitReason.StalledRead))
    assertTrue(PdfGuard.slowFile(PdfProtocol.ExitReason.TooLong))
  }

  /** Un file finto: [script] dice, lettura per lettura, se rispondere coi byte (null) o con un errore (l'errno). */
  private class FakeFile(val bytes: ByteArray, script: List<Int?> = emptyList()) : PdfPread {
    val pending = ArrayDeque(script)
    var calls = 0
    var longest = 0
    var failAlways: Int? = null

    override fun read(buffer: ByteArray, at: Int, length: Int, offset: Long): Int {
      calls++
      longest = maxOf(longest, length)
      (failAlways ?: pending.removeFirstOrNull())?.let { throw ErrnoException("pread", it) }
      val n = minOf(length.toLong(), bytes.size - offset).toInt().coerceAtLeast(0)
      System.arraycopy(bytes, offset.toInt(), buffer, at, n)
      return n
    }
  }

  private val bytes = ByteArray(1_200_000) { (it * 31 + 7).toByte() }

  @Test
  fun `a passing read error is retried and a revocation is not`() {
    val sleeps = ArrayList<Long>()
    val once = FakeFile(bytes, listOf(OsConstants.EIO))
    val buffer = ByteArray(10)
    assertEquals(10, PdfRead.pread(once, buffer, 0, 10, 100, sleep = { sleeps += it }))
    assertArrayEquals(bytes.copyOfRange(100, 110), buffer)
    assertEquals(listOf(250L), sleeps)

    sleeps.clear()
    val always = FakeFile(bytes).apply { failAlways = OsConstants.EIO }
    try {
      PdfRead.pread(always, buffer, 0, 10, 0, sleep = { sleeps += it })
      fail("tre EIO di fila: la lettura fallisce")
    } catch (e: ErrnoException) {
      assertEquals(OsConstants.EIO, e.errno)
    }
    assertEquals("il primo tentativo e due ritentati", 3, always.calls)
    assertEquals(listOf(250L, 1_000L), sleeps)

    sleeps.clear()
    val revoked = FakeFile(bytes).apply { failAlways = OsConstants.EACCES }
    try {
      PdfRead.pread(revoked, buffer, 0, 10, 0, sleep = { sleeps += it })
      fail("la revoca non si ritenta")
    } catch (e: ErrnoException) {
      assertEquals(OsConstants.EACCES, e.errno)
    }
    assertEquals(1, revoked.calls)
    assertTrue(sleeps.isEmpty())
    assertTrue(PdfRead.transient(OsConstants.EINTR))
    assertTrue(PdfRead.transient(OsConstants.ETIMEDOUT))
    assertFalse(PdfRead.transient(OsConstants.EPERM))
    assertFalse(PdfRead.transient(OsConstants.EBADF))
  }

  @Test
  fun `small reads come from blocks, big reads go straight to the file`() {
    val file = FakeFile(bytes)
    val reader = PdfFileReader(file, bytes.size.toLong(), PdfIo(), sleep = { })
    val small = ByteArray(512)
    assertEquals(512, reader.read(0, small, 512))
    assertEquals(512, reader.read(20_000, small, 512))
    assertArrayEquals(bytes.copyOfRange(20_000, 20_512), small)
    assertEquals("due letture piccole nello stesso blocco: un giro solo fino al file", 1, file.calls)
    // A cavallo di due blocchi.
    val across = ByteArray(1_000)
    assertEquals(1_000, reader.read(PdfFileReader.BlockSize - 500L, across, 1_000))
    assertArrayEquals(bytes.copyOfRange(PdfFileReader.BlockSize - 500, PdfFileReader.BlockSize + 500), across)
    assertEquals(2, file.calls)
    val big = ByteArray(PdfFileReader.BlockSize)
    assertEquals(big.size, reader.read(200_000, big, big.size))
    assertArrayEquals(bytes.copyOfRange(200_000, 200_000 + big.size), big)
    assertEquals(3, file.calls)
    // Fuori dal file: un errore, mai byte inventati.
    assertEquals(-1, reader.read(bytes.size - 10L, small, 512))
  }

  @Test
  fun `a big read goes to the file in pieces, each one marking its progress`() {
    // Una foto da 1 MB in un colpo solo: per un proxy sono decine di giri fino al fornitore. A pezzi da 256 KiB, la guardia
    // vede l'avanzamento fra un pezzo e l'altro invece di una lettura sola che non finisce mai.
    val file = FakeFile(bytes)
    val io = PdfIo()
    val reader = PdfFileReader(file, bytes.size.toLong(), io, sleep = { })
    val big = ByteArray(1_000_000)
    assertEquals(big.size, reader.read(100_000, big, big.size))
    assertArrayEquals(bytes.copyOfRange(100_000, 1_100_000), big)
    assertEquals(PdfRead.MaxPread, file.longest)
    assertEquals(4, file.calls)
    assertEquals("finita la lettura, nessuna in corso", 0L, io.readingSince.get())
  }

  @Test
  fun `a read that keeps failing is counted, marks the document to reopen, and recovers`() {
    val file = FakeFile(bytes)
    val reader = PdfFileReader(file, bytes.size.toLong(), PdfIo(), sleep = { })
    val buffer = ByteArray(100)
    file.failAlways = OsConstants.EIO
    assertEquals(-1, reader.read(70_000, buffer, 100))
    assertEquals(1, reader.failures.get())
    assertTrue("il documento si riapre prima della domanda dopo", reader.dirty)
    assertNull("un errore passeggero non è una revoca", reader.revoked)
    file.failAlways = null
    assertEquals(100, reader.read(70_000, buffer, 100))
    assertArrayEquals(bytes.copyOfRange(70_000, 70_100), buffer)
    // La revoca si ricorda.
    file.failAlways = OsConstants.EACCES
    assertEquals(-1, reader.read(150_000, buffer, 100))
    assertEquals(OsConstants.EACCES, reader.revoked)
  }

  @Test
  fun `the readable check goes to the file, not to the blocks`() {
    val file = FakeFile(bytes)
    val reader = PdfFileReader(file, bytes.size.toLong(), PdfIo(), sleep = { })
    assertEquals(16, reader.read(0, ByteArray(16), 16))
    assertTrue(reader.probe() is PdfRead.State.Ok)
    // La cassaforte si chiude: i blocchi in memoria leggerebbero ancora, la prova no.
    file.failAlways = OsConstants.EACCES
    assertEquals(16, reader.read(0, ByteArray(16), 16))
    val state = reader.probe()
    assertTrue("$state", state is PdfRead.State.Revoked)
    assertEquals(OsConstants.EACCES, reader.revoked)
    file.failAlways = OsConstants.EIO
    assertTrue(PdfRead.probe(file, sleep = { }) is PdfRead.State.Transient)
  }

  @Test
  fun `the guard sees a read in progress and when the last one ended`() {
    val io = PdfIo()
    assertEquals(0L, io.readingSince.get())
    io.begin()
    io.begin()
    assertTrue(io.readingSince.get() > 0L)
    io.end()
    assertTrue("una lettura è ancora in corso", io.readingSince.get() > 0L)
    io.end()
    assertEquals(0L, io.readingSince.get())
    assertTrue(io.lastProgress.get() > 0L)
  }
}
