@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M-211 (Pampa Mail) · Un tasto che se ne va dalla barra non deve rifare i vetri nati dopo di lui: il menu aperto
 * dell'avatar resta aperto, e lo stato dentro l'avatar è lo stesso di prima (la stessa istanza, non una uguale).
 *
 * La barra: tre tasti, ognuno col suo vetro (il primo è l'indietro), e l'avatar fissato a destra col suo menu. Nati tutti
 * insieme, l'avatar è l'ultimo nell'ordine di composizione, quindi ogni tasto che esce è «nato prima» di lui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h900dp-xhdpi")
class M211ToolbarMenuKeepsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var modals: FluidGlassModalHostState
  private var step by mutableIntStateOf(0)

  /** Gli stati nati e buttati dentro l'avatar (la barra e la faccia del menu lo compongono entrambe). */
  private val born = ArrayList<Any>()
  private val gone = ArrayList<Any>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  @Composable
  private fun Avatar() {
    val state = remember { Any().also { born.add(it) } }
    DisposableEffect(state) { onDispose { gone.add(state) } }
    Box(Modifier.size(32.dp).background(Color(0xFF34C759), CircleShape))
  }

  /**
   * «a» è l'indietro: la barra tiene al massimo tre vetri, avatar e «Altro» compresi, e le uscite non contano. Così i tre
   * tasti e l'avatar stanno tutti in barra, ognuno col suo vetro.
   */
  private fun FluidToolbarScope.tasto(id: String) {
    if (id == "a") {
      back(onClick = {}, label = "A", id = id)
    } else {
      button(id, if (id == "b") FluidIcons.IosShare else FluidIcons.Favorite, id.uppercase(), onClick = {})
    }
  }

  private fun FluidToolbarScope.avatar() = item(
    "avatar", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
    menu = { listOf(FluidContextAction("Tutti gli account") {}, FluidContextAction("Lavoro") {}) },
    opensOn = FluidMenuOpensOn.Tap,
  ) { Avatar() }

  private fun FluidToolbarScope.three(ids: List<String>) {
    ids.forEachIndexed { index, id ->
      if (index > 0) spacer()
      tasto(id)
    }
    spacer()
    avatar()
  }

  private fun show(reduced: Boolean = false, rtl: Boolean = false, toolbar: FluidToolbarScope.() -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        modals = host
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Posta", toolbar = toolbar) {
              items(20) { i -> Text("Messaggio $i", Modifier.fillMaxWidth().height(56.dp)) }
            }
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    advance(900)
  }

  private fun menuShown(): Boolean = compose.onAllNodes(hasText("Tutti gli account"), useUnmergedTree = true)
    .fetchSemanticsNodes().isNotEmpty()

  private fun openMenu(): Any {
    val node = compose.onAllNodesWithContentDescription("Account").fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config }
    val action = node.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    advance(900)
    assertTrue("il menu è aperto", menuShown())
    return modals.entries.single { it.visible }
  }

  private fun buttons(): List<String> = listOf("A", "B", "C").filter {
    compose.onAllNodesWithContentDescription(it).fetchSemanticsNodes().isNotEmpty()
  }

  /** Apre il menu, cambia la barra e controlla che menu e stato dell'avatar siano quelli di prima. */
  private fun changeWithMenuOpen(start: List<String> = listOf("A", "B", "C")) {
    assertEquals("la barra di partenza", start, buttons())
    val entry = openMenu()
    val before = born.toList()
    val goneBefore = gone.size
    compose.runOnUiThread { step = 1 }
    advance(900)
    assertEquals("nessuno stato dell'avatar è stato buttato", goneBefore, gone.size)
    assertEquals("nessuno stato nuovo nell'avatar", before.size, born.size)
    before.forEachIndexed { index, state -> assertSame(state, born[index]) }
    assertTrue("il menu resta aperto", menuShown())
    assertSame("è lo stesso menu", entry, modals.entries.single { it.visible })
  }

  @Test fun `se ne va un tasto nato prima e il menu dell'avatar resta aperto`() {
    show { three(if (step == 0) listOf("a", "b", "c") else listOf("b", "c")) }
    changeWithMenuOpen()
    assertEquals(listOf("B", "C"), buttons())
  }

  @Test fun `se ne vanno due insieme`() {
    show { three(if (step == 0) listOf("a", "b", "c") else listOf("c")) }
    changeWithMenuOpen()
    assertEquals(listOf("C"), buttons())
  }

  @Test fun `un tasto va nel menu Altro`() {
    show {
      overflow { if (step == 1) tasto("b") }
      three(if (step == 0) listOf("a", "b", "c") else listOf("a", "c"))
    }
    changeWithMenuOpen()
    assertEquals(listOf("A", "C"), buttons())
  }

  @Test fun `arriva un tasto nuovo`() {
    show { three(if (step == 0) listOf("a", "b") else listOf("a", "b", "c")) }
    changeWithMenuOpen(start = listOf("A", "B"))
    assertEquals(listOf("A", "B", "C"), buttons())
  }

  @Test fun `col movimento ridotto`() {
    show(reduced = true) { three(if (step == 0) listOf("a", "b", "c") else listOf("b", "c")) }
    changeWithMenuOpen()
    assertEquals(listOf("B", "C"), buttons())
  }

  /** Coppia di M-201 col movimento ridotto: A, B, A in fretta dava fotogrammi quasi vuoti se la terza A nasceva da trasparente. */
  @Test fun `col movimento ridotto andando e tornando in fretta la barra che esce si ritrova`() {
    show(reduced = true) { three(if (step % 2 == 0) listOf("a", "b", "c") else listOf("b", "c")) }
    val first = born.size
    compose.runOnUiThread { step = 1 }
    advance(48)
    val second = born.size
    assertTrue("senza menu aperto la barra nuova si dissolve sulla vecchia: $first, poi $second", second > first)
    compose.runOnUiThread { step = 2 }
    advance(48)
    assertEquals("la barra di prima stava ancora uscendo: torna lei, non ne nasce un'altra", second, born.size)
    advance(900)
    assertEquals(listOf("A", "B", "C"), buttons())
  }

  @Test fun `col movimento ridotto il tasto del menu aperto se ne va e le dissolvenze dopo tornano`() {
    val spies = ArrayList<Any>()
    show(reduced = true) {
      if (step < 2) tasto("a") else tasto("b")
      item("spia", label = "Spia", onClick = {}) {
        remember { Any().also { spies.add(it) } }
        Box(Modifier.size(24.dp).background(Color(0xFF0A84FF), CircleShape))
      }
      if (step == 0) avatar()
    }
    openMenu()
    compose.runOnUiThread { step = 1 }
    advance(1500)
    assertTrue("il menu se n'è andato col suo tasto", !menuShown())
    val before = spies.size
    compose.runOnUiThread { step = 2 }
    advance(900)
    assertTrue("il cambio dopo è di nuovo una dissolvenza: $before, poi ${spies.size}", spies.size > before)
    assertEquals(listOf("B"), buttons())
  }

  @Test fun `da destra a sinistra`() {
    show(rtl = true) { three(if (step == 0) listOf("a", "b", "c") else listOf("b", "c")) }
    changeWithMenuOpen()
    assertEquals(listOf("B", "C"), buttons())
  }

  /** Stesso difetto nelle storie: la pagina che arriva accanto non si rifà quando resta sola a schermo. */
  @Test fun `la storia che arriva resta la stessa pagina quando la vecchia se ne va`() {
    lateinit var stories: FluidStoriesState
    val pages = ArrayList<Int>()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        val state = rememberFluidStoriesState().also { stories = it }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidStories(
              visible = true,
              stories = remember {
                List(3) { i ->
                  FluidStory(key = i, description = "Storia $i", durationMillis = 600_000L) {
                    remember { Any().also { pages.add(i) } }
                    Text("Parole $i")
                  }
                }
              },
              onDismissRequest = {},
              state = state,
            )
            FluidGlassModalHost(host, backdrop = null)
          }
        }
      }
    }
    advance(1200)
    assertEquals(listOf(0), pages)
    compose.runOnUiThread { stories.next() }
    advance(1500)
    assertEquals(1, stories.index)
    assertEquals("la seconda storia nasce una volta sola", listOf(0, 1), pages)
  }
}
