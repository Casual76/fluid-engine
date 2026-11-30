package dev.antigravity.fluidengine.vault

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking

/**
 * F8.32 · La ricetta della scheda `moduli/vault.md` («La cartella sicura nei visori»), provata: un fornitore **non
 * esportato** dell'app che dà i file di una sezione come `content://…/<nome>`, col descrittore di
 * [VaultFile.openFileDescriptor]. Chi apre l'`Uri` (`ImageDecoder`, `MediaPlayer`, `FluidViewerSource.of(context, uri)`)
 * legge dalla cassaforte senza copie in chiaro.
 */
class VaultTestProvider : ContentProvider() {
  private fun file(uri: Uri): VaultFile {
    val name = uri.lastPathSegment ?: throw FileNotFoundException(uri.toString())
    return FluidVault.get(context!!, "f832-prove").section("visori").file(name)
  }

  override fun onCreate(): Boolean = true

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw SecurityException("solo lettura")
    val file = file(uri)
    return try {
      runBlocking { file.openFileDescriptor(context!!) }
    } catch (e: VaultException) {
      throw FileNotFoundException("${file.name}: ${e.message}")
    }
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
    val file = file(uri)
    val size = runBlocking { file.openChannel().use { it.size() } }
    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(file.name, size)) }
  }

  override fun getType(uri: Uri): String? = when (uri.lastPathSegment?.substringAfterLast('.')) {
    "jpg" -> "image/jpeg"
    "mp4" -> "video/mp4"
    "pdf" -> "application/pdf"
    else -> null
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

  companion object {
    const val Authority = "dev.antigravity.fluidengine.vault.test.cassaforte"
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }
}
