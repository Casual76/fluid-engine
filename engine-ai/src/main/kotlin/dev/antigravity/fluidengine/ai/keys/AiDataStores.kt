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
import dev.antigravity.fluidengine.foundation.damagedCopiesOf
import dev.antigravity.fluidengine.foundation.eraseFile
import dev.antigravity.fluidengine.foundation.requireKnown
import dev.antigravity.fluidengine.foundation.requireNothingIn
import dev.antigravity.fluidengine.foundation.setAsideDamaged
import java.io.File
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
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
 *
 * R39.5 · E-318 · Se il disco per un istante non risponde, chi legge riceve «vuoto» come prima, e i valori veri appena
 * tornano. Chi scrive aspetta fino a mezzo secondo, poi riceve un errore (`IOException`) e **niente cambia**. Prima la chiave
 * salvata in quel momento restava l'unica.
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
  ): DataStore<Preferences> = SurePreferences(
    file,
    PreferenceDataStoreFactory.create(
      corruptionHandler = ReplaceFileCorruptionHandler {
        setAsideDamaged(file)
        emptyPreferences()
      },
      scope = scope,
      produceFile = { requireKnown(file) },
    ),
    scope.coroutineContext[ContinuationInterceptor] ?: Dispatchers.IO,
  )

  private val named = HashMap<String, DataStore<Preferences>>()

  /** R39.5 · Il file di serie [name] dell'app (`files/datastore/<name>.preferences_pb`), aperto una volta per processo. */
  fun of(context: Context, name: String): DataStore<Preferences> = synchronized(named) {
    val file = (context.applicationContext ?: context).preferencesDataStoreFile(name)
    named.getOrPut(file.absolutePath) { open(file) }
  }

  /**
   * R39.5 · E-320 · Toglie le copie rovinate messe accanto al file di [store] (aperto con [open] o [of]; per un altro non fa
   * niente). Lo chiamano da sé [AiKeyStore.set] senza chiave e gli archivi dei connettori quando se ne toglie uno: quello che la
   * persona ha tolto non deve restare in una copia. Un'app lo chiama anche dal suo «cancella tutto».
   */
  suspend fun eraseDamaged(store: DataStore<Preferences>) {
    val file = (store as? SurePreferences)?.file ?: return
    withContext(Dispatchers.IO) { damagedCopiesOf(file).forEach { eraseFile(it) } }
  }
}

/**
 * R39.5 · E-318 · [inner] senza il suo «vuoto» sbagliato: DataStore crede mai nato un file che il disco adesso non sa trovare,
 * e lo rilegge **a ogni scrittura**. [io] è il filo del disco, lo stesso di [inner].
 */
private class SurePreferences(
  val file: File,
  private val inner: DataStore<Preferences>,
  private val io: CoroutineContext,
) : DataStore<Preferences> {
  @Volatile private var known = false

  // Nel dubbio non si lancia: un'app che raccoglie le chiavi da una schermata oggi non cade, e non deve cominciare adesso.
  override val data: Flow<Preferences> = flow {
    var wait = FirstRetryMillis
    while (!known && !askTheDisk()) {
      if (wait == FirstRetryMillis) emit(emptyPreferences())
      delay(wait)
      wait = (wait * 2).coerceAtMost(MaxRetryMillis)
    }
    emitAll(inner.data)
  }

  override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
    var changing = false
    val once: suspend () -> Preferences = {
      inner.updateData { read ->
        if (read.asMap().isEmpty()) withContext(io) { requireNothingIn(file) }
        changing = true
        transform(read)
      }
    }
    for (pause in WritePauses) {
      try {
        return once()
      } catch (e: IOException) {
        if (changing) throw e // il file si era letto: è la scrittura che non è riuscita (il disco pieno)
      }
      delay(pause)
    }
    return once()
  }

  /** Vero se il disco sa dire se il file c'è: da lì DataStore lo legge, e poi lo tiene in memoria. */
  private suspend fun askTheDisk(): Boolean = withContext(io) {
    try {
      requireKnown(file)
      known = true
    } catch (_: IOException) {
      // Si richiede.
    }
    known
  }

  private companion object {
    const val FirstRetryMillis = 250L
    const val MaxRetryMillis = 60_000L
    val WritePauses = longArrayOf(100L, 400L)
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
