package dev.antigravity.fluidengine.viewer.graphics

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile

/**
 * F8.38 · Un fornitore **non esportato** che dà i file del corpus come descrittori proxy
 * (`StorageManager.openProxyFileDescriptor`), come il fornitore dei file del NAS e della cartella sicura di Pampa Archive:
 * chi apre l'`Uri` riceve un descrittore che non si riapre da `/proc/self/fd/N`.
 */
class ProxyCorpusProvider : ContentProvider() {
  override fun onCreate(): Boolean = true

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    if (mode != "r") throw SecurityException("solo lettura")
    return proxy(context!!, corpusFile(context!!, uri.lastPathSegment ?: throw FileNotFoundException(uri.toString())))
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
    val file = corpusFile(context!!, uri.lastPathSegment ?: throw FileNotFoundException(uri.toString()))
    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(file.name, file.length())) }
  }

  override fun getType(uri: Uri): String? = when (uri.lastPathSegment?.substringAfterLast('.')) {
    "heic" -> "image/heic"
    "avif" -> "image/avif"
    "dng" -> "image/x-adobe-dng"
    else -> null
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

  companion object {
    const val Authority = "dev.antigravity.fluidengine.viewer.graphics.test.proxy"
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")

    /** Il file del corpus copiato una volta nella cache dell'app di prova (il fornitore legge da lì). */
    fun corpusFile(context: Context, name: String): File {
      val file = File(context.cacheDir, "proxy-corpus/$name")
      if (!file.isFile) {
        file.parentFile!!.mkdirs()
        context.assets.open("corpus/$name").use { input -> file.outputStream().use { input.copyTo(it) } }
      }
      return file
    }

    /** Un proxy di sola lettura sopra [file], con un filo suo. */
    fun proxy(context: Context, file: File): ParcelFileDescriptor {
      val thread = HandlerThread("F838-corpus").apply { start() }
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
  }
}
