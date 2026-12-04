package dev.antigravity.fluidengine.sample.novita

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackDraft
import dev.antigravity.fluidengine.feedback.FluidFeedbackFile
import dev.antigravity.fluidengine.feedback.FluidFeedbackGitHub
import dev.antigravity.fluidengine.feedback.FluidFeedbackInfo
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabLabelResources
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabLabels
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabPage
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.fluid.lab.fluidExperimentsSection
import dev.antigravity.fluidengine.ui.fluid.lab.fluidLabLabels
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.98 (FY-05 di Fluidify) · Le funzioni sperimentali nelle lingue dell'app: una funzione e le parole della sezione dalle
 * **risorse dell'app** (le risorse di prova in `sample/src/debug/res`, in inglese, italiano, tedesco e turco). La lingua è
 * quella del telefono, col qualificatore di Robolectric. Si controlla quello che si vede e quello che riceve TalkBack, il
 * ripiego di una lingua senza risorse, le parole di serie dell'engine invariate e la chiave nelle segnalazioni. Le catture
 * stanno in `sample/build/f8-98-catture/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w400dp-h900dp-xhdpi")
class F8p98ExperimentLanguagesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app: Context = ApplicationProvider.getApplicationContext()

  private val words = FluidLabLabelResources(
    nextLaunch = R.string.f8p98_next_launch,
    cancel = R.string.f8p98_cancel,
    rowTitle = R.string.f8p98_row_title,
    rowNone = R.string.f8p98_row_none,
    rowSome = R.plurals.f8p98_row_some,
    sectionTitle = R.string.f8p98_section_title,
    sectionFootnote = R.string.f8p98_section_footnote,
    experimentalBadge = R.string.f8p98_experimental,
    turnedOffRemotely = R.string.f8p98_turned_off,
    unavailable = R.string.f8p98_unavailable,
    confirmTitle = R.string.f8p98_confirm_title,
    confirmDefault = R.string.f8p98_confirm_default,
    confirmTurnOn = R.string.f8p98_turn_on,
  )

  /** Soloist con le parole nelle risorse, come la ricetta della scheda. */
  private fun soloist(arm64: Boolean = true) = FluidExperiment(
    key = "soloist",
    titleRes = R.string.f8p98_soloist_title,
    summaryRes = R.string.f8p98_soloist_summary,
    warningRes = R.string.f8p98_soloist_warning,
    groupRes = R.string.f8p98_group,
    requirements = listOf(
      FluidExperimentRequirement.arm64(R.string.f8p98_needs_arm64) { listOf(if (arm64) "arm64-v8a" else "x86_64") },
    ),
    confirmBeforeEnabling = true,
  )

  private fun lab(vararg experiments: FluidExperiment = arrayOf(soloist())): FluidLab =
    FluidLab(experiments.toList(), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 4))

  /** La lingua scelta «dentro l'app» (nulla: quella del telefono), per il cambio senza ricreare l'attività. */
  private var appLanguage by mutableStateOf<String?>(null)

  private fun context(language: String): Context = app.createConfigurationContext(
    Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
  )

  private fun show(lab: FluidLab, appWords: Boolean = true, page: Boolean = false) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        val phoneContext = LocalContext.current
        val phoneConfiguration = LocalConfiguration.current
        val chosen = appLanguage?.let(::context)
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalContext provides (chosen ?: phoneContext),
          LocalConfiguration provides (chosen?.resources?.configuration ?: phoneConfiguration),
        ) {
          Box(Modifier.fillMaxSize()) {
            val labels = if (appWords) fluidLabLabels(words) else null
            if (page) {
              FluidLabPage(lab, onBack = {}, labels = checkNotNull(labels))
            } else {
              FluidScreen(title = "Fluidify", onBack = {}) { fluidExperimentsSection(lab, labels = labels) }
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    settle()
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun config(key: String = "soloist") = compose.onNodeWithTag(FluidLabTags.experiment(key)).fetchSemanticsNode().config

  /** Il nome che riceve TalkBack. */
  private fun spokenName(key: String = "soloist"): List<String> =
    config(key).getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()

  /** Tutto quello che TalkBack dice della riga. */
  private fun spoken(key: String = "soloist"): String =
    config(key).getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

  private fun exists(text: String): Boolean = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  private fun tap(key: String = "soloist") {
    compose.onNodeWithTag(FluidLabTags.experiment(key)).performClick()
    settle()
  }

  private fun press(text: String) {
    compose.onNodeWithText(text).performClick()
    compose.mainClock.advanceTimeBy(1_000)
    settle()
  }

  private fun capture(name: String) {
    fun copy(): Bitmap {
      settle()
      val window = compose.activity.window
      val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      return image
    }
    // Un disegno a perdere prima (il primo può uscire vuoto), poi l'orologio fermo, poi la cattura.
    copy()
    compose.mainClock.advanceTimeBy(2_000)
    val image = copy()
    val dir = File("build/f8-98-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.98 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  @Test
  fun tedesco_funzioneSezioneEConfermaNellaLingua() {
    val lab = lab()
    show(lab)
    assertTrue(exists("EXPERIMENTELLE FUNKTIONEN"))
    assertTrue(exists("Noch nicht fertige Funktionen: Du kannst sie jederzeit ausschalten."))
    assertEquals(listOf("Soloist-Player"), spokenName())
    assertEquals(
      "Soloist-Player, Experimentell, Spielt Spotify mit Soloist, dem eigenen Player von Spotify.\n" +
        "Funktioniert vielleicht nicht auf jedem Handy und nutzt dein Spotify-Konto.",
      spoken(),
    )
    capture("de-sezione.png")
    tap()
    assertTrue(exists("„Soloist-Player“ einschalten?"))
    assertTrue("l'avviso nella conferma", exists("Funktioniert vielleicht nicht auf jedem Handy und nutzt dein Spotify-Konto."))
    assertTrue(exists("Abbrechen"))
    capture("de-conferma.png")
    press("Einschalten")
    assertEquals(listOf("soloist"), lab.enabledKeys())
    assertEquals(ToggleableState.On, config().getOrNull(SemanticsProperties.ToggleableState))
  }

  @Test
  @Config(qualifiers = "tr-w400dp-h900dp-xhdpi")
  fun turco_testiELaIPuntataNelTitolo() {
    show(lab())
    // In turco il maiuscolo di «i» è «İ»: «ÖZELLİKLER», non «ÖZELLIKLER».
    assertTrue(exists("DENEYSEL ÖZELLİKLER"))
    assertEquals(listOf("Soloist oynatıcı"), spokenName())
    assertEquals(
      "Soloist oynatıcı, Deneysel, Spotify'ı, Spotify'ın kendi oynatıcısı Soloist ile çalar.\n" +
        "Her telefonda çalışmayabilir ve Spotify hesabınızı kullanır.",
      spoken(),
    )
    capture("tr-sezione.png")
    tap()
    assertTrue(exists("“Soloist oynatıcı” açılsın mı?"))
    assertTrue(exists("Her telefonda çalışmayabilir ve Spotify hesabınızı kullanır."))
    assertTrue(exists("İptal"))
    capture("tr-conferma.png")
    press("Aç")
    assertEquals(ToggleableState.On, config().getOrNull(SemanticsProperties.ToggleableState))
  }

  @Test
  @Config(qualifiers = "tr-w400dp-h900dp-xhdpi")
  fun turco_requisitoMancanteESpentaDaRemoto() {
    val lab = lab(soloist(arm64 = false))
    show(lab)
    assertTrue(spoken(), spoken().endsWith("\nBu telefonda kullanılamıyor · Yalnızca 64 bit ARM telefonlarda"))
    assertTrue(config().getOrNull(SemanticsProperties.Disabled) != null)
  }

  @Test
  fun tedesco_spentaDaRemoto() {
    val lab = lab()
    lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true)))
    show(lab)
    assertTrue(spoken(), spoken().endsWith("\nVom Entwickler vorerst ausgeschaltet"))
  }

  @Test
  @Config(qualifiers = "ja-w400dp-h900dp-xhdpi")
  fun linguaSenzaRisorse_lIngleseDellApp() {
    show(lab())
    assertTrue(exists("EXPERIMENTS"))
    assertEquals(listOf("Soloist player"), spokenName())
    assertEquals(
      "Soloist player, Beta, Plays Spotify with Soloist, Spotify's own player.\n" +
        "May not work on every phone, and uses your Spotify account.",
      spoken(),
    )
    tap()
    assertTrue(exists("Switch on Soloist player?"))
    assertTrue(exists("Not now"))
    assertTrue(exists("Switch on"))
  }

  @Test
  fun senzaLeParoleDellApp_restanoQuelleDellEngine() {
    // La funzione ha le risorse, la sezione no: le parole della sezione sono quelle di serie (in tedesco, l'inglese).
    show(lab(), appWords = false)
    assertTrue(exists("EXPERIMENTAL FEATURES"))
    assertEquals(listOf("Soloist-Player"), spokenName())
    assertTrue(spoken(), spoken().startsWith("Soloist-Player, Experimental, Spielt Spotify"))
  }

  @Test
  @Config(qualifiers = "tr-w400dp-h900dp-xhdpi")
  fun turco_leParoleDellEngineNonPrendonoLaIPuntata() {
    show(lab(), appWords = false)
    assertTrue("l'inglese di serie resta com'era", exists("EXPERIMENTAL FEATURES"))
  }

  @Test
  @Config(qualifiers = "it-w400dp-h900dp-xhdpi")
  fun italiano_dichiarazioniDiPrimaInvariate() {
    show(lab(F8p92Experiments.Lyrics), appWords = false)
    assertTrue(exists("FUNZIONI SPERIMENTALI"))
    assertEquals(listOf("Testi sincronizzati"), spokenName("testi-sincronizzati"))
    assertEquals("Testi sincronizzati, Sperimentale, Il testo segue la canzone, riga per riga.", spoken("testi-sincronizzati"))
  }

  @Test
  @Config(qualifiers = "en-w400dp-h900dp-xhdpi")
  fun inglese_dichiarazioniDiPrimaInvariate() {
    show(lab(F8p92Experiments.Lyrics), appWords = false)
    assertTrue(exists("EXPERIMENTAL FEATURES"))
    assertEquals("Synced lyrics, Experimental, The lyrics follow the song, line by line.", spoken("testi-sincronizzati"))
  }

  @Test
  fun linguaCambiataDentroLApp_stessoLaboratorio() {
    show(lab())
    assertEquals(listOf("Soloist-Player"), spokenName())
    appLanguage = "tr"
    settle()
    assertEquals(listOf("Soloist oynatıcı"), spokenName())
    assertTrue(exists("DENEYSEL ÖZELLİKLER"))
    appLanguage = "it"
    settle()
    assertEquals(listOf("Player Soloist"), spokenName())
    assertTrue(exists("ESPERIMENTI"))
  }

  @Test
  @Config(qualifiers = "tr-w400dp-h900dp-xhdpi")
  fun paginaLaboratorio_ilGruppoNellaLingua() {
    val written = FluidExperiment("interfaccia", "Old one", "Declared with strings.", group = "Interface")
    show(lab(soloist(), written), page = true)
    assertTrue(exists("DİNLEME"))
    assertEquals(listOf("Soloist oynatıcı"), spokenName())
    // Un gruppo scritto nel codice resta com'era: niente «İ» in una parola inglese.
    assertTrue(exists("INTERFACE"))
  }

  @Test
  fun laStessaDichiarazioneSiLeggeInOgniLingua() {
    // Le parole si risolvono quando si leggono: lo stesso oggetto, Context diversi.
    val s = soloist(arm64 = false)
    assertEquals("Soloist-Player", s.title(context("de")))
    assertEquals("Soloist oynatıcı", s.title(context("tr")))
    assertEquals("Player Soloist", s.title(context("it")))
    assertEquals("Soloist player", s.title(context("ja")))
    // Con le risorse conta la lingua del Context, non quella delle parole dell'engine.
    assertEquals("Soloist-Player", s.title(context("de"), FluidLanguage.English))
    assertEquals("Wiedergabe", s.group(context("de")))
    assertEquals("Yalnızca 64 bit ARM telefonlarda", s.requirements.single().reason(context("tr")))

    val german = FluidLabLabels.fromResources(context("de"), words)
    assertEquals("Experimentelle Funktionen", german.sectionTitle)
    assertEquals("1 Funktion an", german.rowSome(1))
    assertEquals("3 Funktionen an", german.rowSome(3))
    assertEquals("„Soloist“ einschalten?", german.confirmTitle("Soloist"))
    // Le voci che l'app non dà restano quelle dell'engine: in tedesco l'inglese, in italiano l'italiano.
    assertEquals(FluidLabLabels.english().resetAll, german.resetAll)
    assertEquals(FluidLabLabels().resetAll, FluidLabLabels.fromResources(context("it"), words).resetAll)
    // Senza nessun id sono esattamente le parole di prima.
    assertEquals("Experimental features", FluidLabLabels.fromResources(context("de"), FluidLabLabelResources()).sectionTitle)
    assertEquals("Funzioni sperimentali", FluidLabLabels.fromResources(context("it"), FluidLabLabelResources()).sectionTitle)
  }

  @Test
  fun segnalazione_nomeNellaLinguaEChiaveStabile() {
    val s = soloist()
    val lab = lab(s).apply { setEnabled(s, true) }
    val info = FluidFeedbackInfo.collect(
      app, FluidFeedbackConfig("Fluidify", FluidFeedbackGitHub("Casual76", "Fluidify")), lab = lab, diagnostics = null,
    )
    assertEquals(listOf("Soloist-Player"), info.experiments)
    assertEquals(listOf("soloist"), info.experimentKeys)
    val readme = FluidFeedbackFile.readme(FluidFeedbackDraft(description = "Geht nicht"), info)
    assertTrue(readme, readme.contains("- Soloist-Player (soloist)"))
  }
}
