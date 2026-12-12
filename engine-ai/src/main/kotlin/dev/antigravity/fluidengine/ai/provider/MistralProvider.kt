package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiHttp
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Voxtral sul canale di trascrizione. Nessun ripiego della chat può inviare la conversazione a questa chiave. */
class MistralProvider(private val http: AiHttp, private val apiKey: String) : ChatProvider {
  override val id = ProviderId.MISTRAL
  private fun headers() = mapOf("Authorization" to "Bearer $apiKey")

  internal var catalogAccess: CatalogAccess? = null

  override suspend fun listModels(): ModelCatalogue = catalogAccess.readCatalog {
    ModelCatalog.mistral(http.getCatalog("$BASE_URL/models", headers()))
  }

  override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript =
    http.transcribeMultipart(id, BASE_URL, headers(), audio, mime, options)

  override suspend fun complete(request: ChatRequest): ChatTurn = throw UnsupportedOperationException("STT")
  override fun stream(request: ChatRequest): Flow<ChatDelta> = flow { throw UnsupportedOperationException("STT") }

  companion object {
    const val BASE_URL = "https://api.mistral.ai/v1"
  }
}
