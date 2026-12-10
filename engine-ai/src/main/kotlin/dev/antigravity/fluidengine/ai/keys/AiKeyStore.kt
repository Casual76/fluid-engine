package dev.antigravity.fluidengine.ai.keys

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.vault.VaultException
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Cosa si sa di una chiave senza leggerla: c'e', e quando e' stata verificata l'ultima volta. */
data class KeyState(val present: Boolean, val verifiedAtMillis: Long?) {
  val verified: Boolean get() = present && verifiedAtMillis != null
}

private val Context.aiKeysStore: DataStore<Preferences> by preferencesDataStore(
  name = "ai_keys",
  corruptionHandler = AiDataStores.corruptionHandler(),
)

/**
 * Le chiavi dei provider IA, cifrate col Keystore e in un file DataStore tutto loro (come
 * `provider_keys`: l'export dei dati puo' escluderlo e basta). La chiave in chiaro non esce mai
 * da un `Flow`: si legge con [key] nel momento in cui serve, e si dimentica.
 *
 * Se il Keystore non riesce piu' a decifrare (telefono ripristinato, chiave invalidata) la voce
 * si cancella e l'utente vede "reinserisci la chiave": meglio di un errore 401 senza spiegazione.
 *
 * Dalla 3.0.0 anche un **file corrotto** si butta (il costruttore a `Context` e [open] usano
 * [AiDataStores.corruptionHandler]): le chiavi vanno reinserite, ma l'app riparte invece di fallire
 * ogni lettura e ogni scrittura per sempre.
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
  }

  val states: Flow<Map<ProviderId, KeyState>> = store.data.map { preferences ->
    ProviderId.entries.associateWith { provider ->
      KeyState(
        present = !preferences[keyOf(provider)].isNullOrBlank(),
        verifiedAtMillis = preferences[verifiedOf(provider)],
      )
    }
  }

  /** Vero se almeno un provider ha una chiave verificata: la condizione per accendere l'assistente. */
  val anyVerified: Flow<Boolean> = states.map { map -> map.values.any { it.verified } }

  suspend fun currentStates(): Map<ProviderId, KeyState> = states.first()

  /**
   * La chiave in chiaro, adesso. Null se manca o se il Keystore non la legge piu' (e allora la toglie), e null anche
   * se il Keystore non risponde adesso (e allora la lascia: si riprova alla prossima richiesta).
   */
  suspend fun key(provider: ProviderId): String? {
    val blob = store.data.first()[keyOf(provider)] ?: return null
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
      set(provider, null)
      return null
    }
    return plain.takeIf { it.isNotBlank() }
  }

  /**
   * Salva (cifrata) o rimuove; una chiave nuova parte non verificata. R38 · P-31c: salva anche l'**impronta** della chiave
   * ([fingerprint]); una chiave **diversa** (o tolta) riparte da [AiKeyBilling.Unknown] (V3-10), la stessa chiave salvata di
   * nuovo tiene la risposta dell'utente. Il confronto e' fra impronte: niente Keystore, quindi niente errori se non risponde.
   */
  suspend fun set(provider: ProviderId, key: String?) {
    val trimmed = key?.trim()
    store.edit { preferences ->
      // `-=` e non `remove`: `remove` restituisce il valore tolto, e su una chiave di tipo
      // primitivo mai scritta prima Kotlin lo spacchetta da null. Salvare la PRIMA chiave di un
      // provider faceva cadere l'app proprio li' (visto sul telefono, 1.0.3).
      if (trimmed.isNullOrEmpty()) {
        preferences -= keyOf(provider)
        preferences -= verifiedOf(provider)
        preferences -= keyPrintOf(provider)
        preferences -= billingOf(provider)
        preferences -= billingPrintOf(provider)
      } else {
        preferences[keyOf(provider)] = cipher.encrypt(trimmed)
        preferences -= verifiedOf(provider)
        // R38 · P-31c: la risposta vale per l'impronta a cui e' stata data: una chiave diversa la fa decadere da sola.
        preferences[keyPrintOf(provider)] = fingerprintOf(provider, trimmed)
      }
    }
  }

  /**
   * R38 · P-31c · L'**impronta** della chiave salvata di [provider]: un riassunto a senso unico (SHA-256 con un prefisso del
   * servizio, i primi 32 caratteri), che non dice niente della chiave e non serve a ricostruirla. «Chiavi» la prende quando
   * fa la domanda della fatturazione e la passa a [setBilling]: se intanto la chiave e' cambiata, la risposta non si scrive
   * sulla chiave nuova. Null senza chiave. Per una chiave salvata prima della R38 (senza impronta) la calcola una volta.
   */
  suspend fun fingerprint(provider: ProviderId): String? {
    val preferences = store.data.first()
    if (preferences[keyOf(provider)].isNullOrBlank()) return null
    preferences[keyPrintOf(provider)]?.let { return it }
    val plain = key(provider) ?: return null
    val print = fingerprintOf(provider, plain)
    store.edit { p -> if (!p[keyOf(provider)].isNullOrBlank() && p[keyPrintOf(provider)] == null) p[keyPrintOf(provider)] = print }
    return store.data.first()[keyPrintOf(provider)]
  }

  /**
   * R38 · P-31c · Lo stato della fatturazione di ogni chiave ([AiKeyBilling]), senza leggere la chiave: vale solo se e' stato
   * dato per la chiave di adesso (le due impronte coincidono). Un servizio senza chiave, senza una risposta, e OpenRouter (il
   * prezzo e' del modello) valgono [AiKeyBilling.Unknown].
   */
  val billings: Flow<Map<ProviderId, AiKeyBilling>> = store.data.map { preferences ->
    ProviderId.entries.associateWith { provider ->
      val current = preferences[keyPrintOf(provider)]
      if (!AiKeyBilling.applies(provider) || preferences[keyOf(provider)].isNullOrBlank() || current == null || preferences[billingPrintOf(provider)] != current) {
        AiKeyBilling.Unknown
      } else {
        AiKeyBilling.of(preferences[billingOf(provider)])
      }
    }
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
    store.edit { preferences ->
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
    store.edit { preferences ->
      if (!preferences[keyOf(provider)].isNullOrBlank()) preferences[verifiedOf(provider)] = atMillis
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
  ): T? {
    var result: T? = null
    store.edit { preferences ->
      val blob = preferences[keyOf(provider)] ?: return@edit
      val matches = try {
        withContext(Dispatchers.IO) { cipher.decrypt(blob) == key }
      } catch (_: VaultException.Unavailable) {
        false
      } catch (_: VaultException.NeedsAuthentication) {
        false
      }
      if (!matches) return@edit
      result = onMatch()
      preferences[verifiedOf(provider)] = atMillis
    }
    return result
  }

  private fun keyOf(provider: ProviderId) = stringPreferencesKey("key_${provider.id}")
  private fun verifiedOf(provider: ProviderId) = longPreferencesKey("verified_${provider.id}")
  private fun billingOf(provider: ProviderId) = stringPreferencesKey("billing_${provider.id}")
  private fun billingPrintOf(provider: ProviderId) = stringPreferencesKey("billing_key_${provider.id}")
  private fun keyPrintOf(provider: ProviderId) = stringPreferencesKey("key_print_${provider.id}")
}
