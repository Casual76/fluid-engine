package dev.antigravity.fluidengine.account.chat

import kotlinx.serialization.json.JsonObject

/**
 * Il nome completo di un messaggio per Mail (§ 1.4): conversazione, autore e `mid`. [from] è un `pid` oppure [ME] (un
 * mio messaggio). **Un messaggio si riconosce sempre dal riferimento intero, mai dal solo `mid`**: in un gruppo due
 * autori possono usare lo stesso `mid`, e restano due messaggi.
 */
data class ChatRef(val cid: String, val from: String, val mid: String) {
  val mine: Boolean get() = from == ME

  companion object {
    const val ME = "me"
  }
}

/** Il risultato di ogni metodo della facciata. Nessun caso è un'eccezione: lo Store che manca è un valore. */
sealed interface ChatResult<out T> {
  data class Ok<T>(val value: T) : ChatResult<T>

  /** Lo Store ha detto di no, col suo motivo (§ 1.5, «Errori comuni a tutti»). [detail] è la risposta intera. */
  data class Refused(val reason: ChatRefusal, val detail: JsonObject = JsonObject(emptyMap())) : ChatResult<Nothing> {
    /** Il motivo come l'ha scritto lo Store, anche quando la facciata non lo conosce ([ChatRefusal.OTHER]). */
    val wire: String get() = (detail["reason"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: reason.wire
  }

  /**
   * La funzione non c'è (§ 1.3): lo Store non annuncia la capacità, oppure ha risposto «metodo sconosciuto» in una delle
   * due forme (`{"error": …}` di uno Store di oggi, `unknown_method` da M-20). **Mai** un guasto, **mai** un «no»
   * dell'utente: Mail nasconde la funzione.
   */
  data object FeatureAbsent : ChatResult<Nothing>

  /**
   * **Esito incerto** (§ 1.5, C2): lo Store ha risposto `unavailable`, oppure la chiamata è fallita senza risposta
   * (`Failed`, anche una risposta troppo grande), anche dopo le ripetizioni con pause crescenti. Una scrittura può
   * essere avvenuta: si ripete la **stessa** chiamata (ogni metodo che scrive si può ripetere senza danni).
   */
  data object Uncertain : ChatResult<Nothing>

  /** «Store assente» (C2): nessuno Store, oppure uno Store con un'altra firma (`Missing`, `Denied`). Mai incerto. */
  data object StoreAbsent : ChatResult<Nothing>

  /**
   * La risposta portava un numero del permesso `g` diverso da quello che la facciata ha adesso, o nessuno (§ 1.2,
   * regola 5): è vecchia e la facciata la butta. Mail rifà `chat.hello` e poi decide.
   */
  data object StaleReply : ChatResult<Nothing>
}

/** Il valore, o `null` se il risultato non è [ChatResult.Ok]. */
fun <T> ChatResult<T>.valueOrNull(): T? = (this as? ChatResult.Ok<T>)?.value

/** I motivi di un «no» dello Store (§ 1.5), più tre della sola facciata ([STREAM_BROKEN], [MALFORMED], [OTHER]). */
enum class ChatRefusal(val wire: String) {
  NOT_ALLOWED("not_allowed"),
  NOT_GRANTED("not_granted"),
  STALE_GRANT("stale_grant"),
  STALE_QUEUE("stale_queue"),
  SIGNED_OUT("signed_out"),
  NO_PEOPLE("no_people"),
  LOCKED("locked"),
  CLIENT_TOO_OLD("client_too_old"),
  MID_REUSED("mid_reused"),
  UNSUPPORTED("unsupported"),
  NEEDS_WORD("needs_word"),
  BAD_REQUEST("bad_request"),
  TOO_LARGE("too_large"),
  RATE_LIMITED("rate_limited"),
  UNKNOWN_CONVERSATION("unknown_conversation"),
  NOT_READY("not_ready"),
  /** Un file che il server ha già cancellato (dopo 30 giorni): «Non è più disponibile». */
  EXPIRED("expired"),
  /** La copia della Chat: nel frattempo è nata una fotografia più nuova (§ 1.5, `chat.backup.commit`). */
  STALE_BASE("stale_base"),
  /** Solo della facciata: il flusso di un biglietto si è rotto (chiuso per errore, interrotto, rifiutato). */
  STREAM_BROKEN("stream_broken"),
  /** Solo della facciata: una risposta in una forma che la facciata non capisce. Non si ripete da sola. */
  MALFORMED("malformed"),
  /** Un motivo che questa facciata non conosce: lo Store è più nuovo. Errore sulla singola azione. */
  OTHER("other"),

  // F8.125 (M-121) · I «no» subito dei gesti dei gruppi (§ 1.5). Se lo Store lo scopre dopo, arriva la voce `refused`.
  /** Non sono (più) amministratore del gruppo. */
  NOT_ADMIN("not_admin"),
  /** Toglierebbe l'ultimo amministratore, o l'ultimo che non è `gone`: «Nomina prima un amministratore». */
  LAST_ADMIN("last_admin"),
  /** Più di 10 amministratori, il protetto compreso. */
  TOO_MANY("too_many"),
  /** Tocca il protetto, o la protezione che non è mia (o è già spenta): «Pia è protetta in questo gruppo». */
  PROTECTED("protected"),
  ;

  companion object {
    fun of(wire: String?): ChatRefusal = entries.firstOrNull { it.wire == wire && it != OTHER } ?: OTHER
  }
}

/** Gli avvisi `CHANGED` che interessano la Chat (§ 1.7): **un suggerimento, non un ordine**. Si rilegge sempre. */
enum class ChatSignal(val wire: String) {
  /** C'è qualcosa nella coda di Mail, o è cambiato il permesso: `chat.hello` se serve, poi `chat.pull`. */
  CHAT("chat"),
  /** È cambiata la rubrica: `chat.contacts(since)`. */
  PEOPLE("people"),
  /** Qualcuno scrive o è in linea (solo con la zona agganciata): `chat.live`. */
  LIVE("chat.live"),
  /** È cambiato lo stato dell'account: `chat.hello`. */
  STATE("state"),
  /** Un'uscita da remoto: `chat.hello`, poi gli ordini di cancellazione. */
  WIPED("wiped"),
  /** Sono cambiate le chiavi: per la Chat, come [STATE]. */
  KEYS("keys"),
  ;

  companion object {
    fun of(wire: String): ChatSignal? = entries.firstOrNull { it.wire == wire }
  }
}

// ── chat.hello ─────────────────────────────────────────────────────────────────────────────────────────────────

/** La risposta di `chat.hello` (§ 1.5). Senza il sì ci sono solo [signedIn], [wipes] e [grant]. */
data class ChatHello(
  val signedIn: Boolean,
  /** Gli ordini di cancellazione in sospeso (§ 4.4): **sempre**, anche senza account, anche con un altro account. */
  val wipes: List<ChatWipe>,
  val grant: ChatGrant,
  val account: String? = null,
  /** Il mio profilo per Mail: cambia solo con «Ricomincia» (§ 1.4). */
  val persona: String? = null,
  val me: ChatMe? = null,
  /** Le versioni del contratto che lo Store sa parlare (`contract {min, max}`). */
  val contract: IntRange? = null,
  /** Le versioni dei tipi dentro le buste (`types {min, max}`). */
  val types: IntRange? = null,
  val limits: ChatLimits? = null,
  val push: ChatPush? = null,
  /** Il permesso di notifica dello Store (§ 5.2): senza, la riserva e l'avviso al giorno non escono. */
  val storeAlerts: Boolean? = null,
  val queue: ChatQueueInfo? = null,
  /** Quanti altri dispositivi ha l'account (§ 3.3). */
  val otherDevices: Int? = null,
  /** Le capacità annunciate in cima alla risposta. */
  val capabilities: Set<String> = emptySet(),
) {
  val granted: Boolean get() = grant.state == ChatGrantState.GRANTED && grant.g != null
}

/** Un ordine di cancellazione durevole (§ 4.4, M-48): si esegue **prima** di aprire qualunque archivio. */
data class ChatWipe(val id: String, val account: String, val at: Long)

enum class ChatGrantState(val wire: String) {
  GRANTED("granted"),
  NOT_ASKED("not_asked"),
  DENIED("denied"),
  ;

  companion object {
    fun of(wire: String?): ChatGrantState? = entries.firstOrNull { it.wire == wire }
  }
}

/** Lo stato del sì dell'utente e il numero del permesso `g` (16 byte a caso, nuovo a ogni cambio, § 1.2). */
data class ChatGrant(val state: ChatGrantState, val g: String?) {
  override fun toString(): String = "ChatGrant($state, g=${if (g == null) "null" else "…"})"
}

data class ChatMe(val pid: String, val name: String, val mineral: String?)

/** I limiti annunciati in `chat.hello` (§ 1.5): testo, file, anteprima, gruppo, tetto di una risposta, pagine. */
data class ChatLimits(
  val textChars: Int,
  val textBytes: Int,
  /** Il tetto di un file, al netto di ciò che aggiunge la cifratura a blocchi (§ 3.7). */
  val fileBytes: Long,
  val thumbBytes: Int,
  val groupMembers: Int,
  val replyBytes: Int,
  val pageItems: Int,
)

enum class ChatPushState(val wire: String) {
  FCM("fcm"),
  POLLING("polling"),
  DEGRADED("degraded"),
  OFF("off"),
  ;

  companion object {
    fun of(wire: String?): ChatPushState? = entries.firstOrNull { it.wire == wire }
  }
}

/** La salute del campanello (M-49): con [ChatPushState.DEGRADED] c'è anche il motivo. */
data class ChatPush(val state: ChatPushState, val why: String? = null)

/** La coda di Mail: il suo nome, quante voci aspettano, e da quando. */
data class ChatQueueInfo(val id: String, val pending: Int, val oldestAt: Long?)

// ── chat.settings ──────────────────────────────────────────────────────────────────────────────────────────────

/** Le impostazioni della Chat che lo Store fa rispettare (§ 1.5, § 3.6, § 5.2). */
data class ChatSettings(
  val receipts: Boolean,
  val typing: Boolean,
  val presence: Boolean,
  /** Le conversazioni silenziate. */
  val quiet: Set<String>,
  /** L'ultimo stato del canale Chat di Mail e del suo permesso di notifica; `null` se Mail non l'ha mai detto. */
  val mailAlerts: Boolean?,
)

/** I valori da cambiare in `chat.settings`: `null` vuol dire «lascia com'è». Scrive lo stato voluto, non un comando. */
data class ChatSettingsChange(
  val receipts: Boolean? = null,
  val typing: Boolean? = null,
  val presence: Boolean? = null,
  val quiet: Set<String>? = null,
  val mailAlerts: Boolean? = null,
)

// ── chat.contacts ──────────────────────────────────────────────────────────────────────────────────────────────

/** Una pagina della rubrica per Mail (§ 1.5). [after] non nullo vuol dire «c'è un'altra pagina»: si ridà ad `after`. */
data class ChatContactsPage(
  val version: Long,
  /** La rubrica non è cambiata dalla versione `since`: niente persone né gruppi. */
  val notModified: Boolean,
  val people: List<ChatPerson>,
  /** I gruppi in cui sono, e quelli da cui sono stato tolto con l'uscita ancora da confermare ([ChatGroup.removedUntil]). */
  val groups: List<ChatGroup>,
  val requests: Int,
  val after: String?,
) {
  val more: Boolean get() = after != null
}

/** Una persona per Mail: nome, minerale, verifica e blocchi. Niente codice `PMP-`, niente casella, niente chiavi. */
data class ChatPerson(
  val pid: String,
  val name: String,
  val initials: String,
  val mineral: String?,
  val verified: Boolean,
  /** Come vi siete verificati (`qr`, `vicino`, `parole`), se vi siete verificati. */
  val how: String?,
  /** Una riga da scrivere nella conversazione (per esempio `keys`: le chiavi sono cambiate, la verifica va rifatta). */
  val notice: String?,
  val blockedByMe: Boolean,
  val sealed: Boolean,
)

/**
 * Un gruppo per Mail (§ 1.5, `chat.contacts`; § 3.8, forme fissate da F7.1g a F7.1i, M-121). [members] sono in ordine
 * d'ingresso, il più vecchio prima. Niente titolare: ogni amministratore fa i gesti da sé.
 */
data class ChatGroup(
  val cid: String,
  val name: String,
  val admins: List<String>,
  val members: List<ChatMember>,
  val rev: Long,
  /** Sono amministratore nello stato valido del gruppo. */
  val iAdmin: Boolean,
  /** Lo stato della gestione: se i gesti partono, o aspettano, e perché. */
  val managing: ChatManaging,
  /** Il `pid` dell'amministratore protetto; `null` se la protezione è spenta (non si riaccende). */
  val protectedPid: String? = null,
  /**
   * Sono stato tolto e l'uscita è **da confermare** fino a quest'ora: Mail tiene il gruppo fuori dalla lista attiva e
   * lo rimette con la voce `restored`. Dopo, o con un'uscita definitiva, il gruppo non è più in rubrica.
   */
  val removedUntil: Long? = null,
  /**
   * F8.132 · Lo Store ha smesso di scrivere in questo gruppo (Domanda 1): `paused` con `join` o `confirm` (e chi deve
   * confermare), `stopped` con `read_only`. Finché c'è, `chat.send` risponde `not_ready`: Mail tiene il messaggio.
   */
  val writing: ChatWriting? = null,
)

/** F8.132 · Lo Store che non scrive in un gruppo (`writing`, Domanda 1): [who] è il `pid` di chi deve confermare. */
data class ChatWriting(val state: ChatWritingState, val why: String, val who: String? = null, val since: Long? = null)

enum class ChatWritingState(val wire: String) {
  /** Aspetta una conferma (`join`: il mio ingresso; `confirm`: com'è il gruppo). */
  PAUSED("paused"),
  /** Solo da leggere (`read_only`). */
  STOPPED("stopped"),
  /** Uno stato che questa facciata non conosce. */
  OTHER("other"),
  ;

  companion object {
    fun of(wire: String?): ChatWritingState = entries.firstOrNull { it.wire == wire && it != OTHER } ?: OTHER
  }
}

/** Lo stato della gestione di un gruppo (`managing`, § 1.5; fissato in F7.1g, `confirm` da F7.1i). */
data class ChatManaging(val state: ChatManagingState, val since: Long? = null, val why: ChatManagingWhy? = null) {
  companion object {
    val OK = ChatManaging(ChatManagingState.OK)
  }
}

enum class ChatManagingState(val wire: String) {
  /** I gesti partono. */
  OK("ok"),
  /** I gesti aspettano: un amministratore, il cambio di chiave, la conferma dello stato. */
  WAITING("waiting"),
  /** La gestione è ferma: il server non mi fa gestire, o due file diverse. */
  STOPPED("stopped"),
  ;

  companion object {
    fun of(wire: String?): ChatManagingState? = entries.firstOrNull { it.wire == wire }
  }
}

enum class ChatManagingWhy(val wire: String) {
  /** Aspetta un amministratore (`paused`). */
  ADMINS("admins"),
  /** Il server non mi fa gestire, anche se nello stato sono amministratore (§ 3.8 punto 3 bis). */
  SERVER("server"),
  /** La chiave aspetta di essere cambiata dopo l'uscita di un amministratore. */
  ROTATION("rotation"),
  /** Due file diverse: la gestione è ferma. */
  INTEGRITY("integrity"),
  /** Lo stato del gruppo è «da confermare» (§ 3.8 punti 8 e 17 bis): i gesti aspettano. */
  CONFIRM("confirm"),
  /** F8.132 · Il gruppo è in sospeso (un atto da aprire, una ripresa in corso), da `since` (Domanda 1). */
  SYNC("sync"),
  /** Un motivo che questa facciata non conosce: la pagina della rubrica resta buona. */
  OTHER("other"),
  ;

  companion object {
    fun of(wire: String): ChatManagingWhy = entries.firstOrNull { it.wire == wire && it != OTHER } ?: OTHER
  }
}

/** Un membro di un gruppo. F8.132 · [gone]: la sua casella è chiusa, vista in due giorni diversi (Domanda 1). */
data class ChatMember(val pid: String, val name: String, val mineral: String?, val since: Long, val gone: Boolean = false)

// ── chat.pull, chat.ack, chat.alert ────────────────────────────────────────────────────────────────────────────

/** Una pagina della coda di Mail (§ 1.5): le voci più vecchie non ancora confermate, in ordine di `seq`. */
data class ChatPage(val queue: String, val items: List<ChatItem>, val more: Boolean) {
  /** Il `seq` più alto della pagina: è quello da confermare con `chat.ack`. */
  val lastSeq: Long? get() = items.maxOfOrNull { it.seq }
}

/** L'esito di un invio, fino a quello finale (§ 1.6). */
enum class ChatDeliveryState(val wire: String) {
  QUEUED("queued"),
  /** Il server ha preso in carico **tutte** le consegne previste. Non vuol dire «arrivato». */
  SENT("sent"),
  /** Qualche consegna partirà da sola: lo Store riprova (`daily_limit`, `recipient_full`, `offline`). */
  WAITING("waiting"),
  /** Solo nei gruppi: alcune consegne prese, le altre fallite per sempre. **Riprova** con lo stesso `mid`. */
  PARTIAL("partial"),
  /** Nessuna consegna presa, e non partirà da sola. **Riprova** dove ha senso. */
  FAILED("failed"),
  ;

  val final: Boolean get() = this == SENT || this == PARTIAL || this == FAILED

  companion object {
    fun of(wire: String?): ChatDeliveryState? = entries.firstOrNull { it.wire == wire }
  }
}

/** I numeri di un invio a un gruppo: «preso in carico per 27 di 30». */
data class ChatDeliveryCount(val total: Int, val accepted: Int, val waiting: Int, val failed: Int)

/** Il riferimento a un messaggio citato in ricezione. */
sealed interface ChatReceivedQuote {
  val mid: String
  val from: String?

  /** Lo Store non conosce l'autore citato per chi riceve. La citazione conserva il `mid`. */
  data class WithoutAuthor(override val mid: String) : ChatReceivedQuote {
    override val from: String? get() = null
  }
}

/** Una citazione con autore (`pid` o [ChatRef.ME]), richiesta in invio. Porta solo il riferimento. */
data class ChatQuote(override val mid: String, override val from: String) : ChatReceivedQuote

/** Una voce della coda di Mail (§ 1.6). Ogni voce si conferma, anche quelle che Mail non sa usare. */
sealed interface ChatItem {
  val seq: Long
  val cid: String?
  val at: Long
  /** Lo Store dice se merita una notifica: sa di blocchi e silenzi. */
  val notify: Boolean

  /** Un messaggio ricevuto, o scritto da me su un altro mio dispositivo (`from: "me"`). [at] è l'ora di chi scrive. */
  data class Message(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val mid: String,
    val from: String,
    val body: ChatMessageBody,
    /** Il seme del sigillo (§ 3.9): Mail lo salva così com'è, anche nel backup. */
    val seed: Long?,
    /**
     * F8.115d · Domanda 33 (confermata da Mail): un messaggio in chiaro arrivato in una chat che sul telefono è sigillata
     * (o accettata a metà). Mail lo mostra come «arrivato senza sigillo». Sul filo `unsealed: true`, solo quando è vero.
     */
    val unsealed: Boolean = false,
  ) : ChatItem {
    val ref: ChatRef get() = ChatRef(cid, from, mid)
  }

  /** Com'è andato un mio invio. Per i gruppi c'è [to]; per `waiting` e `failed` il motivo. */
  data class Status(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val mid: String,
    val state: ChatDeliveryState,
    val reason: String?,
    /** Per `daily_limit`: quando riparte. */
    val until: Long?,
    val to: ChatDeliveryCount?,
  ) : ChatItem

  /** Qualcuno ha letto: [mids] sono **miei** messaggi. */
  data class Receipt(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val by: String,
    val mids: List<String>,
  ) : ChatItem

  /** Ho letto io su un altro dispositivo: toglie solo le notifiche dei messaggi che copre. */
  data class Read(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val refs: List<ChatRef>,
  ) : ChatItem

  /**
   * Un fatto di un gruppo (§ 1.6; § 3.8, M-121). [event] è una parola di [ChatWire.GroupEvent]; [op] c'è quando il fatto
   * viene da un mio gesto; [why] è il motivo di `refused` ([ChatWire.GroupRefused]); [what] dice cosa non torna in
   * `integrity` ([ChatWire.GroupIntegrity]); [until] c'è in `removed` quando sono io il tolto e l'uscita è da confermare.
   * [who] in `integrity` c'è solo quando la prova la vedono tutti (`act`) o, in `token`, solo a chi ha la riga.
   */
  data class Group(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val event: String,
    val who: String?,
    val target: String?,
    val name: String?,
    val rev: Long?,
    val op: String? = null,
    val why: String? = null,
    val what: String? = null,
    val until: Long? = null,
  ) : ChatItem

  /**
   * Un fatto del sigillo (§ 3.9), col descrittore opaco [sd] da tenere nell'archivio e nel backup. [event] è uno di
   * [ChatWire.SealEvent]. F8.115d · Una voce `waiting` può arrivare senza `s` (qui vuoto) e senza [sd].
   */
  data class Seal(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val event: String,
    val s: String,
    val sd: String?,
  ) : ChatItem

  /** Una riga di servizio nella conversazione (`readded`: «Vi siete aggiunti di nuovo»). */
  data class Notice(
    override val seq: Long,
    override val cid: String,
    override val at: Long,
    override val notify: Boolean,
    val what: String,
  ) : ChatItem

  /** Qualcosa è andato perso **davvero** (§ 1.6). [lost] solo se lo Store lo sa: mai un numero inventato. */
  data class Gap(
    override val seq: Long,
    override val cid: String?,
    override val at: Long,
    override val notify: Boolean,
    val causes: List<String>,
    val fromSeq: Long?,
    val toSeq: Long?,
    val from: Long?,
    val to: Long?,
    val cids: List<String>,
    val lost: Int?,
  ) : ChatItem

  /** Una cosa che lo Store non sa aprire, o che questa Mail non conosce: si mette da parte e **si conferma**. */
  data class Unknown(
    override val seq: Long,
    override val cid: String?,
    override val at: Long,
    override val notify: Boolean,
    val visible: Boolean,
    val minStore: String?,
    val minMail: String?,
  ) : ChatItem

  /**
   * Una voce che **questa facciata** non sa leggere (un `kind` nuovo, o una forma storta): [raw] è il JSON intero.
   * Come [Unknown], si mette da parte e si conferma: la coda non si ferma (§ 1.3, regola 2).
   */
  data class Unrecognized(
    override val seq: Long,
    override val cid: String?,
    override val at: Long,
    override val notify: Boolean,
    val kind: String,
    val raw: JsonObject,
  ) : ChatItem
}

/** Il corpo di un messaggio per Mail: la copia ripulita della busta (§ 1.6), un tipo per riga della tabella. */
sealed interface ChatMessageBody {
  /** `messaggio`: testo, citazione, sigillo scelto (al passo 1 solo `k`). */
  data class Text(val text: String, val re: ChatReceivedQuote?, val seal: String?) : ChatMessageBody

  /** `file`: una foto, una voce o un file. Il file vero si prende con `chat.file.fetch` e `chat.file.open`. */
  data class File(
    val kind: ChatFileKind,
    val name: String,
    val mime: String,
    val size: Long,
    val sha: String,
    /** Quando il server lo cancella. */
    val exp: Long?,
    val width: Int?,
    val height: Int?,
    /** L'anteprima piccola (base64url), fino a 12 KB. */
    val thumb: String?,
    val durationMs: Long?,
    val wave: List<Int>?,
    val text: String?,
    val re: ChatReceivedQuote?,
    val seal: String?,
  ) : ChatMessageBody

  /** `sigillato`: la forma chiusa [c], così com'è; si apre con `chat.seal.open` solo col sigillo aperto qui. */
  data class Sealed(val s: String, val k: String, val c: String) : ChatMessageBody

  /** `condivisione` e `risposta`: la card minima. Il titolo dell'app non passa; il contenuto resta all'app. */
  data class Share(val reply: Boolean, val app: String, val label: String, val link: String) : ChatMessageBody

  /** `invito-gruppo`: il nome del gruppo, chi invita, e un [invite] **opaco** da ridare a `chat.group.join`. */
  data class GroupInvite(val name: String, val by: String, val invite: String) : ChatMessageBody
}

/** Il diritto di suonare per una voce (§ 5.2): `true` tocca a Mail; `false` la riserva ha già suonato. */
data class ChatRing(val seq: Long, val ring: Boolean)

/** La risposta di `chat.ack`: quante voci restano, e chi suona voce per voce. */
data class ChatAck(val left: Int, val alerts: List<ChatRing>)

enum class ChatAlertOutcome(val wire: String) {
  /** La notifica è stata mostrata. */
  SHOWN("shown"),
  /** Zittita per scelta: la conversazione era a schermo, o è silenziata. */
  MUTED("muted"),
  /** Android non lascia. */
  DENIED("denied"),
}

data class ChatAlertResult(val seq: Long, val result: ChatAlertOutcome)

// ── chat.send ──────────────────────────────────────────────────────────────────────────────────────────────────

/** Il corpo di un invio, **nella forma di Mail** (§ 1.5, C3): lo Store lo traduce nella forma della busta. */
data class ChatBody(
  val text: String,
  /** La citazione: `from` è un `pid` della conversazione oppure [ChatRef.ME]. */
  val re: ChatQuote? = null,
  /** Il sigillo scelto (`rune`, `roccia`, `quadro`, `sorpresa`); al passo 1 solo `k`. */
  val seal: String? = null,
)

/** La risposta di `chat.send`: lo stato di adesso del `mid` (di solito `queued`) e l'ora. */
data class ChatSendResult(val state: ChatDeliveryState, val at: Long)

/** La risposta di `chat.attach`: c'è il canale aperto col server? Per quanti secondi vale l'aggancio. */
data class ChatAttach(val live: Boolean, val lease: Int)

// ── I file (capacità chat.files) ───────────────────────────────────────────────────────────────────────────────

enum class ChatFileKind(val wire: String) {
  PHOTO("foto"),
  VOICE("voce"),
  FILE("file"),
  ;

  companion object {
    fun of(wire: String?): ChatFileKind? = entries.firstOrNull { it.wire == wire }
  }
}

/** Un file da mandare (§ 3.7): i dati di `chat.file.prepare`. */
data class ChatFileDraft(
  val cid: String,
  val mid: String,
  val kind: ChatFileKind,
  val name: String,
  val mime: String,
  val size: Long,
  val width: Int? = null,
  val height: Int? = null,
  val durationMs: Long? = null,
  val wave: List<Int>? = null,
  /** L'anteprima piccola in base64url, fino a 12 KB. */
  val thumb: String? = null,
  val text: String? = null,
  val re: ChatQuote? = null,
  val seal: String? = null,
)

/**
 * Un biglietto dello Store per un flusso: **opaco**. Mail non vede l'indirizzo: lo dà alla facciata
 * ([PampaChats.write], [PampaChats.read]), che apre il flusso con la porta dei flussi. Vale una volta.
 */
class ChatTicket internal constructor(internal val uri: String) {
  override fun toString(): String = "ChatTicket(…)"
  override fun equals(other: Any?): Boolean = other is ChatTicket && other.uri == uri
  override fun hashCode(): Int = uri.hashCode()
}

/** La risposta di `chat.file.prepare`: il riferimento costruito dallo Store, il tentativo e il biglietto per scrivere. */
data class ChatFileUpload(val ref: ChatRef, val attempt: String, val ticket: ChatTicket)

/** La risposta di `chat.file.open`: il biglietto per leggere, con lunghezza, tipo e impronta da controllare. */
data class ChatFileDownload(val ticket: ChatTicket, val size: Long, val mime: String, val sha: String)

/** Gli stati di un file (§ 1.5, `chat.file.status`). */
enum class ChatFileState(val wire: String) {
  WRITING("writing"),
  RECEIVED("received"),
  UPLOADING("uploading"),
  QUEUED("queued"),
  SENT("sent"),
  WAITING("waiting"),
  DOWNLOADING("downloading"),
  READY("ready"),
  FAILED("failed"),
  CANCELLED("cancelled"),
  EXPIRED("expired"),
  UNKNOWN("unknown"),
  ;

  companion object {
    fun of(wire: String?): ChatFileState = entries.firstOrNull { it.wire == wire } ?: UNKNOWN
  }
}

/** La risposta di `chat.file.cancel`. */
enum class ChatFileCancel(val wire: String) {
  /** Fermato prima che partisse. */
  CANCELLED("cancelled"),
  /** Il messaggio era già partito: «È già partito». */
  TOO_LATE("too_late"),
}

data class ChatFileProgress(val ref: ChatRef, val state: ChatFileState, val done: Long, val total: Long)

// ── I gruppi (capacità chat.groups; § 3.8, M-121) ──────────────────────────────────────────────────────────────

/**
 * L'esito di un gesto di gestione (§ 1.5): [PENDING] è nella coda della fila e l'esito arriva con le voci `done` o
 * `refused` dello stesso `op`; [DONE] è già fatto (o non c'era niente da fare).
 */
enum class ChatGroupChange(val wire: String) {
  PENDING("pending"),
  DONE("done"),
  ;

  companion object {
    fun of(wire: String?): ChatGroupChange? = entries.firstOrNull { it.wire == wire }
  }
}

data class ChatJoinRequest(val joinId: String, val name: String, val mineral: String?, val at: Long)

data class ChatJoinPage(val joins: List<ChatJoinRequest>, val after: String?)

// ── «Sta scrivendo» e «in linea» (capacità chat.live) ──────────────────────────────────────────────────────────

data class ChatLiveEntry(val cid: String, val pid: String, val until: Long)

/** Chi sta scrivendo e chi è in linea **adesso**, con la scadenza di ogni voce. Sta solo in memoria. */
data class ChatLive(val typing: List<ChatLiveEntry>, val online: List<ChatLiveEntry>)

// ── I sigilli (capacità chat.seal) ─────────────────────────────────────────────────────────────────────────────

/** La risposta di `chat.seal.begin`: il nome del sigillo, il seme della gemma e il descrittore opaco. */
data class ChatSealStart(val s: String, val gem: String, val sd: String)

/** La risposta di `chat.seal.enter`: la parola è la stessa? Se sì, la gemma, e il sigillo è aperto su questo telefono. */
data class ChatSealMatch(val match: Boolean, val gem: String?)

/** Una forma chiusa da aprire, col suo riferimento intero. */
data class ChatSealedItem(val ref: ChatRef, val blob: String)

data class ChatOpenedItem(val ref: ChatRef, val body: ChatMessageBody)

/** I contenuti aperti, ripuliti come in § 1.6. [more]: altre forme della richiesta aspettano la chiamata dopo. */
data class ChatSealOpened(val items: List<ChatOpenedItem>, val more: Boolean)

// ── La copia della Chat (capacità chat.backup) ─────────────────────────────────────────────────────────────────

/** Un pezzo della copia: nome, impronta del contenuto in chiaro, lunghezza. */
data class ChatBackupPiece(val name: String, val sha256: String, val size: Long)

/**
 * L'indice di una fotografia (§ 4.3): i pezzi, **compresi quelli ereditati dalla base**, e le cancellazioni volute
 * (lapidi). Un pezzo della base si toglie solo con una lapide.
 */
data class ChatBackupIndex(val pieces: List<ChatBackupPiece>, val tombstones: List<String> = emptyList())

data class ChatBackupUpload(val attempt: String, val ticket: ChatTicket)

/** Una fotografia completa: nome, data, e da quale fotografia parte. */
data class ChatSnapshot(val name: String, val at: Long, val base: String?)
