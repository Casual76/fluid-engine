package dev.antigravity.fluidengine.account.host.server

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import androidx.test.core.app.ApplicationProvider
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.security.InvalidKeyException
import java.security.Key
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyPairGeneratorSpi
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.PrivateKey
import java.security.Provider
import java.security.ProviderException
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Security
import java.security.Signature
import java.security.SignatureException
import java.security.SignatureSpi
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.interfaces.ECPublicKey
import java.security.spec.AlgorithmParameterSpec
import java.security.spec.ECGenParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R40 · E-215 · `AndroidKeystoreDeviceKey.stored()` non deve mai inghiottire un errore transitorio del Keystore e
 * rigenerare silenziosamente la coppia di chiavi (rompendo `pampa-device-proof` sulle ripetizioni entro 24h di
 * `/v1/recovery/redeem`). Rigenera **solo** quando la chiave è assente (`entry == null`) o permanentemente invalidata
 * (`KeyPermanentlyInvalidatedException` o codice irrevocabile equivalente).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceKeyE215R40Test {

  @Before fun install() = ControlledDeviceKeyStore.install()

  @After fun uninstall() = ControlledDeviceKeyStore.uninstall()

  @Test
  fun `chiave assente - genera regolarmente e firma con la chiave nel Keystore`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.assente"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val jwk = key.publicJwk
    val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
    assertEquals(DeviceKey.jwkOf(stored), jwk)
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    val data = "prova dispositivo".toByteArray()
    assertTrue(ControlledDeviceKeyStore.verify(stored, data, key.sign(data)))
    assertEquals("nessuna rigenerazione sulla firma", 1, ControlledDeviceKeyStore.generated.get())
  }

  @Test
  fun `errore transitorio KeyStoreException su getEntry - propaga senza rigenerare ne' sovrascrivere la chiave`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.transient.keystore"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalPub = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    ControlledDeviceKeyStore.getEntryError = { KeyStoreException("keystore temporaneamente occupato") }
    try {
      key.publicJwk
      fail("doveva propagare KeyStoreException su publicJwk")
    } catch (e: KeyStoreException) {
      assertTrue(e.message.orEmpty().contains("temporaneamente occupato"))
    }
    try {
      key.sign("rinnovo".toByteArray())
      fail("doveva propagare KeyStoreException su sign")
    } catch (e: KeyStoreException) {
      assertTrue(e.message.orEmpty().contains("temporaneamente occupato"))
    }
    assertEquals("non deve rigenerare su errore transitorio", 1, ControlledDeviceKeyStore.generated.get())
    assertEquals("non deve cancellare la chiave esistente", 0, ControlledDeviceKeyStore.deleted.get())
    assertEquals(
      "la chiave nel Keystore resta identica",
      originalPub,
      ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey,
    )

    // Quando l'errore transitorio rientra, si continua a usare la stessa chiave originale.
    ControlledDeviceKeyStore.getEntryError = null
    assertEquals(originalJwk, key.publicJwk)
    val data = "ripetizione redeem".toByteArray()
    assertTrue(ControlledDeviceKeyStore.verify(originalPub, data, key.sign(data)))
    assertEquals(1, ControlledDeviceKeyStore.generated.get())
  }

  @Test
  fun `errore transitorio ProviderException su getEntry - propaga senza rigenerare ne' sovrascrivere la chiave`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.transient.provider"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalPub = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    ControlledDeviceKeyStore.getEntryError = { ProviderException("binder keystore temporaneamente non disponibile") }
    try {
      key.publicJwk
      fail("doveva propagare ProviderException su publicJwk")
    } catch (e: ProviderException) {
      assertTrue(e.message.orEmpty().contains("temporaneamente non disponibile"))
    }
    try {
      key.sign("rinnovo".toByteArray())
      fail("doveva propagare ProviderException su sign")
    } catch (e: ProviderException) {
      assertTrue(e.message.orEmpty().contains("temporaneamente non disponibile"))
    }
    assertEquals("non deve rigenerare su ProviderException generica", 1, ControlledDeviceKeyStore.generated.get())
    assertEquals(0, ControlledDeviceKeyStore.deleted.get())
    assertEquals(originalPub, ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey)

    ControlledDeviceKeyStore.getEntryError = null
    assertEquals(originalJwk, key.publicJwk)
    val data = "ripetizione redeem".toByteArray()
    assertTrue(ControlledDeviceKeyStore.verify(originalPub, data, key.sign(data)))
    assertEquals(1, ControlledDeviceKeyStore.generated.get())
  }

  @Test
  fun `UnrecoverableKeyException generica o dispositivo bloccato - propagano senza rigenerare`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.transient.unrecoverable"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalPub = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey

    ControlledDeviceKeyStore.getEntryError = { UnrecoverableKeyException("errore transitorio keystore") }
    try {
      key.publicJwk
      fail("doveva propagare UnrecoverableKeyException generica")
    } catch (_: UnrecoverableKeyException) {
      // Atteso: su Android anche errori transitori del demone Keystore vengono incapsulati in UnrecoverableKeyException.
    }
    assertEquals(1, ControlledDeviceKeyStore.generated.get())
    assertEquals(originalPub, ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey)

    ControlledDeviceKeyStore.getEntryError = { UserNotAuthenticatedException("telefono bloccato") }
    try {
      key.sign("rinnovo".toByteArray())
      fail("doveva propagare UserNotAuthenticatedException")
    } catch (_: UserNotAuthenticatedException) {
      // Atteso.
    }
    assertEquals(1, ControlledDeviceKeyStore.generated.get())
    assertEquals(originalPub, ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey)

    ControlledDeviceKeyStore.getEntryError = null
    assertEquals(originalJwk, key.publicJwk)
  }

  @Test
  fun `chiave permanentemente invalidata su getEntry - elimina e rigenera regolarmente`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.invalidata.diretta"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val invalidatedPrivate = ControlledDeviceKeyStore.entries.getValue(alias).private
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    ControlledDeviceKeyStore.getEntryError = { a ->
      if (ControlledDeviceKeyStore.entries[a]?.private === invalidatedPrivate) {
        KeyPermanentlyInvalidatedException("chiave invalidata in modo permanente")
      } else {
        null
      }
    }

    val regeneratedJwk = key.publicJwk
    assertNotEquals("deve nascere una nuova coppia", originalJwk, regeneratedJwk)
    assertEquals(2, ControlledDeviceKeyStore.generated.get())
    assertEquals(1, ControlledDeviceKeyStore.deleted.get())
    val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
    assertEquals(DeviceKey.jwkOf(stored), regeneratedJwk)
    val data = "dopo invalidazione".toByteArray()
    assertTrue(ControlledDeviceKeyStore.verify(stored, data, key.sign(data)))
  }

  @Test
  fun `chiave permanentemente invalidata incapsulata in UnrecoverableKeyException - elimina e rigenera`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.invalidata.wrapped"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val invalidatedPrivate = ControlledDeviceKeyStore.entries.getValue(alias).private
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    ControlledDeviceKeyStore.getEntryError = { a ->
      if (ControlledDeviceKeyStore.entries[a]?.private === invalidatedPrivate) {
        UnrecoverableKeyException("chiave non più recuperabile").apply {
          initCause(KeyPermanentlyInvalidatedException("invalidata"))
        }
      } else {
        null
      }
    }

    val regeneratedJwk = key.publicJwk
    assertNotEquals(originalJwk, regeneratedJwk)
    assertEquals(2, ControlledDeviceKeyStore.generated.get())
    assertEquals(1, ControlledDeviceKeyStore.deleted.get())
    val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
    assertEquals(DeviceKey.jwkOf(stored), regeneratedJwk)
    assertTrue(ControlledDeviceKeyStore.verify(stored, "ok".toByteArray(), key.sign("ok".toByteArray())))
  }

  @Test
  fun `chiave permanentemente invalidata durante initSign - elimina e rigenera una volta sola`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.invalidata.sign"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    // Come su Android reale, una chiave hardware del Keystore è opaca (nessun encoding esportabile), così
    // `Signature.getInstance` non può ripiegare su un altro provider software quando `initSign` la rifiuta.
    val invalidatedPrivate = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(invalidatedPrivate, originalEntry.cert)
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    val sigProvider = InvalidatingSignatureProvider(invalidatedPrivate)
    Security.insertProviderAt(sigProvider, 1)
    try {
      val data = "firma dopo invalidazione".toByteArray()
      val sig = key.sign(data)
      val regeneratedJwk = key.publicJwk
      assertNotEquals(originalJwk, regeneratedJwk)
      assertEquals(2, ControlledDeviceKeyStore.generated.get())
      assertEquals(1, ControlledDeviceKeyStore.deleted.get())
      val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
      assertEquals(DeviceKey.jwkOf(stored), regeneratedJwk)
      assertTrue(ControlledDeviceKeyStore.verify(stored, data, sig))
    } finally {
      Security.removeProvider(sigProvider.name)
    }
  }

  @Test
  fun `ERROR_KEY_CORRUPTED durante Signature initSign in InvalidKeyException - elimina e rigenera una volta sola`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.corrupted.initsign"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    val corruptedKey = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(corruptedKey, originalEntry.cert)

    val corrupted = androidKeyStoreException(RAW_VALUE_CORRUPTED, "chiave corrotta")
    assertEquals(android.security.KeyStoreException.ERROR_KEY_CORRUPTED, corrupted.numericErrorCode)
    assertEquals(false, corrupted.isTransientFailure)

    val sigProvider = ControlledSignatureProvider(
      onInitSign = { priv -> if (priv === corruptedKey) throw InvalidKeyException("initSign fallito", corrupted) },
    )
    Security.insertProviderAt(sigProvider, 1)
    try {
      val data = "firma dopo corruzione initSign".toByteArray()
      val sig = key.sign(data)
      val regeneratedJwk = key.publicJwk
      assertNotEquals(originalJwk, regeneratedJwk)
      assertEquals(2, ControlledDeviceKeyStore.generated.get())
      assertEquals(1, ControlledDeviceKeyStore.deleted.get())
      val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
      assertTrue(ControlledDeviceKeyStore.verify(stored, data, sig))
    } finally {
      Security.removeProvider(sigProvider.name)
    }
  }

  @Test
  fun `ERROR_KEY_CORRUPTED durante Signature sign in SignatureException - elimina e rigenera una volta sola`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.corrupted.sign"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    val corruptedKey = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(corruptedKey, originalEntry.cert)

    val corrupted = androidKeyStoreException(RAW_VALUE_CORRUPTED, "chiave corrotta in sign")
    val sigProvider = ControlledSignatureProvider(
      acceptOpaqueKey = corruptedKey,
      onSign = { priv -> if (priv === corruptedKey) throw SignatureException("sign fallito", corrupted) },
    )
    Security.insertProviderAt(sigProvider, 1)
    try {
      val data = "firma dopo corruzione sign".toByteArray()
      val sig = key.sign(data)
      val regeneratedJwk = key.publicJwk
      assertNotEquals(originalJwk, regeneratedJwk)
      assertEquals(2, ControlledDeviceKeyStore.generated.get())
      assertEquals(1, ControlledDeviceKeyStore.deleted.get())
      val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
      assertTrue(ControlledDeviceKeyStore.verify(stored, data, sig))
    } finally {
      Security.removeProvider(sigProvider.name)
    }
  }

  @Test
  fun `errore transitorio android security KeyStoreException durante initSign o sign - propaga senza rigenerare`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.transient.sign"
    val key = AndroidKeystoreDeviceKey(context, alias)
    key.publicJwk

    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    val transientKey = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(transientKey, originalEntry.cert)

    val transientError = androidKeyStoreException(RAW_SYSTEM_ERROR, "errore sistema temporaneo")
    assertEquals(android.security.KeyStoreException.ERROR_INTERNAL_SYSTEM_ERROR, transientError.numericErrorCode)

    val sigProvider = ControlledSignatureProvider(
      acceptOpaqueKey = transientKey,
      onSign = { priv -> if (priv === transientKey) throw SignatureException("temporaneo", transientError) },
    )
    Security.insertProviderAt(sigProvider, 1)
    try {
      try {
        key.sign("prova".toByteArray())
        fail("doveva propagare SignatureException")
      } catch (e: SignatureException) {
        assertTrue(e.cause is android.security.KeyStoreException)
      }
      assertEquals("non deve rigenerare su errore transitorio in sign", 1, ControlledDeviceKeyStore.generated.get())
      assertEquals(0, ControlledDeviceKeyStore.deleted.get())
    } finally {
      Security.removeProvider(sigProvider.name)
    }
  }

  @Test
  fun `ERROR_KEY_DOES_NOT_EXIST o destroy concorrente durante sign - non rigenera la chiave cancellata`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.destroy.race"
    val key = AndroidKeystoreDeviceKey(context, alias)
    key.publicJwk

    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    val racingKey = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(racingKey, originalEntry.cert)

    // Caso 1: ERROR_KEY_DOES_NOT_EXIST durante sign() non deve rigenerare.
    val missing = androidKeyStoreException(RAW_KEY_NOT_FOUND, "chiave rimossa")
    assertEquals(android.security.KeyStoreException.ERROR_KEY_DOES_NOT_EXIST, missing.numericErrorCode)
    val missingProvider = ControlledSignatureProvider(
      acceptOpaqueKey = racingKey,
      onSign = { priv -> if (priv === racingKey) throw SignatureException("rimossa", missing) },
    )
    Security.insertProviderAt(missingProvider, 1)
    try {
      try {
        key.sign("prova".toByteArray())
        fail("doveva propagare SignatureException con ERROR_KEY_DOES_NOT_EXIST")
      } catch (e: SignatureException) {
        assertTrue(e.cause is android.security.KeyStoreException)
      }
      assertEquals(1, ControlledDeviceKeyStore.generated.get())
    } finally {
      Security.removeProvider(missingProvider.name)
    }

    // Caso 2: destroy() concorrente mentre initSign fallisce con KeyPermanentlyInvalidatedException -> non ricrea la chiave.
    val destroyProvider = ControlledSignatureProvider(
      onInitSign = { priv ->
        if (priv === racingKey) {
          key.destroy()
          throw KeyPermanentlyInvalidatedException("invalidata mentre destroy è passato")
        }
      },
    )
    Security.insertProviderAt(destroyProvider, 1)
    try {
      try {
        key.sign("prova".toByteArray())
        fail("doveva propagare senza ricreare la chiave dopo destroy")
      } catch (_: KeyPermanentlyInvalidatedException) {
        // Atteso.
      }
      assertEquals("non deve rigenerare dopo destroy concorrente", 1, ControlledDeviceKeyStore.generated.get())
      assertEquals("la voce deve restare assente dopo destroy", null, ControlledDeviceKeyStore.entries[alias])
    } finally {
      Security.removeProvider(destroyProvider.name)
    }
  }

  @Test
  fun `due fili concorrenti su initSign invalidato - rigenera una sola volta e firmano entrambi con la nuova chiave`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.concurrent.initsign"
    val key = AndroidKeystoreDeviceKey(context, alias)
    key.publicJwk

    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    val invalidatedKey = OpaqueInvalidatedKey()
    ControlledDeviceKeyStore.entries[alias] = ControlledDeviceKeyStore.Entry(invalidatedKey, originalEntry.cert)

    val bothAtInitSign = CountDownLatch(2)
    val sigProvider = ControlledSignatureProvider(
      onInitSign = { priv ->
        if (priv === invalidatedKey) {
          bothAtInitSign.countDown()
          assertTrue(bothAtInitSign.await(5, TimeUnit.SECONDS))
          throw KeyPermanentlyInvalidatedException("invalidata concorrente")
        }
      },
    )
    Security.insertProviderAt(sigProvider, 1)
    try {
      val data1 = "filo 1".toByteArray()
      val data2 = "filo 2".toByteArray()
      val sig1 = AtomicReference<ByteArray>()
      val sig2 = AtomicReference<ByteArray>()
      val err = AtomicReference<Throwable>()
      val t1 = thread { runCatching { sig1.set(key.sign(data1)) }.onFailure { err.compareAndSet(null, it) } }
      val t2 = thread { runCatching { sig2.set(key.sign(data2)) }.onFailure { err.compareAndSet(null, it) } }
      t1.join(10_000)
      t2.join(10_000)
      err.get()?.let { throw it }

      assertEquals("una sola rigenerazione condivisa tra i due fili", 2, ControlledDeviceKeyStore.generated.get())
      val stored = ControlledDeviceKeyStore.entries.getValue(alias).cert.publicKey as ECPublicKey
      assertTrue(ControlledDeviceKeyStore.verify(stored, data1, sig1.get()))
      assertTrue(ControlledDeviceKeyStore.verify(stored, data2, sig2.get()))
    } finally {
      Security.removeProvider(sigProvider.name)
    }
  }

  @Test
  @Config(sdk = [32])
  fun `su API 32 - errore transitorio propaga e KeyPermanentlyInvalidatedException rigenera senza toccare API 33`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val alias = "prova.r40.e215.api32"
    val key = AndroidKeystoreDeviceKey(context, alias)

    val originalJwk = key.publicJwk
    val originalEntry = ControlledDeviceKeyStore.entries.getValue(alias)
    ControlledDeviceKeyStore.getEntryError = { KeyStoreException("errore transitorio api32") }
    try {
      key.publicJwk
      fail("doveva propagare su API 32")
    } catch (_: KeyStoreException) {
      // Atteso.
    }
    assertEquals(1, ControlledDeviceKeyStore.generated.get())

    ControlledDeviceKeyStore.getEntryError = { a ->
      if (ControlledDeviceKeyStore.entries[a]?.private === originalEntry.private) {
        KeyPermanentlyInvalidatedException("invalidata api32")
      } else {
        null
      }
    }
    val regenerated = key.publicJwk
    assertNotEquals(originalJwk, regenerated)
    assertEquals(2, ControlledDeviceKeyStore.generated.get())
  }

  private fun androidKeyStoreException(rawCode: Int, message: String): android.security.KeyStoreException =
    android.security.KeyStoreException::class.java
      .getDeclaredConstructor(Int::class.javaPrimitiveType, String::class.java)
      .newInstance(rawCode, message)

  private companion object {
    const val RAW_SYSTEM_ERROR = 4
    const val RAW_KEY_NOT_FOUND = 7
    const val RAW_VALUE_CORRUPTED = 8
  }
}

internal object ControlledDeviceKeyStore {
  class Entry(val private: PrivateKey, val cert: Certificate)

  val entries = ConcurrentHashMap<String, Entry>()
  val generated = AtomicInteger()
  val deleted = AtomicInteger()
  @Volatile var getEntryError: ((String) -> Throwable?)? = null
  val bc = BouncyCastleProvider()

  fun install() {
    entries.clear()
    generated.set(0)
    deleted.set(0)
    getEntryError = null
    Security.removeProvider("AndroidKeyStore")
    Security.addProvider(ControlledDeviceProvider())
    if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) Security.addProvider(BouncyCastleProvider())
  }

  fun uninstall() {
    getEntryError = null
    Security.removeProvider("AndroidKeyStore")
    entries.clear()
  }

  fun verify(key: PublicKey, data: ByteArray, jose: ByteArray): Boolean {
    fun int(b: ByteArray): ByteArray {
      val v = BigInteger(1, b).toByteArray()
      return byteArrayOf(0x02, v.size.toByte()) + v
    }
    val body = int(jose.copyOfRange(0, 32)) + int(jose.copyOfRange(32, 64))
    val der = byteArrayOf(0x30, body.size.toByte()) + body
    return Signature.getInstance("SHA256withECDSA", bc).run {
      initVerify(key)
      update(data)
      verify(der)
    }
  }
}

private class ControlledDeviceProvider : Provider("AndroidKeyStore", 1.0, "Keystore controllato per E-215") {
  init {
    put("KeyStore.AndroidKeyStore", ControlledDeviceKeyStoreSpi::class.java.name)
    put("KeyPairGenerator.EC", ControlledDeviceKeyPairGeneratorSpi::class.java.name)
  }
}

private class ControlledEcCert(private val key: PublicKey) : Certificate("X.509") {
  override fun getEncoded(): ByteArray = key.encoded
  override fun verify(key: PublicKey?) = Unit
  override fun verify(key: PublicKey?, sigProvider: String?) = Unit
  override fun toString(): String = "ControlledEcCert"
  override fun getPublicKey(): PublicKey = key
}

class ControlledDeviceKeyStoreSpi : KeyStoreSpi() {
  override fun engineGetKey(alias: String, password: CharArray?): Key? = ControlledDeviceKeyStore.entries[alias]?.private
  override fun engineGetCertificateChain(alias: String): Array<Certificate>? = ControlledDeviceKeyStore.entries[alias]?.let { arrayOf(it.cert) }
  override fun engineGetCertificate(alias: String): Certificate? = ControlledDeviceKeyStore.entries[alias]?.cert
  override fun engineGetCreationDate(alias: String): Date = Date(0)

  override fun engineGetEntry(alias: String, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? {
    ControlledDeviceKeyStore.getEntryError?.invoke(alias)?.let { throw it }
    return ControlledDeviceKeyStore.entries[alias]?.let { KeyStore.PrivateKeyEntry(it.private, arrayOf(it.cert)) }
  }

  override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
  override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
  override fun engineSetCertificateEntry(alias: String, cert: Certificate) = throw UnsupportedOperationException()
  override fun engineDeleteEntry(alias: String) {
    ControlledDeviceKeyStore.deleted.incrementAndGet()
    ControlledDeviceKeyStore.entries.remove(alias)
  }
  override fun engineAliases(): Enumeration<String> = Collections.enumeration(ControlledDeviceKeyStore.entries.keys.toList())
  override fun engineContainsAlias(alias: String): Boolean = ControlledDeviceKeyStore.entries.containsKey(alias)
  override fun engineSize(): Int = ControlledDeviceKeyStore.entries.size
  override fun engineIsKeyEntry(alias: String): Boolean = ControlledDeviceKeyStore.entries.containsKey(alias)
  override fun engineIsCertificateEntry(alias: String): Boolean = false
  override fun engineGetCertificateAlias(cert: Certificate): String? = null
  override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
  override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}

class ControlledDeviceKeyPairGeneratorSpi : KeyPairGeneratorSpi() {
  private var alias: String? = null

  override fun initialize(keysize: Int, random: SecureRandom?) = throw UnsupportedOperationException()

  override fun initialize(params: AlgorithmParameterSpec, random: SecureRandom?) {
    alias = (params as KeyGenParameterSpec).keystoreAlias
  }

  override fun generateKeyPair(): KeyPair {
    ControlledDeviceKeyStore.generated.incrementAndGet()
    val pair = KeyPairGenerator.getInstance("EC", ControlledDeviceKeyStore.bc).run {
      initialize(ECGenParameterSpec("secp256r1"))
      generateKeyPair()
    }
    ControlledDeviceKeyStore.entries[alias!!] = ControlledDeviceKeyStore.Entry(pair.private, ControlledEcCert(pair.public))
    return pair
  }
}

private class OpaqueInvalidatedKey : PrivateKey {
  override fun getAlgorithm(): String = "EC"
  override fun getFormat(): String? = null
  override fun getEncoded(): ByteArray? = null
}

private class InvalidatingSignatureProvider(
  invalidatedKey: PrivateKey,
) : Provider("ControlledInvalidatingSigE215", 1.0, "Signature controllata per E-215") {
  init {
    InvalidatingSignatureSpi.invalidatedKey = invalidatedKey
    put("Signature.SHA256withECDSA", InvalidatingSignatureSpi::class.java.name)
  }
}

class InvalidatingSignatureSpi : SignatureSpi() {
  private val delegate = Signature.getInstance("SHA256withECDSA", ControlledDeviceKeyStore.bc)

  override fun engineInitVerify(publicKey: PublicKey) = delegate.initVerify(publicKey)

  override fun engineInitSign(privateKey: PrivateKey) {
    if (privateKey === invalidatedKey) throw KeyPermanentlyInvalidatedException("chiave invalidata a initSign")
    delegate.initSign(privateKey)
  }

  override fun engineUpdate(b: Byte) = delegate.update(b)
  override fun engineUpdate(b: ByteArray, off: Int, len: Int) = delegate.update(b, off, len)
  override fun engineSign(): ByteArray = delegate.sign()
  override fun engineVerify(sigBytes: ByteArray): Boolean = delegate.verify(sigBytes)

  @Deprecated("Deprecated in Java")
  override fun engineSetParameter(param: String?, value: Any?) = throw UnsupportedOperationException()

  @Deprecated("Deprecated in Java")
  override fun engineGetParameter(param: String?): Any = throw UnsupportedOperationException()

  companion object {
    @Volatile var invalidatedKey: PrivateKey? = null
  }
}

private class ControlledSignatureProvider(
  acceptOpaqueKey: PrivateKey? = null,
  onInitSign: ((PrivateKey) -> Unit)? = null,
  onSign: ((PrivateKey) -> Unit)? = null,
) : Provider("ControlledSigE215", 1.0, "Signature controllata per E-215 giro 2") {
  init {
    ControlledSignatureSpi.acceptOpaqueKey = acceptOpaqueKey
    ControlledSignatureSpi.onInitSign = onInitSign
    ControlledSignatureSpi.onSign = onSign
    put("Signature.SHA256withECDSA", ControlledSignatureSpi::class.java.name)
  }
}

class ControlledSignatureSpi : SignatureSpi() {
  private val delegate = Signature.getInstance("SHA256withECDSA", ControlledDeviceKeyStore.bc)
  private var currentKey: PrivateKey? = null

  override fun engineInitVerify(publicKey: PublicKey) = delegate.initVerify(publicKey)

  override fun engineInitSign(privateKey: PrivateKey) {
    currentKey = privateKey
    onInitSign?.invoke(privateKey)
    if (privateKey !== acceptOpaqueKey) delegate.initSign(privateKey)
  }

  override fun engineUpdate(b: Byte) {
    if (currentKey !== acceptOpaqueKey) delegate.update(b)
  }

  override fun engineUpdate(b: ByteArray, off: Int, len: Int) {
    if (currentKey !== acceptOpaqueKey) delegate.update(b, off, len)
  }

  override fun engineSign(): ByteArray {
    currentKey?.let { onSign?.invoke(it) }
    return delegate.sign()
  }

  override fun engineVerify(sigBytes: ByteArray): Boolean = delegate.verify(sigBytes)

  @Deprecated("Deprecated in Java")
  override fun engineSetParameter(param: String?, value: Any?) = throw UnsupportedOperationException()

  @Deprecated("Deprecated in Java")
  override fun engineGetParameter(param: String?): Any = throw UnsupportedOperationException()

  companion object {
    @Volatile var acceptOpaqueKey: PrivateKey? = null
    @Volatile var onInitSign: ((PrivateKey) -> Unit)? = null
    @Volatile var onSign: ((PrivateKey) -> Unit)? = null
  }
}
