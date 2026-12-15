package dev.antigravity.fluidengine.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.lang.reflect.Method
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · MG-22 (MyCloud Gallery). `FluidImageExport.export(…, copyMetadata = false)`: la copia esce **senza metadati**: né
 * EXIF di scatto (data, fotocamera, obiettivo, autore), né posizione GPS, nemmeno quando `keepLocation` dice di tenerla.
 * Di serie (`true`) resta tutto com'era nella R38. L'orientamento non si perde: è già nei pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class R39MG22CopyMetadataTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val dir = File(context.cacheDir, "r39-mg22").apply { mkdirs() }

  @After fun clean() {
    dir.deleteRecursively()
  }

  /** Una foto 400×300 (rossa a sinistra, blu a destra) con EXIF vero: data, fotocamera, autore, GPS e verso «ruota 90°». */
  private fun shot(): File {
    val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    paint.color = Color.RED; canvas.drawRect(0f, 0f, 200f, 300f, paint)
    paint.color = Color.BLUE; canvas.drawRect(200f, 0f, 400f, 300f, paint)
    val file = File(dir, "scatto.jpg")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    bitmap.recycle()
    ExifInterface(file.absolutePath).apply {
      setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:08:14 18:30:00")
      setAttribute(ExifInterface.TAG_MAKE, "Pampa")
      setAttribute(ExifInterface.TAG_MODEL, "Prova 1")
      setAttribute(ExifInterface.TAG_ARTIST, "Chi scatta")
      setAttribute(ExifInterface.TAG_COPYRIGHT, "Tutti i diritti")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE, "43/1,46/1,12/1")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "11/1,15/1,0/1")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
      setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
      saveAttributes()
    }
    assertTrue("la foto di prova ha davvero la posizione", ExifInterface(file.absolutePath).getLatLong(FloatArray(2)))
    return file
  }

  private val shotTags = listOf(
    ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_ARTIST,
    ExifInterface.TAG_COPYRIGHT, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
    ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
  )

  @Test fun `con copyMetadata false la copia non porta nessun metadato, nemmeno la posizione chiesta da keepLocation`() = runBlocking {
    val source = shot()
    val out = File(dir, "pulita.jpg")
    val result = FluidImageExport.export(
      context, FluidEditorSource.uri(Uri.fromFile(source)), FluidImageEdit.Original, out,
      keepLocation = true, copyMetadata = false,
    )
    val exif = ExifInterface(out.absolutePath)
    for (tag in shotTags) assertNull("$tag = ${exif.getAttribute(tag)}", exif.getAttribute(tag))
    assertFalse("la posizione è rimasta", exif.getLatLong(FloatArray(2)))
    // Nel file non c'è nemmeno il blocco EXIF: né un APP1 vuoto, né le misure o il verso scritti a parte.
    assertFalse("il file porta ancora un blocco EXIF", String(out.readBytes(), Charsets.ISO_8859_1).contains("Exif"))
    // L'orientamento è nei pixel: il verso «ruota 90°» della foto di partenza ha girato i 400×300 in 300×400.
    assertEquals(300, result.width)
    assertEquals(400, result.height)
    // Senza blocco EXIF il verso non c'è (la libreria lo legge «non definito»): conta che nessuna rotazione o specchio resti.
    val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
    assertTrue("nessuna rotazione o specchio nel file: verso $orientation",
      orientation == 0 || orientation == ExifInterface.ORIENTATION_NORMAL)
  }

  @Test fun `di serie i metadati di scatto e la posizione restano come nella R38`() = runBlocking {
    val source = shot()
    val out = File(dir, "intera.jpg")
    val result = FluidImageExport.export(context, FluidEditorSource.uri(Uri.fromFile(source)), FluidImageEdit.Original, out)
    val exif = ExifInterface(out.absolutePath)
    assertEquals("2026:08:14 18:30:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
    assertEquals("Pampa", exif.getAttribute(ExifInterface.TAG_MAKE))
    assertEquals("Chi scatta", exif.getAttribute(ExifInterface.TAG_ARTIST))
    val place = FloatArray(2)
    assertTrue("di serie la posizione resta", exif.getLatLong(place))
    assertEquals(43.77f, place[0], 0.01f)
    // Il verso si scrive «normale» e i pixel sono girati, come sempre.
    assertEquals(ExifInterface.ORIENTATION_NORMAL, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
    assertEquals(300, result.width)
    assertEquals(400, result.height)
  }

  @Test fun `copyMetadata true con keepLocation false toglie solo la posizione, come prima`() = runBlocking {
    val source = shot()
    val out = File(dir, "senza-posizione.jpg")
    FluidImageExport.export(context, FluidEditorSource.uri(Uri.fromFile(source)), FluidImageEdit.Original, out,
      keepLocation = false, copyMetadata = true)
    val exif = ExifInterface(out.absolutePath)
    assertFalse(exif.getLatLong(FloatArray(2)))
    assertEquals("2026:08:14 18:30:00", exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
  }

  @Test fun `anche verso un indirizzo copyMetadata false pulisce il file`() = runBlocking {
    val source = shot()
    val out = File(dir, "indirizzo.jpg")
    FluidImageExport.export(context, FluidEditorSource.uri(Uri.fromFile(source)), FluidImageEdit.Original,
      Uri.fromFile(out), copyMetadata = false)
    val exif = ExifInterface(out.absolutePath)
    for (tag in shotTags) assertNull("$tag = ${exif.getAttribute(tag)}", exif.getAttribute(tag))
    assertFalse(String(out.readBytes(), Charsets.ISO_8859_1).contains("Exif"))
  }

  // ---- compatibilità: le firme della R38 restano nel bytecode, nascoste al sorgente ----

  private val owner = FluidImageExport::class.java

  // Le firme nascoste (`@Deprecated(level = HIDDEN)`) sono nel bytecode ma marcate «synthetic»: si contano anche quelle.
  private fun exports(): List<Method> = owner.declaredMethods.filter { it.name == "export" }
  private fun defaults(): List<Method> = owner.declaredMethods.filter { it.name == "export\$default" }

  /** I parametri veri di `export`: tutto tranne la `Continuation` finale che aggiunge il compilatore a una `suspend`. */
  private fun realParams(method: Method): List<Class<*>> = method.parameterTypes.toList().dropLast(1)

  @Test fun `le due firme della R38 di export restano pubbliche e la nuova porta copyMetadata in coda`() {
    val long = Long::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val r38File = listOf(Context::class.java, FluidEditorSource::class.java, FluidImageEdit::class.java, File::class.java,
      FluidImageExport.Format::class.java, long, bool)
    val r38Uri = r38File.toMutableList().also { it[3] = Uri::class.java }
    for (old in listOf(r38File, r38Uri)) {
      val found = exports().filter { realParams(it) == old }
      assertEquals("la firma della R38 $old: ${exports().map { realParams(it) }}", 1, found.size)
      assertTrue(java.lang.reflect.Modifier.isPublic(found.single().modifiers))
      // `export$default` è statico: il primo parametro è `this`, poi i veri, poi la `Continuation` e la maschera. Quello
      // della R38 ha la `Continuation` subito dopo `keepLocation`; quello nuovo, dopo `copyMetadata`.
      assertTrue("e il suo `export\$default`, per i binari che usavano i valori di serie",
        defaults().any { d ->
          val tail = d.parameterTypes.toList().drop(1)
          tail.take(old.size) == old && tail.getOrNull(old.size) == kotlin.coroutines.Continuation::class.java
        })
      val next = exports().filter { realParams(it) == old + bool }
      assertEquals("la firma nuova con copyMetadata in coda: ${exports().map { realParams(it) }}", 1, next.size)
    }
  }
}
