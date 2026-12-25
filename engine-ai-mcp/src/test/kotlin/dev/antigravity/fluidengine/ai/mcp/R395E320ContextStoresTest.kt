package dev.antigravity.fluidengine.ai.mcp

import android.app.Application
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.keys.AiKeyStore
import dev.antigravity.fluidengine.ai.keys.AiSettingsStore
import dev.antigravity.fluidengine.foundation.damagedCopiesOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · E-320 · I quattro file di serie dell'assistente (impostazioni, chiavi, connettori, accessi ai connettori), aperti
 * col `Context` come fanno le app: rovinati, vanno accanto. Un caso solo, perché DataStore li tiene aperti per processo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395E320ContextStoresTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @Test fun `i file di serie rovinati vanno accanto, e si riparte`() = runBlocking {
    val files = listOf("ai", "ai_keys", "ai_mcp_connectors", "ai_mcp_tokens").map { app.preferencesDataStoreFile(it) }
    files.forEach { file ->
      file.parentFile!!.mkdirs()
      file.writeBytes(ByteArray(64) { 0xFF.toByte() })
    }
    AiSettingsStore(app).setSpeakReplies(true)
    assertTrue("due store sullo stesso file, come sempre", AiSettingsStore(app).current().speakReplies)
    assertTrue(AiKeyStore(app, ReversingCipher()).currentStates().values.none { it.present })
    assertEquals(emptyList<McpConnector>(), McpConnectorStore(app).current())
    assertNull(McpTokenStore(app, ReversingCipher()).tokens("nessuno"))
    assertEquals(files.map { it.name to 1 }, files.map { it.name to damagedCopiesOf(it).size })
  }
}
