package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.ToolCall
import dev.antigravity.fluidengine.ai.provider.Usage
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-46 e P-60: le firme di R37 restano nel bytecode (non c'e' nessun controllo automatico della compatibilita'
 * binaria, la regola e' a mano). Un'app compilata sulla R37 e non ricompilata chiama proprio questi descrittori: se
 * spariscono cade con `NoSuchMethodError` alla prima domanda.
 *
 * Il parametro nuovo (`followUps`) e' in coda con un valore di serie; la firma di prima resta `@Deprecated(level = HIDDEN)`,
 * insieme a `copy`, `copy$default` e `componentN` di prima.
 */
class R38P46SignatureTest {
  private val int = Int::class.javaPrimitiveType!!
  private val long = Long::class.javaPrimitiveType!!
  private val bool = Boolean::class.javaPrimitiveType!!

  private val askInputR37: List<Class<*>> = listOf(
    String::class.java, AskMode::class.java, String::class.java, AiSettings::class.java, List::class.java, Any::class.java,
    String::class.java, Conversation::class.java, bool, String::class.java, Set::class.java, Set::class.java, bool,
    Function1::class.java, Function2::class.java, List::class.java, bool, Function2::class.java, Function2::class.java,
    Function4::class.java, Function2::class.java, bool, bool, String::class.java, int, bool,
  )
  private val askResultR37: List<Class<*>> = listOf(
    String::class.java, List::class.java, ProviderId::class.java, Usage::class.java, List::class.java,
    AiRequestLog::class.java, ModelTier::class.java, Usage::class.java, String::class.java, java.lang.Integer::class.java,
  )
  private val doneR37: List<Class<*>> = listOf(
    String::class.java, String::class.java, List::class.java, ProviderId::class.java, AskMode::class.java, Usage::class.java,
    List::class.java, long, ModelTier::class.java, List::class.java,
  )
  private val exchangeR37: List<Class<*>> = listOf(
    String::class.java, String::class.java, List::class.java, ProviderId::class.java, long, List::class.java, List::class.java,
    String::class.java,
  )

  private fun hasConstructor(cls: Class<*>, params: List<Class<*>>) =
    cls.declaredConstructors.any { it.parameterTypes.toList() == params }

  /** Il costruttore con i valori di serie di R37: i parametri veri, la maschera `int` e il segno del compilatore. */
  private fun hasDefaultConstructor(cls: Class<*>, params: List<Class<*>>) = cls.declaredConstructors.any {
    val p = it.parameterTypes.toList()
    p.size == params.size + 2 && p.take(params.size) == params && p[params.size] == int && p.last().simpleName == "DefaultConstructorMarker"
  }

  private fun method(cls: Class<*>, name: String, params: List<Class<*>>): Method? =
    cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.toList() == params }

  private fun assertDataClassKeeps(cls: Class<*>, r37: List<Class<*>>) {
    assertTrue("${cls.simpleName}: costruttore di R37", hasConstructor(cls, r37))
    assertTrue("${cls.simpleName}: costruttore di R37 coi valori di serie", hasDefaultConstructor(cls, r37))
    val copy = method(cls, "copy", r37)
    assertNotNull("${cls.simpleName}.copy di R37", copy)
    assertEquals(cls, copy!!.returnType)
    val copyDefault = method(cls, "copy\$default", listOf(cls) + r37 + listOf(int, Any::class.java))
    assertNotNull("${cls.simpleName}.copy\$default di R37", copyDefault)
    assertTrue(Modifier.isStatic(copyDefault!!.modifiers))
    for (n in 1..r37.size) {
      assertNotNull("${cls.simpleName}.component$n", cls.declaredMethods.firstOrNull { it.name == "component$n" && it.parameterCount == 0 })
    }
  }

  @Test
  fun `AskInput tiene il costruttore di R37, con e senza i valori di serie`() {
    assertTrue("il costruttore di R37", hasConstructor(AskInput::class.java, askInputR37))
    assertTrue("il costruttore di R37 coi valori di serie", hasDefaultConstructor(AskInput::class.java, askInputR37))
    // Quello nuovo porta `followUps` (R38, P-46) e `chipTypes` (R38, i tipi dei chip dell'app) in coda, dopo `nativeDocuments`.
    assertTrue("il costruttore nuovo", hasConstructor(AskInput::class.java, askInputR37 + int + Set::class.java))
  }

  @Test
  fun `il costruttore di R37 di AskInput funziona e ha i seguiti spenti`() {
    val chipFilter: (AnswerChip) -> Boolean = { true }
    val fallback: suspend (ContentPart) -> String? = { null }
    val unavailable: (ProviderId, String) -> Unit = { _, _ -> }
    val prepare: suspend (ToolCall) -> ToolExecution = { ToolExecution("x") }
    val output: suspend (ToolCall, ToolExecution?, ToolOutput) -> Unit = { _, _, _ -> }
    val parts: suspend (List<ContentPart>) -> List<ContentPart> = { it }
    val args: List<Any?> = listOf(
      "domanda", AskMode.TEXT, "it", AiSettings(), emptyList<ReadyProvider>(), Unit, "sistema", Conversation(1L, 0L), false,
      "ultimo giro", null as Set<AiToolGroup>?, emptySet<AiToolGroup>(), false, chipFilter, fallback, emptyList<ContentPart>(),
      false, unavailable, prepare, output, parts, false, false, "", 0, false,
    )
    val ctor = AskInput::class.java.declaredConstructors.single { it.parameterTypes.toList() == askInputR37 }
    ctor.isAccessible = true
    val input = ctor.newInstance(*args.toTypedArray()) as AskInput<*>
    assertEquals(0, input.followUps)
    assertEquals(ChipParser.KnownTypes, input.chipTypes)
    assertEquals("domanda", input.question)
    assertEquals("ultimo giro", input.forceFinalPrompt)
  }

  @Test
  fun `AskResult, Done ed Exchange tengono costruttore, copy e componentN di R37`() {
    assertDataClassKeeps(AskResult::class.java, askResultR37)
    assertDataClassKeeps(AssistantState.Done::class.java, doneR37)
    assertDataClassKeeps(Exchange::class.java, exchangeR37)
  }

  @Test
  fun `il costruttore e la copy di R37 non perdono i campi di prima e la copy tiene i seguiti dello stato`() {
    val done = AssistantState.Done("q", "a", listOf(AnswerChip("radar")), ProviderId.GEMINI, AskMode.TEXT, null, listOf("t"), 5L)
    assertTrue(done.followUps.isEmpty())
    val withFollowUps = done.copy(followUps = listOf(AnswerChip("segue", "Uno")))
    assertEquals(listOf(AnswerChip("segue", "Uno")), withFollowUps.followUps)
    assertEquals(done.chips, withFollowUps.chips)
    // La `copy` di R37, chiamata dal bytecode, non conosce i seguiti: quelli che lo stato aveva restano com'erano.
    val oldCopy = method(AssistantState.Done::class.java, "copy", doneR37)!!
    val copied = oldCopy.invoke(withFollowUps, "q2", "a2", emptyList<AnswerChip>(), ProviderId.GROQ, AskMode.VOICE, null, emptyList<String>(), 9L, ModelTier.DEEP, emptyList<ProviderSwitch>()) as AssistantState.Done
    assertEquals("q2", copied.question)
    assertEquals(ModelTier.DEEP, copied.tierReached)
    assertEquals(withFollowUps.followUps, copied.followUps)

    val exchange = Exchange("q", "a", emptyList(), ProviderId.GEMINI, 1L)
    assertTrue(exchange.followUps.isEmpty())
    assertEquals(listOf(AnswerChip("segue", "Uno")), exchange.copy(followUps = listOf(AnswerChip("segue", "Uno"))).followUps)
    val oldExchangeCopy = method(Exchange::class.java, "copy", exchangeR37)!!
    val copiedExchange = oldExchangeCopy.invoke(
      exchange.copy(followUps = listOf(AnswerChip("segue", "Uno"))), "q3", "a3", emptyList<AnswerChip>(), ProviderId.GEMINI, 2L,
      emptyList<ContentPart>(), emptyList<Message>(), null,
    ) as Exchange
    assertEquals("q3", copiedExchange.question)
    assertEquals(listOf(AnswerChip("segue", "Uno")), copiedExchange.followUps)
  }

  @Test
  fun `ChipParser tiene extract di R37, con e senza i valori di serie, e salta il codice`() {
    val params = listOf(String::class.java, Function1::class.java, int)
    val extract = method(ChipParser::class.java, "extract", params)
    assertNotNull("ChipParser.extract(String, Function1, int) di R37", extract)
    assertNotNull(
      "ChipParser.extract\$default di R37",
      method(ChipParser::class.java, "extract\$default", listOf(ChipParser::class.java, String::class.java, Function1::class.java, int, int, Any::class.java)),
    )
    val accept: (AnswerChip) -> Boolean = { true }
    @Suppress("UNCHECKED_CAST")
    val result = extract!!.invoke(ChipParser, "Usa `[[apri:Dentro]]`.\n\n[[apri:Radar]]", accept, 3) as Pair<String, List<AnswerChip>>
    assertEquals("Usa `[[apri:Dentro]]`.", result.first)
    assertEquals(listOf(AnswerChip("apri", "Radar")), result.second)
  }
}
