package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.ai.tools.AiStatusThought
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · P-94 · La divisione dei pensieri in passi ([AiStatusPhrases.thoughtSteps] e la sequenza che cresce,
 * `ReasoningTrail`) e le firme di R38 che restano nel bytecode (`AskInput`, `AskResult`, `Done`, `toAiStatusStep`).
 */
class R39P94StepsTest {

  // --- AiStatusPhrases.thoughtSteps --------------------------------------------------------------------------------

  @Test fun `un titolo in grassetto prende il paragrafo dopo, ogni altro paragrafo e' un passo`() {
    val steps = AiStatusPhrases.thoughtSteps("**Leggo la domanda**\n\nChiede la *media*.\n\nControllo `i voti`.\n\n**Faccio i conti**\n\nSette.")
    assertEquals(
      listOf(
        AiStatusThought("Leggo la domanda", "Chiede la media."),
        AiStatusThought(null, "Controllo i voti."),
        AiStatusThought("Faccio i conti", "Sette."),
      ),
      steps,
    )
  }

  @Test fun `un titolo su una riga sua divide anche senza la riga vuota, e due titoli di fila restano due passi`() {
    assertEquals(
      listOf(AiStatusThought(null, "Prima riga."), AiStatusThought("Secondo passo", "Testo.")),
      AiStatusPhrases.thoughtSteps("Prima riga.\n**Secondo passo**\nTesto."),
    )
    assertEquals(
      listOf(AiStatusThought("Uno", null), AiStatusThought("Due", "Testo.")),
      AiStatusPhrases.thoughtSteps("**Uno**\n\n**Due**\n\nTesto."),
    )
    assertEquals(listOf(AiStatusThought("Solo il titolo", null)), AiStatusPhrases.thoughtSteps("**Solo il titolo**"))
  }

  @Test fun `un titolo ancora aperto in fondo non si mostra finche' non si chiude`() {
    assertEquals(listOf(AiStatusThought(null, "Prima.")), AiStatusPhrases.thoughtSteps("Prima.\n\n**Contr"))
    assertEquals(listOf(AiStatusThought(null, "Prima.")), AiStatusPhrases.thoughtSteps("Prima.\n\n**Controllo i voti*"))
    assertEquals(listOf(AiStatusThought(null, "Prima."), AiStatusThought("Controllo i voti", null)), AiStatusPhrases.thoughtSteps("Prima.\n\n**Controllo i voti**"))
    // In mezzo al testo un grassetto aperto e' testo come prima.
    assertEquals(listOf(AiStatusThought(null, "Contr"), AiStatusThought(null, "Dopo.")), AiStatusPhrases.thoughtSteps("**Contr\n\nDopo."))
  }

  @Test fun `un paragrafo lungo si taglia fra due parole, vuoto e spazi non fanno passi`() {
    val long = (1..400).joinToString(" ") { "parola$it" }
    val step = AiStatusPhrases.thoughtSteps(long).single()
    assertTrue(step.text!!.length <= AiStatusPhrases.ThoughtTextMaxChars)
    assertTrue(step.text!!.endsWith("…"))
    assertTrue(AiStatusPhrases.thoughtSteps("").isEmpty())
    assertTrue(AiStatusPhrases.thoughtSteps("\n\n  \n\n").isEmpty())
    assertEquals(listOf(AiStatusThought(null, "Windows a capo.")), AiStatusPhrases.thoughtSteps("Windows\r\na capo."))
  }

  // --- ReasoningTrail ------------------------------------------------------------------------------------------------

  @Test fun `la sequenza si divide di nuovo mentre cresce, e un giro chiuso non si tocca piu'`() {
    val trail = ReasoningTrail("it", 7, toolApp = { AiStatusToolApp("dev.fixture.app", "App") })
    trail.think("**Penso")
    assertTrue(trail.steps().isEmpty())
    trail.think(" a te**\n\nUn par")
    assertEquals(listOf("Penso a te"), trail.steps().map { it.title })
    assertEquals(listOf("Un par"), trail.steps().map { it.text })
    trail.think("agrafo.")
    assertEquals(listOf("Un paragrafo."), trail.steps().map { it.text })
    trail.tools(listOf("leggi", ToolRegistry.SEARCH_TOOLS))
    trail.think("Dopo lo strumento.")
    val steps = trail.close()
    assertEquals(4, steps.size)
    assertEquals(listOf(true, false, false, true), steps.map { it.thinking })
    assertEquals("dev.fixture.app", steps[1].app)
    assertEquals("la ricerca di strumenti ha il suo passo fisso", AiStatusPhrases.tool(AiStatusPhrases.StepSearchTools, "it").line, steps[2].line)
    assertEquals("Dopo lo strumento.", steps[3].text)
    // Il primo passo ha la frase della domanda, quelli dopo le frasi seguenti: due pensieri non hanno mai la stessa.
    assertEquals(AiStatusPhrases.thinking(AiStatusPhrases.firstThinking(7), "it"), steps[0].line)
    assertEquals(AiStatusPhrases.thinking(AiStatusPhrases.nextThinking(AiStatusPhrases.firstThinking(7)), "it"), steps[3].line)
  }

  @Test fun `un giro nuovo comincia un passo nuovo anche a meta' paragrafo, e la sequenza ha un tetto`() {
    val trail = ReasoningTrail("it", 1)
    trail.think("Primo giro senza fine")
    trail.breakRound()
    trail.think(" e secondo giro.")
    assertEquals(listOf("Primo giro senza fine", "e secondo giro."), trail.steps().map { it.text })

    val long = ReasoningTrail("it", 1)
    repeat(AiStatusStep.MaxSteps + 20) { long.tools(listOf("t$it")) }
    long.think("ultimo")
    val steps = long.steps()
    assertEquals(AiStatusStep.MaxSteps, steps.size)
    assertEquals("ultimo", steps.last().text)
    assertTrue(long.close().size == AiStatusStep.MaxSteps)
  }

  @Test fun `un pensiero enorme si ferma al tetto del giro`() {
    val trail = ReasoningTrail("it", 1)
    repeat(200) { trail.think("x".repeat(1_000) + " ") }
    val text = trail.steps().joinToString("") { it.text.orEmpty() }
    assertTrue(text.length <= AiStatusPhrases.ThoughtTextMaxChars)
  }

  // --- Le firme di R38 ---------------------------------------------------------------------------------------------

  private val int = Int::class.javaPrimitiveType!!
  private val long = Long::class.javaPrimitiveType!!
  private val bool = Boolean::class.javaPrimitiveType!!

  private val askInputR38: List<Class<*>> = listOf(
    String::class.java, AskMode::class.java, String::class.java, AiSettings::class.java, List::class.java, Any::class.java,
    String::class.java, Conversation::class.java, bool, String::class.java, Set::class.java, Set::class.java, bool,
    Function1::class.java, Function2::class.java, List::class.java, bool, Function2::class.java, Function2::class.java,
    Function4::class.java, Function2::class.java, bool, bool, String::class.java, int, bool, int, Set::class.java,
  )
  private val askResultR38: List<Class<*>> = listOf(
    String::class.java, List::class.java, ProviderId::class.java, Usage::class.java, List::class.java,
    AiRequestLog::class.java, ModelTier::class.java, Usage::class.java, String::class.java, java.lang.Integer::class.java, List::class.java,
  )
  private val doneR38: List<Class<*>> = listOf(
    String::class.java, String::class.java, List::class.java, ProviderId::class.java, AskMode::class.java, Usage::class.java,
    List::class.java, long, ModelTier::class.java, List::class.java, List::class.java,
  )

  private fun hasConstructor(cls: Class<*>, params: List<Class<*>>) = cls.declaredConstructors.any { it.parameterTypes.toList() == params }

  private fun hasDefaultConstructor(cls: Class<*>, params: List<Class<*>>) = cls.declaredConstructors.any {
    val p = it.parameterTypes.toList()
    p.size == params.size + 2 && p.take(params.size) == params && p[params.size] == int && p.last().simpleName == "DefaultConstructorMarker"
  }

  private fun method(cls: Class<*>, name: String, params: List<Class<*>>): Method? =
    cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.toList() == params }

  private fun assertKeeps(cls: Class<*>, r38: List<Class<*>>) {
    assertTrue("${cls.simpleName}: costruttore di R38", hasConstructor(cls, r38))
    assertTrue("${cls.simpleName}: costruttore di R38 coi valori di serie", hasDefaultConstructor(cls, r38))
    assertNotNull("${cls.simpleName}.copy di R38", method(cls, "copy", r38))
    val copyDefault = method(cls, "copy\$default", listOf(cls) + r38 + listOf(int, Any::class.java))
    assertNotNull("${cls.simpleName}.copy\$default di R38", copyDefault)
    assertTrue(Modifier.isStatic(copyDefault!!.modifiers))
    for (n in 1..r38.size) assertNotNull("${cls.simpleName}.component$n", cls.declaredMethods.firstOrNull { it.name == "component$n" && it.parameterCount == 0 })
  }

  @Test fun `AskInput, AskResult e Done tengono le firme di R38`() {
    assertTrue("AskInput: costruttore di R38", hasConstructor(AskInput::class.java, askInputR38))
    assertTrue("AskInput: costruttore di R38 coi valori di serie", hasDefaultConstructor(AskInput::class.java, askInputR38))
    assertTrue("AskInput: costruttore nuovo con toolApp", hasConstructor(AskInput::class.java, askInputR38 + Function1::class.java))
    assertKeeps(AskResult::class.java, askResultR38)
    assertKeeps(AssistantState.Done::class.java, doneR38)
  }

  @Test fun `la copy di R38 di Done tiene la sequenza, e toAiStatusStep di R38 resta senza pensieri`() {
    val step = AiStatusStep(AiStatusPhrases.KindThinking, "Rimugino…", title = "Un titolo", text = "Un testo")
    val done = AssistantState.Done("q", "a", emptyList(), ProviderId.GEMINI, AskMode.TEXT, null, emptyList(), 5L, reasoning = listOf(step))
    val oldCopy = method(AssistantState.Done::class.java, "copy", doneR38)!!
    val copied = oldCopy.invoke(done, "q2", "a2", emptyList<AnswerChip>(), ProviderId.GROQ, AskMode.VOICE, null, emptyList<String>(), 9L, ModelTier.DEEP, emptyList<ProviderSwitch>(), emptyList<AnswerChip>()) as AssistantState.Done
    assertEquals("q2", copied.question)
    assertEquals(listOf(step), copied.reasoning)

    val kt = Class.forName("dev.antigravity.fluidengine.ai.orchestrator.AssistantStateStatusStepKt")
    val r38 = kt.declaredMethods.single {
      it.name == "toAiStatusStep" && it.parameterTypes.toList() == listOf(AssistantState::class.java, String::class.java, String::class.java, java.lang.Integer::class.java, Function1::class.java)
    }
    val working = AssistantState.Working.thinking("q", 1, 5, ProviderId.GEMINI, ModelTier.CHAT, listOf(step))
    val old = r38.invoke(null, working, "it", null, null, { _: String -> null }) as AiStatusStep
    assertEquals("chi e' compilato su R38 vede la riga di prima", null, old.text)
    assertEquals("Un testo", working.toAiStatusStep("it")!!.text)
    assertEquals(step, working.currentThought)
  }
}
