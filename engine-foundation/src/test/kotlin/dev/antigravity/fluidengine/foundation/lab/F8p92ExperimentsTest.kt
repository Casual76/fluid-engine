package dev.antigravity.fluidengine.foundation.lab

import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.EngineManifestParser
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.resolveEngineConfig
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.92 · Le funzioni sperimentali «native»: la scelta salvata e riletta, il default spento, il kill switch remoto che
 * spegne senza perdere la scelta, il nascondere, i requisiti, il flusso, le due lingue e le chiavi per i rapporti.
 */
class F8p92ExperimentsTest {
  private val today = LocalDate.of(2026, 12, 3)

  /** Soloist come lo dichiara Fluidify: solo arm64, con l'avviso e la conferma (le ABI finte di un telefono arm64). */
  private fun soloist(abis: List<String> = listOf("arm64-v8a", "armeabi-v7a")) = FluidExperiment(
    key = "soloist",
    title = "Soloist",
    summary = "Spotify's official player inside Fluidify.",
    summaryItalian = "Il player ufficiale di Spotify dentro Fluidify.",
    warning = "May not work on every phone. Uses your Spotify account.",
    warningItalian = "Può non funzionare su ogni telefono. Usa il tuo account Spotify.",
    requirements = listOf(FluidExperimentRequirement.arm64 { abis }),
    confirmBeforeEnabling = true,
  )

  private val editor = FluidExperiment("nuovo-editor", "New editor", "The 4.1 editor.", titleItalian = "Nuovo editor")

  private fun manifest(flags: String, overrides: String = "{}"): EngineConfig = resolveEngineConfig(
    manifest = EngineManifestParser.parse("""{"engine":{"schema":1,"flags":$flags,"overrides":$overrides}}"""),
    applicationId = "dev.antigravity.fluidify",
    fetchedAtEpochMillis = 1L,
  )

  @Test
  fun `di serie spenta, la scelta si salva e si rilegge al riavvio`() {
    val store = FluidLabStore.inMemory()
    val s = soloist()
    val lab = FluidLab(listOf(s, editor), store, today)
    assertFalse("di serie spenta", lab.isEnabled(s))
    assertEquals(FluidExperimentStatus.Available, lab.status(s))
    lab.setEnabled(s, true)
    assertTrue(lab.isEnabled(s))
    assertEquals(mapOf("soloist" to true), store.readAll())
    // Un processo nuovo sulla stessa memoria: il valore c'è subito, al primo fotogramma, senza aspettare niente.
    val again = FluidLab(listOf(s, editor), store, today)
    assertTrue(again.isEnabled(s))
    assertEquals(listOf("soloist"), again.enabledKeys())
  }

  @Test
  fun `il kill switch remoto spegne e non perde la scelta`() {
    val store = FluidLabStore.inMemory()
    val s = soloist()
    val lab = FluidLab(listOf(s, editor), store, today)
    lab.setEnabled(s, true)
    lab.setEnabled(editor, true)

    lab.applyRemote(manifest("""{"experiment.soloist.off": true}"""))
    assertFalse("spenta da remoto", lab.isEnabled(s))
    assertEquals(FluidExperimentStatus.TurnedOffRemotely, lab.status(s))
    assertTrue("la scelta resta", lab.state.value.isChosen("soloist"))
    assertEquals("la memoria non si tocca", mapOf("soloist" to true, "nuovo-editor" to true), store.readAll())
    assertTrue("le altre funzioni restano", lab.isEnabled(editor))
    assertEquals(1, lab.state.value.enabledCount)
    assertEquals(listOf("nuovo-editor"), lab.enabledKeys())
    // Spenta da remoto non si accende; spegnerla si può.
    lab.setEnabled(s, false)
    lab.setEnabled(s, true)
    assertFalse(lab.state.value.isChosen("soloist"))
    lab.setEnabled(s, true) // non fa niente: non è disponibile
    assertFalse(lab.state.value.isChosen("soloist"))
  }

  @Test
  fun `il flag remoto che torna spento rimette la funzione com'era`() {
    val store = FluidLabStore.inMemory()
    val s = soloist()
    val lab = FluidLab(listOf(s), store, today)
    lab.setEnabled(s, true)
    lab.applyRemote(manifest("""{"experiment.soloist.off": true}"""))
    assertFalse(lab.isEnabled(s))
    // Anche un processo nuovo con lo stesso manifest la vede spenta, con la scelta salvata.
    val restarted = FluidLab(listOf(s), store, today).apply { applyRemote(manifest("""{"experiment.soloist.off": true}""")) }
    assertFalse(restarted.isEnabled(s))
    assertTrue(restarted.state.value.isChosen("soloist"))
    // Il manifest cambia: torna accesa da sola, perché la scelta era accesa.
    restarted.applyRemote(manifest("""{"experiment.soloist.off": false}"""))
    assertTrue(restarted.isEnabled(s))
    // Senza la voce vale il default del flag (non spenta).
    lab.applyRemote(manifest("{}"))
    assertTrue(lab.isEnabled(s))
  }

  @Test
  fun `senza rete come il giorno in cui e' uscita`() {
    val s = soloist()
    val hidden = FluidExperiment("anteprima", "Preview", "Not yet.", hiddenUntilRemote = true)
    val lab = FluidLab(listOf(s, hidden), FluidLabStore.inMemory(mapOf("soloist" to true)), today)
    // Il manifest vuoto di prima del primo fetch: ogni flag vale il default compilato.
    lab.applyRemote(EngineConfig.Fallback)
    assertTrue(lab.isEnabled(s))
    assertEquals(FluidExperimentStatus.Hidden, lab.status(hidden))
    assertEquals(listOf(s), lab.visibleExperiments())
  }

  @Test
  fun `nascosta dal manifest, anche solo per un'app, e mostrata da remoto`() {
    val s = soloist()
    val preview = FluidExperiment("anteprima", "Preview", "Not yet.", hiddenUntilRemote = true)
    val lab = FluidLab(listOf(s, preview), FluidLabStore.inMemory(mapOf("soloist" to true)), today)
    assertEquals("esce nascosta", listOf(s), lab.visibleExperiments())
    assertEquals(FluidExperimentStatus.Hidden, lab.state.value.status("anteprima"))
    // L'override di questa app la mostra; Soloist si nasconde solo per Fluidify.
    lab.applyRemote(
      manifest(
        flags = "{}",
        overrides = """{"dev.antigravity.fluidify":{"flags":{"experiment.anteprima.hidden": false, "experiment.soloist.hidden": true}}}""",
      ),
    )
    assertEquals(listOf(preview), lab.visibleExperiments())
    assertFalse("nascosta non vale", lab.isEnabled(s))
    assertTrue("e la scelta resta", lab.state.value.isChosen("soloist"))
    assertEquals(0, lab.state.value.enabledCount)
  }

  @Test
  fun `i requisiti, arm64 e uno che cambia mentre l'app e' aperta`() {
    val x86 = soloist(abis = listOf("x86_64"))
    val store = FluidLabStore.inMemory(mapOf("soloist" to true))
    val lab = FluidLab(listOf(x86), store, today)
    assertEquals(FluidExperimentStatus.Unavailable, lab.status(x86))
    assertFalse("senza arm64 non vale", lab.isEnabled(x86))
    assertEquals("arm64", lab.state.value.unmet["soloist"]?.key)
    assertEquals("Solo sui telefoni ARM a 64 bit", lab.state.value.unmet["soloist"]?.reason(FluidLanguage.Italian))
    assertEquals("Only on 64-bit ARM phones", lab.state.value.unmet["soloist"]?.reason(FluidLanguage.English))
    assertEquals("la scelta resta", mapOf("soloist" to true), store.readAll())

    var signedIn = false
    val account = FluidExperimentRequirement("account", "Needs an account", "Serve un account") { signedIn }
    val synced = FluidExperiment("sync-nuova", "New sync", "Faster.", requirements = listOf(account))
    val other = FluidLab(listOf(synced), FluidLabStore.inMemory(), today)
    other.setEnabled(synced, true)
    assertFalse("senza account non si accende", other.state.value.isChosen("sync-nuova"))
    signedIn = true
    other.refreshRequirements()
    assertEquals(FluidExperimentStatus.Available, other.status(synced))
    other.setEnabled(synced, true)
    assertTrue(other.isEnabled(synced))
    // Un requisito che lancia vale «manca».
    val broken = FluidExperimentRequirement("rotto", "Broken") { error("boom") }
    assertFalse(broken.isMet())
  }

  @Test
  fun `il manifest spegne anche una funzione al prossimo avvio`() {
    val engine = FluidExperiment("motore-db", "New engine", "The new database.", applies = FluidExperimentApplies.NextLaunch)
    val store = FluidLabStore.inMemory(mapOf("motore-db" to true))
    val lab = FluidLab(listOf(engine), store, today)
    assertTrue(lab.isEnabled(engine))
    lab.applyRemote(manifest("""{"experiment.motore-db.off": true}"""))
    assertFalse("il kill switch vale subito", lab.isEnabled(engine))
    lab.applyRemote(manifest("{}"))
    assertTrue(lab.isEnabled(engine))
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun `il flusso dice il valore subito e poi solo i cambi`() = runTest {
    val s = soloist()
    val lab = FluidLab(listOf(s, editor), FluidLabStore.inMemory(), today)
    val seen = ArrayList<Boolean>()
    val job = launch(UnconfinedTestDispatcher(testScheduler)) { lab.enabled(s).toList(seen) }
    lab.setEnabled(editor, true) // un'altra funzione: niente di nuovo
    lab.setEnabled(s, true)
    lab.applyRemote(manifest("""{"experiment.soloist.off": true}"""))
    lab.applyRemote(manifest("""{"experiment.soloist.off": true, "altro": true}""")) // stesso valore
    lab.applyRemote(manifest("{}"))
    job.cancel()
    assertEquals(listOf(false, true, false, true), seen)
  }

  @Test
  fun `le due lingue, con l'italiano solo dove c'e'`() {
    val s = soloist()
    assertEquals("Soloist", s.title(FluidLanguage.Italian))
    assertEquals("Il player ufficiale di Spotify dentro Fluidify.", s.summary(FluidLanguage.Italian))
    assertEquals("Spotify's official player inside Fluidify.", s.summary(FluidLanguage.English))
    assertEquals("May not work on every phone. Uses your Spotify account.", s.warning(FluidLanguage.English))
    assertEquals("Nuovo editor", editor.title(FluidLanguage.Italian))
    assertEquals("New editor", editor.title(FluidLanguage.English))
    // Una funzione dichiarata come in F8.24 (in italiano, senza traduzioni) resta com'era in ogni lingua.
    val old = FluidExperiment("vecchia", "Anteprime grandi", "Le anteprime grandi.")
    assertEquals("Anteprime grandi", old.title(FluidLanguage.English))
    assertNull(old.warning(FluidLanguage.Italian))
    assertFalse(old.confirmBeforeEnabling)
    assertTrue(s.confirmBeforeEnabling)
  }

  @Test
  fun `i flag remoti di una funzione hanno un nome fisso`() {
    val s = soloist()
    assertEquals("experiment.soloist.off", s.offFlag.key)
    assertFalse(s.offFlag.default)
    assertEquals("experiment.soloist.hidden", s.hiddenFlag.key)
    assertFalse(s.hiddenFlag.default)
    assertTrue(FluidExperiment("x", "X", "x", hiddenUntilRemote = true).hiddenFlag.default)
  }
}
