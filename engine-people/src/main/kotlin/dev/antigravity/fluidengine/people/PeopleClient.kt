package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.chat.PeopleChatMethods
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleServerException
import dev.antigravity.fluidengine.people.client.PickedEnvelope
import dev.antigravity.fluidengine.people.crypto.Cdxb
import dev.antigravity.fluidengine.people.crypto.CdxbRecipient
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PairCode
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeopleLabels
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.crypto.PersonQr
import dev.antigravity.fluidengine.people.crypto.Pmx1
import dev.antigravity.fluidengine.people.crypto.WorkPublic
import dev.antigravity.fluidengine.people.crypto.X25519Key
import dev.antigravity.fluidengine.people.groups.GroupMarks
import dev.antigravity.fluidengine.people.groups.GroupMessages
import dev.antigravity.fluidengine.people.groups.GroupOut
import java.io.IOException
import java.util.WeakHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Le regole delle persone che non sono numeri del server. Ognuna è una costante sola, facile da cambiare. */
object PeoplePolicy {
  /**
   * Dopo un rinnovo delle chiavi di un contatto, la verifica **a distanza** (quattro parole) è da rifare, come il
   * numero di sicurezza di Signal (brief di F10.6). La verifica di persona (QR, vicinanza) resta: ha visto la radice.
   * Con `false` resterebbe anche quella a distanza, perché le chiavi nuove sono firmate dalla radice già verificata.
   */
  const val RENEWAL_DROPS_WORDS_VERIFICATION = true

  /** Un QR personale con la prova giusta fa entrare subito, come il `pairing_auto` dell'alpha: l'altro era lì. */
  const val AUTO_ACCEPT_QR = true

  /** Il saluto di una richiesta: 280 caratteri al massimo (`progetto.md` § 3.6). */
  const val GREETING_MAX = 280

  /** Buste per chiamata verso una casella, e caselle per chiamata di gruppo (contratto `limits.people`). */
  const val PER_CALL = 45
  const val GROUP_PER_CALL = 100

  /** Il QR personale vale 24 ore e una volta (contratto `people.inviteQr`). */
  const val QR_TTL_MS = 86_400_000L
}

class PeopleConfig(
  /** La versione dello Store: una busta che chiede uno Store più nuovo arriva come «Aggiorna Pampa Store» (M2). */
  val storeVersion: String = OutEnvelope.MIN_STORE,
  val minStore: String = OutEnvelope.MIN_STORE,
  val renewalDropsWordsVerification: Boolean = PeoplePolicy.RENEWAL_DROPS_WORDS_VERIFICATION,
  val autoAcceptQr: Boolean = PeoplePolicy.AUTO_ACCEPT_QR,
  /**
   * F8.115 · M-41 · Questo Store fa il rito dei sigilli (`PeopleChatSeals`): nelle chat a due le buste `sigillo-*` e
   * `sigillato` arrivano come [PeopleEvent.Message]. Spento (di serie, finché non c'è il gestore della Chat, M-20)
   * restano come prima: `sigillo-ok` in silenzio, le altre [PeopleEvent.Unknown].
   */
  val chatSeals: Boolean = false,
)

/** Quando riprovare la coda in uscita: lo Store la collega a WorkManager (`PeopleWork`), le prove a niente. */
fun interface OutboxScheduler {
  fun requestFlush(delayMillis: Long)

  companion object {
    val None = OutboxScheduler { }
  }
}

/** Quello che il ritiro ha trovato, busta per busta. [n] è il numero della busta nella casella. */
sealed interface PeopleEvent {
  val n: Long

  data class Request(override val n: Long, val request: IncomingRequest) : PeopleEvent
  data class Accepted(override val n: Long, val code: String) : PeopleEvent
  /**
   * Un messaggio aperto. Da M-44 porta l'**autore verificato** ([from]: la casella da cui la busta è arrivata e con cui
   * si è aperta, e nei gruppi anche la firma), il filo ([thread]) e l'id della busta ([messageId]): insieme sono
   * l'identità della busta ([envelope]), su cui M-21 costruisce il riferimento. Il `mid` è dentro [payload] (`id`).
   * Nei gruppi [payload] è il contenuto vero, già tolto dall'involucro firmato; è sempre di un tipo fissato
   * (`ChatTypes.PMX1_FIXED`): gli altri arrivano come [Unknown], o in silenzio.
   */
  data class Message(override val n: Long, val code: String, val thread: String, val payload: JsonObject, val messageId: String, val group: String? = null, val from: String = "") : PeopleEvent {
    val envelope: String get() = "$from|$thread|$messageId"
  }
  data class ChatKey(override val n: Long, val code: String, val epoch: Int) : PeopleEvent
  data class WordsReady(override val n: Long, val code: String) : PeopleEvent
  /** Le parole con [code] sono cambiate: [byThem] se ha rinnovato lui, altrimenti ho rinnovato io. */
  data class WordsChanged(override val n: Long, val code: String, val byThem: Boolean) : PeopleEvent
  data class SpaceKeys(override val n: Long, val space: String, val owner: String) : PeopleEvent
  data class FromMyDevices(override val n: Long, val payload: JsonObject) : PeopleEvent
  data class RubricaSynced(override val n: Long, val code: String) : PeopleEvent
  data class Detected(override val n: Long, val what: String) : PeopleEvent
  /** La busta chiede uno Store più nuovo (critica M2): la card «Aggiorna Pampa Store per vederlo». */
  data class TooNew(override val n: Long, val minStore: String) : PeopleEvent
  /**
   * F10.16 · M-44 · Un contenuto di un tipo che questo Store non conosce (anche riservato, arrivato prima del tempo),
   * senza `q`: per Mail una voce `unknown` visibile («Aggiorna per vedere questo messaggio»). Mai una notifica dello
   * Store per ogni busta. [from] è la casella verificata; [thread] il filo, vuoto per una CDXB.
   */
  data class Unknown(override val n: Long, val from: String, val thread: String, val group: String?, val type: String?) : PeopleEvent
  /** F10.16 · M-44 · La `copia` di un messaggio che ho mandato da un altro mio dispositivo: [to] è la casella o il gruppo. */
  data class MyCopy(override val n: Long, val to: String, val payload: JsonObject, val group: String?) : PeopleEvent
  /** F10.16 · M-44 · `letta-mia`: ho letto questi messaggi su un altro mio dispositivo. */
  data class MyRead(override val n: Long, val to: String, val refs: List<ChatTypes.ReadRef>) : PeopleEvent
  /** F10.16 · M-44 · In questo gruppo 3 buste o stati scartati in un giorno: qualcuno prova a scrivere a nome di altri. */
  data class GroupIntegrity(override val n: Long, val group: String) : PeopleEvent
}

/** Com'è andata la coda: quante buste sono partite, quante restano, e quelle che non arriveranno mai. */
data class FlushReport(val sent: Int, val kept: Int, val undeliverable: List<String>, val offline: Boolean)

/**
 * F8.126 (M-20) · L'esito di una consegna di una busta della Chat ([OutboxItem.mid]). Il gestore della Chat lo scrive nel
 * suo archivio **prima** che la busta lasci la coda in uscita (§ 3.1). [to] è la casella di chi riceve; [reason] e
 * [until] come nella voce `status` di Mail (§ 1.6): `daily_limit` (con [until]), `recipient_full`, `offline` per chi
 * aspetta; `gone`, `suspended`, `refused`, `expired` per chi non partirà più.
 */
data class ChatDeliveryOutcome(val mid: String, val to: String, val state: State, val reason: String? = null, val until: Long? = null) {
  enum class State { SENT, WAITING, FAILED }
}

/** F8.126 · Chi ascolta gli esiti delle consegne della Chat. Si chiama dentro la coda in uscita, prima del salvataggio. */
fun interface ChatDeliveryListener {
  fun onDeliveries(outcomes: List<ChatDeliveryOutcome>)
}

/**
 * F8.126b · **Il guardiano della coda in uscita della Chat**: lo Store lo mette in [PeopleClient.chatGuard] (il gestore
 * della Chat, con `attach`). Il cliente lo chiama da sé **prima del primo svuotamento** di ogni avvio, anche quando lo
 * sveglia WorkManager prima che Mail chiami qualcosa: rimette d'accordo l'archivio della Chat e la coda in uscita (§ 3.1)
 * e toglie le buste che non devono partire (provvisorie, o con l'esito già scritto). Finché non ridà `true` le buste
 * della Chat aspettano ([OutboxItem.forChat]: F8.126c, anche le spunte); le altre partono come sempre. F8.126c: il cliente
 * lo richiama anche dopo una scrittura dello stato che non è riuscita (la memoria torna al disco, e sul disco può
 * esserci una busta già data per partita).
 */
fun interface ChatOutboxGuard {
  suspend fun beforeFlush(people: PeopleClient): Boolean
}

/**
 * F8.126b · **Una fotografia ferma della rubrica**: i contatti, le richieste e i bloccati come erano all'ultimo
 * salvataggio. Si legge senza serrature, anche mentre un ritiro o lo svuotamento aspettano la rete: il gestore della
 * Chat la usa per la rubrica di Mail e per le conversazioni, senza mai vedere una mappa cambiata a metà.
 */
class PeopleSnapshot internal constructor(
  val contacts: Map<String, Contact>,
  val requests: Map<Long, IncomingRequest>,
  val blocked: Set<String>,
) {
  /** Il contatto accettato e non bloccato con la casella [mailbox]. */
  fun reachable(mailbox: String): Contact? = contacts.values.firstOrNull { it.accepted && it.card.mailbox == mailbox && mailbox !in blocked }
}

/** Le parole di una coppia, come le mostra la conversazione. */
data class WordsView(val words: List<String>, val gem: ByteArray, val verified: Boolean, val notice: ContactNotice?)

/**
 * Il QR di un gruppo, da proiettare in classe: 24 ore, 100 ingressi, un amministratore approva (F8.132: anche l'invito
 * di un contatto, con l'`invito-gruppo`, porta questi tre campi). [admin] è la scheda di chi invita: la sua radice
 * controlla il primo stato di chi entra (§ 3.8 punto 8).
 */
data class GroupInvite(val group: String, val token: String, val admin: PersonCard)

/**
 * Le persone sul telefono (`d\server-e-chiavi.md` § 4–5 e § 10; `progetto.md` § 3.6–3.10). È lo Store che lo usa: tiene
 * la persona, la rubrica e la casella, e parla col server con [api].
 *
 * - **Aggiungersi** col codice ([lookup], [request]), col QR ([newQr], [requestFromQr]) o di persona (`NearbyPairing`);
 *   accettare ([accept]), ignorare, bloccare in silenzio ([block]), togliere ([remove]).
 * - **Verificare a distanza** con le quattro parole ([words], [markWordsVerified]), con l'impegno contro il compleanno.
 * - **Scrivere**: [sendMessage] (PMX1 nella conversazione), [sendToMyDevices] («I tuoi dispositivi»), i gruppi.
 * - **Ricevere** col ritiro ([pickup]), che il campanello o il canale aperto fanno partire ([onBell]).
 * - **La coda in uscita** (critica M3): ogni busta si chiude e si firma **quando la prepari**, e aspetta in
 *   [PeopleState.outbox] finché la rete torna ([flush]); riprovarla non chiede chiavi, quindi va anche in tasca.
 * - **Il rinnovo** ([rotateWork]) dopo un «perso o rubato» o i sei mesi.
 *
 * Tutto è chiuso in classe consegna (Q7 A), tranne la radice, che serve solo a [rotateWork] e al nome nuovo.
 */
class PeopleClient(
  val persona: PersonaStore,
  private val stateStore: PeopleStateStore,
  private val api: PeopleApi,
  val config: PeopleConfig = PeopleConfig(),
  private val clock: () -> Long = System::currentTimeMillis,
  private val scheduler: OutboxScheduler = OutboxScheduler.None,
) {
  /**
   * La serratura dei lavori del cliente (ritiro, svuotamento, richieste, gruppi): uno alla volta, come sempre. Chi la
   * tiene può aspettare la rete.
   */
  private val mutex = Mutex()

  /**
   * F8.126b · **La serratura breve dello stato** ([PeopleState] e il suo file): ogni cambio dello stato e ogni
   * salvataggio la tengono, e dentro non si aspetta mai la rete (le chiamate al server stanno fuori). Così la coda della
   * Chat ([stageChat], [commitStaged], [chatOutbox]) e la [snapshot] non aspettano mai un ritiro o uno svuotamento
   * fermi su una rete lenta (§ 3.1). Non si chiama nessun ascoltatore tenendola.
   */
  private val local = Any()

  /** F8.126b · La fotografia della rubrica dall'ultimo salvataggio; `null` quando lo stato è cambiato. */
  @Volatile private var snap: PeopleSnapshot? = null

  /**
   * F8.126 (M-20) · Il gestore della Chat dello Store ([dev.antigravity.fluidengine.people.chat.PeopleChatMethods]): riceve
   * gli esiti delle buste che hanno un `mid`, prima che escano dalla coda in uscita. Lo collega lo Store.
   */
  @Volatile var chatDeliveries: ChatDeliveryListener? = null

  internal val chatAttachments = WeakHashMap<PeopleChatMethods, PeopleChatMethods.Attachment>()

  /**
   * F8.126b · Il guardiano della coda della Chat, chiamato prima del primo svuotamento di ogni avvio ([ChatOutboxGuard]).
   * Lo Store lo mette **quando crea il cliente**, prima di ogni svuotamento (anche in un processo svegliato da
   * WorkManager: `PeopleWorkHost.peopleClient`). Senza guardiano le buste della Chat non partono (F8.126c: nemmeno le
   * spunte): meglio ferme che mandate due volte. Mettendolo, il guardiano rigira al primo svuotamento dopo.
   *
   * F8.126c · Mettendolo **non** si chiede un giro a WorkManager, tranne quando uno svuotamento ha già trattenuto buste
   * della Chat perché il guardiano mancava: una richiesta sostituisce il lavoro in attesa (`REPLACE`), e annullerebbe
   * il lavoro appena partito che ha creato il cliente.
   */
  @Volatile var chatGuard: ChatOutboxGuard? = null
    set(value) {
      field = value
      chatReady = false
      if (value != null && heldChat) {
        heldChat = false
        scheduler.requestFlush(0)
      }
    }

  /** F8.126b · Il guardiano ha già rimesso d'accordo la Chat e la coda in questo avvio. */
  @Volatile private var chatReady = false

  /** F8.126c · Uno svuotamento ha trattenuto buste della Chat perché il guardiano mancava: mettendolo si riprova subito. */
  @Volatile private var heldChat = false

  /**
   * F8.132 · Passo 6 · Le caselle che il server ha detto chiuse (`gone`) nelle consegne, con l'ora: le prende
   * `PeopleGroups` ([takeGone]) per la regola dei due giorni diversi (§ 3.8 punto 4 bis). Solo in memoria: un riavvio le
   * perde, e la prova del giorno dopo le ritrova.
   */
  private val goneSeen = java.util.concurrent.ConcurrentHashMap<String, Long>()

  /**
   * F8.126b · Chi vuole sapere che la rubrica è cambiata (un contatto aggiunto, tolto o bloccato, una richiesta, una
   * verifica): il gestore della Chat manda a Mail l'avviso `people`, e Mail rilegge `chat.contacts`. Si chiama fuori
   * dalle serrature.
   */
  @Volatile var peopleChanged: (() -> Unit)? = null

  /** Lo stato di adesso (rubrica, richieste, posta). Per leggere; si cambia solo dai metodi del client. */
  val state: PeopleState get() = stateStore.load()

  fun identity(): PersonIdentity = requireNotNull(persona.identity()) { "la persona non c'è ancora: prima crea la persona" }

  /** F8.126b · Dalla fotografia ([snapshot]): si legge anche mentre il cliente aspetta la rete. */
  fun contact(code: String): Contact? = snapshot().contacts[code]

  /**
   * F8.126b · La fotografia ferma della rubrica ([PeopleSnapshot]): contatti, richieste e bloccati dell'ultimo
   * salvataggio. Non aspetta mai la rete; si rifà solo dopo un cambio.
   */
  fun snapshot(): PeopleSnapshot = snap ?: synchronized(local) {
    snap ?: state.let { st -> PeopleSnapshot(LinkedHashMap(st.contacts), LinkedHashMap(st.requests), LinkedHashSet(st.blocked)) }.also { snap = it }
  }

  /**
   * F8.126b · Lo stato si salva sempre qui, dentro la serratura breve: la fotografia di prima non vale più. F8.126c: se
   * la scrittura non riesce la memoria torna al disco ([PeopleStateStore.save]), dove può esserci una busta della Chat
   * già data per partita o una busta provvisoria già confermata in memoria: il guardiano rigira prima del prossimo
   * svuotamento.
   */
  private fun save(st: PeopleState) {
    try {
      stateStore.save(st)
    } catch (x: Throwable) {
      chatReady = false
      throw x
    } finally {
      snap = null
    }
  }

  /** F8.126b · Un lavoro sullo stato dentro la serratura breve. Dentro, niente rete. */
  private inline fun <T> local(block: (PeopleState) -> T): T = synchronized(local) { block(state) }

  /**
   * F8.126b · Una lettura dello stato da fuori (lo smistamento), dentro la serratura breve: senza salvare e senza
   * aspettare un ritiro o uno svuotamento. [block] non cambia lo stato e non chiama nessuno.
   */
  internal fun <T> view(block: (PeopleState) -> T): T = local(block)

  /**
   * F8.126c · Lo stato fermo mentre si scrive **altrove**: [block] gira dentro la serratura breve, così chi blocca un
   * contatto o sceglie «Non mostrare più» passa prima o dopo, mai a metà. Il gestore della Chat ricontrolla qui il blocco
   * e il silenzio e scrive la voce nel suo archivio. [block] non cambia lo stato, non aspetta la rete e non chiama il
   * cliente.
   */
  internal fun <T> holding(block: (PeopleState) -> T): T = local(block)

  /** F8.126b · La rubrica è cambiata: lo dice a chi ascolta ([peopleChanged]), fuori dalle serrature. */
  private fun changed() {
    peopleChanged?.invoke()
  }

  /** Il contatto è verificato **adesso**? Di persona sì sempre; a distanza solo con le parole delle chiavi di oggi. */
  fun isVerified(code: String): Boolean {
    val c = snapshot().contacts[code] ?: return false
    val v = c.verification ?: return false
    if (v.method != VerifyMethod.WORDS || !config.renewalDropsWordsVerification) return true
    return v.theirEpoch == c.card.work.epoch && v.myEpoch == identity().card.work.epoch
  }

  // --- La scheda ------------------------------------------------------------------------------------------------------

  /** Pubblica (o aggiorna) la scheda. La prima volta apre la casella. */
  suspend fun publish(findable: Boolean? = null) = api.putCard(identity().card, findable)

  /** La scheda di [code], controllata sul telefono: resta «da verificare» (critica S5). */
  suspend fun lookup(code: String, invite: String? = null): PersonCard = api.lookup(code, invite)

  // --- Richieste e accettazioni -----------------------------------------------------------------------------------

  /**
   * Manda una richiesta a [card]: la mia scheda, un saluto, il gettone per scrivermi, la chiave della conversazione e
   * l'**impegno** delle parole. Il contatto resta in attesa finché non accetta.
   */
  suspend fun request(card: PersonCard, greeting: String, via: ContactVia = ContactVia.CODE, invite: String? = null, qrProof: String? = null): Contact = mutex.withLock {
    require(greeting.codePointCount(0, greeting.length) <= PeoplePolicy.GREETING_MAX) { "il saluto va fino a ${PeoplePolicy.GREETING_MAX} caratteri" }
    val me = identity()
    require(card.code != me.code) { "non ci si aggiunge da soli" }
    val contact = local { st -> requestState(st, me, card, greeting, via, invite, qrProof) ?: return@withLock st.contacts.getValue(card.code) }
    flushLocked()
    contact
  }.also { changed() }

  /** La richiesta nello stato, dentro la serratura breve; `null` se il contatto c'era già (e resta com'è). */
  private fun requestState(st: PeopleState, me: PersonIdentity, card: PersonCard, greeting: String, via: ContactVia, invite: String?, qrProof: String?): Contact? {
    // R2 · Un codice già in rubrica non si sostituisce: con un'altra radice è una scheda falsa (critica S5), con la
    // stessa è lo stesso contatto, che resta com'è (conversazione, gettoni e verifica compresi).
    st.contacts[card.code]?.let { old ->
      if (!old.card.root.contentEquals(card.root)) throw PeopleDetected("radice cambiata: il codice è di un contatto che ho già")
      val kept = old.copy(card = fresherCard(old.card, card))
      if (kept != old) {
        st.contacts[card.code] = kept
        save(st)
      }
      return null
    }
    val myToken = newDeliveryToken(st)
    val chatKey = PampaCrypto.random(32)
    val nonce = PampaCrypto.random(PairCode.NONCE_BYTES)
    val contact = Contact(
      card = card,
      theirToken = null,
      myToken = myToken,
      chatId = PampaBase64.encode(PampaCrypto.random(16)),
      chatKeys = mapOf(1 to chatKey),
      chatEpoch = 1,
      via = via,
      verification = if (via == ContactVia.QR) Verification(VerifyMethod.QR, me.card.work.epoch, card.work.epoch, clock()) else null,
      words = WordsExchange(committer = true, myEpoch = me.card.work.epoch, theirEpoch = card.work.epoch, myNonce = nonce),
      addedAt = clock(),
      lastActivity = clock(),
    )
    val payload = buildJsonObject {
      put("t", "richiesta")
      put("greeting", greeting)
      put("token", myToken)
      put("chatId", contact.chatId)
      put("chatKey", PampaBase64.encode(chatKey))
      put("wordsCommit", PampaBase64.encode(PairCode.commit(nonce, me.card.root, me.card.work.enc, card.work.enc)))
      invite?.let { put("invite", it) }
      qrProof?.let { put("qrProof", it) }
    }
    st.contacts[card.code] = contact
    enqueue(st, OutEnvelope(card.mailbox, seal(me, card, payload), invite = invite), "richiesta a ${card.code}")
    queueRubricaSync(st, me, contact)
    save(st)
    return contact
  }

  /** Il mio QR personale: la scheda intera, un invito da 24 ore e un uso, e un segreto che resta qui. */
  suspend fun newQr(): PersonQr = mutex.withLock {
    val me = identity()
    val token = PeoplePrints.newToken()
    api.addPrint("invite.qr", PeoplePrints.invite(PampaBase64.decode(token)))
    val qr = PersonQr.create(me.card, token)
    local { st ->
      st.invites[token] = GivenInvite(token, "qr", qrSecret = qr.secret, expiresAt = clock() + PeoplePolicy.QR_TTL_MS)
      save(st)
    }
    qr
  }

  /**
   * Ho inquadrato il QR di qualcuno: la scheda è arrivata senza intermediari, quindi **verificata subito**. La richiesta
   * porta il suo invito e la prova di aver visto il QR, così anche lui sa che sono io (critica S5).
   */
  suspend fun requestFromQr(qr: PersonQr, greeting: String = ""): Contact =
    request(qr.card, greeting, ContactVia.QR, invite = qr.invite, qrProof = qr.proof(identity().card.raw))

  /** Accetta una richiesta: il mio gettone per lui, e il mio nonce delle parole. */
  suspend fun accept(req: IncomingRequest): Contact = mutex.withLock {
    val contact = local { st -> acceptState(st, req).also { save(st) } }
    flushLocked()
    contact
  }.also { changed() }

  /** L'accettazione nello stato, dentro la serratura breve; chi chiama salva e svuota la coda. */
  private fun acceptState(st: PeopleState, req: IncomingRequest): Contact {
    val me = identity()
    val old = st.contacts[req.card.code]
    if (old != null && !old.card.root.contentEquals(req.card.root)) throw PeopleDetected("radice cambiata: il codice è di un contatto che ho già")
    val myToken = newDeliveryToken(st)
    val mine = req.invite?.let { st.invites[it] }
    val qrOk = mine?.kind == "qr" && req.qrProof != null && mine.qrSecret != null && PersonQr(me.card, mine.token, mine.qrSecret).checkProof(req.card.raw, req.qrProof)
    val via = when {
      qrOk -> ContactVia.QR
      mine?.kind == "link" -> ContactVia.LINK
      mine?.kind == "group" -> ContactVia.GROUP
      else -> ContactVia.CODE
    }
    val nonce = responderNonce(me, req.wordsCommit, me.card.work.epoch, req.card.work.epoch)
    val contact = Contact(
      card = req.card,
      theirToken = req.token,
      myToken = myToken,
      chatId = req.chatId,
      chatKeys = mapOf(1 to req.chatKey),
      chatEpoch = 1,
      via = via,
      verification = if (qrOk) Verification(VerifyMethod.QR, me.card.work.epoch, req.card.work.epoch, clock()) else null,
      words = WordsExchange(committer = false, myEpoch = me.card.work.epoch, theirEpoch = req.card.work.epoch, myNonce = nonce, theirCommit = req.wordsCommit),
      // Accetto di nuovo chi c'era già (ha perso la sua rubrica): la conversazione riparte, il nome che gli ho dato resta.
      nickname = old?.nickname,
      addedAt = clock(),
      lastActivity = clock(),
    )
    st.contacts[req.card.code] = contact
    st.requests.remove(req.n)
    if (mine != null && mine.kind != "group") st.invites.remove(mine.token)
    val payload = buildJsonObject {
      put("t", "accetta")
      put("token", myToken)
      put("wordsNonce", PampaBase64.encode(nonce))
    }
    enqueue(st, OutEnvelope(req.card.mailbox, seal(me, req.card, payload), token = req.token), "accetto ${req.card.code}")
    queueRubricaSync(st, me, contact)
    return contact
  }

  /** Ignora una richiesta: sparisce e basta, chi l'ha mandata non lo sa. */
  suspend fun ignore(req: IncomingRequest) {
    mutex.withLock {
      local { st ->
        st.requests.remove(req.n)
        save(st)
      }
    }
    changed()
  }

  /**
   * Blocca: come togliere, più l'impronta della sua casella fra i bloccati. Lo scarto è silenzioso. Vale **subito** sul
   * telefono, anche senza rete (R2, regola R6): le sue buste si scartano qui, e le impronte partono con la coda.
   */
  suspend fun block(mailbox: String) {
    mutex.withLock {
      local { st -> blockState(st, mailbox) }
      flushLocked()
    }
    changed()
  }

  private fun blockState(st: PeopleState, mailbox: String) {
    val contact = st.contacts.values.firstOrNull { it.card.mailbox == mailbox }
    contact?.let { removeLocked(st, it) }
    st.requests.entries.removeIf { it.value.card.mailbox == mailbox }
    st.waitingMessages.removeAll { it.from == mailbox }
    st.undispatched.removeAll { event ->
      event is PeopleEvent.Message &&
        (event.from == mailbox || event.code == contact?.code || event.group?.let { st.groups[it]?.members?.get(event.code)?.mailbox } == mailbox)
    }
    st.pendingPrints += PrintOp(add = true, kind = "blocked", print = PeoplePrints.blocked(mailbox))
    st.blocked += mailbox
    save(st)
  }

  suspend fun unblock(mailbox: String) {
    mutex.withLock {
      local { st ->
        st.pendingPrints += PrintOp(add = false, kind = "blocked", print = PeoplePrints.blocked(mailbox))
        st.blocked -= mailbox
        save(st)
      }
      flushLocked()
    }
    changed()
  }

  /** Togli: la mia casella dimentica il gettone che gli avevo dato. Lui tiene quello che ha già. Vale subito (R2). */
  suspend fun remove(code: String) {
    mutex.withLock {
      local { st ->
        st.contacts[code]?.let { removeLocked(st, it) }
        save(st)
      }
      flushLocked()
    }
    changed()
  }

  private fun removeLocked(st: PeopleState, c: Contact) {
    val now = clock()
    st.pendingPrints += PrintOp(add = false, kind = "delivery", print = PeoplePrints.delivery(PampaBase64.decode(c.myToken)))
    st.contacts.remove(c.code)
    tombstone(st, c.code, now)
    queueSelf(st, identity(), buildJsonObject { put("t", "rubrica-via"); put("code", c.code); put("at", now) }, EnvelopePriority.NORMAL)
  }

  /** La lapide di [code] tolto all'ora [at] (R2); le lapidi oltre i 90 giorni se ne vanno. */
  private fun tombstone(st: PeopleState, code: String, at: Long) {
    st.removedContacts[code] = maxOf(st.removedContacts[code] ?: 0L, at)
    val horizon = clock() - PeopleState.TOMBSTONE_DAYS * DAY_MS
    st.removedContacts.entries.removeIf { it.value < horizon }
  }

  /** [c] è un contatto tolto dopo che era stato aggiunto? Allora una sua copia vecchia non torna (R2). */
  private fun buried(st: PeopleState, c: Contact): Boolean {
    val removedAt = st.removedContacts[c.code] ?: return false
    return removedAt >= c.addedAt
  }

  // --- Le quattro parole ------------------------------------------------------------------------------------------

  /** Le parole con [code], se lo scambio con l'impegno è finito; altrimenti `null` («le parole arrivano fra poco»). */
  fun words(code: String): WordsView? {
    val c = snapshot().contacts[code] ?: return null
    val w = c.words?.takeIf { it.ready } ?: return null
    val me = identity()
    val myWork = me.works[w.myEpoch] ?: return null
    if (w.theirEpoch != c.card.work.epoch) return null
    val key = PairCode.pairKey(myWork.enc, c.card.work.enc, me.card.root, c.card.root)
    val salt = if (w.committer) PairCode.salt(w.myNonce, w.theirNonce!!) else PairCode.salt(w.theirNonce!!, w.myNonce)
    return WordsView(PairCode.wordsText(key, salt), PairCode.gem(key, salt), isVerified(code), c.notice)
  }

  /** Le parole tornavano al telefono: [code] è verificato a distanza, per le chiavi di oggi. */
  suspend fun markWordsVerified(code: String) {
    mutex.withLock {
      local { st ->
        val c = st.contacts[code] ?: return@withLock
        val w = checkNotNull(c.words?.takeIf { it.ready }) { "le parole non sono ancora pronte" }
        val updated = c.copy(verification = Verification(VerifyMethod.WORDS, w.myEpoch, w.theirEpoch, clock()), notice = null)
        st.contacts[code] = updated
        queueRubricaSync(st, identity(), updated)
        save(st)
      }
    }
    changed()
  }

  /** L'utente ha visto l'avviso delle parole cambiate. */
  suspend fun dismissNotice(code: String) = mutex.withLock {
    local { st ->
      st.contacts[code]?.let { st.contacts[code] = it.copy(notice = null) }
      save(st)
    }
  }

  // --- Scrivere ---------------------------------------------------------------------------------------------------

  /**
   * Un messaggio (o una cosa condivisa) nella conversazione con [code]: una PMX1, chiusa adesso, in coda. Rende l'id
   * della busta; il `mid` è dentro il contenuto ([ChatTypes]).
   *
   * F10.16 · M-44 · Con [copyToMyDevices] parte anche la `copia` per gli altri miei dispositivi, con `to` = la casella
   * dell'altro (quando mandarla lo decide M-23). Ogni busta chiusa dell'invio, copia compresa, sta sotto
   * [ChatTypes.ENVELOPE_MAX_BYTES]: se una sola la supera, [dev.antigravity.fluidengine.people.crypto.ChatTooLarge]
   * e non parte niente.
   */
  suspend fun sendMessage(code: String, payload: JsonObject, priority: EnvelopePriority = EnvelopePriority.HIGH, copyToMyDevices: Boolean = false): String = mutex.withLock {
    val id = local { st ->
      val c = checkNotNull(st.contacts[code]?.takeIf { it.accepted }) { "$code non è (ancora) un contatto" }
      val me = identity()
      val data = Pmx1.seal(c.chatKeys.getValue(c.chatEpoch), c.chatEpoch, me.mailbox, c.card.mailbox, c.chatId, payload.toString().toByteArray())
      val copy = if (copyToMyDevices) selfEnvelope(st, me, copyOf(payload, c.card.mailbox, payload), EnvelopePriority.NORMAL) else null
      ChatTypes.checkWeight(listOfNotNull(data.size, copy?.second))
      st.contacts[code] = c.copy(lastActivity = clock())
      st.seenMessages += seenKey(me.mailbox, c.chatId, Pmx1.messageIdOf(data))
      enqueue(st, OutEnvelope(c.card.mailbox, PampaBase64.encode(data), token = c.theirToken, priority = priority), "messaggio a $code")
      copy?.let { enqueue(st, it.first, "copia ai miei dispositivi") }
      save(st)
      Pmx1.messageIdOf(data)
    }
    flushLocked()
    id
  }

  /** «I tuoi dispositivi» (scelta Q1): una CDXB a me stesso, che apre ogni mio dispositivo. Il server non tiene cronologie. */
  suspend fun sendToMyDevices(payload: JsonObject) = mutex.withLock {
    local { st ->
      queueSelf(st, identity(), JsonObject(payload + mapOf("t" to JsonPrimitive("dispositivi"))), EnvelopePriority.HIGH)
      save(st)
    }
    flushLocked()
  }

  // --- La coda della Chat (F8.126b) -------------------------------------------------------------------------------

  /**
   * F8.126 (M-20), F8.126b · Una busta della Chat per [code], **provvisoria** (§ 3.1, § 1.2): si chiude adesso, entra
   * nella coda in uscita col suo [mid] scritto accanto e si salva, ma **lo svuotamento non la vede** finché il gestore
   * della Chat non passa il punto d'uscita e non la conferma ([commitStaged]); se il lavoro si butta se ne va
   * ([dropStaged]). Non aspetta mai la rete: tiene solo la serratura breve. Una busta oltre
   * [ChatTypes.ENVELOPE_MAX_BYTES] lancia [dev.antigravity.fluidengine.people.crypto.ChatTooLarge] e non entra niente.
   * Senza [mid] (una `letta`) la busta non ha esiti per il gestore. Ridà l'id della busta nella coda in uscita.
   */
  fun stageChat(code: String, payload: JsonObject, mid: String?, priority: EnvelopePriority = EnvelopePriority.HIGH, read: Boolean = false): String = local { st ->
    val c = checkNotNull(st.contacts[code]?.takeIf { it.accepted }) { "$code non è (ancora) un contatto" }
    val me = identity()
    val data = Pmx1.seal(c.chatKeys.getValue(c.chatEpoch), c.chatEpoch, me.mailbox, c.card.mailbox, c.chatId, payload.toString().toByteArray())
    ChatTypes.checkWeight(listOf(data.size))
    st.contacts[code] = c.copy(lastActivity = clock())
    st.seenMessages += seenKey(me.mailbox, c.chatId, Pmx1.messageIdOf(data))
    val envelope = OutEnvelope(c.card.mailbox, PampaBase64.encode(data), token = c.theirToken, priority = priority)
    val label = if (read) READ_LABEL else if (mid != null) "messaggio della Chat" else "busta della Chat"
    val item = OutboxItem(PampaBase64.encode(PampaCrypto.random(9)), envelope, false, 0, 0, clock(), label, mid, staged = true, chat = true)
    st.outbox += item
    save(st)
    item.id
  }

  /**
   * F8.132 · Passo 5 · Un messaggio della Chat al gruppo [groupId], **provvisorio** come [stageChat]: l'involucro firmato
   * una volta sola, poi una PMX1 per ogni membro (io escluso) con la chiave dell'epoca di adesso e il suo gettone, ognuna
   * col [mid] accanto (gli esiti arrivano per destinatario). [to]: solo queste caselle (Riprova, per chi non l'ha avuto).
   * Una busta oltre il tetto non fa entrare niente. Ridà gli id delle buste nella coda in uscita (vuoto se non c'è
   * nessun altro nel gruppo).
   */
  fun stageGroupChat(groupId: String, payload: JsonObject, mid: String, to: Set<String>? = null): List<String> = local { st ->
    val me = identity()
    val g = checkNotNull(st.groups[groupId]) { "gruppo sconosciuto" }
    val mine = g.members.values.firstOrNull { it.mailbox == me.mailbox }
    val wrapper = GroupSigned.seal(g.id, me.mailbox, me.work, payload.toString(), carryKeys = (mine?.workEpoch ?: 0) < me.work.epoch)
    val plain = wrapper.toString().toByteArray()
    val key = g.keys.getValue(g.epoch)
    val sealed = g.members.values.filter { it.mailbox != me.mailbox && (to == null || it.mailbox in to) }
      .map { m -> m to Pmx1.seal(key, g.epoch, me.mailbox, m.mailbox, g.id, plain) }
    ChatTypes.checkWeight(sealed.map { it.second.size })
    val ids = sealed.map { (m, data) ->
      val item = OutboxItem(PampaBase64.encode(PampaCrypto.random(9)), OutEnvelope(m.mailbox, PampaBase64.encode(data), token = m.token), true, 0, 0, clock(), "$GROUP_LABEL${g.id}", mid, staged = true, chat = true)
      st.outbox += item
      item.id
    }
    save(st)
    ids
  }

  /** F8.132 · Passo 5 · Toglie dalla coda in uscita la busta di [mid] per [to] (un membro tolto: la consegna si annulla). */
  fun dropChatTo(mid: String, to: String): Int = local { st ->
    val gone = st.outbox.filter { it.mid == mid && it.envelope.to == to }
    if (gone.isNotEmpty()) {
      st.outbox.removeAll(gone.toSet())
      save(st)
    }
    gone.size
  }

  /**
   * F8.126b · Un contenuto della Chat per i miei altri dispositivi (`copia`, `letta-mia`: § 3.3), **provvisorio** come
   * [stageChat]: una CDXB a me stesso, a priorità normale. Ridà l'id della busta nella coda in uscita. [read]: è una
   * `letta-mia` (conta nel tetto di [trimReadEnvelopes]).
   */
  fun stageToMyDevices(payload: JsonObject, read: Boolean = false): String = toMyDevices(payload, read, staged = true)

  private fun toMyDevices(payload: JsonObject, read: Boolean, staged: Boolean): String = local { st ->
    require(ChatTypes.typeOf(payload) in ChatTypes.SELF_FIXED) { "ai miei dispositivi vanno solo copia e letta-mia" }
    val (envelope, size) = selfEnvelope(st, identity(), payload, EnvelopePriority.NORMAL)
    ChatTypes.checkWeight(listOf(size))
    // F8.126c · Le provvisorie sono del gestore della Chat: aspettano il guardiano come le altre buste della Chat.
    val item = OutboxItem(PampaBase64.encode(PampaCrypto.random(9)), envelope, false, 0, 0, clock(), if (read) READ_LABEL else "ai miei dispositivi", staged = staged, chat = staged)
    st.outbox += item
    save(st)
    item.id
  }

  /**
   * F8.126b · Le buste provvisorie [ids] diventano spedibili (il gestore ha passato il punto d'uscita e ha scritto il suo
   * archivio): da qui lo svuotamento le vede, e il primo tentativo parte fuori dalla chiamata
   * ([OutboxScheduler.requestFlush]).
   */
  fun commitStaged(ids: Collection<String>) {
    if (ids.isEmpty()) return
    local { st ->
      var changed = false
      for (i in st.outbox.indices) {
        val item = st.outbox[i]
        if (item.staged && item.id in ids) {
          st.outbox[i] = item.copy(staged = false)
          changed = true
        }
      }
      if (changed) save(st)
    }
    scheduler.requestFlush(0)
  }

  /** F8.126b · Toglie le buste **provvisorie** [ids] (un lavoro buttato prima del punto d'uscita). Quelle già confermate restano. */
  fun dropStaged(ids: Collection<String>): Int = local { st ->
    val gone = st.outbox.filter { it.staged && it.id in ids }
    if (gone.isNotEmpty()) {
      st.outbox.removeAll(gone.toSet())
      save(st)
    }
    gone.size
  }

  /** F8.126b · Gli id di tutte le buste provvisorie (la riconciliazione all'avvio le toglie: nessuna ha passato il punto d'uscita). */
  fun stagedChat(): Set<String> = local { st -> st.outbox.filter { it.staged }.mapTo(HashSet()) { it.id } }

  /**
   * Un contenuto della Chat per i miei altri dispositivi, **subito spedibile** (mai provvisorio: la riconciliazione non
   * lo tocca). Per gli altri miei dispositivi delle prove; il gestore della Chat passa dal punto d'uscita.
   */
  suspend fun queueToMyDevices(payload: JsonObject): String = toMyDevices(payload, read = false, staged = false).also { scheduler.requestFlush(0) }

  /** F8.126 · I `mid` della Chat che hanno buste **spedibili** nella coda in uscita (la riconciliazione all'avvio, § 3.1). */
  fun chatOutbox(): Set<String> = local { st -> st.outbox.filter { !it.staged }.mapNotNullTo(HashSet()) { it.mid } }

  /** F8.132b · Per ogni `mid` della Chat, le caselle che hanno ancora una busta **spedibile** in coda (gli invii di gruppo). */
  fun chatOutboxTo(): Map<String, Set<String>> = local { st -> outboxTo(st) }

  private fun outboxTo(st: PeopleState): Map<String, Set<String>> {
    val out = HashMap<String, MutableSet<String>>()
    for (it in st.outbox) if (!it.staged) it.mid?.let { mid -> out.getOrPut(mid) { HashSet() } += it.envelope.to }
    return out
  }

  /**
   * F8.132e · Sol C3, Neon § 3 · [chatOutboxTo] e gli id delle buste di gruppo date per perse ([lostGroup]) nella stessa
   * fotografia: la riconciliazione chiude queste ultime e poi le toglie ([dropLostGroup]).
   */
  fun chatOutboxAndLost(): Pair<Map<String, Set<String>>, Set<String>> = local { st -> outboxTo(st) to lostGroup.mapTo(HashSet()) { it.id } }

  /** F8.132e · Toglie da [lostGroup] solo le voci [ids] (già chiuse dalla riconciliazione); quelle entrate dopo restano. */
  fun dropLostGroup(ids: Set<String>) {
    if (ids.isNotEmpty()) local { lostGroup.removeAll { it.id in ids } }
  }

  /** F8.132e · Una busta della Chat di [mid] per [to] è nella coda in uscita (anche provvisoria). */
  fun hasQueuedChat(mid: String, to: String): Boolean = local { st -> st.outbox.any { it.mid == mid && it.envelope.to == to } }

  /** F8.126 · Toglie dalla coda in uscita le buste di [mid] non ancora partite (spedibili o provvisorie). */
  fun dropChat(mid: String): Int = local { st ->
    val gone = st.outbox.filter { it.mid == mid }
    if (gone.isNotEmpty()) {
      st.outbox.removeAll(gone.toSet())
      save(st)
    }
    gone.size
  }

  /**
   * F8.126b · Le buste delle letture (`letta` all'altro, `letta-mia` ai miei dispositivi) ancora in coda: oltre
   * [keep] si tolgono le più vecchie (senza rete si accumulerebbero; una `letta` più nuova dice comunque l'ultima).
   */
  fun trimReadEnvelopes(keep: Int): Int = local { st ->
    val reads = st.outbox.filter { it.label == READ_LABEL }
    val drop = reads.take((reads.size - keep).coerceAtLeast(0))
    if (drop.isNotEmpty()) {
      st.outbox.removeAll(drop.toSet())
      save(st)
    }
    drop.size
  }

  // --- La coda in uscita ------------------------------------------------------------------------------------------

  /**
   * Riprova le buste in coda. Senza rete o con l'accesso da rinnovare, le buste aspettano. Un rifiuto definitivo le toglie.
   *
   * F8.132b · Le PMX1 dei gruppi **non partono da qui**: le manda solo [flushGroups], dopo che `PeopleGroups` ha riletto
   * la fila del loro gruppo (§ 3.8 punto 7). Gli avvisi `CDXB` dei gruppi e le conversazioni a due partono come sempre.
   * F8.132c · Sol B1: le PMX1 dei gruppi si riconoscono dalla busta in coda ([isGroupPmx1]), non da un motore già
   * collegato: dopo un riavvio, finché `PeopleGroups` non c'è (il lavoro in sottofondo senza motore), restano in coda.
   */
  suspend fun flush(): FlushReport = mutex.withLock { flushLocked() }

  /**
   * F8.132b · Lo svuotamento di `PeopleGroups.flush`: come [flush], e in più le PMX1 dei gruppi [ready], appena riletti e
   * in regola. Quelle degli altri gruppi restano in coda. F8.132d · Sol C2: il permesso si richiede subito prima della
   * consegna delle PMX1 (senza sospensioni in mezzo): un segnale arrivato dopo il calcolo di [ready] (lo `st` di un
   * compagno, che il motore registra senza la serratura del gruppo) tiene la busta in coda. F8.132e · Sol D1:
   * [allowGroups] riceve tutti i gruppi del lotto e ridà quelli che possono partire, in una sola lettura.
   */
  internal suspend fun flushGroups(ready: Set<String>, allowGroups: (Set<String>) -> Set<String> = { it }): FlushReport = mutex.withLock { flushLocked(ready, allowGroups) }

  /**
   * F8.132c · Sol B1: una PMX1 di un gruppo in coda, dal suo segno (`group` con l'etichetta del gruppo) o dai byte della
   * busta. Parte solo da [flushGroups], col motore che ha appena riletto la fila; mai da [flush].
   */
  private fun isGroupPmx1(item: OutboxItem): Boolean {
    if (!item.group) return false
    if (item.label.startsWith(GROUP_LABEL)) return true
    return runCatching { Pmx1.isPmx1(PampaBase64.decode(item.envelope.data)) }.getOrDefault(false)
  }

  /**
   * F8.132c · Sol B3, Neon R3: le buste di gruppo uscite dalla coda perché la base buttata della via (B) non le lascia
   * richiudere ([resealQueued]). Il prossimo svuotamento dà al gestore della Chat `failed` con `lost` (Mail può fare
   * Riprova); se il processo cade prima, lo trova la riconciliazione all'avvio. Dentro la serratura breve.
   */
  private val lostGroup = ArrayList<OutboxItem>()

  /**
   * F8.132b · Lo svuotamento del motore dei gruppi (`PeopleGroups.flush`, che rilegge e poi manda): lo usa [groupMessage]
   * con `flush` acceso. Si chiama fuori dalla serratura breve e senza serrature dei gruppi prese.
   */
  @Volatile internal var groupFlush: (suspend () -> Unit)? = null

  /**
   * F8.132b · Chiamato dopo [rotateWork], fuori dalle serrature del cliente: lo mette `PeopleGroups` per mandare
   * `chiavi-membro` (§ 3.8 punto 18). Un errore qui non disfa il rinnovo: il motore riprova al suo giro.
   */
  @Volatile internal var workRotated: (suspend () -> Unit)? = null

  /**
   * F8.126b · Le chiamate al server stanno **fuori** dalla serratura breve: lo stato si legge e si cambia dentro, a pezzi
   * (le buste da mandare, poi ogni esito). Le buste provvisorie della Chat non si vedono; le altre buste della Chat
   * ([OutboxItem.forChat]) aspettano finché il guardiano ([chatGuard]) non ha rimesso d'accordo la Chat e la coda.
   *
   * F8.126c · Uno svuotamento che esce a metà (un errore, una chiamata interrotta) scrive subito quello che la memoria
   * sa dalla rete: così un ritiro, che rilegge il disco, non fa tornare buste già partite. Se nemmeno questa scrittura
   * riesce, la memoria torna al disco e il guardiano rigira prima del prossimo svuotamento ([save]).
   */
  private suspend fun flushLocked(ready: Set<String>? = null, allowGroups: (Set<String>) -> Set<String> = { it }): FlushReport = try {
    flushOnce(ready, allowGroups)
  } catch (t: Throwable) {
    runCatching { local { save(it) } }
    throw t
  }

  private suspend fun flushOnce(ready: Set<String>? = null, allowGroups: (Set<String>) -> Set<String> = { it }): FlushReport {
    // F8.132e · Neon § 5: i gruppi fermati dal permesso subito prima della consegna; aspettano come quelli non pronti.
    val stoppedGroups = HashSet<String>()
    // F8.132b · Le PMX1 dei gruppi che il motore non ha appena riletto restano in coda (§ 3.8 punto 7). F8.132c · Sol B1:
    // sempre, anche senza motore collegato.
    fun heldGroup(it: OutboxItem): Boolean = isGroupPmx1(it) && it.label.removePrefix(GROUP_LABEL).let { g -> ready == null || g !in ready || g in stoppedGroups }
    val guard = chatGuard
    if (guard != null && !chatReady) {
      chatReady = try {
        guard.beforeFlush(this)
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        false
      }
    }
    // Senza guardiano, o finché non ha detto sì, le buste della Chat restano ferme (§ 3.1); F8.126c: anche le spunte.
    val holdChat = !chatReady
    // F8.126c · Trattenute perché il guardiano manca: chi lo mette chiede subito un giro (il setter di [chatGuard]).
    if (holdChat && guard == null && local { s -> s.outbox.any { !it.staged && it.forChat } }) heldChat = true
    val now = clock()
    var sent = 0
    val undeliverable = ArrayList<String>()
    // Le buste da mandare si scelgono dopo le scadute (sotto): una busta già data per `expired` non riparte.
    var due: List<OutboxItem> = emptyList()

    fun deferFlush(retryAfterSeconds: Long?): FlushReport {
      local { save(it) }
      scheduler.requestFlush(retryAfterSeconds?.times(1000) ?: RETRY_BASE_MS)
      return FlushReport(sent, local { it.outbox.size }, undeliverable, offline = false)
    }

    // Le buste di gruppo partono con le consegne a pezzi; le altre casella per casella, al massimo 45 per chiamata.
    try {
      // F8.126 · Una consegna della Chat che aspetta da 7 giorni fallisce (`expired`) ed esce dalla coda (§ 1.6): l'esito
      // va al gestore prima che la busta esca.
      val expired = if (holdChat) emptyList() else local { s -> s.outbox.filter { !it.staged && it.mid != null && now - it.createdAt >= CHAT_EXPIRY_MS } }
      if (expired.isNotEmpty()) {
        reportChat(expired, ChatDeliveryOutcome.State.FAILED, "expired")
        local { s ->
          s.outbox.removeAll(expired.toSet())
          save(s)
        }
      }
      // F8.132c · Sol B3, Neon R3: le buste di gruppo tolte perché non si richiudevano sulla catena controllata. F8.132d ·
      // Sol C3: non quelle che Riprova ha già rimesso in coda per lo stesso messaggio e lo stesso destinatario (la
      // riconciliazione le aveva già date per perse): l'esito è del tentativo nuovo.
      val lost = if (holdChat) emptyList() else local { s ->
        val left = lostGroup.filter { x -> s.outbox.none { it.mid == x.mid && it.envelope.to == x.envelope.to } }
        lostGroup.clear()
        left
      }
      if (lost.isNotEmpty()) {
        try {
          reportChat(lost, ChatDeliveryOutcome.State.FAILED, "lost")
        } catch (x: IOException) {
          local { lostGroup.addAll(0, lost) }
          throw x
        }
      }
      due = local { s -> s.outbox.filter { !it.staged && it.notBefore <= now && !(holdChat && it.forChat) && !heldGroup(it) } }
      // R2 · Prima le impronte della mia casella, nell'ordine: un gettone nuovo c'è già quando l'altro lo usa, e un
      // blocco fatto senza rete arriva al server. Se una non passa per ora, le buste aspettano con lei.
      while (true) {
        val op = local { it.pendingPrints.firstOrNull() } ?: break
        try {
          if (op.add) api.addPrint(op.kind, op.print) else api.removePrint(op.print)
        } catch (e: PeopleServerException) {
          if (e.retryable || e.status in 401..403) return deferFlush(e.retryAfterSeconds)
          // Un rifiuto definitivo (una richiesta sbagliata): riprovarla non cambia niente.
        }
        local { s ->
          s.pendingPrints.remove(op)
          save(s)
        }
      }
      for (planned in due.filter { it.group }.chunked(PeoplePolicy.GROUP_PER_CALL)) {
        // F8.132d · Sol C2: il permesso del gruppo si guarda adesso, subito prima della consegna, non solo quando il
        // motore ha calcolato [ready]: le PMX1 di un gruppo fermato nel frattempo restano in coda.
        // F8.132e · Sol D1: tutti i gruppi del lotto in una sola lettura dell'archivio.
        val asked = planned.filter(::isGroupPmx1).mapTo(HashSet()) { it.label.removePrefix(GROUP_LABEL) }
        val allowed = if (asked.isEmpty()) emptySet() else allowGroups(asked)
        stoppedGroups += asked - allowed
        val chunk = planned.filter { !isGroupPmx1(it) || it.label.removePrefix(GROUP_LABEL) in allowed }
        if (chunk.isEmpty()) continue
        val results = try {
          api.sendMany(chunk.map { it.envelope })
        } catch (e: PeopleServerException) {
          if (e.waitsForRenewedAccess()) return deferFlush(e.retryAfterSeconds)
          if (e.retryable) {
            // F8.132 · Passo 5 · Gli esiti della Chat per destinatario anche nei gruppi. F8.132b · Con `until` per il
            // tetto del giorno, come nelle conversazioni a due.
            val limited = e.code == "rate_limited"
            reportChat(chunk, ChatDeliveryOutcome.State.WAITING, if (limited) "daily_limit" else "offline", if (limited) e.retryAfterSeconds?.let { now + it * 1000 } else null)
            local { s -> postpone(s, chunk, e, now) }
            continue
          }
          reportChat(chunk, ChatDeliveryOutcome.State.FAILED, "refused")
          chunk.forEach { undeliverable += it.label }
          local { s -> s.outbox.removeAll(chunk.toSet()) }
          continue
        }
        // F8.132 · Passo 5 · Gli esiti della Chat per destinatario, prima che le buste escano dalla coda.
        val byResult = chunk.zip(results).groupBy({ it.second }, { it.first })
        for ((r, items) in byResult) when (r) {
          "accepted" -> reportChat(items, ChatDeliveryOutcome.State.SENT)
          "gone", "not_found" -> reportChat(items, ChatDeliveryOutcome.State.FAILED, "gone")
          "mailbox_full" -> reportChat(items, ChatDeliveryOutcome.State.WAITING, "recipient_full")
          else -> reportChat(items, ChatDeliveryOutcome.State.WAITING, "offline")
        }
        local { s ->
          chunk.zip(results).forEach { (item, r) ->
            when (r) {
              "accepted" -> { s.outbox.remove(item); sent++ }
              "gone", "not_found" -> {
                s.outbox.remove(item)
                undeliverable += item.label
                if (r == "gone") goneSeen[item.envelope.to] = now
              }
              else -> postpone(s, listOf(item), null, now)
            }
          }
          // R2 · Salvato dopo ogni chiamata: un lavoro fermato a metà (WorkManager, una schermata chiusa) non rimanda doppioni.
          save(s)
        }
      }
      for ((to, items) in due.filter { !it.group }.groupBy { it.envelope.to }) {
        var rest = items
        while (rest.isNotEmpty()) {
          // Una richiesta (niente gettone, non a me stesso) viaggia da sola.
          val batch = if (isRequest(rest.first())) rest.take(1) else rest.takeWhile { !isRequest(it) }.take(PeoplePolicy.PER_CALL)
          try {
            api.send(to, batch.map { it.envelope })
            reportChat(batch, ChatDeliveryOutcome.State.SENT)
            local { s ->
              s.outbox.removeAll(batch.toSet())
              sent += batch.size
              save(s)
            }
          } catch (e: PeopleServerException) {
            val ok = (e.accepted ?: 0).coerceIn(0, batch.size)
            reportChat(batch.take(ok), ChatDeliveryOutcome.State.SENT)
            local { s -> s.outbox.removeAll(batch.take(ok).toSet()) }
            sent += ok
            if (e.waitsForRenewedAccess()) return deferFlush(e.retryAfterSeconds)
            if (e.retryable) {
              val waiting = when (e.code) {
                "rate_limited" -> "daily_limit"
                "mailbox_full" -> "recipient_full"
                else -> "offline"
              }
              val until = if (waiting == "daily_limit") e.retryAfterSeconds?.let { now + it * 1000 } else null
              reportChat(rest.drop(ok), ChatDeliveryOutcome.State.WAITING, waiting, until)
              local { s -> postpone(s, rest.drop(ok), e, now) }
              break
            }
            if (e.code == "gone") goneSeen[to] = now
            val failed = when (e.code) {
              "gone", "not_found" -> "gone"
              "suspended" -> "suspended"
              else -> "refused"
            }
            reportChat(batch.drop(ok), ChatDeliveryOutcome.State.FAILED, failed)
            undeliverable += batch.drop(ok).map { it.label }
            local { s -> s.outbox.removeAll(batch.drop(ok).toSet()) }
          }
          rest = rest.drop(batch.size)
        }
      }
    } catch (x: IOException) {
      // F8.126 · Senza rete le buste della Chat aspettano: Mail lo sa (`waiting`, `offline`). F8.126b: un esito che il
      // gestore non ha potuto scrivere fa fermare la coda allo stesso modo, con la busta ancora al suo posto (chi la
      // riceve due volte la riconosce dal suo id).
      if (x !is ChatOutcomeNotSaved) runCatching { reportChat(local { s -> s.outbox.filter { it in due && !heldGroup(it) } }, ChatDeliveryOutcome.State.WAITING, "offline") }
      local { save(it) }
      scheduler.requestFlush(RETRY_OFFLINE_MS)
      return FlushReport(sent, local { it.outbox.size }, undeliverable, offline = true)
    }
    // F8.126c · Il giro dopo si chiede **una volta**, fuori dalla serratura breve: all'ora della prima busta che può
    // partire. Le buste della Chat trattenute non contano: senza guardiano aspettano che lo Store lo metta (niente giri
    // ogni secondo); col guardiano non ancora pronto (il telefono bloccato) si riprova al più tardi fra [RETRY_OFFLINE_MS].
    val (report, next, held) = local { s ->
      save(s)
      val waiting = s.outbox.filter { !it.staged }
      // F8.132b · Le PMX1 dei gruppi trattenute: il giro dopo (WorkManager passa dal motore dei gruppi) al più tardi fra
      // [RETRY_OFFLINE_MS], senza giri ogni secondo.
      val heldNext = if (waiting.any { heldGroup(it) }) now + RETRY_OFFLINE_MS else null
      Triple(
        FlushReport(sent, s.outbox.size, undeliverable, offline = false),
        listOfNotNull(waiting.filter { !(holdChat && it.forChat) && !heldGroup(it) }.minOfOrNull { it.notBefore }, heldNext).minOrNull(),
        holdChat && waiting.any { it.forChat },
      )
    }
    val retry = next?.let { (it - now).coerceAtLeast(1_000) }
    val delay = if (held && guard != null) minOf(retry ?: RETRY_OFFLINE_MS, RETRY_OFFLINE_MS) else retry
    delay?.let { scheduler.requestFlush(it) }
    return report
  }

  /**
   * F8.126 · Gli esiti delle buste della Chat fra [items], al gestore della Chat, prima che la coda cambi sul disco.
   * F8.126b: se il gestore non riesce a scriverli, [ChatOutcomeNotSaved] ferma lo svuotamento prima che le buste escano.
   */
  private fun reportChat(items: List<OutboxItem>, state: ChatDeliveryOutcome.State, reason: String? = null, until: Long? = null) {
    val listener = chatDeliveries ?: return
    val outcomes = items.mapNotNull { i -> i.mid?.let { ChatDeliveryOutcome(it, i.envelope.to, state, reason, until) } }
    if (outcomes.isEmpty()) return
    try {
      listener.onDeliveries(outcomes)
    } catch (c: CancellationException) {
      throw c
    } catch (x: Exception) {
      throw ChatOutcomeNotSaved(x)
    }
  }

  /** F8.126b · Il gestore della Chat non ha scritto un esito: la coda si ferma come senza rete e riprova più tardi. */
  private class ChatOutcomeNotSaved(cause: Exception) : IOException("esito della Chat non scritto", cause)

  private fun PeopleServerException.waitsForRenewedAccess(): Boolean =
    (status == 401 || status == 403) && code != "suspended" && code != "app_disconnected"

  private fun isRequest(item: OutboxItem): Boolean =
    item.envelope.token == null && item.envelope.to != (persona.identity()?.mailbox ?: "") && !item.group

  private fun postpone(st: PeopleState, items: List<OutboxItem>, e: PeopleServerException?, now: Long) {
    for (item in items) {
      val i = st.outbox.indexOf(item)
      if (i < 0) continue
      val wait = e?.retryAfterSeconds?.times(1000) ?: (RETRY_BASE_MS shl item.attempts.coerceAtMost(6))
      st.outbox[i] = item.copy(attempts = item.attempts + 1, notBefore = now + wait)
    }
  }

  private fun enqueue(st: PeopleState, envelope: OutEnvelope, label: String, group: Boolean = false) {
    st.outbox += OutboxItem(PampaBase64.encode(PampaCrypto.random(9)), envelope, group, 0, 0, clock(), label)
  }

  // --- Ricevere ---------------------------------------------------------------------------------------------------

  /** Il campanello (o il canale aperto) ha suonato: ritira, apre, e riprova la coda. */
  suspend fun onBell(): List<PeopleEvent> = pickup()

  /**
   * Il ritiro di questo dispositivo: prende tutto dopo il suo punto, lo apre e lo controlla, poi conferma fin dove è
   * arrivato, così la casella può cancellare ciò che tutti i dispositivi hanno preso. Ogni cosa che non torna è un
   * [PeopleEvent.Detected]: il telefono non la usa.
   *
   * Le consegne per le app (le cose condivise, «I tuoi dispositivi», le richieste) restano anche in
   * [PeopleState.undispatched], salvate con il cursore: se il ritiro cade a metà, `PeopleDispatcher` le smista al giro
   * dopo (R1).
   */
  suspend fun pickup(): List<PeopleEvent> = mutex.withLock {
    val events = ArrayList<PeopleEvent>()
    // F8.126b · Lo stato si cambia dentro la serratura breve, una pagina alla volta; le chiamate al server stanno fuori.
    val st = synchronized(local) {
      val st = stateStore.reload()
      snap = null
      // R2 · Le PMX1 rimaste ad aspettare la chiave: un altro mio dispositivo (o una copia) può averla portata.
      retryWaiting(st).let { events += it; it.filterTo(st.undispatched) { e -> e.forApps } }
      // M-44 · Le buste per uno Store più nuovo, rimaste chiuse: se lo Store si è aggiornato, si aprono adesso.
      retryTooNew(st).let { events += it; it.filterTo(st.undispatched) { e -> e.forApps } }
      st
    }
    var guard = 0
    while (guard++ < MAX_PAGES) {
      val page = api.pickup(local { st.cursor })
      local {
        for (e in page.envelopes) {
          val opened = openEnvelope(st, e) + retryWaiting(st)
          events += opened
          opened.filterTo(st.undispatched) { it.forApps }
        }
        st.cursor = maxOf(st.cursor, page.last)
        save(st)
      }
      if (!page.more) break
    }
    runCatching { api.pickup(local { st.cursor }, limit = 1) }
    local { save(st) }
    // Le risposte nate dal ritiro (la rivelazione delle parole, i nonce dopo un rinnovo, un'accettazione) partono subito.
    flushLocked()
    events
  }.also { events -> if (events.any { it.changesPeople }) changed() }

  /** F8.126b · Un evento del ritiro che cambia la rubrica di Mail (contatti, richieste, verifiche). */
  private val PeopleEvent.changesPeople: Boolean
    get() = this is PeopleEvent.Request || this is PeopleEvent.Accepted || this is PeopleEvent.WordsChanged ||
      this is PeopleEvent.WordsReady || this is PeopleEvent.RubricaSynced

  private fun openEnvelope(st: PeopleState, e: PickedEnvelope): List<PeopleEvent> {
    if (e.from in st.blocked) return emptyList()
    if (newer(e.minStore, config.storeVersion)) return holdTooNew(st, e)
    val bytes = runCatching { PampaBase64.decode(e.data) }.getOrNull() ?: return listOf(PeopleEvent.Detected(e.n, "busta illeggibile"))
    return try {
      when {
        Pmx1.isPmx1(bytes) -> onPmx1(st, e, bytes)
        Cdxb.isCdxb(bytes) -> {
          val me = identity()
          val known = st.contacts.values.firstOrNull { it.card.mailbox == e.from }?.card?.root
            ?: st.groups.values.flatMap { it.members.values }.firstOrNull { it.mailbox == e.from }?.root?.let(PampaBase64::decode)
            ?: if (e.from == me.mailbox) me.card.root else null
          val opened = Cdxb.open(me.mailbox, me.works, e.from, bytes, known)
          onCdxb(st, e, opened)
        }
        else -> listOf(PeopleEvent.Detected(e.n, "busta sconosciuta"))
      }
    } catch (d: PeopleDetected) {
      listOf(PeopleEvent.Detected(e.n, d.what))
    } catch (c: CancellationException) {
      throw c
    } catch (l: PersonLockedException) {
      throw l
    } catch (io: IOException) {
      throw io
    } catch (s: PeopleServerException) {
      // Di passaggio (rete, tetti, accesso da rinnovare): la pagina si riprende al giro dopo, senza perdere niente.
      if (s.retryable || s.status in 401..403) throw s
      listOf(PeopleEvent.Detected(e.n, "busta che il server non lascia applicare (${s.code})"))
    } catch (x: Exception) {
      // R2 · Una busta con dentro un campo storto (un base64 rotto, un numero che non è un numero, un tipo sbagliato):
      // è di quella busta sola. Il cursore la passa e la casella non si ferma; chiunque può mandarne una.
      listOf(PeopleEvent.Detected(e.n, "busta malformata"))
    }
  }

  private fun onPmx1(st: PeopleState, e: PickedEnvelope, data: ByteArray): List<PeopleEvent> {
    when (val r = openPmx1(st, e.n, e.from, data)) {
      is Pmx1Result.Done -> return r.events
      Pmx1Result.Wait -> {
        hold(st, e.n, e.from, data)
        return emptyList()
      }
      Pmx1Result.NotOpened -> Unit
    }
    // R2 · Di un contatto (o di un membro di un gruppo) ma di un'epoca che non ho ancora: la chiave è in ritardo. La busta
    // resta qui, cifrata, e si riapre quando arriva la chiave.
    val epoch = Pmx1.epochOf(data)
    val groupsWaiting = st.groups.values.filter { g -> epoch > g.epoch && epoch !in g.keys && g.members.values.any { it.mailbox == e.from } }
    // F8.132 · Una busta di gruppo chiusa con un'epoca che non conosco: `PeopleGroups` legge la fila (§ 3.8 punto 7).
    for (g in groupsWaiting) {
      groupNote(st, "epoca|${g.id}|${e.from}|${e.n}", e.n, e.from, null, buildJsonObject { put("t", GROUP_EPOCH_NOTE); put("group", g.id); put("epoch", epoch) }, e.at)
    }
    val waits = st.contacts.values.any { it.card.mailbox == e.from && epoch > it.chatEpoch && epoch !in it.chatKeys } || groupsWaiting.isNotEmpty()
    if (waits) {
      hold(st, e.n, e.from, data)
      return emptyList()
    }
    throw PeopleDetected("messaggio che non si apre (spostato, cambiato o di un'epoca che non ho)")
  }

  /** Una PMX1 che aspetta, cifrata: la sua chiave (R2) o le chiavi di lavoro di chi l'ha firmata (M-44). */
  private fun hold(st: PeopleState, n: Long, from: String, data: ByteArray) {
    if (st.waitingMessages.none { it.n == n && it.from == from }) {
      st.waitingMessages += WaitingMessage(n, from, PampaBase64.encode(data), clock())
      trimWaiting(st)
    }
  }

  /** Com'è andata l'apertura di una PMX1 con le chiavi di adesso. */
  private sealed interface Pmx1Result {
    /** Aperta (o scartata, o già presa): gli eventi, anche nessuno. La busta non aspetta più. */
    class Done(val events: List<PeopleEvent>) : Pmx1Result
    /** M-44 · Firmata con un'epoca di lavoro più nuova di quelle che conosco, senza `k` buono: aspetta le chiavi. */
    object Wait : Pmx1Result
    /** Non si apre con nessuna chiave che ho. */
    object NotOpened : Pmx1Result
  }

  /**
   * Apre una PMX1 con le chiavi di oggi. Nelle chat a due il contenuto è com'è; nei gruppi (M-44, § 2.4) è dentro
   * l'involucro firmato, controllato **prima** di dare qualunque cosa: senza firma, firmato da un'altra casella o con
   * una firma che non torna si scarta (e conta per `integrity`). Il filtro delle buste è per mittente e filo, e segna
   * una busta solo quando è presa davvero: una busta falsa con l'id di una vera non la fa sparire.
   */
  private fun openPmx1(st: PeopleState, n: Long, from: String, data: ByteArray): Pmx1Result {
    val me = identity()
    val id = Pmx1.messageIdOf(data)
    for (c in st.contacts.values.filter { it.card.mailbox == from }) {
      val plain = Pmx1.open(c.chatKeys, from, me.mailbox, c.chatId, data) ?: continue
      if (seen(st, from, c.chatId, id)) return Pmx1Result.Done(emptyList())
      val content = json(plain)
      val events = chatEvents(n, from, c.chatId, null, c.code, content, id)
      // F8.132 · L'invito a un gruppo da un contatto va anche a `PeopleGroups`; la voce per la Chat resta quella di oggi.
      if (ChatTypes.typeOf(content) == GroupMessages.INVITO_GRUPPO) groupNote(st, "$from|$n|invito", n, from, c.card, content, clock())
      st.seenMessages += seenKey(from, c.chatId, id)
      st.contacts[c.code] = c.copy(lastActivity = clock())
      return Pmx1Result.Done(events)
    }
    for (g in st.groups.values) {
      val m = g.members.values.firstOrNull { it.mailbox == from } ?: continue
      val plain = Pmx1.open(g.keys, from, me.mailbox, g.id, data) ?: continue
      if (seen(st, from, g.id, id)) return Pmx1Result.Done(emptyList())
      val outer = runCatching { Json.parseToJsonElement(plain.decodeToString()) as JsonObject }.getOrNull()
        ?: return Pmx1Result.Done(discard(st, g.id, n, "messaggio di gruppo illeggibile"))
      val signed = try {
        GroupSigned.parse(outer)
      } catch (d: PeopleDetected) {
        return Pmx1Result.Done(discard(st, g.id, n, d.what))
      }
      if (signed.writer != from) return Pmx1Result.Done(discard(st, g.id, n, "messaggio di gruppo firmato da un'altra casella"))
      val keys = when (val k = writerKeys(st, m, signed, Pmx1.epochOf(data))) {
        is WriterKeys.Use -> k
        WriterKeys.Wait -> return Pmx1Result.Wait
        is WriterKeys.Bad -> return Pmx1Result.Done(discard(st, g.id, n, k.what))
      }
      if (!GroupSigned.signedBy(signed, g.id, keys.sign)) return Pmx1Result.Done(discard(st, g.id, n, "firma del messaggio di gruppo"))
      keys.update?.let { updateMemberKeys(st, g.id, m, it) }
      st.seenMessages += seenKey(from, g.id, id)
      val content = runCatching { Json.parseToJsonElement(signed.d) as JsonObject }.getOrNull()
        ?: return Pmx1Result.Done(listOf(PeopleEvent.Detected(n, "contenuto illeggibile")))
      return Pmx1Result.Done(chatEvents(n, from, g.id, g.id, m.code, content, id))
    }
    return Pmx1Result.NotOpened
  }

  /**
   * M-44 · Un contenuto aperto: un tipo fissato al passo 1 diventa un [PeopleEvent.Message] (se la sua forma va bene);
   * un tipo sconosciuto o riservato con `q` sparisce in silenzio, senza `q` diventa [PeopleEvent.Unknown] (§ 2.2,
   * regola 1). Mai una notifica dello Store per ogni busta.
   */
  private fun chatEvents(n: Long, from: String, thread: String, group: String?, code: String, content: JsonObject, id: String): List<PeopleEvent> {
    val t = ChatTypes.typeOf(content)
    val seals = config.chatSeals && group == null
    if (t != null && (t in ChatTypes.PMX1_FIXED || (seals && t in ChatTypes.SEAL_TYPES))) {
      ChatTypes.problem(content, seals)?.let { return listOf(PeopleEvent.Detected(n, "contenuto non valido: $it")) }
      return listOf(PeopleEvent.Message(n, code, thread, content, id, group, from))
    }
    return if (ChatTypes.isQuiet(content)) emptyList() else listOf(PeopleEvent.Unknown(n, from, thread, group, t))
  }

  /** Con quale chiave controllare la firma di un membro (§ 2.4), o perché la busta aspetta o si scarta. */
  private sealed interface WriterKeys {
    /** [update]: le chiavi nuove del membro, firmate dalla sua radice, da tenere se la firma torna. */
    class Use(val sign: ByteArray, val update: WorkPublic?) : WriterKeys
    object Wait : WriterKeys
    class Bad(val what: String) : WriterKeys
  }

  /**
   * La tabella di § 2.4 per un messaggio di [m] firmato con l'epoca di lavoro `e`:
   * - `e` è l'epoca verificata dalla radice che ho per lui: la sua chiave;
   * - `e` è più nuova: `k` firmato dalla sua radice (o la sua scheda di contatto, se è già arrivata), e le sue chiavi si
   *   aggiornano; senza, la busta aspetta;
   * - `e` è più vecchia: vale solo se la busta è chiusa con un'epoca del gruppo ([groupEpoch]) precedente a quella in
   *   cui ho saputo delle chiavi nuove ([GroupMember.keysAt]); allora la sua chiave di prima.
   * Un membro di prima di M-44 (senza `sig`) non ha chiavi verificate: vale come se non ne avessi.
   */
  private fun writerKeys(st: PeopleState, m: GroupMember, s: GroupSigned.Opened, groupEpoch: Int): WriterKeys {
    val root = PampaBase64.decode(m.root)
    val known = if (m.sig != null) m.workEpoch else 0
    fun fromRoot(w: WorkPublic?) = w?.takeIf { it.epoch == s.writerEpoch && it.signedBy(root) && !X25519Key.isWeak(it.enc) }
    return when {
      s.writerEpoch == known -> WriterKeys.Use(PampaBase64.decode(m.sign), null)
      s.writerEpoch > known -> {
        val card = st.contacts.values.firstOrNull { it.card.mailbox == m.mailbox && it.card.root.contentEquals(root) }?.card?.work
        val k = fromRoot(s.writerKeys) ?: fromRoot(card) ?: return WriterKeys.Wait
        WriterKeys.Use(k.sign, k)
      }
      groupEpoch >= m.keysAt -> WriterKeys.Bad("firma con un'epoca di lavoro vecchia in un'epoca del gruppo in cui ho già le chiavi nuove")
      else -> {
        val old = m.older[s.writerEpoch]?.let(PampaBase64::decode) ?: fromRoot(s.writerKeys)?.sign ?: return WriterKeys.Bad("firma con chiavi di lavoro che non conosco")
        WriterKeys.Use(old, null)
      }
    }
  }

  /** Le chiavi nuove di un membro, arrivate con `k` (o con la sua scheda) e verificate: le tengo, e tengo quelle di prima. */
  private fun updateMemberKeys(st: PeopleState, groupId: String, m: GroupMember, k: WorkPublic) {
    val g = st.groups[groupId] ?: return
    val older = if (m.sig != null) trimOlder(m.older + (m.workEpoch to m.sign)) else m.older
    val updated = m.copy(enc = PampaBase64.encode(k.enc), sign = PampaBase64.encode(k.sign), workEpoch = k.epoch, sig = PampaBase64.encode(k.sig), keysAt = g.epoch, older = older)
    st.groups[groupId] = g.copy(members = g.members + (m.code to updated))
  }

  private fun trimOlder(older: Map<Int, String>): Map<Int, String> =
    older.entries.sortedByDescending { it.key }.take(OLDER_KEYS).associate { it.key to it.value }

  /**
   * Una busta o uno stato di gruppo scartato (M-44): un segno in diagnostica, e al terzo scarto nello stesso gruppo in
   * 24 ore una voce [PeopleEvent.GroupIntegrity], al più una al giorno.
   */
  private fun discard(st: PeopleState, group: String?, n: Long, what: String): List<PeopleEvent> {
    val out = mutableListOf<PeopleEvent>(PeopleEvent.Detected(n, what))
    if (group == null || group !in st.groups) return out
    val now = clock()
    val recent = st.groupDiscards.getOrPut(group) { ArrayList() }
    recent.removeAll { it <= now - DAY_MS }
    recent += now
    if (recent.size >= INTEGRITY_DISCARDS && (st.integrityAt[group] ?: Long.MIN_VALUE) <= now - DAY_MS) {
      st.integrityAt[group] = now
      out += PeopleEvent.GroupIntegrity(n, group)
    }
    return out
  }

  /** Le PMX1 in attesa che ora si aprono (la chiave è arrivata): tornano coi loro numeri di busta. Le scadute vanno via. */
  private fun retryWaiting(st: PeopleState): List<PeopleEvent> {
    if (st.waitingMessages.isEmpty()) return emptyList()
    val out = ArrayList<PeopleEvent>()
    val iter = st.waitingMessages.iterator()
    while (iter.hasNext()) {
      val w = iter.next()
      // M-44 · Una busta per uno Store più nuovo aspetta l'aggiornamento, non una chiave: la riapre [retryTooNew].
      if (w.minStore != null) continue
      if (w.from in st.blocked) {
        iter.remove()
        continue
      }
      val data = runCatching { PampaBase64.decode(w.data) }.getOrNull()
      if (data == null) { iter.remove(); continue }
      val opened = try {
        openPmx1(st, w.n, w.from, data)
      } catch (_: PeopleDetected) {
        iter.remove()
        out += PeopleEvent.Detected(w.n, "contenuto illeggibile")
        continue
      }
      if (opened is Pmx1Result.Done) {
        iter.remove()
        out += opened.events
      }
    }
    trimWaiting(st)
    return out
  }

  /**
   * M-44 · § 2.2 regola 4: una busta con `minStore` più alta della mia versione **non si consuma**. Resta chiusa nel
   * posto delle buste in attesa (30 giorni, 100 buste, 1 MiB) e si riapre quando lo Store si aggiorna; intanto Mail
   * mostra «Aggiorna Pampa Store per vedere un messaggio» ([PeopleEvent.TooNew]).
   */
  private fun holdTooNew(st: PeopleState, e: PickedEnvelope): List<PeopleEvent> {
    if (st.waitingMessages.none { it.n == e.n && it.from == e.from }) {
      st.waitingMessages += WaitingMessage(e.n, e.from, e.data, clock(), e.minStore, e.kind, e.via, e.priority, e.at)
      trimWaiting(st)
    }
    return listOf(PeopleEvent.TooNew(e.n, e.minStore))
  }

  /** Le buste per uno Store più nuovo che questo Store, aggiornato, ora sa aprire: si ritirano come appena arrivate. */
  private fun retryTooNew(st: PeopleState): List<PeopleEvent> {
    val ready = st.waitingMessages.filter { it.minStore != null && !newer(it.minStore, config.storeVersion) }
    if (ready.isEmpty()) return emptyList()
    val out = ArrayList<PeopleEvent>()
    for (w in ready) {
      // Tolta prima di riaprirla (una PMX1 che aspetta la chiave torna fra le attese col suo numero); se la rete o
      // l'accesso fermano il ritiro a metà, torna al suo posto e si riprova al giro dopo.
      st.waitingMessages.remove(w)
      try {
        out += openEnvelope(st, PickedEnvelope(w.n, w.kind ?: "envelope", w.from, w.data, w.via, w.minStore!!, w.priority ?: "high", w.sentAt ?: w.at))
      } catch (t: Throwable) {
        st.waitingMessages += w
        throw t
      }
    }
    return out
  }

  /** I tetti delle PMX1 in attesa: 30 giorni, 100 buste, 1 MiB. Escono prima le più vecchie. */
  private fun trimWaiting(st: PeopleState) {
    val horizon = clock() - PeopleState.WAITING_DAYS * DAY_MS
    st.waitingMessages.removeAll { it.at < horizon }
    while (st.waitingMessages.size > PeopleState.WAITING_MAX || st.waitingMessages.sumOf { it.data.length } > PeopleState.WAITING_MAX_BYTES * 4 / 3) {
      st.waitingMessages.removeAt(0)
    }
  }

  private fun onCdxb(st: PeopleState, e: PickedEnvelope, opened: Cdxb.Opened): List<PeopleEvent> {
    val me = identity()
    val p = opened.payload
    val card = opened.card
    val code = card.code
    // F8.132 · Le forme dei gruppi (§ 3.8) vanno a `PeopleGroups`, salvate col cursore: il ritiro non le applica. Le mie,
    // mandate da questo dispositivo, no.
    if (p.s("t") in GroupMessages.CDXB_TYPES) {
      if (e.from == me.mailbox && p.s("origin") == st.deviceTag) return emptyList()
      if (e.from != me.mailbox && card.mailbox in st.blocked) return emptyList()
      groupNote(st, "${e.from}|${e.n}", e.n, e.from, card, JsonObject(p - "origin"), e.at)
      return emptyList()
    }
    if (e.from == me.mailbox) return onSelf(st, e, p)
    if (card.mailbox in st.blocked) return emptyList()
    // R2 · La scheda di un contatto non torna mai indietro: una busta vecchia e genuina, rimandata dal server dopo un
    // rinnovo, non rimette le chiavi di prima (che stanno sul telefono rubato). Si tiene la più nuova delle due.
    val known = st.contacts[code]?.card?.let { fresherCard(it, card) } ?: card
    return when (p.s("t")) {
      "richiesta" -> {
        val greeting = p.s("greeting").orEmpty()
        if (greeting.codePointCount(0, greeting.length) > PeoplePolicy.GREETING_MAX) throw PeopleDetected("richiesta troppo lunga")
        st.contacts[code]?.let { if (!it.card.root.contentEquals(card.root)) throw PeopleDetected("richiesta col codice di un contatto ma un'altra radice") }
        val req = IncomingRequest(
          n = e.n, card = card, greeting = greeting, token = p.req("token"), chatId = p.req("chatId"), chatKey = PampaBase64.decode(p.req("chatKey")),
          via = e.via, invite = p.s("invite"), wordsCommit = p.s("wordsCommit")?.let(PampaBase64::decode), qrProof = p.s("qrProof"), at = e.at,
        )
        val mine = req.invite?.let { st.invites[it] }
        if (config.autoAcceptQr && mine?.kind == "qr" && mine.expiresAt >= clock() && req.qrProof != null &&
          PersonQr(me.card, mine.token, mine.qrSecret!!).checkProof(card.raw, req.qrProof)
        ) {
          // F8.126b · Nello stato del ritiro: lo salva la pagina, e l'accettazione parte con lo svuotamento in fondo al ritiro.
          acceptState(st, req)
          return listOf(PeopleEvent.Accepted(e.n, code))
        }
        st.requests[e.n] = req
        listOf(PeopleEvent.Request(e.n, req))
      }
      "accetta" -> {
        val c = st.contacts[code] ?: throw PeopleDetected("accettazione di una richiesta che non ho fatto")
        var updated = c.copy(theirToken = p.req("token"), card = known, lastActivity = clock())
        val out = mutableListOf<PeopleEvent>(PeopleEvent.Accepted(e.n, code))
        val w = c.words
        val nonce = p.s("wordsNonce")?.let(PampaBase64::decode)
        if (w != null && w.committer && nonce != null) {
          updated = updated.copy(words = w.copy(theirNonce = nonce, revealed = true))
          sendReveal(st, me, updated, w)
          out += PeopleEvent.WordsReady(e.n, code)
        }
        st.contacts[code] = updated
        out
      }
      "parole" -> {
        val c = st.contacts[code] ?: throw PeopleDetected("parole da chi non è un contatto")
        val w = c.words ?: throw PeopleDetected("parole senza uno scambio aperto")
        val nonce = PampaBase64.decode(p.req("nonce"))
        val theirEpoch = p.int("myEpoch")
        val myEpoch = p.int("yourEpoch")
        if (w.committer || w.theirCommit == null || theirEpoch != w.theirEpoch || myEpoch != w.myEpoch) throw PeopleDetected("parole fuori dallo scambio")
        val theirEnc = card.work.takeIf { it.epoch == theirEpoch }?.enc ?: throw PeopleDetected("parole di un'altra epoca")
        val myEnc = me.works[myEpoch]?.enc?.publicKey ?: throw PeopleDetected("parole per una chiave che non ho")
        if (!PairCode.opens(w.theirCommit, nonce, card.root, theirEnc, myEnc)) throw PeopleDetected("l'impegno delle parole non torna")
        st.contacts[code] = c.copy(words = w.copy(theirNonce = nonce), card = known)
        listOf(PeopleEvent.WordsReady(e.n, code))
      }
      "chiave-chat" -> {
        val c = st.contacts[code] ?: throw PeopleDetected("chiave per una conversazione che non c'è")
        if (c.chatId != p.s("chatId")) throw PeopleDetected("chiave per una conversazione che non c'è")
        val epoch = p.int("epoch")
        val keys = c.chatKeys + (epoch to PampaBase64.decode(p.req("key")))
        val out = mutableListOf<PeopleEvent>(PeopleEvent.ChatKey(e.n, code, epoch))
        var updated = c.copy(chatKeys = keys, chatEpoch = maxOf(c.chatEpoch, epoch), card = known)
        val commit = p.s("wordsCommit")?.let(PampaBase64::decode)
        if (commit != null && card.work.epoch > c.card.work.epoch) {
          val nonce = responderNonce(me, commit, me.card.work.epoch, card.work.epoch)
          val w = WordsExchange(committer = false, myEpoch = me.card.work.epoch, theirEpoch = card.work.epoch, myNonce = nonce, theirCommit = commit)
          val dropped = c.verification?.method == VerifyMethod.WORDS && config.renewalDropsWordsVerification
          updated = updated.copy(words = w, notice = if (c.words?.ready == true || c.verification != null) ContactNotice.WORDS_CHANGED_THEIRS else updated.notice)
          val reply = buildJsonObject {
            put("t", "parole-nonce")
            put("chatId", c.chatId)
            put("nonce", PampaBase64.encode(nonce))
            put("myEpoch", w.myEpoch)
            put("yourEpoch", w.theirEpoch)
          }
          c.theirToken?.let { enqueue(st, OutEnvelope(card.mailbox, seal(me, card, reply), token = it, priority = EnvelopePriority.NORMAL), "parole a $code") }
          if (c.words?.ready == true || dropped) out += PeopleEvent.WordsChanged(e.n, code, byThem = true)
        }
        st.contacts[code] = updated
        out
      }
      "parole-nonce" -> {
        val c = st.contacts[code] ?: throw PeopleDetected("parole da chi non è un contatto")
        val w = c.words ?: throw PeopleDetected("parole senza uno scambio aperto")
        if (!w.committer || p.int("yourEpoch") != w.myEpoch || p.int("myEpoch") != w.theirEpoch) throw PeopleDetected("parole fuori dallo scambio")
        val updated = c.copy(words = w.copy(theirNonce = PampaBase64.decode(p.req("nonce")), revealed = true), card = known)
        sendReveal(st, me, updated, w)
        st.contacts[code] = updated
        listOf(PeopleEvent.WordsReady(e.n, code))
      }
      "spazio" -> {
        val id = p.req("id")
        val prev = st.spaces[id]
        if (prev != null && prev.s("owner") != code) throw PeopleDetected("chiavi di uno spazio da chi non ne è il proprietario")
        st.spaces[id] = dev.antigravity.fluidengine.people.spaces.SpaceMembership.mergeIncoming(prev, p, code)
        listOf(PeopleEvent.SpaceKeys(e.n, id, code))
      }
      // M-44 · § 2.2 regola 1: silenzioso via, gli altri come voce `unknown`; da uno sconosciuto resta uno scarto.
      else -> when {
        ChatTypes.isQuiet(p) -> emptyList()
        st.contacts[code]?.card?.mailbox == card.mailbox || st.groups.values.any { g -> g.members.values.any { it.mailbox == card.mailbox } } ->
          listOf(PeopleEvent.Unknown(e.n, card.mailbox, "", null, p.s("t")))
        else -> throw PeopleDetected("tipo di busta sconosciuto")
      }
    }
  }

  /**
   * § 2.4 regola 3: le chiavi di un membro non tornano mai indietro. Fra quelle dello stato (già verificate), quelle
   * verificate che avevo per lui nello stato di prima e quelle della sua scheda di contatto tengo le più nuove; il resto
   * (nome, gettone) viene dallo stato. Se cambiano, le chiavi di prima restano per i messaggi arrivati tardi.
   */
  private fun keepNewestKeys(st: PeopleState, prev: PeopleGroup?, m: GroupMember, stateEpoch: Int): GroupMember {
    val old = prev?.members?.values?.firstOrNull { it.mailbox == m.mailbox && it.root == m.root && it.sig != null }
    val card = st.contacts.values.firstOrNull { it.card.mailbox == m.mailbox && it.card.rootB64 == m.root }?.card?.work
    var best = m
    if (old != null && old.workEpoch > best.workEpoch) best = m.copy(enc = old.enc, sign = old.sign, workEpoch = old.workEpoch, sig = old.sig)
    if (card != null && card.epoch > best.workEpoch) {
      best = m.copy(enc = PampaBase64.encode(card.enc), sign = PampaBase64.encode(card.sign), workEpoch = card.epoch, sig = PampaBase64.encode(card.sig))
    }
    return when {
      old == null -> best.copy(keysAt = stateEpoch, older = emptyMap())
      old.workEpoch == best.workEpoch -> best.copy(keysAt = old.keysAt, older = old.older)
      else -> best.copy(keysAt = stateEpoch, older = trimOlder(old.older + (old.workEpoch to old.sign)))
    }
  }

  /** Una busta da me a me: la rubrica di un altro mio dispositivo, o «I tuoi dispositivi». */
  private fun onSelf(st: PeopleState, e: PickedEnvelope, p: JsonObject): List<PeopleEvent> {
    if (p.s("origin") == st.deviceTag) return emptyList()
    return when (p.s("t")) {
      "rubrica" -> {
        val incoming = PeopleState.contact(p["contact"]!!.jsonObject)
        // R2 · Una rubrica partita prima che togliessi questo contatto (un dispositivo rimasto offline) non lo rimette.
        if (buried(st, incoming)) return emptyList()
        val mine = st.contacts[incoming.code]
        if (mine != null && !mine.card.root.contentEquals(incoming.card.root)) throw PeopleDetected("rubrica con un'altra radice per un contatto")
        if (mine == null || incoming.lastActivity >= mine.lastActivity) {
          st.contacts[incoming.code] = if (mine == null) incoming else incoming.copy(card = fresherCard(mine.card, incoming.card))
        }
        st.requests.entries.removeIf { it.value.card.code == incoming.code }
        listOf(PeopleEvent.RubricaSynced(e.n, incoming.code))
      }
      "rubrica-via" -> {
        val code = p.req("code")
        // Tolto all'ora dell'altro dispositivo: un contatto aggiunto qui dopo, di nuovo, resta (R2).
        val at = (p["at"] as? JsonPrimitive)?.longOrNull ?: clock()
        st.contacts[code]?.let { if (it.addedAt <= at) st.contacts.remove(code) }
        tombstone(st, code, at)
        listOf(PeopleEvent.RubricaSynced(e.n, code))
      }
      "dispositivi" -> listOf(PeopleEvent.FromMyDevices(e.n, JsonObject(p - "origin")))
      ChatTypes.COPIA -> listOf(myCopy(e.n, p))
      ChatTypes.LETTA_MIA -> {
        ChatTypes.problem(p)?.let { throw PeopleDetected("letture dei miei dispositivi non valide: $it") }
        val refs = (p["refs"] as JsonArray).map { r -> r.jsonObject.let { ChatTypes.ReadRef(it.req("a"), it.req("id")) } }
        listOf(PeopleEvent.MyRead(e.n, p.req("to"), refs))
      }
      // M-44 · § 2.2 regola 1, anche fra i miei dispositivi.
      else -> if (ChatTypes.isQuiet(p)) emptyList() else listOf(PeopleEvent.Unknown(e.n, e.from, "", null, p.s("t")))
    }
  }

  /**
   * M-44 · La `copia` di un mio invio fatto da un altro mio dispositivo: `to` è la casella dell'altro o l'id del gruppo.
   * Nei gruppi dentro c'è l'involucro firmato, che dev'essere mio: la mia casella e una mia chiave di lavoro (o una più
   * nuova, con `k` firmato dalla mia radice).
   */
  private fun myCopy(n: Long, p: JsonObject): PeopleEvent {
    ChatTypes.problem(p)?.let { throw PeopleDetected("copia non valida: $it") }
    val to = p.req("to")
    val m = p["m"] as JsonObject
    val group = GroupSigned.looksLike(m)
    val content = if (!group) m else {
      val me = identity()
      val signed = GroupSigned.parse(m)
      val sign = me.works[signed.writerEpoch]?.sign?.publicKey
        ?: signed.writerKeys?.takeIf { it.epoch == signed.writerEpoch && it.signedBy(me.card.root) }?.sign
      if (signed.writer != me.mailbox || sign == null || !GroupSigned.signedBy(signed, to, sign)) throw PeopleDetected("copia di gruppo con una firma che non è mia")
      runCatching { Json.parseToJsonElement(signed.d) as JsonObject }.getOrNull() ?: throw PeopleDetected("copia illeggibile")
    }
    // F8.115b · I tipi del rito si controllano solo col rito acceso e nelle chat a due, come per le buste dirette: a
    // interruttore spento una copia con un nome riservato arriva come prima.
    ChatTypes.problem(content, seals = config.chatSeals && !group)?.let { throw PeopleDetected("copia non valida: $it") }
    if (ChatTypes.midOf(content) != ChatTypes.midOf(p)) throw PeopleDetected("copia con un mid diverso dal messaggio")
    return PeopleEvent.MyCopy(n, to, content, if (group) to else null)
  }

  /**
   * Il nonce di chi risponde nello scambio delle parole. Non è casuale: nasce dalla chiave di lavoro che firma, che
   * hanno tutti i miei dispositivi, e dall'impegno ricevuto. Così due miei dispositivi che rispondono allo stesso
   * rinnovo mandano lo stesso nonce, e mostrano le stesse parole. Per chi sta in mezzo è come un nonce casuale: senza la
   * mia chiave privata non lo sa prevedere, e cambia con ogni impegno.
   */
  private fun responderNonce(me: PersonIdentity, theirCommit: ByteArray?, myEpoch: Int, theirEpoch: Int): ByteArray {
    val sign = me.works.getValue(myEpoch).sign.privateBytes()
    try {
      val key = PampaCrypto.hkdf(sign, PampaCrypto.EMPTY, PeopleLabels.WORDS_RESPONDER_NONCE)
      val input = (theirCommit ?: ByteArray(0)) + "|$myEpoch|$theirEpoch".toByteArray()
      return PampaCrypto.hmacSha256(key, input).copyOf(PairCode.NONCE_BYTES)
    } finally {
      sign.fill(0)
    }
  }

  private fun sendReveal(st: PeopleState, me: PersonIdentity, c: Contact, w: WordsExchange) {
    val reveal = buildJsonObject {
      put("t", "parole")
      put("chatId", c.chatId)
      put("nonce", PampaBase64.encode(w.myNonce))
      put("myEpoch", w.myEpoch)
      put("yourEpoch", w.theirEpoch)
    }
    c.theirToken?.let { enqueue(st, OutEnvelope(c.card.mailbox, seal(me, c.card, reveal), token = it, priority = EnvelopePriority.NORMAL), "parole a ${c.code}") }
  }

  // --- Il rinnovo -------------------------------------------------------------------------------------------------

  /**
   * «Perso o rubato», o i sei mesi (`d\server-e-chiavi.md` § 3): chiavi di lavoro nuove firmate dalla stessa radice,
   * scheda nuova, e per ogni contatto una chiave nuova della conversazione con un impegno nuovo delle parole. Il
   * telefono rubato, già fatto uscire, non apre niente di ciò che arriva dopo. Serve la radice: a telefono sbloccato.
   */
  suspend fun rotateWork(): PersonIdentity = mutex.withLock {
    val me = persona.rotateWork()
    api.putCard(me.card)
    local { st -> rotateState(st, me) }
    flushLocked()
    me
  }.also {
    changed()
    // F8.132b · I gruppi: `chiavi-membro` agli amministratori, o l'atto per me (§ 3.8 punto 18).
    workRotated?.let { hook ->
      try {
        hook()
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        // Il motore dei gruppi riprova al suo giro (vede che le mie chiavi nel gruppo sono vecchie).
      }
    }
  }

  private fun rotateState(st: PeopleState, me: PersonIdentity) {
    resignQueued(st, me)
    for (c in st.contacts.values.toList()) {
      if (!c.accepted) continue
      val epoch = c.chatEpoch + 1
      val key = PampaCrypto.random(32)
      val nonce = PampaCrypto.random(PairCode.NONCE_BYTES)
      val w = WordsExchange(committer = true, myEpoch = me.card.work.epoch, theirEpoch = c.card.work.epoch, myNonce = nonce)
      val updated = c.copy(
        chatKeys = c.chatKeys + (epoch to key),
        chatEpoch = epoch,
        words = w,
        notice = if (c.words?.ready == true || c.verification?.method == VerifyMethod.WORDS) ContactNotice.WORDS_CHANGED_MINE else c.notice,
      )
      val payload = buildJsonObject {
        put("t", "chiave-chat")
        put("chatId", c.chatId)
        put("epoch", epoch)
        put("key", PampaBase64.encode(key))
        put("wordsCommit", PampaBase64.encode(PairCode.commit(nonce, me.card.root, me.card.work.enc, c.card.work.enc)))
      }
      st.contacts[c.code] = updated
      enqueue(st, OutEnvelope(c.card.mailbox, seal(me, c.card, payload), token = c.theirToken, priority = EnvelopePriority.NORMAL), "chiavi nuove a ${c.code}")
    }
    save(st)
  }

  // --- I gruppi ---------------------------------------------------------------------------------------------------

  /**
   * Un messaggio al gruppo: una PMX1 per ogni membro, ognuna con le due caselle nei dati associati.
   *
   * F10.16 · M-44 · Il contenuto viaggia nell'**involucro firmato** ([GroupSigned]), uguale per tutti i membri, con `k`
   * finché lo stato del gruppo non riporta la mia epoca di lavoro. Rende il `mid` del contenuto (`id`), uguale in tutte
   * le buste dell'invio (vuoto per un contenuto senza `id`). Con [copyToMyDevices] parte anche la `copia` con `to` =
   * l'id del gruppo e dentro l'involucro firmato. Ogni busta sta sotto [ChatTypes.ENVELOPE_MAX_BYTES], o non parte niente.
   *
   * F8.132 · Passo 5 · Con [flush] spento le buste restano in coda: le manda `PeopleGroups.flush`, dopo aver riletto la
   * fila del gruppo (§ 3.8 punto 7). F8.132b · Con il motore collegato anche [flush] acceso passa di là ([groupFlush]),
   * fuori dalla serratura breve: da qui una PMX1 di gruppo non parte mai senza la rilettura (F8.132c: senza motore resta
   * in coda). [to] sceglie i destinatari.
   */
  suspend fun groupMessage(groupId: String, payload: JsonObject, copyToMyDevices: Boolean = false, flush: Boolean = true, to: Set<String>? = null): String {
    val viaGroups = if (flush) groupFlush else null
    val id = mutex.withLock {
      local { st -> groupMessageState(st, groupId, payload, copyToMyDevices, to) }
      if (flush && viaGroups == null) flushLocked()
      (payload["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: ""
    }
    viaGroups?.invoke()
    return id
  }

  private fun groupMessageState(st: PeopleState, groupId: String, payload: JsonObject, copyToMyDevices: Boolean, to: Set<String>? = null) {
    val me = identity()
    val g = st.groups.getValue(groupId)
    val mine = g.members.values.firstOrNull { it.mailbox == me.mailbox }
    val wrapper = GroupSigned.seal(g.id, me.mailbox, me.work, payload.toString(), carryKeys = (mine?.workEpoch ?: 0) < me.work.epoch)
    val plain = wrapper.toString().toByteArray()
    // F8.132b · Neon B4: [to] (chi non è `gone`) sceglie i destinatari.
    val sealed = g.members.values.filter { it.mailbox != me.mailbox && (to == null || it.mailbox in to) }.map { m -> m to Pmx1.seal(g.keys.getValue(g.epoch), g.epoch, me.mailbox, m.mailbox, g.id, plain) }
    val copy = if (copyToMyDevices) selfEnvelope(st, me, copyOf(payload, g.id, wrapper), EnvelopePriority.NORMAL) else null
    ChatTypes.checkWeight(sealed.map { it.second.size } + listOfNotNull(copy?.second))
    for ((m, data) in sealed) enqueue(st, OutEnvelope(m.mailbox, PampaBase64.encode(data), token = m.token), "$GROUP_LABEL${g.id}", group = true)
    copy?.let { enqueue(st, it.first, "copia ai miei dispositivi") }
    save(st)
  }

  /**
   * M-44 (C7) · I miei messaggi di gruppo ancora in coda quando cambia la mia epoca di lavoro si rifirmano con la chiave
   * nuova e con `k`: stesso `d`, quindi stesso `id` e stesso riferimento. Ogni busta si richiude con l'epoca del gruppo
   * con cui era chiusa. Senza, chi ha già saputo della mia chiave nuova li scarterebbe in silenzio. Un rinnovo fatto su
   * un altro mio dispositivo, e non ancora arrivato qui, resta il caso raro scritto nel contratto.
   */
  private fun resignQueued(st: PeopleState, me: PersonIdentity) {
    for (i in st.outbox.indices) {
      val item = st.outbox[i]
      if (!item.group) continue
      val bytes = runCatching { PampaBase64.decode(item.envelope.data) }.getOrNull()?.takeIf { Pmx1.isPmx1(it) } ?: continue
      val epoch = Pmx1.epochOf(bytes)
      for (g in st.groups.values) {
        val key = g.keys[epoch] ?: continue
        val plain = Pmx1.open(g.keys, me.mailbox, item.envelope.to, g.id, bytes) ?: continue
        val signed = runCatching { GroupSigned.parse(Json.parseToJsonElement(plain.decodeToString()) as JsonObject) }.getOrNull()
        if (signed != null && signed.writer == me.mailbox && signed.writerEpoch != me.work.epoch) {
          val again = GroupSigned.seal(g.id, me.mailbox, me.work, signed.d, carryKeys = true).toString().toByteArray()
          val env = item.envelope
          val data = Pmx1.seal(key, epoch, me.mailbox, env.to, g.id, again)
          st.outbox[i] = item.copy(envelope = OutEnvelope(env.to, PampaBase64.encode(data), token = env.token, invite = env.invite, minStore = env.minStore, priority = env.priority))
        }
        break
      }
    }
  }

  // --- Per `PeopleGroups` (F8.132): solo la serratura breve, mai la rete ------------------------------------------

  /** Una nota per `PeopleGroups`, salvata col cursore. Una chiave già in coda non entra due volte. */
  private fun groupNote(st: PeopleState, key: String, n: Long, from: String, card: PersonCard?, payload: JsonObject, at: Long) {
    if (st.groupNotes.any { it.key == key }) return
    st.groupNotes += GroupNote(key, n, from, card, payload, at)
    while (st.groupNotes.size > PeopleState.GROUP_NOTES_KEEP) st.groupNotes.removeAt(0)
  }

  /** F8.132 · Le note dei gruppi lasciate dal ritiro, nell'ordine d'arrivo. */
  internal fun groupNotes(): List<GroupNote> = local { st -> st.groupNotes.toList() }

  /** F8.132 · `PeopleGroups` ha smistato queste note: escono dallo stato. */
  internal fun dropGroupNotes(keys: Collection<String>) {
    if (keys.isEmpty()) return
    val set = keys.toSet()
    local { st -> if (st.groupNotes.removeAll { it.key in set }) save(st) }
  }

  /**
   * F8.132 · Le buste e le impronte preparate da `PeopleGroups`, nella coda in uscita in un colpo solo: prima le impronte
   * (partono prima delle buste, R2), poi le buste, già chiuse. Chiede un giro della coda, senza aspettarlo.
   */
  internal fun queueGroupOut(outs: List<GroupOut>, prints: List<PrintOp> = emptyList()) {
    if (outs.isEmpty() && prints.isEmpty()) return
    local { st ->
      st.pendingPrints += prints
      for (o in outs) enqueue(st, o.envelope, o.label, group = o.group)
      save(st)
    }
    scheduler.requestFlush(0)
  }

  /** F8.132 · Una CDXB per i miei altri dispositivi, col segno di questo (chi la manda non la riapplica). */
  internal fun selfGroupEnvelope(payload: JsonObject): OutEnvelope = local { st -> selfEnvelope(st, identity(), payload, EnvelopePriority.NORMAL).first }

  /**
   * F8.132 · Il gruppo come lo usano i messaggi, rifatto da `PeopleGroups` dall'ultimo atto valido: le chiavi delle epoche
   * si sommano a quelle che avevo, e le chiavi di un membro non tornano indietro (§ 2.4 regola 3).
   */
  internal fun putGroupView(view: PeopleGroup, replaceKeys: Boolean = false) = local { st ->
    val prev = st.groups[view.id]
    val members = view.members.mapValues { (_, m) -> keepNewestKeys(st, prev, m, view.epoch) }
    // F8.132b · [replaceKeys]: la base della via (B) buttata, le chiavi sono solo quelle della catena controllata.
    val next = view.copy(keys = if (replaceKeys) view.keys else (prev?.keys ?: emptyMap()) + view.keys, members = members)
    st.groups[view.id] = next
    // F8.132c · Sol B3, Neon R3: buttata la base, le buste in coda si richiudono sempre, anche a epoca uguale (la chiave
    // della base buttata può avere lo stesso numero di quella vera); si riaprono con le chiavi della proiezione di prima,
    // che quella nuova non ha più.
    if (prev != null && (next.epoch != prev.epoch || replaceKeys)) {
      resealQueued(st, next, if (replaceKeys) listOf(prev.keys, next.keys) else listOf(next.keys), force = replaceKeys)
    }
    // F8.132b · Chi non è più nel gruppo non riceve le buste in coda, anche senza un'epoca nuova (un amministratore che
    // esce da sé, § 3.8 punto 5): escono dalla coda, e il gestore della Chat dice la consegna annullata.
    val inside = next.members.values.mapTo(HashSet()) { it.mailbox }
    val label = "$GROUP_LABEL${next.id}"
    st.outbox.removeAll { it.group && it.label == label && it.envelope.to !in inside }
    save(st)
  }

  /**
   * F8.132 · Passo 5 · L'epoca del gruppo è cambiata e ho messaggi ancora in coda (§ 3.8 punto 7): ogni busta si riapre
   * con la chiave con cui era chiusa e si richiude con quella nuova, **senza rifirmare** (stesso involucro, stesso `id`,
   * stesso `st` e stesso seme dei sigilli: il seme non viene mai dalla chiave). Chi non è più nel gruppo non la riceve:
   * la busta esce (il gestore della Chat dice la consegna annullata); il gettone è quello dello stato nuovo.
   *
   * F8.132c · Sol B3, Neon R3: [open] sono le chiavi con cui riaprire, in ordine (al rollback della via (B) prima quelle
   * della proiezione di prima). Con [force] (la base buttata) ogni busta si richiude con chiave, epoca e gettone dello
   * stato controllato, anche a epoca uguale; una busta che non si riapre esce dalla coda ([lostGroup]): nessuna PMX1
   * chiusa con una chiave buttata parte.
   */
  private fun resealQueued(st: PeopleState, g: PeopleGroup, open: List<Map<Int, ByteArray>>, force: Boolean) {
    val me = identity()
    val key = g.keys[g.epoch]
    if (key == null && !force) return
    val byMailbox = g.members.values.associateBy { it.mailbox }
    val label = "$GROUP_LABEL${g.id}"
    val cursor = st.outbox.listIterator()
    while (cursor.hasNext()) {
      val item = cursor.next()
      if (!item.group || item.label != label) continue
      val bytes = runCatching { PampaBase64.decode(item.envelope.data) }.getOrNull()?.takeIf { Pmx1.isPmx1(it) }
      if (bytes == null) {
        if (force) {
          cursor.remove()
          lostGroup += item
        }
        continue
      }
      if (!force && Pmx1.epochOf(bytes) == g.epoch) continue
      val m = byMailbox[item.envelope.to]
      if (m == null) {
        cursor.remove()
        continue
      }
      val plain = if (key == null) null else open.firstNotNullOfOrNull { keys -> Pmx1.open(keys, me.mailbox, item.envelope.to, g.id, bytes) }
      if (plain == null) {
        if (force) {
          cursor.remove()
          lostGroup += item
        }
        continue
      }
      val data = Pmx1.seal(key!!, g.epoch, me.mailbox, m.mailbox, g.id, plain)
      val env = item.envelope
      cursor.set(item.copy(envelope = OutEnvelope(env.to, PampaBase64.encode(data), token = m.token, invite = env.invite, minStore = env.minStore, priority = env.priority)))
    }
  }

  /**
   * F8.132 · Il gruppo non è più mio (tolto, o un ingresso finito con un «no»): i messaggi non lo vedono più. F8.132b · E
   * le mie buste per quel gruppo ancora in coda non partono più (§ 3.8 punto 9: da subito smetto di mandare).
   */
  internal fun dropGroupView(id: String) = local { st ->
    val label = "$GROUP_LABEL$id"
    val cut = st.outbox.removeAll { it.group && it.label == label }
    if (st.groups.remove(id) != null || cut) save(st)
  }

  /**
   * F8.132 · Un contenuto nella conversazione a due con [code] (l'`invito-gruppo`): una PMX1 in coda, come
   * [sendMessage] ma senza aspettare la rete. Rende l'id della busta.
   */
  internal fun queueContactPmx1(code: String, payload: JsonObject, label: String): String = local { st ->
    val c = checkNotNull(st.contacts[code]?.takeIf { it.accepted }) { "$code non è (ancora) un contatto" }
    val me = identity()
    val data = Pmx1.seal(c.chatKeys.getValue(c.chatEpoch), c.chatEpoch, me.mailbox, c.card.mailbox, c.chatId, payload.toString().toByteArray())
    ChatTypes.checkWeight(listOf(data.size))
    st.seenMessages += seenKey(me.mailbox, c.chatId, Pmx1.messageIdOf(data))
    enqueue(st, OutEnvelope(c.card.mailbox, PampaBase64.encode(data), token = c.theirToken, priority = EnvelopePriority.HIGH), label)
    save(st)
    scheduler.requestFlush(0)
    Pmx1.messageIdOf(data)
  }

  /** F8.132 · I gruppi che hanno messaggi in coda: prima di mandarli `PeopleGroups` rilegge la loro fila (§ 3.8 punto 7). */
  internal fun groupsWithQueuedEnvelopes(): Set<String> = local { st ->
    st.outbox.filter { it.group && it.label.startsWith(GROUP_LABEL) }.mapTo(LinkedHashSet()) { it.label.removePrefix(GROUP_LABEL) }
  }

  /** F8.132 · Le impronte ancora da mandare al server (per le prove e per sapere se un gettone è già nella casella). */
  internal fun pendingPrints(): List<String> = local { st -> st.pendingPrints.map { it.print } }

  /** F8.132 · Passo 6 · C'è ancora in coda una busta con l'etichetta [label] (le uscite prima di «Ricomincia»). */
  internal fun hasQueued(label: String): Boolean = local { st -> st.outbox.any { it.label == label } }

  /** F8.132b · Le etichette delle buste in coda che cominciano con [prefix] (una per gruppo: le uscite da contare). */
  internal fun queuedLabels(prefix: String): Set<String> = local { st -> st.outbox.filter { it.label.startsWith(prefix) }.mapTo(HashSet()) { it.label } }

  /** F8.132 · Passo 6 · Le caselle viste `gone` dall'ultima volta; da qui le tiene `PeopleGroups`. */
  internal fun takeGone(): Map<String, Long> {
    val out = HashMap<String, Long>()
    for (k in goneSeen.keys.toList()) goneSeen.remove(k)?.let { out[k] = it }
    return out
  }

  /**
   * F8.132 · Passo 6 · Il segno d'uscita e gli ex membri di un gruppo ([GroupMarks], § 3.8 punto 9), come li scrive
   * `PeopleGroups`: stanno nello stato e viaggiano nella copia della rubrica.
   */
  internal fun putGroupMark(group: String, mark: JsonObject) = local { st ->
    if (st.groupMarks[group] != mark) {
      st.groupMarks[group] = mark
      save(st)
    }
  }

  internal fun groupMarks(): Map<String, JsonObject> = local { st -> st.groupMarks.toMap() }

  // --- La copia della rubrica sotto K_com(rubrica) ----------------------------------------------------------------

  /**
   * La rubrica chiusa per il server sotto `K_com(rubrica)` all'epoca [epoch] (`b\chiavi.md` § 12): i contatti coi
   * gettoni e le conversazioni, i bloccati, i gruppi e gli spazi. Un telefono nuovo, o un altro dispositivo dopo un
   * «perso o rubato», la riprende con [importRubrica] insieme alla persona. Dati associati
   * `accountId|com.pampa.store|rubrica|contatti|<versione>`.
   *
   * R39.5 · IA-1 · Una rubrica **ripartita da vuoto** ([rubricaRestarted]) non copre la copia del server: con una
   * [version] dopo la prima esce [IOException] finché [importRubrica] non riprende la copia, o finché la persona non
   * sceglie di ripartire da qui ([acceptRestartedRubrica]). La versione 1 passa: sul server non c'è ancora niente.
   */
  fun exportRubrica(accountId: String, epoch: Int, kRubrica: ByteArray, version: Long): String {
    val all = local { st ->
      if (st.restarted && version > 1) {
        throw IOException("la rubrica qui è ripartita da vuoto: prima va ripresa la copia del server (importRubrica)")
      }
      st.toJson()
    }
    val plain = JsonObject(all.filterKeys { it in RUBRICA_KEYS })
    return dev.antigravity.fluidengine.account.crypto.PampaEnvelope.seal(kRubrica, epoch, plain.toString().toByteArray(), rubricaAad(accountId, version)).toField()
  }

  /**
   * R39.5 · IA-1 · Lo stato delle persone su questo telefono non si apriva più ed è ripartito da vuoto
   * ([PeopleStateStore.setAside]), e la copia del server non è ancora stata ripresa. Vale anche dopo un riavvio. Lo Store
   * chiama [importRubrica]; finché è vero [exportRubrica] non copre la copia buona.
   */
  val rubricaRestarted: Boolean get() = local { it.restarted }

  /**
   * R39.5 · IA-1 · La persona ha scelto di ripartire dalla rubrica di questo telefono, perché la copia del server non si
   * può più aprire (per esempio dopo «Ricomincia»): da qui [exportRubrica] la può coprire. **Mai da soli**: solo dopo una
   * risposta della persona.
   */
  suspend fun acceptRestartedRubrica() = mutex.withLock {
    local { st ->
      if (st.restarted) {
        st.restarted = false
        save(st)
      }
    }
  }

  /**
   * Riprende la rubrica dalla copia del server. Quello che c'è già sul telefono e non è nella copia resta.
   *
   * Contro i ritorni indietro (R2, minacce M12): una copia con una [version] più vecchia dell'ultima ripresa qui è
   * rifiutata ([dev.antigravity.fluidengine.account.crypto.PampaCryptoException]); un contatto tolto dopo che era
   * stato aggiunto (le lapidi, anche quelle della copia) non torna; e la scheda di un contatto non scende mai a
   * un'epoca di lavoro più vecchia di quella che ho.
   */
  suspend fun importRubrica(accountId: String, field: String, version: Long, keyFor: (Int) -> ByteArray?) {
    mutex.withLock { local { st -> importState(st, accountId, field, version, keyFor) } }
    changed()
  }

  private fun importState(st: PeopleState, accountId: String, field: String, version: Long, keyFor: (Int) -> ByteArray?) {
    val envelope = dev.antigravity.fluidengine.account.crypto.PampaEnvelope.parseField(field)
    val key = keyFor(envelope.epoch) ?: throw dev.antigravity.fluidengine.account.crypto.PampaCryptoException("manca K_com(rubrica) dell'epoca ${envelope.epoch}")
    val copy = PeopleState.fromJson(Json.parseToJsonElement(envelope.open(key, rubricaAad(accountId, version)).decodeToString()).jsonObject)
    if (version < st.importedRubrica) {
      throw dev.antigravity.fluidengine.account.crypto.PampaCryptoException("copia della rubrica più vecchia di quella già ripresa ($version < ${st.importedRubrica})")
    }
    for ((code, at) in copy.removedContacts) {
      tombstone(st, code, at)
      st.contacts[code]?.let { if (it.addedAt <= at) st.contacts.remove(code) }
    }
    for ((k, c) in copy.contacts) {
      if (buried(st, c)) continue
      val mine = st.contacts[k]
      if (mine != null && !mine.card.root.contentEquals(c.card.root)) continue
      if ((mine?.lastActivity ?: -1) <= c.lastActivity) st.contacts[k] = if (mine == null) c else c.copy(card = fresherCard(mine.card, c.card))
    }
    st.blocked += copy.blocked
    // F8.132 · Passo 6 · I segni d'uscita della copia (il più nuovo vince, gli ex membri si sommano): un gruppo con
    // l'uscita definitiva non torna dalla copia (§ 3.8 punto 9).
    for ((k, m) in copy.groupMarks) st.groupMarks[k] = GroupMarks.merge(st.groupMarks[k], m)
    for ((k, g) in copy.groups) if (!GroupMarks.definitive(st.groupMarks[k])) st.groups.putIfAbsent(k, g)
    for ((k, sp) in copy.spaces) st.spaces.putIfAbsent(k, sp)
    st.importedRubrica = version
    st.restarted = false
    save(st)
  }

  private fun rubricaAad(accountId: String, version: Long) =
    dev.antigravity.fluidengine.account.crypto.PampaLabels.recordAad(accountId, PersonaStore.STORE_PACKAGE, "rubrica", "contatti", version)

  // --- Per gli spazi e il provider dello Store --------------------------------------------------------------------

  /** Una CDXB di [payload] per il contatto [code], in coda: per le chiavi degli spazi (`SharedSpaces`). */
  internal suspend fun sendCdxb(code: String, payload: JsonObject, priority: EnvelopePriority = EnvelopePriority.NORMAL) = mutex.withLock {
    local { st ->
      val c = checkNotNull(st.contacts[code]?.takeIf { it.accepted }) { "$code non è un contatto" }
      enqueue(st, OutEnvelope(c.card.mailbox, seal(identity(), c.card, payload), token = c.theirToken, priority = priority), "busta a $code")
      save(st)
    }
    flushLocked()
  }

  /**
   * Un cambio dello stato fatto da fuori (lo smistamento, gli spazi, la vicinanza), salvato. F8.126b: [block] gira
   * dentro la serratura breve e non può aspettare (né la rete né un'altra serratura): niente ascoltatori lì dentro.
   */
  internal suspend fun <T> edit(block: (PeopleState) -> T): T = mutex.withLock {
    local { st ->
      val r = block(st)
      save(st)
      r
    }
  }

  internal val peopleApi: PeopleApi get() = api

  /** La rubrica di [code] va agli altri miei dispositivi (dopo un'aggiunta di persona, per esempio). */
  internal suspend fun syncContact(code: String) {
    mutex.withLock {
      local { st ->
        st.contacts[code]?.let { queueRubricaSync(st, identity(), it) }
        save(st)
      }
      flushLocked()
    }
    changed()
  }

  // --- Gli attrezzi -----------------------------------------------------------------------------------------------

  /** Un gettone nuovo da dare: la sua impronta va in coda (R2), e parte prima della busta che lo porta. */
  private fun newDeliveryToken(st: PeopleState): String {
    val token = PeoplePrints.newToken()
    st.pendingPrints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(PampaBase64.decode(token)))
    return token
  }

  /** Per la vicinanza: il gettone nato lì, in coda come gli altri (R2). */
  internal fun queueDeliveryPrint(st: PeopleState, token: String) {
    st.pendingPrints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(PampaBase64.decode(token)))
  }

  private fun seal(me: PersonIdentity, to: PersonCard, payload: JsonObject): String = seal(me, CdxbRecipient.of(to), payload)

  private fun seal(me: PersonIdentity, to: CdxbRecipient, payload: JsonObject): String =
    PampaBase64.encode(Cdxb.seal(me.work, me.mailbox, me.card, to, payload))

  /** La rubrica va anche agli altri miei dispositivi: una CDXB a me stesso, a priorità normale. */
  private fun queueRubricaSync(st: PeopleState, me: PersonIdentity, c: Contact) {
    st.rubricaVersion++
    queueSelf(st, me, buildJsonObject { put("t", "rubrica"); put("contact", PeopleState.contactJson(c)) }, EnvelopePriority.NORMAL)
  }

  private fun queueSelf(st: PeopleState, me: PersonIdentity, payload: JsonObject, priority: EnvelopePriority) {
    enqueue(st, selfEnvelope(st, me, payload, priority).first, "ai miei dispositivi")
  }

  /** Una CDXB a me stesso, chiusa e firmata adesso, col segno di questo dispositivo, e il suo peso in byte (M-44). */
  private fun selfEnvelope(st: PeopleState, me: PersonIdentity, payload: JsonObject, priority: EnvelopePriority): Pair<OutEnvelope, Int> {
    val body = JsonObject(payload + mapOf("origin" to JsonPrimitive(st.deviceTag)))
    val data = Cdxb.seal(me.work, me.mailbox, me.card, CdxbRecipient(me.mailbox, me.card.work.enc, me.card.work.epoch), body)
    return OutEnvelope(me.mailbox, PampaBase64.encode(data), priority = priority) to data.size
  }

  /** M-44 · La `copia` di un contenuto con il suo `mid` e la sua ora, per [to] (casella o gruppo); [m] è ciò che è partito. */
  private fun copyOf(content: JsonObject, to: String, m: JsonObject): JsonObject {
    val mid = requireNotNull(ChatTypes.midOf(content)) { "la copia vuole un contenuto con un mid" }
    val at = (content["at"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: clock()
    return ChatTypes.copia(mid, at, to, m)
  }

  /**
   * M-44 · La chiave del filtro delle buste: casella di chi manda + filo + id della busta, ridotta a 16 byte (SHA-256)
   * perché il file dello stato non cresca. Due mittenti con lo stesso id di busta passano tutti e due.
   */
  private fun seenKey(from: String, thread: String, id: String): String =
    PampaBase64.encode(PampaCrypto.sha256("$from|$thread|$id".toByteArray(Charsets.UTF_8)).copyOf(16))

  /** Già presa? Le voci di prima di M-44 sono l'id della busta da solo: valgono ancora, finché escono dal tetto. */
  private fun seen(st: PeopleState, from: String, thread: String, id: String): Boolean =
    seenKey(from, thread, id) in st.seenMessages || id in st.seenMessages

  private fun json(bytes: ByteArray): JsonObject = runCatching { Json.parseToJsonElement(bytes.decodeToString()) as JsonObject }.getOrNull() ?: throw PeopleDetected("contenuto illeggibile")

  companion object {
    private const val MAX_PAGES = 50
    /** F8.132 · Il segno delle buste di gruppo nella coda in uscita: dopo c'è l'id del gruppo. */
    internal const val GROUP_LABEL = "gruppo "
    /** F8.132 · La nota per `PeopleGroups` di una busta di gruppo chiusa con un'epoca che non conosco. */
    internal const val GROUP_EPOCH_NOTE = "epoca-nuova"
    private const val DAY_MS = 86_400_000L
    /** Le lapidi dei contatti tolti viaggiano anche nella copia (R2): un telefono che la riprende non li rimette. */
    private val RUBRICA_KEYS = setOf("v", "contacts", "blocked", "groups", "spaces", "removed", "groupMarks")
    /** M-44 · Gli scarti per firma in un giorno, nello stesso gruppo, che fanno scattare `integrity`. */
    private const val INTEGRITY_DISCARDS = 3
    /** M-44 · Le chiavi per firmare di prima che tengo per ogni membro, per i messaggi arrivati tardi. */
    private const val OLDER_KEYS = 4
    private const val RETRY_OFFLINE_MS = 60_000L
    private const val RETRY_BASE_MS = 5_000L
    /** F8.126 · Dopo 7 giorni una consegna della Chat che aspetta fallisce con `expired` (§ 1.6). */
    private const val CHAT_EXPIRY_MS = 7 * 86_400_000L

    /** F8.126b · Il segno delle buste delle letture della Chat (`letta`, `letta-mia`) nella coda in uscita. */
    internal const val READ_LABEL = "lettura della Chat"

    /** [a] è una versione più nuova di [b]? `1.2.0` contro `1.10.0`, numero per numero. */
    fun newer(a: String, b: String): Boolean {
      val x = a.split('.').map { it.toIntOrNull() ?: 0 }
      val y = b.split('.').map { it.toIntOrNull() ?: 0 }
      for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return d > 0
      }
      return false
    }
  }
}

private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.req(k: String): String = s(k) ?: throw PeopleDetected("busta senza «$k»")
private fun JsonObject.int(k: String): Int = (this[k] as? JsonPrimitive)?.intOrNull ?: throw PeopleDetected("busta senza «$k»")
