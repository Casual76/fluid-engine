package dev.antigravity.fluidengine.people.crypto

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * F10.16 · M-44 · I tipi dentro le buste della Chat (progetto del canale della Chat § 2.2–§ 2.3; contratto
 * `people.chat` in `Pampa-account\contract\v1\e2e.json`, S4). Il server non li vede: stanno nel contenuto cifrato.
 *
 * - **I campi comuni** di ogni contenuto nuovo: `t`, `v` (la versione dei tipi, oggi [VERSION]), `id` (il `mid`, 16 byte
 *   a caso, uguale in tutte le copie dello stesso messaggio), `at` (l'ora di chi scrive) e `q` (silenzioso).
 * - **Fissati al passo 1**, coi vettori: `messaggio`, `file` (la forma; la chiave del file è di M-25), `letta`, `copia`,
 *   `letta-mia`, `condivisione` e `risposta` con `v`. I nomi di [RESERVED] sono presi ma la forma è di M-26 e M-41:
 *   chi li riceve prima del tempo li tratta come sconosciuti.
 * - **I nomi nelle buste**: una persona è la sua casella (`a`, `to`), un gruppo il suo id. Mai `pid`, `cid` o il filo.
 *
 * I costruttori scrivono i campi sempre nello stesso ordine, quello dei vettori: così due Store fanno gli stessi byte.
 */
object ChatTypes {
  const val VERSION = 1

  const val MESSAGGIO = "messaggio"
  const val FILE = "file"
  const val LETTA = "letta"
  const val CONDIVISIONE = "condivisione"
  const val RISPOSTA = "risposta"
  const val COPIA = "copia"
  const val LETTA_MIA = "letta-mia"

  /** I tipi fissati al passo 1 che viaggiano in una PMX1 (in una conversazione o in un gruppo). */
  val PMX1_FIXED: Set<String> = setOf(MESSAGGIO, FILE, LETTA, CONDIVISIONE, RISPOSTA)

  /** I tipi fissati al passo 1 delle CDXB a me stesso (per gli altri miei dispositivi). */
  val SELF_FIXED: Set<String> = setOf(COPIA, LETTA_MIA)

  /**
   * Nomi presi nel contratto del server (`reserved.pmx1` di `e2e.json`): finché lo Store non li apre, chi li riceve li
   * tratta come sconosciuti. I quattro del sigillo hanno la forma fissata da M-41 ([SEAL_TYPES], F8.115): la ricezione
   * arriva col rito nello Store, e il contratto del server li toglie da qui quando prende i vettori del sigillo.
   */
  val RESERVED: Set<String> = setOf("invito-gruppo", "sigillo-proposta", "sigillo-ok", "sigillo-via", "sigillato")

  const val SIGILLO_PROPOSTA = "sigillo-proposta"
  const val SIGILLO_OK = "sigillo-ok"
  const val SIGILLO_VIA = "sigillo-via"
  const val SIGILLATO = "sigillato"

  /**
   * F8.115 · M-41 · I tipi del rito della parola e dei messaggi sigillati (§ 2.3, § 3.9), con la forma fissata dai
   * vettori (`chat-seal/vectors.json`). **Mai la parola**: la proposta porta nome, sale, profilo e la prova.
   */
  val SEAL_TYPES: Set<String> = setOf(SIGILLO_PROPOSTA, SIGILLO_OK, SIGILLO_VIA, SIGILLATO)

  /** `k` di un `sigillato`: `testo` (dentro un `messaggio`) o `file` (dentro un `file`). Serve al backup (§ 4.3). */
  const val SEALED_TEXT = "testo"
  const val SEALED_FILE = "file"
  val SEALED_KINDS: Set<String> = setOf(SEALED_TEXT, SEALED_FILE)

  /** I sigilli che Mail sa disegnare oggi (`seal.k`). In ricezione un nome nuovo non fa scartare il messaggio. */
  val SEALS: Set<String> = setOf("rune", "roccia", "quadro", "sorpresa")

  val FILE_KINDS: Set<String> = setOf("foto", "voce", "file")

  /** Il tetto di **ogni** busta chiusa di un invio, compresa la copia ai miei dispositivi: oltre, `too_large`. */
  const val ENVELOPE_MAX_BYTES = 60 * 1024
  const val TEXT_MAX_CHARS = 8000
  const val TEXT_MAX_BYTES = 16 * 1024
  const val READ_MAX = 100
  const val THUMB_MAX_BYTES = 12 * 1024
  const val WAVE_MAX_VALUES = 64
  const val WAVE_MAX = 255
  const val MID_BYTES = 16

  /** In `letta-mia`, l'autore che sono io. */
  const val ME = "me"

  /** Un `mid` nuovo: 16 byte da un generatore crittografico, in base64url. */
  fun newMid(): String = PampaBase64.encode(PampaCrypto.random(MID_BYTES))

  /** Il messaggio citato (`re`): il suo `mid` e la casella di chi l'ha scritto. Niente pezzi di testo. */
  data class Ref(val id: String, val a: String)

  /** Un messaggio letto (`letta-mia`): la casella dell'autore, o [ME], e il suo `mid`. */
  data class ReadRef(val a: String, val id: String)

  /** I campi di un `file` oltre ai comuni (§ 2.3). [key] e [sha] sono di 32 byte; [thumb] fino a [THUMB_MAX_BYTES]. */
  class FileFields(
    val k: String,
    val name: String,
    val mime: String,
    val size: Long,
    val f: String,
    val key: ByteArray,
    val sha: ByteArray,
    val exp: Long,
    val w: Int? = null,
    val h: Int? = null,
    val thumb: ByteArray? = null,
    val dur: Long? = null,
    val wave: List<Int>? = null,
    val text: String? = null,
    val re: Ref? = null,
    val seal: String? = null,
  )

  fun messaggio(id: String, at: Long, text: String, re: Ref? = null, seal: String? = null): JsonObject {
    requireText(text)
    return buildJsonObject {
      common(MESSAGGIO, id, at)
      put("text", text)
      re?.let { putRef(it) }
      seal?.let { putJsonObject("seal") { put("k", it) } }
    }
  }

  fun file(id: String, at: Long, x: FileFields): JsonObject {
    require(x.k in FILE_KINDS) { "tipo di file sconosciuto: ${x.k}" }
    require(x.key.size == 32 && x.sha.size == 32) { "chiave e impronta del file sono di 32 byte" }
    require(x.thumb == null || x.thumb.size <= THUMB_MAX_BYTES) { "anteprima oltre ${THUMB_MAX_BYTES} byte" }
    require(x.wave == null || (x.wave.size <= WAVE_MAX_VALUES && x.wave.all { it in 0..WAVE_MAX })) { "onda non valida" }
    x.text?.let(::requireText)
    return buildJsonObject {
      common(FILE, id, at)
      put("k", x.k)
      put("name", x.name)
      put("mime", x.mime)
      put("size", x.size)
      put("f", x.f)
      put("key", PampaBase64.encode(x.key))
      put("sha", PampaBase64.encode(x.sha))
      put("exp", x.exp)
      x.w?.let { put("w", it) }
      x.h?.let { put("h", it) }
      x.thumb?.let { put("thumb", PampaBase64.encode(it)) }
      x.dur?.let { put("dur", it) }
      x.wave?.let { w -> putJsonArray("wave") { w.forEach { add(JsonPrimitive(it)) } } }
      x.text?.let { put("text", it) }
      x.re?.let { putRef(it) }
      x.seal?.let { putJsonObject("seal") { put("k", it) } }
    }
  }

  /** Ho letto questi tuoi messaggi: silenziosa (`q: 1`), da 1 a [READ_MAX] `mid`. */
  fun letta(id: String, at: Long, ids: List<String>): JsonObject {
    require(ids.size in 1..READ_MAX && ids.all(::isMid)) { "da 1 a $READ_MAX mid" }
    return buildJsonObject {
      common(LETTA, id, at)
      put("q", 1)
      putJsonArray("ids") { ids.forEach { add(JsonPrimitive(it)) } }
    }
  }

  /** Una cosa condivisa da un'app: come prima di F7, con `v`. [id] è quello dell'app (12 byte), non un `mid`. */
  fun condivisione(id: String, app: String, kind: String, title: String, payload: String): JsonObject = buildJsonObject {
    put("t", CONDIVISIONE)
    put("v", VERSION)
    put("id", id)
    put("app", app)
    put("kind", kind)
    put("title", title)
    put("payload", payload)
  }

  fun risposta(item: String, app: String, text: String): JsonObject = buildJsonObject {
    put("t", RISPOSTA)
    put("v", VERSION)
    put("item", item)
    put("app", app)
    put("text", text)
  }

  /**
   * La copia di un messaggio che ho mandato, per gli altri miei dispositivi: [to] è la casella dell'altra persona o
   * l'id del gruppo (mai il filo), [m] lo stesso contenuto (nei gruppi l'involucro firmato), [id] e [at] i suoi.
   */
  fun copia(id: String, at: Long, to: String, m: JsonObject): JsonObject {
    require(isMid(id)) { "il mid è di $MID_BYTES byte" }
    return buildJsonObject {
      common(COPIA, id, at)
      put("to", to)
      put("m", m)
    }
  }

  /** Ho letto questi messaggi, per gli altri miei dispositivi: da 1 a [READ_MAX] coppie casella (o [ME]) e `mid`. */
  fun lettaMia(id: String, at: Long, to: String, refs: List<ReadRef>): JsonObject {
    require(refs.size in 1..READ_MAX && refs.all { isMid(it.id) }) { "da 1 a $READ_MAX riferimenti" }
    return buildJsonObject {
      common(LETTA_MIA, id, at)
      put("to", to)
      putJsonArray("refs") { refs.forEach { r -> add(buildJsonObject { put("a", r.a); put("id", r.id) }) } }
    }
  }

  // ── F8.115 · M-41 · I tipi del sigillo ──────────────────────────────────────────────────────────────────────────

  /** «Voglio sigillare questa conversazione»: nome [s], [salt], il profilo [kdf] e la prova [chk] di chi propone. */
  fun sigilloProposta(id: String, at: Long, s: String, salt: ByteArray, kdf: PampaSeals.SealKdf, chk: ByteArray): JsonObject {
    require(PampaSeals.isId(s) && salt.size == PampaSeals.SALT_BYTES && chk.size == 32) { "proposta non valida" }
    return buildJsonObject {
      common(SIGILLO_PROPOSTA, id, at)
      put("s", s)
      put("salt", PampaBase64.encode(salt))
      put("kdf", kdf.json())
      put("chk", PampaBase64.encode(chk))
    }
  }

  /** «Ho scritto la stessa parola»: silenziosa (`q: 1`), con la **mia** prova per lo stesso sigillo. */
  fun sigilloOk(id: String, at: Long, s: String, chk: ByteArray): JsonObject {
    require(PampaSeals.isId(s) && chk.size == 32) { "sì non valido" }
    return buildJsonObject {
      common(SIGILLO_OK, id, at)
      put("q", 1)
      put("s", s)
      put("chk", PampaBase64.encode(chk))
    }
  }

  /** «Annullo la proposta o tolgo il sigillo». */
  fun sigilloVia(id: String, at: Long, s: String): JsonObject {
    require(PampaSeals.isId(s)) { "nome del sigillo non valido" }
    return buildJsonObject {
      common(SIGILLO_VIA, id, at)
      put("s", s)
    }
  }

  /**
   * Un messaggio dentro una conversazione sigillata: [c] è il contenuto vero (un `messaggio` o un `file` con lo stesso
   * `id`) chiuso con la chiave del sigillo ([PampaSeals.closeContent]), legato a sigillo, autore e `mid`.
   */
  fun sigillato(id: String, at: Long, s: String, k: String, c: String): JsonObject {
    require(PampaSeals.isId(s) && k in SEALED_KINDS && c.isNotEmpty()) { "sigillato non valido" }
    return buildJsonObject {
      common(SIGILLATO, id, at)
      put("s", s)
      put("k", k)
      put("c", c)
    }
  }

  /** Il `k` che spetta al contenuto vero di un `sigillato`, o `null` se quel tipo non si sigilla. */
  fun sealedKindOf(inner: JsonObject): String? = when (typeOf(inner)) {
    MESSAGGIO -> SEALED_TEXT
    FILE -> SEALED_FILE
    else -> null
  }

  /** Il tipo di un contenuto (`t`), se c'è. */
  fun typeOf(content: JsonObject): String? = content.str("t")

  /** È una cosa silenziosa (`q: 1`)? Chi non conosce il tipo la butta senza dire niente. */
  fun isQuiet(content: JsonObject): Boolean = (content["q"] as? JsonPrimitive)?.intOrNull == 1

  /** Il `mid` di un contenuto, se è uno di 16 byte. */
  fun midOf(content: JsonObject): String? = content.str("id")?.takeIf(::isMid)

  fun isMid(s: String): Boolean = decodeOrNull(s)?.size == MID_BYTES

  /** Una casella o l'id di un gruppo: 16 byte in base64url. */
  fun isBoxOrGroup(s: String): Boolean = decodeOrNull(s)?.size == 16

  /**
   * Cosa non va in un contenuto di un tipo fissato al passo 1, o `null` se va bene. Un tipo che non è fissato (anche
   * riservato) non si controlla qui: è sconosciuto, e lo decide chi riceve (§ 2.2, regola 1). I campi in più si
   * ignorano (regola 2). `condivisione` e `risposta` restano quelle di prima: niente campi comuni obbligatori. I quattro
   * tipi del sigillo restano riservati, come prima: si controllano solo con [problem] e `seals` acceso.
   */
  fun problem(content: JsonObject): String? = problem(content, seals = false)

  /**
   * F8.115b · Come [problem]; con [seals] controlla anche la forma dei quattro tipi del sigillo ([SEAL_TYPES]). Lo fa
   * solo chi ha il rito acceso (`PeopleConfig.chatSeals`), e solo nelle chat a due, anche per le copie dei miei
   * dispositivi: per tutti gli altri quei nomi sono riservati e la busta resta sconosciuta, come prima di M-41.
   */
  fun problem(content: JsonObject, seals: Boolean): String? {
    val t = typeOf(content) ?: return "senza tipo"
    if (t == CONDIVISIONE || t == RISPOSTA) return null
    if (t !in PMX1_FIXED && t !in SELF_FIXED && (!seals || t !in SEAL_TYPES)) return null
    val v = (content["v"] as? JsonPrimitive)?.intOrNull
    if (v == null || v < 1) return "senza versione"
    if (midOf(content) == null) return "senza un mid di 16 byte"
    if (long(content, "at")?.takeIf { it >= 0 } == null) return "senza ora"
    return when (t) {
      MESSAGGIO -> textProblem(content.str("text") ?: return "senza testo") ?: refProblem(content) ?: sealProblem(content)
      FILE -> fileProblem(content)
      LETTA -> when {
        !isQuiet(content) -> "una spunta è silenziosa"
        !midList(content["ids"]) -> "spunte non valide"
        else -> null
      }
      COPIA -> when {
        content.str("to")?.let(::isBoxOrGroup) != true -> "copia senza destinatario"
        content["m"] !is JsonObject -> "copia senza contenuto"
        else -> null
      }
      LETTA_MIA -> {
        val refs = content["refs"] as? JsonArray
        when {
          content.str("to")?.let(::isBoxOrGroup) != true -> "lettura senza conversazione"
          refs == null || refs.size !in 1..READ_MAX -> "letture non valide"
          refs.any { r -> (r as? JsonObject)?.let { o -> o.str("id")?.let(::isMid) == true && o.str("a")?.let { it == ME || isBoxOrGroup(it) } == true } != true } -> "letture non valide"
          else -> null
        }
      }
      SIGILLO_PROPOSTA -> when {
        content.str("s")?.let(PampaSeals::isId) != true -> "proposta senza nome del sigillo"
        content.str("salt")?.let(::decodeOrNull)?.size != PampaSeals.SALT_BYTES -> "proposta con un sale non valido"
        // Il profilo si controlla **prima** di far partire Argon2id: uno che non è dei due si scarta qui.
        PampaSeals.SealKdf.parse(content["kdf"]) == null -> "proposta con un profilo non ammesso"
        content.str("chk")?.let(::decodeOrNull)?.size != 32 -> "proposta senza prova"
        else -> null
      }
      SIGILLO_OK -> when {
        !isQuiet(content) -> "il sì del sigillo è silenzioso"
        content.str("s")?.let(PampaSeals::isId) != true -> "sì senza nome del sigillo"
        content.str("chk")?.let(::decodeOrNull)?.size != 32 -> "sì senza prova"
        else -> null
      }
      SIGILLO_VIA -> if (content.str("s")?.let(PampaSeals::isId) == true) null else "via senza nome del sigillo"
      SIGILLATO -> when {
        content.str("s")?.let(PampaSeals::isId) != true -> "sigillato senza nome del sigillo"
        content.str("k") !in SEALED_KINDS -> "sigillato con un k sconosciuto"
        (content.str("c")?.let(::decodeOrNull)?.size ?: 0) < PampaCrypto.NONCE_BYTES + PampaCrypto.TAG_BYTES -> "sigillato senza forma chiusa"
        else -> null
      }
      else -> null
    }
  }

  /** Il testo sta nei due tetti (§ 2.3): [TEXT_MAX_CHARS] caratteri **e** [TEXT_MAX_BYTES] in UTF-8. */
  fun textProblem(text: String): String? = when {
    text.codePointCount(0, text.length) > TEXT_MAX_CHARS -> "testo oltre $TEXT_MAX_CHARS caratteri"
    text.toByteArray(Charsets.UTF_8).size > TEXT_MAX_BYTES -> "testo oltre $TEXT_MAX_BYTES byte"
    else -> null
  }

  /** Ogni busta chiusa di un invio, compresa la copia, sta sotto [ENVELOPE_MAX_BYTES]? Se no, [ChatTooLarge]. */
  fun checkWeight(sizes: Collection<Int>) {
    val worst = sizes.maxOrNull() ?: return
    if (worst > ENVELOPE_MAX_BYTES) throw ChatTooLarge(worst)
  }

  private fun requireText(text: String) {
    textProblem(text)?.let { throw IllegalArgumentException(it) }
  }

  private fun kotlinx.serialization.json.JsonObjectBuilder.common(t: String, id: String, at: Long) {
    require(isMid(id)) { "il mid è di $MID_BYTES byte" }
    put("t", t)
    put("v", VERSION)
    put("id", id)
    put("at", at)
  }

  private fun kotlinx.serialization.json.JsonObjectBuilder.putRef(r: Ref) {
    require(isMid(r.id) && isBoxOrGroup(r.a)) { "citazione non valida" }
    putJsonObject("re") { put("id", r.id); put("a", r.a) }
  }

  private fun refProblem(o: JsonObject): String? {
    val re = o["re"] ?: return null
    val r = re as? JsonObject ?: return "citazione non valida"
    return if (r.str("id")?.let(::isMid) == true && r.str("a")?.let(::isBoxOrGroup) == true) null else "citazione non valida"
  }

  private fun sealProblem(o: JsonObject): String? {
    val seal = o["seal"] ?: return null
    return if ((seal as? JsonObject)?.str("k")?.isNotEmpty() == true) null else "sigillo non valido"
  }

  private fun fileProblem(o: JsonObject): String? {
    if (o.str("k").isNullOrEmpty() || o.str("name") == null || o.str("mime") == null || o.str("f").isNullOrEmpty()) return "file incompleto"
    if (long(o, "size")?.takeIf { it >= 0 } == null || long(o, "exp") == null) return "file incompleto"
    if (o.str("key")?.let(::decodeOrNull)?.size != 32 || o.str("sha")?.let(::decodeOrNull)?.size != 32) return "file con chiave o impronta non valide"
    for (k in listOf("w", "h")) if (o[k] != null && (o[k] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } == null) return "file con misure non valide"
    o["thumb"]?.let { t -> if ((t as? JsonPrimitive)?.content?.let(::decodeOrNull)?.size?.takeIf { it <= THUMB_MAX_BYTES } == null) return "anteprima non valida" }
    o["dur"]?.let { if (long(o, "dur")?.takeIf { d -> d >= 0 } == null) return "durata non valida" }
    o["wave"]?.let { w ->
      val a = w as? JsonArray ?: return "onda non valida"
      if (a.size > WAVE_MAX_VALUES || a.any { (it as? JsonPrimitive)?.intOrNull?.takeIf { x -> x in 0..WAVE_MAX } == null }) return "onda non valida"
    }
    // F8.115b · Un campo facoltativo ha la sua forma: il testo di un file è un testo, non un oggetto da ricopiare.
    if (o["text"] != null && o.str("text") == null) return "testo del file non valido"
    o.str("text")?.let { textProblem(it)?.let { p -> return p } }
    return refProblem(o) ?: sealProblem(o)
  }

  private fun midList(e: JsonElement?): Boolean {
    val a = e as? JsonArray ?: return false
    return a.size in 1..READ_MAX && a.all { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(::isMid) == true }
  }

  private fun long(o: JsonObject, k: String): Long? = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

  private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun decodeOrNull(s: String): ByteArray? = runCatching { PampaBase64.decode(s) }.getOrNull()
}

/** Una busta dello stesso invio, copia compresa, supera [ChatTypes.ENVELOPE_MAX_BYTES]: non parte niente (`too_large`). */
class ChatTooLarge(val bytes: Int) : IllegalArgumentException("busta da $bytes byte, oltre ${ChatTypes.ENVELOPE_MAX_BYTES}")
