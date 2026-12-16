package dev.antigravity.fluidengine.account.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class R39FY84AppPolicyTest {
  private val base = "dev.pampa.fluidify"
  private val variant = "$base.e4"

  @Test fun ilContrattoDelServerNonAmmetteE4NeppureInSviluppo() {
    val policy = AppPolicy(devBuild = true)
    assertNull(policy.entryFor(variant))
    assertFalse(policy.allows(variant, "sync", setOf("sync.backup")))
    for (suffix in listOf(".debug", ".dev")) {
      val name = base + suffix
      assertEquals(policy.apps.getValue(base).copy(packageName = name), policy.entryFor(name))
    }
  }

  @Test fun loStorePubblicoNonRiconosceLaVariante() {
    assertNull(AppPolicy().entryFor(variant))
    assertFalse(AppPolicy(devBuild = false).allows(variant, "sync", setOf("sync.backup")))
  }
}
