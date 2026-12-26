package dev.antigravity.fluidengine.account.host.server

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.interfaces.ECPublicKey
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · IA-2 · La chiave del dispositivo firma il rinnovo della sessione, e il server conosce la sua pubblica. Il
 * Keystore che non risponde per un istante la faceva **rifare**: ogni rinnovo dopo era rifiutato, e la persona si trovava
 * fuori dall'account.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395IA2DeviceKeyTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val key = AndroidKeystoreDeviceKey(context, Alias)
  private val data = "la prova del rinnovo".toByteArray()

  @Before fun install() {
    FakeEcKeyStore.install()
    FakeEcKeyStore.noWait = true
    StumblingEc.calm()
    Security.removeProvider("AndroidKeyStore")
    Security.addProvider(StumblingEcProvider())
  }

  @After fun uninstall() {
    StumblingEc.calm()
    FakeEcKeyStore.uninstall()
  }

  /** Fuori dal filo principale, dove gira il rinnovo. */
  private fun <T> offMain(block: () -> T): T {
    var result: Result<T>? = null
    thread { result = runCatching(block) }.join()
    return checkNotNull(result).getOrThrow()
  }

  @Test fun `un errore di passaggio non fa nascere una chiave nuova`() {
    val registered = key.publicJwk
    val errors = listOf(
      UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(Exception("SYSTEM_ERROR")) },
      KeyStoreException("il servizio non risponde"),
    )
    for (error in errors) {
      StumblingEc.onRead = { throw error }
      val e = runCatching { key.sign(data) }.exceptionOrNull()
      assertTrue("come senza rete, si riprova: $e", e is IOException)
      assertTrue(runCatching { key.publicJwk }.exceptionOrNull() is IOException)
    }
    StumblingEc.calm()
    assertEquals("quella che il server conosce", registered, key.publicJwk)
    assertEquals(1, FakeEcKeyStore.generated.get())
  }

  @Test fun `una chiave che per un istante sembra mancare non si rifà`() {
    val registered = key.publicJwk
    StumblingEc.missing = 1
    assertEquals(registered, key.publicJwk)
    assertEquals(1, FakeEcKeyStore.generated.get())
    val stored = FakeEcKeyStore.entries.getValue(Alias).cert.publicKey as ECPublicKey
    assertTrue(FakeEcKeyStore.verify(stored, data, key.sign(data)))
  }

  @Test fun `persa si dice solo se il Keystore lo ripete`() {
    val registered = key.publicJwk
    StumblingEc.onRead = { StumblingEc.calm(); throw UnrecoverableKeyException("chiave").apply { initCause(invalidBlob()) } }
    assertEquals(registered, key.publicJwk)
    assertEquals(1, FakeEcKeyStore.generated.get())
  }

  /** «Invalid key blob»: la chiave che il chip non riconosce più dopo un aggiornamento del sistema. */
  private fun invalidBlob(): Exception = android.security.KeyStoreException::class.java
    .getConstructor(Int::class.javaPrimitiveType, String::class.java).newInstance(-33, "Invalid key blob")

  @Test fun `una chiave persa per sempre si rifà, come prima`() {
    val forever = listOf(
      UnrecoverableKeyException("Failed to obtain information about key").apply { initCause(invalidBlob()) },
      UnrecoverableKeyException("Key permanently invalidated"),
      UnrecoverableKeyException("chiave").apply { initCause(KeyPermanentlyInvalidatedException()) },
    )
    for (error in forever) {
      val before = key.publicJwk
      val lost = FakeEcKeyStore.entries.getValue(Alias)
      StumblingEc.onRead = { if (FakeEcKeyStore.entries[Alias] === lost) throw error }
      assertNotEquals("${error.message}", before, offMain { key.publicJwk })
      StumblingEc.calm()
    }
  }

  /** «Invalid key blob» lo dice anche un archivio sicuro che per un attimo non risponde. */
  @Test fun `un guasto di mezzo secondo non fa nascere una chiave nuova`() {
    val registered = key.publicJwk
    val end = SystemClock.elapsedRealtime() + 500
    StumblingEc.onRead = {
      if (SystemClock.elapsedRealtime() < end) throw UnrecoverableKeyException("chiave").apply { initCause(invalidBlob()) }
    }
    assertEquals("quella che il server conosce", registered, offMain { key.publicJwk })
    assertEquals(1, FakeEcKeyStore.generated.get())
  }

  @Test fun `sul filo principale non si aspetta, e la chiave si rifà solo alla domanda dopo`() {
    val before = key.publicJwk
    val lost = FakeEcKeyStore.entries.getValue(Alias)
    StumblingEc.onRead = { if (FakeEcKeyStore.entries[Alias] === lost) throw UnrecoverableKeyException("chiave").apply { initCause(invalidBlob()) } }
    val asked = SystemClock.elapsedRealtime()
    assertTrue("come senza rete", runCatching { key.publicJwk }.exceptionOrNull() is IOException)
    assertTrue(runCatching { key.sign(data) }.exceptionOrNull() is IOException)
    assertTrue("nessuna attesa", SystemClock.elapsedRealtime() - asked < 100)
    assertEquals(1, FakeEcKeyStore.generated.get())
    SystemClock.sleep(1_000)
    assertNotEquals(before, key.publicJwk)
    assertEquals(2, FakeEcKeyStore.generated.get())
  }

  private companion object {
    const val Alias = "prova.r395.dispositivo"
  }
}

/** Il Keystore finto di [DeviceKeyR2Test], che in più inciampa. */
internal object StumblingEc {
  /** Prima di ogni lettura di una chiave: può lanciare. */
  @Volatile var onRead: (() -> Unit)? = null

  /** Quante volte una chiave che c'è sembra mancare (`containsAlias` e `getEntry`, che lo chiede prima). */
  @Volatile var missing = 0

  fun calm() {
    onRead = null
    missing = 0
  }

  fun seemsMissing(): Boolean = (missing > 0).also { if (it) missing-- }
}

private class StumblingEcProvider : Provider("AndroidKeyStore", 1.0, "Keystore che inciampa") {
  init {
    put("KeyStore.AndroidKeyStore", StumblingEcKeyStoreSpi::class.java.name)
    put("KeyPairGenerator.EC", FakeEcKeyPairGeneratorSpi::class.java.name)
  }
}

class StumblingEcKeyStoreSpi : KeyStoreSpi() {
  private val entries get() = FakeEcKeyStore.entries

  override fun engineGetKey(alias: String, password: CharArray?): Key? {
    StumblingEc.onRead?.invoke()
    return entries[alias]?.private
  }

  override fun engineGetEntry(alias: String, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? {
    if (StumblingEc.seemsMissing()) return null
    StumblingEc.onRead?.invoke()
    return entries[alias]?.let { KeyStore.PrivateKeyEntry(it.private, arrayOf(it.cert)) }
  }

  override fun engineContainsAlias(alias: String): Boolean = !StumblingEc.seemsMissing() && entries.containsKey(alias)
  override fun engineGetCertificateChain(alias: String): Array<Certificate>? = entries[alias]?.let { arrayOf(it.cert) }
  override fun engineGetCertificate(alias: String): Certificate? = entries[alias]?.cert
  override fun engineGetCreationDate(alias: String): Date = Date(0)
  override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
  override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = throw UnsupportedOperationException()
  override fun engineSetCertificateEntry(alias: String, cert: Certificate) = throw UnsupportedOperationException()
  override fun engineDeleteEntry(alias: String) {
    entries.remove(alias)
  }

  override fun engineAliases(): Enumeration<String> = Collections.enumeration(entries.keys.toList())
  override fun engineSize(): Int = entries.size
  override fun engineIsKeyEntry(alias: String): Boolean = entries.containsKey(alias)
  override fun engineIsCertificateEntry(alias: String): Boolean = false
  override fun engineGetCertificateAlias(cert: Certificate): String? = null
  override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
  override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}
