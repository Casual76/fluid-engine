package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.GroupInvite
import dev.antigravity.fluidengine.people.GroupMember
import dev.antigravity.fluidengine.people.GroupNote
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleGroup
import dev.antigravity.fluidengine.people.PersonIdentity
import dev.antigravity.fluidengine.people.PrintOp
import dev.antigravity.fluidengine.people.FlushReport
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.client.PeopleServerException
import dev.antigravity.fluidengine.people.client.QueuePage
import dev.antigravity.fluidengine.people.client.QueueRow
import dev.antigravity.fluidengine.people.crypto.Cdxb
import dev.antigravity.fluidengine.people.crypto.CdxbRecipient
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.PersonCard
import java.io.IOException
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Un membro come lo vede Mail: nome, codice, casella, ordine d'ingresso, e se amministra o è il protetto. */
data class GroupMemberView(
  val name: String,
  val code: String,
  val mailbox: String,
  val n: Int,
  val admin: Boolean,
  val protectedAdmin: Boolean,
  /** F8.132 · Passo 5 · La radice (base64), il minerale (base64) e da quando questo dispositivo lo vede nel gruppo. */
  val root: String = "",
  val mineral: String = "",
  val since: Long = 0,
)

/**
 * Un gruppo come lo vede Mail: l'ultimo atto valido ([r], [epoch]), i membri, gli amministratori e il protetto ([pr]),
 * e lo stato della gestione (`managing` di § 1.5: `ok`, `waiting`, `stopped`, `removed`, con [why]). [toConfirm]: il
 * primo stato aspetta la conferma di chi ha inoltrato (punto 8); [joining]: ho chiesto di entrare; [pending]: i gesti
 * che aspettano di diventare un atto.
 */
data class GroupView(
  val group: String,
  val name: String,
  val f: String?,
  val r: Long,
  val epoch: Int,
  val members: List<GroupMemberView>,
  val admins: List<String>,
  val pr: String?,
  val managing: String,
  val why: String?,
  val toConfirm: Boolean,
  val removed: Boolean,
  val joining: Boolean,
  val pending: Int,
  /** F8.132 · Passo 5 · `rev` di adesso, da quando la gestione è com'è, e chi deve confermare il mio ingresso. */
  val rev: Long = 0,
  val managingSince: Long? = null,
  val confirmBy: String? = null,
  /** F8.132 · Passo 5 · La fila è chiusa: il gruppo si legge soltanto (`writing` `stopped` con `read_only`). */
  val closed: Boolean = false,
  /** F8.132 · Passo 6 · Tolto da confermare (l'uscita provvisoria, punto 9): fino a quando, nell'ora del motore. */
  val removedUntil: Long? = null,
  /** F8.132 · Passo 6 · La mia richiesta più vecchia aspetta un amministratore da più di un giorno (punto 11). */
  val paused: Boolean = false,
  /**
   * F8.132 · Passo 7 · La via (B) (§ 3.8 punto 17 bis): la scrittura ferma finché un compagno conferma (`writing`
   * `paused` con `confirm`), e il gruppo solo da leggere perché la base non è passata (`writing` `stopped`).
   */
  val writingPaused: Boolean = false,
  val readOnly: Boolean = false,
  /**
   * F8.132b · La ripresa aspetta i pacchetti dei compagni, prima della via (B) (§ 3.8 punto 17 bis): il gruppo è in
   * sospeso, da qui non parte niente (`writing` `paused`) e le buste nuove aspettano.
   */
  val syncing: Boolean = false,
  /** F8.132b · Da quando il mio primo stato aspetta la conferma di chi ha inoltrato (`writing.since` con `join`). */
  val confirmSince: Long? = null,
)

/** Una richiesta d'ingresso arrivata a me amministratore: da approvare a mano, o già approvata da sola ([auto]). */
data class GroupRequestView(
  val m: String,
  val name: String,
  val code: String,
  val mailbox: String,
  val auto: Boolean,
  /** F8.132 · Passo 5 · Il minerale di chi chiede (base64), per `chat.group.pending`. */
  val mineral: String = "",
)

/** Un `invito-gruppo` arrivato da un contatto: il gruppo, il nome e chi invita. */
data class GroupInvitationView(val group: String, val name: String, val adminCode: String, val adminName: String)

/**
 * F8.132 · M-26 · **I gruppi veri** (§ 3.8): la fila del server, gli atti, i gettoni e le riserve, gli avvisi.
 *
 * **Le serrature.** Ogni gruppo ha la sua ([lock]): una lettura della fila, un gesto, una nota si fanno uno alla volta
 * per gruppo, e possono aspettare la rete. L'archivio ([GroupArchive]) ha la sua serratura breve, dentro cui non si
 * aspetta mai: si legge, si giudica, si scrive il file. La serratura lunga di [PeopleClient] **non si prende mai**
 * mentre si legge o si scrive la fila: le chiamate alla fila vanno dritte a `PeopleApi`. Del cliente si usano solo le
 * scritture brevi nella coda in uscita e nello stato (`queueGroupOut`, `putGroupView`: la sua serratura breve), e lo
 * svuotamento della coda alla fine. L'ordine è sempre gruppo → archivio → stato del cliente; il cliente non chiama mai
 * questa classe, quindi nessun giro chiuso.
 *
 * **Il giro.** Il ritiro di [PeopleClient] lascia le buste dei gruppi come note (`GroupNote`), salvate col cursore;
 * [receive] le smista. [run] fa i gesti in attesa, le letture dovute (una volta al giorno, ogni 4 ore per il protetto),
 * l'`ingresso` ripetuto dopo un'ora, il `rinnova` di ogni giorno, le impronte dei gettoni scaduti. [flush] rilegge la
 * fila dei gruppi con buste in coda prima di mandarle. [sync] fa tutto.
 *
 * Nel Passo 4 di F8.132 il gestore della Chat non annuncia ancora `chat.groups`: i gruppi veri si accendono con una
 * versione nuova dello Store.
 */
class PeopleGroups(
  private val people: PeopleClient,
  private val archive: GroupArchive,
  private val clock: () -> Long = System::currentTimeMillis,
  /**
   * F8.132b · Tira giù dall'account la copia della persona (le chiavi di lavoro più nuove fatte su un altro dispositivo)
   * prima di scartare un atto che non si apre (§ 3.8 punto 3). `true` solo se la copia è stata davvero letta in rete.
   * Si chiama fuori dall'archivio dei gruppi, con la serratura del gruppo presa: non deve chiamare questa classe. Senza
   * (`null`), un atto che non si apre resta in sospeso (`waiting` con `sync`) e non si scarta mai.
   */
  private val refreshPersona: (suspend () -> Boolean)? = null,
) {
  private val locks = ConcurrentHashMap<String, Mutex>()

  init {
    // F8.132b · Le PMX1 dei gruppi partono solo da [flush], dopo la rilettura della fila (§ 3.8 punto 7); il rinnovo delle
    // chiavi di lavoro passa di qui (§ 3.8 punto 18).
    people.groupFlush = { flush() }
    people.workRotated = { onWorkRotated() }
  }

  /** F8.132b · Questo motore è quello del cliente [client] (la coda in sottofondo, `PeopleWorkHost`). */
  fun isFor(client: PeopleClient): Boolean = client === people

  private fun lock(group: String): Mutex = locks.computeIfAbsent(group) { Mutex() }

  private val api get() = people.peopleApi

  // --- Le viste ----------------------------------------------------------------------------------------------------

  /** I gruppi in cui sono, con un atto valido. F8.132 · Passo 6 · Senza segno d'uscita né un'uscita da amministratore in corso. */
  fun groups(): List<String> = archive.peek { a -> a.groups.values.filter(::active).map { it.group } }

  /**
   * F8.132 · Passo 6 · I gruppi della rubrica di Mail: quelli attivi e quelli da cui sono tolto da confermare (l'uscita
   * provvisoria, 7 giorni: `removed` con `until` in `chat.contacts`, § 3.8 punto 9).
   */
  fun listed(): List<String> = archive.peek { a -> a.groups.values.filter { active(it) || provisional(it) }.map { it.group } }

  /** F8.132 · Passo 6 · La casella [mailbox] è `gone`: il server l'ha detta chiusa in due giorni diversi (punti 4 bis e 10). */
  fun isGone(mailbox: String): Boolean = archive.peek { a -> gone(a, mailbox) }

  /** F8.132 · Passo 6 · L'ora del motore: le scadenze dei gruppi ([GroupView.removedUntil]) si contano da qui. */
  fun now(): Long = clock()

  /** F8.132 · Passo 6 · I miei atti passati in breve (`nomina:casella,esce`), per le prove della scena. */
  internal fun myActs(group: String): List<String> = archive.peek { a -> a.get(group)?.acts?.toList().orEmpty() }

  /**
   * F8.132b · Per il guardiano dei segreti di M-18 (`M18ChatKeysTest`): i segreti dell'archivio dei gruppi, ognuno col
   * suo nome. Le chiavi delle epoche e dello stato valido, i gettoni delle righe di `tk`, le riserve ricevute e i gettoni
   * degli inviti a un contatto (il QR no: va a Mail per costruzione, opaco).
   */
  internal fun secretsForTests(): List<Pair<String, ByteArray>> = archive.peek { a ->
    val out = ArrayList<Pair<String, ByteArray>>()
    for (rec in a.groups.values) {
      for ((e, k) in rec.keys) out += "chiave del gruppo, epoca $e" to k.copyOf()
      rec.valid?.let { v ->
        out += "chiave dello stato del gruppo" to v.key.copyOf()
        for (row in v.rows) out += "gettone di una riga di tk" to row.token.copyOf()
      }
      for (list in rec.received.values) for ((_, row) in list) out += "riserva ricevuta" to row.token.copyOf()
      for ((t, inv) in rec.invites) if (inv.kind != KIND_QR) runCatching { PampaBase64.decode(t) }.getOrNull()?.let { out += "gettone di un invito al gruppo" to it }
    }
    out.filter { it.second.size >= 16 }
  }

  private fun active(r: GroupRecord): Boolean = r.valid != null && r.removedAt == null && r.exit == null && !r.leaving

  private fun provisional(r: GroupRecord): Boolean = r.valid != null && r.removedAt == null && r.exit?.provisional == true

  /** Fuori dal gruppo: mai entrato, uscito, o tolto (anche da confermare): si può entrare di nuovo. */
  private fun outside(r: GroupRecord): Boolean = r.valid == null || r.removedAt != null || r.exit != null

  private fun gone(a: GroupArchive.Archive, mailbox: String): Boolean =
    a.gone[mailbox]?.let { it.size == 2 && it[0] / DAY_MS != it[1] / DAY_MS } == true

  fun view(group: String): GroupView? = archive.peek { a -> a.get(group)?.let(::viewOf) }

  /** Com'è finito il gesto [id] (gli ultimi 100 per gruppo). */
  fun outcome(group: String, id: String): GestureOutcome? = archive.peek { a -> a.get(group)?.outcomes?.get(id) }

  fun requests(group: String): List<GroupRequestView> = archive.peek { a ->
    a.get(group)?.requests?.values?.map { GroupRequestView(it.m, it.card.name, it.card.code, it.card.mailbox, it.auto, PampaBase64.encode(it.card.mineral)) }.orEmpty()
  }

  fun invitations(): List<GroupInvitationView> = archive.peek { a ->
    a.groups.values.mapNotNull { r -> r.invited?.takeIf { outside(r) }?.let { GroupInvitationView(r.group, it.name, it.admin.code, it.admin.name) } }
  }

  /** F8.132 · Passo 5 · Tutti i gruppi dell'archivio, anche quelli da cui sono fuori (i loro ultimi fatti contano). */
  fun known(): List<String> = archive.peek { a -> a.groups.keys.toList() }

  /** F8.132 · Passo 5 · I fatti di [group] dopo [after] (il `seq` dell'ultimo già visto), per la Chat. */
  fun facts(group: String, after: Long = 0): List<GroupFact> = archive.peek { a -> a.get(group)?.facts?.filter { it.seq > after }.orEmpty() }

  /** F8.132 · Passo 5 · Gli ex membri di [group] (casella → radice in base64): si possono citare. */
  fun former(group: String): Map<String, String> = archive.peek { a -> a.get(group)?.former?.toMap().orEmpty() }

  /** F8.132 · Passo 5 · Le richieste d'ingresso da approvare a mano, con l'ora d'arrivo (per `chat.group.pending`). */
  fun asks(group: String): List<Pair<GroupRequestView, Long>> = archive.peek { a ->
    a.get(group)?.requests?.values?.filter { !it.auto }?.map { GroupRequestView(it.m, it.card.name, it.card.code, it.card.mailbox, it.auto, PampaBase64.encode(it.card.mineral)) to it.at }.orEmpty()
  }

  /** F8.132 · Passo 5 · Il segno `st` di adesso per i contenuti di [group] (§ 3.8 punto 13), se c'è uno stato valido. */
  fun st(group: String): JsonObject? = archive.peek { a -> a.get(group)?.let { rec -> rec.valid?.let { GroupContent.st(it.r, it.print, rec.f?.takeIf { rec.moved }) } } }

  /** Per le prove (l'oracolo del § 8): la chiave dell'epoca [epoch], se questo dispositivo l'ha avuta. */
  internal fun keyAt(group: String, epoch: Int): ByteArray? = archive.peek { a -> a.get(group)?.keys?.get(epoch)?.copyOf() }

  /** Per le prove: l'impronta dell'ultimo atto valido. */
  internal fun validPrint(group: String): ByteArray? = archive.peek { a -> a.get(group)?.valid?.print?.copyOf() }

  /** Per le prove: gli atti scartati (`r|motivo`). */
  internal fun rejected(group: String): List<String> = archive.peek { a -> a.get(group)?.rejected?.toList().orEmpty() }

  private fun viewOf(rec: GroupRecord): GroupView {
    val v = rec.valid
    val body = v?.body
    return GroupView(
      rec.group, rec.name, rec.f, v?.r ?: 0, body?.epoch ?: 0,
      body?.members?.map {
        GroupMemberView(it.name, it.code, it.mailbox, it.n, it.mailbox in body.admins, it.mailbox == body.pr, it.root, PampaBase64.encode(it.mineral), rec.since[it.m] ?: 0)
      }.orEmpty(),
      body?.admins.orEmpty(), body?.pr, rec.managing, rec.why, rec.toConfirm != null, rec.removedAt != null || rec.exit != null || rec.leaving,
      rec.join != null, rec.pending.size, rec.rev, rec.managingSince, rec.toConfirm?.inviter, rec.closed,
      rec.exit?.takeIf { it.provisional }?.until, rec.paused, rec.viaB?.stopped == true || stSignal(rec), rec.readOnly,
      rec.resume != null && rec.viaB == null, rec.toConfirm?.at?.takeIf { it > 0 },
    )
  }

  // --- Creare, invitare, entrare -----------------------------------------------------------------------------------

  /**
   * Un gruppo nuovo, di cui sono l'unico membro, amministratore e protetto (punto 4). Rende l'id del gruppo subito: la
   * fila nasce appena c'è rete (il primo atto aspetta nell'archivio, col suo `op`, e riparte uguale).
   */
  suspend fun create(name: String, id: String? = null): String {
    require(name.isNotBlank()) { "un nome vuoto" }
    // F8.132b · Con [id] (scelto e salvato prima da chi chiama: lo stesso `op` di Mail) la creazione si ripete senza un
    // gruppo nuovo: se c'è già, riparte solo il suo primo atto.
    if (id != null && archive.peek { a -> a.get(id) } != null) {
      lock(id).withLock { quietly { driveLocked(id) } }
      flush()
      return id
    }
    val me = people.identity()
    val now = clock()
    val group = id ?: newId()
    val m = newId()
    val n = GroupQueueIds.newN()
    val f = GroupQueueIds.created(n)
    val w = me.work.epoch
    val token = GroupTokens.token(GroupTokens.seed(me.work, group, m), 1)
    val built = GroupBuilder.create(group, f, name, selfMember(me, 1, m), me.work, TokenRow.token(me.mailbox, token, w, 1))
    val op = GroupBuilder.newOp()
    val body = GroupQueueBodies.create(op, n, me.mailbox, built.act)
    val gesture = newId()
    lock(group).withLock {
      archive.edit { a ->
        val rec = a.add(group)
        rec.f = f
        rec.name = name
        rec.m = m
        val notices = listOf(GroupOut(people.selfGroupEnvelope(GroupMessages.fila(newId(), now, group, f, 1)), SELF_LABEL, group = false))
        rec.pending += PendingGesture(gesture, buildJsonObject { put("t", "crea") }, now, flight = Flight(op, 1, body, notices, create = true, prints = listOf(PeoplePrints.delivery(token))))
        rec.outcome(gesture, GestureOutcome(GestureOutcome.PENDING))
      }
      quietly { driveLocked(group) }
    }
    flush()
    return group
  }

  /**
   * Invito il contatto [code] (punto 8): un `invito-gruppo` nella nostra conversazione a due. Quando chiede di entrare
   * con questo invito, lo approvo da solo, una volta.
   */
  suspend fun inviteContact(group: String, code: String, flush: Boolean = true) {
    lock(group).withLock { inviteContactLocked(group, code) }
    if (flush) this.flush()
  }

  /**
   * F8.132b · I pezzi dei metodi `chat.group.*` senza attese, da fare **dentro** il punto d'uscita del gestore della Chat,
   * con la serratura del gruppo già presa ([withGroup]): un permesso cambiato al punto d'uscita non lascia effetti.
   */
  internal suspend fun <T> withGroup(group: String, block: () -> T): T = lock(group).withLock { block() }

  /** F8.132b · [inviteContact] dentro la serratura del gruppo, senza rete. */
  internal fun inviteContactLocked(group: String, code: String) {
    val me = people.identity()
    val now = clock()
    val c = checkNotNull(people.snapshot().contacts[code]?.takeIf { it.accepted }) { "$code non è (ancora) un contatto" }
    val token = PeoplePrints.newToken()
    val name = archive.edit { a ->
      val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
      val v = checkNotNull(rec.valid) { "il gruppo non è pronto" }
      check(me.mailbox in v.body.admins) { "invita un amministratore" }
      rec.invites[token] = GivenGroupInvite(KIND_CONTACT, c.card.mailbox, now + INVITE_CONTACT_MS)
      rec.name
    }
    people.queueContactPmx1(code, GroupMessages.invitoGruppo(newId(), now, group, name, token, me.card), "invito nel gruppo")
  }

  /** Il QR del gruppo (punto 8): 24 ore, 100 ingressi; le richieste le approva a mano un amministratore. */
  suspend fun qr(group: String, flush: Boolean = true): GroupInvite {
    val invite = lock(group).withLock { qrLocked(group) }
    if (flush) this.flush()
    return invite
  }

  /** F8.132b · [qr] dentro la serratura del gruppo, senza rete. */
  internal fun qrLocked(group: String): GroupInvite {
    val me = people.identity()
    val now = clock()
    val token = PeoplePrints.newToken()
    archive.edit { a ->
      val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
      val v = checkNotNull(rec.valid) { "il gruppo non è pronto" }
      check(me.mailbox in v.body.admins) { "il QR lo fa un amministratore" }
      rec.invites[token] = GivenGroupInvite(KIND_QR, null, now + QR_MS)
      people.queueGroupOut(emptyList(), listOf(PrintOp(add = true, kind = "invite.group", print = PeoplePrints.invite(PampaBase64.decode(token)))))
    }
    return GroupInvite(group, token, me.card)
  }

  /** Ho inquadrato il QR di un gruppo: chiedo di entrare (punto 8), e lo dico ai miei altri dispositivi. */
  suspend fun join(invite: GroupInvite, flush: Boolean = true) {
    lock(invite.group).withLock { joinLocked(invite) }
    if (flush) this.flush()
  }

  /** F8.132b · [join] dentro la serratura del gruppo, senza rete. */
  internal fun joinLocked(invite: GroupInvite) {
    val me = people.identity()
    archive.edit { a ->
      val fx = Fx()
      startJoin(a.add(invite.group), invite.admin, invite.token, me, clock(), fx)
      commit(invite.group, fx)
    }
  }

  /** «Entra» su un `invito-gruppo` arrivato da un contatto. */
  suspend fun acceptInvite(group: String, flush: Boolean = true) {
    lock(group).withLock { acceptInviteLocked(group) }
    if (flush) this.flush()
  }

  /** F8.132b · [acceptInvite] dentro la serratura del gruppo, senza rete. */
  internal fun acceptInviteLocked(group: String) {
    val me = people.identity()
    archive.edit { a ->
      val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
      val inv = checkNotNull(rec.invited) { "nessun invito per questo gruppo" }
      val fx = Fx()
      startJoin(rec, inv.admin, inv.invite, me, clock(), fx)
      rec.invited = null
      commit(group, fx)
    }
  }

  /** Approvo a mano le richieste [ms] (le appartenenze): un atto ogni [JOIN_BATCH] ingressi. Rende gli id dei gesti. */
  suspend fun approve(group: String, ms: List<String>): List<String> {
    val ids = ms.distinct().chunked(JOIN_BATCH).map { chunk ->
      enqueueGesture(group, buildJsonObject { put("t", ENTRA); putJsonArray("ms") { chunk.forEach { add(JsonPrimitive(it)) } } })
    }
    lock(group).withLock { quietly { driveLocked(group) } }
    flush()
    return ids
  }

  // --- Uscire (punti 9 e 10) -----------------------------------------------------------------------------------------

  /**
   * F8.132 · Passo 6 · Esco da [group] (§ 3.8 punti 9 e 10). Il fatto `left` per la Chat c'è subito, e da lì il gruppo
   * tace. **Da membro**: `esco` firmato a tutti gli amministratori, e subito il segno d'uscita definitivo con la pulizia
   * (gettone e riserve via dalla casella). **Da amministratore**: l'atto che mi toglie (senza epoca nuova) entra fra i
   * gesti, davanti a tutti, e per Mail sono già fuori; se a gestire non resta nessuno che non sia `gone`, l'atto porta
   * anche la `nomina` del successore ([successor], o il membro più vecchio che non è `gone`); se sono il protetto e Mail
   * ha scelto il successore, anche la `protezione` («Nomina e passa»). Quando il server conferma l'atto: segno e pulizia,
   * come un membro. [drive] `false`: l'atto parte al giro del motore.
   */
  suspend fun leave(group: String, successor: String? = null, drive: Boolean = true) {
    lock(group).withLock {
      val admin = leaveLocked(group, successor)
      if (admin && drive) quietly { driveLocked(group) }
      cleanupLocked(group)
    }
    flush()
  }

  /** F8.132b · [leave] dentro la serratura del gruppo, senza rete (il punto d'uscita di `chat.group.leave`). `true` da amministratore. */
  internal fun leaveLocked(group: String, successor: String? = null): Boolean {
    val me = people.identity()
    val admin = archive.edit { a ->
        val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
        val v = rec.valid
        check(v != null) { "non sono nel gruppo" }
        check(active(rec)) { "non sono nel gruppo" }
        val mine = checkNotNull(v.body.member(me.mailbox)) { "non sono nel gruppo" }
        if (successor != null) require(successor != me.mailbox && v.body.member(successor) != null) { "il successore non è nel gruppo" }
        val now = clock()
        rec.fact(ChatWire.GroupEvent.LEFT, now, who = me.mailbox to mine.root, target = me.mailbox to mine.root)
        rec.silent = true
        val fx = Fx()
        val admin = me.mailbox in v.body.admins
        if (admin) {
          rec.leaving = true
          rec.pending.add(0, PendingGesture(newId(), buildJsonObject { put("t", ESCI); successor?.let { put("succ", it) } }, now, repair = true))
          fx.dropView = true
          // F8.132b · Neon M3: con la base della via (B) da confermare l'atto aspetta la conferma, ma il segno definitivo e
          // la pulizia si fanno subito; resta solo il gettone di risposta della `ripresa`.
          if (rec.viaB?.pending == true) markLeaving(rec, v, mine, me, now, fx)
        } else {
          memberExit(rec, v, mine, me, now, fx)
        }
        commit(group, fx)
        admin
      }
    cleanupLocked(group)
    return admin
  }

  /**
   * F8.132 · Passo 6 · Le uscite prima dell'eliminazione dell'account e di «Ricomincia» (punto 10): esco da ogni gruppo
   * (gli atti dove amministro, `esco` dove sono membro) e riprovo fino a [timeoutMs] perché tutto parta. Ridà quanti
   * gruppi restano da chiudere: 0 vuol dire fatto; altrimenti Mail dice «Non riesco a uscire adesso dai tuoi N gruppi».
   */
  suspend fun leaveAll(timeoutMs: Long = LEAVE_ALL_MS): Int {
    for (g in groups()) {
      try {
        leave(g, drive = false)
      } catch (_: IllegalStateException) {
        // Uscito nel frattempo.
      } catch (_: IllegalArgumentException) {
      }
    }
    val deadline = System.nanoTime() + timeoutMs * 1_000_000L
    while (true) {
      run()
      // F8.132b · Sol, minore 2: i gruppi distinti, quelli con l'atto d'uscita da scrivere e quelli con un `esco` in coda.
      val open = archive.peek { a -> a.groups.values.filter { it.leaving && it.removedAt == null }.mapTo(HashSet()) { it.group } }
      for (label in people.queuedLabels(LEAVE_LABEL)) open += label.removePrefix(LEAVE_LABEL).trim()
      if (open.isEmpty() || System.nanoTime() >= deadline) return open.size
      delay(LEAVE_POLL_MS)
    }
  }

  /**
   * F8.132b · Neon M3: esco da amministratore mentre la base della via (B) aspetta la conferma. L'atto che mi toglie
   * aspetta la conferma; intanto il segno definitivo va nella rubrica e la pulizia si fa subito (il mio gettone, quello
   * del `rinnova`, le impronte che scadevano e le riserve): resta solo il gettone di risposta della `ripresa`.
   */
  private fun markLeaving(rec: GroupRecord, v: ValidState, mine: StateMember, me: PersonIdentity, now: Long, fx: Fx) {
    if (rec.exitMarked) return
    rec.exitMarked = true
    rec.m = mine.m
    fx.mark = GroupMarks.of(GroupExit(GroupExit.DEFINITIVE, mine.m, v.r, null, null, cleanup = false, at = now), rec.former, now)
    val drop = LinkedHashSet<String>()
    for (s in listOfNotNull(v, rec.lastGood)) s.row(me.mailbox)?.let { drop += PeoplePrints.delivery(it.token) }
    if (rec.renewN > 0) drop += PeoplePrints.delivery(GroupTokens.token(GroupTokens.seed(me.work, rec.group, mine.m), rec.renewN))
    drop += rec.expiring.keys
    rec.expiring.clear()
    for (print in drop) fx.prints += PrintOp(add = false, kind = "delivery", print = print)
    for (adm in rec.reserveSent.keys.toList()) dropReserveFor(rec, adm, me, fx)
    rec.reserveSent.clear()
    rec.received.clear()
  }

  /**
   * F8.132b · Le mie chiavi di lavoro sono cambiate (§ 3.8 punto 18; Sol B4, Neon B8): in ogni gruppo dove lo stato ha le
   * mie chiavi vecchie, da amministratore scrivo l'atto `chiavi-membro` per me; da membro mando `chiavi-membro` agli
   * amministratori. Chiamato dal cliente dopo `rotateWork`, fuori dalla sua serratura.
   */
  internal suspend fun onWorkRotated() {
    val me = people.identity()
    for (g in groups()) lock(g).withLock {
      val admin = archive.edit { a ->
        val rec = a.get(g) ?: return@edit null
        val fx = Fx()
        askKeys(rec, me, clock(), fx).also { commit(g, fx) }
      }
      if (admin == true) quietly { driveLocked(g) }
    }
    flush()
  }

  /**
   * `chiavi-membro` per le mie chiavi di adesso, se lo stato del gruppo ha quelle vecchie: il primo gettone dell'epoca
   * nuova; le riserve date sulle chiavi vecchie scadono fra 7 giorni come un gettone di prima, e si rifanno sulle nuove.
   * `true` da amministratore (il gesto è in attesa, lo scrivo io), `false` da membro, `null` se non serve.
   */
  private fun askKeys(rec: GroupRecord, me: PersonIdentity, now: Long, fx: Fx): Boolean? {
    val v = rec.valid ?: return null
    if (!active(rec) || rec.toConfirm != null) return null
    val f = rec.f ?: return null
    val mine = v.body.member(me.mailbox) ?: return null
    val w = me.work.epoch
    if (mine.work.epoch >= w) return null
    val n = nextTokenN(rec, w)
    val token = GroupTokens.token(GroupTokens.seed(me.work, rec.group, mine.m), n)
    val req = GroupRequests.chiaviMembro(rec.group, now, f, mine.m, token, n, me.mailbox, me.work)
    rec.keysAt = now
    rec.keysW = w
    for ((adm, sent) in rec.reserveSent.toList()) {
      val parts = sent.split('|').takeIf { it.size == 3 } ?: continue
      if (parts[0] == "$w" || "${parts[0]}|$adm|${parts[2]}" in rec.usedReserves) continue
      val work = me.works[parts[0].toIntOrNull() ?: continue] ?: continue
      val old = GroupTokens.reserve(GroupTokens.seed(work, rec.group, parts[1]), adm, parts[2].toLongOrNull() ?: continue)
      rec.expiring[PeoplePrints.delivery(old)] = now + TOKEN_KEEP_MS
      rec.reserveSent.remove(adm)
    }
    val admin = me.mailbox in v.body.admins
    if (admin) {
      rec.pending.removeAll { it.flight == null && it.intent.kind() == CHIAVI_MEMBRO && it.intent.optStr("a") == me.mailbox }
      val row = TokenRow.token(me.mailbox, token, w, n)
      rec.pending.add(0, PendingGesture(newId(), buildJsonObject { put("t", CHIAVI_MEMBRO); put("a", me.mailbox); put("m", mine.m); put("req", req); put("row", row.toJson()) }, now, repair = true))
    } else {
      fx.prints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(token))
      val admins = v.body.admins.filter { it != me.mailbox }
      for (adm in admins.filter { !goneNow(it) }.ifEmpty { admins }) {
        val am = v.body.member(adm) ?: continue
        val ar = v.row(adm) ?: continue
        fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.chiaviMembro(newId(), now, rec.group, req, token), ar.token, KEYS_LABEL, group = true)
      }
    }
    ensureReserves(rec, v, me, now, fx)
    return admin
  }

  /** `esco` a tutti gli amministratori (punto 9), e il segno definitivo: da qui per me il gruppo è chiuso. */
  private fun memberExit(rec: GroupRecord, v: ValidState, mine: StateMember, me: PersonIdentity, now: Long, fx: Fx) {
    val f = rec.f ?: return
    val req = GroupRequests.esco(rec.group, now, f, mine.m, me.mailbox, me.work)
    for (adm in v.body.admins) {
      if (adm == me.mailbox) continue
      val am = v.body.member(adm) ?: continue
      val ar = v.row(adm) ?: continue
      fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.esco(newId(), now, rec.group, req), ar.token, "$LEAVE_LABEL ${rec.group}", group = true)
    }
    rec.m = mine.m
    markDefinitive(rec, v, me, now, fx)
  }

  /**
   * F8.132 · Passo 6 · Il segno d'uscita **definitivo** (punto 9): la mia uscita, o quella provvisoria scaduta. Il gruppo
   * esce dalla Chat e non si legge più. Le impronte da togliere (il mio gettone nello stato [state], quello del
   * `rinnova` in attesa) vanno fra quelle che scadono, e la pulizia ([cleanupLocked]) le toglie con le riserve **dopo**
   * che il segno è scritto: se il telefono cade in mezzo, [reconcile] la finisce all'avvio.
   */
  private fun markDefinitive(rec: GroupRecord, state: ValidState?, me: PersonIdentity, now: Long, fx: Fx) {
    val m = rec.exit?.m ?: rec.m
    if (!rec.exitMarked) {
      state?.row(me.mailbox)?.let { rec.expiring[PeoplePrints.delivery(it.token)] = 0 }
      if (rec.renewN > 0 && m != null) rec.expiring[PeoplePrints.delivery(GroupTokens.token(GroupTokens.seed(me.work, rec.group, m), rec.renewN))] = 0
    }
    rec.exitMarked = false
    // F8.132b · La ripresa finisce con l'uscita: via anche il suo gettone di risposta (Neon M3).
    rec.resume?.let { res -> rec.expiring[PeoplePrints.delivery(replyToken(rec.group, res, me))] = 0 }
    rec.resume = null
    rec.viaB = null
    rec.lastGood = null
    rec.moving = null
    rec.exit = GroupExit(GroupExit.DEFINITIVE, m, state?.r ?: rec.exit?.r ?: 0, null, null, cleanup = true, at = now)
    rec.removedAt = now
    rec.leaving = false
    rec.silent = true
    rec.renewN = 0
    rec.renewAt = 0
    rec.askSince = null
    rec.paused = false
    rec.rotationSince = null
    rec.pending.clear()
    rec.requests.clear()
    rec.forwarded.clear()
    setManaging(rec, "removed", null)
    fx.dropView = true
    markOut(rec, fx)
  }

  /**
   * F8.132 · Passo 6 · La pulizia del segno definitivo (punto 9): via dalla casella le impronte che scadevano (il mio
   * gettone del gruppo, quelli di prima, quello del `rinnova`) e quelle delle mie riserve. Una seconda mossa
   * sull'archivio, dopo quella che ha scritto il segno.
   */
  private fun cleanupLocked(group: String) {
    if (archive.peek { a -> a.get(group)?.exit?.cleanup } != true) return
    val me = people.identity()
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val x = rec.exit?.takeIf { it.cleanup } ?: return@edit
      val fx = Fx()
      for (print in rec.expiring.keys) fx.prints += PrintOp(add = false, kind = "delivery", print = print)
      rec.expiring.clear()
      for (adm in rec.reserveSent.keys.toList()) dropReserveFor(rec, adm, me, fx)
      rec.reserveSent.clear()
      rec.received.clear()
      x.cleanup = false
      commit(group, fx)
    }
  }

  /** Il segno d'uscita e gli ex membri di [rec] nello stato delle persone: viaggiano nella copia della rubrica. */
  private fun markOut(rec: GroupRecord, fx: Fx) {
    fx.mark = GroupMarks.of(rec.exit, rec.former, clock())
  }

  /**
   * F8.132 · Passo 6 · **Prima di ogni altra cosa dei gruppi**, all'avvio (punto 9): finisce le pulizie dei segni
   * definitivi rimaste a metà, fa definitivi i segni provvisori scaduti, e prende i segni della copia della rubrica (dopo
   * un ripristino): un gruppo con un segno definitivo per la mia appartenenza non torna. Un segno provvisorio senza il
   * gruppo nell'archivio resta come segno, e scade: rileggere quella fila da capo è la ripresa del Passo 7.
   */
  suspend fun reconcile() {
    val me = people.identity()
    val marks = people.groupMarks()
    val all = archive.peek { a -> (a.groups.keys + marks.keys).toSortedSet().toList() }
    for (g in all) lock(g).withLock {
      archive.edit { a ->
        val now = clock()
        val mark = marks[g]
        val x = GroupMarks.exit(mark)
        val fx = Fx()
        var rec = a.get(g)
        if (rec == null && x != null) {
          rec = a.add(g)
          rec.m = x.m
          rec.exit = x
          rec.silent = true
          if (!x.provisional) rec.removedAt = x.at
        }
        if (rec == null) return@edit
        for ((k, v) in GroupMarks.former(mark)) if (rec.former[k] == null) rec.remember(k, v)
        val mine = rec.exit
        // F8.132b · Neon M3: l'uscita da amministratore che aspetta la conferma ha già il suo segno: l'atto resta da scrivere.
        if (x != null && !x.provisional && rec.removedAt == null && !rec.leaving && x.m != null && x.m == (mine?.m ?: rec.m) && x.at > (mine?.at ?: 0)) {
          // La copia sa di un'uscita definitiva più nuova di quello che ho qui.
          markDefinitive(rec, rec.valid, me, now, fx)
        }
        expire(rec, me, now, fx)
        commit(g, fx)
      }
      cleanupLocked(g)
    }
  }

  /** Il segno provvisorio scaduto diventa definitivo: voce `removed` senza `until`, poi la pulizia (punto 9). */
  private fun expire(rec: GroupRecord, me: PersonIdentity, now: Long, fx: Fx) {
    val x = rec.exit ?: return
    val until = x.until ?: return
    if (!x.provisional || now < until) return
    val mine = rec.valid?.body?.member(me.mailbox)
    rec.silent = false
    rec.fact(ChatWire.GroupEvent.REMOVED, now, target = mine?.let { it.mailbox to it.root })
    markDefinitive(rec, rec.valid, me, now, fx)
  }

  // --- I gesti degli amministratori (punto 4) ------------------------------------------------------------------------

  suspend fun rename(group: String, name: String): String {
    require(name.isNotBlank()) { "un nome vuoto" }
    return gesture(group, buildJsonObject { put("t", NOME); put("name", name) })
  }

  suspend fun remove(group: String, mailbox: String): String = gesture(group, target(group, TOGLI, mailbox))

  suspend fun appoint(group: String, mailbox: String): String = gesture(group, target(group, NOMINA, mailbox))

  suspend fun demote(group: String, mailbox: String): String = gesture(group, target(group, RUOLO_VIA, mailbox))

  /** Passo la protezione a un altro amministratore, o la spengo ([mailbox] `null`). Solo il protetto. */
  suspend fun passProtection(group: String, mailbox: String?): String =
    gesture(group, if (mailbox == null) buildJsonObject { put("t", PROTEZIONE) } else target(group, PROTEZIONE, mailbox))

  /** Solo un'epoca nuova (`chiavi`). */
  suspend fun rotate(group: String): String = gesture(group, buildJsonObject { put("t", CHIAVI) })

  /** Rifaccio la mia riga di `tk` col mio prossimo gettone (`gettone`, da amministratore per sé). */
  suspend fun renewToken(group: String): String = gesture(group, buildJsonObject { put("t", GETTONE) })

  /** F8.132b · Un id nuovo per un gruppo, scelto (e salvato) da chi crea prima di [create] (Sol B5). */
  internal fun newGroupId(): String = newId()

  /**
   * F8.132b · Sol B5, Neon M2: i gesti di Mail entrano **fermi** ([HELD]), dentro il punto d'uscita e con la serratura del
   * gruppo presa ([withGroup]); partono solo con [release], dopo che la Chat ha salvato l'`op` coi loro id. Se la Chat
   * cade in mezzo, un gesto fermo che nessuno libera scade dopo 7 giorni senza voce.
   */
  internal fun stageGestures(group: String, intents: List<JsonObject>): List<String> {
    val now = clock()
    return archive.edit { a ->
      val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
      intents.map { intent ->
        newId().also { id ->
          rec.pending += PendingGesture(id, intent, now, notBefore = HELD)
          rec.outcome(id, GestureOutcome(GestureOutcome.PENDING))
        }
      }
    }
  }

  /** F8.132b · Libera i gesti fermi [ids] di [group] (vedi [stageGestures]): partono al giro del motore. */
  internal fun release(group: String, ids: Collection<String>) {
    if (ids.isEmpty()) return
    val held = archive.peek { a -> a.get(group)?.pending?.any { it.id in ids && it.notBefore == HELD } == true }
    if (held) archive.edit { a -> a.get(group)?.pending?.forEach { if (it.id in ids && it.notBefore == HELD) it.notBefore = 0 } }
  }

  /** I gesti che aspettavano (il server, la conferma) ripartono subito; quelli fermi per la Chat no. */
  private fun wake(rec: GroupRecord) {
    for (p in rec.pending) if (p.notBefore != HELD) p.notBefore = 0
  }

  /** Il gesto entra nell'archivio senza partire (per le prove dei gesti insieme): parte con [run]. */
  internal fun enqueueGesture(group: String, intent: JsonObject, repair: Boolean = false): String {
    val id = newId()
    val now = clock()
    archive.edit { a ->
      val rec = a.get(group) ?: throw IllegalArgumentException("gruppo sconosciuto")
      rec.pending += PendingGesture(id, intent, now, repair = repair)
      rec.outcome(id, GestureOutcome(GestureOutcome.PENDING))
    }
    return id
  }

  /**
   * F8.132 · Passo 5 · Toglie il gesto [id] che non è ancora partito (la Chat che non arriva al punto d'uscita). Un gesto
   * già in volo resta: il suo esito arriva comunque. Ridà `true` se l'ha tolto.
   */
  internal fun dropGesture(group: String, id: String): Boolean = archive.edit { a ->
    val rec = a.get(group) ?: return@edit false
    val p = rec.pending.firstOrNull { it.id == id && it.flight == null } ?: return@edit false
    rec.pending.remove(p)
    rec.outcomes.remove(id)
    true
  }

  /**
   * Per le prove (Mara, uno Store modificato): le righe di `tk` dei prossimi atti scritti da questo dispositivo passano
   * di qui dopo i controlli. `null`: nessun ritocco.
   */
  @Volatile internal var tamperRows: ((group: String, rows: List<TokenRow>) -> List<TokenRow>)? = null

  /**
   * Per le prove (G18 del corredo): io che ho inoltrato l'ingresso di [mailbox] gli dico di no con un `ingresso-esito`
   * negativo, anche se l'atto che lo fa entrare è valido. Prima rileggo la fila senza dirgli di sì (il suo ingresso esce
   * dai miei inoltri), come uno Store che ha deciso di non confermarlo.
   */
  internal suspend fun refuseJoin(group: String, mailbox: String) {
    val me = people.identity()
    lock(group).withLock {
      archive.edit { a ->
        val rec = a.get(group) ?: return@edit
        rec.forwarded.removeAll { m -> rec.requests[m]?.card?.mailbox == mailbox }
      }
      quietly { readLocked(group) }
      archive.edit { a ->
        val rec = a.get(group) ?: return@edit
        val v = rec.valid ?: return@edit
        val f = rec.f ?: return@edit
        val x = v.body.member(mailbox) ?: return@edit
        val row = v.row(mailbox) ?: return@edit
        val fx = Fx()
        fx.outs += cdxbOut(me, mailbox, x.work.enc, x.work.epoch, GroupMessages.ingressoEsito(newId(), clock(), group, f, v.r, v.print, x.m, ok = false), row.token, ESITO_LABEL, group = true)
        commit(group, fx)
      }
    }
    flush()
  }

  /**
   * Per le prove (G03, G04, G17 del corredo): io, amministratore, tolgo [mailbox] con un atto **guasto per gli altri**:
   * un pacchetto in più in `pk`, quindi `fp` non torna (una colpa senza `who`, punto 3). Chi è tolto non vede `fp` e
   * legge nel suo `fuori` un atto che a prima vista torna: per lui l'uscita è da confermare (punto 9). L'atto va dritto
   * alla fila, senza passare dai gesti in attesa, e gli avvisi `fila` partono come per ogni atto.
   */
  internal suspend fun forgeBadRemoval(group: String, mailbox: String) {
    val me = people.identity()
    lock(group).withLock {
      readLocked(group)
      val body = archive.edit { a ->
        val rec = a.get(group) ?: return@edit null
        val v = rec.valid ?: return@edit null
        val f = rec.f ?: return@edit null
        val x = v.body.member(mailbox) ?: return@edit null
        val r = maxOf(rec.lastR, v.r) + 1
        val built = GroupBuilder.build(v, r, me.mailbox, me.work, listOf(GroupGesture.Remove(x.mailbox, x.m)), reservesFor(rec, v, me), GroupBuilder.newOp(), null, null)
        val good = built.act
        val bad = GroupAct(good.r, good.tk, good.th, good.state, good.pk + listOf(good.pk.first()), good.out, good.ph, good.fp, good.c)
        val fx = Fx()
        fx.outs += notices(rec, v, built, me, clock())
        commit(group, fx)
        GroupQueueBodies.act(f, r - 1, built.body.ops.first().op, built.admins, built.pa, bad)
      } ?: return@withLock
      api.writeAct(body)
      readLocked(group)
    }
    flushForWork()
  }

  /** Per le prove (G23): chiedo adesso il mio prossimo gettone a un amministratore (`rinnova`, punto 6). */
  internal suspend fun requestRenew(group: String) {
    val me = people.identity()
    lock(group).withLock {
      archive.edit { a ->
        val rec = a.get(group) ?: return@edit
        val v = rec.valid ?: return@edit
        val mine = v.body.member(me.mailbox) ?: return@edit
        val fx = Fx()
        sendRenew(rec, v, mine, me, clock(), fx)
        commit(group, fx)
      }
    }
    flush()
  }

  /**
   * Per le prove (la scena `gone`): rimando adesso la mia riserva a ogni altro amministratore dei miei gruppi, come la
   * prova del giorno dopo, e tengo le caselle che il server dice chiuse.
   */
  internal suspend fun probeAdmins() {
    val me = people.identity()
    absorbGone()
    for (g in groups()) lock(g).withLock {
      archive.edit { a ->
        val rec = a.get(g) ?: return@edit
        val v = rec.valid ?: return@edit
        val fx = Fx()
        val t = clock()
        for (adm in v.body.admins) if (adm != me.mailbox) probe(rec, v, adm, me, t, fx)
        rec.probedAt = t
        commit(g, fx)
      }
    }
    flush()
    absorbGone()
  }

  /** L'intenzione su [mailbox] con la sua appartenenza di adesso: se esce e rientra, il gesto non tocca la persona nuova. */
  internal fun target(group: String, t: String, mailbox: String): JsonObject {
    val m = archive.peek { a -> a.get(group)?.valid?.body?.member(mailbox)?.m } ?: throw IllegalArgumentException("non è nel gruppo")
    return buildJsonObject { put("t", t); put("a", mailbox); put("m", m) }
  }

  private suspend fun gesture(group: String, intent: JsonObject): String {
    val id = enqueueGesture(group, intent)
    lock(group).withLock { quietly { driveLocked(group) } }
    flush()
    return id
  }

  // --- Il giro --------------------------------------------------------------------------------------------------------

  /** Smista le note dei gruppi lasciate dal ritiro, poi legge e fa i gesti che le note hanno chiesto. */
  suspend fun receive() {
    val notes = people.groupNotes()
    if (notes.isEmpty()) return
    val me = people.identity()
    val handled = ArrayList<String>()
    val read = LinkedHashSet<String>()
    val drive = LinkedHashSet<String>()
    for (note in notes) {
      val group = groupOf(note.payload)
      if (group != null) lock(group).withLock {
        val fx = Fx()
        val needRead = try {
          archive.edit { a -> onNote(a, group, note, me, fx).also { commit(group, fx) } }
        } catch (c: CancellationException) {
          throw c
        } catch (_: RuntimeException) {
          // Una nota storta è di quella nota sola: si butta, il resto va avanti.
          false
        }
        if (needRead) read += group
        if (fx.drive) drive += group
      }
      handled += note.key
    }
    people.dropGroupNotes(handled)
    for (g in read + drive) lock(g).withLock {
      quietly {
        if (g in read) {
          readLocked(g)
          // F8.132b · Sol B7, Neon B2: un avviso con un'altra fila fa cercare lo spostamento subito.
          moveLocked(g)
        }
        if (g in drive) driveLocked(g)
      }
    }
    flush()
  }

  /** I gesti in attesa, le letture dovute, l'ingresso ripetuto, il `rinnova`, le impronte scadute, le riserve. */
  suspend fun run() {
    val me = people.identity()
    absorbGone()
    for (g in archive.peek { it.groups.keys.toList() }) lock(g).withLock { quietly { runGroup(g, me) } }
    // Gli avvisi dei gesti fatti nel giro partono subito, come dopo un gesto.
    flush()
    absorbGone()
  }

  /**
   * All'avvio: prima [reconcile] (le pulizie a metà e i segni della copia della rubrica), poi come [run] (le letture di
   * chi è rimasto spento più di un giorno sono già dovute).
   */
  suspend fun start() {
    reconcile()
    run()
  }

  /**
   * F8.132 · Passo 6 · Le caselle che il server ha detto chiuse nelle consegne (dal cliente), con la prima e l'ultima
   * volta: `gone` vuol dire viste chiuse in due giorni diversi (punto 4 bis).
   */
  private fun absorbGone() {
    val seen = people.takeGone()
    if (seen.isEmpty()) return
    archive.edit { a ->
      for ((k, t) in seen) {
        val o = a.gone[k]
        a.gone[k] = if (o == null || o.size != 2) longArrayOf(t, t) else longArrayOf(minOf(o[0], t), maxOf(o[1], t))
      }
      while (a.gone.size > GONE_KEEP) a.gone.remove(a.gone.entries.minByOrNull { it.value.last() }!!.key)
    }
  }

  /**
   * Prima di mandare le buste di gruppo rimaste in coda rileggo la loro fila (punto 7), poi svuoto la coda. F8.132b · Sol
   * B1, Neon B1: le PMX1 dei gruppi le tiene il cliente ([PeopleClient.flush]) da qualsiasi strada parta lo
   * svuotamento; partono solo da qui, per i gruppi riletti in rete con uno stato da cui si scrive, e con le serrature di
   * quei gruppi prese fino alla fine dell'invio (fra la rilettura e la busta non cambia niente). Le `CDXB` e i messaggi a
   * due partono sempre.
   */
  suspend fun flush() {
    quietly { flushForWork() }
  }

  /** F8.132b · [flush] col resoconto del cliente, per la coda in sottofondo (`PeopleOutboxWorker`). */
  internal suspend fun flushForWork(): FlushReport {
    val queued = people.groupsWithQueuedEnvelopes().toSortedSet().toList()
    val held = ArrayList<Mutex>()
    try {
      val ready = HashSet<String>()
      // Le serrature in ordine di id: nessun altro ne tiene due insieme.
      for (g in queued) {
        val l = lock(g)
        l.lock()
        held += l
        if (rereadForSend(g)) ready += g
      }
      // F8.132d · Sol C2: lo `st` di un compagno si registra senza la serratura del gruppo ([noteSt]): il permesso si
      // richiede di nuovo, sotto l'archivio, subito prima di consegnare le buste di ogni gruppo.
      // F8.132e · Sol D1: i gruppi di un lotto si guardano tutti sotto lo stesso monitor dell'archivio.
      return people.flushGroups(ready) { gs -> archive.peek { a -> gs.filterTo(HashSet()) { g -> a.get(g)?.let(::sendable) == true } } }
    } finally {
      for (l in held.asReversed()) l.unlock()
    }
  }

  /** F8.132b · La fila di [group] riletta in rete adesso, e lo stato permette di scrivere ([sendable]). */
  private suspend fun rereadForSend(group: String): Boolean {
    var ok = false
    quietly { ok = readChecked(group) }
    return ok && archive.peek { a -> a.get(group)?.let(::sendable) == true }
  }

  /**
   * F8.132b · Le PMX1 del gruppo possono partire: sono dentro con uno stato valido e confermato, la fila c'è ed è letta
   * fino in fondo (o è `forked`: la gestione si ferma, i messaggi no), niente ripresa in sospeso né base fermata.
   */
  private fun sendable(rec: GroupRecord): Boolean {
    if (rec.valid == null || rec.removedAt != null || rec.exit != null || rec.leaving) return false
    if (rec.vanished != null || rec.closed || rec.toConfirm != null || rec.readOnly) return false
    if (rec.readR < rec.lastR && rec.signal != ChatWire.GroupIntegrity.FORKED) return false
    if (rec.resume != null && rec.viaB == null) return false
    // F8.132c · Sol B2: anche lo `st` di un compagno già arrivato e non ancora guardato al giro ([stSignal]).
    return rec.viaB?.stopped != true && !stSignal(rec)
  }

  /**
   * F8.132c · Sol B2 (§ 3.8 punto 17 bis, D-98): sulla base della via (B) da confermare, uno `st` già arrivato da un
   * compagno del mio ultimo stato controllato che nomina, dalla base in poi, un atto che non conto ferma la scrittura da
   * subito, prima del giro che lo guarda ([signalsLocked], che poi ferma la base). Così nessuno svuotamento in mezzo
   * (`flushForWork`, il `flush` di [receive]) manda una busta già in coda sulla base provvisoria.
   */
  private fun stSignal(rec: GroupRecord): Boolean {
    val b = rec.viaB?.takeIf { it.pending } ?: return false
    val good = rec.lastGood ?: return false
    return rec.stWant.any { (author, st) ->
      if (good.body.member(author) == null || st.r < b.r || (st.f != null && st.f != rec.f)) return@any false
      val known = rec.prints[st.r]
      !(known != null && known[0] == 'v' && GroupActs.shortPrint(PampaBase64.decode(known.substring(1))) == st.h)
    }
  }

  /** F8.132b · Neon B4: è arrivato un messaggio del gruppo da [mailbox]: la sua casella non è chiusa. */
  fun markAlive(mailbox: String) {
    if (archive.peek { a -> a.gone.containsKey(mailbox) }) archive.edit { a -> a.gone.remove(mailbox) }
  }

  /** Tutto: le note, il giro, la coda. */
  suspend fun sync() {
    receive()
    run()
    flush()
  }

  /** Rilegge la fila di [group] adesso. */
  suspend fun read(group: String) = lock(group).withLock { readLocked(group) }

  private suspend fun runGroup(group: String, me: PersonIdentity) {
    val now = clock()
    val due = archive.peek { a ->
      a.get(group)?.let { rec ->
        rec.removedAt == null && rec.f != null && (rec.valid != null || rec.join != null) &&
          now - rec.lastRead >= (if (rec.valid?.body?.pr == me.mailbox) PROTECTED_READ_MS else DAY_MS)
      }
    } == true
    cleanupLocked(group)
    // F8.132 · Passo 6 · Senza rete la lettura e i gesti aspettano il giro dopo, ma la seconda mossa (le scadenze, i
    // controlli del punto 5 e del punto 11) gira lo stesso: una rotazione che il server non prende resta da fare, e dopo
    // un giorno è `waiting` con `rotation`.
    quietly {
      if (due) readLocked(group)
      // F8.132 · Passo 7 · La fila sparita si sposta (punto 17), gli `st` dei messaggi si guardano (punto 13), le
      // `ripresa` degli altri hanno risposta (punto 17 bis).
      moveLocked(group)
      signalsLocked(group, me)
      answerLocked(group, me)
      driveLocked(group)
    }
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val fx = Fx()
      val t = clock()
      val movable = toMove(rec, me)
      val stuckClosed = rec.closed && rec.readR >= rec.lastR && !movable
      val stuckVanished = rec.vanished != null && !movable
      if (rec.leaving && rec.exit == null && (stuckClosed || stuckVanished || rec.pending.none { it.intent.kind() == ESCI })) {
        // F8.132 · Passo 6 · L'uscita da amministratore che non si può più scrivere (rifiutata, o la fila non c'è più):
        // per Mail sono già fuori, quindi chiudo qui con il segno definitivo e la pulizia, come un membro. F8.132b · Sol B7,
        // Neon B2 e M3: una fila chiusa o sparita che si può ancora spostare aspetta lo spostamento (anche senza rete);
        // una che non si può spostare (la via (B) da confermare) non ferma l'uscita.
        markDefinitive(rec, rec.valid, me, t, fx)
      }
      // F8.132b · Neon M1: gli inviti scaduti si tolgono, con l'impronta del QR.
      val stale = rec.invites.filterValues { it.until < t }
      for ((token, inv) in stale) {
        rec.invites.remove(token)
        if (inv.kind == KIND_QR) fx.prints += PrintOp(add = false, kind = "invite.group", print = PeoplePrints.invite(PampaBase64.decode(token)))
      }
      // F8.132 · Passo 6 · L'uscita provvisoria scaduta diventa definitiva (punto 9).
      expire(rec, me, t, fx)
      // F8.132 · Passo 7 · I gesti scaduti anche senza rete (punto 19): `expired`; `unknown` per un atto in volo su una
      // fila che non si legge più (l'esito non si può più sapere).
      if (rec.removedAt == null) {
        for (p in rec.pending.toList()) {
          if (p.repair || t - p.createdAt < EXPIRE_MS) continue
          val fl = p.flight
          if (fl == null) finish(rec, p.id, GestureOutcome.REFUSED, "expired") else if (rec.vanished != null) finish(rec, p.id, GestureOutcome.REFUSED, "unknown")
        }
      }
      rec.dropped.entries.removeIf { t - it.value.at >= DROPPED_MS }
      rec.asks.removeIf { t - it.notBefore >= DAY_MS }
      if (rec.exit == null) {
        for (print in rec.expiring.filterValues { it <= t }.keys.toList()) {
          rec.expiring.remove(print)
          fx.prints += PrintOp(add = false, kind = "delivery", print = print)
        }
      }
      val j = rec.join
      if (j != null && j.admin != null && j.invite != null && rec.valid == null && t - j.sentAt >= HOUR_MS) sendJoin(rec, j, me, t, fx)
      val v = rec.valid
      if (v != null && active(rec)) {
        val mine = v.body.member(me.mailbox)
        if (mine != null && rec.renewN > 0 && t - rec.renewAt >= DAY_MS) sendRenew(rec, v, mine, me, t, fx)
        // F8.132b · `chiavi-membro` (punto 18): finché lo stato ha le mie chiavi vecchie, una volta al giorno.
        if (mine != null && mine.work.epoch < me.work.epoch && (rec.keysW != me.work.epoch || t - rec.keysAt >= DAY_MS)) {
          if (askKeys(rec, me, t, fx) == true) fx.drive = true
        }
        if (mine != null && mine.work.epoch >= rec.keysW) rec.keysW = 0
        ensureReserves(rec, v, me, t, fx)
        checks(a, rec, v, me, t, fx)
      }
      commit(group, fx)
    }
    cleanupLocked(group)
  }

  /**
   * F8.132 · Passo 6 · I controlli del giro su un gruppo in cui sono: la rotazione che aspetta da un giorno (`managing`
   * `waiting` con `rotation`, punto 5); la mia richiesta che aspetta un amministratore da un giorno (`paused`, punto
   * 11); e la prova del giorno dopo per un amministratore visto `gone` un giorno solo (punto 4 bis).
   */
  private fun checks(a: GroupArchive.Archive, rec: GroupRecord, v: ValidState, me: PersonIdentity, t: Long, fx: Fx) {
    if (v.rotationDue) {
      val since = rec.rotationSince ?: t.also { rec.rotationSince = it }
      if (t - since >= ROTATION_LATE_MS && rec.managing == "ok") {
        setManaging(rec, "waiting", "rotation")
        rec.managingSince = since
      }
    }
    val ask = rec.askSince
    if (!rec.paused && ask != null && t - ask >= PAUSE_MS && me.mailbox !in v.body.admins) {
      rec.paused = true
      rec.fact(ChatWire.GroupEvent.PAUSED, t)
      setManaging(rec, "waiting", "admins")
      rec.managingSince = ask
    }
    if (t - rec.probedAt >= DAY_MS) {
      var probed = false
      for (adm in v.body.admins) {
        if (adm == me.mailbox) continue
        val seen = a.gone[adm] ?: continue
        if (seen.size != 2 || seen[0] / DAY_MS != seen[1] / DAY_MS || t / DAY_MS == seen[1] / DAY_MS) continue
        if (probe(rec, v, adm, me, t, fx)) probed = true
      }
      if (probed) rec.probedAt = t
    }
  }

  /** La mia riserva di adesso per [adm], mandata di nuovo: chi la riceve la tiene una volta sola (punto 6). */
  private fun probe(rec: GroupRecord, v: ValidState, adm: String, me: PersonIdentity, now: Long, fx: Fx): Boolean {
    val parts = rec.reserveSent[adm]?.split('|')?.takeIf { it.size == 3 } ?: return false
    val w = parts[0].toIntOrNull() ?: return false
    val i = parts[2].toLongOrNull() ?: return false
    val work = me.works[w] ?: return false
    val am = v.body.member(adm) ?: return false
    val ar = v.row(adm) ?: return false
    val token = GroupTokens.reserve(GroupTokens.seed(work, rec.group, parts[1]), adm, i)
    fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.riserva(newId(), now, rec.group, parts[1], w, i, token), ar.token, RESERVE_LABEL, group = true)
    return true
  }

  // --- La lettura della fila (punti 3 e 7) ----------------------------------------------------------------------------

  /**
   * Legge la fila dall'ultimo atto giudicato e giudica ogni atto ([GroupChecker]). Le chiamate stanno fuori
   * dall'archivio; ogni pagina si giudica e si scrive in un colpo solo. [created]: subito dopo la creazione della fila.
   */
  private suspend fun readLocked(group: String, created: Boolean = false) {
    readChecked(group, created)
  }

  /**
   * F8.132b · La lettura, e se è arrivata in rete fino in fondo (per [flush]). Un atto che non si apre si scarta solo dopo
   * aver ripreso la persona dall'account in rete senza chiavi nuove ([refreshPersona], Neon B6): fino ad allora aspetta.
   */
  private suspend fun readChecked(group: String, created: Boolean = false): Boolean {
    var ok = readPass(group, created)
    val hook = refreshPersona
    if (ok && hook != null && unopenedHalt(group)) {
      val before = people.identity().works.size
      val online = try {
        hook()
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        false
      }
      val after = people.identity().works.size
      archive.edit { a -> a.get(group)?.let { rec -> rec.unopenedSynced = if (online && after == before) rec.unopenedR else 0 } }
      if (online) ok = readPass(group, false)
    }
    // F8.132 · Passo 7 · La ripresa (punto 17 bis): la via (B) o la base buttata cambiano lo stato, e si legge da lì.
    if (resumeLocked(group)) ok = readPass(group, false)
    return ok
  }

  /** La lettura si è fermata su un atto che non si apre, e la persona non è ancora stata ripresa per lui. */
  private fun unopenedHalt(group: String): Boolean = archive.peek { a ->
    a.get(group)?.let { rec -> rec.valid != null && rec.unopenedR > rec.readR && rec.unopenedSynced != rec.unopenedR } == true
  }

  /** Una passata di lettura. `true` se la fila si è letta in rete (anche fermandosi su un atto in sospeso). */
  private suspend fun readPass(group: String, created: Boolean): Boolean {
    val f = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      if (rec.removedAt != null || rec.f == null) return@peek null
      if (!created && rec.valid == null && rec.join == null && rec.pending.any { it.flight?.create == true }) return@peek null
      rec.f
    } ?: return false
    val me = people.identity()
    val reader = readerOf(me)
    // F8.132 · Passo 7 · Un atto scartato perché non si apriva si riguarda quando ho una chiave di lavoro nuova (punto 3).
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val v = rec.valid ?: return@edit
      if (rec.unopenedGiven > v.r && me.works.size > rec.unopenedWorks && rec.resume == null && rec.viaB == null) {
        rec.readR = v.r
        rec.unopenedGiven = 0
      }
    }
    var last: QueuePage? = null
    var halted = false
    var pages = 0
    while (pages++ < MAX_PAGES) {
      val since = archive.peek { a -> a.get(group)?.readR } ?: return false
      val page = try {
        api.readQueue(f, since)
      } catch (e: PeopleServerException) {
        if (e.code == "not_found" || e.code == "deleted" || e.code == "gone") {
          archive.edit { a -> a.get(group)?.let { lost(it, e.code) } }
          return false
        }
        throw e
      }
      last = page
      val stop = page.acts.isNotEmpty() && archive.edit { a ->
        val rec = a.get(group) ?: return@edit true
        val fx = Fx()
        var halt = false
        // F8.132 · Passo 7 · Gli atti fra il mio ultimo e il primo che il server tiene non ci sono più (oltre i 500): la
        // ripresa, e la conferma potrà essere solo quella leggera (punto 17 bis).
        val first = page.acts.firstOrNull { it.r > rec.readR }
        if (first != null && rec.valid != null && rec.exit == null && first.r > rec.readR + 1) {
          startResume(rec, first.r, gap = true, me, clock())
          halt = true
        }
        for (row in page.acts) {
          if (halt) break
          if (row.r <= rec.readR) continue
          if (!judge(rec, row, reader, me, fx)) {
            halt = true
            break
          }
        }
        rec.lastR = maxOf(rec.lastR, page.last)
        // F8.132 · Passo 6 · Chi scrive un atto valido c'è: una casella vista chiusa torna a contare (punto 4 bis).
        for (w in fx.alive) a.gone.remove(w)
        commit(group, fx)
        halt
      }
      if (stop) halted = true
      if (stop || !page.more) break
    }
    val page = last ?: return false
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val fx = Fx()
      val now = clock()
      rec.lastR = maxOf(rec.lastR, page.last)
      // F8.132 · Passo 5 · Un telefono rimasto fuori più a lungo della casella: le buste di quel tratto sono scadute.
      if (rec.valid != null && rec.lastRead > 0 && now - rec.lastRead >= MAILBOX_MS) rec.fact(STALE, now)
      rec.lastRead = now
      rec.serverAdmin = page.admin
      rec.closed = page.closed
      // F8.132 · Passo 7 · La fila c'è; letta fino all'ultimo atto è la base comune (b) del punto 17.
      rec.vanished = null
      if (!halted && !page.more && rec.readR >= page.last) rec.fullRead = now
      if (rec.validAt == 0L && rec.valid != null) rec.validAt = now
      while (rec.prints.size > PRINTS_KEEP) rec.prints.pollFirstEntry()
      // F8.132 · Passo 7 · La ripresa completa (senza via (B)): letto tutto coi pacchetti rifatti, il gruppo è cambiato.
      val res = rec.resume
      if (res != null && rec.viaB == null && !res.gap && !halted && rec.readR >= rec.lastR) {
        finishResume(rec, me, fx)
        rec.readOnly = false
        rec.fact(ChatWire.GroupEvent.CHANGED, now)
      }
      val v = rec.valid
      if (v != null && rec.removedAt == null && !rec.leaving && v.body.member(me.mailbox) != null) {
        // F8.132 · Passo 6 · Tolto da confermare: il gruppo per i messaggi resta (le buste si tengono da parte), ma
        // niente gestione né riserve.
        if (rec.exit == null) {
          threeBis(rec, v, me, now, fx, page.admin)
          ensureReserves(rec, v, me, now, fx)
          if (rec.resume == null && rec.viaB == null) keepAlive(rec, v, me, now)
        }
        fx.view = projection(rec, v, me)
      }
      commit(group, fx)
    }
    cleanupLocked(group)
    return true
  }

  /** Un atto della fila: il verdetto e quello che cambia qui. `false`: fermati (in sospeso, o tolto). */
  private fun judge(rec: GroupRecord, row: QueueRow, reader: GroupReader, me: PersonIdentity, fx: Fx): Boolean {
    val now = clock()
    val act = try {
      patch(row.toQueuedAct(), rec.resume)
    } catch (_: PeopleDetected) {
      reject(rec, row.r, GroupFault.PIECES.name)
      return true
    }
    // F8.132 · Passo 7 · Lo stesso numero con un'altra impronta, dal server a questo telefono: due file (punto 13).
    val print = PampaBase64.encode(act.print)
    val seen = rec.prints[row.r]
    if (seen != null && seen.substring(1) != print) {
      forked(rec, now)
      return false
    }
    val v = rec.valid
    val j = rec.join
    val f = rec.f!!
    val verdict = when {
      v != null -> GroupChecker.check(v, act, reader)
      j != null -> when (val x = GroupChecker.first(act, rec.group, f, reader, j.m, j.inviter, PampaBase64.decode(j.inviterRoot), now)) {
        // Un atto di prima del mio ingresso: non è per me.
        GroupVerdict.Unopened -> {
          rec.readR = row.r
          return true
        }
        else -> x
      }
      row.r == 1L -> GroupChecker.created(act, rec.group, f, reader).let {
        if (it is GroupVerdict.Valid && it.writer != me.mailbox) GroupVerdict.Rejected(GroupFault.STATE, null, "una fila creata da un altro") else it
      }
      else -> {
        rec.readR = row.r
        return true
      }
    }
    when (verdict) {
      is GroupVerdict.Valid -> {
        rec.prints[row.r] = "v$print"
        if (!applyValid(rec, verdict, me, now, fx, first = v == null)) return false
      }
      is GroupVerdict.RemovedMe -> {
        rec.prints[row.r] = "v$print"
        rec.readR = row.r
        if (rec.leaving || v == null) {
          // Uscivo comunque: l'uscita è fatta.
          markDefinitive(rec, v, me, now, fx)
          return false
        }
        if (rec.exit == null) {
          // F8.132 · Passo 6 · Tolto: da confermare per 7 giorni (punto 9). Il gettone resta, le buste del gruppo si
          // tengono da parte, e continuo a leggere la fila: una continuazione mi rimette dentro.
          val mine = v.body.member(me.mailbox)
          val until = now + EXIT_WAIT_MS
          rec.exit = GroupExit(GroupExit.PROVISIONAL, mine?.m ?: rec.m, row.r, verdict.print, until, cleanup = false, at = now)
          val w = v.body.member(verdict.writer)
          rec.fact(ChatWire.GroupEvent.REMOVED, now, who = w?.let { it.mailbox to it.root }, target = mine?.let { it.mailbox to it.root }, until = until)
          markOut(rec, fx)
        }
      }
      is GroupVerdict.Rejected -> {
        reject(rec, row.r, verdict.fault.name)
        rec.prints[row.r] = "x$print"
        if (v != null) {
          // F8.132 · Passo 7 · Un atto che non torna (punto 13): la voce `integrity` con `act`, e `who` quando la prova
          // la vedono tutti (la firma c'è); l'atto si tiene 30 giorni per `scartato`.
          if (seen == null) {
            val w = verdict.who?.let { v.body.member(it) }
            rec.fact(ChatWire.GroupEvent.INTEGRITY, now, who = w?.let { it.mailbox to it.root }, what = ChatWire.GroupIntegrity.ACT)
            dropped(rec, v, act, reader, now)
          }
          rejectedAct(rec, v, act, me, now, fx)
          if (verdict.who != null) continuation(rec, v, act, me, now)
        }
      }
      GroupVerdict.Unopened -> {
        if (rec.exit != null) {
          // Tolto da confermare: gli atti con la chiave nuova non sono per me (non sono continuazioni).
          reject(rec, row.r, GroupFault.UNOPENED.name)
          return true
        }
        // F8.132 · Passo 7 · Il mio pacchetto c'era, ma il server l'ha buttato: la ripresa (punto 17 bis).
        if (v != null && (act.pk + act.out).any { it.bytes == null }) {
          startResume(rec, row.r, gap = false, me, now)
          return false
        }
        // F8.132b · Neon B6: si scarta solo dopo aver ripreso la persona in rete senza chiavi nuove ([readChecked]).
        if (rec.unopenedR == row.r && rec.unopenedSynced == row.r && rec.unopenedWorks == me.works.size) {
          reject(rec, row.r, GroupFault.UNOPENED.name)
          rec.prints[row.r] = "x$print"
          // F8.132 · Passo 7 · Non so chi l'ha firmato: `integrity` con `act`, senza `who` (punto 3). Si riguarda se
          // arriva una mia chiave di lavoro nuova.
          if (v != null && seen == null) rec.fact(ChatWire.GroupEvent.INTEGRITY, now, what = ChatWire.GroupIntegrity.ACT)
          rec.unopenedGiven = row.r
        } else {
          if (rec.unopenedR != row.r || rec.unopenedWorks != me.works.size) rec.unopenedSynced = 0
          rec.unopenedR = row.r
          rec.unopenedWorks = me.works.size
          setManaging(rec, "waiting", "sync")
          return false
        }
      }
    }
    return true
  }

  private fun reject(rec: GroupRecord, r: Long, why: String) {
    rec.readR = r
    rec.rejected += "$r|$why"
    while (rec.rejected.size > REJECTED_KEEP) rec.rejected.removeAt(0)
    passed(rec, r, null)
  }

  /**
   * Gli atti in volo con un numero già passato: se l'atto a quel numero è il mio ([op]), è fatto; se no qualcuno è
   * passato prima, e il gesto si rifà da capo (conta come un `conflict`).
   */
  private fun passed(rec: GroupRecord, r: Long, op: String?) {
    for (p in rec.pending.toList()) {
      val fl = p.flight ?: continue
      if (fl.create || fl.r > r || fl.op == op) continue
      p.flight = null
      p.attempts++
      if (!p.repair && p.attempts >= CONFLICTS) finish(rec, p.id, GestureOutcome.REFUSED, "conflict")
    }
  }

  /** Un atto valido: lo stato nuovo e quello che cambia qui. `false`: l'atto mi ha fatto uscire, la lettura si ferma. */
  private fun applyValid(rec: GroupRecord, x: GroupVerdict.Valid, me: PersonIdentity, now: Long, fx: Fx, first: Boolean): Boolean {
    val prev = rec.valid
    val s = x.state
    val body = s.body
    rec.valid = s
    rec.readR = s.r
    rec.name = body.name
    rec.keys[body.epoch] = s.key
    rec.unopenedR = 0
    fx.alive += x.writer
    // F8.132 · Passo 7 · Quando è arrivato, al più presto, l'ultimo atto valido (per la fila tenuta viva e i 13 mesi).
    rec.validAt = if (x.writer == me.mailbox || rec.lastRead == 0L) now else maxOf(rec.lastRead, rec.validAt)
    if (rec.signal == ChatWire.GroupIntegrity.STUCK) rec.signal = null
    // F8.132 · Passo 6 · `admins` e `rotation` li cambia solo quello che aspettano (qui sotto e nel giro); F8.132 ·
    // Passo 7 · `confirm` (la via (B)) la conferma, `sync` della ripresa la sua fine.
    if (rec.managing == "waiting" && rec.why != "admins" && rec.why != "rotation" && rec.why != "confirm" && !(rec.why == "sync" && rec.resume != null)) {
      setManaging(rec, "ok", null)
    }
    val mine = body.member(me.mailbox)
    val was = prev?.body?.member(me.mailbox)
    if (was != null && mine == null) {
      // F8.132 · Passo 6 · Un atto valido senza di me (senza epoca nuova, quindi lo apro): la mia uscita da
      // amministratore, confermata dal server (punto 9). I suoi avvisi partono, poi il segno definitivo e la pulizia.
      val op = body.ops.firstOrNull()?.op
      for (p in rec.pending.toList()) {
        val fl = p.flight ?: continue
        if (!fl.create && fl.op == op && fl.r == s.r) {
          fx.outs += fl.notices
          finish(rec, p.id, GestureOutcome.DONE)
        }
      }
      if (!rec.silent) rec.fact(ChatWire.GroupEvent.LEFT, now, who = me.mailbox to was.root, target = me.mailbox to was.root)
      rec.m = was.m
      markDefinitive(rec, prev, me, now, fx)
      return false
    }
    val held = rec.exit
    if (held != null && held.provisional && mine != null && mine.m == held.m) {
      // F8.132 · Passo 6 · La continuazione (punto 9): un atto valido che si aggancia a quello prima della mia rimozione
      // e mi contiene con la stessa `m`. Il segno provvisorio si toglie, e le buste tenute da parte passano a Mail.
      rec.exit = null
      rec.fact(ChatWire.GroupEvent.RESTORED, now, target = me.mailbox to mine.root)
      markOut(rec, fx)
    }
    // F8.132 · Passo 6 · L'atto dopo l'uscita da sé di un amministratore è la sola rotazione (punto 5): la scrive un
    // amministratore che resta, dopo un tempo a caso fino a un minuto (come la continuazione).
    if (s.rotationDue) {
      if (rec.rotationSince == null) rec.rotationSince = now
      if (mine != null && me.mailbox in body.admins && !rec.leaving && rec.exit == null && rec.pending.none { it.intent.kind() == CHIAVI && it.intent.flag("rot") }) {
        rec.pending.add(0, PendingGesture(newId(), buildJsonObject { put("t", CHIAVI); put("rot", true) }, now, repair = true, notBefore = now + randomWait()))
        fx.drive = true
      }
    } else if (rec.rotationSince != null) {
      rec.rotationSince = null
      if (rec.managing == "waiting" && rec.why == "rotation") setManaging(rec, "ok", null)
    }
    rec.m = mine?.m
    // F8.132 · Passo 5 · I fatti per la Chat (prima del `done` del mio gesto, più sotto).
    val opNow = body.ops.firstOrNull()?.op
    val ours = rec.pending.firstOrNull { p ->
      p.flight?.let { fl -> if (fl.create) s.r == 1L && x.writer == me.mailbox else fl.op == opNow && fl.r == s.r } == true
    }?.id
    val formerBefore = rec.former.size
    factsOf(rec, prev, s, x.writer, ours, me, now)
    if (rec.former.size != formerBefore) markOut(rec, fx)
    if (first) {
      rec.join?.let { j -> if (x.toConfirm) rec.toConfirm = Confirm(j.inviter, s.r, s.print, j.m, now) }
      rec.join = null
    }

    // La mia riga (punto 3, «Il mio gettone»).
    val row = x.myRow
    if (row != null && mine != null) {
      val before = prev?.row(me.mailbox)
      val used = GroupMyToken.Used(
        rec.usedTokens.mapNotNull { k -> k.split('|').takeIf { it.size == 2 }?.let { it[0].toInt() to it[1].toLong() } }.toSet(),
        rec.usedReserves.mapNotNull { k -> k.split('|').takeIf { it.size == 3 }?.let { Triple(it[0].toInt(), it[1], it[2].toLong()) } }.toSet(),
      )
      val result = GroupMyToken.check(row, before, x.writer, x.tokensChange, x.mine, { w -> me.works[w]?.let { GroupTokens.seed(it, rec.group, mine.m) } }, used)
      when (result) {
        GroupMyToken.Row.OK -> {
          // F8.132b · Neon B5: un gettone o una riserva contano come usati, e il gettone di prima comincia a scadere, solo
          // quando la mia riga torna.
          if (row.isReserve) rec.usedReserves += "${row.w}|${row.adm}|${row.i}" else rec.usedTokens += "${row.w}|${row.n}"
          if (before != null && !before.token.contentEquals(row.token)) rec.expiring[PeoplePrints.delivery(before.token)] = now + TOKEN_KEEP_MS
          if (!row.isReserve && row.n == rec.renewN) {
            rec.renewN = 0
            rec.renewAt = 0
            // F8.132 · Passo 6 · Un amministratore ha risposto alla mia richiesta (punto 11).
            rec.askSince = null
            if (rec.paused) {
              rec.paused = false
              rec.fact(ChatWire.GroupEvent.RESUMED, now)
              if (rec.managing == "waiting" && rec.why == "admins") setManaging(rec, "ok", null)
            }
          }
          if (!row.isReserve && row.w == rec.keysW) rec.keysW = 0
        }
        GroupMyToken.Row.REDO -> {
          // F8.132 · Passo 5 · La prova la vedo solo io: la voce `integrity` con `token` dice chi l'ha guastata.
          rec.fact(ChatWire.GroupEvent.INTEGRITY, now, who = s.body.member(x.writer)?.let { it.mailbox to it.root }, what = ChatWire.GroupIntegrity.TOKEN)
          redo(rec, s, mine, me, now, fx)
        }
        GroupMyToken.Row.REFRESH -> {
          setManaging(rec, "waiting", "sync")
        }
      }
    }

    // Il mio atto in volo è passato: gli avvisi preparati partono adesso (punto 7).
    val op = body.ops.firstOrNull()?.op
    for (p in rec.pending.toList()) {
      val fl = p.flight ?: continue
      val ours = if (fl.create) s.r == 1L && x.writer == me.mailbox else fl.op == op && fl.r == s.r
      if (ours) {
        fx.outs += fl.notices
        finish(rec, p.id, GestureOutcome.DONE)
      }
    }
    passed(rec, s.r, op)

    // Le richieste soddisfatte; per un ingresso che ho inoltrato io, l'esito a chi entra (punto 8).
    for (o in body.ops) {
      if (o.gesture != GroupGestures.ENTRA) continue
      val m = o.m ?: continue
      val a = o.a ?: continue
      rec.requests.remove(m)
      rec.joinedR[m] = s.r
      if (rec.forwarded.remove(m) && x.writer != me.mailbox && mine != null) {
        val jm = body.member(a)
        val jr = s.row(a)
        if (jm != null && jr != null) {
          fx.outs += cdxbOut(me, a, jm.work.enc, jm.work.epoch, GroupMessages.ingressoEsito(newId(), now, rec.group, body.f, s.r, s.print, m, ok = true), jr.token, ESITO_LABEL, group = true)
        }
      }
    }
    while (rec.joinedR.size > JOINED_KEEP) rec.joinedR.remove(rec.joinedR.entries.minByOrNull { it.value }!!.key)

    // Le riserve ricevute: quelle comparse in tk sono consumate (punto 6), e quelle di chi non c'è più non servono.
    for (r2 in s.rows) if (r2.isReserve && r2.adm == me.mailbox) rec.received[r2.a]?.removeAll { it.second.token.contentEquals(r2.token) }
    val members = body.members.associateBy { it.mailbox }
    rec.received.entries.removeIf { (k, list) ->
      val xm = members[k]
      xm == null || run {
        list.removeAll { it.first != xm.m }
        list.isEmpty()
      }
    }

    // Chi smette di amministrare: tolgo le impronte delle riserve date a lui e non usate (punto 6).
    if (prev != null) for (adm in prev.body.admins) if (adm !in body.admins) dropReserveFor(rec, adm, me, fx)
    if (mine == null) for (adm in rec.reserveSent.keys.toList()) dropReserveFor(rec, adm, me, fx)
    return true
  }

  /**
   * F8.132 · Passo 6 · Chi scrive la continuazione (punto 9): ho scartato, con `who`, un atto che toglie qualcuno. Fra un
   * tempo a caso fino a un minuto, se nessun atto valido si è agganciato all'ultimo valido, scrivo `riallinea` (o la
   * rotazione, se è dovuta): fa da continuazione per chi era tolto, e l'avviso `fila` arriva anche a lui.
   */
  private fun continuation(rec: GroupRecord, v: ValidState, act: QueuedAct, me: PersonIdentity, now: Long) {
    if (me.mailbox !in v.body.admins || rec.exit != null || rec.leaving) return
    val f = rec.f ?: return
    val body = peekBody(rec.group, f, v, act, me) ?: return
    if (body.ops.none { it.gesture == GroupGestures.TOGLI }) return
    if (rec.pending.any { it.intent.kind() == RIALLINEA && it.intent.number("after") == v.r }) return
    rec.pending += PendingGesture(newId(), buildJsonObject { put("t", RIALLINEA); put("after", v.r) }, now, repair = true, notBefore = now + randomWait())
  }

  /** Il tempo a caso prima della rotazione o della continuazione (fino a [rotateWaitMs]): due telefoni non scrivono insieme. */
  private fun randomWait(): Long = if (rotateWaitMs <= 0) 0 else kotlin.random.Random.nextLong(rotateWaitMs + 1)

  /** Per le prove: l'attesa a caso prima della rotazione e della continuazione (punto 9: fino a 60 secondi). */
  @Volatile internal var rotateWaitMs: Long = 60_000L

  /**
   * F8.132 · Passo 5 · I fatti di un atto valido per la Chat: creato o entrato (il primo stato), poi nome, uscite,
   * ingressi, amministratori e protetto, ognuno con chi l'ha scritto e col mio gesto [gesture] se è mio.
   */
  private fun factsOf(rec: GroupRecord, prev: ValidState?, s: ValidState, writer: String, gesture: String?, me: PersonIdentity, now: Long) {
    val body = s.body
    val pb = prev?.body
    fun pair(mailbox: String?): Pair<String, String>? {
      mailbox ?: return null
      val root = body.member(mailbox)?.root ?: pb?.member(mailbox)?.root ?: rec.former[mailbox] ?: return null
      return mailbox to root
    }
    for (x in body.members) if (pb?.member(x.mailbox)?.m != x.m) rec.since.putIfAbsent(x.m, now)
    rec.since.keys.retainAll(body.members.mapTo(HashSet()) { it.m })
    val w = pair(writer)
    if (pb == null) {
      if (s.r == 1L && writer == me.mailbox) {
        rec.fact(ChatWire.GroupEvent.CREATED, now, w, null, body.name, gesture)
      } else {
        rec.fact(ChatWire.GroupEvent.JOINED, now, w, pair(me.mailbox), body.name, gesture)
      }
      return
    }
    if (pb.name != body.name) rec.fact(ChatWire.GroupEvent.RENAMED, now, w, null, body.name, gesture)
    for (x in pb.members) if (body.member(x.mailbox)?.m != x.m) {
      rec.remember(x.mailbox, x.root)
      rec.fact(ChatWire.GroupEvent.REMOVED, now, w, x.mailbox to x.root, null, gesture)
    }
    for (x in body.members) if (pb.member(x.mailbox)?.m != x.m) rec.fact(ChatWire.GroupEvent.JOINED, now, w, x.mailbox to x.root, null, gesture)
    for (a in body.admins) if (a !in pb.admins) rec.fact(ChatWire.GroupEvent.ADMIN, now, w, pair(a), null, gesture)
    for (a in pb.admins) if (a !in body.admins) rec.fact(ChatWire.GroupEvent.ADMIN, now, w, pair(a), null, gesture)
    if (pb.pr != body.pr) rec.fact(ChatWire.GroupEvent.PROTECTED, now, w, pair(body.pr), null, gesture)
  }

  /** La gestione cambia: [GroupRecord.managingSince] dice da quando è così (Domanda 1, `since` di `sync`). */
  private fun setManaging(rec: GroupRecord, state: String, why: String?) {
    if (rec.managing == state && rec.why == why) return
    rec.managing = state
    rec.why = why
    rec.managingSince = clock()
  }

  /** L'atto scartato porta un ingresso con un mio `inoltro`: dico «no» a chi entra (punto 8). */
  private fun rejectedAct(rec: GroupRecord, v: ValidState, act: QueuedAct, me: PersonIdentity, now: Long, fx: Fx) {
    if (rec.forwarded.isEmpty()) return
    val f = rec.f ?: return
    val body = peekBody(rec.group, f, v, act, me) ?: return
    for (o in body.ops) {
      if (o.gesture != GroupGestures.ENTRA) continue
      val m = o.m ?: continue
      val by = runCatching { o.inoltro?.id("w") }.getOrNull()
      if (m !in rec.forwarded || by != me.mailbox) continue
      val q = rec.requests[m] ?: continue
      fx.outs += cdxbOut(me, q.card.mailbox, q.card.work.enc, q.card.work.epoch, GroupMessages.ingressoEsito(newId(), now, rec.group, f, act.r, act.print, m, ok = false), q.token.token, ESITO_LABEL, group = true)
      rec.forwarded.remove(m)
      rec.requests.remove(m)
    }
  }

  /** Lo stato dentro un atto, se lo so aprire (con la chiave di adesso o col mio pacchetto), senza giudicarlo. */
  private fun peekBody(group: String, f: String, v: ValidState, act: QueuedAct, me: PersonIdentity): GroupStateBody? {
    val keys = buildList {
      add(v.key)
      for (piece in act.pk) {
        val bytes = piece.bytes ?: continue
        for (work in me.works.values) runCatching { GroupPackets.openPacket(work.enc, group, f, act.r, me.mailbox, bytes) }.getOrNull()?.let { add(it.key) }
      }
    }
    for (k in keys) {
      val body = runCatching { GroupStateBody.parse(GroupStateCipher.open(k, group, f, act.r, act.c).state.opened.d) }.getOrNull()
      if (body != null) return body
    }
    return null
  }

  /** La mia riga non torna (punto 15): da amministratore il gesto `gettone`, da membro il `rinnova`. */
  private fun redo(rec: GroupRecord, s: ValidState, mine: StateMember, me: PersonIdentity, now: Long, fx: Fx) {
    if (me.mailbox in s.body.admins) {
      if (rec.pending.none { it.intent.kind() == GETTONE }) {
        rec.pending += PendingGesture(newId(), buildJsonObject { put("t", GETTONE) }, now, repair = true)
        fx.drive = true
      }
    } else {
      sendRenew(rec, s, mine, me, now, fx)
    }
  }

  private fun sendRenew(rec: GroupRecord, s: ValidState, mine: StateMember, me: PersonIdentity, now: Long, fx: Fx) {
    val f = rec.f ?: return
    val w = me.work.epoch
    val n = if (rec.renewN > 0) rec.renewN else nextTokenN(rec, w)
    val token = GroupTokens.token(GroupTokens.seed(me.work, rec.group, mine.m), n)
    // F8.132b · Neon B5: a tutti gli amministratori attivi (se sono tutti `gone`, a tutti): uno basta che risponda.
    val admins = s.body.admins.filter { it != me.mailbox }
    if (admins.isEmpty()) return
    val to = admins.filter { !goneNow(it) }.ifEmpty { admins }
    val req = GroupRequests.rinnova(rec.group, now, f, mine.m, token, w, n, me.mailbox, me.work)
    fx.prints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(token))
    for (admin in to) {
      val am = s.body.member(admin) ?: continue
      val ar = s.row(admin) ?: continue
      fx.outs += cdxbOut(me, admin, am.work.enc, am.work.epoch, GroupMessages.rinnova(newId(), now, rec.group, req, token), ar.token, RENEW_LABEL, group = true)
    }
    rec.renewN = n
    rec.renewAt = now
    // F8.132 · Passo 6 · Da quando la mia richiesta più vecchia aspetta un amministratore (punto 11, `since`).
    if (rec.askSince == null) rec.askSince = now
  }

  /**
   * Il mio prossimo numero di gettone per l'epoca di lavoro [w]. F8.132b · Neon B5: oltre il numero più alto che il JSON
   * tiene esatto (2^53 - 1) si riprende il primo numero mai usato.
   */
  private fun nextTokenN(rec: GroupRecord, w: Int): Long {
    val used = rec.usedTokens.mapNotNullTo(HashSet()) { k -> k.split('|').takeIf { it.size == 2 && it[0] == "$w" }?.get(1)?.toLongOrNull() }
    val top = used.maxOrNull() ?: 0L
    if (top < MAX_TOKEN_N) return top + 1
    var n = 1L
    while (n in used) n++
    return n
  }

  /** La casella [mailbox] è `gone` adesso (dentro o fuori la serratura breve dell'archivio: è rientrante). */
  private fun goneNow(mailbox: String): Boolean = archive.peek { a -> gone(a, mailbox) }

  /** Punto 3 bis: lo stato dice che amministro e il server no. Fermo i gesti e chiedo `riallinea`, una volta per atto. */
  private fun threeBis(rec: GroupRecord, v: ValidState, me: PersonIdentity, now: Long, fx: Fx, serverAdmin: Boolean) {
    val iAmAdmin = me.mailbox in v.body.admins
    if (iAmAdmin && !serverAdmin) {
      if (!(rec.managing == "stopped" && rec.why == "server")) rec.fact(ChatWire.GroupEvent.INTEGRITY, now, what = ChatWire.GroupIntegrity.SERVER)
      setManaging(rec, "stopped", "server")
      realign(rec, v, me, now, fx)
    } else if (rec.managing == "stopped" && rec.why == "server") {
      setManaging(rec, "ok", null)
      // F8.132 · Passo 5 · La gestione riparte: i gesti che aspettavano il server partono subito.
      rec.fact(ChatWire.GroupEvent.RESUMED, now)
      wake(rec)
    }
  }

  private fun realign(rec: GroupRecord, v: ValidState, me: PersonIdentity, now: Long, fx: Fx) {
    if (rec.realignedR >= v.r) return
    val f = rec.f ?: return
    rec.realignedR = v.r
    for (adm in v.body.admins) {
      if (adm == me.mailbox) continue
      val am = v.body.member(adm) ?: continue
      val ar = v.row(adm) ?: continue
      fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.riallinea(newId(), now, rec.group, f, v.r), ar.token, REALIGN_LABEL, group = true)
    }
  }

  /**
   * Punto 6: una riserva pronta per ogni amministratore (me escluso), dai conti fissi. La riserva è la prima `i` non
   * ancora comparsa in `tk`: due miei dispositivi mandano la stessa, e mandarla due volte non fa danni.
   */
  private fun ensureReserves(rec: GroupRecord, v: ValidState, me: PersonIdentity, now: Long, fx: Fx) {
    val m = rec.m ?: return
    if (v.body.member(me.mailbox) == null || rec.toConfirm != null) return
    val w = me.work.epoch
    var seed: ByteArray? = null
    for (adm in v.body.admins) {
      if (adm == me.mailbox) continue
      var i = 1L
      while ("$w|$adm|$i" in rec.usedReserves) i++
      val want = "$w|$m|$i"
      if (rec.reserveSent[adm] == want) continue
      val am = v.body.member(adm) ?: continue
      val ar = v.row(adm) ?: continue
      val g = seed ?: GroupTokens.seed(me.work, rec.group, m).also { seed = it }
      val token = GroupTokens.reserve(g, adm, i)
      fx.prints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(token))
      fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.riserva(newId(), now, rec.group, m, w, i, token), ar.token, RESERVE_LABEL, group = true)
      rec.reserveSent[adm] = want
    }
  }

  private fun dropReserveFor(rec: GroupRecord, adm: String, me: PersonIdentity, fx: Fx) {
    val sent = rec.reserveSent.remove(adm) ?: return
    val parts = sent.split('|')
    if (parts.size != 3) return
    if ("${parts[0]}|$adm|${parts[2]}" in rec.usedReserves) return
    val work = me.works[parts[0].toIntOrNull() ?: return] ?: return
    val token = GroupTokens.reserve(GroupTokens.seed(work, rec.group, parts[1]), adm, parts[2].toLongOrNull() ?: return)
    fx.prints += PrintOp(add = false, kind = "delivery", print = PeoplePrints.delivery(token))
  }

  /** Il gruppo per i messaggi ([PeopleGroup]): membri con le chiavi e il gettone di adesso, le chiavi delle epoche. */
  private fun projection(rec: GroupRecord, v: ValidState, me: PersonIdentity): PeopleGroup {
    val body = v.body
    val rows = v.rowsByMailbox
    val members = body.members.associate { x ->
      x.code to GroupMember(
        x.name, x.code, x.mailbox, x.root, PampaBase64.encode(x.work.enc), PampaBase64.encode(x.work.sign), x.work.epoch,
        PampaBase64.encode(rows.getValue(x.mailbox).token), sig = PampaBase64.encode(x.work.sig),
      )
    }
    val head = body.pr ?: body.admins.first()
    return PeopleGroup(rec.group, body.name, body.member(head)?.code ?: "", body.epoch, rec.keys.toMap(), members, PampaBase64.encode(rows.getValue(me.mailbox).token))
  }

  // --- I gesti in attesa (punti 15 e 19) ------------------------------------------------------------------------------

  private class Next(val id: String, val flight: Flight?, val repair: Boolean, val createdAt: Long)

  /**
   * Fa i gesti in attesa, uno alla volta: legge, rifà il gesto sopra lo stato di adesso con una chiave nuova, prepara gli
   * avvisi, salva l'atto in volo e lo manda. Un `conflict` lo rifà da capo (fino a 5 volte, punto 19); una risposta persa
   * rimanda lo stesso corpo con lo stesso `op`.
   */
  private suspend fun driveLocked(group: String) {
    var guard = 0
    while (guard++ < DRIVE_MAX) {
      val now = clock()
      val next = archive.peek { a ->
        val rec = a.get(group) ?: return@peek null
        if (rec.removedAt != null || rec.closed || rec.exit != null || rec.vanished != null) return@peek null
        rec.pending.firstOrNull { it.notBefore <= now }?.let { Next(it.id, it.flight, it.repair, it.createdAt) }
      } ?: return cleanupLocked(group)
      if (next.flight == null && !next.repair && now - next.createdAt >= EXPIRE_MS) {
        archive.edit { a -> a.get(group)?.let { finish(it, next.id, GestureOutcome.REFUSED, "expired") } }
        continue
      }
      if (next.flight?.create != true) readLocked(group)
      val me = people.identity()
      val flight = archive.edit { a ->
        val rec = a.get(group) ?: return@edit null
        val p = rec.pending.firstOrNull { it.id == next.id } ?: return@edit null
        val fx = Fx()
        val saved = p.flight
        // F8.132b · Sol B6: dopo la rilettura, un atto già salvato non riparte se intanto la gestione si è fermata.
        if (saved != null && !saved.create && (rec.removedAt != null || rec.exit != null || blocked(rec, p.intent.kind()))) {
          p.notBefore = clock() + HOUR_MS
          return@edit null
        }
        (saved ?: prepare(a, rec, p, me, clock(), fx)).also { commit(group, fx) }
      } ?: continue
      // Punto 6: i miei gettoni nuovi sono nella casella prima che l'atto li mostri.
      for (print in flight.prints) api.addPrint("delivery", print)
      try {
        if (flight.create) {
          val made = api.createQueue(flight.body)
          if (made.f != archive.peek { a -> a.get(group)?.f }) throw PeopleDetected("la fila creata ha un altro id")
        } else {
          api.writeAct(flight.body)
        }
      } catch (e: PeopleServerException) {
        if (e.code == "not_admin") {
          if (!notAdmin(group, next.id, me)) return
          continue
        }
        if (!refused(group, next.id, e, me)) return
        continue
      }
      readLocked(group, created = flight.create)
    }
  }

  /**
   * F8.132b · Neon B7: il server dice `not_admin`. Prima rileggo. Se lo stato non mi ha più amministratore (il ruolo tolto,
   * o tolto dal gruppo) il gesto è `refused` con `not_admin`, senza la voce `integrity` né `riallinea` (la mia uscita da
   * amministratore diventa un `esco`); se mi ha ancora amministratore è il punto 3 bis, che la lettura ha già segnato, e il
   * gesto aspetta.
   */
  private suspend fun notAdmin(group: String, id: String, me: PersonIdentity): Boolean {
    archive.edit { a -> a.get(group)?.pending?.firstOrNull { it.id == id }?.flight = null }
    readLocked(group)
    return archive.edit { a ->
      val rec = a.get(group) ?: return@edit false
      val p = rec.pending.firstOrNull { it.id == id } ?: return@edit true
      val v = rec.valid
      val now = clock()
      when {
        v != null && rec.exit == null && me.mailbox in v.body.admins -> p.notBefore = now + if (rec.serverAdmin == false) HOUR_MS else RETRY_MS
        p.intent.kind() == ESCI -> p.notBefore = 0
        else -> finish(rec, id, GestureOutcome.REFUSED, "not_admin")
      }
      true
    }
  }

  /**
   * F8.132b · Sol B6: la gestione è ferma per un gesto di tipo [kind]. La base della via (B) da confermare e la ripresa in
   * sospeso fermano tutto, uscita compresa (l'atto aspetta la conferma); due file (anche se `managing` è cambiato dopo) e
   * il gruppo solo da leggere fermano tutto tranne l'uscita.
   */
  private fun blocked(rec: GroupRecord, kind: String?): Boolean {
    if (rec.viaB?.pending == true || (rec.resume != null && rec.viaB == null)) return true
    if (kind == ESCI) return false
    return rec.signal == ChatWire.GroupIntegrity.FORKED || (rec.managing == "stopped" && rec.why == "integrity") || rec.readOnly
  }

  /** Il server non ha preso l'atto: `true` se si può passare al gesto dopo. */
  private fun refused(group: String, id: String, e: PeopleServerException, me: PersonIdentity): Boolean = archive.edit { a ->
    val rec = a.get(group) ?: return@edit false
    val p = rec.pending.firstOrNull { it.id == id } ?: return@edit true
    val now = clock()
    val fx = Fx()
    val go = when (e.code) {
      "conflict" -> {
        p.flight = null
        p.attempts++
        e.last?.let { rec.lastR = maxOf(rec.lastR, it) }
        if (!p.repair && p.attempts >= CONFLICTS) finish(rec, id, GestureOutcome.REFUSED, "conflict")
        true
      }
      "rate_limited" -> {
        p.notBefore = now + (e.retryAfterSeconds ?: 60L) * 1000
        true
      }
      "op_reused" -> {
        finish(rec, id, GestureOutcome.REFUSED, "bad_request")
        true
      }
      "gone", "not_found", "deleted" -> {
        // L'atto non è stato scritto: il gesto aspetta.
        p.flight = null
        if (e.code == "gone") {
          // F8.132 · Passo 8 · `gone` a chi scrive vuol dire fila chiusa **o** cancellata col segno, e S16 non dice
          // quale (`reason` non fa parte del contratto, domande.md 6.1; trovato preparando la prova d'incontro). Lo dice
          // la lettura, al giro dopo: `deleted` è la fila sparita da spostare (punto 17), `closed` la fila chiusa, con
          // l'atto che la chiude ancora da leggere. Fino ad allora niente spostamento (né `vanished` né `closed`) e il
          // gesto non riparte.
          p.notBefore = now + RETRY_MS
          rec.lastRead = 0
        } else {
          // F8.132 · Passo 7 · La fila è sparita (punto 17): il gesto aspetta lo spostamento.
          lost(rec, e.code)
        }
        true
      }
      "protected", "bad_request", "too_large", "exists" -> {
        finish(rec, id, GestureOutcome.REFUSED, e.code)
        true
      }
      else -> when {
        e.retryable -> {
          p.notBefore = now + RETRY_MS
          true
        }
        e.status == 401 || e.status == 403 -> false
        else -> {
          finish(rec, id, GestureOutcome.REFUSED, e.code)
          true
        }
      }
    }
    commit(group, fx)
    go
  }

  private sealed class Plan {
    class Act(val gestures: List<GroupGesture>, val prints: List<String> = emptyList()) : Plan()
    object Done : Plan()
    object Stale : Plan()
    class Refused(val why: String) : Plan()
  }

  /** L'atto del gesto [p] sopra lo stato di adesso, con gli avvisi già chiusi; `null` se il gesto è finito o aspetta. */
  private fun prepare(a: GroupArchive.Archive, rec: GroupRecord, p: PendingGesture, me: PersonIdentity, now: Long, fx: Fx): Flight? {
    val v = rec.valid
    val f = rec.f
    val kind = p.intent.kind()
    // F8.132 · Passo 7 · Da confermare con la via (B) niente gesti di gestione, uscita compresa (parte alla conferma, o
    // sopra lo stato vero); due file o un gruppo solo da leggere fermano la gestione, non l'uscita (punti 13, 17 bis).
    val held = blocked(rec, kind)
    if (v == null || f == null || rec.toConfirm != null || held) {
      // Il primo stato da confermare non fa gesti di gestione (punto 8); senza stato non c'è niente da costruire.
      p.notBefore = now + HOUR_MS
      return null
    }
    if (kind == ESCI && me.mailbox !in v.body.admins) {
      // F8.132 · Passo 6 · Nel frattempo non amministro più: esco da membro, con `esco` (punto 9).
      rec.pending.remove(p)
      v.body.member(me.mailbox)?.let { memberExit(rec, v, it, me, now, fx) }
      return null
    }
    if (me.mailbox !in v.body.admins) {
      finish(rec, p.id, GestureOutcome.REFUSED, "not_admin")
      return null
    }
    if (v.rotationDue && kind != CHIAVI && kind != ESCI && kind != RIALLINEA) {
      // F8.132 · Passo 6 · Prima la rotazione (punto 5): il gesto aspetta che sia scritta.
      p.notBefore = maxOf(p.notBefore, rec.pending.firstOrNull { it.intent.kind() == CHIAVI }?.notBefore ?: 0, now + RETRY_MS)
      return null
    }
    val plan = try {
      plan(rec, v, p.intent, me) { gone(a, it) }
    } catch (_: PeopleDetected) {
      Plan.Refused("bad_request")
    } catch (_: RuntimeException) {
      Plan.Refused("bad_request")
    }
    val act = when (plan) {
      Plan.Done -> return null.also { finish(rec, p.id, GestureOutcome.DONE) }
      Plan.Stale -> return null.also { finish(rec, p.id, GestureOutcome.STALE) }
      is Plan.Refused -> return null.also { finish(rec, p.id, GestureOutcome.REFUSED, plan.why) }
      is Plan.Act -> plan
    }
    val r = maxOf(rec.lastR, v.r) + 1
    val built = try {
      val tamper = tamperRows?.let { t -> { rows: List<TokenRow> -> t(rec.group, rows) } }
      GroupBuilder.build(v, r, me.mailbox, me.work, act.gestures, reservesFor(rec, v, me), GroupBuilder.newOp(), null, tamper)
    } catch (b: GroupRuleBroken) {
      finish(rec, p.id, GestureOutcome.REFUSED, b.fault.name.lowercase())
      return null
    } catch (_: IllegalArgumentException) {
      finish(rec, p.id, GestureOutcome.REFUSED, "bad_request")
      return null
    }
    val op = built.body.ops.first().op
    val body = GroupQueueBodies.act(f, r - 1, op, built.admins, built.pa, built.act)
    val desc = act.gestures.joinToString(",", transform = ::describe)
    return Flight(op, r, body, notices(rec, v, built, me, now), create = false, prints = act.prints, desc = desc).also { p.flight = it }
  }

  /** Un gesto in breve, per il registro dei miei atti ([GroupRecord.acts]). */
  private fun describe(g: GroupGesture): String = when (g) {
    is GroupGesture.Join -> "entra:${g.member.mailbox}"
    is GroupGesture.Remove -> "togli:${g.mailbox}"
    is GroupGesture.Leave -> "esce:${g.mailbox}"
    is GroupGesture.Appoint -> "nomina:${g.mailbox}"
    is GroupGesture.Demote -> "ruolo-via:${g.mailbox}"
    is GroupGesture.Protect -> "protezione:${g.mailbox ?: "spenta"}"
    is GroupGesture.Rename -> "nome"
    GroupGesture.Rotate -> "chiavi"
    is GroupGesture.MemberKeys -> "chiavi-membro:${g.mailbox}"
    is GroupGesture.Token -> "gettone:${g.mailbox}"
    GroupGesture.Realign -> "riallinea"
    is GroupGesture.Move -> "sposta"
  }

  private fun plan(rec: GroupRecord, v: ValidState, intent: JsonObject, me: PersonIdentity, goneOf: (String) -> Boolean): Plan {
    val body = v.body
    fun who(): StateMember? = body.member(intent.id("a"))
    return when (intent.kind()) {
      NOME -> intent.str("name").let { if (body.name == it) Plan.Done else Plan.Act(listOf(GroupGesture.Rename(it))) }
      TOGLI -> {
        val x = who() ?: return Plan.Done
        if (x.m != intent.id("m")) Plan.Stale else Plan.Act(listOf(GroupGesture.Remove(x.mailbox, x.m)))
      }
      NOMINA -> {
        val x = who() ?: return Plan.Stale
        when {
          x.m != intent.id("m") -> Plan.Stale
          x.mailbox in body.admins -> Plan.Done
          else -> Plan.Act(listOf(GroupGesture.Appoint(x.mailbox, x.m)))
        }
      }
      RUOLO_VIA -> {
        val x = who() ?: return Plan.Done
        when {
          x.m != intent.id("m") -> Plan.Stale
          x.mailbox !in body.admins -> Plan.Done
          else -> Plan.Act(listOf(GroupGesture.Demote(x.mailbox, x.m)))
        }
      }
      PROTEZIONE -> {
        val to = intent.optId("a")
        when {
          body.pr == to -> Plan.Done
          to == null -> Plan.Act(listOf(GroupGesture.Protect(null, null)))
          else -> {
            val x = who() ?: return Plan.Stale
            if (x.m != intent.id("m")) Plan.Stale else Plan.Act(listOf(GroupGesture.Protect(x.mailbox, x.m)))
          }
        }
      }
      // F8.132 · Passo 6 · La rotazione dovuta (`rot`) non serve più se un altro l'ha già scritta.
      CHIAVI -> when {
        intent.flag("rot") && !v.rotationDue -> Plan.Done
        // F8.132 · Passo 7 · La fila tenuta viva non serve più se intanto è arrivato un atto valido (punto 17).
        intent.flag("alive") && clock() - rec.validAt < KEEP_ALIVE_MS -> Plan.Done
        else -> Plan.Act(listOf(GroupGesture.Rotate))
      }
      GETTONE -> {
        val mine = body.member(me.mailbox) ?: return Plan.Refused("not_member")
        val w = me.work.epoch
        val n = nextTokenN(rec, w)
        val token = GroupTokens.token(GroupTokens.seed(me.work, rec.group, mine.m), n)
        Plan.Act(listOf(GroupGesture.Token(me.mailbox, mine.m, TokenRow.token(me.mailbox, token, w, n))), listOf(PeoplePrints.delivery(token)))
      }
      GETTONE_MEMBRO -> {
        val x = who() ?: return Plan.Done
        val row = TokenRow.parse(intent["row"] as JsonObject)
        when {
          x.m != intent.id("m") -> Plan.Stale
          v.row(x.mailbox)?.token?.contentEquals(row.token) == true -> Plan.Done
          else -> Plan.Act(listOf(GroupGesture.Token(x.mailbox, x.m, row, intent["req"] as JsonObject)))
        }
      }
      ENTRA -> {
        val ms = (intent["ms"] as JsonArray).map { (it as JsonPrimitive).content }
        var n = body.members.maxOfOrNull { it.n } ?: 0
        val joins = ms.mapNotNull { rec.requests[it] }.filter { q -> body.member(q.card.mailbox) == null }.distinctBy { it.card.mailbox }.map { q ->
          n += 1
          val c = q.card
          val inoltro = q.inoltro?.takeIf { runCatching { it.id("w") }.getOrNull() != me.mailbox }
          GroupGesture.Join(StateMember(c.name, c.code, c.mailbox, c.rootB64, c.work, c.mineral, n, q.m), q.req, q.token, inoltro)
        }
        when {
          joins.isNotEmpty() -> Plan.Act(joins)
          ms.any { m -> body.members.any { it.m == m } } -> Plan.Done
          else -> Plan.Stale
        }
      }
      // F8.132b · Le chiavi nuove di un membro, o le mie (punto 18): fatto se lo stato ha già quelle o più nuove.
      CHIAVI_MEMBRO -> {
        val x = who() ?: return Plan.Done
        val row = TokenRow.parse(intent["row"] as JsonObject)
        when {
          x.m != intent.id("m") -> Plan.Stale
          x.work.epoch >= row.w -> Plan.Done
          else -> {
            val prints = if (x.mailbox == me.mailbox) listOf(PeoplePrints.delivery(row.token)) else emptyList()
            Plan.Act(listOf(GroupGesture.MemberKeys(x.mailbox, x.m, intent["req"] as JsonObject, row)), prints)
          }
        }
      }
      // F8.132 · Passo 6 · La continuazione (`after`) non serve più se un atto valido si è già agganciato; dopo l'uscita
      // da sé di un amministratore la continuazione è la rotazione (punto 9).
      RIALLINEA -> when {
        intent.number("after").let { it != null && it != v.r } -> Plan.Done
        v.rotationDue -> Plan.Act(listOf(GroupGesture.Rotate))
        else -> Plan.Act(listOf(GroupGesture.Realign))
      }
      ESCE -> {
        val x = who() ?: return Plan.Done
        when {
          x.m != intent.id("m") -> Plan.Done
          x.mailbox in body.admins -> Plan.Refused("not_member")
          else -> Plan.Act(listOf(GroupGesture.Leave(x.mailbox, x.m, intent["req"] as JsonObject)))
        }
      }
      ESCI -> {
        val mine = body.member(me.mailbox) ?: return Plan.Done
        val others = body.members.filter { it.mailbox != me.mailbox }
        val gs = ArrayList<GroupGesture>()
        if (others.isNotEmpty()) {
          // Punto 10: il successore lo sceglie chi esce (Mail, o il più vecchio che non è `gone`), se a gestire non
          // resterebbe nessuno che non sia `gone`; con Mail che lo sceglie, e io protetto, anche la protezione.
          val chosen = intent.optStr("succ")?.let { body.member(it) }?.takeIf { it.mailbox != me.mailbox }
          val present = body.admins.any { it != me.mailbox && !goneOf(it) }
          val heir = chosen ?: if (present) null else {
            val members = others.filter { it.mailbox !in body.admins }
            members.filter { !goneOf(it.mailbox) }.minByOrNull { it.n } ?: members.minByOrNull { it.n }
          }
          if (heir != null && heir.mailbox !in body.admins) gs += GroupGesture.Appoint(heir.mailbox, heir.m)
          if (chosen != null && body.pr == me.mailbox) gs += GroupGesture.Protect(chosen.mailbox, chosen.m)
        }
        // Senza nessun altro l'atto mi toglie e basta, con `a` vuoto: la fila si chiude (punto 9).
        gs += GroupGesture.Leave(me.mailbox, mine.m)
        Plan.Act(gs)
      }
      else -> Plan.Refused("bad_request")
    }
  }

  /** Per ogni membro, la riserva più vecchia che mi ha dato per la sua appartenenza di adesso (punto 6). */
  private fun reservesFor(rec: GroupRecord, v: ValidState, me: PersonIdentity): Map<String, TokenRow> = buildMap {
    for (x in v.body.members) {
      if (x.mailbox == me.mailbox) continue
      rec.received[x.mailbox]?.firstOrNull { it.first == x.m && it.second.adm == me.mailbox }?.let { put(x.mailbox, it.second) }
    }
  }

  /**
   * Gli avvisi `fila` dell'atto (punto 7), chiusi prima di mandarlo: a ogni membro dello stato nuovo col gettone dello
   * stato di prima (a chi entra, col gettone della sua richiesta), a chi è tolto col suo gettone di prima, e ai miei
   * altri dispositivi.
   */
  private fun notices(rec: GroupRecord, v: ValidState, built: GroupBuilt, me: PersonIdentity, now: Long): List<GroupOut> {
    val f = built.body.f
    val r = built.body.r
    fun fila() = GroupMessages.fila(newId(), now, rec.group, f, r)
    val out = ArrayList<GroupOut>()
    for (x in built.body.members) {
      if (x.mailbox == me.mailbox) continue
      val row = v.row(x.mailbox) ?: built.rows.firstOrNull { it.a == x.mailbox } ?: continue
      out += cdxbOut(me, x.mailbox, x.work.enc, x.work.epoch, fila(), row.token, NOTICE_LABEL, group = true)
    }
    for (x in built.change?.removed.orEmpty()) {
      val row = v.row(x.mailbox) ?: continue
      out += cdxbOut(me, x.mailbox, x.work.enc, x.work.epoch, fila(), row.token, NOTICE_LABEL, group = true)
    }
    out += GroupOut(people.selfGroupEnvelope(fila()), SELF_LABEL, group = false)
    return out
  }

  private fun finish(rec: GroupRecord, id: String, state: String, why: String? = null) {
    val p0 = rec.pending.firstOrNull { it.id == id }
    val t = p0?.intent?.kind()
    // F8.132 · Passo 6 · Il registro dei miei atti: i gesti dell'atto che il server ha preso.
    if (state == GestureOutcome.DONE) p0?.flight?.desc?.let {
      rec.acts += it
      while (rec.acts.size > GroupRecord.ACTS) rec.acts.removeAt(0)
    }
    rec.pending.removeAll { it.id == id }
    rec.outcome(id, GestureOutcome(state, why))
    // F8.132 · Passo 5 · L'esito del gesto per la Chat: `done`, o `refused` col motivo (`stale` compreso).
    val now = clock()
    when (state) {
      GestureOutcome.DONE -> rec.fact(ChatWire.GroupEvent.DONE, now, gesture = id, what = t)
      GestureOutcome.REFUSED -> rec.fact(ChatWire.GroupEvent.REFUSED, now, gesture = id, what = t, why = why)
      GestureOutcome.STALE -> rec.fact(ChatWire.GroupEvent.REFUSED, now, gesture = id, what = t, why = ChatWire.GroupRefused.STALE)
    }
  }

  // --- F8.132 · Passo 7 · La fila sparita e lo spostamento (punto 17) -------------------------------------------------

  /** Chi legge la fila: io con tutte le mie chiavi di lavoro, e le radici dei miei contatti. */
  private fun readerOf(me: PersonIdentity) =
    GroupReader(me.mailbox, me.code, me.card.root, me.works, people.snapshot().contacts.values.associate { it.card.mailbox to it.card.root })

  /**
   * La fila non si legge più. `not_found` e `deleted` (il segno): è **sparita**, la sposta un amministratore dalla base
   * comune e i gesti aspettano lo spostamento (dopo 7 giorni, quello in volo è `unknown`). `gone` è la fila chiusa.
   */
  private fun lost(rec: GroupRecord, code: String) {
    if (rec.valid == null) return
    if (code == "gone") {
      rec.closed = true
    } else if (rec.vanished == null) {
      rec.vanished = code
      rec.moveTried = 0
    }
  }

  /**
   * Da spostare: la fila è sparita, o chiusa (letta fino in fondo) mentre il mio ultimo stato valido mi ha dentro. Anche
   * se sto uscendo da amministratore: il mio atto d'uscita aspetta la fila nuova (per Mail sono già fuori).
   */
  private fun toMove(rec: GroupRecord, me: PersonIdentity): Boolean {
    val v = rec.valid ?: return false
    if (rec.removedAt != null || rec.exit != null || rec.resume != null || rec.viaB != null || rec.toConfirm != null || rec.readOnly) return false
    if (v.body.member(me.mailbox) == null) return false
    return rec.vanished != null || (rec.closed && rec.readR >= rec.lastR)
  }

  private class MovePlan(val v: ValidState, val create: Boolean, val reserves: Map<String, TokenRow>)

  /** Gli atti della fila [f] dopo [since], tutte le pagine; l'ultimo numero e se è chiusa. */
  private class Scan(val acts: List<QueuedAct>, val last: Long, val closed: Boolean)

  private suspend fun scan(f: String, since: Long): Scan {
    val acts = ArrayList<QueuedAct>()
    var at = since
    var last = 0L
    var closed = false
    var pages = 0
    while (pages++ < MAX_PAGES) {
      val page = api.readQueue(f, at)
      last = page.last
      closed = page.closed
      for (row in page.acts) {
        at = maxOf(at, row.r)
        try {
          acts += row.toQueuedAct()
        } catch (_: PeopleDetected) {
          // Un atto storto non conta: si salta.
        }
      }
      if (!page.more || page.acts.isEmpty()) break
    }
    return Scan(acts, last, closed)
  }

  /**
   * **Lo spostamento** della fila sparita (punto 17). Dalla mia base (l'ultimo atto valido) calcolo `f'_1`…`f'_10` e le
   * leggo in ordine: se una ha uno `sposta` valido lo seguo. Se no, alla prima che non è chiusa: da amministratore, con
   * la base comune ((a) la fila chiusa letta fino in fondo; (b) cancellata, con una lettura completa di meno di 30
   * giorni) ed entro 13 mesi dalla base, la creo (`not_found`) o ci scrivo sopra; dopo `exists`, `conflict` o una
   * risposta persa rileggo e controllo. `i` cresce solo per una candidata chiusa (`closed` o `deleted`). Un membro cerca
   * soltanto. Una volta al giorno, o subito quando la fila sparisce.
   *
   * F8.132c · Sol B6, Neon R2: uno `sposta` mio già salvato in volo ([GroupRecord.moving]: la risposta o la rilettura
   * perse, un riavvio) si riconcilia al primo giro utile, senza il limite di ogni giorno. Il tentativo del giorno si conta
   * alla fine di una scansione in rete che non ha adottato niente e non lascia uno `sposta` in volo; un errore di rete
   * esce senza contarlo.
   */
  private suspend fun moveLocked(group: String) {
    val me = people.identity()
    val now = clock()
    val plan = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      if (!toMove(rec, me) || (rec.moving == null && rec.moveTried > 0 && now - rec.moveTried < DAY_MS)) return@peek null
      val v = rec.valid!!
      val base = rec.vanished == null || (rec.fullRead > 0 && now - rec.fullRead < MOVE_READ_MS)
      val fresh = rec.validAt == 0L || now - rec.validAt < MOVE_BASE_MS
      // F8.132b · Sol B6: con due file non si crea niente (si cerca soltanto).
      MovePlan(v, me.mailbox in v.body.admins && base && fresh && rec.signal != ChatWire.GroupIntegrity.FORKED, reservesFor(rec, v, me))
    } ?: return
    val reader = readerOf(me)
    val v = plan.v
    var scanned = false
    fun tried() {
      archive.edit { a -> a.get(group)?.let { rec -> if (scanned && rec.moving == null) rec.moveTried = clock() } }
    }
    for (i in 1..GroupLimits.MOVES) {
      val x = GroupQueueIds.moveSecret(v.key, group, v.body.f, v.r, i)
      val fi = GroupQueueIds.moved(x, v.body.admins, v.body.pr)
      val move = GroupMove(i, fi)
      var tries = 0
      while (true) {
        val found = try {
          scan(fi, 0)
        } catch (e: PeopleServerException) {
          when (e.code) {
            "not_found" -> null
            "deleted", "gone" -> {
              scanned = true
              break
            }
            else -> throw e
          }
        }
        // F8.132b · Sol B7: «una volta al giorno» conta da una lettura in rete riuscita, non da un tentativo senza rete.
        scanned = true
        if (found != null) {
          for (act in found.acts) {
            val ok = GroupChecker.check(v, act, reader, move) as? GroupVerdict.Valid ?: continue
            if (ok.state.body.ops.singleOrNull()?.gesture != GroupGestures.SPOSTA) continue
            adoptMove(group, fi, ok, act, found.last, me)
            readPass(group, false)
            return
          }
          if (found.closed) break
        }
        // F8.132b · Sol B7: dopo l'ultima scrittura c'è sempre ancora una lettura di controllo (anche dopo una risposta
        // persa); e `i` cresce sempre prima di guardare se posso creare. Una candidata con meno atti della base si usa:
        // il primo atto di una fila spostata ha l'`r` del server, da 1 in su (controllo 1 con lo spostamento).
        if (tries++ >= MOVE_TRIES || !plan.create) return tried()
        if (!stillMovable(group, me, v)) return tried()
        val flight = moveFlight(group, plan, move, x, found, me) ?: return tried()
        try {
          if (flight.create) api.createQueue(flight.body) else api.writeAct(flight.body)
        } catch (e: PeopleServerException) {
          when (e.code) {
            "exists", "conflict" -> {}
            "gone", "deleted" -> break
            else -> throw e
          }
        } catch (_: IOException) {
          // La risposta si è persa: rileggo e controllo prima di riscrivere (lo stesso corpo, lo stesso `op`).
        }
      }
    }
    // Tutte e dieci chiuse: da qui la gestione non va avanti (la via d'uscita è un gruppo nuovo). F8.132d · Neon § 5: uno
    // `sposta` in volo su una candidata ora chiusa non atterra più: si lascia, così il giorno di attesa vale.
    archive.edit { a -> a.get(group)?.let { it.moving = null } }
    tried()
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      setManaging(rec, "stopped", "server")
      // F8.132b · L'uscita da amministratore che aspettava lo spostamento non si può più scrivere: è fatta così.
      if (rec.leaving && rec.exit == null) {
        val fx = Fx()
        markDefinitive(rec, rec.valid, me, clock(), fx)
        commit(group, fx)
      }
    }
    cleanupLocked(group)
  }

  /** F8.132b · Sol B6: prima di scrivere lo `sposta`, la fila è ancora da spostare dalla stessa base, e senza due file. */
  private fun stillMovable(group: String, me: PersonIdentity, v: ValidState): Boolean = archive.peek { a ->
    val rec = a.get(group) ?: return@peek false
    toMove(rec, me) && rec.signal != ChatWire.GroupIntegrity.FORKED && rec.valid?.print?.contentEquals(v.print) == true
  }

  /**
   * F8.132b · Sol B7, Neon B2: lo `sposta` da scrivere sulla candidata [move], salvato con gli avvisi **prima** di mandarlo.
   * Se ce n'è già uno salvato per la stessa candidata e lo stesso numero, è quello (lo stesso corpo, lo stesso `op`).
   */
  private fun moveFlight(group: String, plan: MovePlan, move: GroupMove, x: ByteArray, found: Scan?, me: PersonIdentity): MoveFlight? = archive.edit { a ->
    val rec = a.get(group) ?: return@edit null
    val v = plan.v
    val create = found == null
    val r = if (found == null) v.r + 1 else found.last + 1
    rec.moving?.let { s -> if (s.baseR == v.r && s.i == move.i && s.create == create && s.r == r) return@edit s }
    val op = GroupBuilder.newOp()
    val built = try {
      GroupBuilder.build(v, r, me.mailbox, me.work, listOf(GroupGesture.Move(move)), plan.reserves, op, null, null)
    } catch (_: GroupRuleBroken) {
      return@edit null
    } catch (_: IllegalArgumentException) {
      return@edit null
    }
    val body = if (found == null) GroupQueueBodies.move(op, x, built.admins, built.pa, built.act) else GroupQueueBodies.act(move.f, found.last, op, built.admins, built.pa, built.act)
    MoveFlight(move.i, move.f, op, r, body, create, notices(rec, v, built, me, clock()), v.r).also { rec.moving = it }
  }

  /** Seguo lo `sposta` valido trovato su [fi]: la fila nuova, `rev` che continua, i gesti in volo da rifare lì. */
  private fun adoptMove(group: String, fi: String, x: GroupVerdict.Valid, act: QueuedAct, last: Long, me: PersonIdentity) = archive.edit { a ->
    val rec = a.get(group) ?: return@edit
    if (rec.f == fi) return@edit
    val fx = Fx()
    val now = clock()
    val rev = rec.rev
    // F8.132b · Gli avvisi del mio `sposta` partono adesso che la rilettura l'ha trovato valido.
    val mine = rec.moving
    if (mine != null && mine.fi == fi && x.state.body.ops.firstOrNull()?.op == mine.op) fx.outs += mine.notices
    rec.moving = null
    rec.f = fi
    rec.moved = true
    rec.vanished = null
    rec.closed = false
    rec.prints.clear()
    rec.dropped.clear()
    rec.stWant.clear()
    rec.lastR = last
    // I gesti in attesa ripartono sulla fila nuova, subito.
    for (p in rec.pending) {
      p.flight = null
      if (p.notBefore != HELD) p.notBefore = 0
    }
    rec.revBase = rev + 1 - x.state.r
    applyValid(rec, x, me, now, fx, first = false)
    rec.prints[act.r] = "v" + PampaBase64.encode(act.print)
    rec.valid?.let { s -> if (!rec.leaving && s.body.member(me.mailbox) != null) fx.view = projection(rec, s, me) }
    commit(group, fx)
  }

  /** Dopo 11 mesi senza un atto valido, un amministratore scrive un atto di sole chiavi: la fila resta viva (punto 17). */
  private fun keepAlive(rec: GroupRecord, v: ValidState, me: PersonIdentity, now: Long) {
    if (me.mailbox !in v.body.admins || rec.validAt == 0L || now - rec.validAt < KEEP_ALIVE_MS) return
    if (rec.pending.any { it.intent.kind() == CHIAVI && it.intent.flag("alive") }) return
    rec.pending += PendingGesture(newId(), buildJsonObject { put("t", CHIAVI); put("alive", true) }, now, repair = true)
  }

  // --- F8.132 · Passo 7 · La ripresa e la via (B) (punto 17 bis) -----------------------------------------------------

  /** I pacchetti rifatti arrivati con `pacchetti-ripresa` al posto di quelli buttati, se l'impronta è quella del server. */
  private fun patch(act: QueuedAct, res: Resume?): QueuedAct {
    if (res == null || res.redo[act.r] == null) return act
    fun fix(pieces: List<QueuedPiece>, base: Int) = pieces.mapIndexed { i, p ->
      if (p.bytes != null) p else res.packets(act.r, base + i).firstOrNull { GroupPackets.hash(it).contentEquals(p.hash) }?.let { QueuedPiece(it, p.hash) } ?: p
    }
    return QueuedAct(act.r, act.c, act.tk, fix(act.pk, 0), fix(act.out, OUT_INDEX))
  }

  /** Il mio gettone di risposta della ripresa: `risposta|<n>` dal seme dell'epoca di lavoro e dell'appartenenza. */
  private fun replyToken(group: String, res: Resume, me: PersonIdentity): ByteArray =
    GroupTokens.reply(GroupTokens.seed(me.works[res.w] ?: me.work, group, res.m), res.n)

  /**
   * Comincia la ripresa (punto 17 bis): l'atto [need] ha il mio pacchetto buttato dal server, o ([gap]) mancano gli atti
   * fino a lui. La lettura si ferma lì; `managing` aspetta con `sync`. `ripresa` parte alla fine della lettura.
   */
  private fun startResume(rec: GroupRecord, need: Long, gap: Boolean, me: PersonIdentity, now: Long) {
    val v = rec.valid ?: return
    val res = rec.resume
    if (res != null) {
      res.need = maxOf(res.need, need)
      if (gap) res.gap = true
      return
    }
    val m = rec.m ?: v.body.member(me.mailbox)?.m ?: return
    rec.resume = Resume(rec.readR, kotlin.random.Random.nextLong(1, Long.MAX_VALUE), me.work.epoch, m, now, 0, need, gap)
    setManaging(rec, "waiting", "sync")
  }

  /** La ripresa è finita: via il gettone di risposta, e la gestione torna (se aspettava solo lei). */
  private fun finishResume(rec: GroupRecord, me: PersonIdentity, fx: Fx) {
    val res = rec.resume ?: return
    fx.prints += PrintOp(add = false, kind = "delivery", print = PeoplePrints.delivery(replyToken(rec.group, res, me)))
    rec.resume = null
    if (rec.managing == "waiting" && rec.why == "sync") setManaging(rec, "ok", null)
    // F8.132b · Sol B2: i gesti rimandati durante la ripresa ripartono subito.
    wake(rec)
  }

  /**
   * Il passo della ripresa, alla fine di ogni lettura: la conferma completa della base della via (B) coi pacchetti
   * arrivati; dopo un giorno senza risposte, la via (B); e `ripresa`, subito e poi una volta al giorno. `true` se lo
   * stato è cambiato e la lettura va ripresa da lì.
   */
  private suspend fun resumeLocked(group: String): Boolean {
    val now = clock()
    val look = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      val res = rec.resume ?: return@peek null
      if (rec.valid == null || rec.f == null || rec.removedAt != null) return@peek null
      Triple(rec.f!!, rec.viaB != null, !rec.readOnly && now - res.startedAt >= DAY_MS)
    } ?: return false
    val (f, hasBase, late) = look
    val me = people.identity()
    val reader = readerOf(me)
    var again = false
    if (hasBase) again = confirmLocked(group, f, reader, me)
    else if (late) again = viaBLocked(group, f, reader, me)
    sendResume(group, f, reader, me)
    return again
  }

  /**
   * `ripresa` ai membri del mio ultimo stato valido (e di quello di prima della base) e a quelli dell'atto più nuovo che
   * so aprire, col mio gettone di risposta registrato prima; con la via (B) porta la base. Una volta al giorno.
   */
  private suspend fun sendResume(group: String, f: String, reader: GroupReader, me: PersonIdentity) {
    val now = clock()
    val since = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      val res = rec.resume ?: return@peek null
      if (res.sentAt != 0L && now - res.sentAt < DAY_MS) null else rec.readR
    } ?: return
    val found = scan(f, since)
    val newest = archive.peek { a ->
      val res = a.get(group)?.resume
      found.acts.asReversed().firstNotNullOfOrNull { GroupChecker.peek(patch(it, res), group, f, reader) }
    }
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val res = rec.resume ?: return@edit
      val v = rec.valid ?: return@edit
      val fx = Fx()
      val token = replyToken(group, res, me)
      if (res.sentAt == 0L && rec.viaB == null) fx.prints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(token))
      res.deliver.clear()
      newest?.let { (body, rows) ->
        for (x in body.members) rows.firstOrNull { it.a == x.mailbox }?.let { res.deliver[x.mailbox] = Deliver(x.work.enc, x.work.epoch, it.token) }
      }
      val b = rec.viaB
      val sent = HashSet<String>()
      fun send(to: String, enc: ByteArray, epoch: Int, tk: ByteArray) {
        if (to == me.mailbox || !sent.add(to)) return
        val payload = GroupMessages.ripresa(newId(), now, group, f, res.m, res.since, token, b?.r, b?.print)
        fx.outs += cdxbOut(me, to, enc, epoch, payload, tk, RESUME_LABEL, group = true)
      }
      for ((box, d) in res.deliver) send(box, d.enc, d.epoch, d.token)
      for (s in listOfNotNull(v, rec.lastGood)) for (x in s.body.members) s.row(x.mailbox)?.let { send(x.mailbox, x.work.enc, x.work.epoch, it.token) }
      res.sentAt = now
      commit(group, fx)
    }
  }

  /**
   * **La via (B)** (punto 17 bis), dopo un giorno di ripresa senza risposte: la base è l'atto più nuovo che cambia epoca e
   * il cui pacchetto si apre ([GroupChecker.base]). Se passa, lo stato è da confermare (`changed`, `managing` aspetta con
   * `confirm`) e la lettura va avanti da lì; se no il gruppo si legge soltanto (`writing` `stopped` con `read_only`).
   */
  private suspend fun viaBLocked(group: String, f: String, reader: GroupReader, me: PersonIdentity): Boolean {
    val look = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      val v = rec.valid ?: return@peek null
      val m = rec.m ?: v.body.member(me.mailbox)?.m ?: return@peek null
      Triple(v, m, rec.resume)
    } ?: return false
    val (v, m, res) = look
    val found = scan(f, v.r)
    val acts = found.acts.map { patch(it, res) }
    var base: QueuedAct? = null
    var verdict: GroupVerdict? = null
    for (act in acts.filter { it.pk.isNotEmpty() }.sortedByDescending { it.r }) {
      val between = listOf(v.print) + acts.filter { it.r < act.r }.map { it.print }
      val x = GroupChecker.base(v, act, reader, between, m)
      if (x == GroupVerdict.Unopened) continue
      base = act
      verdict = x
      break
    }
    val act = base ?: return false
    // F8.132b · Sol B3 (condizione 3): i tratti che so aprire devono portare proprio a lei (F8.132c: tutti, dall'inizio).
    (verdict as? GroupVerdict.Valid)?.let { ok -> tract(v, acts, act, ok.state.body.p, reader, m)?.let { verdict = it } }
    return archive.edit { a ->
      val rec = a.get(group) ?: return@edit false
      if (rec.viaB != null || rec.resume == null || rec.valid?.print?.contentEquals(v.print) != true) return@edit false
      val fx = Fx()
      val now = clock()
      val x = verdict
      if (x is GroupVerdict.Valid) {
        val s = x.state
        val before = TreeMap(rec.keys)
        rec.lastGood = v
        rec.valid = s
        rec.readR = s.r
        rec.lastR = maxOf(rec.lastR, found.last)
        rec.name = s.body.name
        rec.keys[s.body.epoch] = s.key
        rec.m = s.body.member(me.mailbox)?.m ?: rec.m
        rec.prints[s.r] = "v" + PampaBase64.encode(act.print)
        rec.viaB = ViaB(s.r, act.print, x.writer, now, ViaB.PENDING, keysBefore = before)
        rec.resume?.sentAt = 0
        rec.fact(ChatWire.GroupEvent.CHANGED, now)
        setManaging(rec, "waiting", "confirm")
        fx.view = projection(rec, s, me)
        commit(group, fx)
        true
      } else {
        if (!rec.readOnly) {
          rec.readOnly = true
          rec.fact(ChatWire.GroupEvent.CHANGED, now)
        }
        commit(group, fx)
        false
      }
    }
  }

  /**
   * **La conferma completa** della base della via (B): rileggo dal mio ultimo stato controllato da me coi pacchetti
   * arrivati e controllo ogni atto fino alla base. Se la base è nella catena vale (confermata); se la catena la scarta,
   * la base si butta (`integrity` con `act`, lo stato vero, `changed`). Mancano ancora pacchetti: aspetto.
   */
  private suspend fun confirmLocked(group: String, f: String, reader: GroupReader, me: PersonIdentity): Boolean {
    val look = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      val b = rec.viaB ?: return@peek null
      val good = rec.lastGood ?: return@peek null
      val res = rec.resume ?: return@peek null
      // F8.132c · Neon N1: le impronte già viste fra il mio ultimo stato controllato e la base.
      if (res.gap) null else Triple(b, good, res) to TreeMap(rec.prints.subMap(good.r, false, b.r, false))
    } ?: return false
    val (b, good, res) = look.first
    val seen = look.second
    val found = scan(f, good.r)
    var state = good
    val keys = HashMap<Int, ByteArray>()
    val prints = TreeMap<Long, String>()
    var expect = good.r + 1
    for (act0 in found.acts) {
      if (act0.r > b.r) break
      if (act0.r != expect) return false
      expect++
      val act = patch(act0, res)
      // F8.132b · Sol B2: al numero della base la fila deve dare proprio la base: un'altra impronta sono due file, e la
      // base resta da confermare.
      // F8.132c · Neon N1: anche a un numero di mezzo già visto con un'altra impronta.
      val before = seen[act.r]?.substring(1)
      if ((act.r == b.r && !act.print.contentEquals(b.print)) || (before != null && before != PampaBase64.encode(act.print))) {
        archive.edit { a -> a.get(group)?.let { rec -> forked(rec, clock()) } }
        return false
      }
      val print = PampaBase64.encode(act.print)
      when (val x = GroupChecker.check(state, act, reader)) {
        is GroupVerdict.Valid -> {
          state = x.state
          keys[x.state.body.epoch] = x.state.key
          prints[act.r] = "v$print"
          if (act.r == b.r) return settle(group, b, state, keys, prints, null, me)
        }
        is GroupVerdict.Rejected -> {
          prints[act.r] = "x$print"
          if (act.r == b.r) return settle(group, b, state, keys, prints, x, me)
        }
        // F8.132b · Sol B2: la catena vera mi toglie: la base si butta e vale la rimozione, da confermare come al solito.
        is GroupVerdict.RemovedMe -> {
          prints[act.r] = "v$print"
          return settle(group, b, state, keys, prints, null, me, removal = x to act.r)
        }
        GroupVerdict.Unopened -> return false
      }
    }
    return false
  }

  /**
   * F8.132b · Sol B3 (condizione 3 della base): fra il mio ultimo stato [v] e la base [base], i tratti della catena che so
   * aprire devono tornare. F8.132c · Sol B4, Neon R4: si guardano **tutti**, dall'inizio, in ordine: il primo atto che
   * cambia epoca e che so aprire apre un tratto ([GroupChecker.base]); da lì ogni atto si controlla come nella lettura di
   * ogni giorno ([GroupChecker.check]). Un atto valido fa avanzare il tratto; uno scartato no (chi si aggancia a lui cade
   * per la catena), e se è la base la base non passa; un atto che mi toglie conta fino a una continuazione valida dello
   * stesso tratto, e se arrivo alla base tolto la base non passa (un buco dopo non lo cancella); un atto che non si apre
   * chiude il tratto, che riparte al prossimo atto apribile dopo il buco. F8.132d · Sol C4, Neon C4: il buco è solo quello
   * vero, con pacchetti caduti dal server (un atto intero senza il mio pacchetto non chiude niente); un buco dopo una
   * rimozione fa cadere la base subito; le impronte scartate restano scartate oltre il buco, e la base ([baseP], la sua
   * `p`) o un tratto nuovo agganciati a una di loro non passano.
   */
  private fun tract(v: ValidState, acts: List<QueuedAct>, base: QueuedAct, baseP: ByteArray?, reader: GroupReader, m: String): GroupVerdict.Rejected? {
    var state: ValidState? = null
    var removed = false
    // F8.132d · Sol C4: le impronte degli atti scartati (e di quelli agganciati a loro) restano scartate anche dopo un buco.
    val rejected = HashSet<String>()
    val gone = GroupVerdict.Rejected(GroupFault.STATE, null, "il tratto prima della base mi toglie")
    for (act in acts.filter { it.r <= base.r }.sortedBy { it.r }) {
      val s = state
      if (s == null) {
        // La base l'ha già controllata chi chiama: un tratto si apre solo prima di lei.
        if (act.r == base.r || act.pk.isEmpty()) continue
        val between = listOf(v.print) + acts.filter { it.r < act.r }.map { it.print }
        val first = GroupChecker.base(v, act, reader, between, m) as? GroupVerdict.Valid ?: continue
        // F8.132d · Sol C4: un tratto nuovo non parte da un atto agganciato a uno scartato.
        if (first.state.body.p?.let { PampaBase64.encode(it) in rejected } == true) {
          rejected += PampaBase64.encode(act.print)
          continue
        }
        state = first.state
        continue
      }
      when (val y = GroupChecker.check(s, act, reader)) {
        is GroupVerdict.Valid -> {
          state = y.state
          removed = false
        }
        is GroupVerdict.Rejected -> {
          if (act.r == base.r) return y
          rejected += PampaBase64.encode(act.print)
        }
        is GroupVerdict.RemovedMe -> removed = true
        // F8.132d · Neon C4: il tratto si chiude solo su un buco vero (pacchetti caduti dal server), non su un atto intero
        // senza il mio pacchetto; e un buco non cancella una rimozione già controllata.
        GroupVerdict.Unopened -> if ((act.pk + act.out).any { it.bytes == null }) {
          if (removed) return gone
          state = null
        }
      }
    }
    // F8.132d · Sol C4: la base agganciata a un atto scartato (anche dopo un buco) non passa.
    if (baseP != null && PampaBase64.encode(baseP) in rejected) return GroupVerdict.Rejected(GroupFault.CHAIN, null, "la base si aggancia a un atto scartato")
    return if (removed) gone else null
  }

  /**
   * La base della via (B) confermata dalla catena ([rejected] e [removal] `null`), buttata, o buttata perché la catena vera
   * mi toglie ([removal]: il verdetto e il numero). `true` se lo stato è cambiato. F8.132b · Sol B2, B3: buttata la base,
   * le chiavi per i messaggi sono solo quelle di prima della base e quelle della catena controllata (si sostituiscono), e
   * le impronte dopo lo stato vero si dimenticano, tranne la base scartata.
   */
  private fun settle(
    group: String,
    b: ViaB,
    state: ValidState,
    keys: Map<Int, ByteArray>,
    prints: Map<Long, String>,
    rejected: GroupVerdict.Rejected?,
    me: PersonIdentity,
    removal: Pair<GroupVerdict.RemovedMe, Long>? = null,
  ): Boolean = archive.edit { a ->
    val rec = a.get(group) ?: return@edit false
    val now0 = rec.viaB
    if (now0 == null || !now0.print.contentEquals(b.print)) return@edit false
    val fx = Fx()
    val now = clock()
    val wasPending = now0.pending
    val dropped = rejected != null || removal != null
    // F8.132c · Neon N1: confermata la base, le chiavi delle epoche di mezzo arrivate adesso vanno anche ai messaggi.
    val newKeys = !dropped && keys.any { (e, k) -> rec.keys[e]?.contentEquals(k) != true }
    if (dropped) {
      rec.keys.clear()
      rec.keys.putAll(now0.keysBefore)
      rec.keys.putAll(keys)
      fx.replaceKeys = true
      rec.prints.tailMap(state.r, false).clear()
    } else {
      rec.keys.putAll(keys)
    }
    rec.prints.putAll(prints)
    rec.viaB = null
    rec.lastGood = null
    finishResume(rec, me, fx)
    rec.readOnly = false
    if (rejected != null) {
      val w = rejected.who?.let { state.body.member(it) }
      rec.fact(ChatWire.GroupEvent.INTEGRITY, now, who = w?.let { it.mailbox to it.root }, what = ChatWire.GroupIntegrity.ACT)
      rec.prints[b.r] = "x" + PampaBase64.encode(b.print)
      rec.readR = b.r
    }
    if (dropped) {
      rec.valid = state
      rec.name = state.body.name
      rec.m = state.body.member(me.mailbox)?.m ?: rec.m
      rec.fact(ChatWire.GroupEvent.CHANGED, now)
      // F8.132c · Neon N4: chi sta uscendo da amministratore è già fuori per i messaggi.
      if (!rec.leaving && state.body.member(me.mailbox) != null) fx.view = projection(rec, state, me)
    } else if (newKeys && !rec.leaving) {
      rec.valid?.let { s -> if (s.body.member(me.mailbox) != null) fx.view = projection(rec, s, me) }
    }
    if (removal != null) {
      val (x, r) = removal
      rec.readR = r
      if (rec.leaving) {
        markDefinitive(rec, state, me, now, fx)
      } else if (rec.exit == null) {
        val mine = state.body.member(me.mailbox)
        val until = now + EXIT_WAIT_MS
        rec.exit = GroupExit(GroupExit.PROVISIONAL, mine?.m ?: rec.m, r, x.print, until, cleanup = false, at = now)
        val w = state.body.member(x.writer)
        rec.fact(ChatWire.GroupEvent.REMOVED, now, who = w?.let { it.mailbox to it.root }, target = mine?.let { it.mailbox to it.root }, until = until)
        markOut(rec, fx)
      }
    }
    // F8.132d · Neon § 5: con la vista che se ne va (tolto), niente proiezione da scrivere subito prima.
    if (fx.dropView) fx.view = null
    if (wasPending && removal == null) rec.fact(ChatWire.GroupEvent.RESUMED, now)
    if (rec.managing == "waiting" && (rec.why == "confirm" || rec.why == "sync")) setManaging(rec, "ok", null)
    wake(rec)
    commit(group, fx)
    dropped
  }

  /** Lo stato dentro [act] con una delle chiavi d'epoca che tengo, e la chiave che lo apre. */
  private fun openWithKeys(rec: GroupRecord, f: String, act: QueuedAct): Pair<ByteArray, GroupStateBody>? {
    for (k in rec.keys.entries.sortedByDescending { it.key }.map { it.value }) {
      val body = runCatching { GroupStateBody.parse(GroupStateCipher.open(k, rec.group, f, act.r, act.c).state.opened.d) }.getOrNull()
      if (body != null) return k to body
    }
    return null
  }

  /** `ripresa` da un membro: le rispondo al giro, dopo un tempo a caso fino a un minuto. */
  private fun onResumeAsk(rec: GroupRecord?, note: GroupNote, me: PersonIdentity, now: Long) {
    rec ?: return
    val v = rec.valid ?: return
    if (rec.removedAt != null || note.from == me.mailbox) return
    val card = note.card ?: return
    val p = note.payload
    val m = p.id("m")
    val x = v.body.member(note.from)?.takeIf { it.m == m && it.root == card.rootB64 } ?: return
    // F8.132b · Neon M7: rispondo chiudendo per la chiave della scheda, solo se non è più vecchia di quella dello stato.
    if (card.work.epoch < x.work.epoch) return
    val base = p["base"] as? JsonObject
    val token = PampaBase64.decode(p.str("token")).takeIf { it.size == 32 } ?: return
    rec.asks.removeAll { it.from == x.mailbox }
    rec.asks += Ask(x.mailbox, m, p.long("since"), base?.long("r"), base?.bytes("h", 32), token, card.work.enc, card.work.epoch, now + randomWait())
  }

  /**
   * Rispondo alle `ripresa` dovute: i pacchetti rifatti degli atti in cui chi chiede era membro con quella `m` e che il
   * server ha buttato (controllati con le impronte che il server tiene), e per la base della via (B) `riscontro` se la
   * conto avendola controllata da me, `scartato` se l'ho scartata. Chi è da confermare non manda né l'uno né l'altro.
   */
  private suspend fun answerLocked(group: String, me: PersonIdentity) {
    val now = clock()
    val look = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      if (rec.valid == null || rec.f == null) return@peek null
      val due = rec.asks.filter { it.notBefore <= now }
      if (due.isEmpty()) null else rec.f!! to due
    } ?: return
    val (f, due) = look
    for (ask in due) {
      val found = scan(f, ask.since)
      archive.edit { a ->
        val rec = a.get(group) ?: return@edit
        rec.asks.removeAll { it.from == ask.from && it.notBefore == ask.notBefore }
        val fx = Fx()
        // F8.132c · Sol M7c: le chiavi di lavoro di chi chiede rinnovate fra la richiesta e la risposta (lo stato ne
        // porta di più nuove): la CDXB va a quelle.
        val cur = rec.valid?.body?.member(ask.from)?.takeIf { it.m == ask.m && it.work.epoch > ask.epoch }
        val enc = cur?.work?.enc ?: ask.enc
        val epoch = cur?.work?.epoch ?: ask.epoch
        val redo = ArrayList<GroupMessages.Redo>()
        for (act in found.acts) {
          if (act.pk.none { it.bytes == null }) continue
          val (key, body) = openWithKeys(rec, f, act) ?: continue
          val x = body.member(ask.from)?.takeIf { it.m == ask.m } ?: continue
          val bytes = GroupPackets.packet(key, group, f, act.r, body.epoch, x.mailbox, x.work.enc)
          val i = act.pk.indexOfFirst { it.hash.contentEquals(GroupPackets.hash(bytes)) }
          if (i >= 0) redo += GroupMessages.Redo(act.r, i, bytes)
        }
        for (part in redo.chunked(REDO_PER_MESSAGE)) {
          fx.outs += cdxbOut(me, ask.from, enc, epoch, GroupMessages.pacchettiRipresa(newId(), now, group, f, ask.m, part, emptyList()), ask.token, ANSWER_LABEL, group = true)
        }
        val br = ask.baseR
        val bh = ask.baseH
        if (br != null && bh != null && rec.viaB == null && rec.toConfirm == null && rec.resume == null) {
          val mine = rec.prints[br]
          val h = PampaBase64.encode(bh)
          if (mine == "v$h") {
            fx.outs += cdxbOut(me, ask.from, enc, epoch, GroupMessages.riscontro(newId(), now, group, f, br, bh, ask.m, me.work), ask.token, ANSWER_LABEL, group = true)
          } else if (mine == "x$h") {
            fx.outs += cdxbOut(me, ask.from, enc, epoch, GroupMessages.scartato(newId(), now, group, f, br, bh), ask.token, SIGNAL_LABEL, group = true)
          }
        }
        commit(group, fx)
      }
    }
  }

  /** I pacchetti rifatti per la mia ripresa: tenuti finché la lettura li usa. `true`: si rilegge. */
  private fun onRedo(rec: GroupRecord?, note: GroupNote): Boolean {
    rec ?: return false
    val res = rec.resume ?: return false
    val p = note.payload
    if (p.id("m") != res.m) return false
    fun take(list: JsonArray?, base: Int) = list?.forEach { e ->
      val o = e as? JsonObject ?: return@forEach
      val r = o.long("r")
      val i = o.long("i").toInt()
      val bytes = PampaBase64.decode(o.str("p"))
      val l = res.redo.getOrPut(r) { mutableListOf() }
      // F8.132b · Sol M1: più pacchetti per posizione, quello giusto lo sceglie l'impronta del server ([patch]).
      if (l.none { it.first == base + i && it.second.contentEquals(bytes) }) {
        l += (base + i) to bytes
        val same = l.filter { it.first == base + i }
        if (same.size > REDO_CANDIDATES) l.remove(same.first())
      }
    }
    take(p["pk"] as? JsonArray, 0)
    take(p["out"] as? JsonArray, OUT_INDEX)
    while (res.redo.size > PRINTS_KEEP) res.redo.pollFirstEntry()
    return true
  }

  /**
   * La conferma leggera (punto 17 bis): un `riscontro` firmato da un membro del mio ultimo stato controllato da me, che
   * non è chi ha firmato la base, per la base esatta e la mia `m`. I gesti partono; la conferma completa resta l'ultima
   * parola, e io non mando `riscontro`.
   */
  private fun onRiscontro(rec: GroupRecord?, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    rec ?: return
    val b = rec.viaB ?: return
    if (!b.pending) return
    val good = rec.lastGood ?: return
    if (note.from == b.writer || note.from == me.mailbox) return
    val x = good.body.member(note.from) ?: return
    val card = note.card ?: return
    // F8.132b · Sol B2: la scheda e l'epoca della firma non più vecchie di quelle del mio ultimo stato controllato.
    if (card.rootB64 != x.root || card.work.epoch < x.work.epoch) return
    val p = note.payload
    if (p.id("f") != rec.f || p.long("r") != b.r || !p.bytes("h", 32).contentEquals(b.print) || p.id("m") != rec.m) return
    val e = p.long("e").toInt()
    val sign = when (e) {
      x.work.epoch -> x.work.sign
      card.work.epoch -> card.work.sign
      else -> return
    }
    if (!GroupMessages.riscontroValid(p, sign)) return
    b.state = ViaB.LIGHT
    b.stopped = false
    rec.fact(ChatWire.GroupEvent.RESUMED, now)
    if (rec.managing == "waiting" && rec.why == "confirm") setManaging(rec, "ok", null)
    wake(rec)
    fx.drive = true
  }

  /**
   * `scartato` (punto 13): da confermare, mi ferma la scrittura solo se nomina la mia base o un atto che conto dopo di
   * lei; confermato, rileggo quell'atto al più una volta all'ora (se il server me ne dà un altro, `forked`).
   */
  private fun onScartato(rec: GroupRecord?, note: GroupNote) {
    rec ?: return
    val v = rec.valid ?: return
    if (v.body.member(note.from) == null && rec.lastGood?.body?.member(note.from) == null) return
    val p = note.payload
    if (p.id("f") != rec.f) return
    val r = p.long("r")
    val h = p.bytes("h", 32)
    val b = rec.viaB
    if (b != null) {
      if (b.pending && ((r == b.r && h.contentEquals(b.print)) || (r > b.r && rec.prints[r] == "v" + PampaBase64.encode(h)))) b.stopped = true
      return
    }
    if (rec.prints[r] == "v" + PampaBase64.encode(h)) rec.scartatoWant = r
  }

  // --- F8.132 · Passo 7 · I segnali di `st` (punto 13) ---------------------------------------------------------------

  /**
   * Lo `st` di un messaggio del gruppo (dal gestore della Chat): se non è il mio ultimo atto valido lo guardo al giro.
   * Uno `st` uguale al mio non scrive niente.
   */
  internal fun noteSt(group: String, from: String, st: JsonObject?) {
    st ?: return
    val r = (st["r"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return
    val h = (st["h"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return
    val f = (st["f"] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val same = archive.peek { a ->
      val rec = a.get(group) ?: return@peek true
      val v = rec.valid ?: return@peek true
      (f == null || f == rec.f) && r == v.r && h == GroupActs.shortPrint(v.print)
    }
    if (same) return
    val now = clock()
    archive.edit { a -> a.get(group)?.let { rec -> if (rec.valid != null) rec.stWant[from] = StWant(r, h, f, now) } }
  }

  /** Una busta del gruppo con un'epoca che non conosco: se la fila non la spiega entro un minuto, `stuck`. */
  private fun onEpoch(rec: GroupRecord, note: GroupNote) {
    val v = rec.valid ?: return
    val e = (note.payload["epoch"] as? JsonPrimitive)?.longOrNull?.toInt() ?: return
    if (e <= v.body.epoch || rec.keys.containsKey(e)) return
    if (e > rec.epochWant) rec.epochWant = e
    if (rec.epochAt == 0L) rec.epochAt = clock()
  }

  /** Due file (punto 13): il server mi ha dato due atti diversi con lo stesso numero. La gestione si ferma; i messaggi no. */
  private fun forked(rec: GroupRecord, now: Long) {
    if (rec.signal != ChatWire.GroupIntegrity.FORKED) rec.fact(ChatWire.GroupEvent.INTEGRITY, now, what = ChatWire.GroupIntegrity.FORKED)
    rec.signal = ChatWire.GroupIntegrity.FORKED
    setManaging(rec, "stopped", "integrity")
  }

  /** La fila non si aggiorna (punto 13): una voce, e la gestione va avanti. */
  private fun stuck(rec: GroupRecord, now: Long) {
    if (rec.signal != null) return
    rec.signal = ChatWire.GroupIntegrity.STUCK
    rec.fact(ChatWire.GroupEvent.INTEGRITY, now, what = ChatWire.GroupIntegrity.STUCK)
  }

  /** `scartato` a chi scrive su un atto che io ho scartato (solo da stato confermato): col gettone che so per lui. */
  private fun scartatoTo(rec: GroupRecord, v: ValidState, to: String, r: Long, print: ByteArray, me: PersonIdentity, now: Long, fx: Fx) {
    if (rec.viaB != null || rec.toConfirm != null) return
    val f = rec.f ?: return
    val d = v.body.member(to)?.let { x -> v.row(to)?.let { Deliver(x.work.enc, x.work.epoch, it.token) } } ?: rec.dropped[r]?.to?.get(to) ?: return
    fx.outs += cdxbOut(me, to, d.enc, d.epoch, GroupMessages.scartato(newId(), now, rec.group, f, r, print), d.token, SIGNAL_LABEL, group = true)
  }

  /** L'atto scartato che so aprire, per 30 giorni: chi vive su quello stato lo raggiungo con `scartato`. */
  private fun dropped(rec: GroupRecord, v: ValidState, act: QueuedAct, reader: GroupReader, now: Long) {
    val f = rec.f ?: return
    val opened = GroupChecker.peek(act, rec.group, f, reader) ?: runCatching {
      GroupStateBody.parse(GroupStateCipher.open(v.key, rec.group, f, act.r, act.c).state.opened.d) to GroupTokenTable.open(v.key, rec.group, f, act.r, act.tk)
    }.getOrNull() ?: return
    val (body, rows) = opened
    val to = TreeMap<String, Deliver>()
    for (x in body.members) rows.firstOrNull { it.a == x.mailbox }?.let { to[x.mailbox] = Deliver(x.work.enc, x.work.epoch, it.token) }
    rec.dropped[act.r] = Dropped(act.print, now, to)
    while (rec.dropped.size > DROPPED_KEEP) rec.dropped.pollFirstEntry()
  }

  /**
   * I segnali al giro: gli `st` dei messaggi (più avanti: rileggo, e dopo un minuto `stuck`; un'impronta diversa per un
   * numero che ho: rileggo l'atto, al più una volta all'ora per autore, e se il server me ne dà un altro è `forked`,
   * se no `stuck`; un atto che ho scartato: `scartato` a chi scrive), l'epoca che la fila non spiega, lo `scartato`
   * ricevuto da stato confermato.
   */
  private suspend fun signalsLocked(group: String, me: PersonIdentity) {
    val now = clock()
    val look = archive.peek { a ->
      val rec = a.get(group) ?: return@peek null
      val v = rec.valid ?: return@peek null
      // F8.132b · Sol B2, B3: con la base della via (B) da confermare gli `st` dei compagni si guardano anche in ripresa.
      if (rec.f == null || rec.removedAt != null || (rec.resume != null && rec.viaB?.pending != true)) return@peek null
      if (rec.stWant.isEmpty() && rec.scartatoWant == 0L && rec.epochWant == 0) return@peek null
      val ahead = rec.stWant.values.any { it.r > rec.readR && (it.f == null || it.f == rec.f) } || rec.epochWant > v.body.epoch
      rec.f!! to ahead
    } ?: return
    val (f, ahead) = look
    if (ahead) readPass(group, false)
    val rereads = ArrayList<Pair<Long, Boolean>>()
    archive.edit { a ->
      val rec = a.get(group) ?: return@edit
      val v = rec.valid ?: return@edit
      val fx = Fx()
      val b = rec.viaB?.takeIf { it.pending }
      for ((author, st) in rec.stWant.entries.toList()) {
        if (st.f != null && st.f != rec.f) {
          rec.stWant.remove(author)
          continue
        }
        // F8.132b · Sol B2, B3: lo `st` di un compagno del mio ultimo stato controllato che nomina, dalla base in poi, un
        // atto che non conto (dopo la rilettura) mi ferma la scrittura, anche senza `scartato`.
        if (b != null && rec.lastGood?.body?.member(author) != null && st.r >= b.r) {
          val known = rec.prints[st.r]
          val counted = known != null && known[0] == 'v' && GroupActs.shortPrint(PampaBase64.decode(known.substring(1))) == st.h
          if (!counted) {
            b.stopped = true
            rec.stWant.remove(author)
            continue
          }
        }
        if (st.r > rec.readR) {
          if (now - st.at >= STUCK_MS) {
            stuck(rec, now)
            rec.stWant.remove(author)
          }
          continue
        }
        rec.stWant.remove(author)
        val mine = rec.prints[st.r] ?: continue
        val print = PampaBase64.decode(mine.substring(1))
        if (GroupActs.shortPrint(print) == st.h) {
          if (mine[0] == 'x') scartatoTo(rec, v, author, st.r, print, me, now, fx)
          continue
        }
        if (now - (rec.rereads[author] ?: 0L) < HOUR_MS) continue
        rec.rereads[author] = now
        rereads += st.r to true
      }
      while (rec.rereads.size > REREADS_KEEP) rec.rereads.remove(rec.rereads.entries.minByOrNull { it.value }!!.key)
      if (rec.epochWant > 0) {
        if (rec.epochWant <= v.body.epoch || rec.keys.containsKey(rec.epochWant)) {
          rec.epochWant = 0
          rec.epochAt = 0
        } else if (now - rec.epochAt >= STUCK_MS) {
          stuck(rec, now)
          rec.epochWant = 0
          rec.epochAt = 0
        }
      }
      if (rec.scartatoWant > 0 && now - rec.scartatoAt >= HOUR_MS) {
        rec.scartatoAt = now
        rereads += rec.scartatoWant to false
        rec.scartatoWant = 0
      }
      commit(group, fx)
    }
    for ((r, st) in rereads) {
      val row = api.readQueue(f, r - 1).acts.firstOrNull { it.r == r } ?: continue
      val print = try {
        row.toQueuedAct().print
      } catch (_: PeopleDetected) {
        continue
      }
      archive.edit { a ->
        val rec = a.get(group) ?: return@edit
        val mine = rec.prints[r] ?: return@edit
        val t = clock()
        if (mine.substring(1) != PampaBase64.encode(print)) forked(rec, t) else if (st) stuck(rec, t)
      }
    }
  }

  /** Per le prove (G16): i gesti in attesa adesso, con la rete che c'è. */
  internal suspend fun driveNow(group: String) = lock(group).withLock { quietly { driveLocked(group) } }

  /**
   * Per le prove (Mara, uno Store modificato): un atto coi gesti [gestures] e, se c'è, un nome firmato nello stato
   * diverso da quello che i gesti danno ([forgedName]): gli altri lo scartano e sanno chi l'ha firmato. F8.132c · Con
   * [then], subito dopo, un atto normale con quei gesti agganciato all'atto falsato (una catena che solo lo stato falsato
   * spiega: Sol B4, Neon R4).
   */
  internal suspend fun forgeAct(group: String, gestures: List<GroupGesture>, forgedName: String?, then: List<GroupGesture>? = null) {
    val me = people.identity()
    lock(group).withLock {
      readLocked(group)
      val bodies = archive.edit { a ->
        val rec = a.get(group) ?: return@edit null
        val v = rec.valid ?: return@edit null
        val f = rec.f ?: return@edit null
        val r = maxOf(rec.lastR, v.r) + 1
        val built = GroupBuilder.build(v, r, me.mailbox, me.work, gestures, reservesFor(rec, v, me), GroupBuilder.newOp(), null, null, forgedName = forgedName)
        val fx = Fx()
        fx.outs += notices(rec, v, built, me, clock())
        commit(group, fx)
        val out = arrayListOf(GroupQueueBodies.act(f, r - 1, built.body.ops.first().op, built.admins, built.pa, built.act))
        if (then != null) {
          val next = GroupBuilder.build(built.next, r + 1, me.mailbox, me.work, then, emptyMap(), GroupBuilder.newOp(), null, null)
          out += GroupQueueBodies.act(f, r, next.body.ops.first().op, next.admins, next.pa, next.act)
        }
        out
      } ?: return@withLock
      for (body in bodies) api.writeAct(body)
      readLocked(group)
    }
    flushForWork()
  }

  /**
   * F8.132d · Solo per le prove (Mara): [plan] fa a mano gli atti da scrivere, dal mio ultimo stato valido e dal prossimo
   * numero della fila (un atto senza un pacchetto, uno stato vecchio rimesso in fila, un atto agganciato a uno scartato);
   * li scrivo in ordine, senza avvisi e senza toccare il mio archivio.
   */
  internal suspend fun forgeActs(group: String, plan: (v: ValidState, f: String, r: Long, me: PersonIdentity) -> List<Pair<GroupBuilt, GroupAct>>) {
    val me = people.identity()
    lock(group).withLock {
      readLocked(group)
      val bodies = archive.peek { a ->
        val rec = a.get(group) ?: return@peek null
        val v = rec.valid ?: return@peek null
        val f = rec.f ?: return@peek null
        val r = maxOf(rec.lastR, v.r) + 1
        plan(v, f, r, me).mapIndexed { i, (b, act) -> GroupQueueBodies.act(f, r - 1 + i, b.body.ops.first().op, b.admins, b.pa, act) }
      } ?: return@withLock
      for (body in bodies) api.writeAct(body)
    }
  }

  // --- Le note (le forme di § 3.8 arrivate col ritiro) ----------------------------------------------------------------

  /** Una nota: cambia l'archivio, prepara le buste in [fx]. `true` se serve leggere la fila. */
  private fun onNote(a: GroupArchive.Archive, group: String, note: GroupNote, me: PersonIdentity, fx: Fx): Boolean {
    if (a.saw(note.key)) return false
    val p = note.payload
    val now = clock()
    return when (p.kind()) {
      GroupMessages.FILA -> onFila(a, group, note, me)
      GroupMessages.RISERVA -> false.also { onReserve(a.get(group), note, me) }
      GroupRequests.INGRESSO -> false.also { onJoinRequest(a.get(group), group, note, me, now, fx) }
      GroupMessages.INGRESSO_MIO -> false.also { onMyJoin(a, group, note, me) }
      GroupMessages.INGRESSO_ESITO -> false.also { onJoinOutcome(a.get(group), note, me, now, fx) }
      GroupMessages.RIALLINEA -> false.also { onRealign(a.get(group), note, me, now, fx) }
      GroupRequests.RINNOVA -> false.also { onRenew(a.get(group), group, note, me, now, fx) }
      GroupRequests.ESCO -> false.also { onLeave(a.get(group), group, note, me, now, fx) }
      GroupMessages.INVITO_GRUPPO -> false.also { onInvited(a, group, note, now) }
      PeopleClient.GROUP_EPOCH_NOTE -> a.get(group)?.let { rec -> onEpoch(rec, note); rec.valid != null } == true
      // F8.132 · Passo 7 · La ripresa, la conferma leggera e lo `scartato` (punti 13 e 17 bis).
      GroupMessages.RIPRESA -> false.also { onResumeAsk(a.get(group), note, me, now) }
      GroupMessages.PACCHETTI_RIPRESA -> onRedo(a.get(group), note)
      GroupMessages.RISCONTRO -> false.also { onRiscontro(a.get(group), note, me, now, fx) }
      GroupMessages.SCARTATO -> false.also { onScartato(a.get(group), note) }
      // F8.132b · Le chiavi nuove di un membro (punto 18; Sol B4, Neon B8).
      GroupRequests.CHIAVI_MEMBRO -> false.also { onMemberKeys(a.get(group), group, note, me, now, fx) }
      else -> false
    }
  }

  /** L'avviso `fila`: so dov'è la fila, e la leggo. Da me stesso, anche per un gruppo che qui non c'è ancora. */
  private fun onFila(a: GroupArchive.Archive, group: String, note: GroupNote, me: PersonIdentity): Boolean {
    val p = note.payload
    val f = p.id("f")
    val r = p.long("r")
    val rec = a.get(group) ?: if (note.from == me.mailbox) a.add(group).also { it.f = f } else return false
    if (rec.removedAt != null) return false
    when {
      rec.valid != null -> if (rec.f != f) {
        // F8.132b · Sol B7, Neon B2: l'avviso di un'altra fila (spostata?). Non mi fido dell'id: rileggo la mia e cerco lo
        // spostamento adesso, senza aspettare il giorno.
        rec.moveTried = 0
        return true
      }
      rec.join != null -> {
        // Chi entra impara la fila dall'avviso, e il primo stato è l'atto dell'avviso. Più avvisi prima della lettura
        // (entrato col primo di due atti, avvisato di tutti e due): si parte dal più vecchio, se no l'atto
        // dell'ingresso resta indietro e quelli dopo non sono un primo stato.
        val from = maxOf(0L, r - 1)
        rec.readR = if (rec.f != f || rec.readR == 0L) from else minOf(rec.readR, from)
        rec.f = f
      }
      rec.f == null -> rec.f = f
      rec.f != f -> return false
    }
    return r > rec.readR
  }

  /** `riserva`, da un membro a me amministratore (punto 6). */
  private fun onReserve(rec: GroupRecord?, note: GroupNote, me: PersonIdentity) {
    val v = rec?.valid ?: return
    if (me.mailbox !in v.body.admins) return
    val p = note.payload
    val x = v.body.member(note.from) ?: return
    if (note.card?.rootB64 != x.root || p.id("m") != x.m) return
    val token = p.bytes("token", 32)
    val row = TokenRow.reserve(x.mailbox, token, p.int("w"), me.mailbox, p.long("i"))
    val list = rec.received.getOrPut(x.mailbox) { mutableListOf() }
    // F8.132b · Le riserve fatte sulle chiavi di lavoro di prima non si usano più (punto 18).
    list.removeAll { it.first == x.m && it.second.w < row.w }
    if (list.none { it.second.token.contentEquals(token) }) list += x.m to row
  }

  /**
   * `ingresso` (punto 8): da chi entra (con il gettone dell'invito), o inoltrato da un altro amministratore (con la scheda
   * di chi entra e l'`inoltro`). Un invito a un contatto, usato proprio da quel contatto, si approva da solo, una volta;
   * il resto aspetta un amministratore, e chi ha fatto il QR lo inoltra agli altri.
   */
  private fun onJoinRequest(rec: GroupRecord?, group: String, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    val v = rec?.valid ?: return
    val f = rec.f ?: return
    if (me.mailbox !in v.body.admins) return
    val p = note.payload
    val who = p["who"] as? JsonObject
    val sender = if (who != null) v.body.member(note.from)?.takeIf { note.from in v.body.admins && it.root == note.card?.rootB64 } ?: return else null
    val joiner = if (who != null) PersonCard.verify(who.str("card"), who.str("sig")) else note.card ?: return
    val req = p["req"] as JsonObject
    if (GroupSigned.parse(req).writer != joiner.mailbox) return
    val d = GroupRequests.open(req, group, GroupRequests.INGRESSO, joiner.work.sign)
    val m = d.id("m")
    val token = p.bytes("token", 32)
    if (PeoplePrints.delivery(token) != d.str("tp") || d.long("n") != 1L || d.optId("f") != null) return
    val row = TokenRow.token(joiner.mailbox, token, d.int("w"), 1)
    val inoltro = if (who != null) {
      val o = p["inoltro"] as? JsonObject ?: return
      if (o.id("w") != note.from || !GroupForward.valid(o, group, f, m, joiner.mailbox, sender!!.work.sign, now)) return
      o
    } else null

    // Già dentro con questa appartenenza: rispondo con l'avviso dell'atto che l'ha fatto entrare.
    val x = v.body.member(joiner.mailbox)
    if (x != null) {
      val jr = v.row(joiner.mailbox)
      if (x.m == m && jr != null) {
        fx.outs += cdxbOut(me, x.mailbox, x.work.enc, x.work.epoch, GroupMessages.fila(newId(), now, group, f, rec.joinedR[m] ?: v.r), jr.token, NOTICE_LABEL, group = true)
      }
      return
    }
    if (rec.requests.containsKey(m)) return
    if (inoltro != null) {
      rec.requests[m] = JoinRequest(m, joiner, req, row, inoltro, now, auto = false)
      return
    }
    val inv = rec.invites[p.optStr("invite") ?: return] ?: return
    // F8.132b · Neon M1: un invito scaduto non vale, di nessun tipo; quello a un contatto vale solo per lui, una volta.
    if (inv.until < now) return
    if (inv.kind == KIND_CONTACT) {
      if (inv.mailbox != joiner.mailbox || inv.used) return
      inv.used = true
      rec.requests[m] = JoinRequest(m, joiner, req, row, null, now, auto = true)
      rec.pending += PendingGesture(newId(), buildJsonObject { put("t", ENTRA); putJsonArray("ms") { add(JsonPrimitive(m)) } }, now)
      fx.drive = true
      return
    }
    // A mano: la tengo, e la inoltro agli altri amministratori con la mia firma (7 giorni).
    val mine = GroupForward.sign(group, f, m, joiner.mailbox, now + GroupForward.VALID_MS, me.mailbox, me.work)
    rec.requests[m] = JoinRequest(m, joiner, req, row, mine, now, auto = false)
    rec.forwarded += m
    for (adm in v.body.admins) {
      if (adm == me.mailbox) continue
      val am = v.body.member(adm) ?: continue
      val ar = v.row(adm) ?: continue
      fx.outs += cdxbOut(me, adm, am.work.enc, am.work.epoch, GroupMessages.ingresso(newId(), now, group, req, token, joiner = joiner, inoltro = mine), ar.token, JOIN_LABEL, group = true)
    }
  }

  /** `ingresso-mio`: un mio altro dispositivo ha chiesto di entrare; accetto anch'io il primo stato (punto 8). */
  private fun onMyJoin(a: GroupArchive.Archive, group: String, note: GroupNote, me: PersonIdentity) {
    if (note.from != me.mailbox) return
    val p = note.payload
    val m = p.id("m")
    val admin = p.id("admin")
    val root = p.str("root")
    GroupJson.bytes(root, 32)
    val rec = a.add(group)
    if (!outside(rec)) return
    // F8.132b · Sol M3: un `ingresso-mio` arrivato tardi, per l'appartenenza da cui sono già uscito, non riapre niente.
    if (rec.join?.m == m || rec.exit?.m == m) return
    resetMembership(rec)
    rec.join = JoinAsk(m, admin, root, null, null, note.at, 0, note.at)
  }

  /** `ingresso-esito`, da chi ha firmato l'`inoltro`: sì conferma lo stato; no lo butta e richiedo con un `m` nuovo. */
  private fun onJoinOutcome(rec: GroupRecord?, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    rec ?: return
    val p = note.payload
    val m = p.id("m")
    val r = p.long("r")
    val h = p.bytes("h", 32)
    val ok = (p["ok"] as? JsonPrimitive)?.booleanOrNull ?: return
    val c = rec.toConfirm
    val inviter = c?.inviter ?: rec.join?.inviter ?: return
    if (note.from != inviter) return
    val root = rec.valid?.body?.member(inviter)?.root ?: rec.join?.inviterRoot ?: return
    if (note.card?.rootB64 != root) return
    if (ok) {
      if (c != null && c.m == m && c.r == r && c.print.contentEquals(h)) rec.toConfirm = null
      return
    }
    if (m != (c?.m ?: rec.join?.m)) return
    // F8.132 · Passo 5 · Per la Chat: il mio ingresso non vale, il gruppo se ne va (e lo richiedo).
    if (rec.valid != null) rec.fact(ChatWire.GroupEvent.INTEGRITY, now, what = ChatWire.GroupIntegrity.JOIN)
    // Non sono mai entrato davvero: butto lo stato, senza segno d'uscita, e chiedo di nuovo.
    for (adm in rec.reserveSent.keys.toList()) dropReserveFor(rec, adm, me, fx)
    resetMembership(rec)
    rec.joinFailed++
    fx.dropView = true
    val admin = rec.joinAdmin
    val invite = rec.joinInvite
    if (admin != null && invite != null) startJoin(rec, admin, invite, me, now, fx)
  }

  /** `riallinea` da un amministratore che il server non vede (punto 3 bis): se il server vede me, scrivo l'atto. */
  private fun onRealign(rec: GroupRecord?, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    val v = rec?.valid ?: return
    if (me.mailbox !in v.body.admins || note.from == me.mailbox || note.from !in v.body.admins) return
    val x = v.body.member(note.from) ?: return
    if (note.card?.rootB64 != x.root || rec.serverAdmin == false) return
    if (rec.pending.any { it.intent.kind() == RIALLINEA }) return
    rec.pending += PendingGesture(newId(), buildJsonObject { put("t", RIALLINEA) }, now, repair = true)
    fx.drive = true
  }

  /** `rinnova` da un membro: scrivo il suo `gettone` (punto 6), senza il tetto dei 5 tentativi. */
  private fun onRenew(rec: GroupRecord?, group: String, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    val v = rec?.valid ?: return
    if (me.mailbox !in v.body.admins) return
    val x = v.body.member(note.from) ?: return
    if (note.card?.rootB64 != x.root || x.mailbox in v.body.admins) return
    val p = note.payload
    val req = p["req"] as JsonObject
    if (GroupSigned.parse(req).writer != x.mailbox) return
    val d = GroupRequests.open(req, group, GroupRequests.RINNOVA, x.work.sign)
    val token = p.bytes("token", 32)
    if (d.id("m") != x.m || d.optId("f") != rec.f || PeoplePrints.delivery(token) != d.str("tp")) return
    val row = TokenRow.token(x.mailbox, token, d.int("w"), d.long("n"))
    rec.pending.removeAll { it.flight == null && it.intent.kind() == GETTONE_MEMBRO && it.intent.optStr("a") == x.mailbox }
    rec.pending += PendingGesture(
      newId(),
      buildJsonObject { put("t", GETTONE_MEMBRO); put("a", x.mailbox); put("m", x.m); put("req", req); put("row", row.toJson()) },
      now, repair = true,
    )
    fx.drive = true
  }

  /**
   * F8.132b · `chiavi-membro` da un membro (punto 18; Sol B4, Neon B8): la richiesta è firmata con le sue chiavi nuove,
   * più nuove di quelle dello stato e firmate dalla sua radice, per la sua appartenenza, questa fila e l'epoca nuova.
   * Scrivo l'atto con le chiavi nuove e il suo gettone, senza il tetto dei 5 tentativi.
   */
  private fun onMemberKeys(rec: GroupRecord?, group: String, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    val v = rec?.valid ?: return
    if (me.mailbox !in v.body.admins || !active(rec)) return
    val x = v.body.member(note.from) ?: return
    if (note.card?.rootB64 != x.root || x.mailbox in v.body.admins) return
    val req = note.payload["req"] as JsonObject
    val signed = GroupSigned.parse(req)
    if (signed.writer != x.mailbox) return
    val keys = signed.writerKeys ?: return
    if (keys.epoch <= x.work.epoch || !keys.signedBy(PampaBase64.decode(x.root))) return
    val d = GroupRequests.open(req, group, GroupRequests.CHIAVI_MEMBRO, keys.sign)
    val token = note.payload.bytes("token", 32)
    if (d.id("m") != x.m || d.optId("f") != rec.f || PeoplePrints.delivery(token) != d.str("tp") || d.int("w") != keys.epoch) return
    val row = TokenRow.token(x.mailbox, token, keys.epoch, d.long("n"))
    rec.pending.removeAll { it.flight == null && it.intent.kind() == CHIAVI_MEMBRO && it.intent.optStr("a") == x.mailbox }
    rec.pending += PendingGesture(
      newId(),
      buildJsonObject { put("t", CHIAVI_MEMBRO); put("a", x.mailbox); put("m", x.m); put("req", req); put("row", row.toJson()) },
      now, repair = true,
    )
    fx.drive = true
  }

  /**
   * F8.132 · Passo 6 · `esco` da un membro (punto 9): scrivo l'atto che lo fa uscire, con la sua richiesta firmata, e
   * l'epoca nuova. Il primo amministratore che lo legge lo scrive; gli altri lo trovano fatto.
   */
  private fun onLeave(rec: GroupRecord?, group: String, note: GroupNote, me: PersonIdentity, now: Long, fx: Fx) {
    val v = rec?.valid ?: return
    if (me.mailbox !in v.body.admins || !active(rec)) return
    val x = v.body.member(note.from) ?: return
    if (note.card?.rootB64 != x.root || x.mailbox in v.body.admins) return
    val req = note.payload["req"] as JsonObject
    if (GroupSigned.parse(req).writer != x.mailbox) return
    val d = GroupRequests.open(req, group, GroupRequests.ESCO, x.work.sign)
    if (d.id("m") != x.m || d.optId("f") != rec.f) return
    if (rec.pending.any { it.intent.kind() == ESCE && it.intent.optStr("a") == x.mailbox }) return
    rec.pending += PendingGesture(newId(), buildJsonObject { put("t", ESCE); put("a", x.mailbox); put("m", x.m); put("req", req) }, now, repair = true)
    fx.drive = true
  }

  /** `invito-gruppo` da un contatto: lo tengo finché tocco «Entra» ([acceptInvite]). */
  private fun onInvited(a: GroupArchive.Archive, group: String, note: GroupNote, now: Long) {
    val p = note.payload
    val card = note.card ?: return
    val o = p["admin"] as JsonObject
    val admin = PersonCard.verify(o.str("card"), o.str("sig"))
    if (admin.mailbox != note.from || admin.rootB64 != card.rootB64) return
    val name = p.str("name")
    val invite = p.str("invite")
    PampaBase64.decode(invite)
    val rec = a.add(group)
    if (!outside(rec)) return
    rec.invited = Invited(name, invite, admin, now)
  }

  // --- Entrare (punto 8) ----------------------------------------------------------------------------------------------

  /** Un'appartenenza nuova, il primo gettone (già in coda per la casella), `ingresso` all'amministratore e `ingresso-mio`. */
  private fun startJoin(rec: GroupRecord, admin: PersonCard, invite: String, me: PersonIdentity, now: Long, fx: Fx) {
    check(outside(rec)) { "sono già nel gruppo" }
    resetMembership(rec)
    val join = JoinAsk(newId(), admin.mailbox, admin.rootB64, admin, invite, now, me.work.epoch, now)
    rec.join = join
    rec.joinInvite = invite
    rec.joinAdmin = admin
    rec.invited = null
    sendJoin(rec, join, me, now, fx)
    fx.outs += GroupOut(people.selfGroupEnvelope(GroupMessages.ingressoMio(newId(), now, rec.group, join.m, admin.mailbox, admin.rootB64)), SELF_LABEL, group = false)
  }

  /** `ingresso`, con lo stesso `m` e lo stesso primo gettone: anche quello ripetuto dopo un'ora. */
  private fun sendJoin(rec: GroupRecord, j: JoinAsk, me: PersonIdentity, now: Long, fx: Fx) {
    val admin = j.admin ?: return
    val invite = j.invite ?: return
    val work = me.works[j.w] ?: return
    val token = GroupTokens.token(GroupTokens.seed(work, rec.group, j.m), 1)
    val req = GroupRequests.ingresso(rec.group, now, j.m, token, j.w, 1, me.mailbox, work)
    val payload = GroupMessages.ingresso(newId(), now, rec.group, req, token, invite = invite)
    // A un contatto col gettone che ho per lui; altrimenti è una richiesta col gettone dell'invito.
    val contact = people.snapshot().contacts.values.firstOrNull { it.accepted && it.card.mailbox == admin.mailbox && it.card.root.contentEquals(admin.root) }
    val theirs = contact?.theirToken
    val data = Cdxb.seal(me.work, me.mailbox, me.card, CdxbRecipient.of(admin), payload)
    val envelope = OutEnvelope(admin.mailbox, PampaBase64.encode(data), token = theirs, invite = if (theirs == null) invite else null, priority = EnvelopePriority.NORMAL)
    fx.prints += PrintOp(add = true, kind = "delivery", print = PeoplePrints.delivery(token))
    fx.outs += GroupOut(envelope, JOIN_LABEL, group = false)
    j.sentAt = now
  }

  /** Un'appartenenza nuova parte da zero: stato, chiavi, gettoni e riserve usati sono di quella di prima. */
  private fun resetMembership(rec: GroupRecord) {
    rec.valid = null
    rec.keys.clear()
    rec.m = null
    rec.toConfirm = null
    rec.join = null
    rec.readR = 0
    rec.removedAt = null
    setManaging(rec, "ok", null)
    rec.realignedR = 0
    rec.usedTokens.clear()
    rec.usedReserves.clear()
    rec.reserveSent.clear()
    rec.expiring.clear()
    rec.renewN = 0
    rec.renewAt = 0
    rec.pending.clear()
    // F8.132 · Passo 6 · Un'appartenenza nuova non ha uscite né richieste in attesa.
    rec.exit = null
    rec.leaving = false
    rec.silent = false
    rec.rotationSince = null
    rec.askSince = null
    rec.paused = false
    // F8.132b · Neon M4: niente ripresa, via (B), segnali, fila sparita o impronte dell'appartenenza di prima.
    rec.resume = null
    rec.viaB = null
    rec.lastGood = null
    rec.readOnly = false
    rec.signal = null
    rec.vanished = null
    rec.closed = false
    rec.lastR = 0
    rec.unopenedR = 0
    rec.unopenedGiven = 0
    rec.unopenedSynced = 0
    rec.dropped.clear()
    rec.prints.clear()
    rec.stWant.clear()
    rec.asks.clear()
    rec.exitMarked = false
    rec.moving = null
    rec.keysW = 0
    rec.keysAt = 0
    // F8.132c · Sol e Neon N2: nemmeno le letture, le richieste e gli inviti, i segnali in attesa e lo spostamento
    // dell'appartenenza di prima (restano `rev`, i fatti, gli ex membri, `since` e gli esiti dei gesti).
    rec.lastRead = 0
    rec.requests.clear()
    rec.invites.clear()
    rec.epochWant = 0
    rec.epochAt = 0
    rec.scartatoWant = 0
    rec.scartatoAt = 0
    rec.ahead = 0
    rec.aheadAt = 0
    rec.moveTried = 0
    rec.moved = false
    rec.fullRead = 0
    rec.validAt = 0
    rec.rereads.clear()
  }

  // --- Gli attrezzi ---------------------------------------------------------------------------------------------------

  /** Quello che una mossa sull'archivio manda fuori: buste e impronte, e il gruppo per i messaggi. */
  private class Fx {
    val outs = ArrayList<GroupOut>()
    val prints = ArrayList<PrintOp>()
    var view: PeopleGroup? = null
    var dropView = false
    var drive = false
    /** F8.132 · Passo 6 · Il segno d'uscita e gli ex membri da scrivere nello stato delle persone ([GroupMarks]). */
    var mark: JsonObject? = null
    /** F8.132 · Passo 6 · Chi ha scritto un atto valido: la sua casella non è `gone`. */
    val alive = HashSet<String>()
    /** F8.132b · Le chiavi delle epoche del gruppo per i messaggi si sostituiscono invece di aggiungersi (la base buttata). */
    var replaceKeys = false
  }

  /**
   * Dentro la serratura dell'archivio, alla fine della mossa: le buste e le impronte vanno nella coda del cliente **prima**
   * che l'archivio si scriva. Se la coda non riesce, l'archivio non cambia; se l'archivio non riesce dopo, una busta
   * può partire due volte, mai perdersi (gli avvisi e le forme dei gruppi si possono ricevere due volte).
   */
  private fun commit(group: String, fx: Fx) {
    people.queueGroupOut(fx.outs, fx.prints)
    fx.view?.let { people.putGroupView(it, fx.replaceKeys) }
    if (fx.dropView) people.dropGroupView(group)
    fx.mark?.let { people.putGroupMark(group, it) }
  }

  private fun cdxbOut(me: PersonIdentity, to: String, enc: ByteArray, epoch: Int, payload: JsonObject, token: ByteArray?, label: String, group: Boolean): GroupOut {
    val data = Cdxb.seal(me.work, me.mailbox, me.card, CdxbRecipient(to, enc, epoch), payload)
    return GroupOut(OutEnvelope(to, PampaBase64.encode(data), token = token?.let(PampaBase64::encode), priority = EnvelopePriority.NORMAL), label, group)
  }

  private fun selfMember(me: PersonIdentity, n: Int, m: String) = StateMember(me.card.name, me.code, me.mailbox, me.card.rootB64, me.card.work, me.card.mineral, n, m)

  private suspend inline fun quietly(block: () -> Unit) {
    try {
      block()
    } catch (c: CancellationException) {
      throw c
    } catch (_: IOException) {
      // Senza rete: il lavoro resta nell'archivio, e riparte al giro dopo.
    } catch (_: PeopleServerException) {
      // Accesso da rinnovare, server giù, una lettura rifiutata: come sopra.
    } catch (_: PeopleDetected) {
      // Una risposta del server che non torna: il gesto resta, la fila si rilegge al giro dopo.
    }
  }

  private fun JsonObject.kind(): String? = (this["t"] as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun JsonObject.flag(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull == true

  private fun JsonObject.number(k: String): Long? = (this[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

  private fun groupOf(p: JsonObject): String? = (p["group"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { runCatching { GroupJson.id(it) }.isSuccess }

  companion object {
    /** Gli ingressi in un atto solo, quando ne approvo tanti: lo stato resta lontano dal tetto di 128 KB. */
    const val JOIN_BATCH = 20
    /** Punto 19: dopo 5 `conflict` il gesto è `refused` con `conflict`. */
    const val CONFLICTS = 5
    const val DAY_MS = 86_400_000L
    const val HOUR_MS = 3_600_000L
    /** Punto 19: un gesto che aspetta da 7 giorni è `refused` con `expired`. */
    const val EXPIRE_MS = 7 * DAY_MS
    /** Punto 7: il protetto legge la fila ogni 4 ore. */
    const val PROTECTED_READ_MS = 4 * HOUR_MS
    /** Punto 6: il gettone di prima vale ancora 7 giorni. */
    const val TOKEN_KEEP_MS = 7 * DAY_MS
    const val QR_MS = DAY_MS
    const val INVITE_CONTACT_MS = 7 * DAY_MS
    private const val RETRY_MS = 60_000L
    /** F8.132 · Passo 5 · Quanto tiene una busta la casella: oltre, le buste di un tratto senza letture sono perse. */
    const val MAILBOX_MS = 30 * DAY_MS
    /** F8.132 · Passo 5 · Il fatto delle buste scadute nella casella (la voce `gap` con `device_stale`). */
    const val STALE = "stale"
    /** F8.132 · Passo 6 · L'uscita provvisoria (punto 9): 7 giorni per una continuazione. */
    const val EXIT_WAIT_MS = 7 * DAY_MS
    /** F8.132 · Passo 6 · Una richiesta che aspetta un amministratore da un giorno: `paused` (punto 11). */
    const val PAUSE_MS = DAY_MS
    /** F8.132 · Passo 6 · La rotazione che aspetta da un giorno: `managing.why: "rotation"` (punto 5). */
    const val ROTATION_LATE_MS = DAY_MS
    /** F8.132 · Passo 6 · Le uscite prima dell'eliminazione dell'account e di «Ricomincia»: fino a un minuto (punto 10). */
    const val LEAVE_ALL_MS = 60_000L
    private const val LEAVE_POLL_MS = 500L
    private const val GONE_KEEP = 2_000
    private const val MAX_PAGES = 50
    private const val DRIVE_MAX = 50
    private const val REJECTED_KEEP = 20
    private const val JOINED_KEEP = 500
    /** F8.132 · Passo 7 · La base comune (b): una lettura completa di meno di 30 giorni, per l'ora del server (punto 17). */
    const val MOVE_READ_MS = 30 * DAY_MS
    /** F8.132 · Passo 7 · Oltre 13 mesi dalla base lo Store non sposta da solo: il segno può essere scaduto (punto 17). */
    const val MOVE_BASE_MS = 396 * DAY_MS
    /** F8.132 · Passo 7 · Dopo 11 mesi senza un atto valido un amministratore tiene viva la fila (punto 17). */
    const val KEEP_ALIVE_MS = 330 * DAY_MS
    /** F8.132 · Passo 7 · Uno `st` più avanti (o un'epoca) che la fila non spiega dopo un minuto: `stuck` (punto 13). */
    const val STUCK_MS = 60_000L
    /** F8.132 · Passo 7 · Gli atti scartati tenuti per `scartato` (punto 13). */
    const val DROPPED_MS = 30 * DAY_MS
    private const val DROPPED_KEEP = 200
    private const val MOVE_TRIES = 4
    private const val PRINTS_KEEP = 600
    private const val REREADS_KEEP = 200
    private const val OUT_INDEX = 10_000
    private const val REDO_PER_MESSAGE = 40
    /** F8.132b · Il numero di gettone più alto che il JSON tiene esatto. */
    private const val MAX_TOKEN_N = 9_007_199_254_740_991L
    /** F8.132b · Un gesto di Mail fermo finché la Chat non ha salvato il suo `op` ([stageGestures]). */
    internal const val HELD = Long.MAX_VALUE
    /** F8.132b · I pacchetti rifatti tenuti per una posizione (Sol M1). */
    private const val REDO_CANDIDATES = 4

    private const val KIND_CONTACT = "contact"
    private const val KIND_QR = "qr"

    internal const val NOME = "nome"
    internal const val TOGLI = "togli"
    internal const val NOMINA = "nomina"
    internal const val RUOLO_VIA = "ruolo-via"
    internal const val PROTEZIONE = "protezione"
    internal const val CHIAVI = "chiavi"
    internal const val GETTONE = "gettone"
    internal const val GETTONE_MEMBRO = "gettone-membro"
    internal const val ENTRA = "entra"
    internal const val RIALLINEA = "riallinea"
    /** F8.132 · Passo 6 · L'uscita di un membro col suo `esco`, scritta da un amministratore. */
    internal const val ESCE = "esce"
    /** F8.132 · Passo 6 · La mia uscita da amministratore (con la nomina del successore, se serve). */
    internal const val ESCI = "esci"

    private const val NOTICE_LABEL = "avviso del gruppo"
    private const val SELF_LABEL = "ai miei dispositivi"
    private const val RESERVE_LABEL = "riserva del gruppo"
    private const val JOIN_LABEL = "ingresso nel gruppo"
    private const val ESITO_LABEL = "esito dell'ingresso"
    private const val REALIGN_LABEL = "riallinea il gruppo"
    private const val RENEW_LABEL = "rinnova il gettone del gruppo"
    internal const val LEAVE_LABEL = "esco dal gruppo"
    private const val RESUME_LABEL = "ripresa del gruppo"
    private const val ANSWER_LABEL = "risposta alla ripresa"
    private const val SIGNAL_LABEL = "atto scartato"
    private const val KEYS_LABEL = "chiavi nuove nel gruppo"
    /** F8.132b · Le mie chiavi di lavoro nuove nel gruppo (punto 18). */
    internal const val CHIAVI_MEMBRO = "chiavi-membro"

    private fun newId(): String = PampaBase64.encode(PampaCrypto.random(GroupLimits.ID_BYTES))
  }
}
