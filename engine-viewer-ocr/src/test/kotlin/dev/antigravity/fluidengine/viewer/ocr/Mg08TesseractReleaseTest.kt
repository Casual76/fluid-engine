package dev.antigravity.fluidengine.viewer.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * MG-08 · `FluidTesseractRecognizer.release()` (e `close()`, da `AutoCloseable`) libera il Tesseract del processo quando
 * la RAM serve: dopo la lettura in corso, una volta sola anche se chiamato piu' volte o da piu' fili, e una lettura dopo
 * lo ricarica e legge come prima. Col Tesseract vero (le librerie native dell'OS delle prove), contando le aperture e le
 * chiusure di `TessBaseAPI` sul filo di Tesseract.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Mg08TesseractReleaseTest {
  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  /** La testata della ricevuta di prova: poche righe, una lettura breve. */
  private val image: Bitmap by lazy {
    val whole = javaClass.classLoader!!.getResourceAsStream("ocr/ricevuta.png").use { BitmapFactory.decodeStream(it) }!!
    Bitmap.createBitmap(whole, 0, 0, whole.width, 520)
  }

  /** Lo stato del Tesseract del processo letto sul suo filo, quindi dopo ogni rilascio chiesto prima. */
  private fun host(): Triple<Boolean, Int, Int> =
    runBlocking(TesseractHost.dispatcher) { Triple(TesseractHost.isLoaded, TesseractHost.loads, TesseractHost.releases) }

  private fun FluidRecognizedText.lineTexts() = lines.map { it.text }

  @Test fun releaseLiberaTesseractEUnaLetturaDopoLoRicarica() {
    val recognizer = FluidTesseractRecognizer(context)
    assertTrue(recognizer.available)
    val first = runBlocking { recognizer.recognize(image) }.lineTexts()
    assertTrue("la ricevuta ha del testo: $first", first.isNotEmpty())
    val (loaded, loads, releases) = host()
    assertTrue("dopo una lettura il modello resta caricato", loaded)

    // Due volte di fila: la seconda non trova niente da liberare.
    recognizer.release()
    recognizer.release()
    val afterRelease = host()
    assertFalse("liberato", afterRelease.first)
    assertEquals(loads, afterRelease.second)
    assertEquals("End() una volta sola", releases + 1, afterRelease.third)

    // Usato di nuovo: si ricarica da se' e legge le stesse righe.
    val again = runBlocking { recognizer.recognize(image) }.lineTexts()
    assertEquals(first, again)
    val reloaded = host()
    assertTrue(reloaded.first)
    assertEquals(loads + 1, reloaded.second)

    // close() (AutoCloseable, `use`) e' release(): il riconoscitore resta buono anche dopo.
    val closeable: AutoCloseable = recognizer
    closeable.use { }
    recognizer.close()
    val afterClose = host()
    assertFalse(afterClose.first)
    assertEquals(releases + 2, afterClose.third)
    assertEquals(first, runBlocking { recognizer.recognize(image) }.lineTexts())
    // Un altro riconoscitore usa lo stesso Tesseract del processo: il suo release libera anche quello.
    FluidTesseractRecognizer(context).release()
    assertFalse(host().first)
  }

  @Test fun releaseDaPiuFiliMentreSiLeggeNonRompeNessunaLettura() {
    val recognizer = FluidTesseractRecognizer(context)
    val expected = runBlocking { recognizer.recognize(image) }.lineTexts()
    val start = CountDownLatch(1)
    val releasers = (0 until 3).map {
      thread(name = "rilascio-$it") {
        start.await(10, TimeUnit.SECONDS)
        repeat(5) {
          recognizer.release()
          Thread.sleep(20)
        }
      }
    }
    val results = runBlocking {
      val reads = (0 until 4).map { async(Dispatchers.Default) { recognizer.recognize(image).lineTexts() } }
      start.countDown()
      reads.awaitAll()
    }
    releasers.forEach { it.join(30_000) }
    assertTrue(releasers.none { it.isAlive })
    for (result in results) assertEquals(expected, result)
    // Alla fine si libera davvero, e il conto torna: ogni caricamento ha la sua chiusura (o e' quello di adesso).
    recognizer.release()
    val (loaded, loads, releases) = host()
    assertFalse(loaded)
    assertEquals(loads, releases)
  }
}
