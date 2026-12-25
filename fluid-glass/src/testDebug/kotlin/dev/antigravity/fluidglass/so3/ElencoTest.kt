package dev.antigravity.fluidglass.so3

import dev.antigravity.fluidglass.aspetto.appLicences
import dev.antigravity.fluidglass.aspetto.engineRole
import dev.antigravity.fluidglass.engine.FineData
import dev.antigravity.fluidglass.engine.familyName
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * I dati della fine contro il repository, contati in un altro modo da come li conta `fine.gradle`: se il catalogo cambia e la risorsa no,
 * si cade qui. Le prove girano nella cartella del modulo: il repository e' quella sopra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it")
class ElencoTest {
  private val root = File("..").canonicalFile
  private val context get() = RuntimeEnvironment.getApplication()
  private val data: FineData get() = checkNotNull(FineData.load(context)) { "manca assets/fine/dati.json: fine.gradle non applicato" }

  /** I composable Fluid di engine-ui, sezione per sezione, senza espressioni regolari sulla riga intera. */
  private fun catalog(): Set<String> {
    val files = File(root, "docs/riferimento/api").listFiles { f -> f.extension == "md" }!!
    assertTrue("catalogo vuoto", files.size > 20)
    return files.flatMap { file ->
      file.readText().replace("\r\n", "\n").split("\n## ").drop(1)
        .filter { it.lineSequence().first().contains("`engine-ui/") }
        .flatMap { section -> section.lineSequence().filter { it.startsWith("- `@Composable fun ") }.toList() }
        .map { line ->
          var rest = line.removePrefix("- `@Composable fun ")
          if (rest.startsWith("<")) rest = rest.substringAfter("> ")
          rest.substringBefore("(")
        }
        .filter { it.startsWith("Fluid") && it.all { c -> c.isLetterOrDigit() || c == '_' } }
    }.toSet()
  }

  @Test fun `famiglie e nomi sono quelli del catalogo dell'API`() {
    val names = data.families.flatMap { it.components }
    assertEquals("doppioni", names.size, names.toSet().size)
    assertEquals(catalog(), names.toSet())
    assertEquals(catalog().size, data.total)
    println("ELENCO: ${data.total} componenti in ${data.families.size} famiglie: ${data.families.map { it.key to it.components.size }}")
  }

  @Test fun `ogni famiglia del catalogo ha un nome nelle due lingue`() {
    for (family in data.families) assertNotNull("la famiglia «${family.key}» (${family.title}) non ha un nome tradotto", familyName(family.key))
  }

  @Test fun `versione, Android minimo, licenza e indirizzi vengono dal repository`() {
    assertEquals(File(root, "ENGINE_VERSION").readText().trim(), data.version)
    val floor = Regex("""minSdk\s*:\s*Math\.max\((\d+)""").find(File(root, "versions.gradle").readText())!!.groupValues[1].toInt()
    assertEquals(26, floor); assertEquals("8", data.minAndroid)
    assertEquals("GPL-3.0", data.licence)
    assertTrue(File(root, "README.md").readText().contains("GPL-3.0"))
    val manifest = File(root, "manifest.json").readText()
    val owner = Regex(""""repoOwner":\s*"([^"]+)"""").find(manifest)!!.groupValues[1]
    val repo = Regex(""""repoName":\s*"([^"]+)"""").find(manifest)!!.groupValues[1]
    assertEquals("https://github.com/$owner/$repo", data.repository)
    assertEquals("https://github.com/$owner/$repo/blob/main/docs/01-integrazione.md", data.documentation)
    assertTrue(File(root, "docs/01-integrazione.md").exists())
    val store = File(root, "engine-account/src/main/kotlin/dev/antigravity/fluidengine/account/PampaStoreLinks.kt").readText()
    assertTrue("lo Store e' PampaStoreLinks.DOWNLOAD_PAGE", store.contains("const val DOWNLOAD_PAGE: String = \"${data.store}\""))
    // Agganciati al tag della versione, non a `main`. Il tag si chiama come lo dice la guida, che e' come lo crea `engine-release.ps1`.
    assertEquals(listOf("git submodule add ${data.repository} engine", "git -C engine checkout engine-${data.version}", "git add engine"), data.cloneCommand.lines())
    assertTrue("il tag si chiama cosi'", Regex("""git checkout engine-\d+\.\d+\.\d+""").containsMatchIn(File(root, "docs/01-integrazione.md").readText()))
    val script = data.wireCommand.substringAfter("-File engine/").substringBefore(" ")
    assertTrue("lo script dell'installazione non c'e': $script", File(root, script).exists())
    assertTrue("e accetta -AppRoot", File(root, script).readText().contains("\$AppRoot"))
  }

  @Test fun `le licenze dicono l'engine, quello che porta e il carattere`() {
    val licences = appLicences(context.resources, data.repository)
    val names = licences.map { it.name }
    for (wanted in FluidEngineLicenses.map { it.name } + listOf("Fluid Engine", "Gabarito", "liquid-glass", "Protocol Buffers")) assertTrue("manca $wanted", wanted in names)
    assertTrue(licences.all { it.role.isNotBlank() && it.url.startsWith("https://") && it.licence.isNotBlank() })
  }

  @Test @Config(qualifiers = "en") fun `in inglese le righe dei crediti dell'engine sono inglesi`() {
    for (licence in FluidEngineLicenses) assertNotNull("manca la riga inglese di ${licence.name}", engineRole(licence.name))
    val shown = appLicences(context.resources, "https://example.invalid")
    for (licence in FluidEngineLicenses) assertTrue(licence.name, shown.first { it.name == licence.name }.role != licence.role)
  }
}
