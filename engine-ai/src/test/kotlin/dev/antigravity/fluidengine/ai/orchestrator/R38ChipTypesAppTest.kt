package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.provider.ChatDelta
import dev.antigravity.fluidengine.ai.provider.ChatProvider
import dev.antigravity.fluidengine.ai.provider.ChatRequest
import dev.antigravity.fluidengine.ai.provider.ChatTurn
import dev.antigravity.fluidengine.ai.provider.FinishReason
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · L'elenco dei tipi lo allarga l'app (`AskInput.chipTypes`, `ChipParser.parse(…, types = …)`). Il valore di serie e'
 * [ChipParser.KnownTypes]: un'app con altri tipi (`[[page:voti]]`, `[[radar]]`, gli esempi di FluidWeather) li dichiara e non li
 * perde; senza dichiararli restano testo, come ha deciso Alessio. L'elenco e' **tutto quello che l'app riconosce**: chi lo passa
 * scrive `ChipParser.KnownTypes + setOf("radar")`.
 *
 * Un tipo dell'engine (`KnownTypes`) vale con i due punti, e senza solo se non ha valore (`promemoria`,
 * [ChipParser.ValuelessTypes]); un tipo **dell'app** vale con e senza i due punti (`[[radar]]` e `[[radar:Bologna]]`).
 */
class R38ChipTypesAppTest {
  private val withApp = ChipParser.KnownTypes + setOf("radar", "page")

  private fun parse(text: String, types: Set<String> = ChipParser.KnownTypes, followUps: Int = 0) =
    ChipParser.parse(text, max = 10, followUps = followUps, types = types)

  @Test
  fun `senza valore vale solo promemoria, fra i tipi dell'engine`() {
    assertEquals(setOf("promemoria"), ChipParser.ValuelessTypes)
    assertTrue(ChipParser.KnownTypes.containsAll(ChipParser.ValuelessTypes))
  }

  @Test
  fun `un tipo dell'app dichiarato in chipTypes e un chip, con e senza i due punti`() {
    val text = "Ecco.\n\n[[radar]] [[page:voti]] [[radar:Bologna]] [[luogo:nome]] [[promemoria]]"
    val parsed = parse(text, withApp)
    assertEquals("Ecco.", parsed.text)
    assertEquals(
      listOf(
        AnswerChip("radar", null), AnswerChip("page", "voti"), AnswerChip("radar", "Bologna"),
        AnswerChip("luogo", "nome"), AnswerChip("promemoria", null),
      ),
      parsed.chips,
    )
  }

  @Test
  fun `lo stesso tipo senza chipTypes resta testo`() {
    val text = "Ecco [[radar]] e [[page:voti]] e [[radar:Bologna]] fine."
    val parsed = parse(text)
    assertEquals(text, parsed.text)
    assertTrue(parsed.chips.isEmpty())
    // E lo stesso fa `extract` di serie.
    assertEquals(text, ChipParser.extract(text).first)
  }

  @Test
  fun `l'elenco e tutto quello che l'app riconosce, e quello che non e dentro resta testo`() {
    val parsed = parse("Ecco [[radar]] e [[apri:Meteo]] e [[promemoria]].", setOf("radar"))
    assertEquals("Ecco  e [[apri:Meteo]] e [[promemoria]].", parsed.text)
    assertEquals(listOf(AnswerChip("radar", null)), parsed.chips)
    val none = parse("Ecco [[radar]] e [[apri:Meteo]].", emptySet())
    assertEquals("Ecco [[radar]] e [[apri:Meteo]].", none.text)
    assertTrue(none.chips.isEmpty())
  }

  @Test
  fun `i nomi si leggono senza badare alle maiuscole e agli spazi, e i segni speciali non sono espressioni`() {
    val parsed = parse("Ecco [[RADAR]] e [[a.b:x]] e [[axb:y]].", setOf(" Radar ", "a.b", "", "con:due", "con[quadra"))
    assertEquals("Ecco  e  e [[axb:y]].", parsed.text)
    assertEquals(listOf(AnswerChip("radar", null), AnswerChip("a.b", "x")), parsed.chips)
  }

  @Test
  fun `un tipo dell'app dentro il codice resta, come gli altri`() {
    val text = "Usa `[[radar]]` e\n\n```\n[[page:voti]]\n```\n\n[[radar]]"
    val parsed = parse(text, withApp)
    assertEquals("Usa `[[radar]]` e\n\n```\n[[page:voti]]\n```", parsed.text)
    assertEquals(listOf(AnswerChip("radar", null)), parsed.chips)
  }

  @Test
  fun `segue e sempre fra i tipi, con i suggerimenti accesi e con quelli spenti`() {
    val types = ChipParser.KnownTypes - "segue"
    // C-6b3: coi suggerimenti spenti il marcatore non resta piu' nel testo salvato.
    val off = parse("Ecco.\n\n[[segue:Fammi un esempio]]", types, followUps = 0)
    assertTrue(off.followUps.isEmpty())
    assertTrue(off.chips.isEmpty())
    assertEquals("Ecco.", off.text)
    val on = parse("Ecco.\n\n[[segue:Fammi un esempio]]", types, followUps = 3)
    assertEquals(listOf(AnswerChip("segue", "Fammi un esempio")), on.followUps)
    assertEquals("Ecco.", on.text)
    // Anche con un elenco fatto solo di tipi dell'app.
    val onlyApp = parse("Ecco [[radar]].\n\n[[segue:a]]", setOf("radar"), followUps = 3)
    assertEquals(listOf(AnswerChip("radar", null)), onlyApp.chips)
    assertEquals(listOf(AnswerChip("segue", "a")), onlyApp.followUps)
  }

  @Test
  fun `un elenco vuoto spegne tutti i chip, salvo i suggerimenti se sono accesi`() {
    val text = "Ecco [[apri:Meteo]] e [[promemoria]] e [[radar]].\n\n[[segue:a]]"
    val off = parse(text, emptySet())
    // C-6b3: `segue` si toglie anche coi suggerimenti spenti; gli altri tipi restano testo.
    assertEquals("Ecco [[apri:Meteo]] e [[promemoria]] e [[radar]].", off.text)
    assertTrue(off.chips.isEmpty() && off.followUps.isEmpty())
    val on = parse(text, emptySet(), followUps = 2)
    assertEquals("Ecco [[apri:Meteo]] e [[promemoria]] e [[radar]].", on.text)
    assertTrue(on.chips.isEmpty())
    assertEquals(listOf(AnswerChip("segue", "a")), on.followUps)
  }

  @Test
  fun `un tipo di serie che l'app ripassa resta col suo comportamento`() {
    // `apri` e `url` vogliono un valore anche se l'app li mette nell'elenco; `promemoria` no; `radar` e' dell'app.
    val types = ChipParser.KnownTypes + setOf("apri", "url", "radar")
    val parsed = parse("a [[apri]] b [[url]] c [[promemoria]] d [[radar]] e [[apri:x]] f [[radar:y]] g [[url:]]", types)
    assertEquals("a [[apri]] b [[url]] c  d  e  f  g [[url:]]", parsed.text)
    assertEquals(listOf(AnswerChip("promemoria", null), AnswerChip("radar", null), AnswerChip("apri", "x"), AnswerChip("radar", "y")), parsed.chips)
  }

  @Test
  fun `l'orchestratore accende i suggerimenti anche con un elenco di tipi senza segue`() = runBlocking {
    val answer = "Piove. [[radar]]\n\n[[segue:Fammi un esempio]]"
    val result = orchestrator().ask(
      askInput("e?", chipTypes = setOf("radar"), answer = answer, followUps = 2), MutableStateFlow(AssistantState.Idle),
    )
    assertEquals("Piove.", result.answer)
    assertEquals(listOf(AnswerChip("radar", null)), result.chips)
    assertEquals(listOf(AnswerChip("segue", "Fammi un esempio")), result.followUps)
  }

  @Test
  fun `tanti elenchi diversi non rompono niente`() {
    repeat(200) { n ->
      val parsed = parse("Ecco [[t$n]] fine", setOf("t$n"))
      assertEquals("Ecco  fine", parsed.text)
    }
  }

  // --- Dentro l'orchestratore --------------------------------------------------------------------------------------------------

  @Test
  fun `AskInput ha i tipi di serie, e l'app li allarga`() {
    assertEquals(ChipParser.KnownTypes, askInput("ciao").chipTypes)
    assertEquals(withApp, askInput("ciao", chipTypes = withApp).chipTypes)
  }

  @Test
  fun `l'orchestratore riconosce un tipo dell'app solo se l'app lo dichiara`() = runBlocking {
    val answer = "Piove. [[radar]] [[page:voti]] [[luogo:Bologna]] [[promemoria]]"
    val declared = orchestrator().ask(askInput("e?", chipTypes = withApp, answer = answer), MutableStateFlow(AssistantState.Idle))
    assertEquals("Piove.", declared.answer)
    assertEquals(listOf(AnswerChip("radar", null), AnswerChip("page", "voti"), AnswerChip("luogo", "Bologna")), declared.chips)
    val plain = orchestrator().ask(askInput("e?", answer = answer), MutableStateFlow(AssistantState.Idle))
    assertEquals("Piove. [[radar]] [[page:voti]]", plain.answer)
    assertEquals(listOf(AnswerChip("luogo", "Bologna"), AnswerChip("promemoria", null)), plain.chips)
  }

  // --- Il contorno di prova --------------------------------------------------------------------------------------------

  private enum class Group(override val id: String, override val statusKey: String, override val hint: String) : AiToolGroup {
    ONE("uno", "one", "uno"),
  }

  private class Scripted(private val answer: String) : ChatProvider {
    override val id = ProviderId.GEMINI
    override suspend fun complete(request: ChatRequest): ChatTurn =
      ChatTurn(Message.Assistant("""{"gruppi":["uno"],"profondo":false}"""), FinishReason.STOP, null, RateLimitInfo.EMPTY)

    override fun stream(request: ChatRequest): Flow<ChatDelta> = flow {
      emit(ChatDelta.Text(answer))
      emit(ChatDelta.Finish(FinishReason.STOP, null, RateLimitInfo.EMPTY))
    }

    override suspend fun listModels(): ModelCatalogue = ModelCatalogue(emptyList(), emptyList())
    override suspend fun transcribe(audio: File, mime: String, options: TranscribeOptions): Transcript = Transcript("", null)
  }

  private fun orchestrator() = AiOrchestrator<Unit>(
    ToolRegistry<Unit>(emptyList(), Group.entries, actionGroup = Group.ONE),
    AiRouter(Group.entries, Group.ONE, "un test", defaultGroups = listOf(Group.ONE)),
    AiDiagnosticsLog(),
  )

  private fun askInput(question: String, chipTypes: Set<String> = ChipParser.KnownTypes, answer: String = "ok", followUps: Int = 0) = AskInput(
    question = question,
    mode = AskMode.TEXT,
    language = "it",
    settings = AiSettings(),
    providers = listOf(ReadyProvider(Scripted(answer), "modello", "stt", "piccolo")),
    toolContext = Unit,
    systemPrompt = "sei un assistente",
    conversation = Conversation(1L, 0L),
    actionsEnabled = false,
    preselectedGroups = setOf(Group.ONE),
    chipTypes = chipTypes,
    followUps = followUps,
  )
}
