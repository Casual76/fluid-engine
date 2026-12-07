package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.WorkPublic
import kotlinx.serialization.json.JsonObject

/**
 * F8.132 · M-26 · Perché un atto della fila non conta (§ 3.8 punto 3), o perché il costruttore non fa un gesto.
 *
 * [signed] dice se la colpa si vede **sui byte che l'autore ha firmato**: allora la vedono tutti allo stesso modo, e la
 * voce `integrity` porta `who` («Chi è stato»). Le altre (firma che non vale, `th`, `fp` o `ph` che non tornano, un `p`
 * o un `r` diversi da quelli che ho) possono essere il server o il viaggio: niente `who`.
 */
enum class GroupFault(val signed: Boolean) {
  /** Un pacchetto della fila non torna con l'impronta che il server ne dà. */
  PIECES(false),
  /** `c` non si apre con la chiave che dovrebbe aprirlo, o lo stato non si legge. */
  UNREADABLE(false),
  /** Controllo 2: la firma dello stato non vale, o è di qualcuno di cui non so la chiave. */
  SIGNATURE(false),
  /** Controllo 6: `th` non è l'impronta di `tk`. */
  TH(false),
  /** Controllo 6: `fp` non vale su `H(S)` e sul `ph` rifatto dalla fila. */
  FP(false),
  /** Controllo 1: `p`, `r` o `f` non sono quelli che ho io. */
  CHAIN(false),
  /** Un atto che cambia epoca e che non so aprire, nemmeno dopo aver ripreso le mie chiavi (punto 3). */
  UNOPENED(false),
  /** Controllo 2: la firma vale, ma chi firma non è amministratore nello stato di prima. */
  NOT_ADMIN(true),
  /** Controllo 4: un membro non passa § 2.4 (radice, firma delle chiavi, casella, la mia voce). */
  MEMBER_KEYS(true),
  /** Controllo 4: le chiavi di lavoro di un membro arretrano. */
  KEYS_BACK(true),
  /** Controllo 3: un gesto non permesso a chi l'ha fatto, sullo stato di prima (punto 4). */
  GESTURE(true),
  /** Controllo 3: manca la richiesta firmata, o non è di chi dovrebbe (punto 2), o l'`inoltro` non vale (punto 8). */
  REQUEST(true),
  /** Controllo 3: le tre regole del protetto (punto 4 bis). */
  PROTECTED(true),
  /** Controllo 3: lo stato non è lo stato di prima con i gesti di `ops`. */
  STATE(true),
  /** Controllo 3: dopo l'uscita da sé di un amministratore viene la sola rotazione (punto 5). */
  ROTATION(true),
  /** Controllo 3: l'epoca cambia quando non deve, o non cambia quando deve. */
  EPOCH(true),
  /** Controllo 5: la chiave non torna con `kc`. */
  KEY_CHECK(true),
  /** Controllo 5: la chiave è già in `ku` dello stato di prima. */
  KEY_USED(true),
  /** Controllo 5: i pacchetti o i `fuori` rifatti non sono uguali a quelli della fila. */
  PACKETS(true),
  /** Le righe di `tk`: una per membro, quelle chieste con l'impronta della richiesta, le altre ferme se non cambiano. */
  TOKENS(true),
}

/** Un controllo che non passa: il motivo [fault] e una frase per il registro (mai dati dei messaggi). */
class GroupRuleBroken(val fault: GroupFault, why: String) : Exception(why)

/** Lo spostamento che **io** ho calcolato (§ 3.8 punto 17): la fila di prima è sparita, e la candidata [i] è [f]. */
class GroupMove(val i: Int, val f: String) {
  init {
    require(i in 1..GroupLimits.MOVES) { "i va da 1 a ${GroupLimits.MOVES}" }
    GroupJson.id(f)
  }
}

/** L'impronta del gettone che una richiesta firmata fissa per una riga di `tk`, con la sua origine (`w`, `n`). */
class TokenOrigin(val print: String, val w: Int, val n: Long)

/**
 * Ciò che i gesti di un atto fanno allo stato di prima: **lo stato atteso**, che il controllore confronta campo per
 * campo con quello firmato e che il costruttore scrive.
 */
class GroupChange(
  val f: String,
  val name: String,
  val admins: List<String>,
  val pr: String?,
  val members: List<StateMember>,
  /** L'epoca cambia (punto 5): ingresso, rimozione, uscita di un membro, `chiavi`, `chiavi-membro`, `sposta`. */
  val epochChange: Boolean,
  /** I gettoni cambiano (punto 6): ogni cambio d'epoca salvo un ingresso solo. */
  val tokensChange: Boolean,
  /** Chi è tolto con `togli`, con la voce dello stato di prima: ognuno riceve un `fuori`, in quest'ordine. */
  val removed: List<StateMember>,
  /** Le righe che una richiesta fissa: casella → impronta e origine del gettone. */
  val requested: Map<String, TokenOrigin>,
  /** Le righe rifatte da un amministratore per sé col gesto `gettone`. */
  val redone: Set<String>,
  /** L'atto è l'uscita da sé di un amministratore: non cambia epoca, e dopo viene la rotazione. */
  val adminSelfExit: Boolean,
)

/**
 * F8.132 · M-26 · Le regole dei gesti (§ 3.8 punti 2, 3, 4, 4 bis, 5, 6, 9, 10, 17, 18), **pure**: niente rete, disco
 * od orologio. Le usano il controllore ([GroupChecker]) e il costruttore ([GroupBuilder]), così uno Store onesto non
 * scrive mai un atto che gli altri scartano.
 *
 * I gesti di `ops` si applicano **in ordine**, ognuno sullo stato lasciato dal gesto prima: così «Nomina e passa»
 * (`nomina`, `protezione`, `esce`) sta in un atto solo. Chi può fare un gesto si guarda sullo stato di prima.
 */
object GroupRules {
  private val ALONE = setOf(GroupGestures.RIALLINEA, GroupGestures.SPOSTA)
  private val ONCE = setOf(GroupGestures.PROTEZIONE, GroupGestures.NOME, GroupGestures.CHIAVI)
  private val WITH_SELF_EXIT = setOf(GroupGestures.ESCE, GroupGestures.NOMINA, GroupGestures.PROTEZIONE)

  /**
   * Lo stato atteso dopo [ops], scritti da [writer] sopra lo stato valido [prev]. [rotationDue]: l'ultimo atto valido
   * era l'uscita da sé di un amministratore, quindi ora tocca alla rotazione. [joiner] dà la voce di chi entra (per il
   * controllore, quella dello stato firmato; per il costruttore, quella del gesto). [move]: lo spostamento che calcolo
   * io, o `null` se la fila di prima c'è. [GroupRuleBroken] se un gesto non è permesso.
   */
  fun apply(prev: GroupStateBody, rotationDue: Boolean, writer: String, ops: List<GroupOp>, joiner: (String) -> StateMember?, move: GroupMove?): GroupChange = try {
    applyOps(prev, rotationDue, writer, ops, joiner, move)
  } catch (e: GroupRuleBroken) {
    throw e
  } catch (e: PeopleDetected) {
    broken(GroupFault.REQUEST, "una richiesta illeggibile")
  } catch (e: RuntimeException) {
    broken(GroupFault.GESTURE, "un gesto illeggibile (${e.javaClass.simpleName})")
  }

  private fun applyOps(prev: GroupStateBody, rotationDue: Boolean, writer: String, ops: List<GroupOp>, joiner: (String) -> StateMember?, move: GroupMove?): GroupChange {
    if (ops.isEmpty()) broken(GroupFault.GESTURE, "atto senza gesti")
    if (writer !in prev.admins || prev.member(writer) == null) broken(GroupFault.NOT_ADMIN, "chi scrive non è amministratore")
    val op = ops.first().op
    if (ops.any { it.op != op || it.by != writer }) broken(GroupFault.GESTURE, "gesti con un altro op o un altro autore")
    val kinds = ops.map { it.gesture }
    if (kinds.any { it in ALONE } && kinds.size != 1) broken(GroupFault.GESTURE, "riallinea e sposta stanno da soli")
    for (k in ONCE) if (kinds.count { it == k } > 1) broken(GroupFault.GESTURE, "un gesto ripetuto")

    val members = prev.members.toMutableList()
    val admins = prev.admins.toMutableList()
    var pr = prev.pr
    var name = prev.name
    var f = prev.f
    var epochChange = false
    var onlyJoins = true
    var selfExit = false
    val removed = mutableListOf<StateMember>()
    val requested = linkedMapOf<String, TokenOrigin>()
    val redone = linkedSetOf<String>()

    fun current(a: String?, m: String?): StateMember {
      val x = members.firstOrNull { it.mailbox == a } ?: broken(GroupFault.GESTURE, "una persona che non è nel gruppo")
      if (x.m != m) broken(GroupFault.GESTURE, "un'appartenenza che non è quella di adesso")
      return x
    }

    fun replace(x: StateMember, y: StateMember) {
      members[members.indexOf(x)] = y
    }

    for (o in ops) when (o.gesture) {
      GroupGestures.ENTRA -> {
        val a = o.a ?: broken(GroupFault.GESTURE, "ingresso senza casella")
        val m = o.m ?: broken(GroupFault.GESTURE, "ingresso senza appartenenza")
        if (members.any { it.mailbox == a }) broken(GroupFault.GESTURE, "chi entra è già nel gruppo")
        if (members.any { it.m == m }) broken(GroupFault.GESTURE, "un'appartenenza ripetuta")
        val j = joiner(a) ?: broken(GroupFault.STATE, "chi entra non è nello stato")
        if (j.mailbox != a || j.m != m) broken(GroupFault.STATE, "chi entra con un'altra casella o appartenenza")
        if (j.n != (members.maxOfOrNull { it.n } ?: 0) + 1) broken(GroupFault.STATE, "ordine d'ingresso sbagliato")
        val d = request(o.req, prev.group, GroupRequests.INGRESSO, a, j.work.sign)
        if (d.f != null || d.m != m) broken(GroupFault.REQUEST, "ingresso per un'altra appartenenza")
        requested[a] = d.origin ?: broken(GroupFault.REQUEST, "ingresso senza l'impronta del gettone")
        o.inoltro?.let { forward(it, prev, f, m, a) }
        members += j
        epochChange = true
      }

      GroupGestures.TOGLI -> {
        val x = current(o.a, o.m)
        if (x.mailbox == writer) broken(GroupFault.GESTURE, "per sé si esce, non ci si toglie")
        val before = prev.member(x.mailbox) ?: broken(GroupFault.GESTURE, "si toglie chi era nel gruppo prima dell'atto")
        members.remove(x)
        admins.remove(x.mailbox)
        if (pr == x.mailbox) pr = null
        removed += before
        epochChange = true
        onlyJoins = false
      }

      GroupGestures.ESCE -> {
        val x = current(o.a, o.m)
        if (x.mailbox == writer) {
          if (o.req != null) broken(GroupFault.REQUEST, "l'uscita da sé non porta richieste")
          selfExit = true
        } else {
          if (x.mailbox in admins) broken(GroupFault.GESTURE, "un amministratore esce da sé")
          val d = request(o.req, prev.group, GroupRequests.ESCO, x.mailbox, x.work.sign)
          if (d.m != x.m || d.f != f) broken(GroupFault.REQUEST, "esco per un'altra appartenenza o fila")
          epochChange = true
          onlyJoins = false
        }
        members.remove(x)
        admins.remove(x.mailbox)
        if (pr == x.mailbox) pr = null
      }

      GroupGestures.NOMINA -> {
        val x = current(o.a, o.m)
        if (x.mailbox in admins) broken(GroupFault.GESTURE, "è già amministratore")
        admins += x.mailbox
      }

      GroupGestures.RUOLO_VIA -> {
        val x = current(o.a, o.m)
        if (x.mailbox !in admins) broken(GroupFault.GESTURE, "non è amministratore")
        if (pr == x.mailbox) {
          if (writer != x.mailbox) broken(GroupFault.PROTECTED, "al protetto il ruolo lo toglie solo lui")
          pr = null
        }
        admins.remove(x.mailbox)
      }

      GroupGestures.PROTEZIONE -> {
        if (prev.pr == null || writer != prev.pr || pr != writer) broken(GroupFault.PROTECTED, "la protezione la passa o la spegne solo il protetto")
        val to = o.a
        if (to != null) {
          val x = current(to, o.m)
          if (x.mailbox == writer || x.mailbox !in admins) broken(GroupFault.PROTECTED, "la protezione passa a un altro amministratore")
        }
        pr = to
      }

      GroupGestures.NOME -> {
        name = o.name?.takeIf { it.isNotBlank() } ?: broken(GroupFault.GESTURE, "un nome vuoto")
      }

      GroupGestures.CHIAVI -> {
        epochChange = true
        onlyJoins = false
      }

      GroupGestures.CHIAVI_MEMBRO -> {
        val x = current(o.a, o.m)
        if (x.mailbox in admins && x.mailbox != writer) broken(GroupFault.GESTURE, "un amministratore rinnova da sé")
        val req = o.req ?: broken(GroupFault.REQUEST, "chiavi-membro senza richiesta")
        val keys = GroupSigned.parse(req).writerKeys ?: broken(GroupFault.REQUEST, "chiavi-membro senza le chiavi nuove")
        if (keys.epoch <= x.work.epoch || !keys.signedBy(PampaBase64.decode(x.root))) broken(GroupFault.REQUEST, "chiavi nuove non più nuove o non firmate dalla radice")
        val d = request(req, prev.group, GroupRequests.CHIAVI_MEMBRO, x.mailbox, keys.sign)
        val asked = d.origin ?: broken(GroupFault.REQUEST, "chiavi-membro senza l'impronta del gettone")
        if (d.m != x.m || d.f != f || asked.w != keys.epoch) broken(GroupFault.REQUEST, "chiavi-membro per un'altra appartenenza, fila o epoca")
        requested[x.mailbox] = asked
        replace(x, StateMember(x.name, x.code, x.mailbox, x.root, keys, x.mineral, x.n, x.m))
        epochChange = true
        onlyJoins = false
      }

      GroupGestures.GETTONE -> {
        val x = current(o.a, o.m)
        if (x.mailbox == writer) {
          if (o.req != null) broken(GroupFault.REQUEST, "per sé il gettone si rifà senza richiesta")
          redone += x.mailbox
        } else {
          if (x.mailbox in admins) broken(GroupFault.GESTURE, "un amministratore rifà la sua riga da sé")
          val d = request(o.req, prev.group, GroupRequests.RINNOVA, x.mailbox, x.work.sign)
          if (d.m != x.m || d.f != f) broken(GroupFault.REQUEST, "rinnova per un'altra appartenenza o fila")
          requested[x.mailbox] = d.origin ?: broken(GroupFault.REQUEST, "rinnova senza l'impronta del gettone")
        }
      }

      GroupGestures.RIALLINEA -> Unit

      GroupGestures.SPOSTA -> {
        val mv = move ?: broken(GroupFault.GESTURE, "si sposta solo una fila sparita")
        if (o.i != mv.i) broken(GroupFault.GESTURE, "uno spostamento su un'altra candidata")
        f = mv.f
        epochChange = true
        onlyJoins = false
      }

      else -> broken(GroupFault.GESTURE, "gesto sconosciuto")
    }

    if (selfExit) {
      if (kinds.any { it !in WITH_SELF_EXIT } || kinds.count { it == GroupGestures.ESCE } != 1) {
        broken(GroupFault.GESTURE, "chi esce da amministratore non cambia altro")
      }
    }
    if (rotationDue && kinds != listOf(GroupGestures.CHIAVI) && !selfExit) {
      broken(GroupFault.ROTATION, "dopo l'uscita di un amministratore viene la sola rotazione")
    }
    if (members.size > GroupLimits.MEMBERS) broken(GroupFault.STATE, "più di ${GroupLimits.MEMBERS} membri")
    if (members.map { it.mailbox }.toSet().size != members.size || members.map { it.m }.toSet().size != members.size) {
      broken(GroupFault.STATE, "caselle o appartenenze ripetute")
    }
    if (admins.size > GroupLimits.ADMINS) broken(GroupFault.GESTURE, "più di ${GroupLimits.ADMINS} amministratori")
    if (members.isNotEmpty() && admins.isEmpty()) broken(GroupFault.GESTURE, "nessun amministratore con dei membri")
    // Le tre regole del protetto (punto 4 bis).
    if (prev.pr != null && writer != prev.pr && (pr != prev.pr || prev.pr !in admins)) {
      broken(GroupFault.PROTECTED, "solo il protetto si toglie, lascia il ruolo o passa la protezione")
    }
    if (pr != null && pr !in admins) broken(GroupFault.PROTECTED, "il protetto è un amministratore")
    if (prev.pr == null && pr != null) broken(GroupFault.PROTECTED, "una protezione spenta non si riaccende")

    return GroupChange(f, name, admins, pr, members, epochChange, epochChange && !onlyJoins, removed, requested, redone, selfExit)
  }

  /**
   * Le righe di `tk` dopo l'atto [change], con le righe [before] dell'ultimo atto valido (casella → riga). Una riga per
   * membro, nell'ordine dello stato. Le righe chieste hanno l'impronta della richiesta; se i gettoni non cambiano, le
   * altre restano uguali (comprese quelle di chi è appena entrato prima), salvo quelle rifatte col gesto `gettone`.
   * Le righe di chi resta, quando i gettoni cambiano, le controlla solo chi le possiede ([GroupMyToken]).
   */
  fun checkRows(change: GroupChange, before: Map<String, TokenRow>, rows: List<TokenRow>) {
    if (rows.map { it.a } != change.members.map { it.mailbox }) broken(GroupFault.TOKENS, "tk: una riga per membro, nell'ordine dello stato")
    for (row in rows) {
      val asked = change.requested[row.a]
      val old = before[row.a]
      when {
        asked != null -> if (row.isReserve || PeoplePrints.delivery(row.token) != asked.print || row.w != asked.w || row.n != asked.n) {
          broken(GroupFault.TOKENS, "tk: la riga non è il gettone della richiesta")
        }
        row.a in change.redone -> if (row.isReserve || (old != null && old.toJson() == row.toJson())) {
          broken(GroupFault.TOKENS, "tk: la riga rifatta non è un gettone nuovo")
        }
        change.tokensChange -> Unit
        old == null || old.toJson() != row.toJson() -> broken(GroupFault.TOKENS, "tk: una riga cambiata senza un gesto che la cambia")
      }
    }
  }

  /** Una richiesta firmata aperta: l'appartenenza, la fila (manca in `ingresso`) e il gettone chiesto, se c'è. */
  private class Req(val m: String, val f: String?, val origin: TokenOrigin?)

  /** La richiesta firmata [req] di tipo [type], scritta dalla casella [from] con la chiave [signPub]. */
  private fun request(req: JsonObject?, group: String, type: String, from: String, signPub: ByteArray): Req {
    if (req == null) broken(GroupFault.REQUEST, "$type senza richiesta firmata")
    val writer = try {
      GroupSigned.parse(req).writer
    } catch (_: PeopleDetected) {
      broken(GroupFault.REQUEST, "$type illeggibile")
    }
    if (writer != from) broken(GroupFault.REQUEST, "$type di un'altra persona")
    val d = try {
      GroupRequests.open(req, group, type, signPub)
    } catch (_: PeopleDetected) {
      broken(GroupFault.REQUEST, "$type non firmata da chi la chiede")
    }
    return try {
      GroupJson.read("richiesta del gruppo") {
        Req(d.id("m"), d.optId("f"), if (d["tp"] == null) null else TokenOrigin(d.str("tp"), d.int("w"), d.long("n")))
      }
    } catch (_: PeopleDetected) {
      broken(GroupFault.REQUEST, "$type con campi storti")
    }
  }

  /**
   * L'`inoltro` (punto 8): la firma di un amministratore dello stato di prima, con la sua chiave di lavoro di quello
   * stato, per questo gruppo, questa fila, questa appartenenza e questa casella. **La scadenza non entra nel verdetto
   * dei membri**: dipende dall'orologio di ognuno, e tre telefoni darebbero verdetti diversi. La guarda solo chi entra
   * (`GroupChecker.first`), e chi scrive l'atto può comunque approvare da solo.
   */
  private fun forward(inoltro: JsonObject, prev: GroupStateBody, f: String, m: String, joiner: String) {
    val fw = try {
      GroupJson.read("inoltro") { Forward(inoltro.id("w"), inoltro.int("e"), inoltro.long("exp"), inoltro.bytes("s", 64)) }
    } catch (_: PeopleDetected) {
      broken(GroupFault.REQUEST, "inoltro illeggibile")
    }
    val admin = prev.member(fw.by)?.takeIf { fw.by in prev.admins } ?: broken(GroupFault.REQUEST, "inoltro di chi non è amministratore")
    if (admin.work.epoch != fw.epoch || !Ed25519Key.verify(admin.work.sign, GroupForward.input(prev.group, f, m, joiner, fw.exp), fw.sig)) {
      broken(GroupFault.REQUEST, "inoltro non firmato da quell'amministratore")
    }
  }

  private class Forward(val by: String, val epoch: Int, val exp: Long, val sig: ByteArray)

  /** Le chiavi con cui ha firmato chi ha scritto [opened]: quelle dello stato, o `k` più nuove firmate dalla sua radice. */
  internal fun signerKeys(entry: StateMember, opened: GroupSigned.Opened): WorkPublic? {
    if (opened.writerEpoch == entry.work.epoch) return entry.work
    val k = opened.writerKeys ?: return null
    return k.takeIf { it.epoch == opened.writerEpoch && it.epoch > entry.work.epoch && it.signedBy(PampaBase64.decode(entry.root)) }
  }

  internal fun broken(fault: GroupFault, why: String): Nothing = throw GroupRuleBroken(fault, why)
}
