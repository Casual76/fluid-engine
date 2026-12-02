package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatPushState
import dev.antigravity.fluidengine.account.chat.ChatQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * L'orologio pilotabile del motore finto (M-47, punto 3): non passa da solo. [advance] fa passare 8 secondi, 24 ore, 7
 * giorni o 30 giorni in un colpo, e il finto fa scadere quello che deve (attese della riserva, aggancio, sessioni, coda,
 * consegne in attesa, biglietti).
 */
class FakeChatClock(start: Long = START) {
  @Volatile var now: Long = start
    private set
  private val listeners = CopyOnWriteArrayList<() -> Unit>()

  fun advance(millis: Long) {
    require(millis >= 0) { "l'orologio non torna indietro" }
    now += millis
    for (l in listeners) l()
  }

  fun advanceSeconds(s: Long) = advance(s * 1_000)
  fun advanceHours(h: Long) = advance(h * 3_600_000)
  fun advanceDays(d: Long) = advance(d * DAY)

  internal fun onTick(listener: () -> Unit) {
    listeners += listener
  }

  companion object {
    /** Il 30 novembre 2026, a mezzogiorno UTC: un'ora fissa, così ogni corsa dà gli stessi numeri. */
    const val START = 1_796_040_000_000L
    const val DAY = 86_400_000L
  }
}

/** Un cancello per tenere ferma una chiamata finché la prova non lo apre (due chiamate insieme, risposte lente). */
class ChatGate {
  private val latch = CountDownLatch(1)
  private val entered = CountDownLatch(1)

  fun open() = latch.countDown()

  /** Aspetta che una chiamata sia arrivata al cancello (al più [seconds]). */
  fun awaitEntered(seconds: Long = 5): Boolean = entered.await(seconds, TimeUnit.SECONDS)

  internal fun pass() {
    entered.countDown()
    check(latch.await(20, TimeUnit.SECONDS)) { "il cancello non si è aperto" }
  }
}

/** Dove si mette un guasto in una chiamata (M-47, punto 4). */
enum class FaultPoint {
  /** Prima di tutto: la chiamata non ha fatto niente. */
  ENTRY,
  /** Dopo il controllo d'ingresso e il lavoro preparato, **prima** del punto d'uscita (§ 1.2). */
  BEFORE_EXIT,
  /** **Dopo** il punto d'uscita: il lavoro è definitivo (o i dati sono usciti), la risposta non è ancora partita. */
  AFTER_EXIT,
  /** Solo `chat.send`: dopo la riga del `mid` «in preparazione», prima delle buste nella coda in uscita (§ 3.1). */
  SEND_PREPARED,
  /** Solo `chat.send`: dopo le buste nella coda in uscita, prima della riga «in coda». */
  SEND_OUTBOX,
}

/** Che cosa succede nel punto del guasto. */
sealed interface FaultAction {
  /** Lo Store cade: la chiamata finisce senza risposta (`Failed`) e il finto riparte tenendo il disco. */
  data object Crash : FaultAction
  /** Lo Store risponde `unavailable` come il provider (senza `protocol` né `capabilities`). */
  data object Unavailable : FaultAction
  /** La risposta si perde per strada (`Failed`), ma lo Store ha fatto quello che ha fatto. */
  data object LoseReply : FaultAction
  /** La risposta supera il tetto: il trasporto la rifiuta come Android (`Failed`). */
  data object TooLarge : FaultAction
  /** Il sì viene tolto in quel punto (dalla pagina dell'account nello Store). */
  data object Revoke : FaultAction
  /** Esce l'account ed entra un altro, in quel punto. */
  data class SwitchAccount(val account: String) : FaultAction
  /** La chiamata si ferma al cancello finché la prova non lo apre. */
  data class Hold(val gate: ChatGate) : FaultAction
  /** Nella chiamata passa del tempo (Argon2id, un file): l'orologio va avanti di [millis]. */
  data class Delay(val millis: Long) : FaultAction
  /** Un comando qualunque, in quel punto. */
  class Run(val block: () -> Unit) : FaultAction
}

/** I guasti dei flussi (M-47, punto 4). */
enum class StreamFault {
  /** Il prossimo flusso in scrittura si interrompe a metà: lo Store chiude il tubo, il tentativo fallisce. */
  INTERRUPT_WRITE,
  /** Il prossimo flusso in lettura finisce con un errore: chi legge ha un file incompleto. */
  CLOSE_READ_WITH_ERROR,
}

/** Come arrivano gli avvisi `CHANGED` all'ascoltatore del cliente (M-47, punto 5). */
enum class NoticeMode {
  NORMAL,
  /** Ogni avviso arriva due volte. */
  DOUBLE,
  /** Gli avvisi si fermano finché la prova non chiama [ChatScene.flushNotices]: arrivano in ritardo. */
  HELD,
  /** Gli avvisi si perdono. */
  DROP,
}

/** Una notifica della riserva dello Store (§ 5.2): sempre e solo «Nuovo messaggio», col suono o in silenzio. */
data class FallbackShown(val at: Long, val seqs: List<Long>, val sound: Boolean)

/**
 * **I comandi di scena** (M-47, punto 6): come si provoca ogni caso del piano di prova (§ 8.2) e come si guarda cosa ha
 * fatto lo Store. Il corredo del contratto parla solo con la facciata e con questa scena: il motore finto la fa tutta
 * dal passo 1; il gestore vero (M-20) la fa sopra lo Store di prova, capacità per capacità.
 *
 * I nomi delle persone e dei gruppi che restituiscono sono `pid` e `cid` come li vede Mail.
 */
interface ChatScene {
  // ── L'account e il permesso ─────────────────────────────────────────────────────────────────────────────────────
  /** Entra un account nello Store, con la sua persona. */
  fun signIn(account: String = "acc-ada", name: String = "Ada")
  /** Imposta l'aspetto comune e l'eccezione dell'app con le chiavi del contratto dell'account. */
  fun appearance(global: Map<String, String>, override: Map<String, String>? = null, follow: Boolean = true)
  /** L'utente dice sì alla Chat (la pagina `chat.request`): `g` nuovo. */
  fun grant()
  /** L'utente dice no. */
  fun deny()
  /** Il sì viene tolto dalla pagina dell'account nello Store. */
  fun revoke()
  /** Uscita volontaria dall'account: lo stato delle persone e la coda se ne vanno. */
  fun signOut()
  /** Esce l'account ed entra [account] (con la sua persona e una coda nuova). */
  fun switchAccount(account: String, name: String = "Bruno")
  /** Uscita da remoto: un ordine di cancellazione durevole per l'account di adesso, poi fuori. */
  fun remoteWipe()
  /** «Ricomincia»: una persona nuova sullo stesso account, con id nuovi. */
  fun newPersona()
  /** Mail disinstallata e reinstallata: il sì non vale più. */
  fun reinstallMail()
  /** Telefono mai sbloccato dall'accensione: i metodi rispondono `locked`. */
  fun locked(on: Boolean)
  /** La tabella delle app non dà la capacità a questo pacchetto: `not_allowed`. */
  fun notAllowed(on: Boolean)

  // ── Le persone ──────────────────────────────────────────────────────────────────────────────────────────────────
  /** Un contatto nuovo: ridà il suo `pid`. */
  fun addContact(name: String, verified: Boolean = false): String
  /** La conversazione a due con [pid]. */
  fun cidOf(pid: String): String
  /** Un gruppo coi miei contatti [members] (provvisorio): ridà il `cid`. [holderIsMe]: il titolare sono io. */
  fun addGroup(name: String, members: List<String>, holderIsMe: Boolean = true): String

  // ── Gli arrivi ──────────────────────────────────────────────────────────────────────────────────────────────────
  /** Un messaggio in arrivo da [from] in [cid]: ridà il `mid`. [at] è l'ora di chi scrive. */
  fun incoming(cid: String, from: String, text: String, at: Long? = null, mid: String? = null, re: ChatQuote? = null): String
  /** Un mio messaggio scritto su un altro mio dispositivo (`from: "me"`). */
  fun incomingFromMe(cid: String, text: String, mid: String? = null): String
  /** Un file in arrivo: lo Store lo scaricherà con `chat.file.fetch`. Ridà il `mid`. */
  fun incomingFile(cid: String, from: String, name: String, mime: String, bytes: ByteArray, sealedWith: String? = null): String
  /** Un messaggio sigillato col sigillo [s], scritto con la parola giusta. */
  fun incomingSealed(cid: String, from: String, s: String, text: String): String
  /** Una cosa condivisa da un'altra app: card minima, in silenzio. */
  fun incomingShare(cid: String, from: String, app: String)
  /** Un invito in un gruppo (provvisorio). */
  fun incomingGroupInvite(cid: String, from: String, groupName: String)
  fun receipt(cid: String, by: String, mids: List<String>)
  fun readElsewhere(cid: String, refs: List<ChatRef>)
  fun notice(cid: String, what: String)
  /** Una busta che questo Store non sa aprire: voce `unknown`. */
  fun unknownEnvelope(cid: String, visible: Boolean = true)
  /** Una voce con un `kind` inventato, che nessuna Mail di oggi conosce. */
  fun inventedItem(kind: String = "nuova-cosa")
  /** Una voce `gap` scritta dallo Store per una causa sua (`no_key`, `too_new`, `device_stale`). */
  fun gap(cause: String, cids: List<String> = emptyList(), from: Long? = null, to: Long? = null)

  // ── La vita dello Store ─────────────────────────────────────────────────────────────────────────────────────────
  /** Lo Store viene ucciso e ripartito: perde la memoria, tiene il disco, rimette d'accordo i due archivi. */
  fun restartStore()
  /** Lo Store perde solo l'archivio della coda di Mail: `queue` nuovo. */
  fun resetQueue()
  /** Lo Store perde solo lo stato delle persone (messo da parte): la coda resta, il ritiro riparte. */
  fun losePeopleState()
  /** Lo Store coi dati cancellati: «uscito», senza sì, senza coda. */
  fun wipeStoreData()
  /** Lo Store disinstallato (`Missing`); [installed] lo rimette. */
  fun storeInstalled(installed: Boolean)
  /** Uno Store con un'altra firma (`Denied`). */
  fun storeForeign(on: Boolean)
  /** Ogni chiamata fallisce senza risposta (`Failed`). */
  fun storeSilent(on: Boolean)
  /** Le capacità annunciate (meno capacità: uno Store vecchio o di prova). */
  fun capabilities(caps: Set<String>)
  /** Le versioni del contratto che lo Store sa parlare. */
  fun contract(min: Int, max: Int)
  /** La forma di «metodo sconosciuto»: [old] vero per `{"error": …}` di uno Store di oggi, falso per `unknown_method`. */
  fun unknownMethodForm(old: Boolean)
  fun storeAlerts(on: Boolean)
  fun push(state: ChatPushState, why: String? = null)
  fun otherDevices(n: Int)
  /** Quante voci tiene la coda prima di buttare le più vecchie (con un `gap`). */
  fun queueCap(items: Int)

  // ── Il tempo ────────────────────────────────────────────────────────────────────────────────────────────────────
  fun advance(millis: Long)

  // ── Il server ───────────────────────────────────────────────────────────────────────────────────────────────────
  fun serverDown(on: Boolean)
  /** Il tetto del giorno raggiunto fino a [until] (0 per toglierlo). */
  fun dailyLimit(until: Long)
  fun mailboxFull(pid: String, on: Boolean)
  /** [pid] ha lasciato Pampa: le consegne a lui falliscono per sempre (`gone`). */
  fun gone(pid: String)
  /** Lo Store perde le buste della coda in uscita (ucciso dopo «in coda»). */
  fun loseOutbox()

  // ── I gruppi · PROVVISORI (D-75) ────────────────────────────────────────────────────────────────────────────────
  /** Un fatto del gruppo con la revisione [rev]: uno stato più vecchio di quello che c'è si ignora. */
  fun groupEvent(cid: String, event: String, rev: Long, who: String? = null, target: String? = null, name: String? = null)
  /** Mi tolgono dal gruppo: dopo, più niente da quel gruppo. */
  fun removedFromGroup(cid: String)
  /** Il titolare decide una proposta [op]. */
  fun holderDecides(cid: String, op: String, accept: Boolean)
  /** La gestione del gruppo si ferma (decisione 5) o riparte. */
  fun groupPaused(cid: String, paused: Boolean)
  /** Un membro viene tolto (da un altro amministratore). */
  fun removeMember(cid: String, pid: String)
  /** Qualcuno chiede di entrare: ridà il `joinId`. */
  fun joinRequest(cid: String, name: String): String

  // ── I sigilli ───────────────────────────────────────────────────────────────────────────────────────────────────
  /** L'altra persona propone il sigillo con [word]: ridà `s`. */
  fun peerProposesSeal(cid: String, word: String): String
  /** L'altra persona scrive la stessa parola della mia proposta; con [lost] il suo `sigillo-ok` si perde. */
  fun peerAcceptsSeal(cid: String, word: String, lost: Boolean = false)
  /** Le due persone propongono insieme: resta quella col nome più piccolo. Ridà il `s` che resta. */
  fun bothProposeSeal(cid: String, myWord: String, peerWord: String): String
  /** Il sigillo [s] è attivo su questa conversazione ma la chiave **non** è su questo telefono (un secondo dispositivo). */
  fun sealActiveElsewhere(cid: String, word: String): String

  // ── «Sta scrivendo» e «in linea» ────────────────────────────────────────────────────────────────────────────────
  /** L'altra persona apre la conversazione (manda `ci-sei`), con «sta scrivendo» acceso o no. */
  fun peerOpens(cid: String, pid: String, typing: Boolean = true)
  fun peerTyping(cid: String, pid: String)
  /** L'altra persona chiude: arriva `fine`. */
  fun peerCloses(cid: String, pid: String)

  // ── I guasti ────────────────────────────────────────────────────────────────────────────────────────────────────
  /** Un guasto in [point] della prossima chiamata a [method] (o delle prossime [times]). */
  fun fault(method: String, point: FaultPoint, action: FaultAction, times: Int = 1)
  fun streamFault(fault: StreamFault)
  fun notices(mode: NoticeMode)
  /** Consegna gli avvisi fermati con [NoticeMode.HELD]. */
  fun flushNotices()

  // ── Cosa guardare ───────────────────────────────────────────────────────────────────────────────────────────────
  /** Le notifiche della riserva dello Store, in ordine. */
  val fallbackLog: List<FallbackShown>
  /** La riserva è a schermo adesso? Si toglie quando tutto ciò che copriva è sistemato. */
  val fallbackVisible: Boolean
  /** Gli avvisi «una volta al giorno» a chi ha detto no o non ha il sì. */
  val dailyNotices: Int
  /** Quante buste del messaggio [mid] il server ha consegnato a ciascun destinatario: mai più di una. */
  fun deliveries(mid: String): Map<String, Int>
  /** Ciò che lo Store ha mandato sul canale aperto (`ci-sei`, `ci-sono`, `scrive`, `fine`). */
  val channelLog: List<String>
  /** Le spunte e le letture mandate (`letta:<cid>:<mid>`, `letta-mia:<cid>:<mid>`). */
  val receiptsSent: List<String>
  /** I metodi chiamati, in ordine (per contare le chiamate di Mail). */
  val calls: List<String>
  /** Gli ordini di cancellazione che lo Store tiene ancora. */
  val wipeOrders: List<String>
  /** Le voci nella coda di Mail. */
  val pending: Int
  /** I `sigillo-ok` mandati e le proposte rimandate (`ok:<s>`, `proposta:<s>`). */
  val sealLog: List<String>
}
