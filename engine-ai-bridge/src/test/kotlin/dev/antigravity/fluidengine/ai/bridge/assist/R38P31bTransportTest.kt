package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.pm.*
import android.net.Uri
import java.io.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P31bTransportTest {
  @Suppress("DEPRECATION")
  @Test fun offertaPubblicaERifiutoDefinitivo() = runTest {
    val mode = System.getProperty("p7.mode")
    if (mode != null) {
      val root = File(System.getProperty("p7.dir")!!)
      val source = File(root, "synthetic.m4a")
      val db = AiAssistFileOffers(root, "notes.ai.attach", { 71 }, { _, _ -> }, { _, _ -> })
      val saved = File(root, "handle")
      if (mode == "offer") {
        source.writeBytes(javaClass.getResourceAsStream("/assist/silenzio.m4a")!!.use { it.readBytes() })
        val handle = db.offer(source, First, "pampai")
        FileOutputStream(saved).use { it.write(handle.uri.toByteArray()); it.fd.sync() }
        Runtime.getRuntime().halt(43)
      }
      val uri = saved.readText()
      repeat(2) {
        db.open(uri, 71).use { pfd ->
          FileInputStream(pfd.fileDescriptor).use {
            it.channel.position(104)
            assertEquals('m'.code, it.read())
            it.channel.position(0)
            assertArrayEquals(source.readBytes(), it.readBytes())
          }
        }
      }
      db.offer(source, First, "pampai").use { assertEquals(uri, it.uri) }
      assertThrows(FileNotFoundException::class.java) { db.open(uri, 71) }
      File(root, "verified").createNewFile()
      return@runTest
    }
    val app = RuntimeEnvironment.getApplication()
    val authority = AiAssistAttachments.authority(app)
    val pkg = app.packageName
    val host = AiAssistClientConfig.PampaiPackage
    val pm = shadowOf(app.packageManager)
    val sign = arrayOf(Signature(byteArrayOf(1, 2, 3)))
    pm.installPackage(app.packageManager.getPackageInfo(pkg, 0).apply { signatures = sign })
    pm.installPackage(PackageInfo().apply {
      packageName = host
      signatures = sign
      applicationInfo = ApplicationInfo().apply { packageName = host; uid = 10199 }
    })
    pm.setPackagesForUid(10199, host)
    val pi = ProviderInfo().apply {
      packageName = pkg
      name = AiAssistAttachmentProvider::class.java.name
      this.authority = authority
      exported = false
      grantUriPermissions = true
      applicationInfo = app.applicationInfo
    }
    pm.addOrUpdateProvider(pi)
    val provider = Robolectric.buildContentProvider(AiAssistAttachmentProvider::class.java).create(pi).get()
    val id = AiAssistDictation.newOpId()
    val src = File(app.filesDir, "silent.m4a")
    val data = javaClass.getResourceAsStream("/assist/silenzio.m4a")!!.use { it.readBytes() }
    src.writeBytes(data)
    try {
      val first = AiAssistAttachments.offerFile(app, src, id, host)
      val audio = AiAssistTranscribeAudio(first.uri, first.bytes, first.fingerprint)
      ShadowBinder.setCallingUid(10199)
      repeat(2) {
        audio.open(app, pkg).use { fd ->
          FileInputStream(fd.fileDescriptor).use { stream ->
            assertEquals(0L, stream.channel.position())
            stream.channel.position(104)
            val box = ByteArray(4)
            stream.read(box)
            assertEquals("moov", box.toString(Charsets.US_ASCII))
            stream.channel.position(0)
            assertArrayEquals(data, stream.readBytes())
          }
        }
      }
      assertEquals(first.uri, AiAssistAttachments.offerFile(app, src, id, host).uri)
      src.writeBytes(data.clone().apply { this[lastIndex]++ })
      assertEquals("audio_changed", assertThrows(AiAssistException::class.java) { audio.open(app, pkg).close() }.error.code)
      src.writeBytes(data)
      AiAssistAttachments.releaseFile(app, id)
      assertEquals("uri_lost", assertThrows(AiAssistException::class.java) { audio.open(app, pkg).close() }.error.code)

      val a = AiAssistProtocol.negotiate(AiAssistProtocol.negotiationRequest(), false, true, false, false, false, AiAssistFeatures.Known)
      var seen = ""
      var transportLost = false
      var denial = false
      var reused = false
      val info = AiAssistHostInfo(host, "$host.ai.assist", 10199)
      val client = AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, AiAssistConnector {
        object : AiAssistConnection {
          override fun close() {}
          override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
            if (method == AiAssistProtocol.METHOD_NEGOTIATE) return AiAssistReply.Ok(a)
            seen = json.getValue("audio").jsonObject.string("uri")!!
            if (denial) return AiAssistReply.Denied
            if (reused) {
              val other = AiAssistAttachments.offerFile(app, src, id, host)
              assertEquals(seen, other.uri)
            }
            AiAssistTranscribeWire.requestOf(pkg, json)
            return if (transportLost) AiAssistReply.Failed else AiAssistReply.Ok(AiAssistProtocol.errorResponse(AiAssistError("job_conflict")))
          }
        }
      }, StandardTestDispatcher(testScheduler))
      val req = AiAssistTranscribeRequest(id, "audio/mp4", uiLanguage = "it")
      val oversized = req.copy(vocabulary = List(400) { "x\u0001".repeat(32) })
      assertEquals("too_large", client.transcribe(app, src, oversized).error?.code)
      assertTrue(seen.isEmpty())
      assertEquals("job_conflict", client.transcribe(app, src, req).error?.code)
      assertThrows(FileNotFoundException::class.java) { provider.openFile(Uri.parse(seen), "r").close() }
      denial = true
      assertEquals("not_authorized", client.transcribe(app, src, req).error?.code)
      assertThrows(FileNotFoundException::class.java) { AiAssistFileOffers.of(app).open(seen, 10199).close() }
      denial = false
      reused = true
      assertEquals("job_conflict", client.transcribe(app, src, req).error?.code)
      AiAssistFileOffers.of(app).open(seen, 10199).close()
      AiAssistAttachments.releaseFile(app, id)
      reused = false
      seen = ""
      assertEquals("budget_invalid", client.transcribe(app, src, req.copy(budget = AiAssistTranscribeBudget(key = ""))).error?.code)
      assertTrue(seen.isEmpty())
      transportLost = true
      client.transcribe(app, src, req)
      val original = seen
      provider.openFile(Uri.parse(seen), "r").close()
      transportLost = false
      assertEquals("job_conflict", client.transcribe(app, src, req).error?.code)
      assertEquals(original, seen)
      AiAssistFileOffers.of(app).open(original, 10199).close()
    } finally {
      ShadowBinder.reset()
      AiAssistAttachments.releaseFile(app, id)
      src.delete()
    }
  }

  @Test fun ilDiniegoPrecedeLaPuliziaEIlNuovoConsensoNonRipristinaIlTesto() = runTest {
    scenario {
      val app = RuntimeEnvironment.getApplication()
      val name = "p7-" + AiAssistDictation.newOpId()
      fun store() = SharedPreferencesAiAssistConsentStore(app, name)
      val consentStore = store()
      consentStore.setAppConsent(NotesP7, AiAssistConsentState.Allowed)
      consentStore.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      host = scope.p7Host(worker, consentStore, results)
      client = scope.p7Client(host)
      start()
      steps(3)
      val ref = state().result!!
      before = { if (it.reason == "consent_revoked") throw IOException() }
      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      val reopened = store()
      assertEquals(AiAssistConsentState.Allowed, reopened.needConsent(NotesP7, "transcribe"))
      assertNotEquals(row().control.consentRevision, reopened.transcriptionRevisionOf(NotesP7))
      before = {}
      results = AiAssistResultRegistry("dev.pampa.pampai.ai.result", root, index, { 71 }, clock = { now })
      worker = AiAssistTranscriptionHost(jobs, cloud, temps, events, { now })
      host = scope.p7Host(worker, reopened, results)
      client = scope.p7Client(host)
      assertNull(state().result)
      assertTrue(row().released)
      denied(ref.id)
      app.deleteSharedPreferences(name)
    }
  }
}
