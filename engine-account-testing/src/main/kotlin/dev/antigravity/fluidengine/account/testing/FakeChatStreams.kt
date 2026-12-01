package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountStreams
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * **La porta dei flussi finta** (M-47, punto 0): i biglietti dello Store finto diventano flussi in memoria. Fa gli stessi
 * controlli della porta vera dello Store (biglietto esistente, non usato, non scaduto, stesso permesso e stesso account,
 * direzione giusta) e consuma il biglietto in un colpo. Lo Store chiude il suo capo del tubo alla revoca, al cambio di
 * account, a un sigillo richiuso: chi scrive o legge riceve `IOException`.
 */
class FakeChatStreams internal constructor(private val store: FakeChatStore) : AccountStreams {
  override fun openWrite(uri: String): OutputStream = store.openTicket(uri, write = true) as OutputStream

  override fun openRead(uri: String): InputStream = store.openTicket(uri, write = false) as InputStream
}

/** Un capo di tubo che lo Store può chiudere da sé. */
internal interface FakeStream {
  fun closeByStore()
}

/** Il flusso in scrittura: raccoglie i byte; alla chiusura lo Store controlla lunghezza e byte in più (§ 3.7). */
internal class FakeWriteStream(
  private val store: FakeChatStore,
  private val ticket: FakeTicket,
  private val interruptAfter: Int?,
) : OutputStream(), FakeStream {
  private val buffer = ByteArrayOutputStream()
  @Volatile private var brokenByStore = false
  private var closed = false

  override fun write(b: Int) {
    check()
    buffer.write(b)
    if (interruptAfter != null && buffer.size() >= interruptAfter) interrupt()
  }

  override fun write(b: ByteArray, off: Int, len: Int) {
    for (i in off until off + len) write(b[i].toInt())
  }

  private fun check() {
    if (brokenByStore) throw IOException("lo Store ha chiuso il tubo")
    if (closed) throw IOException("flusso già chiuso")
  }

  private fun interrupt() {
    brokenByStore = true
    store.finishWrite(ticket, null)
    throw IOException("il flusso si è interrotto a metà")
  }

  override fun close() {
    if (closed) return
    closed = true
    if (brokenByStore) throw IOException("lo Store ha chiuso il tubo")
    store.finishWrite(ticket, buffer.toByteArray())
  }

  override fun closeByStore() {
    if (!closed && !brokenByStore) {
      brokenByStore = true
      store.finishWrite(ticket, null)
    }
  }
}

/** Il flusso in lettura: i byte decifrati «a flusso». Chiuso dallo Store per un errore, lancia in fondo. */
internal class FakeReadStream(private val bytes: ByteArray, private val errorAtEnd: Boolean) : InputStream(), FakeStream {
  private var pos = 0
  @Volatile private var brokenByStore = false

  override fun read(): Int {
    if (brokenByStore) throw IOException("lo Store ha chiuso il tubo per un errore")
    if (pos >= bytes.size) {
      if (errorAtEnd) throw IOException("il tubo si è chiuso per un errore")
      return -1
    }
    return bytes[pos++].toInt() and 0xFF
  }

  override fun closeByStore() {
    brokenByStore = true
  }
}
