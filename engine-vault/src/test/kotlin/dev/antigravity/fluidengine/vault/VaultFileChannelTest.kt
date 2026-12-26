package dev.antigravity.fluidengine.vault

import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * F8.32 · La cassaforte che si legge a pezzi: il canale a intervalli sopra il formato `"FVS1"` di sempre, i pezzi
 * manomessi, e le letture aperte che si fermano quando la sezione si chiude.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultFileChannelTest {
  @get:Rule val tmp = TemporaryFolder()

  private val io = Executors.newSingleThreadExecutor { Thread(it, "vault-io") }.asCoroutineDispatcher()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val keystore = MemoryVaultKeystore()

  @After fun stop() {
    scope.cancel()
    io.close()
  }

  private fun vault(dir: File = tmp.newFolder(), clock: () -> Long = { System.nanoTime() / 1_000_000 }, timerScope: CoroutineScope = scope) =
    FluidVault.create(dir = dir, keystore = keystore, clock = clock, scope = timerScope, io = io, secretIterations = 1_000)

  /** Scrive [plain] nel file [name] della sezione con pezzi da [segmentSize] byte (lo scrittore di sempre, `SegmentedOutput`). */
  private suspend fun writeWithSegments(section: VaultSection, name: String, plain: ByteArray, segmentSize: Int) {
    val key = section.withKey { it.copyOf() }
    try {
      val target = section.file(name).file
      target.parentFile!!.mkdirs()
      target.writeBytes(vaultFileBytesForTests(key, name, plain, segmentSize))
    } finally {
      key.fill(0)
    }
  }

  private fun VaultFileChannel.readAll(): ByteArray {
    val out = ByteArray(size().toInt())
    var at = 0
    while (at < out.size) {
      val n = readAt(at.toLong(), out, at, out.size - at)
      assertTrue("readAt non torna indietro: $n", n > 0)
      at += n
    }
    return out
  }

  // --- intervalli a caso ------------------------------------------------------------------------------------------

  @Test fun `intervalli a caso danno gli stessi byte del file in chiaro, per ogni grandezza di file e di pezzo`() = runBlocking {
    val random = Random(32)
    val section = vault().section()
    val segmentSizes = listOf(16, 17, 64, 1000, 4096)
    for (segmentSize in segmentSizes) {
      val lengths = listOf(0, 1, segmentSize - 1, segmentSize, segmentSize + 1, 3 * segmentSize + 17, random.nextInt(50 * segmentSize))
      for (length in lengths) {
        val plain = random.nextBytes(length)
        val name = "f-$segmentSize-$length"
        writeWithSegments(section, name, plain, segmentSize)
        section.file(name).openChannel().use { channel ->
          assertEquals("grandezza di $name", length.toLong(), channel.size())
          repeat(200) {
            val position = random.nextLong(0, length + 2L * segmentSize + 1)
            val count = random.nextInt(0, 3 * segmentSize + 2)
            val buffer = ByteArray(count + 4)
            val n = channel.readAt(position, buffer, 2, count)
            val expected = if (position >= length || count == 0) {
              if (count == 0) 0 else -1
            } else {
              minOf(count.toLong(), length - position).toInt()
            }
            assertEquals("$name da $position per $count", expected, n)
            if (n > 0) assertArrayEquals("$name da $position per $count", plain.copyOfRange(position.toInt(), position.toInt() + n), buffer.copyOfRange(2, 2 + n))
          }
          // Avanti e indietro con la posizione, con buffer di tante grandezze.
          repeat(100) {
            val position = random.nextLong(0, length + 3L)
            channel.position(position)
            val dst = ByteBuffer.allocate(random.nextInt(1, 2 * segmentSize + 3))
            val n = channel.read(dst)
            if (position >= length) {
              assertEquals(-1, n)
            } else {
              assertEquals(minOf(dst.capacity().toLong(), length - position).toInt(), n)
              assertArrayEquals(plain.copyOfRange(position.toInt(), position.toInt() + n), dst.array().copyOf(n))
              assertEquals(position + n, channel.position())
            }
          }
          channel.position(0)
          assertArrayEquals("tutto in fila con il flusso", plain, channel.asInputStream().readBytes())
        }
      }
    }
    assertEquals("nessuna lettura aperta rimasta", 0, section.openReaders)
  }

  @Test fun `si decifrano solo i pezzi che servono, mai quelli prima`() = runBlocking {
    val section = vault().section()
    val plain = Random(5).nextBytes(16 * VaultFile.SegmentSize + 123) // 17 pezzi da 64 KiB, lo scrittore di serie
    section.file("video.mp4").write(plain)
    section.file("video.mp4").openChannel().use { channel ->
      assertEquals("all'apertura solo l'ultimo pezzo, che autentica la grandezza", 1, channel.decryptedSegments)
      val tail = ByteArray(100)
      channel.readAt(channel.size() - 100, tail)
      assertArrayEquals(plain.copyOfRange(plain.size - 100, plain.size), tail)
      assertEquals("la coda era già pronta", 1, channel.decryptedSegments)
      val middle = ByteArray(10)
      channel.readAt(7L * VaultFile.SegmentSize + 5, middle)
      assertArrayEquals(plain.copyOfRange(7 * VaultFile.SegmentSize + 5, 7 * VaultFile.SegmentSize + 15), middle)
      assertEquals("il pezzo 7 da solo, senza i sette prima", 2, channel.decryptedSegments)
      channel.readAt(7L * VaultFile.SegmentSize + 900, middle)
      assertEquals("lo stesso pezzo non si decifra due volte di fila", 2, channel.decryptedSegments)
      val across = ByteArray(200)
      channel.readAt(4L * VaultFile.SegmentSize - 100, across)
      assertArrayEquals(plain.copyOfRange(4 * VaultFile.SegmentSize - 100, 4 * VaultFile.SegmentSize + 100), across)
      assertEquals("a cavallo di due pezzi, due pezzi", 4, channel.decryptedSegments)
      // Il flusso salta senza decifrare.
      channel.position(0)
      val input = channel.asInputStream()
      assertEquals(10L * VaultFile.SegmentSize, input.skip(10L * VaultFile.SegmentSize))
      assertEquals(plain[10 * VaultFile.SegmentSize].toInt() and 0xFF, input.read())
      assertEquals("lo skip non ha decifrato i dieci pezzi saltati", 5, channel.decryptedSegments)
      input.mark(0)
      val first = ByteArray(50).also { input.read(it) }
      input.reset()
      val again = ByteArray(50).also { input.read(it) }
      assertArrayEquals(first, again)
      assertEquals(plain.size - 10 * VaultFile.SegmentSize - 1 - 50, input.available())
    }
  }

  // --- il formato di sempre ---------------------------------------------------------------------------------------

  @Test fun `un file scritto prima di F8_32 si legge a intervalli, senza riscriverlo`() = runBlocking {
    // I byte di un file "FVS1" fatti con javax.crypto da un programma a parte, dallo schema scritto nel KDoc di VaultFile
    // (HKDF-SHA256 col sale e il nome, AES-256-GCM, nonce prefisso ‖ numero ‖ ultimo, intestazione come dati associati):
    // pezzi da 32 byte, 100 byte in chiaro, chiave della sezione finta 0xA0..0xBF.
    val stored = (
      "465653310000002001080f161d242b323940474e555c636a09080706050403ba2b6141aa2e5bfec451773c379422baafe0c3a0dc8204c07e8bca92" +
        "c9c756e2bb3d628364f6d6fce9077d4c09d88f8b4a78c944db9423f98ccb1bc347b725cd021480ae03b6e14d223f77337787b210b6e57ff9a4" +
        "eaf69c08ffb330a36bdfeba5118b125c4d47d9214d855bc7ed4674f90a53b75b9a8c73a72035d941d803a20b8e649c0a11b12aaa0b8e3bdb36" +
        "cb9d9c724c73cd846037e1ccb7c870cb${""}d95fb88d18b9"
      ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val sectionKey = ByteArray(32) { (0xA0 + it).toByte() }
    val plain = ByteArray(100) { (it * 3 + 11).toByte() }
    assertArrayEquals("lo stream di sempre lo legge", plain, vaultFileReadForTests(sectionKey, "vecchio.bin", stored))
    val file = tmp.newFile("vecchio.bin.fvs").apply { writeBytes(stored) }
    VaultFileChannel.open(vault().section(), "vecchio.bin", file, sectionKey).use { channel ->
      assertEquals(100L, channel.size())
      assertArrayEquals(plain, channel.readAll())
      val piece = ByteArray(40)
      assertEquals(40, channel.readAt(30, piece))
      assertArrayEquals(plain.copyOfRange(30, 70), piece)
    }
  }

  // --- pezzi manomessi ---------------------------------------------------------------------------------------------

  @Test fun `un pezzo toccato si scopre quando si legge, e gli altri restano leggibili`() = runBlocking {
    val section = vault().section()
    val segment = 100
    val plain = Random(9).nextBytes(10 * segment)
    writeWithSegments(section, "nota", plain, segment)
    val disk = section.file("nota").file
    val good = disk.readBytes()
    val stride = segment + 16
    val header = VaultFile.HeaderBytes
    disk.writeBytes(good.copyOf().also { it[header + 4 * stride + 7] = (it[header + 4 * stride + 7].toInt() xor 1).toByte() })
    section.file("nota").openChannel().use { channel ->
      val buffer = ByteArray(segment)
      assertEquals(segment, channel.readAt(3L * segment, buffer))
      assertArrayEquals(plain.copyOfRange(3 * segment, 4 * segment), buffer)
      expectCorrupt { channel.readAt(4L * segment + 50, ByteArray(1)) }
      expectCorrupt { channel.readAt(3L * segment + 90, ByteArray(20)) } // a cavallo
      assertEquals(segment, channel.readAt(5L * segment, buffer))
      assertArrayEquals(plain.copyOfRange(5 * segment, 6 * segment), buffer)
      expectCorrupt { channel.asInputStream().also { channel.position(0) }.readBytes() }
    }
    // Due pezzi scambiati: si leggono solo i loro vicini.
    val swapped = good.copyOf()
    System.arraycopy(good, header + 2 * stride, swapped, header + 3 * stride, stride)
    System.arraycopy(good, header + 3 * stride, swapped, header + 2 * stride, stride)
    disk.writeBytes(swapped)
    section.file("nota").openChannel().use { channel ->
      expectCorrupt { channel.readAt(2L * segment, ByteArray(1)) }
      expectCorrupt { channel.readAt(3L * segment, ByteArray(1)) }
      assertEquals(1, channel.readAt(1L * segment, ByteArray(1)))
    }
  }

  @Test fun `un file accorciato, allungato, con l'intestazione toccata, rinominato o di un'altra sezione non si apre`() = runBlocking {
    val vault = vault()
    val section = vault.section()
    val segment = 64
    val plain = Random(11).nextBytes(5 * segment + 20)
    writeWithSegments(section, "atto", plain, segment)
    val disk = section.file("atto").file
    val good = disk.readBytes()
    val stride = segment + 16
    fun opens(bytes: ByteArray, name: String = "atto", where: VaultSection = section): Boolean {
      where.file(name).file.apply { parentFile!!.mkdirs(); writeBytes(bytes) }
      return try {
        runBlocking { where.file(name).openChannel().close() }
        true
      } catch (e: VaultCorruptStreamException) {
        false
      }
    }
    assertTrue(opens(good))
    assertFalse("l'ultimo pezzo tolto", opens(good.copyOf(good.size - (20 + 16))))
    assertFalse("tagliato a metà dell'ultimo pezzo", opens(good.copyOf(good.size - 5)))
    assertFalse("tagliato dentro il tag", opens(good.copyOf(VaultFile.HeaderBytes + 5 * stride + 3)))
    assertFalse("un byte in più", opens(good + byteArrayOf(0)))
    assertFalse("un pezzo intero in più", opens(good + good.copyOfRange(VaultFile.HeaderBytes, VaultFile.HeaderBytes + stride)))
    assertFalse("solo l'intestazione", opens(good.copyOf(VaultFile.HeaderBytes)))
    assertFalse("meno dell'intestazione", opens(good.copyOf(10)))
    assertFalse("l'ultimo pezzo toccato", opens(good.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }))
    assertFalse("la grandezza dei pezzi cambiata", opens(good.copyOf().also { it[7] = (segment + 1).toByte() }))
    assertFalse("il sale cambiato", opens(good.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() }))
    assertFalse("non è un file della cassaforte", opens(Random(1).nextBytes(good.size)))
    disk.writeBytes(good)
    assertFalse("rinominato a mano", opens(good, name = "altro"))
    val other = vault.section("altra").also { it.file("suo").write(byteArrayOf(1)) }
    assertFalse("copiato in un'altra sezione", opens(good, where = other))
    // R39.5 · E-318 · Dove una sezione non è mai nata, dei dati senza scheda vogliono dire che la scheda può non vedersi adesso:
    // «riprova», e aprire non ne fa nascere una nuova sopra.
    val refused = runCatching { opens(good, where = vault.section("mai-nata")) }.exceptionOrNull()
    assertTrue("copiato dove non c'è nessuna sezione: $refused", refused is VaultException.Unavailable)
    assertFalse(File(section.dir.parentFile, "mai-nata.key").exists())
    try {
      section.file("manca").openChannel()
      fail("il file non c'è")
    } catch (e: FileNotFoundException) {
      // giusto
    }
    assertEquals(0, section.openReaders)
  }

  // --- la revoca ---------------------------------------------------------------------------------------------------

  @Test fun `lock ferma un canale aperto, azzera la chiave e il chiaro, e la sezione riaperta ne dà uno nuovo`() = runBlocking {
    val section = vault().section()
    val plain = Random(2).nextBytes(3 * VaultFile.SegmentSize)
    section.file("foto").write(plain)
    val channel = section.file("foto").openChannel()
    val stream = section.file("foto").openInputStream()
    assertEquals(2, section.openReaders)
    assertEquals(10, channel.readAt(5, ByteArray(10)))
    assertEquals(plain[0].toInt() and 0xFF, stream.read())
    section.lock()
    assertTrue(channel.isRevoked)
    assertFalse(channel.isOpen)
    assertTrue("niente chiave né chiaro rimasti nel canale", channel.isWiped)
    assertEquals(0, section.openReaders)
    val error = expectLocked { channel.readAt(5, ByteArray(10)) }
    assertEquals("default", error.section)
    assertTrue(error.cause is VaultException.Locked)
    expectLocked { channel.read(ByteBuffer.allocate(10)) }
    expectLocked { channel.size() }
    expectLocked { stream.read() }
    expectLocked { stream.read(ByteArray(10)) }
    channel.close()
    stream.close()
    // Una sezione «solo telefono» si riapre da sola: un canale nuovo legge.
    section.file("foto").openChannel().use { assertArrayEquals(plain, it.readAll()) }
  }

  @Test fun `una lettura in corso si ferma al pezzo che sta decifrando, e dopo lock non esce più niente`() = runBlocking {
    val section = vault().section()
    val segment = 1000
    val plain = Random(4).nextBytes(100 * segment)
    writeWithSegments(section, "lungo", plain, segment)
    val channel = section.file("lungo").openChannel()
    val buffer = ByteArray(plain.size)
    val locker = AtomicReference<Thread>()
    channel.afterSegmentForTests = { index ->
      if (index == 10L) {
        // La sezione si chiude mentre questa lettura tiene il canale: lock() mette il segno e aspetta il monitor.
        locker.set(Thread { section.lock() }.apply { start() })
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!channel.isRevoked && System.nanoTime() < until) Thread.sleep(1)
      }
    }
    try {
      channel.readAt(0, buffer)
      fail("la lettura doveva fermarsi")
    } catch (e: VaultLockedStreamException) {
      // giusto
    }
    locker.get().join(5_000)
    assertFalse("lock() è tornato", locker.get().isAlive)
    assertArrayEquals("i pezzi prima della chiusura sono arrivati", plain.copyOf(11 * segment), buffer.copyOf(11 * segment))
    assertTrue("niente dopo il pezzo che stava decifrando", buffer.copyOfRange(11 * segment, buffer.size).all { it == 0.toByte() })
    assertTrue(channel.isWiped)
    channel.close()
  }

  @Test fun `letture da un altro filo durante lock - nessuna lettura iniziata dopo lock riesce`() = runBlocking {
    val section = vault().section()
    val plain = Random(6).nextBytes(8 * VaultFile.SegmentSize)
    section.file("scorre").write(plain)
    val channel = section.file("scorre").openChannel()
    val lockReturned = AtomicBoolean(false)
    val readsBefore = CountDownLatch(50)
    val leaked = AtomicBoolean(false)
    val stoppedWith = AtomicReference<Throwable>()
    val reader = Thread {
      val random = Random(1)
      val buffer = ByteArray(32 * 1024)
      try {
        while (true) {
          val afterLock = lockReturned.get()
          val position = random.nextLong(0, plain.size.toLong())
          val n = channel.readAt(position, buffer)
          if (afterLock) leaked.set(true)
          if (!buffer.copyOf(n).contentEquals(plain.copyOfRange(position.toInt(), position.toInt() + n))) leaked.set(true)
          readsBefore.countDown()
        }
      } catch (t: Throwable) {
        stoppedWith.set(t)
      }
    }
    reader.start()
    assertTrue(readsBefore.await(10, TimeUnit.SECONDS))
    section.lock()
    lockReturned.set(true)
    reader.join(5_000)
    assertFalse(reader.isAlive)
    assertTrue("si ferma con l'errore chiaro: ${stoppedWith.get()}", stoppedWith.get() is VaultLockedStreamException)
    assertFalse("nessun dato dopo la chiusura, nessun dato sbagliato", leaked.get())
    channel.close()
  }

  @Test fun `la richiusura a tempo ferma il canale, e leggere conta come uso`() = runTest {
    val vault = FluidVault.create(
      dir = tmp.newFolder(),
      keystore = MemoryVaultKeystore { testScheduler.currentTime },
      clock = { testScheduler.currentTime },
      scope = backgroundScope,
      io = StandardTestDispatcher(testScheduler),
      secretIterations = 1_000,
    )
    val folder = vault.section("cartella", VaultAccess.Biometric(relockAfter = 5.minutes))
    val opened = folder.unlock(VaultAuthenticator { VaultAuthResult.Success })
    assertTrue(opened is VaultUnlock.Opened)
    val plain = Random(8).nextBytes(2 * VaultFile.SegmentSize)
    folder.file("referto.pdf").write(plain)
    val channel = folder.file("referto.pdf").openChannel()
    advanceTimeBy(4.minutes)
    runCurrent()
    assertEquals(10, channel.readAt(100, ByteArray(10)))
    advanceTimeBy(4.minutes) // 8 minuti dall'apertura, 4 dall'ultima lettura
    runCurrent()
    assertTrue("leggere ha spostato la richiusura", folder.isOpen)
    assertEquals(10, channel.readAt(70_000, ByteArray(10)))
    advanceTimeBy(6.minutes)
    runCurrent()
    assertFalse(folder.isOpen)
    assertEquals(VaultSectionState.Closed, folder.state.value)
    expectLocked { channel.readAt(0, ByteArray(10)) }
    assertTrue(channel.isWiped)
    try {
      folder.file("referto.pdf").openChannel()
      fail("una sezione all'impronta chiusa non apre canali")
    } catch (e: VaultException.Locked) {
      // giusto
    }
  }

  @Test fun `il tempo scaduto ferma il canale anche se il timer non è ancora passato`() = runBlocking {
    var now = 0L
    // Lo scope del timer non gira mai: resta solo il controllo prima di ogni lettura.
    val frozen = CoroutineScope(Job() + StandardTestDispatcher(TestCoroutineScheduler()))
    val vault = vault(clock = { now }, timerScope = frozen)
    val folder = vault.section("cartella", VaultAccess.Biometric(relockAfter = 5.minutes))
    assertTrue(folder.unlock(VaultAuthenticator { VaultAuthResult.Success }) is VaultUnlock.Opened)
    folder.file("nota").write(ByteArray(1000) { it.toByte() })
    val channel = folder.file("nota").openChannel()
    now += 5.minutes.inWholeMilliseconds + 1
    expectLocked { channel.readAt(0, ByteArray(1)) }
    assertEquals(VaultSectionState.Closed, folder.state.value)
    assertEquals(0, folder.openReaders)
    frozen.cancel()
  }

  @Test fun `lo schermo spento ferma i canali all'impronta e «solo a telefono sbloccato», non quelli «solo telefono»`() = runBlocking {
    val vault = vault()
    val plain = ByteArray(5000) { (it % 251).toByte() }
    val device = vault.section("telefono")
    val unlocked = vault.section("sbloccato", VaultAccess.Device(whileUnlocked = true))
    val biometric = vault.section("impronta", VaultAccess.Biometric())
    assertTrue(biometric.unlock(VaultAuthenticator { VaultAuthResult.Success }) is VaultUnlock.Opened)
    val channels = listOf(device, unlocked, biometric).map { section ->
      section.file("f").write(plain)
      section.file("f").openChannel()
    }
    vault.onScreenOff()
    assertEquals(1000, channels[0].readAt(0, ByteArray(1000)))
    expectLocked { channels[1].readAt(0, ByteArray(10)) }
    expectLocked { channels[2].readAt(0, ByteArray(10)) }
    vault.lockAll()
    expectLocked { channels[0].readAt(0, ByteArray(10)) }
    channels.forEach { it.close() }
  }

  @Test fun `reset ferma i canali prima di cancellare i file`() = runBlocking {
    val section = vault().section("archivio")
    section.file("a").write(ByteArray(100_000) { 7 })
    val channel = section.file("a").openChannel()
    section.reset()
    expectLocked { channel.readAt(0, ByteArray(10)) }
    assertTrue(channel.isWiped)
    assertFalse(section.file("a").exists)
    channel.close()
  }

  @Test fun `una lettura aperta con una chiave presa prima di una chiusura non si registra`() = runBlocking {
    val section = vault().section()
    section.file("x").write(ByteArray(10))
    val staleEpoch = section.withKeyAt { _, epoch -> epoch }
    section.lock()
    section.withKey { } // riaperta («solo telefono»)
    val reader = object : VaultOpenReader {
      var revoked = false
      override fun revoke() {
        revoked = true
      }
    }
    assertFalse(section.track(reader, staleEpoch))
    val fresh = section.withKeyAt { _, epoch -> epoch }
    assertTrue(section.track(reader, fresh))
    section.lock()
    assertTrue(reader.revoked)
  }

  @Test fun `read con il blocco resta com'era - finisce anche se la sezione si chiude a metà`() = runBlocking {
    val section = vault().section()
    val plain = Random(12).nextBytes(3 * VaultFile.SegmentSize)
    section.file("vecchia-strada").write(plain)
    val read = section.file("vecchia-strada").read { input ->
      val first = ByteArray(10).also { input.read(it) }
      section.lock()
      first + input.readBytes()
    }
    assertArrayEquals(plain, read)
  }

  // --- il canale come SeekableByteChannel ---------------------------------------------------------------------------

  @Test fun `il canale è di sola lettura, e dopo close non legge`() = runBlocking {
    val section = vault().section()
    section.file("c").write(ByteArray(300) { it.toByte() })
    val channel = section.file("c").openChannel()
    try {
      channel.write(ByteBuffer.allocate(1))
      fail()
    } catch (e: NonWritableChannelException) {
      // giusto
    }
    try {
      channel.truncate(0)
      fail()
    } catch (e: NonWritableChannelException) {
      // giusto
    }
    try {
      channel.position(-1)
      fail()
    } catch (e: IllegalArgumentException) {
      // giusto
    }
    try {
      channel.readAt(0, ByteArray(4), 2, 3)
      fail()
    } catch (e: IndexOutOfBoundsException) {
      // giusto
    }
    assertEquals(0, channel.read(ByteBuffer.allocate(0)))
    channel.position(1_000)
    assertEquals(-1, channel.read(ByteBuffer.allocate(4)))
    assertEquals(-1, channel.readAt(300, ByteArray(4)))
    channel.close()
    channel.close()
    assertFalse(channel.isOpen)
    assertFalse(channel.isRevoked)
    assertTrue(channel.isWiped)
    try {
      channel.readAt(0, ByteArray(1))
      fail()
    } catch (e: ClosedChannelException) {
      // giusto
    }
    assertEquals(0, section.openReaders)
    // Un file vuoto: grandezza zero, fine subito.
    section.file("vuoto").write(ByteArray(0))
    section.file("vuoto").openChannel().use { empty ->
      assertEquals(0L, empty.size())
      assertEquals(-1, empty.read(ByteBuffer.allocate(4)))
      assertEquals(-1, empty.asInputStream().read())
    }
  }

  private fun expectCorrupt(block: () -> Unit) {
    try {
      block()
      fail("il pezzo doveva essere non valido")
    } catch (e: VaultCorruptStreamException) {
      // giusto
    }
  }

  private fun expectLocked(block: () -> Unit): VaultLockedStreamException {
    try {
      block()
    } catch (e: VaultLockedStreamException) {
      return e
    }
    fail("la lettura doveva fermarsi: la sezione è chiusa")
    throw AssertionError()
  }
}
