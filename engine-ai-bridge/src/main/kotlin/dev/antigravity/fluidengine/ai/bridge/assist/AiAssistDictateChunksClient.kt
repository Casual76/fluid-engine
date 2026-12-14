package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * R38 · P-39 · **Sessione attiva lato cliente** per `assist_dictate_chunks`:
 * - tiene aperto il `ContentProviderClient` ([connection]) **per tutta la sessione** (rilievo R-14), cosi' Android
 *   mantiene PampAI alla priorita' della tastiera finche' il nano lavora;
 * - chiude l'indirizzo usa e getta di ogni pezzo appena arriva `chunk received`, o all'annullamento/fine;
 * - espone [progress] con gli esiti in ordine di indice.
 */
class AiAssistDictateChunksSession internal constructor(
  val sessionId: String,
  val requestId: String,
  val device: AiAssistDictateChunksDeviceInfo,
  private val client: AiAssistClient,
  private val host: AiAssistHostInfo,
  private val connection: AiAssistConnection,
  private val inbox: Channel<String>,
  private val hostDied: CompletableDeferred<Unit>,
  private val limits: AiAssistDictateChunksLimits = AiAssistDictateChunksLimits(),
) {
  private val assembler = AiAssistDictateChunksAssembler(sessionId)
  private val _progress = MutableStateFlow(assembler.progress)
  val progress: StateFlow<AiAssistDictateChunksProgress> = _progress.asStateFlow()

  private val handles = ConcurrentHashMap<Int, AiAssistAttachmentHandle>()
  @Volatile private var connectionClosed = false
  @Volatile private var collectorJob: Job? = null

  /** Vero finche' il `ContentProviderClient` e' tenuto aperto per la sessione (R-14). */
  val isConnectionOpen: Boolean get() = !connectionClosed

  internal fun startCollector() {
    collectorJob = client.clientBackground.launch {
      try {
        while (!assembler.finished) {
          val signal: Any = select {
            inbox.onReceive { it }
            hostDied.onAwait { HostDied }
          }
          if (signal === HostDied) {
            assembler.fail(AiAssistError(AiAssistError.Interrupted))
            _progress.value = assembler.progress
            break
          }
          val batch = AiAssistDictateChunksWire.batchOf(signal as String)
          if (batch != null && batch.sessionId == sessionId) {
            if (assembler.add(batch.events) { ev ->
                if (ev.type == AiAssistDictateChunksWire.TYPE_CHUNK && ev.state == AiAssistDictateChunksWire.STATE_RECEIVED) {
                  ev.index?.let { handles.remove(it)?.close() }
                }
              }
            ) {
              _progress.value = assembler.progress
            }
          }
        }
      } finally {
        closeAllHandles()
        closeConnection()
      }
    }
  }

  /**
   * Manda un pezzo audio WAV (`dictate_session_chunk`): l'indirizzo usa e getta nasce qui e si chiude appena
   * PampAI conferma `chunk received` (o subito in caso di rifiuto).
   */
  suspend fun sendChunk(
    index: Int,
    startMillis: Long,
    endMillis: Long,
    audio: AiAssistDictationAudio,
    last: Boolean = false,
  ): AiAssistDictateChunksChunkAck = withContext(client.clientIo) {
    val size = audio.size ?: run {
      runCatching { audio.source.close() }
      return@withContext AiAssistDictateChunksChunkAck(false, AiAssistError(AiAssistError.AudioUnreadable))
    }
    if (connectionClosed || assembler.finished) {
      runCatching { audio.source.close() }
      return@withContext AiAssistDictateChunksChunkAck(false, AiAssistError(AiAssistError.Cancelled))
    }
    val handle = try {
      client.offerDictationAudio(audio.source, host, limits.chunkTransferMillis)
    } catch (e: AiAssistAttachmentRefused) {
      return@withContext AiAssistDictateChunksChunkAck(false, e.error)
    }
    val prev = handles.put(index, handle)
    if (prev != null && prev !== handle) runCatching { prev.close() }
    val req = AiAssistDictateChunksWire.chunkRequest(
      sessionId = sessionId,
      index = index,
      startMillis = startMillis,
      endMillis = endMillis,
      last = last,
      uri = handle.uri,
      mime = audio.mime,
      size = size,
    )
    val reply = connection.call(AiAssistDictateChunks.MethodChunk, req)
    val body = (reply as? AiAssistReply.Ok)?.json
    val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
    if (error != null || body?.flag("accepted") != true) {
      if (handles.remove(index, handle)) handle.close()
      return@withContext AiAssistDictateChunksChunkAck(false, error ?: AiAssistError(AiAssistError.Failed))
    }
    // Se l'indice era gia' stato ricevuto prima di un retry duplicato, chiudiamo subito il nuovo handle.
    if (progress.value.chunks.any { it.index == index && (it.receivedBytes ?: 0L) > 0L }) {
      if (handles.remove(index, handle)) handle.close()
    }
    AiAssistDictateChunksChunkAck(true)
  }

  /** Segnala la fine della registrazione (`dictate_session_close`): dopo l'ultimo pezzo arriva `session_done`. */
  suspend fun close(): Boolean = withContext(client.clientIo) {
    if (connectionClosed) return@withContext false
    val reply = connection.call(AiAssistDictateChunks.MethodClose, AiAssistDictateChunksWire.closeRequest(sessionId))
    (reply as? AiAssistReply.Ok)?.json?.flag("closed") == true
  }

  /** Annulla subito tutta la sessione (`dictate_session_cancel`), chiude tutti gli indirizzi e rilascia la connessione. */
  suspend fun cancel(): Boolean = withContext(NonCancellable + client.clientIo) {
    closeAllHandles()
    val ok = if (!connectionClosed) {
      val reply = runCatching {
        withTimeoutOrNull(2_000L) {
          connection.call(AiAssistDictateChunks.MethodCancel, AiAssistDictateChunksWire.cancelRequest(sessionId))
        }
      }.getOrNull()
      (reply as? AiAssistReply.Ok)?.json?.flag("cancelled") == true
    } else false
    assembler.cancel()
    _progress.value = assembler.progress
    collectorJob?.cancel()
    closeConnection()
    ok
  }

  private fun closeAllHandles() {
    val all = handles.keys.toList()
    for (k in all) handles.remove(k)?.close()
  }

  private fun closeConnection() {
    if (!connectionClosed) {
      connectionClosed = true
      runCatching { connection.close() }
    }
  }

  override fun toString(): String = "AiAssistDictateChunksSession(device=$device, open=$isConnectionOpen)"

  private object HostDied
}

/**
 * R38 · P-39 · Apre una sessione di dettatura a pezzi col nano (`dictate_session_open`):
 * negozia `assist_dictate_chunks` PRIMA di creare qualsiasi indirizzo audio; se manca, risponde `needs_update`
 * (`needs = [dictate_chunks]`). Tiene aperto il `ContentProviderClient` per tutta la sessione (R-14).
 */
suspend fun AiAssistClient.openDictationSession(
  request: AiAssistDictateChunksOpenRequest = AiAssistDictateChunksOpenRequest(),
): AiAssistDictateChunksOpenResult = withContext(clientIo) {
  val (host, connection) = try {
    openFeature(AiAssistFeatures.DictateChunks)
  } catch (e: AiAssistException) {
    return@withContext AiAssistDictateChunksOpenResult.Refused(request.sessionId, e.error)
  }
  val inbox = Channel<String>(Channel.UNLIMITED)
  val hostDied = CompletableDeferred<Unit>()
  val reply = connection.call(
    method = AiAssistDictateChunks.MethodOpen,
    json = AiAssistDictateChunksWire.openRequest(request),
    onBatch = { batch -> inbox.trySend(batch) },
    onHostDied = { hostDied.complete(Unit) },
  )
  val body = (reply as? AiAssistReply.Ok)?.json
  val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
  if (error != null) {
    connection.close()
    return@withContext AiAssistDictateChunksOpenResult.Refused(request.sessionId, error, body?.string("install"))
  }
  val out = AiAssistDictateChunksWire.openResponseOf(body)
  if (out == null) {
    connection.close()
    return@withContext AiAssistDictateChunksOpenResult.Refused(request.sessionId, AiAssistError(AiAssistError.Failed))
  }
  val session = AiAssistDictateChunksSession(
    sessionId = out.sessionId,
    requestId = out.requestId,
    device = out.device,
    client = this@openDictationSession,
    host = host,
    connection = connection,
    inbox = inbox,
    hostDied = hostDied,
  )
  session.startCollector()
  AiAssistDictateChunksOpenResult.Opened(session)
}

/**
 * R38 · P-39 · Legge lo stato corrente della sessione (`dictate_session_status`), anche da un nuovo processo
 * dopo la morte della tastiera (finche' PampAI tiene la sessione: 1 minuto dopo la fine).
 */
suspend fun AiAssistClient.dictationSessionStatus(
  sessionId: String,
  after: Long = 0L,
): AiAssistDictateChunksProgress = try {
  withFeature(AiAssistFeatures.DictateChunks) { _, connection ->
    val reply = connection.call(AiAssistDictateChunks.MethodStatus, AiAssistDictateChunksWire.statusRequest(sessionId, after))
    val body = (reply as? AiAssistReply.Ok)?.json ?: throw AiAssistException(reply.error())
    AiAssistProtocol.errorOf(body)?.let { throw AiAssistException(it) }
    if (body.flag("known") != true) {
      return@withFeature AiAssistDictateChunksProgress(sessionId, known = false)
    }
    val assembler = AiAssistDictateChunksAssembler(sessionId, initialLast = after.coerceAtLeast(0L))
    assembler.add(AiAssistDictateChunksWire.eventsOf(body["events"] as? JsonArray))
    if (body.flag("cancelled") == true) {
      assembler.cancel()
    } else if (body.flag("finished") == true) {
      assembler.markDone(body.intNumber("chunks"))
    }
    assembler.progress
  }
} catch (e: AiAssistException) {
  AiAssistDictateChunksProgress(sessionId, error = e.error)
}

/**
 * R38 · P-39 · Osserva una sessione esistente tramite polling su `dictate_session_status` (riaggancio dopo la morte
 * della tastiera finche' PampAI tiene la sessione).
 */
fun AiAssistClient.observeDictationSession(
  sessionId: String,
  pollIntervalMillis: Long = 300L,
): Flow<AiAssistDictateChunksProgress> = flow {
  val assembler = AiAssistDictateChunksAssembler(sessionId)
  while (!assembler.finished) {
    val res = try {
      withFeature(AiAssistFeatures.DictateChunks) { _, connection ->
        val reply = connection.call(AiAssistDictateChunks.MethodStatus, AiAssistDictateChunksWire.statusRequest(sessionId, assembler.last))
        val body = (reply as? AiAssistReply.Ok)?.json ?: throw AiAssistException(reply.error())
        AiAssistProtocol.errorOf(body)?.let { throw AiAssistException(it) }
        body
      }
    } catch (e: AiAssistException) {
      assembler.fail(e.error)
      emit(assembler.progress)
      return@flow
    }
    if (res.flag("known") != true) {
      emit(AiAssistDictateChunksProgress(sessionId, known = false))
      return@flow
    }
    val changed = assembler.add(AiAssistDictateChunksWire.eventsOf(res["events"] as? JsonArray))
    val cancelled = res.flag("cancelled") == true
    val serverFinished = res.flag("finished") == true
    if (cancelled) assembler.cancel()
    else if (serverFinished) assembler.markDone(res.intNumber("chunks"))
    if (changed || cancelled || serverFinished || assembler.finished) emit(assembler.progress)
    if (assembler.finished || serverFinished) break
    delay(pollIntervalMillis.coerceAtLeast(10L))
  }
}.flowOn(clientIo)

/** R38 · P-39 · Annulla una sessione dal suo [sessionId] (`dictate_session_cancel`), anche dopo un riavvio. */
suspend fun AiAssistClient.cancelDictationSession(sessionId: String): Boolean = try {
  withFeature(AiAssistFeatures.DictateChunks) { _, connection ->
    val reply = connection.call(AiAssistDictateChunks.MethodCancel, AiAssistDictateChunksWire.cancelRequest(sessionId))
    (reply as? AiAssistReply.Ok)?.json?.flag("cancelled") == true
  }
} catch (_: AiAssistException) {
  false
}
