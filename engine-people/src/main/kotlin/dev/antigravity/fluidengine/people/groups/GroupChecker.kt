package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupMemberKeys
import dev.antigravity.fluidengine.people.crypto.MyKeys
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.WorkPublic

/**
 * L'ultimo atto valido, come lo tiene un telefono che ha la chiave: lo stato, l'impronta dell'atto (per `p` del
 * seguente), la chiave della sua epoca, le righe di `tk` aperte e se ora tocca alla rotazione (l'atto era l'uscita da sé
 * di un amministratore, o un'altra uscita sopra quella, punto 5).
 */
class ValidState(
  val body: GroupStateBody,
  val print: ByteArray,
  val key: ByteArray,
  val rows: List<TokenRow>,
  val rotationDue: Boolean = false,
) {
  val r: Long get() = body.r

  fun row(mailbox: String): TokenRow? = rows.firstOrNull { it.a == mailbox }

  internal val rowsByMailbox: Map<String, TokenRow> get() = rows.associateBy { it.a }
}

/**
 * Chi legge la fila: la mia casella, il codice, la radice, **tutte** le mie chiavi di lavoro con le private (lo Store le
 * tiene tutte, punto 3), e le radici delle persone che conosco (casella → radice: una radice non cambia mai, § 2.4).
 */
class GroupReader(
  val mailbox: String,
  val code: String,
  val root: ByteArray,
  val works: Map<Int, WorkKeys>,
  val knownRoots: Map<String, ByteArray> = emptyMap(),
) {
  val myKeys: MyKeys get() = MyKeys(mailbox, code, root, works.mapValues { it.value.public })

  init {
    require(mailbox == PersonCode.mailboxOf(root) && code == PersonCode.of(root)) { "casella e codice vengono dalla radice" }
  }
}

/** Un pacchetto o un `fuori` della fila: i byte, o solo l'impronta se il server li ha già buttati (punto 17). */
class QueuedPiece(val bytes: ByteArray?, val hash: ByteArray) {
  companion object {
    fun of(bytes: ByteArray) = QueuedPiece(bytes, GroupPackets.hash(bytes))
    fun gone(hash: ByteArray) = QueuedPiece(null, hash.copyOf())
  }
}

/** Un atto come lo dà la lettura della fila: il numero del server [r], `c`, `tk`, `pk[]` e `out[]`. */
class QueuedAct(val r: Long, val c: ByteArray, val tk: ByteArray, val pk: List<QueuedPiece>, val out: List<QueuedPiece>) {
  /** L'impronta dell'atto (punto 1): la calcola chiunque legga la fila. */
  val print: ByteArray get() = GroupActs.print(r, PampaCrypto.sha256(c), PampaCrypto.sha256(tk), pk.map { it.hash }, out.map { it.hash })

  internal val ph: ByteArray get() = GroupPackets.ph(pk.map { it.hash }, out.map { it.hash })

  companion object {
    fun of(act: GroupAct) = QueuedAct(act.r, act.c, act.tk, act.pk.map(QueuedPiece::of), act.out.map(QueuedPiece::of))
  }
}

/** Il verdetto su un atto: lo stesso su ogni telefono che ha gli stessi dati. */
sealed class GroupVerdict {
  /**
   * L'atto vale. [state] è il nuovo ultimo atto valido; [writer] chi l'ha firmato; [myRow] la mia riga di `tk` (`null` se
   * non sono nello stato); [mine] l'atto è un mio gesto (`entra`, `gettone`, `chiavi-membro` per me), quindi la mia riga
   * deve essere il mio prossimo gettone ([GroupMyToken]). [toConfirm]: solo per il primo stato di chi entra, quando
   * l'atto non l'ha firmato chi lo ha invitato (punto 8).
   */
  class Valid(
    val state: ValidState,
    val writer: String,
    val change: GroupChange?,
    val myRow: TokenRow?,
    val mine: Boolean,
    val toConfirm: Boolean = false,
  ) : GroupVerdict() {
    val tokensChange: Boolean get() = change?.tokensChange ?: true
  }

  /**
   * Un atto mi toglie e l'ho letto nel mio `fuori` (punto 9): passa i controlli 1–4 e `th`, che sono quelli che posso
   * fare. L'uscita è **da confermare** per 7 giorni: lo decide chi chiama.
   */
  class RemovedMe(val body: GroupStateBody, val print: ByteArray, val writer: String) : GroupVerdict()

  /** L'atto non conta. [who] è chi l'ha firmato, solo quando la colpa si vede sui byte firmati ([GroupFault.signed]). */
  class Rejected(val fault: GroupFault, val who: String?, val why: String) : GroupVerdict() {
    override fun toString(): String = "Rejected($fault, who=${who != null})"
  }

  /**
   * Cambia epoca e né un pacchetto né un `fuori` si aprono con le mie chiavi (punto 3, «Un atto che non so aprire»): è
   * **in sospeso**. Chi chiama riprende la persona dall'account e riprova; se ancora non si apre, e la mia scheda non
   * annuncia una chiave più nuova, l'atto non conta ([GroupChecker.giveUp]).
   */
  object Unopened : GroupVerdict()
}

/**
 * F8.132 · M-26 · Il controllore degli atti della fila (§ 3.8 punto 3), **puro**: niente rete, disco né orologio (solo
 * [first] guarda l'ora, per la scadenza dell'`inoltro` di chi entra). Gli stessi dati danno lo stesso verdetto su ogni
 * telefono: l'ordine dei controlli è fisso, e decide anche il motivo.
 *
 * L'ordine, per un atto:
 * 1. la chiave: quella di adesso, o il mio pacchetto se l'epoca cambia; se no il mio `fuori`; se no in sospeso;
 * 2. la firma dello stato, di un amministratore dello stato di prima (controllo 2);
 * 3. `th` e `fp` (controllo 6): byte non firmati, niente `who`;
 * 4. `p`, `r` e `f` (controllo 1): niente `who`;
 * 5. i membri, § 2.4 e chiavi che non arretrano (controllo 4);
 * 6. lo stato atteso, gesto per gesto, e le regole del protetto (controllo 3, [GroupRules]);
 * 7. le chiavi: epoca, `kc`, `ku`, pacchetti e `fuori` rifatti byte per byte (controllo 5);
 * 8. le righe di `tk`.
 */
object GroupChecker {
  /** L'atto [act] sopra l'ultimo atto valido [prev], letto da [reader]. [move]: lo spostamento che ho calcolato io. */
  fun check(prev: ValidState, act: QueuedAct, reader: GroupReader, move: GroupMove? = null): GroupVerdict {
    val group = prev.body.group
    val f = move?.f ?: prev.body.f
    piecesFault(act)?.let { return it }
    var key = prev.key
    var fromPacket = false
    var opened = tryOpen(prev.key, group, f, act)
    if (opened == null) {
      val packet = myPacket(act, group, f, reader)
      if (packet != null) {
        key = packet.key
        fromPacket = true
        opened = tryOpen(packet.key, group, f, act) ?: return GroupVerdict.Rejected(GroupFault.UNREADABLE, null, "lo stato non si apre con la chiave del mio pacchetto")
      }
    }
    if (opened == null) {
      myOut(act, group, f, reader)?.let { return removedMe(prev, act, it, reader, move) }
      return if (act.pk.isEmpty()) GroupVerdict.Rejected(GroupFault.UNREADABLE, null, "lo stato non si apre con la chiave di adesso") else GroupVerdict.Unopened
    }
    val ctx = Ctx()
    return try {
      checkOpened(prev, act, reader, move, f, key, fromPacket, opened, ctx)
    } catch (e: GroupRuleBroken) {
      GroupVerdict.Rejected(e.fault, if (e.fault.signed) ctx.writer else null, e.message ?: "")
    }
  }

  /** Il verdetto finale di un atto rimasto [GroupVerdict.Unopened] dopo aver ripreso le mie chiavi (punto 3). */
  fun giveUp(): GroupVerdict.Rejected = GroupVerdict.Rejected(GroupFault.UNOPENED, null, "una modifica che non si apre su questo telefono")

  /**
   * Il primo stato di chi entra (punto 8): l'ho chiesto io ([pendingM]); mi contiene con il mio `m` e la mia riga è il
   * mio primo gettone; chi mi ha invitato ([inviter], con la radice [inviterRoot] che so dall'invito) l'ha approvato,
   * firmando l'atto o con un `inoltro` non scaduto a [now]; è amministratore, e la firma è di un amministratore; il mio
   * pacchetto si apre e tutti i pacchetti tornano. Senza la firma di chi mi ha invitato lo stato è **da confermare**.
   */
  fun first(act: QueuedAct, group: String, f: String, reader: GroupReader, pendingM: String, inviter: String, inviterRoot: ByteArray, now: Long): GroupVerdict {
    piecesFault(act)?.let { return it }
    val packet = myPacket(act, group, f, reader) ?: return GroupVerdict.Unopened
    val opened = tryOpen(packet.key, group, f, act) ?: return GroupVerdict.Rejected(GroupFault.UNREADABLE, null, "lo stato non si apre")
    val ctx = Ctx()
    return try {
      val body = readBody(opened.state)
      // F8.132b · Il tetto dello stato vale anche per il primo stato, la creazione, la base e il `fuori` (Neon M7).
      if (opened.state.bytes.size > GroupLimits.STATE_MAX_BYTES) broken(GroupFault.STATE, "stato oltre il tetto")
      if (body.group != group || body.f != f || body.r != act.r || body.p == null) broken(GroupFault.CHAIN, "il primo stato non è di questa fila")
      val roots = reader.knownRoots + (inviter to inviterRoot)
      members(body, null, reader, roots)
      shape(body)
      val writerKeys = signer(body, opened.state, group, ctx)
      if (ctx.writer !in body.admins) broken(GroupFault.NOT_ADMIN, "firmato da chi non è amministratore")
      packetsSigned(opened, act, writerKeys)
      val me = body.member(reader.mailbox) ?: broken(GroupFault.STATE, "lo stato non mi contiene")
      if (me.m != pendingM) broken(GroupFault.STATE, "lo stato mi contiene con un'altra appartenenza")
      val join = body.ops.firstOrNull { it.gesture == GroupGestures.ENTRA && it.a == me.mailbox && it.m == pendingM } ?: broken(GroupFault.GESTURE, "nessun ingresso per me")
      val req = join.req ?: broken(GroupFault.REQUEST, "il mio ingresso senza la mia richiesta")
      val d = try { GroupRequests.open(req, group, GroupRequests.INGRESSO, me.work.sign) } catch (_: PeopleDetected) { broken(GroupFault.REQUEST, "il mio ingresso non è la mia richiesta") }
      if (runCatching { d.id("m") }.getOrNull() != pendingM) broken(GroupFault.REQUEST, "il mio ingresso con un'altra appartenenza")
      if (inviter !in body.admins) broken(GroupFault.GESTURE, "chi mi ha invitato non è amministratore")
      val byInviter = ctx.writer == inviter
      if (!byInviter) {
        val inoltro = join.inoltro ?: broken(GroupFault.REQUEST, "nessuna approvazione di chi mi ha invitato")
        val admin = body.member(inviter) ?: broken(GroupFault.STATE, "chi mi ha invitato non è nello stato")
        val ok = runCatching { inoltro.id("w") == inviter && inoltro.int("e") == admin.work.epoch }.getOrDefault(false) &&
          GroupForward.valid(inoltro, group, f, pendingM, me.mailbox, admin.work.sign, now)
        if (!ok) broken(GroupFault.REQUEST, "l'inoltro di chi mi ha invitato non vale")
      }
      if (body.epoch != packet.epoch || !body.kc.contentEquals(GroupKeys.check(packet.key, group, body.epoch))) broken(GroupFault.KEY_CHECK, "la chiave non torna con kc")
      if (body.ku.lastOrNull()?.contentEquals(GroupKeys.used(packet.key, group)) != true) broken(GroupFault.KEY_USED, "la chiave non è l'ultima di ku")
      samePieces(body.members.map { GroupPackets.packet(packet.key, group, f, act.r, body.epoch, it.mailbox, it.work.enc) }, act.pk)
      val rows = openRows(packet.key, group, f, act)
      if (rows.map { it.a } != body.members.map { it.mailbox }) broken(GroupFault.TOKENS, "tk: una riga per membro")
      val row = rows.first { it.a == me.mailbox }
      val work = reader.works[row.w]
      if (row.isReserve || row.n != 1L || work == null || !row.token.contentEquals(GroupTokens.token(GroupTokens.seed(work, group, pendingM), 1))) {
        broken(GroupFault.TOKENS, "la mia riga non è il mio primo gettone")
      }
      GroupVerdict.Valid(ValidState(body, act.print, packet.key, rows), ctx.writer!!, null, row, mine = true, toConfirm = !byInviter)
    } catch (e: GroupRuleBroken) {
      GroupVerdict.Rejected(e.fault, if (e.fault.signed) ctx.writer else null, e.message ?: "")
    }
  }

  /**
   * Il primo atto della fila (punto 4, «Creare il gruppo»), per un altro dispositivo di chi ha creato: `r` 1, nessun
   * `p` né gesto, un membro solo che è amministratore e protetto (`pr`), epoca 1, `ku` con la sola chiave.
   */
  fun created(act: QueuedAct, group: String, f: String, reader: GroupReader): GroupVerdict {
    piecesFault(act)?.let { return it }
    val packet = myPacket(act, group, f, reader) ?: return GroupVerdict.Unopened
    val opened = tryOpen(packet.key, group, f, act) ?: return GroupVerdict.Rejected(GroupFault.UNREADABLE, null, "lo stato non si apre")
    val ctx = Ctx()
    return try {
      val body = readBody(opened.state)
      if (opened.state.bytes.size > GroupLimits.STATE_MAX_BYTES) broken(GroupFault.STATE, "stato oltre il tetto")
      if (act.r != 1L || body.r != 1L || body.p != null || body.group != group || body.f != f) broken(GroupFault.CHAIN, "la creazione è l'atto 1")
      members(body, null, reader, reader.knownRoots)
      val writerKeys = signer(body, opened.state, group, ctx)
      packetsSigned(opened, act, writerKeys)
      val w = ctx.writer!!
      if (body.ops.isNotEmpty()) broken(GroupFault.GESTURE, "la creazione non ha gesti")
      if (body.members.map { it.mailbox } != listOf(w) || body.admins != listOf(w) || body.members[0].n != 1) broken(GroupFault.STATE, "alla creazione c'è solo chi crea")
      if (body.pr != w) broken(GroupFault.PROTECTED, "chi crea è il protetto")
      if (body.epoch != 1 || packet.epoch != 1) broken(GroupFault.EPOCH, "la creazione è l'epoca 1")
      if (!body.kc.contentEquals(GroupKeys.check(packet.key, group, 1))) broken(GroupFault.KEY_CHECK, "la chiave non torna con kc")
      if (body.ku.size != 1 || !body.ku[0].contentEquals(GroupKeys.used(packet.key, group))) broken(GroupFault.KEY_USED, "ku della creazione")
      samePieces(body.members.map { GroupPackets.packet(packet.key, group, f, 1, 1, it.mailbox, it.work.enc) }, act.pk)
      if (act.out.isNotEmpty()) broken(GroupFault.PACKETS, "la creazione non ha fuori")
      val rows = openRows(packet.key, group, f, act)
      if (rows.map { it.a } != listOf(w) || rows[0].isReserve) broken(GroupFault.TOKENS, "tk della creazione")
      GroupVerdict.Valid(ValidState(body, act.print, packet.key, rows), w, null, rows.firstOrNull { it.a == reader.mailbox }, mine = w == reader.mailbox)
    } catch (e: GroupRuleBroken) {
      GroupVerdict.Rejected(e.fault, if (e.fault.signed) ctx.writer else null, e.message ?: "")
    }
  }

  /**
   * F8.132 · Passo 7 · **La base della via (B)** (§ 3.8 punto 17 bis): [act], l'atto più nuovo che cambia epoca e il cui
   * pacchetto si apre con le mie chiavi, sopra il mio ultimo stato valido [prev], senza la catena di mezzo. Vale solo se:
   * (1) mi contiene con la mia appartenenza [m]; (2) è firmato da un amministratore di [prev]; (3) il suo `r` è più alto
   * del mio e il suo `p` è l'impronta di un atto della fila fra il mio ultimo valido e lei ([between]); (4) non riaccende
   * la protezione, e se il protetto sono io mi tiene protetto; (5) pacchetti, `kc`, `ku`, `th` e `fp` tornano, e le chiavi
   * dei membri non arretrano. [GroupVerdict.Unopened] se il mio pacchetto non c'è o non si apre: si guarda l'atto prima.
   * I `fuori` non si controllano: chi è tolto lo dice il gesto, e i gesti di mezzo non li vedo.
   */
  fun base(prev: ValidState, act: QueuedAct, reader: GroupReader, between: List<ByteArray>, m: String): GroupVerdict {
    val group = prev.body.group
    val f = prev.body.f
    piecesFault(act)?.let { return it }
    if (act.pk.isEmpty()) return GroupVerdict.Unopened
    val packet = myPacket(act, group, f, reader) ?: return GroupVerdict.Unopened
    val opened = tryOpen(packet.key, group, f, act) ?: return GroupVerdict.Rejected(GroupFault.UNREADABLE, null, "la base non si apre col mio pacchetto")
    val ctx = Ctx()
    return try {
      val body = readBody(opened.state)
      if (opened.state.bytes.size > GroupLimits.STATE_MAX_BYTES) broken(GroupFault.STATE, "stato oltre il tetto")
      // (2) La firma, di un amministratore del mio ultimo stato valido.
      val writerKeys = signer(prev.body, opened.state, group, ctx)
      val writer = ctx.writer!!
      if (writer !in prev.body.admins) broken(GroupFault.NOT_ADMIN, "la base non è firmata da un amministratore che conoscevo")
      // (5) `th` e `fp`.
      packetsSigned(opened, act, writerKeys)
      // (3) Il numero e la catena.
      if (body.group != group || body.f != f || body.r != act.r || act.r <= prev.body.r) broken(GroupFault.CHAIN, "la base non viene dopo il mio ultimo atto valido")
      val p = body.p ?: broken(GroupFault.CHAIN, "la base senza p")
      if (between.none { it.contentEquals(p) }) broken(GroupFault.CHAIN, "p della base non è un atto della fila dopo il mio")
      // (1) Mi contiene con la mia appartenenza.
      val me = body.member(reader.mailbox) ?: broken(GroupFault.STATE, "la base non mi contiene")
      if (me.m != m) broken(GroupFault.STATE, "la base mi contiene con un'altra appartenenza")
      // (4) Il protetto.
      if (prev.body.pr == null && body.pr != null) broken(GroupFault.PROTECTED, "la base riaccende la protezione")
      if (prev.body.pr == reader.mailbox && body.pr != reader.mailbox) broken(GroupFault.PROTECTED, "la base non mi tiene protetto")
      shape(body)
      // (5) Le chiavi dei membri, la chiave dell'epoca, i pacchetti, le righe di tk.
      members(body, prev.body, reader, reader.knownRoots)
      if (body.epoch != packet.epoch || body.epoch <= prev.body.epoch) broken(GroupFault.EPOCH, "l'epoca della base non viene dopo la mia")
      if (!body.kc.contentEquals(GroupKeys.check(packet.key, group, body.epoch))) broken(GroupFault.KEY_CHECK, "la chiave non torna con kc")
      val used = GroupKeys.used(packet.key, group)
      if (prev.body.ku.any { it.contentEquals(used) } || body.ku.none { it.contentEquals(used) }) broken(GroupFault.KEY_USED, "la chiave della base è già usata, o non è in ku")
      samePieces(body.members.map { GroupPackets.packet(packet.key, group, f, act.r, body.epoch, it.mailbox, it.work.enc) }, act.pk)
      val rows = openRows(packet.key, group, f, act)
      if (rows.map { it.a } != body.members.map { it.mailbox }) broken(GroupFault.TOKENS, "tk: una riga per membro")
      GroupVerdict.Valid(ValidState(body, act.print, packet.key, rows), writer, null, rows.firstOrNull { it.a == reader.mailbox }, mine = false)
    } catch (e: GroupRuleBroken) {
      GroupVerdict.Rejected(e.fault, if (e.fault.signed) ctx.writer else null, e.message ?: "")
    }
  }

  /**
   * F8.132 · Passo 7 · Lo stato dentro [act] e le sue righe di `tk`, se il mio pacchetto si apre: per sapere a chi mandare
   * `ripresa` (punto 17 bis: l'atto più nuovo che so aprire, «serve solo a consegnare»). Nessun controllo.
   */
  fun peek(act: QueuedAct, group: String, f: String, reader: GroupReader): Pair<GroupStateBody, List<TokenRow>>? {
    val packet = myPacket(act, group, f, reader) ?: return null
    val opened = tryOpen(packet.key, group, f, act) ?: return null
    return runCatching { GroupStateBody.parse(opened.state.opened.d) to GroupTokenTable.open(packet.key, group, f, act.r, act.tk) }.getOrNull()
  }

  // --- I passi -----------------------------------------------------------------------------------------------------

  private class Ctx {
    /** Chi ha firmato lo stato, da quando la firma è controllata: da lì la colpa dei byte firmati è sua. */
    var writer: String? = null
  }

  private fun checkOpened(
    prev: ValidState,
    act: QueuedAct,
    reader: GroupReader,
    move: GroupMove?,
    f: String,
    key: ByteArray,
    fromPacket: Boolean,
    opened: GroupStateCipher.Opened,
    ctx: Ctx,
  ): GroupVerdict.Valid {
    val group = prev.body.group
    val s = opened.state
    // Controllo 2. F8.132b · La firma e `fp` prima di leggere lo stato (Sol, minore 1): uno stato firmato da un
    // amministratore che non si legge (un gesto sconosciuto) è colpa di chi l'ha firmato, e la voce porta `who`.
    val writerKeys = signer(prev.body, s, group, ctx)
    val writer = ctx.writer!!
    if (writer !in prev.body.admins) broken(GroupFault.NOT_ADMIN, "firmato da chi non è amministratore")
    // Controllo 6.
    fpValid(opened, act, writerKeys)
    val body = try {
      GroupStateBody.parse(s.opened.d)
    } catch (_: PeopleDetected) {
      broken(GroupFault.STATE, "lo stato firmato non si legge")
    }
    if (!body.th.contentEquals(GroupTokenTable.hash(act.tk))) broken(GroupFault.TH, "th non è l'impronta di tk")
    // Controllo 1.
    chain(prev, body, act, f, moving = move != null)
    if (s.bytes.size > GroupLimits.STATE_MAX_BYTES) broken(GroupFault.STATE, "stato oltre il tetto")
    // Controllo 4.
    members(body, prev.body, reader, reader.knownRoots)
    // Controllo 3.
    val change = GroupRules.apply(prev.body, prev.rotationDue, writer, body.ops, body::member, move)
    expected(body, change)
    // Controllo 5.
    if (change.epochChange) {
      if (body.epoch != prev.body.epoch + 1) broken(GroupFault.EPOCH, "l'epoca doveva cambiare di uno")
      if (!fromPacket || key.contentEquals(prev.key)) broken(GroupFault.KEY_USED, "l'epoca cambia con la chiave di adesso")
      newKey(prev.body, body, key)
      samePieces(body.members.map { GroupPackets.packet(key, group, f, act.r, body.epoch, it.mailbox, it.work.enc) }, act.pk)
      samePieces(change.removed.map { GroupPackets.out(key, group, f, act.r, it.mailbox, it.work.enc, s) }, act.out)
    } else {
      if (fromPacket || body.epoch != prev.body.epoch) broken(GroupFault.EPOCH, "l'epoca cambia senza un gesto che la cambia")
      if (!body.kc.contentEquals(prev.body.kc)) broken(GroupFault.KEY_CHECK, "kc cambiato senza un'epoca nuova")
      if (!sameList(body.ku, prev.body.ku)) broken(GroupFault.STATE, "ku cambiato senza un'epoca nuova")
      if (act.pk.isNotEmpty() || act.out.isNotEmpty()) broken(GroupFault.PACKETS, "pacchetti senza un'epoca nuova")
    }
    // Le righe di tk.
    val rows = openRows(key, group, f, act)
    GroupRules.checkRows(change, prev.rowsByMailbox, rows)
    val mine = body.ops.any { it.a == reader.mailbox && it.gesture in MY_GESTURES }
    val next = ValidState(body, act.print, key, rows, change.adminSelfExit || (prev.rotationDue && !change.epochChange))
    return GroupVerdict.Valid(next, writer, change, rows.firstOrNull { it.a == reader.mailbox }, mine)
  }

  private val MY_GESTURES = setOf(GroupGestures.ENTRA, GroupGestures.GETTONE, GroupGestures.CHIAVI_MEMBRO)

  /** Un atto che mi toglie, letto nel mio `fuori`: i controlli 1–4 e `th` (punto 9). */
  private fun removedMe(prev: ValidState, act: QueuedAct, s: SignedState, reader: GroupReader, move: GroupMove?): GroupVerdict {
    val ctx = Ctx()
    return try {
      val group = prev.body.group
      val f = move?.f ?: prev.body.f
      val body = readBody(s)
      if (s.bytes.size > GroupLimits.STATE_MAX_BYTES) broken(GroupFault.STATE, "stato oltre il tetto")
      signer(prev.body, s, group, ctx)
      val writer = ctx.writer!!
      if (writer !in prev.body.admins) broken(GroupFault.NOT_ADMIN, "firmato da chi non è amministratore")
      if (!body.th.contentEquals(GroupTokenTable.hash(act.tk))) broken(GroupFault.TH, "th non è l'impronta di tk")
      chain(prev, body, act, f, moving = move != null)
      members(body, prev.body, reader, reader.knownRoots)
      val change = GroupRules.apply(prev.body, prev.rotationDue, writer, body.ops, body::member, move)
      expected(body, change)
      val me = prev.body.member(reader.mailbox) ?: broken(GroupFault.STATE, "non ero nel gruppo")
      if (change.removed.none { it.mailbox == me.mailbox && it.m == me.m } || body.member(me.mailbox) != null) broken(GroupFault.STATE, "il fuori di un atto che non mi toglie")
      if (!change.epochChange || body.epoch != prev.body.epoch + 1) broken(GroupFault.EPOCH, "togliere cambia l'epoca")
      val added = body.ku.lastOrNull()
      if (added == null || prev.body.ku.any { it.contentEquals(added) } || !sameList(body.ku, (prev.body.ku + listOf(added)).takeLast(GroupLimits.KEYS_USED))) {
        broken(GroupFault.KEY_USED, "ku non è quello di prima con una chiave nuova")
      }
      if (act.out.size != change.removed.size) broken(GroupFault.PIECES, "un fuori per ogni persona tolta")
      GroupVerdict.RemovedMe(body, act.print, writer)
    } catch (e: GroupRuleBroken) {
      GroupVerdict.Rejected(e.fault, if (e.fault.signed) ctx.writer else null, e.message ?: "")
    }
  }

  private fun piecesFault(act: QueuedAct): GroupVerdict.Rejected? {
    val bad = (act.pk + act.out).any { it.bytes != null && !GroupPackets.hash(it.bytes).contentEquals(it.hash) }
    return if (bad) GroupVerdict.Rejected(GroupFault.PIECES, null, "un pacchetto non torna con la sua impronta") else null
  }

  private fun tryOpen(key: ByteArray, group: String, f: String, act: QueuedAct): GroupStateCipher.Opened? = try {
    GroupStateCipher.open(key, group, f, act.r, act.c)
  } catch (_: PeopleDetected) {
    null
  }

  /** Il mio pacchetto: si riconosce provando ad aprirlo con ognuna delle mie chiavi di lavoro (punto 5). */
  private fun myPacket(act: QueuedAct, group: String, f: String, reader: GroupReader): KeyPacket? {
    for (piece in act.pk) {
      val bytes = piece.bytes ?: continue
      for (work in reader.works.values) {
        val p = try {
          GroupPackets.openPacket(work.enc, group, f, act.r, reader.mailbox, bytes)
        } catch (_: PeopleDetected) {
          null
        }
        if (p != null) return p
      }
    }
    return null
  }

  private fun myOut(act: QueuedAct, group: String, f: String, reader: GroupReader): SignedState? {
    for (piece in act.out) {
      val bytes = piece.bytes ?: continue
      for (work in reader.works.values) {
        val s = try {
          GroupPackets.openOut(work.enc, group, f, act.r, reader.mailbox, bytes)
        } catch (_: PeopleDetected) {
          null
        }
        if (s != null) return s
      }
    }
    return null
  }

  private fun readBody(s: SignedState): GroupStateBody = try {
    GroupStateBody.parse(s.opened.d)
  } catch (_: PeopleDetected) {
    broken(GroupFault.UNREADABLE, "lo stato non si legge")
  }

  /**
   * Controllo 2: la firma di [s] è valida, di una persona di [voices] (lo stato di prima; per il primo stato e la
   * creazione, lo stato stesso, già controllato con § 2.4), con le sue chiavi o con `k` più nuove firmate dalla radice.
   * Da qui [ctx] sa chi ha firmato.
   */
  private fun signer(voices: GroupStateBody, s: SignedState, group: String, ctx: Ctx): WorkPublic {
    val o = s.opened
    val entry = voices.member(o.writer) ?: broken(GroupFault.SIGNATURE, "firmato da chi non è nel gruppo")
    val keys = GroupRules.signerKeys(entry, o) ?: broken(GroupFault.SIGNATURE, "firmato con chiavi che non so verificare")
    if (!GroupEnvelopes.signedBy(GroupLabels.STATE_SIG, o, group, keys.sign)) broken(GroupFault.SIGNATURE, "la firma dello stato non vale")
    ctx.writer = o.writer
    return keys
  }

  /** Controllo 6: `th` è l'impronta di `tk` della fila, e `fp` vale su `H(S)` e sul `ph` rifatto dalla fila. */
  private fun packetsSigned(opened: GroupStateCipher.Opened, act: QueuedAct, writer: WorkPublic) {
    val body = readBody(opened.state)
    if (!body.th.contentEquals(GroupTokenTable.hash(act.tk))) broken(GroupFault.TH, "th non è l'impronta di tk")
    fpValid(opened, act, writer)
  }

  /** `fp` vale su `H(S)` e sul `ph` rifatto dalla fila: non serve leggere lo stato. */
  private fun fpValid(opened: GroupStateCipher.Opened, act: QueuedAct, writer: WorkPublic) {
    if (!Ed25519Key.verify(writer.sign, GroupStateCipher.fpInput(opened.state.hash(), act.ph), opened.fp)) broken(GroupFault.FP, "fp non vale sui pacchetti della fila")
  }

  /**
   * Controllo 1: `p` è l'impronta dell'ultimo atto valido, `r` quello del server e più avanti, `f` la fila letta. F8.132 ·
   * Passo 7 · Anche il primo atto di una fila spostata ([moving]) ha un `r` più alto di quello della base (punto 17): il
   * server gli dà l'`r` della base più uno se crea la fila, l'ultimo numero più uno se scrive sopra una candidata.
   * F8.132b · Su una candidata che ha già atti (scritti da chi non c'era, o da un'altra base) l'ultimo numero più uno può
   * essere più basso di quello della base (Sol B7, Neon B2): spostando basta che `r` sia quello del server, da 1 in su.
   */
  private fun chain(prev: ValidState, body: GroupStateBody, act: QueuedAct, f: String, moving: Boolean = false) {
    if (body.group != prev.body.group || body.p?.contentEquals(prev.print) != true) broken(GroupFault.CHAIN, "p non è l'ultimo atto valido")
    if (body.r != act.r || (if (moving) act.r < 1 else act.r <= prev.body.r)) broken(GroupFault.CHAIN, "r non è quello del server")
    if (body.f != f) broken(GroupFault.CHAIN, "lo stato di un'altra fila")
  }

  /**
   * Controllo 4: ogni membro passa § 2.4 (`GroupMemberKeys.verify`, con le radici che conosco: quelle dello stato di
   * prima e dei contatti, [roots]); e le chiavi di chi c'era non arretrano né cambiano alla stessa epoca.
   */
  private fun members(body: GroupStateBody, before: GroupStateBody?, reader: GroupReader, roots: Map<String, ByteArray>) {
    val me = reader.myKeys
    for (x in body.members) {
      val old = before?.member(x.mailbox)
      val known = listOfNotNull(old?.let { PampaBase64.decode(it.root) }, roots[x.mailbox])
      try {
        GroupMemberKeys.verify(x.code, x.mailbox, x.root, PampaBase64.encode(x.work.enc), PampaBase64.encode(x.work.sign), x.work.epoch, PampaBase64.encode(x.work.sig), known, me)
      } catch (_: PeopleDetected) {
        broken(GroupFault.MEMBER_KEYS, "un membro non passa i controlli delle chiavi")
      }
      if (old != null) {
        if (x.work.epoch < old.work.epoch) broken(GroupFault.KEYS_BACK, "le chiavi di un membro arretrano")
        if (x.work.epoch == old.work.epoch && x.work != old.work) broken(GroupFault.MEMBER_KEYS, "la chiave di un membro sostituita")
      }
    }
  }

  /** La forma di uno stato senza lo stato di prima (primo stato di chi entra): tetti, amministratori, protetto. */
  private fun shape(body: GroupStateBody) {
    val boxes = body.members.map { it.mailbox }
    if (boxes.size > GroupLimits.MEMBERS || boxes.toSet().size != boxes.size || body.members.map { it.m }.toSet().size != boxes.size) broken(GroupFault.STATE, "membri ripetuti o troppi")
    if (body.admins.isEmpty() || body.admins.size > GroupLimits.ADMINS || body.admins.toSet().size != body.admins.size || !boxes.containsAll(body.admins)) broken(GroupFault.STATE, "amministratori che non tornano")
    if (body.pr != null && body.pr !in body.admins) broken(GroupFault.PROTECTED, "il protetto è un amministratore")
  }

  /** Controllo 3: lo stato firmato è lo stato atteso, campo per campo. */
  private fun expected(body: GroupStateBody, change: GroupChange) {
    if (body.name != change.name) broken(GroupFault.STATE, "il nome cambiato senza il gesto")
    if (body.admins != change.admins) broken(GroupFault.STATE, "amministratori che nessun gesto spiega")
    if (body.pr != change.pr) broken(GroupFault.PROTECTED, "il protetto cambiato senza il gesto")
    if (body.members.size != change.members.size || body.members.zip(change.members).any { (a, b) -> a.toJson() != b.toJson() }) {
      broken(GroupFault.STATE, "membri che nessun gesto spiega")
    }
  }

  /** Controllo 5 sulla chiave nuova [key]: torna con `kc`, non è in `ku` di prima, e `ku` nuovo è quello con lei in più. */
  private fun newKey(before: GroupStateBody, body: GroupStateBody, key: ByteArray) {
    val used = GroupKeys.used(key, body.group)
    if (before.ku.any { it.contentEquals(used) }) broken(GroupFault.KEY_USED, "una chiave già usata nel gruppo")
    if (!body.kc.contentEquals(GroupKeys.check(key, body.group, body.epoch))) broken(GroupFault.KEY_CHECK, "la chiave non torna con kc")
    if (!sameList(body.ku, (before.ku + listOf(used)).takeLast(GroupLimits.KEYS_USED))) broken(GroupFault.STATE, "ku non è quello di prima con la chiave nuova")
  }

  /** I pacchetti (o i `fuori`) rifatti sono quelli della fila: stesso numero, stesso ordine, stessi byte o impronte. */
  private fun samePieces(rebuilt: List<ByteArray>, queue: List<QueuedPiece>) {
    if (rebuilt.size != queue.size) broken(GroupFault.PACKETS, "un pacchetto in più o in meno")
    for ((mine, theirs) in rebuilt.zip(queue)) {
      val same = theirs.bytes?.contentEquals(mine) ?: GroupPackets.hash(mine).contentEquals(theirs.hash)
      if (!same) broken(GroupFault.PACKETS, "un pacchetto rifatto è diverso da quello della fila")
    }
  }

  private fun openRows(key: ByteArray, group: String, f: String, act: QueuedAct): List<TokenRow> = try {
    GroupTokenTable.open(key, group, f, act.r, act.tk)
  } catch (_: PeopleDetected) {
    broken(GroupFault.TOKENS, "tk non si apre con la chiave dell'atto")
  }

  private fun sameList(a: List<ByteArray>, b: List<ByteArray>): Boolean = a.size == b.size && a.zip(b).all { (x, y) -> x.contentEquals(y) }

  private fun broken(fault: GroupFault, why: String): Nothing = GroupRules.broken(fault, why)
}

/**
 * F8.132 · M-26 · «Il mio gettone» (§ 3.8 punti 3 e 6): la mia riga di `tk` la posso controllare solo io, quindi non è
 * un controllo dell'atto. Se non torna, l'atto vale lo stesso e io la rifaccio (punto 15).
 */
object GroupMyToken {
  enum class Row {
    /** La riga è quella che mi aspetto. */
    OK,
    /** Non è un gettone mio, o è già usato: la rifaccio (`gettone` da amministratore, `rinnova` da membro). */
    REDO,
    /** Porta un `w` che questo dispositivo non ha: prima riprendo la persona dall'account, poi riguardo. */
    REFRESH,
  }

  /** I miei gettoni e le mie riserve già comparsi in `tk` di un atto valido: consumati (punto 6). */
  class Used(val tokens: Set<Pair<Int, Long>> = emptySet(), val reserves: Set<Triple<Int, String, Long>> = emptySet()) {
    fun plus(row: TokenRow): Used =
      if (row.isReserve) Used(tokens, reserves + Triple(row.w, row.adm!!, row.i!!)) else Used(tokens + (row.w to row.n!!), reserves)
  }

  /**
   * La mia riga [row] in un atto valido di [writer], con la mia riga di prima [before]. [seed] dà il mio seme dei
   * gettoni per l'epoca di lavoro `w` (`null` se questo dispositivo non ce l'ha). [tokensChange] e [mine] vengono dal
   * verdetto ([GroupVerdict.Valid]).
   */
  fun check(row: TokenRow, before: TokenRow?, writer: String, tokensChange: Boolean, mine: Boolean, seed: (Int) -> ByteArray?, used: Used): Row {
    val same = before != null && before.toJson() == row.toJson()
    if (mine) {
      if (row.isReserve) return Row.REDO
      val g = seed(row.w) ?: return Row.REFRESH
      val ok = row.token.contentEquals(GroupTokens.token(g, row.n!!)) && (row.w to row.n) !in used.tokens
      return if (ok) Row.OK else Row.REDO
    }
    if (same) return Row.OK
    if (!tokensChange || !row.isReserve || row.adm != writer) return Row.REDO
    val g = seed(row.w) ?: return Row.REFRESH
    val ok = row.token.contentEquals(GroupTokens.reserve(g, writer, row.i!!)) && Triple(row.w, writer, row.i) !in used.reserves
    return if (ok) Row.OK else Row.REDO
  }
}
