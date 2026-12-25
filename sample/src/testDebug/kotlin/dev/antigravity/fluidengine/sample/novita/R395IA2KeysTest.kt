package dev.antigravity.fluidengine.sample.novita

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.KeystoreCipher
import dev.antigravity.fluidengine.ai.mcp.McpTokenStore
import dev.antigravity.fluidengine.ai.mcp.McpTokens
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import java.security.UnrecoverableKeyException
import javax.crypto.IllegalBlockSizeException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · IA-2 · Dal Keystore fino a quello che la persona ha scritto: una chiave API e l'accesso a un connettore, col
 * Keystore che non risponde per un istante. Prima si cancellavano, e la persona vedeva «reinserisci la chiave».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395IA2KeysTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @Before fun start() = FakeAndroidKeyStore.install()

  @After fun stop() {
    scope.cancel()
    FakeAndroidKeyStore.uninstall()
  }

  private fun prefs(name: String): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(scope = scope) { File(app.filesDir, "datastore/$name.preferences_pb") }

  private fun <E : Exception> E.fromTheService(): E = apply { initCause(Exception("SYSTEM_ERROR")) }

  /** I due modi in cui il servizio cade: mentre si cerca la chiave, e a metà della decifratura. */
  private val stumbles = listOf<() -> Unit>(
    { FakeAndroidKeyStore.onGetKey = { throw UnrecoverableKeyException("Failed to obtain information about key").fromTheService() } },
    { FakeAndroidKeyStore.onFinish = { throw IllegalBlockSizeException().fromTheService() } },
  )

  private fun calm() {
    FakeAndroidKeyStore.onGetKey = null
    FakeAndroidKeyStore.onFinish = null
  }

  @Test fun `una chiave API sopravvive al Keystore che non risponde`() = runBlocking {
    val keys = AiKeyStore(prefs("ia2-chiavi"), KeystoreCipher())
    keys.set(ProviderId.OPENROUTER, "chiave-finta-della-prova")
    for (stumble in stumbles) {
      stumble()
      assertNull("adesso non si legge", keys.key(ProviderId.OPENROUTER))
      calm()
      assertEquals("chiave-finta-della-prova", keys.key(ProviderId.OPENROUTER))
    }
  }

  @Test fun `l'accesso a un connettore sopravvive al Keystore che non risponde`() = runBlocking {
    val tokens = McpTokenStore(prefs("ia2-connettori"), KeystoreCipher(McpTokenStore.ALIAS))
    tokens.setTokens("calendario", McpTokens("accesso-finto", "rinnovo-finto", null, null))
    for (stumble in stumbles) {
      stumble()
      assertNull("adesso non si legge, e non cade", tokens.tokens("calendario"))
      calm()
      assertEquals("rinnovo-finto", tokens.tokens("calendario")?.refreshToken)
    }
  }

  @Test fun `dopo una chiave del Keystore persa ma ancora lì, la chiave API si può reinserire`() = runBlocking {
    val keys = AiKeyStore(prefs("ia2-reinserita"), KeystoreCipher())
    keys.set(ProviderId.OPENROUTER, "chiave-finta-della-prova")
    FakeAndroidKeyStore.entries.values.forEach { it.invalid = true }
    assertNull("la persona vede «reinserisci la chiave»", keys.key(ProviderId.OPENROUTER))
    keys.set(ProviderId.OPENROUTER, "chiave-finta-reinserita")
    assertEquals("chiave-finta-reinserita", keys.key(ProviderId.OPENROUTER))
  }

  @Test fun `una chiave del Keystore persa davvero si dice come prima`() = runBlocking {
    val keys = AiKeyStore(prefs("ia2-perse"), KeystoreCipher())
    keys.set(ProviderId.OPENROUTER, "chiave-finta-della-prova")
    FakeAndroidKeyStore.entries.clear()
    assertNull(keys.key(ProviderId.OPENROUTER))
    assertTrue("si toglie, e la persona la reinserisce", !keys.currentStates().getValue(ProviderId.OPENROUTER).present)
  }
}
