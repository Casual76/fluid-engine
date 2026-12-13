package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.host.custody.FakeKeysServer
import dev.antigravity.fluidengine.account.host.custody.KeyClassPolicy
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * F10.9 · R-08 · Lo Store ridà il token d'app che ha in cache finche' non scade: un'app a cui il server l'ha rifiutato
 * (`401`) lo dice con l'impronta (`AccountProtocol.KEY_REJECTED_TOKEN`), e lo Store ne chiede uno nuovo. Un'impronta
 * diversa (un token gia' sostituito) non cambia niente.
 */
class TokenRejectedF109Test {
  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  @Test fun aRejectedTokenIsForgottenAndANewOneIsAsked() = runBlocking {
    val fake = FakeAccountHttp(FakeKeysServer())
    val web = MockWebServer().apply { dispatcher = fake; start(); servers += this }
    val base = web.url("/").toString().trimEnd('/')
    val vault = MemoryCustodyVault()
    val dir: File = tmp.newFolder()
    val keyring = dev.antigravity.fluidengine.account.host.custody.CustodyKeyring(vault, File(dir, "chiavi"), KeyClassPolicy.Choice.A)
    val deviceKey = SoftwareDeviceKey()
    val session = AccountSession(
      AccountServerClient(base, "1.10.0"), base, SessionStore(vault, File(dir, "sessione"), KeyClassPolicy.Choice.A),
      deviceKey, TokenCache({ 0L }), keyring, AppPolicy(),
    )
    session.adopt(fake.login(deviceKey.publicJwk), "Alessio", "com.pampa.store")
    val archive = AppPolicy.ARCHIVE
    val first = session.appToken(archive, "sync", setOf("sync.data")) as TokenOutcome.Ok
    assertEquals("dalla cache", first, session.appToken(archive, "sync", setOf("sync.data")))
    assertEquals(1, fake.appTokens)
    // Un'impronta che non e' quella in cache non tocca niente.
    assertEquals(first, session.appToken(archive, "sync", setOf("sync.data"), AccountProtocol.tokenFingerprint("un-altro")))
    assertEquals(1, fake.appTokens)
    // Il server ha rifiutato il token all'app: lo Store ne chiede uno nuovo.
    val second = session.appToken(archive, "sync", setOf("sync.data"), AccountProtocol.tokenFingerprint(first.token)) as TokenOutcome.Ok
    assertNotEquals(first.token, second.token)
    assertEquals(2, fake.appTokens)
    assertEquals(second, session.appToken(archive, "sync", setOf("sync.data")))
  }
}
