@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P110ImageEditTest {
  @get:Rule val dir = TemporaryFolder()
  private val photo = P32.png(32, 24)
  private val withMask = imageRequest(photo, 32, 24, mask = P32.mask(32, 24) { x, _ -> x < 12 })

  @Test fun mascheraPresenteMaNonValidaRifiutataPrimaDiAprireLaFoto() = runTest {
    val k = P32Kit(this, dir.root)
    val side = k.sides.getValue(P32.Gallery)
    val handle = side.offer(withMask.image.source, P32.PampAI, P32.pampai.uid)
    val json = AiAssistImageEditWire.request(withMask, handle.uri, handle.uri)
    val edit = json.getValue("imageEdit").jsonObject
    val mask = edit.getValue("mask").jsonObject
    val bad = listOf(JsonNull, JsonPrimitive(false), JsonArray(emptyList()), JsonPrimitive("png"),
      JsonObject(mask - "mime"), JsonObject(mask - "size"), JsonObject(mask - "uri"),
      JsonObject(mask - "width"), JsonObject(mask - "height"), JsonObject(mask + ("width" to JsonPrimitive(1.5))),
      JsonObject(mask + ("size" to JsonPrimitive(-1))), JsonObject(mask + ("size" to JsonPrimitive(1.5))),
      JsonObject(mask + ("uri" to JsonPrimitive("content://"))))
    for (invalid in bad) {
      val request = JsonObject(json + ("imageEdit" to JsonObject(edit + ("mask" to invalid))))
      val reply = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, k.host, P32.caller(P32.Gallery), request, null)
      val error = AiAssistProtocol.errorOf(reply.response)
      assertEquals(AiAssistImageEdit.ReasonMask, error?.reason)
      assertEquals(AiAssistError.FileUnsupported, error?.code)
    }
    runCurrent()
    assertTrue(k.opened.isEmpty())
    assertTrue(k.receipts.all().isEmpty())
    assertTrue(k.editor.calls.isEmpty())
    handle.close()
  }

  @Test fun seMancaIndirizzoDellaMascheraIlClienteNonCreaLaRichiesta() {
    for (uri in listOf(null, "", "   ", "file:/foto")) {
      val e = runCatching { AiAssistImageEditWire.request(withMask, "content://foto/a", uri) }.exceptionOrNull()
      assertEquals(AiAssistImageEdit.ReasonMask, (e as? AiAssistException)?.error?.reason)
    }
  }

  @Test fun unaMascheraValidaDallaTastieraVieneRifiutata() = runTest {
    val k = P32Kit(this, dir.root)
    val c = k.client(P32.Keyboard)
    val reply = c.editImage(withMask)
    runCurrent()
    assertEquals(AiAssistImageEdit.ReasonMask, (reply as? AiAssistImageEditStart.Refused)?.error?.reason)
    assertTrue(k.opened.isEmpty())
    assertTrue(k.editor.calls.isEmpty())
    assertFalse(c.check().imageEdit!!.maskAccepted)
  }

  @Test fun origineOmessaSullaTastieraChiedeIlSiQuellaEsplicitaPassa() = runTest {
    val k = P32Kit(this, dir.root)
    val c = k.client(P32.Keyboard)
    val r = AiAssistImageEditRequest("colora", imageRequest(photo, 32, 24).image)
    assertEquals(AiAssistOrigin.Foreground, r.origin)
    c.editImage(r)
    runCurrent()
    assertEquals(listOf(true), k.editor.confirmations.map { it.background })
    c.editImage(imageRequest(photo, 32, 24, origin = AiAssistOrigin.Foreground))
    runCurrent()
    assertEquals(1, k.editor.confirmations.size)
    assertEquals(2, k.editor.calls.size)
  }

  @Test fun richiestaR38ConMascheraLettaDaOspiteNuovo() = runTest {
    val k = P32Kit(this, dir.root)
    val side = k.sides.getValue(P32.Gallery)
    fun oldFile(input: AiAssistImageEditInput) = buildJsonObject {
      put("uri", side.offer(input.source, P32.PampAI, P32.pampai.uid).uri)
      put("mime", "image/png"); put("size", input.size); put("width", 32); put("height", 24)
    }
    val legacy = buildJsonObject {
      put("protocol", 5); put("history", "none"); put("lang", "it"); put("opId", withMask.opId)
      put("origin", "foreground"); put("untrusted", false)
      put("imageEdit", buildJsonObject {
        put("instruction", "colora")
        put("image", oldFile(withMask.image))
        put("mask", JsonObject(oldFile(withMask.mask!!) + ("origin" to JsonPrimitive("brush"))))
        put("output", buildJsonObject { put("mime", "same") })
      })
    }
    val reply = AiAssistHostProvider.dispatchExtension("image_edit", k.host, P32.caller(P32.Gallery), legacy, null)
    assertNull(AiAssistProtocol.errorOf(reply.response))
    runCurrent()
    val done = k.client().imageEditStatus(withMask.opId)
    assertEquals("composited", done.result?.mask)
    assertEquals(2, k.opened.size)
  }

  @Test fun clienteNuovoConOspiteR38OrigineAssenteEFormatoDelRisultato() {
    val r = AiAssistImageEditRequest("colora", withMask.image)
    val json = AiAssistImageEditWire.request(r, "content://foto/a", null)
    assertEquals(5, json.getValue("protocol").jsonPrimitive.int)
    assertEquals("none", json.getValue("history").jsonPrimitive.content)
    assertEquals("colora", json.getValue("imageEdit").jsonObject.getValue("instruction").jsonPrimitive.content)
    // Regola originOf della R38 per la tastiera.
    assertFalse(json.containsKey("origin"))
    val oldReply = buildJsonObject {
      put("opId", r.opId); put("known", true); put("accepted", true); put("spent", true)
      put("done", buildJsonObject {
        put("result", buildJsonObject {
          put("kind", "edit"); put("mime", "image/png"); put("id", r.opId)
          put("uri", "content://foto.ai.result/r/${r.opId}"); put("bytes", photo.size); put("sha256", "0".repeat(64))
          put("width", 32); put("height", 24); put("expiresInMillis", 3600000)
        })
        put("receipt", buildJsonObject { put("cost", "free"); put("spent", true) })
      })
    }
    val done = AiAssistImageEditWire.progressOf(r.opId, oldReply)
    assertEquals(32, done.result?.width)
    assertEquals("free", done.result?.cost)
  }
}
