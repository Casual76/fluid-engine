package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * K-14 · Le parti pure di [FluidLiveDictationText]: la parola nuova, l'unione del finale col parziale, il ritorno del
 * colore, la pressione, la conversione delle ombre e i conti della leggibilità di `design/T15/NOTE.md`.
 * Le prove a pixel, TalkBack e il dito sono nella sample (`LiveDictationTextTest`), dove c'è Compose in prova.
 */
class FluidLiveDictationTextTest {

  @Test fun `la parola nuova e' l'ultima, senza la punteggiatura attorno`() {
    val text = "che tempo farà domani a Firenze"
    assertEquals(TextRange(24, 31), FluidLiveDictation.latestWord(text))
    assertEquals("Firenze", last(text))
    assertEquals("Firenze", last("a Firenze?!  "))
    assertEquals("dell'acqua", last("un bicchiere dell'acqua"))
    assertEquals("Emilia-Romagna", last("in Emilia-Romagna."))
    assertEquals("otto", last("alle 8 e otto"))
    assertEquals("שלום", last("מה שלום"))
    assertNull(FluidLiveDictation.latestWord(""))
    assertNull(FluidLiveDictation.latestWord("  ... "))
  }

  private fun last(text: String) = FluidLiveDictation.latestWord(text)!!.let { text.substring(it.min, it.max) }

  @Test fun `le parole prima della nuova la riconoscono quando il riconoscitore riscrive la coda`() {
    assertEquals(0, FluidLiveDictation.wordsBefore("ciao", 0))
    assertEquals(3, FluidLiveDictation.wordsBefore("che tempo farà domani", 15))
    assertEquals(1, FluidLiveDictation.wordsBefore("dell'acqua fresca", 11))
  }

  @Test fun `la parola nuova e wordsBefore reggono segni combinanti e code point non BMP`() {
    // NFD (accento separato), dieresi NFD, ebraico con nikud, devanagari con virama/vocali, CJK Ext B (surrogati).
    assertEquals("perche\u0301", last("perche\u0301"))
    assertEquals("nai\u0308f", last("molto nai\u0308f!"))
    assertEquals("שָׁלוֹם", last("מָה שָׁלוֹם"))
    assertEquals("नमस्ते", last("आप नमस्ते"))
    assertEquals("𠮷", last("hello 𠮷"))
    assertEquals("ciao", last("ciao 😀"))
    assertEquals("ciao", last("ciao \u0301"))
    assertNull(FluidLiveDictation.latestWord("  \u0301\u0302  "))
    assertEquals("perche\u0301-no", last("dico perche\u0301-no"))
    assertEquals(1, FluidLiveDictation.wordsBefore("nai\u0308f ciao", 6))
    assertEquals(2, FluidLiveDictation.wordsBefore("hello 𠮷 ciao", 9))
  }

  @Test fun `il finale e il parziale si uniscono con uno spazio solo`() {
    assertEquals("che tempo farà", FluidLiveDictation.join("che tempo ", " farà"))
    assertEquals("che", FluidLiveDictation.join("", "che"))
    assertEquals("che", FluidLiveDictation.join("che", "  "))
    assertEquals("", FluidLiveDictation.join(" ", ""))
  }

  @Test fun `la parola nuova resta colorata 700 ms e torna normale a 900 ms`() {
    val d = FluidLiveDictationDefaults
    assertEquals(900, d.LatestWordMillis)
    assertEquals(1f, d.accentWeight(0f), 0f)
    assertEquals(1f, d.accentWeight(700f / 900f), 1e-4f)
    assertEquals(.5f, d.accentWeight(800f / 900f), 1e-4f)
    assertEquals(0f, d.accentWeight(1f), 0f)
    // Senza rimbalzi: mai sopra 1, mai sotto 0, e mai di nuovo su.
    var last = 1f
    for (i in 0..90) {
      val w = d.accentWeight(i / 90f)
      assertTrue(w in 0f..1f && w <= last + 1e-6f)
      last = w
    }
  }

  @Test fun `la pressione e' l'inchiostro al 14 per cento nel chiaro e al 18 nello scuro`() {
    val light = FluidLiveDictationDefaults.pressColor(Color(0xFF141925))
    val dark = FluidLiveDictationDefaults.pressColor(Color(0xFFFFFFFF))
    // Il canale alfa di un colore sRGB ha 8 bit: 0,14 diventa 36/255.
    assertEquals(.14f, light.alpha, .5f / 255f)
    assertEquals(.18f, dark.alpha, .5f / 255f)
    assertEquals(Color(0xFF141925).copy(alpha = .14f), light)
    assertEquals(.97f, FluidLiveDictationDefaults.PressScale, 0f)
    assertEquals(100, FluidLiveDictationDefaults.PressScaleMillis)
    assertEquals(280, FluidLiveDictationDefaults.PressGrowMillis)
    assertEquals(180f, FluidLiveDictationDefaults.PressDiameter.value, 0f)
  }

  @Test fun `le ombre del prototipo diventano raggi di Android con la stessa deviazione standard`() {
    // CSS: sigma = raggio / 2. Skia: sigma = 0,57735 × r + 0,5.
    for (css in floatArrayOf(6f, 12f, 20f, 36f, 60f)) {
      val r = FluidLiveDictationDefaults.shadowRadius(css)
      assertEquals(css / 2f, .57735f * r + .5f, 1e-3f)
    }
    assertEquals(listOf(6f, 12f, 20f), FluidLiveDictationDefaults.HaloShadows.map { it.value })
    assertEquals(5f, FluidLiveDictationDefaults.HaloStroke.value, 0f)
    assertEquals(24f, FluidLiveDictationDefaults.TextSize.value, 0f)
    assertEquals(4, FluidLiveDictationDefaults.MaxLines)
    assertEquals(16f, FluidLiveDictationDefaults.TouchMargin.value, 0f)
  }

  /**
   * I conti di «I conti della leggibilità» (NOTE.md di T15.2b), rifatti qui: il caso peggiore sopra i quattro colori di
   * `under` e gli 11 colori del fascio «Aurora di Aria» al massimo, presi pieni, con l'alone che copre il colore sotto
   * all'83 % in chiaro e al 70 % in scuro (misurato nel prototipo a 2 dp dalle lettere). La mescola è in sRGB, come nel
   * browser. I numeri tornano al centesimo con quelli della tabella.
   */
  @Test fun `i conti della leggibilita' di NOTE tornano, e con l'alone tutto passa 3 a 1`() {
    val lightUnder = listOf(0xFFE4DFF4, 0xFF9774F2, 0xFF5E7AF2, 0xFF49C0B7)
    val darkUnder = listOf(0xFF16141F, 0xFF5F449A, 0xFF3B4E9A, 0xFF247F79)
    val lightGlow = listOf(0xFF2F55F0, 0xFF7B4DF0, 0xFF12B3A1, 0xFF3D8EF0, 0xFF9466F0, 0xFF2948E0, 0xFF10BD9E, 0xFF8C7BFF, 0xFFB08CFF, 0xFF6CC0FF, 0xFF2FD9B0)
    val darkGlow = listOf(0xFF5A7DFF, 0xFF9A6BFF, 0xFF2FD6C3, 0xFF5AA9FF, 0xFFB07FFF, 0xFF3F63FF, 0xFF35E0B8, 0xFFFFFFFF, 0xFFB48CFF, 0xFF4FF0D0, 0xFF5C8CFF)

    // In doppia precisione, come il browser del prototipo: un Color di Compose arrotonderebbe la mescola a 8 bit.
    fun worst(ink: Long, halo: Long, cover: Float?, grounds: List<Long>): Float = grounds.minOf { ground ->
      val under = if (cover == null) rgb(ground) else DoubleArray(3) { rgb(halo)[it] * cover + rgb(ground)[it] * (1 - cover) }
      contrast(rgb(ink), under).toFloat()
    }

    val light = lightUnder + lightGlow
    val dark = darkUnder + darkGlow
    fun near(expected: Float, actual: Float) = assertTrue("atteso $expected, calcolato $actual", abs(expected - actual) < .006f)
    // Parole dettate.
    near(2.59f, worst(0xFF141925, 0xFFE4DFF4, null, light))
    near(10.57f, worst(0xFF141925, 0xFFE4DFF4, .83f, light))
    near(1.00f, worst(0xFFFFFFFF, 0xFF16141F, null, dark))
    near(6.75f, worst(0xFFFFFFFF, 0xFF16141F, .70f, dark))
    // La parola appena detta, colorata.
    near(1.07f, worst(0xFF5B3FE8, 0xFFE4DFF4, null, light))
    near(3.80f, worst(0xFF5B3FE8, 0xFFE4DFF4, .83f, light))
    near(1.03f, worst(0xFFC9BCFF, 0xFF16141F, null, dark))
    near(3.90f, worst(0xFFC9BCFF, 0xFF16141F, .70f, dark))
  }

  private fun rgb(argb: Long) = doubleArrayOf((argb shr 16 and 0xFF) / 255.0, (argb shr 8 and 0xFF) / 255.0, (argb and 0xFF) / 255.0)
  private fun luminance(c: DoubleArray): Double {
    fun ch(v: Double) = if (v <= .04045) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
    return .2126 * ch(c[0]) + .7152 * ch(c[1]) + .0722 * ch(c[2])
  }
  private fun contrast(a: DoubleArray, b: DoubleArray): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + .05) / (minOf(la, lb) + .05)
  }

  /**
   * L'azione di TalkBack nelle lingue dell'engine. Le prove di engine-ui non caricano le risorse Android, quindi si
   * leggono i file; la sample la legge da Android in italiano (`LiveDictationTextTest`).
   */
  @Test fun `l'azione di TalkBack e' scritta in inglese e in italiano`() {
    fun label(dir: String): String {
      val xml = java.io.File("src/main/res/$dir/fluid_live_dictation.xml").readText()
      return Regex("""name="fluid_live_dictation_commit">([^<]*)<""").find(xml)!!.groupValues[1].replace("\\'", "'")
    }
    assertEquals("insert as is", label("values"))
    assertEquals("inserire così com'è", label("values-it"))
  }
}
