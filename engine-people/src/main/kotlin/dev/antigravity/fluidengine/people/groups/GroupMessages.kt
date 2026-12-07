package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PeoplePrints
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F8.132 · M-26 · Le richieste firmate che entrano in `ops` (§ 3.8 punto 2): `ingresso`, `esco`, `chiavi-membro`,
 * `rinnova`. Sono l'involucro di § 2.4 con l'etichetta [GroupLabels.REQUEST_SIG], firmato da chi chiede con la sua chiave
 * di lavoro; ogni telefono le ricontrolla dentro lo stato.
 *
 * **Dentro c'è solo l'impronta del gettone** (`tp`, quella che la casella tiene: `PeoplePrints.delivery`) con la sua
 * origine (`w`, `n`): il gettone vero viaggia accanto, nella `CDXB` all'amministratore, fuori dalla parte firmata, e
 * finisce solo in `tk`. Così lo stato, che chi è tolto legge nel suo `fuori`, non porta mai un gettone.
 *
 * Il contenuto `d`: `{"t", "v", "at", "f"?, "m", …}`. `f` manca solo in `ingresso`: chi entra non lo sa ancora.
 */
object GroupRequests {
  const val INGRESSO = "ingresso"
  const val ESCO = "esco"
  const val CHIAVI_MEMBRO = "chiavi-membro"
  const val RINNOVA = "rinnova"

  val TYPES: Set<String> = setOf(INGRESSO, ESCO, CHIAVI_MEMBRO, RINNOVA)

  fun ingresso(group: String, at: Long, m: String, token: ByteArray, w: Int, n: Long, me: String, work: WorkKeys): JsonObject =
    sign(group, me, work, carryKeys = false) { head(INGRESSO, at, null, m); tokenOrigin(token, w, n) }

  fun esco(group: String, at: Long, f: String, m: String, me: String, work: WorkKeys): JsonObject =
    sign(group, me, work, carryKeys = false) { head(ESCO, at, f, m) }

  /** Firmata con le chiavi di lavoro **nuove** [newWork], che viaggiano in `k` con la firma della radice (§ 3.8 punto 18). */
  fun chiaviMembro(group: String, at: Long, f: String, m: String, token: ByteArray, n: Long, me: String, newWork: WorkKeys): JsonObject =
    sign(group, me, newWork, carryKeys = true) { head(CHIAVI_MEMBRO, at, f, m); tokenOrigin(token, newWork.epoch, n) }

  fun rinnova(group: String, at: Long, f: String, m: String, token: ByteArray, w: Int, n: Long, me: String, work: WorkKeys): JsonObject =
    sign(group, me, work, carryKeys = false) { head(RINNOVA, at, f, m); tokenOrigin(token, w, n) }

  /**
   * Il contenuto di una richiesta firmata, se la firma è della chiave [signPub] per il gruppo [group] e il tipo è
   * [type]; [PeopleDetected] altrimenti. [signPub] è la chiave di lavoro verificata di chi chiede (per
   * `chiavi-membro`, quella di `k`, dopo averla controllata con la sua radice).
   */
  fun open(req: JsonObject, group: String, type: String, signPub: ByteArray): JsonObject {
    val opened = GroupSigned.parse(req)
    if (!GroupEnvelopes.signedBy(GroupLabels.REQUEST_SIG, opened, group, signPub)) throw PeopleDetected("richiesta del gruppo non firmata")
    val d = GroupJson.read("richiesta del gruppo") { Json.parseToJsonElement(opened.d) as JsonObject }
    if (GroupJson.read("richiesta del gruppo") { d.str("t") } != type) throw PeopleDetected("richiesta del gruppo di un altro tipo")
    return d
  }

  private fun sign(group: String, me: String, work: WorkKeys, carryKeys: Boolean, fields: JsonObjectBuilder.() -> Unit): JsonObject =
    GroupEnvelopes.seal(GroupLabels.REQUEST_SIG, group, me, work, buildJsonObject(fields).toString(), carryKeys)

  private fun JsonObjectBuilder.head(t: String, at: Long, f: String?, m: String) {
    put("t", t)
    put("v", ChatTypes.VERSION)
    put("at", at)
    f?.let { put("f", it) }
    put("m", m)
  }

  private fun JsonObjectBuilder.tokenOrigin(token: ByteArray, w: Int, n: Long) {
    put("tp", PeoplePrints.delivery(token))
    put("w", w)
    put("n", n)
  }
}

/**
 * L'`inoltro` (§ 3.8 punto 8): «questa persona la faccio entrare io, la può scrivere chiunque di voi». La firma di chi
 * inoltra, con la sua chiave di lavoro, su `"pampa/v1/gruppo-inoltro|<gruppo>|<f>|<m>|<casella di chi entra>|<scadenza>"`,
 * con la scadenza a 7 giorni. Forma: `{"w": casella di chi firma, "e": la sua epoca di lavoro, "exp", "s"}`.
 */
object GroupForward {
  const val VALID_MS = 7L * 24 * 60 * 60 * 1000

  fun input(group: String, f: String, m: String, joiner: String, exp: Long): ByteArray =
    GroupLabels.utf8(GroupLabels.FORWARD, "group" to group, "f" to f, "m" to m, "a" to joiner, "exp" to exp)

  fun sign(group: String, f: String, m: String, joiner: String, exp: Long, me: String, work: WorkKeys): JsonObject = buildJsonObject {
    put("w", me)
    put("e", work.epoch)
    put("exp", exp)
    put("s", PampaBase64.encode(work.sign.sign(input(group, f, m, joiner, exp))))
  }

  /** L'inoltro vale per questo ingresso, con la chiave [signPub] di chi l'ha firmato, e non è scaduto a [now]? */
  fun valid(inoltro: JsonObject, group: String, f: String, m: String, joiner: String, signPub: ByteArray, now: Long): Boolean = runCatching {
    val exp = inoltro.long("exp")
    exp >= now && Ed25519Key.verify(signPub, input(group, f, m, joiner, exp), inoltro.bytes("s", 64))
  }.getOrDefault(false)
}

/**
 * Il segno `st` e `seal.n` dei contenuti di gruppo (§ 3.8 punti 13 e 14). Stanno **dentro il contenuto firmato** e sono
 * facoltativi: un contenuto senza resta valido, e i vettori di M-44 non cambiano.
 */
object GroupContent {
  /** `st: {r, h}`, con `h` i primi 16 byte dell'impronta dell'atto, e `f` solo dopo uno spostamento. */
  fun st(r: Long, actPrint: ByteArray, f: String? = null): JsonObject = buildJsonObject {
    put("r", r)
    put("h", GroupActs.shortPrint(actPrint))
    f?.let { put("f", it) }
  }

  /**
   * [content] con `st` in coda e, se il contenuto ha un sigillo, `seal.n` ([sealN], 8 byte) dopo `seal.k`. Gli altri
   * campi restano dove sono.
   */
  fun withGroupFields(content: JsonObject, st: JsonObject?, sealN: ByteArray?): JsonObject {
    require(sealN == null || sealN.size == GroupLimits.SEAL_N_BYTES) { "seal.n è di 8 byte" }
    val fields = LinkedHashMap<String, JsonElement>(content)
    if (sealN != null) {
      val seal = content["seal"] as? JsonObject ?: throw IllegalArgumentException("seal.n senza sigillo")
      fields["seal"] = JsonObject(LinkedHashMap<String, JsonElement>(seal).apply { put("n", kotlinx.serialization.json.JsonPrimitive(PampaBase64.encode(sealN))) })
    }
    if (st != null) fields["st"] = st
    return JsonObject(fields)
  }

  /** Il seme dei sigilli di un contenuto di gruppo arrivato da [writer]: da `seal.n` se c'è, altrimenti da gruppo, autore e `mid`. */
  fun sealSeed(content: JsonObject, group: String, writer: String): Long {
    val mid = GroupJson.read("contenuto") { content.id("id") }
    val n = GroupJson.read("contenuto") { (content["seal"] as? JsonObject)?.optBytes("n", GroupLimits.SEAL_N_BYTES) }
    return if (n != null) GroupSealSeed.withN(n, mid) else GroupSealSeed.withoutN(group, writer, mid)
  }
}

/**
 * F8.132 · M-26 · Le forme dei gruppi nelle `CDXB` (§ 2.3 e § 3.8), e `invito-gruppo` nelle `PMX1`. Ogni forma ha i
 * campi comuni di § 2.2 (`t`, `v`, `id`, `at`) e `q: 1`: sono fatti tecnici, e chi non li conosce li butta in silenzio.
 * Solo `invito-gruppo` non è silenzioso (è una voce della conversazione, priorità alta).
 *
 * Le persone si nominano con la casella, i gruppi col loro id, la fila con `f`. Le impronte degli atti in `h` sono
 * intere (32 byte); solo `st` porta i primi 16 byte. I campi si scrivono sempre nello stesso ordine, quello dei vettori.
 */
object GroupMessages {
  const val FILA = "fila"
  const val RISERVA = "riserva"
  const val INGRESSO_MIO = "ingresso-mio"
  const val INGRESSO_ESITO = "ingresso-esito"
  const val RIALLINEA = "riallinea"
  const val SCARTATO = "scartato"
  const val RIPRESA = "ripresa"
  const val PACCHETTI_RIPRESA = "pacchetti-ripresa"
  const val RISCONTRO = "riscontro"
  const val INVITO_GRUPPO = "invito-gruppo"

  /** I tipi dei gruppi che viaggiano in una `CDXB`. */
  val CDXB_TYPES: Set<String> = setOf(
    FILA, RISERVA, GroupRequests.ESCO, GroupRequests.CHIAVI_MEMBRO, GroupRequests.RINNOVA, GroupRequests.INGRESSO,
    INGRESSO_MIO, INGRESSO_ESITO, RIALLINEA, SCARTATO, RIPRESA, PACCHETTI_RIPRESA, RISCONTRO,
  )

  /** Un pacchetto rifatto per `pacchetti-ripresa`: l'atto [r], la posizione [i] in `pk[]` o `out[]`, e i suoi byte. */
  class Redo(val r: Long, val i: Int, val bytes: ByteArray)

  /** L'avviso dopo un atto: leggi la fila [f] fino a [r]. */
  fun fila(id: String, at: Long, group: String, f: String, r: Long): JsonObject = buildJsonObject {
    head(FILA, id, at); put("group", group); put("f", f); put("r", r)
  }

  /** La mia riserva numero [i] per l'amministratore che la riceve, dal seme dell'epoca [w] e della mia appartenenza [m]. */
  fun riserva(id: String, at: Long, group: String, m: String, w: Int, i: Long, token: ByteArray): JsonObject = buildJsonObject {
    head(RISERVA, id, at); put("group", group); put("m", m); put("w", w); put("i", i); put("token", PampaBase64.encode(token))
  }

  fun esco(id: String, at: Long, group: String, req: JsonObject): JsonObject = buildJsonObject {
    head(GroupRequests.ESCO, id, at); put("group", group); put("req", req)
  }

  /** Le mie chiavi nuove: la richiesta firmata ([GroupRequests.chiaviMembro]) e, accanto, il gettone nuovo. */
  fun chiaviMembro(id: String, at: Long, group: String, req: JsonObject, token: ByteArray): JsonObject = buildJsonObject {
    head(GroupRequests.CHIAVI_MEMBRO, id, at); put("group", group); put("req", req); put("token", PampaBase64.encode(token))
  }

  fun rinnova(id: String, at: Long, group: String, req: JsonObject, token: ByteArray): JsonObject = buildJsonObject {
    head(GroupRequests.RINNOVA, id, at); put("group", group); put("req", req); put("token", PampaBase64.encode(token))
  }

  /**
   * La richiesta d'ingresso. Da chi entra all'amministratore che l'ha invitato: la richiesta firmata, il gettone e il
   * gettone dell'invito ([invite]). Inoltrata da un amministratore agli altri: senza [invite], con la scheda di chi entra
   * ([joiner], che nella `CDXB` inoltrata non è la scheda di chi manda) e l'[inoltro].
   */
  fun ingresso(id: String, at: Long, group: String, req: JsonObject, token: ByteArray, invite: String? = null, joiner: PersonCard? = null, inoltro: JsonObject? = null): JsonObject = buildJsonObject {
    head(GroupRequests.INGRESSO, id, at); put("group", group); put("req", req); put("token", PampaBase64.encode(token))
    invite?.let { put("invite", it) }
    joiner?.let { putJsonObject("who") { put("card", it.raw); put("sig", it.sig) } }
    inoltro?.let { put("inoltro", it) }
  }

  /** A me stesso: ho chiesto di entrare con l'appartenenza [m], invitato dall'amministratore [admin] con la radice [adminRoot]. */
  fun ingressoMio(id: String, at: Long, group: String, m: String, admin: String, adminRoot: String): JsonObject = buildJsonObject {
    head(INGRESSO_MIO, id, at); put("group", group); put("m", m); put("admin", admin); put("root", adminRoot)
  }

  /** La conferma di chi ha firmato l'`inoltro`: l'atto [r] con l'impronta [print] è giusto ([ok]) per l'appartenenza [m]. */
  fun ingressoEsito(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray, m: String, ok: Boolean): JsonObject = buildJsonObject {
    head(INGRESSO_ESITO, id, at); put("group", group); put("f", f); put("r", r); put("h", PampaBase64.encode(print)); put("m", m); put("ok", ok)
  }

  /** Agli amministratori: il server non mi vede amministratore; il mio ultimo atto valido è [r]. */
  fun riallinea(id: String, at: Long, group: String, f: String, r: Long): JsonObject = buildJsonObject {
    head(RIALLINEA, id, at); put("group", group); put("f", f); put("r", r)
  }

  /** A chi scrive su un atto che io non conto: l'atto [r] con l'impronta [print]. */
  fun scartato(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray): JsonObject = buildJsonObject {
    head(SCARTATO, id, at); put("group", group); put("f", f); put("r", r); put("h", PampaBase64.encode(print))
  }

  /**
   * Torno dopo molto: rifatemi i pacchetti dall'atto [since]. Con la via (B) porta anche la base ([baseR], [basePrint]).
   * [replyToken] è il mio gettone di risposta ([GroupTokens.reply]), già registrato nella mia casella.
   */
  fun ripresa(id: String, at: Long, group: String, f: String, m: String, since: Long, replyToken: ByteArray, baseR: Long? = null, basePrint: ByteArray? = null): JsonObject = buildJsonObject {
    require((baseR == null) == (basePrint == null)) { "la base è r e impronta insieme" }
    head(RIPRESA, id, at); put("group", group); put("f", f); put("m", m); put("since", since)
    if (baseR != null && basePrint != null) putJsonObject("base") { put("r", baseR); put("h", PampaBase64.encode(basePrint)) }
    put("token", PampaBase64.encode(replyToken))
  }

  /** I miei pacchetti rifatti (solo degli atti in cui ero membro con [m]) e il mio `fuori` rifatto, se un atto mi ha tolto. */
  fun pacchettiRipresa(id: String, at: Long, group: String, f: String, m: String, pk: List<Redo>, out: List<Redo>): JsonObject = buildJsonObject {
    head(PACCHETTI_RIPRESA, id, at); put("group", group); put("f", f); put("m", m)
    putJsonArray("pk") { pk.forEach { add(redo(it)) } }
    putJsonArray("out") { out.forEach { add(redo(it)) } }
  }

  /**
   * La conferma leggera (§ 3.8 punto 17 bis): ho controllato da me l'atto [r] con l'impronta [print], e lo conto. Firmata
   * con la mia chiave di lavoro su `"pampa/v1/gruppo-riscontro|<gruppo>|<f>|<r>|<impronta>|<m>"`: `e` dice quale.
   */
  fun riscontro(id: String, at: Long, group: String, f: String, r: Long, print: ByteArray, m: String, work: WorkKeys): JsonObject = buildJsonObject {
    head(RISCONTRO, id, at); put("group", group); put("f", f); put("r", r); put("h", PampaBase64.encode(print)); put("m", m)
    put("e", work.epoch)
    put("s", PampaBase64.encode(work.sign.sign(riscontroInput(group, f, r, print, m))))
  }

  fun riscontroInput(group: String, f: String, r: Long, print: ByteArray, m: String): ByteArray =
    GroupLabels.utf8(GroupLabels.ACK, "group" to group, "f" to f, "r" to r, "h" to PampaBase64.encode(print), "m" to m)

  /** Il `riscontro` è firmato dalla chiave [signPub] per quell'atto e quell'appartenenza? */
  fun riscontroValid(o: JsonObject, signPub: ByteArray): Boolean = runCatching {
    Ed25519Key.verify(signPub, riscontroInput(o.id("group"), o.id("f"), o.long("r"), o.bytes("h", 32), o.id("m")), o.bytes("s", 64))
  }.getOrDefault(false)

  /**
   * L'invito in una conversazione a due (`PMX1`, § 2.3): il gruppo, il nome, il gettone dell'invito e la scheda firmata
   * di chi invita. Non è silenzioso. Non porta `f`: chi ha visto solo un invito non trova la fila.
   */
  fun invitoGruppo(id: String, at: Long, group: String, name: String, invite: String, admin: PersonCard): JsonObject = buildJsonObject {
    put("t", INVITO_GRUPPO); put("v", ChatTypes.VERSION); put("id", id); put("at", at)
    put("group", group); put("name", name); put("invite", invite)
    putJsonObject("admin") { put("card", admin.raw); put("sig", admin.sig) }
  }

  private fun redo(x: Redo): JsonObject = buildJsonObject { put("r", x.r); put("i", x.i); put("p", PampaBase64.encode(x.bytes)) }

  private fun JsonObjectBuilder.head(t: String, id: String, at: Long) {
    GroupJson.id(id)
    put("t", t)
    put("v", ChatTypes.VERSION)
    put("id", id)
    put("at", at)
    put("q", 1)
  }
}
