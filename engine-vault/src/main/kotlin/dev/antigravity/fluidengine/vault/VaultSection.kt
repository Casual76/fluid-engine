package dev.antigravity.fluidengine.vault

import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Una sezione della cassaforte: una chiave dei dati sua (256 bit casuali), chiusa da una chiave del Keystore, e tutto
 * quello che ci sta dentro: [values], i file ([file]), i DataStore ([dataStore], [preferencesDataStore]) e i byte
 * sigillati a mano ([seal], [open]).
 *
 * **Come sta chiusa** (la «busta», come il portachiavi di Tink e le chiavi di Signal):
 * - [VaultAccess.Device]: la chiave dei dati è chiusa da una chiave AES del Keystore senza autenticazione, StrongBox
 *   quando c'è. Si apre da sola al primo uso e resta in memoria finché l'app vive (o fino allo schermo spento, con
 *   `whileUnlocked`).
 * - [VaultAccess.Biometric]: la chiave dei dati è chiusa da una coppia RSA del Keystore la cui privata chiede l'impronta
 *   forte a ogni uso (e un'impronta aggiunta la invalida), e una seconda volta per la riserva: una coppia che lavora per
 *   30 s dopo il codice del telefono ([VaultReserve.DeviceCredential]), o il segreto dell'app chiuso da una chiave del
 *   Keystore ([VaultReserve.AppSecret]). Si chiude con la pubblica: la sezione nasce, e dopo un'impronta aggiunta si
 *   rifà la chiave, senza un secondo dialogo.
 *
 * Aperta, la chiave dei dati sta in memoria e si richiude da sola dopo [VaultAccess.Biometric.relockAfter] senza usarla,
 * allo schermo spento e con [lock]. Ogni dato ha una chiave derivata sua (HKDF) e porta i suoi dati associati.
 *
 * **Quando nasce** (R39.5 · E-318). Alla prima scrittura, o con [unlock]: **una lettura non crea niente**, e di una
 * sezione mai nata rende vuoto. Nasce solo se la sua scheda manca di sicuro e nella sua cartella non c'è nessun dato. Se
 * il disco non sa dire se la scheda c'è, o se ci sono dei dati senza scheda, ogni lettura e scrittura dà
 * [VaultException.Unavailable] e non cambia niente: di solito al tentativo dopo la scheda si vede di nuovo. Una scheda
 * persa davvero lascia dei dati che nessuno può più aprire: si riparte con [reset], che è una scelta della persona. Le
 * chiavi trovate nel Keystore non si tolgono mai: la sezione nasce con un nome di chiave libero.
 */
class VaultSection internal constructor(
  private val vault: FluidVault,
  /** Il nome della sezione. */
  val name: String,
  /** Chi la apre. */
  val access: VaultAccess,
) {
  private val mutex = Mutex()

  @Volatile private var dataKey: ByteArray? = null

  @Volatile private var deadline: Long = Long.MAX_VALUE
  private var timer: Job? = null

  /** R39.5 · E-315 · L'ultima volta la chiave del Keystore non ha aperto la sezione: [reset] la riprova prima di buttare. */
  @Volatile private var keyFailed = false
  private val _state = MutableStateFlow<VaultSectionState>(VaultSectionState.Closed)

  /**
   * F8.32 · Le letture aperte che si fermano alla chiusura ([VaultFile.openChannel], [VaultFile.openInputStream],
   * [VaultFile.openFileDescriptor]). [epoch] cresce a ogni chiusura: una lettura nata con una chiave presa prima di una
   * chiusura non si registra più (la chiusura non l'avrebbe vista).
   */
  private val readers = LinkedHashSet<VaultOpenReader>()
  @Volatile private var epoch: Long = 0

  /** La cartella dei dati della sezione (fuori dal backup, come tutta la cassaforte). Al primo uso (R38 · K-08). */
  internal val dir: File by lazy { File(vault.dir, name) }
  private val recordFile by lazy { File(vault.dir, "$name.key") }
  /** Le frasi pronte della sua cassaforte. */
  val labels: VaultLabels get() = vault.labels
  internal val vaultName: String get() = vault.name
  /** Il filo del disco della sua cassaforte. */
  internal val io: kotlinx.coroutines.CoroutineDispatcher get() = vault.io

  internal val dataStores = VaultDataStores()

  /** R38 · K-08 E1 · [VaultException.UserLocked] prima del primo sblocco dopo l'accensione (vedi [FluidVault]). */
  internal fun requireUserUnlocked() = vault.requireUserUnlocked()

  /** Lo stato della sezione: chiusa, aperta (fino a quando), persa. */
  val state: StateFlow<VaultSectionState> = _state.asStateFlow()

  /** Vero se la chiave dei dati è in memoria adesso. */
  val isOpen: Boolean get() = dataKey != null && vault.clock() < deadline

  /** I valori della sezione: testi e byte per nome, cifrati in un file solo. */
  val values: VaultValues by lazy { VaultValues(this) }

  private val files = HashMap<String, VaultFile>()

  /** Il file cifrato [fileName] della sezione (lettere, cifre, `.`, `-`, `_`). */
  fun file(fileName: String): VaultFile = synchronized(files) {
    files.getOrPut(fileName) { VaultFile(this, fileName) }
  }

  // --- aprire e chiudere ------------------------------------------------------------------------------------------

  /**
   * Apre la sezione. Per [VaultAccess.Device] non chiede niente (e non serve chiamarla: il primo uso la apre). Per
   * [VaultAccess.Biometric] mostra il dialogo dell'impronta con [authenticator]; se l'impronta non va, o la persona
   * sceglie la riserva, passa alla riserva:
   * - il codice del telefono: un secondo dialogo, e se l'impronta era cambiata la chiave si rifà da sola;
   * - il segreto dell'app: [VaultUnlock.NeedsSecret], e l'app lo chiede e chiama [unlockWithSecret].
   *
   * La prima volta la sezione nasce, vuota e aperta, senza dialogo.
   */
  suspend fun unlock(
    authenticator: VaultAuthenticator,
    prompt: VaultPrompt = VaultPrompt(vault.labels.unlockTitle),
  ): VaultUnlock = try {
    unlockSafely(authenticator, prompt)
  } catch (e: VaultException) {
    e.toUnlock()
  } catch (e: GeneralSecurityException) {
    // Un errore del Keystore che non ha un nome nostro: mai un'app che si chiude.
    VaultUnlock.Unavailable(VaultUnavailability.KeystoreError)
  } catch (e: ProviderException) {
    VaultUnlock.Unavailable(VaultUnavailability.KeystoreError)
  } catch (e: IOException) {
    // R2 · La scheda della sezione non si legge (un errore del disco): un esito, «riprova fra poco», non un'eccezione
    // che fa cadere chi chiama (`FluidVaultContent` la lanciava in uno scope di composizione).
    VaultUnlock.Unavailable(VaultUnavailability.KeystoreError)
  }

  private suspend fun unlockSafely(authenticator: VaultAuthenticator, prompt: VaultPrompt): VaultUnlock {
    val biometric = access as? VaultAccess.Biometric ?: return try {
      withKey { }
      VaultUnlock.Opened()
    } catch (e: VaultException) {
      e.toUnlock()
    }
    if (isOpen) {
      touch()
      return VaultUnlock.Opened()
    }
    return mutex.withLock {
      if (isOpen) return@withLock VaultUnlock.Opened()
      val record = withContext(vault.io) { readRecord() } ?: return@withLock create(biometric)
      unlockBiometric(record, biometric, authenticator, prompt)
    }
  }

  /**
   * Apre la sezione col segreto dell'app ([VaultReserve.AppSecret]): il PIN dell'app, una frase. Se l'impronta era
   * cambiata, la sua chiave si rifà. Il segreto non si tiene: chi lo passa lo azzera dopo.
   */
  suspend fun unlockWithSecret(secret: CharArray): VaultUnlock = mutex.withLock {
    if (isOpen) return@withLock VaultUnlock.Opened()
    try {
      withContext(vault.io) {
        val record = readRecord() ?: return@withContext VaultUnlock.Failed(vault.labels.noSecret)
        val wrapped = record.reserveWrapped
        val reserveAlias = record.reserveAlias
        if (record.reserve != VaultReserve.AppSecret || wrapped == null || reserveAlias == null) {
          return@withContext VaultUnlock.Failed(vault.labels.noSecret)
        }
        val inner = openWithKeystore(reserveAlias, wrapped, record.associated(ReservePurpose))
        val reader = VaultRecordReader(inner)
        val salt = reader.bytes() ?: throw VaultException.Corrupt()
        val iterations = reader.int()
        val sealedKey = reader.bytes() ?: throw VaultException.Corrupt()
        val derived = VaultCrypto.pbkdf2(secret, salt, iterations)
        val key = try {
          VaultCrypto.open(derived, sealedKey, record.associated(SecretPurpose))
        } catch (e: VaultException.Corrupt) {
          return@withContext VaultUnlock.WrongSecret
        } finally {
          derived.fill(0)
        }
        val invalid = record.biometricAlias?.let { probe(it) }
        if (invalid != null) rekeyBiometric(record, key)
        openWith(key)
        VaultUnlock.Opened(recovered = invalid)
      }
    } catch (e: VaultException) {
      e.toUnlock()
    } catch (e: IOException) {
      VaultUnlock.Unavailable(VaultUnavailability.KeystoreError)
    }
  }

  /**
   * Dà alla sezione (aperta) il segreto dell'app come riserva ([VaultReserve.AppSecret]), o lo cambia. Non tiene
   * [secret]: chi lo passa lo azzera dopo.
   *
   * @throws VaultException.Locked se la sezione è chiusa.
   */
  suspend fun setReserveSecret(secret: CharArray) {
    check(access is VaultAccess.Biometric && access.reserve == VaultReserve.AppSecret) {
      "la sezione «$name» non ha il segreto dell'app come riserva"
    }
    val key = currentKey()
    try {
      mutex.withLock {
        withContext(vault.io) {
          val record = readRecord() ?: throw VaultException.Locked(name)
          withNewKeys { made ->
            val alias = record.reserveAlias ?: alias("s", freeGeneration(record.generation)).also { made.add(it) }
            if (!vault.keystore.contains(alias)) vault.keystore.createSecretKey(alias, VaultKeySpec())
            val salt = VaultCrypto.randomBytes(16)
            val derived = VaultCrypto.pbkdf2(secret, salt, vault.secretIterations)
            val sealedKey = try {
              VaultCrypto.seal(derived, key, record.associated(SecretPurpose))
            } finally {
              derived.fill(0)
            }
            val inner = VaultRecordWriter().bytes(salt).int(vault.secretIterations).bytes(sealedKey).toByteArray()
            val updated = record.copy(reserveAlias = alias, reserveWrapped = sealWithKeystore(alias, inner, record.associated(ReservePurpose)))
            writeRecord(updated)
          }
        }
      }
    } finally {
      key.fill(0)
    }
  }

  /**
   * Chiude subito la sezione: la chiave dei dati esce dalla memoria. Una sezione «solo telefono» si riaprirà da sola.
   *
   * F8.32 · Si fermano anche **tutte le letture aperte** dei suoi file ([VaultFile.openChannel],
   * [VaultFile.openInputStream], [VaultFile.openFileDescriptor]): la chiave del file e il pezzo in chiaro che tenevano si
   * azzerano, e da quando `lock` torna ogni loro lettura dà [VaultLockedStreamException] (il descrittore, `EACCES`).
   * Una lettura a metà finisce al più il pezzo che sta decifrando. Vale per ogni chiusura: [lock], [FluidVault.lockAll]
   * (anche dal blocco dell'app di `engine-security`), la richiusura a tempo, lo schermo spento, [reset].
   * [VaultFile.read] con il blocco resta com'era: tiene la sua chiave fino alla fine del blocco.
   */
  fun lock() {
    val key = dataKey
    dataKey = null
    deadline = Long.MAX_VALUE
    timer?.cancel()
    timer = null
    key?.fill(0)
    values.dropCache()
    if (_state.value !is VaultSectionState.Lost) _state.value = VaultSectionState.Closed
    val open = synchronized(readers) {
      epoch++
      readers.toList().also { readers.clear() }
    }
    // Fuori dal monitor delle letture: ognuna aspetta la sua lettura in corso (al più un pezzo) e poi si azzera.
    open.forEach { it.revoke() }
  }

  /**
   * Registra una lettura aperta con una chiave presa a [keyEpoch]. Falso se intanto la sezione si è chiusa: chi la apre
   * la chiude e lancia [VaultException.Locked].
   */
  internal fun track(reader: VaultOpenReader, keyEpoch: Long): Boolean = synchronized(readers) {
    if (keyEpoch != epoch || dataKey == null) return false
    readers.add(reader)
    true
  }

  /** Una lettura chiusa da chi l'ha aperta esce dal registro. */
  internal fun untrack(reader: VaultOpenReader) {
    synchronized(readers) { readers.remove(reader) }
  }

  /** Per le prove: quante letture aperte ci sono. */
  internal val openReaders: Int get() = synchronized(readers) { readers.size }

  /**
   * Prima di ogni lettura di una lettura aperta: se il tempo è scaduto e il timer non è ancora passato, la sezione si
   * chiude adesso (e la lettura si ferma); altrimenti la lettura conta come uso e sposta in avanti la richiusura, al più
   * una volta al secondo (un video che scorre tiene aperta la sezione, un visore fermo no).
   */
  internal fun beforeReaderRead() {
    if (dataKey != null && vault.clock() >= deadline) {
      lock()
      return
    }
    val a = access as? VaultAccess.Biometric ?: return
    if (dataKey == null) return
    val next = vault.clock() + a.relockAfter.inWholeMilliseconds
    if (next - deadline < ReaderTouchStepMillis) return
    deadline = next
    _state.value = VaultSectionState.Open(relocksAt = next)
  }

  /**
   * Butta la sezione: le sue chiavi nel Keystore, la sua scheda e tutti i suoi dati. È la strada dopo
   * [VaultUnlock.Lost]: si ricomincia da una sezione vuota. Dopo il ripristino i vecchi DataStore
   * rispondono con `CancellationException`. Vengono chiusi prima di cancellare i file. Per tornare a leggere o
   * scrivere, chiedere un nuovo DataStore.
   *
   * R39.5 · E-318 · Se ne vanno prima i dati, poi la scheda, poi le chiavi: un ripristino interrotto a metà lascia una
   * sezione che si apre ancora, e lo si richiama. Vale anche per dei dati rimasti senza scheda.
   *
   * R39.5 · E-315 · Se l'ultima volta la sezione non si è aperta, prima si riprova la sua chiave: se risponde, l'errore era
   * passato, i dati sono buoni e non si toglie niente ([VaultException.Unavailable]). Da lì la sezione si apre, e un altro
   * `reset` la butta come sempre.
   *
   * @throws VaultException.UserLocked prima del primo sblocco dopo l'accensione (R38 · K-08): la scheda non si vede, e
   *   un ripristino a metà lascerebbe i file senza chiavi. Non si tocca niente.
   * @throws VaultException.Unavailable se il disco non toglie i dati o la scheda (R39.5): le chiavi restano, si riprova. O
   *   se la chiave che non apriva adesso risponde: niente è stato toccato, e la sezione si può leggere.
   */
  suspend fun reset() {
    vault.requireUserUnlocked()
    // Prima di chiudere i DataStore: un rifiuto non li deve fermare.
    keepIfTheKeyIsBack()
    resetUnlocked()
  }

  private suspend fun keepIfTheKeyIsBack() {
    if (!keyFailed && _state.value !is VaultSectionState.Lost) return
    mutex.withLock {
      withContext(vault.io) {
        val record = readRecordOrNull() ?: return@withContext
        // Qui «persa» butta i dati: quello che si è sentito leggendo, forse un'ora fa, non basta.
        record.aliases().forEach { vault.keystore.askAnew(it) }
        repeat(KeyRetries) { attempt ->
          if (attempt > 0) delay(KeyRetryMillis)
          when (keyAnswers(record)) {
            true -> {
              keyFailed = false
              _state.value = VaultSectionState.Closed
              throw VaultException.Unavailable(
                VaultUnavailability.KeystoreError,
                IOException("la chiave della sezione «$name» risponde di nuovo: niente è stato tolto"),
              )
            }
            false -> return@withContext
            null -> Unit
          }
        }
      }
    }
  }

  /** Vero se la chiave di [record] apre ancora, falso se è persa di sicuro, null se il Keystore non lo dice. */
  private fun keyAnswers(record: SectionRecord): Boolean? = try {
    val keyAlias = record.keyAlias
    val keyWrapped = record.keyWrapped
    if (keyAlias != null && keyWrapped != null) {
      openWithKeystore(keyAlias, keyWrapped, record.associated(KeyPurpose)).fill(0)
      true
    } else {
      // All'impronta basta l'inizio di un'operazione: non chiede niente. La chiave del segreto dell'app non conta: c'è
      // anche quando la persona il segreto non lo ricorda più, ed è proprio lì che serve ricominciare.
      val reserve = record.reserveAlias?.takeIf { record.reserve == VaultReserve.DeviceCredential }
      val answers = listOfNotNull(record.biometricAlias, reserve).map { alias ->
        try {
          vault.keystore.rsaDecrypt(alias)
          true
        } catch (_: VaultException.NeedsAuthentication) {
          true
        } catch (_: VaultException.Unavailable) {
          null
        } catch (_: VaultException) {
          false
        }
      }
      if (answers.any { it == true }) true else if (answers.any { it == null }) null else false
    }
  } catch (_: VaultException.NeedsAuthentication) {
    true
  } catch (_: VaultException.Unavailable) {
    null
  } catch (_: VaultException) {
    false
  } catch (_: GeneralSecurityException) {
    null
  } catch (_: ProviderException) {
    null
  }

  private suspend fun resetUnlocked() = dataStores.reset {
    // I DataStore si chiudono prima di prendere il mutex: una scrittura può averne bisogno per la chiave.
    mutex.withLock {
      lock()
      withContext(vault.io) {
        val record = readRecordOrNull()
        dir.deleteRecursively()
        if (!VaultDisk.isMissing(dir)) throw VaultDisk.unsure("i dati della sezione «$name» non si tolgono")
        recordFile.delete()
        if (!VaultDisk.isMissing(recordFile)) throw VaultDisk.unsure("la scheda della sezione «$name» non si toglie")
        // I dati non ci sono più: una chiave che non si toglie adesso non apre niente, e non fa fallire il ripristino.
        record?.aliases()?.forEach { alias -> runCatching { vault.keystore.delete(alias) } }
      }
      keyFailed = false
      _state.value = VaultSectionState.Closed
    }
  }

  // --- i byte di chi chiama (F10.4) -------------------------------------------------------------------------------

  /**
   * Sigilla [plain] con la chiave della sezione: la scatola che torna si apre solo su questo telefono, con questa
   * sezione aperta (e, se è all'impronta, dopo l'impronta). Per il materiale che l'app genera e deve rileggere: una
   * chiave simmetrica derivata, una radice privata.
   *
   * La scatola è `"FV" 1 1 ‖ nonce(12) ‖ testo cifrato ‖ tag(16)`, AES-256-GCM con una chiave derivata dalla chiave
   * della sezione.
   *
   * @param associated i dati associati: di chi è e dove sta il dato (l'account, l'epoca). Non cifrati, ma la scatola
   *   si apre solo con gli stessi.
   * @throws VaultException.Locked se la sezione è chiusa.
   */
  suspend fun seal(plain: ByteArray, associated: ByteArray = ByteArray(0)): ByteArray = withKey { key ->
    val boxKey = VaultCrypto.hkdf(key, ByteArray(0), BoxInfo)
    try {
      BoxHeader + VaultCrypto.seal(boxKey, plain, BoxHeader + associated)
    } finally {
      boxKey.fill(0)
    }
  }

  /**
   * Apre una scatola di [seal]. Chi riceve i byte li azzera quando ha finito.
   *
   * @throws VaultException.Corrupt se la scatola non torna (toccata, di un'altra sezione, altri dati associati).
   * @throws VaultException.Locked se la sezione è chiusa.
   */
  suspend fun open(sealed: ByteArray, associated: ByteArray = ByteArray(0)): ByteArray {
    if (sealed.size < BoxHeader.size || !sealed.copyOfRange(0, BoxHeader.size).contentEquals(BoxHeader)) {
      throw VaultException.Corrupt("non è una scatola della cassaforte")
    }
    // R39.5 · E-318 · Una sezione mai nata non ha chiuso niente: non nasce per provare ad aprire.
    return withExistingKey(absent = { throw VaultException.Corrupt("la sezione «$name» non ha mai chiuso niente") }) { key, _ ->
      val boxKey = VaultCrypto.hkdf(key, ByteArray(0), BoxInfo)
      try {
        VaultCrypto.open(boxKey, sealed.copyOfRange(BoxHeader.size, sealed.size), BoxHeader + associated)
      } finally {
        boxKey.fill(0)
      }
    }
  }

  // --- dentro: la chiave dei dati ----------------------------------------------------------------------------------

  /**
   * Esegue [block] con una copia della chiave dei dati, su [FluidVault.io]. Una sezione «solo telefono» si apre qui se
   * serve; una all'impronta chiusa dà [VaultException.Locked]. Ogni uso sposta in avanti la richiusura. Prima del primo
   * sblocco dopo l'accensione, [VaultException.UserLocked] (R38 · K-08).
   *
   * R39.5 · E-318 · È la strada di chi **scrive**: una sezione che non c'è nasce qui. Chi legge usa [withExistingKey].
   */
  internal suspend fun <T> withKey(block: suspend (ByteArray) -> T): T = withKeyAt { key, _ -> block(key) }

  /**
   * Come [withKey], e passa anche il numero della chiusura ([epoch]) letto prima di prendere la chiave: con [track], una
   * lettura aperta si registra solo se nel frattempo la sezione non si è chiusa.
   */
  internal suspend fun <T> withKeyAt(block: suspend (key: ByteArray, epoch: Long) -> T): T {
    val keyEpoch = epoch
    return useKey(currentKey(), keyEpoch, block)
  }

  /**
   * R39.5 · E-318 · Come [withKeyAt] per chi **legge**: se la sezione non è mai nata non la crea, e risponde [absent].
   */
  internal suspend fun <T> withExistingKey(absent: () -> T, block: suspend (key: ByteArray, epoch: Long) -> T): T {
    val keyEpoch = epoch
    val key = currentKeyOrNull(create = false) ?: return withContext(vault.io) {
      // R38 · K-08 · Senza la cartella della scheda (prima del primo sblocco) «mai nata» non si può dire.
      requireRecordDir()
      absent()
    }
    return useKey(key, keyEpoch, block)
  }

  private suspend fun <T> useKey(key: ByteArray, keyEpoch: Long, block: suspend (key: ByteArray, epoch: Long) -> T): T {
    touch()
    return try {
      withContext(vault.io) { block(key, keyEpoch) }
    } finally {
      key.fill(0)
    }
  }

  private suspend fun currentKey(): ByteArray = checkNotNull(currentKeyOrNull(create = true))

  /** La chiave dei dati; `null` se la sezione non è mai nata e [create] è falso. */
  private suspend fun currentKeyOrNull(create: Boolean): ByteArray? = try {
    currentKeyOrThrow(create)
  } catch (e: GeneralSecurityException) {
    throw VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
  } catch (e: ProviderException) {
    throw VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
  }

  private suspend fun currentKeyOrThrow(create: Boolean): ByteArray? {
    dataKey?.takeIf { vault.clock() < deadline }?.let { return it.copyOf() }
    if (dataKey != null) lock()
    if (access is VaultAccess.Biometric) throw VaultException.Locked(name)
    return mutex.withLock {
      dataKey?.let { return@withLock it.copyOf() }
      withContext(vault.io) {
        val record = readRecord()
        if (record == null) {
          if (create) createDevice() else null
        } else {
          val keyAlias = record.keyAlias ?: throw VaultException.CorruptSection(name)
          val keyWrapped = record.keyWrapped ?: throw VaultException.CorruptSection(name)
          val key = try {
            openWithKeystore(keyAlias, keyWrapped, record.associated(KeyPurpose))
          } catch (e: VaultException.NeedsAuthentication) {
            // Una sezione «solo a telefono sbloccato», a telefono bloccato.
            throw VaultException.Locked(name)
          } catch (e: VaultException) {
            keyFailed = true
            throw if (e is VaultException.Corrupt) VaultException.CorruptSection(name, e) else e
          }
          openWith(key)
          key
        }
      }
    }
  }

  /**
   * La sezione nasce: solo dopo che [readRecord] ha visto, a memoria aperta, che la scheda non c'è. R38 · K-08 E1: il
   * controllo si ripete qui, subito prima di fare la chiave, perché è il solo passo che può perdere i dati di una sezione
   * che c'è (prima del primo sblocco la scheda sembra mancare).
   */
  private fun createDevice(): ByteArray {
    requireNeverBorn()
    requireRecordDir()
    val whileUnlocked = (access as VaultAccess.Device).whileUnlocked
    return withNewKeys { made ->
      val record = newRecord(AccessDevice, generation = freeGeneration(1))
      val keyAlias = alias("k", record.generation).also { made.add(it) }
      vault.keystore.createSecretKey(keyAlias, VaultKeySpec(unlockedDeviceRequired = whileUnlocked))
      val key = VaultCrypto.randomBytes(VaultCrypto.KeyBytes)
      writeRecord(record.copy(keyAlias = keyAlias, keyWrapped = sealWithKeystore(keyAlias, key, record.associated(KeyPurpose))))
      openWith(key)
      key
    }
  }

  private suspend fun create(biometric: VaultAccess.Biometric): VaultUnlock = try {
    withContext(vault.io) {
      requireNeverBorn()
      requireRecordDir()
      if (!vault.keystore.isDeviceSecure) throw VaultException.Unavailable(VaultUnavailability.NoScreenLock)
      withNewKeys { made ->
        val base = newRecord(AccessBiometric, biometric.reserve, freeGeneration(1))
        val key = VaultCrypto.randomBytes(VaultCrypto.KeyBytes)
        var record = withBiometricKey(base, key, required = biometric.reserve != VaultReserve.DeviceCredential, made)
        if (biometric.reserve == VaultReserve.DeviceCredential) {
          val reserveAlias = alias("r", base.generation).also { made.add(it) }
          vault.keystore.createKeyPair(reserveAlias, VaultKeySpec(auth = VaultKeyAuth.Recent(VaultDefaults.ReserveWindowSeconds)))
          val public = vault.keystore.publicKey(reserveAlias) ?: throw VaultException.Invalidated(VaultInvalidation.KeyLost)
          record = record.copy(reserveAlias = reserveAlias, reserveWrapped = VaultCrypto.rsaSeal(public, key))
        }
        writeRecord(record)
        openWith(key)
      }
      VaultUnlock.Opened()
    }
  } catch (e: VaultException) {
    e.toUnlock()
  }

  /**
   * R39.5 · E-318 · Subito prima di nascere: la scheda manca di sicuro, e nella cartella non c'è nessun dato. Se no,
   * [VaultException.Unavailable] (o [VaultException.UserLocked]), e niente è cambiato.
   */
  private fun requireNeverBorn() {
    vault.requireUserUnlocked()
    if (VaultDisk.isThere(recordFile)) throw VaultDisk.unsure("la scheda della sezione «$name» è ricomparsa")
    requireNoOrphanData()
  }

  /** Dei dati senza la loro scheda: la sezione c'è, è la scheda che non si vede. Non si crea niente al suo posto. */
  private fun requireNoOrphanData() {
    if (VaultDisk.hasData(dir)) throw VaultDisk.unsure("la sezione «$name» ha dei dati ma la sua scheda non si vede")
  }

  /**
   * R39.5 · E-318 · La prima generazione da [from] di cui nel Keystore non c'è nessuna chiave. Prima si toglieva la chiave
   * trovata lì e se ne faceva una con lo stesso nome: se era di una sezione che c'è, i suoi dati erano persi.
   */
  private fun freeGeneration(from: Int): Int =
    (from until from + MaxGenerations).firstOrNull { g -> AliasKinds.none { vault.keystore.contains(alias(it, g)) } }
      ?: throw VaultDisk.unsure("nessun nome di chiave libero per la sezione «$name»")

  /**
   * Esegue [block], che mette in `made` i nomi delle chiavi che sta per fare. Se non arriva in fondo, le chiavi fatte qui
   * si tolgono, ma solo se la scheda sul disco di sicuro non le nomina.
   */
  private inline fun <T> withNewKeys(block: (made: MutableList<String>) -> T): T {
    val made = ArrayList<String>()
    try {
      return block(made)
    } catch (e: Exception) {
      dropUnused(made)
      throw e
    }
  }

  private fun dropUnused(made: List<String>) {
    val named = try {
      VaultDisk.read(recordFile)?.let { SectionRecord.decode(it, vault.name, name).aliases() }.orEmpty()
    } catch (_: VaultException) {
      return
    } catch (_: IOException) {
      return
    }
    made.filter { it !in named }.forEach { alias -> runCatching { vault.keystore.delete(alias) } }
  }

  /**
   * Mette nella scheda la coppia dell'impronta per [key], col nome della generazione della scheda (libera, vedi
   * [freeGeneration]). Senza impronte, se non è [required], la lascia vuota.
   */
  private fun withBiometricKey(record: SectionRecord, key: ByteArray, required: Boolean, made: MutableList<String>): SectionRecord {
    val biometricAlias = alias("b", record.generation).also { made.add(it) }
    return try {
      vault.keystore.createKeyPair(biometricAlias, VaultKeySpec(auth = VaultKeyAuth.BiometricEachUse))
      val public = vault.keystore.publicKey(biometricAlias) ?: throw VaultException.Invalidated(VaultInvalidation.KeyLost)
      record.copy(biometricAlias = biometricAlias, biometricWrapped = VaultCrypto.rsaSeal(public, key))
    } catch (e: VaultException.Unavailable) {
      if (required || e.reason != VaultUnavailability.NoBiometrics) throw e
      record.copy(biometricAlias = null, biometricWrapped = null)
    }
  }

  private suspend fun unlockBiometric(
    record: SectionRecord,
    biometric: VaultAccess.Biometric,
    authenticator: VaultAuthenticator,
    prompt: VaultPrompt,
  ): VaultUnlock {
    var invalid: VaultInvalidation? = null
    val biometricAlias = record.biometricAlias
    val biometricWrapped = record.biometricWrapped
    if (biometricAlias != null && biometricWrapped != null) {
      val op = try {
        withContext(vault.io) { vault.keystore.rsaDecrypt(biometricAlias) }
      } catch (e: VaultException.Invalidated) {
        invalid = e.reason
        null
      } catch (e: VaultException) {
        return e.toUnlock()
      }
      if (op != null) {
        val request = VaultAuthRequest(
          method = VaultAuthMethod.Biometric,
          cipher = op.cipher,
          title = prompt.title,
          subtitle = prompt.subtitle,
          fallback = when (record.reserve) {
            VaultReserve.DeviceCredential -> vault.labels.useDeviceCredential
            VaultReserve.AppSecret -> if (record.reserveWrapped != null) vault.labels.useAppSecret else null
            VaultReserve.None -> null
          },
        )
        when (val result = ask(authenticator, request)) {
          VaultAuthResult.Success -> {
            try {
              val key = withContext(vault.io) { op.finish(biometricWrapped) }
              openWith(key)
              return VaultUnlock.Opened()
            } catch (e: VaultException.Invalidated) {
              invalid = e.reason
            } catch (e: VaultException) {
              return e.toUnlock()
            }
          }
          VaultAuthResult.Fallback -> Unit
          VaultAuthResult.Cancelled -> return VaultUnlock.Cancelled
          is VaultAuthResult.Failed -> return VaultUnlock.Failed(result.message)
          is VaultAuthResult.Unavailable ->
            if (result.reason != VaultUnavailability.NoBiometrics) return VaultUnlock.Unavailable(result.reason)
        }
      }
    }
    if (invalid != null) _state.value = VaultSectionState.Closed
    return when (record.reserve) {
      VaultReserve.DeviceCredential -> unlockWithDeviceCredential(record, authenticator, prompt, invalid)
      VaultReserve.AppSecret ->
        if (record.reserveWrapped != null) VaultUnlock.NeedsSecret(invalid) else lostOrCancelled(invalid)
      VaultReserve.None -> lostOrCancelled(invalid)
    }.also { if (it is VaultUnlock.Lost) _state.value = VaultSectionState.Lost(it.reason) }
  }

  /**
   * Il dialogo, sempre sul thread principale come promette [VaultAuthenticator] (R2: chiamata da un lavoro in
   * sottofondo, `unlock` lo chiedeva su quel filo, e il `BiometricPrompt` nasceva lì).
   */
  private suspend fun ask(authenticator: VaultAuthenticator, request: VaultAuthRequest): VaultAuthResult =
    withContext(vault.main) { authenticator.authenticate(request) }

  private fun lostOrCancelled(invalid: VaultInvalidation?): VaultUnlock =
    if (invalid != null) VaultUnlock.Lost(invalid) else VaultUnlock.Cancelled

  private suspend fun unlockWithDeviceCredential(
    record: SectionRecord,
    authenticator: VaultAuthenticator,
    prompt: VaultPrompt,
    invalid: VaultInvalidation?,
  ): VaultUnlock {
    val reserveAlias = record.reserveAlias ?: return lostOrCancelled(invalid)
    val reserveWrapped = record.reserveWrapped ?: return lostOrCancelled(invalid)
    // La chiave di riserva c'è ancora? Se il blocco schermo è stato tolto, no: inutile chiedere il codice.
    if (!vault.keystore.isDeviceSecure) return VaultUnlock.Lost(VaultInvalidation.ScreenLockRemoved)
    val request = VaultAuthRequest(
      method = VaultAuthMethod.DeviceCredential,
      cipher = null,
      title = prompt.title,
      subtitle = invalid?.let { vault.labels.reason(it, VaultReserve.DeviceCredential) } ?: prompt.subtitle,
    )
    when (val result = ask(authenticator, request)) {
      VaultAuthResult.Success -> Unit
      VaultAuthResult.Fallback, VaultAuthResult.Cancelled -> return VaultUnlock.Cancelled
      is VaultAuthResult.Failed -> return VaultUnlock.Failed(result.message)
      is VaultAuthResult.Unavailable -> return VaultUnlock.Unavailable(result.reason)
    }
    return try {
      withContext(vault.io) {
        val key = vault.keystore.rsaDecrypt(reserveAlias).finish(reserveWrapped)
        val rekey = invalid != null || record.biometricAlias == null
        if (rekey) rekeyBiometric(record, key)
        openWith(key)
        VaultUnlock.Opened(recovered = invalid)
      }
    } catch (e: VaultException) {
      e.toUnlock()
    }
  }

  /** Una chiave dell'impronta nuova per [key], dopo un'impronta aggiunta (o la prima, se prima non c'erano impronte). */
  private fun rekeyBiometric(record: SectionRecord, key: ByteArray) {
    val updated = try {
      withNewKeys { made ->
        val next = record.copy(generation = freeGeneration(record.generation + 1))
        withBiometricKey(next, key, required = false, made).also { writeRecord(it) }
      }
    } catch (e: VaultException) {
      return
    }
    // Quella di prima non vale più: se non si toglie adesso, la sezione si apre lo stesso.
    record.biometricAlias?.takeIf { it != updated.biometricAlias }?.let { runCatching { vault.keystore.delete(it) } }
  }

  /** Il motivo per cui la chiave [alias] non vale più, o null se vale. Non chiede niente: `init` di un'operazione. */
  private fun probe(alias: String): VaultInvalidation? = try {
    vault.keystore.rsaDecrypt(alias)
    null
  } catch (e: VaultException.Invalidated) {
    e.reason
  } catch (e: VaultException) {
    null
  }

  private fun openWith(key: ByteArray) {
    dataKey = key.copyOf()
    keyFailed = false
    when (val a = access) {
      is VaultAccess.Device -> {
        deadline = Long.MAX_VALUE
        _state.value = VaultSectionState.Open(relocksAt = null)
      }
      is VaultAccess.Biometric -> {
        deadline = vault.clock() + a.relockAfter.inWholeMilliseconds
        _state.value = VaultSectionState.Open(relocksAt = deadline)
        armTimer()
      }
    }
  }

  private fun touch() {
    val a = access as? VaultAccess.Biometric ?: return
    if (dataKey == null) return
    deadline = vault.clock() + a.relockAfter.inWholeMilliseconds
    _state.value = VaultSectionState.Open(relocksAt = deadline)
  }

  private fun armTimer() {
    timer?.cancel()
    timer = vault.scope.launch {
      while (dataKey != null) {
        val wait = deadline - vault.clock()
        if (wait <= 0) {
          lock()
          break
        }
        delay(wait)
      }
    }
  }

  private fun VaultException.toUnlock(): VaultUnlock = when (this) {
    // R38 · K-08 E1 · Prima di Unavailable, di cui è un caso: la frase dice di sbloccare il telefono.
    is VaultException.UserLocked -> VaultUnlock.Failed(vault.labels.userLocked)
    is VaultException.Invalidated -> VaultUnlock.Lost(reason).also { _state.value = VaultSectionState.Lost(reason) }
    is VaultException.Unavailable -> VaultUnlock.Unavailable(reason).also { keyFailed = true }
    is VaultException.NeedsAuthentication -> VaultUnlock.Failed(vault.labels.authenticationFailed)
    is VaultException.Locked -> VaultUnlock.Failed(vault.labels.locked)
    is VaultException.Corrupt -> VaultUnlock.Failed(vault.labels.corrupt)
  }

  // --- la scheda della sezione ------------------------------------------------------------------------------------

  private fun alias(kind: String, generation: Int): String = "fluidvault.${vault.name}.$name.$kind$generation"

  private fun sealWithKeystore(alias: String, plain: ByteArray, associated: ByteArray): ByteArray {
    val op = vault.keystore.aesEncrypt(alias)
    op.associate(associated)
    val body = op.finish(plain)
    return op.iv + body
  }

  private fun openWithKeystore(alias: String, sealed: ByteArray, associated: ByteArray): ByteArray {
    // Un pezzo che manca si vede qui: il Keystore lo direbbe con un errore qualunque, che sembra di passaggio.
    if (sealed.size < VaultCrypto.NonceBytes + VaultCrypto.TagBytes) throw VaultException.Corrupt()
    val op = vault.keystore.aesDecrypt(alias, sealed.copyOfRange(0, VaultCrypto.NonceBytes))
    op.associate(associated)
    return op.finish(sealed.copyOfRange(VaultCrypto.NonceBytes, sealed.size))
  }

  /**
   * R38 · K-08 · La difesa che non dipende da `UserManager` (una cassaforte di [FluidVault.create] senza `context`, un
   * `UserManager` che non risponde): una sezione nasce, e una chiave si crea o si toglie, solo se la cartella della
   * scheda c'è o si può creare. Prima del primo sblocco la cartella della memoria normale non si crea mai, quindi una
   * scheda che «non c'è» perché non si vede non fa rinascere la sezione sopra la chiave buona.
   */
  private fun requireRecordDir() {
    val parent = recordFile.parentFile ?: return
    if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
      throw IOException("la cartella della sezione «$name» non c'è e non si crea: nessuna chiave toccata")
    }
  }

  /**
   * R38 · K-08 · Prima di leggere il file di un DataStore: la stessa difesa per [dataStore] e [preferencesDataStore], dove
   * un file che non si vede darebbe il valore di serie, e la prima scrittura dopo lo sblocco lo metterebbe al posto dei
   * dati veri. R39.5 · E-318 · Per lo stesso motivo si ferma anche se il disco non sa dire se il file c'è.
   */
  internal fun requireDataDir(target: File) {
    requireUserUnlocked()
    val parent = target.parentFile ?: return
    if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
      throw IOException("la cartella dei DataStore della sezione «$name» non c'è e non si crea")
    }
    VaultDisk.isThere(target)
  }

  /** La scheda com'è, senza confrontarla con l'accesso chiesto: per [reset], che deve poter buttare anche una sezione nata diversa. */
  private fun readRecordOrNull(): SectionRecord? = try {
    VaultDisk.read(recordFile)?.let { SectionRecord.decode(it, vault.name, name) }
  } catch (e: VaultException) {
    null
  } catch (e: IOException) {
    null
  }

  /**
   * La scheda, che deve essere nata con l'accesso chiesto: lo stesso tipo, la stessa riserva e lo stesso
   * «solo a telefono sbloccato» (R2: prima riserva e `whileUnlocked` cambiati da un'app aggiornata si accettavano in
   * silenzio, con la chiave di prima, più debole). Una scheda di prima di R2, senza `whileUnlocked`, prende quello chiesto.
   *
   * R39.5 · E-318 · `null` solo se la sezione non è mai nata: la scheda manca di sicuro e nella cartella non ci sono dati.
   */
  private fun readRecord(): SectionRecord? {
    // R38 · K-08 E1 · Prima di `exists()`: prima del primo sblocco dice falso anche per una scheda che c'è, e la sezione
    // rinascerebbe sopra la chiave buona.
    vault.requireUserUnlocked()
    val bytes = VaultDisk.read(recordFile) ?: run {
      requireNoOrphanData()
      return null
    }
    val record = SectionRecord.decode(bytes, vault.name, name)
    val expected = if (access is VaultAccess.Biometric) AccessBiometric else AccessDevice
    if (record.access != expected) throw VaultException.Corrupt("la sezione «$name» è nata con un altro accesso")
    when (val a = access) {
      is VaultAccess.Biometric -> if (record.reserve != a.reserve) {
        throw VaultException.Corrupt("la sezione «$name» è nata con un altro accesso (la riserva ${record.reserve}, non ${a.reserve})")
      }
      is VaultAccess.Device -> {
        val stored = record.whileUnlocked
        if (stored == null) {
          val updated = record.copy(whileUnlocked = a.whileUnlocked)
          writeRecord(updated)
          return updated
        }
        if (stored != a.whileUnlocked) {
          throw VaultException.Corrupt("la sezione «$name» è nata con un altro accesso (whileUnlocked = $stored, non ${a.whileUnlocked})")
        }
      }
    }
    return record
  }

  private fun writeRecord(record: SectionRecord) {
    atomicWrite(recordFile, record.encode())
  }

  internal data class SectionRecord(
    val access: Int,
    val generation: Int,
    val keyAlias: String? = null,
    val keyWrapped: ByteArray? = null,
    val biometricAlias: String? = null,
    val biometricWrapped: ByteArray? = null,
    val reserve: VaultReserve = VaultReserve.None,
    val reserveAlias: String? = null,
    val reserveWrapped: ByteArray? = null,
    val vaultName: String = "",
    val sectionName: String = "",
    /** «Solo a telefono sbloccato» (R2, in coda alla scheda); null in una scheda scritta prima, che non lo diceva. */
    val whileUnlocked: Boolean? = null,
  ) {
    /** Le chiavi del Keystore che questa scheda nomina. */
    fun aliases(): List<String> = listOfNotNull(biometricAlias, keyAlias, reserveAlias)

    fun associated(purpose: String): ByteArray = "fluid-vault/v1/$vaultName/$sectionName/$purpose".toByteArray(Charsets.UTF_8)

    // Il segno in più sta in fondo: una versione di prima lo ignora, e una scheda di prima non ce l'ha (`atEnd`).
    fun encode(): ByteArray = VaultRecordWriter()
      .int(RecordMagic).int(RecordVersion).int(access).int(generation)
      .text(keyAlias).bytes(keyWrapped)
      .text(biometricAlias).bytes(biometricWrapped)
      .int(reserve.ordinal).text(reserveAlias).bytes(reserveWrapped)
      .int(if (whileUnlocked == true) FlagWhileUnlocked else 0)
      .toByteArray()

    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)

    companion object {
      fun decode(bytes: ByteArray, vaultName: String, sectionName: String): SectionRecord {
        val record = try {
          read(VaultRecordReader(bytes), vaultName, sectionName)
        } catch (e: VaultException.Corrupt) {
          throw VaultException.CorruptSection(sectionName, e)
        }
        return record ?: throw VaultException.Corrupt("la scheda della sezione «$sectionName» è di una versione che non conosco")
      }

      /** `null` se la scheda è di un'altra versione: non è rovinata, la apre un'app più nuova. */
      private fun read(r: VaultRecordReader, vaultName: String, sectionName: String): SectionRecord? {
        if (r.int() != RecordMagic) throw VaultException.Corrupt("non è la scheda di una sezione")
        if (r.int() != RecordVersion) return null
        return SectionRecord(
          access = r.int(),
          generation = r.int(),
          keyAlias = r.text(),
          keyWrapped = r.bytes(),
          biometricAlias = r.text(),
          biometricWrapped = r.bytes(),
          reserve = VaultReserve.entries.getOrNull(r.int()) ?: throw VaultException.Corrupt("riserva sconosciuta"),
          reserveAlias = r.text(),
          reserveWrapped = r.bytes(),
          vaultName = vaultName,
          sectionName = sectionName,
          whileUnlocked = if (r.atEnd()) null else (r.int() and FlagWhileUnlocked) != 0,
        )
      }
    }
  }

  private fun newRecord(access: Int, reserve: VaultReserve = VaultReserve.None, generation: Int): SectionRecord =
    SectionRecord(
      access = access,
      generation = generation,
      reserve = reserve,
      vaultName = vault.name,
      sectionName = name,
      whileUnlocked = (this.access as? VaultAccess.Device)?.whileUnlocked ?: false,
    )

  internal companion object {
    const val AccessDevice = 0
    const val AccessBiometric = 1
    const val RecordMagic = 0x46564B31 // "FVK1"
    const val RecordVersion = 1
    /** Il segno «solo a telefono sbloccato» nell'ultimo campo della scheda (R2). */
    const val FlagWhileUnlocked = 1
    const val KeyPurpose = "key"
    const val ReservePurpose = "reserve"
    const val SecretPurpose = "secret"
    /** Le lettere dei nomi delle chiavi: chiave dei dati, impronta, codice del telefono, segreto dell'app. */
    val AliasKinds = listOf("k", "b", "r", "s")
    /** Quanti nomi provare prima di arrendersi: un Keystore che risponde «c'è» a tutto non deve girare per sempre. */
    const val MaxGenerations = 1_000
    /** Quante volte [reset] riprova una chiave che non risponde, e ogni quanto. **A occhio**, 26/12/2026. */
    const val KeyRetries = 3
    const val KeyRetryMillis = 200L
    /**
     * Ogni quanto una lettura aperta sposta la richiusura: un secondo. Basta a non scrivere lo stato a ogni pezzo letto
     * (un video ne legge decine al secondo) e sposta la richiusura di un tempo trascurabile. **A occhio**, 29/11/2026.
     */
    const val ReaderTouchStepMillis = 1_000L
    val BoxHeader = byteArrayOf(0x46, 0x56, 0x01, 0x01) // "FV", versione 1, scatola
    val BoxInfo = "fluid-vault/v1/box".toByteArray(Charsets.UTF_8)

    /** Scrive [bytes] in [target] tutto o niente: un file accanto, sul disco (`sync`), poi lo scambio. */
    fun atomicWrite(target: File, bytes: ByteArray) {
      target.parentFile?.mkdirs()
      val temp = File(target.parentFile, ".${target.name}.tmp")
      temp.outputStream().use { out ->
        out.write(bytes)
        out.fd.sync()
      }
      moveIntoPlace(temp, target)
    }

    /**
     * Mette [temp] (già sul disco) al posto di [target] con un solo scambio; dove `ATOMIC_MOVE` non c'è, il ripiego. R39.5 ·
     * E-312 · Solo lì: il ripiego di Android prima toglie [target] e poi rinomina, e dopo un altro errore (il disco pieno)
     * poteva non restare nessuno dei due. Se lo scambio non riesce esce l'errore, e [target] è quello di prima.
     */
    fun moveIntoPlace(temp: File, target: File) {
      try {
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
      } catch (_: AtomicMoveNotSupportedException) {
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
      }
    }
  }
}
