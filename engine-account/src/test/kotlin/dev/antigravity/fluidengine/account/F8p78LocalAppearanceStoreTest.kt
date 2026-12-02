package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.78 (M-92 di Pampa Mail, D-81) · Le eccezioni locali con `EngineSettingsStore` e il file vero: con lo Store, un
 * tocco nella sezione Aspetto dell'app cambia solo quella voce in quest'app e vince sullo Store; le voci non toccate
 * seguono lo Store anche quando cambia; «torna a seguire» toglie le eccezioni; senza Store tutto come prima; e l'ultimo
 * valore buono (`lastKnown`, F8.72) ha già le eccezioni dal primo fotogramma, senza avviare la sorgente.
 *
 * Il DataStore dell'engine è uno per processo e nelle prove Robolectric passa da una prova all'altra: ogni prova parte e
 * finisce con le impostazioni di serie e senza eccezioni, così non sporca le prove di F8.72 e F10.8.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p78LocalAppearanceStoreTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  /** Lo Store finto: uno strato che la prova cambia, e quante volte la sorgente è stata avviata. */
  private class FakeStore(start: EngineAppearanceLayer?) : EngineSharedAppearance {
    val layer = MutableStateFlow(start)
    val starts = AtomicInteger()
    val exceptions = AtomicInteger()
    override fun layer(context: Context): Flow<EngineAppearanceLayer?> {
      starts.incrementAndGet()
      return layer
    }
    override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) {
      exceptions.incrementAndGet()
    }
  }

  private val dark = EngineAppearanceLayer(themeMode = ThemeMode.DARK, accent = "#ff9500", glassPreference = 0.2f)

  private fun clean() = runBlocking {
    val store = EngineSettingsStore(app, null)
    store.followShared()
    store.update { EngineSettings() }
  }

  @Before fun before() = clean()

  @After fun after() {
    clean()
    EngineSharedAppearance.reset()
  }

  private fun light(s: EngineSettings) = s.copy(themeMode = ThemeMode.LIGHT)

  @Test fun segueLoStore() = runBlocking {
    val store = EngineSettingsStore(app, FakeStore(dark))
    val seen = store.settings.first()
    assertEquals(ThemeMode.DARK, seen.themeMode)
    assertEquals("#ff9500", seen.customAccentName)
    assertEquals(0.2f, seen.glassPreference)
    assertEquals(EngineAppearanceOrigin(shared = setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Accent, EngineAppearanceItem.Glass)), store.appearanceOrigin.first())
  }

  @Test fun ilTemaToccatoNellAppValeSoloLiEIlRestoSegueLoStoreAncheQuandoCambia() = runBlocking {
    val fake = FakeStore(dark)
    val store = EngineSettingsStore(app, fake)
    val shown = store.settings.first()
    store.updateFromApp(shown, light(shown))

    val after = store.settings.first { it.themeMode == ThemeMode.LIGHT }
    assertEquals("l'accento segue lo Store", "#ff9500", after.customAccentName)
    val origin = store.appearanceOrigin.first { it?.hasLocal == true }!!
    assertTrue(origin.isLocal(EngineAppearanceItem.Theme))
    assertTrue(origin.isFromShared(EngineAppearanceItem.Accent))
    // Lo Store non si scrive.
    assertEquals(0, fake.exceptions.get())
    // Nelle impostazioni dell'app solo il tema: accento e vetro dello Store non si congelano lì.
    val own = store.ownSettings.first()
    assertEquals(ThemeMode.LIGHT, own.themeMode)
    assertEquals(AccentMode.BRAND, own.accentMode)
    assertNull(own.glassPreference)

    // Lo Store cambia tema e accento: il tema dell'app resta, l'accento segue.
    fake.layer.value = EngineAppearanceLayer(themeMode = ThemeMode.DARK, accent = "#34c759", glassPreference = 0.5f)
    val later = store.settings.first { it.customAccentName == "#34c759" }
    assertEquals(ThemeMode.LIGHT, later.themeMode)
    assertEquals(0.5f, later.glassPreference)
  }

  @Test fun tornaASeguireTutteInsiemeOVocePerVoce() = runBlocking {
    val store = EngineSettingsStore(app, FakeStore(dark))
    val shown = store.settings.first()
    store.updateFromApp(shown, light(shown).copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade"))
    store.settings.first { it.themeMode == ThemeMode.LIGHT && it.customAccentName == "jade" }
    assertEquals(setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Accent), store.localAppearance.first().local)

    store.followShared(setOf(EngineAppearanceItem.Accent))
    val one = store.settings.first { it.customAccentName == "#ff9500" }
    assertEquals(ThemeMode.LIGHT, one.themeMode)
    assertEquals(setOf(EngineAppearanceItem.Theme), store.localAppearance.first().local)

    store.followShared()
    val all = store.settings.first { it.themeMode == ThemeMode.DARK }
    assertEquals("#ff9500", all.customAccentName)
    assertTrue(store.localAppearance.first().local.isEmpty())
    assertFalse(store.appearanceOrigin.first()!!.hasLocal)
  }

  @Test fun updateFromAppDaCodiceRiceveQuelloCheSiVede() = runBlocking {
    val store = EngineSettingsStore(app, FakeStore(dark))
    store.settings.first()
    var seen: EngineSettings? = null
    store.updateFromApp { now -> seen = now; now.copy(glassPreference = 0.4f) }
    assertEquals(ThemeMode.DARK, seen?.themeMode)
    val after = store.settings.first { it.glassPreference == 0.4f }
    assertEquals(ThemeMode.DARK, after.themeMode)
    assertEquals(setOf(EngineAppearanceItem.Glass), store.localAppearance.first().local)
  }

  @Test fun updateNonFaEccezioniComePrima() = runBlocking {
    val store = EngineSettingsStore(app, FakeStore(dark))
    store.update { it.copy(themeMode = ThemeMode.LIGHT) }
    // Lo Store vince su un valore scritto con update, come prima della F8.78.
    assertEquals(ThemeMode.DARK, store.settings.first().themeMode)
    assertTrue(store.localAppearance.first().local.isEmpty())
  }

  @Test fun senzaStoreTuttoComePrima() = runBlocking {
    val store = EngineSettingsStore(app, null)
    val shown = store.settings.first()
    val next = shown.copy(themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade")
    store.updateFromApp(shown, next)
    assertEquals(next, store.settings.first { it.themeMode == ThemeMode.DARK })
    assertEquals(next, store.ownSettings.first())
    assertTrue(store.localAppearance.first().local.isEmpty())
    assertNull(store.appearanceOrigin.first())

    // Una sorgente che c'è ma senza Store installato (lo strato è null): anche lì niente eccezioni.
    val missing = EngineSettingsStore(app, FakeStore(null))
    val now = missing.settings.first()
    missing.updateFromApp(now, now.copy(themeMode = ThemeMode.LIGHT))
    assertEquals(ThemeMode.LIGHT, missing.settings.first { it.themeMode == ThemeMode.LIGHT }.themeMode)
    assertTrue(missing.localAppearance.first().local.isEmpty())
    assertNull(missing.appearanceOrigin.first())
  }

  @Test fun lUltimoValoreBuonoHaGiaLeEccezioniENonAvviaLaSorgente() = runBlocking {
    val store = EngineSettingsStore(app, FakeStore(dark))
    val shown = store.settings.first()
    store.updateFromApp(shown, light(shown))
    val painted = store.settings.first { it.themeMode == ThemeMode.LIGHT }
    withTimeout(5_000) { while (store.lastKnown() != painted) delay(10) }

    // Il processo che riparte: un oggetto nuovo, lo Store ancora scuro, nessuna raccolta.
    val fake = FakeStore(dark)
    val restarted = EngineSettingsStore(app, fake)
    val first = restarted.lastKnown()
    assertEquals(ThemeMode.LIGHT, first?.themeMode)
    assertEquals("e lo Store sulle altre voci", "#ff9500", first?.customAccentName)
    assertEquals("lastKnown non avvia la sorgente", 0, fake.starts.get())
    // E quando la sorgente risponde, il tema è lo stesso: nessun salto dopo il primo fotogramma.
    assertEquals(first, restarted.settings.first())
    assertFalse(fake.starts.get() == 0)
  }
}
