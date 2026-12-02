package dev.antigravity.fluidengine.sample.account

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineLocalAppearance
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.Assert.assertEquals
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
 * F8.78 (M-92 di Pampa Mail, D-81) · La sezione Aspetto della galleria (la pagina di `SettingsTab`, col fondale e il
 * vetro) **senza e con Pampa Store**, col modello vero delle eccezioni locali (`EngineLocalAppearance`) e lo Store finto
 * come strato comune: con lo Store il tema scelto, l'accento e il vetro dicono «Da Pampa Store»; un tocco su «Chiaro»
 * cambia solo l'app e la voce dice «Solo in quest'app»; in fondo compare «Torna a seguire Pampa Store», che riporta lo
 * Store. Senza Store la sezione è quella di sempre. In italiano e in inglese (la lingua del telefono, F8.53).
 *
 * Le catture vanno in `sample/build/f8-78-catture/` (si guardano al PC, nessun dispositivo), prese dalla finestra con
 * `PixelCopy` come in `F8p62FileRowTest` (`captureToImage` sotto Robolectric aspetta una ridisegnata che non arriva).
 *
 * La riga di scelta del tema dice a TalkBack titolo e sottotitolo insieme («Scuro, Da Pampa Store») come descrizione, e
 * come testo solo il titolo: le parole si contano nel testo **o** nella descrizione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p78SharedAppearanceUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Lo Store finto: scuro, arancio, vetro più limpido. */
  private val store = EngineAppearanceLayer(themeMode = ThemeMode.DARK, accent = "#ff9500", glassPreference = 0.2f)

  private var app by mutableStateOf(EngineLocalAppearance(EngineSettings(themeMode = ThemeMode.LIGHT)))
  private var layer by mutableStateOf<EngineAppearanceLayer?>(null)
  private var glassOn by mutableStateOf(true)

  private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

  /** La pagina come la scrive un'app: il tema dipinge quello che si vede, la sezione scrive col modello dell'engine. */
  @Composable
  private fun Page() {
    val shown = app.shown(layer)
    val strings = FluidAppearanceStrings.of(FluidLanguage.current)
    FluidTheme(settings = shown, systemBars = false) {
      FluidScreen(
        title = strings.title,
        ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) },
      ) {
        fluidAppearanceSection(
          settings = shown,
          onSettingsChange = { next ->
            app = app.change(layer, shown, next)
          },
          glassEnabled = glassOn,
          onGlassEnabledChange = { glassOn = it },
          glass = true,
          dynamicAccent = false,
          title = null,
          glassPreference = shown.glassPreference ?: FluidGlassPreference.Default,
          onGlassPreferenceChange = { value ->
            app = app.change(layer, shown, shown.copy(glassPreference = value))
          },
          shared = app.origin(layer),
          onFollowShared = { app = app.followShared() },
        )
      }
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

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
    // Dopo un cambio di tema la riga «Nero assoluto» dentro FluidScreen ricompare con una sua transizione, che parte al
    // primo disegno e che l'attesa della composizione non aspetta (c'era già prima della F8.78, vedi il rapporto): un
    // disegno, due secondi d'orologio, poi la cattura.
    copyWindow()
    compose.mainClock.advanceTimeBy(2_000)
    val image = copyWindow()
    val dir = File("build/f8-78-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.78 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  private fun count(text: String) =
    compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text, substring = true)).fetchSemanticsNodes().size

  @Test
  @Config(qualifiers = "it-w411dp-h1250dp-xhdpi")
  fun `senza Store la sezione e' quella di sempre`() {
    compose.setContent { Page() }
    settle()
    compose.onNodeWithText("Chiaro").assertIsSelected()
    assertEquals(0, count("Da Pampa Store"))
    assertEquals(0, count("Solo in quest'app"))
    assertEquals(0, count("Torna a seguire Pampa Store"))
    capture("it-senza-store.png")
    // Un tocco scrive le impostazioni dell'app e non fa eccezioni.
    compose.onNodeWithText("Scuro").performClick()
    settle()
    assertEquals(ThemeMode.DARK, app.own.themeMode)
    assertTrue(app.local.isEmpty())
    assertEquals(0, count("Torna a seguire Pampa Store"))
  }

  @Test
  @Config(qualifiers = "it-w411dp-h1250dp-xhdpi")
  fun `con lo Store le voci dicono da dove vengono, un tocco fa l'eccezione, e si torna a seguire lo Store`() {
    layer = store
    compose.setContent { Page() }
    settle()
    // Lo Store sceglie lo scuro: la voce scelta e l'accento dicono «Da Pampa Store» (il vetro lo scrive sopra il
    // cursore, in un testo che TalkBack non legge: il cursore dice nome e valore, come prima).
    compose.onNodeWithText("Scuro").assertIsSelected()
    assertEquals(2, count("Da Pampa Store"))
    assertEquals(0, count("Torna a seguire Pampa Store"))
    capture("it-con-store.png")

    // Un tocco su «Chiaro»: cambia solo quest'app, lo Store non si apre.
    compose.onNodeWithText("Chiaro").performClick()
    settle()
    compose.onNodeWithText("Chiaro").assertIsSelected()
    assertEquals(setOf(EngineAppearanceItem.Theme), app.local)
    assertEquals(1, count("Solo in quest'app"))
    assertEquals("l'accento segue ancora lo Store", 1, count("Da Pampa Store"))
    // Accento e vetro dello Store non si congelano nell'app.
    assertEquals(AccentMode.BRAND, app.own.accentMode)
    assertNull(app.own.glassPreference)
    compose.onNodeWithText("Torna a seguire Pampa Store").performScrollTo()
    capture("it-eccezione-tema.png")

    // Il cursore del vetro: anche lui diventa un'eccezione.
    compose.onNode(slider and hasContentDescription(FluidAppearanceStrings().glassPreference), useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }
    settle()
    assertEquals(setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Glass), app.local)
    assertEquals(0.4f, app.shown(layer).glassPreference)

    // «Torna a seguire Pampa Store»: lo Store torna su tutte le voci, la riga se ne va.
    compose.onNodeWithText("Torna a seguire Pampa Store").performClick()
    settle()
    assertTrue(app.local.isEmpty())
    compose.onNodeWithText("Scuro").assertIsSelected()
    assertEquals(0.2f, app.shown(layer).glassPreference)
    assertEquals(0, count("Torna a seguire Pampa Store"))
    assertEquals(2, count("Da Pampa Store"))
  }

  @Test
  @Config(qualifiers = "en-w411dp-h1250dp-xhdpi")
  fun `in inglese con lo Store`() {
    layer = store
    compose.setContent { Page() }
    settle()
    compose.onNodeWithText("Dark").assertIsSelected()
    assertEquals(2, count("From Pampa Store"))
    capture("en-con-store.png")
    compose.onNodeWithText("Light").performClick()
    settle()
    assertEquals(1, count("Only in this app"))
    compose.onNodeWithText("Follow Pampa Store again").performScrollTo()
    capture("en-eccezione-tema.png")
    compose.onNodeWithText("Follow Pampa Store again").performClick()
    settle()
    compose.onNodeWithText("Dark").assertIsSelected()
    assertEquals(0, count("Follow Pampa Store again"))
  }

  @Test
  @Config(qualifiers = "en-w411dp-h1250dp-xhdpi")
  fun `in inglese senza Store`() {
    compose.setContent { Page() }
    settle()
    compose.onNodeWithText("Light").assertIsSelected()
    assertEquals(0, count("From Pampa Store"))
    assertEquals(0, count("Follow Pampa Store again"))
    capture("en-senza-store.png")
  }
}
