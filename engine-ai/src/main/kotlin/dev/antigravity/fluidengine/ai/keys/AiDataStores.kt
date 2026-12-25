package dev.antigravity.fluidengine.ai.keys

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.antigravity.fluidengine.ai.provider.SelectionRevision
import dev.antigravity.fluidengine.foundation.setAsideDamaged
import java.io.File
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * I file DataStore dell'assistente (3.0.0). Servono a una cosa: **un file corrotto si butta**.
 *
 * Senza un gestore della corruzione un file illeggibile vuol dire che ogni lettura e ogni scrittura
 * falliscono per sempre — e in silenzio, perche' i chiamanti hanno tutti un `runCatching` — con la
 * cancellazione dei dati dell'app come unico rimedio. Le app se lo erano cucito da sole: aprivano i
 * due file (`ai`, `ai_keys`) con il loro `ReplaceFileCorruptionHandler` e passavano il [DataStore] gia'
 * aperto agli store dell'engine, perche' quelli a `Context` non lo avevano. Adesso ce l'hanno: il
 * costruttore a `Context` di `AiSettingsStore` e di `AiKeyStore` usa [corruptionHandler], e chi
 * vuole un file suo ([AiSettingsStore.open], [AiKeyStore.open], [open]) lo ha uguale.
 *
 * Un file si apre **una volta sola per processo**: due `DataStore` sullo stesso file fanno cadere
 * l'app. Chi gia' apre `ai` e `ai_keys` da se' puo' continuare a farlo (il costruttore che prende il
 * [DataStore] non e' cambiato), ma non deve usare anche quelli a `Context`.
 *
 * R39.5 · E-320 · Prima di ripartire da vuoto, [open] e [of] mettono **accanto** il file rovinato
 * (`<nome>.rovinato-<ora>`, gli ultimi due): `damagedCopiesOf(file)` di `engine-foundation` li elenca.
 */
object AiDataStores {

  /**
   * Un file illeggibile riparte da vuoto: le preferenze tornano ai default, le chiavi vanno reinserite. Non sa quale file
   * e', quindi non lo mette accanto: per quello si apre con [open] o [of].
   */
  fun corruptionHandler(): ReplaceFileCorruptionHandler<Preferences> = ReplaceFileCorruptionHandler { emptyPreferences() }

  /**
   * Apre [file] (che deve finire in `.preferences_pb`) come [DataStore] di preferenze, col gestore
   * della corruzione. [scope] e' quello in cui gira l'I/O: di serie uno proprio, su `Dispatchers.IO`.
   */
  fun open(
    file: File,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler {
      setAsideDamaged(file)
      emptyPreferences()
    },
    scope = scope,
    produceFile = { file },
  )

  private val named = HashMap<String, DataStore<Preferences>>()

  /** R39.5 · Il file di serie [name] dell'app (`files/datastore/<name>.preferences_pb`), aperto una volta per processo. */
  fun of(context: Context, name: String): DataStore<Preferences> = synchronized(named) {
    named.getOrPut(name) { open((context.applicationContext ?: context).preferencesDataStoreFile(name)) }
  }
}

/**
 * DataStore 1.1.1 può finire la pubblicazione dopo la cancellazione di chi aspetta updateData.
 * La revisione appartiene alla singola operazione locale, fino alla risposta del deposito, anche
 * in caso di errore o chiusura. Il chiamante attende in modo cancellabile. La trasformazione
 * (compresi gli eventuali callback) conserva il suo contesto e la sua cancellazione.
 */
private val localWrites = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal suspend fun DataStore<Preferences>.editSelection(
  revision: SelectionRevision,
  update: suspend (MutablePreferences) -> Unit,
) {
  val caller = currentCoroutineContext()
  caller.ensureActive()
  // Conservare la catena degli updateData di AndroidX anche quando l'attesa appartiene a localWrites.
  // Durante la trasformazione la catena contiene anche il deposito corrente. Ripristinare solo il
  // Job e il dispatcher del chiamante, altrimenti il rientro A → B → A può accodarsi dietro se stesso.
  val inherited = caller.minusKey(Job).minusKey(ContinuationInterceptor)
  val transform = (caller[Job] ?: EmptyCoroutineContext) + (caller[ContinuationInterceptor] ?: EmptyCoroutineContext)
  localWrites.async(inherited, start = CoroutineStart.UNDISPATCHED) {
    revision.changing {
      edit { prefs -> withContext(transform) { update(prefs) } }
    }
  }.await()
}
