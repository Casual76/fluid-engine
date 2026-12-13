package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.File
import java.lang.reflect.Modifier
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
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
 * R38 · P-32 · **La compatibilita' nei due versi** (BREAKING: no): un cliente di prima (R37, o del gruppo 2 della R38 che
 * conosce solo `assist_transcribe` e `assist_correct`) con un PampAI che ha la modifica delle foto non vede niente di nuovo;
 * un cliente nuovo con un PampAI di prima non crea indirizzi (in [R38P32ImageEditTest], prova 1–4). E, a riflessione, le firme
 * pubbliche di prima restano e le nuove ci sono (nessun controllo automatico della compatibilita' binaria: la regola e' a mano).
 */
class R38P32CompatTest {
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p32compat").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun caps(o: kotlinx.serialization.json.JsonObject) = (o["capabilities"] as JsonArray).map { it.jsonPrimitive.content }.toSet()

  @Test fun `un cliente della R37 e uno del gruppo 2 non vedono la capacita' nuova`() = runTest {
    val kit = P32Kit(this, dir)
    val r37 = buildJsonObject {
      put("versions", buildJsonArray { add(JsonPrimitive(5)); add(JsonPrimitive(4)); add(JsonPrimitive(3)) })
      put("capabilities", buildJsonArray {
        listOf("assist", "assist_stream", "assist_files", "assist_history", "assist_dictate", "assist_untrusted", "assist_import").forEach { add(JsonPrimitive(it)) }
      })
    }
    val old = kit.host.negotiate(r37)
    assertFalse(AiAssistProtocol.CAP_IMAGE_EDIT in caps(old))
    assertNull(old["imageEdit"])
    // Il cliente del gruppo 2 (trascrizione e correzione): nemmeno lui.
    val g2 = kit.host.negotiate(AiAssistProtocol.negotiationRequest(listOf(AiAssistFeatures.Transcribe, AiAssistFeatures.Correct)))
    assertFalse(AiAssistProtocol.CAP_IMAGE_EDIT in caps(g2))
    assertNull(g2["imageEdit"])
    // Il blocco in assist_scope c'e' (col 5), ma un cliente che non conosce la capacita' lo ignora.
    val scope = kit.host.scope(P32.caller(P32.Gallery), AiAssistProtocol.scopeRequest(5))
    assertNotNull(scope["imageEdit"])
    val g2Agreement = AiAssistProtocol.agreement(g2, listOf(AiAssistFeatures.Transcribe, AiAssistFeatures.Correct))
    val status = AiAssistProtocol.statusOf(scope, "dev.pampa.pampai", g2Agreement)
    assertNull(status.imageEdit)
    assertTrue(status.blocks.isEmpty())
  }

  @Test fun `un ospite senza registro dei risultati non puo' avere il pezzo`() = runTest {
    try {
      AiAssistHost(
        ScriptedExecutor { _, _ -> }, P32.consents(), AiAssistPolicy(), scope = this,
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = null,
        parts = listOf(AiAssistImageEditHost(FakeAiAssistImageEditor(), P32Kit(this, dir).reader, DirectoryAiAssistImageTemps(File(dir, "t")))),
      )
      error("serve il registro dei risultati")
    } catch (e: IllegalArgumentException) {
      assertTrue(e.message!!.contains("P-31a"))
    }
  }

  // ── le firme, a riflessione ─────────────────────────────────────────────────────────────────────────────────

  private fun has(c: Class<*>, name: String, vararg params: Class<*>) = c.getMethod(name, *params)

  @Test fun `le firme di prima restano`() {
    // AiAssistHost: le firme della R37 (nascosta) e del gruppo 2 della R38.
    val host = AiAssistHost::class.java
    assertTrue(host.constructors.any { it.parameterCount == 14 })
    assertTrue(host.constructors.any { it.parameterCount == 16 })
    // AiAssistLimits non cambia: i numeri della modifica stanno in AiAssistImageEditLimits.
    assertEquals(19, AiAssistLimits::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })
    // AiAssistStatus: la firma della R37 e quella coi blocchi; nessun campo nuovo (il blocco si legge con un'estensione).
    assertEquals(15, AiAssistStatus::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })
    assertTrue(AiAssistStatus::class.java.constructors.any { it.parameterCount == 14 })
    // AiAssistError: i campi di sempre.
    assertEquals(6, AiAssistError::class.java.declaredFields.count { !Modifier.isStatic(it.modifiers) })
    // L'ingresso del tasto, i consensi, la dettatura: come prima.
    has(AiAssistEntry.Companion::class.java, "of", AiAssistStatus::class.java, String::class.java)
    has(AiAssistEntry.Companion::class.java, "forDictation", AiAssistStatus::class.java, String::class.java, Boolean::class.javaPrimitiveType!!)
    has(AiAssistClient::class.java, "consentIntent", Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
    has(AiAssistClient::class.java, "consentIntent", Set::class.java)
    has(AiAssistPolicy::class.java, "allows", String::class.java, String::class.java)
    // Il registro del consenso: needConsent e setNeedConsent hanno l'implementazione di serie (fail-closed, mai lanciare).
    has(AiAssistConsentStore::class.java, "needConsent", String::class.java, String::class.java)
    assertEquals(AiAssistConsentState.Denied, object : AiAssistConsentStore {
      override fun appConsent(packageName: String) = AiAssistConsentState.Allowed
      override fun setAppConsent(packageName: String, consent: AiAssistConsentState) {}
      override fun pageConsent(packageName: String) = AiAssistConsentState.Allowed
      override fun setPageConsent(packageName: String, consent: AiAssistConsentState) {}
      override fun forget(packageName: String) {}
      override fun known(): Set<String> = emptySet()
    }.needConsent("x", AiAssistError.NeedsImageEdit))
  }

  @Test fun `le firme nuove ci sono`() {
    val client = Class.forName("dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditClientKt")
    val names = client.methods.map { it.name }.toSet()
    assertTrue(names.containsAll(setOf("editImage", "observeImageEdit", "imageEditStatus", "cancelImageEdit", "releaseImageEdit")))
    val model = Class.forName("dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImageEditKt")
    assertTrue(model.methods.any { it.name == "getImageEdit" && it.parameterTypes.single() == AiAssistStatus::class.java })
    assertTrue(model.methods.any { it.name == "forImageEdit" })
    has(AiAssistImageEditHost::class.java, "runWork", String::class.java, String::class.java, kotlin.coroutines.Continuation::class.java)
    assertEquals(setOf("Success", "Failure"), AiAssistImageEditWorkResult.values().map { it.name }.toSet())
    assertEquals("assist_image_edit", AiAssistProtocol.CAP_IMAGE_EDIT)
    assertEquals(
      setOf("image_edit", "image_edit_status", "image_edit_cancel", "image_edit_release"),
      setOf(AiAssistImageEdit.MethodEdit, AiAssistImageEdit.MethodStatus, AiAssistImageEdit.MethodCancel, AiAssistImageEdit.MethodRelease),
    )
    assertEquals(setOf("image_no_model", "image_free_only", "image_refused", "image_no_result"), AiAssistError.ImageEditCodes)
  }
}
