package dev.antigravity.fluidengine.sample.r39

import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidCollapsingTitle
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTitleCollapse
import dev.antigravity.fluidengine.ui.fluid.fluidTitleCollapseOrigin
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTitleCollapse
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * R39 · **FY-66** (Fluidify) · `FluidCollapsingTitle` nella lista dell'app, con `rememberFluidTitleCollapse` che riceve
 * un'altezza della barra diversa dalla cima del `contentPadding` della lista (l'errore di cablaggio che si vede solo a
 * trasformazione spenta): nelle build di debug dell'app un `Log.w` lo dice, una volta sola anche se la pagina si rifà; con
 * il cablaggio giusto niente; in un'app non di debug niente, nemmeno col cablaggio sbagliato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
class R39FY66CollapsingTitleWarningTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var savedFlags = 0

  @Before fun start() {
    ShadowLog.clear()
    savedFlags = compose.activity.applicationInfo.flags
  }

  @After fun stop() {
    compose.activity.applicationInfo.flags = savedFlags
  }

  private fun debuggable(on: Boolean) {
    val info = compose.activity.applicationInfo
    info.flags = if (on) info.flags or ApplicationInfo.FLAG_DEBUGGABLE else info.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
  }

  /** La pagina che si rifà: la chiave dell'elemento del titolo cambia, il titolo resta lo stesso. */
  private var generation by mutableIntStateOf(0)
  private var extraHeight by mutableIntStateOf(0)
  private lateinit var current: FluidTitleCollapse

  /**
   * La pagina dell'app: la sua lista, il titolo come primo elemento, la cima del `contentPadding` a [listTop] sotto la barra
   * e i margini di `FluidScreenDefaults.HorizontalPadding`, quelli di serie di `rememberFluidTitleCollapse`.
   */
  private fun show(title: String, listTop: Dp) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val list = rememberLazyListState()
        val barHeight = FluidScreenDefaults.topBarHeight() + extraHeight.dp
        val collapse = rememberFluidTitleCollapse(title = title, listState = list, topBarHeight = barHeight)
        SideEffect { current = collapse }
        Box(Modifier.fillMaxSize().fluidTitleCollapseOrigin(collapse)) {
          LazyColumn(
            state = list,
            contentPadding = PaddingValues(
              start = FluidScreenDefaults.HorizontalPadding,
              end = FluidScreenDefaults.HorizontalPadding,
              top = barHeight + listTop,
            ),
            modifier = Modifier.fillMaxSize(),
          ) {
            item(key = "titolo-$generation") { FluidCollapsingTitle(title = title, collapse = collapse) }
            items(20) { Text("Riga $it") }
          }
        }
      }
    }
    settle()
  }

  private fun settle() {
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun warnings(): List<String> = ShadowLog.getLogsForTag("FluidCollapsingTitle").map { it.msg }

  @Test fun laCimaSegueLaBarraSenzaPerdereLeMisureDelTitolo() {
    debuggable(true)
    show("Fascia variabile", listTop = 0.dp)
    val original = current
    for (height in listOf(48, 12, 0)) {
      extraHeight = height
      settle()
      assertSame(original, current)
      assertEquals("La cima della lista e quella del titolo devono coincidere a +$height dp", emptyList<String>(), warnings())
    }
  }

  @Test fun `in debug col cablaggio sbagliato avvisa una volta sola`() {
    debuggable(true)
    show("Statistiche sbagliate", listTop = 40.dp)
    val first = warnings()
    println("R39 FY-66 avvisi: $first")
    assertEquals("un avviso: $first", 1, first.size)
    assertTrue(first.single(), first.single().contains("«Statistiche sbagliate»") && first.single().contains("topBarHeight"))
    // La pagina si rifà (un elemento nuovo, lo stesso titolo): l'avviso non si ripete.
    generation = 1
    settle()
    assertEquals("sempre uno: ${warnings()}", 1, warnings().size)
  }

  @Test fun `in debug col cablaggio giusto non avvisa`() {
    debuggable(true)
    show("Statistiche giuste", listTop = 0.dp)
    assertEquals("nessun avviso: ${warnings()}", 0, warnings().size)
  }

  @Test fun `in un app non di debug non avvisa nemmeno col cablaggio sbagliato`() {
    debuggable(false)
    show("Statistiche in rilascio", listTop = 40.dp)
    assertEquals("nessun avviso: ${warnings()}", 0, warnings().size)
  }
}
