package dev.antigravity.fluidengine.vault

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/**
 * Un **DataStore intero cifrato** in una sezione «solo telefono»: lo stesso `DataStore<T>` di Jetpack, con lo stesso
 * `Serializer<T>` dell'app, ma il file sul disco è cifrato tutto con la chiave della sezione (AES-256-GCM, una chiave
 * derivata per file). Il file sta fuori dal backup, nella cartella della sezione.
 *
 * Uno per file e per processo, come vuole DataStore: chiamarla due volte con lo stesso nome dà lo stesso fino a
 * [VaultSection.reset]. Il ripristino chiude i DataStore della sezione: le vecchie istanze non si possono più usare.
 * Dopo il ripristino, chiedere di nuovo il DataStore per aprirlo vuoto.
 *
 * **Solo per [VaultAccess.Device], senza `whileUnlocked`.** Un DataStore tiene in memoria i dati letti finché vive, e una
 * sezione all'impronta o «solo a telefono sbloccato» deve dimenticarli quando si richiude (allo schermo spento, R2): lì
 * servono [VaultSection.values] o [VaultFile]. Chiederlo lì è un `IllegalArgumentException`.
 *
 * Un file che non si decifra (toccato, o di un'altra chiave) diventa `CorruptionException`: con [corruptionHandler] si
 * riparte dal valore che dà lui.
 *
 * **Un guasto che passa** (il disco o il Keystore che non rispondono per un istante) non è un file rovinato: esce dal
 * `Flow` e da `updateData` come [IOException], con la [VaultException.Unavailable] come causa (R39.5: prima usciva quella,
 * che non è una `IOException`, e chi ne aspettava una cadeva). Il file e il [corruptionHandler] non si toccano, e la
 * lettura dopo riprova.
 *
 * **Prima del primo sblocco** dopo l'accensione (R38 · K-08) la prima lettura o scrittura dà
 * [VaultException.UserLocked] e non legge niente: un file che sembra mancare darebbe il valore di serie, e la prima
 * scrittura dopo lo sblocco lo metterebbe al posto dei dati veri. Il DataStore resta buono e dopo lo sblocco li legge.
 *
 * @throws IllegalStateException se il ripristino è ancora in corso.
 */
fun <T> VaultSection.dataStore(
  fileName: String,
  serializer: Serializer<T>,
  corruptionHandler: ReplaceFileCorruptionHandler<T>? = null,
  migrations: List<DataMigration<T>> = emptyList(),
  scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
): DataStore<T> {
  requireDeviceSection()
  val target = dataStoreFile(fileName)
  return dataStores.getOrCreate(target, scope) { storeScope ->
    DataStoreFactory.create(
      serializer = EncryptedSerializer(this, serializer, fileName),
      corruptionHandler = corruptionHandler,
      migrations = migrations,
      scope = storeScope,
      // R38 · K-08 E1 · Prima del file: prima del primo sblocco «non c'è» vorrebbe dire «vuoto». DataStore lo chiede alla
      // prima lettura e, se lancia, lo richiede alla successiva.
      produceFile = { asStoreError { requireDataDir(target) }; target },
    )
  }
}

/**
 * Le **Preferences** di DataStore, cifrate in una sezione «solo telefono»: le stesse chiavi (`stringPreferencesKey`…)
 * e lo stesso `edit { }`, con il file cifrato. Vedi [dataStore].
 */
fun VaultSection.preferencesDataStore(
  fileName: String,
  corruptionHandler: ReplaceFileCorruptionHandler<Preferences>? = null,
  migrations: List<DataMigration<Preferences>> = emptyList(),
  scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
): DataStore<Preferences> {
  requireDeviceSection()
  val target = dataStoreFile("$fileName.preferences_pb")
  return dataStores.getOrCreate(target, scope) { storeScope ->
    PreferenceDataStoreFactory.create(
      storage = OkioStorage(
        fileSystem = FileSystem.SYSTEM,
        serializer = EncryptedOkioSerializer(this, PreferencesSerializer, "$fileName.preferences_pb"),
        producePath = { asStoreError { requireDataDir(target) }; target.toOkioPath() },
      ),
      corruptionHandler = corruptionHandler,
      migrations = migrations,
      scope = storeScope,
    )
  }
}

/**
 * R39.5 · Un «adesso non si può» della cassaforte, detto a DataStore nella sua lingua ([IOException]). Prima del primo
 * sblocco resta [VaultException.UserLocked], com'è dalla R38 (K-08): chi lo aspetta lo riconosce dal tipo.
 */
private inline fun <T> asStoreError(block: () -> T): T = try {
  block()
} catch (e: VaultException.UserLocked) {
  throw e
} catch (e: VaultException.Unavailable) {
  throw IOException("la cassaforte adesso non risponde: ${e.message}", e)
}

private fun VaultSection.requireDeviceSection() {
  val device = access as? VaultAccess.Device
  require(device != null) {
    "un DataStore tiene i dati in memoria: in una sezione all'impronta usa values o file (sezione «$name»)"
  }
  // R2 · Allo schermo spento la chiave esce, ma la copia in chiaro del DataStore resterebbe, e un lavoro in sottofondo
  // la leggerebbe ancora: la promessa di `whileUnlocked` non varrebbe.
  require(!device.whileUnlocked) {
    "un DataStore tiene i dati in chiaro in memoria anche a schermo spento: in una sezione «solo a telefono sbloccato» " +
      "usa values o file (sezione «$name»)"
  }
}

private fun VaultSection.dataStoreFile(fileName: String): File {
  require(fileName.isNotEmpty() && fileName.all { it.isLetterOrDigit() || it in "._-" } && !fileName.startsWith(".")) {
    "nome di file non valido: «$fileName»"
  }
  return File(File(dir, "datastore"), "$fileName.fv")
}

/** I DataStore e il ripristino della loro sezione condividono lo stesso registro. */
internal class VaultDataStores {
  private val stores = HashMap<File, SectionDataStore<*>>()
  private val resetMutex = Mutex()
  private var resetting = false

  @Suppress("UNCHECKED_CAST")
  fun <T> getOrCreate(
    target: File,
    scope: CoroutineScope,
    create: (CoroutineScope) -> DataStore<T>,
  ): DataStore<T> = synchronized(stores) {
    check(!resetting) { "la sezione si sta ripristinando" }
    stores.getOrPut(target) {
      val job = SupervisorJob(scope.coroutineContext[Job])
      try {
        SectionDataStore(create(CoroutineScope(scope.coroutineContext + job)), job)
      } catch (e: Exception) {
        job.cancel()
        throw e
      }
    } as DataStore<T>
  }

  suspend fun reset(erase: suspend () -> Unit) = resetMutex.withLock {
    // Una volta chiusi gli store si termina il ripristino, anche se chi lo ha chiesto si ferma.
    withContext(NonCancellable) {
      val oldStores = synchronized(stores) {
        resetting = true
        stores.values.toList().also { stores.clear() }
      }
      try {
        oldStores.forEach { it.job.cancel() }
        oldStores.forEach { it.closed.await() }
        erase()
      } finally {
        synchronized(stores) { resetting = false }
      }
    }
  }

  private class SectionDataStore<T>(private val store: DataStore<T>, val job: Job) : DataStore<T> {
    // DataStore rilascia il file nella sua callback di completamento, registrata prima di questa.
    val closed = CompletableDeferred<Unit>().also { done -> job.invokeOnCompletion { done.complete(Unit) } }

    override val data = store.data
      .onStart { job.ensureActive() }
      .onEach { job.ensureActive() }

    override suspend fun updateData(transform: suspend (t: T) -> T): T {
      job.ensureActive()
      val result = store.updateData { current ->
        job.ensureActive()
        transform(current).also { job.ensureActive() }
      }
      job.ensureActive()
      return result
    }
  }
}

/** Cifra e decifra tutto il contenuto: il `Serializer` dell'app vede solo il chiaro. */
private class EncryptedSerializer<T>(
  private val section: VaultSection,
  private val inner: Serializer<T>,
  fileName: String,
) : Serializer<T> {
  private val codec = DataStoreCodec(section, fileName)
  override val defaultValue: T get() = inner.defaultValue

  override suspend fun readFrom(input: InputStream): T {
    val plain = codec.decrypt(input.readBytes())
    return try {
      inner.readFrom(plain.inputStream())
    } finally {
      plain.fill(0)
    }
  }

  override suspend fun writeTo(t: T, output: OutputStream) {
    val buffer = java.io.ByteArrayOutputStream()
    inner.writeTo(t, buffer)
    val plain = buffer.toByteArray()
    try {
      output.write(codec.encrypt(plain))
    } finally {
      plain.fill(0)
    }
  }
}

/** Come [EncryptedSerializer], per i serializzatori Okio (quello delle Preferences). */
private class EncryptedOkioSerializer<T>(
  private val section: VaultSection,
  private val inner: OkioSerializer<T>,
  fileName: String,
) : OkioSerializer<T> {
  private val codec = DataStoreCodec(section, fileName)
  override val defaultValue: T get() = inner.defaultValue

  override suspend fun readFrom(source: BufferedSource): T {
    val plain = codec.decrypt(source.readByteArray())
    return try {
      inner.readFrom(Buffer().write(plain))
    } finally {
      plain.fill(0)
    }
  }

  override suspend fun writeTo(t: T, sink: BufferedSink) {
    val buffer = Buffer()
    inner.writeTo(t, buffer)
    val plain = buffer.readByteArray()
    try {
      sink.write(codec.encrypt(plain))
    } finally {
      plain.fill(0)
    }
  }
}

private class DataStoreCodec(private val section: VaultSection, fileName: String) {
  private val info = "fluid-vault/v1/datastore/$fileName".toByteArray(Charsets.UTF_8)
  private val associated = "fluid-vault/v1/${section.vaultName}/${section.name}/datastore/$fileName".toByteArray(Charsets.UTF_8)

  suspend fun encrypt(plain: ByteArray): ByteArray = asStoreError {
    section.withKey { key ->
      val fileKey = VaultCrypto.hkdf(key, ByteArray(0), info)
      try {
        Header + VaultCrypto.seal(fileKey, plain, Header + associated)
      } finally {
        fileKey.fill(0)
      }
    }
  }

  suspend fun decrypt(stored: ByteArray): ByteArray {
    if (stored.size < Header.size || !stored.copyOfRange(0, Header.size).contentEquals(Header)) {
      throw CorruptionException("non è un DataStore della cassaforte")
    }
    return try {
      asStoreError {
        // R39.5 · E-318 · Il file c'è e la sezione no: non nasce per leggerlo, la sua scheda è quella che non si vede.
        section.withExistingKey(absent = { throw VaultDisk.unsure("il DataStore c'è, la scheda della sezione no") }) { key, _ ->
          val fileKey = VaultCrypto.hkdf(key, ByteArray(0), info)
          try {
            VaultCrypto.open(fileKey, stored.copyOfRange(Header.size, stored.size), Header + associated)
          } finally {
            fileKey.fill(0)
          }
        }
      }
    } catch (e: VaultException.Corrupt) {
      throw CorruptionException("DataStore cifrato non valido", e)
    } catch (e: VaultException.Invalidated) {
      throw CorruptionException("la chiave del DataStore non vale più: ${e.reason}", e)
    }
  }

  private companion object {
    val Header = byteArrayOf(0x46, 0x56, 0x01, 0x02) // "FV", versione 1, DataStore
  }
}
