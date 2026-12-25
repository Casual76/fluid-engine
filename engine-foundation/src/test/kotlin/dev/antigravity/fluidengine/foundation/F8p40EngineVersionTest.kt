package dev.antigravity.fluidengine.foundation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.40, M-02 (richiesta di Pampa Mail): il ramo 4.0, finche' non ha un tag, ha un numero suo.
 *
 * Un'app agganciata per commit scrive in `engine.properties` la versione che il ramo dichiara, e `engine-doctor.ps1`
 * la confronta con `ENGINE_VERSION` e con `EngineBuild.VERSION`. Fino alla R14 il ramo diceva ancora 3.1.2, piu'
 * vecchio della 3.1.3 che le app avevano gia': il dottore era rosso, e il manifest remoto avrebbe giudicato le app
 * sulla versione sbagliata.
 */
class F8p40EngineVersionTest {

  @Test
  fun `la 4_0_0 sta sopra ogni 3_x e sopra le sue anteprime, e il canale stabile la offre`() {
    val version = EngineBuild.VERSION
    assertTrue("$version non e' dopo l'ultima 3.x", compareVersions(version, "3.99.99") > 0)
    assertTrue("$version viene prima della 4.0.0", compareVersions(version, "4.0.0") >= 0)
    // Chi era agganciato al ramo (`4.0.0-dev`) vede la 4.0.0 come un aggiornamento.
    assertTrue("$version non e' dopo la 4.0.0-dev", compareVersions(version, "4.0.0-dev") > 0)
    assertTrue(isStableVersionNewer("4.0.0", "3.1.3"))
    // Un'anteprima no: il canale stabile non la offre mai a nessuno.
    assertFalse(isStableVersionNewer("4.0.0-dev", "3.1.3"))
  }

  @Test
  fun `il numero e' lo stesso nel file della radice e nella costante`() {
    // Le prove di Gradle girano dalla cartella del modulo: la radice dell'engine e' un livello sopra.
    val file = File("../ENGINE_VERSION")
    assertTrue("non trovo ${file.absolutePath}", file.exists())
    assertEquals(file.readText().trim(), EngineBuild.VERSION)
  }

  @Test
  fun `un manifest remoto che chiede la 3_1_x non manda ad aggiornare il ramo, uno che chiede di piu' si'`() {
    assertEquals(
      EngineCompatibility.OK,
      engineCompatibility(minimumVersion = "3.1.0", recommendedVersion = "3.1.3"),
    )
    // Un'app rimasta sull'anteprima deve aggiornarsi quando il manifest chiede la 4.0.0; chi ha la 4.0.0 no.
    assertEquals(
      EngineCompatibility.UPDATE_REQUIRED,
      engineCompatibility(minimumVersion = "4.0.0", recommendedVersion = null, engineVersion = "4.0.0-dev"),
    )
    assertEquals(
      EngineCompatibility.OK,
      engineCompatibility(minimumVersion = "4.0.0", recommendedVersion = null, engineVersion = "4.0.0"),
    )
  }
}
