package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.page.FluidPageBarNavigation
import dev.antigravity.fluidengine.ui.page.FluidPageBarRegistry
import dev.antigravity.fluidengine.ui.page.FluidPageBarSlot
import dev.antigravity.fluidengine.ui.page.fluidPageBarTopBand
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36-G · La navigazione:
 *
 * - **FT-02a** (Fluid Transit, alta priorità a11y): al 200% sul Tab S9 «Impostazioni» si leggeva «mpostazio» (tagliata
 *   in mezzo ai due lati) e la pillola, alta 67,8 dp, tagliava netti i discendenti di «Mappa» e «Oggi».
 * - **ENG-NEW-03** (Pampa Mail): la pillola ripiegata «Posta» poteva sparire lasciando il solo tasto «Scrivi».
 * - **PS-03** (Pampa Sounds): la barra dell'host sopra la pillola delle schede in alto, da 1000 dp.
 * - **ENG-NEW-04** (Pampa Mail): il pannello laterale aperto a mano che cambiava opacità sopra gli avatar. ENG-NEW-01
 *   (l'elenco misurato alla larghezza d'arrivo chiudendo il dettaglio) è ritirato: vedi la nota più sotto.
 */
class R36GTabBarNavigationTest {

  // ---- FT-02a: la scritta ------------------------------------------------------------------------------------------

  private val label = TextStyle(fontSize = 11.sp, lineHeight = 14.sp)

  @Test fun `FT-02a a fontScale 1 la scritta delle schede e' quella di sempre`() {
    assertEquals(11f to 14f, fluidTabLabelSizeDp(11f, 14f))
    val density = Density(2.625f, 1f)
    assertEquals(label, fluidTabLabelStyle(label, density))
    assertEquals(88.dp, fluidTabSlotWidth(88.dp, 11f))
  }

  @Test fun `FT-02a al 200 per cento la scritta si ferma a una volta e mezza, con l'interlinea per i discendenti`() {
    val (font, line) = fluidTabLabelSizeDp(22f, 28f)
    assertEquals(16.5f, font, 0.01f)
    assertEquals(21f, line, 0.01f)
    assertTrue("interlinea $line per una taglia $font", line >= font * FluidTabLabelMinLineRatio - 0.01f)
    // La curva non lineare di Android 14 comprime l'interlinea più della taglia (22 dp su 26): i discendenti restano dentro.
    val (font14, line14) = fluidTabLabelSizeDp(15f, 17f)
    assertEquals(15f, font14, 0.01f)
    assertTrue(line14 >= font14 * FluidTabLabelMinLineRatio - 0.01f)
    val density = Density(2.625f, 2f)
    val style = fluidTabLabelStyle(label, density)
    assertEquals(16.5f, with(density) { style.fontSize.toDp().value }, 0.05f)
    assertEquals(21f, with(density) { style.lineHeight.toDp().value }, 0.05f)
  }

  @Test fun `FT-02a su uno schermo largo lo slot cresce con la scritta, fino al tetto`() {
    assertEquals(132f, fluidTabSlotWidth(88.dp, 16.5f).value, 0.01f)
    assertEquals(88f * 1.2f, fluidTabSlotWidth(88.dp, 13.2f).value, 0.01f)
    assertEquals("mai oltre il tetto", 132f, fluidTabSlotWidth(88.dp, 40f).value, 0.01f)
    assertEquals("mai sotto la misura", 88f, fluidTabSlotWidth(88.dp, 9f).value, 0.01f)
    // Il Tab S9 in verticale (800 dp, margini 14): cinque schede da 132 ci stanno, lo slot resta quello cresciuto.
    val fitted = fittedTabWidth(800.dp - 28.dp, 0.dp, 0.dp, 8.dp, 5, fluidTabSlotWidth(88.dp, 16.5f))
    assertEquals(132f, fitted.value, 0.01f)
    // «Impostazioni» a 16,5 dp (circa 105 dp su una riga) sta nei 120 dp dello slot meno il margine: nessuna scala.
    assertEquals(1f, labelScale(wanted = 105, room = 132 - 12), 0f)
  }

  /** Review R36-G, punto 6: tre schede col tondo della ricerca partono da 105 dp; crescono fino a 132 e non oltre. */
  @Test fun `FT-02a anche le schede accanto al tondo della ricerca si fermano a 132 dp`() {
    val wide = 105.42.dp
    assertEquals("a fontScale 1 com'era", wide.value, fluidTabSlotWidth(wide, 11f, tabWidth = 88.dp).value, 0.01f)
    assertEquals(132f, fluidTabSlotWidth(wide, 16.5f, tabWidth = 88.dp).value, 0.01f)
    assertEquals("in proporzione sotto il tetto", 105.42f * 11.5f / 11f, fluidTabSlotWidth(wide, 11.5f, tabWidth = 88.dp).value, 0.01f)
    assertEquals("mai sotto il punto di partenza", wide.value, fluidTabSlotWidth(wide, 9f, tabWidth = 88.dp).value, 0.01f)
    assertEquals(132f, fluidTabSlotWidth(88.dp, 16.5f, tabWidth = 88.dp).value, 0.01f)
  }

  /**
   * Review R36-G, punto 5: una scritta rimpicciolita riceve dalla cella la sua altezza **già scalata** (quella intrinseca).
   * Misurarla con quell'altezza prima della scala la tagliava in fondo e poi la rimpiccioliva: va misurata con l'altezza
   * divisa per la scala, intera, e poi scalata.
   */
  @Test fun `FT-02a una scritta rimpicciolita non si taglia prima di essere scalata`() {
    val slot = 152
    for ((what, width) in listOf("a 0,75 e coi puntini" to 290, "a 0,84" to 180, "a 0,75 esatto" to 203)) {
      val line = TextLine(w = width, h = 52)
      val intrinsic = with(FloatingTabLabelPolicy) { Measure.maxIntrinsicHeight(listOf(line), slot) }
      assertTrue("$what: l'intrinseca è scalata ($intrinsic)", intrinsic < line.h)
      val result = with(FloatingTabLabelPolicy) { Measure.measure(listOf(line), Constraints(maxWidth = slot, maxHeight = intrinsic)) }
      val given = requireNotNull(line.given)
      assertTrue("$what: la Text riceve ${given.maxHeight} px per una riga di ${line.h}", given.maxHeight >= line.h)
      assertEquals("$what: il box è la riga intera scalata", intrinsic, result.height)
      assertTrue("$what: e sta nella cella", result.height <= intrinsic)
    }
  }

  @Test fun `FT-02a una scritta che non ci sta nemmeno rimpicciolita si misura di nuovo e finisce in puntini`() {
    // Telefono, cinque schede: 76 dp di posto (x2 px) per «Impostazioni» a 22 dp (145 dp).
    val room = 152
    val wanted = 290
    val fit = floatingTabLabelFitWidth(wanted, room)
    requireNotNull(fit) { "una scritta di $wanted px in $room px va misurata di nuovo, non centrata sotto il ritaglio" }
    assertTrue("la scritta rimisurata, scalata, sta nello slot: ${fit * MinLabelScale} <= $room", fit * MinLabelScale <= room + 0.5f)
    assertTrue("e lo riempie", fit * MinLabelScale >= room - 1f)
    assertNull("una scritta che ci sta resta com'è", floatingTabLabelFitWidth(wanted = 100, room = room))
    assertNull("anche rimpicciolita fino a 0,75", floatingTabLabelFitWidth(wanted = 200, room = room))
    assertNull("senza un posto misurato niente", floatingTabLabelFitWidth(wanted = 200, room = Constraints.Infinity))
  }

  // ---- FT-02a: l'altezza della pillola -------------------------------------------------------------------------------

  private object Scope : IntrinsicMeasureScope {
    override val density = 2.625f
    override val fontScale = 2f
    override val layoutDirection = LayoutDirection.Ltr
  }

  /** Una scritta di una riga: larga [w] px, alta [h] px (la Text dell'engine non va a capo). */
  private class Label(val w: Int, val h: Int) : IntrinsicMeasurable {
    override val parentData: Any? get() = null
    override fun minIntrinsicWidth(height: Int) = w
    override fun maxIntrinsicWidth(height: Int) = w
    override fun minIntrinsicHeight(width: Int) = h
    override fun maxIntrinsicHeight(width: Int) = h
  }

  @Test fun `FT-02a la passata intrinseca della pillola vede la scritta intera, come la misura`() {
    // «Oggi» al 200%: larga 60 dp, alta 26 dp, in uno slot da 76 dp. Ci sta: nessuna scala.
    val px = Scope.density
    val oggi = Label(w = (60 * px).roundToInt(), h = (26 * px).roundToInt())
    val slot = (76 * px).roundToInt()
    val height = with(FloatingTabLabelPolicy) { Scope.maxIntrinsicHeight(listOf(oggi), slot) }
    assertEquals(
      "IntrinsicSize.Max della riga deve contare la scritta intera (era ridotta a 0,75 dalla larghezza segnaposto)",
      oggi.h, height,
    )
    assertEquals(oggi.h, with(FloatingTabLabelPolicy) { Scope.minIntrinsicHeight(listOf(oggi), slot) })
    // Una scritta che si rimpicciolisce davvero conta la sua altezza rimpicciolita, come nella misura.
    val long = Label(w = (95 * px).roundToInt(), h = (26 * px).roundToInt())
    val scaled = with(FloatingTabLabelPolicy) { Scope.maxIntrinsicHeight(listOf(long), slot) }
    assertEquals(floatingTabLabelIntrinsicHeight(long.h, long.w, slot), scaled)
    assertTrue(scaled < long.h)
  }

  private object Measure : MeasureScope {
    override val density = 2f
    override val fontScale = 2f
    override val layoutDirection = LayoutDirection.Ltr
  }

  /** Una Text di una riga: larga [w] e alta [h] px; misurata più bassa, si taglia (come la Text vera, che ritaglia). */
  private class TextLine(val w: Int, val h: Int) : Measurable {
    var given: Constraints? = null
    override val parentData: Any? get() = null
    override fun minIntrinsicWidth(height: Int) = w
    override fun maxIntrinsicWidth(height: Int) = w
    override fun minIntrinsicHeight(width: Int) = h
    override fun maxIntrinsicHeight(width: Int) = h
    override fun measure(constraints: Constraints): Placeable {
      given = constraints
      return object : Placeable() {
        init {
          measuredSize = IntSize(minOf(w, constraints.maxWidth), minOf(h, constraints.maxHeight))
        }
        override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
        override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (GraphicsLayerScope.() -> Unit)?) = Unit
      }
    }
  }

  @Test fun `FT-02a al 200 per cento la scritta riceve l'altezza della sua riga intera, ascendenti e discendenti`() {
    // Il Tab S9 in verticale al 200% (Pampa Store e Fluid Transit): «Home», «Account», «Oggi», «Mappa» ci stanno in larghezza
    // nello slot da 76 dp (2x), e la scritta è alta 26 dp (la riga intera, discendenti compresi). La riga della pillola si
    // misura con IntrinsicSize.Max: la colonna della scheda chiede l'altezza intrinseca della scritta, e poi le dà quella.
    val slot = 152
    for ((word, widthDp) in listOf("Home" to 50, "Account" to 74, "Oggi" to 44, "Mappa" to 62)) {
      val line = TextLine(w = widthDp * 2, h = 52)
      val intrinsic = with(FloatingTabLabelPolicy) { Measure.maxIntrinsicHeight(listOf(line), slot) }
      // La cella dà alla scritta quanto la riga ha misurato per lei (né più né meno).
      val result = with(FloatingTabLabelPolicy) { Measure.measure(listOf(line), Constraints(maxWidth = slot, maxHeight = intrinsic)) }
      val given = requireNotNull(line.given)
      assertTrue("«$word»: la Text riceve ${given.maxHeight} px per una riga di ${line.h}: il fondo dei glifi si taglia",
        given.maxHeight >= line.h)
      assertEquals("«$word»: il box della scritta è alto quanto la sua riga", line.h, result.height)
    }
  }

  @Test fun `FT-02a la pillola contiene icona, scritta e margini senza tagliare i discendenti`() {
    // I conti della scheda aperta: 4 + 6 di margine, icona 28, -2 di accostamento, la scritta, 6 + 4.
    val (_, line) = fluidTabLabelSizeDp(22f, 26f)
    val content = 4f + 6f + 28f - 2f + line + 6f + 4f
    assertTrue("la riga ($content dp) cresce oltre il pavimento quando serve", content > FluidFloatingTabBarDefaults.OpenHeight.value)
    val oneX = 4f + 6f + 28f - 2f + 14f + 6f + 4f
    assertEquals("a fontScale 1 il contenuto fa 60 dp e il pavimento resta 62", 60f, oneX, 0f)
  }

  // ---- ENG-NEW-03 --------------------------------------------------------------------------------------------------

  @Test fun `ENG-NEW-03 la pillola ripiegata non sparisce lasciando il solo tasto azione`() {
    val scope = FluidFloatingTabBarScopeImpl()
    scope.tab("posta", {}, {}, {})
    scope.tab("chat", {}, {}, {})
    scope.standaloneTab("scrivi", {}, FluidStandaloneAnchor.PinnedEnd, {})
    assertTrue(scope.pinnedStandalone)
    assertEquals("posta", fluidFoldedInlineTab(scope, "posta")?.key)
    assertEquals("chat", fluidFoldedInlineTab(scope, "chat")?.key)
    // Una rotta che non è una scheda (un dettaglio, un indirizzo con argomenti) e nessuna scelta precedente.
    assertEquals("posta", fluidFoldedInlineTab(scope, "posta/thread/42")?.key)
    assertEquals("posta", fluidFoldedInlineTab(scope, null)?.key)
    // L'ultima scelta vince sulla prima scheda.
    scope.previousKey = "chat"
    assertEquals("chat", fluidFoldedInlineTab(scope, "posta/thread/42")?.key)
  }

  /** Review R36-G, punto 8: anche l'inchiostro in volo della piega (con la ricerca) ha sempre la sua scheda. */
  @Test fun `ENG-NEW-03 nella piega con la ricerca la scheda c'e' sempre`() {
    val scope = FluidFloatingTabBarScopeImpl()
    scope.tab("posta", {}, {}, {})
    scope.standaloneTab("cerca", {}, FluidTabRole.Search, {})
    assertEquals("posta", fluidFoldedInlineTab(scope, "cerca", searching = true)?.key)
    assertEquals("posta", fluidFoldedInlineTab(scope, "altro", searching = true)?.key)
  }

  @Test fun `ENG-NEW-03 senza schede la pillola non c'e'`() {
    val scope = FluidFloatingTabBarScopeImpl()
    scope.standaloneTab("scrivi", {}, FluidStandaloneAnchor.PinnedEnd, {})
    assertNull(fluidFoldedInlineTab(scope, "posta"))
  }

  // ---- PS-03 -------------------------------------------------------------------------------------------------------

  @Test fun `PS-03 la barra dell'host conta la fascia della tab bar in alto della pagina`() {
    val registry: FluidPageBarRegistry = mutableStateMapOf()
    val shell = FluidPageBarSlot("shell", registry)
    val other = FluidPageBarSlot("dettaglio", registry)
    assertEquals(0.dp, fluidPageBarTopBand(registry, "shell"))
    val navigation = FluidPageBarNavigation()
    assertEquals("di serie nessuna fascia", 0.dp, navigation.topBand)
    navigation.topBand = 64.dp
    shell.navigation = navigation
    assertEquals("la capsula in alto e i suoi margini", 64.dp, fluidPageBarTopBand(registry, "shell"))
    assertEquals("una pagina senza navigazione dentro", 0.dp, fluidPageBarTopBand(registry, other.page))
    assertEquals(0.dp, fluidPageBarTopBand(registry, null))
    navigation.topBand = (-4).dp
    assertEquals("mai negativa", 0.dp, fluidPageBarTopBand(registry, "shell"))
  }

  /** Review R36-G, punto 7: la fascia va alla barra dell'host solo nella forma «tab bar in alto». */
  @Test fun `PS-03 la navigazione pubblica la fascia solo con la tab bar in alto`() {
    assertEquals(64.dp, fluidNavigationBarTopBand(AdaptiveForm.Top, 64.dp))
    // Il rail da 600 a 999 dp col campo della ricerca in cima: la fascia del campo resta della pagina.
    assertEquals(0.dp, fluidNavigationBarTopBand(AdaptiveForm.Rail, 120.dp))
    assertEquals(0.dp, fluidNavigationBarTopBand(AdaptiveForm.Sections, 120.dp))
    assertEquals(0.dp, fluidNavigationBarTopBand(AdaptiveForm.Sidebar, 30.dp))
    assertEquals(0.dp, fluidNavigationBarTopBand(AdaptiveForm.Bottom, 90.dp))
  }

  // ---- ENG-NEW-01 --------------------------------------------------------------------------------------------------
  // Ritirato nella chiusura di R36: misurare l'elenco alla larghezza d'arrivo mentre il dettaglio esce staccava i tasti
  // della barra della lista dal loro vetro (fino a 257 px, `F8p103bJourneyFollowsTest`, `F8p128PhoneMailBarTest`,
  // `F8p103BarGlassFollowsTest`) e spostava il bordo fra lista e messaggio (`F8p81NavigationSidebarTest`). L'elenco torna a
  // seguire il bordo a ogni fotogramma, come in R35; il riflusso che Pampa Mail ha visto va ripensato insieme al vetro
  // della barra.

  // ---- ENG-NEW-04 --------------------------------------------------------------------------------------------------

  @Test fun `ENG-NEW-04 sul pannello aperto a mano la luce del contenuto entra con la misura del vetro, senza salto`() {
    assertEquals(0f, fluidSidebarContentLightAlpha(measured = false, measureShare = 1f, reveal = 1f, overlay = 1f), 0f)
    // Il fotogramma della prima lettura arrivata tardi: la misura vale ancora zero, e la luce con lei.
    assertEquals(0f, fluidSidebarContentLightAlpha(measured = true, measureShare = 0f, reveal = 1f, overlay = 1f), 1e-6f)
    var previous = 0f
    for (step in 0..10) {
      val share = step / 10f
      val alpha = fluidSidebarContentLightAlpha(measured = true, measureShare = share, reveal = 1f, overlay = 1f)
      assertTrue("la luce sale con la misura ($previous -> $alpha)", alpha >= previous && alpha - previous <= 0.013f)
      previous = alpha
    }
    assertEquals(SidebarContentLightAlpha, previous, 1e-6f)
  }

  /** Review R36-G, punto 10: la barra accanto alla pagina (dock 1, overlay 0) resta quella della R35, al bit. */
  @Test fun `ENG-NEW-04 la barra laterale ancorata resta quella della R35`() {
    for (share in listOf(0f, 0.25f, 0.5f, 1f)) for (reveal in listOf(0f, 0.4f, 1f)) {
      // R35: `.12f * amount()` appena misurato, senza la quota della misura.
      val r35 = 0.12f * reveal
      assertEquals("misura $share, apertura $reveal", r35, fluidSidebarContentLightAlpha(true, share, reveal, overlay = 0f), 0f)
      assertEquals(0f, fluidSidebarContentLightAlpha(false, share, reveal, overlay = 0f), 0f)
    }
    assertEquals("e niente fondo", 0f, fluidSidebarOverlayFloorAlpha(0f), 0f)
  }

  @Test fun `ENG-NEW-04 aperta a mano sopra la pagina la barra ha un fondo continuo`() {
    assertEquals("accanto alla pagina com'era", 0f, fluidSidebarOverlayFloorAlpha(0f), 0f)
    assertEquals(SidebarOverlayFloorAlpha, fluidSidebarOverlayFloorAlpha(1f), 1e-6f)
    assertTrue("abbastanza da non leggere gli avatar sotto le voci", SidebarOverlayFloorAlpha >= 0.5f)
    var previous = 0f
    for (step in 1..20) {
      val alpha = fluidSidebarOverlayFloorAlpha(step / 20f)
      assertTrue(alpha > previous && alpha - previous <= SidebarOverlayFloorAlpha / 20f + 1e-6f)
      previous = alpha
    }
  }
}
