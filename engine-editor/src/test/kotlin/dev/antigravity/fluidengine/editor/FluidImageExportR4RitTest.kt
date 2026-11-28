package dev.antigravity.fluidengine.editor

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Un provider che non apre niente: `openInputStream` e `openOutputStream` tornano nulla, senza lanciare. */
class SilentProvider : ContentProvider() {
  override fun onCreate(): Boolean = true
  override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? = null
  override fun openTypedAssetFile(uri: Uri, mimeTypeFilter: String, opts: android.os.Bundle?): AssetFileDescriptor? = null
  override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
  override fun getType(uri: Uri): String? = null
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
  override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}

/**
 * R4, Muse W3 37: la scheda e il KDoc dicono che un salvataggio non riuscito lancia `IOException`, ma un indirizzo che
 * non si apre lanciava `IllegalStateException`, che chi cattura `IOException` non prende.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FluidImageExportR4RitTest {

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
  private val dir = File(context.cacheDir, "r4rit-export").apply { mkdirs() }
  private val silent: Uri = Uri.parse("content://r4rit.silent/foto")

  init {
    Robolectric.buildContentProvider(SilentProvider::class.java).create("r4rit.silent")
  }

  @After fun clean() {
    dir.deleteRecursively()
  }

  private fun photo(): File = File(dir, "foto.png").also { f ->
    val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
    f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun assertIo(what: String, block: suspend () -> Unit) {
    try {
      runBlocking { block() }
      fail("$what: il salvataggio risulta riuscito")
    } catch (e: IOException) {
      assertTrue(true)
    } catch (e: IllegalStateException) {
      fail("$what: ${e.javaClass.simpleName} invece di IOException (${e.message})")
    }
  }

  @Test fun unaDestinazioneCheNonSiApreLanciaIOException() = assertIo("destinazione") {
    FluidImageExport.export(context, FluidEditorSource.uri(Uri.fromFile(photo())), FluidImageEdit.Original, silent)
  }

  @Test fun unaFotoCheNonSiApreLanciaIOException() = assertIo("sorgente") {
    FluidImageExport.export(context, FluidEditorSource.uri(silent), FluidImageEdit.Original, File(dir, "out.jpg"))
  }
}
