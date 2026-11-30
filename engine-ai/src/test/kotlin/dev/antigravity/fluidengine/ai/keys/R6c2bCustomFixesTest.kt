package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R6 · C2b (scelta di Alessio del 30/11, review R6 W2 Opus 4) · In «Su misura» gli interruttori tengono i modelli scelti a
 * mano e cambiano solo quello che non rispetta più la scelta: `AiModelStyles.customFixes` dice quali compiti e con chi.
 */
class R6c2bCustomFixesTest {

  private fun chat(id: String, sees: Boolean = false, free: Boolean = false) =
    ModelInfo(id, id, ModelKind.CHAT, contextWindow = 131_072, supportsReasoning = true, supportsVision = sees, free = free,
      pricePromptPerM = if (free) null else 0.30, priceCompletionPerM = if (free) null else 0.30)

  private val openRouter = ModelCatalogue(
    chat = listOf(
      chat("openrouter/free", sees = true, free = true),
      chat("nvidia/nemotron-3.5-lightning:free", free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", free = true),
      chat("nvidia/nemotron-3.5-super-vl:free", sees = true, free = true),
      chat("google/gemma-4-26b-a4b-it:free", sees = true, free = true),
      chat("minimax/minimax-m3"),
      chat("anthropic/claude-sonnet-5.5", sees = true),
    ),
    stt = emptyList(),
  )

  private val groq = ModelCatalogue(chat = listOf(chat("qwen/qwen3.8-27b"), chat("openai/gpt-oss-120b"), chat("openai/gpt-oss-20b")), stt = emptyList())

  private fun settings(chat: String, deep: String?, router: String? = null, provider: ProviderId = ProviderId.OPENROUTER) = AiSettings(
    chatModels = mapOf(provider to chat),
    deepModels = deep?.let { mapOf(provider to it) }.orEmpty(),
    classifierModels = router?.let { mapOf(provider to it) }.orEmpty(),
  )

  @Test
  fun `solo gratuiti cambia solo i compiti a pagamento, col modello gratuito dello stile`() {
    val s = settings(chat = "minimax/minimax-m3", deep = "nvidia/nemotron-3-ultra-550b-a55b:free", router = "anthropic/claude-sonnet-5.5")
    val fixes = AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, s, AiModelStyleChoice(freeOnly = true))
    assertEquals(
      listOf(
        AiModelFix(ModelTier.CHAT, "minimax/minimax-m3", "openrouter/free", AiModelFix.Reason.Paid),
        AiModelFix(ModelTier.ROUTER, "anthropic/claude-sonnet-5.5", "google/gemma-4-26b-a4b-it:free", AiModelFix.Reason.Paid),
      ),
      fixes,
    )
    // Senza l'interruttore il pagamento va bene: niente da cambiare.
    assertTrue(AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, s, AiModelStyleChoice(freeOnly = false)).isEmpty())
  }

  @Test
  fun `foto spesso cambia solo le domande difficili che non vedono, anche quando le fa la chat`() {
    val s = settings(chat = "nvidia/nemotron-3.5-lightning:free", deep = "nvidia/nemotron-3-ultra-550b-a55b:free")
    val fixes = AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, s, AiModelStyleChoice(mediaOften = true))
    assertEquals(1, fixes.size)
    val fix = fixes.single()
    assertEquals(ModelTier.DEEP, fix.tier)
    assertEquals(AiModelFix.Reason.NoImages, fix.reason)
    assertTrue("il nuovo vede: ${fix.to}", openRouter.chat.first { it.id == fix.to }.supportsVision)
    // Le domande difficili che fa la chat: si sceglie un modello per loro, la chat resta.
    val chatOnly = AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, settings(chat = "nvidia/nemotron-3.5-lightning:free", deep = null), AiModelStyleChoice(mediaOften = true))
    assertEquals(listOf(ModelTier.DEEP), chatOnly.map { it.tier })
    assertEquals("nvidia/nemotron-3.5-lightning:free", chatOnly.single().from)
    // Un modello che vede gia' resta.
    assertTrue(AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, settings(chat = "nvidia/nemotron-3.5-lightning:free", deep = "google/gemma-4-26b-a4b-it:free"), AiModelStyleChoice(mediaOften = true)).isEmpty())
  }

  @Test
  fun `tutte e due le scelte - un profondo a pagamento che vede diventa uno gratuito che vede`() {
    val s = settings(chat = "nvidia/nemotron-3.5-lightning:free", deep = "anthropic/claude-sonnet-5.5")
    val fix = AiModelStyles.customFixes(ProviderId.OPENROUTER, openRouter, s, AiModelStyleChoice(freeOnly = true, mediaOften = true)).single()
    assertEquals(ModelTier.DEEP, fix.tier)
    assertEquals(AiModelFix.Reason.Paid, fix.reason)
    val to = openRouter.chat.first { it.id == fix.to }
    assertTrue("gratuito e vede: ${fix.to}", to.free && to.supportsVision)
  }

  @Test
  fun `su Groq solo gratuiti non cambia niente, e senza catalogo nemmeno`() {
    val s = settings(chat = "openai/gpt-oss-120b", deep = "qwen/qwen3.8-27b", provider = ProviderId.GROQ)
    assertTrue(AiModelStyles.customFixes(ProviderId.GROQ, groq, s, AiModelStyleChoice(freeOnly = true)).isEmpty())
    assertTrue(AiModelStyles.customFixes(ProviderId.OPENROUTER, null, settings("minimax/minimax-m3", null), AiModelStyleChoice(freeOnly = true)).isEmpty())
  }
}
