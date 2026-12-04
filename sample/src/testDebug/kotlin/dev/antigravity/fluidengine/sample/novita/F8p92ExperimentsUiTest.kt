package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentRequirement
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.92 · La sezione «Funzioni sperimentali» nella scena della galleria (le impostazioni di una Fluidify finta): le righe
 * con l'etichetta e un interruttore per TalkBack, la conferma prima di accendere Soloist, il kill switch remoto che spegne
 * senza perdere la scelta, la funzione nascosta e quella senza il requisito, il testo grande, «Riduci movimento», l'inglese,
 * e le catture in chiaro e scuro in `sample/build/f8-92-catture/` (si guardano al PC, nessun dispositivo; `PixelCopy` come
 * in `F8p78SharedAppearanceUiTest`).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p92ExperimentsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val soloistKey = "soloist"

  /** Il Laboratorio della scena, su un telefono arm64 finto (o no, con [arm64] falso). */
  private fun lab(arm64: Boolean = true, store: FluidLabStore = FluidLabStore.inMemory()): FluidLab {
    val abis = if (arm64) listOf("arm64-v8a", "armeabi-v7a") else listOf("x86_64")
    return FluidLab(F8p92Experiments.all(FluidExperimentRequirement.arm64 { abis }), store, LocalDate.of(2026, 12, 3))
  }

  // `setContent` si chiama una volta sola per prova: i cambi (tema, testo, Laboratorio) passano da qui.
  private var shownLab by mutableStateOf<FluidLab?>(null)
  private var shownTheme by mutableStateOf(ThemeMode.LIGHT)
  private var shownFontScale by mutableStateOf(1f)
  private var started = false

  private fun show(
    lab: FluidLab,
    theme: ThemeMode = ThemeMode.LIGHT,
    fontScale: Float = 1f,
    reduced: Boolean = false,
  ) {
    shownLab = lab
    shownTheme = theme
    shownFontScale = fontScale
    if (!started) {
      started = true
      compose.setContent {
        FluidTheme(settings = EngineSettings(themeMode = shownTheme), systemBars = false) {
          val host = rememberFluidGlassModalHostState()
          val density = LocalDensity.current
          CompositionLocalProvider(
            LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
            LocalFluidGlassModalHostState provides host,
            LocalDensity provides Density(density.density, shownFontScale),
          ) {
            Box(Modifier.fillMaxSize()) {
              shownLab?.let { key(it) { F8p92ExperimentsScene(onBack = {}, lab = it) } }
              FluidGlassModalHost(state = host, backdrop = null)
            }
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

  private fun row(key: String): SemanticsNodeInteraction = compose.onNodeWithTag(FluidLabTags.experiment(key))

  private fun config(key: String) = row(key).fetchSemanticsNode().config

  private fun description(key: String): String =
    config(key).getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

  private fun toggle(key: String): ToggleableState? = config(key).getOrNull(SemanticsProperties.ToggleableState)

  private fun isDisabled(key: String): Boolean = config(key).getOrNull(SemanticsProperties.Disabled) != null

  private fun exists(text: String): Boolean = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  /** Il titolo di una sezione: `FluidSectionHeader` lo scrive in maiuscolo. */
  private fun header(text: String): Boolean =
    compose.onAllNodesWithText(text, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()

  /** La finestra com'è disegnata adesso, con `PixelCopy`. */
  private fun copyWindow(): Bitmap {
    settle()
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun capture(name: String) {
    // Un disegno a perdere prima (il primo può uscire vuoto), poi l'orologio fermo, poi la cattura.
    copyWindow()
    compose.mainClock.advanceTimeBy(2_000)
    val image = copyWindow()
    val dir = File("build/f8-92-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.92 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  @Test
  fun sezione_righeEtichettaETalkBack() {
    show(lab())
    assertTrue("il titolo della sezione", header("Funzioni sperimentali"))
    for (key in listOf(soloistKey, "testi-sincronizzati", "coda-condivisa")) {
      val node = config(key)
      // TalkBack: un interruttore solo, col nome, e «Sperimentale» e il resto nella descrizione.
      assertEquals(key, Role.Switch, node.getOrNull(SemanticsProperties.Role))
      assertEquals(key, ToggleableState.Off, toggle(key))
      assertTrue(description(key), description(key).contains("Sperimentale"))
    }
    assertEquals(listOf("Soloist"), config(soloistKey).getOrNull(SemanticsProperties.Text)?.map { it.text })
    assertTrue(description(soloistKey), description(soloistKey).contains("Può non funzionare su ogni telefono"))
    assertTrue(description("testi-sincronizzati"), description("testi-sincronizzati").startsWith("Testi sincronizzati, Sperimentale, "))
    // Una funzione senza conferma si accende col dito.
    row("testi-sincronizzati").performClick()
    settle()
    assertEquals(ToggleableState.On, toggle("testi-sincronizzati"))
  }

  @Test
  fun conferma_annullaNonAccendeAccendiSi() {
    val lab = lab()
    show(lab)
    row(soloistKey).performClick()
    settle()
    assertTrue("l'avviso prima di accendere", exists("Accendere «Soloist»?"))
    assertTrue(exists("Può non funzionare su ogni telefono, e usa il tuo account Spotify."))
    assertFalse("prima della conferma non cambia niente", lab.isEnabled(F8p92Experiments.soloist()))
    compose.onNodeWithText("Annulla").performClick()
    compose.mainClock.advanceTimeBy(1_000)
    settle()
    assertFalse(lab.isEnabled(F8p92Experiments.soloist()))
    assertEquals(ToggleableState.Off, toggle(soloistKey))

    row(soloistKey).performClick()
    settle()
    compose.onNodeWithText("Accendi").performClick()
    compose.mainClock.advanceTimeBy(1_000)
    settle()
    assertTrue(lab.isEnabled(F8p92Experiments.soloist()))
    assertEquals(ToggleableState.On, toggle(soloistKey))
    // Spegnere non chiede niente.
    row(soloistKey).performClick()
    settle()
    assertFalse(exists("Accendere «Soloist»?"))
    assertFalse(lab.isEnabled(F8p92Experiments.soloist()))
  }

  @Test
  fun killSwitch_spegneSenzaPerdereLaScelta() {
    val store = FluidLabStore.inMemory()
    val lab = lab(store = store)
    lab.setEnabled(F8p92Experiments.soloist(), true)
    show(lab)
    assertEquals(ToggleableState.On, toggle(soloistKey))
    compose.onNodeWithTag(F8p92Tags.KillSoloist).performScrollTo().performClick()
    settle()
    row(soloistKey).performScrollTo()
    assertEquals(FluidExperimentStatus.TurnedOffRemotely, lab.state.value.status(soloistKey))
    assertEquals(ToggleableState.Off, toggle(soloistKey))
    assertTrue("non si tocca", isDisabled(soloistKey))
    assertTrue(description(soloistKey), description(soloistKey).contains("Spenta per ora dallo sviluppatore"))
    assertEquals("la scelta resta salvata", mapOf(soloistKey to true), store.readAll())
    row(soloistKey).performClick()
    settle()
    assertFalse(exists("Accendere «Soloist»?"))
    capture("it-chiaro-spenta-da-remoto.png")
    // Il flag torna spento: Soloist torna accesa, com'era.
    compose.onNodeWithTag(F8p92Tags.KillSoloist).performScrollTo().performClick()
    settle()
    row(soloistKey).performScrollTo()
    assertEquals(ToggleableState.On, toggle(soloistKey))
    assertFalse(isDisabled(soloistKey))
  }

  @Test
  fun nascostaERequisitoMancante() {
    val lab = lab(arm64 = false)
    show(lab)
    // Senza arm64 Soloist c'è, spenta, e dice perché; la coda condivisa chiede un account.
    assertTrue(isDisabled(soloistKey))
    assertTrue(description(soloistKey), description(soloistKey).contains("Non disponibile su questo telefono · Solo sui telefoni ARM a 64 bit"))
    assertTrue(isDisabled("coda-condivisa"))
    assertTrue(description("coda-condivisa"), description("coda-condivisa").contains("Serve un Account Pampa"))
    // Nascosta dal file remoto: la riga sparisce, la sezione resta per le altre.
    compose.onNodeWithTag(F8p92Tags.HideLyrics).performScrollTo().performClick()
    settle()
    assertTrue(compose.onAllNodesWithTag(FluidLabTags.experiment("testi-sincronizzati")).fetchSemanticsNodes().isEmpty())
    assertTrue(header("Funzioni sperimentali"))
  }

  @Test
  fun tutteNascosteNienteSezione() {
    val lab = FluidLab(listOf(F8p92Experiments.Lyrics), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 3))
    show(lab)
    assertTrue(header("Funzioni sperimentali"))
    compose.onNodeWithTag(F8p92Tags.HideLyrics).performScrollTo().performClick()
    settle()
    assertFalse("senza funzioni visibili la sezione non c'è", header("Funzioni sperimentali"))
    assertTrue(compose.onAllNodesWithTag(FluidLabTags.Section).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun testoGrande_righeIntereEInterruttoreDentro() {
    show(lab())
    val normal = row(soloistKey).fetchSemanticsNode().boundsInRoot
    show(lab(), fontScale = 2f)
    val big = row(soloistKey).fetchSemanticsNode().boundsInRoot
    val root = compose.onAllNodesWithTag(F8p92Tags.Screen).fetchSemanticsNodes().first().boundsInRoot
    assertTrue("col testo al 200% la riga cresce ($normal → $big)", big.height > normal.height * 1.4f)
    assertTrue("e non esce dallo schermo ($big in $root)", big.right <= root.right + 0.5f && big.left >= root.left - 0.5f)
    // TalkBack legge tutto anche così: niente si perde nei puntini.
    assertTrue(description(soloistKey).contains("Il player ufficiale di Spotify dentro Fluidify, al posto di quello di serie."))
    capture("it-chiaro-testo-200.png")
  }

  @Test
  fun riduciMovimento_interruttoreSubito() {
    val lab = lab()
    show(lab, reduced = true)
    row("testi-sincronizzati").performClick()
    settle()
    assertTrue(lab.isEnabled(F8p92Experiments.Lyrics))
  }

  @Test
  fun catture_chiaroEScuro() {
    show(lab())
    capture("it-chiaro.png")
    show(lab(), theme = ThemeMode.DARK)
    capture("it-scuro.png")
    row(soloistKey).performClick()
    settle()
    assertNotNull(compose.onAllNodesWithText("Accendere «Soloist»?").fetchSemanticsNodes().firstOrNull())
    capture("it-scuro-conferma.png")
  }

  @Test
  @Config(qualifiers = "en-w400dp-h900dp-xhdpi")
  fun inglese_leParoleDelTelefono() {
    show(lab())
    assertTrue(header("Experimental features"))
    assertTrue(description(soloistKey), description(soloistKey).contains("Experimental"))
    assertTrue(description(soloistKey).contains("Spotify's official player inside Fluidify"))
    assertTrue(description("testi-sincronizzati").startsWith("Synced lyrics, Experimental, "))
    row(soloistKey).performClick()
    settle()
    assertTrue(exists("Turn on “Soloist”?"))
    assertNull(compose.onAllNodesWithText("Accendere «Soloist»?").fetchSemanticsNodes().firstOrNull())
    capture("en-chiaro-conferma.png")
  }
}
