package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Prima di leggere il deposito tratteniamo l'esito e il tempo del ritorno. Non conserviamo
 * l'eccezione del trasporto, l'audio, il tentativo completo o la richiesta. */
internal class AiAssistTransportResult(
  attempt: AiAssistTranscribeAttempt, val observedAt: Long, piece: AiAssistPiece?, error: Exception?,
) {
  val job = attempt.packageName to attempt.jobId
  val attemptId = attempt.attemptId
  val stopped = error is AiAssistNotDispatched || error is ProviderAdmissionDenied
  val unsupported = error is AiAssistException && error.error.code == AiAssistError.LanguageUnsupported
  val status = (error as? AiAssistCloudFailure)?.status
  val quota = (error as? AiAssistCloudFailure)?.quotaLimited == true
  val eligibleAt = (error as? AiAssistCloudFailure)?.eligibleAt
  val charged = if (unsupported || stopped) 0L else piece?.chargedMicros ?: (error as? AiAssistCloudFailure)?.chargedMicros
  @Volatile private var piece = piece
  var consentRevision: Long? = null
  @Volatile var withdrawal: String? = null
    private set

  fun withdraw(reason: String) {
    if (withdrawal != "consent_revoked") withdrawal = reason
    // Conservare del successo soltanto l'importo, anche quando è zero.
    piece = piece?.let { AiAssistPiece("", chargedMicros = charged) }
  }

  fun deliver(
    job: AiAssistTranscribeJob, attempt: AiAssistTranscribeAttempt,
    success: (AiAssistTranscribeJob, AiAssistTranscribeAttempt, AiAssistPiece) -> Unit,
    failure: (AiAssistTranscribeJob, AiAssistTranscribeAttempt, AiAssistTransportResult) -> Unit,
  ) {
    val value = piece
    if (value != null) success(job, attempt, value) else failure(job, attempt, this)
  }
}

/** La ricevuta e le quote sopravvivono al ritiro dei contenuti. */
internal fun AiAssistTranscribeJob.withoutContent() = copy(
  request = null, audio = null, parts = emptyList(), chunks = emptyList(), segments = emptyList(),
  language = null, languageSource = "unknown", resultId = null, partialAt = null, released = true,
  preferred = null, fallback = null, approvedModels = emptySet(), confirmModels = emptySet(),
  control = AiAssistTranscribeControl(quotas = control.quotas),
)

/** Una proposta già calcolata per un invio fisico. Nessuna chiamata al fornitore durante il recupero. */
internal class AiAssistSettlement(
  val attemptId: String,
  val outcome: String,
  val deadline: Long,
  proposed: AiAssistTranscribeJob,
) {
  val consentRevision = proposed.control.consentRevision
  @Volatile var proposed = proposed
    private set
  @Volatile var revoked = false
    private set

  // Sotto il monitor dei lavori. La prova vale solo per l'ultima scrittura di questo
  // tentativo. Una rilettura impossibile non dimostra che la transazione sia fallita.
  private var rollbackVerified = false

  fun matches(row: AiAssistTranscribeJob) =
    row.key == proposed.key && row.createdAt == proposed.createdAt && row.attempt?.attemptId == attemptId

  private fun open(row: AiAssistTranscribeJob) = !row.finished && !row.released && matches(row)

  fun beginWrite() { rollbackVerified = false }

  fun readBack(row: AiAssistTranscribeJob) { rollbackVerified = open(row) }

  fun verifiedOpen(row: AiAssistTranscribeJob) = rollbackVerified && open(row)

  fun redact() {
    if (!proposed.released) {
      revoked = true
      proposed = proposed.withoutContent().copy(attempt = null, durationMillis = null, pauseScreenMillis = null)
    }
  }

  fun withRow(row: AiAssistTranscribeJob) = AiAssistSettlement(attemptId, outcome, deadline, row)
}

internal class AiAssistSettlementPending : IOException("Saldo della trascrizione non confermato")

/**
 * Un grafo per deposito. Le operazioni sulla riga avvengono sotto il monitor dei lavori.
 * Nella stessa JVM il grafo ricreato ritrova i riscontri ancora da tradurre in proposte,
 * le proposte da confermare e i ritiri da completare. Un ritiro elimina il contenuto in
 * memoria anche durante l'indisponibilità del deposito.
 * Alla morte del processo fa fede esclusivamente la transazione durevole di PampAI.
 */
internal class AiAssistSettlements(directory: File) {
  private val scope = directory.absoluteFile.normalize()

  private companion object {
    val returns = ConcurrentHashMap<Pair<File, String>, AiAssistTransportResult>()
    val unresolved = ConcurrentHashMap<Pair<File, String>, AiAssistSettlement>()
    val cancellations = ConcurrentHashMap<Pair<File, Pair<String, String>>, Retirement>()
    val awaitingList = ConcurrentHashMap.newKeySet<File>()
    val removals = ConcurrentHashMap<Pair<File, Pair<String, String>>, Removal>()
  }

  // Questo monitor protegge solo la memoria. Anche durante il no sotto il lock dell'ospite
  // non richiama il deposito, il monitor dei lavori, il trasporto o le parti.
  private class Admission(val id: String, val job: Pair<String, String>, val revision: Long, var revoked: Boolean = false)
  private val memory = Any()
  private var owner: Admission? = null

  fun bind(attempt: AiAssistTranscribeAttempt, revision: Long) = synchronized<Unit>(memory) {
    owner = Admission(attempt.attemptId, attempt.packageName to attempt.jobId, revision)
  }

  fun unbind(id: String) = synchronized<Unit>(memory) {
    if (owner?.id == id) owner = null
  }

  /** Solo all'inizio di un nuovo diniego. Una notifica tardiva non ripete questo taglio. */
  fun revoke(pkg: String) = synchronized<Unit>(memory) {
    owner?.takeIf { it.job.first == pkg }?.revoked = true
    received().filter { it.job.first == pkg }.forEach { it.withdraw("consent_revoked") }
    pending().filter { it.proposed.packageName == pkg }.forEach { it.redact() }
  }

  fun revokedOwner(pkg: String) = synchronized(memory) {
    owner?.takeIf { it.job.first == pkg && it.revoked }?.job
  }

  fun capture(result: AiAssistTransportResult) = synchronized<Unit>(memory) {
    owner?.takeIf { it.id == result.attemptId && it.job == result.job }?.let {
      result.consentRevision = it.revision
      if (it.revoked) result.withdraw("consent_revoked")
    }
    returns[scope to result.attemptId] = result
  }

  fun received() = returns.filterKeys { it.first == scope }.values
  fun received(attemptId: String) = returns[scope to attemptId]

  fun forget(result: AiAssistTransportResult) {
    returns.remove(scope to result.attemptId, result)
  }

  // Una riga rilasciata non conserva più gli ID. Durante un guasto teniamo solo
  // l'identità della generazione e i riferimenti da ritirare, senza audio o testo.
  private class Removal(val createdAt: Long, val ids: Set<String>)

  fun awaitRemoval(row: AiAssistTranscribeJob) {
    val ids = row.control.previousResults.keys + listOfNotNull(row.resultId)
    removals.compute(scope to row.key) { _, prior ->
      // La stessa chiusura può attraversare più scritture. Una copia già ripulita
      // non deve azzerare gli ID noti e una generazione nuova non li eredita.
      if (prior?.createdAt == row.createdAt) Removal(row.createdAt, prior.ids + ids)
      else Removal(row.createdAt, ids)
    }
  }

  fun observeRemoval(row: AiAssistTranscribeJob, close: (Set<String>) -> Unit) {
    val key = scope to row.key
    val pending = removals[key] ?: return
    if (pending.createdAt == row.createdAt && row.released) close(pending.ids)
    // Una lettura riuscita può anche attestare il rollback o una nuova generazione.
    removals.remove(key, pending)
  }

  fun requestList() { awaitingList.add(scope) }
  fun needsList() = awaitingList.contains(scope)
  fun listed() { awaitingList.remove(scope) }

  private class Retirement(val createdAt: Long, val explicit: Boolean)

  fun retire(row: AiAssistTranscribeJob) = retire(row, false)

  fun retire(row: AiAssistTranscribeJob, explicit: Boolean) {
    cancellations.compute(scope to row.key) { _, old ->
      if (old?.createdAt == row.createdAt && old.explicit) old else Retirement(row.createdAt, explicit)
    }
  }

  fun retiring() = cancellations.filterKeys { it.first == scope }.mapKeys { it.key.second }.mapValues { it.value.createdAt }

  fun explicit(key: Pair<String, String>, createdAt: Long) =
    cancellations[scope to key]?.let { it.createdAt == createdAt && it.explicit } == true

  fun retired(key: Pair<String, String>, createdAt: Long) {
    cancellations.computeIfPresent(scope to key) { _, old -> old.takeUnless { it.createdAt == createdAt } }
  }

  fun pending() = unresolved.filterKeys { it.first == scope }.values

  fun pending(attemptId: String) = unresolved[scope to attemptId]

  fun remember(proof: AiAssistSettlement) = synchronized<Unit>(memory) {
    val key = scope to proof.attemptId
    if (owner?.let { it.id == proof.attemptId && it.revoked } == true ||
      returns[key]?.withdrawal == "consent_revoked" || unresolved[key]?.revoked == true) {
      proof.redact()
    }
    unresolved[key] = proof
    returns.remove(key)
  }

  fun confirmed(proof: AiAssistSettlement) {
    unresolved.remove(scope to proof.attemptId, proof)
  }

  /** Un errore dopo il commit è una conferma se la riga ha già chiuso questo tentativo. */
  fun read(jobs: AiAssistTranscribeJobs, proof: AiAssistSettlement): AiAssistTranscribeJob {
    val row = try {
      jobs.get(proof.proposed.packageName, proof.proposed.jobId)
    } catch (_: Exception) {
      null
    } ?: throw AiAssistSettlementPending()
    return row
  }

  /** null richiede riconciliazione per diniego o rollback verificato. Una rilettura
   * fallita lascia la proposta in sospeso senza riusare l'esito della scrittura precedente. */
  fun write(jobs: AiAssistTranscribeJobs, proof: AiAssistSettlement): AiAssistTranscribeJob? {
    // La conferma economica da sola non esaurisce l'obbligo di verificare il termine.
    val row = synchronized(memory) {
      remember(proof)
      // Se il no ha preceduto la proposta, la chiusura va composta dopo la rilettura.
      if (proof.revoked) return null
      proof.beginWrite()
      proof.proposed
    }
    try {
      jobs.put(row, proof.outcome)
    } catch (_: Exception) {
      val stored = read(jobs, proof)
      proof.readBack(stored)
      return stored.takeUnless(proof::matches)
    }
    return row
  }
}
