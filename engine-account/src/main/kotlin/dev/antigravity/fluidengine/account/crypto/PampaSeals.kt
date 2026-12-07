package dev.antigravity.fluidengine.account.crypto

import java.text.Normalizer
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * F8.115 · M-41 · Le formule dei sigilli della Chat (progetto del canale della Chat di Pampa Mail, § 3.9): la parola
 * ripulita, Argon2id coi **due profili soli**, la chiave del sigillo dalle **caselle** delle due persone, la prova `chk`,
 * la gemma, la forma chiusa di un `sigillato`, il descrittore `sd` e il seme per disegnare i sigilli.
 *
 * Sono conti puri, condivisi fra lo Store e le prove (come [PampaChatIds]). **Pampa Mail non li usa**: non ha la parola
 * (la passa allo Store e la dimentica), né le chiavi. I vettori sono stati fatti con un programma indipendente (Node,
 * OpenSSL): `chat-seal/vectors.json` delle prove.
 *
 * - `K = Argon2id(parola ripulita, sale)`, profilo [SealKdf];
 * - chiave del sigillo `= HKDF(K, "pampa/v1/sigillo|<s>|<casella 1>|<casella 2>")`, caselle in ordine. **Non dipende
 *   dalla chiave della conversazione**: dopo un rinnovo, o dopo essersi tolti e riaggiunti, i messaggi sigillati vecchi
 *   si riaprono ancora con la parola giusta;
 * - `chk = HMAC(chiave del sigillo, "pampa/v1/sigillo-prova|<s>|<casella di chi la manda>")`.
 */
object PampaSeals {
  /** La parola ripulita ha almeno 3 caratteri (come nell'alpha). */
  const val WORD_MIN = 3
  /** Il nome del sigillo (`s`), il sale e le caselle: 16 byte in base64url. */
  const val ID_BYTES = 16
  const val SALT_BYTES = 16
  const val GEM_BYTES = 8
  /** `seal.n` dei contenuti di gruppo (§ 3.8 punto 14; il campo lo fissa M-26). */
  const val SEAL_N_BYTES = 8

  const val LABEL_KEY = "pampa/v1/sigillo"
  const val LABEL_PROOF = "pampa/v1/sigillo-prova"
  const val LABEL_GEM = "pampa/v1/sigillo-gemma"
  const val LABEL_CONTENT = "pampa/v1/sigillato"
  const val LABEL_DESCRIPTOR = "pampa/v1/sigillo-sd"
  const val LABEL_SEED = "pampa/v1/sigillo-seme"
  const val LABEL_SEED_N = "pampa/v1/sigillo-seme-n"
  const val LABEL_SEED_GROUP = "pampa/v1/sigillo-seme-gruppo"

  /** La versione della forma chiusa del descrittore (il primo byte di `sd`). */
  private const val DESCRIPTOR_VERSION: Byte = 1

  // ── La parola ──────────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * La parola come la sente lo Store, non come è stata battuta (alpha, `ChatSecret.normalize`): senza accenti, in
   * minuscolo, solo lettere e cifre separate da spazi singoli. «Nuvola, ARANCIONE!» e «nuvola arancione» sono la stessa.
   */
  fun cleanWord(word: String): String {
    val stripped = Normalizer.normalize(word, Normalizer.Form.NFD).replace(COMBINING_MARKS, "").lowercase()
    val out = StringBuilder(stripped.length)
    for (ch in stripped) {
      if (ch.isLetterOrDigit()) out.append(ch) else if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
    }
    return out.toString().trim()
  }

  /** La parola basta per un sigillo (almeno [WORD_MIN] caratteri, ripulita)? */
  fun isWordAcceptable(word: String): Boolean = cleanWord(word).length >= WORD_MIN

  private val COMBINING_MARKS = Regex("\\p{Mn}+")

  // ── Argon2id ───────────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * I **due profili soli** di Argon2id (§ 3.9): 64 o 32 MiB, 3 passate, parallelismo 2, versione 0x13, 32 byte. Una
   * proposta con un altro profilo si scarta **prima** di partire ([parse]): una con 4 GiB farebbe cadere lo Store.
   */
  enum class SealKdf(val memoryKiB: Int) {
    /** Il profilo di serie. */
    STRONG(64 * 1024),
    /** Per i telefoni deboli (come la variante dell'alpha). */
    LIGHT(32 * 1024);

    val iterations: Int get() = ITERATIONS
    val parallelism: Int get() = PARALLELISM

    /** I byte che servono ad Argon2id con questo profilo (un blocco da 1 KiB per KiB). */
    val memoryBytes: Long get() = memoryKiB.toLong() * 1024

    /** La forma di `kdf` nelle buste e nel descrittore: `{"alg":"argon2id","v":19,"m":…,"t":3,"p":2}`. */
    fun json(): JsonObject = buildJsonObject {
      put("alg", ALG)
      put("v", VERSION)
      put("m", memoryKiB)
      put("t", ITERATIONS)
      put("p", PARALLELISM)
    }

    companion object {
      const val ALG = "argon2id"
      const val VERSION = 0x13
      const val ITERATIONS = 3
      const val PARALLELISM = 2
      private val KEYS = setOf("alg", "v", "m", "t", "p")

      /**
       * Il profilo di un `kdf` ricevuto, oppure `null`. Vale **solo** uno dei due oggetti, al campo: un campo in più
       * (anche uno che oggi non c'è) si scarta, perché cambierebbe la derivazione.
       */
      fun parse(e: JsonElement?): SealKdf? {
        val o = e as? JsonObject ?: return null
        if (o.keys != KEYS) return null
        if ((o["alg"] as? JsonPrimitive)?.takeIf { it.isString }?.content != ALG) return null
        fun int(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
        if (int("v") != VERSION || int("t") != ITERATIONS || int("p") != PARALLELISM) return null
        return entries.firstOrNull { it.memoryKiB == int("m") }
      }
    }
  }

  /**
   * Argon2id della parola ripulita (in UTF-8) col [salt] e il profilo [kdf]: `K`, 32 byte. Costa memoria e tempo
   * (misure nel rapporto di F8.115): lo Store lo chiama solo da [SealDerivations], una derivazione alla volta.
   */
  fun stretch(word: String, salt: ByteArray, kdf: SealKdf): ByteArray {
    val clean = cleanWord(word)
    require(clean.length >= WORD_MIN) { "parola troppo corta" }
    require(salt.size == SALT_BYTES) { "il sale è di $SALT_BYTES byte" }
    val bytes = clean.toByteArray(Charsets.UTF_8)
    return try {
      argon2id(bytes, salt, kdf.memoryKiB, kdf.iterations, kdf.parallelism)
    } finally {
      bytes.fill(0)
    }
  }

  /** Argon2id (RFC 9106) con Bouncy Castle; [secret] e [ad] servono solo ai vettori dell'RFC. */
  fun argon2id(password: ByteArray, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int, secret: ByteArray? = null, ad: ByteArray? = null): ByteArray {
    val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
      .withVersion(Argon2Parameters.ARGON2_VERSION_13)
      .withSalt(salt)
      .withMemoryAsKB(memoryKiB)
      .withIterations(iterations)
      .withParallelism(parallelism)
      .apply { secret?.let { withSecret(it) } }
      .apply { ad?.let { withAdditional(it) } }
      .build()
    val generator = Argon2BytesGenerator()
    generator.init(params)
    return ByteArray(PampaCrypto.KEY_BYTES).also { generator.generateBytes(password, it, 0, it.size) }
  }

  // ── La chiave del sigillo, la prova, la gemma ──────────────────────────────────────────────────────────────────

  /** Le due caselle in ordine (testo base64url, confronto carattere per carattere): uguale sui due telefoni. */
  fun orderedBoxes(a: String, b: String): List<String> {
    requireId(a, "casella")
    requireId(b, "casella")
    require(a != b) { "un sigillo è fra due persone diverse" }
    return if (a < b) listOf(a, b) else listOf(b, a)
  }

  /** La chiave del sigillo [s] fra le caselle [boxA] e [boxB] (in qualunque ordine), da `K`. */
  fun sealKey(k: ByteArray, s: String, boxA: String, boxB: String): ByteArray {
    require(k.size == PampaCrypto.KEY_BYTES) { "K è di 32 byte" }
    requireId(s, "nome del sigillo")
    val (a1, a2) = orderedBoxes(boxA, boxB)
    return PampaCrypto.hkdf(k, info = "$LABEL_KEY|$s|$a1|$a2")
  }

  /** La prova `chk` della chiave, mandata da [box]: chi la riceve rifà il conto e confronta ([matches]). */
  fun proof(sealKey: ByteArray, s: String, box: String): ByteArray {
    requireKey(sealKey)
    requireId(s, "nome del sigillo")
    requireId(box, "casella")
    return PampaCrypto.hmacSha256(sealKey, "$LABEL_PROOF|$s|$box".toByteArray(Charsets.UTF_8))
  }

  /** `match`: la prova [chk] che dice di venire da [box] torna con questa chiave? A tempo costante. */
  fun matches(sealKey: ByteArray, s: String, box: String, chk: ByteArray): Boolean =
    PampaCrypto.equal(proof(sealKey, s, box), chk)

  /** Il seme della gemma (`gem`): 8 byte in base64url, uguale sui due telefoni con la stessa parola. */
  fun gem(sealKey: ByteArray, s: String): String {
    requireKey(sealKey)
    requireId(s, "nome del sigillo")
    return PampaBase64.encode(PampaCrypto.hkdf(sealKey, info = "$LABEL_GEM|$s", length = GEM_BYTES))
  }

  // ── Il contenuto chiuso di un sigillato (c) ────────────────────────────────────────────────────────────────────

  /**
   * La forma chiusa `c` di un `sigillato`: `nonce(12) ‖ AES-256-GCM(chiave del sigillo, contenuto vero)`, in
   * base64url, **legata a sigillo, autore e `mid`** (dati associati `pampa/v1/sigillato|<s>|<casella autore>|<mid>`):
   * spostata su un altro messaggio, a un altro autore o in un altro sigillo non si apre.
   */
  fun closeContent(sealKey: ByteArray, s: String, author: String, mid: String, inner: ByteArray, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): String {
    requireKey(sealKey)
    val sealed = PampaCrypto.aesGcmSeal(sealKey, nonce, inner, contentAad(s, author, mid))
    return PampaBase64.encode(nonce + sealed)
  }

  /** Apre ciò che ha chiuso [closeContent]; [PampaCryptoException] se non è di questo sigillo, autore e `mid`. */
  fun openContent(sealKey: ByteArray, s: String, author: String, mid: String, c: String): ByteArray {
    requireKey(sealKey)
    val bytes = decodeOrThrow(c)
    if (bytes.size < PampaCrypto.NONCE_BYTES + PampaCrypto.TAG_BYTES) throw PampaCryptoException("forma chiusa troppo corta")
    val nonce = bytes.copyOfRange(0, PampaCrypto.NONCE_BYTES)
    return PampaCrypto.aesGcmOpen(sealKey, nonce, bytes.copyOfRange(PampaCrypto.NONCE_BYTES, bytes.size), contentAad(s, author, mid))
  }

  private fun contentAad(s: String, author: String, mid: String): ByteArray {
    requireId(s, "nome del sigillo")
    requireId(author, "casella dell'autore")
    requireId(mid, "mid")
    return "$LABEL_CONTENT|$s|$author|$mid".toByteArray(Charsets.UTF_8)
  }

  // ── Il descrittore (sd) ────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Ciò che serve per ricavare la chiave su un telefono che non c'era quando il sigillo è nato (§ 3.9, S-V2-B5): il
   * nome, il sale, il profilo, le due caselle in ordine e le prove `chk` che si conoscono (almeno quella di chi ha
   * proposto). Mail lo tiene **chiuso** ([closeDescriptor]): per lei è opaco, e non lo può falsificare.
   */
  class SealDescriptor(
    val s: String,
    val salt: ByteArray,
    val kdf: SealKdf,
    boxes: List<String>,
    proofs: Map<String, ByteArray>,
    /**
     * F8.115b · Lo stato del rito quando è nato questo descrittore ([STATE_PROPOSED], [STATE_ACTIVE], [STATE_ENDED],
     * [STATE_REMOVED]), o `null`. Serve al ripristino: un telefono nuovo prende lo stato da qui, **mai** dal numero delle
     * prove. Da F8.115c dice un fatto: `active` (accettato) e `removed` (tolto) valgono per sempre, gli altri portano
     * solo i dati della proposta.
     */
    val state: String? = null,
    /** F8.115b · La casella di chi ha fatto la proposta, o `null`. */
    val by: String? = null,
    /** F8.115b · Quando è nata la proposta (l'`at` della busta): la scadenza dei 7 giorni parte da qui. */
    val born: Long? = null,
    /** F8.115b · Il `pid` dell'altra persona, per aprire i suoi messaggi anche senza il contatto in rubrica. */
    val peerPid: String? = null,
  ) {
    init {
      require(boxes.size == 2) { "due caselle" }
    }

    val boxes: List<String> = orderedBoxes(boxes[0], boxes[1])
    val proofs: Map<String, ByteArray> = this.boxes.mapNotNull { a -> proofs[a]?.let { a to it.copyOf() } }.toMap()

    init {
      requireId(s, "nome del sigillo")
      require(salt.size == SALT_BYTES) { "il sale è di $SALT_BYTES byte" }
      require(this.proofs.isNotEmpty() && proofs.keys.all { it in this.boxes }) { "almeno una prova, di una delle due caselle" }
      require(this.proofs.values.all { it.size == 32 }) { "una prova è di 32 byte" }
      require(state == null || state in STATES) { "stato del rito sconosciuto" }
      require(by == null || by in this.boxes) { "chi propone è una delle due caselle" }
      require(born == null || born >= 0) { "nascita della proposta non valida" }
      require(peerPid == null || isId(peerPid)) { "pid non valido" }
    }

    /** Lo stesso descrittore con la prova di [box] in più (quando arriva `sigillo-ok`). */
    fun withProof(box: String, chk: ByteArray) = SealDescriptor(s, salt, kdf, boxes, proofs + (box to chk), state, by, born, peerPid)

    fun json(): JsonObject = buildJsonObject {
      put("v", 1)
      put("s", s)
      put("salt", PampaBase64.encode(salt))
      put("kdf", kdf.json())
      putJsonArray("a") { boxes.forEach { add(JsonPrimitive(it)) } }
      putJsonArray("chk") {
        for (a in boxes) proofs[a]?.let { add(buildJsonObject { put("a", a); put("chk", PampaBase64.encode(it)) }) }
      }
      state?.let { put("st", it) }
      by?.let { put("by", it) }
      born?.let { put("at", it) }
      peerPid?.let { put("pid", it) }
    }

    companion object {
      /** Il rito è a metà: la proposta aspetta la parola dell'altro. */
      const val STATE_PROPOSED = "proposed"
      /** Il sigillo è attivo: i messaggi partono chiusi. */
      const val STATE_ACTIVE = "active"
      /** Il sigillo è finito (annullato, sostituito, scaduto o tolto): la chiave serve solo ai messaggi vecchi. */
      const val STATE_ENDED = "ended"
      /** F8.115c · Il sigillo è stato tolto con un via: un fatto vero per sempre, che un ripristino non riapre. */
      const val STATE_REMOVED = "removed"
      private val STATES = setOf(STATE_PROPOSED, STATE_ACTIVE, STATE_ENDED, STATE_REMOVED)

      /** Il descrittore da un JSON già aperto; `null` se la forma non torna o il profilo non è uno dei due. */
      fun parse(o: JsonObject): SealDescriptor? = runCatching {
        fun str(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { it.isString }?.content
        if ((o["v"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull != 1) return null
        val kdf = SealKdf.parse(o["kdf"]) ?: return null
        val boxes = (o["a"] as? JsonArray)?.map { str(it)!! } ?: return null
        if (boxes.size != 2) return null
        val proofs = (o["chk"] as JsonArray).associate { e ->
          val p = e as JsonObject
          str(p["a"])!! to PampaBase64.decode(str(p["chk"])!!)
        }
        fun long(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
        if (o["st"] != null && str(o["st"]) == null) return null
        if (o["by"] != null && str(o["by"]) == null) return null
        if (o["at"] != null && long(o["at"]) == null) return null
        if (o["pid"] != null && str(o["pid"]) == null) return null
        SealDescriptor(str(o["s"])!!, PampaBase64.decode(str(o["salt"])!!), kdf, boxes, proofs, str(o["st"]), str(o["by"]), long(o["at"]), str(o["pid"]))
      }.getOrNull()
    }
  }

  /** La chiave dei descrittori, dal segreto degli id (M-46, etichetta [PampaChatIds.SEAL_DESCRIPTOR]). */
  fun descriptorKey(chatIdSecret: ByteArray): ByteArray = PampaChatIds.serviceKey(chatIdSecret, PampaChatIds.SEAL_DESCRIPTOR)

  /**
   * Il descrittore chiuso per Mail: `1 ‖ nonce(12) ‖ AES-256-GCM(chiave dei descrittori, JSON)`, in base64url, legato
   * al sigillo e alla conversazione (`pampa/v1/sigillo-sd|<s>|<cid>`). Lo aprono tutti i dispositivi della stessa
   * persona, anche dopo un ripristino, perché il segreto degli id torna con la radice.
   */
  fun closeDescriptor(descriptorKey: ByteArray, cid: String, d: SealDescriptor, nonce: ByteArray = PampaCrypto.random(PampaCrypto.NONCE_BYTES)): String {
    requireKey(descriptorKey)
    val plain = d.json().toString().toByteArray(Charsets.UTF_8)
    val sealed = PampaCrypto.aesGcmSeal(descriptorKey, nonce, plain, descriptorAad(d.s, cid))
    return PampaBase64.encode(byteArrayOf(DESCRIPTOR_VERSION) + nonce + sealed)
  }

  /**
   * Apre un descrittore che Mail ridà per il sigillo [s] della conversazione [cid]. [PampaCryptoException] se è toccato,
   * di un altro sigillo o di un'altra conversazione, di un'altra persona, o con un profilo che non è uno dei due.
   */
  fun openDescriptor(descriptorKey: ByteArray, cid: String, s: String, sd: String): SealDescriptor {
    requireKey(descriptorKey)
    val bytes = decodeOrThrow(sd)
    if (bytes.size < 1 + PampaCrypto.NONCE_BYTES + PampaCrypto.TAG_BYTES || bytes[0] != DESCRIPTOR_VERSION) throw PampaCryptoException("descrittore sconosciuto")
    val nonce = bytes.copyOfRange(1, 1 + PampaCrypto.NONCE_BYTES)
    val plain = PampaCrypto.aesGcmOpen(descriptorKey, nonce, bytes.copyOfRange(1 + PampaCrypto.NONCE_BYTES, bytes.size), descriptorAad(s, cid))
    val o = runCatching { Json.parseToJsonElement(plain.decodeToString()) as JsonObject }.getOrNull()
      ?: throw PampaCryptoException("descrittore illeggibile")
    val d = SealDescriptor.parse(o) ?: throw PampaCryptoException("descrittore non valido")
    if (d.s != s) throw PampaCryptoException("descrittore di un altro sigillo")
    return d
  }

  private fun descriptorAad(s: String, cid: String): ByteArray {
    requireId(s, "nome del sigillo")
    require(cid.isNotEmpty() && '|' !in cid) { "cid non valido" }
    return "$LABEL_DESCRIPTOR|$s|$cid".toByteArray(Charsets.UTF_8)
  }

  // ── Il seme dei sigilli (voce `message`, § 1.6) ────────────────────────────────────────────────────────────────

  /**
   * Nelle chat a due: dalla chiave della conversazione all'epoca di quel messaggio e dal `mid` (come l'alpha,
   * `MessageEnvelope.sealSeed`). I due telefoni hanno la stessa chiave, quindi lo stesso numero.
   */
  fun directSeed(chatKey: ByteArray, mid: String): Long {
    requireKey(chatKey)
    requireId(mid, "mid")
    return longOf(PampaCrypto.hkdf(chatKey, info = "$LABEL_SEED|$mid", length = 8))
  }

  /**
   * Nei gruppi, con `seal.n` (8 byte che chi scrive mette nel contenuto firmato): da `seal.n` e dal `mid`. **Mai dalla
   * chiave dell'epoca**: una busta richiusa a un cambio d'epoca deve dare lo stesso seme (§ 3.8 punto 14). Non è un
   * segreto.
   */
  fun groupSeed(n: ByteArray, mid: String): Long {
    require(n.size == SEAL_N_BYTES) { "seal.n è di $SEAL_N_BYTES byte" }
    requireId(mid, "mid")
    return longOf(PampaCrypto.sha256("$LABEL_SEED_N|${PampaBase64.encode(n)}|$mid".toByteArray(Charsets.UTF_8)))
  }

  /** Nei gruppi, senza `seal.n`: dall'id del gruppo, dalla casella di chi scrive e dal `mid`. Mai dalla chiave. */
  fun groupSeedWithoutN(group: String, author: String, mid: String): Long {
    requireId(group, "id del gruppo")
    requireId(author, "casella dell'autore")
    requireId(mid, "mid")
    return longOf(PampaCrypto.sha256("$LABEL_SEED_GROUP|$group|$author|$mid".toByteArray(Charsets.UTF_8)))
  }

  /** I primi 8 byte, big-endian con segno: un numero intero lungo, come nell'alpha (`Hkdf.deriveSeed`). */
  private fun longOf(bytes: ByteArray): Long {
    var v = 0L
    for (i in 0 until 8) v = (v shl 8) or (bytes[i].toLong() and 0xFF)
    return v
  }

  // ── Controlli ──────────────────────────────────────────────────────────────────────────────────────────────────

  /** 16 byte in base64url canonica: il nome del sigillo, una casella, l'id di un gruppo, un `mid`. */
  fun isId(text: String): Boolean = runCatching { PampaBase64.decode(text) }.getOrNull()?.let { it.size == ID_BYTES && PampaBase64.encode(it) == text } == true

  private fun requireId(text: String, what: String) = require(isId(text)) { "$what non valido" }

  private fun requireKey(key: ByteArray) = require(key.size == PampaCrypto.KEY_BYTES) { "chiave di 32 byte" }

  private fun decodeOrThrow(text: String): ByteArray =
    runCatching { PampaBase64.decode(text) }.getOrNull() ?: throw PampaCryptoException("non è base64url")
}

/**
 * F8.115 · M-41 · **Una derivazione alla volta**, con i controlli **prima** di partire (§ 3.9): il profilo è uno dei due
 * ([PampaSeals.SealKdf.parse]), la parola è abbastanza lunga, e c'è memoria per il profilo. Lo Store ne tiene una sola
 * per processo: un'altra richiesta nel frattempo riceve [Outcome.Busy] (`rate_limited`).
 *
 * [freeBytes] dice quanta memoria può ancora prendere il processo (di serie, dal `Runtime` della JVM o di ART: il
 * massimo meno quello in uso). [stretch] è Argon2id ([PampaSeals.stretch]); le prove lo sostituiscono per contare le
 * partenze.
 */
class SealDerivations(
  private val freeBytes: () -> Long = ::freeHeapBytes,
  private val stretch: (String, ByteArray, PampaSeals.SealKdf) -> ByteArray = PampaSeals::stretch,
) {
  private val busy = AtomicBoolean(false)

  sealed interface Outcome {
    /** `K`, 32 byte: chi lo riceve lo azzera appena ha ricavato la chiave del sigillo. */
    class Key(val k: ByteArray) : Outcome
    /** Un'altra derivazione è in corso: `rate_limited`. */
    data object Busy : Outcome
    /** Il profilo non è uno dei due: si scarta, Argon2id non parte. */
    data object BadProfile : Outcome
    /** La parola ripulita è più corta di [PampaSeals.WORD_MIN], o il sale non è di 16 byte: `bad_request`. */
    data object BadInput : Outcome
    /** La memoria che resta al processo non basta per il profilo: Argon2id non parte (`unavailable`). */
    data object NoMemory : Outcome
  }

  /** C'è una derivazione in corso adesso? */
  val running: Boolean get() = busy.get()

  /** Deriva `K` dalla parola, se tutti i controlli passano. Il `kdf` arriva com'è scritto (da una busta o dal descrittore). */
  fun derive(word: String, salt: ByteArray, kdf: JsonElement?, admit: () -> Unit = {}): Outcome {
    val profile = PampaSeals.SealKdf.parse(kdf) ?: return Outcome.BadProfile
    return derive(word, salt, profile, admit)
  }

  /**
   * F8.115d · [admit] si chiama quando Argon2id sta per partire davvero: dopo il controllo della derivazione in corso e
   * della memoria, con il posto già preso. Lo Store lì conta il tentativo sulla parola, sotto il suo blocco; un'eccezione
   * di [admit] ferma la derivazione e libera il posto.
   */
  fun derive(word: String, salt: ByteArray, profile: PampaSeals.SealKdf, admit: () -> Unit = {}): Outcome {
    if (!PampaSeals.isWordAcceptable(word) || salt.size != PampaSeals.SALT_BYTES) return Outcome.BadInput
    if (!busy.compareAndSet(false, true)) return Outcome.Busy
    try {
      if (freeBytes() < profile.memoryBytes + MARGIN_BYTES) return Outcome.NoMemory
      admit()
      return Outcome.Key(stretch(word, salt, profile))
    } finally {
      busy.set(false)
    }
  }

  companion object {
    /**
     * F8.115b · Quella di tutto lo Store: la memoria è una, quindi **una derivazione alla volta per tutto il processo**,
     * qualunque sia la conversazione o la persona. È quella che il rito usa se non gliene si passa un'altra.
     */
    val shared: SealDerivations by lazy { SealDerivations() }

    /** Il margine oltre i blocchi di Argon2id: le intestazioni degli oggetti e il resto dello Store. */
    const val MARGIN_BYTES: Long = 16L * 1024 * 1024

    /** Quanta memoria può ancora prendere il processo: il massimo meno quella occupata adesso. */
    fun freeHeapBytes(): Long {
      val rt = Runtime.getRuntime()
      return rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
    }
  }
}
