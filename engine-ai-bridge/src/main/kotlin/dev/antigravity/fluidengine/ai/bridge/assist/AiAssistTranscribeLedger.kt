package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Metadati privati nella radice di P-31a, fuori dalle cartelle dei risultati e dai backup.
 * Nessun riferimento a file, credenziali, richieste o ricevute. Un registro per grafo.
 */
internal class AiAssistTranscribeLedger(private val directory: File?) {
  private val denials = ConcurrentHashMap<String, Boolean>()
  private val blockedReads = ConcurrentHashMap.newKeySet<String>()

  // Consultato anche sotto il lock dei risultati: solo memoria. Al riavvio è la riconciliazione
  // a filtrare le voci prima che diventino visibili.
  fun blocksReading(pkg: String): Boolean =
    "$pkg|${AiAssistError.NeedsApp}" in blockedReads || "$pkg|${AiAssistError.NeedsTranscribe}" in blockedReads

  private fun hash(id: String) = Base64.getUrlEncoder().withoutPadding()
    .encodeToString(MessageDigest.getInstance("SHA-256").digest(id.toByteArray()))

  private fun marker(id: String) = directory?.let { File(it, ".denied-" + hash(id)) }

  fun denied(pkg: String, need: String): Boolean =
    denials.computeIfAbsent("$pkg|$need") { marker(it)?.exists() == true }

  /** Prima del tentativo di scrittura. Se il disco manca, il no vale comunque nel processo. */
  fun beginDenial(pkg: String, need: String) {
    val id = "$pkg|$need"
    blockedReads.add(id)
    denials[id] = true
    val file = marker(id) ?: return
    try {
      file.parentFile?.mkdirs()
      FileOutputStream(file).use { it.fd.sync() }
    } catch (_: IOException) {
      // Il deposito principale può ancora confermare il no. Se fallisce, l'ospite segnala l'errore.
    }
  }

  /** Si toglie solo dopo un no durevole o dopo la pulizia e un nuovo sì esplicito. */
  fun committed(pkg: String, need: String, grant: Boolean) {
    val id = "$pkg|$need"
    if (denied(pkg, need)) {
      marker(id)?.let { Files.deleteIfExists(it.toPath()) }
      denials[id] = false
    }
    if (grant) blockedReads.remove(id)
  }

  // R39-AB · Gli stop chiesti mentre il deposito si apre: solo l'impronta di «pacchetto|lavoro».
  private val stops: MutableSet<String> by lazy {
    ConcurrentHashMap.newKeySet<String>().apply {
      directory?.list()?.filter { it.startsWith(StopPrefix) }?.forEach { add(it.removePrefix(StopPrefix)) }
    }
  }

  /** Ricorda lo stop di un lavoro. Vero se è su disco: allora vale anche se il processo muore. */
  fun keepStop(pkg: String, jobId: String): Boolean {
    val id = hash("$pkg|$jobId")
    stops.add(id)
    if (directory == null) return false
    return try {
      directory.mkdirs()
      FileOutputStream(File(directory, StopPrefix + id)).use { it.fd.sync() }
      true
    } catch (_: IOException) {
      false
    }
  }

  /**
   * Applica gli stop ricordati. [visit] riceve chi riconosce i lavori da fermare: se fallisce non si dimentica nulla, e il
   * giro dopo ripete. Uno stop senza il suo lavoro si toglie: lo stesso identificativo può tornare in una richiesta nuova.
   */
  fun applyStops(visit: ((pkg: String, jobId: String) -> Boolean) -> Unit) {
    val kept = stops.toSet()
    if (kept.isEmpty()) return
    visit { pkg, jobId -> hash("$pkg|$jobId") in kept }
    for (id in kept) {
      stops.remove(id)
      runCatching { directory?.let { File(it, StopPrefix + id).delete() } }
    }
  }

  // Solo i termini ancora validi al ritiro della ricevuta. L'impronta comprende modello e revisione.
  private val file get() = File(checkNotNull(directory), ".quota")
  private var retained: Map<String, AiAssistServiceQuota>? = null

  private fun load(): Map<String, AiAssistServiceQuota> {
    retained?.let { return it }
    val data = if (!file.exists()) emptyMap() else DataInputStream(file.inputStream().buffered()).use { input ->
      buildMap {
        repeat(input.readInt()) {
          val key = input.readUTF()
          put(key, AiAssistServiceQuota(input.readLong().takeIf { it > 0 }, input.readLong(), input.readInt()))
        }
      }
    }
    retained = data
    return data
  }

  @Synchronized
  fun carried(route: String, now: Long): AiAssistServiceQuota? {
    val quotas = load()
    if (quotas.isEmpty()) return null
    return quotas[hash(route)]?.takeIf { it.checkAt > now }
  }

  /** carried filtra per tempo anche se la compattazione su disco non riesce. Un termine
   * ancora valido, invece, deve restare nella riga sorgente fino alla conferma del trasferimento. */
  fun transfer(quotas: Map<String, AiAssistServiceQuota>, now: Long): Boolean {
    val live = quotas.filterValues { it.checkAt > now }
    try {
      retain(live, now)
      return true
    } catch (_: IOException) {
      return live.isEmpty()
    } catch (_: SecurityException) {
      return live.isEmpty()
    }
  }

  /** Scrivere prima di rimuovere la ricevuta. Dopo un'interruzione il passaggio è ripetibile. */
  @Synchronized
  fun retain(active: Map<String, AiAssistServiceQuota>, now: Long) {
    val previous = load()
    if (active.isEmpty() && previous.values.none { it.checkAt <= now }) return
    val kept = previous.filterValues { it.checkAt > now }.toMutableMap()
    for ((route, q) in active) {
      if (q.checkAt <= now) continue
      val key = hash(route)
      if ((kept[key]?.checkAt ?: 0L) < q.checkAt) kept[key] = q
    }
    if (kept == previous) return
    if (kept.isEmpty()) {
      Files.deleteIfExists(file.toPath())
    } else {
      file.parentFile?.mkdirs()
      val temp = File(file.parentFile, ".quota.tmp")
      try {
        FileOutputStream(temp).use { stream ->
          val out = DataOutputStream(stream.buffered())
          out.writeInt(kept.size)
          for ((key, q) in kept) {
            out.writeUTF(key)
            out.writeLong(q.eligibleAt ?: 0)
            out.writeLong(q.checkAt)
            out.writeInt(q.failures)
          }
          out.flush()
          stream.fd.sync()
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      } finally { temp.delete() }
    }
    retained = kept
  }

  private companion object {
    const val StopPrefix = ".stop-"
  }
}
