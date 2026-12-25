package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.Place
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.custody.CustodyPending
import dev.antigravity.fluidengine.account.host.custody.DoorSecret
import dev.antigravity.fluidengine.account.host.custody.KeyCustody
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.custody.WorkKeyGrant
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · IA-1 · **«Il file non c'è» detto per errore**, negli archivi di Pampa Store. `File.exists()` risponde «no» anche
 * quando il disco dà un errore di un istante: i luoghi, l'aspetto, la custodia e la sessione lo leggevano come «è nuovo».
 * Qui il file c'è e il disco non sa dirlo: al suo posto, per la durata di un blocco, c'è un collegamento che gira su sé
 * stesso (`ELOOP`), e quello vero torna dopo.
 */
class R395IA1HostTest {
  @get:Rule val tmp = TemporaryFolder()
  private val weather = "dev.pampa.fluidweather"
  private val home = Place(id = "casa", name = "Casa", kind = "home", latitude = 43.77, longitude = 11.25, address = "Via Roma 1")

  /** [file] c'è, ma per la durata di [block] il disco risponde con un errore a chi lo cerca. */
  private inline fun <T> inDoubt(file: File, block: () -> T): T {
    val kept = File(file.parentFile, "tenuto-${file.name}")
    Files.move(file.toPath(), kept.toPath())
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    try {
      return block()
    } finally {
      Files.deleteIfExists(file.toPath())
      Files.move(kept.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
  }

  private fun stillInDoubt(file: File) = Files.isSymbolicLink(file.toPath())

  private inline fun failure(block: () -> Unit): Throwable? = runCatching { block() }.exceptionOrNull()

  // --- I file ------------------------------------------------------------------------------------------------------

  /** Se lo scambio non riesce quello che c'era resta: prima si toglieva, e poi si riprovava. */
  @Test
  fun `uno scambio che non riesce non toglie quello che c'è`() {
    val target = tmp.newFolder("sessione.bin") // una cartella: un file non può prendere il suo posto
    val e = failure { writeReplacing(target, byteArrayOf(1, 2, 3)) }
    assertTrue("si dice: $e", e is IOException)
    assertTrue(target.isDirectory)
    val file = File(tmp.root, "luoghi.bin").apply { writeText("di prima") }
    writeReplacing(file, "di adesso".toByteArray())
    assertEquals("di adesso", file.readText())
  }

  // --- I luoghi e l'aspetto ---------------------------------------------------------------------------------------

  @Test
  fun `i permessi dei luoghi nel dubbio non ripartono e nessuno ci scrive sopra`() {
    val dir = tmp.newFolder()
    val vault = MemoryCustodyVault()
    PlacesStore(vault, dir, AppPolicy()).setAccess(weather, PlaceAccess.READ)
    val file = File(dir, "luoghi.bin")
    val store = PlacesStore(vault, dir, AppPolicy())
    inDoubt(file) {
      assertTrue("${failure { store.decisions() }}", failure { store.decisions() } is IOException)
      failure { store.setAccess(AppPolicy.ARCHIVE, PlaceAccess.NONE) }
      assertTrue("la scelta nuova non copre quelle di prima", stillInDoubt(file))
    }
    assertNull(store.setAside)
    assertEquals(PlaceAccess.READ, store.decision(weather))
  }

  @Test
  fun `il registro dei luoghi nel dubbio non riparte vuoto alla prima lettura`() = runBlocking {
    val dir = tmp.newFolder()
    val vault = MemoryCustodyVault()
    assertTrue(PlacesStore(vault, dir, AppPolicy()).put(null, home))
    val file = File(dir, "luoghi-registro.bin")
    val store = PlacesStore(vault, dir, AppPolicy())
    inDoubt(file) {
      val seen = runCatching { store.all() }
      assertTrue("letto $seen", seen.exceptionOrNull() is IOException)
      assertTrue("leggere non scrive", stillInDoubt(file))
    }
    assertNull(store.setAside)
    assertEquals(listOf("Casa"), store.all().map { it.name })
    assertEquals(listOf("Casa"), PlacesStore(vault, dir, AppPolicy()).all().map { it.name })
  }

  @Test
  fun `l'aspetto nel dubbio non torna di serie`() {
    val dir = tmp.newFolder()
    val before = AppearanceStore(dir).setGlobal(mapOf("appearance.mode" to "dark"))
    val file = File(dir, "aspetto.json")
    val store = AppearanceStore(dir)
    inDoubt(file) {
      assertTrue(failure { store.snapshot() } is IOException)
      failure { store.setGlobal(mapOf("appearance.mode" to "light")) }
      assertTrue(stillInDoubt(file))
    }
    assertNull(store.setAside)
    assertEquals(before, store.snapshot())
  }

  // --- La custodia ------------------------------------------------------------------------------------------------

  private fun custody(code: RecoveryCode = RecoveryCode.generate()) = KeyCustody.start("acc_prova", listOf(DoorSecret.recovery(code))).custody

  @Test
  fun `la custodia nel dubbio non è una cifratura mai partita`() {
    val dir = tmp.newFolder()
    val vault = MemoryCustodyVault()
    val grant = WorkKeyGrant(weather, setOf(AppKeyPurpose.APP))
    CustodyKeyring(vault, dir).saveCustody(custody(), listOf(grant))
    val ring = CustodyKeyring(vault, dir)
    inDoubt(File(dir, "custodia.bin")) {
      assertTrue("«c'è» finché non si sa il contrario", ring.hasCustody)
      assertTrue(failure { ring.loadCustody() } is IOException)
    }
    inDoubt(File(dir, "lavoro.bin")) {
      assertTrue(failure { ring.workKeys(weather, AppKeyPurpose.APP) } is IOException)
    }
    assertEquals("acc_prova", ring.loadCustody()!!.accountId)
  }

  @Test
  fun `il codice di recupero in sospeso nel dubbio non è perso`() {
    val dir = tmp.newFolder()
    val vault = MemoryCustodyVault()
    val code = RecoveryCode.generate()
    CustodyKeyring(vault, dir).savePending(CustodyPending("acc_prova", code, shown = false, custody = null, requests = emptyList()))
    val ring = CustodyKeyring(vault, dir)
    inDoubt(File(dir, "in-sospeso.bin")) {
      assertTrue("un codice nuovo farebbe dimenticare questo", failure { ring.loadPending() } is IOException)
    }
    assertEquals(code, ring.loadPending()!!.code)
  }

  @Test
  fun `una custodia che manca davvero è ancora nessuna custodia`() {
    val ring = CustodyKeyring(MemoryCustodyVault(), tmp.newFolder())
    assertFalse(ring.hasCustody)
    assertNull(ring.loadCustody())
    assertNull(ring.loadPending())
    assertNull(ring.workKeys(weather, AppKeyPurpose.APP))
  }

  @Test
  fun `l'uscita toglie anche i file che il disco non sa dire`() {
    val dir = tmp.newFolder()
    val vault = MemoryCustodyVault()
    val ring = CustodyKeyring(vault, dir)
    ring.saveCustody(custody(), emptyList())
    val sessions = SessionStore(vault, dir)
    for (name in listOf("custodia.bin", "sessione.bin")) {
      val file = File(dir, name)
      file.delete()
      Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    }
    ring.wipe()
    sessions.clear()
    assertFalse("custodia.bin", stillInDoubt(File(dir, "custodia.bin")))
    assertFalse("sessione.bin", stillInDoubt(File(dir, "sessione.bin")))
  }

  // --- La sessione: «uscito» solo se è certo ----------------------------------------------------------------------

  /** Pampa Store su un telefono: [boot] è un processo nuovo sugli stessi file. */
  private inner class Phone {
    val dir: File = tmp.newFolder()
    val vault = MemoryCustodyVault()
    private val fake = FakeAccountHttp()
    private val deviceKey = SoftwareDeviceKey()
    val file = File(dir, "sessione.bin")

    fun boot(): AccountSession {
      val client = AccountServerClient("https://account.example", "1.0") { _, _ -> throw IOException("niente rete") }
      return AccountSession(client, "https://account.example", SessionStore(vault, dir), deviceKey, TokenCache({ 0L }), CustodyKeyring(vault, dir), AppPolicy())
    }

    fun signIn() = boot().adopt(fake.login(deviceKey.publicJwk), "Ada Lovelace", "com.pampa.store")
  }

  private fun AccountSession.saysSignedOut() = state.value is HostSession.SignedOut

  private fun AccountSession.name() = (state.value as? HostSession.SignedIn)?.displayName

  @Test
  fun `un errore del disco sulla sessione non diventa uscito`() {
    val phone = Phone().apply { signIn() }
    val session = phone.boot()
    inDoubt(phone.file) {
      session.restore()
      assertFalse("lo Store su «uscito» cancella persona, rubrica, gruppi e sigilli", session.saysSignedOut())
      assertEquals(HostSession.Unreadable(HostSession.Why.RETRY), session.state.value)
      assertEquals(TokenOutcome.Offline, runBlocking { session.appToken(AppPolicy.ARCHIVE, "sync", setOf("sync.data")) })
    }
    session.restore()
    assertEquals("Ada Lovelace", session.name())
  }

  @Test
  fun `prima del primo sblocco la sessione non è uscita`() {
    val phone = Phone().apply { signIn() }
    phone.vault.beforeFirstUnlock = true
    val session = phone.boot()
    session.restore()
    assertFalse(session.saysSignedOut())
    assertEquals(HostSession.Unreadable(HostSession.Why.LOCKED), session.state.value)
    phone.vault.beforeFirstUnlock = false
    session.restore()
    assertEquals("Ada Lovelace", session.name())
  }

  @Test
  fun `la chiave persa e il file rimasto vuoto non sono un'uscita`() {
    val lost = Phone().apply { signIn() }
    lost.vault.invalidate()
    val session = lost.boot().also { it.restore() }
    assertFalse("la chiave persa: c'è da rientrare, ma nessuno è uscito", session.saysSignedOut())
    assertEquals(HostSession.Unreadable(HostSession.Why.LOST), session.state.value)

    val empty = Phone().apply { signIn() }
    empty.file.writeBytes(ByteArray(0)) // lo spegnimento a metà della scrittura
    val other = empty.boot().also { it.restore() }
    assertFalse("zero byte non è «nessuno»", other.saysSignedOut())
    assertEquals(HostSession.Unreadable(HostSession.Why.LOST), other.state.value)
    // Rientrare funziona da lì.
    empty.signIn()
    assertEquals("Ada Lovelace", empty.boot().also { it.restore() }.name())
  }

  @Test
  fun `chi è uscito davvero, o non è mai entrato, resta uscito`() = runBlocking {
    val never = Phone().boot().also { it.restore() }
    assertTrue(never.saysSignedOut())
    val phone = Phone().apply { signIn() }
    val session = phone.boot().also { it.restore() }
    session.onRevoked(null)
    assertTrue(session.saysSignedOut())
    assertTrue(phone.boot().also { it.restore() }.saysSignedOut())
  }

  @Test
  fun `alle app lo Store nel dubbio non dice che nessuno è entrato`() = runBlocking {
    val phone = Phone().apply { signIn() }
    val session = phone.boot().also { it.restore() }
    val keyring = CustodyKeyring(phone.vault, phone.dir)
    val policy = AppPolicy()
    val handler = AccountProtocolHandler(
      session, CustodyService(AccountServerClient("https://account.example", "1.0") { _, _ -> throw IOException() }, session, keyring, policy, { "acc" }),
      policy, PlacesStore(phone.vault, File(phone.dir, "luoghi"), policy), AppearanceStore(File(phone.dir, "aspetto")), { emptyList() }, "2.0.0",
    )
    val app = PampaAccountClient(
      { StoreHost("com.pampa.store", "com.pampa.store.account", "2.0.0") },
      { _, method, request: JsonObject? -> CallResult.Ok(runBlocking { handler.handle(weather, method, request) }) },
    )
    assertTrue(app.refresh() is AccountState.SignedIn)
    inDoubt(phone.file) {
      session.restore()
      val answer = handler.handle(weather, AccountProtocol.METHOD_STATE, null)
      assertNull("la risposta non dice «nessuno»: $answer", answer["signedIn"])
      assertTrue("l'app tiene quello che sapeva: ${app.refresh()}", app.refresh() is AccountState.SignedIn)
    }
    session.restore()
    assertTrue(app.refresh() is AccountState.SignedIn)
    app.close()
  }
}
