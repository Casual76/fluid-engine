package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * F9.13 · Il registro dell'app (§ 8.5 della bozza): quale chat di PampAI va con quale file, per «Riprendi la
 * conversazione» nel visore. **La chiave la da' l'app**: un'[identity] stabile del file (l'id nel suo indice, o server +
 * share + id del NAS) e una [revision] del contenuto. La revisione e' una **stringa opaca** e si confronta cosi' com'e' (la
 * conferma del thread di Pampa Archive del 29/11): non dev'essere un'impronta del contenuto, l'archivio usa identita' del
 * file, peso, data e id sul server, perche' rileggere un file del NAS costerebbe troppo.
 *
 * - Si salvano **solo impronte col sale** (SHA-256 del sale e della chiave): nel file non ci sono nomi, percorsi o
 *   revisioni in chiaro. Il nome segreto della chat si salva (serve per chiedere a PampAI), mai nei log.
 * - Al piu' [capacity] file (200): il meno usato di recente esce, e perde solo la scorciatoia nel visore; la chat resta in
 *   PampAI.
 * - Un file con un'altra revisione **non** trova la chat di prima: va in una chat nuova.
 * - Quando `assist_chat` dice che la chat non c'e' piu', l'app chiama [forgetChat].
 *
 * [open] lo tiene in `noBackupFilesDir` (fuori dal backup), un file per app.
 */
class AiAssistFileChats internal constructor(
  private val file: File?,
  private val salt: ByteArray,
  private val capacity: Int = DefaultCapacity,
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  private class Entry(val key: String, val chatId: String, var usedAt: Long)

  private val lock = Any()
  private val entries = LinkedHashMap<String, Entry>()

  init {
    load()
  }

  /** Il nome segreto della chat di questo file **con questa revisione**, se c'e'. */
  fun chatFor(identity: String, revision: String): String? = synchronized(lock) {
    val entry = entries[key(identity, revision)] ?: return null
    entry.usedAt = clock()
    save()
    entry.chatId
  }

  /**
   * Ricorda la chat [chatId] per il file ([identity], [revision]). Le voci dello stesso file con un'altra revisione
   * restano (la loro chat c'e' ancora in PampAI) ma non si trovano piu' con la revisione nuova.
   */
  fun remember(identity: String, revision: String, chatId: String) = synchronized(lock) {
    val k = key(identity, revision)
    entries[k] = Entry(k, chatId, clock())
    while (entries.size > capacity) {
      val oldest = entries.values.minByOrNull { it.usedAt } ?: break
      entries.remove(oldest.key)
    }
    save()
  }

  /** La chat non c'e' piu' in PampAI (`assist_chat` con `exists = false`): le sue voci si tolgono. */
  fun forgetChat(chatId: String) = synchronized(lock) {
    if (entries.values.removeAll { it.chatId == chatId }) save()
  }

  /** Quanti file ricorda. */
  val size: Int get() = synchronized(lock) { entries.size }

  /** L'impronta col sale della chiave: l'identita' e la revisione, separate da un byte che non sta in un testo. */
  private fun key(identity: String, revision: String): String {
    val d = MessageDigest.getInstance("SHA-256")
    d.update(salt)
    d.update(identity.toByteArray(Charsets.UTF_8))
    d.update(0)
    d.update(revision.toByteArray(Charsets.UTF_8))
    return d.digest().joinToString("") { "%02x".format(it) }
  }

  private fun load() {
    val f = file ?: return
    if (!f.isFile) return
    val json = runCatching { AiAssistProtocol.json.parseToJsonElement(f.readText()) as? JsonObject }.getOrNull() ?: return
    (json["entries"] as? JsonArray).orEmpty().forEach { e ->
      val o = e as? JsonObject ?: return@forEach
      val k = (o["k"] as? JsonPrimitive)?.content ?: return@forEach
      val c = (o["c"] as? JsonPrimitive)?.content ?: return@forEach
      val t = (o["t"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
      entries[k] = Entry(k, c, t)
    }
  }

  private fun save() {
    val f = file ?: return
    val json = buildJsonObject {
      put("v", 1)
      put("entries", buildJsonArray {
        entries.values.forEach { e -> add(buildJsonObject { put("k", e.key); put("c", e.chatId); put("t", e.usedAt) }) }
      })
    }
    runCatching {
      f.parentFile?.mkdirs()
      val tmp = File(f.path + ".tmp")
      tmp.writeText(json.toString())
      if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
  }

  override fun toString(): String = "AiAssistFileChats(size=$size)"

  companion object {
    const val DefaultCapacity = 200
    private const val FileName = "fluid-ai-assist-file-chats.json"
    private const val SaltName = "fluid-ai-assist-file-chats.salt"

    /** Il registro di [context], in `noBackupFilesDir`, col suo sale (creato la prima volta). */
    fun open(context: Context, capacity: Int = DefaultCapacity): AiAssistFileChats {
      val dir = context.applicationContext.noBackupFilesDir
      return inDirectory(dir, capacity)
    }

    /** Lo stesso in una cartella qualunque (per le prove). */
    fun inDirectory(dir: File, capacity: Int = DefaultCapacity, clock: () -> Long = { System.currentTimeMillis() }): AiAssistFileChats {
      dir.mkdirs()
      val saltFile = File(dir, SaltName)
      val salt = saltFile.takeIf { it.isFile }?.readBytes()?.takeIf { it.size == 32 } ?: ByteArray(32).also {
        SecureRandom().nextBytes(it)
        saltFile.writeBytes(it)
      }
      return AiAssistFileChats(File(dir, FileName), salt, capacity, clock)
    }

    /** Un registro solo in memoria. */
    fun inMemory(capacity: Int = DefaultCapacity): AiAssistFileChats = AiAssistFileChats(null, ByteArray(32).also { SecureRandom().nextBytes(it) }, capacity)
  }
}
