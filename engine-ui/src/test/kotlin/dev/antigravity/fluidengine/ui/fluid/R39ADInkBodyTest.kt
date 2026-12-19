package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeCells
import dev.antigravity.fluidengine.ui.glass.field.glassBlackShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39 · AD-1, AD-2 (E-179) · L'inchiostro di un grande sta su ciò che si vede: il vetro, la sua pellicola, la pagina sopra. */
class R39ADInkBodyTest {
  private val black = GlassAdaptiveTarget(
    dark = true, luminance = 0f, smoothedLuminance = 0f, texture = 0f, color = Color.Black, measured = true,
  )
  private val blackStats = GlassBackdropStats(0f, 0f, 0f, 0f, 0f, 0f, 1f)

  /** La pellicola del menu sul tema chiaro, con dentro la sua quota di scrim, e quella del tema scuro. */
  private val light = Color(0.88f, 0.88f, 0.88f, 0.6f)
  private val dark = Color(0.22f, 0.22f, 0.24f, 0.6f)

  private fun sheet(
    film: Color = Color.Unspecified, cover: FluidSheetPageVeil? = null, darkTheme: Boolean = false,
  ) = GlassAdaptiveState().apply {
    this.film = film
    this.cover = cover
    reset(darkSide = darkTheme, flipping = false, inking = true)
    seed(black, blackStats, darkSide = darkTheme, continuous = true)
  }

  @Test fun `sopra il nero il vetro ha l'inchiostro chiaro, la pagina piena del tema il suo`() {
    assertTrue("solo vetro", sheet().inkOnDark)
    var alpha = 1f
    val page = FluidSheetPageVeil(Color.White, { alpha }, { 1f })
    val covered = sheet(cover = page)
    assertFalse("pagina bianca", covered.inkOnDark)
    assertEquals("un vetro annidato sta sul lato della pagina", 0f, covered.hostSide, 0f)
    assertEquals("il vetro coperto resta quello di prima", 1f, covered.sideNow, 0f)
    alpha = 0f
    assertTrue("pagina trasparente", sheet(cover = page).inkOnDark)
    assertEquals(1, covered.wanted(black))
    // Il pannello info del visore mescola già da sé: per lui il vetro resta com'era.
    alpha = 1f
    page.contentOwnsInk = true
    assertTrue("contenuto che si regola da sé", sheet(cover = page).inkOnDark)
  }

  @Test fun `una pagina scura tiene l'inchiostro chiaro`() {
    val page = FluidSheetPageVeil(Color(0xFF1B1B1E), { 1f }, { 1f })
    assertTrue(sheet(cover = page, darkTheme = true).inkOnDark)
  }

  @Test fun `la pellicola chiara tiene l'inchiostro scuro anche sul nero ed è piena`() {
    val menu = sheet(film = light)
    assertFalse(menu.inkOnDark)
    assertEquals(0f, menu.hostSide, 0f)
    assertTrue(menu.fill(GlassAdaptiveMaterial()).filmStaysLight)
    // La pellicola scura del tema scuro, una troppo leggera per restare chiara e il velo fanno come prima.
    val night = sheet(film = dark, darkTheme = true)
    assertTrue(night.inkOnDark)
    assertFalse(night.fill(GlassAdaptiveMaterial()).filmStaysLight)
    assertFalse(sheet(film = light.copy(alpha = 0.3f)).fill(GlassAdaptiveMaterial()).filmStaysLight)
    assertFalse(sheet().fill(GlassAdaptiveMaterial()).filmStaysLight)
  }

  @Test fun `il menu nato da un tasto girato ha subito l'inchiostro della sua pellicola`() {
    val button = GlassAdaptiveState().apply {
      reset(darkSide = false, flipping = true, inking = true)
      seed(black, blackStats, darkSide = false, continuous = false)
    }
    assertTrue("il tasto sul nero è girato", button.inkOnDark)
    fun panel(film: Color) = GlassAdaptiveState().apply {
      this.film = film
      reset(darkSide = false, flipping = false, inking = true)
      adopt(button, continuous = true)
    }
    assertTrue("col velo segue il tasto", panel(Color.Unspecified).inkOnDark)
    assertFalse(panel(light).inkOnDark)
  }

  @Test fun `il corpo con una pellicola è lei sopra lo sfondo, e non sale oltre il soffitto se può scurirlo`() {
    val profile = GlassLiquidProfile.Default
    for (backdrop in listOf(0f, 0.2f, 0.5f, 1f)) for (side in listOf(0f, 0.5f, 1f)) {
      assertTrue(glassLargeBodyLuma(backdrop, side, profile, light) > GlassLargeInkEqualContrastLuma)
    }
    // L'alfa di un `Color` ha 8 bit: il soffitto si raggiunge a meno di un livello.
    for (backdrop in listOf(0f, 0.5f, 1f)) {
      assertTrue(glassLargeBodyLuma(backdrop, 1f, profile, dark) <= profile.adaptive.darkCeiling + 1f / 255f)
    }
  }

  @Test fun `il fondo sotto la pellicola chiara è lei all'alfa di adesso sopra la parte scura dello sfondo`() {
    // Sul solo nero la pellicola è piena: il fondo è lei.
    val full = sheet(film = light).filmGround
    assertEquals(0.88f, luma(full), 0.01f)
    // Sopra una pagina bianca, al lato chiaro, la pellicola al 60% sopra il bianco.
    val white = GlassAdaptiveTarget(dark = false, luminance = 1f, smoothedLuminance = 1f, texture = 0f, color = Color.White, measured = true)
    val page = GlassAdaptiveState().apply {
      film = light
      reset(darkSide = false, flipping = false, inking = true)
      seed(white, GlassBackdropStats(1f, 0f, 0f, 1f, 1f, 1f, 1f), darkSide = false, continuous = true)
    }
    assertEquals(0.88f * 0.6f + 0.4f, luma(page.filmGround), 0.01f)
    // Il velo, la pellicola scura del tema scuro e una superficie senza misura non ne hanno.
    assertEquals(Color.Unspecified, sheet().filmGround)
    assertEquals(Color.Unspecified, sheet(film = dark, darkTheme = true).filmGround)
    assertEquals(Color.Unspecified, GlassAdaptiveState().apply { film = light }.filmGround)
  }

  private val luma = { c: Color -> 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue }

  /** Una lettura con le celle: [dark] celle su 256 a [low] (le ultime righe), le altre a [high]. */
  private fun split(dark: Int, low: Float, high: Float, withCells: Boolean = true): GlassBackdropStats {
    val values = FloatArray(256) { if (it >= 256 - dark) low else high }
    val mean = values.average().toFloat()
    val variance = values.map { (it - mean) * (it - mean) }.average().toFloat()
    return GlassBackdropStats(
      mean, variance, 0f, mean, mean, mean, 1f, cells = if (withCells) GlassProbeCells(values) else null,
    )
  }

  private fun target(stats: GlassBackdropStats) = GlassAdaptiveTarget(
    dark = stats.luminance < 0.5f, luminance = stats.luminance, smoothedLuminance = stats.luminance, texture = 0f,
    color = stats.color, measured = true,
  )

  private fun menuOver(stats: GlassBackdropStats) = GlassAdaptiveState().apply {
    film = light
    reset(darkSide = false, flipping = false, inking = true)
    seed(target(stats), stats, darkSide = false, continuous = true)
  }

  /** Il fondo vero sotto la parte più scura: la pellicola all'alfa della ricetta, senza arrotondare, sopra [low]. */
  private fun trueGround(stats: GlassBackdropStats, low: Float): Float {
    val alpha = light.alpha + (1f - light.alpha) * glassBlackShare(stats.luminance, stats.variance)
    return 0.88f * alpha + low * (1f - alpha)
  }

  @Test fun `AD-4 · a specchio, col nero solo sotto le ultime righe, il fondo è la pellicola sopra il nero`() {
    // Il 15% di nero in fondo e la foto chiara sopra: media − 1,25σ resta a ≈0,36, il nero vero è a zero.
    val stats = split(dark = 40, low = 0f, high = 0.88f)
    assertEquals(0f, stats.darkestCell, 0f)
    val ground = luma(menuOver(stats).filmGround)
    assertTrue("non più chiaro del vero: $ground", ground <= trueGround(stats, 0f) + 1e-4f)
    // Senza celle (il lettore finto) resta la stima di prima, più chiara: è quella che lasciava «Elimina» a 3,35.
    val estimated = luma(menuOver(split(dark = 40, low = 0f, high = 0.88f, withCells = false)).filmGround)
    assertTrue("$estimated contro $ground", estimated > ground + 0.1f)
  }

  @Test fun `AD-4 · il lato e la cella si arrotondano per difetto, a ottavi e a sedicesimi`() {
    // Una parte scura a 0,3 (sedicesimi: 0,25) e un lato che non cade su un ottavo.
    val stats = split(dark = 90, low = 0.3f, high = 0.95f)
    val share = glassBlackShare(stats.luminance, stats.variance)
    assertTrue("il lato non cade su un gradino: $share", share * 8f % 1f in 0.05f..0.95f)
    val ground = luma(menuOver(stats).filmGround)
    val exact = trueGround(stats, 0.3f)
    assertTrue("$ground non sopra $exact", ground <= exact)
    val floorAlpha = light.alpha + (1f - light.alpha) * (kotlin.math.floor(share * 8f) / 8f)
    assertEquals(0.88f * floorAlpha + 0.25f * (1f - floorAlpha), ground, 0.005f)
  }

  @Test fun `AD-4 · il fondo segue il tema anche con la stessa pellicola`() {
    val state = sheet(film = light)
    assertEquals(0.88f, luma(state.filmGround), 0.01f)
    state.reset(darkSide = true, flipping = false, inking = true)
    assertEquals(Color.Unspecified, state.filmGround)
    state.reset(darkSide = false, flipping = false, inking = true)
    assertEquals(0.88f, luma(state.filmGround), 0.01f)
  }

  @Test fun `AD-4 · due letture con la stessa media ma un'altra cella più scura non sono uguali`() {
    val a = split(dark = 4, low = 0.5f, high = 0.9f)
    val values = a.cells!!.values.copyOf().also { it[0] = 0.1f }
    val b = a.copy(cells = GlassProbeCells(values))
    assertFalse(glassReadingsAlike(target(a), a, target(b), b))
    assertTrue(glassReadingsAlike(target(a), a, target(a), a.copy()))
    val plain = a.copy(cells = null)
    assertTrue(glassReadingsAlike(target(plain), plain, target(plain), plain.copy()))
  }

  @Test fun `AD-5 · la fascia può passare fra i campioni anche su una lettura uniforme`() {
    // Livello della cella più scura e grigio misurato accanto alla E a 340 dpi. Le due righe di celle
    // condividono la fascia. A 7 px sfugge del tutto, a 21, 38 e 52 px ciascuna ne vede solo una parte.
    val red = Color(0xFFD70015)
    for ((low, grey) in listOf(0.88f to 213, 0.66f to 190, 0.44f to 166, 0.44f to 154)) {
      val state = menuOver(split(dark = 32, low = low, high = 0.88f))
      val background = Color(grey, grey, grey)
      val corrected = fluidInkOnFilmGround(red, state.filmInkGround)
      assertTrue("livello $low, $corrected su $background", fluidContrastRatio(corrected, background) >= 4.5f)
      assertTrue(corrected.red > corrected.green * 2f)
      assertEquals(Color(0xFF121214), fluidInkOnFilmGround(Color(0xFF121214), state.filmInkGround))
    }
    val full = sheet(film = light)
    assertTrue(full.filmInkGround.isSpecified)
    full.reset(darkSide = true, flipping = false, inking = true)
    assertEquals(Color.Unspecified, full.filmInkGround)
    assertEquals(Color.Unspecified, sheet().filmInkGround)
  }

  @Test fun `AD-6 · una fascia isolata corregge solo l'inchiostro del menu e il piatto lo ripristina subito`() {
    val band = split(dark = 32, low = 0.44f, high = 0.88f)
    val plain = split(dark = 0, low = 0f, high = 0.88f)
    val half = split(dark = 128, low = 0.44f, high = 0.88f)
    val ordinary = menuOver(band)
    val menu = menuOver(plain).apply { menuProbe = true }
    fun read(stats: GlassBackdropStats, texture: Float = 0f) {
      menu.seed(target(stats).copy(texture = texture), stats, darkSide = false, continuous = true)
    }
    read(band)
    assertTrue(luma(menu.filmInkGround) < luma(ordinary.filmInkGround))
    val body = menu.fill(GlassAdaptiveMaterial())
    val reference = ordinary.fill(GlassAdaptiveMaterial())
    assertEquals(reference.color, body.color)
    assertEquals(reference.darkness, body.darkness, 0f)
    assertEquals(reference.darkLevel, body.darkLevel, 0f)
    assertEquals(reference.lightLevel, body.lightLevel, 0f)
    val title = Color(0xFF121214)
    assertEquals(title, fluidInkOnFilmGround(title, menu.filmInkGround))
    read(plain)
    assertEquals(menuOver(plain).filmInkGround, menu.filmInkGround)
    read(band, texture = 1f)
    assertEquals(ordinary.filmInkGround, menu.filmInkGround)
    read(half)
    assertEquals(menuOver(half).filmInkGround, menu.filmInkGround)
    read(band.copy(cells = null))
    assertEquals(menuOver(band.copy(cells = null)).filmInkGround, menu.filmInkGround)
  }

  @Test fun `sul fondo vero un colore resta com'è se basta, se no si scurisce del minimo`() {
    val ground = Color(0.53f, 0.53f, 0.53f)
    val title = Color(0xFF121214)
    assertEquals(title, fluidInkOnFilmGround(title, ground))
    val grey = Color(0xFF45464F)
    val darker = fluidInkOnFilmGround(grey, ground)
    assertTrue(fluidContrastRatio(darker, ground) >= FluidFilmGroundContrast)
    assertTrue("del minimo", fluidContrastRatio(lerp(grey, Color.Black, 0.9f), ground) > fluidContrastRatio(darker, ground))
    val red = Color(0xFFB3261E)
    val stillRed = fluidInkOnFilmGround(red, Color(0.88f, 0.88f, 0.88f))
    assertTrue(fluidContrastRatio(stillRed, Color(0.88f, 0.88f, 0.88f)) >= FluidFilmGroundContrast)
    assertTrue("resta rosso", stillRed.red > stillRed.green * 2f)
    assertEquals(grey, fluidInkOnFilmGround(grey, Color.Unspecified))
  }
}
