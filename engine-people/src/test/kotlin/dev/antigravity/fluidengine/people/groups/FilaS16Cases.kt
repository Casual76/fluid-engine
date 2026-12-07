package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F8.132 · Il generatore del file dei casi condivisi con S16 (`vettori/fila-s16.json`): sequenze intere richiesta →
 * risposta sulla fila dei gruppi, con le risposte **scritte a mano** caso per caso (non copiate dal server finto). Gli
 * id `f` e `f'` vengono da [GroupQueueIds], le impronte da [GroupActs.print]: conti del telefono, non del server.
 *
 * [FilaS16Test] confronta il file con quello che esce di qui, ne controlla lo SHA-256 e lo esegue sul server finto.
 */
internal object FilaS16 {
  const val PATH = "vettori/fila-s16.json"
  const val T0 = 1_764_000_000_000L
  const val STEP = 61_000L
  const val DAY = 86_400_000L
  const val FILA = "/v1/people/fila"
  const val ATTO = "/v1/people/fila/atto"
  const val LEGGI = "/v1/people/fila/leggi"

  val STATUS = mapOf(
    "bad_request" to 400, "not_admin" to 403, "protected" to 403, "not_found" to 404, "exists" to 409, "op_reused" to 409,
    "conflict" to 409, "gone" to 410, "deleted" to 410, "too_large" to 413, "rate_limited" to 429,
  )

  /** Le persone del server (`persone-server.json`): la casella e la scheda firmata. */
  class Who(val name: String, val mailbox: String, val card: String, val sig: String)

  val people: List<Who> by lazy {
    (TestResources.json("vettori/persone-server.json")["people"] as JsonArray).map { it.jsonObject }
      .map { Who(it.str("name").lowercase(), it.str("mailbox"), it.str("cardRaw"), it.str("cardSig")) }
  }

  private val A get() = people[0].mailbox
  private val M get() = people[1].mailbox

  /** Caselle senza account: solo testo in `a`. */
  private val OTHERS = listOf("bea", "carla", "dario", "elena", "franco", "gina", "ivo", "luca", "nina", "olga")
  private fun box(name: String) = PampaBase64.encode(PampaCrypto.sha256("casella|$name".toByteArray()).copyOf(16))
  private val B get() = box("bea")
  private val C get() = box("carla")

  /** I pezzi di un atto come stanno nel file: testo base64url, o `{"fill", "len"}` per i pezzi grandi. */
  class Act(val c: JsonElement, val tk: JsonElement, val pk: List<JsonElement>, val out: List<JsonElement>)

  private fun blob(label: String) = JsonPrimitive(PampaBase64.encode(label.toByteArray(Charsets.UTF_8)))
  private fun fill(b: Int, len: Int): JsonObject = buildJsonObject { put("fill", b); put("len", len) }
  private fun act(label: String, pk: Int = 0, out: Int = 0) =
    Act(blob("c-$label"), blob("tk-$label"), (1..pk).map { blob("pk-$label-$it") }, (1..out).map { blob("out-$label-$it") })

  /** `{"fill": b, "len": n}` diventa n byte uguali a b, in base64url; il resto resta com'è. */
  fun expand(e: JsonElement): JsonElement = when {
    e is JsonObject && e.keys == setOf("fill", "len") -> {
      val b = (e["fill"] as JsonPrimitive).intOrNull!!.toByte()
      JsonPrimitive(PampaBase64.encode(ByteArray((e["len"] as JsonPrimitive).intOrNull!!) { b }))
    }
    e is JsonObject -> JsonObject(e.mapValues { expand(it.value) })
    e is JsonArray -> JsonArray(e.map(::expand))
    else -> e
  }

  private fun raw(e: JsonElement): ByteArray = PampaBase64.decode((expand(e) as JsonPrimitive).content)
  private fun hashOf(e: JsonElement) = JsonPrimitive(PampaBase64.encode(PampaCrypto.sha256(raw(e))))

  // --- Id e corpi ----------------------------------------------------------------------------------------------------

  private fun id(label: String) = PampaBase64.encode(PampaCrypto.sha256(label.toByteArray()).copyOf(16))
  private fun secret(label: String) = PampaBase64.encode(PampaCrypto.sha256("x|$label".toByteArray()))

  private val createIds = LinkedHashMap<String, JsonObject>()
  private val moveIds = LinkedHashMap<String, JsonObject>()

  private fun created(n: String): String = GroupQueueIds.created(PampaBase64.decode(n)).also { f ->
    createIds.getOrPut(n) { buildJsonObject { put("n", n); put("f", f) } }
  }

  private fun moved(x: String, a: List<String>, pa: String?): String = GroupQueueIds.moved(PampaBase64.decode(x), a, pa).also { f ->
    moveIds.getOrPut("$x|$a|$pa") {
      buildJsonObject {
        put("x", x)
        putJsonArray("a") { a.forEach { add(JsonPrimitive(it)) } }
        pa?.let { put("pa", it) }
        put("byte", PampaBase64.encode(GroupQueueIds.moveBytes(PampaBase64.decode(x), a, pa)))
        put("f", f)
      }
    }
  }

  private fun JsonObjectBuilder.putBoxes(a: List<String>) = putJsonArray("a") { a.forEach { add(JsonPrimitive(it)) } }

  private fun JsonObjectBuilder.putAct(act: Act) {
    put("c", act.c)
    put("tk", act.tk)
    put("pk", JsonArray(act.pk))
    put("out", JsonArray(act.out))
  }

  private fun crea(op: String, n: String, a: List<String>, pa: String?, act: Act) = buildJsonObject {
    put("op", op); put("n", n); putBoxes(a); pa?.let { put("pa", it) }; putAct(act)
  }

  private fun sposta(op: String, x: String, a: List<String>, pa: String?, r: Long, act: Act) = buildJsonObject {
    put("op", op); put("x", x); putBoxes(a); pa?.let { put("pa", it) }; put("r", r); putAct(act)
  }

  private fun atto(f: String, expect: Long, op: String, a: List<String>, pa: String?, act: Act) = buildJsonObject {
    put("f", f); put("expect", expect); put("op", op); putBoxes(a); pa?.let { put("pa", it) }; putAct(act)
  }

  private fun leggi(f: String, since: Long) = buildJsonObject { put("f", f); put("since", since) }

  // --- Risposte ------------------------------------------------------------------------------------------------------

  private fun createdAs(f: String, r: Long) = buildJsonObject { put("f", f); put("r", r) }
  private fun written(r: Long) = buildJsonObject { put("r", r) }
  private fun err(code: String, last: Long? = null) = buildJsonObject { put("error", code); last?.let { put("last", it) } }

  private fun page(acts: List<Pair<Long, Act>>, last: Long, more: Boolean, closed: Boolean, admin: Boolean, prot: Boolean, dropped: Set<Long> = emptySet()) =
    buildJsonObject {
      putJsonArray("acts") {
        for ((r, a) in acts) addJsonObject {
          put("r", r)
          put("c", a.c)
          put("tk", a.tk)
          if (r in dropped) {
            putJsonArray("pkh") { a.pk.forEach { add(hashOf(it)) } }
            putJsonArray("outh") { a.out.forEach { add(hashOf(it)) } }
          } else {
            put("pk", JsonArray(a.pk))
            put("out", JsonArray(a.out))
          }
        }
      }
      put("last", last)
      put("more", more)
      put("closed", closed)
      putJsonObject("me") { put("admin", admin); put("protected", prot) }
    }

  // --- I casi --------------------------------------------------------------------------------------------------------

  class Case(val name: String, val about: String) {
    var at = T0 + STEP
    val steps = ArrayList<JsonObject>()

    /** Una chiamata di [who] e la risposta attesa; il passo dopo viene [STEP] più tardi. */
    fun call(who: String, route: String, body: JsonObject, response: JsonObject) {
      val status = (response["error"] as? JsonPrimitive)?.content?.let { STATUS.getValue(it) } ?: 200
      steps += buildJsonObject {
        put("chi", who); put("at", at); put("rotta", route); put("corpo", body); put("stato", status); put("risposta", response)
      }
      at += STEP
    }

    /** L'allarme del server all'ora [t]: le pulizie delle durate. */
    fun alarm(t: Long) {
      require(t >= at) { "il tempo non torna indietro" }
      at = t
      steps += buildJsonObject { put("allarme", true); put("at", t) }
      at += STEP
    }
  }

  private fun case1() = Case("crea, leggi e scrivi", "La fila nasce con il solo Alessio, amministratore e protetto; me dice a ognuno solo di sé; not_admin, conflict con l'ultimo r, not_found.").apply {
    val n = id("n-1"); val f = created(n)
    val a1 = act("1-1", pk = 1); val a2 = act("1-2", pk = 2); val a3 = act("1-3")
    call("alessio", FILA, crea(id("op-1-1"), n, listOf(A), A, a1), createdAs(f, 1))
    call("alessio", LEGGI, leggi(f, 0), page(listOf(1L to a1), 1, more = false, closed = false, admin = true, prot = true))
    call("marco", LEGGI, leggi(f, 0), page(listOf(1L to a1), 1, more = false, closed = false, admin = false, prot = false))
    call("marco", ATTO, atto(f, 1, id("op-1-2m"), listOf(A, M), A, a2), err("not_admin"))
    call("alessio", ATTO, atto(f, 1, id("op-1-2"), listOf(A, M), A, a2), written(2))
    call("marco", ATTO, atto(f, 1, id("op-1-3"), listOf(A, M), A, a3), err("conflict", 2))
    call("marco", ATTO, atto(f, 2, id("op-1-3b"), listOf(A, M), A, a3), written(3))
    call("marco", LEGGI, leggi(f, 1), page(listOf(2L to a2, 3L to a3), 3, more = false, closed = false, admin = true, prot = false))
    call("alessio", LEGGI, leggi(f, 3), page(emptyList(), 3, more = false, closed = false, admin = true, prot = true))
    val unknown = created(id("n-1-nessuna"))
    call("alessio", LEGGI, leggi(unknown, 0), err("not_found"))
    call("alessio", ATTO, atto(unknown, 1, id("op-1-4"), listOf(A), A, act("1-4")), err("not_found"))
  }

  private fun case2() = Case("op ripetuto", "Lo stesso op con lo stesso corpo ridà la risposta di allora, anche con expect vecchio; con un corpo diverso op_reused; l'op vale per fila e account; dopo 7 giorni non si ricorda più.").apply {
    val n = id("n-2"); val f = created(n)
    val body1 = crea(id("op-2-1"), n, listOf(A), A, act("2-1", pk = 1))
    call("alessio", FILA, body1, createdAs(f, 1))
    call("alessio", FILA, body1, createdAs(f, 1))
    call("alessio", FILA, crea(id("op-2-1"), n, listOf(A), A, act("2-1-altro", pk = 1)), err("op_reused"))
    call("alessio", FILA, crea(id("op-2-1b"), n, listOf(A), A, act("2-1", pk = 1)), err("exists"))
    val body2 = atto(f, 1, id("op-2-2"), listOf(A, M), A, act("2-2"))
    call("alessio", ATTO, body2, written(2))
    call("alessio", ATTO, body2, written(2))
    call("alessio", ATTO, atto(f, 1, id("op-2-2"), listOf(A, M), A, act("2-2-altro")), err("op_reused"))
    call("marco", ATTO, body2, err("conflict", 2))
    call("alessio", ATTO, atto(f, 2, id("op-2-3"), listOf(A, M), A, act("2-3")), written(3))
    alarm(at + 8 * DAY)
    call("alessio", ATTO, body2, err("conflict", 3))
    call("alessio", FILA, body1, err("exists"))
  }

  private fun case3() = Case("il protetto", "Solo il protetto si toglie da a o si cambia; un protetto nuovo sta in a; un protetto sparito non torna; uno stato vecchio riceve conflict prima di protected.").apply {
    val n = id("n-3"); val f = created(n)
    val x = act("3-x")
    call("alessio", FILA, crea(id("op-3-1"), n, listOf(A), A, act("3-1", pk = 1)), createdAs(f, 1))
    call("alessio", ATTO, atto(f, 1, id("op-3-2"), listOf(A, M), A, act("3-2")), written(2))
    call("marco", ATTO, atto(f, 2, id("op-3-x1"), listOf(M), A, x), err("protected"))
    call("marco", ATTO, atto(f, 2, id("op-3-x2"), listOf(A, M), M, x), err("protected"))
    call("marco", ATTO, atto(f, 2, id("op-3-x3"), listOf(A, M), null, x), err("protected"))
    call("marco", ATTO, atto(f, 2, id("op-3-x4"), emptyList(), null, x), err("protected"))
    call("marco", ATTO, atto(f, 1, id("op-3-x5"), listOf(M), A, x), err("conflict", 2))
    val a3 = act("3-3")
    call("marco", ATTO, atto(f, 2, id("op-3-3"), listOf(A, M, B), A, a3), written(3))
    call("alessio", ATTO, atto(f, 3, id("op-3-x6"), listOf(A, M, B), C, x), err("protected"))
    val a4 = act("3-4")
    call("alessio", ATTO, atto(f, 3, id("op-3-4"), listOf(A, M, B), M, a4), written(4))
    call("alessio", ATTO, atto(f, 4, id("op-3-x7"), listOf(A, M, B), A, x), err("protected"))
    call("marco", LEGGI, leggi(f, 3), page(listOf(4L to a4), 4, more = false, closed = false, admin = true, prot = true))
    call("alessio", LEGGI, leggi(f, 3), page(listOf(4L to a4), 4, more = false, closed = false, admin = true, prot = false))
    call("marco", ATTO, atto(f, 4, id("op-3-5"), listOf(A, M, B), null, act("3-5")), written(5))
    call("alessio", ATTO, atto(f, 5, id("op-3-x8"), listOf(A, M, B), A, x), err("protected"))
    call("marco", ATTO, atto(f, 5, id("op-3-x9"), listOf(A, M, B), M, x), err("protected"))
    val a6 = act("3-6")
    call("alessio", ATTO, atto(f, 5, id("op-3-6"), listOf(A, B), null, a6), written(6))
    call("marco", LEGGI, leggi(f, 5), page(listOf(6L to a6), 6, more = false, closed = false, admin = false, prot = false))
  }

  private fun case4() = Case("le regole di a", "bad_request per a vuota fuori dalla chiusura, più di 10 caselle, doppioni, pa fuori da a, chiusura con pa; in crea solo chi crea con pa uguale e out vuoto; in sposta chi sposta sta in a; la forma del corpo prima di tutto; exists prima delle regole di a.").apply {
    val n = id("n-4"); val f = created(n)
    val x = act("4-x")
    val ten = listOf(A, M) + OTHERS.take(8).map(::box)
    call("alessio", FILA, crea(id("op-4-1"), n, listOf(A), A, act("4-1", pk = 1)), createdAs(f, 1))
    call("alessio", ATTO, atto(f, 1, id("op-4-x1"), emptyList(), A, x), err("bad_request"))
    call("alessio", ATTO, atto(f, 1, id("op-4-x2"), ten + box("olga"), A, x), err("bad_request"))
    call("alessio", ATTO, atto(f, 1, id("op-4-x3"), listOf(A, M, A), A, x), err("bad_request"))
    call("alessio", ATTO, atto(f, 1, id("op-4-x4"), listOf(M), A, x), err("bad_request"))
    call("alessio", ATTO, atto(f, 1, id("op-4-2"), ten, A, act("4-2")), written(2))
    val n2 = id("n-4b"); val f2 = created(n2)
    call("alessio", FILA, crea(id("op-4-x5"), n2, listOf(A, M), A, x), err("bad_request"))
    call("alessio", FILA, crea(id("op-4-x6"), n2, listOf(M), M, x), err("bad_request"))
    call("alessio", FILA, crea(id("op-4-x7"), n2, listOf(A), null, x), err("bad_request"))
    call("alessio", FILA, crea(id("op-4-x8"), n2, listOf(A), A, act("4-x8", pk = 1, out = 1)), err("bad_request"))
    call("alessio", FILA, crea(id("op-4-x9"), n, listOf(A, M), A, x), err("exists"))
    call("marco", FILA, crea(id("op-4-3"), n2, listOf(M), M, act("4-3", pk = 1)), createdAs(f2, 1))
    val s = secret("4")
    call("alessio", FILA, sposta(id("op-4-x10"), s, listOf(M), M, 5, x), err("bad_request"))
    call("alessio", FILA, sposta(id("op-4-x11"), s, emptyList(), null, 5, x), err("bad_request"))
    call("alessio", FILA, sposta(id("op-4-x12"), s, listOf(A, M), B, 5, x), err("bad_request"))
    call("alessio", FILA, sposta(id("op-4-x13"), s, listOf(A, A), A, 5, x), err("bad_request"))
    val noC = JsonObject(atto(created(id("n-4-nessuna")), 1, id("op-4-x14"), listOf(A), A, x) - "c")
    call("alessio", ATTO, noC, err("bad_request"))
    val both = JsonObject(crea(id("op-4-x15"), id("n-4c"), listOf(A), A, x) + ("x" to JsonPrimitive(s)))
    call("alessio", FILA, both, err("bad_request"))
  }

  private fun case5() = Case("sposta", "f' dai byte dello spostamento (4.4), col primo atto e il suo r; un altro che sposta allo stesso f' riceve exists; lo stesso x senza pa dà un altro f'; il protetto sparito non torna neanche sulla fila nuova.").apply {
    val n = id("n-5"); val f = created(n)
    val a2 = act("5-2")
    call("alessio", FILA, crea(id("op-5-1"), n, listOf(A), A, act("5-1", pk = 1)), createdAs(f, 1))
    call("alessio", ATTO, atto(f, 1, id("op-5-2"), listOf(A, M), A, a2), written(2))
    val s = secret("5")
    val f1 = moved(s, listOf(A, M), A)
    val a3 = act("5-3", pk = 2)
    val bodyMove = sposta(id("op-5-3"), s, listOf(A, M), A, 3, a3)
    call("marco", FILA, bodyMove, createdAs(f1, 3))
    call("alessio", FILA, sposta(id("op-5-3a"), s, listOf(A, M), A, 3, act("5-3a", pk = 2)), err("exists"))
    call("marco", FILA, bodyMove, createdAs(f1, 3))
    call("marco", LEGGI, leggi(f1, 0), page(listOf(3L to a3), 3, more = false, closed = false, admin = true, prot = false))
    call("alessio", LEGGI, leggi(f1, 0), page(listOf(3L to a3), 3, more = false, closed = false, admin = true, prot = true))
    call("alessio", ATTO, atto(f1, 3, id("op-5-4"), listOf(A, M), A, act("5-4")), written(4))
    call("alessio", LEGGI, leggi(f, 1), page(listOf(2L to a2), 2, more = false, closed = false, admin = true, prot = true))
    val f2 = moved(s, listOf(A, M), null)
    call("marco", FILA, sposta(id("op-5-3b"), s, listOf(A, M), null, 3, act("5-3b", pk = 2)), createdAs(f2, 3))
    call("alessio", ATTO, atto(f2, 3, id("op-5-x1"), listOf(A, M), A, act("5-x1")), err("protected"))
    call("marco", ATTO, atto(f2, 3, id("op-5-4b"), listOf(M), null, act("5-4b", pk = 1, out = 1)), written(4))
  }

  private fun case6() = Case("chiusa, cancellata e il segno", "Solo il protetto chiude; una fila chiusa si legge con closed true e a chi scrive dà gone, salvo lo stesso op; 30 giorni dopo la chiusura è cancellata: deleted a chi legge, gone a chi scrive o la ricrea; dopo 13 mesi il segno scade e la fila non c'è più.").apply {
    val n = id("n-6"); val f = created(n)
    val a1 = act("6-1", pk = 1); val a2 = act("6-2"); val a3 = act("6-3")
    call("alessio", FILA, crea(id("op-6-1"), n, listOf(A), A, a1), createdAs(f, 1))
    call("alessio", ATTO, atto(f, 1, id("op-6-2"), listOf(A, M), A, a2), written(2))
    call("marco", ATTO, atto(f, 2, id("op-6-x1"), emptyList(), null, act("6-x1")), err("protected"))
    val closeBody = atto(f, 2, id("op-6-3"), emptyList(), null, a3)
    val closedAt = at
    call("alessio", ATTO, closeBody, written(3))
    call("alessio", LEGGI, leggi(f, 0), page(listOf(1L to a1, 2L to a2, 3L to a3), 3, more = false, closed = true, admin = false, prot = false))
    call("marco", ATTO, atto(f, 3, id("op-6-x2"), listOf(M), null, act("6-x2")), err("gone"))
    call("alessio", ATTO, closeBody, written(3))
    alarm(closedAt + 29 * DAY)
    call("marco", LEGGI, leggi(f, 2), page(listOf(3L to a3), 3, more = false, closed = true, admin = false, prot = false))
    alarm(closedAt + 31 * DAY)
    call("alessio", LEGGI, leggi(f, 0), err("deleted"))
    call("marco", LEGGI, leggi(f, 0), err("deleted"))
    call("alessio", ATTO, atto(f, 3, id("op-6-x3"), listOf(A), A, act("6-x3")), err("gone"))
    call("alessio", ATTO, closeBody, err("gone"))
    call("alessio", FILA, crea(id("op-6-x4"), n, listOf(A), A, act("6-x4", pk = 1)), err("gone"))
    alarm(closedAt + 390 * DAY)
    call("alessio", LEGGI, leggi(f, 0), err("deleted"))
    alarm(closedAt + 430 * DAY)
    call("alessio", LEGGI, leggi(f, 0), err("not_found"))
  }

  private fun case7() = Case("dodici mesi senza atti", "Una fila senza atti per 12 mesi è cancellata; un atto la tiene viva per altri 12 mesi.").apply {
    val n = id("n-7"); val f = created(n)
    val t1 = at
    val a1 = act("7-1", pk = 1)
    call("alessio", FILA, crea(id("op-7-1"), n, listOf(A), A, a1), createdAs(f, 1))
    alarm(t1 + 300 * DAY)
    call("alessio", LEGGI, leggi(f, 0), page(listOf(1L to a1), 1, more = false, closed = false, admin = true, prot = true))
    val t2 = at
    val a2 = act("7-2")
    call("alessio", ATTO, atto(f, 1, id("op-7-2"), listOf(A), A, a2), written(2))
    alarm(t1 + 370 * DAY)
    call("alessio", LEGGI, leggi(f, 1), page(listOf(2L to a2), 2, more = false, closed = false, admin = true, prot = true))
    alarm(t2 + 370 * DAY)
    call("alessio", LEGGI, leggi(f, 0), err("deleted"))
  }

  private fun case8() = Case("le pagine di leggi", "Al più 50 atti per pagina, e al più 1 MiB di byte degli atti (c, tk, pacchetti; almeno un atto per pagina); more dice se ce ne sono altri e si riprende con since uguale all'ultimo r della pagina; last è sempre l'ultimo r della fila.").apply {
    val n = id("n-8"); val f = created(n)
    val acts = ArrayList<Pair<Long, Act>>()
    act("8-1", pk = 1).let { call("alessio", FILA, crea(id("op-8-1"), n, listOf(A), A, it), createdAs(f, 1)); acts += 1L to it }
    act("8-2").let { call("alessio", ATTO, atto(f, 1, id("op-8-2"), listOf(A, M), A, it), written(2)); acts += 2L to it }
    for (r in 3L..53L) {
      val a = act("8-$r")
      call(if (r % 2 == 1L) "marco" else "alessio", ATTO, atto(f, r - 1, id("op-8-$r"), listOf(A, M), A, a), written(r))
      acts += r to a
    }
    call("marco", LEGGI, leggi(f, 0), page(acts.subList(0, 50), 53, more = true, closed = false, admin = true, prot = false))
    call("marco", LEGGI, leggi(f, 50), page(acts.subList(50, 53), 53, more = false, closed = false, admin = true, prot = false))

    val nb = id("n-8b"); val fb = created(nb)
    val big = ArrayList<Pair<Long, Act>>()
    act("8b-1", pk = 1).let { call("alessio", FILA, crea(id("op-8b-1"), nb, listOf(A), A, it), createdAs(fb, 1)); big += 1L to it }
    for (r in 2L..6L) {
      val a = Act(fill(r.toInt(), 250_000), blob("tk-8b-$r"), emptyList(), emptyList())
      call("alessio", ATTO, atto(fb, r - 1, id("op-8b-$r"), listOf(A), A, a), written(r))
      big += r to a
    }
    call("alessio", LEGGI, leggi(fb, 0), page(big.subList(0, 5), 6, more = true, closed = false, admin = true, prot = true))
    call("alessio", LEGGI, leggi(fb, 5), page(big.subList(5, 6), 6, more = false, closed = false, admin = true, prot = true))
  }

  private fun case9() = Case("pacchetti dopo 30 giorni", "Un cambio d'epoca è un atto con dei pacchetti; i pacchetti e i fuori di un'epoca superata da più di 30 giorni si buttano, tranne quelli degli ultimi 20 cambi; di quelli buttati restano le impronte, in pkh e outh.").apply {
    val n = id("n-9"); val f = created(n)
    val acts = ArrayList<Pair<Long, Act>>()
    act("9-1", pk = 1).let { call("alessio", FILA, crea(id("op-9-1"), n, listOf(A), A, it), createdAs(f, 1)); acts += 1L to it }
    act("9-2", pk = 2, out = 1).let { call("alessio", ATTO, atto(f, 1, id("op-9-2"), listOf(A, M), A, it), written(2)); acts += 2L to it }
    var lastChange = 0L
    for (r in 3L..22L) {
      val a = act("9-$r", pk = 2)
      lastChange = at
      call("alessio", ATTO, atto(f, r - 1, id("op-9-$r"), listOf(A, M), A, a), written(r))
      acts += r to a
    }
    act("9-23").let { call("alessio", ATTO, atto(f, 22, id("op-9-23"), listOf(A, M), A, it), written(23)); acts += 23L to it }
    alarm(lastChange + 29 * DAY)
    call("alessio", LEGGI, leggi(f, 0), page(acts, 23, more = false, closed = false, admin = true, prot = true))
    alarm(lastChange + 31 * DAY)
    call("alessio", LEGGI, leggi(f, 0), page(acts, 23, more = false, closed = false, admin = true, prot = true, dropped = setOf(1L, 2L)))
    call("marco", LEGGI, leggi(f, 1), page(acts.subList(1, 23), 23, more = false, closed = false, admin = true, prot = false, dropped = setOf(2L)))
  }

  private fun case10() = Case("l'ordine dei controlli", "La forma e la misura del corpo prima di tutto; not_found prima di not_admin; not_admin prima di conflict; lo stesso op prima di not_admin; protected prima delle regole di a.").apply {
    val n = id("n-10"); val f = created(n)
    val x = act("10-x")
    val unknown = created(id("n-10-nessuna"))
    call("alessio", FILA, crea(id("op-10-1"), n, listOf(A), A, act("10-1", pk = 1)), createdAs(f, 1))
    call("marco", ATTO, atto(f, 7, id("op-10-x1"), listOf(A, M), A, x), err("not_admin"))
    call("marco", ATTO, atto(unknown, 1, id("op-10-x2"), listOf(M), M, x), err("not_found"))
    call("alessio", ATTO, atto(f, 1, id("op-10-2"), listOf(A, M), A, act("10-2")), written(2))
    call("marco", ATTO, atto(f, 2, id("op-10-x3"), listOf(A, M, M), M, x), err("protected"))
    call("alessio", ATTO, atto(f, 2, id("op-10-x4"), listOf(A, M, M), A, x), err("bad_request"))
    val huge = Act(fill(9, 262_200), blob("tk-10-x5"), emptyList(), emptyList())
    call("alessio", ATTO, atto(f, 2, id("op-10-x5"), listOf(A, M), A, huge), err("too_large"))
    call("alessio", ATTO, atto(f, 1, id("op-10-x6"), listOf(A, M), A, huge), err("too_large"))
    val bodyM = atto(f, 2, id("op-10-3"), listOf(A, M), A, act("10-3"))
    call("marco", ATTO, bodyM, written(3))
    call("alessio", ATTO, atto(f, 3, id("op-10-4"), listOf(A), A, act("10-4")), written(4))
    call("marco", ATTO, bodyM, written(3))
    call("marco", ATTO, atto(f, 4, id("op-10-x7"), listOf(A, M), A, x), err("not_admin"))
  }

  val cases: List<Case> by lazy { listOf(case1(), case2(), case3(), case4(), case5(), case6(), case7(), case8(), case9(), case10()) }

  /** Atti di esempio con la loro impronta (4.8), rifatta anche dalle sole impronte dei pacchetti. */
  private val prints: List<JsonObject> by lazy {
    listOf(1L to act("9-1", pk = 1), 2L to act("9-2", pk = 2, out = 1), 23L to act("9-23")).map { (r, a) ->
      val print = GroupActs.print(r, PampaCrypto.sha256(raw(a.c)), PampaCrypto.sha256(raw(a.tk)), a.pk.map { PampaCrypto.sha256(raw(it)) }, a.out.map { PampaCrypto.sha256(raw(it)) })
      buildJsonObject {
        put("r", r); put("c", a.c); put("tk", a.tk); put("pk", JsonArray(a.pk)); put("out", JsonArray(a.out))
        putJsonArray("pkh") { a.pk.forEach { add(hashOf(it)) } }
        putJsonArray("outh") { a.out.forEach { add(hashOf(it)) } }
        put("impronta", PampaBase64.encode(print))
      }
    }
  }

  private val README = listOf(
    "F8.132 · S16 · I casi della fila dei gruppi (§ 3.8 punto 21 di progetto-canale-chat.md), fatti dall'engine (FilaS16Cases.kt) e da copiare tali e quali nelle prove di S16.1, che controllano lo stesso SHA-256 (sui byte del file con gli a capo LF).",
    "Ogni caso parte da un server vuoto all'ora 'inizio': ogni persona di 'persone' ha un account e pubblica la sua scheda (PUT /v1/people/card con card e sig). Le caselle di 'caselle' non hanno account: sono solo testo in 'a'.",
    "Ogni passo: 'chi' chiama POST 'rotta' col 'corpo' quando l'ora del server è 'at' (ms). La risposta ha lo 'stato' HTTP; con 200 il JSON è uguale a 'risposta'; con un errore ogni campo di 'risposta' (error, last) è uguale, e gli altri campi (message, reason, retryAfter) non contano.",
    "Un passo {\"allarme\": true, \"at\": t} è l'allarme del server a quell'ora: butta i pacchetti vecchi tenendo le impronte, cancella le file chiuse da 30 giorni o ferme da 12 mesi lasciando il segno, toglie i segni scaduti e gli op di più di 7 giorni. Leggere non scrive niente.",
    "Al posto di una stringa base64url può esserci {\"fill\": b, \"len\": n}: n byte tutti uguali a b. Va espanso nei corpi e nelle risposte prima di mandare e di confrontare.",
    "I passi sono a 61 secondi l'uno dall'altro e nessun caso tocca i tetti (200 atti al giorno per gruppo, 50 per account e gruppo, 10 al minuto per account): i tetti si provano nell'engine. Le durate di 12 e 13 mesi si guardano solo lontano dal bordo (300 e 370 giorni, 390 e 430 giorni).",
    "'ids' ha gli id calcolati: f di una fila nuova da n, e f' di uno spostamento dai suoi byte (punto 4.4, 'byte' in base64url). 'impronte' ha l'impronta di alcuni atti (punto 4.8), uguale coi pacchetti o con le sole impronte (pkh, outh).",
  )

  /** Il file intero: fuori pretty, ogni passo su una riga. */
  fun text(): String {
    val all = cases
    val sb = StringBuilder()
    sb.append("{\n  \"_readme\": [\n")
    sb.append(README.joinToString(",\n") { "    " + JsonPrimitive(it) }).append("\n  ],\n")
    sb.append("  \"v\": 1,\n  \"inizio\": $T0,\n")
    val rules = buildJsonObject {
      put("paginaAtti", 50); put("paginaByte", 1_048_576); put("attoByte", 262_144); put("atti", 500); put("amministratori", 10)
      put("opGiorni", 7); put("pacchettiGiorni", 30); put("cambiTenuti", 20); put("chiusaGiorni", 30)
      put("tettoGruppoGiorno", 200); put("tettoAccountGruppoGiorno", 50); put("tettoAccountMinuto", 10)
    }
    sb.append("  \"regole\": ").append(rules).append(",\n")
    sb.append("  \"stati\": ").append(JsonObject(STATUS.mapValues { JsonPrimitive(it.value) })).append(",\n")
    sb.append("  \"persone\": [\n")
    sb.append(people.joinToString(",\n") { p -> "    " + buildJsonObject { put("nome", p.name); put("casella", p.mailbox); put("card", p.card); put("sig", p.sig) } })
    sb.append("\n  ],\n")
    sb.append("  \"caselle\": ").append(buildJsonObject { OTHERS.forEach { put(it, box(it)) } }).append(",\n")
    sb.append("  \"ids\": {\n    \"crea\": [\n").append(createIds.values.joinToString(",\n") { "      $it" }).append("\n    ],\n")
    sb.append("    \"sposta\": [\n").append(moveIds.values.joinToString(",\n") { "      $it" }).append("\n    ]\n  },\n")
    sb.append("  \"impronte\": [\n").append(prints.joinToString(",\n") { "    $it" }).append("\n  ],\n")
    sb.append("  \"casi\": [\n")
    sb.append(all.joinToString(",\n") { c ->
      "    {\n      \"nome\": ${JsonPrimitive(c.name)},\n      \"spiega\": ${JsonPrimitive(c.about)},\n      \"passi\": [\n" +
        c.steps.joinToString(",\n") { "        $it" } + "\n      ]\n    }"
    })
    sb.append("\n  ]\n}\n")
    return sb.toString()
  }
}
