package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderFactory
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiKeyVerifierTest {
  @get:Rule val folder = TemporaryFolder()

  private val job = SupervisorJob()
  private val scope = CoroutineScope(job + Dispatchers.IO)
  private val provider = ProviderId.GROQ
  private val firstKey = "chiave-di-prova-A"
  private val secondKey = "chiave-di-prova-B"
  private val checkedAt = 2_000L
  private val downloaded = catalogue("modello-appena-scaricato")

  @After fun closeStores() = runBlocking {
    job.cancel()
    job.join()
  }

  @Test
  fun `cambiare chiave durante il catalogo scarta la verifica in corso`() = runBlocking {
    val fixture = fixture { keys -> keys.set(provider, secondKey) }
    val previous = catalogue("modello-gia-scelto")
    fixture.catalogs.save(provider, previous)
    fixture.settings.markModelsRefreshed(provider, 1_000L)
    fixture.settings.setChatModel(provider, previous.chat.single().id)

    val result = fixture.verifier.verify(provider)

    assertTrue("La chiave salvata durante la verifica resta presente", fixture.keys.key(provider) == secondKey)
    assertFalse("La chiave nuova deve restare da verificare", fixture.keys.currentStates().getValue(provider).verified)
    assertTrue(result is VerifyResult.Failed)
    assertEquals(previous, fixture.catalogs.load(provider))
    assertEquals(previous, ModelCatalogStore(File(folder.root, "models")).load(provider))
    assertEquals(1_000L, fixture.settings.current().modelsRefreshedAt[provider])
    assertEquals(previous.chat.single().id, fixture.settings.current().chatModels[provider])
  }

  @Test
  fun `la chiave rimasta uguale viene verificata e il catalogo viene usato`() = runBlocking {
    val fixture = fixture()

    val result = fixture.verifier.verify(provider)

    assertTrue(result is VerifyResult.Ok)
    assertEquals(checkedAt, fixture.keys.currentStates().getValue(provider).verifiedAtMillis)
    assertEquals(downloaded, fixture.catalogs.load(provider))
    assertEquals(checkedAt, fixture.settings.current().modelsRefreshedAt[provider])
    assertEquals(downloaded.chat.single().id, fixture.settings.current().chatModels[provider])
  }

  private suspend fun fixture(duringListModels: suspend (AiKeyStore) -> Unit = {}): Fixture {
    val cipher = object : SecretCipher {
      override fun encrypt(plain: String): String = "test:$plain"
      override fun decrypt(blob: String): String? = blob.takeIf { it.startsWith("test:") }?.removePrefix("test:")
    }
    val keys = AiKeyStore.open(File(folder.root, "keys.preferences_pb"), cipher, scope)
    val settings = AiSettingsStore.open(File(folder.root, "settings.preferences_pb"), scope = scope)
    val catalogs = ModelCatalogStore(File(folder.root, "models"))
    keys.set(provider, firstKey)
    val factory = ProviderFactory(AiHttp("test"), keys, settings, "https://example.test", "Test", catalogs, decorate = { client ->
      object : ChatProvider by client {
        override suspend fun listModels(): ModelCatalogue {
          duringListModels(keys)
          return downloaded
        }
      }
    })
    return Fixture(keys, settings, catalogs, AiKeyVerifier(keys, settings, factory, catalogs) { checkedAt })
  }

  private fun catalogue(id: String) = ModelCatalogue(listOf(ModelInfo(id, id, ModelKind.CHAT)), emptyList())

  private class Fixture(
    val keys: AiKeyStore,
    val settings: AiSettingsStore,
    val catalogs: ModelCatalogStore,
    val verifier: AiKeyVerifier,
  )
}
