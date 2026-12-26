package dev.antigravity.fluidengine.vault

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.Key
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.PrivateKey
import java.security.ProviderException
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Il Keystore di Android per la cassaforte: le chiavi nascono nel chip separato (StrongBox) quando c'è, altrimenti
 * nell'ambiente protetto del processore, e non escono mai.
 *
 * - **StrongBox.** Si chiede sempre quando [VaultKeySpec.strongBox] è vero, e se il telefono non lo ha la chiave nasce
 *   nel TEE (`StrongBoxUnavailableException`, la strada che la documentazione indica). Anche un errore del chip con
 *   quei parametri ripiega sul TEE: una chiave un po' meno al riparo è meglio di nessuna chiave.
 * - **Le invalidazioni.** `KeyPermanentlyInvalidatedException` diventa [VaultException.Invalidated], col motivo letto
 *   dal blocco schermo: se non c'è più, è [VaultInvalidation.ScreenLockRemoved], altrimenti
 *   [VaultInvalidation.BiometricsChanged].
 * - **Le autenticazioni.** `UserNotAuthenticatedException`, o un `KeyStoreException` «utente non autenticato» dentro
 *   `doFinal`, diventano [VaultException.NeedsAuthentication].
 * - **Gli inciampi** (R39.5 · E-315). Un servizio delle chiavi che non risponde per un istante è
 *   [VaultException.Unavailable]: si riprova, e niente si butta. «Persa» ([VaultInvalidation.KeyLost]) si dice solo quando
 *   è certo ([isKeyLost]), e «non c'è» solo dopo averlo chiesto a `getKey`: `containsAlias` di Android risponde «no» anche
 *   per un errore. Per una chiave che sembra rovinata fra le due domande passa un secondo: leggendo **una volta per
 *   chiave e per processo**, salvando sempre, e mai sul filo principale, dove la prima risposta è [VaultException.Unavailable].
 *
 * [context] serve solo a leggere il blocco schermo (per il motivo di un'invalidazione e per [isDeviceSecure]) e, dalla
 * R38 (K-08), se il telefono è già stato sbloccato dopo l'accensione ([FluidKeystoreKey] non crea chiavi prima); senza,
 * il motivo è sempre «impronte cambiate» e il telefono si considera protetto e sbloccato.
 */
class AndroidVaultKeystore(context: Context? = null) : VaultKeystore {
  private val keyguard: KeyguardManager? = context?.applicationContext?.getSystemService(KeyguardManager::class.java)

  /** R38 · K-08 E1 · Il primo sblocco dopo l'accensione, se c'è un [context] ([FluidKeystoreKey] lo guarda). */
  private val userUnlocked: (() -> Boolean)? = context?.let { userUnlockedProbe(it.applicationContext ?: it) }

  /** R38 · K-08 E1 · Vero se il telefono è già stato sbloccato dall'accensione; vero anche senza [context]. */
  internal val isUserUnlocked: Boolean get() = userUnlocked?.invoke() ?: true

  @Volatile private var loaded: KeyStore? = null
  private val store: KeyStore get() = loaded ?: openStore()

  private fun openStore(): KeyStore = KeyStore.getInstance(Provider).apply { load(null) }.also { loaded = it }

  override val isDeviceSecure: Boolean
    get() = keyguard?.isDeviceSecure ?: true

  /**
   * Vero se c'è una chiave con questo nome, anche una che non vale più.
   *
   * R39.5 · E-315 · Falso solo se è certo: un «no» di `containsAlias` si richiede a `getKey`.
   *
   * @throws VaultException.Unavailable se il Keystore adesso non lo sa dire.
   */
  override fun contains(alias: String): Boolean {
    if (keystore { store.containsAlias(alias) }) return true
    return try {
      find(alias) != null
    } catch (_: VaultException.Invalidated) {
      true
    }
  }

  /**
   * Toglie la chiave. Nessun errore se non c'era.
   *
   * R39.5 · E-315 · Dopo controlla che non ci sia più. Prima un «no» falso la dava per tolta, ed era ancora lì.
   *
   * @throws VaultException.Unavailable se la chiave c'è ancora, o se il Keystore non lo sa dire.
   */
  override fun delete(alias: String) {
    val failure = try {
      keystore { store.deleteEntry(alias) }
      null
    } catch (e: VaultException) {
      e
    }
    if (contains(alias)) {
      throw failure ?: VaultException.Unavailable(VaultUnavailability.KeystoreError, KeyStoreException("la chiave «$alias» è ancora lì"))
    }
  }

  /**
   * La chiave [alias], o `null` se **di sicuro** non c'è.
   *
   * Da Android 12 `getKey` risponde `null` solo quando la chiave manca. Fino ad Android 11 lo fa anche se il servizio cade
   * proprio lì, e un `KeyStore` aperto prima della caduta non si riprende: si aspetta un momento e si chiede di nuovo con
   * uno appena aperto. Vale il secondo «no».
   */
  private fun find(alias: String): Key? {
    keystore { store.getKey(alias, null) }?.let { return it }
    if (Build.VERSION.SDK_INT > 30) return null
    SystemClock.sleep(SecondAskMillis)
    return keystore { openStore().getKey(alias, null) }
  }

  override fun createSecretKey(alias: String, spec: VaultKeySpec): VaultKeyInfo = create(alias, spec) { strongBox ->
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, Provider)
    generator.init(
      builder(alias, spec, strongBox)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build(),
    )
    generator.generateKey()
  }

  override fun createKeyPair(alias: String, spec: VaultKeySpec): VaultKeyInfo = create(alias, spec) { strongBox ->
    val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, Provider)
    generator.initialize(
      // Solo DECRYPT: la cifratura si fa in software con la pubblica, che non chiede niente.
      KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_DECRYPT)
        .applyCommon(spec, strongBox)
        .setKeySize(2048)
        .setDigests(KeyProperties.DIGEST_SHA256)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
        .build(),
    )
    generator.generateKeyPair()
  }

  override fun publicKey(alias: String): PublicKey? {
    val certificate = keystore { store.getCertificate(alias) } ?: run {
      // R39.5 · E-315 · Anche `getCertificate` risponde «niente» per un errore.
      if (!contains(alias)) return null
      throw VaultException.Unavailable(VaultUnavailability.KeystoreError, KeyStoreException("la pubblica di «$alias» non si legge"))
    }
    // Una copia in software: la pubblica del Keystore lavora solo col suo fornitore, e cifrare con lei non serve.
    return keystore {
      KeyFactory.getInstance(certificate.publicKey.algorithm).generatePublic(X509EncodedKeySpec(certificate.publicKey.encoded))
    }
  }

  override fun aesEncrypt(alias: String): VaultCipherOp = askTwiceIfLost(alias, sealing = true) {
    val key = secretKey(alias)
    val cipher = Cipher.getInstance(Gcm)
    initGuarded { cipher.init(Cipher.ENCRYPT_MODE, key) }
    AndroidOp(cipher, cipher.iv ?: ByteArray(0))
  }

  override fun aesDecrypt(alias: String, iv: ByteArray): VaultCipherOp = askTwiceIfLost(alias) {
    val key = secretKey(alias)
    val cipher = Cipher.getInstance(Gcm)
    initGuarded { cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(VaultCrypto.TagBits, iv)) }
    AndroidOp(cipher, iv)
  }

  override fun rsaDecrypt(alias: String): VaultCipherOp = askTwiceIfLost(alias) {
    val key = find(alias) as? PrivateKey ?: throw VaultException.Invalidated(VaultInvalidation.KeyLost)
    val cipher = Cipher.getInstance(VaultCrypto.RsaOaep)
    initGuarded { cipher.init(Cipher.DECRYPT_MODE, key, VaultCrypto.OaepParams) }
    AndroidOp(cipher, ByteArray(0))
  }

  // --- dentro -----------------------------------------------------------------------------------------------------

  /**
   * R39.5 · E-315 · Chi riceve «persa» butta, quindi un errore che lo dice si riprova una volta con un `KeyStore` appena aperto:
   * vale se il Keystore lo ripete. Non costa niente a chi ha una chiave buona. Un «non c'è» l'ha già chiesto due volte [find].
   *
   * Se l'errore può passare ([mayPass]) fra le due domande passa [LostAskMillis]: un guasto breve risponderebbe uguale a tutte e
   * due. Una chiave persa davvero lo costa una volta sola a chi legge ([lost]). Sul filo principale non si aspetta: la prima
   * volta è [VaultException.Unavailable], e «persa» lo dice una domanda fatta almeno [LostAskMillis] dopo.
   *
   * Chi salva ([sealing]) una chiave persa la rifà, quindi non si fida di quello che si è sentito leggendo: può venire da un
   * guasto passato da un pezzo. Aspetta e richiede sempre; vale solo la conferma di un attimo prima ([lostSealing]).
   */
  private fun askTwiceIfLost(alias: String, sealing: Boolean = false, operation: () -> VaultCipherOp): VaultCipherOp {
    val asked = SystemClock.uptimeMillis()
    val onMain = Looper.getMainLooper().isCurrentThread
    try {
      return operation().also { askAnew(alias) }
    } catch (e: VaultException.Invalidated) {
      if (e.cause == null) throw e
      loaded = null
      if (mayPass(e)) {
        val sure = if (sealing) lostSealing[alias]?.let { asked - it in 0L until LostAskMillis } == true else lost[alias] == ForSure
        if (sure) throw e
        if (!onMain) SystemClock.sleep(LostAskMillis)
      }
    }
    try {
      return operation().also { askAnew(alias) }
    } catch (e: VaultException.Invalidated) {
      if (mayPass(e)) {
        val since = (if (onMain) lost.putIfAbsent(alias, asked) else null) ?: asked
        if (SystemClock.uptimeMillis() - since < LostAskMillis) throw VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
        lost[alias] = ForSure
        if (sealing) lostSealing[alias] = SystemClock.uptimeMillis()
      }
      throw e
    }
  }

  /** Dimentica che la chiave [alias] sembrava persa: ha risposto, è nuova, o chi chiede sta per buttare i dati ([VaultSection.reset]). */
  internal fun askAnew(alias: String) {
    lost.remove(alias)
    lostSealing.remove(alias)
  }

  private fun secretKey(alias: String): SecretKey =
    find(alias) as? SecretKey ?: throw VaultException.Invalidated(VaultInvalidation.KeyLost)

  private fun create(alias: String, spec: VaultKeySpec, generate: (strongBox: Boolean) -> Unit): VaultKeyInfo {
    askAnew(alias)
    val wantStrongBox = spec.strongBox && Build.VERSION.SDK_INT >= 28
    if (wantStrongBox) {
      try {
        generate(true)
        return VaultKeyInfo(alias, spec.auth, strongBox = true)
      } catch (e: Exception) {
        if (!isStrongBoxRefusal(e)) throw translateCreation(e, spec)
        // Senza il controllo di [delete]: subito dopo la chiave nasce di nuovo con lo stesso nome.
        keystore { store.deleteEntry(alias) }
      }
    }
    try {
      generate(false)
    } catch (e: Exception) {
      throw translateCreation(e, spec)
    }
    return VaultKeyInfo(alias, spec.auth, strongBox = if (Build.VERSION.SDK_INT >= 28) false else null)
  }

  // StrongBoxUnavailableException e' un ProviderException: lo stesso ripiego copre il chip assente e il chip che rifiuta
  // quei parametri.
  private fun isStrongBoxRefusal(e: Throwable): Boolean = e is ProviderException

  private fun translateCreation(e: Exception, spec: VaultKeySpec): VaultException = when {
    e is VaultException -> e
    spec.auth == VaultKeyAuth.None -> VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
    // «Secure lock screen must be enabled» / «At least one biometric must be enrolled»: IllegalStateException
    // dentro InvalidAlgorithmParameterException, o diretta, secondo la versione.
    e.causes().any { it is IllegalStateException && it.message.orEmpty().contains("biometric", ignoreCase = true) } ->
      VaultException.Unavailable(VaultUnavailability.NoBiometrics, e)
    e.causes().any { it is IllegalStateException } || !isDeviceSecure ->
      VaultException.Unavailable(VaultUnavailability.NoScreenLock, e)
    else -> VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
  }

  private fun builder(alias: String, spec: VaultKeySpec, strongBox: Boolean): KeyGenParameterSpec.Builder =
    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).applyCommon(spec, strongBox)

  @Suppress("DEPRECATION")
  private fun KeyGenParameterSpec.Builder.applyCommon(spec: VaultKeySpec, strongBox: Boolean): KeyGenParameterSpec.Builder {
    if (strongBox && Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true)
    if (spec.unlockedDeviceRequired && Build.VERSION.SDK_INT >= 28) setUnlockedDeviceRequired(true)
    when (val auth = spec.auth) {
      VaultKeyAuth.None -> Unit
      VaultKeyAuth.BiometricEachUse -> {
        setUserAuthenticationRequired(true)
        setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) {
          setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
          setUserAuthenticationValidityDurationSeconds(-1)
        }
      }
      is VaultKeyAuth.Recent -> {
        setUserAuthenticationRequired(true)
        // Una finestra di tempo: un'impronta nuova non la invalida (la documentazione di
        // setInvalidatedByBiometricEnrollment), ma lo diciamo lo stesso.
        setInvalidatedByBiometricEnrollment(false)
        if (Build.VERSION.SDK_INT >= 30) {
          setUserAuthenticationParameters(auth.seconds, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
          setUserAuthenticationValidityDurationSeconds(auth.seconds)
        }
      }
    }
    return this
  }

  private inline fun initGuarded(block: () -> Unit) {
    try {
      block()
    } catch (e: KeyPermanentlyInvalidatedException) {
      throw VaultException.Invalidated(invalidationReason(), e)
    } catch (e: UserNotAuthenticatedException) {
      throw VaultException.NeedsAuthentication(e)
    } catch (e: InvalidKeyException) {
      if (needsAuthentication(e)) throw VaultException.NeedsAuthentication(e)
      throw failed(e)
    } catch (e: ProviderException) {
      throw fallen(e)
    } catch (e: NullPointerException) {
      throw fallen(e)
    }
  }

  /**
   * R39.5 · E-315 · Un errore del Keystore: [VaultException.Invalidated] solo se la chiave è persa per sempre
   * ([isKeyLost]), se no [VaultException.Unavailable]. Prima ogni `UnrecoverableKeyException` era una chiave persa, e con
   * quella parola chi usa la cassaforte butta i dati.
   */
  private fun failed(e: Exception): VaultException =
    if (isKeyLost(e)) VaultException.Invalidated(VaultInvalidation.KeyLost, e)
    else VaultException.Unavailable(VaultUnavailability.KeystoreError, e)

  /**
   * R39.5 · E-315 · Il servizio delle chiavi è caduto, o non è ancora ripartito (Android 8–11): esce come `ProviderException`
   * (`KeyStoreConnectException`) o come `NullPointerException`, che prima nessuno raccoglieva. Un `KeyStore` aperto in quel
   * momento resta guasto, quindi si butta e la prossima domanda ne apre uno nuovo.
   */
  private fun fallen(e: RuntimeException): VaultException {
    loaded = null
    return failed(e)
  }

  private fun invalidationReason(): VaultInvalidation =
    if (!isDeviceSecure) VaultInvalidation.ScreenLockRemoved else VaultInvalidation.BiometricsChanged

  private inner class AndroidOp(override val cipher: Cipher, override val iv: ByteArray) : VaultCipherOp {
    override fun associate(data: ByteArray) {
      if (data.isNotEmpty()) cipher.updateAAD(data)
    }

    override fun finish(input: ByteArray): ByteArray = try {
      cipher.doFinal(input)
    } catch (e: AEADBadTagException) {
      throw VaultException.Corrupt(cause = e)
    } catch (e: KeyPermanentlyInvalidatedException) {
      throw VaultException.Invalidated(invalidationReason(), e)
    } catch (e: IllegalBlockSizeException) {
      throw interrupted(e)
    } catch (e: BadPaddingException) {
      throw interrupted(e)
    } catch (e: IllegalStateException) {
      // Un Cipher dato a BiometricPrompt e poi annullato: non si può più usare.
      throw VaultException.NeedsAuthentication(e)
    } catch (e: ProviderException) {
      throw fallen(e)
    }

    /**
     * R39.5 · E-315 · Android dà `IllegalBlockSizeException` (o `BadPaddingException`) per quasi ogni errore del servizio a
     * metà di un'operazione, con l'errore vero nella causa. Il dato è rovinato di sicuro solo con `AEADBadTagException`, o
     * se una causa non c'è. «Persa» qui non basta: la chiave ha appena aperto l'operazione, e lo dirà la prossima domanda.
     */
    private fun interrupted(e: GeneralSecurityException): VaultException = when {
      needsAuthentication(e) -> VaultException.NeedsAuthentication(e)
      e.cause == null -> VaultException.Corrupt(cause = e)
      e.causes().any { it is KeyPermanentlyInvalidatedException } -> VaultException.Invalidated(invalidationReason(), e)
      mayPass(e) -> VaultException.Unavailable(VaultUnavailability.KeystoreError, e)
      else -> failed(e)
    }
  }

  private inline fun <T> keystore(block: () -> T): T = try {
    block()
  } catch (e: GeneralSecurityException) {
    throw failed(e)
  } catch (e: ProviderException) {
    throw fallen(e)
  } catch (e: NullPointerException) {
    throw fallen(e)
  }

  companion object {
    private const val Provider = "AndroidKeyStore"
    private const val Gcm = "AES/GCM/NoPadding"

    /** Fra il primo e il secondo «non c'è», fino ad Android 11: il servizio che cade riparte in qualche decina di ms. */
    private const val SecondAskMillis = 50L

    /** Fra il primo e il secondo «è rovinata»: un guasto del disco o del chip, se passa, di solito passa prima. */
    private const val LostAskMillis = 1_000L

    /**
     * Per nome, le chiavi che il Keystore dice rovinate senza essersi più smentito: [ForSure] se l'ha ripetuto dopo
     * [LostAskMillis], se no quando l'ha detto la prima volta sul filo principale. Vale per il processo, non per oggetto: di
     * [AndroidVaultKeystore] ne nascono tanti.
     */
    private val lost = ConcurrentHashMap<String, Long>()
    private const val ForSure = 0L

    /**
     * Quando una chiave si è confermata persa **a chi salvava**. Vale meno di [LostAskMillis]: il tempo di rifarla, che comincia
     * chiedendolo di nuovo ([FluidKeystoreKey.seal]), senza aspettare due volte.
     */
    private val lostSealing = ConcurrentHashMap<String, Long>()

    /**
     * Le frasi con cui Android dice «per sempre» quando non dà altro. `getKey` rifà l'eccezione col solo testo e senza la
     * causa (`AndroidKeyStoreSpi.engineGetKey`, Android 9–16); fino ad Android 12 il codice d'errore non si può leggere.
     */
    private val LostMessages = setOf("User changed or deleted their auth credentials", "Key permanently invalidated")

    /**
     * Come comincia il testo di `android.security.KeyStoreException` per una chiave rovinata: il chip non la riconosce più (−33,
     * di solito dopo un aggiornamento del sistema) o il suo file è guasto (8). Dopo, da Android 13, c'è dell'altro. Il codice
     * pubblico non basta: esiste da Android 13, e −33 lo dà come un errore qualunque (`ERROR_KEYMINT_FAILURE`).
     */
    private val LostBlobs = listOf("Invalid key blob", "Key blob corrupted")

    /** Per nome: la classe è pubblica solo da Android 13, e c'è da prima. */
    private const val ServiceError = "android.security.KeyStoreException"

    /**
     * R39.5 · E-315 · Vero se [error], uscito dal Keystore di Android, dice che la chiave è **persa per sempre**: invalidata,
     * rovinata, o sparita. Falso per tutto il resto, che può passare: si riprova, e niente si butta.
     *
     * Serve a chi tiene una chiave sua nel Keystore, fuori dalla cassaforte, e deve decidere se rifarla. Prima di farlo
     * si chiede una seconda volta, **dopo un secondo** e con un `KeyStore` appena aperto, come fa la cassaforte: «rovinata» lo
     * dice anche un disco o un chip che per un attimo non risponde.
     */
    fun isKeyLost(error: Throwable): Boolean = mayPass(error) || error.causes().any { cause ->
      cause is KeyPermanentlyInvalidatedException ||
        (Build.VERSION.SDK_INT >= 33 && cause is android.security.KeyStoreException &&
          cause.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_DOES_NOT_EXIST) ||
        cause.message.orEmpty() in LostMessages
    }

    /**
     * Vero se [error] dice «rovinata» con parole che valgono anche per un guasto di un attimo. «Key blob corrupted» fino ad
     * Android 11 esce anche se il disco non legge il file (`keystore/blob.cpp`, `readBlob`), «Invalid key blob» anche se l'archivio
     * sicuro del chip non risponde.
     */
    private fun mayPass(error: Throwable): Boolean = error.causes().any { cause ->
      (Build.VERSION.SDK_INT >= 33 && cause is android.security.KeyStoreException &&
        cause.numericErrorCode == android.security.KeyStoreException.ERROR_KEY_CORRUPTED) ||
        (cause.javaClass.name == ServiceError && LostBlobs.any { cause.message.orEmpty().startsWith(it) })
    }

    /** Vero se fra le cause c'è il «chiave non autenticata» del Keystore (Android 6–16). */
    internal fun needsAuthentication(e: Throwable): Boolean = e.causes().any { cause ->
      cause is UserNotAuthenticatedException ||
        (Build.VERSION.SDK_INT >= 33 && cause is android.security.KeyStoreException &&
          cause.numericErrorCode == android.security.KeyStoreException.ERROR_USER_AUTHENTICATION_REQUIRED) ||
        cause.message.orEmpty().contains("not authenticated", ignoreCase = true)
    }

    private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause.takeIf { c -> c !== it } }
  }
}
