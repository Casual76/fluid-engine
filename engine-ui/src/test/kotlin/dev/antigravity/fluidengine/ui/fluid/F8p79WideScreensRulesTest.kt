package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.79 (M-93, M-94, Pampa Mail) · Le regole pure degli schermi larghi: dove comincia il pannello (quanto spazio occupa il
 * rail) e la taglia a cui la parola piu' lunga di una voce sta su una riga. Non servono Compose ne' un telefono.
 */
class F8p79WideScreensRulesTest {

  // --- M-93: il rail ------------------------------------------------------------------------------------

  @Test
  fun `il rail occupa 112 dp fra 600 e 1000 dp e niente altrove`() {
    val options = FluidAdaptiveNavigationOptions()
    assertEquals("la pillola del telefono non toglie spazio", 0.dp, options.railInset(360.dp))
    assertEquals(0.dp, options.railInset(599.dp))
    assertEquals(112.dp, options.railInset(600.dp))
    assertEquals(112.dp, options.railInset(840.dp))
    assertEquals(112.dp, options.railInset(999.dp))
    assertEquals("da 1000 dp la tab bar in alto o la barra laterale, senza rail", 0.dp, options.railInset(1000.dp))
    assertEquals(0.dp, options.railInset(1280.dp))
  }

  @Test
  fun `con keepRailOnWideScreens il rail resta anche oltre i 1000 dp`() {
    val options = FluidAdaptiveNavigationOptions(keepRailOnWideScreens = true)
    assertEquals(0.dp, options.railInset(400.dp))
    assertEquals(112.dp, options.railInset(1000.dp))
    assertEquals(112.dp, options.railInset(1600.dp))
  }

  @Test
  fun `il numero e' quello che la navigazione da' alla pagina, uno solo`() {
    assertEquals(FluidPaneSizes().rail, FluidAdaptiveNavigationOptions().railInset(700.dp))
    assertEquals(FluidTabBarDefaults.RailWidth + FluidTabBarDefaults.HorizontalMargin * 2, FluidAdaptiveNavigationOptions().railInset(700.dp))
  }

  // --- M-94: il testo grande ---------------------------------------------------------------------------

  @Test
  fun `le righe di una voce di barra laterale, una sotto il 130 per cento e tre da li in su`() {
    assertEquals(1, fluidSidebarWrapLines(1f))
    assertEquals(1, fluidSidebarWrapLines(1.29f))
    assertEquals(3, fluidSidebarWrapLines(1.3f))
    assertEquals(3, fluidSidebarWrapLines(2f))
  }

  /** Una parola larga mezzo em per lettera: 0,5 x taglia x lettere. */
  private val width: (String, Float) -> Float = { word, size -> word.length * size * 0.5f }

  @Test
  fun `al 100 per cento non si rimpicciolisce niente`() {
    assertEquals(11f, fluidFitWordSize(listOf("Impostazioni"), 11f, 1f, 40, width), 0.0001f)
    assertEquals(16f, fluidFitWordSize(listOf("Contrassegnati"), 16f, 1f, 40, width), 0.0001f)
  }

  @Test
  fun `se la parola piu' lunga ci sta la taglia e' quella data`() {
    // «Raccolte»: 8 lettere x 22 x 0,5 = 88 px, larghezza 100.
    assertEquals(22f, fluidFitWordSize(listOf("Raccolte"), 22f, 2f, 100, width), 0.0001f)
    assertEquals(32f, fluidFitWordSize(listOf("Posta", "in", "arrivo"), 32f, 2f, 200, width), 0.0001f)
  }

  @Test
  fun `la parola piu' lunga che non ci sta porta la taglia a quella che ci sta, e non sotto il 100 per cento`() {
    // 8 lettere a 22 sp = 88 px su 76: serve ~ 19 sp (19 x 8 x 0,5 = 76).
    val fitted = fluidFitWordSize(listOf("Posta", "Raccolte", "Chat"), 22f, 2f, 76, width)
    assertTrue("$fitted", fitted < 22f && fitted > 18f)
    assertTrue("la parola ci sta: ${width("Raccolte", fitted)}", width("Raccolte", fitted) <= 76f)
    // Una parola impossibile: si ferma alla taglia del 100% (22 / 2 = 11 sp), non va oltre.
    assertEquals(11f, fluidFitWordSize(listOf("Impostazionissime"), 22f, 2f, 40, width), 0.0001f)
  }

  @Test
  fun `una larghezza senza posto o nessuna parola non cambiano niente`() {
    assertEquals(22f, fluidFitWordSize(emptyList(), 22f, 2f, 76, width), 0.0001f)
    assertEquals(22f, fluidFitWordSize(listOf("Raccolte"), 22f, 2f, 0, width), 0.0001f)
  }

  @Test
  fun `le parole di un'etichetta sono quello che sta fra gli spazi`() {
    assertEquals(listOf("Posta", "in", "arrivo"), fluidWordsOf("Posta in arrivo"))
    assertEquals(listOf("Raccolte"), fluidWordsOf("Raccolte"))
    assertEquals(listOf("a", "b"), fluidWordsOf("  a \n b  "))
    assertEquals(emptyList<String>(), fluidWordsOf("   "))
  }
}
