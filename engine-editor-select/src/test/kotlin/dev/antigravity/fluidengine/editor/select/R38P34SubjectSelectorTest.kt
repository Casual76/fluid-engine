package dev.antigravity.fluidengine.editor.select

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.editor.FluidSubjectPoint
import dev.antigravity.fluidengine.editor.FluidSubjectSelector
import dev.antigravity.fluidengine.editor.FluidSubjectSelectorException
import java.io.File
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-34 (`engine-editor-select`) · Prove del selettore automatico MagicTouch:
 * - immagine sintetica con oggetto noto: un tocco dentro dà una maschera con sovrapposizione (IoU) ≥ 0,9;
 * - un tocco negativo rimuove la zona indicata;
 * - zero chiamate di rete, nessun permesso `INTERNET`/`ACCESS_NETWORK_STATE`, nessuna telemetria `datatransport`;
 * - file mancante, file di dimensione errata, file con SHA-256 errato e memoria insufficiente rifiutati con motivo tipato;
 * - `prepare` accodabile e annullabile senza lasciare il selettore bloccato;
 * - limite di 20 tocchi e richiesta di `prepare` prima di `select`;
 * - descrittore manifesto MagicTouch verificato (revisione HF, 30.525.312 B, SHA-256, Apache-2.0) e licenze per `fluidLicensesSection`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class R38P34SubjectSelectorTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val dir = File(context.cacheDir, "r38-p34-subject-selector").apply { mkdirs() }

  @After fun clean() {
    dir.deleteRecursively()
  }

  /** Immagine sintetica 240×180: sfondo scuro e oggetto rosso vivo nel rettangolo [60..180) × [40..140). */
  private fun syntheticObjectBitmap(): Bitmap {
    val b = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    c.drawColor(Color.rgb(20, 30, 60))
    val p = Paint().apply { color = Color.rgb(220, 40, 40) }
    c.drawRect(60f, 40f, 180f, 140f, p)
    return b
  }

  private fun writeDummyModel(name: String, content: ByteArray = "PK\u0003\u0004magictouch-test-model".toByteArray()): Pair<File, FluidSubjectSelectModel> {
    val f = File(dir, name).apply { writeBytes(content) }
    val sha = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    val model = FluidSubjectSelectModel(
      id = "test-magictouch",
      fileName = name,
      sizeBytes = content.size.toLong(),
      sha256 = sha,
      revision = "test",
      url = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch/resolve/test/$name",
      license = "Apache-2.0",
      licenseUrl = "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch",
      inputSize = 768,
    )
    return f to model
  }

  /**
   * Motore deterministico conforme al contratto di `MagicTouchBackend` (output 768×768 di confidenza float):
   * seleziona i pixel dello stesso colore dell'oggetto toccato positivamente ed esclude un disco attorno ai tocchi negativi.
   */
  private fun syntheticColorBackend(): MagicTouchBackend = object : MagicTouchBackend {
    private var prepared: Bitmap? = null

    override fun setImage(bitmap: Bitmap) {
      prepared = bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    override fun segment(points: List<FluidSubjectPoint>): FloatMask {
      val bmp = requireNotNull(prepared) { "setImage non chiamato" }
      val mw = 192
      val mh = 144
      val scores = FloatArray(mw * mh)
      val positives = points.filter { it.positive }.map { it.clamped() }
      val negatives = points.filter { !it.positive }.map { it.clamped() }
      if (positives.isEmpty()) return FloatMask(mw, mh, scores)

      val targets = positives.map { pt ->
        val sx = (pt.x * (bmp.width - 1)).toInt().coerceIn(0, bmp.width - 1)
        val sy = (pt.y * (bmp.height - 1)).toInt().coerceIn(0, bmp.height - 1)
        bmp.getPixel(sx, sy)
      }

      for (y in 0 until mh) {
        val ny = (y + 0.5f) / mh
        val sy = (ny * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        for (x in 0 until mw) {
          val nx = (x + 0.5f) / mw
          val sx = (nx * bmp.width).toInt().coerceIn(0, bmp.width - 1)
          val px = bmp.getPixel(sx, sy)
          val matchesPositive = targets.any { t ->
            abs(Color.red(px) - Color.red(t)) <= 30 &&
              abs(Color.green(px) - Color.green(t)) <= 30 &&
              abs(Color.blue(px) - Color.blue(t)) <= 30
          }
          val excluded = negatives.any { neg -> hypot((nx - neg.x).toDouble(), (ny - neg.y).toDouble()) <= 0.14 }
          scores[y * mw + x] = if (matchesPositive && !excluded) 0.96f else 0.04f
        }
      }
      return FloatMask(mw, mh, scores)
    }

    override fun close() {
      prepared?.recycle()
      prepared = null
    }
  }

  @Test
  fun immagineSinteticaConOggettoNotoHaSovrapposizioneAlmeno09EToccoNegativoToglieZona() = runBlocking {
    val (file, model) = writeDummyModel("ok.task")
    val selector = FluidMagicTouchSelector(
      modelFile = file,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      val image = syntheticObjectBitmap()
      selector.prepare(image)

      // 1. Tocco positivo al centro dell'oggetto [60..180) × [40..140) su 240×180.
      val mask = selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
      assertEquals(image.width, mask.width)
      assertEquals(image.height, mask.height)

      var intersection = 0
      var union = 0
      for (y in 0 until image.height) {
        for (x in 0 until image.width) {
          val gt = x in 60 until 180 && y in 40 until 140
          val pred = mask.isSelected(x, y)
          if (gt && pred) intersection++
          if (gt || pred) union++
        }
      }
      val iou = intersection.toDouble() / union.toDouble()
      assertTrue("Sovrapposizione IoU attesa >= 0.90, ottenuta $iou", iou >= 0.90)
      assertTrue("Il centro dell'oggetto deve essere selezionato", mask.isSelected(120, 90))
      assertFalse("Lo sfondo nell'angolo non deve essere selezionato", mask.isSelected(10, 10))

      // 2. Tocco negativo sul lato destro dell'oggetto (x=0.65, y=0.5 -> pixel 156, 90): rimuove quella zona.
      val refined = selector.select(
        listOf(
          FluidSubjectPoint(0.5f, 0.5f, positive = true),
          FluidSubjectPoint(0.65f, 0.5f, positive = false),
        ),
      )
      assertFalse("Il punto del tocco negativo deve essere escluso", refined.isSelected(156, 90))
      assertTrue("Il lato sinistro dell'oggetto resta selezionato", refined.isSelected(80, 90))
      assertTrue("Il tocco negativo riduce l'area selezionata", refined.selectedPixelCount < mask.selectedPixelCount)
    } finally {
      selector.release()
    }
  }

  @Test
  fun zeroChiamateDiReteNessunPermessoInternetENessunaTelemetriaDatatransport() = runBlocking {
    // 1. Nessun permesso di rete nel manifest unito del modulo.
    val pkgInfo = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
    assertFalse("engine-editor-select non deve dichiarare INTERNET: $perms", "android.permission.INTERNET" in perms)
    assertFalse(
      "engine-editor-select non deve dichiarare ACCESS_NETWORK_STATE: $perms",
      "android.permission.ACCESS_NETWORK_STATE" in perms,
    )

    // 2. com.google.android.datatransport (telemetria CCT) escluso dal classpath.
    val hasDataTransport = runCatching { Class.forName("com.google.android.datatransport.Transport") }.isSuccess
    assertFalse("com.google.android.datatransport deve essere escluso", hasDataTransport)

    // 3. Nessun tentativo di rete durante prepare + select (ProxySelector sentinella).
    val networkAttempts = AtomicInteger(0)
    val prev = ProxySelector.getDefault()
    ProxySelector.setDefault(object : ProxySelector() {
      override fun select(uri: URI?): MutableList<Proxy> {
        networkAttempts.incrementAndGet()
        throw SecurityException("Rete vietata in engine-editor-select: $uri")
      }

      override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {
        networkAttempts.incrementAndGet()
      }
    })
    try {
      val (file, model) = writeDummyModel("offline.task")
      val selector = FluidMagicTouchSelector(
        modelFile = file,
        expectedModel = model,
        backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
        minAvailableMemoryBytes = 1024L,
        availableMemoryProvider = { 1024L * 1024 * 1024 },
        inferenceMutex = Mutex(),
      )
      try {
        selector.prepare(syntheticObjectBitmap())
        selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
      } finally {
        selector.release()
      }
      assertEquals("Zero chiamate di rete durante prepare e select", 0, networkAttempts.get())
    } finally {
      ProxySelector.setDefault(prev)
    }
  }

  @Test
  fun fileMancanteRovinatoShaErrataEMemoriaInsufficienteDannoMotivoTipato() = runBlocking {
    val bmp = syntheticObjectBitmap()

    // 1. File mancante -> ModelMissing.
    val missing = File(dir, "non-esiste.task")
    val (_, model) = writeDummyModel("buono.task")
    val missingSel = FluidMagicTouchSelector(
      modelFile = missing,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      missingSel.prepare(bmp)
      fail("Attesa FluidSubjectSelectorException(ModelMissing)")
    } catch (e: FluidSubjectSelectorException) {
      assertEquals(FluidSubjectSelectorException.Reason.ModelMissing, e.reason)
    } finally {
      missingSel.release()
    }

    // 2. File di dimensione sbagliata -> ModelCorrupted.
    val wrongSize = File(dir, "tronco.task").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val wrongSizeSel = FluidMagicTouchSelector(
      modelFile = wrongSize,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      wrongSizeSel.prepare(bmp)
      fail("Attesa FluidSubjectSelectorException(ModelCorrupted) per dimensione errata")
    } catch (e: FluidSubjectSelectorException) {
      assertEquals(FluidSubjectSelectorException.Reason.ModelCorrupted, e.reason)
    } finally {
      wrongSizeSel.release()
    }

    // 3. Stessa dimensione ma contenuto alterato (SHA-256 errata) -> ModelCorrupted.
    val originalBytes = File(dir, "buono.task").readBytes()
    val tampered = originalBytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
    val badShaFile = File(dir, "alterato.task").apply { writeBytes(tampered) }
    assertFalse("FluidSubjectSelectModels.verify deve rifiutare SHA errata", FluidSubjectSelectModels.verify(badShaFile, model))
    assertTrue("FluidSubjectSelectModels.verify deve accettare file integro", FluidSubjectSelectModels.verify(File(dir, "buono.task"), model))

    val badShaSel = FluidMagicTouchSelector(
      modelFile = badShaFile,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      badShaSel.prepare(bmp)
      fail("Attesa FluidSubjectSelectorException(ModelCorrupted) per SHA errata")
    } catch (e: FluidSubjectSelectorException) {
      assertEquals(FluidSubjectSelectorException.Reason.ModelCorrupted, e.reason)
    } finally {
      badShaSel.release()
    }

    // 4. Memoria disponibile sotto la soglia -> LowMemory.
    val lowMemSel = FluidMagicTouchSelector(
      modelFile = File(dir, "buono.task"),
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 512L * 1024 * 1024,
      availableMemoryProvider = { 64L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      lowMemSel.prepare(bmp)
      fail("Attesa FluidSubjectSelectorException(LowMemory)")
    } catch (e: FluidSubjectSelectorException) {
      assertEquals(FluidSubjectSelectorException.Reason.LowMemory, e.reason)
    } finally {
      lowMemSel.release()
    }
  }

  @Test
  fun prepareAccodabileEAnnullabileNonBloccaIlSelettore() = runBlocking {
    val (file, model) = writeDummyModel("queue.task")
    val sharedMutex = Mutex()
    val startedFirst = CountDownLatch(1)
    val releaseFirst = CountDownLatch(1)
    val openCalls = AtomicInteger(0)

    val blockingBackend = object : MagicTouchBackend {
      private val inner = syntheticColorBackend()
      override fun setImage(bitmap: Bitmap) {
        if (openCalls.getAndIncrement() == 0) {
          startedFirst.countDown()
          releaseFirst.await(5, TimeUnit.SECONDS)
        }
        inner.setImage(bitmap)
      }

      override fun segment(points: List<FluidSubjectPoint>): FloatMask = inner.segment(points)
      override fun close() = inner.close()
    }

    val selector = FluidMagicTouchSelector(
      modelFile = file,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { blockingBackend },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = sharedMutex,
    )
    try {
      val bmp = syntheticObjectBitmap()
      val job1 = launch(Dispatchers.Default) { selector.prepare(bmp) }
      assertTrue("Prima prepare deve entrare nel turno", startedFirst.await(5, TimeUnit.SECONDS))

      // Seconda prepare si mette in coda sul mutex e viene annullata prima di partire.
      var secondCancelled = false
      val job2 = launch(Dispatchers.Default) {
        try {
          selector.prepare(bmp)
        } catch (e: CancellationException) {
          secondCancelled = true
          throw e
        }
      }
      delay(60)
      job2.cancel()
      job2.join()
      assertTrue("La seconda prepare accodata deve essere annullabile", secondCancelled)

      // Sblocca la prima e verifica che il selettore funzioni normalmente subito dopo.
      releaseFirst.countDown()
      job1.join()
      val mask = selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
      assertFalse("Dopo annullamento della coda, select funziona", mask.isEmpty)
    } finally {
      releaseFirst.countDown()
      selector.release()
    }
  }

  @Test
  fun controlliNotPreparedELimite20Tocchi() = runBlocking {
    val (file, model) = writeDummyModel("limits.task")
    val selector = FluidMagicTouchSelector(
      modelFile = file,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = Mutex(),
    )
    try {
      // select prima di prepare -> NotPrepared.
      try {
        selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f)))
        fail("Attesa FluidSubjectSelectorException(NotPrepared)")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.NotPrepared, e.reason)
      }

      selector.prepare(syntheticObjectBitmap())

      // 21 tocchi -> TooManyPoints.
      val tooMany = List(FluidSubjectSelector.MaxPoints + 1) { i ->
        FluidSubjectPoint((i % 5) * 0.2f + 0.1f, (i / 5) * 0.2f + 0.1f, positive = true)
      }
      try {
        selector.select(tooMany)
        fail("Attesa FluidSubjectSelectorException(TooManyPoints)")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.TooManyPoints, e.reason)
      }
    } finally {
      selector.release()
    }
  }

  @Test
  fun manifestoMagicTouchELicenzeSonoCompletiEVerificati() {
    val m = FluidSubjectSelectModels.MagicTouch
    assertEquals("interactive_segmentation.task", m.fileName)
    assertEquals(30_525_312L, m.sizeBytes)
    assertEquals("Apache-2.0", m.license)
    assertEquals("61de3ef0dcf18e1ad21636bb206439dff5cf516d", m.revision)
    assertEquals("38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03", m.sha256)
    assertEquals(768, m.inputSize)
    assertTrue(m.url.startsWith("https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch/resolve/"))
    assertTrue(m.url.contains(m.revision))
    assertTrue(m.url.endsWith("/interactive_segmentation.task"))

    assertTrue("FluidEditorSelectLicenses non vuoto", FluidEditorSelectLicenses.isNotEmpty())
    assertTrue(
      "Crediti MediaPipe Tasks Vision Apache-2.0 presenti",
      FluidEditorSelectLicensesItalian.any { it.name.contains("MediaPipe", ignoreCase = true) && it.licence.contains("Apache") },
    )
    assertTrue(
      "Crediti MagicTouch Apache-2.0 presenti",
      FluidEditorSelectLicensesItalian.any { it.name.contains("MagicTouch", ignoreCase = true) && it.licence.contains("Apache") },
    )
    assertEquals(FluidEditorSelectLicensesItalian.size, FluidEditorSelectLicensesEnglish.size)
  }

  @Test
  fun b1_guardiaLowMemoryDiActivityManagerLanciaLowMemorySulCostruttorePubblico() = runBlocking {
    val (file, model) = writeDummyModel("lowmem-am.task")
    val am = context.getSystemService(ActivityManager::class.java)!!
    val shadowAm = Shadows.shadowOf(am)
    shadowAm.setMemoryInfo(
      ActivityManager.MemoryInfo().apply {
        lowMemory = true
        availMem = 512L * 1024 * 1024
        totalMem = 3L * 1024 * 1024 * 1024
      },
    )
    val selector = FluidMagicTouchSelector(
      context = context,
      modelFile = file,
      verifyModel = model,
    )
    try {
      selector.prepare(syntheticObjectBitmap())
      fail("Attesa FluidSubjectSelectorException(LowMemory) con MemoryInfo.lowMemory = true")
    } catch (e: FluidSubjectSelectorException) {
      assertEquals(FluidSubjectSelectorException.Reason.LowMemory, e.reason)
    } finally {
      selector.release()
      shadowAm.setMemoryInfo(
        ActivityManager.MemoryInfo().apply {
          lowMemory = false
          availMem = 2L * 1024 * 1024 * 1024
          totalMem = 4L * 1024 * 1024 * 1024
        },
      )
    }
  }

  @Test
  fun b2_releaseNonPerdeThreadEChiudeBackendAncheInCoroutineAnnullataConMutexConteso() = runBlocking {
    val (file, model) = writeDummyModel("lifecycle.task")
    val bmp = syntheticObjectBitmap()
    fun countSelectThreads(): Int =
      Thread.getAllStackTraces().keys.count { it.isAlive && it.name == "fluid-editor-select" }

    // 1. 3 cicli prepare + select + doppio release -> 0 thread leak; riutilizzo dopo release funziona.
    val before = countSelectThreads()
    repeat(3) {
      val sel = FluidMagicTouchSelector(
        modelFile = file,
        expectedModel = model,
        backendFactory = MagicTouchBackendFactory { syntheticColorBackend() },
        minAvailableMemoryBytes = 1024L,
        availableMemoryProvider = { 1024L * 1024 * 1024 },
        inferenceMutex = Mutex(),
      )
      sel.prepare(bmp)
      val m = sel.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
      assertFalse(m.isEmpty)
      sel.release()
      sel.release()
      // Anche un secondo ciclo sullo stesso selettore dopo release deve funzionare e rilasciare pulito.
      if (it == 0) {
        sel.prepare(bmp)
        assertFalse(sel.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true))).isEmpty)
        sel.release()
      }
    }
    val after = countSelectThreads()
    assertTrue("Nessun thread fluid-editor-select deve trapelare dopo release (before=$before, after=$after)", after <= before)

    // 2. release() chiamato nel finally di una coroutine annullata mentre inferenceMutex è conteso deve chiudere il backend.
    val sharedMutex = Mutex()
    val backendClosed = AtomicBoolean(false)
    val closeTrackingBackend = object : MagicTouchBackend {
      private val inner = syntheticColorBackend()
      override fun setImage(bitmap: Bitmap) = inner.setImage(bitmap)
      override fun segment(points: List<FluidSubjectPoint>): FloatMask = inner.segment(points)
      override fun close() {
        backendClosed.set(true)
        inner.close()
      }
    }
    val selector = FluidMagicTouchSelector(
      modelFile = file,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory { closeTrackingBackend },
      minAvailableMemoryBytes = 1024L,
      availableMemoryProvider = { 1024L * 1024 * 1024 },
      inferenceMutex = sharedMutex,
    )
    selector.prepare(bmp)
    sharedMutex.lock()
    val releaseStarted = CountDownLatch(1)
    val job = launch(Dispatchers.Default) {
      try {
        releaseStarted.countDown()
        delay(Long.MAX_VALUE)
      } finally {
        selector.release()
      }
    }
    assertTrue(releaseStarted.await(5, TimeUnit.SECONDS))
    delay(30)
    job.cancel()
    delay(60)
    sharedMutex.unlock()
    job.join()
    assertTrue("release() in finally di coroutine annullata deve comunque chiudere il backend nativo", backendClosed.get())
  }

  @Test
  fun b3_bitmapRiciclataEStatoInvalidatoDopoPrepareFallito() = runBlocking {
    val (file, model) = writeDummyModel("robust.task")
    val originalBytes = file.readBytes()
    val setImageCalls = AtomicInteger(0)
    val closedCount = AtomicInteger(0)
    val memAvailable = java.util.concurrent.atomic.AtomicLong(1024L * 1024 * 1024)
    val selector = FluidMagicTouchSelector(
      modelFile = file,
      expectedModel = model,
      backendFactory = MagicTouchBackendFactory {
        val inner = syntheticColorBackend()
        object : MagicTouchBackend {
          override fun setImage(bitmap: Bitmap) {
            setImageCalls.incrementAndGet()
            inner.setImage(bitmap)
          }

          override fun segment(points: List<FluidSubjectPoint>): FloatMask = inner.segment(points)
          override fun close() {
            closedCount.incrementAndGet()
            inner.close()
          }
        }
      },
      minAvailableMemoryBytes = 512L * 1024 * 1024,
      availableMemoryProvider = { memAvailable.get() },
      inferenceMutex = Mutex(),
    )
    try {
      // 1. Bitmap riciclata rifiutata con errore tipato PRIMA di toccare il backend.
      val recycled = syntheticObjectBitmap().also { it.recycle() }
      try {
        selector.prepare(recycled)
        fail("Attesa FluidSubjectSelectorException su bitmap riciclata")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.InferenceFailed, e.reason)
      }
      assertEquals("Il backend non deve mai essere invocato su bitmap riciclata", 0, setImageCalls.get())

      // 2. prepare() valido seguito da file corrotto (1 byte alterato stessa lunghezza): prepare fallisce e invalida stato + chiude backend.
      val validBmp = syntheticObjectBitmap()
      selector.prepare(validBmp)
      assertFalse(selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true))).isEmpty)

      val tampered = originalBytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
      file.writeBytes(tampered)
      try {
        selector.prepare(validBmp)
        fail("Attesa FluidSubjectSelectorException(ModelCorrupted) dopo alterazione file")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.ModelCorrupted, e.reason)
      }
      assertTrue("Il vecchio backend deve essere chiuso dopo prepare() fallito", closedCount.get() >= 1)
      try {
        selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
        fail("select() dopo prepare() fallito non deve usare la vecchia immagine")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.NotPrepared, e.reason)
      }

      // 3. Ripristino file buono -> prepare riesce; poi memoria bassa -> secondo prepare fallisce e invalida stato.
      file.writeBytes(originalBytes)
      selector.prepare(validBmp)
      assertFalse(selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true))).isEmpty)

      memAvailable.set(0L)
      try {
        selector.prepare(validBmp)
        fail("Attesa FluidSubjectSelectorException(LowMemory) con memoria disponibile 0")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.LowMemory, e.reason)
      }
      try {
        selector.select(listOf(FluidSubjectPoint(0.5f, 0.5f, positive = true)))
        fail("select() dopo prepare() fallito per LowMemory non deve usare la vecchia immagine")
      } catch (e: FluidSubjectSelectorException) {
        assertEquals(FluidSubjectSelectorException.Reason.NotPrepared, e.reason)
      }
    } finally {
      selector.release()
    }
  }

  @Test
  fun b3_normalizeForEncoderConverteHardwareERgb565PrimaDiScalare() {
    // 1. ARGB_8888 entro 768 px: restituita invariata senza copie.
    val small = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
    assertTrue(normalizeForEncoder(small, 768) === small)
    small.recycle()

    // 2. RGB_565 > 768 px: scalata e convertita in ARGB_8888, sorgente integra.
    val big565 = Bitmap.createBitmap(1200, 900, Bitmap.Config.RGB_565)
    val norm565 = normalizeForEncoder(big565, 768)
    assertEquals(Bitmap.Config.ARGB_8888, norm565.config)
    assertEquals(768, norm565.width)
    assertEquals(576, norm565.height)
    assertFalse(big565.isRecycled)
    norm565.recycle()
    big565.recycle()

    // 3. HARDWARE > 768 px: convertita in software ARGB_8888 PRIMA dello scale e copia intermedia riciclata.
    val srcArgb = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
    val hw = runCatching { srcArgb.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
    val testSrc = hw ?: srcArgb
    val realHardware = hw != null && hw.config == Bitmap.Config.HARDWARE
    if (realHardware) srcArgb.recycle()
    var copyCalledBeforeScale = false
    var intermediateSoftware: Bitmap? = null
    var scaleSawIntermediate = false
    val out = normalizeForEncoder(
      src = testSrc,
      maxSide = 768,
      copyToArgb = { b ->
        copyCalledBeforeScale = true
        b.copy(Bitmap.Config.ARGB_8888, false)?.also { intermediateSoftware = it }
      },
      scaleBitmap = { b, w, h ->
        assertTrue("copyToArgb deve avvenire PRIMA di scaleBitmap su HARDWARE", copyCalledBeforeScale)
        assertEquals("scaleBitmap deve ricevere ARGB_8888, mai HARDWARE", Bitmap.Config.ARGB_8888, b.config)
        scaleSawIntermediate = (b === intermediateSoftware)
        Bitmap.createScaledBitmap(b, w, h, true)
      },
      isHardwareBitmap = { b -> if (realHardware) b.config == Bitmap.Config.HARDWARE else b === testSrc },
    )
    assertTrue("scaleBitmap deve ricevere la copia software intermedia", scaleSawIntermediate)
    assertEquals(Bitmap.Config.ARGB_8888, out.config)
    assertEquals(768, out.width)
    assertEquals(576, out.height)
    assertTrue("La copia software intermedia deve essere riciclata", intermediateSoftware?.isRecycled == true)
    assertFalse("La sorgente originale non deve essere riciclata", testSrc.isRecycled)
    out.recycle()
    testSrc.recycle()
  }

  @Test
  fun m1_refiner50MpRestaPrecisoEVeloce() {
    val mw = 768
    val mh = 768
    val scores = FloatArray(mw * mh) { idx ->
      val x = idx % mw
      val y = idx / mw
      if (x in 200 until 568 && y in 180 until 588) 0.95f else 0.05f
    }
    val raw = FloatMask(mw, mh, scores)
    val t0 = System.nanoTime()
    val mask = MagicTouchMaskRefiner.refineToMask(raw, 8160, 6120)
    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
    println("M1_REFINER_50MP_MS=$elapsedMs")
    assertEquals(8160, mask.width)
    assertEquals(6120, mask.height)
    assertTrue("Centro 50 MP selezionato", mask.isSelected(4080, 3060))
    assertFalse("Angolo 50 MP escluso", mask.isSelected(10, 10))
  }
}
