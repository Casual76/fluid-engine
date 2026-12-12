package dev.antigravity.fluidengine.ai.provider

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** D3. Qualunque URL, inclusi quelli di produzione, termina sul server del test. */
internal fun TinyHttpServer.localHttp(onOpen: (URL) -> Unit = {}) = AiHttp("test", 2000, 2000, 2000, Dispatchers.IO) {
  onOpen(it)
  URL(base + it.file).openConnection() as HttpURLConnection
}

internal class R38Calls(private val limit: Int = Int.MAX_VALUE) : ProviderAttemptLifecycle {
  val attempts = mutableListOf<ProviderAttempt>()
  val settlements = mutableListOf<ProviderSettlement>()
  override suspend fun beforeAttempt(attempt: ProviderAttempt) {
    attempts += attempt
    if (attempts.size > limit) throw ProviderAdmissionDenied("budget")
  }
  override suspend fun afterAttempt(settlement: ProviderSettlement) {
    settlements += settlement
  }
}

internal class R38Clients(private val directory: File, http: AiHttp) : AutoCloseable {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private fun store(name: String) = PreferenceDataStoreFactory.create(scope = scope) { File(directory, "$name.preferences_pb") }
  val keys = AiKeyStore(store("keys"), object : SecretCipher {
    override fun encrypt(plain: String) = plain
    override fun decrypt(blob: String) = blob
  })
  val settings = AiSettingsStore(store("settings"))
  val catalogs = ModelCatalogStore(directory)
  val factory = ProviderFactory(http, keys, settings, "https://example.invalid", "Test", catalogs)
  suspend fun ready(id: ProviderId, billing: AiKeyBilling, freeOnly: Boolean = true): ReadyProvider {
    keys.set(id, "fixture")
    keys.markVerified(id, 1L)
    if (AiKeyBilling.applies(id)) check(keys.setBilling(id, billing, keys.fingerprint(id)!!))
    settings.setModelStyle(AiModelStyleChoice(freeOnly = freeOnly))
    return factory.build(id, settings.current())!!
  }
  override fun close() = scope.cancel()
}
