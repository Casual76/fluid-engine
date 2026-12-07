package dev.antigravity.fluidengine.account.chat

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * M-47 · Il contratto `chat.*` fra Pampa Store e Pampa Mail, come parole sul filo (contratto della Chat, `Pampa
 * mail\docs\fase-7\progetto-canale-chat.md` al commit `fb39f3d`, § 1). Le stesse costanti le usano la facciata
 * ([PampaChats]), il motore finto di `engine-account-testing` e, al passo 2, il gestore vero nello Store (M-20).
 */
object ChatWire {
  // ── I metodi (§ 1.5) ──────────────────────────────────────────────────────────────────────────────────────────
  const val HELLO = "chat.hello"
  const val SETTINGS = "chat.settings"
  const val CONTACTS = "chat.contacts"
  const val PULL = "chat.pull"
  const val ACK = "chat.ack"
  const val ALERT = "chat.alert"
  const val SEND = "chat.send"
  const val READ = "chat.read"
  const val ATTACH = "chat.attach"
  const val DETACH = "chat.detach"
  /** Il metodo comune di tutte le app (M-48): conferma un ordine di cancellazione. `chat.wipe.done` è lo stesso. */
  const val WIPE_DONE = "wipe.done"
  const val CHAT_WIPE_DONE = "chat.wipe.done"

  const val FILE_PREPARE = "chat.file.prepare"
  const val FILE_COMMIT = "chat.file.commit"
  const val FILE_CANCEL = "chat.file.cancel"
  const val FILE_FETCH = "chat.file.fetch"
  const val FILE_OPEN = "chat.file.open"
  const val FILE_DONE = "chat.file.done"
  const val FILE_STATUS = "chat.file.status"

  /** I gruppi (§ 3.8, forme fissate da F7.1g a F7.1i; M-121, F8.125). Niente più titolare: via `chat.group.holder`. */
  const val GROUP_CREATE = "chat.group.create"
  const val GROUP_INVITE = "chat.group.invite"
  const val GROUP_QR = "chat.group.qr"
  const val GROUP_JOIN = "chat.group.join"
  const val GROUP_PENDING = "chat.group.pending"
  const val GROUP_APPROVE = "chat.group.approve"
  const val GROUP_REMOVE = "chat.group.remove"
  const val GROUP_ADMIN = "chat.group.admin"
  /** Passa la protezione a un altro amministratore, o la spegne (`pid: null`): solo il protetto (F7.1f). */
  const val GROUP_PROTECT = "chat.group.protect"
  const val GROUP_RENAME = "chat.group.rename"
  const val GROUP_LEAVE = "chat.group.leave"

  const val TYPING = "chat.typing"
  const val LIVE = "chat.live"

  const val SEAL_BEGIN = "chat.seal.begin"
  const val SEAL_ENTER = "chat.seal.enter"
  const val SEAL_OPEN = "chat.seal.open"
  const val SEAL_FORGET = "chat.seal.forget"
  const val SEAL_REMOVE = "chat.seal.remove"

  const val BACKUP_PUT = "chat.backup.put"
  const val BACKUP_COMMIT = "chat.backup.commit"
  const val BACKUP_LIST = "chat.backup.list"
  const val BACKUP_GET = "chat.backup.get"

  /**
   * I metodi `chat.*` del contratto (§ 1.5). Quale capacità serve a ognuno lo dice [AccountChatCapabilities.forMethod]
   * (M-18), la stessa regola del provider dello Store. `wipe.done` non ne chiede: è di tutte le app.
   */
  val METHODS: Set<String> = setOf(
    HELLO, SETTINGS, CONTACTS, PULL, ACK, ALERT, SEND, READ, ATTACH, DETACH, CHAT_WIPE_DONE,
    FILE_PREPARE, FILE_COMMIT, FILE_CANCEL, FILE_FETCH, FILE_OPEN, FILE_DONE, FILE_STATUS,
    GROUP_CREATE, GROUP_INVITE, GROUP_QR, GROUP_JOIN, GROUP_PENDING, GROUP_APPROVE, GROUP_REMOVE, GROUP_ADMIN, GROUP_PROTECT,
    GROUP_RENAME, GROUP_LEAVE,
    TYPING, LIVE,
    SEAL_BEGIN, SEAL_ENTER, SEAL_OPEN, SEAL_FORGET, SEAL_REMOVE,
    BACKUP_PUT, BACKUP_COMMIT, BACKUP_LIST, BACKUP_GET,
  )

  /** I metodi che non portano `g` (§ 1.2): `chat.hello` dice lo stato del permesso, `wipe.done` vale anche senza account. */
  val WITHOUT_GRANT: Set<String> = setOf(HELLO, WIPE_DONE, CHAT_WIPE_DONE)

  /** Le chiamate grandi (§ 1.5): la facciata ne fa al più una alla volta, per non sommare due risposte nel buffer. */
  val BIG_CALLS: Set<String> = setOf(PULL, CONTACTS, SEAL_OPEN, GROUP_PENDING)

  /** Le voci della coda (§ 1.6). */
  object Kind {
    const val MESSAGE = "message"
    const val STATUS = "status"
    const val RECEIPT = "receipt"
    const val READ = "read"
    const val GROUP = "group"
    const val SEAL = "seal"
    const val NOTICE = "notice"
    const val GAP = "gap"
    const val UNKNOWN = "unknown"
    val ALL = listOf(MESSAGE, STATUS, RECEIPT, READ, GROUP, SEAL, NOTICE, GAP, UNKNOWN)
  }

  /**
   * F8.115d · Gli eventi della voce `seal` (§ 3.9). [WAITING] (domanda 34, confermata da Mail): la chat aspetta la
   * conferma di un sigillo e non c'è una proposta da mostrare; Mail mostra «In attesa di conferma del sigillo · Togli».
   * Nella voce `waiting` `s` e `sd` mancano se lo Store non li conosce ancora.
   */
  object SealEvent {
    const val PROPOSED = "proposed"
    const val MATCHED = "matched"
    const val ACTIVE = "active"
    const val WAITING = "waiting"
    const val CANCELLED = "cancelled"
    const val REMOVED = "removed"
    val ALL = listOf(PROPOSED, MATCHED, ACTIVE, WAITING, CANCELLED, REMOVED)
  }

  /** Gli eventi della voce `group` (§ 1.6; rivisti da F7.1e a F7.1i, M-121). */
  object GroupEvent {
    const val CREATED = "created"
    const val JOINED = "joined"
    const val ADDED = "added"
    /** Quando sono io il tolto, porta `until` finché l'uscita è da confermare; alla scadenza ne arriva un secondo senza. */
    const val REMOVED = "removed"
    const val LEFT = "left"
    const val RENAMED = "renamed"
    const val ADMIN = "admin"
    /** La protezione è passata a `target`, o si è spenta se `target` manca. */
    const val PROTECTED = "protected"
    /** Ero stato tolto, ma l'atto non vale: il gruppo torna coi messaggi tenuti da parte. Solo dopo un `removed` con `until`. */
    const val RESTORED = "restored"
    /** I miei gesti, con `op`. */
    const val PENDING = "pending"
    const val DONE = "done"
    const val REFUSED = "refused"
    /** La gestione aspetta un amministratore, o riparte. */
    const val PAUSED = "paused"
    const val RESUMED = "resumed"
    const val INTEGRITY = "integrity"
    /** «Questo gruppo è cambiato mentre eri via»: lo stato è da confermare (`managing.why: "confirm"`). */
    const val CHANGED = "changed"
    val ALL = listOf(
      CREATED, JOINED, ADDED, REMOVED, LEFT, RENAMED, ADMIN, PROTECTED, RESTORED, PENDING, DONE, REFUSED, PAUSED, RESUMED,
      INTEGRITY, CHANGED,
    )
  }

  /** I motivi di `refused` (il campo `why` della voce `group`). */
  object GroupRefused {
    const val NOT_ADMIN = "not_admin"
    const val LAST_ADMIN = "last_admin"
    const val PROTECTED = "protected"
    /** Dopo 7 giorni senza che il gesto potesse partire. */
    const val EXPIRED = "expired"
    /** Cinque conflitti di fila. */
    const val CONFLICT = "conflict"
    /** Il gruppo, nel frattempo, ha reso il gesto senza senso: niente «Riprova». */
    const val STALE = "stale"
    const val BAD_REQUEST = "bad_request"
    /** L'esito non si può più sapere: «Non so se la modifica è stata fatta: guarda il gruppo». */
    const val UNKNOWN = "unknown"
    val ALL = listOf(NOT_ADMIN, LAST_ADMIN, PROTECTED, EXPIRED, CONFLICT, STALE, BAD_REQUEST, UNKNOWN)
  }

  /** Cosa non torna in `integrity` (il campo `what` della voce `group`). */
  object GroupIntegrity {
    /** Un atto che non torna (con `who`: la prova la vedono tutti). */
    const val ACT = "act"
    /** La mia riga di gettone rifatta (con `who` solo nella voce di chi ha la riga). */
    const val TOKEN = "token"
    /** Due file provate: la gestione si ferma. */
    const val FORKED = "forked"
    /** La fila non si aggiorna. */
    const val STUCK = "stuck"
    /** Il server non mi fa gestire. */
    const val SERVER = "server"
    /** Il mio ingresso non è valido: il gruppo si toglie, e lo chiedo di nuovo. */
    const val JOIN = "join"
    val ALL = listOf(ACT, TOKEN, FORKED, STUCK, SERVER, JOIN)
  }

  /** I tipi del corpo di un messaggio per Mail (la colonna «Mail riceve» di § 1.6), nel campo `t` di `body`. */
  object Body {
    const val TEXT = "messaggio"
    const val FILE = "file"
    const val SEALED = "sigillato"
    const val SHARE = "condivisione"
    const val SHARE_REPLY = "risposta"
    const val GROUP_INVITE = "invito-gruppo"
  }

  /** Le parole nuove dell'avviso `CHANGED` (§ 1.7), accanto a quelle che c'erano (`state`, `wiped`, `keys`, `people`). */
  object What {
    const val CHAT = "chat"
    const val LIVE = "chat.live"
  }

  // ── I tetti (§ 1.5) ───────────────────────────────────────────────────────────────────────────────────────────
  /**
   * Il tetto di **ogni** risposta, contata come la conta Android ([replyBytes]): 256 KB. Si legge in kB da mille byte,
   * la lettura più stretta (il contratto dice «una busta da 64 KiB, scritta in UTF-16, dà circa 131 KB»).
   */
  const val REPLY_LIMIT_BYTES = 256_000

  /** Il tetto di una voce della coda nella chiamata: 136 KB, il massimo di una busta da 64 KiB in UTF-16 più i campi. */
  const val ITEM_LIMIT_BYTES = 136_000

  /** Le voci di una pagina di `chat.pull`, di serie e al più. */
  const val PAGE_ITEMS = 100

  /** Le liste che Mail manda: `chat.read` e `chat.file.status` al più 100 riferimenti, `chat.seal.open` 20 voci. */
  const val MAX_REFS = 100
  const val MAX_SEAL_ITEMS = 20

  /** Il testo di un messaggio: fino a 8.000 caratteri **e** 16 KB in UTF-8 (§ 2.3). */
  const val TEXT_MAX_CHARS = 8_000
  const val TEXT_MAX_UTF8 = 16_384

  /** L'anteprima di una foto: fino a 12 KB (§ 3.7). */
  const val THUMB_MAX_BYTES = 12_288

  /**
   * I byte che una stringa occupa in una chiamata fra app, come li scrive `Parcel.writeString`: la lunghezza (4 byte),
   * poi ogni carattere UTF-16 in due byte, più il terminatore, arrotondato a 4. Un emoji sono due caratteri UTF-16.
   */
  fun parcelBytes(text: String): Int = 4 + pad4(2 * (text.length + 1))

  /**
   * I byte di una risposta del provider (§ 1.5): il `Bundle` con un testo solo sotto la chiave `json`, come lo scrive
   * `AccountHostProvider`. È **la** funzione che conta: la usano il motore finto e, al passo 2, il gestore vero (M-20).
   * Il conto non dipende dalla piattaforma: è la stessa aritmetica di `Parcel`, provata contro Android al gradino B.
   */
  fun replyBytes(reply: JsonObject): Int = textBytes(Json.encodeToString(JsonObject.serializer(), reply))

  /** Come [replyBytes], per un testo JSON già scritto. */
  fun textBytes(json: String): Int = BUNDLE_HEADER + parcelBytes(KEY) + TYPE_TAG + parcelBytes(json)

  /** I byte di una voce della coda dentro la risposta, contati allo stesso modo (per [ITEM_LIMIT_BYTES]). */
  fun itemBytes(item: JsonObject): Int = parcelBytes(Json.encodeToString(JsonObject.serializer(), item))

  // Lunghezza, «magia» del Bundle e numero di voci; poi il tipo del valore (VAL_STRING) prima della stringa.
  private const val BUNDLE_HEADER = 12
  private const val TYPE_TAG = 4
  private const val KEY = "json"

  private fun pad4(n: Int) = (n + 3) and 3.inv()
}
