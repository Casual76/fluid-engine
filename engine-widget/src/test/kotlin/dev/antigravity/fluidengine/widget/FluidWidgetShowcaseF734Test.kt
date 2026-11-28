package dev.antigravity.fluidengine.widget

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * F7.34 · Lo sfoglio delle taglie non passa sotto ritagli a path.
 *
 * Sul Tab S9 (tracce di R4-prestazioni) ogni fotogramma dello sfoglio caricava sulla GPU 10–28 maschere disegnate dalla
 * CPU: la scheda intera (974×1586 px), la «Home» e una per ogni pezzo del widget sotto di loro, 1,5–2,4 ms del
 * RenderThread su 6–8. Le fa Skia per un ritaglio antialias **a path** (`clip` con la forma continua sopra i 256 px, vedi
 * `ContinuousCornerShape`), e le rifà a ogni fotogramma in cui il contenuto sotto il ritaglio si ridisegna: il pager che
 * si muove dentro la «Home» dentro la scheda. Al PC le maschere non si vedono (Robolectric non ha la GPU di Android): qui
 * si conta la loro causa, i nodi sopra il pager che ritagliano con un contorno a path alla loro misura.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FluidWidgetShowcaseF734Test {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context get() = RuntimeEnvironment.getApplication()

  private val entry by lazy {
    FluidWidgetEntry(
      ComponentName(context, "dev.prova.AgendaWidget"),
      "Agenda",
      "Gli impegni di oggi, uno per riga.",
      FluidWidgetPreview.Image(android.R.drawable.ic_menu_agenda),
    )
  }

  @Test
  fun ilPagerDelleTaglieNonStaSottoRitagliAPath() {
    show(home = null)
    val clips = pathClipsAbovePager()
    assertEquals("ritagli a path sopra il pager delle taglie: $clips", emptyList<String>(), clips)
  }

  @Test
  fun conLaFotoDellaHomeNemmeno() {
    show(home = { Box(Modifier.fillMaxSize().background(Color(0xFF3355AA))) })
    val clips = pathClipsAbovePager()
    assertEquals("ritagli a path sopra il pager delle taglie, con la foto: $clips", emptyList<String>(), clips)
  }

  /** La vetrina nella colonna del Tab S9 nel formato telefono: 371 dp, la scheda di 974 px delle tracce. */
  private fun show(home: (@androidx.compose.runtime.Composable () -> Unit)?) {
    rule.setContent {
      FluidTheme(EngineSettings()) {
        Box(Modifier.width(371.dp)) {
          FluidWidgetShowcase(listOf(entry), appName = "Pampa Widgets", home = home)
        }
      }
    }
    rule.waitForIdle()
  }

  /**
   * I nodi dal pager in su con un `graphicsLayer` che ritaglia (`clip`) a una forma il cui contorno, alla misura del
   * nodo, è un path (`Outline.Generic`): ognuno è un ritaglio a maschera della CPU sul telefono.
   */
  private fun pathClipsAbovePager(): List<String> {
    val density = Density(context.resources.displayMetrics.density)
    var info: LayoutInfo? = rule.onNodeWithTag(FluidWidgetShowcaseTags.Pager).fetchSemanticsNode().layoutInfo
    val found = ArrayList<String>()
    var layers = 0
    while (info != null) {
      for (modifier in info.getModifierInfo()) {
        val element = modifier.modifier
        if (element.javaClass.simpleName != "GraphicsLayerElement") continue
        layers++
        val clip = read(element, "getClip") as Boolean
        val shape = read(element, "getShape") as Shape
        if (!clip) continue
        val size = modifier.coordinates.size
        val outline = shape.createOutline(Size(size.width.toFloat(), size.height.toFloat()), LayoutDirection.Ltr, density)
        if (outline is Outline.Generic) found += "${shape.javaClass.simpleName} ${size.width}×${size.height} px"
      }
      info = info.parentInfo
    }
    // La sonda deve vedere i layer: almeno quello del pager (`clipScrollableContainer`), se no conterebbe zero per forza.
    check(layers > 0) { "nessun GraphicsLayerElement sopra il pager: la sonda non legge piu' i modificatori di Compose" }
    return found
  }

  /** Un campo dell'elemento di Compose (interno): il getter, anche col nome di un membro interno (`getClip$ui_release`). */
  private fun read(element: Any, getter: String): Any? {
    val method = element.javaClass.declaredMethods.first { it.parameterCount == 0 && (it.name == getter || it.name.startsWith("$getter$")) }
    method.isAccessible = true
    return method.invoke(element)
  }
}
