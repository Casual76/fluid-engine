package dev.antigravity.fluidengine.account

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * M-47 · La porta dei flussi, accanto ad [AccountTransport] (contratto della Chat § 1.5, correzione C1): apre in scrittura
 * o in lettura un biglietto `content://` che lo Store ha dato in una risposta (`chat.file.prepare`, `chat.file.open`,
 * `chat.backup.put`, `chat.backup.get`). **Mail non tocca mai un indirizzo**: la facciata `PampaChats` prende il
 * biglietto dalla risposta e le dà un flusso.
 *
 * È un'interfaccia a parte, non un secondo metodo di [AccountTransport]: quella è una `fun interface` che le prove
 * scrivono come una funzione, e un metodo in più le romperebbe. Nelle prove la sostituisce la porta finta di
 * `engine-account-testing`, coi flussi in memoria e i guasti piazzabili.
 */
interface AccountStreams {
  /** Il flusso dove scrivere il file in chiaro; lo Store lo cifra mentre arriva. Chiuderlo vuol dire «finito». */
  @Throws(IOException::class)
  fun openWrite(uri: String): OutputStream

  /**
   * Il flusso da cui leggere. Arrivato in fondo, un flusso che lo Store ha chiuso **per un errore** (il sì tolto, un
   * sigillo richiuso, un guasto) lancia `IOException` invece di finire pulito: il file letto è incompleto.
   */
  @Throws(IOException::class)
  fun openRead(uri: String): InputStream

  companion object {
    /** La porta vera: `openFileDescriptor` sul provider dello Store, coi tubi che dicono se l'altro capo è caduto. */
    fun system(context: Context): AccountStreams = SystemAccountStreams(context.applicationContext)
  }
}

private class SystemAccountStreams(private val context: Context) : AccountStreams {
  override fun openWrite(uri: String): OutputStream =
    ParcelFileDescriptor.AutoCloseOutputStream(open(uri, "w"))

  override fun openRead(uri: String): InputStream {
    val pfd = open(uri, "r")
    return CheckedInput(pfd)
  }

  private fun open(uri: String, mode: String): ParcelFileDescriptor = try {
    context.contentResolver.openFileDescriptor(Uri.parse(uri), mode) ?: throw IOException("nessun descrittore")
  } catch (e: FileNotFoundException) {
    throw IOException("biglietto rifiutato", e)
  } catch (e: SecurityException) {
    throw IOException("biglietto rifiutato", e)
  }

  /** In fondo al flusso chiede al tubo se l'altro capo si è chiuso per un errore (`createReliablePipe`). */
  private class CheckedInput(private val pfd: ParcelFileDescriptor) :
    FilterInputStream(ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
    override fun read(): Int = super.read().also { if (it < 0) pfd.checkError() }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it < 0) pfd.checkError() }
  }
}
