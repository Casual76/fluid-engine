package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaCryptoException
import dev.antigravity.fluidengine.foundation.readOrAbsent
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Lo stato del sì dell'utente alla Chat, come lo vede Mail in `chat.hello` (§ 1.2). */
enum class ChatGrantWire(val wire: String) {
  GRANTED("granted"),
  NOT_ASKED("not_asked"),
  DENIED("denied"),
}

/**
 * F8.126b · **Come si chiude il file dei permessi sul disco** (`chat-permessi.json`). Lo Store vero lo chiude con la
 * **sua** cassaforte (una chiave del Keystore dello Store), **non** con quella della persona: il sì deve restare anche a
 * «Ricomincia» e a un'uscita dall'account, quando la persona cambia o si chiude. Di serie, per le prove, il file è in
 * chiaro ([Plain]). Un file che non si apre vale come nessun sì e nessuna scelta: si richiede, non si inventa.
 *
 * F8.126c · «Non si apre» vuol dire un errore di cifratura ([GeneralSecurityException], [PampaCryptoException]: la chiave
 * persa, un file toccato) o un contenuto che non è JSON. Ogni altro errore di [open] (un disco che non risponde, la
 * custodia ancora chiusa) è di adesso: sale a chi chiama, e il file resta com'è.
 */
interface ChatGrantsSeal {
  fun seal(plain: ByteArray): ByteArray
  fun open(sealed: ByteArray): ByteArray

  companion object {
    /** In chiaro: solo per le prove. */
    val Plain: ChatGrantsSeal = object : ChatGrantsSeal {
      override fun seal(plain: ByteArray): ByteArray = plain
      override fun open(sealed: ByteArray): ByteArray = sealed
    }
  }
}

/**
 * F8.126b · **Le scelte della Chat che valgono per l'account** (§ 1.4): le conferme di lettura, «sta scrivendo», la
 * presenza e la riserva delle notifiche di Mail. Stanno accanto al sì, fuori dalla coda: restano a «Ricomincia» e a
 * un'uscita e un rientro con lo stesso account. Le conversazioni in silenzio (`quiet`) invece sono della coda, e
 * ripartono con lei.
 */
data class ChatPrefs(
  val receipts: Boolean = true,
  val typing: Boolean = true,
  val presence: Boolean = true,
  /** `null`: Mail non l'ha mai detto. */
  val mailAlerts: Boolean? = null,
)

/**
 * F8.126 (M-20, parte dell'engine di M-45) · **Il sì dell'utente alla Chat e il numero del permesso `g`** (§ 1.2).
 *
 * - Il sì è legato a quattro cose: l'account, il pacchetto di Mail, la sua firma (la controlla il provider) e **la sua
 *   installazione** (`firstInstallTime`). Con Mail reinstallata vale come mai chiesto.
 * - Sta **fuori dallo stato delle persone**, in un piccolo archivio dello Store per account: chi esce e rientra con lo
 *   stesso account ritrova il sì, con un `g` nuovo. Con i dati dello Store cancellati il file non c'è più, e il sì va
 *   ridato.
 * - `g` sono **16 byte a caso**, nuovi a ogni cambio: il sì dato o tolto, l'ingresso (anche dello stesso account), una
 *   persona nuova, Mail reinstallata, un'uscita ([forgetG]). Non è un contatore: uno Store ripartito da zero non può
 *   ridarne uno già visto.
 * - F8.126b · Accanto al sì, le scelte della Chat dell'account ([ChatPrefs]).
 * - **La serratura unica del permesso** è [lock]: ogni cambio qui dentro, e ogni punto d'uscita del gestore, la tiene.
 *
 * F8.126b · **Dove sta il file**: lo Store lo mette nella cartella che Android **non copia** col backup automatico
 * (`Context.getNoBackupFilesDir()`, o una cartella esclusa in `data_extraction_rules`/`full_backup_content`): un sì
 * ripristinato su un altro telefono, o dopo una reinstallazione, sarebbe un sì mai dato lì. Il file si chiude con
 * [seal] (la cassaforte dello Store, fuori da quella della persona). Si scrive in un colpo solo (file nuovo, poi
 * rinomina); se la scrittura non riesce, la memoria torna a quella del disco.
 *
 * La pagina dello Store che chiede il sì (`chat.request`) e quella dell'account che lo toglie sono di M-45: chiamano
 * [give], [deny] e [revoke].
 */
class PeopleChatGrants(
  private val file: File,
  private val newG: () -> String = { PampaBase64.encode(PampaCrypto.random(16)) },
  private val seal: ChatGrantsSeal = ChatGrantsSeal.Plain,
) {
  /** La serratura unica del permesso (§ 1.2, punto 1). Rientrante: un punto d'uscita può chiamare un cambio. */
  val lock = ReentrantLock()

  private class Record(
    val pkg: String,
    var state: ChatGrantWire,
    var install: Long,
    var g: String?,
    var signIn: String,
    var persona: String?,
  )

  /** account → pacchetto → il sì. */
  private var records: MutableMap<String, MutableMap<String, Record>>? = null

  /** F8.126b · account → le scelte della Chat. */
  private var prefs: MutableMap<String, ChatPrefs> = HashMap()

  /** Il permesso di adesso per Mail: lo stato e, solo se il sì vale, `g`. */
  data class Grant(val state: ChatGrantWire, val g: String?) {
    val granted: Boolean get() = state == ChatGrantWire.GRANTED && g != null

    override fun toString(): String = "Grant($state, g=${if (g == null) "no" else "…"})"
  }

  /**
   * Il permesso di [pkg] per l'account [who], alla sua installazione [installedAt]. Se dall'ultima volta l'ingresso o la
   * persona sono cambiati, `g` cambia qui (dentro la serratura) e il cambio si scrive.
   */
  fun current(who: ChatSignIn, pkg: String, installedAt: Long?, persona: String?): Grant = lock.withLock {
    val r = load()[who.accountId]?.get(pkg) ?: return@withLock Grant(ChatGrantWire.NOT_ASKED, null)
    if (installedAt == null || r.install != installedAt) return@withLock Grant(ChatGrantWire.NOT_ASKED, null)
    if (r.state != ChatGrantWire.GRANTED) return@withLock Grant(r.state, null)
    val personaChanged = persona != null && r.persona != null && r.persona != persona
    if (r.g == null || r.signIn != who.signIn || personaChanged) {
      r.g = newG()
      r.signIn = who.signIn
      if (persona != null) r.persona = persona
      save()
    } else if (persona != null && r.persona == null) {
      r.persona = persona
      save()
    }
    Grant(ChatGrantWire.GRANTED, r.g)
  }

  /**
   * F8.126 · I pacchetti che hanno il sì per [accountId], con l'installazione in cui l'hanno avuto: l'avviso `chat` di
   * una voce nuova va solo a loro (§ 1.7).
   */
  fun granted(accountId: String): Map<String, Long> = lock.withLock {
    load()[accountId]?.values?.filter { it.state == ChatGrantWire.GRANTED }?.associate { it.pkg to it.install }.orEmpty()
  }

  /** L'utente ha detto sì (pagina `chat.request`, M-45): `g` nuovo. */
  fun give(who: ChatSignIn, pkg: String, installedAt: Long, persona: String? = null): Unit = lock.withLock {
    put(who, pkg, ChatGrantWire.GRANTED, installedAt, newG(), persona)
  }

  /** L'utente ha detto no: nessun `g`. Mail non richiede da sola. */
  fun deny(who: ChatSignIn, pkg: String, installedAt: Long): Unit = lock.withLock {
    put(who, pkg, ChatGrantWire.DENIED, installedAt, null, null)
  }

  /** Il sì tolto dalla pagina dell'account nello Store: da qui `not_granted`, e Mail vede `denied`. */
  fun revoke(accountId: String, pkg: String): Unit = lock.withLock {
    val r = load()[accountId]?.get(pkg) ?: return@withLock
    r.state = ChatGrantWire.DENIED
    r.g = null
    save()
  }

  /**
   * F8.126b · Uscita dall'account [accountId]: ogni `g` di quell'account non vale più, subito (il sì resta, e al rientro
   * il `g` è nuovo).
   */
  fun forgetG(accountId: String): Unit = lock.withLock {
    val byPkg = load()[accountId] ?: return@withLock
    if (byPkg.values.none { it.g != null }) return@withLock
    for (r in byPkg.values) r.g = null
    save()
  }

  /** F8.126b · Le scelte della Chat di [accountId] (di serie, se Mail non ne ha mai dette). */
  fun prefs(accountId: String): ChatPrefs = lock.withLock {
    load()
    prefs[accountId] ?: ChatPrefs()
  }

  /** F8.126b · Le scelte nuove di [accountId], scritte subito. */
  fun setPrefs(accountId: String, value: ChatPrefs): Unit = lock.withLock {
    load()
    if ((prefs[accountId] ?: ChatPrefs()) == value) return@withLock
    prefs[accountId] = value
    save()
  }

  /** Dati dello Store cancellati: ogni sì se ne va, con le scelte. */
  fun wipe(): Unit = lock.withLock {
    records = HashMap()
    prefs = HashMap()
    for (f in listOf(file, tmp())) f.delete()
  }

  private fun put(who: ChatSignIn, pkg: String, state: ChatGrantWire, install: Long, g: String?, persona: String?) {
    load().getOrPut(who.accountId) { HashMap() }[pkg] = Record(pkg, state, install, g, who.signIn, persona)
    save()
  }

  private fun tmp() = File(file.parentFile, file.name + ".nuovo")

  private fun load(): MutableMap<String, MutableMap<String, Record>> {
    records?.let { return it }
    val loaded = HashMap<String, MutableMap<String, Record>>()
    val loadedPrefs = HashMap<String, ChatPrefs>()
    // R39.5 · IA-1 · «Nessun sì» solo se il file non c'è davvero: un errore del disco sale come quelli qui sotto.
    readOrAbsent(file)?.let { sealed ->
      // Un file illeggibile (o che non si apre) vale come nessun sì: si richiede, non si inventa. F8.126c: solo per un
      // errore di cifratura o di formato; un errore di adesso (`IOException`, la custodia chiusa) sale, senza ricordare
      // niente: la prossima chiamata rilegge, e nessuna scrittura azzera il file.
      val opened = try {
        seal.open(sealed)
      } catch (_: GeneralSecurityException) {
        null
      } catch (_: PampaCryptoException) {
        null
      }
      val root = opened?.let { runCatching { Json.parseToJsonElement(it.decodeToString()) as JsonObject }.getOrNull() }
      for (e in (root?.get("grants") as? JsonArray).orEmpty()) {
        val o = e as? JsonObject ?: continue
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val account = s("account") ?: continue
        val pkg = s("pkg") ?: continue
        val state = ChatGrantWire.entries.firstOrNull { it.wire == s("state") } ?: continue
        val install = (o["install"] as? JsonPrimitive)?.longOrNull ?: continue
        loaded.getOrPut(account) { HashMap() }[pkg] = Record(pkg, state, install, s("g"), s("signIn").orEmpty(), s("persona"))
      }
      for (e in (root?.get("prefs") as? JsonArray).orEmpty()) {
        val o = e as? JsonObject ?: continue
        val account = (o["account"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
        fun b(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
        loadedPrefs[account] = ChatPrefs(b("receipts") ?: true, b("typing") ?: true, b("presence") ?: true, b("mailAlerts"))
      }
    }
    records = loaded
    prefs = loadedPrefs
    return loaded
  }

  private fun save() {
    val all = records ?: return
    val json = buildJsonObject {
      put("v", 1)
      putJsonArray("grants") {
        for ((account, byPkg) in all.toSortedMap()) for (r in byPkg.values.sortedBy { it.pkg }) addJsonObject {
          put("account", account)
          put("pkg", r.pkg)
          put("state", r.state.wire)
          put("install", r.install)
          r.g?.let { put("g", it) }
          put("signIn", r.signIn)
          r.persona?.let { put("persona", it) }
        }
      }
      putJsonArray("prefs") {
        for ((account, p) in prefs.toSortedMap()) addJsonObject {
          put("account", account)
          put("receipts", p.receipts)
          put("typing", p.typing)
          put("presence", p.presence)
          p.mailAlerts?.let { put("mailAlerts", it) }
        }
      }
    }
    try {
      file.parentFile?.mkdirs()
      val t = tmp()
      t.writeBytes(seal.seal(json.toString().toByteArray()))
      // R39.5 · IA-1 · Un colpo solo: se non riesce i permessi di prima restano.
      Files.move(t.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (x: Exception) {
      // F8.126b · La memoria torna a quella del disco: un cambio non scritto non vale.
      records = null
      prefs = HashMap()
      throw x
    }
  }
}
