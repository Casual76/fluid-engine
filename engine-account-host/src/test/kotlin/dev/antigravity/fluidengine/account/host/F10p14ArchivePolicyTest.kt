package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import dev.antigravity.fluidengine.account.host.custody.WorkKeyGrant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F10.14 (E-01b di Pampa Archive) · l'archivio nella tabella delle app dello Store: il pubblico `sync` con `sync.data` e
 * `sync.backup`, e niente altro (né luoghi, né persone, né Notes, né il pubblico dello Store). La `.debug` conta solo
 * nello Store di sviluppo, come per le altre app. Che la tabella sia quella del server lo dice già `AppPolicyTest`.
 */
class F10p14ArchivePolicyTest {

  private val policy = AppPolicy()
  private val archive = AppPolicy.ARCHIVE

  @Test
  fun `Pampa Archive e' nella tabella, con sync_data e sync_backup e nient'altro`() {
    assertEquals("dev.pampa.archive", archive)
    val entry = policy.entryFor(archive)!!
    assertEquals("Pampa Archive", entry.name)
    assertEquals(mapOf("sync" to setOf("sync.data", "sync.backup")), entry.audiences)
    assertEquals("i luoghi non li chiede", AppPolicy.Places.NEVER, entry.places)
    assertEquals(emptySet<String>(), entry.googleServices)
  }

  @Test
  fun `accetta i suoi ambiti, uno alla volta, tutti e due, o senza ambiti`() {
    assertTrue(policy.allows(archive, "sync", setOf("sync.data")))
    assertTrue(policy.allows(archive, "sync", setOf("sync.backup")))
    assertTrue(policy.allows(archive, "sync", setOf("sync.data", "sync.backup")))
    assertTrue("senza ambiti valgono tutti quelli ammessi", policy.allows(archive, "sync", emptySet()))
  }

  @Test
  fun `rifiuta gli altri ambiti e gli altri pubblici`() {
    val refused = listOf(
      "sync" to setOf("sync.places"),
      "sync" to setOf("sync.data", "sync.backup", "sync.places"),
      "sync" to setOf("sync.admin"),
      "persone" to setOf("persone"),
      "persone" to emptySet(),
      "notes" to setOf("notes.sync"),
      "account" to setOf("account"),
      "account" to emptySet(),
    )
    for ((audience, scopes) in refused) assertFalse("$audience $scopes", policy.allows(archive, audience, scopes))
  }

  @Test
  fun `la debug e la dev solo nello Store di sviluppo, un nome simile mai`() {
    for (variant in listOf("$archive.debug", "$archive.dev")) {
      assertNull(variant, AppPolicy(devBuild = false).entryFor(variant))
      assertFalse(variant, AppPolicy(devBuild = false).allows(variant, "sync", setOf("sync.data")))
      val dev = AppPolicy(devBuild = true).entryFor(variant)!!
      assertEquals(variant, dev.packageName)
      assertEquals(policy.entryFor(archive)!!.audiences, dev.audiences)
      assertTrue(variant, AppPolicy(devBuild = true).allows(variant, "sync", setOf("sync.data", "sync.backup")))
      assertFalse(variant, AppPolicy(devBuild = true).allows(variant, "sync", setOf("sync.places")))
    }
    assertNull(AppPolicy(devBuild = true).entryFor("dev.pampa.archivex"))
    assertNull(AppPolicy(devBuild = true).entryFor("dev.pampa.archive.beta"))
  }

  @Test
  fun `lo Store tiene pronte le sue due chiavi di lavoro, solo se e' installato`() {
    assertEquals(WorkKeyGrant(archive, setOf(AppKeyPurpose.APP, AppKeyPurpose.BACKUP)), policy.workKeyGrants().single { it.packageName == archive })
    assertEquals(listOf(archive), policy.workKeyGrants(installed = listOf(archive, "com.p2r3.convert")).map { it.packageName })
    assertTrue(policy.workKeyGrants(installed = listOf("dev.pampa.pampai")).none { it.packageName == archive })
  }
}
