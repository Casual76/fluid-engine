package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.WorkKeyGrant
import java.nio.file.Files
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.63 · K-03 della tastiera, la parte dell'Account: Fluid Keyboard nella tabella dello Store (`AppPolicy`) col pubblico
 * `sync`, `sync.data` per i suoi spazi (`keyboard.words`, `keyboard.shortcuts`) e `sync.backup` per le impostazioni;
 * niente luoghi, persone, Notes, Google o Chat. Le due chiavi di lavoro (dell'app e del backup), la `.debug` solo nello
 * Store di sviluppo, e l'aspetto comune che le arriva come a ogni app firmata dallo Store. Che la tabella sia quella del
 * contratto lo dice gia' `AppPolicyTest` (la riga e' anche in `contract/apps.json`).
 */
class K03KeyboardAccountTest {

  private val keyboard = "dev.pampa.keyboard"
  private val policy = AppPolicy()

  @Test
  fun `Fluid Keyboard e' nella tabella con sync_data e sync_backup e nient'altro`() {
    val entry = policy.entryFor(keyboard)!!
    assertEquals("Fluid Keyboard", entry.name)
    assertEquals(mapOf("sync" to setOf("sync.data", "sync.backup")), entry.audiences)
    assertEquals("i luoghi non li chiede", AppPolicy.Places.NEVER, entry.places)
    assertEquals(emptySet<String>(), entry.googleServices)
    assertEquals("niente Chat", emptySet<String>(), entry.capabilities)
  }

  @Test
  fun `i token per gli spazi e per il backup, e nient'altro`() {
    assertTrue(policy.allows(keyboard, "sync", setOf("sync.data")))
    assertTrue(policy.allows(keyboard, "sync", setOf("sync.backup")))
    assertTrue(policy.allows(keyboard, "sync", setOf("sync.data", "sync.backup")))
    val refused = listOf(
      "sync" to setOf("sync.places"),
      "persone" to setOf("persone"),
      "notes" to setOf("notes.sync"),
      "account" to emptySet(),
    )
    for ((audience, scopes) in refused) assertFalse("$audience $scopes", policy.allows(keyboard, audience, scopes))
    for (c in listOf("chat", "chat.files")) assertFalse(c, policy.allowsCapability(keyboard, c))
  }

  @Test
  fun `gli spazi della tastiera sono raccolte valide di sync_data`() {
    // La regola del server (`src/routes/sync.ts`): minuscole, cifre, `_ . -`, al piu' 64; `places` e' dello Store.
    val collection = Regex("^[a-z][a-z0-9_.-]{0,63}$")
    for (space in listOf("keyboard.words", "keyboard.shortcuts")) {
      assertTrue(space, collection.matches(space))
      assertFalse(space, space == "places" || '|' in space)
    }
  }

  @Test
  fun `lo Store tiene pronte le sue due chiavi, solo se e' installata`() {
    assertEquals(WorkKeyGrant(keyboard, setOf(AppKeyPurpose.APP, AppKeyPurpose.BACKUP)), policy.workKeyGrants().single { it.packageName == keyboard })
    assertEquals(listOf(keyboard), policy.workKeyGrants(installed = listOf(keyboard, "com.p2r3.convert")).map { it.packageName })
  }

  @Test
  fun `la debug solo nello Store di sviluppo`() {
    val debug = "$keyboard.debug"
    assertNull(AppPolicy(devBuild = false).entryFor(debug))
    assertFalse(AppPolicy(devBuild = false).allows(debug, "sync", setOf("sync.data")))
    assertTrue(AppPolicy(devBuild = true).allows(debug, "sync", setOf("sync.data", "sync.backup")))
    assertNull(AppPolicy(devBuild = true).entryFor("dev.pampa.keyboardx"))
  }

  @Test
  fun `l'aspetto comune arriva alla tastiera come a ogni app, e la sua eccezione resta sua`() {
    val store = AppearanceStore(Files.createTempDirectory("k03-aspetto").toFile())
    store.setGlobal(mapOf("appearance.mode" to "dark"))
    val seen = store.responseFor(keyboard)
    assertEquals(JsonPrimitive("dark"), seen["global"]!!.jsonObject["appearance.mode"])
    assertEquals(JsonPrimitive(true), seen["followGlobal"])
    store.setException(keyboard, followGlobal = false, override = mapOf("appearance.mode" to "light"))
    assertEquals(JsonPrimitive(false), store.responseFor(keyboard)["followGlobal"])
    assertEquals(JsonPrimitive(true), store.responseFor("dev.pampa.pampanotes")["followGlobal"])
  }
}
