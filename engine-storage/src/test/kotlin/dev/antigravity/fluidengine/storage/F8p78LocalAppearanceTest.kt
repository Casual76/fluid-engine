package dev.antigravity.fluidengine.storage

import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Accent
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Contrast
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Glass
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Motion
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.TextScale
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem.Theme
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.78 (M-92 di Pampa Mail, D-81) · Le eccezioni locali, senza Android: con lo Store un tocco nell'app cambia solo
 * quella voce in quest'app e vince sullo Store, le voci non toccate seguono lo Store, «torna a seguire» toglie le
 * eccezioni; senza Store tutto come prima.
 */
class F8p78LocalAppearanceTest {

  /** Lo Store: scuro, arancio, vetro più limpido. */
  private val store = EngineAppearanceLayer(themeMode = ThemeMode.DARK, accent = "#ff9500", glassPreference = 0.2f)

  /** L'app: chiara, il suo marchio, il vetro di serie, l'aptica spenta. */
  private val own = EngineSettings(themeMode = ThemeMode.LIGHT, hapticsEnabled = false)

  private fun theme(s: EngineSettings, mode: ThemeMode) = s.copy(
    themeMode = if (mode == ThemeMode.AMOLED) ThemeMode.DARK else mode,
    amoledEnabled = s.amoledEnabled || s.themeMode == ThemeMode.AMOLED || mode == ThemeMode.AMOLED,
  )

  @Test
  fun `le voci che cambiano - il nero non cambia il tema, l'aptica non e' una voce`() {
    val base = EngineSettings()
    assertEquals(emptySet<EngineAppearanceItem>(), EngineAppearanceItem.changed(base, base))
    assertEquals(setOf(Theme), EngineAppearanceItem.changed(base, base.copy(themeMode = ThemeMode.DARK)))
    // AMOLED e' «scuro» col nero: da scuro ad AMOLED la voce del tema non cambia.
    assertEquals(emptySet<EngineAppearanceItem>(), EngineAppearanceItem.changed(base.copy(themeMode = ThemeMode.DARK), base.copy(themeMode = ThemeMode.AMOLED)))
    assertEquals(emptySet<EngineAppearanceItem>(), EngineAppearanceItem.changed(base, base.copy(amoledEnabled = true, hapticsEnabled = false, hapticsStrength = 2f)))
    assertEquals(setOf(Accent), EngineAppearanceItem.changed(base, base.copy(customAccentName = "jade")))
    assertEquals(setOf(Accent), EngineAppearanceItem.changed(base, base.copy(dynamicColorEnabled = false)))
    assertEquals(setOf(Glass), EngineAppearanceItem.changed(base, base.copy(glassPreference = 0.3f)))
    assertEquals(setOf(TextScale, Contrast, Motion), EngineAppearanceItem.changed(base, base.copy(textScale = 1.2f, highContrast = true, reducedMotion = true)))
  }

  @Test
  fun `i nomi salvati tornano voci, e un nome sconosciuto si salta`() {
    val names = EngineAppearanceItem.namesOf(setOf(Theme, Glass))
    assertEquals(setOf("Theme", "Glass"), names)
    assertEquals(setOf(Theme, Glass), EngineAppearanceItem.fromNames(names + "UnaVoceDelFuturo"))
    assertEquals(emptySet<EngineAppearanceItem>(), EngineAppearanceItem.fromNames(null))
  }

  @Test
  fun `lo strato dice le sue voci, e senza le eccezioni lascia l'app`() {
    assertEquals(setOf(Theme, Accent, Glass), store.items)
    assertEquals(EngineAppearanceItem.All, EngineAppearanceLayer(ThemeMode.DARK, "app", 0.2f, 1.2f, true, true, "tinted").items)
    assertTrue(EngineAppearanceLayer(iconSet = "tinted").items.isEmpty())
    assertSame(store, store.except(emptySet()))
    val withoutTheme = store.except(setOf(Theme))
    assertNull(withoutTheme.themeMode)
    assertEquals("#ff9500", withoutTheme.accent)
    // Sulla voce del tema vale l'app, sulle altre lo Store.
    val shown = store.applyTo(own, setOf(Theme))
    assertEquals(ThemeMode.LIGHT, shown.themeMode)
    assertEquals(AccentMode.CUSTOM_PRESET, shown.accentMode)
    assertEquals(0.2f, shown.glassPreference)
    assertEquals(EngineAppearanceOrigin(shared = setOf(Theme, Accent, Glass), local = setOf(Theme)), store.origin(setOf(Theme)))
  }

  @Test
  fun `segue - senza eccezioni si vede lo Store, e la sezione lo sa`() {
    val app = EngineLocalAppearance(own)
    val shown = app.shown(store)
    assertEquals(ThemeMode.DARK, shown.themeMode)
    assertEquals("#ff9500", shown.customAccentName)
    assertEquals(0.2f, shown.glassPreference)
    assertFalse(shown.hapticsEnabled)
    val origin = app.origin(store)!!
    assertTrue(origin.isFromShared(Theme) && origin.isFromShared(Accent) && origin.isFromShared(Glass))
    assertFalse(origin.isFromShared(TextScale))
    assertFalse(origin.hasLocal)
  }

  @Test
  fun `eccezione - il tema toccato nell'app vale solo li', e il resto segue ancora lo Store`() {
    val start = EngineLocalAppearance(own.copy(themeMode = ThemeMode.SYSTEM))
    val shown = start.shown(store)
    val app = start.change(store, shown, theme(shown, ThemeMode.LIGHT))
    assertEquals(setOf(Theme), app.local)
    assertEquals(ThemeMode.LIGHT, app.own.themeMode)
    // Le voci non toccate non si congelano nell'app: restano quelle dell'app, sotto lo Store.
    assertEquals(AccentMode.BRAND, app.own.accentMode)
    assertNull(app.own.glassPreference)
    assertEquals(ThemeMode.LIGHT, app.shown(store).themeMode)
    assertEquals("#ff9500", app.shown(store).customAccentName)
    val origin = app.origin(store)!!
    assertTrue(origin.isLocal(Theme))
    assertFalse(origin.isFromShared(Theme))
    assertTrue(origin.isFromShared(Accent))
    assertTrue(origin.hasLocal)

    // Lo Store cambia ancora: il tema dell'app resta, accento e vetro seguono.
    val later = EngineAppearanceLayer(themeMode = ThemeMode.SYSTEM, accent = "#34c759", glassPreference = 0.5f)
    assertEquals(ThemeMode.LIGHT, app.shown(later).themeMode)
    assertEquals("#34c759", app.shown(later).customAccentName)
    assertEquals(0.5f, app.shown(later).glassPreference)
  }

  @Test
  fun `l'accento e il vetro diventano eccezioni come il tema`() {
    val start = EngineLocalAppearance(own)
    val shown = start.shown(store)
    val app = start.change(store, shown, shown.copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade"))
      .let { it.change(store, it.shown(store).copy(glassPreference = 0.4f)) }
    assertEquals(setOf(Accent, Glass), app.local)
    assertEquals("jade", app.shown(store).customAccentName)
    assertEquals(0.4f, app.shown(store).glassPreference)
    // Il tema segue lo Store.
    assertEquals(ThemeMode.DARK, app.shown(store).themeMode)
  }

  @Test
  fun `il nero e l'aptica restano dell'app e non sono eccezioni`() {
    val start = EngineLocalAppearance(own)
    val shown = start.shown(store)
    val black = start.change(store, shown, shown.copy(amoledEnabled = true))
    assertTrue(black.local.isEmpty())
    assertTrue(black.own.amoledEnabled)
    // Il tema segue ancora lo Store (scuro), col nero dell'app.
    assertEquals(ThemeMode.DARK, black.shown(store).themeMode)
    assertTrue(black.shown(store).amoledEnabled)
    assertEquals(ThemeMode.LIGHT, black.own.themeMode)

    // Spegnere il nero da un'app in AMOLED lascia lo scuro, senza nero e senza eccezione.
    val amoled = EngineLocalAppearance(own.copy(themeMode = ThemeMode.AMOLED))
    val off = amoled.change(store, amoled.shown(store), amoled.shown(store).copy(amoledEnabled = false))
    assertEquals(ThemeMode.DARK, off.own.themeMode)
    assertFalse(off.own.amoledEnabled)
    assertTrue(off.local.isEmpty())

    val haptics = start.change(store, shown, shown.copy(hapticsEnabled = true, hapticsStrength = 1.5f))
    assertTrue(haptics.local.isEmpty())
    assertTrue(haptics.own.hapticsEnabled)
    assertEquals(1.5f, haptics.own.hapticsStrength)
  }

  @Test
  fun `il tema toccato da un'app col nero tiene il nero`() {
    val amoled = EngineLocalAppearance(own.copy(themeMode = ThemeMode.AMOLED))
    val shown = amoled.shown(store)
    val light = amoled.change(store, shown, theme(shown, ThemeMode.LIGHT))
    assertEquals(ThemeMode.LIGHT, light.own.themeMode)
    assertTrue(light.own.amoledEnabled)
    assertEquals(setOf(Theme), light.local)
  }

  @Test
  fun `torna a seguire - tutte insieme, o voce per voce`() {
    val start = EngineLocalAppearance(own)
    val shown = start.shown(store)
    val app = start.change(store, shown, theme(shown, ThemeMode.LIGHT).copy(customAccentName = "jade", accentMode = AccentMode.CUSTOM_PRESET))
    assertEquals(setOf(Theme, Accent), app.local)

    val all = app.followShared()
    assertTrue(all.local.isEmpty())
    assertEquals(ThemeMode.DARK, all.shown(store).themeMode)
    assertEquals("#ff9500", all.shown(store).customAccentName)
    // Le impostazioni dell'app non cambiano: tornano solo sotto lo Store.
    assertEquals(app.own, all.own)

    val onlyAccent = app.followShared(setOf(Accent))
    assertEquals(setOf(Theme), onlyAccent.local)
    assertEquals(ThemeMode.LIGHT, onlyAccent.shown(store).themeMode)
    assertEquals("#ff9500", onlyAccent.shown(store).customAccentName)

    // Niente da togliere: lo stesso oggetto, niente da scrivere.
    assertSame(all, all.followShared())
  }

  @Test
  fun `senza Store tutto come prima - il tocco scrive l'app e non segna niente`() {
    val start = EngineLocalAppearance(own)
    assertEquals(own, start.shown(null))
    assertNull(start.origin(null))
    val next = own.copy(themeMode = ThemeMode.AMOLED, amoledEnabled = true, customAccentName = "jade", accentMode = AccentMode.CUSTOM_PRESET)
    val app = start.change(null, own, next)
    assertEquals(next, app.own)
    assertTrue(app.local.isEmpty())
  }

  @Test
  fun `una voce che lo Store non sceglie, toccata con lo Store, resta dell'app quando lo Store comincia a sceglierla`() {
    val onlyTheme = EngineAppearanceLayer(themeMode = ThemeMode.DARK)
    val start = EngineLocalAppearance(own)
    val shown = start.shown(onlyTheme)
    val app = start.change(onlyTheme, shown, shown.copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade"))
    assertEquals(setOf(Accent), app.local)
    // Lo Store sceglie un accento dopo: l'app tiene il suo.
    assertEquals("jade", app.shown(store).customAccentName)
    // Sotto la voce la sezione scrive «Solo in quest'app», non «Da Pampa Store».
    assertTrue(app.origin(store)!!.isLocal(Accent))
  }

  @Test
  fun `un tocco su ogni campo, con lo Store vuoto, scrive esattamente quello che la sezione chiede`() {
    // Se EngineSettings prende un campo nuovo, va deciso se e' una voce dello Store o dell'app (EngineLocalAppearance.change).
    val fields = EngineSettings::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
    assertEquals(
      setOf(
        "themeMode", "accentMode", "customAccentName", "dynamicColorEnabled", "amoledEnabled", "hapticsEnabled",
        "glassPreference", "textScale", "highContrast", "reducedMotion", "hapticsStrength",
      ),
      fields,
    )
    val before = EngineSettings()
    val next = EngineSettings(
      themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade", dynamicColorEnabled = false,
      amoledEnabled = true, hapticsEnabled = false, glassPreference = 0.1f, textScale = 1.3f, highContrast = true,
      reducedMotion = true, hapticsStrength = 1.7f,
    )
    val app = EngineLocalAppearance(before).change(EngineAppearanceLayer.EMPTY, before, next)
    assertEquals(next, app.own)
    assertEquals(EngineAppearanceItem.All, app.local)
  }
}
