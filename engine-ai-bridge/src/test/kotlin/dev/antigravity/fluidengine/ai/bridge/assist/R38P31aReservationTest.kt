package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-31a, secondo seguito della revisione (`3b4111c6`, sonda N4) · **Le prenotazioni non sopravvivono alla revoca.**
 * La prenotazione dice il suo bisogno: il «no» a quel bisogno la toglie (anche alle immagini per la galleria), come
 * `cancelAll` (tutte) e la morte dell'app (quelle delle immagini trovate, non quelle pagate); e ha una scadenza di
 * sicurezza, cosi' una prenotazione dimenticata non tiene il posto per sempre.
 */
class R38P31aReservationTest {
  private val gallery = Apps.School
  private val uids = mapOf(gallery to 10_300)
  private var now = 1_764_000_000_000L

  /** L'orologio monotono delle prenotazioni (in Android `SystemClock.elapsedRealtime`). */
  private var mono = 5_000L
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a-res").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun registry(limits: AiAssistResultLimits = AiAssistResultLimits(maxPerApp = 3)) =
    AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, uidOf = { uids[it] }, limits = limits, clock = { now }, monotonic = { mono })

  private val policy = AiAssistPolicy(
    mapOf(gallery to AiAssistPolicy.Entry(gallery, "Galleria", AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeImages)),
  )

  private fun TestScope.host(results: AiAssistResultRegistry) = AiAssistHost(
    ScriptedExecutor { _, _ -> }, allowedConsents().apply {
      setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      setNeedConsent(gallery, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
      setNeedConsent(gallery, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
    },
    policy, scope = this, io = StandardTestDispatcher(testScheduler), texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results,
  )

  private fun AiAssistResultRegistry.reserve(kind: String, need: String?): AiAssistResultReservation =
    (admit(gallery, kind, 10, need) as AiAssistResultAdmission.Admitted).reservation

  @Test fun `il no a un bisogno toglie le sue prenotazioni, e quelle che ci stanno dentro`() = runTest {
    val r = registry()
    val host = host(r)
    val edit = r.reserve(AiAssistResult.KindEdit, AiAssistError.NeedsImageEdit)
    val web = r.reserve(AiAssistResult.KindImage, AiAssistError.NeedsImages)
    val fromGallery = r.reserve(AiAssistResult.KindThumb, AiAssistError.NeedsGallery)
    assertEquals(AiAssistError.NeedsImageEdit, edit.need)
    host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertFalse(edit.active)
    assertTrue(web.active && fromGallery.active)
    host.setNeedConsent(gallery, AiAssistError.NeedsImages, AiAssistConsentState.Denied)
    assertFalse(web.active)
    assertFalse("la galleria sta dentro le immagini", fromGallery.active)
    // Il posto e' tornato: un lavoro nuovo passa.
    host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    assertTrue(r.admit(gallery, AiAssistResult.KindEdit, 10, AiAssistError.NeedsImageEdit) is AiAssistResultAdmission.Admitted)
  }

  @Test fun `cancelAll toglie tutte le prenotazioni, la morte dell'app solo quelle delle immagini trovate`() = runTest {
    val r = registry()
    val host = host(r)
    val edit = r.reserve(AiAssistResult.KindEdit, AiAssistError.NeedsImageEdit)
    val image = r.reserve(AiAssistResult.KindImage, AiAssistError.NeedsImages)
    host.callerGone("sessione", gallery)
    assertFalse("l'immagine trovata si rifa'", image.active)
    assertTrue("la modifica pagata va avanti senza l'app", edit.active)
    host.cancelAll()
    assertFalse(edit.active)
  }

  @Test fun `una prenotazione dimenticata scade da sola e libera il posto`() {
    val r = registry(AiAssistResultLimits(maxPerApp = 1, reservationMillis = 60_000))
    val forgotten = r.reserve(AiAssistResult.KindEdit, AiAssistError.NeedsImageEdit)
    assertTrue(r.admit(gallery, AiAssistResult.KindEdit, 10, AiAssistError.NeedsImageEdit) is AiAssistResultAdmission.Refused)
    // L'ora dell'epoca che salta non conta: la scadenza e' sull'orologio monotono.
    now += 600_000
    assertTrue(forgotten.active)
    mono += 60_000
    assertFalse(forgotten.active)
    assertTrue(r.admit(gallery, AiAssistResult.KindEdit, 10, AiAssistError.NeedsImageEdit) is AiAssistResultAdmission.Admitted)
    // Di serie la scadenza di sicurezza copre un lavoro lungo (una trascrizione di 24 ore in coda).
    assertEquals(36L * 3_600_000L, AiAssistResultLimits().reservationMillis)
  }

  @Test fun `una pubblicazione rifiutata dal sì scarta la prenotazione`() = runTest {
    val r = registry()
    val host = host(r)
    val res = r.reserve(AiAssistResult.KindEdit, AiAssistError.NeedsImageEdit)
    val consents = host.consents
    consents.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(3)) }
    assertTrue(runCatching { host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f, reservation = res) }.isFailure)
    assertFalse(res.active)
    assertFalse(f.exists())
  }
}
