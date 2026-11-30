package dev.antigravity.fluidengine.vault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ImageReader
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * F8.32 · Sul dispositivo: il descrittore di `openProxyFileDescriptor` di un file della cassaforte aperto dal
 * `PdfRenderer` e dai lettori video della piattaforma (`MediaExtractor`, `MediaMetadataRetriever`, `MediaPlayer`), senza
 * copie in chiaro sul disco, e fermato dalla sezione che si chiude. Con il Keystore vero (`FluidVault.get`).
 * Si lancia con `:engine-vault:connectedDebugAndroidTest`.
 */
@RunWith(AndroidJUnit4::class)
class VaultFileDescriptorDeviceTest {
  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
  private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
  private lateinit var section: VaultSection

  @Before fun open() = runBlocking {
    section = FluidVault.get(context, "f832-prove").section("visori")
    section.reset()
  }

  @After fun clean() = runBlocking {
    section.reset()
  }

  // --- il PDF ------------------------------------------------------------------------------------------------------

  @Test fun ilPdfRendererLeggeIlDescrittoreSenzaCopieInChiaro() = runBlocking {
    val pdf = makePdf(pages = 6)
    assertTrue("più pezzi da 64 KiB: ${pdf.size}", pdf.size > 8 * VaultFile.SegmentSize)
    section.file("documento.pdf").write(pdf)
    val fromVault = section.file("documento.pdf").openFileDescriptor(context).use { descriptor ->
      assertEquals(pdf.size.toLong(), descriptor.statSize)
      PdfRenderer(descriptor).use { renderer ->
        assertEquals(6, renderer.pageCount)
        // All'indietro: ogni pagina sta in un altro punto del file.
        (5 downTo 0).map { index -> renderer.openPage(index).use { render(it) } }.reversed()
      }
    }
    assertNoPlainOnDisk(pdf, "il PDF")
    // Lo stesso PDF da un file in chiaro, solo per confronto (dopo la ricerca, e cancellato subito).
    val plainFile = File(context.cacheDir, "confronto.pdf").apply { writeBytes(pdf) }
    try {
      ParcelFileDescriptor.open(plainFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
          for (index in 0 until 6) {
            renderer.openPage(index).use { page -> assertTrue("pagina $index uguale", render(page).sameAs(fromVault[index])) }
          }
        }
      }
    } finally {
      plainFile.delete()
    }
  }

  // --- il video ----------------------------------------------------------------------------------------------------

  @Test fun iLettoriVideoLegganoIlDescrittore() = runBlocking {
    // 4 s di H.264 320×240 con l'indice (moov) in fondo: il lettore deve saltare alla fine e tornare indietro.
    val video = testAssets.open("cassaforte.mp4").use { it.readBytes() }
    section.file("video.mp4").write(video)

    // MediaExtractor: ogni campione uguale a quello letto dall'originale, e il salto a 3 s nello stesso punto.
    val fromVault = section.file("video.mp4").openFileDescriptor(context).use { descriptor ->
      MediaExtractor().run {
        try {
          setDataSource(descriptor.fileDescriptor)
          samples(this)
        } finally {
          release()
        }
      }
    }
    val fromAsset = testAssets.openFd("cassaforte.mp4").use { afd ->
      MediaExtractor().run {
        try {
          setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
          samples(this)
        } finally {
          release()
        }
      }
    }
    assertEquals(100, fromAsset.frames.size)
    assertEquals(fromAsset.mime, fromVault.mime)
    assertEquals(fromAsset.frames.size, fromVault.frames.size)
    fromAsset.frames.indices.forEach { i ->
      assertEquals("tempo del campione $i", fromAsset.frames[i].first, fromVault.frames[i].first)
      assertArrayEquals("campione $i", fromAsset.frames[i].second, fromVault.frames[i].second)
    }
    assertEquals(fromAsset.seekedTo, fromVault.seekedTo)

    // MediaMetadataRetriever: la durata e un fotogramma decodificato a 2 s, uguali.
    val (vaultDuration, vaultFrame) = section.file("video.mp4").openFileDescriptor(context).use { descriptor ->
      retrieve { setDataSource(descriptor.fileDescriptor) }
    }
    val (assetDuration, assetFrame) = testAssets.openFd("cassaforte.mp4").use { afd ->
      retrieve { setDataSource(afd.fileDescriptor, afd.startOffset, afd.length) }
    }
    assertEquals(assetDuration, vaultDuration)
    assertNotNull(vaultFrame)
    assertTrue("fotogramma a 2 s uguale", assetFrame!!.sameAs(vaultFrame))

    // MediaPlayer: si prepara, suona e disegna fotogrammi leggendo solo dal descrittore.
    section.file("video.mp4").openFileDescriptor(context).use { descriptor -> play(descriptor) }

    assertNoPlainOnDisk(video, "il video")
  }

  // --- la ricetta del fornitore: un Uri per i visori ---------------------------------------------------------------

  @Test fun unFornitoreNonEsportatoDaIFileComeUriSenzaCopie() = runBlocking {
    // Una foto grande (rumore e sfumature, JPEG), aperta con ImageDecoder dall'Uri come fa il visore delle immagini.
    val photo = makeJpeg(1600, 1200)
    assertTrue("più pezzi: ${photo.size}", photo.size > 4 * VaultFile.SegmentSize)
    section.file("foto.jpg").write(photo)
    val resolver = context.contentResolver
    val uri = VaultTestProvider.uri("foto.jpg")
    resolver.query(uri, null, null, null, null)!!.use { cursor ->
      assertTrue(cursor.moveToFirst())
      assertEquals(photo.size.toLong(), cursor.getLong(cursor.getColumnIndexOrThrow(android.provider.OpenableColumns.SIZE)))
    }
    resolver.openFileDescriptor(uri, "r")!!.use { descriptor ->
      assertEquals("ricercabile, come vuole il visore per non copiare", 0L, Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_SET))
    }
    val decoded = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(resolver, uri)) { decoder, _, _ ->
      decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val expected = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(ByteBuffer.wrap(photo))) { decoder, _, _ ->
      decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
    }
    assertTrue("la foto dall'Uri è uguale", expected.sameAs(decoded))
    // Un riquadro, come le tessere del visore per le foto grandi (dal descrittore del fornitore).
    resolver.openFileDescriptor(uri, "r")!!.use { descriptor ->
      @Suppress("DEPRECATION")
      val region = android.graphics.BitmapRegionDecoder.newInstance(descriptor.fileDescriptor, false)!!
      val tile = region.decodeRegion(android.graphics.Rect(800, 600, 1056, 856), null)
      region.recycle()
      // Lo stesso decodificatore a riquadri sui byte in chiaro (in memoria): il riquadro dev'essere identico.
      @Suppress("DEPRECATION")
      val plainRegion = android.graphics.BitmapRegionDecoder.newInstance(photo, 0, photo.size, false)!!
      val reference = plainRegion.decodeRegion(android.graphics.Rect(800, 600, 1056, 856), null)
      plainRegion.recycle()
      assertEquals(256, tile.width)
      assertTrue("il riquadro è quello giusto", reference.sameAs(tile))
      // E somiglia al pezzo della foto intera (il decodificatore a riquadri arrotonda un po' diversamente).
      assertTrue("il riquadro è nel posto giusto", similar(Bitmap.createBitmap(expected, 800, 600, 256, 256), tile, tolerance = 12))
    }

    // Il video dall'Uri: MediaPlayer con setDataSource(context, uri), come Media3 con ContentDataSource.
    val video = testAssets.open("cassaforte.mp4").use { it.readBytes() }
    section.file("video.mp4").write(video)
    playUri(VaultTestProvider.uri("video.mp4"))

    assertNoPlainOnDisk(photo, "la foto")
    assertNoPlainOnDisk(video, "il video")
    waitUntil("i descrittori del fornitore si chiudono") { section.openReaders == 0 }
  }

  // --- la revoca ---------------------------------------------------------------------------------------------------

  @Test fun laSezioneCheSiChiudeFermaIlDescrittoreAncheDuranteUnaLettura() = runBlocking {
    val plain = Random(32).nextBytes(3_000_000)
    section.file("casuale.bin").write(plain)
    val descriptor = section.file("casuale.bin").openFileDescriptor(context)
    val fd = descriptor.fileDescriptor
    val buffer = ByteArray(4096)
    assertEquals(4096, Os.pread(fd, buffer, 0, 4096, 500_000))
    assertArrayEquals(plain.copyOfRange(500_000, 504_096), buffer)

    // Un filo legge in continuazione (come un lettore video) nella prima metà, mentre la sezione si chiude.
    val lockReturned = AtomicBoolean(false)
    val readsBefore = CountDownLatch(20)
    val afterLock = AtomicInteger()
    val wrong = AtomicInteger()
    val stoppedWith = AtomicReference<Throwable>()
    val reader = Thread {
      val random = Random(1)
      val chunk = ByteArray(64 * 1024)
      try {
        // Al più 10 000 letture: con le pagine del kernel ancora leggibili il filo non si fermerebbe mai.
        repeat(10_000) {
          val started = lockReturned.get()
          val position = random.nextLong(0, 1_500_000L - chunk.size)
          val n = Os.pread(fd, chunk, 0, chunk.size, position)
          if (started) afterLock.incrementAndGet()
          if (!chunk.copyOf(n).contentEquals(plain.copyOfRange(position.toInt(), position.toInt() + n))) wrong.incrementAndGet()
          readsBefore.countDown()
        }
      } catch (t: Throwable) {
        stoppedWith.set(t)
      }
    }
    reader.start()
    assertTrue(readsBefore.await(20, TimeUnit.SECONDS))
    section.lock()
    lockReturned.set(true)
    reader.join(20_000)
    assertFalse(reader.isAlive)
    assertEquals("letture sbagliate", 0, wrong.get())
    assertEquals("letture riuscite iniziate dopo la chiusura (pagine del kernel?)", 0, afterLock.get())
    val error = stoppedWith.get()
    assertTrue("si ferma con EACCES: $error", error is ErrnoException && error.errno == OsConstants.EACCES)

    // Un punto già letto prima (la copia del kernel buttata) e uno mai letto: tutti e due EACCES.
    for (position in listOf(500_000L, 2_800_000L)) {
      try {
        Os.pread(fd, buffer, 0, 4096, position)
        fail("il descrittore doveva fermarsi a $position")
      } catch (e: ErrnoException) {
        assertEquals("a $position", OsConstants.EACCES, e.errno)
      }
    }
    try {
      FileInputStream(fd).read(buffer)
      fail("il descrittore doveva fermarsi")
    } catch (e: IOException) {
      // giusto
    }
    descriptor.close()
    waitUntil("il canale si chiude col descrittore") { section.openReaders == 0 }

    // La sezione «solo telefono» si riapre da sola: un descrittore nuovo legge.
    section.file("casuale.bin").openFileDescriptor(context).use { again ->
      assertEquals(4096, Os.pread(again.fileDescriptor, buffer, 0, 4096, 999_000 - 4096))
      assertArrayEquals(plain.copyOfRange(999_000 - 4096, 999_000), buffer)
    }
    assertNoPlainOnDisk(plain, "il file casuale")
  }

  @Test fun laRichiusuraATempoFermaIlDescrittoreDalSuoFilo() = runBlocking {
    // Una sezione all'impronta (Keystore finto, orologio finto): il tempo scade senza che il timer passi, e a chiudere la
    // sezione è la lettura stessa, sul filo del descrittore. La copia del kernel si butta da un altro filo.
    var now = 0L
    val vault = FluidVault.create(
      dir = File(context.noBackupFilesDir, "f832-tempo").apply { deleteRecursively() },
      keystore = MemoryVaultKeystore(),
      clock = { now },
      scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Job()),
    )
    val folder = vault.section("cartella", VaultAccess.Biometric(relockAfter = kotlin.time.Duration.parse("5m")))
    assertTrue(folder.unlock(VaultAuthenticator { VaultAuthResult.Success }) is VaultUnlock.Opened)
    val plain = Random(7).nextBytes(600_000)
    folder.file("nota.bin").write(plain)
    folder.file("nota.bin").openFileDescriptor(context).use { descriptor ->
      val buffer = ByteArray(4096)
      assertEquals(4096, Os.pread(descriptor.fileDescriptor, buffer, 0, 4096, 100_000))
      assertArrayEquals(plain.copyOfRange(100_000, 104_096), buffer)
      now += 5 * 60_000L + 1
      try {
        Os.pread(descriptor.fileDescriptor, buffer, 0, 4096, 550_000)
        fail("il tempo è scaduto")
      } catch (e: ErrnoException) {
        assertEquals(OsConstants.EACCES, e.errno)
      }
      assertEquals(VaultSectionState.Closed, folder.state.value)
      // Il punto letto prima: la copia del kernel si butta poco dopo (da un altro filo), poi EACCES.
      waitUntil("la copia del kernel buttata") {
        try {
          Os.pread(descriptor.fileDescriptor, buffer, 0, 4096, 100_000)
          false
        } catch (e: ErrnoException) {
          e.errno == OsConstants.EACCES
        }
      }
    }
    waitUntil("il canale si chiude col descrittore") { folder.openReaders == 0 }
    File(context.noBackupFilesDir, "f832-tempo").deleteRecursively()
    Unit
  }

  @Test fun unDescrittoreApertoLeggeIlFileDiPrimaDopoUnaScrittura() = runBlocking {
    val first = Random(1).nextBytes(200_000)
    val second = Random(2).nextBytes(150_000)
    section.file("cambia.bin").write(first)
    section.file("cambia.bin").openFileDescriptor(context).use { old ->
      section.file("cambia.bin").write(second)
      val buffer = ByteArray(1000)
      assertEquals(1000, Os.pread(old.fileDescriptor, buffer, 0, 1000, 150_000))
      assertArrayEquals(first.copyOfRange(150_000, 151_000), buffer)
      section.file("cambia.bin").openFileDescriptor(context).use { fresh ->
        assertEquals(150_000L, fresh.statSize)
        assertEquals(1000, Os.pread(fresh.fileDescriptor, buffer, 0, 1000, 100_000))
        assertArrayEquals(second.copyOfRange(100_000, 101_000), buffer)
      }
    }
    waitUntil("i canali si chiudono coi descrittori") { section.openReaders == 0 }
  }

  // --- aiuti -------------------------------------------------------------------------------------------------------

  /** Un PDF di [pages] pagine, ognuna con un testo e un'immagine di rumore (che non si comprime: il file è grande). */
  private fun makePdf(pages: Int): ByteArray {
    val document = PdfDocument()
    val paint = Paint().apply { textSize = 28f; color = Color.BLACK }
    for (index in 0 until pages) {
      val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
      val canvas: Canvas = page.canvas
      canvas.drawText("Cassaforte F8.32 · pagina ${index + 1}", 40f, 60f, paint)
      val random = Random(index)
      val noise = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
      noise.setPixels(IntArray(256 * 256) { random.nextInt() or (0xFF shl 24) }, 0, 256, 0, 0, 256, 256)
      canvas.drawBitmap(noise, 40f, 100f + index * 10f, null)
      noise.recycle()
      document.finishPage(page)
    }
    return ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray().also { document.close() }
  }

  private fun render(page: PdfRenderer.Page): Bitmap =
    Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).also {
      it.eraseColor(Color.WHITE)
      page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    }

  private class Samples(val mime: String, val frames: List<Pair<Long, ByteArray>>, val seekedTo: Long)

  private fun samples(extractor: MediaExtractor): Samples {
    assertEquals(1, extractor.trackCount)
    val mime = extractor.getTrackFormat(0).getString(android.media.MediaFormat.KEY_MIME)!!
    extractor.selectTrack(0)
    val buffer = ByteBuffer.allocate(1024 * 1024)
    val frames = ArrayList<Pair<Long, ByteArray>>()
    while (true) {
      buffer.clear()
      val size = extractor.readSampleData(buffer, 0)
      if (size < 0) break
      frames += extractor.sampleTime to ByteArray(size).also { buffer.get(it, 0, size) }
      extractor.advance()
    }
    extractor.seekTo(3_000_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    return Samples(mime, frames, extractor.sampleTime)
  }

  private fun retrieve(source: MediaMetadataRetriever.() -> Unit): Pair<String?, Bitmap?> {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.source()
      retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) to
        retriever.getFrameAtTime(2_000_000, MediaMetadataRetriever.OPTION_CLOSEST)
    } finally {
      retriever.release()
    }
  }

  /** Una foto JPEG di [width]×[height]: sfumature e rumore, così il file è grande e ogni riquadro è diverso. */
  private fun makeJpeg(width: Int, height: Int): ByteArray {
    val random = Random(16)
    val pixels = IntArray(width * height) { i ->
      val x = i % width
      val y = i / width
      val noise = random.nextInt(64)
      Color.rgb((x * 255 / width + noise) and 0xFF, (y * 255 / height + noise) and 0xFF, ((x + y) % 256 + noise) and 0xFF)
    }
    val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray().also { bitmap.recycle() }
  }

  /** Due riquadri JPEG decodificati da strade diverse: in media vicini entro [tolerance] per canale. */
  private fun similar(a: Bitmap, b: Bitmap, tolerance: Int): Boolean {
    if (a.width != b.width || a.height != b.height) return false
    var total = 0L
    for (y in 0 until a.height) for (x in 0 until a.width) {
      val p = a.getPixel(x, y)
      val q = b.getPixel(x, y)
      total += kotlin.math.abs(Color.red(p) - Color.red(q)) + kotlin.math.abs(Color.green(p) - Color.green(q)) +
        kotlin.math.abs(Color.blue(p) - Color.blue(q))
    }
    return total / (3L * a.width * a.height) <= tolerance
  }

  private fun playUri(uri: android.net.Uri) = playWith { setDataSource(context, uri) }

  private fun play(descriptor: ParcelFileDescriptor) = playWith { setDataSource(descriptor.fileDescriptor) }

  private fun playWith(source: MediaPlayer.() -> Unit) {
    val thread = HandlerThread("fotogrammi").apply { start() }
    val frames = AtomicInteger()
    val reader = ImageReader.newInstance(320, 240, ImageFormat.YUV_420_888, 4)
    reader.setOnImageAvailableListener({ r ->
      r.acquireLatestImage()?.close()
      frames.incrementAndGet()
    }, Handler(thread.looper))
    val errors = AtomicInteger()
    val player = MediaPlayer()
    try {
      player.setOnErrorListener { _, _, _ ->
        errors.incrementAndGet()
        true
      }
      player.setSurface(reader.surface)
      player.source()
      player.prepare()
      assertTrue("durata ${player.duration}", player.duration in 3_900..4_100)
      player.start()
      waitUntil("la riproduzione va avanti", timeoutMs = 15_000) { player.currentPosition >= 1_500 }
      assertTrue("fotogrammi disegnati: ${frames.get()}", frames.get() > 5)
      assertEquals(0, errors.get())
    } finally {
      player.release()
      reader.close()
      thread.quitSafely()
    }
  }

  /**
   * Nessun file dell'app (dati, cache, no_backup, preferenze, database, cache esterna) contiene i byte in chiaro: tre
   * finestre da 64 byte prese da punti diversi di [plain] non compaiono da nessuna parte.
   */
  private fun assertNoPlainOnDisk(plain: ByteArray, what: String) {
    val windows = listOf(plain.size / 3, plain.size / 2, plain.size * 2 / 3).map { plain.copyOfRange(it, it + 64) }
    val roots = listOfNotNull(context.dataDir, context.externalCacheDir, context.getExternalFilesDir(null))
    var scanned = 0
    for (root in roots) {
      root.walkTopDown().filter { it.isFile && it.canRead() }.forEach { file ->
        val bytes = try {
          file.readBytes()
        } catch (_: IOException) {
          return@forEach
        }
        scanned++
        for (window in windows) {
          assertFalse("$what in chiaro in ${file.path}", indexOf(bytes, window) >= 0)
        }
      }
    }
    assertTrue("qualcosa da guardare: $scanned file", scanned > 0)
  }

  private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
    if (needle.isEmpty() || haystack.size < needle.size) return -1
    val first = needle[0]
    outer@ for (i in 0..haystack.size - needle.size) {
      if (haystack[i] != first) continue
      for (j in 1 until needle.size) if (haystack[i + j] != needle[j]) continue@outer
      return i
    }
    return -1
  }

  private fun waitUntil(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
    val until = SystemClock.elapsedRealtime() + timeoutMs
    while (!condition()) {
      if (SystemClock.elapsedRealtime() > until) fail("non è successo in tempo: $what")
      Thread.sleep(20)
    }
  }
}
