package dev.antigravity.fluidengine.viewer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Point
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8.89 (E-60 di Pampa Archive) · Le tessere chiedono la miniatura **prima** alla cache dell'app e alla sorgente, e solo
 * se non c'è la fa l'engine leggendo il file. Le scene: una sorgente finta che le dà e una che non le ha, la cache
 * dell'app agganciata, il riavvio simulato (la memoria vuota e il file sparito: la miniatura viene dalla cache senza
 * rileggerlo), la revisione nella chiave, il provider con `openTypedAssetFile`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p89ThumbnailSourceTest {
  private val context get() = RuntimeEnvironment.getApplication()
  private val dir: File = Files.createTempDirectory("f8p89").toFile()

  @Before fun clean() {
    // Come FluidFileThumbnailsTest: la griglia normale. La quota stretta delle prove resta quella dei visori.
    val manager = org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.ActivityManager::class.java))
    manager.setMemoryClass(512)
    manager.setMemoryInfo(android.app.ActivityManager.MemoryInfo().apply { totalMem = 8L shl 30; availMem = 4L shl 30 })
    org.robolectric.util.ReflectionHelpers.setStaticField(
      dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources::class.java, "process", null)
    FluidFileThumbnails.clear()
    FluidFileThumbnails.appCache = null
  }

  @After fun restore() {
    FluidFileThumbnails.appCache = null
    FluidFileThumbnails.clear()
  }

  // --- Gli attrezzi ----------------------------------------------------------------------------------------------------

  private fun file(name: String, text: String, revision: String? = null, mime: String? = null): FluidViewerFile {
    val disk = File(dir, name).apply { writeText(text) }
    return FluidViewerFile(Uri.fromFile(disk), name, mime, disk.length(), revision = revision)
  }

  /** Un'immagine piena di [color], larga [width] e alta [height], in PNG. */
  private fun png(width: Int, height: Int, color: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    return ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() }
  }

  private fun load(file: FluidViewerFile, size: Int = 320, source: FluidThumbnailSource? = null) =
    runBlocking { FluidFileThumbnails.load(context, file, size, source = source) }

  private fun centre(thumbnail: FluidFileThumbnail): Int =
    thumbnail.image.asAndroidBitmap().let { it.getPixel(it.width / 2, it.height / 2) }

  /** La cache dell'app finta: una mappa, con i conti di letture e scritture. */
  private class MapCache : FluidThumbnailCache {
    val stored = ConcurrentHashMap<FluidThumbnailKey, FluidThumbnailData>()
    val reads = AtomicInteger()
    val writes = AtomicInteger()
    override suspend fun read(key: FluidThumbnailKey): FluidThumbnailData? { reads.incrementAndGet(); return stored[key] }
    override suspend fun write(key: FluidThumbnailKey, data: FluidThumbnailData) { writes.incrementAndGet(); stored[key] = data }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    val until = System.nanoTime() + 10_000_000_000L
    while (!condition()) {
      assertTrue("Non arriva: $what", System.nanoTime() < until)
      Thread.sleep(10)
    }
  }

  // --- Le prove ----------------------------------------------------------------------------------------------------------

  @Test fun `una sorgente che ha la miniatura la da' alla tessera, senza leggere il file`() {
    val asked = AtomicInteger()
    val red = png(640, 320, Color.RED)
    val source = FluidThumbnailSource { _, _, sizePx -> asked.incrementAndGet(); assertEquals(320, sizePx); FluidThumbnailData(red) }
    // Un tipo che l'engine non sa disegnare: da solo darebbe l'icona del documento.
    val blend = file("Scena.blend", "byte qualsiasi")
    val thumbnail = load(blend, source = source)
    assertFalse("È la miniatura della sorgente, non l'icona", thumbnail.isPlaceholder)
    assertEquals(1, asked.get())
    assertEquals(Color.RED, centre(thumbnail))
    // Rimpicciolita al lato della tessera, con le proporzioni.
    val bitmap = thumbnail.image.asAndroidBitmap()
    assertEquals(320, bitmap.width)
    assertEquals(160, bitmap.height)
    // Senza dire se riempie, decide il tipo: un file che non è una foto sta intero.
    assertFalse(thumbnail.fillsFrame)
    // La seconda volta viene dalla memoria, come prima.
    load(blend, source = source)
    assertEquals(1, asked.get())
  }

  @Test fun `la sorgente dice se riempie, e una foto riempie anche senza dirlo`() {
    val blue = png(200, 200, Color.BLUE)
    val sheet = load(file("Pagina.blend", "x"), source = FluidThumbnailSource { _, _, _ -> FluidThumbnailData(blue, fillsFrame = true) })
    assertTrue(sheet.fillsFrame)
    val photo = load(file("Foto.jpg", "non è un JPEG vero"), source = FluidThumbnailSource { _, _, _ -> FluidThumbnailData(blue) })
    assertFalse(photo.isPlaceholder)
    assertTrue("Un'immagine riempie la tessera", photo.fillsFrame)
  }

  @Test fun `una sorgente senza miniatura, o che sbaglia, lascia fare all'engine come prima`() {
    val text = "Lunedì 3 novembre. Il vento gira a nord-ovest e la duna si muove."
    val none = load(file("Diario.txt", text), source = FluidThumbnailSource { _, _, _ -> null })
    assertFalse("Il testo lo disegna l'engine", none.isPlaceholder)
    FluidFileThumbnails.clear()
    val broken = load(file("Diario2.txt", text), source = FluidThumbnailSource { _, _, _ -> error("Il server non risponde") })
    assertFalse(broken.isPlaceholder)
    FluidFileThumbnails.clear()
    val garbage = load(file("Diario3.txt", text), source = FluidThumbnailSource { _, _, _ -> FluidThumbnailData(byteArrayOf(1, 2, 3)) })
    assertFalse("Byte che non sono un'immagine valgono come «non c'è»", garbage.isPlaceholder)
    FluidFileThumbnails.clear()
    // E per un tipo sconosciuto resta l'icona del documento.
    val binary = File(dir, "Scena2.blend").apply { writeBytes(ByteArray(512) { (it * 37).toByte() }) }
    val blend = FluidViewerFile(Uri.fromFile(binary), binary.name, null, binary.length())
    assertTrue(load(blend, source = FluidThumbnailSource { _, _, _ -> null }).isPlaceholder)
  }

  @Test fun `senza sorgente e senza cache tutto resta com'era`() {
    val plain = load(file("Note.txt", "Una riga di prova\nE un'altra"))
    assertFalse(plain.isPlaceholder)
    assertNull(FluidFileThumbnails.appCache)
  }

  @Test fun `la cache dell'app riceve la miniatura dell'engine e la ridà dopo un riavvio senza rileggere il file`() {
    val cache = MapCache()
    FluidFileThumbnails.appCache = cache
    val notes = file("Appunti.kt", "package prova\n\nfun main() = println(\"ciao\")\n", revision = "etag-1")
    val first = load(notes)
    assertFalse(first.isPlaceholder)
    waitFor("la scrittura nella cache dell'app") { cache.stored.isNotEmpty() }
    val (key, data) = cache.stored.entries.single().let { it.key to it.value }
    assertEquals(notes.uri.toString(), key.uri)
    assertEquals("etag-1", key.revision)
    assertEquals(64, key.id.length)
    assertEquals("Un foglio di codice sta intero", false, data.fillsFrame)
    assertEquals(1, cache.writes.get())

    // Il riavvio: la memoria è vuota, e il file non si può più leggere (il NAS è lontano).
    FluidFileThumbnails.clear()
    assertTrue(File(requireNotNull(notes.uri.path)).delete())
    val again = load(notes)
    assertFalse("Dalla cache dell'app, non l'icona del file che manca", again.isPlaceholder)
    assertEquals(first.image.width, again.image.width)
    assertEquals(first.image.height, again.image.height)
    assertFalse(again.fillsFrame)
    assertEquals("Niente di nuovo da scrivere", 1, cache.writes.get())
  }

  @Test fun `la revisione e' nella chiave, e un file cambiato non riprende la miniatura vecchia`() {
    val cache = MapCache()
    FluidFileThumbnails.appCache = cache
    val v1 = file("Testo.txt", "Prima versione", revision = "r1")
    load(v1)
    waitFor("la prima scrittura") { cache.stored.size == 1 }
    // Stesso indirizzo, stessa dimensione, revisione nuova: la memoria e la cache non la danno per buona.
    val v2 = v1.copy(revision = "r2")
    File(requireNotNull(v1.uri.path)).writeText("Altra versione")
    val readsBefore = cache.reads.get()
    load(v2)
    assertTrue("La cache è stata interrogata con la chiave nuova", cache.reads.get() > readsBefore)
    waitFor("la seconda scrittura") { cache.stored.size == 2 }
    assertEquals(setOf("r1", "r2"), cache.stored.keys.map { it.revision }.toSet())
    // Senza revisione la chiave usa dimensione e data; un file senza nessuna delle tre non va in cache.
    val bare = FluidViewerFile(Uri.fromFile(File(dir, "Senza.txt").apply { writeText("niente") }), "Senza.txt")
    load(bare)
    Thread.sleep(200)
    assertTrue(cache.stored.keys.none { it.uri == bare.uri.toString() })
  }

  @Test fun `la cache dell'app viene prima della sorgente`() {
    val cache = MapCache()
    FluidFileThumbnails.appCache = cache
    val asked = AtomicInteger()
    val green = png(100, 100, Color.GREEN)
    val red = png(100, 100, Color.RED)
    val doc = file("Disegno.blend", "x", revision = "7")
    val source = FluidThumbnailSource { _, _, _ -> asked.incrementAndGet(); FluidThumbnailData(red) }
    // Una prima volta per conoscere la chiave: dalla sorgente, che la cache non riceve (la sorgente l'ha già).
    val fromSource = load(doc, source = source)
    assertEquals(Color.RED, centre(fromSource))
    Thread.sleep(200)
    assertTrue("Le miniature della sorgente non si riscrivono nella cache", cache.stored.isEmpty())
    assertEquals(1, asked.get())
    // L'app mette la sua nella cache con la chiave della tessera: dopo un riavvio vince lei.
    val key = requireNotNull(FluidThumbnailKey.of(doc, 320, FluidThumbnailLook.Light,
      FluidViewerRegistry.families.joinToString(",") { it.id }))
    cache.stored[key] = FluidThumbnailData(green)
    FluidFileThumbnails.clear()
    assertEquals(Color.GREEN, centre(load(doc, source = source)))
    assertEquals("La sorgente non si chiede", 1, asked.get())
  }

  @Test fun `il provider da' la miniatura con openTypedAssetFile e la misura chiesta`() {
    Thumbs.image = File(dir, "miniatura.png").apply { writeBytes(png(256, 128, Color.MAGENTA)) }
    Thumbs.sizes.clear()
    Robolectric.buildContentProvider(Thumbs::class.java).create(Thumbs.Authority)
    val nas = FluidViewerFile(Uri.parse("content://${Thumbs.Authority}/nas/Vacanze.blend"), "Vacanze.blend", sizeBytes = 84_000_000L)
    val thumbnail = load(nas, size = 200, source = FluidThumbnailSource.Provider)
    assertFalse(thumbnail.isPlaceholder)
    assertEquals(Color.MAGENTA, centre(thumbnail))
    assertEquals(Point(224, 224), Thumbs.sizes.single())
    // Un indirizzo che non è content:// non passa dal provider.
    assertNull(runBlocking { FluidThumbnailSource.Provider.thumbnail(context, file("Locale.txt", "x"), 200) })
    // Un file che il provider non ha: null, e la tessera ha l'icona dell'engine.
    FluidFileThumbnails.clear()
    val missing = FluidViewerFile(Uri.parse("content://${Thumbs.Authority}/manca/Altro.blend"), "Altro.blend", sizeBytes = 10L)
    assertTrue(load(missing, size = 200, source = FluidThumbnailSource.Provider).isPlaceholder)
  }

  @Test fun `la chiave della cache e' stabile e cambia con colori, misura e revisione`() {
    val file = FluidViewerFile(Uri.parse("content://a/b"), "b.txt", sizeBytes = 10L, modifiedAtMillis = 20L)
    val one = requireNotNull(FluidThumbnailKey.of(file, 320, FluidThumbnailLook.Light, ""))
    val same = requireNotNull(FluidThumbnailKey.of(file.copy(), 320, FluidThumbnailLook.Light, ""))
    assertEquals(one, same)
    assertEquals(one.id, same.id)
    assertEquals("10:20", one.revision)
    assertTrue(one.id != requireNotNull(FluidThumbnailKey.of(file, 320, FluidThumbnailLook.Dark, "")).id)
    assertTrue(one.id != requireNotNull(FluidThumbnailKey.of(file, 352, FluidThumbnailLook.Light, "")).id)
    assertTrue(one.id != requireNotNull(FluidThumbnailKey.of(file.copy(revision = "x"), 320, FluidThumbnailLook.Light, "")).id)
    assertNull(FluidThumbnailKey.of(FluidViewerFile(Uri.parse("content://a/c"), "c.txt"), 320, FluidThumbnailLook.Light, ""))
    assertNotNull(FluidThumbnailKey.of(FluidViewerFile(Uri.parse("content://a/c"), "c.txt", revision = "1"), 320,
      FluidThumbnailLook.Light, ""))
  }

  /** Il provider dell'archivio di prova: dà la miniatura dei file del NAS, non di quelli che mancano. */
  class Thumbs : ContentProvider() {
    companion object {
      const val Authority = "f8p89.miniature"
      @Volatile var image: File? = null
      val sizes: MutableList<Point> = java.util.Collections.synchronizedList(mutableListOf())
    }

    override fun onCreate() = true

    @Suppress("DEPRECATION")
    override fun openTypedAssetFile(uri: Uri, mimeTypeFilter: String, opts: Bundle?, signal: CancellationSignal?): AssetFileDescriptor? {
      if (uri.pathSegments.firstOrNull() != "nas") throw java.io.FileNotFoundException("Niente miniatura per $uri")
      assertEquals("image/*", mimeTypeFilter)
      opts?.getParcelable<Point>("android.content.extra.SIZE")?.let { sizes += it }
      val file = requireNotNull(image)
      return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
    }

    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
      sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
  }
}
