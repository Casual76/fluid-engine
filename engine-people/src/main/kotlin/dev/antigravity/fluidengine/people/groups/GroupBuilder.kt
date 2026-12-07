package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import kotlinx.serialization.json.JsonObject

/**
 * Un gesto da mettere in un atto (§ 3.8 punto 4), con ciò che serve a scriverlo: chi è toccato (casella e appartenenza
 * `m`), la richiesta firmata quando il gesto viene da una richiesta (punto 2), e la riga di `tk` che la richiesta fissa.
 */
sealed class GroupGesture {
  /** `entra`: la voce di chi entra (con `n` = il più alto più uno), la sua richiesta `ingresso`, il suo primo gettone, e l'`inoltro` se c'è. */
  class Join(val member: StateMember, val req: JsonObject, val token: TokenRow, val inoltro: JsonObject? = null) : GroupGesture()

  /** `togli`. */
  class Remove(val mailbox: String, val m: String) : GroupGesture()

  /** `esce`: per un membro con il suo `esco` ([req]); per l'amministratore che scrive, senza. */
  class Leave(val mailbox: String, val m: String, val req: JsonObject? = null) : GroupGesture()

  /** `nomina`. */
  class Appoint(val mailbox: String, val m: String) : GroupGesture()

  /** `ruolo-via`. */
  class Demote(val mailbox: String, val m: String) : GroupGesture()

  /** `protezione`: a un altro amministratore, o spenta ([mailbox] `null`). */
  class Protect(val mailbox: String?, val m: String?) : GroupGesture()

  /** `nome`. */
  class Rename(val name: String) : GroupGesture()

  /** `chiavi`: solo un'epoca nuova (anche la rotazione dopo l'uscita di un amministratore). */
  object Rotate : GroupGesture()

  /** `chiavi-membro`: la richiesta firmata con le chiavi nuove (in `k`) e il gettone nuovo. */
  class MemberKeys(val mailbox: String, val m: String, val req: JsonObject, val token: TokenRow) : GroupGesture()

  /** `gettone`: la riga nuova; per un membro con il suo `rinnova` ([req]), per l'amministratore che scrive, senza. */
  class Token(val mailbox: String, val m: String, val token: TokenRow, val req: JsonObject? = null) : GroupGesture()

  /** `riallinea`: lo stato non cambia (punto 3 bis), e fa da continuazione (punto 9). */
  object Realign : GroupGesture()

  /** `sposta`: la fila di prima è sparita, e la candidata è quella che ho calcolato io (punto 17). */
  class Move(val move: GroupMove) : GroupGesture()
}

/**
 * Un atto pronto da mandare: [act] (i pezzi e l'impronta), lo stato [body], la chiave [key] della sua epoca e le righe
 * di `tk`. [next] è l'ultimo atto valido **dopo** che il server l'ha preso. Nella parte in chiaro vanno gli
 * amministratori e il protetto dello stato ([admins], [pa]): uno Store onesto li manda sempre (punto 3 bis).
 */
class GroupBuilt(val act: GroupAct, val body: GroupStateBody, val change: GroupChange?, val key: ByteArray, val rows: List<TokenRow>, rotationDue: Boolean) {
  val next: ValidState = ValidState(body, act.print, key, rows, rotationDue)
  val admins: List<String> get() = body.admins
  val pa: String? get() = body.pr

  fun queued(): QueuedAct = QueuedAct.of(act)
}

/**
 * F8.132 · M-26 · Il costruttore degli atti (§ 3.8 punto 1), **puro**: da un gesto e dall'ultimo atto valido fa l'atto
 * intero, nell'ordine del punto 1, con le stesse regole del controllore ([GroupRules]): un gesto che gli altri
 * scarterebbero non parte ([GroupRuleBroken]).
 *
 * **Una chiave d'epoca nuova per ogni atto preparato** (scelta 4.9 di F8.132): i pacchetti nascono da conti fissi, e la
 * stessa chiave usa-e-getta non deve mai cifrare due contenuti diversi. Dopo un `conflict` il gesto si rifà da capo,
 * con una chiave nuova.
 */
object GroupBuilder {
  /** Un `op` nuovo: 16 byte a caso, lo stesso per tutti i gesti dell'atto. */
  fun newOp(): String = PampaBase64.encode(PampaCrypto.random(GroupLimits.ID_BYTES))

  /** Il primo atto di una fila nuova [f] (punto 4, «Creare il gruppo»): chi crea è l'unico membro, amministratore e protetto. */
  fun create(group: String, f: String, name: String, me: StateMember, writer: WorkKeys, token: TokenRow): GroupBuilt =
    create(group, f, name, me, writer, token, forcedKey = null)

  internal fun create(group: String, f: String, name: String, me: StateMember, writer: WorkKeys, token: TokenRow, forcedKey: ByteArray?): GroupBuilt {
    require(me.n == 1 && token.a == me.mailbox && !token.isReserve) { "chi crea entra per primo, col suo primo gettone" }
    require(name.isNotBlank()) { "un nome vuoto" }
    val key = forcedKey ?: GroupKeys.newEpochKey()
    val rows = listOf(token)
    var body: GroupStateBody? = null
    val act = GroupActs.assemble(
      key, group, f, 1, rows,
      stateOf = { th ->
        GroupStateBody(group, f, 1, null, emptyList(), name, 1, GroupKeys.check(key, group, 1), listOf(GroupKeys.used(key, group)), th, listOf(me.mailbox), me.mailbox, listOf(me))
          .also { body = it }
      },
      newEpoch = true, removed = emptyList(), writerMailbox = me.mailbox, writer = writer,
    )
    return GroupBuilt(act, body!!, null, key, rows, rotationDue = false)
  }

  /**
   * L'atto con i [gestures] di [writer] sopra [prev], col numero [r] che il server darà (l'ultimo numero più uno,
   * anche dopo atti scartati). [reserves]: per ogni membro, la riserva che ha dato a [writer] e non è ancora usata
   * (la più vecchia), da mettere in `tk` quando i gettoni cambiano (punto 6); chi non ne ha tiene la riga di adesso.
   */
  fun build(prev: ValidState, r: Long, writerMailbox: String, writer: WorkKeys, gestures: List<GroupGesture>, reserves: Map<String, TokenRow> = emptyMap(), op: String = newOp()): GroupBuilt =
    build(prev, r, writerMailbox, writer, gestures, reserves, op, forcedKey = null)

  /** [tamper]: solo per le prove (Mara), ritocca le righe di `tk` dopo i controlli. */
  internal fun build(
    prev: ValidState,
    r: Long,
    writerMailbox: String,
    writer: WorkKeys,
    gestures: List<GroupGesture>,
    reserves: Map<String, TokenRow>,
    op: String,
    forcedKey: ByteArray?,
    tamper: ((List<TokenRow>) -> List<TokenRow>)? = null,
    /** F8.132 · Passo 7 · Solo per le prove (Mara): il nome firmato nello stato, diverso da quello che i gesti danno. */
    forgedName: String? = null,
  ): GroupBuilt {
    val move = gestures.filterIsInstance<GroupGesture.Move>().firstOrNull()?.move
    // F8.132 · Passo 7 · Il numero viene dopo quello della base. F8.132c · Neon R1: lo `sposta` va sulla candidata col
    // numero del server, da 1 in su, anche più basso della base (come lo controlla `GroupChecker.chain`, punto 17).
    require(if (move != null) r >= 1 else r > prev.r) { "il numero dell'atto viene dopo l'ultimo valido" }
    val group = prev.body.group
    val ops = gestures.map { toOp(it, op, writerMailbox) }
    val joiners = gestures.filterIsInstance<GroupGesture.Join>().associate { it.member.mailbox to it.member }
    val change = GroupRules.apply(prev.body, prev.rotationDue, writerMailbox, ops, joiners::get, move)

    val key = if (change.epochChange) forcedKey ?: GroupKeys.newEpochKey() else prev.key
    val epoch = if (change.epochChange) prev.body.epoch + 1 else prev.body.epoch
    val kc = if (change.epochChange) GroupKeys.check(key, group, epoch) else prev.body.kc
    val ku = if (change.epochChange) (prev.body.ku + listOf(GroupKeys.used(key, group))).takeLast(GroupLimits.KEYS_USED) else prev.body.ku

    val before = prev.rowsByMailbox
    val asked = buildMap {
      for (g in gestures) when (g) {
        is GroupGesture.Join -> put(g.member.mailbox, g.token)
        is GroupGesture.MemberKeys -> put(g.mailbox, g.token)
        is GroupGesture.Token -> put(g.mailbox, g.token)
        else -> Unit
      }
    }
    for ((mailbox, row) in reserves) {
      require(row.a == mailbox && row.isReserve && row.adm == writerMailbox) { "una riserva data a chi scrive" }
    }
    val checked = change.members.map { x ->
      asked[x.mailbox] ?: (if (change.tokensChange) reserves[x.mailbox] else null) ?: before[x.mailbox]
        ?: throw IllegalArgumentException("manca la riga di tk di un membro")
    }
    GroupRules.checkRows(change, before, checked)
    val rows = tamper?.invoke(checked) ?: checked

    val entry = prev.body.member(writerMailbox)
    val carry = entry != null && writer.epoch != entry.work.epoch
    var body: GroupStateBody? = null
    val act = GroupActs.assemble(
      key, group, change.f, r, rows,
      stateOf = { th ->
        GroupStateBody(group, change.f, r, prev.print, ops, forgedName ?: change.name, epoch, kc, ku, th, change.admins, change.pr, change.members)
          .also { body = it }
      },
      newEpoch = change.epochChange,
      removed = change.removed.map { Removed(it.mailbox, it.work.enc) },
      writerMailbox = writerMailbox, writer = writer, carryKeys = carry,
    )
    return GroupBuilt(act, body!!, change, key, rows, change.adminSelfExit || (prev.rotationDue && !change.epochChange))
  }

  private fun toOp(g: GroupGesture, op: String, by: String): GroupOp = when (g) {
    is GroupGesture.Join -> GroupOp(op, by, GroupGestures.ENTRA, g.member.mailbox, g.member.m, req = g.req, inoltro = g.inoltro)
    is GroupGesture.Remove -> GroupOp(op, by, GroupGestures.TOGLI, g.mailbox, g.m)
    is GroupGesture.Leave -> GroupOp(op, by, GroupGestures.ESCE, g.mailbox, g.m, req = g.req)
    is GroupGesture.Appoint -> GroupOp(op, by, GroupGestures.NOMINA, g.mailbox, g.m)
    is GroupGesture.Demote -> GroupOp(op, by, GroupGestures.RUOLO_VIA, g.mailbox, g.m)
    is GroupGesture.Protect -> GroupOp(op, by, GroupGestures.PROTEZIONE, g.mailbox, g.m)
    is GroupGesture.Rename -> GroupOp(op, by, GroupGestures.NOME, name = g.name)
    GroupGesture.Rotate -> GroupOp(op, by, GroupGestures.CHIAVI)
    is GroupGesture.MemberKeys -> GroupOp(op, by, GroupGestures.CHIAVI_MEMBRO, g.mailbox, g.m, req = g.req)
    is GroupGesture.Token -> GroupOp(op, by, GroupGestures.GETTONE, g.mailbox, g.m, req = g.req)
    GroupGesture.Realign -> GroupOp(op, by, GroupGestures.RIALLINEA)
    is GroupGesture.Move -> GroupOp(op, by, GroupGestures.SPOSTA, i = g.move.i)
  }
}
