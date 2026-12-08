package dev.antigravity.fluidengine.ai.bridge.assist

/** Ruolo del turno nella conversazione originale. */
enum class AiAssistImportRole(internal val wire: String) {
  User("user"),
  Assistant("assistant"),
}

/** Un turno nell'ordine originale. Il testo viene conservato per intero. */
data class AiAssistImportTurn(
  val role: AiAssistImportRole,
  val text: String,
  val timestampMillis: Long,
  val requestId: String? = null,
  val outcome: String? = null,
) {
  override fun toString(): String = "AiAssistImportTurn(role=$role, chars=${text.length})"
}

/** Fotografia completa di un filo. L'id rimane stabile in tutte le esportazioni della stessa app. */
data class AiAssistImportThread(
  val externalId: String,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
  val turns: List<AiAssistImportTurn>,
) {
  override fun toString(): String = "AiAssistImportThread(turns=${turns.size})"
}

enum class AiAssistImportStatus {
  Imported,
  AlreadyImported,
  Incomplete,
  Rejected,
}

/** [savedComplete] e' l'unica conferma da usare per liberare i dati originali. */
data class AiAssistImportThreadResult(
  val externalId: String,
  val status: AiAssistImportStatus,
  val error: AiAssistError? = null,
) {
  val savedComplete: Boolean get() = status == AiAssistImportStatus.Imported || status == AiAssistImportStatus.AlreadyImported

  override fun toString(): String = "AiAssistImportThreadResult(status=$status, code=${error?.code})"
}

/** Un esito per ogni filo richiesto, nello stesso ordine. [error] indica un rifiuto prima del trasferimento. */
data class AiAssistImportResult(
  val threads: List<AiAssistImportThreadResult>,
  val error: AiAssistError? = null,
) {
  val imported: Int get() = threads.count { it.status == AiAssistImportStatus.Imported }
  val alreadyImported: Int get() = threads.count { it.status == AiAssistImportStatus.AlreadyImported }
  val failed: Int get() = threads.count { !it.savedComplete }
  val confirmedIds: Set<String> get() = threads.filter { it.savedComplete }.mapTo(linkedSetOf()) { it.externalId }
}

enum class AiAssistImportSave {
  Imported,
  AlreadyImported,
  Conflict,
}

/**
 * Archivio dell'ospite. [saveComplete] riceve solo fili interi, sul thread della chiamata al provider.
 * La chiave unica e' (callerPackage, externalId). Confronto e scrittura del filo e di tutti i turni devono essere
 * un'unica transazione, anche se arrivano due richieste in parallelo. Usare [AiAssistImportSave.Imported] dopo il
 * commit, [AiAssistImportSave.AlreadyImported] se tutti i dati richiesti sono gia' conservati e
 * [AiAssistImportSave.Conflict] se la versione non si puo' integrare senza perdere dati. Se la scrittura fallisce,
 * lanciare: l'engine lascia il filo senza conferma. In produzione l'archivio deve sopravvivere al processo.
 *
 * R36 · P-30b: per una stessa app [saveComplete] non gira mai insieme al «no» all'app (`AiAssistHost.setAppConsent` con
 * `Denied`), che aspetta la sua fine; dopo il no l'engine non lo chiama piu' per quell'app. Quindi non deve chiamare
 * `setAppConsent` (ne' `setBlocked`) dall'interno, e deve restare una transazione breve.
 */
fun interface AiAssistChatImporter {
  fun saveComplete(callerPackage: String, thread: AiAssistImportThread): AiAssistImportSave
}

/** Archivio volatile per le prove. I turni sono una sequenza, percio' due turni uguali in posizioni diverse restano due. */
class InMemoryAiAssistChatImporter : AiAssistChatImporter {
  private val threads = HashMap<Pair<String, String>, AiAssistImportThread>()

  override fun saveComplete(callerPackage: String, thread: AiAssistImportThread): AiAssistImportSave = synchronized(threads) {
    val key = callerPackage to thread.externalId
    val existing = threads[key]
    when {
      existing == null || canReplace(existing, thread) -> {
        threads[key] = thread.copy(turns = thread.turns.toList())
        AiAssistImportSave.Imported
      }
      existing.createdAtMillis == thread.createdAtMillis && existing.title == thread.title &&
        existing.updatedAtMillis >= thread.updatedAtMillis && existing.turns.startsWith(thread.turns) ->
        AiAssistImportSave.AlreadyImported
      else -> AiAssistImportSave.Conflict
    }
  }

  fun get(callerPackage: String, externalId: String): AiAssistImportThread? = synchronized(threads) {
    threads[callerPackage to externalId]?.let { it.copy(turns = it.turns.toList()) }
  }

  private fun canReplace(existing: AiAssistImportThread, incoming: AiAssistImportThread): Boolean {
    if (incoming.createdAtMillis != existing.createdAtMillis || incoming.turns.size < existing.turns.size) return false
    return incoming.updatedAtMillis > existing.updatedAtMillis ||
      (incoming.updatedAtMillis == existing.updatedAtMillis && incoming.turns.size > existing.turns.size &&
        incoming.title == existing.title && incoming.turns.startsWith(existing.turns))
  }

  private fun List<AiAssistImportTurn>.startsWith(prefix: List<AiAssistImportTurn>): Boolean =
    size >= prefix.size && subList(0, prefix.size) == prefix
}
