package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.chat.ChatWire
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115e (3c) · Il controllo delle forme ([ChatSchemas]) dopo la verifica `sol-5` e `neon-5`: `unsealed` è solo `true`
 * (mai `null`), e `s` è facoltativo solo nella voce `seal` con `event: "waiting"`.
 */
class F8p115eFormeTest {
  private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  private fun message(extra: String = "") = obj(
    """{"seq":4,"kind":"message","at":1,"notify":true,"cid":"c1","mid":"m1","from":"p1","body":{"t":"messaggio","text":"ciao"}$extra}""",
  )

  private fun seal(fields: String) = obj("""{"seq":5,"kind":"seal","at":1,"notify":false,"cid":"c1",$fields}""")

  @Test
  fun `3c unsealed null e' fuori forma`() {
    assertTrue(ChatSchemas.checkItem(message(""","unsealed":null""")).isNotEmpty())
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(message(""","unsealed":true""")))
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(message()))
  }

  @Test
  fun `3c s e' facoltativo solo per waiting`() {
    for (event in ChatWire.SealEvent.ALL - ChatWire.SealEvent.WAITING) {
      assertTrue(event, ChatSchemas.checkItem(seal(""""event":"$event"""")).isNotEmpty())
      assertTrue(event, ChatSchemas.checkItem(seal(""""event":"$event","s":null,"sd":"x"""")).isNotEmpty())
      assertEquals(event, emptyList<String>(), ChatSchemas.checkItem(seal(""""event":"$event","s":"s1"""")))
    }
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(seal(""""event":"waiting"""")))
    assertEquals(emptyList<String>(), ChatSchemas.checkItem(seal(""""event":"waiting","s":"s1","sd":"x"""")))
  }
}
