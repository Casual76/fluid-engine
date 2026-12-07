package dev.antigravity.fluidengine.account.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.125 (M-121) · La facciata legge le forme dei gruppi del § 3.8 corretto. I campi nuovi si leggono per nome
 * ([prop]): così la classe si compila anche sulla base, e lì cade.
 */
class F8p125GruppiJsonTest {
  private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

  private fun prop(of: Any, name: String): Any? {
    val getter = of.javaClass.methods.firstOrNull { it.parameterCount == 0 && it.name == name }
      ?: throw AssertionError("${of.javaClass.simpleName} non ha $name")
    return getter.invoke(of)
  }

  private fun page(group: String) = ChatJson.contacts(
    obj("""{"version":3,"people":[],"groups":[$group],"requests":{"count":0}}"""),
  )

  private val group = """
    {"cid":"g1","name":"4F","admins":["p1","p2"],"protected":"p2",
     "members":[{"pid":"p2","name":"Pia","mineral":"ametista","since":1},{"pid":"p1","name":"Io","mineral":null,"since":2}],
     "rev":7,"iAdmin":true,"managing":{"state":"waiting","since":1000,"why":"confirm"},"removed":{"until":9000}}
  """

  @Test
  fun `il gruppo della rubrica porta iAdmin, managing, protected e removed`() {
    val g = page(group).groups.single()
    assertEquals(true, prop(g, "getIAdmin"))
    assertEquals("p2", prop(g, "getProtectedPid"))
    assertEquals(9000L, prop(g, "getRemovedUntil"))
    val managing = prop(g, "getManaging")!!
    assertEquals("WAITING", prop(managing, "getState").toString())
    assertEquals("CONFIRM", prop(managing, "getWhy").toString())
    assertEquals(1000L, prop(managing, "getSince"))
    assertEquals(listOf("p2", "p1"), g.members.map { it.pid })
  }

  @Test
  fun `un why che la facciata non conosce non butta la pagina`() {
    val g = page(group.replace("\"confirm\"", "\"futuro\"")).groups.single()
    assertEquals("OTHER", prop(prop(g, "getManaging")!!, "getWhy").toString())
  }

  @Test
  fun `protected e removed mancano quando non ci sono`() {
    val g = page(group.replace(",\"removed\":{\"until\":9000}", "").replace("\"protected\":\"p2\",", "")).groups.single()
    assertNull(prop(g, "getProtectedPid"))
    assertNull(prop(g, "getRemovedUntil"))
  }

  @Test
  fun `la voce group porta op, why, what e until`() {
    fun item(extra: String) = ChatJson.item(obj("""{"seq":1,"kind":"group","cid":"g1","at":5,"notify":false,$extra}"""))
    val refused = item(""""event":"refused","op":"o1","why":"unknown"""")
    assertTrue(refused is ChatItem.Group)
    assertEquals("o1", prop(refused, "getOp"))
    assertEquals("unknown", prop(refused, "getWhy"))
    val integrity = item(""""event":"integrity","what":"join"""")
    assertEquals("join", prop(integrity, "getWhat"))
    val removed = item(""""event":"removed","target":"me1","until":9000""")
    assertEquals(9000L, prop(removed, "getUntil"))
    assertNull(prop(item(""""event":"restored""""), "getUntil"))
  }

  @Test
  fun `i motivi nuovi dei gesti si riconoscono`() {
    for (wire in listOf("not_admin", "last_admin", "too_many", "protected")) {
      assertEquals(wire, ChatRefusal.of(wire).wire)
      assertNotEquals(ChatRefusal.OTHER, ChatRefusal.of(wire))
    }
  }

  @Test
  fun `i gesti rispondono pending, e c'è chat group protect al posto di holder`() {
    assertNotNull(ChatGroupChange.of("pending"))
    assertNull(ChatGroupChange.of("proposed"))
    assertTrue("chat.group.protect" in ChatWire.METHODS)
    assertFalse("chat.group.holder" in ChatWire.METHODS)
  }
}
