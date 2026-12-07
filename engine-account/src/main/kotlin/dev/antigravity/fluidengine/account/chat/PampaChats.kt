package dev.antigravity.fluidengine.account.chat

import android.content.Context
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountStreams
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.chat.ChatJson.boolOrNull
import dev.antigravity.fluidengine.account.chat.ChatJson.str
import dev.antigravity.fluidengine.account.chat.ChatJson.strOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Come si comporta la facciata: le versioni che Mail sa parlare e le pause fra una ripetizione e l'altra. */
data class ChatOptions(
  /** Le versioni del contratto fra Store e Mail che questa Mail sa parlare (§ 1.3): oggi `1..1`. */
  val contract: IntRange = 1..1,
  /** Le versioni dei tipi dentro le buste che questa Mail sa mostrare: oggi `1..1`. */
  val types: IntRange = 1..1,
  /**
   * Le pause, crescenti, prima di ogni ripetizione dopo un esito incerto (`unavailable` o `Failed`). Finite le pause il
   * risultato è [ChatResult.Uncertain], e Mail riprova più tardi (in primo piano, a un avviso, con un lavoro).
   */
  val retryDelaysMillis: List<Long> = listOf(500, 1_000, 2_000, 4_000),
  /** Come si aspetta una pausa. Le prove la danno istantanea. */
  val sleep: suspend (Long) -> Unit = { delay(it) },
)

/**
 * M-47 · **La facciata della Chat**: l'unica porta fra Pampa Mail e la Chat dello Store (contratto della Chat § 1.5,
 * § 7.2). Mail non riceve mai una chiave e non va mai in rete per la Chat: chiede allo Store con i metodi `chat.*`, e
 * lo Store cifra, firma, manda, ritira e apre.
 *
 * ```kotlin
 * val chats = PampaChats.of(context)
 * val hello = chats.hello().valueOrNull() ?: return            // prima di tutto: ordini di cancellazione, permesso
 * hello.wipes.forEach { cancella(it.account); chats.wipeDone(it.id) }
 * val page = chats.pull().valueOrNull() ?: return
 * archivio.scrivi(page.items, page.queue, page.lastSeq)        // una transazione sola, poi si conferma
 * val ack = chats.ack(page.queue, page.lastSeq!!).valueOrNull()
 * ```
 *
 * Cosa fa per Mail, uguale sul motore finto e sul gestore vero:
 * - **il numero del permesso `g`** (§ 1.2): lo prende da `chat.hello`, lo mette in ogni chiamata e **butta ogni
 *   risposta** che porta un `g` diverso da quello di adesso ([ChatResult.StaleReply]);
 * - **gli esiti, distinti** (correzione C2): un `unavailable` o una chiamata fallita senza risposta (anche una risposta
 *   troppo grande) è un esito incerto, ripetuto con pause crescenti e poi [ChatResult.Uncertain]; uno Store che non
 *   c'è o che ci rifiuta è [ChatResult.StoreAbsent]; «metodo sconosciuto», nelle due forme, o una capacità non
 *   annunciata è [ChatResult.FeatureAbsent];
 * - **una chiamata grande alla volta** (`chat.pull`, `chat.contacts`, `chat.seal.open`, `chat.group.pending`), per non
 *   sommare due risposte grandi nel buffer delle chiamate fra app (§ 1.5);
 * - **i flussi dei file e della copia della Chat** (C1): Mail riceve un [ChatTicket] opaco e lo dà a [write] o [read];
 *   la facciata apre il flusso con la porta dei flussi ([AccountStreams]). Mail non tocca mai un `content://`.
 *
 * I metodi dei gruppi sono **provvisori** (D-75): seguono il § 3.8 della v3, che si riscrive. Mail non ci costruisce
 * sopra le pagine dei gruppi prima della rilettura.
 */
class PampaChats(
  private val client: PampaAccountClient,
  private val streams: AccountStreams,
  private val options: ChatOptions = ChatOptions(),
) {
  @Volatile private var g: String? = null
  @Volatile private var announced: Set<String>? = null
  private val bigCall = Mutex()
  private val _signals = MutableSharedFlow<ChatSignal>(extraBufferCapacity = 64)

  init {
    client.addChangeListener { what -> for (w in what) ChatSignal.of(w)?.let { _signals.tryEmit(it) } }
  }

  /**
   * Gli avvisi dello Store che interessano la Chat (§ 1.7). Un avviso è **un suggerimento**: dentro c'è solo una parola, e
   * Mail rilegge sempre (`chat.hello`, `chat.pull`, `chat.contacts`, `chat.live`).
   */
  val signals: SharedFlow<ChatSignal> = _signals.asSharedFlow()

  /** Le capacità annunciate dall'ultima risposta dello Store (o dalla negoziazione del cliente). */
  val capabilities: Set<String> get() = announced ?: client.storeCapabilities

  /** Lo Store annuncia questa capacità ([AccountChatCapabilities])? Senza, Mail nasconde la funzione (§ 1.3). */
  fun has(capability: String): Boolean = capability in capabilities

  /** C'è un permesso valido, letto dall'ultimo `chat.hello`? Senza, ogni metodo tranne il saluto risponde `stale_grant`. */
  val granted: Boolean get() = g != null

  // ── La base (capacità chat) ────────────────────────────────────────────────────────────────────────────────────

  /**
   * Il saluto (§ 1.5): lo stato del permesso e gli ordini di cancellazione, **sempre**; il resto solo col sì. Prende il
   * numero del permesso `g` che le altre chiamate porteranno. Mail lo chiama all'avvio, a ogni avviso `state`, `wiped`
   * o `chat` con la zona chiusa, e dopo ogni [ChatRefusal.STALE_GRANT] o [ChatResult.StaleReply].
   */
  suspend fun hello(): ChatResult<ChatHello> {
    val r = call(ChatWire.HELLO, ChatJson.helloRequest(options.contract, options.types), ChatJson::hello)
    when (r) {
      is ChatResult.Ok -> g = r.value.grant.g.takeIf { r.value.grant.state == ChatGrantState.GRANTED }
      is ChatResult.Refused, ChatResult.StoreAbsent, ChatResult.FeatureAbsent -> g = null
      else -> Unit
    }
    return r
  }

  /** Legge le impostazioni ([change] nullo) o scrive lo stato voluto, e ridà i valori che valgono adesso. */
  suspend fun settings(change: ChatSettingsChange? = null): ChatResult<ChatSettings> =
    call(ChatWire.SETTINGS, ChatJson.settingsRequest(change), ChatJson::settings)

  /**
   * La rubrica per Mail, a pagine (§ 1.5). [since]: la versione già letta (risponde `notModified` se non è cambiata);
   * [after]: il segno della pagina dopo, da [ChatContactsPage.after].
   */
  suspend fun contacts(since: Long? = null, after: String? = null): ChatResult<ChatContactsPage> =
    call(ChatWire.CONTACTS, buildJsonObject {
      since?.let { put("since", it) }
      after?.let { put("after", it) }
    }, ChatJson::contacts)

  /**
   * Una pagina della coda di Mail (§ 3.2): **sempre le più vecchie non ancora confermate**, uguali finché non le
   * confermi. Mail le scrive nel suo archivio insieme a `queue` e al `seq` più alto, **in una transazione sola**, e solo
   * dopo chiama [ack]. Ogni voce si conferma, anche quelle che Mail non sa usare.
   */
  suspend fun pull(max: Int = ChatWire.PAGE_ITEMS): ChatResult<ChatPage> =
    call(ChatWire.PULL, buildJsonObject { put("max", max.coerceIn(1, ChatWire.PAGE_ITEMS)) }, ChatJson::page)

  /**
   * Conferma le voci della coda [queue] fino a [upTo] (§ 1.5): solo quelle già consegnate in un `chat.pull`. Nella
   * stessa risposta lo Store dice, voce per voce, se il diritto di suonare è di Mail (§ 5.2). Ripetuto, ridà gli stessi
   * valori. Con un'altra coda: [ChatRefusal.STALE_QUEUE], e non conferma niente.
   */
  suspend fun ack(queue: String, upTo: Long): ChatResult<ChatAck> =
    call(ChatWire.ACK, buildJsonObject { put("queue", queue); put("upTo", upTo) }, ChatJson::ack)

  /** Gli esiti delle notifiche, voce per voce (§ 5.2): `shown`, `muted`, `denied`. Per ogni voce vale il primo. */
  suspend fun alert(queue: String, results: List<ChatAlertResult>): ChatResult<Unit> =
    call(ChatWire.ALERT, buildJsonObject {
      put("queue", queue)
      putJsonArray("results") { for (r in results) add(buildJsonObject { put("seq", r.seq); put("result", r.result.wire) }) }
    }) { }

  /**
   * Manda un messaggio (§ 3.1). [mid]: 16 byte a caso in base64url, scelti da Mail e **sempre gli stessi** per lo
   * stesso messaggio: dopo un esito incerto si ripete la stessa chiamata, e dopo `failed` o `partial` la stessa chiamata
   * è **Riprova** (riapre solo le consegne fallite). Lo Store risponde senza aspettare la rete.
   */
  suspend fun send(cid: String, mid: String, body: ChatBody): ChatResult<ChatSendResult> =
    call(ChatWire.SEND, ChatJson.sendRequest(cid, mid, body), ChatJson::sendResult)

  /** I messaggi letti **adesso** (al più 100 riferimenti): le spunte e la lettura sugli altri miei dispositivi (§ 3.4). */
  suspend fun read(cid: String, refs: List<ChatRef>): ChatResult<Unit> =
    call(ChatWire.READ, buildJsonObject {
      put("cid", cid)
      putJsonArray("refs") { refs.forEach { add(ChatJson.refJson(it)) } }
    }) { }

  /**
   * Tiene aperto il canale mentre la zona è a schermo (§ 3.5): si rinnova ogni 45 secondi circa. [focus] è la
   * conversazione aperta, se c'è.
   */
  suspend fun attach(focus: String? = null, leaseSeconds: Int = 60): ChatResult<ChatAttach> =
    call(ChatWire.ATTACH, buildJsonObject {
      focus?.let { put("focus", it) }
      put("lease", leaseSeconds)
    }, ChatJson::attach)

  suspend fun detach(): ChatResult<Unit> = call(ChatWire.DETACH, JsonObject(emptyMap())) { }

  /**
   * Conferma un ordine di cancellazione (§ 4.4, M-48), **solo dopo** aver cancellato tutto ciò che riguarda il suo
   * account. Non chiede il permesso: vale anche senza account e con un altro account dentro.
   */
  suspend fun wipeDone(id: String): ChatResult<Unit> = call(ChatWire.WIPE_DONE, buildJsonObject { put("id", id) }) { }

  // ── I file (capacità chat.files) ───────────────────────────────────────────────────────────────────────────────

  /**
   * Prepara un file da mandare (§ 3.7): lo Store costruisce il riferimento, dà un tentativo e un biglietto per
   * scrivere. Ripetuta coi dati uguali ridà lo stesso tentativo finché il biglietto non è usato.
   */
  suspend fun prepareFile(draft: ChatFileDraft): ChatResult<ChatFileUpload> =
    call(ChatWire.FILE_PREPARE, ChatJson.fileDraftRequest(draft), ChatJson::fileUpload).checkTicket { it.ticket }

  /** Conferma il file scritto: lo Store accetta solo se il flusso di quel tentativo è finito e lunghezza e impronta tornano. */
  suspend fun commitFile(ref: ChatRef, attempt: String, size: Long, sha256: String): ChatResult<ChatDeliveryState> =
    call(ChatWire.FILE_COMMIT, buildJsonObject {
      put("ref", ChatJson.refJson(ref))
      put("attempt", attempt)
      put("size", size)
      put("sha256", sha256)
    }) { ChatDeliveryState.of(it.strOrNull("state")) ?: throw ChatJson.Malformed("state") }

  suspend fun cancelFile(ref: ChatRef): ChatResult<ChatFileCancel> =
    call(ChatWire.FILE_CANCEL, buildJsonObject { put("ref", ChatJson.refJson(ref)) }) { o ->
      ChatFileCancel.entries.firstOrNull { it.wire == o.strOrNull("state") } ?: throw ChatJson.Malformed("state")
    }

  /** Fa partire lo scaricamento **fuori dalla chiamata**; lo stato si segue con [fileStatus]. */
  suspend fun fetchFile(ref: ChatRef): ChatResult<ChatFileState> =
    call(ChatWire.FILE_FETCH, buildJsonObject { put("ref", ChatJson.refJson(ref)) }) { ChatFileState.of(it.strOrNull("state")) }

  /** Un biglietto nuovo per leggere un file pronto, con lunghezza e impronta da controllare prima di [fileDone]. */
  suspend fun openFile(ref: ChatRef): ChatResult<ChatFileDownload> =
    call(ChatWire.FILE_OPEN, buildJsonObject { put("ref", ChatJson.refJson(ref)) }, ChatJson::fileDownload).checkTicket { it.ticket }

  /** Ho letto tutto e l'impronta torna: lo Store può cancellare la sua copia cifrata. */
  suspend fun fileDone(ref: ChatRef, sha: String): ChatResult<Unit> =
    call(ChatWire.FILE_DONE, buildJsonObject { put("ref", ChatJson.refJson(ref)); put("sha", sha) }) { }

  suspend fun fileStatus(refs: List<ChatRef>): ChatResult<List<ChatFileProgress>> =
    call(ChatWire.FILE_STATUS, buildJsonObject { putJsonArray("refs") { refs.forEach { add(ChatJson.refJson(it)) } } }, ChatJson::fileStatus)

  /**
   * Scrive nel flusso di un biglietto (un file da mandare, un pezzo della copia della Chat). Chiudere vuol dire
   * «finito». Un flusso rotto (il sì tolto, un biglietto già usato o scaduto, un guasto) è
   * [ChatRefusal.STREAM_BROKEN]: si rifà `prepare` (o `put`) per un tentativo nuovo.
   */
  suspend fun <R> write(ticket: ChatTicket, block: (OutputStream) -> R): ChatResult<R> = withContext(Dispatchers.IO) {
    if (!trusted(ticket)) return@withContext ChatResult.Refused(ChatRefusal.MALFORMED)
    try {
      ChatResult.Ok(streams.openWrite(ticket.uri).use(block))
    } catch (_: IOException) {
      ChatResult.Refused(ChatRefusal.STREAM_BROKEN)
    }
  }

  /**
   * Legge dal flusso di un biglietto. Un flusso che lo Store chiude per un errore lancia in fondo, e il risultato è
   * [ChatRefusal.STREAM_BROKEN]: il file è incompleto, Mail lo butta e chiede un biglietto nuovo.
   */
  suspend fun <R> read(ticket: ChatTicket, block: (InputStream) -> R): ChatResult<R> = withContext(Dispatchers.IO) {
    if (!trusted(ticket)) return@withContext ChatResult.Refused(ChatRefusal.MALFORMED)
    try {
      ChatResult.Ok(streams.openRead(ticket.uri).use(block))
    } catch (_: IOException) {
      ChatResult.Refused(ChatRefusal.STREAM_BROKEN)
    }
  }

  // ── I gruppi (capacità chat.groups) · § 3.8, M-121 ─────────────────────────────────────────────────────────────

  /** Crea un gruppo; [op] è il nome del gesto, scelto da Mail: ripetuto, non crea un secondo gruppo. */
  suspend fun groupCreate(op: String, name: String): ChatResult<String> =
    call(ChatWire.GROUP_CREATE, buildJsonObject { put("op", op); put("name", name) }) { it.str("cid") }

  /** Invita dei contatti: parte un invito nella conversazione a due con ciascuno. */
  suspend fun groupInvite(cid: String, pids: List<String>): ChatResult<Unit> =
    call(ChatWire.GROUP_INVITE, buildJsonObject { put("cid", cid); putJsonArray("pids") { pids.forEach { add(JsonPrimitive(it)) } } }) { }

  /** Il testo del QR del gruppo, valido 24 ore. */
  suspend fun groupQr(cid: String): ChatResult<String> = call(ChatWire.GROUP_QR, buildJsonObject { put("cid", cid) }) { it.str("qr") }

  /** Chiede di entrare, col testo di un QR o con l'[invite] opaco di un invito ricevuto. */
  suspend fun groupJoin(qr: String? = null, invite: String? = null): ChatResult<Unit> =
    call(ChatWire.GROUP_JOIN, buildJsonObject { qr?.let { put("qr", it) }; invite?.let { put("invite", it) } }) { }

  /** Chi ha chiesto di entrare, a pagine (anche le richieste inoltrate dagli altri amministratori). */
  suspend fun groupPending(cid: String, after: String? = null): ChatResult<ChatJoinPage> =
    call(ChatWire.GROUP_PENDING, buildJsonObject { put("cid", cid); after?.let { put("after", it) } }, ChatJson::joins)

  /**
   * I gesti di gestione (§ 1.5): **ogni amministratore** li fa da sé, col nome [op] scelto da Mail (ripetuto con lo
   * stesso corpo, non si fa due volte). Rispondono [ChatGroupChange.PENDING] (l'esito arriva con le voci `done` o
   * `refused` dello stesso `op`) o [ChatGroupChange.DONE]; i «no» subito sono [ChatRefusal.NOT_ADMIN],
   * [ChatRefusal.PROTECTED], [ChatRefusal.TOO_MANY], [ChatRefusal.LAST_ADMIN].
   */
  suspend fun groupApprove(cid: String, op: String, joinIds: List<String>): ChatResult<ChatGroupChange> =
    groupChange(ChatWire.GROUP_APPROVE, cid, op) { putJsonArray("joinIds") { joinIds.forEach { add(JsonPrimitive(it)) } } }

  suspend fun groupRemove(cid: String, op: String, pids: List<String>): ChatResult<ChatGroupChange> =
    groupChange(ChatWire.GROUP_REMOVE, cid, op) { putJsonArray("pids") { pids.forEach { add(JsonPrimitive(it)) } } }

  suspend fun groupAdmin(cid: String, op: String, pid: String, on: Boolean): ChatResult<ChatGroupChange> =
    groupChange(ChatWire.GROUP_ADMIN, cid, op) { put("pid", pid); put("on", on) }

  /**
   * Passa la protezione all'amministratore [pid], o la spegne con `null` (F7.1f). Solo il protetto: altrimenti, o con la
   * protezione già spenta, [ChatRefusal.PROTECTED]; un [pid] che non è amministratore è [ChatRefusal.BAD_REQUEST].
   */
  suspend fun groupProtect(cid: String, op: String, pid: String?): ChatResult<ChatGroupChange> =
    groupChange(ChatWire.GROUP_PROTECT, cid, op) { put("pid", pid) }

  suspend fun groupRename(cid: String, op: String, name: String): ChatResult<ChatGroupChange> =
    groupChange(ChatWire.GROUP_RENAME, cid, op) { put("name", name) }

  /**
   * Esce dal gruppo: da subito fuori su questo telefono. [successor] è il successore scelto (F7.1g): se chi esce è
   * l'ultimo amministratore (o restano solo amministratori `gone`), l'atto lo nomina; se chi esce è il protetto, col
   * [successor] nomina, passaggio della protezione e uscita stanno in un atto solo («Nomina e passa», § 3.8 punto 4 bis).
   */
  suspend fun groupLeave(cid: String, successor: String? = null): ChatResult<Unit> =
    call(ChatWire.GROUP_LEAVE, buildJsonObject { put("cid", cid); successor?.let { put("successor", it) } }) { }

  private suspend fun groupChange(method: String, cid: String, op: String, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
    call(method, buildJsonObject { put("cid", cid); put("op", op); extra() }) { ChatGroupChange.of(it.strOrNull("state")) ?: throw ChatJson.Malformed("state") }

  // ── «Sta scrivendo» e «in linea» (capacità chat.live) ──────────────────────────────────────────────────────────

  /** Sto scrivendo in [cid] (o ho smesso). Vale solo con la zona agganciata e quella conversazione a fuoco (§ 3.6). */
  suspend fun typing(cid: String, on: Boolean): ChatResult<Unit> =
    call(ChatWire.TYPING, buildJsonObject { put("cid", cid); put("on", on) }) { }

  /** Chi sta scrivendo e chi è in linea **adesso**: cose che stanno solo in memoria nello Store. */
  suspend fun live(): ChatResult<ChatLive> = call(ChatWire.LIVE, JsonObject(emptyMap()), ChatJson::live)

  // ── Le conversazioni sigillate (capacità chat.seal) ────────────────────────────────────────────────────────────

  /**
   * Comincia il rito della parola (§ 3.9). Mail passa la parola allo Store e **la dimentica**: non la scrive in nessun
   * log, e nemmeno la facciata.
   */
  suspend fun sealBegin(cid: String, word: String): ChatResult<ChatSealStart> =
    call(ChatWire.SEAL_BEGIN, buildJsonObject { put("cid", cid); put("word", word) }) { ChatSealStart(it.str("s"), it.str("gem"), it.str("sd")) }

  /**
   * Prova la parola per il sigillo [s]. [sd]: il descrittore che Mail tiene (dalla voce `seal` o dal backup), quando
   * questo telefono non ha i dati del sigillo (dopo un ripristino). Con `match` il sigillo è aperto su questo telefono.
   */
  suspend fun sealEnter(cid: String, s: String, word: String, sd: String? = null): ChatResult<ChatSealMatch> =
    call(ChatWire.SEAL_ENTER, buildJsonObject {
      put("cid", cid)
      put("s", s)
      put("word", word)
      sd?.let { put("sd", it) }
    }) { ChatSealMatch(it.boolOrNull("match") == true, it.strOrNull("gem")) }

  /** Apre forme chiuse del sigillo [s] (al più 20), col sigillo aperto su questo telefono; se no `needs_word`. */
  suspend fun sealOpen(cid: String, s: String, items: List<ChatSealedItem>): ChatResult<ChatSealOpened> =
    call(ChatWire.SEAL_OPEN, buildJsonObject {
      put("cid", cid)
      put("s", s)
      putJsonArray("items") { for (i in items) add(buildJsonObject { put("ref", ChatJson.refJson(i.ref)); put("blob", i.blob) }) }
    }, ChatJson::sealOpened)

  /** «Richiudi su questo telefono»: lo Store dimentica la chiave del sigillo; Mail cancella ciò che aveva aperto. */
  suspend fun sealForget(cid: String): ChatResult<Unit> = call(ChatWire.SEAL_FORGET, buildJsonObject { put("cid", cid) }) { }

  /** «Togli il sigillo» (o annulla una proposta), per tutti e due. */
  suspend fun sealRemove(cid: String): ChatResult<Unit> = call(ChatWire.SEAL_REMOVE, buildJsonObject { put("cid", cid) }) { }

  // ── La copia della Chat (capacità chat.backup) ─────────────────────────────────────────────────────────────────

  /** Un biglietto per scrivere un pezzo della copia, in chiaro: lo chiude lo Store, con una chiave che Mail non vede. */
  suspend fun backupPut(piece: String, size: Long, sha256: String): ChatResult<ChatBackupUpload> =
    call(ChatWire.BACKUP_PUT, buildJsonObject { put("piece", piece); put("size", size); put("sha256", sha256) }, ChatJson::backupUpload)
      .checkTicket { it.ticket }

  /**
   * Pubblica una fotografia (§ 4.3): l'indice coi pezzi, **compresi quelli della base**. [base] è la fotografia da cui
   * si parte (`null` solo se non ce n'è nessuna): se nel frattempo ne è nata una più nuova, [ChatRefusal.STALE_BASE].
   */
  suspend fun backupCommit(index: ChatBackupIndex, base: String?): ChatResult<String> =
    call(ChatWire.BACKUP_COMMIT, buildJsonObject {
      put("index", ChatJson.backupIndexJson(index))
      base?.let { put("base", it) }
    }) { it.str("snapshot") }

  suspend fun backupList(): ChatResult<List<ChatSnapshot>> = call(ChatWire.BACKUP_LIST, JsonObject(emptyMap()), ChatJson::snapshots)

  /** Un biglietto per leggere un pezzo di una fotografia, o il suo indice se [piece] è nullo. */
  suspend fun backupGet(snapshot: String, piece: String? = null): ChatResult<ChatTicket> =
    call(ChatWire.BACKUP_GET, buildJsonObject { put("snapshot", snapshot); piece?.let { put("piece", it) } }) { ChatTicket(it.str("uri")) }
      .checkTicket { it }

  /**
   * Una chiamata `chat.*` scritta a mano, con le stesse regole di tutte le altre (il permesso `g`, le ripetizioni, la
   * capacità, una chiamata grande alla volta): ridà la risposta intera. Serve alle prove del contratto (un campo che lo
   * Store non conosce, § 1.3 regola 2) e a provare un metodo nuovo prima che la facciata lo conosca.
   */
  suspend fun raw(method: String, request: JsonObject): ChatResult<JsonObject> = call(method, request) { it }

  // ── La chiamata ────────────────────────────────────────────────────────────────────────────────────────────────

  private suspend fun <T> call(method: String, request: JsonObject, decode: (JsonObject) -> T): ChatResult<T> {
    // Il saluto si fa sempre: è lui che dice se la Chat c'è (uno Store aggiornato nel frattempo la annuncia di nuovo).
    val needed = if (method == ChatWire.HELLO) null else AccountChatCapabilities.forMethod(method)
    val known = capabilities
    if (needed != null && known.isNotEmpty() && needed !in known) return ChatResult.FeatureAbsent
    val withGrant = method !in ChatWire.WITHOUT_GRANT
    val sentG = if (withGrant) g ?: return ChatResult.Refused(ChatRefusal.STALE_GRANT) else null
    val sent = if (sentG != null) JsonObject(request + ("g" to JsonPrimitive(sentG))) else request
    return if (method in ChatWire.BIG_CALLS) bigCall.withLock { withRetries(method, sent, sentG, decode) } else withRetries(method, sent, sentG, decode)
  }

  private suspend fun <T> withRetries(method: String, request: JsonObject, sentG: String?, decode: (JsonObject) -> T): ChatResult<T> {
    var tries = 0
    while (true) {
      once(method, request, sentG, decode)?.let { return it }
      if (tries >= options.retryDelaysMillis.size) return ChatResult.Uncertain
      options.sleep(options.retryDelaysMillis[tries++])
    }
  }

  /** Un tentativo: il risultato, oppure `null` se l'esito è incerto e si ripete. */
  private suspend fun <T> once(method: String, request: JsonObject, sentG: String?, decode: (JsonObject) -> T): ChatResult<T>? {
    val o = when (val r = client.callChat(method, request)) {
      is CallResult.Ok -> r.json
      is CallResult.Failed -> return null
      CallResult.Denied, CallResult.Missing -> {
        g = null
        return ChatResult.StoreAbsent
      }
    }
    ChatJson.capabilities(o).takeIf { it.isNotEmpty() }?.let { announced = it }
    // Uno Store di oggi, per un metodo che non conosce, risponde solo `{"error": "metodo sconosciuto: …"}` (§ 1.3).
    if (o.containsKey("error") && !o.containsKey("ok")) return ChatResult.FeatureAbsent
    if (o.boolOrNull("ok") != true) {
      val reason = o.strOrNull("reason")
      if (reason == "unavailable") return null
      if (reason == "unknown_method") return ChatResult.FeatureAbsent
      if (o.boolOrNull("ok") == null) return ChatResult.Refused(ChatRefusal.MALFORMED, o)
      val refusal = ChatRefusal.of(reason)
      if (refusal in GRANT_LOST && sentG != null && g == sentG) g = null
      return ChatResult.Refused(refusal, o)
    }
    // § 1.2, regola 5: una risposta col `g` di prima (o senza) è vecchia, e non si usa.
    if (sentG != null) {
      val replyG = o.strOrNull("g")
      if (replyG == null || replyG != g) return ChatResult.StaleReply
    }
    return try {
      ChatResult.Ok(decode(o))
    } catch (_: ChatJson.Malformed) {
      ChatResult.Refused(ChatRefusal.MALFORMED, o)
    } catch (_: IllegalArgumentException) {
      ChatResult.Refused(ChatRefusal.MALFORMED, o)
    }
  }

  /** Un biglietto vale solo se è un `content://` dello Store con cui si parla: mai un indirizzo qualunque. */
  private fun trusted(ticket: ChatTicket): Boolean {
    val authority = client.store?.authority ?: return false
    return ticket.uri.startsWith("content://$authority/")
  }

  private fun <T> ChatResult<T>.checkTicket(ticketOf: (T) -> ChatTicket): ChatResult<T> =
    if (this is ChatResult.Ok && !trusted(ticketOf(value))) ChatResult.Refused(ChatRefusal.MALFORMED) else this

  companion object {
    /** I motivi che dicono «il permesso di prima non vale più»: la facciata lo dimentica fino al prossimo saluto. */
    private val GRANT_LOST = setOf(ChatRefusal.STALE_GRANT, ChatRefusal.NOT_GRANTED, ChatRefusal.SIGNED_OUT, ChatRefusal.NO_PEOPLE)

    @Volatile private var instance: PampaChats? = null

    /** La facciata di questo processo, sopra il cliente dell'account ([PampaAccount]) e la porta dei flussi vera. */
    fun of(context: Context): PampaChats = instance ?: synchronized(this) {
      instance ?: PampaChats(PampaAccount.client(context), AccountStreams.system(context)).also { instance = it }
    }
  }
}
