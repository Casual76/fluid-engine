package dev.antigravity.fluidengine.ai.keys

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.StoreRevisions
import dev.antigravity.fluidengine.vault.VaultException
import java.io.File
import java.util.UUID
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Cosa si sa di una chiave senza leggerla: c'e', e quando e' stata verificata l'ultima volta. */
data class KeyState(
  val present: Boolean,
  val verifiedAtMillis: Long?,
  val billing: AiKeyBilling = AiKeyBilling.Unknown,
) {
  constructor(present: Boolean, verifiedAtMillis: Long?) : this(present, verifiedAtMillis, AiKeyBilling.Unknown)
  fun copy(present: Boolean = this.present, verifiedAtMillis: Long? = this.verifiedAtMillis) =
    KeyState(present, verifiedAtMillis, billing)

  val verified: Boolean get() = present && verifiedAtMillis != null
}

private val Context.aiKeysStore: DataStore<Preferences> get() = AiDataStores.of(this, "ai_keys")

/**
 * Le chiavi dei provider IA, cifrate col Keystore e in un file DataStore tutto loro (come
 * `provider_keys`: l'export dei dati puo' escluderlo e basta). La chiave in chiaro non esce mai
 * da un `Flow`: si legge con [key] nel momento in cui serve, e si dimentica.
 *
 * Se il Keystore non riesce piu' a decifrare (telefono ripristinato, chiave invalidata) l'utente vede
 * "reinserisci la chiave": meglio di un errore 401 senza spiegazione. R39.5 · E-315 · **Leggere non cancella**: la voce
 * sembra mancare finche' l'app e' aperta, ma sul disco resta. Se era un guasto, torna. La sostituisce o la toglie [set].
 *
 * Dalla 3.0.0 anche un **file corrotto** si lascia (il costruttore a `Context` e [open] passano da
 * [AiDataStores], che dalla R39.5 lo mette accanto): le chiavi vanno reinserite, ma l'app riparte invece
 * di fallire ogni lettura e ogni scrittura per sempre.
 */
class AiKeyStore(
  private val store: DataStore<Preferences>,
  private val cipher: SecretCipher,
) {

  constructor(context: Context, cipher: SecretCipher = KeystoreCipher()) : this(context.aiKeysStore, cipher)

  companion object {
    /**
     * Le chiavi in un file scelto dall'app (3.0.0), che deve finire in `.preferences_pb`: stesso
     * file di prima per chi l'aveva gia' ([AiDataStores.open]), con la corruzione gestita. Una volta
     * sola per file e per processo.
     */
    fun open(
      file: File,
      cipher: SecretCipher = KeystoreCipher(),
      scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ): AiKeyStore = AiKeyStore(AiDataStores.open(file, scope), cipher)

    /** Per file e non per oggetto: chi usa le chiavi e chi le mostra sono spesso due. */
    private val unreadables = WeakHashMap<DataStore<Preferences>, MutableStateFlow<Map<ProviderId, String>>>()
  }

  /** R39.5 · E-315 · Le voci che questo processo non e' riuscito a decifrare, col loro testo cifrato. */
  private val unreadable = synchronized(unreadables) { unreadables.getOrPut(store) { MutableStateFlow(emptyMap()) } }

  /** Il file come lo vede chi guarda: senza le voci che non si aprono. */
  private val readable: Flow<Preferences> = combine(store.data, unreadable) { preferences, lost ->
    val gone = lost.filter { (provider, blob) -> preferences[keyOf(provider)] == blob }.keys
    if (gone.isEmpty()) preferences else preferences.toMutablePreferences().apply { gone.forEach { forget(it) } }.toPreferences()
  }

  internal val revisions = StoreRevisions.of(AiKeyStore::class.java)

  private suspend fun edit(provider: ProviderId, update: suspend (MutablePreferences) -> Unit) {
    store.editSelection(revisions.provider.getValue(provider), update)
  }

  val states: Flow<Map<ProviderId, KeyState>> = readable.map { preferences ->
    ProviderId.entries.associateWith { provider ->
      KeyState(
        present = !preferences[keyOf(provider)].isNullOrBlank(),
        verifiedAtMillis = preferences[verifiedOf(provider)],
        billing = preferences.billingFor(provider),
      )
    }
  }

  /** Comprende anche le chiavi per la sola voce. Per la chat usare la selezione della fabbrica. */
  val anyVerified: Flow<Boolean> = states.map { map -> map.values.any { it.verified } }

  suspend fun currentStates(): Map<ProviderId, KeyState> = states.first()

  /**
   * La chiave in chiaro, adesso. Null se manca, se il Keystore non la legge piu' (e allora in [states] non c'e'), e null
   * anche se il Keystore non risponde adesso (e allora in [states] resta). Sul disco resta sempre: si riprova alla prossima
   * richiesta.
   */
  suspend fun key(provider: ProviderId): String? = snapshot(provider)?.value

  /** Mai in un flusso o in una data class con toString generato. */
  internal class Snapshot(
    val value: String,
    val fingerprint: String,
    val verifiedAt: Long?,
    val verification: String?,
    val billing: AiKeyBilling,
    val catalogOrigin: String?,
  ) {
    constructor(value: String, fingerprint: String, verifiedAt: Long?, verification: String?, billing: AiKeyBilling) :
      this(value, fingerprint, verifiedAt, verification, billing, null)
  }

  internal suspend fun snapshot(provider: ProviderId): Snapshot? = snapshot(provider, null)

  internal suspend fun snapshot(provider: ProviderId, series: String?): Snapshot? {
    val revision = store.data.first()
    val blob = revision[keyOf(provider)] ?: return null
    // Il Keystore blocca (millisecondi, decine con StrongBox): mai sul thread principale (F8.23).
    val plain = try {
      withContext(Dispatchers.IO) { cipher.decrypt(blob) }
    } catch (e: VaultException.Unavailable) {
      // R2 · Un errore passeggero del Keystore: niente chiave per questa volta, ma non si butta (e non si cade).
      return null
    } catch (e: VaultException.NeedsAuthentication) {
      return null
    }
    if (plain == null) {
      // Vale per questo testo cifrato: una chiave nuova, salvata intanto, si vede.
      unreadable.update { it + (provider to blob) }
      return null
    }
    unreadable.update { it - provider }
    if (plain.isBlank()) return null
    val fingerprint = fingerprintOf(provider, plain)
    val saved = revision[keyPrintOf(provider)]
    if (saved != null && saved != fingerprint) return null
    var token = revision[verificationOf(provider)]
    if (saved == null || token == null) {
      // Migrazione della voce storica, solo se è ancora la stessa letta prima della decifratura.
      edit(provider) { p ->
        if (p[keyOf(provider)] != blob || p[verifiedOf(provider)] != revision[verifiedOf(provider)] ||
          p[verificationOf(provider)] != token) return@edit
        if (p[keyPrintOf(provider)] == null) p[keyPrintOf(provider)] = fingerprint
        if (token == null) {
          token = UUID.randomUUID().toString()
          p[verificationOf(provider)] = checkNotNull(token)
          p -= catalogOriginOf(provider)
        }
      }
    }
    if (token == null) return null
    val origin = series?.let {
      revision[catalogOriginOf(provider)]?.takeIf { it.startsWith("$series:") } ?: "$series:$token"
    }
    val snapshot = Snapshot(plain, fingerprint, revision[verifiedOf(provider)], token, revision.billingFor(provider), origin)
    val current = store.data.first()
    return snapshot.takeIf {
      if (series == null) current.matches(provider, it) else current.sameCatalog(provider, it)
    }
  }

  private fun Preferences.sameKey(provider: ProviderId, snapshot: Snapshot): Boolean =
    !this[keyOf(provider)].isNullOrBlank() && this[keyPrintOf(provider)] == snapshot.fingerprint

  // Un 401 può revocare solo la conferma esatta. Un client deve anche conservare la stessa fatturazione.
  private fun Preferences.sameVerification(provider: ProviderId, snapshot: Snapshot): Boolean =
    sameKey(provider, snapshot) && this[verifiedOf(provider)] == snapshot.verifiedAt &&
      this[verificationOf(provider)] == snapshot.verification

  private fun Preferences.matches(provider: ProviderId, snapshot: Snapshot): Boolean =
    sameVerification(provider, snapshot) && billingFor(provider) == snapshot.billing

  internal suspend fun verificationRevision(provider: ProviderId): String? =
    store.data.first()[verificationOf(provider)]

  internal suspend fun isCurrent(provider: ProviderId, snapshot: Snapshot): Boolean =
    store.data.first().matches(provider, snapshot)

  /**
   * Solo per la pubblicazione, con il successivo confronto del turno sotto il mutex del catalogo.
   * Le conferme coordinate conservano la stessa origine. Un cambio esterno la interrompe anche a
   * parità di chiave e istante. Elenco e attese dipendono dalla credenziale. La dichiarazione
   * dell'utente può cambiare durante il GET e il risultato non deve sostituirla né andare perso.
   */
  private fun Preferences.sameCatalog(provider: ProviderId, snapshot: Snapshot): Boolean =
    sameVerification(provider, snapshot) || (snapshot.catalogOrigin != null &&
      this[catalogOriginOf(provider)] == snapshot.catalogOrigin && this[verifiedOf(provider)] != null &&
      sameKey(provider, snapshot))

  internal suspend fun commitIfCurrent(provider: ProviderId, snapshot: Snapshot, save: suspend () -> Unit): Boolean =
    commitCatalog(provider, snapshot) { save() }

  internal suspend fun commitCatalog(provider: ProviderId, snapshot: Snapshot, save: suspend (String?) -> Unit): Boolean {
    var committed = false
    store.edit { p ->
      if (p.sameCatalog(provider, snapshot)) {
        save(p[verificationOf(provider)])
        committed = true
      }
    }
    return committed
  }

  internal suspend fun invalidate(provider: ProviderId, snapshot: Snapshot) = invalidate(provider, snapshot) { true }

  internal suspend fun invalidate(provider: ProviderId, snapshot: Snapshot, current: () -> Boolean) {
    edit(provider) { p ->
      if (p.sameVerification(provider, snapshot) && current()) {
        p -= verifiedOf(provider)
        p -= catalogOriginOf(provider)
        p[verificationOf(provider)] = UUID.randomUUID().toString()
      }
    }
  }

  /**
   * Salva (cifrata) o rimuove; una chiave nuova parte non verificata. R38 · P-31c: salva anche l'**impronta** della chiave
   * ([fingerprint]); una chiave **diversa** (o tolta) riparte da [AiKeyBilling.Unknown] (V3-10), la stessa chiave salvata di
   * nuovo tiene la risposta dell'utente. Il confronto e' fra impronte: niente Keystore, quindi niente errori se non risponde.
   */
  suspend fun set(provider: ProviderId, key: String?) {
    val trimmed = key?.trim()
    edit(provider) { preferences ->
      // `-=` e non `remove`: `remove` restituisce il valore tolto, e su una chiave di tipo
      // primitivo mai scritta prima Kotlin lo spacchetta da null. Salvare la PRIMA chiave di un
      // provider faceva cadere l'app proprio li' (visto sul telefono, 1.0.3).
      preferences -= catalogOriginOf(provider)
      if (trimmed.isNullOrEmpty()) {
        preferences.forget(provider)
      } else {
        val print = fingerprintOf(provider, trimmed)
        if (preferences[keyPrintOf(provider)] != print) {
          preferences -= billingOf(provider)
          preferences -= billingPrintOf(provider)
        }
        // R39.5 · E-315 · La trasformazione gira sul filo di chi chiama, spesso quello principale, e il Keystore può far aspettare.
        preferences[keyOf(provider)] = withContext(Dispatchers.IO) { cipher.encrypt(trimmed) }
        preferences -= verifiedOf(provider)
        // Anche una voce ancora da verificare ha un'identità. Rimuovere e reinserire crea una nuova voce.
        preferences[verificationOf(provider)] = UUID.randomUUID().toString()
        // R38 · P-31c: la risposta vale per l'impronta a cui e' stata data: una chiave diversa la fa decadere da sola.
        preferences[keyPrintOf(provider)] = print
      }
    }
    unreadable.update { it - provider }
    // R39.5 · E-320 · Tolta vuol dire tolta: anche dalle copie di un file che si era rovinato.
    if (trimmed.isNullOrEmpty()) AiDataStores.eraseDamaged(store)
  }

  private fun MutablePreferences.forget(provider: ProviderId) {
    this -= keyOf(provider)
    this -= verifiedOf(provider)
    this -= verificationOf(provider)
    this -= catalogOriginOf(provider)
    this -= keyPrintOf(provider)
    this -= billingOf(provider)
    this -= billingPrintOf(provider)
  }

  /**
   * R38 · P-31c · L'**impronta** della chiave salvata di [provider]: un riassunto a senso unico (SHA-256 con un prefisso del
   * servizio, i primi 32 caratteri), che non dice niente della chiave e non serve a ricostruirla. «Chiavi» la prende quando
   * fa la domanda della fatturazione e la passa a [setBilling]: se intanto la chiave e' cambiata, la risposta non si scrive
   * sulla chiave nuova. Null senza chiave. Per una chiave salvata prima della R38 (senza impronta) la calcola una volta.
   */
  suspend fun fingerprint(provider: ProviderId): String? {
    val preferences = readable.first()
    if (preferences[keyOf(provider)].isNullOrBlank()) return null
    preferences[keyPrintOf(provider)]?.let { return it }
    return snapshot(provider)?.fingerprint
  }

  /**
   * R38 · P-31c · Lo stato della fatturazione di ogni chiave ([AiKeyBilling]), senza leggere la chiave: vale solo se e' stato
   * dato per la chiave di adesso (le due impronte coincidono). Un servizio senza chiave, senza una risposta, e OpenRouter (il
   * prezzo e' del modello) valgono [AiKeyBilling.Unknown].
   */
  val billings: Flow<Map<ProviderId, AiKeyBilling>> = readable.map { preferences ->
    ProviderId.entries.associateWith { preferences.billingFor(it) }
  }

  private fun Preferences.billingFor(provider: ProviderId): AiKeyBilling {
    val current = this[keyPrintOf(provider)]
    if (!AiKeyBilling.applies(provider) || this[keyOf(provider)].isNullOrBlank() ||
      current == null || this[billingPrintOf(provider)] != current) return AiKeyBilling.Unknown
    return AiKeyBilling.of(this[billingOf(provider)])
  }

  /** R38 · P-31c · Lo stato della fatturazione della chiave di [provider], adesso. */
  suspend fun billing(provider: ProviderId): AiKeyBilling = billings.first()[provider] ?: AiKeyBilling.Unknown

  /**
   * R38 · P-31c · Salva la risposta dell'utente in «Chiavi» per la chiave di [provider] (Gemini o Groq) **la cui impronta e'
   * [fingerprint]** (presa con [fingerprint] quando si e' fatta la domanda). Vero se scritta; falso senza una chiave, per
   * OpenRouter (lo stato non vale) o se la chiave nel frattempo e' cambiata. [AiKeyBilling.Unknown] cancella la risposta.
   */
  suspend fun setBilling(provider: ProviderId, billing: AiKeyBilling, fingerprint: String): Boolean {
    if (!AiKeyBilling.applies(provider)) return false
    var written = false
    edit(provider) { preferences ->
      if (preferences[keyOf(provider)].isNullOrBlank() || preferences[keyPrintOf(provider)] != fingerprint) return@edit
      if (billing == AiKeyBilling.Unknown) {
        preferences -= billingOf(provider)
        preferences -= billingPrintOf(provider)
      } else {
        preferences[billingOf(provider)] = billing.id
        preferences[billingPrintOf(provider)] = fingerprint
      }
      written = true
    }
    return written
  }

  /** L'impronta di [key] per [provider]: SHA-256 di «fluidengine.ai.key|servizio|chiave», i primi 32 caratteri esadecimali. */
  private fun fingerprintOf(provider: ProviderId, key: String): String =
    java.security.MessageDigest.getInstance("SHA-256").digest("fluidengine.ai.key|${provider.id}|$key".toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }.take(32)

  /** Segna verificata la chiave presente senza confrontarla con quella usata per la verifica. */
  suspend fun markVerified(provider: ProviderId, atMillis: Long) {
    edit(provider) { preferences ->
      if (!preferences[keyOf(provider)].isNullOrBlank()) preferences.verify(provider, atMillis)
    }
  }

  /** Segna la verifica solo se [key] corrisponde alla chiave salvata. Restituisce `true` se accettata. */
  suspend fun markVerified(provider: ProviderId, key: String, atMillis: Long): Boolean =
    markVerified(provider, key, atMillis) {} != null

  /** Serializza le scritture locali di [onMatch] con [set]. Le chiamate di rete vanno fatte prima. */
  internal suspend fun <T : Any> markVerified(
    provider: ProviderId,
    key: String,
    atMillis: Long,
    onMatch: suspend () -> T,
  ): T? = markVerified(provider, key, atMillis, null, onMatch)

  internal suspend fun <T : Any> markVerified(
    provider: ProviderId,
    key: String,
    atMillis: Long,
    expected: Snapshot?,
    onMatch: suspend () -> T,
  ): T? = verifyCatalog(provider, key, atMillis, expected) { onMatch() }

  internal suspend fun <T : Any> verifyCatalog(
    provider: ProviderId,
    key: String,
    atMillis: Long,
    expected: Snapshot?,
    onMatch: suspend (String) -> T,
  ): T? {
    var result: T? = null
    edit(provider) { preferences ->
      if (expected != null && !preferences.sameCatalog(provider, expected)) return@edit
      val blob = preferences[keyOf(provider)] ?: return@edit
      val matches = try {
        withContext(Dispatchers.IO) { cipher.decrypt(blob) == key }
      } catch (_: VaultException.Unavailable) {
        false
      } catch (_: VaultException.NeedsAuthentication) {
        false
      }
      if (!matches) return@edit
      val revision = UUID.randomUUID().toString()
      result = onMatch(revision)
      preferences.verify(provider, atMillis, revision, expected?.catalogOrigin)
    }
    return result
  }

  private fun MutablePreferences.verify(
    provider: ProviderId, atMillis: Long, revision: String = UUID.randomUUID().toString(), origin: String? = null,
  ) {
    this[verifiedOf(provider)] = atMillis
    // Due verifiche della stessa chiave possono terminare nello stesso millisecondo.
    this[verificationOf(provider)] = revision
    if (origin != null) this[catalogOriginOf(provider)] = origin else this -= catalogOriginOf(provider)
  }

  private fun catalogOriginOf(provider: ProviderId) = stringPreferencesKey("catalog_origin_${provider.id}")

  private fun verificationOf(provider: ProviderId) = stringPreferencesKey("verification_${provider.id}")
  private fun keyOf(provider: ProviderId) = stringPreferencesKey("key_${provider.id}")
  private fun verifiedOf(provider: ProviderId) = longPreferencesKey("verified_${provider.id}")
  private fun billingOf(provider: ProviderId) = stringPreferencesKey("billing_${provider.id}")
  private fun billingPrintOf(provider: ProviderId) = stringPreferencesKey("billing_key_${provider.id}")
  private fun keyPrintOf(provider: ProviderId) = stringPreferencesKey("key_print_${provider.id}")
}
