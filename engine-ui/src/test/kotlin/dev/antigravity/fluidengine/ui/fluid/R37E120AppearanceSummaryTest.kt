package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · E-120 (Pampa Archive) · `FluidAppearance.summary`: il testo breve per il sottotitolo della riga che apre l'Aspetto
 * in una pagina a parte, come in Pampa Mail: «Sistema · Indaco · Da Pampa Store».
 *
 * Il tema, l'accento e chi li decide, con le parole della sezione. Con un'eccezione dell'app dice «Solo in quest'app» al
 * posto di «Da Pampa Store»; senza Store (o con uno Store che non sceglie niente) non dice la provenienza. In italiano e in
 * inglese.
 */
class R37E120AppearanceSummaryTest {
  private val ita = FluidAppearanceStrings.of(FluidLanguage.Italian)
  private val eng = FluidAppearanceStrings.of(FluidLanguage.English)
  private val itaPresets = fluidAccentPresetsOf(FluidLanguage.Italian)
  private val engPresets = fluidAccentPresetsOf(FluidLanguage.English)

  /** Il marchio dell'app di prova: l'accento di serie di Archive. */
  private val indaco = FluidDefaultBrand.copy(label = "Indaco")

  private val fromStore = EngineAppearanceOrigin(shared = setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Accent))

  private fun summary(
    settings: EngineSettings,
    origin: EngineAppearanceOrigin?,
    strings: FluidAppearanceStrings = ita,
    presets: List<dev.antigravity.fluidengine.ui.theme.AccentPreset> = itaPresets,
    dynamicSupported: Boolean = false,
  ) = FluidAppearance.summary(settings, origin, strings, indaco, presets, dynamicSupported)

  // --- Il caso di Pampa Mail ---------------------------------------------------------------------------------------

  @Test fun `tema di sistema e colore di serie da Pampa Store`() {
    assertEquals("Sistema · Indaco · Da Pampa Store", summary(EngineSettings(), fromStore))
    assertEquals("Sistema · Indaco · Da Pampa Store", summary(EngineSettings(), EngineAppearanceOrigin(shared = EngineAppearanceItem.All)))
  }

  @Test fun `un'eccezione locale dice Solo in quest'app al posto della provenienza`() {
    val settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember")
    val local = EngineAppearanceOrigin(shared = fromStore.shared, local = setOf(EngineAppearanceItem.Accent))
    assertEquals("Sistema · Arancio · Solo in quest'app", summary(settings, local))
    // Mai tutte e due: «Da Pampa Store» non compare.
    assertFalse(summary(settings, local).contains("Pampa Store"))
  }

  @Test fun `un'eccezione su una voce che il riassunto non nomina conta lo stesso`() {
    val glass = EngineAppearanceOrigin(shared = fromStore.shared, local = setOf(EngineAppearanceItem.Glass))
    assertEquals("Sistema · Indaco · Solo in quest'app", summary(EngineSettings(), glass))
    val onlyLocal = EngineAppearanceOrigin(local = setOf(EngineAppearanceItem.TextScale))
    assertEquals("Sistema · Indaco · Solo in quest'app", summary(EngineSettings(), onlyLocal))
  }

  @Test fun `senza Store non c'e' la provenienza, ne' un separatore in coda`() {
    assertEquals("Sistema · Indaco", summary(EngineSettings(), null))
    assertEquals("Scuro · Arancio",
      summary(EngineSettings(themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember"), null))
  }

  @Test fun `uno Store che non sceglie niente e non ha eccezioni non dice niente`() {
    assertEquals("Sistema · Indaco", summary(EngineSettings(), EngineAppearanceOrigin()))
  }

  // --- Il tema e l'accento come li mostra la sezione ---------------------------------------------------------------

  @Test fun `il tema e' quello che la sezione mostra scelto, il nero assoluto e' Scuro`() {
    assertEquals("Chiaro · Indaco", summary(EngineSettings(themeMode = ThemeMode.LIGHT), null))
    assertEquals("Scuro · Indaco", summary(EngineSettings(themeMode = ThemeMode.DARK), null))
    assertEquals("Scuro · Indaco", summary(EngineSettings(themeMode = ThemeMode.AMOLED), null))
    assertEquals("Scuro · Indaco", summary(EngineSettings(themeMode = ThemeMode.DARK, amoledEnabled = true), null))
    // Il nero con un tema chiaro non cambia il nome del tema.
    assertEquals("Chiaro · Indaco", summary(EngineSettings(themeMode = ThemeMode.LIGHT, amoledEnabled = true), null))
  }

  @Test fun `i colori di sistema solo dove ci sono, altrimenti il marchio come il tema`() {
    val dynamic = EngineSettings(accentMode = AccentMode.DYNAMIC, dynamicColorEnabled = true)
    assertEquals("Sistema · Colori di sistema", summary(dynamic, null, dynamicSupported = true))
    assertEquals("Sistema · Indaco", summary(dynamic, null, dynamicSupported = false))
    assertEquals("Sistema · Indaco", summary(dynamic.copy(dynamicColorEnabled = false), null, dynamicSupported = true))
  }

  @Test fun `un preset ha l'etichetta della sua lingua, un nome che non c'e' piu' resta il marchio`() {
    val jade = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade")
    assertEquals("Sistema · Verde", summary(jade, null))
    assertEquals("System · Green", summary(jade, null, eng, engPresets))
    // Un nome salvato che nessun preset conosce piu' ripiega sul marchio, come il selettore.
    val gone = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "non-esiste")
    assertEquals("Sistema · Indaco", summary(gone, null))
  }

  // --- In inglese ---------------------------------------------------------------------------------------------------

  @Test fun `in inglese con le parole inglesi della sezione`() {
    val settings = EngineSettings(themeMode = ThemeMode.LIGHT, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember")
    assertEquals("Light · Orange · From Pampa Store", summary(settings, fromStore, eng, engPresets))
    val local = fromStore.copy(local = setOf(EngineAppearanceItem.Theme))
    assertEquals("Light · Orange · Only in this app", summary(settings, local, eng, engPresets))
    assertEquals("System · Indaco", summary(EngineSettings(), null, eng, engPresets))
    val dynamic = EngineSettings(accentMode = AccentMode.DYNAMIC)
    assertEquals("System · System colors · From Pampa Store", summary(dynamic, fromStore, eng, engPresets, dynamicSupported = true))
  }

  // --- Coerenza con la sezione ---------------------------------------------------------------------------------------

  @Test fun `le parole sono quelle della sezione, con tema, accento e provenienza uguali alle sue righe`() {
    val settings = EngineSettings(themeMode = ThemeMode.DARK, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade")
    val origin = EngineAppearanceOrigin(shared = fromStore.shared)
    val pieces = summary(settings, origin).split(" · ")
    assertEquals(
      listOf(
        ita.themeLabel(FluidAppearance.themeChoice(settings)),
        "Verde",
        FluidAppearance.originLabel(EngineAppearanceItem.Accent, origin, ita),
      ),
      pieces,
    )
    assertEquals(ita.fromShared, pieces.last())
    assertEquals(ita.localChoice, summary(settings, origin.copy(local = setOf(EngineAppearanceItem.Theme))).split(" · ").last())
  }

  @Test fun `e' una riga sola, senza a capo`() {
    val origin = fromStore.copy(local = setOf(EngineAppearanceItem.Accent, EngineAppearanceItem.Glass))
    assertFalse(summary(EngineSettings(), origin).contains('\n'))
    assertTrue(summary(EngineSettings(), origin).isNotBlank())
  }

  @Test fun `con i valori di serie compila come nella chiamata a tre argomenti`() {
    // `summary(settings, origin, strings)`: il marchio e' Iris, i preset quelli della lingua, il colore dinamico quello del telefono.
    assertEquals("Sistema · Iris", FluidAppearance.summary(EngineSettings(), null, ita))
    assertEquals("Sistema · Iris · Da Pampa Store", FluidAppearance.summary(EngineSettings(), fromStore, ita))
  }
}
