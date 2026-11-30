package dev.antigravity.fluidengine.ai.keys

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.12 · Lo stile di Aria (strada B, scelta di Alessio del 29/11): Svelta, Equilibrata e Accurata scelgono i modelli di
 * tutti i compiti di un servizio, dal suo catalogo. «Equilibrata» sono i modelli di serie (gli stessi della verifica della
 * chiave); con «Solo modelli gratuiti» su OpenRouter si sceglie fra i gratuiti; con «Mando spesso foto» il modello delle
 * domande difficili vede le immagini. I cataloghi sono quelli che i servizi offrono il 29/11 (F9.10j), ridotti.
 */
class AiModelStylesTest {

  private fun chat(id: String, name: String = id, ctx: Int = 131_072, reasons: Boolean = true, sees: Boolean = false, free: Boolean = false, price: Double? = null) =
    ModelInfo(id, name, ModelKind.CHAT, contextWindow = ctx, supportsReasoning = reasons, supportsVision = sees, free = free, pricePromptPerM = price, priceCompletionPerM = price)

  private val groq = ModelCatalogue(
    chat = listOf(chat("qwen/qwen3.8-27b"), chat("openai/gpt-oss-120b"), chat("openai/gpt-oss-20b")),
    stt = emptyList(),
  )
  private val gemini = ModelCatalogue(
    chat = listOf(
      chat("gemini-3.6-flash", "Gemini 3.6 Flash", 1_048_576, sees = true),
      chat("gemini-3.6-pro", "Gemini 3.6 Pro", 1_048_576, sees = true),
      chat("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", 1_048_576, reasons = false, sees = true),
    ),
    stt = emptyList(),
  )
  private val openRouter = ModelCatalogue(
    chat = listOf(
      chat("openrouter/free", "Free Models Router", 200_000, reasons = false, sees = true, free = true),
      chat("nvidia/nemotron-3.5-lightning:free", ctx = 131_072, free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", ctx = 1_000_000, free = true),
      chat("nvidia/nemotron-3.5-super-vl:free", ctx = 1_000_000, sees = true, free = true),
      chat("google/gemma-4-26b-a4b-it:free", ctx = 262_144, reasons = false, sees = true, free = true),
      chat("minimax/minimax-m3", ctx = 1_000_000, price = 0.30),
    ),
    stt = emptyList(),
  )

  private fun choice(style: AiModelStyle, freeOnly: Boolean = true, media: Boolean = false) =
    AiModelStyleChoice(style = style, freeOnly = freeOnly, mediaOften = media)

  @Test
  fun `su Groq Svelta usa il piccolo veloce, Equilibrata Qwen, Accurata il 120B`() {
    val fast = AiModelStyles.plan(ProviderId.GROQ, groq, choice(AiModelStyle.FAST))
    val balanced = AiModelStyles.plan(ProviderId.GROQ, groq, choice(AiModelStyle.BALANCED))
    val accurate = AiModelStyles.plan(ProviderId.GROQ, groq, choice(AiModelStyle.ACCURATE))
    assertEquals(AiModelPlan("openai/gpt-oss-20b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b", ThinkingLevel.LOW), fast)
    assertEquals(AiModelPlan("qwen/qwen3.8-27b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b", ThinkingLevel.MEDIUM), balanced)
    assertEquals(AiModelPlan("openai/gpt-oss-120b", "openai/gpt-oss-120b", "openai/gpt-oss-20b", ThinkingLevel.HIGH), accurate)
  }

  @Test
  fun `su Gemini Svelta e' Flash-Lite, Equilibrata Flash col Pro per le domande difficili, Accurata il Pro`() {
    assertEquals("gemini-3.5-flash-lite" to "gemini-3.6-flash", AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.FAST)).let { it.chat to it.deep })
    assertEquals("gemini-3.6-flash" to "gemini-3.6-pro", AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.BALANCED)).let { it.chat to it.deep })
    assertEquals("gemini-3.6-pro" to "gemini-3.6-pro", AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.ACCURATE)).let { it.chat to it.deep })
    assertEquals("gemini-3.5-flash-lite", AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.BALANCED)).router)
  }

  @Test
  fun `su OpenRouter Equilibrata e' il router dei gratuiti, Svelta Lightning, Accurata Nemotron Ultra`() {
    val balanced = AiModelStyles.plan(ProviderId.OPENROUTER, openRouter, choice(AiModelStyle.BALANCED))
    assertEquals("openrouter/free", balanced.chat)
    assertEquals("nvidia/nemotron-3-ultra-550b-a55b:free", balanced.deep)
    assertEquals("google/gemma-4-26b-a4b-it:free", balanced.router)
    val fast = AiModelStyles.plan(ProviderId.OPENROUTER, openRouter, choice(AiModelStyle.FAST))
    assertEquals("nvidia/nemotron-3.5-lightning:free" to "openrouter/free", fast.chat to fast.deep)
    val accurate = AiModelStyles.plan(ProviderId.OPENROUTER, openRouter, choice(AiModelStyle.ACCURATE))
    assertEquals("nvidia/nemotron-3-ultra-550b-a55b:free" to "nvidia/nemotron-3-ultra-550b-a55b:free", accurate.chat to accurate.deep)
  }

  @Test
  fun `con le foto spesso il modello delle domande difficili vede le immagini`() {
    // Nemotron Ultra non vede: con «Mando spesso foto» il profondo diventa il gratuito migliore che vede.
    val balanced = AiModelStyles.plan(ProviderId.OPENROUTER, openRouter, choice(AiModelStyle.BALANCED, media = true))
    assertEquals("openrouter/free", balanced.chat)
    assertEquals("nvidia/nemotron-3.5-super-vl:free", balanced.deep)
    // Su Gemini vedono tutti: non cambia niente.
    assertEquals(
      AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.BALANCED)),
      AiModelStyles.plan(ProviderId.GEMINI, gemini, choice(AiModelStyle.BALANCED, media = true)),
    )
  }

  @Test
  fun `solo gratuiti tiene fuori i modelli a pagamento di OpenRouter`() {
    val free = AiModelStyles.recommended(ProviderId.OPENROUTER, openRouter, ModelTier.CHAT, choice(AiModelStyle.BALANCED))
    assertEquals(listOf("openrouter/free", "nvidia/nemotron-3.5-lightning:free", "nvidia/nemotron-3-ultra-550b-a55b:free"), free.map { it.id })
    assertTrue(AiModelStyles.candidates(ProviderId.OPENROUTER, openRouter, freeOnly = true)!!.none { it.id == "minimax/minimax-m3" })
    assertTrue(AiModelStyles.candidates(ProviderId.OPENROUTER, openRouter, freeOnly = false)!!.any { it.id == "minimax/minimax-m3" })
    // Groq e Gemini non hanno «gratuiti» nel catalogo: la scelta non li tocca.
    assertEquals(groq.chat, AiModelStyles.candidates(ProviderId.GROQ, groq, freeOnly = true))
  }

  @Test
  fun `lo stile di adesso si legge dai modelli salvati, e un compito cambiato a mano e' Su misura`() {
    val accurate = AiSettings(
      chatModels = mapOf(ProviderId.GEMINI to "gemini-3.6-pro"),
      deepModels = mapOf(ProviderId.GEMINI to "gemini-3.6-pro"),
      modelStyle = choice(AiModelStyle.ACCURATE),
    )
    assertEquals(AiModelStyle.ACCURATE, AiModelStyles.current(accurate, ProviderId.GEMINI, gemini))
    // Chi non ha mai scelto ha i modelli di serie: e' Equilibrata.
    val never = AiSettings(chatModels = mapOf(ProviderId.GEMINI to "gemini-3.6-flash"), deepModels = mapOf(ProviderId.GEMINI to "gemini-3.6-pro"))
    assertEquals(AiModelStyle.BALANCED, AiModelStyles.current(never, ProviderId.GEMINI, gemini))
    // Groq coi default del codice (niente salvato) e il profondo scritto dalla verifica: Equilibrata.
    assertEquals(AiModelStyle.BALANCED, AiModelStyles.current(AiSettings(deepModels = mapOf(ProviderId.GROQ to "qwen/qwen3.8-27b")), ProviderId.GROQ, groq))
    // Lo stile salvato non conta se i modelli sono di un altro: vince quello che i modelli seguono.
    assertEquals(AiModelStyle.BALANCED, AiModelStyles.current(never.copy(modelStyle = choice(AiModelStyle.FAST)), ProviderId.GEMINI, gemini))
    // Una chat cambiata a mano non e' nessuno dei tre.
    assertNull(AiModelStyles.current(accurate.copy(chatModels = mapOf(ProviderId.GEMINI to "gemini-3.5-flash-lite")), ProviderId.GEMINI, gemini))
  }

  @Test
  fun `dietro le quinte e' automatico finche' il router e' quello dell'engine`() {
    assertTrue(AiModelStyles.routerIsAutomatic(AiSettings(), ProviderId.GROQ, groq))
    assertFalse(AiModelStyles.routerIsAutomatic(AiSettings(classifierModels = mapOf(ProviderId.GROQ to "qwen/qwen3.8-27b")), ProviderId.GROQ, groq))
  }

  @Test
  fun `applicare uno stile scrive i modelli di ogni servizio, il ragionamento e la scelta`() = runBlocking {
    val dir = Files.createTempDirectory("stile").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val store = AiSettingsStore(PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "ai.preferences_pb") }))
      val fresh = store.current()
      assertEquals(AiModelStyleChoice(), fresh.modelStyle)
      assertFalse("mai scelto: i modelli li ha scelti Aria", fresh.modelStyle.chosen)

      val accurate = choice(AiModelStyle.ACCURATE, media = true).copy(chosenAtMillis = 1_764_400_000_000L)
      store.applyModelStyle(accurate, mapOf(ProviderId.GROQ to groq, ProviderId.GEMINI to gemini), listOf(ProviderId.GROQ, ProviderId.GEMINI))
      val after = store.current()
      assertEquals("openai/gpt-oss-120b", after.chatModel(ProviderId.GROQ))
      assertEquals("gemini-3.6-pro", after.chatModel(ProviderId.GEMINI))
      assertEquals("gemini-3.6-pro", after.deepModel(ProviderId.GEMINI))
      assertEquals(ThinkingLevel.HIGH, after.thinking)
      assertEquals(accurate, after.modelStyle)
      assertEquals(AiModelStyle.ACCURATE, AiModelStyles.current(after, ProviderId.GROQ, groq))
      assertEquals(AiModelStyle.ACCURATE, AiModelStyles.current(after, ProviderId.GEMINI, gemini))

      // Tornare a Equilibrata su Groq non salva la chat di serie: resta quella del codice, come fa la verifica.
      store.applyModelStyle(choice(AiModelStyle.BALANCED), mapOf(ProviderId.GROQ to groq), listOf(ProviderId.GROQ))
      val balanced = store.current()
      assertNull(balanced.chatModels[ProviderId.GROQ])
      assertEquals("qwen/qwen3.8-27b", balanced.deepModels[ProviderId.GROQ])
      assertNull("il router di serie non si salva", balanced.classifierModels[ProviderId.GROQ])
      assertEquals(ThinkingLevel.MEDIUM, balanced.thinking)
      assertNull("chosenAt torna assente con una scelta che non l'ha", balanced.modelStyle.chosenAtMillis)

      // Il consiglio in chat si segna senza toccare i modelli.
      store.setModelStyle(balanced.modelStyle.copy(tipShown = true))
      assertTrue(store.current().modelStyle.tipShown)
      assertNull(store.current().chatModels[ProviderId.GROQ])
    } finally {
      scope.cancel()
      dir.deleteRecursively()
    }
  }
}
