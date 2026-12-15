package dev.antigravity.fluidengine.account.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class R39FY84AppPolicyTest {
  private val base = "dev.pampa.fluidify"
  private val variant = "$base.e4"

  @Test fun fluidifyDiProvaHaSoloGliStessiAmbitiDellaBase() {
    val policy = AppPolicy(devBuild = true)
    assertEquals(policy.apps.getValue(base).copy(packageName = variant), policy.entryFor(variant))
    assertTrue(policy.allows(variant, "sync", setOf("sync.backup")))
    assertFalse(policy.allows(variant, "sync", setOf("sync.data")))
    assertNull(policy.entryFor("dev.prova.altra.e4"))
  }

  @Test fun loStorePubblicoNonRiconosceLaVariante() {
    assertNull(AppPolicy().entryFor(variant))
    assertFalse(AppPolicy(devBuild = false).allows(variant, "sync", setOf("sync.backup")))
  }
}
