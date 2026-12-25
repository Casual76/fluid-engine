package dev.antigravity.fluidengine.vault

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.AlgorithmParameters
import java.security.InvalidKeyException
import java.security.Key
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.Cipher
import javax.crypto.CipherSpi
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * R39.5 · E-315 · Un «AndroidKeyStore» finto che **inciampa** come quello vero quando il servizio delle chiavi non risponde
 * per un istante. Le chiavi (AES) ci sono sempre: sono le risposte a essere sbagliate.
 *
 * Le regole vengono dai sorgenti di Android, letti il 25/12/2026:
 * - `containsAlias` risponde «no» per qualunque errore (`AndroidKeyStoreSpi`, Android 8–16);
 * - `getKey` lancia `UnrecoverableKeyException` **con una causa** per un errore del servizio, e **senza causa** per una
 *   chiave invalidata per sempre; `null` vuol dire «non c'è», ma fino ad Android 11 anche «il servizio è caduto adesso»;
 * - `doFinal` dà `IllegalBlockSizeException` con la causa per quasi ogni errore del servizio
 *   (`AndroidKeyStoreCipherSpiBase.engineDoFinal`, ramo generico).
 */
internal object StumblingKeyStore {
  val keys = LinkedHashMap<String, SecretKeySpec>()

  /** Chiamata prima di ogni `getKey`: può lanciare. */
  var onGetKey: (() -> Unit)? = null

  /** Quante volte `getKey` risponde `null` per una chiave che c'è. */
  var nulls = 0

  /** Chiamata prima di ogni `Cipher.init`: può lanciare. Da Android 12 è qui che una chiave non più riconosciuta lo dice. */
  var onInit: (() -> Unit)? = null

  /** Chiamata prima di ogni `doFinal`: può lanciare. */
  var onFinish: (() -> Unit)? = null

  /**
   * Il servizio non è ancora ripartito: un `KeyStore` aperto adesso resta guasto per sempre, e ogni domanda dà
   * `NullPointerException` (Android 8–11, `KeyStore.getInstance()` accetta un collegamento nullo).
   */
  var openBroken = false

  /** Quante volte `containsAlias` risponde «no» per una chiave che c'è. */
  var lies = 0
  var created = 0

  fun install() {
    reset()
    Security.removeProvider("AndroidKeyStore")
    Security.insertProviderAt(StumblingProvider(), 1)
  }

  fun uninstall() {
    Security.removeProvider("AndroidKeyStore")
    reset()
  }

  private fun reset() {
    keys.clear()
    calm()
    created = 0
  }

  /** Il servizio risponde di nuovo. */
  fun calm() {
    onGetKey = null
    onInit = null
    onFinish = null
    openBroken = false
    nulls = 0
    lies = 0
  }
}

private class StumblingProvider : Provider("AndroidKeyStore", 1.0, "Keystore che inciampa") {
  init {
    put("KeyStore.AndroidKeyStore", StumblingKeyStoreSpi::class.java.name)
    put("KeyGenerator.AES", StumblingKeyGeneratorSpi::class.java.name)
    put("Cipher.AES/GCM/NoPadding", StumblingCipherSpi::class.java.name)
  }
}

internal class StumblingKey(val alias: String) : SecretKey {
  override fun getAlgorithm() = "AES"
  override fun getFormat(): String? = null
  override fun getEncoded(): ByteArray? = null
}

class StumblingKeyStoreSpi : KeyStoreSpi() {
  private val broken = StumblingKeyStore.openBroken

  override fun engineGetKey(alias: String, password: CharArray?): Key? {
    if (broken) throw NullPointerException("mBinder")
    StumblingKeyStore.onGetKey?.invoke()
    if (alias !in StumblingKeyStore.keys) return null
    if (StumblingKeyStore.nulls > 0) {
      StumblingKeyStore.nulls--
      return null
    }
    return StumblingKey(alias)
  }

  override fun engineContainsAlias(alias: String): Boolean {
    if (broken) throw NullPointerException("mBinder")
    if (alias !in StumblingKeyStore.keys) return false
    if (StumblingKeyStore.lies > 0) {
      StumblingKeyStore.lies--
      return false
    }
    return true
  }

  override fun engineDeleteEntry(alias: String) {
    StumblingKeyStore.keys.remove(alias)
  }

  override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
  override fun engineGetCertificate(alias: String): Certificate? = null
  override fun engineGetCreationDate(alias: String): Date = Date()
  override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = throw KeyStoreException("qui no")
  override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = throw KeyStoreException("qui no")
  override fun engineSetCertificateEntry(alias: String, cert: Certificate) = throw KeyStoreException("qui no")
  override fun engineAliases(): Enumeration<String> = Collections.enumeration(StumblingKeyStore.keys.keys.toList())
  override fun engineSize() = StumblingKeyStore.keys.size
  override fun engineIsKeyEntry(alias: String) = engineContainsAlias(alias)
  override fun engineIsCertificateEntry(alias: String) = false
  override fun engineGetCertificateAlias(cert: Certificate): String? = null
  override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
  override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}

class StumblingKeyGeneratorSpi : KeyGeneratorSpi() {
  private var alias: String? = null
  override fun engineInit(random: SecureRandom?) = throw IllegalStateException("serve un KeyGenParameterSpec")
  override fun engineInit(keysize: Int, random: SecureRandom?) = throw IllegalStateException("serve un KeyGenParameterSpec")
  override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
    alias = (params as KeyGenParameterSpec).keystoreAlias
  }

  override fun engineGenerateKey(): SecretKey {
    val name = checkNotNull(alias)
    // Come Android: una chiave con lo stesso nome prende il posto di quella che c'era.
    StumblingKeyStore.keys[name] = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
    StumblingKeyStore.created++
    return StumblingKey(name)
  }
}

class StumblingCipherSpi : CipherSpi() {
  private val inner = Cipher.getInstance("AES/GCM/NoPadding", "SunJCE")

  private fun init(opmode: Int, key: Key?, params: AlgorithmParameterSpec?) {
    val alias = (key as? StumblingKey)?.alias ?: throw InvalidKeyException("non è una chiave di questo Keystore")
    StumblingKeyStore.onInit?.invoke()
    val secret = StumblingKeyStore.keys[alias] ?: throw InvalidKeyException("chiave sparita")
    inner.init(opmode, secret, params ?: GCMParameterSpec(128, ByteArray(12).also { SecureRandom().nextBytes(it) }))
  }

  override fun engineInit(opmode: Int, key: Key?, random: SecureRandom?) = init(opmode, key, null)
  override fun engineInit(opmode: Int, key: Key?, params: AlgorithmParameterSpec?, random: SecureRandom?) = init(opmode, key, params)
  override fun engineInit(opmode: Int, key: Key?, params: AlgorithmParameters?, random: SecureRandom?) =
    init(opmode, key, params?.getParameterSpec(GCMParameterSpec::class.java))

  override fun engineSetMode(mode: String?) = Unit
  override fun engineSetPadding(padding: String?) = Unit
  override fun engineGetBlockSize(): Int = 16
  override fun engineGetOutputSize(inputLen: Int): Int = inner.getOutputSize(inputLen)
  override fun engineGetIV(): ByteArray? = inner.iv
  override fun engineGetParameters(): AlgorithmParameters? = inner.parameters
  override fun engineUpdateAAD(src: ByteArray, offset: Int, len: Int) = inner.updateAAD(src, offset, len)
  override fun engineUpdate(input: ByteArray, inputOffset: Int, inputLen: Int): ByteArray? = inner.update(input, inputOffset, inputLen)
  override fun engineUpdate(input: ByteArray, inputOffset: Int, inputLen: Int, output: ByteArray, outputOffset: Int): Int =
    inner.update(input, inputOffset, inputLen, output, outputOffset)

  override fun engineDoFinal(input: ByteArray?, inputOffset: Int, inputLen: Int): ByteArray {
    StumblingKeyStore.onFinish?.invoke()
    return inner.doFinal(input ?: ByteArray(0), inputOffset, inputLen)
  }

  override fun engineDoFinal(input: ByteArray?, inputOffset: Int, inputLen: Int, output: ByteArray, outputOffset: Int): Int {
    StumblingKeyStore.onFinish?.invoke()
    return inner.doFinal(input ?: ByteArray(0), inputOffset, inputLen, output, outputOffset)
  }
}
