package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-31a e P-31c, seguito della revisione · **Gli agganci per i pacchetti dopo**, fatti adesso per non cambiarli dopo:
 * la prenotazione di `admit` (col peso obbligatorio), il bisogno nella voce del risultato e la revoca per bisogno, la
 * pubblicazione che ricontrolla il sì ([AiAssistHost.publishResult]), la morte dell'app che arriva ai pezzi, `inFlight` e
 * `cancelAll` coi lavori dei pezzi, i blocchi delle capacita' in [AiAssistStatus], il tetto fisso del lettore, il registro
 * del consenso che dice cosa sa tenere.
 */
class R38P31aHooksTest {
  private val gallery = Apps.School
  private val keyboard = "dev.pampa.keyboard"
  private val uids = HashMap(mapOf(gallery to 10_300, keyboard to 10_200, Apps.Weather to 10_400))
  private var now = 1_764_000_000_000L
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a-hooks").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun registry(limits: AiAssistResultLimits = AiAssistResultLimits(), uidOf: (String) -> Int? = { uids[it] }) =
    AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, uidOf = uidOf, limits = limits, clock = { now })

  private fun AiAssistResultRegistry.put(pkg: String, kind: String, size: Int, need: String? = null, reservation: AiAssistResultReservation? = null): AiAssistResult {
    val f = newFile(kind).apply { writeBytes(ByteArray(size)) }
    return publish(pkg, kind, "image/png", f, need = need, reservation = reservation)
  }

  private fun AiAssistResultAdmission.reservation(): AiAssistResultReservation = (this as AiAssistResultAdmission.Admitted).reservation

  private fun AiAssistResultAdmission.code(): String? = (this as? AiAssistResultAdmission.Refused)?.error?.code

  /** La capacita' di prova che porta risultati, e un pezzo che ricorda cosa ha sentito. */
  private val feature = AiAssistFeature("assist_prova", "prova", 1, setOf(1), "prova", results = true)

  private class RecordingPart(override val feature: AiAssistFeature) : AiAssistHostPart() {
    val gone = ArrayList<Pair<String, String>>()
    val consent = ArrayList<String>()
    var resultsSeenAtRevoke: Int? = null
    var host: AiAssistHost? = null
    var running = 0
    var cancelled = 0
    override fun attach(host: AiAssistHost) { this.host = host }
    override fun callerGone(packageName: String, sessionId: String) { gone += packageName to sessionId }
    override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
      this.consent += "$need=$consent"
      resultsSeenAtRevoke = host?.results?.live(packageName)
    }
    override fun inFlight(packageName: String): Int = running
    override fun cancelAll() { cancelled++; running = 0 }
    override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject =
      buildJsonObject { put("version", 1); put("ready", false); put("reason", "image_free_only"); put("extra", 7) }
  }

  private val policy = AiAssistPolicy(
    mapOf(
      gallery to AiAssistPolicy.Entry(gallery, "Galleria", AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeImages + AiAssistPolicy.ScopeWeb),
      Apps.Weather to AiAssistPolicy.Entry(Apps.Weather, "Meteo", setOf(AiAssistPolicy.ScopeAnswer)),
    ),
  )

  private fun TestScope.host(part: RecordingPart, results: AiAssistResultRegistry, consents: AiAssistConsentStore = allowedConsents()) = AiAssistHost(
    ScriptedExecutor { _, _ -> }, consents, policy, scope = this, io = StandardTestDispatcher(testScheduler),
    texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results, parts = listOf(part),
  )

  // ── 5 · la prenotazione ───────────────────────────────────────────────────────────────────────────────────────

  @Test fun `5 admit prenota il posto fino a publish o all'annullamento`() {
    val r = registry(AiAssistResultLimits(maxPerApp = 2, maxBytesPerApp = 1_000, maxBytesTotal = 10_000))
    r.put(gallery, AiAssistResult.KindEdit, 100)
    val a = r.admit(gallery, AiAssistResult.KindEdit, 100).reservation()
    // Il secondo lavoro non passa: il posto e' preso dalla prenotazione.
    assertEquals(AiAssistError.NoSpace, r.admit(gallery, AiAssistResult.KindEdit, 100).code())
    // Annullata, il posto torna.
    a.cancel()
    assertFalse(a.active)
    val b = r.admit(gallery, AiAssistResult.KindEdit, 100).reservation()
    // publish consuma la prenotazione: il posto resta occupato dalla voce, e la prenotazione non conta due volte.
    r.put(gallery, AiAssistResult.KindEdit, 100, reservation = b)
    assertFalse(b.active)
    assertEquals(2, r.live(gallery))
    assertEquals(AiAssistError.NoSpace, r.admit(gallery, AiAssistResult.KindEdit, 0).code())
    b.cancel() // gia' consumata: niente
    assertEquals(2, r.live(gallery))
  }

  @Test fun `5 il peso conta, anche per byte, coi tetti veri di 200 MiB per app e 512 MiB in tutto`() {
    val r = registry()
    val mib = 1024L * 1024
    assertEquals(AiAssistError.NoSpace, r.admit(gallery, AiAssistResult.KindEdit, 200 * mib + 1).code())
    val big = r.admit(gallery, AiAssistResult.KindTranscript, 150 * mib).reservation()
    assertEquals("150 + 60 MiB per la stessa app", AiAssistError.NoSpace, r.admit(gallery, AiAssistResult.KindTranscript, 60 * mib).code())
    val other = r.admit(keyboard, AiAssistResult.KindEdit, 200 * mib).reservation()
    val third = r.admit(Apps.Weather, AiAssistResult.KindEdit, 150 * mib).reservation()
    assertEquals("512 MiB in tutto", AiAssistError.NoSpace, r.admit(Apps.Weather, AiAssistResult.KindEdit, 20 * mib).code())
    big.cancel(); other.cancel(); third.cancel()
    assertNotNull(r.admit(gallery, AiAssistResult.KindEdit, 200 * mib).reservation())
    try { r.admit(gallery, AiAssistResult.KindEdit, -1); fail("peso negativo") } catch (e: IllegalArgumentException) { }
  }

  // ── 8 · il bisogno nella voce ─────────────────────────────────────────────────────────────────────────────────

  @Test fun `8 la revoca per bisogno toglie i risultati di quel bisogno, anche gallery e web`() {
    val r = registry()
    val fromWeb = r.put(gallery, AiAssistResult.KindImage, 10, need = AiAssistError.NeedsImages)
    val fromGallery = r.put(gallery, AiAssistResult.KindThumb, 10, need = AiAssistError.NeedsGallery)
    val page = r.put(gallery, AiAssistResult.KindThumb, 10, need = AiAssistError.NeedsWeb)
    val edit = r.put(gallery, AiAssistResult.KindEdit, 10, need = AiAssistError.NeedsImageEdit)
    r.revokeNeed(gallery, AiAssistError.NeedsGallery)
    assertNull(r.get(gallery, fromGallery.id))
    assertNotNull(r.get(gallery, fromWeb.id))
    r.revokeNeed(gallery, AiAssistError.NeedsWeb)
    assertNull(r.get(gallery, page.id))
    // Il «no» alle immagini toglie anche quelle della galleria (che ci stanno dentro); la modifica resta.
    val fromGallery2 = r.put(gallery, AiAssistResult.KindThumb, 10, need = AiAssistError.NeedsGallery)
    r.revokeNeed(gallery, AiAssistError.NeedsImages)
    assertNull(r.get(gallery, fromWeb.id))
    assertNull(r.get(gallery, fromGallery2.id))
    assertNotNull(r.get(gallery, edit.id))
    assertEquals(setOf(AiAssistError.NeedsImages, AiAssistError.NeedsGallery), AiAssistConsentNeeds.covered(AiAssistError.NeedsImages))
    assertEquals(setOf(AiAssistError.NeedsGallery), AiAssistConsentNeeds.covered(AiAssistError.NeedsGallery))
  }

  @Test fun `8 consentChanged arriva prima che i risultati se ne vadano`() = runTest {
    val reg = registry()
    val part = RecordingPart(feature)
    val host = host(part, reg, allowedConsents().apply { setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed) })
    reg.put(gallery, AiAssistResult.KindEdit, 10, need = AiAssistError.NeedsImageEdit)
    host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertEquals(listOf("image_edit=Denied"), part.consent)
    assertEquals("il pezzo ferma il lavoro mentre il risultato c'e' ancora", 1, part.resultsSeenAtRevoke)
    assertEquals(0, reg.live(gallery))
  }

  @Test fun `8 publishResult pubblica solo se il sì c'e' ancora, anche se la revoca arriva durante`() = runTest {
    val part = RecordingPart(feature)
    lateinit var host: AiAssistHost
    var revokeDuringPublish = false
    val reg = registry(uidOf = { pkg ->
      if (revokeDuringPublish) host.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
      uids[pkg]
    })
    val consents = allowedConsents().apply { setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed) }
    host = host(part, reg, consents)
    // Col sì: pubblica, col bisogno nella voce.
    val ok = host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(8)) })
    assertNotNull(reg.get(gallery, ok.id))
    // La revoca arriva mentre si prepara il file: niente voce, niente permesso, il file se ne va.
    revokeDuringPublish = true
    val file = reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(8)) }
    try {
      host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", file)
      fail("revocato durante")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.ConsentRequired, e.error.code)
    }
    assertEquals(0, reg.live(gallery))
    assertEquals(0, dir.walkTopDown().count { it.isFile })
    // Un'app senza l'ambito: not_authorized, e il file se ne va.
    revokeDuringPublish = false
    try {
      host.publishResult(Apps.Weather, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", reg.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(8)) })
      fail("senza ambito")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.NotAuthorized, e.error.code)
    }
    assertEquals(0, dir.walkTopDown().count { it.isFile })
  }

  // ── 7 · la morte dell'app e i lavori dei pezzi ───────────────────────────────────────────────────────────────

  @Test fun `7 la morte dell'app arriva ai pezzi e toglie le sue immagini trovate`() = runTest {
    val reg = registry()
    val part = RecordingPart(feature)
    val host = host(part, reg)
    val image = reg.put(gallery, AiAssistResult.KindImage, 10, need = AiAssistError.NeedsImages)
    val edit = reg.put(gallery, AiAssistResult.KindEdit, 10, need = AiAssistError.NeedsImageEdit)
    host.callerGone("sessione-del-pezzo", gallery)
    assertEquals(listOf(gallery to "sessione-del-pezzo"), part.gone)
    assertNull(reg.get(gallery, image.id))
    assertNotNull(reg.get(gallery, edit.id))
  }

  @Test fun `7 inFlight e cancelAll vedono anche i lavori dei pezzi`() = runTest {
    val part = RecordingPart(feature).apply { running = 2 }
    val host = host(part, registry())
    assertEquals(2, host.inFlight(gallery))
    host.cancelAll()
    assertEquals(1, part.cancelled)
    assertEquals(0, host.inFlight(gallery))
  }

  // ── 15 · i blocchi delle capacita' in AiAssistStatus ─────────────────────────────────────────────────────────

  @Test fun `15 i blocchi delle capacita' di assist_scope arrivano in AiAssistStatus, solo quelli conosciuti`() = runTest {
    val reg = registry()
    val host = host(RecordingPart(feature), reg)
    val agreement = AiAssistProtocol.agreement(host.negotiate(AiAssistProtocol.negotiationRequest(listOf(feature)), supportsImport = false), listOf(feature))!!
    val scope = host.scope(Apps.school, AiAssistProtocol.scopeRequest(agreement.usable))
    val status = AiAssistProtocol.statusOf(scope, "dev.pampa.pampai", agreement, listOf(feature))
    val block = status.blocks.getValue("prova")
    assertEquals(1, block.version)
    assertFalse(block.ready)
    assertEquals("image_free_only", block.reason)
    assertEquals(7L, block.long("extra"))
    // Un cliente che non conosce la capacita' non vede il blocco.
    assertTrue(AiAssistProtocol.statusOf(scope, "dev.pampa.pampai", AiAssistProtocol.agreement(host.negotiate(AiAssistProtocol.negotiationRequest(), supportsImport = false))).blocks.isEmpty())
    // Le firme della R37 di AiAssistStatus restano.
    // Le firme della R37 di AiAssistStatus restano: i 14 parametri, coi valori di serie, e la copy.
    val r37 = listOf(
      Boolean::class.javaPrimitiveType, Set::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
      AiAssistConsentState::class.java, AiAssistError::class.java, String::class.java, AiAssistConsentState::class.java,
      Integer::class.java, AiAssistFileCapabilities::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType, AiAssistDictationCapabilities::class.java,
    )
    val ctors = AiAssistStatus::class.java.declaredConstructors.map { it.parameterTypes.toList() }
    assertTrue("costruttore della R37: $ctors", r37 in ctors)
    assertTrue("costruttore della R37 coi valori di serie", ctors.any { it.size == 16 && it.take(14) == r37 && it[14] == Int::class.javaPrimitiveType })
    assertNotNull(AiAssistStatus::class.java.declaredMethods.firstOrNull { it.name == "copy" && it.parameterTypes.toList() == r37 })
    assertNotNull(AiAssistStatus::class.java.declaredMethods.firstOrNull { it.name == "copy\$default" && it.parameterCount == 17 })
    assertEquals(AiAssistDictationCapabilities::class.java, AiAssistStatus::class.java.getMethod("component14").returnType)
  }

  // ── 13 · il tetto del lettore ─────────────────────────────────────────────────────────────────────────────────

  @Test fun `13 il lettore ha un tetto fisso per tipo, deciso dall'app, non il peso che dice PampAI`() {
    val mib = 1024L * 1024
    assertEquals(20 * mib, AiAssistResultReader.maxBytesOf(AiAssistResult.KindEdit))
    assertTrue(AiAssistResultReader.maxBytesOf(AiAssistResult.KindThumb) < AiAssistResultReader.maxBytesOf(AiAssistResult.KindImage))
    // Un riferimento che si dice di 1 GB: troppo grande senza leggere niente.
    val ref = AiAssistResultRef("AAAAAAAAAAAAAAAAAAAAAA", "content://dev.pampa.pampai.ai.result/r/AAAAAAAAAAAAAAAAAAAAAA", AiAssistResult.KindEdit, "image/png", 1024 * mib, "a".repeat(64), 1_000)
    var read = false
    val input = object : ByteArrayInputStream(ByteArray(10)) { override fun read(b: ByteArray, off: Int, len: Int): Int { read = true; return super.read(b, off, len) } }
    assertEquals(AiAssistError.TooLarge, AiAssistResultCopy.copyTo(ref, input, File(dir, "x.png"))!!.code)
    assertFalse(read)
  }

  // ── 9 · il registro del consenso dice cosa sa tenere ─────────────────────────────────────────────────────────

  @Test fun `9 supportsNeed - i registri dell'engine tengono tutti i bisogni, uno della R37 solo i tre di prima`() {
    val engine = InMemoryAiAssistConsentStore()
    AiAssistConsentNeeds.All.forEach { assertTrue(it, engine.supportsNeed(it)) }
    assertFalse(engine.supportsNeed("inventato"))
    assertEquals(AiAssistConsentState.Denied, engine.needConsent(gallery, "inventato"))
    val r37 = object : AiAssistConsentStore {
      override fun appConsent(packageName: String) = AiAssistConsentState.NotAsked
      override fun setAppConsent(packageName: String, consent: AiAssistConsentState) {}
      override fun pageConsent(packageName: String) = AiAssistConsentState.NotAsked
      override fun setPageConsent(packageName: String, consent: AiAssistConsentState) {}
      override fun forget(packageName: String) {}
      override fun known(): Set<String> = emptySet()
    }
    assertEquals(AiAssistConsentNeeds.Legacy.toSet(), AiAssistConsentNeeds.All.filter { r37.supportsNeed(it) }.toSet())
  }
}
