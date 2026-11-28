@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.output.fluidPdfDocument
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.fluidShareLost
import dev.antigravity.fluidengine.ui.fluid.share.fluidShareOwnFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * F8.29b · `FluidShareItem.Saver`, il modo di tenere l'oggetto del foglio di condivisione in uno stato salvato, e il
 * controllo dei file dopo la ricreazione. Il `Bundle` passa davvero per un `Parcel`, come col processo ucciso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p29bShareItemSaverTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @After fun stop() {
    File(context.filesDir, "f8-29b").deleteRecursively()
    File(FluidShareFiles.root(context), "f8-29b").deleteRecursively()
  }

  private val scope = object : SaverScope {
    override fun canBeSaved(value: Any): Boolean = true
  }

  private fun save(item: FluidShareItem?): Any? = with(FluidShareItem.Saver) { scope.save(item) }

  /** Il valore salvato dentro un `Bundle`, scritto in un `Parcel` e riletto: la strada del processo ripristinato. */
  @Suppress("UNCHECKED_CAST", "DEPRECATION")
  private fun throughParcel(value: Any): Any {
    val bundle = Bundle().apply { putParcelableArrayList("valori", arrayListOf(value) as ArrayList<Parcelable?>) }
    val parcel = Parcel.obtain()
    try {
      parcel.writeBundle(bundle)
      parcel.setDataPosition(0)
      val back = parcel.readBundle(javaClass.classLoader)!!
      return (back.getParcelableArrayList<Parcelable>("valori") as ArrayList<Any?>)[0]!!
    } finally {
      parcel.recycle()
    }
  }

  private fun restore(saved: Any): FluidShareItem? = FluidShareItem.Saver.restore(saved)

  @Test fun `un oggetto completo torna uguale dal Parcel tranne la miniatura`() {
    val preview = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap()
    val item = FluidShareItem(
      title = "Gita a Firenze",
      mimeType = "image/*",
      uris = listOf(Uri.parse("content://dev.antigravity.altraapp.condivisione/foto/1.jpg"), Uri.parse("content://x/y%20z.png")),
      text = "Le foto della gita",
      subject = "Gita",
      sizeBytes = 3_456_789L,
      fileName = "Gita.zip",
      preview = preview,
      detail = "Senza posizione",
      localFiles = listOf(File(context.filesDir, "f8-29b/Razzo.jpg")),
      sensitive = true,
    )
    val back = restore(throughParcel(save(item)!!))
    assertNotNull(back)
    assertEquals(item.copy(preview = null), back)
    assertNull("la miniatura si rilegge dal file", back!!.preview)
  }

  @Test fun `un testo e un link tornano`() {
    for (item in listOf(FluidShareItem.text("Ricordati il libro di storia"), FluidShareItem.link("https://example.org/app", "Fluid Glass"))) {
      assertEquals(item, restore(throughParcel(save(item)!!)))
    }
  }

  @Test fun `null resta null`() {
    assertNull(save(null))
  }

  @Test fun `col documento da stampare o col testo troppo lungo non si salva`() {
    // «Stampa» sparirebbe dopo la ricreazione, e un testo enorme riempirebbe il Bundle: il foglio resta chiuso, come prima.
    val printable = FluidShareItem.text("La pagella").copy(print = fluidPdfDocument("Pagella") { paragraph("Italiano 7") })
    assertNull(save(printable))
    assertNull(save(FluidShareItem.text("a".repeat(20_001))))
    assertNotNull(save(FluidShareItem.text("a".repeat(19_000))))
  }

  // --- I file dopo la ricreazione --------------------------------------------------------------------------------------

  private fun own(path: String): Uri = Uri.parse("content://${FluidShareFiles.authority(context)}/$path")

  @Test fun `l Uri dell engine porta al suo file nella cartella delle uscite`() {
    val root = FluidShareFiles.root(context)
    assertEquals(File(root, "ab12/Voto di matematica.png"), fluidShareOwnFile(context, own("fluid_share/ab12/Voto%20di%20matematica.png")))
    assertNull("un Uri di un'altra app non si guarda", fluidShareOwnFile(context, Uri.parse("content://dev.antigravity.altraapp.condivisione/foto.jpg")))
    assertNull(fluidShareOwnFile(context, Uri.parse("https://example.org/fluid_share/x")))
    assertEquals("fuori dalla cartella: la radice, che non e' un file", root, fluidShareOwnFile(context, own("altro/x.png")))
    assertEquals("con «..» nel percorso: la radice", root, fluidShareOwnFile(context, own("fluid_share/../shared_prefs/x.xml")))
  }

  @Test fun `un file sparito si vede, uno al suo posto no`() {
    val dir = File(FluidShareFiles.root(context), "f8-29b").apply { mkdirs() }
    val file = File(dir, "Voto.png").apply { writeBytes(ByteArray(100)) }
    val item = FluidShareItem.file(own("fluid_share/f8-29b/Voto.png"), "Voto.png", "image/png")
    assertFalse(fluidShareLost(context, item, null))
    assertTrue("un Uri che esce dalla cartella con «..» conta come sparito",
      fluidShareLost(context, item.copy(uris = listOf(own("fluid_share/../shared_prefs/x.xml"))), null))
    assertTrue(file.delete())
    assertTrue(fluidShareLost(context, item, null))
    // Un file dell'app sparito: conta solo se non c'e' nemmeno la copia fatta prima (quella partirebbe al suo posto).
    val photo = File(context.filesDir, "f8-29b/Fiori.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(10)) }
    val local = FluidShareItem(title = "1 foto", mimeType = "image/jpeg", localFiles = listOf(photo))
    assertFalse(fluidShareLost(context, local, null))
    assertTrue(photo.delete())
    assertTrue(fluidShareLost(context, local, null))
  }

  @Test fun `il controllo di cento file - quanto costa sul PC`() {
    // Una volta per ricreazione, sul thread principale: un `stat` per file. Per il confronto col tablet, non un tetto.
    val dir = File(context.filesDir, "f8-29b/album").apply { mkdirs() }
    val files = (1..100).map { File(dir, "foto-$it.jpg").apply { writeBytes(ByteArray(16)) } }
    val shareDir = File(FluidShareFiles.root(context), "f8-29b").apply { mkdirs() }
    val outputs = (1..100).map { File(shareDir, "uscita-$it.png").apply { writeBytes(ByteArray(16)) } }
    val local = FluidShareItem(title = "100 foto", mimeType = "image/*", localFiles = files)
    val engine = FluidShareItem(title = "100 uscite", mimeType = "image/*", uris = outputs.map { own("fluid_share/f8-29b/${it.name}") })
    val one = FluidShareItem.file(own("fluid_share/f8-29b/uscita-1.png"), "uscita-1.png", "image/png")
    repeat(3) { fluidShareLost(context, local, null); fluidShareLost(context, engine, null); fluidShareLost(context, one, null) }
    val t0 = System.nanoTime()
    assertFalse(fluidShareLost(context, local, null))
    val t1 = System.nanoTime()
    assertFalse(fluidShareLost(context, engine, null))
    val t2 = System.nanoTime()
    assertFalse(fluidShareLost(context, one, null))
    val t3 = System.nanoTime()
    println(
      "F8.29b · controllo dopo la ricreazione: 100 file dell'app ${(t1 - t0) / 1000} µs, 100 uscite dell'engine " +
        "${(t2 - t1) / 1000} µs, un'uscita ${(t3 - t2) / 1000} µs",
    )
  }
}
