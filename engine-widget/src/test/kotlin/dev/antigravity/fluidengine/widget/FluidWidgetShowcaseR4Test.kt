package dev.antigravity.fluidengine.widget

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.LocalSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R4 (W3 opus 1) · La vetrina dei widget non costruisce le anteprime sul filo principale, e non le rifà a ogni sfoglio.
 *
 * Il caso del Tab S9 nel formato telefono: sfogliando Piccolo → Medio → Grande e indietro, 3 sfogli su 4 avevano un buco
 * di 63–82 ms fra due fotogrammi. La composizione di Glance (`GlanceRemoteViews.compose` resta sul dispatcher di chi
 * chiama) e il gonfiaggio delle `RemoteViews` giravano sul principale, e il pager buttava la pagina che usciva: tornando
 * a una taglia si rifaceva tutto. Qui si guarda **dove** gira quel lavoro e **quante volte**, non quanto dura (il tempo
 * vero è la traccia Perfetto sul tablet).
 */
@RunWith(RobolectricTestRunner::class)
// F8.53 · In italiano: le parole di serie della vetrina seguono la lingua del telefono, e la prova le confronta con
// `FluidWidgetShowcaseStrings()`.
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
class FluidWidgetShowcaseR4Test {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val context get() = RuntimeEnvironment.getApplication()
  private val provider by lazy { ComponentName(context, "dev.prova.AgendaWidget") }

  /** Una riga per composizione di Glance: la taglia, e vero se girava sul filo principale. */
  private val compositions = CopyOnWriteArrayList<Pair<DpSize, Boolean>>()

  /** Una riga per vista gonfiata dalle RemoteViews dell'anteprima: vero se sul filo principale. */
  private val inflations = CopyOnWriteArrayList<Boolean>()

  private val agenda by lazy {
    FluidWidgetEntry(provider, "Agenda", "Gli impegni di oggi, uno per riga.", FluidWidgetPreview.Glance { Agenda() })
  }

  @Composable
  private fun Agenda() {
    val size = LocalSize.current
    remember { compositions.add(size to onMain()) }
    val palette = engineWidgetPalette(context, EngineSettings())
    val layout = resolveEngineWidgetLayout(size)
    EngineWidgetSurface(palette, layout) {
      EngineWidgetHeader(title = "Agenda", subtitle = "Oggi", palette = palette, layout = layout)
    }
  }

  private fun onMain(): Boolean = Looper.myLooper() == Looper.getMainLooper()

  /**
   * La sonda del gonfiaggio: un `Factory2` sul gonfiatore dell'attività. `RemoteViews` lo clona nel suo contesto
   * (`RemoteViewsContextWrapper`) e il clone tiene il `Factory2`: ogni vista dell'anteprima passa di qui, dal filo che
   * la gonfia. Le viste della finestra (che non sono RemoteViews) non contano.
   */
  private fun probeInflation() {
    LayoutInflater.from(rule.activity).factory2 = object : LayoutInflater.Factory2 {
      override fun onCreateView(parent: View?, name: String, context: Context, attrs: AttributeSet): View? {
        if (fromRemoteViews(context)) inflations += onMain()
        return null
      }

      override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
        onCreateView(null, name, context, attrs)
    }
  }

  private fun fromRemoteViews(context: Context): Boolean {
    var current: Context? = context
    while (current != null) {
      if ("RemoteViews" in current.javaClass.name) return true
      current = (current as? ContextWrapper)?.baseContext
    }
    return false
  }

  @Test
  fun `l'anteprima si compone e si gonfia fuori dal filo principale`() {
    probeInflation()
    rule.setContent {
      FluidTheme(EngineSettings()) {
        Box(Modifier.width(400.dp)) {
          FluidWidgetPreviewBox(agenda, FluidWidgetSize.Medium, contentDescription = "Agenda media")
        }
      }
    }
    rule.waitUntil(GlanceFirstFrameMillis) { shown(FluidWidgetSize.Medium) != null }
    assertTrue("la sonda vede la composizione", compositions.isNotEmpty())
    assertTrue("la sonda vede il gonfiaggio", inflations.isNotEmpty())
    assertEquals(
      "la composizione di Glance sul filo principale (${compositions.count { it.second }} su ${compositions.size})",
      0, compositions.count { it.second },
    )
    assertEquals(
      "viste dell'anteprima gonfiate sul filo principale: ${inflations.count { it }} su ${inflations.size}",
      0, inflations.count { it },
    )
  }

  @Test
  fun `sfogliare le taglie avanti e indietro non rifa' le anteprime`() {
    probeInflation()
    rule.setContent {
      FluidTheme(EngineSettings()) {
        FluidWidgetShowcase(listOf(agenda), appName = "Pampa Widgets")
      }
    }
    rule.waitUntil(GlanceFirstFrameMillis) { shown(FluidWidgetSize.Small) != null }
    val pager = rule.onNodeWithTag(FluidWidgetShowcaseTags.Pager)
    // Avanti fino alla grande: ogni taglia arriva.
    for (size in listOf(FluidWidgetSize.Medium, FluidWidgetSize.Large)) {
      pager.performTouchInput { swipeLeft() }
      rule.waitForIdle()
      rule.onNodeWithText(FluidWidgetShowcaseStrings().sizeOf(size.label, size.columns, size.rows)).assertExists()
      rule.waitUntil(GlanceFirstFrameMillis) { shown(size) != null }
    }
    val built = compositions.size
    val inflated = inflations.size
    // E indietro fino alla piccola: niente da rifare, le anteprime ci sono già.
    for (size in listOf(FluidWidgetSize.Medium, FluidWidgetSize.Small)) {
      pager.performTouchInput { swipeRight() }
      rule.waitForIdle()
      rule.onNodeWithText(FluidWidgetShowcaseStrings().sizeOf(size.label, size.columns, size.rows)).assertExists()
      rule.waitUntil(GlanceFirstFrameMillis) { shown(size) != null }
    }
    val perSize = compositions.groupingBy { it.first }.eachCount()
    assertEquals(
      "una composizione per taglia, anche tornando indietro (composizioni per taglia: $perSize)",
      FluidWidgetSize.All.associate { it.dpSize to 1 }, perSize,
    )
    assertEquals("composizioni nel ritorno", built, compositions.size)
    assertEquals("viste gonfiate nel ritorno", inflated, inflations.size)
    assertEquals("viste gonfiate sul filo principale", 0, inflations.count { it })
  }

  /** Il telaio dell'anteprima che mostra [size] (già gonfiato e disposto alla sua misura), se c'è. */
  private fun shown(size: FluidWidgetSize): PreviewFrame? {
    val density = context.resources.displayMetrics.density
    val width = (size.width.value * density).toInt()
    val height = (size.height.value * density).toInt()
    var found: PreviewFrame? = null
    fun walk(v: View) {
      if (found != null) return
      if (v is PreviewFrame && v.childCount > 0 && kotlin.math.abs(v.width - width) <= 1 && kotlin.math.abs(v.height - height) <= 1) {
        found = v
      }
      if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(rule.activity.window.decorView)
    return found
  }
}

/** L'attesa della prima composizione di Glance, in tempo vero (come in `FluidWidgetShowcaseTest`). */
private const val GlanceFirstFrameMillis = 30_000L
