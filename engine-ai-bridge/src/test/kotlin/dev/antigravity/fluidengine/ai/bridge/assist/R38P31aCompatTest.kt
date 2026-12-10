package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-31a · Il protocollo resta il 5, e ogni aggiunta e' una capacita' negoziata con la sua versione. Le quattro
 * combinazioni: ospite di prima e cliente nuovo, ospite nuovo e cliente di prima, tutti e due nuovi, e un blocco di una
 * versione che il cliente non conosce. `result_release` esiste solo con una capacita' che porta risultati (R-13): un
 * PampAI senza non lo riceve mai (prova 11).
 */
class R38P31aCompatTest {

  private val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  /** Una capacita' di prova che porta risultati, come faranno `assist_image_edit`, `assist_images` e `assist_transcribe`. */
  private val testFeature = AiAssistFeature(capability = "assist_prova", block = "prova", version = 1, knownVersions = setOf(1), needs = "prova", results = true)

  /** Il pezzo dell'ospite che la offre (un pacchetto dopo: l'ospite delle modifiche, della trascrizione, …). */
  private class TestPart(override val feature: AiAssistFeature) : AiAssistHostPart()

  /** La negoziazione di un cliente della R37 (c88891c6): `[5, 4, 3]` e le sue sette capacita'. */
  private val r37Request: JsonObject = buildJsonObject {
    put("versions", buildJsonArray { add(JsonPrimitive(5)); add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
    put("capabilities", buildJsonArray {
      listOf("assist", "assist_stream", "assist_files", "assist_history", "assist_dictate", "assist_untrusted", "assist_import").forEach { add(JsonPrimitive(it)) }
    })
  }

  private fun JsonObject.caps(): Set<String> = (this["capabilities"] as JsonArray).map { it.jsonPrimitive.content }.toSet()

  private fun TestScope.newHost(parts: List<AiAssistHostPart> = emptyList(), results: AiAssistResultRegistry? = null): AiAssistHost {
    return AiAssistHost(
      ScriptedExecutor { _, _ -> }, allowedConsents(), Apps.policy, scope = this, io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = parts,
    )
  }

  private fun registry(dir: File = Files.createTempDirectory("r38compat").toFile()) =
    AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, uidOf = { 10_500 })

  // ── ospite nuovo, cliente di prima ───────────────────────────────────────────────────────────────────────────

  @Test fun `un cliente della R37 riceve da un ospite nuovo la stessa negoziazione di prima`() = runTest {
    val host = newHost(parts = listOf(TestPart(testFeature)), results = registry())
    val response = host.negotiate(r37Request, supportsImport = true)
    assertEquals(setOf("protocol", "capabilities", "import"), response.keys)
    assertEquals(5, response["protocol"]!!.jsonPrimitive.content.toInt())
    // L'esecutore di prova non applica il contratto delle domande non fidate: niente `assist_untrusted`, come nella R37.
    assertEquals(setOf("assist", "assist_stream", "assist_history", "assist_import"), response.caps())
    // Il blocco della capacita' nuova non c'e': il cliente di prima non l'ha chiesta.
    assertNull(response["prova"])
    // La risposta registrata della R37 per questo ospite (5, importazioni), byte per byte: il pezzo nuovo non si vede.
    assertEquals(
      """{"protocol":5,"capabilities":["assist","assist_stream","assist_import","assist_history"],"import":{"version":1}}""",
      host.negotiate(R38P31aRecordedR37Test.R37ClientRequest, supportsImport = true).toString(),
    )
    // La stessa risposta della forma di prima di `negotiate`, quella della R37.
    assertEquals(
      AiAssistProtocol.negotiate(r37Request, files = false, history = true, dictation = false, untrusted = false, imports = true),
      response,
    )
  }

  @Test fun `un cliente della R37 non manda mai result_release, e i metodi di prima restano`() = runTest {
    val host = newHost(parts = listOf(TestPart(testFeature)), results = registry())
    // Le domande del 3 di un cliente di prima passano come sempre.
    val scope = host.scope(Apps.school, AiAssistProtocol.scopeRequest(5))
    assertNull(AiAssistProtocol.errorOf(scope))
    assertNull(scope["prova"])
  }

  // ── ospite di prima, cliente nuovo ───────────────────────────────────────────────────────────────────────────

  @Test fun `un cliente nuovo con un ospite della R37 non concorda niente di nuovo e non manda result_release`() = runTest {
    // L'ospite di prima: la forma di `negotiate` della R37, che non conosce le capacita' nuove.
    val oldHost: (JsonObject?) -> JsonObject = { AiAssistProtocol.negotiate(it, files = true, history = true, dictation = true, untrusted = true, imports = false) }
    val connector = DirectConnector(null, Apps.school, negotiateWith = oldHost)
    val client = AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, connector, StandardTestDispatcher(testScheduler), features = listOf(testFeature))
    // La richiesta nuova chiede anche la capacita' di prova...
    assertTrue("assist_prova" in AiAssistProtocol.negotiationRequest(listOf(testFeature)).caps())
    // ...ma l'ospite di prima non la offre: niente result_release.
    assertFalse(client.releaseResults(listOf("AAAAAAAAAAAAAAAAAAAAAA")))
    assertFalse(AiAssistProtocol.METHOD_RESULT_RELEASE in connector.methods)
    // L'accordo non ha la capacita' nuova, e il resto e' quello di sempre.
    val agreement = AiAssistProtocol.agreement(oldHost(AiAssistProtocol.negotiationRequest(listOf(testFeature))), listOf(testFeature))!!
    assertFalse(agreement.has(testFeature))
    assertFalse(agreement.results)
    assertTrue(agreement.dictate)
    assertTrue(agreement.files)
  }

  // ── tutti e due nuovi ────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `cliente e ospite nuovi concordano la capacita' col suo blocco, e result_release passa`() = runTest {
    val reg = registry()
    val host = newHost(parts = listOf(TestPart(testFeature)), results = reg)
    val response = host.negotiate(AiAssistProtocol.negotiationRequest(listOf(testFeature)), supportsImport = false)
    assertTrue("assist_prova" in response.caps())
    assertEquals(1, (response["prova"] as JsonObject)["version"]!!.jsonPrimitive.content.toInt())
    val agreement = AiAssistProtocol.agreement(response, listOf(testFeature))!!
    assertTrue(agreement.has(testFeature))
    assertTrue(agreement.results)

    val f = reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val result = reg.publish(Apps.School, AiAssistResult.KindEdit, "image/png", f)
    val connector = ReleaseConnector(host, Apps.school)
    val client = AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, connector, StandardTestDispatcher(testScheduler), features = listOf(testFeature))
    assertTrue(client.releaseResults(listOf(result.id)))
    assertTrue(AiAssistProtocol.METHOD_RESULT_RELEASE in connector.methods)
    assertNull(reg.get(Apps.School, result.id))
    // Due volte: nessun errore.
    assertTrue(client.releaseResults(listOf(result.id)))
  }

  @Test fun `un blocco di una versione che il cliente non conosce vale come capacita' assente`() = runTest {
    val v2 = testFeature.copy(version = 2, knownVersions = setOf(1, 2))
    val host = newHost(parts = listOf(TestPart(v2)), results = registry())
    val response = host.negotiate(AiAssistProtocol.negotiationRequest(listOf(testFeature)), supportsImport = false)
    assertEquals(2, (response["prova"] as JsonObject)["version"]!!.jsonPrimitive.content.toInt())
    val agreement = AiAssistProtocol.agreement(response, listOf(testFeature))!!
    assertFalse(agreement.has(testFeature))
    assertFalse(agreement.results)
  }

  @Test fun `la capacita' nuova vive solo nel 5 con assist_history`() = runTest {
    val host = newHost(parts = listOf(TestPart(testFeature)), results = registry())
    val v4 = buildJsonObject {
      put("versions", buildJsonArray { add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
      put("capabilities", buildJsonArray { (AiAssistProtocol.CAPABILITIES_FILES + "assist_prova").forEach { add(JsonPrimitive(it)) } })
    }
    val response = host.negotiate(v4, supportsImport = false)
    assertFalse("assist_prova" in response.caps())
    assertNull(response["prova"])
  }

  // ── result_release sull'ospite ──────────────────────────────────────────────────────────────────────────────

  @Test fun `result_release - solo dopo il cancello, solo i propri risultati, e sconosciuto senza la capacita'`() = runTest {
    val reg = registry()
    val host = newHost(parts = listOf(TestPart(testFeature)), results = reg)
    val f = reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val mine = reg.publish(Apps.School, AiAssistResult.KindEdit, "image/png", f)
    val request = AiAssistResultProtocol.releaseRequest(listOf(mine.id))
    // Un'app fuori tabella: not_authorized. Un'altra app: niente rilasciato.
    assertEquals(AiAssistError.NotAuthorized, host.releaseResults(Apps.stranger, request).errorCode())
    assertEquals(0, host.releaseResults(Apps.weather, request)["released"]!!.jsonPrimitive.content.toInt())
    assertNotNull(reg.get(Apps.School, mine.id))
    assertEquals(1, host.releaseResults(Apps.school, request)["released"]!!.jsonPrimitive.content.toInt())
    assertEquals(0, host.releaseResults(Apps.school, request)["released"]!!.jsonPrimitive.content.toInt())
    // Una richiesta storta non fa danni.
    assertEquals(0, host.releaseResults(Apps.school, buildJsonObject { put("ids", "non-un-elenco") })["released"]!!.jsonPrimitive.content.toInt())

    // Un ospite senza una capacita' che porta risultati risponde come un ospite di prima: metodo sconosciuto.
    val plain = newHost(results = registry())
    assertEquals(BridgeProtocol.errorResponse("metodo sconosciuto: result_release"), plain.releaseResults(Apps.school, request))
    // E lo smistamento del provider fa lo stesso (la tabella dei metodi dei pezzi).
    assertEquals(BridgeProtocol.errorResponse("metodo sconosciuto: result_release"), AiAssistHostProvider.dispatchExtension(AiAssistProtocol.METHOD_RESULT_RELEASE, plain, Apps.school, request, null).response)
    assertEquals(1, AiAssistHostProvider.dispatchExtension(AiAssistProtocol.METHOD_RESULT_RELEASE, host, Apps.school, AiAssistResultProtocol.releaseRequest(listOf(reg.publish(Apps.School, AiAssistResult.KindEdit, "image/png", reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(3)) }).id)), null).response["released"]!!.jsonPrimitive.content.toInt())
    assertEquals(BridgeProtocol.errorResponse("metodo sconosciuto: niente"), AiAssistHostProvider.dispatchExtension("niente", host, Apps.school, null, null).response)
  }

  @Test fun `il no all'app e la revoca di un bisogno tolgono i risultati dell'app`() = runTest {
    val reg = registry()
    val host = newHost(parts = listOf(TestPart(testFeature)), results = reg)
    fun put(kind: String) = reg.publish(Apps.School, kind, "image/png", reg.newFile(kind).apply { writeBytes(ByteArray(5)) })
    val edit = put(AiAssistResult.KindEdit)
    val transcript = put(AiAssistResult.KindTranscript)
    host.setNeedConsent(Apps.School, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertNull(reg.get(Apps.School, edit.id))
    assertNotNull(reg.get(Apps.School, transcript.id))
    host.setAppConsent(Apps.School, AiAssistConsentState.Denied)
    assertNull(reg.get(Apps.School, transcript.id))
  }

  // ── le firme di prima ────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `il costruttore della R37 di AiAssistHost resta nel bytecode`() {
    val r37 = listOf(
      AiAssistExecutor::class.java, AiAssistConsentStore::class.java, AiAssistPolicy::class.java, AiAssistLimits::class.java,
      Function0::class.java, kotlinx.coroutines.CoroutineScope::class.java, Function0::class.java, AiAssistHistory::class.java,
      Function0::class.java, AiAssistFileHost::class.java, Function1::class.java, kotlinx.coroutines.CoroutineDispatcher::class.java,
      AiAssistTextChats::class.java, AiAssistDictationHost::class.java,
    )
    val ctors = AiAssistHost::class.java.constructors.map { it.parameterTypes.toList() }
    assertTrue("il costruttore della R37: $ctors", r37 in ctors)
    assertTrue("con i valori di serie", AiAssistHost::class.java.declaredConstructors.any { c ->
      c.parameterTypes.toList().let { it.size == r37.size + 2 && it.take(r37.size) == r37 && it[r37.size] == Int::class.javaPrimitiveType }
    })
  }

  @Test fun `gli errori nuovi hanno le loro parole e un cliente di prima li legge come failed`() {
    // La lettura della R37, con la sua tabella dei codici registrata e controllata anche sulla R37: R38P31aRecordedR37Test.
    listOf(AiAssistError.ResultGone, AiAssistError.NoSpace, AiAssistError.QueueFull).forEach { assertEquals("failed", R38P31aRecordedR37Test.r37ErrorCode(it)) }
    listOf(AiAssistError.ResultGone, AiAssistError.NoSpace, AiAssistError.QueueFull).forEach { code ->
      assertTrue(code in AiAssistError.Codes)
      val it = AiAssistError(code).message("it")
      val en = AiAssistError(code).message("en")
      assertFalse(it, it == AiAssistError(AiAssistError.Failed).message("it"))
      assertFalse(en, en == AiAssistError(AiAssistError.Failed).message("en"))
    }
    assertEquals("Il risultato non c'è più in PampAI: chiedilo di nuovo", AiAssistError(AiAssistError.ResultGone).message("it"))
    assertEquals("Libera 300 MB e riprova", AiAssistError(AiAssistError.NoSpace, maxBytes = 300L * 1024 * 1024).message("it"))
    assertFalse(AiAssistError(AiAssistError.ResultGone).retryable)
    assertFalse(AiAssistError(AiAssistError.NoSpace).retryable)
    assertTrue(AiAssistError(AiAssistError.QueueFull).retryable)
    // I bisogni nuovi passano sul filo in consent_required e needs_update.
    val wire = AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp, AiAssistError.NeedsTranscribe)))
    assertEquals(setOf(AiAssistError.NeedsApp, AiAssistError.NeedsTranscribe), AiAssistProtocol.errorOf(wire)!!.needs)
    assertEquals("Per trascrivere con Aria serve il tuo sì", AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsTranscribe)).message("it"))
    assertEquals("Per modificare le foto con Aria, PampAI va aggiornata", AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit)).message("it"))
  }
}

/** Un collegamento che porta anche `result_release` all'ospite, dopo il cancello (il pacchetto e' quello del sistema). */
private class ReleaseConnector(private val host: AiAssistHost, private val caller: AiAssistCaller) : AiAssistConnector {
  val methods = ArrayList<String>()

  override fun open(host: AiAssistHostInfo): AiAssistConnection = object : AiAssistConnection {
    override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
      methods += method
      val h = this@ReleaseConnector.host
      val response = when (method) {
        AiAssistProtocol.METHOD_NEGOTIATE -> h.negotiate(json, supportsImport = false)
        else -> AiAssistHostProvider.dispatchExtension(method, h, caller, json, null).response
      }
      return AiAssistReply.Ok(response)
    }

    override fun close() {}
  }
}
