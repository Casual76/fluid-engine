package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * F8.38 · Le immagini e le miniature da un descrittore proxy (`StorageManager.openProxyFileDescriptor`: il NAS e la
 * cartella sicura di Pampa Archive) senza riaprire `/proc/self/fd/N`.
 *
 * - Il difetto trovato, riprodotto con la chiamata di prima (`engine-viewer-graphics` fino a F8.37): la foto si decodificava
 *   da `File("/proc/self/fd/N")` dentro un `use`, e i tasselli dello zoom riaprivano quel percorso **dopo** la chiusura.
 * - La strada nuova (`FluidDecodedImage.decode(context, source)`): decodifica e tasselli dal proxy, coi byte giusti.
 * - L'icona di un APK dal proxy: da una copia privata se le copie sono permesse, niente se sono spente.
 */
@RunWith(AndroidJUnit4::class)
class F8p38ProxyDeviceTest {
  private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

  private fun log(message: String) = Log.i("F8.38", "$message (Android ${Build.VERSION.SDK_INT})")

  /** Un proxy di sola lettura sopra un file, con un filo suo (come la cassaforte e il NAS dell'archivio). */
  private fun proxy(file: File): ParcelFileDescriptor {
    val thread = HandlerThread("F838-proxy").apply { start() }
    val channel = RandomAccessFile(file, "r")
    return context.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY,
      object : ProxyFileDescriptorCallback() {
        override fun onGetSize(): Long = channel.length()
        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
          channel.seek(offset)
          return channel.read(data, 0, size).coerceAtLeast(0)
        }
        override fun onRelease() {
          channel.close()
          thread.quitSafely()
        }
      }, Handler(thread.looper))
  }

  /** Una sorgente scritta a mano che dà un proxy nuovo a ogni richiesta. */
  private inner class ProxySource(private val file: File, override val name: String, override val mimeType: String?) : FluidViewerSource {
    var proxies = 0
    override val sizeBytes: Long get() = file.length()
    override suspend fun open(): InputStream = ParcelFileDescriptor.AutoCloseInputStream(proxy(file).also { proxies++ })
    override suspend fun seekable(): ParcelFileDescriptor = proxy(file).also { proxies++ }
  }

  private fun photo(name: String, seed: Int): File {
    val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
    for (y in 0 until 600 step 4) for (x in 0 until 800 step 4) bitmap.setPixel(x, y, Color.rgb((x + seed) % 256, (y * seed) % 256, 90))
    return File(context.cacheDir, name).apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
  }

  private fun ParcelFileDescriptor.bytes(): ByteArray = use { FileInputStream(it.fileDescriptor).readBytes() }

  @Test
  fun theProcPathOfAProxyDoesNotReopen() {
    val file = photo("f838-a.png", 3)
    proxy(file).use { pfd ->
      val reopened = runCatching { FileInputStream(File("/proc/self/fd/${pfd.fd}")).use { it.read() } }
      log("riaprire /proc/self/fd/${pfd.fd} di un proxy: $reopened (${(reopened.exceptionOrNull()?.cause as? ErrnoException)?.errno})")
      // Solo un registro: è il comportamento della piattaforma che F8.38 evita del tutto.
    }
  }

  /**
   * Il difetto trovato, con la chiamata di prima: la foto ridotta (oltre `maxPixels`) tiene la riapertura per i tasselli,
   * che apre `/proc/self/fd/N` **dopo** che il descrittore è stato chiuso. Se un altro file prende quel numero, il
   * tassello legge lui. Questa prova mostra il pericolo: resta verde finché la chiamata di prima fa quel che faceva.
   */
  @Test
  fun theOldProcPathPatternReopensAnotherFileAfterTheDescriptorCloses() = runBlocking<Unit> {
    val original = photo("f838-originale.png", 5)
    val other = photo("f838-altra.png", 11)
    val image = ParcelFileDescriptor.open(original, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
      FluidDecodedImage.decode(File("/proc/self/fd/${pfd.fd}"), maxPixels = 100_000, animate = false)
    }
    assertTrue("ridotta: ha i tasselli", image.width < 800)
    // Un altro file prende il numero libero più basso: quello appena chiuso.
    ParcelFileDescriptor.open(other, ParcelFileDescriptor.MODE_READ_ONLY).use { _ ->
      val tile = runCatching { image.openRegionForTest()?.bytes() }
      log("tassello col percorso di prima: ${tile.map { it?.size }} byte; originale ${original.length()}, altra ${other.length()}")
      val bytes = tile.getOrNull()
      assertFalse("il tassello non legge l'originale", bytes != null && bytes.contentEquals(original.readBytes()))
    }
  }

  @Test
  fun aPhotoFromAProxyDecodesAndItsTilesReopenTheSameBytes() = runBlocking<Unit> {
    val original = photo("f838-b.png", 7)
    val source = ProxySource(original, "foto.png", "image/png")
    val image = FluidDecodedImage.decode(context, source, maxPixels = 100_000, animate = false)
    assertTrue(image.width < 800)
    assertEquals(800, image.sourceWidth)
    // Un altro file apre i suoi descrittori nel frattempo: il tassello riapre comunque dalla sorgente.
    ParcelFileDescriptor.open(photo("f838-c.png", 13), ParcelFileDescriptor.MODE_READ_ONLY).use {
      val tile = image.openRegionForTest()
      assertNotNull(tile)
      assertArrayEquals(original.readBytes(), tile!!.bytes())
    }
    log("foto dal proxy: ${source.proxies} proxy aperti")
  }

  /** Un APK piccolo del sistema, con la sua icona: per l'icona dal proxy. */
  private fun systemApk(): File? = context.packageManager.getInstalledApplications(0)
    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && it.icon != 0 && it.splitSourceDirs.isNullOrEmpty() }
    .map { File(it.sourceDir) }
    .filter { it.canRead() && it.length() in 100_000L..40_000_000L }
    .minByOrNull { it.length() }

  @Test
  fun anApkIconFromAProxyComesFromABoundedCopyOnlyWhenCopiesAreAllowed() = runBlocking<Unit> {
    val apk = checkNotNull(systemApk()) { "nessun APK di sistema leggibile" }
    log("APK di prova: ${apk.path}, ${apk.length()} byte")
    val copies = { File(context.cacheDir, "fluid-viewer").list().orEmpty().toList() }
    val before = copies()
    val allowed = fluidApkIcon(context, ProxySource(apk, "app.apk", "application/vnd.android.package-archive"), 96,
      maxCopyBytes = FluidViewerSource.DefaultMaxCopyBytes)
    log("icona con le copie permesse: ${allowed?.width}")
    assertNotNull("l'icona dell'APK dal proxy", allowed)
    assertEquals("la copia è già cancellata", before, copies())
    val off = fluidApkIcon(context, ProxySource(apk, "app.apk", "application/vnd.android.package-archive"), 96, maxCopyBytes = 0)
    log("icona con le copie spente: ${off?.width}")
    assertEquals(before, copies())
    // Con le copie spente l'icona c'è solo se Android riapre il percorso del proxy: se no niente, mai una copia.
    if (off != null) log("Android ha riaperto il percorso del proxy: l'icona viene da lì")
  }
}
