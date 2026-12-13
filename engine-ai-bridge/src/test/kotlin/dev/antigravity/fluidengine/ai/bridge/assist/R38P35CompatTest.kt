package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.io.File
import java.lang.reflect.Modifier
import java.nio.file.Files
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-35 · **La compatibilita' binaria e sul filo nei due versi (BREAKING: no):**
 * - un cliente della R37 (o del gruppo 3 senza `assist_images`/`assist_web`) con un PampAI P-35 non vede nulla di nuovo;
 * - un cliente nuovo con `images.accept`/`web.accept` verso un PampAI di prima omette quei campi e risponde in testo,
 *   senza mai `needs_update` solo per `accept` (P-35 § 1, nota 2 della tastiera);
 * - tutte le firme JVM (costruttori, `copy`, `componentN` e campi) di prima restano intatte a riflessione.
 */
class R38P35CompatTest {

  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p35compat").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun caps(o: JsonObject) = (o["capabilities"] as JsonArray).map { it.jsonPrimitive.content }.toSet()

  @Test fun `cliente vecchio con ospite nuovo non vede assist_images ne' assist_web`() = runTest {
    val registry = AiAssistResultRegistry("${P32.PampAI}.ai.result", File(dir, "r"), uidOf = { 10_200 })
    val host = AiAssistHost(
      ScriptedExecutor { _, sink -> sink.text("ok") }.contracted(),
      InMemoryAiAssistConsentStore().apply { setAppConsent(P32.Keyboard, AiAssistConsentState.Allowed) },
      AiAssistPolicy(),
      scope = this,
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      results = registry,
      parts = listOf(AiAssistImagesHost(codec = TestImageCodec, scope = this), AiAssistWebHost()),
    )
    val r37 = buildJsonObject {
      put("versions", buildJsonArray { add(JsonPrimitive(5)); add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
      put("capabilities", buildJsonArray {
        listOf("assist", "assist_stream", "assist_files", "assist_history", "assist_dictate", "assist_untrusted", "assist_import").forEach { add(JsonPrimitive(it)) }
      })
    }
    val resp = host.negotiate(r37)
    assertFalse(AiAssistProtocol.CAP_IMAGES in caps(resp))
    assertFalse(AiAssistProtocol.CAP_WEB in caps(resp))
    assertNull(resp["images"])
    assertNull(resp["web"])

    // Un cliente vecchio che legge assist_scope ignora i blocchi nuovi
    val scope = host.scope(P32.caller(P32.Keyboard), AiAssistProtocol.scopeRequest(5))
    val oldAgreement = AiAssistProtocol.agreement(resp, emptyList())
    val status = AiAssistProtocol.statusOf(scope, P32.PampAI, oldAgreement, emptyList())
    assertNull(status.images)
    assertNull(status.web)
    assertTrue(status.blocks.isEmpty())
  }

  @Test fun `cliente nuovo con accept verso ospite di prima risponde in testo senza needs_update`() = runTest {
    val executor = ScriptedExecutor { _, sink -> sink.text("Risposta solo testo.") }
    // Ospite senza AiAssistImagesHost ne' AiAssistWebHost (come R37 / gruppo 3)
    val oldHost = AiAssistHost(
      executor.contracted(),
      InMemoryAiAssistConsentStore().apply { setAppConsent(P32.Keyboard, AiAssistConsentState.Allowed) },
      AiAssistPolicy(),
      scope = this,
      io = StandardTestDispatcher(testScheduler),
      texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
    )
    val seenWire = ArrayList<JsonObject>()
    val connector = AiAssistConnector {
      object : AiAssistConnection {
        override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
          if (method == AiAssistProtocol.METHOD_ASK) seenWire += json
          val listener = onBatch?.let { cb -> AiAssistListener { b -> cb(b); true } }
          val resp = when (method) {
            AiAssistProtocol.METHOD_NEGOTIATE -> oldHost.negotiate(json, false, P32.Keyboard)
            AiAssistProtocol.METHOD_SCOPE -> oldHost.scope(P32.caller(P32.Keyboard), json)
            AiAssistProtocol.METHOD_ASK -> oldHost.ask(P32.caller(P32.Keyboard), json, listener).response
            AiAssistProtocol.METHOD_POLL -> oldHost.poll(P32.caller(P32.Keyboard), json)
            else -> AiAssistHostProvider.dispatchExtension(method, oldHost, P32.caller(P32.Keyboard), json, listener).response
          }
          return AiAssistReply.Ok(resp)
        }
        override fun close() {}
      }
    }
    val client = AiAssistClient(
      AiAssistClientConfig(requireHistory = true),
      { AiAssistClient.Located.Found(P32.pampai) },
      connector,
      StandardTestDispatcher(testScheduler),
    )
    val p = client.run(
      AiAssistRequest(
        AiAssistTask.answer("ciao"),
        history = AiAssistRequest.HistoryNone,
        images = AiAssistImageOptions(accept = true),
        web = AiAssistWebOptions(accept = true),
      ),
    )
    assertTrue("risponde in testo senza needs_update", p.done)
    assertEquals("Risposta solo testo.", p.text)
    assertNull("images non mandato sul filo a ospite vecchio", seenWire.single()["images"])
    assertNull("web non mandato sul filo a ospite vecchio", seenWire.single()["web"])

    // Invece fetchImage contro un ospite vecchio da' needs_update con needs = [images]
    val fetch = client.fetchImage("res12345678901234", "i1") as AiAssistImageFetchResult.Failed
    assertEquals(AiAssistError.NeedsUpdate, fetch.error.code)
    assertEquals(setOf(AiAssistError.NeedsImages), fetch.error.needs)
  }

  // ── riflessione: tutte le firme JVM di prima restano ──────────────────────────────────────────────────────

  private fun assertCtor(cls: Class<*>, vararg params: Class<*>) {
    val found = cls.declaredConstructors.any { it.parameterTypes.toList() == params.toList() }
    assertTrue("${cls.simpleName}(${params.map { it.simpleName }}) mancante", found)
  }

  private fun assertCopy(cls: Class<*>, vararg params: Class<*>) {
    val found = cls.declaredMethods.any { it.name == "copy" && it.parameterTypes.toList() == params.toList() }
    assertTrue("${cls.simpleName}.copy(${params.map { it.simpleName }}) mancante", found)
  }

  @Test fun `le firme JVM precedenti restano intatte nel bytecode`() {
    val bool = Boolean::class.javaPrimitiveType!!
    val int = Int::class.javaPrimitiveType!!
    val long = Long::class.javaPrimitiveType!!
    val str = String::class.java

    // AiAssistHost, AiAssistLimits, AiAssistStatus, AiAssistError: stessi campi e costruttori della R37 / P-32
    assertTrue(AiAssistHost::class.java.constructors.any { it.parameterCount == 14 })
    assertTrue(AiAssistHost::class.java.constructors.any { it.parameterCount == 16 })
    assertEquals(19, AiAssistLimits::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })
    assertEquals(15, AiAssistStatus::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })
    assertEquals(6, AiAssistError::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })

    // AiAssistToolRules: costruttore 4-arg (R37)
    assertCtor(AiAssistToolRules::class.java, bool, str, AiAssistCaller::class.java, FluidUntrusted::class.java)

    // AiAssistRequest: costruttore e copy 11-arg (R37) + component1..11
    val reqParams = arrayOf(
      AiAssistTask::class.java, AiAssistPage::class.java, str, str, long,
      AiAssistChat::class.java, AiAssistFile::class.java, str, AiAssistField::class.java, str, bool,
    )
    assertCtor(AiAssistRequest::class.java, *reqParams)
    assertCopy(AiAssistRequest::class.java, *reqParams)
    assertEquals(bool, AiAssistRequest::class.java.getMethod("component11").returnType)

    // AiAssistProgress: costruttore e copy 13-arg (R37) + component1..13
    val progParams = arrayOf(
      str, AiAssistStatusLine::class.java, List::class.java, bool, AiAssistError::class.java,
      List::class.java, java.lang.Long::class.java, str, java.lang.Long::class.java,
      AiAssistFileUse::class.java, str, Set::class.java, bool,
    )
    assertCtor(AiAssistProgress::class.java, *progParams)
    assertCopy(AiAssistProgress::class.java, *progParams)
    assertEquals(bool, AiAssistProgress::class.java.getMethod("component13").returnType)

    // AiAssistCall: costruttore 12-arg (R37)
    assertCtor(
      AiAssistCall::class.java,
      str, AiAssistCaller::class.java, AiAssistTask::class.java, AiAssistPage::class.java, str, str, long,
      AiAssistChatTurn::class.java, str, AiAssistPrompt::class.java, str, bool,
    )

    // AiAssistChatRecord: costruttore e copy 14-arg (R37) + component1..14
    val chatRecParams = arrayOf(
      str, str, bool, long, AiAssistChatFile::class.java, java.lang.Long::class.java, int,
      java.lang.Long::class.java, AiAssistChatLast::class.java, java.lang.Integer::class.java,
      str, str, bool, bool,
    )
    assertCtor(AiAssistChatRecord::class.java, *chatRecParams)
    assertCopy(AiAssistChatRecord::class.java, *chatRecParams)
    assertEquals(bool, AiAssistChatRecord::class.java.getMethod("component14").returnType)

    // AiAssistChatTurn: costruttore 6-arg (R37)
    assertCtor(AiAssistChatTurn::class.java, str, bool, AiAssistChatFile::class.java, java.lang.Integer::class.java, str, str)

    // AiAssistImageEditCapabilities: costruttore e copy 11-arg (P-32) + component1..11
    val capParams = arrayOf(
      bool, str, str, str, str, str, bool, int, int, List::class.java, java.lang.Integer::class.java,
    )
    assertCtor(AiAssistImageEditCapabilities::class.java, *capParams)
    assertCopy(AiAssistImageEditCapabilities::class.java, *capParams)
    assertEquals(java.lang.Integer::class.java, AiAssistImageEditCapabilities::class.java.getMethod("component11").returnType)

    // AiAssistImageEditResult: costruttore e copy 10-arg (P-32) + component1..10
    val editResParams = arrayOf(
      AiAssistResultRef::class.java, int, int, str, str, str, str, bool, str, bool,
    )
    assertCtor(AiAssistImageEditResult::class.java, *editResParams)
    assertCopy(AiAssistImageEditResult::class.java, *editResParams)
    assertEquals(bool, AiAssistImageEditResult::class.java.getMethod("component10").returnType)

    // AiAssistImageEditLimits: costruttore e copy 18-arg (P-32) + component1..18
    val limParams = arrayOf(
      long, long, int, long, long, long, int, int, int, long, int, int, long, long, long, long, long, long,
    )
    assertCtor(AiAssistImageEditLimits::class.java, *limParams)
    assertCopy(AiAssistImageEditLimits::class.java, *limParams)
    assertEquals(long, AiAssistImageEditLimits::class.java.getMethod("component18").returnType)

    // AiAssistImageEditHost: costruttore 12-arg (P-32)
    assertCtor(
      AiAssistImageEditHost::class.java,
      AiAssistImageEditor::class.java, AiAssistFileReader::class.java, AiAssistImageTemps::class.java,
      AiAssistImageEditReceipts::class.java, AiAssistImageEditWork::class.java, AiAssistImageCodec::class.java,
      AiAssistImageEditLimits::class.java, CoroutineScope::class.java, Function0::class.java, Function0::class.java,
      CoroutineDispatcher::class.java, Function1::class.java,
    )

    // AiAssistClient: firme esistenti ask(AiAssistRequest) e start(AiAssistRequest, Continuation)
    assertNotNull(AiAssistClient::class.java.getMethod("ask", AiAssistRequest::class.java))
    assertNotNull(AiAssistClient::class.java.getMethod("start", AiAssistRequest::class.java, kotlin.coroutines.Continuation::class.java))

    // Un vecchio AiAssistSink senza i metodi nuovi compila e funziona senza errori
    val legacySink = object : AiAssistSink {
      @Deprecated("") override fun status(line: String, app: String?) {}
      override fun text(delta: String) {}
      override fun receipt(receipt: AiAssistReceipt) {}
    }
    legacySink.markTouched()
    assertFalse(legacySink.touched)
    legacySink.images(AiAssistImageBatch("r", emptyList()))
    legacySink.editStarted(AiAssistImageEditStarted("r", "i1", AiAssistImageEdit.newOpId(), "ok"))

    // Costanti e firme nuove presenti
    val imagesClient = Class.forName("dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImagesClientKt")
    assertTrue(imagesClient.methods.map { it.name }.containsAll(setOf("fetchImage", "imageEditStatusFor")))
    val imagesModel = Class.forName("dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImagesKt")
    assertTrue(imagesModel.methods.any { it.name == "getImages" && it.parameterTypes.single() == AiAssistStatus::class.java })
    assertTrue(imagesModel.methods.any { it.name == "getWeb" && it.parameterTypes.single() == AiAssistStatus::class.java })
    assertEquals(AiAssistImageEdit.ActionOpen, AiAssistImageEdit.actionFor(AiAssistError(AiAssistError.PriceUnknownWithCap)))
    assertEquals(setOf(AiAssistError.ImageFetchFailed), AiAssistError.ImagesCodes)
    // AiAssistStatusStep import kept alive
    assertNotNull(AiStatusStep::class.java)
  }

  @Test fun `AiAssistImagesHost richiede il registro dei risultati`() = runTest {
    try {
      AiAssistHost(
        ScriptedExecutor { _, _ -> },
        InMemoryAiAssistConsentStore(),
        AiAssistPolicy(),
        scope = this,
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
        results = null,
        parts = listOf(AiAssistImagesHost()),
      )
      error("serve il registro dei risultati")
    } catch (e: IllegalArgumentException) {
      assertTrue(e.message!!.contains("P-31a"))
    }
  }
}
