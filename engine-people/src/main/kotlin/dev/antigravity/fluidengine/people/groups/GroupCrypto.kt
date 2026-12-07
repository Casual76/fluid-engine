package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.X25519Key
import java.nio.ByteBuffer
import org.bouncycastle.crypto.hpke.HPKE

/**
 * F8.132 · M-26 · Le chiavi che nascono dalla chiave dell'epoca `K` (§ 3.8 punti 1 e 5). Tutte con HKDF-SHA256 col sale
 * vuoto o con HMAC-SHA256, e le etichette di [GroupLabels].
 */
object GroupKeys {
  /** `sk`: la chiave di `c` (lo stato firmato e `fp`) per l'atto [r] della fila [f]. Una per atto, mai nei pacchetti. */
  fun stateKey(key: ByteArray, group: String, f: String, r: Long): ByteArray =
    hkdf(key, GroupLabels.utf8(GroupLabels.STATE_KEY, "group" to group, "f" to f, "r" to r))

  /** La chiave di `tk` per l'atto [r]: nasce da `K`, mai dalla chiave di prima, quindi chi è tolto non la sa. */
  fun tokensKey(key: ByteArray, group: String, f: String, r: Long): ByteArray =
    hkdf(key, GroupLabels.utf8(GroupLabels.TOKENS_KEY, "group" to group, "f" to f, "r" to r))

  /** `kc`: l'impronta della chiave [key] dell'epoca [epoch], 32 byte. Chi non ha la chiave non impara niente. */
  fun check(key: ByteArray, group: String, epoch: Int): ByteArray =
    PampaCrypto.hmacSha256(key, GroupLabels.utf8(GroupLabels.KEY_CHECK, "group" to group, "epoch" to epoch))

  /** Una voce di `ku`: i primi 16 byte di `HMAC(chiave, "pampa/v1/gruppo-chiave-id|<gruppo>")`. */
  fun used(key: ByteArray, group: String): ByteArray =
    PampaCrypto.hmacSha256(key, GroupLabels.utf8(GroupLabels.KEY_ID, "group" to group)).copyOf(16)

  /** Una chiave d'epoca nuova: 32 byte casuali. **Una per ogni atto preparato**: dopo un `conflict` se ne fa un'altra. */
  fun newEpochKey(): ByteArray = PampaCrypto.random(32)

  internal fun hkdf(ikm: ByteArray, info: ByteArray): ByteArray = PampaCrypto.hkdfRaw(ikm, PampaCrypto.EMPTY, info, 32)
}

/** F8.132 · M-26 · L'id della fila (§ 3.8 punti 1 e 17): lo calcola sempre il server; il telefono lo rifà per controllarlo. */
object GroupQueueIds {
  /** `n`: 16 byte casuali per creare una fila. Il telefono lo butta dopo la creazione. */
  fun newN(): ByteArray = PampaCrypto.random(GroupLimits.ID_BYTES)

  /** `f` di una fila nuova: i primi 16 byte di `SHA-256("pampa/v1/gruppo-fila-nuova|" ‖ n)`, in base64url. */
  fun created(n: ByteArray): String {
    require(n.size == GroupLimits.ID_BYTES) { "n è di 16 byte" }
    return PampaBase64.encode(PampaCrypto.sha256(GroupLabels.NEW_QUEUE.toByteArray(Charsets.UTF_8), n).copyOf(16))
  }

  /** `x_i`: il segreto dello spostamento numero [i] dalla base (chiave [key], fila [f], numero [r] dell'ultimo atto valido). */
  fun moveSecret(key: ByteArray, group: String, f: String, r: Long, i: Int): ByteArray {
    require(i in 1..GroupLimits.MOVES) { "i va da 1 a ${GroupLimits.MOVES}" }
    return GroupKeys.hkdf(key, GroupLabels.utf8(GroupLabels.MOVE_SECRET, "group" to group, "f" to f, "r" to r, "i" to i))
  }

  /**
   * I byte dello spostamento, scritti in un modo solo (§ 3.8 punto 17): l'etichetta `pampa/v1/gruppo-fila|`, [x] (32
   * byte), un byte col numero delle caselle di [admins] (1–10), ogni casella con un byte di lunghezza davanti, poi `1` e
   * la casella [pa] con la sua lunghezza, oppure `0`. Le caselle sono il loro testo base64url in UTF-8 (22 byte), come
   * il server le riceve. Le regole del server: [admins] non vuota, al più 10, senza doppioni, [pa] fra loro.
   */
  fun moveBytes(x: ByteArray, admins: List<String>, pa: String?): ByteArray {
    require(x.size == 32) { "x è di 32 byte" }
    require(admins.size in 1..GroupLimits.ADMINS && admins.toSet().size == admins.size) { "a: da 1 a ${GroupLimits.ADMINS} caselle senza doppioni" }
    require(pa == null || pa in admins) { "pa deve stare in a" }
    val out = java.io.ByteArrayOutputStream()
    out.write(GroupLabels.MOVE_QUEUE.toByteArray(Charsets.UTF_8))
    out.write(x)
    out.write(admins.size)
    for (a in admins) writeBox(out, a)
    if (pa == null) out.write(0) else { out.write(1); writeBox(out, pa) }
    return out.toByteArray()
  }

  /** `f'_i`: i primi 16 byte dello SHA-256 dei byte dello spostamento, in base64url. */
  fun moved(x: ByteArray, admins: List<String>, pa: String?): String =
    PampaBase64.encode(PampaCrypto.sha256(moveBytes(x, admins, pa)).copyOf(16))

  private fun writeBox(out: java.io.ByteArrayOutputStream, box: String) {
    val b = box.toByteArray(Charsets.UTF_8)
    require(b.size in 1..255) { "casella troppo lunga" }
    out.write(b.size)
    out.write(b)
  }
}

/**
 * F8.132 · M-26 · Gettoni, riserve e gettoni di risposta da conti fissi (§ 3.8 punto 6): ogni mio dispositivo li rifà
 * uguali, senza mandarli.
 *
 * Il seme `g = HKDF(la mia chiave di lavoro privata numero w, "pampa/v1/gruppo-gettoni-seme|<gruppo>|<m>")`. Scelta di
 * F8.132 (il contratto dice «la chiave di lavoro privata» e le private sono due): l'ingresso di HKDF è la privata X25519
 * seguita dal seme Ed25519 dell'epoca `w`, 64 byte. Nessuna delle due da sola dà il seme.
 */
object GroupTokens {
  fun seed(work: WorkKeys, group: String, m: String): ByteArray =
    GroupKeys.hkdf(work.enc.privateBytes() + work.sign.privateBytes(), GroupLabels.utf8(GroupLabels.TOKEN_SEED, "group" to group, "m" to m))

  /** Il mio gettone numero [n]: `HMAC(g, "gettone|<n>")`, 32 byte. */
  fun token(seed: ByteArray, n: Long): ByteArray = PampaCrypto.hmacSha256(seed, GroupLabels.utf8(GroupLabels.TOKEN, "n" to n))

  /** La mia riserva numero [i] per l'amministratore con la casella [admin]: `HMAC(g, "riserva|<casella di A>|<i>")`. */
  fun reserve(seed: ByteArray, admin: String, i: Long): ByteArray = PampaCrypto.hmacSha256(seed, GroupLabels.utf8(GroupLabels.RESERVE, "a" to admin, "i" to i))

  /** Il mio gettone di risposta numero [n], per le risposte a una mia `ripresa`: `HMAC(g, "risposta|<n>")`. */
  fun reply(seed: ByteArray, n: Long): ByteArray = PampaCrypto.hmacSha256(seed, GroupLabels.utf8(GroupLabels.REPLY, "n" to n))
}

/**
 * F8.132 · M-26 · Il seme dei sigilli nei gruppi (§ 3.8 punto 14, § 3.9): **mai dalla chiave dell'epoca**, così una busta
 * richiusa a un cambio d'epoca dà lo stesso seme. Sono le formule di F8.115 (M-41, `PampaSeals.groupSeed` e
 * `groupSeedWithoutN`), coi suoi stessi vettori: i primi 8 byte dell'impronta, big-endian con segno.
 * - con `seal.n`: `SHA-256("pampa/v1/sigillo-seme-n|<n>|<mid>")`;
 * - senza: `SHA-256("pampa/v1/sigillo-seme-gruppo|<gruppo>|<casella di chi scrive>|<mid>")`.
 */
object GroupSealSeed {
  fun newN(): ByteArray = PampaCrypto.random(GroupLimits.SEAL_N_BYTES)

  fun withN(n: ByteArray, mid: String): Long {
    require(n.size == GroupLimits.SEAL_N_BYTES) { "seal.n è di 8 byte" }
    GroupJson.id(mid)
    return longOf(PampaCrypto.sha256(GroupLabels.utf8(GroupLabels.SEAL_SEED_N, "n" to PampaBase64.encode(n), "mid" to mid)))
  }

  fun withoutN(group: String, writer: String, mid: String): Long {
    GroupJson.id(group); GroupJson.id(writer); GroupJson.id(mid)
    return longOf(PampaCrypto.sha256(GroupLabels.utf8(GroupLabels.SEAL_SEED_GROUP, "group" to group, "w" to writer, "mid" to mid)))
  }

  private fun longOf(bytes: ByteArray): Long = ByteBuffer.wrap(bytes, 0, 8).long
}

/**
 * F8.132 · M-26 · HPKE «base» (RFC 9180, la suite di `PeopleHpke`: DHKEM X25519 con HKDF-SHA256, HKDF-SHA256,
 * AES-256-GCM) con la chiave usa-e-getta **data** invece che casuale: i pacchetti dell'atto e i `fuori` nascono da conti
 * fissi (§ 3.8 punto 5), e chi ha la chiave nuova li rifà byte per byte. Bouncy Castle lo fa con
 * `setupBaseS(pk, info, kpE)`; il sigillo è `enc (32 byte) ‖ testo cifrato con tag`, come `PeopleHpke`, che lo apre
 * senza saperlo.
 *
 * Perché è sicuro: la privata usa-e-getta nasce da `K` con un'etichetta che porta gruppo, fila, atto e casella, quindi
 * chi non ha `K` non la sa, e per lo stesso destinatario non si ripete mai su contenuti diversi **finché per ogni atto
 * preparato si crea una chiave d'epoca nuova** ([GroupKeys.newEpochKey]). È la regola di § 3.8 punto 15: a un
 * `conflict` il gesto si rifà «con una chiave nuova e pacchetti nuovi».
 */
internal object GroupHpke {
  private fun suite() = HPKE(HPKE.mode_base, HPKE.kem_X25519_SHA256, HPKE.kdf_HKDF_SHA256, HPKE.aead_AES_GCM256)

  fun seal(recipient: ByteArray, ephemeralPrivate: ByteArray, info: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
    require(recipient.size == 32 && ephemeralPrivate.size == 32) { "chiavi X25519 di 32 byte" }
    if (X25519Key.isWeak(recipient)) throw PeopleDetected("chiave di cifratura debole")
    val hpke = suite()
    val pk = runCatching { hpke.deserializePublicKey(recipient) }.getOrElse { throw PampaCryptoException("pubblica illeggibile", it) }
    val ephemeral = X25519Key.fromPrivate(ephemeralPrivate)
    val kpE = hpke.deserializePrivateKey(ephemeralPrivate, ephemeral.publicKey)
    val ctx = try {
      hpke.setupBaseS(pk, info, kpE)
    } catch (e: IllegalStateException) {
      throw PeopleDetected("chiave di cifratura debole")
    }
    return ctx.encapsulation + ctx.seal(aad, plaintext)
  }
}
