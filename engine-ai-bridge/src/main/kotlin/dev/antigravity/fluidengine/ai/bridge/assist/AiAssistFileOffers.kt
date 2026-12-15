package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

/** P-31b. Salvare jobKey prima della chiamata. Chiudere solo ad audioReleased o a lavoro annullato. */
class AiAssistAudioOffer internal constructor(
  val uri: String,
  val bytes: Long,
  val fingerprint: String,
  private val release: () -> Unit,
) : Closeable {
  internal var created = false
  internal var onRefused: () -> Unit = {}
  override fun close() = release()
  override fun toString() = "AiAssistAudioOffer(bytes=$bytes)"
}

/**
 * Impronta P-31b/P-36 dell'originale. SHA-256 esadecimale minuscolo dei primi e degli ultimi
 * 1.048.576 byte, in quest'ordine, seguiti dalla dimensione in otto byte big endian.
 * Le finestre sovrapposte contano entrambe. Fino a un MiB si legge due volte tutto il file.
 * [channel] deve permettere letture posizionali e resta aperto con la posizione invariata.
 * Non sostituisce lo SHA-256 integrale di ciascun pezzo preparato.
 */
fun audioFingerprint(channel: FileChannel): String {
  val sha = MessageDigest.getInstance("SHA-256")
  val size = channel.size()
  val length = minOf(size, 1_048_576L).toInt()
  val buffer = ByteBuffer.allocate(65536)
  for (start in longArrayOf(0, size - length)) {
    var offset = 0
    while (offset < length) {
      buffer.clear()
      buffer.limit(minOf(buffer.capacity(), length - offset))
      val n = channel.read(buffer, start + offset)
      if (n <= 0) throw FileNotFoundException("audio_changed")
      sha.update(buffer.array(), 0, n)
      offset += n
    }
  }
  return sha.digest(ByteBuffer.allocate(8).putLong(size).array()).joinToString("") { "%02x".format(it) }
}

/** Tabella privata dell'app, fuori dal backup. Il provider può nascere prima dell'Application. */
internal class AiAssistFileOffers(
  private val dir: File,
  private val authority: String,
  private val uid: (String) -> Int?,
  private val grant: (String, String) -> Unit,
  private val revoke: (String, String) -> Unit,
) {
  private class Entry(val key: String, val token: String, val path: String, val pkg: String, val uid: Int, val hash: String, var reused: Boolean = false)
  private val index = AtomicFile(File(dir, "audio-offers"))
  private val prefix = "content://$authority/j/"

  private fun <T> locked(block: (MutableList<Entry>) -> T): T = synchronized(AiAssistFileOffers::class.java) {
    RandomAccessFile(File(dir, "audio-offers.lock"), "rw").use { file ->
      file.channel.lock().use {
        val entries = if (index.baseFile.exists() || File(dir, "audio-offers.bak").exists()) {
          DataInputStream(index.openRead()).use { input ->
            val header = input.readInt()
            // Il formato iniziale cominciava con il conteggio. Le offerte precedenti possono già essere condivise.
            val count = if (header == -2) input.readInt() else header
            MutableList(count) {
              Entry(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(), input.readInt(), input.readUTF(),
                header != -2 || input.readBoolean())
            }
          }
        } else mutableListOf()
        block(entries)
      }
    }
  }

  private fun save(entries: List<Entry>) {
    val stream = index.startWrite()
    try {
      val out = DataOutputStream(stream)
      out.writeInt(-2)
      out.writeInt(entries.size)
      for (e in entries) {
        out.writeUTF(e.key)
        out.writeUTF(e.token)
        out.writeUTF(e.path)
        out.writeUTF(e.pkg)
        out.writeInt(e.uid)
        out.writeUTF(e.hash)
        out.writeBoolean(e.reused)
      }
      out.flush()
      index.finishWrite(stream)
    } catch (e: Exception) {
      index.failWrite(stream)
      throw e
    }
  }

  fun offer(file: File, jobKey: String, readerPackage: String): AiAssistAudioOffer {
    require(jobKey.isNotBlank() && jobKey.length <= 256)
    val reader = uid(readerPackage) ?: throw AiAssistAttachmentRefused(AiAssistError(AiAssistError.NotAuthorized))
    try {
      val path = file.canonicalFile
      val bytes = path.length()
      if (bytes > AiAssistTranscribe.MaxBytes) throw AiAssistAttachmentRefused(AiAssistError("audio_too_large"))
      if (!path.isFile || bytes == 0L) throw FileNotFoundException()
      val hash = FileInputStream(path).use { audioFingerprint(it.channel) }
      return locked { entries ->
        val old = entries.singleOrNull { it.key == jobKey }
        if (old != null && (old.pkg != readerPackage || old.uid != reader)) {
          throw AiAssistAttachmentRefused(AiAssistError(AiAssistError.NotAuthorized))
        }
        if (old != null && (old.path != path.path || old.hash != hash)) throw AiAssistAttachmentRefused(AiAssistError("audio_changed"))
        val row = old ?: Entry(jobKey, AiAssistDictation.newOpId(), path.path, readerPackage, reader, hash)
        if (old == null) save(entries + row)
        else if (!old.reused) {
          old.reused = true
          save(entries)
        }
        val uri = prefix + row.token
        try {
          grant(readerPackage, uri)
        } catch (e: Exception) {
          if (old == null) save(entries)
          throw e
        }
        AiAssistAudioOffer(uri, bytes, hash) { release(jobKey, row.token) }.also {
          it.created = old == null
          if (old == null) it.onRefused = { releaseIfExclusive(jobKey, row.token) }
        }
      }
    } catch (e: AiAssistAttachmentRefused) {
      throw e
    } catch (_: Exception) {
      throw AiAssistAttachmentRefused(AiAssistError("uri_lost"))
    }
  }

  /** Il controllo e il ritiro avvengono sotto lo stesso lock del rinnovo, anche fra processi diversi. */
  private fun releaseIfExclusive(jobKey: String, token: String) = locked { entries ->
    val e = entries.singleOrNull { it.key == jobKey && it.token == token && !it.reused } ?: return@locked
    save(entries - e)
    revoke(e.pkg, prefix + token)
  }

  fun release(jobKey: String, token: String? = null) = locked { entries ->
    val e = entries.singleOrNull { it.key == jobKey && (token == null || token == it.token) } ?: return@locked
    save(entries - e)
    revoke(e.pkg, prefix + e.token)
  }

  fun open(uri: String, callingUid: Int): ParcelFileDescriptor {
    val entry = locked { entries -> entries.singleOrNull { prefix + it.token == uri } } ?: throw FileNotFoundException("uri_lost")
    if (entry.uid != callingUid || uid(entry.pkg) != callingUid) throw SecurityException(AiAssistError.NotAuthorized)
    val fd = try {
      ParcelFileDescriptor.open(File(entry.path), ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (_: Exception) { throw FileNotFoundException("uri_lost") }
    try {
      // Verifica il descrittore già aperto senza spostare il cursore né riaprire il percorso.
      if (audioFingerprint(FileInputStream(fd.fileDescriptor).channel) != entry.hash) throw FileNotFoundException("audio_changed")
      if (!locked { rows -> rows.any { it.token == entry.token } }) throw FileNotFoundException("uri_lost")
      return fd
    } catch (e: Exception) {
      fd.close()
      throw FileNotFoundException(if (e.message == "audio_changed") "audio_changed" else "uri_lost")
    }
  }

  companion object {
    fun of(context: Context): AiAssistFileOffers {
      val app = context.applicationContext ?: context
      val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
      return AiAssistFileOffers(app.noBackupFilesDir, AiAssistAttachments.authority(app), { pkg ->
        val pm = app.packageManager
        runCatching {
          val id = pm.getPackageUid(pkg, 0)
          id.takeIf { pm.getPackagesForUid(id)?.singleOrNull() == pkg }
        }.getOrNull()
      }, { pkg, uri -> app.grantUriPermission(pkg, Uri.parse(uri), read) },
        { pkg, uri -> app.revokeUriPermission(pkg, Uri.parse(uri), read) })
    }
  }
}
