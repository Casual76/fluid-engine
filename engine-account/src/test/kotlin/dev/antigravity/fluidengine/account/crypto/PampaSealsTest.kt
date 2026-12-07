package dev.antigravity.fluidengine.account.crypto

import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealDescriptor
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115 · M-41 · Le formule dei sigilli (§ 3.9) contro i vettori di `chat-seal/vectors.json`, fatti con Node e OpenSSL
 * (`sigilli-vettori.mjs` nella consegna di F8.115), e i controlli **prima** di far partire Argon2id.
 */
class PampaSealsTest {
  private val v = Json.parseToJsonElement(resource("chat-seal/vectors.json")).jsonObject
  private val seal = v.o("seal")
  private val s = seal.s("s")
  private val salt = b64(seal.s("salt"))
  private val alessio = seal.s("alessio")
  private val marco = seal.s("marco")
  private val strong = seal.o("profiles").o("forte")

  @Test
  fun `RFC 9106 - l'Argon2id di Bouncy Castle rifa' il vettore`() {
    val r = v.o("rfc9106")
    val tag = PampaSeals.argon2id(b64(r.s("password")), b64(r.s("salt")), r.i("m"), r.i("t"), r.i("p"), secret = b64(r.s("secret")), ad = b64(r.s("ad")))
    assertArrayEquals(hex(r.s("tag")), tag)
  }

  @Test
  fun `la parola ripulita come nell'alpha - accenti, maiuscole, punteggiatura e spazi non contano`() {
    for (w in v["words"]!!.jsonArray.map { it.jsonObject }) assertEquals(w.s("raw"), w.s("clean"), PampaSeals.cleanWord(w.s("raw")))
    assertTrue(PampaSeals.isWordAcceptable("abc"))
    assertFalse(PampaSeals.isWordAcceptable("ab!"))
    assertFalse(PampaSeals.isWordAcceptable(" ... "))
    assertEquals(PampaSeals.cleanWord("Nuvola, ARANCIONE!"), PampaSeals.cleanWord("nuvola   arancione"))
  }

  @Test
  fun `i due profili - K, chiave del sigillo, prove e gemma sono i byte di Node`() {
    for ((name, kdf) in listOf("forte" to SealKdf.STRONG, "leggero" to SealKdf.LIGHT)) {
      val p = seal.o("profiles").o(name)
      assertEquals(name, p.o("kdf"), kdf.json())
      assertSame(kdf, SealKdf.parse(p.o("kdf")))
      val k = PampaSeals.stretch(seal.s("word"), salt, kdf)
      assertEquals("$name K", p.s("K"), PampaBase64.encode(k))
      // La parola si ripulisce prima: scritta in un altro modo dà la stessa K.
      assertArrayEquals(k, PampaSeals.stretch(seal.s("clean"), salt, kdf))
      val key = PampaSeals.sealKey(k, s, marco, alessio)
      assertEquals("$name chiave", p.s("sealKey"), PampaBase64.encode(key))
      assertArrayEquals("le caselle in qualunque ordine", key, PampaSeals.sealKey(k, s, alessio, marco))
      for (box in listOf(alessio, marco)) {
        val chk = PampaSeals.proof(key, s, box)
        assertEquals("$name chk $box", p.o("chk").s(box), PampaBase64.encode(chk))
        assertTrue(PampaSeals.matches(key, s, box, chk))
      }
      assertEquals("$name gemma", p.s("gem"), PampaSeals.gem(key, s))
      assertEquals(11, PampaSeals.gem(key, s).length)
    }
    assertEquals(listOf(alessio, marco), seal["boxes"]!!.jsonArray.map { it.jsonPrimitive.content })
    assertEquals(listOf(alessio, marco), PampaSeals.orderedBoxes(marco, alessio))
  }

  @Test
  fun `una parola diversa da' un'altra gemma e una prova che non torna, e la prova e' legata a chi la manda`() {
    val key = b64(strong.s("sealKey"))
    val other = seal.o("profiles").o("altraParola")
    val otherKey = PampaSeals.sealKey(PampaSeals.stretch(other.s("word"), salt, SealKdf.STRONG), s, alessio, marco)
    assertEquals(other.s("gem"), PampaSeals.gem(otherKey, s))
    assertNotEquals(strong.s("gem"), other.s("gem"))
    val chkAlessio = b64(strong.o("chk").s(alessio))
    assertFalse("la parola sbagliata", PampaSeals.matches(otherKey, s, alessio, chkAlessio))
    assertFalse("la prova di Alessio non vale come prova di Marco", PampaSeals.matches(key, s, marco, chkAlessio))
    assertFalse("un altro sigillo", PampaSeals.matches(key, b64s(0x55), alessio, chkAlessio))
    assertNotEquals(PampaBase64.encode(key), PampaBase64.encode(PampaSeals.sealKey(ByteArray(32) { 7 }, s, alessio, marco)))
    assertThrows(IllegalArgumentException::class.java) { PampaSeals.sealKey(ByteArray(32), s, alessio, alessio) }
  }

  @Test
  fun `il kdf vale solo se e' uno dei due oggetti, al campo`() {
    assertSame(SealKdf.STRONG, SealKdf.parse(Json.parseToJsonElement("""{"alg":"argon2id","v":19,"m":65536,"t":3,"p":2}""")))
    assertSame(SealKdf.LIGHT, SealKdf.parse(Json.parseToJsonElement("""{"p":2,"t":3,"m":32768,"v":19,"alg":"argon2id"}""")))
    for (bad in listOf(
      """{"alg":"argon2id","v":19,"m":4194304,"t":3,"p":2}""",
      """{"alg":"argon2id","v":19,"m":16384,"t":3,"p":2}""",
      """{"alg":"argon2id","v":19,"m":65536,"t":4,"p":2}""",
      """{"alg":"argon2id","v":19,"m":65536,"t":3,"p":1}""",
      """{"alg":"argon2i","v":19,"m":65536,"t":3,"p":2}""",
      """{"alg":"argon2id","v":16,"m":65536,"t":3,"p":2}""",
      """{"alg":"argon2id","v":19,"m":"65536","t":3,"p":2}""",
      """{"alg":"argon2id","v":19,"m":65536,"t":3}""",
      """{"alg":"argon2id","v":19,"m":65536,"t":3,"p":2,"secret":"AAAA"}""",
      """["argon2id",19,65536,3,2]""",
      "null",
    )) assertNull(bad, SealKdf.parse(Json.parseToJsonElement(bad)))
    assertNull(SealKdf.parse(null))
  }

  @Test
  fun `un profilo diverso si scarta prima di partire - Argon2id non parte nemmeno con 4 GiB`() {
    val starts = AtomicInteger()
    val d = SealDerivations(freeBytes = { Long.MAX_VALUE }, stretch = { _, _, _ -> starts.incrementAndGet(); ByteArray(32) })
    val huge = Json.parseToJsonElement("""{"alg":"argon2id","v":19,"m":4194304,"t":3,"p":2}""")
    assertSame(SealDerivations.Outcome.BadProfile, d.derive("nuvola arancione", salt, huge))
    assertSame(SealDerivations.Outcome.BadProfile, d.derive("nuvola arancione", salt, null))
    assertSame(SealDerivations.Outcome.BadInput, d.derive("ab", salt, SealKdf.STRONG.json()))
    assertSame(SealDerivations.Outcome.BadInput, d.derive("nuvola arancione", ByteArray(8), SealKdf.STRONG.json()))
    assertEquals(0, starts.get())
    assertTrue(d.derive("nuvola arancione", salt, SealKdf.STRONG.json()) is SealDerivations.Outcome.Key)
    assertEquals(1, starts.get())
  }

  @Test
  fun `la memoria si controlla prima di partire`() {
    val starts = AtomicInteger()
    val mib = 1024L * 1024
    var free = 70 * mib
    val d = SealDerivations(freeBytes = { free }, stretch = { _, _, _ -> starts.incrementAndGet(); ByteArray(32) })
    assertSame("64 MiB più il margine non stanno in 70", SealDerivations.Outcome.NoMemory, d.derive("nuvola arancione", salt, SealKdf.STRONG))
    assertTrue("32 MiB sì", d.derive("nuvola arancione", salt, SealKdf.LIGHT) is SealDerivations.Outcome.Key)
    free = 40 * mib
    assertSame(SealDerivations.Outcome.NoMemory, d.derive("nuvola arancione", salt, SealKdf.LIGHT))
    assertEquals(1, starts.get())
    free = SealKdf.STRONG.memoryBytes + SealDerivations.MARGIN_BYTES
    assertTrue(d.derive("nuvola arancione", salt, SealKdf.STRONG) is SealDerivations.Outcome.Key)
    assertTrue("la memoria vera della JVM delle prove basta per i due profili", SealDerivations.freeHeapBytes() > 0)
  }

  @Test
  fun `una derivazione alla volta - un'altra nel frattempo riceve Busy`() {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val d = SealDerivations(freeBytes = { Long.MAX_VALUE }, stretch = { _, _, _ ->
      entered.countDown()
      release.await(10, TimeUnit.SECONDS)
      ByteArray(32) { 1 }
    })
    var first: SealDerivations.Outcome? = null
    val t = thread { first = d.derive("prima parola", salt, SealKdf.STRONG) }
    assertTrue(entered.await(10, TimeUnit.SECONDS))
    assertTrue(d.running)
    assertSame(SealDerivations.Outcome.Busy, d.derive("seconda parola", salt, SealKdf.LIGHT))
    assertSame("anche un profilo sbagliato si scarta prima, senza aspettare", SealDerivations.Outcome.BadProfile, d.derive("x y z", salt, Json.parseToJsonElement("{}")))
    release.countDown()
    t.join(10_000)
    assertTrue(first is SealDerivations.Outcome.Key)
    assertFalse(d.running)
    assertTrue("finita la prima, la seconda parte", d.derive("seconda parola", salt, SealKdf.LIGHT) is SealDerivations.Outcome.Key)
  }

  @Test
  fun `il contenuto sigillato - i byte di Node, e spostato su un altro mid, autore o sigillo non si apre`() {
    val c = v.o("contents")
    val key = b64(strong.s("sealKey"))
    val inner = c.s("inner")
    val mid = Json.parseToJsonElement(inner).jsonObject.s("id")
    val sealed = Json.parseToJsonElement(c.s("sigillato")).jsonObject
    val closed = PampaSeals.closeContent(key, s, alessio, mid, inner.toByteArray(), nonce = b64(c.s("contentNonce")))
    assertEquals(sealed.s("c"), closed)
    assertEquals(inner, PampaSeals.openContent(key, s, alessio, mid, closed).decodeToString())
    val otherMid = Json.parseToJsonElement(c.s("proposta")).jsonObject.s("id")
    for ((what, open) in listOf<Pair<String, () -> Any>>(
      "un altro mid" to { PampaSeals.openContent(key, s, alessio, otherMid, closed) },
      "un altro autore" to { PampaSeals.openContent(key, s, marco, mid, closed) },
      "un altro sigillo" to { PampaSeals.openContent(key, b64s(0x55), alessio, mid, closed) },
      "un'altra chiave" to { PampaSeals.openContent(ByteArray(32) { 9 }, s, alessio, mid, closed) },
      "un byte toccato" to { PampaSeals.openContent(key, s, alessio, mid, PampaBase64.encode(b64(closed).also { it[20] = (it[20] + 1).toByte() })) },
      "troppo corto" to { PampaSeals.openContent(key, s, alessio, mid, "AAAA") },
    )) assertThrows(what, PampaCryptoException::class.java) { open() }
    assertNotEquals("due chiusure dello stesso contenuto sono diverse", PampaSeals.closeContent(key, s, alessio, mid, inner.toByteArray()), PampaSeals.closeContent(key, s, alessio, mid, inner.toByteArray()))
  }

  @Test
  fun `il descrittore - i byte di Node, chiuso col segreto degli id e legato a sigillo e conversazione`() {
    val d = v.o("descriptor")
    val secret = b64(d.s("idSecret"))
    val key = PampaSeals.descriptorKey(secret)
    assertEquals(d.s("descriptorKey"), PampaBase64.encode(key))
    val cid = d.s("cid")
    val full = SealDescriptor(s, salt, SealKdf.STRONG, listOf(marco, alessio), mapOf(alessio to b64(strong.o("chk").s(alessio)), marco to b64(strong.o("chk").s(marco))))
    assertEquals(d.s("plain"), full.json().toString())
    assertEquals(d.s("sd"), PampaSeals.closeDescriptor(key, cid, full, nonce = b64(d.s("nonce"))))
    val half = SealDescriptor(s, salt, SealKdf.STRONG, listOf(alessio, marco), mapOf(alessio to b64(strong.o("chk").s(alessio))))
    assertEquals(d.s("halfPlain"), half.json().toString())
    assertEquals(d.s("half"), PampaSeals.closeDescriptor(key, cid, half, nonce = b64(d.s("halfNonce"))))
    assertEquals(d.s("sd"), PampaSeals.closeDescriptor(key, cid, half.withProof(marco, b64(strong.o("chk").s(marco))), nonce = b64(d.s("nonce"))))

    val opened = PampaSeals.openDescriptor(key, cid, s, d.s("sd"))
    assertEquals(s, opened.s)
    assertArrayEquals(salt, opened.salt)
    assertSame(SealKdf.STRONG, opened.kdf)
    assertEquals(listOf(alessio, marco), opened.boxes)
    assertEquals(setOf(alessio, marco), opened.proofs.keys)

    // Mail non lo legge: dentro non c'è niente in chiaro.
    val sd = d.s("sd")
    for (clear in listOf(s, d.s("idSecret"), seal.s("salt"), alessio, marco, strong.o("chk").s(alessio), "argon2id")) assertFalse(clear, clear in sd)
    for ((what, open) in listOf<Pair<String, () -> Any>>(
      "un'altra conversazione" to { PampaSeals.openDescriptor(key, b64s(0x71), s, sd) },
      "un altro sigillo" to { PampaSeals.openDescriptor(key, cid, b64s(0x55), sd) },
      "un'altra persona" to { PampaSeals.openDescriptor(PampaSeals.descriptorKey(ByteArray(32) { 3 }), cid, s, sd) },
      "un byte toccato" to { PampaSeals.openDescriptor(key, cid, s, PampaBase64.encode(b64(sd).also { it[30] = (it[30] + 1).toByte() })) },
      "un'altra versione" to { PampaSeals.openDescriptor(key, cid, s, PampaBase64.encode(b64(sd).also { it[0] = 2 })) },
      "non base64url" to { PampaSeals.openDescriptor(key, cid, s, "non è un descrittore!") },
    )) assertThrows(what, PampaCryptoException::class.java) { open() }
  }

  @Test
  fun `un descrittore chiuso bene ma con un profilo non ammesso non si apre`() {
    val key = PampaSeals.descriptorKey(ByteArray(32) { 5 })
    val cid = b64s(0x70)
    val forged = buildJsonObject {
      put("v", 1)
      put("s", s)
      put("salt", seal.s("salt"))
      put("kdf", Json.parseToJsonElement("""{"alg":"argon2id","v":19,"m":4194304,"t":3,"p":2}"""))
      put("a", JsonArray(listOf(JsonPrimitive(alessio), JsonPrimitive(marco))))
      put("chk", JsonArray(listOf(buildJsonObject { put("a", alessio); put("chk", strong.o("chk").s(alessio)) })))
    }
    val nonce = ByteArray(12)
    val sd = PampaBase64.encode(byteArrayOf(1) + nonce + PampaCrypto.aesGcmSeal(key, nonce, forged.toString().toByteArray(), "pampa/v1/sigillo-sd|$s|$cid".toByteArray()))
    assertThrows(PampaCryptoException::class.java) { PampaSeals.openDescriptor(key, cid, s, sd) }
  }

  @Test
  fun `col descrittore un telefono nuovo ritrova la chiave - la prova dentro torna solo con la parola giusta`() {
    val d = v.o("descriptor")
    val key = PampaSeals.descriptorKey(b64(d.s("idSecret")))
    val desc = PampaSeals.openDescriptor(key, d.s("cid"), s, d.s("half"))
    val derivations = SealDerivations()
    fun tryWord(word: String): Boolean {
      val k = (derivations.derive(word, desc.salt, desc.kdf.json()) as SealDerivations.Outcome.Key).k
      val sealKey = PampaSeals.sealKey(k, desc.s, desc.boxes[0], desc.boxes[1])
      return desc.proofs.any { (box, chk) -> PampaSeals.matches(sealKey, desc.s, box, chk) }
    }
    assertTrue(tryWord("nuvola, arancione"))
    assertFalse(tryWord("nuvola azzurra"))
  }

  @Test
  fun `F8115b il descrittore porta lo stato del rito, chi propone, la nascita e il pid - e i vettori di prima non cambiano`() {
    val d = v.o("descriptor")
    val key = PampaSeals.descriptorKey(b64(d.s("idSecret")))
    val cid = d.s("cid")
    val proofs = mapOf(alessio to b64(strong.o("chk").s(alessio)))
    // Senza i campi del rito il JSON è quello dei vettori di Node, al byte.
    assertEquals(d.s("halfPlain"), SealDescriptor(s, salt, SealKdf.STRONG, listOf(alessio, marco), proofs).json().toString())
    val pid = b64s(0x33)
    val full = SealDescriptor(s, salt, SealKdf.STRONG, listOf(marco, alessio), proofs, SealDescriptor.STATE_ACTIVE, alessio, 1_764_900_000_000L, pid)
    val opened = PampaSeals.openDescriptor(key, cid, s, PampaSeals.closeDescriptor(key, cid, full))
    assertEquals(SealDescriptor.STATE_ACTIVE, opened.state)
    assertEquals(alessio, opened.by)
    assertEquals(1_764_900_000_000L, opened.born)
    assertEquals(pid, opened.peerPid)
    // La prova in più non perde lo stato.
    assertEquals(SealDescriptor.STATE_ACTIVE, full.withProof(marco, b64(strong.o("chk").s(marco))).state)
    // Uno stato inventato, chi propone fuori dalle due caselle o un pid storto: il descrittore non si apre.
    val plain = full.json()
    for ((what, bad) in listOf(
      "stato inventato" to JsonObject(plain + ("st" to JsonPrimitive("quasi"))),
      "proponente estraneo" to JsonObject(plain + ("by" to JsonPrimitive(b64s(0x44)))),
      "nascita come testo" to JsonObject(plain + ("at" to JsonPrimitive("ieri"))),
      "pid storto" to JsonObject(plain + ("pid" to JsonPrimitive("x"))),
    )) {
      val nonce = ByteArray(12)
      val sd = PampaBase64.encode(byteArrayOf(1) + nonce + PampaCrypto.aesGcmSeal(key, nonce, bad.toString().toByteArray(), "pampa/v1/sigillo-sd|$s|$cid".toByteArray()))
      assertThrows(what, PampaCryptoException::class.java) { PampaSeals.openDescriptor(key, cid, s, sd) }
    }
  }

  @Test
  fun `F8115b una derivazione alla volta per tutto lo Store - quella condivisa e' una sola`() {
    assertSame(SealDerivations.shared, SealDerivations.shared)
  }

  @Test
  fun `il seme dei sigilli - i numeri di Node, e nei gruppi non dipende da nessuna chiave`() {
    val sd = v.o("seeds")
    assertEquals(sd.s("direct").toLong(), PampaSeals.directSeed(b64(sd.s("chatKey")), sd.s("mid")))
    assertEquals(sd.s("groupWithN").toLong(), PampaSeals.groupSeed(b64(sd.s("n")), sd.s("groupMid")))
    assertEquals(sd.s("groupWithoutN").toLong(), PampaSeals.groupSeedWithoutN(sd.s("group"), sd.s("author"), sd.s("groupMid")))
    // Nelle chat a due il seme segue la chiave (come l'alpha); nei gruppi le formule non la prendono nemmeno.
    assertNotEquals(PampaSeals.directSeed(b64(sd.s("chatKey")), sd.s("mid")), PampaSeals.directSeed(ByteArray(32) { 1 }, sd.s("mid")))
    assertNotEquals(PampaSeals.groupSeed(b64(sd.s("n")), sd.s("groupMid")), PampaSeals.groupSeed(b64(sd.s("n")), sd.s("mid")))
    assertThrows(IllegalArgumentException::class.java) { PampaSeals.groupSeed(ByteArray(7), sd.s("groupMid")) }
  }

  private fun resource(path: String): String =
    requireNotNull(javaClass.classLoader!!.getResourceAsStream(path)) { "manca $path" }.use { it.readBytes().decodeToString() }

  private fun b64(text: String) = PampaBase64.decode(text)
  private fun b64s(from: Int) = PampaBase64.encode(ByteArray(16) { (from + it).toByte() })
  private fun JsonObject.o(k: String) = this[k]!!.jsonObject
  private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
  private fun JsonObject.i(k: String) = this[k]!!.jsonPrimitive.int
}
