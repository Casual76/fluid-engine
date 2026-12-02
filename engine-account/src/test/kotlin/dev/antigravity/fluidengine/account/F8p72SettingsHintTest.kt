package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.72 (n1 di Opus, T0.5 della Fluid Keyboard) · L'ultimo valore buono delle impostazioni, letto subito
 * (`EngineSettingsStore.lastKnown`): la tastiera che compare dopo la morte del processo parte da lì e non dai valori di
 * serie, quindi niente tema, accento o vibrazione sbagliati nei primi fotogrammi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p72SettingsHintTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @After fun reset() = EngineSharedAppearance.reset()

  private fun sourceOf(layer: EngineAppearanceLayer?) = object : EngineSharedAppearance {
    override fun layer(context: Context): Flow<EngineAppearanceLayer?> = flowOf(layer)
    override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) = Unit
  }

  /** La scrittura del suggerimento è fuori dal filo principale: si aspetta che arrivi. */
  private suspend fun awaitHint(store: EngineSettingsStore, expected: EngineSettings) {
    withTimeout(5_000) { while (store.lastKnown() != expected) delay(10) }
  }

  @Test fun alPrimoAvvioNonCeNiente() {
    assertNull(EngineSettingsStore(app, null).lastKnown())
  }

  @Test fun lUltimoValoreSiLeggeSubitoDaUnoStoreNuovo() = runBlocking {
    val store = EngineSettingsStore(app, null)
    store.update {
      it.copy(
        themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "indigo",
        hapticsEnabled = false, glassPreference = 0.3f, textScale = 1.2f, hapticsStrength = 1.5f,
      )
    }
    val seen = store.settings.first { it.themeMode == ThemeMode.DARK }
    awaitHint(store, seen)
    // Il processo che riparte: un oggetto nuovo, nessuna raccolta, nessuna attesa.
    val restarted = EngineSettingsStore(app, null).lastKnown()
    assertEquals(seen, restarted)
    assertEquals(false, restarted?.hapticsEnabled)
    assertEquals("indigo", restarted?.customAccentName)
  }

  @Test fun ricordaQuelloCheIlTemaHaDipintoColComuneSopra() = runBlocking {
    val store = EngineSettingsStore(app, sourceOf(EngineAppearanceLayer(themeMode = ThemeMode.LIGHT, accent = "#123456")))
    val seen = store.settings.first()
    assertEquals(ThemeMode.LIGHT, seen.themeMode)
    assertEquals("#123456", seen.customAccentName)
    awaitHint(store, seen)
    assertEquals(seen, EngineSettingsStore(app, null).lastKnown())
  }

  @Test fun unValoreCheNonSiCapisceValeQuelloDiSerie() {
    app.getSharedPreferences("fluid_engine_settings_hint", Context.MODE_PRIVATE).edit()
      .putInt("v", 1).putString("themeMode", "NON_ESISTE").putFloat("textScale", Float.NaN).putFloat("hapticsStrength", 9f)
      .commit()
    val hint = EngineSettingsStore(app, null).lastKnown()
    assertEquals(ThemeMode.SYSTEM, hint?.themeMode)
    assertEquals(1f, hint?.textScale)
    assertEquals(2f, hint?.hapticsStrength)
  }

  @Test fun unFileRovinatoDaNullENonFaCadere() {
    app.getSharedPreferences("fluid_engine_settings_hint", Context.MODE_PRIVATE).edit()
      .putInt("v", 1).putString("textScale", "grande").commit()
    assertNull(EngineSettingsStore(app, null).lastKnown())
  }

  @Test fun unaVersioneDiversaDelFileNonSiLegge() {
    app.getSharedPreferences("fluid_engine_settings_hint", Context.MODE_PRIVATE).edit()
      .putInt("v", 99).putString("themeMode", "DARK").commit()
    assertNull(EngineSettingsStore(app, null).lastKnown())
  }
}
