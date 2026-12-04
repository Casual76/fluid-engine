package dev.antigravity.fluidengine.sample.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.PampaAppearance
import dev.antigravity.fluidengine.account.PampaSharedAppearance
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.host.AccountProtocolHandler
import dev.antigravity.fluidengine.account.host.AccountSession
import dev.antigravity.fluidengine.account.host.AppPolicy
import dev.antigravity.fluidengine.account.host.AppearanceStore
import dev.antigravity.fluidengine.account.host.CustodyService
import dev.antigravity.fluidengine.account.host.PlacesStore
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineLocalAppearance
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import dev.antigravity.fluidengine.ui.fluid.FluidAppearanceStrings
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F10.8 · Il tema comune col `FluidTheme` vero. Uno Store finto (il motore di `engine-account-host`, senza account) e
 * **due app finte sullo stesso telefono**, ognuna col suo `PampaAccountClient` e il suo `EngineSettingsStore`: lo
 * Store cambia l'aspetto comune, le due app cambiano tema insieme. Poi una prende la sua eccezione e l'altra no.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w420dp-h640dp-xhdpi")
class F10p8SharedThemeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val tmp = TemporaryFolder()

  private val context: Context get() = ApplicationProvider.getApplicationContext()

  /** Quello che una app finta vede dentro il suo tema. */
  private class Seen {
    var dark = false
    var primary = Color.Unspecified
    var glass = Float.NaN
  }

  private inner class Phone {
    val dir: File = tmp.newFolder()
    val vault = MemoryCustodyVault()
    val notified = ArrayList<String>()
    val appearance = AppearanceStore(File(dir, "aspetto")) { notified += it }
    val client = AccountServerClient("https://account.example", "1.10.0") { _, _ -> throw java.io.IOException("niente rete") }
    val keyring = CustodyKeyring(vault, File(dir, "chiavi"))
    val session = AccountSession(client, "https://account.example", SessionStore(vault, File(dir, "s")), SoftwareDeviceKey(), TokenCache({ 0L }), keyring, AppPolicy())
    val handler = AccountProtocolHandler(
      session, CustodyService(client, session, keyring, AppPolicy(), { null }), AppPolicy(),
      PlacesStore(MemoryCustodyVault(), File(dir, "luoghi"), AppPolicy()), appearance, { emptyList() }, "1.10.0",
    )

    fun app(pkg: String, storeInstalled: () -> Boolean = { true }) = PampaAccountClient(
      { if (storeInstalled()) StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0") else null },
      AccountTransport { _, method, request -> CallResult.Ok(runBlocking { handler.handle(pkg, method, request) }) },
    )

    /** L'avviso `appearance` dello Store, consegnato alle app (sul telefono è un broadcast esplicito). */
    fun deliver(vararg apps: PampaAccountClient) = runBlocking {
      val what = notified.distinct()
      notified.clear()
      for (a in apps) a.onChanged(what)
    }
  }

  /** La sorgente dell'aspetto comune di una app finta: il suo cliente, al posto di quello del processo. */
  private fun sourceOf(app: PampaAccountClient) = object : EngineSharedAppearance {
    override fun layer(context: Context) = app.sharedLayer
    override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) {
      app.setAppearanceException(followShared, exception?.let(PampaAppearance::exceptionValues))
    }
  }

  @Composable
  private fun AppFinta(store: EngineSettingsStore, seen: Seen) {
    val settings by store.settings.collectAsState(initial = null)
    val s = settings ?: return
    FluidTheme(s, systemBars = false) {
      seen.dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
      seen.primary = MaterialTheme.colorScheme.primary
      seen.glass = LocalFluidGlassPreference.current
    }
  }

  @Test
  fun `due app sullo stesso telefono cambiano tema insieme, e l'eccezione di una vale solo per lei`() {
    val phone = Phone()
    val weather = phone.app("dev.pampa.fluidweather")
    val pampai = phone.app("dev.pampa.pampai")
    runBlocking { weather.refresh(); pampai.refresh() }
    val storeWeather = EngineSettingsStore(context, sourceOf(weather))
    val storePampai = EngineSettingsStore(context, sourceOf(pampai))
    val a = Seen()
    val b = Seen()
    compose.setContent {
      Row {
        AppFinta(storeWeather, a)
        AppFinta(storePampai, b)
      }
    }
    compose.waitUntil(5_000) { !a.primary.isUnspecified && !b.primary.isUnspecified }
    // All'inizio, senza scelte comuni: il tema dell'app (chiaro, nel sistema chiaro di Robolectric) e il vetro dell'app.
    assertTrue(!a.dark && !b.dark)
    assertEquals(0.5f, a.glass)
    val brand = a.primary

    // Lo Store cambia l'aspetto comune: scuro, vetro piu' limpido (chiarezza 0,4: il cursore dell'engine a 0,2), accento arancio.
    phone.appearance.setGlobal(mapOf("appearance.mode" to "dark", "appearance.glass" to "0.4", "appearance.accent" to "#FF9500"))
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { a.dark && b.dark }
    compose.waitForIdle()
    assertEquals(0.2f, a.glass, 1e-6f)
    assertEquals(0.2f, b.glass, 1e-6f)
    assertEquals(a.primary, b.primary)
    assertTrue(a.primary != brand)
    val orange = a.primary

    // F10.8b: l'accento «il colore di ogni app» passa dal contratto e ognuna torna al suo marchio; poi di nuovo l'arancio.
    phone.appearance.setGlobal(mapOf("appearance.accent" to "app"))
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { a.primary != orange && b.primary != orange }
    compose.waitForIdle()
    assertEquals(a.primary, b.primary)
    phone.appearance.setGlobal(mapOf("appearance.accent" to "#FF9500"))
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { a.primary == orange && b.primary == orange }

    // PampAI prende la sua eccezione (chiaro) dalla sua sezione Aspetto: la scrive lo Store, vale solo per PampAI.
    runBlocking { storePampai.setSharedException(followShared = false, exception = EngineAppearanceLayer(themeMode = ThemeMode.LIGHT)) }
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { !b.dark }
    compose.waitForIdle()
    assertTrue(a.dark)
    // Il resto dell'eccezione segue il comune: il vetro resta piu' limpido anche per PampAI.
    assertEquals(0.2f, b.glass, 1e-6f)

    // Lo Store cambia ancora il comune: Weather segue, PampAI tiene il suo chiaro.
    phone.appearance.setGlobal(mapOf("appearance.mode" to "light", "appearance.glass" to "1"))
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { !a.dark && a.glass == 0.5f && b.glass == 0.5f }
    phone.appearance.setGlobal(mapOf("appearance.mode" to "dark"))
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { a.dark }
    compose.waitForIdle()
    assertTrue(!b.dark)

    // «Segui Pampa Store»: PampAI torna al comune.
    runBlocking { storePampai.setSharedException(followShared = true) }
    phone.deliver(weather, pampai)
    compose.waitUntil(5_000) { b.dark }
  }

  @Test
  fun `senza Store ogni app ha il suo tema, e con engine-account la sorgente si trova da sola`() {
    // engine-account e' nelle dipendenze dei test: ServiceLoader trova la sua sorgente, senza codice nell'app.
    assertTrue(EngineSharedAppearance.current() is PampaSharedAppearance)
    val noStore = PampaAccountClient({ null }, AccountTransport { _, _, _ -> CallResult.Missing })
    runBlocking { noStore.refresh() }
    val store = EngineSettingsStore(context, sourceOf(noStore))
    val seen = Seen()
    compose.setContent { AppFinta(store, seen) }
    compose.waitUntil(5_000) { !seen.primary.isUnspecified }
    assertTrue(!seen.dark)
    assertEquals(0.5f, seen.glass)
  }

  @Test
  fun `i campi nuovi arrivano al tema, e di serie il tema resta quello di prima`() {
    var settings by mutableStateOf(EngineSettings())
    var glass = Float.NaN
    var fontScale = Float.NaN
    var contrast = Float.NaN
    var reduced = true
    compose.setContent {
      // Un'app che fornisce da se' il cursore del vetro attorno al tema: di serie il tema non lo tocca.
      CompositionLocalProvider(LocalFluidGlassPreference provides 0.3f) {
        FluidTheme(settings, systemBars = false) {
          glass = LocalFluidGlassPreference.current
          fontScale = LocalDensity.current.fontScale
          contrast = LocalFluidSystemContrast.current
          reduced = LocalFluidMotionPolicy.current.reducedMotion
        }
      }
    }
    compose.waitForIdle()
    assertEquals(0.3f, glass)
    assertEquals(1f, fontScale)
    assertEquals(FluidSystemContrast.Standard, contrast)
    assertEquals(false, reduced)

    settings = EngineSettings(glassPreference = 0.2f, textScale = 1.25f, highContrast = true, reducedMotion = true)
    compose.waitForIdle()
    assertEquals(0.2f, glass)
    assertEquals(1.25f, fontScale)
    assertEquals(FluidSystemContrast.High, contrast)
    assertEquals(true, reduced)
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-w411dp-h1250dp-xhdpi")
  fun `Mail usa l'Iris di famiglia senza Store e quando torna a seguirlo`() {
    val phone = Phone()
    var storeInstalled = false
    val client = phone.app("dev.pampa.mail") { storeInstalled }
    val accentKey = PampaAppearance.Keys.ACCENT
    val modeKey = PampaAppearance.Keys.MODE
    val lightIris = Color(0xFF504CC7)
    val darkIris = Color(0xFF8A89E2)
    runBlocking { client.refresh() }

    val strings = FluidAppearanceStrings.of(FluidLanguage.Italian)
    val presets = fluidAccentPresetsOf(FluidLanguage.Italian)
    var app by mutableStateOf(EngineLocalAppearance(EngineSettings(themeMode = ThemeMode.LIGHT)))
    var primary = Color.Unspecified
    compose.setContent {
      val layer by client.sharedLayer.collectAsState(initial = null)
      val settings = app.shown(layer)
      FluidTheme(settings, presets = presets, systemBars = false) {
        primary = MaterialTheme.colorScheme.primary
        LazyColumn {
          fluidAppearanceSection(
            settings = settings,
            onSettingsChange = { app = app.change(layer, settings, it) },
            presets = presets,
            strings = strings,
            dynamicAccent = false,
            glass = false,
            haptics = false,
            shared = app.origin(layer),
            onFollowShared = { app = app.followShared() },
          )
        }
      }
    }

    val iris = compose.onNodeWithContentDescription("Iris")
    fun assertFamilyIris(expected: Color) {
      compose.waitUntil(5_000) { primary == expected }
      val dot = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton) and
        !SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
      val dots = compose.onAllNodes(dot)
        .fetchSemanticsNodes()
        .flatMap { it.config[SemanticsProperties.ContentDescription] }
      assertEquals(listOf("Iris", "Blu", "Arancio", "Verde"), dots)
      iris.assertIsSelected()
      assertEquals(expected, primary)

      val center = iris.fetchSemanticsNode().boundsInWindow.center
      val x = center.x.toInt()
      val y = center.y.toInt()
      val window = compose.activity.window
      val pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
      try {
        var result = -1
        compose.runOnUiThread {
          PixelCopy.request(window, Rect(x, y, x + 1, y + 1), pixel,
            { result = it }, Handler(Looper.getMainLooper()))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
        assertEquals("tinta del primo pallino", expected.toArgb(), pixel.getPixel(0, 0))
      } finally {
        pixel.recycle()
      }
    }

    assertFamilyIris(lightIris)
    compose.onNodeWithText(strings.themeLabel(ThemeMode.DARK)).performClick()
    Snapshot.sendApplyNotifications()
    assertEquals(ThemeMode.DARK, app.own.themeMode)
    assertFamilyIris(darkIris)

    // D-78 chiede il marchio di Mail attraverso lo Store.
    phone.appearance.setGlobal(mapOf(accentKey to EngineAppearanceLayer.ACCENT_APP, modeKey to "light"))
    storeInstalled = true
    runBlocking { client.refresh() }
    assertEquals("app", client.appearance.value.effective(accentKey))
    assertFamilyIris(lightIris)
    phone.appearance.setGlobal(mapOf(modeKey to "dark"))
    phone.deliver(client)
    assertFamilyIris(darkIris)

    phone.appearance.setGlobal(mapOf(accentKey to "#5856D6", modeKey to "light"))
    phone.deliver(client)
    assertFamilyIris(lightIris)
    val initialStore = phone.appearance.snapshot()

    iris.performClick().assertIsSelected()
    assertEquals(AccentMode.BRAND, app.own.accentMode)
    assertEquals(setOf(EngineAppearanceItem.Accent), app.local)
    assertEquals(initialStore, phone.appearance.snapshot())
    assertFamilyIris(lightIris)

    // Lo Store invia il colore esplicito, poi si toglie l'eccezione locale con la riga della sezione.
    phone.appearance.setGlobal(mapOf(accentKey to "#504CC7"))
    phone.deliver(client)
    assertEquals("#504cc7", client.appearance.value.effective(accentKey)?.lowercase())
    compose.onNodeWithText(strings.followShared).performClick()
    assertTrue(app.local.isEmpty())
    assertFamilyIris(lightIris)

    phone.appearance.setGlobal(mapOf(accentKey to "#8A89E2", modeKey to "dark"))
    phone.deliver(client)
    assertFamilyIris(darkIris)

    // Solo una chiamata esplicita scrive nello Store il significato «il colore dell'app».
    val exception = EngineAppearanceLayer(accent = EngineAppearanceLayer.ACCENT_APP)
    val wire = PampaAppearance.exceptionValues(exception)
    assertEquals(mapOf(accentKey to "app"), wire)
    runBlocking { client.setAppearanceException(followGlobal = false, override = wire) }
    phone.deliver(client)
    assertEquals("app", client.appearance.value.effective(accentKey))
    assertFamilyIris(darkIris)
  }

  @Test
  fun `l'accento comune viaggia come colore e diventa il preset con quel colore`() {
    var name by mutableStateOf("ember")
    var primary = Color.Unspecified
    compose.setContent {
      FluidTheme(EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name), systemBars = false) {
        primary = MaterialTheme.colorScheme.primary
      }
    }
    compose.waitForIdle()
    val ember = primary
    name = "fluid"
    compose.waitForIdle()
    assertTrue(primary != ember)
    name = "#ff9500"
    compose.waitForIdle()
    assertEquals(ember, primary)
    // Un arancio appena diverso: il preset più vicino.
    name = "#ff9a10"
    compose.waitForIdle()
    assertEquals(ember, primary)
  }
}
