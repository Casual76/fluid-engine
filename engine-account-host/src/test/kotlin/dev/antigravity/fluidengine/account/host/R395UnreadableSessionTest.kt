package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.host.backup.StoreBackupJob
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyLostException
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.custody.CustodyPending
import dev.antigravity.fluidengine.account.host.custody.CustodyVault
import dev.antigravity.fluidengine.account.host.custody.DoorSecret
import dev.antigravity.fluidengine.account.host.custody.KeyClass
import dev.antigravity.fluidengine.account.host.custody.KeyCustody
import dev.antigravity.fluidengine.account.host.custody.KeystoreCustodyVault
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultCipherOp
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultInvalidation
import dev.antigravity.fluidengine.vault.VaultKeyInfo
import dev.antigravity.fluidengine.vault.VaultKeySpec
import dev.antigravity.fluidengine.vault.VaultKeystore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · IA-1, seguito · Le domande di Pampa Store su `HostSession.Unreadable`: chi cambia lo stato, che cosa sentono la Chat e
 * il backup, e come si rientra. «Non si legge» non deve arrivare a nessuno come «nessuno è dentro», e deve avere un'uscita.
 */
class R395UnreadableSessionTest {
  @get:Rule val tmp = TemporaryFolder()
  private val mail = "dev.pampa.mail"

  /** Pampa Store su un telefono; [boot] è un processo nuovo sugli stessi file. */
  private inner class Phone(val vault: CustodyVault = MemoryCustodyVault()) {
    val dir: File = tmp.newFolder()
    val file = File(dir, "sessione.bin")
    val notices = mutableListOf<List<String>>()
    private val kept = File(dir, "tenuto")
    private val fake = FakeAccountHttp()
    private val deviceKey = SoftwareDeviceKey()
    val client = AccountServerClient("https://account.example", "1.0") { _, _ -> throw IOException("niente rete") }

    fun ring() = CustodyKeyring(vault, dir)

    fun boot() = AccountSession(client, "https://account.example", SessionStore(vault, dir), deviceKey, TokenCache({ 0L }), ring(), AppPolicy()) { notices += it }

    fun signIn(session: AccountSession = boot()) = session.adopt(fake.login(deviceKey.publicJwk), "Ada Lovelace", "com.pampa.store")

    /** Il file c'è e il disco non sa dirlo: al suo posto un collegamento che gira su sé stesso (`ELOOP`). */
    fun hide() {
      Files.move(file.toPath(), kept.toPath())
      Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    }

    fun show() {
      Files.delete(file.toPath())
      Files.move(kept.toPath(), file.toPath())
    }

    fun handler(session: AccountSession, chat: AccountChatMethods? = null) = AccountProtocolHandler(
      session, CustodyService(client, session, ring(), AppPolicy(), { "acc" }), AppPolicy(),
      PlacesStore(vault, File(dir, "luoghi"), AppPolicy()), AppearanceStore(File(dir, "aspetto")), { emptyList() }, "2.0.0", chat = chat,
    )

    fun backup(session: AccountSession) = StoreBackupJob(
      session, client, ring(), { (session.state.value as? HostSession.SignedIn)?.accountId }, { error("non si arriva a preparare niente") }, File(dir, "stato"),
    )
  }

  private fun JsonObject.reason() = (this["reason"] as? JsonPrimitive)?.content

  // --- Chi cambia lo stato ----------------------------------------------------------------------------------------

  @Test
  fun `lo stato lo cambia solo restore, non la domanda di un'app`() = runBlocking {
    val phone = Phone().apply { signIn(); hide() }
    val session = phone.boot().also { it.restore() }
    val handler = phone.handler(session)
    phone.notices.clear()
    phone.show()
    // Il disco è tornato, e un'app chiede prima dello Store. Se lo stato cambiasse qui, lo Store non lo saprebbe: le persone
    // non sarebbero ancora collegate, e nessuno avviserebbe le altre app.
    assertEquals("unavailable", handler.handle(mail, AccountProtocol.METHOD_STATE, null).reason())
    assertEquals(HostSession.Unreadable(HostSession.Why.RETRY), session.state.value)
    session.restore()
    assertTrue(session.state.value is HostSession.SignedIn)
    assertEquals("restore non avvisa: lo fa lo Store, quando ha ricollegato tutto", emptyList<List<String>>(), phone.notices)
    assertEquals(JsonPrimitive(true), handler.handle(mail, AccountProtocol.METHOD_STATE, null)["signedIn"])
  }

  // --- La Chat e il backup ----------------------------------------------------------------------------------------

  @Test
  fun `nel dubbio la Chat non dice a Mail che nessuno è entrato`() = runBlocking {
    val phone = Phone().apply { signIn(); hide() }
    val session = phone.boot().also { it.restore() }
    // Il gestore vero, con `PeopleChatHost.session()` nullo, risponde così: Mail butta il permesso.
    val chat = object : AccountChatMethods {
      override val capabilities = setOf(AccountChatCapabilities.CHAT)
      override suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject =
        if (method == "chat.hello") buildJsonObject { put("ok", true); put("signedIn", false) }
        else buildJsonObject { put("ok", false); put("reason", "signed_out") }
    }
    val handler = phone.handler(session, chat)
    for (method in listOf("chat.hello", "chat.pull", "chat.send")) {
      val answer = handler.handle(mail, method, JsonObject(emptyMap()))
      assertEquals("$method: $answer", "unavailable", answer.reason())
    }
    // Chi la Chat non la può usare lo sente come sempre; e chi è uscito davvero, pure.
    assertEquals("not_allowed", handler.handle("dev.pampa.fluidweather", "chat.hello", null).reason())
    val out = Phone()
    val certain = out.handler(out.boot().also { it.restore() }, chat)
    assertEquals(JsonPrimitive(false), certain.handle(mail, "chat.hello", null)["signedIn"])
    assertEquals("signed_out", certain.handle(mail, "chat.pull", null).reason())
  }

  @Test
  fun `nel dubbio il backup dello Store riprova, da usciti no`() = runBlocking {
    val phone = Phone().apply { signIn(); hide() }
    val session = phone.boot().also { it.restore() }
    assertEquals(StoreBackupJob.Outcome.Locked, phone.backup(session).run())
    phone.show()
    phone.file.writeBytes(ByteArray(0))
    session.restore()
    assertEquals(HostSession.Unreadable(HostSession.Why.LOST), session.state.value)
    assertEquals(StoreBackupJob.Outcome.Locked, phone.backup(session).run())
    val out = Phone()
    assertEquals(StoreBackupJob.Outcome.SignedOut, out.backup(out.boot().also { it.restore() }).run())
  }

  // --- Rientrare --------------------------------------------------------------------------------------------------

  /** Un Keystore dove le chiavi ci sono ancora col loro nome, ma non valgono più: ogni uso lo dice. */
  private class DeadKeys(private val memory: MemoryVaultKeystore = MemoryVaultKeystore()) : VaultKeystore by memory {
    private val dead = HashSet<String>()

    fun kill() {
      dead += memory.aliases
    }

    private fun alive(alias: String): VaultKeystore =
      if (alias in dead) throw VaultException.Invalidated(VaultInvalidation.KeyLost) else memory

    override fun aesEncrypt(alias: String) = alive(alias).aesEncrypt(alias)
    override fun aesDecrypt(alias: String, iv: ByteArray) = alive(alias).aesDecrypt(alias, iv)
    override fun createSecretKey(alias: String, spec: VaultKeySpec): VaultKeyInfo = memory.createSecretKey(alias, spec).also { dead -= alias }
  }

  @Test
  fun `dalla chiave persa si rientra, anche se il suo nome è ancora nel Keystore`() {
    val keys = DeadKeys()
    val phone = Phone(KeystoreCustodyVault(keys, isDeviceLocked = { false }, sdkInt = 35)).apply { signIn() }
    keys.kill()
    val session = phone.boot().also { it.restore() }
    assertEquals(HostSession.Unreadable(HostSession.Why.LOST), session.state.value)
    phone.signIn(session)
    assertTrue(session.state.value is HostSession.SignedIn)
    assertTrue("e resta dopo un riavvio", phone.boot().also { it.restore() }.state.value is HostSession.SignedIn)
  }

  /**
   * Rifatta la chiave per salvare qualcosa di nuovo, la custodia chiusa con quella di prima «non torna». Per lo Store è la chiave
   * persa di sempre: propone una porta. Con un altro errore «Ricomincia», interrotto a metà, finiva in «operazione non riuscita».
   */
  @Test
  fun `una custodia chiusa con la chiave di prima è una chiave persa`() {
    val keys = DeadKeys()
    val phone = Phone(KeystoreCustodyVault(keys, isDeviceLocked = { false }, sdkInt = 35)).apply { signIn() }
    phone.ring().saveCustody(KeyCustody.start("acc_prova", listOf(DoorSecret.recovery(RecoveryCode.generate()))).custody, emptyList())
    keys.kill()
    assertTrue(runCatching { phone.ring().loadCustody() }.exceptionOrNull() is CustodyKeyLostException)
    phone.ring().savePending(CustodyPending("acc_prova", RecoveryCode.generate(), shown = false, custody = null, requests = emptyList()))
    val e = runCatching { phone.ring().loadCustody() }.exceptionOrNull()
    assertTrue("era $e", e is CustodyKeyLostException)
    assertEquals("acc_prova", phone.ring().loadPending()!!.accountId)
  }

  /** Un Keystore che da un certo punto, per un po', dice «non c'è» di chiavi che ci sono: Android 8–11, un errore del suo disco. */
  private class VanishingKeys(private val memory: MemoryVaultKeystore = MemoryVaultKeystore()) : VaultKeystore by memory {
    var vanishing = false
    private var gone = false
    var created = 0

    fun back() {
      vanishing = false
      gone = false
    }

    override fun contains(alias: String): Boolean = !gone && memory.contains(alias)
    override fun aesEncrypt(alias: String): VaultCipherOp {
      if (vanishing) gone = true
      if (gone) throw VaultException.Invalidated(VaultInvalidation.KeyLost)
      return memory.aesEncrypt(alias)
    }

    override fun createSecretKey(alias: String, spec: VaultKeySpec): VaultKeyInfo {
      created++
      gone = false
      return memory.createSecretKey(alias, spec)
    }
  }

  @Test
  fun `una chiave che c'era e un attimo dopo no resta, e la custodia con lei`() {
    val keys = VanishingKeys()
    val vault = KeystoreCustodyVault(keys, isDeviceLocked = { false }, sdkInt = 30)
    val aad = "prova".toByteArray()
    val custody = vault.seal(KeyClass.DELIVERY, "custodia".toByteArray(), aad)
    val made = keys.created
    keys.vanishing = true
    val e = runCatching { vault.seal(KeyClass.DELIVERY, "sessione".toByteArray(), aad) }.exceptionOrNull()
    assertTrue("si riprova, e la chiave resta: $e", e is IOException)
    keys.back()
    assertEquals(made, keys.created)
    assertEquals("custodia", vault.open(KeyClass.DELIVERY, custody, aad).decodeToString())
  }

  @Test
  fun `da un errore che dura si rientra, e la custodia resta`() {
    val phone = Phone().apply { signIn() }
    phone.ring().saveCustody(KeyCustody.start("acc_prova", listOf(DoorSecret.recovery(RecoveryCode.generate()))).custody, emptyList())
    phone.hide()
    val session = phone.boot().also { it.restore() }
    assertEquals(HostSession.Unreadable(HostSession.Why.RETRY), session.state.value)
    phone.signIn(session)
    val later = phone.boot().also { it.restore() }
    assertTrue(later.state.value is HostSession.SignedIn)
    assertEquals("acc_prova", phone.ring().loadCustody()!!.accountId)
  }
}
