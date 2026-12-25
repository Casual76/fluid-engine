package dev.antigravity.fluidengine.people.store

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.chat.SealRite.Act
import dev.antigravity.fluidengine.account.chat.SealRite.Facts
import dev.antigravity.fluidengine.account.chat.SealRite.Shown
import dev.antigravity.fluidengine.account.chat.SealRite.State
import dev.antigravity.fluidengine.account.chat.SealRite.Who
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealDescriptor
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.foundation.readOrAbsent
import dev.antigravity.fluidengine.people.Contact
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * F8.115 · M-41 · **Il rito della parola e i sigilli, nello Store** (progetto del canale della Chat, § 3.9, § 1.5, § 1.6).
 *
 * - I metodi `chat.seal.begin`, `enter`, `open`, `forget`, `remove` ([handle]), con le risposte del § 1.5 (senza `g`:
 *   lo mette il gestore della Chat, M-20). La parola entra, serve ad Argon2id e **non resta scritta da nessuna
 *   parte**; non entra nei registri.
 * - Gli stati del rito (proposto, attivo, annullato, tolto) **su tutti i dispositivi della persona**: ogni busta del rito
 *   va all'altra persona con la sua `copia` ai miei dispositivi, e ogni dispositivo sa lo stato e ha il descrittore,
 *   senza la chiave.
 * - **Le chiavi dei sigilli** stanno in un file chiuso con la cassaforte della persona, nella classe delle chiavi di
 *   lavoro ([PersonKeyRole.WORK]: si apre dal primo sblocco). Non entrano nella copia della rubrica e non viaggiano fra
 *   i dispositivi; Mail non le riceve mai. Il segreto degli id (M-46) dà la chiave dei descrittori.
 * - Per il gestore della Chat (M-20): [sendCheck] e [sealOutgoing] per `chat.send`, [receive] per le buste del rito, i
 *   messaggi sigillati e i messaggi in chiaro delle chat a due, [notices] per le voci `seal` della coda di Mail, [pump] a
 *   ogni giro dello Store.
 *
 * F8.115c · **I fatti invece degli stati** (`stati.md` nella cartella di consegna di F8.115, seconda versione). Lo Store
 * tiene, per ogni sigillo visto, i fatti della macchina condivisa [SealRite] (la proposta, chi dice «accettato», il via)
 * e ricalcola lo stato da lì a ogni chiamata, a ogni busta e a ogni giro: gli stessi fatti danno lo stesso stato in
 * qualunque ordine siano arrivati. Lo stesso calcolo lo usa il finto della Chat. In più:
 * - **Mentre un sigillo è proposto, niente in chiaro** (D-99 di Mail): [sendCheck] dice [SendCheck.Waiting] per tutti e
 *   due, anche con lo stato a metà.
 * - **Accettato vale solo se l'ha detto chi doveva accettare** (G5): su un mio dispositivo una proposta dell'altro è
 *   accettata solo per un fatto mio (il mio `enter`, la copia del mio «sì» o di un mio messaggio sigillato, il mio
 *   descrittore).
 * - **I rinvii**: la mia proposta una volta al giorno finché è proposta; dopo l'attivazione ancora tre volte («l'eco»,
 *   a cui chi ha il «sì» risponde col «sì»); il richiamo dove la chat è sigillata (un messaggio in chiaro arrivato, al più
 *   una volta l'ora; un messaggio sigillato arrivato o mandato, al più una volta al giorno); il via di un gesto per tre
 *   giorni; il via di ritorno solo da chi **ha** un via.
 * - **Le voci `seal`** nascono dal confronto prima/dopo di ogni cambio, anche al ripristino e allo scadere del tempo.
 * - **Il descrittore** dice un fatto: `active`, `removed`, o solo i dati (`proposed`, `ended`).
 * - **Stato e buste insieme**: `begin` ed `enter` decidono sotto il blocco **dopo** Argon2id, sullo stato di quel
 *   momento e con la generazione ricontrollata («Richiudi» o l'uscita durante una derivazione vincono). Le buste del rito
 *   passano da una coda nel file, scritta insieme ai fatti. Il limite sulla parola (una prova ogni 2 secondi, 10 l'ora,
 *   per conversazione) sta nel file e si scrive solo quando parte una derivazione; ogni scrittura toglie le finestre più
 *   vecchie di un'ora.
 *
 * F8.115d · Dopo le verifiche di Sol e Neon:
 * - **Su una mia proposta vale solo una prova controllata** (N1): un «sì» o un messaggio sigillato dell'altra persona
 *   arrivato su un mio dispositivo senza la chiave non fa accettata la mia proposta. La prova del «sì» resta da parte
 *   (al più [MAX_CLAIMS]) e si controlla quando la chiave arriva qui (`enter` con la mia parola, o un ripristino);
 *   intanto il dispositivo con la chiave che la controlla manda **la conferma**, il «sì» della mia persona sulla mia
 *   proposta, che i miei dispositivi tengono e rimandano. `enter` controlla la parola solo con la prova di chi ha
 *   proposto: una seconda parola messa dall'altra persona in un suo «sì» non apre.
 * - **La copia vera della mia proposta vince** su una proposta dell'altra persona con lo stesso nome (N3), e così il
 *   descrittore della mia persona.
 * - **I fatti nudi** si potano per ora d'arrivo qui, i tolti per primi, e un nudo non tolto non finisce fra i morti (N4).
 * - **Un descrittore con gli stessi dati di un sigillo noto** porta i suoi fatti (`active`, `removed`) dopo la parola.
 * - **Un tentativo sulla parola** si conta quando Argon2id parte davvero; una parola troppo corta non lo consuma.
 * - **La voce `waiting`** (domanda 34) e il ritorno di [receive] per `unsealed` (domanda 33).
 *
 * Le buste del rito arrivano come [PeopleEvent.Message] solo con `PeopleConfig.chatSeals` acceso nel [PeopleClient].
 */
class PeopleChatSeals(
  private val people: PeopleClient,
  private val file: File,
  private val vault: PersonVault,
  /** Di serie quella di tutto lo Store: una derivazione alla volta per tutto il processo. */
  private val derivations: SealDerivations = SealDerivations.shared,
  /** Il profilo per una proposta nuova: di serie il forte; lo Store sceglie il leggero sui telefoni deboli. */
  private val profile: () -> SealKdf = { SealKdf.STRONG },
  private val clock: () -> Long = System::currentTimeMillis,
  /** F8.115c · I tempi del rito: di serie quelli veri; i banchi li accorciano con le stesse proporzioni. */
  private val timing: SealRite.Timing = SealRite.Timing.REAL,
  /** Le voci `seal` per la coda di Mail (§ 1.6): le scrive il gestore della Chat (M-20). */
  private val notices: (SealNotice) -> Unit = {},
) {
  private val ids = PeopleChatIds(people)
  private val lock = Any()
  private val sending = Mutex()
  private var loaded: Disk? = null

  internal interface Access {
    fun <T> guarded(atExit: Boolean, block: () -> T): T
  }

  private object LocalAccess : Access {
    override fun <T> guarded(atExit: Boolean, block: () -> T): T = block()
  }

  @Volatile internal var archiveNotices: (() -> Unit)? = null

  internal fun pendingNotices(): List<Pair<String, SealNotice>> = synchronized(lock) {
    disk().chatNotices.toList()
  }

  internal fun acknowledgeNotice(id: String) {
    edit { it.chatNotices.removeAll { (key, _) -> key == id } }
  }

  /** Quante volte «Richiudi» ha toccato ogni conversazione, e quante uscite: una derivazione partita prima non rimette la chiave. */
  private val forgets = HashMap<String, Long>()
  private var wipes = 0L

  /** Solo per le prove: chiamata prima di ogni busta che esce dalla coda del rito (lì si simula un arresto). */
  internal var beforeSend: () -> Unit = {}

  /** Solo per i banchi: il nome di un sigillo nuovo (di serie 16 byte a caso; i banchi li vogliono in un ordine noto). */
  internal var newSealName: () -> String = { PampaBase64.encode(PampaCrypto.random(PampaSeals.ID_BYTES)) }

  /**
   * Una voce `seal` per Mail: [event] (`proposed`, `active`, `waiting`, `cancelled`, `removed`), il nome, il descrittore
   * chiuso. F8.115d · [sd] manca solo per un sigillo di cui qui non c'è ancora la proposta (una voce `waiting`).
   */
  data class SealNotice(val cid: String, val event: String, val s: String, val sd: String?, val notify: Boolean)

  /** Un «no» per Mail, col motivo del contratto (§ 1.5). */
  class Refused(val reason: String) : Exception(reason)

  /** Com'è la conversazione per `chat.send`. */
  sealed interface SendCheck {
    /** Non è sigillata: il messaggio parte come sempre. */
    data object Open : SendCheck

    /** È sigillata e su questo telefono c'è la chiave: il contenuto parte chiuso ([sealOutgoing]). */
    data class Sealed(val s: String) : SendCheck

    /** È sigillata e qui la chiave non c'è: `needs_word`, e **non parte niente in chiaro**. */
    data object NeedsWord : SendCheck

    /**
     * Un sigillo è proposto (D-99), o lo stato è a metà (un «sì» o un messaggio sigillato arrivati senza la proposta,
     * una proposta sostituita che aspetta il suo via): **non parte niente in chiaro**, `chat.send` risponde `not_ready`.
     */
    data object Waiting : SendCheck
  }

  // ── I metodi (§ 1.5) ─────────────────────────────────────────────────────────────────────────────────────────────

  /** `chat.seal.*`: `{ok: true, …}` oppure `{ok: false, reason}`. [request] è quella di Mail; `g` lo controlla M-20. */
  suspend fun handle(method: String, request: JsonObject?): JsonObject = handle(method, request, LocalAccess)

  internal suspend fun handle(method: String, request: JsonObject?, access: Access): JsonObject = try {
    val r = request ?: throw Refused(BAD)
    val body = when (method) {
      ChatWire.SEAL_BEGIN -> begin(r.req("cid"), r.req("word"), access)
      ChatWire.SEAL_ENTER -> enter(r.req("cid"), r.req("s"), r.req("word"), r.opt("sd"), access)
      ChatWire.SEAL_OPEN -> access.guarded(true) {
        open(r.req("cid"), r.req("s"), (r["items"] as? JsonArray ?: throw Refused(BAD)).map { it as? JsonObject ?: throw Refused(BAD) })
      }
      ChatWire.SEAL_FORGET -> access.guarded(true) { forget(r.req("cid")) }
      ChatWire.SEAL_REMOVE -> remove(r.req("cid"), access)
      else -> throw Refused("unknown_method")
    }
    JsonObject(mapOf("ok" to JsonPrimitive(true)) + body)
  } catch (e: Refused) {
    refusal(e.reason)
  } catch (_: PersonLockedException) {
    refusal("locked")
  }

  /**
   * «Sigilla questa conversazione» (solo nelle chat a due, D-70). Con la stessa parola della mia proposta in corso ridà
   * lo stesso sigillo; con un'altra ricomincia il rito e la proposta nuova sostituisce la vecchia (che riceve il suo
   * via). Con un sigillo attivo, o accettato a metà, `bad_request`: prima si toglie. La decisione si prende dopo
   * Argon2id, sullo stato di quel momento; se intanto «Richiudi» o l'uscita, `not_ready` (M8).
   */
  suspend fun begin(cid: String, word: String): JsonObject = begin(cid, word, LocalAccess)

  private suspend fun begin(cid: String, word: String, access: Access): JsonObject {
    val contact = contactFor(cid)
    if (!PampaSeals.isWordAcceptable(word)) throw Refused(BAD)
    val me = people.identity().mailbox
    val peer = contact.card.mailbox
    val peerPid = ids.pid(contact.card.root)
    var gen = 0L
    val before = access.guarded(false) {
      change(cid) { conv, _ ->
        gen = generation(cid)
        val st = state(conv)
        if (st is State.Active || st == State.Incomplete) throw Refused(BAD)
        (st as? State.Proposed)?.s?.let { conv.recs[it] }
          ?.takeIf { it.facts.author == Who.ME && it.salt != null && keyOf(cid, it.s) != null }
      }
    }
    if (before != null) {
      val again = sealKeyFor(word, before.salt!!, before.kdf!!, before.s, me, peer)
      try {
        val mine = before.proofs[me]
        val same = mine != null && PampaSeals.matches(again, before.s, me, mine)
        val reply = access.guarded(same) {
          synchronized(lock) {
            val (still, reason) = startedFrom(cid, before.s, gen)
            if (still == null) throw Refused(reason!!)
            if (same) startReply(cid, still, again) else null
          }
        }
        if (reply != null) return reply
      } finally {
        again.fill(0)
      }
    }
    val s = newSealName()
    val salt = PampaCrypto.random(PampaSeals.SALT_BYTES)
    val kdf = profile()
    val key = sealKeyFor(word, salt, kdf, s, me, peer)
    val now = clock()
    val chk = PampaSeals.proof(key, s, me)
    val proposal = ChatTypes.sigilloProposta(ChatTypes.newMid(), now, s, salt, kdf, chk)
    try {
      val outcome: Any = access.guarded(true) {
        change(cid) { conv, d ->
          // M8: «Richiudi» o l'uscita durante Argon2id vincono: niente chiave, niente busta.
          if (generation(cid) != gen) return@change NOT_READY
          // F8.115e · E la proposta da cui `begin` era partito: se intanto «Annulla» l'ha tolta, niente proposta nuova.
          if (before != null) startedFrom(cid, before.s, gen).second?.let { return@change it }
          // Un «sì» arrivato durante il calcolo ha già fatto attivo un sigillo: prima si toglie.
          val step = SealRite.begin(conv.facts(), s, now, timing) ?: return@change BAD
          val rec = Rec(s, Facts(), peer, peerPid, salt, kdf, linkedMapOf(me to chk), proposal = proposal, arrived = now)
          rec.expect = PampaSeals.proof(key, s, peer)
          conv.recs[s] = rec
          d.keys.getOrPut(cid) { LinkedHashMap() }[s] = key.copyOf()
          apply(conv, d, contact, step, now)
          // La risposta a `begin` fa da voce `proposed` per la mia proposta (come prima): le altre voci partono.
          refresh(conv, cid, quiet = Shown(s, SealRite.PROPOSED))
          if (step.acts.none { it is Act.SendProposal && it.s == s }) {
            // Due proposte insieme e vince la sua: la mia non parte, e Mail riceve subito `cancelled` per la mia.
            say(SealNotice(cid, SealRite.CANCELLED, s, sd(cid, rec, conv), notify = false))
          }
          rec
        }
      }
      if (outcome !is Rec) throw Refused(outcome as String)
      flushOutbox()
      return access.guarded(false) { startReply(cid, outcome, key) }
    } finally {
      key.fill(0)
    }
  }

  /**
   * F8.115e · Sotto il blocco: la mia proposta [s], da cui `begin` era partito alla generazione [gen], è ancora quella in
   * corso, con la sua chiave? Ridà la sua voce, o perché no: `not_ready` («Richiudi», l'uscita, «Annulla», un'altra
   * proposta) o `bad_request` (intanto un sigillo attivo, o accettato a metà).
   */
  private fun startedFrom(cid: String, s: String, gen: Long): Pair<Rec?, String?> {
    val conv = disk().convs[cid]
    val st = conv?.let { state(it) }
    return when {
      generation(cid) != gen -> null to NOT_READY
      conv != null && st == State.Proposed(s) && keyOf(cid, s) != null -> conv.recs[s] to null
      st is State.Active || st == State.Incomplete -> null to BAD
      else -> null to NOT_READY
    }
  }

  /**
   * La parola per il sigillo [s]. Senza i dati del sigillo su questo telefono serve il descrittore [sd] (dopo un
   * ripristino, o per un sigillo nato prima di questo dispositivo); senza, o con uno che non si apre, `not_ready` **senza
   * scrivere niente**. Al più una prova ogni 2 secondi e 10 l'ora per conversazione (anche dopo «Richiudi» e un
   * riavvio), contata solo quando parte la derivazione, e una derivazione alla volta. Con `match` il sigillo è **aperto
   * su questo telefono**; se era la proposta dell'altro mostrata qui (anche dopo i 7 giorni, se è detta accettata), parte
   * `sigillo-ok` con la mia prova. Il descrittore aggiunge solo fatti veri e senza tempo (`stati.md` § 6).
   *
   * F8.115d · La parola si controlla solo con la prova di chi ha proposto (N1); un descrittore vecchio, senza chi ha
   * proposto, con tutte. Con la chiave qui si controllano le prove tenute dei «sì» dell'altra persona (N1). Il descrittore
   * della mia persona con una mia proposta vince su una proposta dell'altra persona con lo stesso nome (N3); con gli stessi
   * dati di un sigillo noto porta i suoi fatti (punto 5). Una parola troppo corta è `bad_request` e non consuma un
   * tentativo; un tentativo si conta solo quando Argon2id parte davvero (punto 8).
   */
  suspend fun enter(cid: String, s: String, word: String, sd: String?): JsonObject = enter(cid, s, word, sd, LocalAccess)

  private suspend fun enter(cid: String, s: String, word: String, sd: String?, access: Access): JsonObject {
    if (!PampaSeals.isId(s)) throw Refused(BAD)
    if (!PampaSeals.isWordAcceptable(word)) throw Refused(BAD)
    val me = people.identity().mailbox
    val now = clock()
    val fromSd = sd?.let {
      // Un descrittore che non si apre (fatto a mano, di un'altra conversazione o di un'altra persona) non porta i dati
      // del sigillo: come senza descrittore.
      try {
        PampaSeals.openDescriptor(descriptorKey(), cid, s, it)
      } catch (_: PampaCryptoException) {
        null
      }
    }
    var gen = 0L
    val data = access.guarded(false) {
      change(cid) { conv, _ ->
        gen = generation(cid)
        pick(conv.recs[s]?.let { descriptorFor(it, me, null) }, fromSd, me)
      }
    } ?: throw Refused("not_ready")
    if (me !in data.boxes) throw Refused(BAD)
    val peer = data.boxes.first { it != me }
    // Il tentativo si conta sotto il blocco quando la derivazione parte davvero: non su `rate_limited` per una derivazione
    // in corso, né su `unavailable` per la memoria.
    val key = sealKeyFor(word, data.salt, data.kdf, s, me, peer) { access.guarded(false) { charge(cid) } }
    try {
      // N1 · Solo la prova di chi ha proposto: una prova messa dall'altra persona in un suo «sì» non apre.
      val proofs = data.by?.let { by -> data.proofs.filterKeys { it == by } } ?: data.proofs
      if (proofs.none { (box, chk) -> PampaSeals.matches(key, s, box, chk) }) {
        return access.guarded(true) { buildJsonObject { put("match", false) } }
      }
      val contact = contactOrNull(cid)
      val stale = access.guarded(true) {
        change(cid) { conv, d ->
          // «Richiudi» (o un'uscita) mentre Argon2id lavorava: la chiave non torna, Mail ha già cancellato ciò che aveva aperto.
          if (generation(cid) != gen) return@change true
          val known = conv.recs[s]
          // N3 · Il descrittore della mia persona con una mia proposta, su una proposta dell'altra persona con lo stesso nome.
          val taken = known != null && known.salt != null && known.facts.author == Who.PEER && data.by == me
          if (taken) takeOver(conv, d, cid, known!!)
          d.keys.getOrPut(cid) { LinkedHashMap() }[s] = key.copyOf()
          var restored = false
          if (known?.salt == null || taken) {
            // Il sigillo qui non c'era (o c'era solo un suo fatto): i dati vengono dal descrittore.
            val rec = known ?: Rec(s, Facts(), peer, data.peerPid, arrived = now).also { conv.recs[s] = it }
            rec.salt = data.salt
            rec.kdf = data.kdf
            if (rec.peerPid == null) rec.peerPid = data.peerPid
            takeProofs(rec, data, me)
            val by = data.by
            if (by != null) {
              val author = if (by == me) Who.ME else Who.PEER
              val born = data.born ?: now
              if (author == Who.ME) {
                data.proofs[me]?.let { rec.proposal = rec.proposal ?: ChatTypes.sigilloProposta(ChatTypes.newMid(), born, s, data.salt, data.kdf, it) }
              }
              apply(conv, d, contact, SealRite.restore(conv.facts(), s, author, born, data.state, now, timing), now)
              // Senza la mia prova nel descrittore la mia proposta non si può rifare: non la rimando.
              if (author == Who.ME && rec.proposal == null) rec.facts = rec.facts.copy(hasProposal = false)
              restored = true
            }
          } else if (fromSd != null && fromSd.by != null && sameProposal(data, fromSd)) {
            // Punto 5 · Un descrittore autentico con gli stessi dati di un sigillo noto: i suoi fatti veri e senza tempo
            // (`active`, `removed`) entrano anche qui.
            takeProofs(known, fromSd, me)
            val author = if (fromSd.by == me) Who.ME else Who.PEER
            apply(conv, d, contact, SealRite.restore(conv.facts(), s, author, fromSd.born ?: now, fromSd.state, now, timing), now)
            if (known.proposal == null) known.facts = known.facts.copy(hasProposal = false)
          }
          vouch(conv, d, contact, conv.recs.getValue(s), key, now)
          val step = SealRite.enter(conv.facts(), s, now, timing)
          if (step.acts.any { it is Act.SendOk }) {
            val rec = conv.recs.getValue(s)
            val chk = PampaSeals.proof(key, s, me)
            rec.proofs[me] = chk
            rec.ok = ChatTypes.sigilloOk(ChatTypes.newMid(), now, s, chk)
          }
          apply(conv, d, contact, step, now)
          // R2: una mia proposta ripresa dal descrittore e ancora proposta riparte subito; chi ha il via me lo rimanda.
          if (restored) apply(conv, d, contact, SealRite.restarted(conv.facts(), s, now, timing), now)
          false
        }
      }
      if (stale) throw Refused("not_ready")
      flushOutbox()
      return access.guarded(false) {
        buildJsonObject {
          put("match", true)
          put("gem", PampaSeals.gem(key, s))
        }
      }
    } finally {
      key.fill(0)
    }
  }

  /**
   * Apre forme chiuse di **quel** sigillo, solo se è aperto su questo telefono (altrimenti `needs_word`), al più 20.
   * Ognuna torna col suo riferimento (`cid`, `from`, `mid`, ricostruito) e si apre solo per quello: spostata su un altro
   * messaggio, un altro autore o un altro sigillo resta chiusa e non torna. Ciò che torna è ripulito come § 1.6.
   * L'autore si riconosce dal `pid` tenuto col sigillo: serve anche se il contatto non è più in rubrica. I fatti del
   * rito non cambiano qui: il messaggio sigillato li ha già portati quando è arrivato ([receive]).
   */
  fun open(cid: String, s: String, items: List<JsonObject>): JsonObject {
    if (items.isEmpty() || items.size > ChatWire.MAX_SEAL_ITEMS) throw Refused(BAD)
    val (key, rec) = synchronized(lock) { (keyOf(cid, s)?.copyOf() ?: throw Refused("needs_word")) to disk().convs[cid]?.recs?.get(s) }
    val me = people.identity().mailbox
    val fallback = if (rec?.peerPid == null) contactOrNull(cid) else null
    val peer = rec?.peer ?: fallback?.card?.mailbox
    val peerPid = rec?.peerPid ?: fallback?.let { ids.pid(it.card.root) }
    val out = ArrayList<JsonObject>()
    var used = REPLY_OVERHEAD
    var more = false
    try {
      for (item in items) {
        val ref = item["ref"] as? JsonObject ?: throw Refused(BAD)
        val blob = item.opt("blob") ?: throw Refused(BAD)
        if (ref.opt("cid") != cid) continue
        val mid = ref.opt("mid")?.takeIf(PampaSeals::isId) ?: continue
        val from = ref.opt("from") ?: continue
        val author = when {
          from == ME -> me
          peer != null && peerPid != null && from == peerPid -> peer
          else -> continue
        }
        val inner = try {
          Json.parseToJsonElement(PampaSeals.openContent(key, s, author, mid, blob).decodeToString()) as? JsonObject
        } catch (_: PampaCryptoException) {
          null
        } catch (_: IllegalArgumentException) {
          null
        } ?: continue
        if (ChatTypes.problem(inner) != null || ChatTypes.midOf(inner) != mid || ChatTypes.sealedKindOf(inner) == null) continue
        val opened = buildJsonObject {
          // Il riferimento si ricostruisce coi tre id controllati: niente di ciò che Mail ha messo in più torna indietro.
          put("ref", buildJsonObject { put("cid", cid); put("from", from); put("mid", mid) })
          put("body", mailBody(inner, me, peer, peerPid))
        }
        val size = ChatWire.itemBytes(opened)
        if (out.isNotEmpty() && used + size > ChatWire.REPLY_LIMIT_BYTES) {
          more = true
          break
        }
        used += size
        out += opened
      }
    } finally {
      key.fill(0)
    }
    return buildJsonObject {
      put("items", JsonArray(out))
      put("more", more)
    }
  }

  /**
   * «Richiudi su questo telefono»: questo Store dimentica le chiavi dei sigilli di [cid]. Restano i fatti, il
   * descrittore, il limite sulla parola e i rinvii (le buste sono già pronte). Una derivazione in corso non la riapre.
   * F8.115d · Resta anche la prova attesa delle mie proposte ([Rec.expect]): il «sì» che arriva dopo si controlla ancora
   * e parte la conferma, ma per aprire o scrivere serve di nuovo la parola.
   */
  fun forget(cid: String): JsonObject {
    edit { d ->
      d.keys.remove(cid)?.values?.forEach { it.fill(0) }
      forgets[cid] = (forgets[cid] ?: 0) + 1
    }
    return JsonObject(emptyMap())
  }

  /**
   * «Togli il sigillo», «Annulla la proposta» o «Rifiuta», per tutti e due: parte `sigillo-via` per il sigillo vivo e
   * per le proposte in attesa, scritto nella coda insieme ai fatti e rimandato per tre giorni. I messaggi vecchi restano
   * sigillati. Una proposta dell'altro che aspettava (il suo via si era perso) si vede.
   */
  suspend fun remove(cid: String): JsonObject = remove(cid, LocalAccess)

  private suspend fun remove(cid: String, access: Access): JsonObject {
    val contact = contactOrNull(cid)
    val now = clock()
    access.guarded(true) {
      change(cid) { conv, d -> apply(conv, d, contact, SealRite.remove(conv.facts(), now, timing), now) }
    }
    flushOutbox()
    return JsonObject(emptyMap())
  }

  // ── Per chat.send (M-20) ─────────────────────────────────────────────────────────────────────────────────────────

  /**
   * La conversazione è sigillata? Con la chiave qui il contenuto si chiude; senza, `needs_word`; con un sigillo proposto
   * o lo stato a metà, [SendCheck.Waiting]. In nessuno dei tre casi parte qualcosa in chiaro.
   */
  fun sendCheck(cid: String): SendCheck = change(cid) { conv, _ ->
    when (val st = state(conv)) {
      is State.Active -> if (keyOf(cid, st.s) != null) SendCheck.Sealed(st.s) else SendCheck.NeedsWord
      State.None -> SendCheck.Open
      else -> SendCheck.Waiting
    }
  }

  /**
   * Il contenuto vero [inner] (un `messaggio` o un `file`, col suo `id` e la sua ora) chiuso come `sigillato` col sigillo
   * attivo di [cid], legato al sigillo, alla mia casella e al `mid`. [Refused] `needs_word` senza la chiave qui,
   * `not_ready` con un sigillo proposto o lo stato a metà. Un messaggio sigillato fa partire il richiamo (al più una
   * volta al giorno): la mia prova torna a chi l'avesse persa.
   *
   * F8.115d · Le buste del richiamo vanno nella coda del rito, scritta nel file: partono al prossimo [pump]. M-20, dopo
   * aver mandato il messaggio sigillato, chiama [flush] per farle partire subito (dopo il messaggio, così chi lo riceve
   * ha già la prova quando lo apre).
   */
  fun sealOutgoing(cid: String, inner: JsonObject): JsonObject {
    val check = sendCheck(cid)
    if (check !is SendCheck.Sealed) {
      throw Refused(
        when (check) {
          SendCheck.NeedsWord -> "needs_word"
          SendCheck.Waiting -> "not_ready"
          else -> BAD
        },
      )
    }
    val kind = ChatTypes.sealedKindOf(inner) ?: throw Refused(BAD)
    if (ChatTypes.problem(inner) != null) throw Refused(BAD)
    val mid = ChatTypes.midOf(inner) ?: throw Refused(BAD)
    val at = (inner["at"] as? JsonPrimitive)?.content?.toLongOrNull() ?: throw Refused(BAD)
    val key = synchronized(lock) { keyOf(cid, check.s)?.copyOf() } ?: throw Refused("needs_word")
    val plain = inner.toString().toByteArray(Charsets.UTF_8)
    val sealed = try {
      ChatTypes.sigillato(mid, at, check.s, kind, PampaSeals.closeContent(key, check.s, people.identity().mailbox, mid, plain))
    } finally {
      key.fill(0)
      plain.fill(0)
    }
    val contact = contactOrNull(cid)
    val now = clock()
    change(cid) { conv, d -> apply(conv, d, contact, SealRite.sent(conv.facts(), now, timing), now) }
    return sealed
  }

  /**
   * Lo stato del sigillo mostrato di [cid] su questo dispositivo (`proposed`, `active`, `waiting`, `cancelled`,
   * `removed`), o `null`.
   */
  fun stateOf(cid: String): String? = change(cid) { conv, _ -> conv.shown?.event }

  /** Il nome del sigillo mostrato di [cid] su questo dispositivo, in qualunque stato. */
  fun sealOf(cid: String): String? = change(cid) { conv, _ -> conv.shown?.s }

  /** C'è la chiave del sigillo [s] di [cid] su questo telefono? */
  fun isOpenHere(cid: String, s: String): Boolean = synchronized(lock) { keyOf(cid, s) != null }

  /** Il descrittore chiuso del sigillo mostrato di [cid], come lo porta la voce `seal` (con lo stato di adesso). */
  fun descriptorOf(cid: String): String? = change(cid) { conv, _ -> conv.shown?.s?.let { conv.recs[it] }?.let { sd(cid, it, conv) } }

  /**
   * Manda subito le buste del rito in coda (senza il giro): per M-20 dopo [sealOutgoing] (F8.115d, prima solo per i
   * banchi). Senza rete restano in coda per il prossimo [pump].
   */
  suspend fun flush() = flushOutbox()

  internal suspend fun flushAfterChat() {
    try {
      flush()
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (_: Exception) {
      // La busta del rito resta in coda, pronta per il prossimo giro.
    }
  }

  /** Solo per i banchi: i fatti dei sigilli di [cid] su questo dispositivo, e l'ultima voce detta a Mail. */
  internal fun factsOf(cid: String): Pair<Map<String, Facts>, Shown?> = change(cid) { conv, _ -> conv.facts() to conv.shown }

  /** Solo per i banchi: le prove tenute da controllare (N1) di ogni sigillo di [cid], in base64. */
  internal fun claimsOf(cid: String): Map<String, List<String>> = change(cid) { conv, _ ->
    conv.recs.values.filter { it.claims.isNotEmpty() }.associate { r -> r.s to r.claims.map { PampaBase64.encode(it) }.sorted() }
  }

  // ── Le buste del rito ────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Una busta del rito, un messaggio sigillato o un messaggio in chiaro di una chat a due: dall'altra persona
   * ([PeopleEvent.Message]) o la `copia` di una mia, fatta da un altro mio dispositivo ([PeopleEvent.MyCopy]). Gli altri
   * eventi non la riguardano. Ripetere una busta non cambia l'esito; l'ordine d'arrivo nemmeno.
   *
   * F8.115c · Rende `true` per un messaggio in chiaro (un `messaggio` o un `file`) arrivato in una conversazione che qui
   * è sigillata, o accettata a metà: Mail lo deve mostrare come **«arrivato senza sigillo»** (`stati.md` § 8, C3). Lì
   * fa anche partire il richiamo (al più una volta l'ora): la prova del sigillo torna a chi scrive in chiaro.
   */
  suspend fun receive(event: PeopleEvent): Boolean {
    val unsealed = receiveIncoming(event) ?: return false
    flushOutbox()
    return unsealed
  }

  internal fun receiveLocally(event: PeopleEvent): Boolean = receiveIncoming(event) ?: false

  private fun receiveIncoming(event: PeopleEvent): Boolean? {
    val contact: Contact
    val fromMe: Boolean
    val payload: JsonObject
    when (event) {
      is PeopleEvent.Message -> {
        if (event.group != null) return null
        contact = people.contact(event.code)?.takeIf { it.accepted && it.card.mailbox == event.from } ?: return null
        fromMe = false
        payload = event.payload
      }
      is PeopleEvent.MyCopy -> {
        if (event.group != null) return null
        contact = people.state.contacts.values.firstOrNull { it.accepted && it.card.mailbox == event.to } ?: return null
        fromMe = true
        payload = event.payload
      }
      else -> return null
    }
    val type = ChatTypes.typeOf(payload) ?: return null
    if (type in RITE) {
      if (ChatTypes.problem(payload, seals = true) != null) return null
      arrived(contact, fromMe, type, payload)
      return false
    }
    if (ChatTypes.sealedKindOf(payload) == null || ChatTypes.problem(payload) != null) return null
    val cid = ids.directCid(contact.card.root)
    val now = clock()
    return change(cid) { conv, d ->
      val st = state(conv)
      apply(conv, d, contact, SealRite.plain(conv.facts(), now, timing), now)
      st is State.Active || st == State.Incomplete
    }
  }

  private fun arrived(contact: Contact, fromMe: Boolean, type: String, p: JsonObject) {
    val cid = ids.directCid(contact.card.root)
    val peerPid = ids.pid(contact.card.root)
    val me = people.identity().mailbox
    val peer = contact.card.mailbox
    val who = if (fromMe) Who.ME else Who.PEER
    val box = if (fromMe) me else peer
    val s = p.req("s")
    val now = clock()
    val at = (p["at"] as JsonPrimitive).long
    change(cid) { conv, d ->
      if (s in conv.dead) return@change
      val rec = conv.recs.getOrPut(s) { Rec(s, Facts(), peer, peerPid, arrived = now) }
      if (rec.peerPid == null) rec.peerPid = peerPid
      val f = conv.facts()
      val step = when (type) {
        ChatTypes.SIGILLO_PROPOSTA -> {
          val kdf = SealKdf.parse(p["kdf"]) ?: return@change
          val chk = PampaBase64.decode(p.req("chk"))
          // N3 · La copia vera della mia proposta, dove c'era una proposta dell'altra persona con lo stesso nome: i dati
          // e le prove dell'altra se ne vanno (anche la chiave, se qualcuno l'aveva ricavata da quei dati).
          val taken = fromMe && rec.facts.author == Who.PEER
          if (taken) takeOver(conv, d, cid, rec)
          // F8.115e · La copia della mia proposta trova un mio «sì» arrivato prima, senza la proposta, con una prova che
          // non è la mia di questa: era il mio «sì» a una proposta dell'altra persona con lo stesso nome. Se ne va.
          val stray = fromMe && rec.facts.author == null && rec.salt == null &&
            rec.proofs[box]?.let { !PampaCrypto.equal(it, chk) } == true
          if (stray) {
            rec.proofs.remove(box)
            rec.ok = null
          }
          if (rec.salt == null) {
            rec.salt = PampaBase64.decode(p.req("salt"))
            rec.kdf = kdf
            rec.proofs.putIfAbsent(box, chk)
          }
          if (fromMe && rec.proposal == null && (taken || (rec.facts.author ?: Who.ME) == Who.ME)) rec.proposal = p
          SealRite.proposal(f, s, who, at, now, timing, stray = stray)
        }
        ChatTypes.SIGILLO_OK -> {
          val chk = PampaBase64.decode(p.req("chk"))
          // Chi ha la chiave controlla la prova (anche la copia del mio «sì»: una prova fatta con altri dati non vale).
          val key = keyOf(cid, s)
          if (key != null && !PampaSeals.matches(key, s, box, chk)) return@change
          // F8.115e · La copia di un mio «sì» su una mia proposta, dove la chiave non c'è (il tablet, o il telefono dopo
          // «Richiudi»): vale solo con la mia prova di questa proposta, cioè la conferma. Un mio «sì» a una proposta
          // dell'altra persona con lo stesso nome (N3) ha un'altra prova, e non la fa accettata.
          if (fromMe && key == null && rec.facts.author == Who.ME && rec.proofs[box]?.let { PampaCrypto.equal(it, chk) } != true) {
            return@change
          }
          // F8.115d · Senza la chiave (dopo «Richiudi»), la prova attesa della mia proposta controlla il «sì» dell'altra
          // persona: uno falso si butta, uno vero vale come controllato.
          val expect = rec.expect?.takeIf { key == null && !fromMe }
          if (expect != null && !PampaCrypto.equal(expect, chk)) return@change
          val checked = key != null || expect != null
          if (checked || fromMe) {
            rec.proofs.putIfAbsent(box, chk)
          } else if (rec.facts.author != Who.PEER) {
            // N1 · Qui la prova dell'altra persona non si può controllare: resta da parte, finché arriva la chiave.
            claim(rec, chk)
          }
          if (fromMe && rec.ok == null) rec.ok = p
          SealRite.ok(f, s, who, at, now, timing, checked = checked && !fromMe)
        }
        ChatTypes.SIGILLO_VIA -> SealRite.via(f, s, now, timing)
        ChatTypes.SIGILLATO -> {
          // Chi ha la chiave controlla che il contenuto si apra; chi non l'ha si fida della busta (il canale dice chi è),
          // ma su una mia proposta il messaggio dell'altra persona non controllato non basta (N1).
          val held = contentHolds(cid, s, box, p)
          if (held == false) return@change
          SealRite.sealed(f, s, who, at, now, timing, checked = held == true && !fromMe)
        }
        else -> return@change
      }
      apply(conv, d, contact, step, now)
    }
  }

  /**
   * Il giro, da chiamare a ogni giro dello Store: la mia proposta mostrata una volta al giorno fino alla scadenza;
   * l'eco dopo l'attivazione (tre volte, una al giorno); il via dei miei gesti (tre volte, uno al giorno); le voci per lo
   * scadere del tempo; la coda delle buste del rito si svuota.
   */
  suspend fun pump() {
    val now = clock()
    val cids = synchronized(lock) { disk().convs.keys.toList() }
    for (cid in cids) {
      val contact = contactOrNull(cid)
      change(cid) { conv, d -> if (contact != null) apply(conv, d, contact, SealRite.pump(conv.facts(), now, timing), now) }
    }
    archiveNotices?.invoke()
    flushOutbox()
  }

  /** Uscita o «Ricomincia»: via le chiavi e i fatti dei sigilli da questo dispositivo. */
  fun wipe() = synchronized(lock) {
    loaded?.keys?.values?.forEach { m -> m.values.forEach { it.fill(0) } }
    loaded = null
    wipes++
    file.delete()
  }

  /**
   * R37 · ST-12 · Lo Store ri-adotta lo stesso account e lascia questa istanza: azzera subito le chiavi dei sigilli che
   * tiene in memoria, senza aspettare il GC, e **non tocca il file** (a differenza di [wipe], che è l'uscita e lo
   * cancella): l'istanza nuova, sullo stesso file, ritrova i sigilli e le loro chiavi. Una derivazione partita prima
   * non rimette la chiave né la proposta (`not_ready`), come con [wipe]. Si può chiamare più volte, e anche su uno
   * Store che non ha niente (non crea il file). Se l'istanza si usa ancora, rilegge il file.
   */
  fun close() {
    synchronized(lock) {
      loaded?.keys?.values?.forEach { m -> m.values.forEach { it.fill(0) } }
      loaded = null
      wipes++
    }
  }

  // ── Dentro ───────────────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Un sigillo visto in una conversazione: i suoi fatti ([facts], della macchina [SealRite]) e ciò che serve allo Store.
   * [salt], [kdf] e le prove vengono dalla proposta (o dal descrittore): mancano finché si sa solo un «sì» o un
   * messaggio sigillato. [peer] e [peerPid] sono dell'altra persona, tenuti per aprire i suoi messaggi anche dopo.
   * [proposal] e [ok] sono le buste della mia persona, da rimandare uguali; [via] il via da rimandare. F8.115d ·
   * [proofs] tiene solo prove venute dalla proposta, dalla mia persona o controllate con la chiave; [claims] le prove dei
   * «sì» dell'altra persona arrivati senza la chiave (N1), da controllare quando arriva. [arrived] è l'ora di questo
   * dispositivo quando il sigillo è entrato nel file (N4). [expect] è la prova attesa dell'altra persona su una mia
   * proposta fatta qui (`begin`): resta dopo «Richiudi» e basta a controllare il suo «sì», non ad aprire o scrivere.
   */
  private class Rec(
    val s: String,
    var facts: Facts,
    val peer: String,
    var peerPid: String?,
    var salt: ByteArray? = null,
    var kdf: SealKdf? = null,
    val proofs: LinkedHashMap<String, ByteArray> = LinkedHashMap(),
    var proposal: JsonObject? = null,
    var ok: JsonObject? = null,
    var via: JsonObject? = null,
    val claims: ArrayList<ByteArray> = ArrayList(),
    var arrived: Long = 0L,
    var expect: ByteArray? = null,
  )

  /** Una conversazione: i sigilli visti coi loro fatti, la voce mostrata a Mail, i nomi finiti e potati, i tentativi. */
  private class Conv(
    val recs: LinkedHashMap<String, Rec> = LinkedHashMap(),
    var shown: Shown? = null,
    val dead: LinkedHashSet<String> = LinkedHashSet(),
    val tries: ArrayDeque<Long> = ArrayDeque(),
  ) {
    fun facts(): Map<String, Facts> = recs.mapValues { it.value.facts }

    fun isEmpty() = recs.isEmpty() && shown == null && dead.isEmpty() && tries.isEmpty()
  }

  /** Una busta del rito da mandare: all'altra persona, con la copia ai miei dispositivi. */
  private class Out(
    val code: String,
    val payload: JsonObject,
    val priority: EnvelopePriority,
    val id: String = PampaBase64.encode(PampaCrypto.random(8)),
  )

  private class Disk(
    val convs: LinkedHashMap<String, Conv>,
    val keys: LinkedHashMap<String, LinkedHashMap<String, ByteArray>>,
    val outbox: ArrayList<Out>,
    val chatNotices: MutableList<Pair<String, SealNotice>> = ArrayList(),
  )

  private fun state(conv: Conv): State = SealRite.state(conv.facts(), clock(), timing)

  /**
   * Un cambio su [cid] sotto il blocco. Prima e dopo il cambio le voci per Mail si ricalcolano dal confronto con
   * l'ultima detta (così anche lo scadere del tempo dà la sua voce); il file si scrive solo se qualcosa è cambiato (una
   * conversazione senza niente non ci entra). Le voci `seal` partono dopo, fuori dal blocco. Se il cambio si ferma a
   * metà, la memoria torna quella del file.
   */
  private fun <T> change(cid: String, block: (Conv, Disk) -> T): T {
    val pending = ArrayList<SealNotice>()
    val result = synchronized(lock) {
      val d = disk()
      val before = snapshot(d)
      val conv = d.convs.getOrPut(cid) { Conv() }
      collecting = pending
      try {
        refresh(conv, cid)
        block(conv, d).also {
          refresh(conv, cid)
          trim(conv)
          if (conv.isEmpty()) d.convs.remove(cid)
          if (archiveNotices != null) {
            for (notice in pending) d.chatNotices += java.util.UUID.randomUUID().toString() to notice
          }
          if (snapshot(d) != before) write(d)
        }
      } catch (e: Throwable) {
        loaded = null
        throw e
      } finally {
        collecting = null
      }
    }
    pending.forEach(notices)
    return result
  }

  private var collecting: ArrayList<SealNotice>? = null

  private fun say(n: SealNotice) {
    collecting?.add(n) ?: notices(n)
  }

  /** Le voci per Mail dal confronto con l'ultima detta ([Conv.shown]). */
  private fun refresh(conv: Conv, cid: String, quiet: Shown? = null) {
    val (shown, out) = SealRite.notices(conv.shown, conv.facts(), clock(), timing)
    conv.shown = shown
    for (n in out) {
      if (n == quiet) continue
      val rec = conv.recs[n.s]
      if (rec == null && n.event != SealRite.WAITING) continue
      say(SealNotice(cid, n.event, n.s, rec?.let { sd(cid, it, conv) },
        notify = n.event == SealRite.PROPOSED && rec?.facts?.author == Who.PEER))
    }
  }

  /**
   * N3 · Una proposta dell'altra persona con lo stesso nome di una mia, quando arriva la copia vera della mia (o il
   * descrittore della mia persona): i suoi dati, le sue prove, le buste e la chiave ricavata da quei dati se ne vanno; i
   * fatti li riscrive la macchina ([SealRite.proposal], [SealRite.restore]). Mail riceve di nuovo la voce di [rec], col
   * descrittore giusto.
   */
  private fun takeOver(conv: Conv, d: Disk, cid: String, rec: Rec) {
    rec.salt = null
    rec.kdf = null
    rec.proofs.clear()
    rec.claims.clear()
    rec.proposal = null
    rec.ok = null
    rec.expect = null
    d.keys[cid]?.remove(rec.s)?.fill(0)
    if (conv.shown?.s == rec.s) conv.shown = null
  }

  /** N1 · La prova di un «sì» dell'altra persona che qui non si può controllare: da parte, al più [MAX_CLAIMS] diverse. */
  private fun claim(rec: Rec, chk: ByteArray) {
    if (rec.claims.none { it.contentEquals(chk) } && rec.claims.size < MAX_CLAIMS) rec.claims += chk.copyOf()
  }

  /**
   * Le prove di un descrittore: quella di chi ha proposto e le mie entrano; quella dell'altra persona su una mia proposta
   * è una prova da controllare (N1). Un descrittore vecchio, senza chi ha proposto, porta tutte le sue prove come prima.
   */
  private fun takeProofs(rec: Rec, sd: SealDescriptor, me: String) {
    for ((box, chk) in sd.proofs) {
      if (sd.by == null || box == sd.by || box == me) rec.proofs.putIfAbsent(box, chk) else claim(rec, chk)
    }
  }

  /**
   * N1 · Con la chiave di [rec] qui, le prove tenute dei «sì» dell'altra persona si controllano: una vera entra fra le
   * prove e la macchina lo sa ([SealRite.vouch], che manda la conferma); le altre si buttano.
   */
  private fun vouch(conv: Conv, d: Disk, contact: Contact?, rec: Rec, key: ByteArray, now: Long) {
    if (rec.claims.isEmpty()) return
    val good = rec.claims.firstOrNull { PampaSeals.matches(key, rec.s, rec.peer, it) }
    good?.let { rec.proofs.putIfAbsent(rec.peer, it) }
    rec.claims.clear()
    apply(conv, d, contact, SealRite.vouch(conv.facts(), rec.s, good != null, now, timing), now)
  }

  /** Gli stessi dati della proposta (punto 5): sale, profilo e chi l'ha fatta. */
  private fun sameProposal(a: SealDescriptor, b: SealDescriptor) = a.salt.contentEquals(b.salt) && a.kdf == b.kdf && a.by == b.by

  /**
   * I dati per `enter`: quelli di qui; senza, quelli del descrittore. Con tutti e due vincono quelli di qui, tranne
   * quando il descrittore della mia persona ha una mia proposta e qui c'è una proposta dell'altra persona (N3).
   */
  private fun pick(local: SealDescriptor?, sd: SealDescriptor?, me: String): SealDescriptor? = when {
    local == null -> sd
    sd == null -> local
    sd.by == me && local.by != null && local.by != me -> sd
    else -> local
  }

  /**
   * Punto 8 · Un tentativo sulla parola, contato sotto il blocco quando la derivazione parte davvero: al più una prova
   * ogni 2 secondi e 10 l'ora per conversazione, altrimenti `rate_limited` e Argon2id non parte.
   */
  private fun charge(cid: String) {
    change(cid) { conv, _ ->
      val now = clock()
      val recent = conv.tries.filter { now - it < HOUR_MS }
      if ((recent.isNotEmpty() && now - recent.last() < TRY_GAP) || recent.size >= TRIES_PER_HOUR) throw Refused("rate_limited")
      conv.tries.retainAll { now - it < HOUR_MS }
      conv.tries.addLast(now)
    }
  }

  /** I fatti dopo un evento, e le buste che la macchina dice di mandare (senza il contatto non parte niente). */
  private fun apply(conv: Conv, d: Disk, contact: Contact?, step: SealRite.Step, now: Long) {
    for ((s, f) in step.seals) conv.recs[s]?.facts = f
    if (contact == null) return
    for (act in step.acts) {
      val rec = conv.recs[act.s] ?: continue
      when (act) {
        is Act.SendProposal -> rec.proposal?.let { d.outbox += Out(contact.code, it, EnvelopePriority.HIGH) }
        is Act.SendOk -> (rec.ok ?: confirmation(rec, now)?.also { rec.ok = it })?.let { d.outbox += Out(contact.code, it, EnvelopePriority.NORMAL) }
        is Act.SendVia -> {
          val via = rec.via ?: ChatTypes.sigilloVia(ChatTypes.newMid(), now, rec.s).also { rec.via = it }
          d.outbox += Out(contact.code, via, EnvelopePriority.NORMAL)
        }
      }
    }
  }

  /**
   * N1 · La conferma: il «sì» della mia persona sulla mia proposta, con la mia prova (la stessa della proposta). Parte
   * dal dispositivo che ha controllato la prova dell'altra persona; i miei dispositivi lo tengono e lo rimandano.
   */
  private fun confirmation(rec: Rec, now: Long): JsonObject? {
    if (rec.facts.author != Who.ME) return null
    val mine = rec.proofs[people.identity().mailbox] ?: return null
    return ChatTypes.sigilloOk(ChatTypes.newMid(), now, rec.s, mine)
  }

  private val Act.s: String
    get() = when (this) {
      is Act.SendProposal -> s
      is Act.SendOk -> s
      is Act.SendVia -> s
    }

  private fun edit(block: (Disk) -> Unit) = synchronized(lock) {
    val d = disk()
    block(d)
    write(d)
  }

  /**
   * Toglie i sigilli vecchi già finiti oltre [MAX_SEALS] (il nome resta fra i finiti, e le loro buste si ignorano), e i
   * fatti nudi più vecchi oltre [MAX_BARE]. Mai il sigillo mostrato, mai uno per cui si aspetta. F8.115d (N4) · Fra i
   * nudi escono prima quelli tolti, poi i più vecchi per ora d'arrivo qui (mai per l'`at` dell'altra persona, che può
   * essere nel futuro); un nudo non tolto non finisce fra i finiti: la sua proposta vera, se arriva, vale ancora.
   */
  private fun trim(conv: Conv) {
    val now = clock()
    while (conv.recs.size > MAX_SEALS) {
      val f = conv.facts()
      val waited = SealRite.waited(f, now, timing)
      val old = conv.recs.values
        .filter { it.facts.author != null && it.s != conv.shown?.s && it.s !in waited && SealRite.finished(f, it.s) }
        .minByOrNull { it.facts.born!! } ?: break
      conv.recs.remove(old.s)
      conv.dead += old.s
    }
    while (conv.recs.values.count { it.facts.author == null } > MAX_BARE) {
      val bare = conv.recs.values.filter { it.facts.author == null && it.s != conv.shown?.s }
      val old = bare.filter { it.facts.removed }.minByOrNull { it.arrived } ?: bare.minByOrNull { it.arrived } ?: break
      conv.recs.remove(old.s)
      if (old.facts.removed) conv.dead += old.s
    }
    while (conv.dead.size > MAX_SEALS) conv.dead.remove(conv.dead.first())
  }

  private fun keyOf(cid: String, s: String): ByteArray? = disk().keys[cid]?.get(s)

  private fun generation(cid: String): Long = (wipes shl 32) + (forgets[cid] ?: 0)

  /** Il contenuto sigillato si apre con la chiave di qui? `null` senza la chiave. */
  private fun contentHolds(cid: String, s: String, author: String, p: JsonObject): Boolean? {
    val key = keyOf(cid, s) ?: return null
    val mid = ChatTypes.midOf(p) ?: return false
    return try {
      PampaSeals.openContent(key, s, author, mid, p.req("c")).fill(0)
      true
    } catch (_: PampaCryptoException) {
      false
    } catch (_: IllegalArgumentException) {
      false
    }
  }

  /** La coda delle buste del rito: ognuna esce e poi si toglie. Un arresto a metà la lascia per il prossimo giro. */
  private suspend fun flushOutbox() = sending.withLock {
    while (true) {
      val next = synchronized(lock) { disk().outbox.firstOrNull() } ?: return@withLock
      beforeSend()
      try {
        if (people.contact(next.code)?.accepted == true) {
          people.sendMessage(next.code, next.payload, next.priority, copyToMyDevices = true)
        }
      } catch (_: PersonLockedException) {
        return@withLock
      } catch (_: IllegalStateException) {
        // Il contatto non c'è più: la busta non ha più a chi andare.
      }
      edit { d -> d.outbox.removeAll { it.id == next.id } }
    }
  }

  /** Il descrittore di [rec]; con [conv] lo stato è quello di adesso (`stati.md` § 6). `null` senza i dati della proposta. */
  private fun descriptorFor(rec: Rec, me: String, conv: Conv?): SealDescriptor? {
    val salt = rec.salt ?: return null
    val kdf = rec.kdf ?: return null
    if (rec.proofs.isEmpty()) return null
    val f = rec.facts
    return SealDescriptor(
      rec.s, salt, kdf, listOf(me, rec.peer), rec.proofs,
      state = when {
        f.author == null -> null
        conv != null -> SealRite.descriptorState(conv.facts(), rec.s, clock(), timing)
        f.removed -> SealDescriptor.STATE_REMOVED
        SealRite.consent(f) -> SealDescriptor.STATE_ACTIVE
        else -> SealDescriptor.STATE_ENDED
      },
      by = when (f.author) {
        Who.ME -> me
        Who.PEER -> rec.peer
        null -> null
      },
      born = f.born,
      peerPid = rec.peerPid,
    )
  }

  /** Il descrittore chiuso di [rec]; `null` senza i dati della proposta (una voce `waiting` per un sigillo nudo). */
  private fun sd(cid: String, rec: Rec, conv: Conv?): String? =
    descriptorFor(rec, people.identity().mailbox, conv)?.let { PampaSeals.closeDescriptor(descriptorKey(), cid, it) }

  private fun startReply(cid: String, rec: Rec, key: ByteArray): JsonObject = try {
    val sd = synchronized(lock) { checkNotNull(sd(cid, rec, disk().convs[cid]?.takeIf { rec.s in it.recs })) }
    buildJsonObject {
      put("s", rec.s)
      put("gem", PampaSeals.gem(key, rec.s))
      put("sd", sd)
    }
  } finally {
    key.fill(0)
  }

  /**
   * `K` dalla parola, poi la chiave del sigillo; `K` si azzera subito. Una derivazione alla volta. [admit] si chiama
   * quando Argon2id sta per partire davvero (F8.115d): un suo [Refused] lo ferma.
   */
  private fun sealKeyFor(word: String, salt: ByteArray, kdf: SealKdf, s: String, me: String, peer: String, admit: () -> Unit = {}): ByteArray {
    val k = when (val o = derivations.derive(word, salt, kdf, admit)) {
      is SealDerivations.Outcome.Key -> o.k
      SealDerivations.Outcome.Busy -> throw Refused("rate_limited")
      SealDerivations.Outcome.NoMemory -> throw Refused("unavailable")
      SealDerivations.Outcome.BadInput, SealDerivations.Outcome.BadProfile -> throw Refused(BAD)
    }
    return try {
      PampaSeals.sealKey(k, s, me, peer)
    } finally {
      k.fill(0)
    }
  }

  private fun descriptorKey(): ByteArray = ids.serviceKey(PampaChatIds.SEAL_DESCRIPTOR)

  private fun contactFor(cid: String): Contact {
    contactOrNull(cid)?.let { return it }
    // Le chat di gruppo non si sigillano il primo giorno (D-70).
    if (people.state.groups.keys.any { ids.groupCid(it) == cid }) throw Refused(BAD)
    throw Refused("unknown_conversation")
  }

  private fun contactOrNull(cid: String): Contact? = people.state.let { st ->
    st.contacts.values.firstOrNull { it.accepted && it.card.mailbox !in st.blocked && ids.directCid(it.card.root) == cid }
  }

  /**
   * Il corpo nella forma di Mail (§ 1.6): niente `id`, `at`, `v`; `re.from` come `pid` o `"me"`; il file senza `f` e
   * `key`. Ogni campo passa solo con la sua forma (un testo è un testo, un numero un numero).
   */
  private fun mailBody(inner: JsonObject, me: String, peer: String?, peerPid: String?): JsonObject {
    val t = ChatTypes.typeOf(inner)!!
    val keep = if (t == ChatTypes.MESSAGGIO) TEXT_FIELDS else FILE_FIELDS
    return buildJsonObject {
      put("t", t)
      for ((k, v) in inner) when (k) {
        "re" -> {
          val re = v as? JsonObject ?: continue
          val a = re.opt("a") ?: continue
          val mid = re.opt("id") ?: continue
          val from = when {
            a == me -> ME
            a == peer && peerPid != null -> peerPid
            else -> people.state.contacts.values.firstOrNull { it.card.mailbox == a }?.let { ids.pid(it.card.root) } ?: continue
          }
          put("re", buildJsonObject { put("mid", mid); put("from", from) })
        }
        "seal" -> (v as? JsonObject)?.opt("k")?.let { kk -> put("seal", buildJsonObject { put("k", kk) }) }
        in keep -> if (shapeOk(k, v)) put(k, v)
      }
    }
  }

  private fun shapeOk(k: String, v: JsonElement): Boolean = when (k) {
    in NUMBER_FIELDS -> (v as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull != null
    "wave" -> v is JsonArray && v.all { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull != null }
    else -> (v as? JsonPrimitive)?.isString == true
  }

  private fun disk(): Disk {
    loaded?.let { return it }
    // R39.5 · IA-1 · Vuoto solo se il file non c'è davvero: se il disco non risponde l'errore sale, e la prossima chiamata
    // rilegge. Un «non c'è» sbagliato copriva le chiavi delle conversazioni sigillate.
    return (readOrAbsent(file)?.let(::read) ?: emptyDisk()).also { loaded = it }
  }

  private fun emptyDisk() = Disk(LinkedHashMap(), LinkedHashMap(), ArrayList())

  /** Il file; uno di un formato di prima (F8.115b e F8.115c, mai usciti) si ricomincia da vuoto. */
  private fun read(sealed: ByteArray): Disk {
    val plain = vault.open(PersonKeyRole.WORK, sealed, AAD)
    val o = try {
      Json.parseToJsonElement(plain.decodeToString()).jsonObject
    } finally {
      plain.fill(0)
    }
    // F8.115d · Il file di F8.115c (versione 2) si legge uguale: le prove tenute, l'ora d'arrivo e la prova attesa
    // mancano (vuote, 0).
    if ((o["v"] as? JsonPrimitive)?.intOrNull !in READABLE_VERSIONS) return emptyDisk()
    val convs = LinkedHashMap<String, Conv>()
    for (c in o["convs"]!!.jsonArray.map { it.jsonObject }) {
      val conv = Conv()
      (c["shown"] as? JsonObject)?.let { conv.shown = Shown(it.req("s"), it.req("e")) }
      for (e in c["seals"]!!.jsonArray.map { it.jsonObject }) {
        val rec = Rec(e.req("s"), SealRite.decode(e["facts"]!!.jsonObject), e.req("peer"), e.opt("pid"))
        e.opt("salt")?.let { rec.salt = PampaBase64.decode(it) }
        rec.kdf = e["kdf"]?.let { SealKdf.parse(it) }
        e["proofs"]!!.jsonArray.forEach { p -> rec.proofs[p.jsonObject.req("a")] = PampaBase64.decode(p.jsonObject.req("chk")) }
        rec.proposal = e["proposal"] as? JsonObject
        rec.ok = e["ok"] as? JsonObject
        rec.via = e["via"] as? JsonObject
        (e["claims"] as? JsonArray)?.forEach { rec.claims += PampaBase64.decode(it.jsonPrimitive.content) }
        rec.arrived = (e["arr"] as? JsonPrimitive)?.longOrNull ?: 0L
        e.opt("exp")?.let { rec.expect = PampaBase64.decode(it) }
        conv.recs[rec.s] = rec
      }
      c["dead"]!!.jsonArray.forEach { conv.dead += it.jsonPrimitive.content }
      c["tries"]!!.jsonArray.forEach { conv.tries.addLast(it.jsonPrimitive.long) }
      convs[c.req("cid")] = conv
    }
    val keys = LinkedHashMap<String, LinkedHashMap<String, ByteArray>>()
    for (k in o["keys"]!!.jsonArray.map { it.jsonObject }) keys.getOrPut(k.req("cid")) { LinkedHashMap() }[k.req("s")] = PampaBase64.decode(k.req("key"))
    val outbox = ArrayList<Out>()
    for (e in o["outbox"]!!.jsonArray.map { it.jsonObject }) {
      outbox += Out(e.req("code"), e["payload"]!!.jsonObject, EnvelopePriority.valueOf(e.req("priority")), e.req("id"))
    }
    val chatNotices = (o["chatNotices"] as? JsonArray)?.map { raw ->
      val n = raw.jsonObject
      n.req("id") to SealNotice(n.req("cid"), n.req("event"), n.req("s"), n.opt("sd"),
        (n["notify"] as? JsonPrimitive)?.content == "true")
    }.orEmpty().toMutableList()
    return Disk(convs, keys, outbox, chatNotices)
  }

  /** Lo stato senza le chiavi (solo i loro nomi): per sapere se il file va riscritto. */
  private fun snapshot(d: Disk): String = plainJson(d, withKeys = false).toString()

  private fun plainJson(d: Disk, withKeys: Boolean = true): JsonObject = buildJsonObject {
    put("v", FILE_VERSION)
    putJsonArray("convs") {
      for ((cid, c) in d.convs) addJsonObject {
        put("cid", cid)
        c.shown?.let { sh -> put("shown", buildJsonObject { put("s", sh.s); put("e", sh.event) }) }
        putJsonArray("seals") {
          for (r in c.recs.values) addJsonObject {
            put("s", r.s)
            put("peer", r.peer)
            r.peerPid?.let { put("pid", it) }
            r.salt?.let { put("salt", PampaBase64.encode(it)) }
            r.kdf?.let { put("kdf", it.json()) }
            putJsonArray("proofs") { for ((a, chk) in r.proofs) addJsonObject { put("a", a); put("chk", PampaBase64.encode(chk)) } }
            put("facts", SealRite.encode(r.facts))
            r.proposal?.let { put("proposal", it) }
            r.ok?.let { put("ok", it) }
            r.via?.let { put("via", it) }
            if (r.claims.isNotEmpty()) putJsonArray("claims") { r.claims.forEach { add(JsonPrimitive(PampaBase64.encode(it))) } }
            put("arr", r.arrived)
            r.expect?.let { put("exp", PampaBase64.encode(it)) }
          }
        }
        putJsonArray("dead") { c.dead.forEach { add(JsonPrimitive(it)) } }
        putJsonArray("tries") { c.tries.forEach { add(JsonPrimitive(it)) } }
      }
    }
    putJsonArray("keys") {
      for ((cid, m) in d.keys) for ((s, key) in m) addJsonObject { put("cid", cid); put("s", s); if (withKeys) put("key", PampaBase64.encode(key)) }
    }
    if (d.chatNotices.isNotEmpty()) putJsonArray("chatNotices") {
      for ((id, n) in d.chatNotices) addJsonObject {
        put("id", id)
        put("cid", n.cid)
        put("event", n.event)
        put("s", n.s)
        n.sd?.let { put("sd", it) }
        put("notify", n.notify)
      }
    }
    putJsonArray("outbox") {
      for (e in d.outbox) addJsonObject {
        put("id", e.id)
        put("code", e.code)
        put("payload", e.payload)
        put("priority", e.priority.name)
      }
    }
  }

  /** Scrive il file. Prima toglie, in tutte le conversazioni, i tentativi più vecchi di un'ora (M4). */
  private fun write(d: Disk) {
    val now = clock()
    for ((cid, c) in d.convs.entries.toList()) {
      c.tries.retainAll { now - it < HOUR_MS }
      if (c.isEmpty()) d.convs.remove(cid)
    }
    val plain = plainJson(d).toString().toByteArray(Charsets.UTF_8)
    try {
      val dir = file.absoluteFile.parentFile.also { it.mkdirs() }
      val tmp = Files.createTempFile(dir.toPath(), file.name, ".nuovo").toFile()
      try {
        tmp.writeBytes(vault.seal(PersonKeyRole.WORK, plain, AAD))
        Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
      } finally {
        tmp.delete()
      }
    } finally {
      plain.fill(0)
    }
  }

  private fun refusal(reason: String) = buildJsonObject {
    put("ok", false)
    put("reason", reason)
  }

  private fun JsonObject.opt(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.req(k: String): String = opt(k) ?: throw Refused(BAD)

  companion object {
    const val PROPOSED = SealRite.PROPOSED
    const val ACTIVE = SealRite.ACTIVE
    const val CANCELLED = SealRite.CANCELLED
    const val REMOVED = SealRite.REMOVED
    const val WAITING = SealRite.WAITING

    /** Il nome del file dei sigilli, accanto agli altri file della persona. */
    const val FILE_NAME = "persona-sigilli.bin"
    private const val FILE_VERSION = 3
    private val READABLE_VERSIONS = setOf(2, FILE_VERSION)
    private const val BAD = "bad_request"
    private const val NOT_READY = "not_ready"
    private const val ME = "me"
    private const val TRY_GAP = 2_000L
    private const val TRIES_PER_HOUR = 10
    private const val HOUR_MS = SealRite.HOUR_MS
    private const val MAX_SEALS = 32
    private const val MAX_BARE = 8

    /** N1 · Le prove diverse dei «sì» dell'altra persona tenute da controllare, per sigillo. */
    private const val MAX_CLAIMS = 4
    private const val REPLY_OVERHEAD = 2_000
    private val RITE = setOf(ChatTypes.SIGILLO_PROPOSTA, ChatTypes.SIGILLO_OK, ChatTypes.SIGILLO_VIA, ChatTypes.SIGILLATO)
    private val TEXT_FIELDS = setOf("text")
    private val FILE_FIELDS = setOf("k", "name", "mime", "size", "sha", "exp", "w", "h", "thumb", "dur", "wave", "text")
    private val NUMBER_FIELDS = setOf("size", "exp", "w", "h", "dur")
    private val AAD = "pampa/v1/persona|sigilli".toByteArray(Charsets.UTF_8)
  }
}
