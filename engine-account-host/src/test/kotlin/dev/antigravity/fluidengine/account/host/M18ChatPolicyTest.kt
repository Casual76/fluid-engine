package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.WorkKeyGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F10.17 (M-18, S7) · La tabella delle app: le capacità `chat*` solo a Pampa Mail (e alle sue varianti nel solo Store
 * di sviluppo), Mail senza il pubblico `persone` e senza chiavi oltre al suo backup, le altre app come prima.
 */
class M18ChatPolicyTest {

  private val six = listOf("chat", "chat.files", "chat.groups", "chat.live", "chat.seal", "chat.backup")

  @Test
  fun `M-18 - le sei capacita della Chat, coi nomi del contratto`() {
    assertEquals(six, AccountChatCapabilities.ALL)
    assertTrue("i nomi non si confondono con quelli di sempre", six.none { it in AccountProtocol.CAPABILITIES + AccountProtocol.PEOPLE_CAPABILITIES })
  }

  @Test
  fun `M-18 - chat solo a dev_pampa_mail, e a nessun'altra app della tabella`() {
    val policy = AppPolicy()
    assertEquals(listOf(MAIL), AppPolicy.DEFAULT.values.filter { it.capabilities.isNotEmpty() }.map { it.packageName })
    assertEquals(six.toSet(), AppPolicy.DEFAULT.getValue(MAIL).capabilities)
    for (c in six) {
      assertTrue(c, policy.allowsCapability(MAIL, c))
      for (pkg in AppPolicy.DEFAULT.keys - MAIL) assertFalse("$pkg $c", policy.allowsCapability(pkg, c))
      for (pkg in listOf(SIGNED_STRANGER, AppPolicy.STORE_DEBUG, "dev.pampa.mailx", "dev.pampa.mai", "dev.pampa", "")) {
        assertFalse("$pkg $c", policy.allowsCapability(pkg, c))
      }
    }
    assertFalse("una capacità che non esiste", policy.allowsCapability(MAIL, "chat.altro"))
  }

  @Test
  fun `M-18 - le varianti di sviluppo di Mail solo nello Store di sviluppo`() {
    for (variant in listOf("$MAIL.debug", "$MAIL.dev")) {
      for (c in six) {
        assertFalse("$variant $c", AppPolicy(devBuild = false).allowsCapability(variant, c))
        assertTrue("$variant $c", AppPolicy(devBuild = true).allowsCapability(variant, c))
      }
    }
    val dev = AppPolicy(devBuild = true)
    for (pkg in listOf("$MAIL.debug.debug", "$MAIL.beta", "dev.pampa.pampai.debug", AppPolicy.STORE_DEBUG, "$SIGNED_STRANGER.debug")) {
      assertFalse(pkg, dev.allowsCapability(pkg, AccountChatCapabilities.CHAT))
    }
  }

  @Test
  fun `M-18 - una figlia vale solo insieme alla base`() {
    fun policy(vararg c: String) = AppPolicy(mapOf("x" to AppPolicy.AppEntry("x", "X", emptyMap(), capabilities = c.toSet())))
    assertFalse(policy("chat.files").allowsCapability("x", "chat.files"))
    assertFalse(policy("chat.files").allowsCapability("x", "chat"))
    assertTrue(policy("chat", "chat.files").allowsCapability("x", "chat.files"))
    assertFalse(policy("chat", "chat.files").allowsCapability("x", "chat.seal"))
  }

  @Test
  fun `M-18 - ogni metodo chiede la capacita del contratto, e chi non si conosce la base`() {
    for ((capability, methods) in CHAT_METHODS) for (m in methods) assertEquals(m, capability, AccountChatCapabilities.forMethod(m))
    for (m in listOf("chat.nuovo", "chat.", "chat.filex", "chat.typingx", "chat.backups")) {
      assertEquals(m, AccountChatCapabilities.CHAT, AccountChatCapabilities.forMethod(m))
    }
    assertEquals(AccountChatCapabilities.FILES, AccountChatCapabilities.forMethod("chat.file.nuovo"))
    assertEquals(AccountChatCapabilities.CHAT, AccountChatCapabilities.forMethod("wipe.done"))
    for (m in listOf("chat", "chatx.send", "people.row", "share.send", "appKey", "token", "Chat.send")) {
      assertNull(m, AccountChatCapabilities.forMethod(m))
    }
  }

  @Test
  fun `M-18 e S7 - Mail non ha piu il pubblico persone, e le resta solo il suo backup`() {
    val mail = AppPolicy.DEFAULT.getValue(MAIL)
    assertEquals("Pampa Mail", mail.name)
    assertEquals(mapOf("sync" to setOf("sync.backup")), mail.audiences)
    assertEquals(AppPolicy.Places.NEVER, mail.places)
    assertEquals(emptySet<String>(), mail.googleServices)
    val dev = AppPolicy(devBuild = true)
    for (pkg in listOf(MAIL, "$MAIL.debug", "$MAIL.dev")) {
      assertFalse(pkg, dev.allows(pkg, "persone", setOf("persone")))
      assertFalse(pkg, dev.allows(pkg, "persone", emptySet()))
      assertTrue(pkg, dev.allows(pkg, "sync", setOf("sync.backup")))
      assertFalse("la copia della rubrica sta fra le righe di sync.data", dev.allows(pkg, "sync", setOf("sync.data")))
    }
    // Il pubblico delle persone resta solo allo Store.
    assertEquals(listOf(AppPolicy.STORE), AppPolicy.DEFAULT.values.filter { "persone" in it.audiences }.map { it.packageName })
    assertEquals(listOf(WorkKeyGrant(MAIL, setOf(AppKeyPurpose.BACKUP))), AppPolicy().workKeyGrants(installed = listOf(MAIL)))
  }

  /** Le app diverse da Mail conservano la loro policy senza capacità della Chat. */
  @Test
  fun `M-18 - le altre app restano come prima, senza capacita nuove`() {
    data class Row(val name: String, val audiences: Map<String, Set<String>>, val places: AppPolicy.Places, val google: Set<String> = emptySet())
    fun sync(vararg s: String) = mapOf("sync" to s.toSet())
    val never = AppPolicy.Places.NEVER
    val ask = AppPolicy.Places.ASK
    val before = mapOf(
      "com.pampa.store" to Row("Pampa Store", mapOf("sync" to setOf("sync.places", "sync.backup", "sync.data"), "persone" to setOf("persone")), never),
      "dev.pampa.pampanotes" to Row("Pampa Notes", mapOf("notes" to setOf("notes.sync", "notes.share", "notes.relay", "notes.computer")), never),
      "dev.pampa.pampai" to Row("PampAI", sync("sync.data", "sync.backup"), ask, setOf("calendar.events", "calendar.readonly")),
      "dev.antigravity.classevivaexpressive" to Row("ClasseViva Expressive", sync("sync.data", "sync.backup"), ask),
      "dev.antigravity.fluidtransit" to Row("Fluid Transit", sync("sync.data", "sync.backup"), ask),
      "dev.pampa.fluidweather" to Row("Fluid Weather", sync("sync.data", "sync.backup"), ask),
      "dev.pampa.pampasounds" to Row("Pampa Sounds", sync("sync.data", "sync.backup"), never),
      "com.p2r3.convert" to Row("Universal Converter", emptyMap(), never),
      "dev.pampa.mycloudgallery" to Row("MyCloud Gallery", emptyMap(), never),
      "dev.pampa.fluidify" to Row("Fluidify", sync("sync.backup"), never),
      "dev.pampa.archive" to Row("Pampa Archive", sync("sync.data", "sync.backup"), never),
    )
    // F8.63: Fluid Keyboard e' arrivata dopo M-18 (la sua riga la prova K03KeyboardAccountTest).
    val now = (AppPolicy.DEFAULT - MAIL - "dev.pampa.keyboard").mapValues { (_, e) -> Row(e.name, e.audiences, e.places, e.googleServices) }
    assertEquals(before, now)
    for (e in (AppPolicy.DEFAULT - MAIL).values) assertEquals(e.packageName, emptySet<String>(), e.capabilities)
  }
}
