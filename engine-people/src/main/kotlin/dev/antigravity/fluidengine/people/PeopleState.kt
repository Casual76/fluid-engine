package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.readOrAbsent
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.PersonCard
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.UnrecoverableKeyException
import java.util.TreeMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Come una persona è entrata in rubrica (`progetto.md` § 3.6): di persona è verificata subito, a distanza no. */
enum class ContactVia(val wire: String) { CODE("code"), QR("qr"), LINK("link"), NEARBY("nearby"), GROUP("group") }

/** Come è stata verificata: di persona (QR, vicinanza: la chiave intera) o con le quattro parole al telefono. */
enum class VerifyMethod(val wire: String) { QR("qr"), NEARBY("nearby"), WORDS("words") }

/** La verifica, con le epoche di lavoro dei due quando è stata fatta. */
data class Verification(val method: VerifyMethod, val myEpoch: Int, val theirEpoch: Int, val at: Long)

/**
 * Lo scambio delle quattro parole con l'impegno (rapporto F10.6, il «compleanno»). Chi comincia ([committer]) tiene il
 * suo nonce e manda solo l'impegno; chi risponde manda il suo nonce; poi chi ha cominciato rivela il suo. Le parole si
 * possono mostrare solo quando ci sono i due nonce ([ready]). Vale per la coppia di epoche [myEpoch] e [theirEpoch]:
 * a un rinnovo ne comincia uno nuovo.
 */
data class WordsExchange(
  val committer: Boolean,
  val myEpoch: Int,
  val theirEpoch: Int,
  val myNonce: ByteArray,
  val theirCommit: ByteArray? = null,
  val theirNonce: ByteArray? = null,
  val revealed: Boolean = false,
) {
  val ready: Boolean get() = theirNonce != null && (!committer || revealed)
}

/** Quello che la conversazione deve dire, una volta, finché l'utente non l'ha visto. */
enum class ContactNotice(val wire: String) {
  /** «Le parole con X sono cambiate perché X ha rinnovato le chiavi»: la verifica a distanza è da rifare. */
  WORDS_CHANGED_THEIRS("words_changed_theirs"),
  /** «Le parole sono cambiate perché hai rinnovato le tue chiavi». */
  WORDS_CHANGED_MINE("words_changed_mine"),
}

/**
 * Un contatto della rubrica (`d\persone-e-sintonia.md` § 4.1): la sua scheda, i due gettoni di consegna, la
 * conversazione a epoche, come è entrato, se e come è verificato. La rubrica sta in classe consegna; la copia per gli
 * altri tuoi dispositivi viaggia in una CDXB a te stesso.
 */
data class Contact(
  val card: PersonCard,
  /** Il gettone che **lui** mi ha dato: lo uso per scrivergli. `null` finché non accetta. */
  val theirToken: String?,
  /** Il gettone che **io** gli ho dato: la mia casella ne tiene l'impronta. */
  val myToken: String,
  val chatId: String,
  val chatKeys: Map<Int, ByteArray>,
  val chatEpoch: Int,
  val via: ContactVia,
  val verification: Verification? = null,
  val words: WordsExchange? = null,
  val notice: ContactNotice? = null,
  val nickname: String? = null,
  val addedAt: Long = 0,
  val lastActivity: Long = 0,
) {
  val code: String get() = card.code
  val name: String get() = nickname ?: card.name
  val accepted: Boolean get() = theirToken != null
}

/** Una richiesta arrivata, da accettare, ignorare o bloccare. Porta solo la scheda e un saluto. */
data class IncomingRequest(
  val n: Long,
  val card: PersonCard,
  val greeting: String,
  val token: String,
  val chatId: String,
  val chatKey: ByteArray,
  /** Come è arrivata, per il server: `qr`, `link`, `group` (un invito), o `null` (col codice). */
  val via: String?,
  val invite: String?,
  val wordsCommit: ByteArray?,
  /** La prova di aver visto il mio QR: se torna, la persona è verificata anche per me. */
  val qrProof: String?,
  val at: Long,
)

/**
 * Un membro di un gruppo come lo conosce l'amministratore: niente codice da mostrare agli altri (P3).
 *
 * F10.16 · M-44 · [sig] è la firma della sua radice sulle sue chiavi di lavoro (la stessa della scheda): viaggia nello
 * stato `gruppo`, e chi lo riceve controlla ogni membro (`GroupMemberKeys`). [keysAt] e [older] restano su questo
 * telefono: l'epoca del gruppo in cui ho saputo delle chiavi di adesso, e le chiavi per firmare di prima (epoca →
 * pubblica), per un messaggio partito prima del rinnovo e arrivato tardi (§ 2.4).
 */
data class GroupMember(
  val name: String,
  val code: String,
  val mailbox: String,
  val root: String,
  val enc: String,
  val sign: String,
  val workEpoch: Int,
  val token: String,
  val sig: String? = null,
  val keysAt: Int = 0,
  val older: Map<Int, String> = emptyMap(),
)

data class PeopleGroup(
  val id: String,
  val name: String,
  val admin: String,
  val epoch: Int,
  val keys: Map<Int, ByteArray>,
  val members: Map<String, GroupMember>,
  val myToken: String,
)

/** Un invito che ho dato io (QR, link, gruppo): solo io so che è mio. Il segreto del QR non va mai al server. */
data class GivenInvite(val token: String, val kind: String, val group: String? = null, val qrSecret: ByteArray? = null, val expiresAt: Long = 0)

/**
 * Una busta già chiusa e firmata nella coda in uscita (critica M3): si riprova da sola, senza chiavi.
 *
 * F8.126 (M-20) · [mid]: il messaggio della Chat a cui appartiene la busta, scritto accanto (§ 3.1). Serve a rimettere
 * d'accordo l'archivio della Chat e la coda all'avvio, e a dire a Mail com'è andata la consegna.
 *
 * F8.126b · [staged]: una busta della Chat **provvisoria**, che lo svuotamento non vede finché il gestore della Chat non
 * passa il punto d'uscita (§ 1.2) e non la conferma; all'avvio la riconciliazione toglie quelle rimaste.
 *
 * F8.126c · [chat]: una busta **del gestore della Chat** (il messaggio, la `letta`, la `letta-mia`), anche senza `mid`.
 * Senza il guardiano della coda nessuna parte. Le buste scritte prima di F8.126c non lo hanno: per loro vale il `mid`.
 */
data class OutboxItem(val id: String, val envelope: OutEnvelope, val group: Boolean, val attempts: Int, val notBefore: Long, val createdAt: Long, val label: String, val mid: String? = null, val staged: Boolean = false, val chat: Boolean = false) {
  /** F8.126c · Una busta della Chat: col `mid` (anche quelle di prima di F8.126c) o segnata [chat]. */
  val forChat: Boolean get() = mid != null || chat
}

/**
 * Un'impronta da aggiungere ([add]) o togliere nella mia casella, in coda come le buste (R2, regola R6 «prima
 * offline»): bloccare, togliere, un gettone nuovo valgono subito sul telefono, e il server lo sa appena torna la rete.
 * La coda le manda **prima** delle buste, così un gettone è già nella casella quando l'altro lo usa.
 */
internal data class PrintOp(val add: Boolean, val kind: String, val print: String)

/**
 * Una PMX1 arrivata prima della sua chiave (R2): un contatto o un membro di un gruppo ha scritto con un'epoca della
 * conversazione che non ho ancora, perché la busta «chiave-chat» (o lo stato del gruppo) è in ritardo. È già cifrata:
 * resta così finché la chiave arriva, al massimo [PeopleState.WAITING_DAYS] giorni.
 */
internal data class WaitingMessage(
  val n: Long,
  val from: String,
  val data: String,
  val at: Long,
  /**
   * F10.16 · M-44 · La busta chiede uno Store più nuovo ([minStore]): non si consuma, resta chiusa qui e si riapre
   * quando lo Store si aggiorna, coi dati che servono a ritirarla di nuovo ([kind], [via], [priority], [sentAt]).
   */
  val minStore: String? = null,
  val kind: String? = null,
  val via: String? = null,
  val priority: String? = null,
  val sentAt: Long? = null,
)

/**
 * F8.132 · M-26 · Una busta dei gruppi presa dal ritiro e lasciata a `PeopleGroups` (le forme `CDXB` di § 3.8, l'`invito-gruppo`
 * di un contatto, o il segno di una busta di gruppo chiusa con un'epoca che non conosco). Si salva insieme al cursore,
 * come le consegne per le app (R1), e la toglie `PeopleGroups` quando l'ha smistata: il ritiro non chiama mai la rete né
 * la serratura di un gruppo. [card] è la scheda verificata di chi la manda (`null` per i segni fatti qui).
 */
internal data class GroupNote(val key: String, val n: Long, val from: String, val card: PersonCard?, val payload: JsonObject, val at: Long)

/** La scheda più nuova fra due della stessa persona: epoca di lavoro più alta, a pari epoca l'ora più recente (R2). */
internal fun fresherCard(kept: PersonCard, incoming: PersonCard): PersonCard =
  if (incoming.work.epoch > kept.work.epoch || (incoming.work.epoch == kept.work.epoch && incoming.at > kept.at)) incoming else kept

/**
 * Una cosa arrivata per un'app (`share.received`): già aperta dallo Store, con chi la manda e quando. [app] è il
 * pacchetto che la deve mostrare; [payload] è quello che l'app ha preparato (link, copia, oggetto vivo).
 */
data class InboxItem(
  val id: String,
  val app: String,
  val from: String,
  val kind: String,
  val title: String,
  val payload: JsonObject,
  val at: Long,
  val thread: String,
  val notified: Boolean = false,
  val hidden: Boolean = false,
  /** Le risposte rimaste attaccate alla cosa, senza Pampa Mail (`progetto.md` § 3.7). */
  val replies: List<JsonObject> = emptyList(),
  /** Una risposta a una cosa che avevo mandato io: l'id che le avevo dato. */
  val inReplyTo: String? = null,
)

/**
 * Tutto quello che lo Store sa delle persone, tranne la persona (che sta in [PersonaStore]): la rubrica, le richieste,
 * i bloccati, i gruppi, gli inviti, la coda in uscita, il punto di ritiro di questo dispositivo, le cose arrivate per
 * le app. Un file solo, chiuso in classe consegna.
 */
class PeopleState {
  val contacts = TreeMap<String, Contact>()
  val requests = TreeMap<Long, IncomingRequest>()
  val blocked = sortedSetOf<String>()
  /**
   * I gruppi come li usano i messaggi (chiavi delle epoche, membri coi gettoni). F8.132: li scrive `PeopleGroups`
   * dall'ultimo atto valido della fila; lo stato del gruppo non viaggia più in una busta.
   */
  val groups = TreeMap<String, PeopleGroup>()
  val invites = TreeMap<String, GivenInvite>()
  /** F8.132 · Le buste dei gruppi prese dal ritiro e non ancora smistate da `PeopleGroups` ([GroupNote]). */
  internal val groupNotes = ArrayList<GroupNote>()
  val outbox = ArrayList<OutboxItem>()
  val inbox = ArrayList<InboxItem>()
  /** Gli id dei messaggi già presi (PMX1): lo stesso messaggio non entra due volte. */
  val seenMessages = LinkedHashSet<String>()
  /** I dispositivi che non mostrano più «Da X» in un'app: `app|codice`. */
  val mutedInApps = sortedSetOf<String>()
  /**
   * Le consegne del ritiro ancora da smistare alle app (R1): le cose condivise, «I tuoi dispositivi», le richieste e
   * le buste per uno Store più nuovo ([forApps]). Il ritiro le scrive nello stesso salvataggio del cursore e degli id
   * visti, e `PeopleDispatcher` le toglie nello stesso salvataggio della posta: un errore alla pagina dopo, la scadenza
   * del campanello o un riavvio a metà non le perdono.
   */
  val undispatched = ArrayList<PeopleEvent>()
  /** Gli spazi condivisi di cui ho la chiave (`SharedSpaces`), così come arrivano: id → stato. */
  val spaces = TreeMap<String, JsonObject>()
  /** Le impronte della casella ancora da dire al server, nell'ordine (R2). */
  internal val pendingPrints = ArrayList<PrintOp>()
  /**
   * Le lapidi dei contatti tolti (R2): codice → quando l'ho tolto. Una rubrica di un altro mio dispositivo, o una copia
   * del server, non fa tornare un contatto aggiunto prima di quell'ora; uno aggiunto di nuovo dopo sì. Restano
   * [TOMBSTONE_DAYS] giorni, come le pietre tombali della sincronizzazione.
   */
  internal val removedContacts = TreeMap<String, Long>()
  /**
   * Le PMX1 che aspettano la loro chiave (R2), dalla più vecchia; da M-44 anche i messaggi di gruppo firmati con
   * un'epoca di lavoro che non conosco ancora, e le buste per uno Store più nuovo.
   */
  internal val waitingMessages = ArrayList<WaitingMessage>()
  /** F10.16 · M-44 · Gli scarti per firma (e gli stati scartati) di ogni gruppo nelle ultime 24 ore, e l'ultimo avviso. */
  internal val groupDiscards = TreeMap<String, MutableList<Long>>()
  internal val integrityAt = TreeMap<String, Long>()
  /** F8.132 · Passo 6 · I segni d'uscita e gli ex membri dei gruppi (`GroupMarks`): viaggiano nella copia della rubrica. */
  internal val groupMarks = TreeMap<String, JsonObject>()
  /** La versione dell'ultima copia della rubrica ripresa dal server: una più vecchia non si riprende (R2). */
  internal var importedRubrica: Long = 0
  /**
   * R39.5 · IA-1 · Questo stato è ripartito da vuoto perché quello di prima non si apriva più, e la rubrica non è ancora
   * stata ripresa dal server: finché è vero non la si carica sopra quella buona ([PeopleClient.exportRubrica]).
   */
  internal var restarted: Boolean = false
  var cursor: Long = 0
  var rubricaVersion: Long = 0
  /** Un nome casuale di questo dispositivo: le buste a me stesso che ho mandato io non le riapplico. */
  var deviceTag: String = PampaBase64.encode(dev.antigravity.fluidengine.account.crypto.PampaCrypto.random(9))
  /** Il sale degli id della fila delle persone: ogni app vede id suoi, che non valgono in un'altra app. */
  var appSalt: String = PampaBase64.encode(dev.antigravity.fluidengine.account.crypto.PampaCrypto.random(32))

  fun toJson(): JsonObject = buildJsonObject {
    put("v", 1)
    put("cursor", cursor)
    put("rubricaVersion", rubricaVersion)
    put("deviceTag", deviceTag)
    put("appSalt", appSalt)
    putJsonObject("spaces") { spaces.forEach { (k, v) -> put(k, v) } }
    putJsonArray("contacts") { contacts.values.forEach { add(contactJson(it)) } }
    putJsonArray("requests") { requests.values.forEach { add(requestJson(it)) } }
    putJsonArray("blocked") { blocked.forEach { add(JsonPrimitive(it)) } }
    putJsonArray("groups") { groups.values.forEach { add(groupJson(it)) } }
    putJsonArray("groupNotes") {
      groupNotes.takeLast(GROUP_NOTES_KEEP).forEach { g ->
        add(buildJsonObject {
          put("key", g.key); put("n", g.n); put("from", g.from); g.card?.let { put("card", it.raw); put("sig", it.sig) }; put("payload", g.payload); put("at", g.at)
        })
      }
    }
    putJsonArray("invites") { invites.values.forEach { i -> add(buildJsonObject { put("token", i.token); put("kind", i.kind); i.group?.let { put("group", it) }; i.qrSecret?.let { put("secret", b(it)) }; put("expiresAt", i.expiresAt) }) } }
    putJsonArray("outbox") {
      outbox.forEach { o -> add(buildJsonObject { put("id", o.id); put("e", o.envelope.toJson(withTo = true)); put("group", o.group); put("attempts", o.attempts); put("notBefore", o.notBefore); put("createdAt", o.createdAt); put("label", o.label); o.mid?.let { put("mid", it) }; if (o.staged) put("staged", true); if (o.chat) put("chat", true) }) }
    }
    putJsonArray("inbox") { inbox.forEach { add(inboxJson(it)) } }
    putJsonArray("seen") { seenMessages.toList().takeLast(SEEN_KEEP).forEach { add(JsonPrimitive(it)) } }
    putJsonArray("muted") { mutedInApps.forEach { add(JsonPrimitive(it)) } }
    putJsonArray("undispatched") { undispatched.takeLast(UNDISPATCHED_KEEP).forEach { e -> eventJson(e)?.let { add(it) } } }
    putJsonArray("prints") { pendingPrints.forEach { p -> add(buildJsonObject { put("add", p.add); put("kind", p.kind); put("print", p.print) }) } }
    putJsonObject("removed") { removedContacts.forEach { (k, v) -> put(k, v) } }
    putJsonArray("waiting") {
      waitingMessages.forEach { w ->
        add(buildJsonObject {
          put("n", w.n); put("from", w.from); put("data", w.data); put("at", w.at)
          w.minStore?.let { put("minStore", it) }; w.kind?.let { put("kind", it) }; w.via?.let { put("via", it) }
          w.priority?.let { put("priority", it) }; w.sentAt?.let { put("sentAt", it) }
        })
      }
    }
    putJsonObject("integrity") {
      for (g in groupDiscards.keys + integrityAt.keys) putJsonObject(g) {
        putJsonArray("at") { groupDiscards[g].orEmpty().forEach { add(JsonPrimitive(it)) } }
        integrityAt[g]?.let { put("said", it) }
      }
    }
    put("importedRubrica", importedRubrica)
    if (restarted) put("restarted", true)
    if (groupMarks.isNotEmpty()) putJsonObject("groupMarks") { groupMarks.forEach { (k, v) -> put(k, v) } }
  }

  companion object {
    private const val SEEN_KEEP = 5000

    /** Un tetto per chi ritira senza mai smistare (le prove, un client senza `PeopleDispatcher`). */
    private const val UNDISPATCHED_KEEP = 500

    /** F8.132 · Le buste dei gruppi non smistate che lo stato tiene: oltre, le più vecchie (una lettura della fila le copre). */
    internal const val GROUP_NOTES_KEEP = 2000

    /** Quanto resta la lapide di un contatto tolto: 90 giorni, come le pietre tombali di `engine-sync` e del server. */
    internal const val TOMBSTONE_DAYS = 90L

    /** Le PMX1 in attesa della chiave: al massimo 100, 1 MiB in tutto, 30 giorni (quanto la casella tiene una busta). */
    internal const val WAITING_MAX = 100
    internal const val WAITING_MAX_BYTES = 1 shl 20
    internal const val WAITING_DAYS = 30L

    fun fromJson(o: JsonObject): PeopleState = PeopleState().apply {
      cursor = o.long("cursor")
      rubricaVersion = o.long("rubricaVersion")
      o.opt("deviceTag")?.let { deviceTag = it }
      o.opt("appSalt")?.let { appSalt = it }
      (o["spaces"] as? JsonObject)?.forEach { (k, v) -> spaces[k] = v.jsonObject }
      o.arr("contacts").forEach { val c = contact(it.jsonObject); contacts[c.code] = c }
      o.arr("requests").forEach { val r = request(it.jsonObject); requests[r.n] = r }
      o.arr("blocked").forEach { blocked += (it as JsonPrimitive).content }
      o.arr("groups").forEach { val g = group(it.jsonObject); groups[g.id] = g }
      o.arr("groupNotes").forEach {
        val g = it.jsonObject
        val card = g.opt("card")?.let { raw -> PersonCard.verify(raw, g.str("sig")) }
        groupNotes += GroupNote(g.str("key"), g.long("n"), g.str("from"), card, g["payload"]!!.jsonObject, g.long("at"))
      }
      o.arr("invites").forEach { val i = it.jsonObject; invites[i.str("token")] = GivenInvite(i.str("token"), i.str("kind"), i.opt("group"), i.opt("secret")?.let(::d), i.long("expiresAt")) }
      o.arr("outbox").forEach {
        val i = it.jsonObject
        outbox += OutboxItem(i.str("id"), OutEnvelope.fromJson(i["e"]!!.jsonObject), i.bool("group"), i.long("attempts").toInt(), i.long("notBefore"), i.long("createdAt"), i.opt("label") ?: "", i.opt("mid"), i.bool("staged"), i.bool("chat"))
      }
      o.arr("inbox").forEach { inbox += inboxItem(it.jsonObject) }
      o.arr("seen").forEach { seenMessages += (it as JsonPrimitive).content }
      o.arr("muted").forEach { mutedInApps += (it as JsonPrimitive).content }
      // Dopo le richieste: una richiesta da annunciare si ritrova lì.
      o.arr("undispatched").forEach { e -> event(this, e.jsonObject)?.let { undispatched += it } }
      o.arr("prints").forEach { val p = it.jsonObject; pendingPrints += PrintOp(p.bool("add"), p.str("kind"), p.str("print")) }
      (o["removed"] as? JsonObject)?.forEach { (k, v) -> removedContacts[k] = (v as? JsonPrimitive)?.longOrNull ?: 0L }
      o.arr("waiting").forEach {
        val w = it.jsonObject
        waitingMessages += WaitingMessage(w.long("n"), w.str("from"), w.str("data"), w.long("at"), w.opt("minStore"), w.opt("kind"), w.opt("via"), w.opt("priority"), (w["sentAt"] as? JsonPrimitive)?.longOrNull)
      }
      (o["integrity"] as? JsonObject)?.forEach { (g, v) ->
        val i = v.jsonObject
        i.arr("at").mapNotNull { (it as? JsonPrimitive)?.longOrNull }.takeIf { it.isNotEmpty() }?.let { groupDiscards[g] = it.toMutableList() }
        (i["said"] as? JsonPrimitive)?.longOrNull?.let { integrityAt[g] = it }
      }
      importedRubrica = o.long("importedRubrica")
      restarted = o.bool("restarted")
      (o["groupMarks"] as? JsonObject)?.forEach { (k, v) -> (v as? JsonObject)?.let { groupMarks[k] = it } }
    }

    private fun eventJson(e: PeopleEvent): JsonObject? = when (e) {
      is PeopleEvent.Message -> buildJsonObject {
        put("k", "m"); put("n", e.n); put("code", e.code); put("thread", e.thread); put("payload", e.payload); put("id", e.messageId)
        e.group?.let { put("group", it) }
        if (e.from.isNotEmpty()) put("from", e.from)
      }
      is PeopleEvent.FromMyDevices -> buildJsonObject { put("k", "d"); put("n", e.n); put("payload", e.payload) }
      // La richiesta intera sta già in [requests].
      is PeopleEvent.Request -> buildJsonObject { put("k", "r"); put("n", e.n) }
      is PeopleEvent.TooNew -> buildJsonObject { put("k", "t"); put("n", e.n); put("minStore", e.minStore) }
      // F8.126 · Per il gestore della Chat: le copie e le letture dei miei dispositivi, le buste che lo Store non sa aprire.
      is PeopleEvent.MyCopy -> buildJsonObject {
        put("k", "c"); put("n", e.n); put("to", e.to); put("payload", e.payload)
        e.group?.let { put("group", it) }
      }
      is PeopleEvent.MyRead -> buildJsonObject {
        put("k", "l"); put("n", e.n); put("to", e.to)
        putJsonArray("refs") { e.refs.forEach { r -> add(buildJsonObject { put("a", r.a); put("id", r.id) }) } }
      }
      is PeopleEvent.Unknown -> buildJsonObject {
        put("k", "u"); put("n", e.n); put("from", e.from); put("thread", e.thread)
        e.group?.let { put("group", it) }
        e.type?.let { put("type", it) }
      }
      else -> null
    }

    private fun event(st: PeopleState, o: JsonObject): PeopleEvent? = when (o.opt("k")) {
      "m" -> PeopleEvent.Message(o.long("n"), o.str("code"), o.str("thread"), o["payload"]!!.jsonObject, o.str("id"), o.opt("group"), o.opt("from") ?: "")
      "d" -> PeopleEvent.FromMyDevices(o.long("n"), o["payload"]!!.jsonObject)
      "r" -> st.requests[o.long("n")]?.let { PeopleEvent.Request(it.n, it) }
      "t" -> PeopleEvent.TooNew(o.long("n"), o.str("minStore"))
      "c" -> PeopleEvent.MyCopy(o.long("n"), o.str("to"), o["payload"]!!.jsonObject, o.opt("group"))
      "l" -> PeopleEvent.MyRead(o.long("n"), o.str("to"), o.arr("refs").map { r -> r.jsonObject.let { ChatTypes.ReadRef(it.str("a"), it.str("id")) } })
      "u" -> PeopleEvent.Unknown(o.long("n"), o.str("from"), o.str("thread"), o.opt("group"), o.opt("type"))
      else -> null
    }

    fun contactJson(c: Contact): JsonObject = buildJsonObject {
      put("card", c.card.raw)
      put("sig", c.card.sig)
      c.theirToken?.let { put("theirToken", it) }
      put("myToken", c.myToken)
      put("chatId", c.chatId)
      putJsonObject("chat") { c.chatKeys.forEach { (e, k) -> put(e.toString(), b(k)) } }
      put("chatEpoch", c.chatEpoch)
      put("via", c.via.wire)
      c.verification?.let { v -> putJsonObject("verified") { put("method", v.method.wire); put("myEpoch", v.myEpoch); put("theirEpoch", v.theirEpoch); put("at", v.at) } }
      c.words?.let { w ->
        putJsonObject("words") {
          put("committer", w.committer); put("myEpoch", w.myEpoch); put("theirEpoch", w.theirEpoch); put("myNonce", b(w.myNonce))
          w.theirCommit?.let { put("theirCommit", b(it)) }; w.theirNonce?.let { put("theirNonce", b(it)) }; put("revealed", w.revealed)
        }
      }
      c.notice?.let { put("notice", it.wire) }
      c.nickname?.let { put("nickname", it) }
      put("addedAt", c.addedAt)
      put("lastActivity", c.lastActivity)
    }

    fun contact(o: JsonObject): Contact = Contact(
      card = PersonCard.verify(o.str("card"), o.str("sig")),
      theirToken = o.opt("theirToken"),
      myToken = o.str("myToken"),
      chatId = o.str("chatId"),
      chatKeys = (o["chat"] as JsonObject).entries.associate { it.key.toInt() to d((it.value as JsonPrimitive).content) },
      chatEpoch = o.long("chatEpoch").toInt(),
      via = ContactVia.entries.first { it.wire == o.str("via") },
      verification = (o["verified"] as? JsonObject)?.let { v -> Verification(VerifyMethod.entries.first { it.wire == v.str("method") }, v.long("myEpoch").toInt(), v.long("theirEpoch").toInt(), v.long("at")) },
      words = (o["words"] as? JsonObject)?.let { w -> WordsExchange(w.bool("committer"), w.long("myEpoch").toInt(), w.long("theirEpoch").toInt(), d(w.str("myNonce")), w.opt("theirCommit")?.let(::d), w.opt("theirNonce")?.let(::d), w.bool("revealed")) },
      notice = o.opt("notice")?.let { n -> ContactNotice.entries.firstOrNull { it.wire == n } },
      nickname = o.opt("nickname"),
      addedAt = o.long("addedAt"),
      lastActivity = o.long("lastActivity"),
    )

    private fun requestJson(r: IncomingRequest): JsonObject = buildJsonObject {
      put("n", r.n); put("card", r.card.raw); put("sig", r.card.sig); put("greeting", r.greeting); put("token", r.token); put("chatId", r.chatId); put("chatKey", b(r.chatKey))
      r.via?.let { put("via", it) }; r.invite?.let { put("invite", it) }; r.wordsCommit?.let { put("wordsCommit", b(it)) }; r.qrProof?.let { put("qrProof", it) }; put("at", r.at)
    }

    private fun request(o: JsonObject) = IncomingRequest(o.long("n"), PersonCard.verify(o.str("card"), o.str("sig")), o.str("greeting"), o.str("token"), o.str("chatId"), d(o.str("chatKey")), o.opt("via"), o.opt("invite"), o.opt("wordsCommit")?.let(::d), o.opt("qrProof"), o.long("at"))

    /** Un membro come viaggia nello stato `gruppo`: da M-44 con [GroupMember.sig] (contratto `people.chat`). */
    fun memberJson(m: GroupMember): JsonObject = buildJsonObject {
      put("name", m.name); put("code", m.code); put("mailbox", m.mailbox); put("root", m.root); put("enc", m.enc); put("sign", m.sign); put("workEpoch", m.workEpoch); put("token", m.token)
      m.sig?.let { put("sig", it) }
    }

    fun member(o: JsonObject) = GroupMember(
      o.str("name"), o.str("code"), o.str("mailbox"), o.str("root"), o.str("enc"), o.str("sign"), o.long("workEpoch").toInt(), o.str("token"),
      sig = o.opt("sig"),
      keysAt = o.long("keysAt").toInt(),
      older = (o["older"] as? JsonObject)?.entries?.mapNotNull { (e, k) -> e.toIntOrNull()?.let { it to (k as JsonPrimitive).content } }?.toMap().orEmpty(),
    )

    /** Un membro come sta nel file dello stato: quello che viaggia, più quello che resta qui (M-44). */
    private fun localMemberJson(m: GroupMember): JsonObject = JsonObject(
      memberJson(m) + buildJsonObject {
        if (m.keysAt != 0) put("keysAt", m.keysAt)
        if (m.older.isNotEmpty()) putJsonObject("older") { m.older.forEach { (e, k) -> put(e.toString(), k) } }
      },
    )

    /**
     * Lo stato `gruppo` di M-44 (`group`, `name`, `epoch`, `keys`, `members` con `sig`). F8.132: non viaggia più in una
     * busta (lo stato vero è l'atto della fila); resta per i vettori di M-44, che non cambiano.
     */
    fun groupStateJson(g: PeopleGroup): JsonObject = buildJsonObject {
      put("t", "gruppo")
      put("group", g.id)
      put("name", g.name)
      put("epoch", g.epoch)
      putJsonObject("keys") { g.keys.forEach { (e, k) -> put(e.toString(), b(k)) } }
      putJsonArray("members") { g.members.values.forEach { add(memberJson(it)) } }
    }

    private fun groupJson(g: PeopleGroup): JsonObject = buildJsonObject {
      put("id", g.id); put("name", g.name); put("admin", g.admin); put("epoch", g.epoch); put("myToken", g.myToken)
      putJsonObject("keys") { g.keys.forEach { (e, k) -> put(e.toString(), b(k)) } }
      putJsonArray("members") { g.members.values.forEach { add(localMemberJson(it)) } }
    }

    private fun group(o: JsonObject) = PeopleGroup(
      o.str("id"), o.str("name"), o.str("admin"), o.long("epoch").toInt(),
      (o["keys"] as JsonObject).entries.associate { it.key.toInt() to d((it.value as JsonPrimitive).content) },
      o.arr("members").map { member(it.jsonObject) }.associateBy { it.code }, o.str("myToken"),
    )

    private fun inboxJson(i: InboxItem): JsonObject = buildJsonObject {
      put("id", i.id); put("app", i.app); put("from", i.from); put("kind", i.kind); put("title", i.title); put("payload", i.payload); put("at", i.at); put("thread", i.thread)
      put("notified", i.notified); put("hidden", i.hidden); putJsonArray("replies") { i.replies.forEach { add(it) } }
      i.inReplyTo?.let { put("inReplyTo", it) }
    }

    private fun inboxItem(o: JsonObject) = InboxItem(
      o.str("id"), o.str("app"), o.str("from"), o.str("kind"), o.str("title"), o["payload"]!!.jsonObject, o.long("at"), o.str("thread"),
      o.bool("notified"), o.bool("hidden"), o.arr("replies").map { it.jsonObject }, o.opt("inReplyTo"),
    )

    internal fun b(bytes: ByteArray) = PampaBase64.encode(bytes)
    internal fun d(text: String) = PampaBase64.decode(text)
  }
}

/**
 * Una consegna che `PeopleDispatcher` passa alle app o mostra come notifica: il ritiro la tiene finché non è smistata.
 * F8.126 · Anche le copie e le letture dei miei dispositivi e le buste sconosciute, per il gestore della Chat (§ 3.2).
 */
internal val PeopleEvent.forApps: Boolean
  get() = this is PeopleEvent.Message || this is PeopleEvent.FromMyDevices || this is PeopleEvent.Request || this is PeopleEvent.TooNew ||
    this is PeopleEvent.MyCopy || this is PeopleEvent.MyRead || this is PeopleEvent.Unknown

private fun JsonObject.str(k: String): String = (this[k] as JsonPrimitive).content
private fun JsonObject.opt(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.long(k: String): Long = (this[k] as? JsonPrimitive)?.longOrNull ?: (this[k] as? JsonPrimitive)?.intOrNull?.toLong() ?: 0L
private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull == true
private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()

/** Il file dello stato delle persone, chiuso in classe consegna ([PersonKeyRole.WORK]). */
class PeopleStateStore(private val file: File, private val vault: PersonVault) {
  @Volatile private var cached: PeopleState? = null

  /**
   * Il file dello stato che non si apriva più, messo da parte accanto all'originale (`persone.bin.rotto-<ora>`), o
   * `null` se lo stato si è sempre aperto. Succede con una chiave del Keystore persa o invalidata, o con un file
   * troncato: lo stato riparte vuoto invece di far cadere ogni chiamata. Lo Store lo dice e riprende la rubrica dalla
   * copia del server ([PeopleClient.importRubrica]). Il file non si butta mai.
   *
   * R39.5 · IA-1 · Dopo un riavvio questo torna `null`, ma lo stato ripartito lo ricorda da sé: finché non riprende la
   * copia, [PeopleClient.exportRubrica] si rifiuta di coprirla ([PeopleClient.rubricaRestarted]).
   */
  @Volatile var setAside: File? = null
    private set

  @Synchronized
  fun load(): PeopleState {
    cached?.let { return it }
    // R39.5 · IA-1 · Uno stato nuovo solo se il file non c'è davvero: se il disco non risponde esce [java.io.IOException], e
    // la chiamata dopo rilegge. Prima ripartiva vuoto, e il primo salvataggio copriva rubrica e chiavi.
    val state = readOrAbsent(file)?.let(::read) ?: PeopleState().apply { restarted = hasSetAside() }
    cached = state
    return state
  }

  /** Il file non c'è ma accanto ce n'è uno messo da parte: lo stato è ripartito e non è ancora stato salvato. */
  private fun hasSetAside(): Boolean {
    val dir = file.parentFile ?: return false
    val aside = dir.listFiles { f -> f.name.startsWith(file.name + BROKEN) } ?: return !Files.notExists(dir.toPath())
    return aside.isNotEmpty()
  }

  private fun read(bytes: ByteArray): PeopleState {
    val opened = try {
      vault.open(PersonKeyRole.WORK, bytes, AAD)
    } catch (_: UnrecoverableKeyException) {
      return quarantine()
    } catch (_: PampaCryptoException) {
      return quarantine()
    }
    return try {
      PeopleState.fromJson(Json.parseToJsonElement(opened.decodeToString()).jsonObject)
    } catch (_: Exception) {
      quarantine()
    } finally {
      opened.fill(0)
    }
  }

  private fun quarantine(): PeopleState {
    // Solo chiave persa, cifrato corrotto o formato illeggibile. Il file originale resta consultabile.
    val aside = File(file.parentFile, "${file.name}$BROKEN${System.currentTimeMillis()}")
    if (!file.renameTo(aside)) {
      file.copyTo(aside, overwrite = true)
      file.delete()
    }
    setAside = aside
    return PeopleState().apply { restarted = true }
  }

  /**
   * Scrive [state] in un colpo solo (file nuovo, poi rinomina). F8.126c: se non riesce, la memoria torna a quella del
   * disco (alla lettura dopo): un cambio non scritto non vale, come nell'archivio della Chat. Chi aveva cambiato lo
   * stato in memoria riceve l'errore.
   */
  @Synchronized
  fun save(state: PeopleState) {
    try {
      file.parentFile?.mkdirs()
      val tmp = File(file.parentFile, file.name + ".nuovo")
      tmp.writeBytes(vault.seal(PersonKeyRole.WORK, state.toJson().toString().toByteArray(), AAD))
      // R39.5 · IA-1 · Un colpo solo: se non riesce il file di prima resta, e non si toglie per riprovare.
      Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      cached = state
    } catch (x: Throwable) {
      // Il file di prima c'è: la memoria torna a lui. Senza (non è mai stato scritto) la memoria resta com'è: è l'unica copia.
      if (!Files.notExists(file.toPath())) cached = null
      throw x
    }
  }

  /** Rilegge dal disco: un altro processo (il campanello in sottofondo) può averlo cambiato. */
  @Synchronized
  fun reload(): PeopleState {
    cached = null
    return load()
  }

  @Synchronized
  fun wipe() {
    // Anche i file messi da parte ([setAside]): l'uscita toglie tutto.
    val aside = file.parentFile?.listFiles { f -> f.name.startsWith(file.name + BROKEN) }.orEmpty()
    for (f in listOf(file) + aside) eraseFile(f)
    cached = null
  }

  private companion object {
    val AAD = "pampa/v1/persone|stato".toByteArray()
    const val BROKEN = ".rotto-"
  }
}
