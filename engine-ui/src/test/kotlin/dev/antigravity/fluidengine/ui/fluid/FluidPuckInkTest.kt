package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.field.glassPuckFilm
import dev.antigravity.fluidengine.ui.theme.resolveFluidColorScheme
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FluidPuckInkTest {

  // The two films the pane really has: `GlassDefaults.floatingTint()` on each side, and the denser
  // pair an app uses over photographs.
  private val lightFilm = Color(0xFFFAFAFA).copy(alpha = 0.52f)
  private val darkFilm = Color(0xFF4A4A4E).copy(alpha = 0.48f)
  private val lightPhotoFilm = Color.White.copy(alpha = 0.64f)
  private val darkPhotoFilm = Color.Black.copy(alpha = 0.48f)

  // The gallery's green card, the case that started this: green accent over green page.
  private val greenCard = Color(0xFF00BE64)
  private val defaultPage = Color(0xFFF1F1F6)

  @Test
  fun inkOnTheLightSideReadsOverThePuckBackgroundWhateverThePage() {
    accents(isDark = false).forEach { accent ->
      listOf(lightFilm, lightPhotoFilm).forEach { film ->
        val ink = legibleInk(accent, film, onDarkSide = false)
        listOf(Color.Black, greenCard, defaultPage, Color.White).forEach { page ->
          val behind = film.compositeOver(page)
          assertTrue(
            "ink $ink from $accent over $page was ${inkContrast(ink, behind)}",
            inkContrast(ink, behind) >= PuckInkMinContrast - 0.01f,
          )
        }
      }
    }
  }

  @Test
  fun inkOnTheDarkSideReadsOverThePuckBackgroundWhateverThePage() {
    accents(isDark = true).forEach { accent ->
      listOf(darkFilm, darkPhotoFilm).forEach { film ->
        val ink = legibleInk(accent, film, onDarkSide = true)
        // Not white: no light icon survives a dark film over a white page, and nothing can be done
        // about that from here. Anything up to a light grey is covered.
        listOf(Color.Black, Color(0xFF202024), Color(0xFF808080), Color(0xFFCCCCCC)).forEach { page ->
          val behind = film.compositeOver(page)
          assertTrue(
            "ink $ink from $accent over $page was ${inkContrast(ink, behind)}",
            inkContrast(ink, behind) >= PuckInkMinContrast - 0.01f,
          )
        }
      }
    }
  }

  @Test
  fun anAccentThatAlreadyReadsIsLeftAlone() {
    // The ink is the accent moved *as little as it takes*: one that clears 3:1 on its own is not
    // touched, so a palette with a deep accent keeps exactly the colour it chose.
    val deep = Color(0xFF05241A)
    assertEquals(deep, legibleInk(deep, lightFilm, onDarkSide = false))
    val pale = Color.White
    assertEquals(pale, legibleInk(pale, darkFilm, onDarkSide = true))
  }

  @Test
  fun theInkMovesTowardsTheEdgeOfItsSideAndNotPastWhatIsNeeded() {
    val accent = Color(0xFF1F9D6B)
    val light = legibleInk(accent, lightFilm, onDarkSide = false)
    assertTrue("darker on the light side", light.luminance() < accent.luminance())
    // Minimal: a notch less movement would no longer clear the bar, which is what keeps the accent
    // recognisable instead of collapsing to the colour of the text.
    val behind = lightFilm.compositeOver(Color.Black)
    assertTrue(inkContrast(light, behind) < PuckInkMinContrast + 0.15f)

    val onDark = legibleInk(Color(0xFF145F44), darkFilm, onDarkSide = true)
    assertTrue("lighter on the dark side", onDark.luminance() > Color(0xFF145F44).luminance())
  }

  @Test
  fun theInkKeepsTheHueOfTheAccent() {
    // Moved along the line to black, never sideways: a green accent stays a green ink.
    val ink = legibleInk(Color(0xFF1F9D6B), lightFilm, onDarkSide = false)
    assertTrue("green stays the dominant channel", ink.green > ink.red && ink.green > ink.blue)
  }

  /**
   * F1B, giro di correzione (S2: a contrasto alto l'etichetta scelta scendeva da 10,9:1 a 3,5:1). L'etichetta è testo:
   * sopra lo standard, sul fondo che c'è davvero sotto (la pellicola densa della barra con la selezione della pillola),
   * almeno 4,5:1; e a ogni livello mai meno contrasto di quello che l'inchiostro di prima farebbe sullo stesso fondo.
   */
  @Test
  fun theSelectedLabelIsTextAtEveryContrastLevel() {
    for (dark in listOf(false, true)) {
      val standardFilm = if (dark) darkFilm else lightFilm
      val tint = GlassTint(overlay = standardFilm, fallback = Color.Gray, hairline = Color.Transparent, mode = GlassTintMode.Neutral)
      accents(isDark = dark).forEach { accent ->
        // A contrasto standard la barra ha il velo del profilo: l'accento letto sulla bolla (F8.83). Dalla R7-C3 l'etichetta
        // è lo stesso accento portato a 4,5:1 ([puckRestLabelInk]) e il glifo resta a 3:1 ([puckRestInk]); fino alla R7
        // erano lo stesso inchiostro, quello del glifo.
        assertEquals(
          puckRestLabelInk(accent, standardFilm, dark),
          puckLabelInk(accent, Color.Unspecified, standardFilm, dark),
        )
        assertEquals(
          puckRestInk(accent, standardFilm, dark),
          puckGlyphInk(accent, Color.Unspecified, standardFilm, dark),
        )
        var lastContrast = 0f
        for (level in listOf(FluidSystemContrast.Medium, 0.75f, FluidSystemContrast.High)) {
          val bar = tint.forContrast(level)
          assertEquals(GlassTintMode.Fixed, glassTintLiquidMode(bar))
          // La pellicola di prima si ricava da quella densa. Un colore di Compose tiene l'alfa a 8 bit: invertendo, il mezzo
          // livello si moltiplica per 1 / (1 - v).
          val back = filmBeforeContrast(bar.overlay, level)
          val tolerance = (1.5f / 255f) / (1f - FluidSystemContrast.veil(level))
          assertEquals("alfa a contrasto $level", standardFilm.alpha, back.alpha, tolerance)
          val label = puckLabelInk(accent, bar.overlay, back, dark)
          val under = glassPuckFilm(bar.overlay, dark)
          for (page in listOf(puckInkWorstPage(dark), greenCard, defaultPage, Color.Black, Color.White)) {
            val behind = under.compositeOver(page)
            val got = inkContrast(label, behind)
            val before = inkContrast(legibleInk(accent, bar.overlay, dark), behind)
            assertTrue("accento $accent, contrasto $level, pagina $page, dark=$dark: $got contro $before di prima", got >= before - 0.01f)
          }
          val reference = under.compositeOver(puckInkWorstPage(dark))
          val got = inkContrast(label, reference)
          assertTrue("accento $accent, contrasto $level, dark=$dark: $got", got >= PuckLabelMinContrast - 0.01f)
          assertTrue("più contrasto non ne dà meno: $got dopo $lastContrast", got >= lastContrast - 0.01f)
          lastContrast = got
        }
      }
    }
  }

  /**
   * F8.83 · Alessio sul Tab S9 (2/12): «la pillola non prendeva il colore dell'accento dell'app». A contrasto standard la
   * scheda scelta era [legibleInk] contro la pagina peggiore: sullo scuro un bianco appena tinto, sul chiaro l'Arancio e
   * il Verde a metà strada verso il nero. Ora è l'accento: Blu e Indaco quasi identici sui due lati, ogni accento della palette
   * con la sua tinta e almeno i due terzi della sua saturazione, e 3:1 sulla bolla sopra ogni pagina del tema.
   */
  @Test
  fun theSelectedTabIsTheAccentOfTheApp() {
    val presets = listOf("fluid", "ember", "ocean", "jade")
    for (dark in listOf(false, true)) {
      val film = if (dark) darkFilm else lightFilm
      val pages = if (dark) listOf(Color.Black, Color(0xFF0D0D0F), Color(0xFF1C1C1E), Color(0xFF2C2C2F), Color(0xFF2C2C2E))
      else listOf(Color.White, Color(0xFFF2F2F7), Color(0xFFEBEBF0), Color(0xFFE5E5EA))
      (accents(dark) + presets.map { name ->
        resolveFluidColorScheme(EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name), isDark = dark).primary
      }).forEach { accent ->
        val ink = puckRestInk(accent, film, dark)
        assertTrue("$accent, dark=$dark: tinta ${hue(ink)} contro ${hue(accent)}", hueGap(hue(ink), hue(accent)) < 3f)
        assertTrue("$accent, dark=$dark: croma ${chroma(ink)} contro ${chroma(accent)}", chroma(ink) >= chroma(accent) * 0.66f)
        val bubble = glassPuckFilm(film, dark)
        for (page in pages) {
          val behind = bubble.compositeOver(page)
          assertTrue("$ink da $accent sulla bolla sopra $page, dark=$dark: ${inkContrast(ink, behind)}",
            inkContrast(ink, behind) >= PuckInkMinContrast - 0.01f)
        }
        // Prima della F8.83: sullo scuro quasi bianco.
        if (dark) assertTrue("$accent: prima ${chroma(legibleInk(accent, film, true))}", chroma(legibleInk(accent, film, true)) < chroma(accent) * 0.3f)
      }
    }
    // Il Blu e l'Indaco di serie fanno già (quasi) 3:1 sulla bolla: restano l'accento a pochi livelli su 255 (il Blu sul
    // chiaro si sposta di 5 livelli, #0077FA), come la tinta di sistema in iOS.
    for (dark in listOf(false, true)) {
      val film = if (dark) darkFilm else lightFilm
      for (name in listOf("fluid", "ocean")) {
        val accent = resolveFluidColorScheme(EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name), isDark = dark).primary
        val ink = puckRestInk(accent, film, dark)
        assertTrue("$name dark=$dark: $accent -> $ink", maxOf(abs(ink.red - accent.red), abs(ink.green - accent.green), abs(ink.blue - accent.blue)) < 6f / 255f)
      }
    }
  }

  private fun oklab(c: Color): FloatArray {
    fun lin(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    val r = lin(c.red); val g = lin(c.green); val b = lin(c.blue)
    val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
    val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
    val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
    return floatArrayOf(
      0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
      1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
      0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
    )
  }

  private fun chroma(c: Color) = oklab(c).let { hypot(it[1], it[2]) }

  private fun hue(c: Color) = oklab(c).let { Math.toDegrees(atan2(it[2], it[1]).toDouble()).toFloat() }

  private fun hueGap(a: Float, b: Float) = abs(((a - b) % 360f + 540f) % 360f - 180f)

  private fun accents(isDark: Boolean): List<Color> = listOf(
    EngineSettings(accentMode = AccentMode.BRAND),
    EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "fluid"),
    EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember"),
    EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ocean"),
    EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade"),
  ).map { resolveFluidColorScheme(settings = it, isDark = isDark).primary }
}
