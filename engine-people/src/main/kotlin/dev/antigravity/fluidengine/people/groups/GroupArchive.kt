package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.readOrAbsent
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.crypto.PersonCard
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.UnrecoverableKeyException
import java.util.TreeMap
import java.util.TreeSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Un gesto di gestione che aspetta di diventare un atto (§ 3.8 punti 15 e 19): **l'intenzione** ([intent]), non l'atto,
 * perché a un `conflict` il gesto si rifà da capo sopra lo stato nuovo, con una chiave nuova. [flight] è l'atto mandato
 * di cui non è arrivata la risposta: si rimanda **lo stesso corpo con lo stesso `op`**, e il server ridà l'`r` di allora.
 * [repair]: `gettone` e `riallinea` per rimettere a posto, che riprovano senza il tetto dei 5 tentativi.
 */
internal class PendingGesture(
  val id: String,
  val intent: JsonObject,
  val createdAt: Long,
  val repair: Boolean = false,
  var attempts: Int = 0,
  var notBefore: Long = 0,
  var flight: Flight? = null,
)

/**
 * Un atto in volo: l'`op`, il numero che il server darà ([r]), il corpo intero della rotta e gli avvisi `fila` già
 * chiusi (punto 7: **preparati prima dell'atto**, partono appena il server lo conferma, anche dopo un riavvio). [create]:
 * il primo atto, che crea la fila. [prints]: le impronte dei miei gettoni nuovi che l'atto porta, da mettere nella mia
 * casella **prima** di scriverlo (punto 6: un gettone non si usa prima che la casella lo conosca).
 */
internal class Flight(
  val op: String,
  val r: Long,
  val body: JsonObject,
  val notices: List<GroupOut>,
  val create: Boolean,
  val prints: List<String> = emptyList(),
  /** F8.132 · Passo 6 · I gesti dell'atto in breve (`nomina:casella,esce`), per il registro dei miei atti ([GroupRecord.acts]). */
  val desc: String? = null,
)

/** Una busta dei gruppi da mettere nella coda in uscita: [group] = consegna a pezzi (`sendMany`, solo con gettone). */
class GroupOut(val envelope: OutEnvelope, val label: String, val group: Boolean)

/** Com'è finito un gesto: `pending`, `done`, `refused` (con [why]: `conflict`, `expired`, …) o `stale`. */
data class GestureOutcome(val state: String, val why: String? = null) {
  companion object {
    const val PENDING = "pending"
    const val DONE = "done"
    const val REFUSED = "refused"
    const val STALE = "stale"
  }
}

/** Una richiesta d'ingresso arrivata a me amministratore (punto 8): da approvare, o già approvata ([auto]). */
internal class JoinRequest(
  val m: String,
  val card: PersonCard,
  val req: JsonObject,
  val token: TokenRow,
  val inoltro: JsonObject?,
  val at: Long,
  val auto: Boolean,
)

/**
 * Ho chiesto di entrare (io, o un mio dispositivo con `ingresso-mio`): l'appartenenza [m], chi mi ha invitato
 * ([inviter], con la radice [inviterRoot] che so dall'invito), e per chi l'ha chiesto da qui la scheda
 * dell'amministratore, il gettone dell'invito, l'ora e l'epoca di lavoro del primo gettone (per ripetere `ingresso`).
 */
internal class JoinAsk(
  val m: String,
  val inviter: String,
  val inviterRoot: String,
  val admin: PersonCard?,
  val invite: String?,
  val at: Long,
  val w: Int,
  var sentAt: Long,
)

/**
 * Il primo stato accettato **da confermare** (punto 8): chi ha firmato l'`inoltro` deve dire sì o no su questo atto.
 * F8.132b · [at]: da quando aspetta (`writing.since` con `join`, Neon M7).
 */
internal class Confirm(val inviter: String, val r: Long, val print: ByteArray, val m: String, val at: Long = 0)

/**
 * F8.132b · Uno `sposta` mandato e non ancora visto valido nella fila (Sol B7, Neon B2): la candidata [i] ([fi]), l'`op`,
 * il numero [r], il corpo intero, se crea la fila, gli avvisi `fila` già chiusi (partono solo quando la rilettura trova
 * l'atto valido) e il numero della base [baseR]. Dopo una risposta persa si rimanda lo stesso corpo con lo stesso `op`.
 */
internal class MoveFlight(val i: Int, val fi: String, val op: String, val r: Long, val body: JsonObject, val create: Boolean, val notices: List<GroupOut>, val baseR: Long)

/** Un `invito-gruppo` arrivato da un contatto (punto 8): il nome, il gettone dell'invito e la scheda di chi invita. */
internal class Invited(val name: String, val invite: String, val admin: PersonCard, val at: Long)

/** Un invito che ho dato io amministratore: a un contatto ([mailbox]) o col QR. */
internal class GivenGroupInvite(val kind: String, val mailbox: String?, val until: Long, var used: Boolean = false)

/**
 * F8.132 · Passo 6 · **Il segno d'uscita** (§ 3.8 punto 9). Provvisorio ([PROVISIONAL]): un atto mi toglie e aspetto 7
 * giorni una continuazione; porta la mia appartenenza [m], il numero [r] e l'impronta [print] dell'atto che mi toglie e
 * la scadenza [until], e niente pulizia. Definitivo ([DEFINITIVE]): la mia uscita, o una provvisoria scaduta; [cleanup]
 * dice che il gettone e le riserve sono ancora da togliere dalla casella (il segno si scrive prima, la pulizia dopo, e
 * all'avvio una pulizia rimasta a metà si finisce).
 */
internal class GroupExit(val kind: String, val m: String?, val r: Long, val print: ByteArray?, val until: Long?, var cleanup: Boolean, val at: Long) {
  val provisional: Boolean get() = kind == PROVISIONAL

  companion object {
    const val PROVISIONAL = "provisional"
    const val DEFINITIVE = "definitive"
  }
}

/**
 * F8.132 · M-26 · Un gruppo come lo tiene questo dispositivo: la fila, l'ultimo atto valido, le chiavi delle epoche,
 * i gettoni e le riserve, i gesti in attesa, le richieste d'ingresso, i segni di gestione. Si cambia solo dentro
 * [GroupArchive.edit].
 */
internal class GroupRecord(val group: String) {
  var f: String? = null
  var name: String = ""
  var valid: ValidState? = null
  /** L'ultimo numero letto e giudicato (anche un atto scartato): la prossima lettura parte da qui. */
  var readR: Long = 0
  /** L'ultimo numero dato dal server (`last`): `expect` del prossimo atto. */
  var lastR: Long = 0
  var lastRead: Long = 0
  /** La mia appartenenza di adesso. */
  var m: String? = null
  /** Le chiavi delle epoche che ho avuto, per i messaggi. */
  val keys = TreeMap<Int, ByteArray>()
  /** Come mi vede il server all'ultima lettura (punto 3 bis). */
  var serverAdmin: Boolean? = null
  var closed: Boolean = false
  /** `managing` (§ 1.5): `ok`, `waiting` o `stopped`, con [why] (`server`, `sync`, `confirm`). */
  var managing: String = "ok"
  var why: String? = null
  /** L'atto per cui ho già chiesto `riallinea` (punto 3 bis): una volta per atto valido. */
  var realignedR: Long = 0
  var toConfirm: Confirm? = null
  var join: JoinAsk? = null
  /** L'ultimo invito con cui ho chiesto di entrare: dopo un «no» richiedo con un `m` nuovo (punto 8). */
  var joinInvite: String? = null
  var joinAdmin: PersonCard? = null
  var invited: Invited? = null
  /** L'ingresso non è riuscito («no» di chi ha inoltrato): `integrity` con `what: "join"` (§ 1.6). */
  var joinFailed: Int = 0
  var removedAt: Long? = null
  /** Un atto che non si apriva (punto 3): il suo numero e quante chiavi di lavoro avevo. */
  var unopenedR: Long = 0
  var unopenedWorks: Int = 0
  /** I miei gettoni (`w|n`) e le mie riserve (`w|adm|i`) già comparsi in `tk` di un atto valido (punto 6). */
  val usedTokens = TreeSet<String>()
  val usedReserves = TreeSet<String>()
  /** Le riserve che ho dato: amministratore → `w|m|i`. */
  val reserveSent = TreeMap<String, String>()
  /** Le impronte dei miei gettoni di prima, da togliere dalla casella a quest'ora (7 giorni, punto 6). */
  val expiring = TreeMap<String, Long>()
  /** Le riserve ricevute da amministratore: membro → righe `(m, riga)`, la più vecchia prima. */
  val received = TreeMap<String, MutableList<Pair<String, TokenRow>>>()
  val invites = TreeMap<String, GivenGroupInvite>()
  val requests = TreeMap<String, JoinRequest>()
  /** L'atto in cui è entrata ogni appartenenza: per rispondere con l'avviso a un `ingresso` ripetuto. */
  val joinedR = TreeMap<String, Long>()
  /** Le appartenenze per cui ho firmato un `inoltro`: devo dire l'esito dell'atto che le fa entrare. */
  val forwarded = TreeSet<String>()
  val pending = ArrayList<PendingGesture>()
  val outcomes = LinkedHashMap<String, GestureOutcome>()
  /** `rinnova` mandato (numero del gettone chiesto e ora): si ripete ogni giorno finché la fila non lo mostra. */
  var renewN: Long = 0
  var renewAt: Long = 0
  /** Gli atti scartati (numero e motivo), per la diagnostica: gli ultimi 20. */
  val rejected = ArrayList<String>()

  // F8.132 · Passo 5 · Quello che serve alla Chat.
  /** I fatti del gruppo, in ordine ([GroupFact.seq]): gli ultimi [FACTS]. */
  val facts = ArrayList<GroupFact>()
  var factSeq: Long = 0
  /** `rev` = [revBase] + il numero dell'atto valido: dopo uno spostamento (passo 7) la fila riparte da 1, `rev` no. */
  var revBase: Long = 0
  /** Da quando la gestione è nello stato di adesso ([managing] e [why]). */
  var managingSince: Long? = null
  /** Gli ex membri (casella → radice): Mail può citarli, e le loro voci restano leggibili. Gli ultimi [FORMER]. */
  val former = LinkedHashMap<String, String>()
  /** Da quando c'è ogni appartenenza (`m` → ora in cui questo dispositivo l'ha vista entrare). */
  val since = TreeMap<String, Long>()

  // F8.132 · Passo 6 · Le uscite, la rotazione dovuta e le richieste che aspettano.
  /** Il segno d'uscita (§ 3.8 punto 9): provvisorio (tolto, 7 giorni) o definitivo. */
  var exit: GroupExit? = null
  /** Esco da amministratore: l'atto che mi toglie aspetta il server, ma per Mail sono già fuori (punto 9). */
  var leaving: Boolean = false
  /** Dopo la voce `left`, o il `removed` definitivo, il gruppo tace: niente altri fatti per la Chat. */
  var silent: Boolean = false
  /** Da quando l'ultimo atto valido aspetta la rotazione (punto 5): dopo un giorno `managing` `waiting` con `rotation`. */
  var rotationSince: Long? = null
  /** Da quando aspetta la mia richiesta più vecchia a un amministratore (`rinnova`), e se la gestione è in pausa (punto 11). */
  var askSince: Long? = null
  var paused: Boolean = false
  /** L'ultima prova del giorno delle caselle degli amministratori (la mia riserva rimandata: un `gone` si vede). */
  var probedAt: Long = 0
  /** I miei atti passati, in breve (`tipo:casella`, separati da virgole), per le prove della scena: gli ultimi [ACTS]. */
  val acts = ArrayList<String>()

  // F8.132 · Passo 7 · Lo spostamento, la fila tenuta viva, la ripresa, la via (B) e i segnali (§ 3.8 punti 13, 17, 17 bis).
  /** La fila non si legge più: `not_found` o `deleted` (il segno). Si sposta (punto 17). */
  var vanished: String? = null
  /** L'ora della mia ultima lettura completa, fino all'ultimo atto: la base comune (b) del punto 17. */
  var fullRead: Long = 0
  /** Quando è arrivato, al più presto, l'ultimo atto valido: dopo 11 mesi la fila si tiene viva (punto 17). */
  var validAt: Long = 0
  /** Le impronte degli atti letti, numero per numero (punto 13, `forked`): `v` (contato) o `x` (scartato), più l'impronta. */
  val prints = TreeMap<Long, String>()
  /** Il segnale di adesso (punto 13): `stuck` o `forked`, per non ripetere la voce. */
  var signal: String? = null
  /** Le riletture per uno `st`, al più una all'ora per autore (punto 13): casella → ora. */
  val rereads = TreeMap<String, Long>()
  /** Gli `st` da controllare al giro: casella dell'autore → `st`. */
  val stWant = TreeMap<String, StWant>()
  /** Uno `st` più avanti di quello che il server mi dà: il numero e da quando (dopo un minuto, `stuck`). */
  var ahead: Long = 0
  var aheadAt: Long = 0
  /** La ripresa in corso (punto 17 bis). */
  var resume: Resume? = null
  /** La base della via (B), da confermare o confermata solo da un `riscontro`. */
  var viaB: ViaB? = null
  /** Il mio ultimo stato valido controllato da me, prima della base della via (B): la ripresa completa riparte da qui. */
  var lastGood: ValidState? = null
  /** La via (B) non è passata: il gruppo si legge soltanto (`writing` `stopped` con `read_only`). */
  var readOnly: Boolean = false
  /** Gli atti che ho scartato, con la chiave che li apre (30 giorni): per rispondere `scartato` (punto 13). */
  val dropped = TreeMap<Long, Dropped>()
  /** Le `ripresa` a cui rispondere al giro. */
  val asks = ArrayList<Ask>()
  /** Un atto scartato solo perché non si apriva: si riguarda quando arriva una mia chiave di lavoro nuova (punto 3). */
  var unopenedGiven: Long = 0
  /** L'epoca più nuova vista in testa a una busta del gruppo: se la fila non la spiega, `stuck` (punto 13). */
  var epochWant: Int = 0
  /** Uno `scartato` ricevuto da stato confermato: rileggo l'atto [scartatoWant], al più una volta all'ora ([scartatoAt]). */
  var scartatoAt: Long = 0
  var scartatoWant: Long = 0
  /** L'ultimo tentativo di spostare la fila (una volta al giorno, o subito quando sparisce). */
  var moveTried: Long = 0
  /** La fila è stata spostata: `st` porta anche `f` (punto 13). */
  var moved: Boolean = false
  /** Da quando una busta del gruppo ha un'epoca che la fila non spiega ([epochWant]): dopo un minuto, `stuck`. */
  var epochAt: Long = 0

  // F8.132b · Le correzioni delle review (Sol e Neon).
  /** L'atto [unopenedR] è rimasto chiuso anche dopo aver ripreso la persona in rete, senza chiavi nuove: si scarta (Neon B6). */
  var unopenedSynced: Long = 0
  /** `chiavi-membro` mandata per le mie chiavi di lavoro dell'epoca [keysW], a [keysAt]: si ripete ogni giorno (punto 18). */
  var keysAt: Long = 0
  var keysW: Int = 0
  /** Esco da amministratore con la base della via (B) da confermare: segno definitivo e pulizia già fatti (Neon M3). */
  var exitMarked: Boolean = false
  /** Lo `sposta` mandato e non ancora visto nella fila (Sol B7, Neon B2). */
  var moving: MoveFlight? = null

  fun outcome(id: String, o: GestureOutcome) {
    outcomes[id] = o
    while (outcomes.size > OUTCOMES) outcomes.remove(outcomes.keys.first())
  }

  /** Il `rev` di adesso (monotono per gruppo). */
  val rev: Long get() = revBase + (valid?.r ?: 0)

  fun fact(event: String, at: Long, who: Pair<String, String>? = null, target: Pair<String, String>? = null, name: String? = null, gesture: String? = null, what: String? = null, why: String? = null, until: Long? = null) {
    if (silent) return
    facts += GroupFact(++factSeq, rev, event, who?.first, who?.second, target?.first, target?.second, name, gesture, what, why, at, until)
    while (facts.size > FACTS) facts.removeAt(0)
  }

  fun remember(mailbox: String, root: String) {
    former.remove(mailbox)
    former[mailbox] = root
    while (former.size > FORMER) former.remove(former.keys.first())
  }

  companion object {
    const val OUTCOMES = 100
    const val FACTS = 500
    const val FORMER = 500
    const val ACTS = 50
  }
}

/**
 * F8.132 · Passo 5 · **Un fatto del gruppo** per la Chat (la voce `group` di Mail): [event] è una parola di
 * `ChatWire.GroupEvent` (più `stale`: le buste di un tratto lungo sono scadute nella casella). [who] e [target] sono
 * caselle, con la loro radice ([whoRoot], [targetRoot]) per farne un `pid`; [gesture] è l'id del mio gesto che l'ha
 * fatto; [what] dice cosa non torna in `integrity`, o il tipo del gesto in `done` e `refused`; [rev] lo stato del gruppo.
 */
data class GroupFact(
  val seq: Long,
  val rev: Long,
  val event: String,
  val who: String?,
  val whoRoot: String?,
  val target: String?,
  val targetRoot: String?,
  val name: String?,
  val gesture: String?,
  val what: String?,
  val why: String?,
  val at: Long,
  /** F8.132 · Passo 6 · La scadenza dell'uscita provvisoria (`removed` con `until`, § 1.6). */
  val until: Long? = null,
)

/**
 * F8.132 · M-26 · **L'archivio dei gruppi**: un file suo, chiuso con la cassaforte della persona in classe consegna
 * ([PersonKeyRole.WORK]), come lo stato delle persone e l'archivio della Chat. **Fuori da `PeopleState`**: non ingrandisce
 * il file unico e la sua serratura, e non si scontra con M-21.
 *
 * Ogni cambio passa da [edit]: una serratura breve (il monitor dell'archivio), dentro niente rete né attese, e il file
 * si riscrive in un colpo solo. Se la scrittura non riesce la memoria torna al disco e chi ha cambiato riceve l'errore.
 * Senza [file] (le prove) l'archivio sta solo in memoria.
 */
class GroupArchive(private val file: File?, private val vault: PersonVault?) {
  private var groups: TreeMap<String, GroupRecord>? = null
  /** Le note dei gruppi già prese (chiave della nota): una nota ripetuta non fa due volte la stessa cosa. */
  private val seen = LinkedHashSet<String>()
  /** F8.132 · Passo 6 · Le caselle viste chiuse (`gone`): casella → la prima e l'ultima volta (punto 4 bis). */
  private val gone = TreeMap<String, LongArray>()

  internal fun <T> edit(block: (Archive) -> T): T = synchronized(this) {
    val a = Archive(load(), seen, gone)
    try {
      val r = block(a)
      save()
      r
    } catch (x: Throwable) {
      // Un cambio a metà, o non scritto, non vale: la memoria torna al disco (in memoria sola resta com'è).
      if (file != null) groups = null
      throw x
    }
  }

  internal fun <T> peek(block: (Archive) -> T): T = synchronized(this) { block(Archive(load(), seen, gone)) }

  /** La vista dell'archivio dentro la serratura breve. */
  internal class Archive(val groups: TreeMap<String, GroupRecord>, val seen: LinkedHashSet<String>, val gone: TreeMap<String, LongArray>) {
    fun get(group: String): GroupRecord? = groups[group]
    fun add(group: String): GroupRecord = groups.getOrPut(group) { GroupRecord(group) }

    fun saw(key: String): Boolean {
      if (key in seen) return true
      seen += key
      while (seen.size > SEEN_KEEP) seen.remove(seen.first())
      return false
    }
  }

  /** Toglie tutto (uscita dall'account). F8.132b · Anche la copia nuova a metà, quella di prima e quelle messe da parte. */
  fun wipe() = synchronized(this) {
    groups = TreeMap()
    seen.clear()
    gone.clear()
    val f = file ?: return@synchronized
    val all = listOf(f, sibling(f, NEW), sibling(f, OLD)) + (f.parentFile?.listFiles { x -> x.name.startsWith(f.name) && x.name.contains(BROKEN) }?.toList().orEmpty())
    for (x in all) eraseFile(x)
  }

  private fun load(): TreeMap<String, GroupRecord> {
    groups?.let { return it }
    val loaded = TreeMap<String, GroupRecord>()
    seen.clear()
    gone.clear()
    val f = file
    if (f != null && vault != null) recover(f, vault, loaded)
    groups = loaded
    return loaded
  }

  /** Legge il contenuto [sealed] di un file in [into]; `false` se non si apre con la cassaforte o non si legge. */
  private fun read(sealed: ByteArray, vault: PersonVault, into: TreeMap<String, GroupRecord>): Boolean {
    val plain = try {
      vault.open(PersonKeyRole.WORK, sealed, AAD)
    } catch (_: UnrecoverableKeyException) {
      return false
    } catch (_: PampaCryptoException) {
      return false
    }
    return try {
      val o = Json.parseToJsonElement(plain.decodeToString()).jsonObject
      (o["groups"] as? JsonArray)?.forEach { g -> GroupJsonArchive.record(g.jsonObject).let { into[it.group] = it } }
      (o["seen"] as? JsonArray)?.forEach { seen += (it as JsonPrimitive).content }
      (o["gone"] as? JsonObject)?.forEach { (k, v) -> gone[k] = (v as JsonArray).map { (it as JsonPrimitive).longOrNull ?: 0L }.toLongArray() }
      true
    } catch (_: RuntimeException) {
      false
    } finally {
      plain.fill(0)
    }
  }

  /**
   * F8.132b · Una scrittura caduta a metà (Sol M2, Neon M5): il file è l'ultimo scritto per intero; senza, la copia nuova
   * se si apre, se no quella di prima. Un file che non si apre o non si legge non si riscrive mai sopra: va da parte com'è
   * (`.rotto-*`); senza nessuna copia buona l'archivio riparte vuoto (i gruppi tornano coi segni della rubrica e la
   * ripresa).
   *
   * F8.132c · Sol B7: le copie accanto (`.nuovo`, `.prima`) si buttano solo **dopo** aver aperto e letto il file. Un file
   * che c'è ma è tronco o guasto va da parte, e si riprende la copia che si apre e si legge. Con la persona chiusa
   * (`PersonLockedException`) l'errore sale subito, senza toccare nessun file.
   *
   * R39.5 · IA-1 · E così un errore del disco ([java.io.IOException]) su uno qualunque dei tre: «non c'è» si dice solo di
   * un file che non c'è davvero, se no l'archivio ripartiva vuoto e copriva quello buono.
   */
  private fun recover(f: File, vault: PersonVault, into: TreeMap<String, GroupRecord>) {
    val tmp = sibling(f, NEW)
    val old = sibling(f, OLD)
    readOrAbsent(f)?.let { sealed ->
      if (read(sealed, vault, into)) {
        tmp.delete()
        old.delete()
        return
      }
      forget(into)
      quarantine(f)
    }
    for (x in listOf(tmp, old)) {
      val sealed = readOrAbsent(x) ?: continue
      if (read(sealed, vault, into)) {
        Files.move(x.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
        tmp.delete()
        old.delete()
        return
      }
      forget(into)
      // La copia nuova a metà è un avanzo; quella di prima, intera e illeggibile, va da parte come il file.
      if (x == tmp) tmp.delete() else quarantine(x)
    }
  }

  /** Quello che una lettura non riuscita ha lasciato a metà. */
  private fun forget(into: TreeMap<String, GroupRecord>) {
    into.clear()
    seen.clear()
    gone.clear()
  }

  /** Il file che non si legge resta com'è, con un nome suo (`gruppi.bin.rotto-<ora>`): mai scritto sopra. */
  private fun quarantine(f: File) {
    val q = File(f.parentFile, f.name + BROKEN + System.currentTimeMillis())
    Files.move(f.toPath(), q.toPath(), StandardCopyOption.REPLACE_EXISTING)
  }

  private fun sibling(f: File, suffix: String) = File(f.parentFile, f.name + suffix)

  private fun save() {
    val f = file ?: return
    val v = vault ?: return
    val all = groups ?: return
    val json = buildJsonObject {
      put("v", 1)
      putJsonArray("groups") { all.values.forEach { add(GroupJsonArchive.recordJson(it)) } }
      putJsonArray("seen") { seen.forEach { add(JsonPrimitive(it)) } }
      putJsonObject("gone") { gone.forEach { (k, v) -> putJsonArray(k) { v.forEach { add(JsonPrimitive(it)) } } } }
    }
    f.parentFile?.mkdirs()
    val tmp = sibling(f, NEW)
    val sealed = v.seal(PersonKeyRole.WORK, json.toString().toByteArray(), AAD)
    FileOutputStream(tmp).use { out ->
      out.write(sealed)
      out.fd.sync()
    }
    // F8.132b · Lo scambio in un colpo solo (Sol M2, Neon M5): fino a lì il file di prima resta intero. Dove il disco non
    // lo sa fare, prima una copia di quello di prima, che [recover] riprende se lo scambio cade a metà.
    try {
      Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
      val old = sibling(f, OLD)
      if (f.exists()) Files.copy(f.toPath(), old.toPath(), StandardCopyOption.REPLACE_EXISTING)
      Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
      old.delete()
    }
  }

  private companion object {
    val AAD = "pampa/v1/persone|gruppi".toByteArray()
    const val SEEN_KEEP = 5000
    const val NEW = ".nuovo"
    const val OLD = ".prima"
    const val BROKEN = ".rotto-"
  }
}

/** Il JSON dell'archivio dei gruppi: solo questo file lo legge e lo scrive. */
internal object GroupJsonArchive {
  fun b(x: ByteArray) = PampaBase64.encode(x)
  fun d(x: String) = PampaBase64.decode(x)

  fun validJson(s: ValidState): JsonObject = buildJsonObject {
    put("body", s.body.text())
    put("print", b(s.print))
    put("key", b(s.key))
    putJsonArray("rows") { s.rows.forEach { add(it.toJson()) } }
    put("rot", s.rotationDue)
  }

  fun valid(o: JsonObject): ValidState =
    ValidState(GroupStateBody.parse(o.s("body")!!), d(o.s("print")!!), d(o.s("key")!!), o.a("rows").map { TokenRow.parse(it.jsonObject) }, o.bool("rot"))

  private fun cardJson(c: PersonCard) = buildJsonObject { put("card", c.raw); put("sig", c.sig) }
  private fun card(o: JsonObject?): PersonCard? = o?.let { PersonCard.verify(it.s("card")!!, it.s("sig")!!) }

  private fun outJson(o: GroupOut) = buildJsonObject { put("e", o.envelope.toJson(withTo = true)); put("label", o.label); put("group", o.group) }
  private fun out(o: JsonObject) = GroupOut(OutEnvelope.fromJson(o["e"]!!.jsonObject), o.s("label") ?: "", o.bool("group"))

  fun recordJson(r: GroupRecord): JsonObject = buildJsonObject {
    put("group", r.group)
    r.f?.let { put("f", it) }
    put("name", r.name)
    r.valid?.let { put("valid", validJson(it)) }
    put("readR", r.readR); put("lastR", r.lastR); put("lastRead", r.lastRead)
    r.m?.let { put("m", it) }
    putJsonObject("keys") { r.keys.forEach { (e, k) -> put(e.toString(), b(k)) } }
    r.serverAdmin?.let { put("serverAdmin", it) }
    put("closed", r.closed)
    put("managing", r.managing); r.why?.let { put("why", it) }
    put("realignedR", r.realignedR)
    r.toConfirm?.let { c -> putJsonObject("toConfirm") { put("inviter", c.inviter); put("r", c.r); put("print", b(c.print)); put("m", c.m); put("at", c.at) } }
    r.join?.let { j ->
      putJsonObject("join") {
        put("m", j.m); put("inviter", j.inviter); put("root", j.inviterRoot); j.admin?.let { put("admin", cardJson(it)) }
        j.invite?.let { put("invite", it) }; put("at", j.at); put("w", j.w); put("sentAt", j.sentAt)
      }
    }
    r.joinInvite?.let { put("joinInvite", it) }
    r.joinAdmin?.let { put("joinAdmin", cardJson(it)) }
    r.invited?.let { i -> putJsonObject("invited") { put("name", i.name); put("invite", i.invite); put("admin", cardJson(i.admin)); put("at", i.at) } }
    put("joinFailed", r.joinFailed)
    r.removedAt?.let { put("removedAt", it) }
    put("unopenedR", r.unopenedR); put("unopenedWorks", r.unopenedWorks)
    putJsonArray("usedTokens") { r.usedTokens.forEach { add(JsonPrimitive(it)) } }
    putJsonArray("usedReserves") { r.usedReserves.forEach { add(JsonPrimitive(it)) } }
    putJsonObject("reserveSent") { r.reserveSent.forEach { (k, v) -> put(k, v) } }
    putJsonObject("expiring") { r.expiring.forEach { (k, v) -> put(k, v) } }
    putJsonObject("received") {
      r.received.forEach { (k, rows) -> putJsonArray(k) { rows.forEach { (m, row) -> add(buildJsonObject { put("m", m); put("row", row.toJson()) }) } } }
    }
    putJsonObject("invites") {
      r.invites.forEach { (k, i) -> putJsonObject(k) { put("kind", i.kind); i.mailbox?.let { put("mailbox", it) }; put("until", i.until); put("used", i.used) } }
    }
    putJsonArray("requests") {
      r.requests.values.forEach { q ->
        add(buildJsonObject {
          put("m", q.m); put("card", cardJson(q.card)); put("req", q.req); put("token", q.token.toJson())
          q.inoltro?.let { put("inoltro", it) }; put("at", q.at); put("auto", q.auto)
        })
      }
    }
    putJsonObject("joinedR") { r.joinedR.forEach { (k, v) -> put(k, v) } }
    putJsonArray("forwarded") { r.forwarded.forEach { add(JsonPrimitive(it)) } }
    putJsonArray("pending") {
      r.pending.forEach { p ->
        add(buildJsonObject {
          put("id", p.id); put("intent", p.intent); put("createdAt", p.createdAt); put("repair", p.repair)
          put("attempts", p.attempts); put("notBefore", p.notBefore)
          p.flight?.let { fl ->
            putJsonObject("flight") {
              put("op", fl.op); put("r", fl.r); put("body", fl.body); put("create", fl.create)
              putJsonArray("notices") { fl.notices.forEach { add(outJson(it)) } }
              putJsonArray("prints") { fl.prints.forEach { add(JsonPrimitive(it)) } }
              fl.desc?.let { put("desc", it) }
            }
          }
        })
      }
    }
    putJsonObject("outcomes") { r.outcomes.forEach { (k, o) -> putJsonObject(k) { put("state", o.state); o.why?.let { put("why", it) } } } }
    put("renewN", r.renewN); put("renewAt", r.renewAt)
    putJsonArray("rejected") { r.rejected.forEach { add(JsonPrimitive(it)) } }
    put("factSeq", r.factSeq)
    put("revBase", r.revBase)
    r.managingSince?.let { put("managingSince", it) }
    putJsonArray("facts") { r.facts.forEach { add(factJson(it)) } }
    putJsonObject("former") { r.former.forEach { (k, v) -> put(k, v) } }
    putJsonObject("since") { r.since.forEach { (k, v) -> put(k, v) } }
    r.exit?.let { x ->
      putJsonObject("exit") {
        put("kind", x.kind); x.m?.let { put("m", it) }; put("r", x.r); x.print?.let { put("print", b(it)) }
        x.until?.let { put("until", it) }; put("cleanup", x.cleanup); put("at", x.at)
      }
    }
    put("leaving", r.leaving); put("silent", r.silent)
    r.rotationSince?.let { put("rotationSince", it) }
    r.askSince?.let { put("askSince", it) }
    put("paused", r.paused); put("probedAt", r.probedAt)
    putJsonArray("acts") { r.acts.forEach { add(JsonPrimitive(it)) } }
    // F8.132 · Passo 7.
    put("p7", GroupResumeJson.json(r))
    // F8.132b.
    putJsonObject("p8b") {
      put("unopenedSynced", r.unopenedSynced); put("keysAt", r.keysAt); put("keysW", r.keysW); put("exitMarked", r.exitMarked)
      r.moving?.let { x ->
        putJsonObject("moving") {
          put("i", x.i); put("fi", x.fi); put("op", x.op); put("r", x.r); put("body", x.body); put("create", x.create); put("baseR", x.baseR)
          putJsonArray("notices") { x.notices.forEach { add(outJson(it)) } }
        }
      }
    }
  }

  private fun factJson(x: GroupFact) = buildJsonObject {
    put("seq", x.seq); put("rev", x.rev); put("event", x.event); put("at", x.at)
    x.who?.let { put("who", it) }; x.whoRoot?.let { put("whoRoot", it) }
    x.target?.let { put("target", it) }; x.targetRoot?.let { put("targetRoot", it) }
    x.name?.let { put("name", it) }; x.gesture?.let { put("gesture", it) }
    x.what?.let { put("what", it) }; x.why?.let { put("why", it) }
    x.until?.let { put("until", it) }
  }

  private fun fact(o: JsonObject) =
    GroupFact(o.l("seq"), o.l("rev"), o.s("event")!!, o.s("who"), o.s("whoRoot"), o.s("target"), o.s("targetRoot"), o.s("name"), o.s("gesture"), o.s("what"), o.s("why"), o.l("at"), (o["until"] as? JsonPrimitive)?.longOrNull)

  fun record(o: JsonObject): GroupRecord = GroupRecord(o.s("group")!!).apply {
    f = o.s("f")
    name = o.s("name") ?: ""
    valid = (o["valid"] as? JsonObject)?.let(::valid)
    readR = o.l("readR"); lastR = o.l("lastR"); lastRead = o.l("lastRead")
    m = o.s("m")
    (o["keys"] as? JsonObject)?.forEach { (e, k) -> keys[e.toInt()] = d((k as JsonPrimitive).content) }
    serverAdmin = (o["serverAdmin"] as? JsonPrimitive)?.booleanOrNull
    closed = o.bool("closed")
    managing = o.s("managing") ?: "ok"; why = o.s("why")
    factSeq = o.l("factSeq"); revBase = o.l("revBase")
    managingSince = (o["managingSince"] as? JsonPrimitive)?.longOrNull
    (o["facts"] as? JsonArray)?.forEach { facts += fact(it.jsonObject) }
    (o["former"] as? JsonObject)?.forEach { (k, v) -> former[k] = (v as JsonPrimitive).content }
    (o["since"] as? JsonObject)?.forEach { (k, v) -> since[k] = (v as JsonPrimitive).content.toLong() }
    exit = (o["exit"] as? JsonObject)?.let {
      GroupExit(it.s("kind")!!, it.s("m"), it.l("r"), it.s("print")?.let(::d), (it["until"] as? JsonPrimitive)?.longOrNull, it.bool("cleanup"), it.l("at"))
    }
    leaving = o.bool("leaving"); silent = o.bool("silent")
    rotationSince = (o["rotationSince"] as? JsonPrimitive)?.longOrNull
    askSince = (o["askSince"] as? JsonPrimitive)?.longOrNull
    paused = o.bool("paused"); probedAt = o.l("probedAt")
    o.a("acts").forEach { acts += (it as JsonPrimitive).content }
    realignedR = o.l("realignedR")
    toConfirm = (o["toConfirm"] as? JsonObject)?.let { Confirm(it.s("inviter")!!, it.l("r"), d(it.s("print")!!), it.s("m")!!, it.l("at")) }
    join = (o["join"] as? JsonObject)?.let { JoinAsk(it.s("m")!!, it.s("inviter")!!, it.s("root")!!, card(it["admin"] as? JsonObject), it.s("invite"), it.l("at"), it.l("w").toInt(), it.l("sentAt")) }
    joinInvite = o.s("joinInvite")
    joinAdmin = card(o["joinAdmin"] as? JsonObject)
    invited = (o["invited"] as? JsonObject)?.let { Invited(it.s("name")!!, it.s("invite")!!, card(it["admin"] as JsonObject)!!, it.l("at")) }
    joinFailed = o.l("joinFailed").toInt()
    removedAt = (o["removedAt"] as? JsonPrimitive)?.longOrNull
    unopenedR = o.l("unopenedR"); unopenedWorks = o.l("unopenedWorks").toInt()
    o.a("usedTokens").forEach { usedTokens += (it as JsonPrimitive).content }
    o.a("usedReserves").forEach { usedReserves += (it as JsonPrimitive).content }
    (o["reserveSent"] as? JsonObject)?.forEach { (k, v) -> reserveSent[k] = (v as JsonPrimitive).content }
    (o["expiring"] as? JsonObject)?.forEach { (k, v) -> expiring[k] = (v as JsonPrimitive).longOrNull ?: 0L }
    (o["received"] as? JsonObject)?.forEach { (k, rows) ->
      received[k] = (rows as JsonArray).map { val x = it.jsonObject; x.s("m")!! to TokenRow.parse(x["row"]!!.jsonObject) }.toMutableList()
    }
    (o["invites"] as? JsonObject)?.forEach { (k, v) -> val i = v.jsonObject; invites[k] = GivenGroupInvite(i.s("kind")!!, i.s("mailbox"), i.l("until"), i.bool("used")) }
    o.a("requests").forEach {
      val q = it.jsonObject
      val req = JoinRequest(q.s("m")!!, card(q["card"] as JsonObject)!!, q["req"]!!.jsonObject, TokenRow.parse(q["token"]!!.jsonObject), q["inoltro"] as? JsonObject, q.l("at"), q.bool("auto"))
      requests[req.m] = req
    }
    (o["joinedR"] as? JsonObject)?.forEach { (k, v) -> joinedR[k] = (v as JsonPrimitive).longOrNull ?: 0L }
    o.a("forwarded").forEach { forwarded += (it as JsonPrimitive).content }
    o.a("pending").forEach {
      val p = it.jsonObject
      val fl = (p["flight"] as? JsonObject)?.let { x -> Flight(x.s("op")!!, x.l("r"), x["body"]!!.jsonObject, x.a("notices").map { n -> out(n.jsonObject) }, x.bool("create"), x.a("prints").map { (it as JsonPrimitive).content }, x.s("desc")) }
      pending += PendingGesture(p.s("id")!!, p["intent"]!!.jsonObject, p.l("createdAt"), p.bool("repair"), p.l("attempts").toInt(), p.l("notBefore"), fl)
    }
    (o["outcomes"] as? JsonObject)?.forEach { (k, v) -> val x = v.jsonObject; outcomes[k] = GestureOutcome(x.s("state")!!, x.s("why")) }
    renewN = o.l("renewN"); renewAt = o.l("renewAt")
    o.a("rejected").forEach { rejected += (it as JsonPrimitive).content }
    GroupResumeJson.read(o["p7"] as? JsonObject, this)
    (o["p8b"] as? JsonObject)?.let { x ->
      unopenedSynced = x.l("unopenedSynced"); keysAt = x.l("keysAt"); keysW = x.l("keysW").toInt(); exitMarked = x.bool("exitMarked")
      moving = (x["moving"] as? JsonObject)?.let { mv ->
        MoveFlight(mv.l("i").toInt(), mv.s("fi")!!, mv.s("op")!!, mv.l("r"), mv["body"]!!.jsonObject, mv.bool("create"), mv.a("notices").map { n -> out(n.jsonObject) }, mv.l("baseR"))
      }
    }
  }

  private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content
  private fun JsonObject.l(k: String): Long = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L
  private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull == true
  private fun JsonObject.a(k: String): List<JsonElement> = (this[k] as? JsonArray) ?: emptyList()
}
