package dev.antigravity.fluidengine.people.crypto

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.b64
import dev.antigravity.fluidengine.people.obj
import dev.antigravity.fluidengine.people.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115 · M-41 · I tipi del sigillo dentro le buste (§ 2.3), contro i vettori di Node (`chat-seal/vectors.json`, la
 * stessa copia di `engine-account`), e **il seme dei sigilli uguale prima e dopo una richiusura** (§ 3.8 punto 14,
 * § 3.9): lo stesso messaggio di gruppo, chiuso in due PMX1 con due chiavi d'epoca diverse.
 */
class ChatSealTypesTest {
  private val v = TestResources.json("chat-seal/vectors.json")
  private val contents = v.obj("contents")
  private val seal = v.obj("seal")
  private val strong = seal.obj("profiles").obj("forte")
  private fun parsed(name: String) = Json.parseToJsonElement(contents.str(name)).jsonObject
  private fun JsonObject.l(k: String) = this[k]!!.jsonPrimitive.long

  @Test
  fun `i costruttori rifanno i contenuti del sigillo al byte`() {
    val p = parsed("proposta")
    assertEquals(contents.str("proposta"), ChatTypes.sigilloProposta(p.str("id"), p.l("at"), p.str("s"), b64(p.str("salt")), PampaSeals.SealKdf.STRONG, b64(p.str("chk"))).toString())
    val ok = parsed("ok")
    assertEquals(contents.str("ok"), ChatTypes.sigilloOk(ok.str("id"), ok.l("at"), ok.str("s"), b64(ok.str("chk"))).toString())
    val via = parsed("via")
    assertEquals(contents.str("via"), ChatTypes.sigilloVia(via.str("id"), via.l("at"), via.str("s")).toString())
    val sealed = parsed("sigillato")
    assertEquals(contents.str("sigillato"), ChatTypes.sigillato(sealed.str("id"), sealed.l("at"), sealed.str("s"), sealed.str("k"), sealed.str("c")).toString())
    // La proposta porta la prova di chi propone, il sì quella di chi risponde: mai la parola.
    assertEquals(strong.obj("chk").str(seal.str("alessio")), p.str("chk"))
    assertEquals(strong.obj("chk").str(seal.str("marco")), ok.str("chk"))
    for (name in listOf("proposta", "ok", "via", "sigillato")) {
      assertFalse(name, contents.str(name).contains(seal.str("clean")))
      assertNull(name, ChatTypes.problem(parsed(name), seals = true))
      assertTrue(name, ChatTypes.typeOf(parsed(name)) in ChatTypes.SEAL_TYPES)
    }
    assertTrue("il sì è silenzioso", ChatTypes.isQuiet(ok))
  }

  @Test
  fun `il sigillato si apre con la chiave del sigillo e dentro c'e' un messaggio con lo stesso mid`() {
    val sealed = parsed("sigillato")
    val inner = PampaSeals.openContent(b64(strong.str("sealKey")), sealed.str("s"), seal.str("alessio"), sealed.str("id"), sealed.str("c"))
    val content = Json.parseToJsonElement(inner.decodeToString()).jsonObject
    assertEquals(contents.str("inner"), content.toString())
    assertNull(ChatTypes.problem(content))
    assertEquals(sealed.str("id"), ChatTypes.midOf(content))
    assertEquals(sealed.str("k"), ChatTypes.sealedKindOf(content))
    assertEquals(ChatTypes.SEALED_FILE, ChatTypes.sealedKindOf(buildJsonObject { put("t", ChatTypes.FILE) }))
    assertNull(ChatTypes.sealedKindOf(buildJsonObject { put("t", ChatTypes.LETTA) }))
  }

  @Test
  fun `le forme storte si scartano, e un profilo non ammesso prima di far partire Argon2id`() {
    val p = parsed("proposta")
    val bad = listOf(
      "profilo da 4 GiB" to JsonObject(p + ("kdf" to Json.parseToJsonElement("""{"alg":"argon2id","v":19,"m":4194304,"t":3,"p":2}"""))),
      "profilo con un campo in più" to JsonObject(p + ("kdf" to Json.parseToJsonElement("""{"alg":"argon2id","v":19,"m":65536,"t":3,"p":2,"x":1}"""))),
      "senza prova" to JsonObject(p - "chk"),
      "prova corta" to JsonObject(p + ("chk" to JsonPrimitive(PampaBase64.encode(ByteArray(16))))),
      "sale corto" to JsonObject(p + ("salt" to JsonPrimitive(PampaBase64.encode(ByteArray(8))))),
      "nome storto" to JsonObject(p + ("s" to JsonPrimitive("x"))),
      "senza mid" to JsonObject(p - "id"),
      "sì non silenzioso" to JsonObject(parsed("ok") - "q"),
      "sì senza prova" to JsonObject(parsed("ok") - "chk"),
      "via senza nome" to JsonObject(parsed("via") - "s"),
      "sigillato con k sconosciuto" to JsonObject(parsed("sigillato") + ("k" to JsonPrimitive("foto"))),
      "sigillato senza forma chiusa" to JsonObject(parsed("sigillato") + ("c" to JsonPrimitive("AAAA"))),
      "sigillato senza ora" to JsonObject(parsed("sigillato") - "at"),
    )
    for ((what, o) in bad) assertNotNull(what, ChatTypes.problem(o, seals = true))
    // F8.115b · Senza il rito (interruttore spento, gruppi) i nomi restano riservati come prima: nessun controllo.
    for ((what, o) in bad) assertNull(what, ChatTypes.problem(o))
    // In ricezione i campi in più fuori dal profilo si ignorano (§ 2.2 regola 2).
    assertNull(ChatTypes.problem(JsonObject(p + ("nuovo" to JsonPrimitive(1))), seals = true))
  }

  @Test
  fun `il seme dei sigilli e' lo stesso prima e dopo una richiusura del gruppo`() {
    val seeds = v.obj("seeds")
    val group = seeds.str("group")
    val ada = seal.str("alessio")
    val bruno = seal.str("marco")
    val work = WorkKeys.create(Ed25519Key.random(), 1)
    val mid = ChatTypes.newMid()
    val n = ByteArray(PampaSeals.SEAL_N_BYTES) { (0x21 * (it + 1)).toByte() }
    // seal.n sta dentro il contenuto firmato (il campo lo fissa M-26: qui c'è la formula).
    val content = buildJsonObject {
      put("t", ChatTypes.MESSAGGIO); put("v", 1); put("id", mid); put("at", 1_764_900_000_000)
      put("text", "Indovina")
      putJsonObject("seal") { put("k", "sorpresa"); put("n", PampaBase64.encode(n)) }
    }
    val wrapper = GroupSigned.seal(group, ada, work, content.toString(), carryKeys = false).toString().toByteArray()
    val epoch1 = PampaCrypto.random(32)
    val epoch2 = PampaCrypto.random(32)
    // La busta parte all'epoca 1; rimasta in coda, al cambio d'epoca si richiude con la chiave nuova, senza rifirmarla.
    val before = Pmx1.seal(epoch1, 1, ada, bruno, group, wrapper)
    val after = Pmx1.seal(epoch2, 2, ada, bruno, group, wrapper)
    assertFalse(before.contentEquals(after))

    fun seedsOf(data: ByteArray, keys: Map<Int, ByteArray>): Pair<Long, Long> {
      val opened = GroupSigned.parse(Json.parseToJsonElement(Pmx1.open(keys, ada, bruno, group, data)!!.decodeToString()).jsonObject)
      assertTrue(GroupSigned.signedBy(opened, group, work.sign.publicKey))
      val c = Json.parseToJsonElement(opened.d).jsonObject
      val withN = PampaSeals.groupSeed(b64(c.obj("seal").str("n")), c.str("id"))
      val withoutN = PampaSeals.groupSeedWithoutN(group, opened.writer, c.str("id"))
      return withN to withoutN
    }
    val a = seedsOf(before, mapOf(1 to epoch1))
    val b = seedsOf(after, mapOf(2 to epoch2))
    assertEquals("con seal.n", a.first, b.first)
    assertEquals("senza seal.n", a.second, b.second)
    // Come faceva l'alpha (il seme dalla chiave dell'epoca) i due membri avrebbero visto due sorprese diverse.
    assertNotEquals(PampaSeals.directSeed(epoch1, mid), PampaSeals.directSeed(epoch2, mid))
  }

  @Test
  fun `nelle chat a due il seme e' lo stesso sui due telefoni - dalla chiave dell'epoca scritta nella busta`() {
    val ada = seal.str("alessio")
    val bruno = seal.str("marco")
    val keys = mapOf(1 to PampaCrypto.random(32), 2 to PampaCrypto.random(32))
    val mid = ChatTypes.newMid()
    val data = Pmx1.seal(keys.getValue(2), 2, ada, bruno, "filo", ChatTypes.messaggio(mid, 1L, "ciao", seal = "rune").toString().toByteArray())
    val sender = PampaSeals.directSeed(keys.getValue(2), mid)
    val receiver = PampaSeals.directSeed(keys.getValue(Pmx1.epochOf(data)), ChatTypes.midOf(Json.parseToJsonElement(Pmx1.open(keys, ada, bruno, "filo", data)!!.decodeToString()).jsonObject)!!)
    assertEquals(sender, receiver)
    assertArrayEquals(keys.getValue(2), keys.getValue(Pmx1.epochOf(data)))
  }
}
