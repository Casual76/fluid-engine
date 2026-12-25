package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.account.crypto.PampaEnvelope
import dev.antigravity.fluidengine.account.crypto.PampaLabels
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.readOrAbsent
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.crypto.X25519Key
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.UnrecoverableKeyException
import java.util.TreeMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Le due classi della custodia per la persona (`b\chiavi.md` § 3.3 e § 12; Q7, risposta A di Alessio):
 * - [ROOT], la radice Ed25519: classe **madre**, aperta solo a telefono sbloccato. Serve solo per le cose rare:
 *   firmare la scheda e le chiavi di lavoro nuove;
 * - [WORK], le chiavi di lavoro, la rubrica e la posta: classe **consegna**, aperta dal primo sblocco. Così il
 *   campanello apre le buste e la coda in uscita firma anche col telefono in tasca.
 */
enum class PersonKeyRole { ROOT, WORK }

/**
 * La cassaforte della persona. Lo Store la collega alla sua custodia (`CustodyVault` di `engine-account-host`), con
 * [PersonKeyRole.ROOT] nella classe di `CustodyKeyKind.PERSON_ROOT` e [PersonKeyRole.WORK] in quella di
 * `CustodyKeyKind.WORK_KEYS`: la classe di ogni chiave resta una costante sola, `KeyClassPolicy`. Pampa Mail non
 * la usa: non ha la persona.
 */
interface PersonVault {
  fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray

  /**
   * Apre ciò che ha chiuso [seal]. [PersonLockedException] se la classe è chiusa, [java.io.IOException] per errori
   * temporanei, [java.security.UnrecoverableKeyException] se la chiave è persa,
   * [dev.antigravity.fluidengine.account.crypto.PampaCryptoException] se il cifrato è corrotto.
   */
  fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray): ByteArray
}

/** La classe che serve è chiusa: la radice a telefono bloccato, o tutto prima del primo sblocco. Si riprova dopo. */
class PersonLockedException(message: String = "la custodia della persona è chiusa") : Exception(message)

/** Chi sono, per le persone: la scheda e le chiavi di lavoro di ogni epoca. Niente radice: si legge anche in tasca. */
class PersonIdentity(val card: PersonCard, val works: Map<Int, WorkKeys>) {
  val work: WorkKeys get() = works.getValue(card.work.epoch)
  val code: String get() = card.code
  val mailbox: String get() = card.mailbox
}

/**
 * La persona sul telefono (`d\server-e-chiavi.md` § 3; `b\chiavi.md` § 12). Nasce la prima volta che apri «Persone» o
 * condividi con qualcuno ([create], `progetto.md` § 3.5): prima di allora non esiste e non si pubblica niente (R3).
 *
 * Due file nella cartella privata, fuori dal backup di Android:
 * - `persona-radice.bin`, la radice, chiusa in [PersonKeyRole.ROOT];
 * - `persona-lavoro.bin`, nome, minerale, scheda, chiavi di lavoro di ogni epoca e segreto degli id Chat, chiusi in
 *   [PersonKeyRole.WORK].
 *
 * Le chiavi di lavoro cambiano solo con un «perso o rubato» e con la rotazione dei sei mesi ([rotateWork]): la radice
 * resta, quindi il codice e la casella restano, e i contatti non devono rifare la verifica di persona.
 */
class PersonaStore(private val dir: File, private val vault: PersonVault, private val clock: () -> Long = System::currentTimeMillis) {
  private val rootFile get() = File(dir, "persona-radice.bin")
  private val workFile get() = File(dir, "persona-lavoro.bin")

  private class LocalWork(val identity: PersonIdentity, val chatIdSecret: ByteArray?)

  private var cached: LocalWork? = null

  /**
   * C'è una persona su questo telefono? Non apre niente. R39.5 · IA-1 · «No» solo se il file di sicuro non c'è: se il
   * disco non sa rispondere è «sì», e [identity] darà l'errore invece di lasciar nascere un'altra persona.
   */
  val exists: Boolean get() = !Files.notExists(workFile.toPath())

  /**
   * La persona nuova: radice, chiavi di lavoro dell'epoca 1, scheda firmata. Serve la classe madre.
   *
   * R39.5 · IA-1 · Nasce solo se di sicuro non ce n'è una: se il disco non risponde, [IOException], e non si tocca
   * niente. Una radice rimasta sola (una nascita interrotta, un'uscita a metà) non si copre: si mette accanto come
   * `persona-radice.bin.rotto-<ora>`, e la toglie solo [wipe].
   */
  @Synchronized
  fun create(name: String, mineral: ByteArray = PampaCrypto.random(16)): PersonIdentity {
    check(readOrAbsent(workFile) == null) { "la persona c'è già" }
    if (readOrAbsent(rootFile) != null) {
      Files.move(rootFile.toPath(), File(dir, "${rootFile.name}$BROKEN${System.currentTimeMillis()}").toPath())
    }
    val root = Ed25519Key.random()
    val work = WorkKeys.create(root, 1)
    val card = PersonCard.sign(root, name, mineral, work.public, clock())
    saveRoot(root)
    return saveWork(card, mapOf(1 to work), deriveChatIdSecret(root)).identity
  }

  /**
   * La persona di questo telefono; [PersonLockedException] prima del primo sblocco, `null` se di sicuro non c'è,
   * [IOException] se il disco non risponde (R39.5 · IA-1).
   */
  @Synchronized
  fun identity(): PersonIdentity? {
    val local = loadWork() ?: return null
    if (local.chatIdSecret != null || !rootFile.exists()) return local.identity
    // Aggiornamento opportunistico. Se la radice non è disponibile, le funzioni già in uso continuano in classe consegna.
    return try {
      migrateChatIdSecret(root()).identity
    } catch (e: Exception) {
      when (e) {
        is PersonLockedException, is IOException, is UnrecoverableKeyException, is PampaCryptoException -> local.identity
        else -> throw e
      }
    }
  }

  /** Custodia interna allo Store. La Chat si ferma se la classe consegna o la migrazione sono ancora bloccate. */
  @Synchronized
  internal fun <T> withChatIdSecret(use: (ByteArray) -> T): T {
    val local = requireNotNull(loadWork()) { "la persona non c'è ancora" }
    val ready = if (local.chatIdSecret == null) migrateChatIdSecret(root()) else local
    return use(checkNotNull(ready.chatIdSecret))
  }

  /** La radice; [PersonLockedException] a telefono bloccato. Solo per firmare. */
  @Synchronized
  fun root(): Ed25519Key {
    val sealed = checkNotNull(readOrAbsent(rootFile)) { "nessuna radice su questo telefono" }
    val bytes = vault.open(PersonKeyRole.ROOT, sealed, AAD_ROOT)
    return try {
      Ed25519Key.fromPrivate(bytes)
    } finally {
      bytes.fill(0)
    }
  }

  /** Il nome nuovo (scelto nello Store): scheda nuova, stessa radice. */
  @Synchronized
  fun rename(name: String): PersonIdentity {
    val local = requireNotNull(loadWork())
    val me = local.identity
    val root = root()
    val card = PersonCard.sign(root, name, me.card.mineral, me.work.public, maxOf(clock(), me.card.at + 1))
    return saveWork(card, me.works, local.chatIdSecret ?: deriveChatIdSecret(root)).identity
  }

  /**
   * «Perso o rubato», o i sei mesi: chiavi di lavoro nuove firmate dalla radice, all'epoca dopo. Le vecchie si tengono
   * per aprire le buste già arrivate; quelle che arrivano dopo sono per le nuove, che il telefono rubato non ha.
   */
  @Synchronized
  fun rotateWork(): PersonIdentity {
    val local = requireNotNull(loadWork())
    val me = local.identity
    val root = root()
    val next = me.works.keys.max() + 1
    val work = WorkKeys.create(root, next)
    val card = PersonCard.sign(root, me.card.name, me.card.mineral, work.public, maxOf(clock(), me.card.at + 1))
    return saveWork(card, me.works + (next to work), local.chatIdSecret ?: deriveChatIdSecret(root)).identity
  }

  /**
   * Uscita, uscita da remoto o eliminazione: via la persona da questo telefono. Il server la tiene sotto `K_com`.
   *
   * R39.5 · IA-1 · Prova a togliere **tutti** i file, anche quelli per cui il disco risponde con un errore (prima li
   * saltava, e restava metà persona). Se alla fine qualcosa è rimasto lo dice con [IOException]: si richiama. Chi pulisce
   * più archivi li provi tutti prima di ripetere.
   */
  @Synchronized
  fun wipe() {
    val files = listOf(rootFile, workFile)
    val leftovers = dir.listFiles { _, name ->
      files.any { name.startsWith(it.name) } && (name.endsWith(".nuovo") || BROKEN in name)
    }.orEmpty()
    val left = (files + leftovers).filterNot(::eraseFile)
    cached?.chatIdSecret?.fill(0)
    cached = null
    if (left.isNotEmpty()) throw IOException("la persona non se n'è andata del tutto: ${left.joinToString { it.name }}")
  }

  // --- La copia sotto K_com(persona) --------------------------------------------------------------------------------

  /**
   * La persona chiusa per il server sotto `K_com(persona)` all'epoca [epoch] della chiave dei dati: così un telefono
   * nuovo, che apre la chiave dei dati con una porta, ritrova anche la persona (`b\chiavi.md` § 12: le private sono
   * protette dalle stesse porte). È la busta del contratto `{ v, e, alg, n, c }`, coi dati associati
   * `accountId|com.pampa.store|persona|chiavi|<versione>`.
   */
  @Synchronized
  fun exportSealed(accountId: String, epoch: Int, kPersona: ByteArray, version: Long): String {
    val me = requireNotNull(identity())
    val rootBytes = root().privateBytes()
    val plain = try {
      buildJsonObject {
        put("v", 1)
        put("root", PampaBase64.encode(rootBytes))
        put("state", encodeWork(me))
      }.toString().toByteArray()
    } finally {
      rootBytes.fill(0)
    }
    return try {
      PampaEnvelope.seal(kPersona, epoch, plain, aad(accountId, version)).toField()
    } finally {
      plain.fill(0)
    }
  }

  /**
   * Ritrova la persona dalla copia del server (telefono nuovo, o un altro dispositivo dopo un «perso o rubato»).
   *
   * Non torna mai indietro (R2, minacce M12): se qui c'è già la persona, le chiavi di lavoro si **uniscono** (quelle di
   * un'epoca che ho restano le mie) e la scheda resta la più nuova delle due. Una copia vecchia rimandata dal server
   * non toglie la privata dell'epoca nuova, e non rimette la scheda di prima.
   */
  @Synchronized
  fun importSealed(accountId: String, field: String, version: Long, keyFor: (Int) -> ByteArray?): PersonIdentity {
    val envelope = PampaEnvelope.parseField(field)
    val key = keyFor(envelope.epoch) ?: throw PampaCryptoException("manca K_com(persona) dell'epoca ${envelope.epoch}")
    val o = Json.parseToJsonElement(envelope.open(key, aad(accountId, version)).decodeToString()).jsonObject
    val rootBytes = PampaBase64.decode(o["root"]!!.jsonPrimitive.content)
    val root = try {
      Ed25519Key.fromPrivate(rootBytes)
    } finally {
      rootBytes.fill(0)
    }
    val identity = decodeWork(o["state"]!!.jsonObject)
    if (!identity.card.root.contentEquals(root.publicKey)) throw PampaCryptoException("la copia ha una radice che non è della scheda")
    val mine = loadWork()?.identity
    if (mine != null) {
      if (!mine.card.root.contentEquals(identity.card.root)) throw PampaCryptoException("la copia è di un'altra persona")
      val works = TreeMap(identity.works)
      works.putAll(mine.works)
      val card = fresherCard(mine.card, identity.card)
      saveRoot(root)
      return saveWork(card, works, deriveChatIdSecret(root)).identity
    }
    saveRoot(root)
    return saveWork(identity.card, identity.works, deriveChatIdSecret(root)).identity
  }

  private fun aad(accountId: String, version: Long) = PampaLabels.recordAad(accountId, STORE_PACKAGE, "persona", "chiavi", version)

  // --- I file ---------------------------------------------------------------------------------------------------------

  private fun loadWork(): LocalWork? {
    // La copia in memoria vale finché il file di sicuro non manca.
    cached?.let { if (exists) return it }
    val sealed = readOrAbsent(workFile) ?: return null
    return readWork(sealed).also { cached = it }
  }

  private fun readWork(sealed: ByteArray = workFile.readBytes()): LocalWork {
    val bytes = vault.open(PersonKeyRole.WORK, sealed, AAD_WORK)
    val o = try {
      Json.parseToJsonElement(bytes.decodeToString()).jsonObject
    } finally {
      bytes.fill(0)
    }
    val secret = o[CHAT_ID_SECRET]?.jsonPrimitive?.content?.let(PampaBase64::decode)
    if (secret != null && secret.size != PampaCrypto.KEY_BYTES) throw PampaCryptoException("segreto degli id Chat non valido")
    return LocalWork(decodeWork(o), secret)
  }

  private fun migrateChatIdSecret(root: Ed25519Key): LocalWork {
    // Riparti dall'ultima scheda su disco anche se una lettura a telefono bloccato aveva riempito la cache.
    val current = readWork()
    val me = current.identity
    if (!me.card.root.contentEquals(root.publicKey)) throw PampaCryptoException("la radice non è della scheda locale")
    if (current.chatIdSecret != null) return current.also { cached = it }
    return saveWork(me.card, me.works, deriveChatIdSecret(root))
  }

  private fun deriveChatIdSecret(root: Ed25519Key): ByteArray {
    val seed = root.privateBytes()
    return try {
      PampaChatIds.deriveSecret(seed)
    } finally {
      seed.fill(0)
    }
  }

  private fun saveRoot(root: Ed25519Key) {
    dir.mkdirs()
    val bytes = root.privateBytes()
    try {
      write(rootFile, vault.seal(PersonKeyRole.ROOT, bytes, AAD_ROOT))
    } finally {
      bytes.fill(0)
    }
  }

  private fun saveWork(card: PersonCard, works: Map<Int, WorkKeys>, chatIdSecret: ByteArray): LocalWork {
    dir.mkdirs()
    val identity = PersonIdentity(card, TreeMap(works))
    val plain = encodeWork(identity, chatIdSecret).toString().encodeToByteArray()
    try {
      write(workFile, vault.seal(PersonKeyRole.WORK, plain, AAD_WORK))
    } finally {
      plain.fill(0)
    }
    cached?.chatIdSecret?.takeUnless { it === chatIdSecret }?.fill(0)
    return LocalWork(identity, chatIdSecret).also { cached = it }
  }

  private fun encodeWork(p: PersonIdentity, chatIdSecret: ByteArray? = null): JsonObject = buildJsonObject {
    put("v", 1)
    put("card", p.card.raw)
    put("sig", p.card.sig)
    // Solo il file locale lo contiene: la copia ripristina la radice e lo ricava di nuovo.
    if (chatIdSecret != null) put(CHAT_ID_SECRET, PampaBase64.encode(chatIdSecret))
    putJsonArray("works") {
      for ((e, w) in p.works) addJsonObject {
        put("epoch", e)
        put("enc", PampaBase64.encode(w.enc.privateBytes()))
        put("sign", PampaBase64.encode(w.sign.privateBytes()))
        put("sig", PampaBase64.encode(w.sig))
      }
    }
  }

  private fun decodeWork(o: JsonObject): PersonIdentity {
    val card = PersonCard.verify(o["card"]!!.jsonPrimitive.content, o["sig"]!!.jsonPrimitive.content)
    val works = TreeMap<Int, WorkKeys>()
    for (w in (o["works"] as JsonArray).map { it.jsonObject }) {
      val e = w["epoch"]!!.jsonPrimitive.int
      val keys = WorkKeys(e, X25519Key.fromPrivate(PampaBase64.decode(w["enc"]!!.jsonPrimitive.content)), Ed25519Key.fromPrivate(PampaBase64.decode(w["sign"]!!.jsonPrimitive.content)), PampaBase64.decode(w["sig"]!!.jsonPrimitive.content))
      if (!keys.public.signedBy(card.root)) throw PampaCryptoException("chiavi di lavoro dell'epoca $e non firmate dalla radice")
      works[e] = keys
    }
    if (works[card.work.epoch]?.public != card.work) throw PampaCryptoException("la scheda non è delle chiavi di lavoro custodite")
    return PersonIdentity(card, works)
  }

  private fun write(target: File, bytes: ByteArray) {
    val tmp = Files.createTempFile(dir.toPath(), target.name, ".nuovo").toFile()
    try {
      // R39.5 · IA-1 · Sul disco prima dello scambio: uno spegnimento non deve lasciare una radice di zero byte.
      FileOutputStream(tmp).use { out ->
        out.write(bytes)
        out.fd.sync()
      }
      Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
      tmp.delete()
    }
  }

  companion object {
    /** Il pacchetto dello Store nei dati associati delle copie della persona e della rubrica. */
    const val STORE_PACKAGE = "com.pampa.store"
    private const val CHAT_ID_SECRET = "chatIdSecret"
    private const val BROKEN = ".rotto-"
    private val AAD_ROOT = "pampa/v1/persona|radice".toByteArray()
    private val AAD_WORK = "pampa/v1/persona|lavoro".toByteArray()
  }
}
