package dev.antigravity.fluidengine.foundation.lab

import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.98 · Le dichiarazioni con le parole nelle risorse dell'app, la parte senza `Context` (la lettura nelle lingue vera è
 * in `F8p98ExperimentLanguagesUiTest` del sample, con risorse e Robolectric): cosa resta nell'oggetto, e che le
 * dichiarazioni a stringhe di prima non cambiano.
 */
class F8p98ExperimentTextsTest {
  private val today = LocalDate.of(2026, 12, 4)

  @Test
  fun `una funzione a risorse tiene gli id e si riconosce dalla chiave`() {
    val s = FluidExperiment(
      key = "soloist",
      titleRes = 11,
      summaryRes = 12,
      warningRes = 13,
      groupRes = 14,
      requirements = listOf(FluidExperimentRequirement.arm64(15) { listOf("x86_64") }),
      confirmBeforeEnabling = true,
    )
    assertEquals(listOf(11, 12, 13, 14), listOf(s.titleRes, s.summaryRes, s.warningRes, s.groupRes))
    assertTrue(s.confirmBeforeEnabling)
    // Senza Context non ci sono parole da dare: il nome è la chiave, il resto è vuoto.
    for (language in FluidLanguage.entries) {
      assertEquals("soloist", s.title(language))
      assertEquals("", s.summary(language))
      assertNull(s.warning(language))
    }
    val requirement = s.requirements.single()
    assertEquals("arm64", requirement.key)
    assertEquals(15, requirement.reasonRes)
    assertEquals("", requirement.reason(FluidLanguage.Italian))
    val lab = FluidLab(listOf(s), FluidLabStore.inMemory(), today)
    assertEquals(FluidExperimentStatus.Unavailable, lab.status(s))
    assertEquals(15, lab.state.value.unmet.getValue("soloist").reasonRes)
  }

  @Test
  fun `una funzione a risorse si accende e nei rapporti è la chiave`() {
    val s = FluidExperiment(key = "soloist", titleRes = 11, summaryRes = 12)
    assertEquals(0, s.warningRes)
    assertEquals(0, s.groupRes)
    val lab = FluidLab(listOf(s), FluidLabStore.inMemory(), today)
    lab.setEnabled(s, true)
    assertTrue(lab.isEnabled(s))
    assertEquals(listOf("soloist"), lab.enabledKeys())
  }

  @Test
  fun `le risorse di titolo e riassunto servono tutte e due`() {
    assertThrows(IllegalArgumentException::class.java) { FluidExperiment(key = "soloist", titleRes = 0, summaryRes = 12) }
    assertThrows(IllegalArgumentException::class.java) { FluidExperiment(key = "soloist", titleRes = 11, summaryRes = 0) }
  }

  @Test
  fun `un requisito a risorse si controlla come gli altri`() {
    var account = false
    val needs = FluidExperimentRequirement("account", 21) { account }
    assertEquals(21, needs.reasonRes)
    assertTrue(!needs.isMet())
    account = true
    assertTrue(needs.isMet())
    assertEquals(22, FluidExperimentRequirement.arm64(22).reasonRes)
  }

  @Test
  fun `le dichiarazioni a stringhe restano com'erano`() {
    val s = FluidExperiment("soloist", "Soloist", "Official player.", "Playback", summaryItalian = "Il player ufficiale.")
    assertEquals(0, s.titleRes)
    assertEquals(0, s.summaryRes)
    assertEquals(0, s.warningRes)
    assertEquals(0, s.groupRes)
    assertEquals("Official player.", s.summary(FluidLanguage.English))
    assertEquals("Il player ufficiale.", s.summary(FluidLanguage.Italian))
    assertEquals("Playback", s.group)
    val named = FluidExperimentRequirement("account", "Needs an account", "Serve un account") { false }
    assertEquals(0, named.reasonRes)
    assertEquals("Serve un account", named.reason(FluidLanguage.Italian))
    assertEquals("Only on 64-bit ARM phones", FluidExperimentRequirement.Arm64.reason(FluidLanguage.English))
    assertEquals("Solo sui telefoni ARM a 64 bit", FluidExperimentRequirement.Arm64.reason(FluidLanguage.Italian))
    assertEquals(0, FluidExperimentRequirement.arm64 { listOf("arm64-v8a") }.reasonRes)
  }
}
