package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatItem
import dev.antigravity.fluidengine.account.chat.ChatJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115d · Le forme confermate da Mail: `unsealed: true` sulla voce `message` (domanda 33) e la voce `seal` con
 * `event: "waiting"`, `s` e `sd` facoltativi (domanda 34), nella facciata ([ChatJson]) e nel controllo delle forme
 * ([ChatSchemas]). Il campo nuovo si legge per nome: la classe si compila anche sulla v3, e lì cade.
 */
class F8p115dFormeTest {
  private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  private fun prop(of: Any, name: String): Any? {
    val getter = of.javaClass.methods.firstOrNull { it.parameterCount == 0 && it.name == name }
      ?: throw AssertionError("${of.javaClass.simpleName} non ha $name")
    return getter.invoke(of)
  }

  private fun message(extra: String = "") = obj(
    """{"seq":4,"kind":"message","at":1,"notify":true,"cid":"c1","mid":"m1","from":"p1","body":{"t":"messaggio","text":"ciao"}$extra}""",
  )

  private fun seal(fields: String) = obj("""{"seq":5,"kind":"seal","at":1,"notify":false,"cid":"c1",$fields}""")

  @Test
  fun `domanda 33 - unsealed true si legge, e manca quando non e' vero`() {
    val marked = ChatJson.item(message(""","unsealed":true""")) as ChatItem.Message
    assertEquals(true, prop(marked, "getUnsealed"))
    assertEquals(false, prop(ChatJson.item(message()) as ChatItem.Message, "getUnsealed"))
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(message(""","unsealed":true""")))
    assertTrue("falso non si scrive", ChatSchemas.checkItem(message(""","unsealed":false""")).isNotEmpty())
  }

  @Test
  fun `domanda 34 - waiting con s e senza sd, e senza tutti e due`() {
    val known = ChatJson.item(seal(""""event":"waiting","s":"s1"""")) as ChatItem.Seal
    assertEquals("waiting", known.event)
    assertEquals("s1", known.s)
    assertNull(known.sd)
    val unknown = ChatJson.item(seal(""""event":"waiting"""")) as ChatItem.Seal
    assertEquals("waiting", unknown.event)
    assertEquals("", unknown.s)
    assertNull(unknown.sd)
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(seal(""""event":"waiting","s":"s1"""")))
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(seal(""""event":"waiting"""")))
  }

  @Test
  fun `le altre voci seal vogliono ancora s, e un evento sconosciuto resta fuori forma`() {
    assertTrue(ChatJson.item(seal(""""event":"active"""")) is ChatItem.Unrecognized)
    assertTrue(ChatSchemas.checkItem(seal(""""event":"chissà","s":"s1"""")).isNotEmpty())
  }
}
