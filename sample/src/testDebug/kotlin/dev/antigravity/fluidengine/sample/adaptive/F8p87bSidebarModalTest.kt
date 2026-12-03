package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * F8.87b · Con la barra laterale aperta a mano sul tablet tutto quello che non è lei sta sotto il velo, come su iPadOS:
 *
 * 1. anche la barra dell'host (il guscio di Mail: un solo `FluidNavHost`, la navigazione dentro la sua pagina delle zone,
 *    la barra della lista disegnata dall'host sopra la pagina): il campo della ricerca e l'avatar si vedono velati, un tocco
 *    lì richiude la barra laterale e non arriva al controllo, e TalkBack legge solo la barra laterale;
 * 2. un tocco sul vetro vuoto della barra aperta a mano (accanto al ☰, fra «Scrivi» e le zone, sotto le righe, sul bordo
 *    in basso) non la chiude mai.
 *
 * E il campo della ricerca in cima alla pagina della navigazione (F8.37), che stava sopra il velo.
 *
 * Il tablet in verticale (800 × 1280 dp, densità 1: un px è un dp): la barra ripiegata in icone, aperta a mano dal ☰.
 * Italiano dichiarato: le prove leggono parole dell'engine. Le copie della finestra vanno in `build/f8-87b/`.
 */

private val zones = listOf(
  FluidTabItem("posta", "Posta", FluidIcons.Inbox),
  FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
  FluidTabItem("chat", "Chat", FluidIcons.Forum),
)
private val groups = listOf(
  FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
)

/** Il rosso pieno dell'avatar: un colore che il velo cambia in modo che si misura. */
private val avatarRed = Color(0xFFD03030)

private fun AndroidComposeTestRule<*, *>.f8p87bFrame() {
  Snapshot.sendApplyNotifications()
  mainClock.advanceTimeByFrame()
  shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
}

private fun AndroidComposeTestRule<*, *>.f8p87bSettle(ms: Int = 1_200) {
  Snapshot.sendApplyNotifications()
  waitForIdle()
  repeat((ms + 15) / 16) { f8p87bFrame() }
  waitForIdle()
}

private fun AndroidComposeTestRule<*, *>.f8p87bBox(tag: String): Rect? =
  onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

private fun AndroidComposeTestRule<*, *>.f8p87bTap(at: Offset) {
  onRoot().performTouchInput { click(at) }
  f8p87bSettle()
}

/**
 * Quello che TalkBack può raggiungere **fuori dalla barra laterale**: i nodi del fornitore di Compose visibili all'utente,
 * con un nome, che non stanno nella barra laterale. TalkBack guarda il nodo stesso, non i suoi antenati: un nodo figlio di
 * un antenato nascosto con `hideFromAccessibility()` in Compose 1.10 resta visibile, e quindi raggiungibile.
 */
private fun AndroidComposeTestRule<*, *>.f8p87bHeardOutsideSidebar(view: View): List<String> {
  val provider = checkNotNull(view.accessibilityNodeProvider) { "il fornitore di accessibilità di Compose" }
  val nodes = onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
  fun inSidebar(node: SemanticsNode): Boolean =
    generateSequence(node) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == "fluid-sidebar" }
  return nodes.filter { !inSidebar(it) }.mapNotNull { node ->
    val info = provider.createAccessibilityNodeInfo(node.id) ?: return@mapNotNull null
    val name = listOfNotNull(info.text, info.contentDescription, info.hintText).joinToString(" ").trim()
    // Un editor senza testo è raggiungibile anche senza nome.
    (name.ifEmpty { if (info.isEditable) "<editor>" else "" }).takeIf { info.isVisibleToUser && it.isNotEmpty() }
  }
}

private fun f8p87bTalkBackOn() {
  val manager = ApplicationProvider.getApplicationContext<android.content.Context>()
    .getSystemService(AccessibilityManager::class.java)
  shadowOf(manager).setEnabled(true)
  shadowOf(manager).setTouchExplorationEnabled(true)
}

/**
 * 1 e 2 · Il guscio di Mail in piccolo: un host delle pagine con dentro la navigazione e la barra laterale; nella zona una
 * `FluidScreen` a una colonna con la barra di Mail (il campo della ricerca sempre visibile in alto, l'avatar fissato a
 * destra), che disegna l'host sopra la pagina.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
class F8p87bHostBarUnderVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var active by mutableStateOf(false)
  private var activations = 0
  private var avatarTaps = 0
  private var reduced = false

  @Before fun start() {
    f8p87bTalkBackOn()
    // Il vetro di prima (il ripiego senza shader): Robolectric lo disegna, e le copie della finestra si possono leggere.
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val motion = if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
        CompositionLocalProvider(LocalFluidMotionPolicy provides motion) {
          Box(Modifier.fillMaxSize()) {
            val nav = rememberFluidNavController()
            FluidNavHost(navController = nav, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
              composable("zone") { Zones() }
            }
          }
        }
      }
    }
    compose.f8p87bSettle()
  }

  @Composable
  private fun Zones() {
    var route by remember { mutableStateOf("posta") }
    var query by remember { mutableStateOf("") }
    FluidAdaptiveNavigation(
      zones, route, { route = it.route },
      options = FluidAdaptiveNavigationOptions(
        primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
        sidebar = FluidNavigationSidebar(groups, "tutte", {}, title = "Cartelle"),
      ),
    ) {
      FluidScreen(
        title = "Posta in arrivo",
        modifier = Modifier.testTag("lista"),
        search = FluidSearchSpec.search(
          query = query,
          onQueryChange = { query = it },
          prompt = "Cerca nella posta",
          placement = FluidSearchPlacement.TopBar,
          behavior = FluidSearchBehavior.AlwaysVisible,
          expansion = FluidSearchExpansion.StayAtTop,
          active = active,
          onActiveChange = {
            if (it) activations++
            active = it
          },
        ),
        toolbar = {
          title(FluidToolbarTitleMode.Large)
          item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = { avatarTaps++ }) {
            Box(Modifier.size(32.dp).background(avatarRed))
          }
        },
      ) { items(40) { Text("Riga $it", Modifier.height(56.dp).testTag("riga-$it")) } }
    }
  }

  private fun panel() = compose.f8p87bBox("fluid-sidebar")!!
  private fun toggle() = compose.f8p87bBox("fluid-sidebar-toggle")!!

  /** Il campo della ricerca a riposo: il nodo col suo segnaposto. */
  private fun field(): Rect =
    compose.onAllNodes(hasText("Cerca nella posta", substring = true)).fetchSemanticsNodes().first().boundsInRoot

  private fun avatar(): Rect =
    compose.onAllNodes(hasContentDescription("Account"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

  /** Il campo ha risposto: si è aperto, o il suo editor ha il fuoco. */
  private fun fieldAnswered(): Boolean = activations > 0 || active ||
    compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.Focused) == true }

  private fun openByHand() {
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    compose.f8p87bSettle()
    assertEquals("aperta a mano sopra la pagina", 280f, panel().width, .5f)
  }

  private fun closed(): Boolean = abs(panel().width - 84f) < .5f

  @Test fun `aperta a mano, un tocco sul campo della ricerca la richiude e il campo non si apre`() {
    show()
    val at = field().center
    openByHand()
    assertTrue("il campo sta fuori dalla barra laterale: $at, ${panel()}", at.x > panel().right)
    compose.f8p87bTap(at)
    assertTrue("il tocco sul campo velato richiude la barra laterale: ${panel()}", closed())
    assertTrue("il tocco non arriva al campo: aperture $activations, aperto $active", !fieldAnswered())
    // Chiusa la barra, il campo risponde come sempre.
    compose.f8p87bTap(at)
    assertTrue("a barra chiusa il campo si apre", fieldAnswered())
  }

  @Test fun `aperta a mano, un tocco sull'avatar la richiude e l'avatar non risponde`() {
    show()
    val at = avatar().center
    openByHand()
    compose.f8p87bTap(at)
    assertTrue("il tocco sull'avatar velato richiude la barra laterale: ${panel()}", closed())
    assertEquals("il tocco non arriva all'avatar", 0, avatarTaps)
    compose.f8p87bTap(at)
    assertEquals("a barra chiusa l'avatar risponde", 1, avatarTaps)
  }

  @Test fun `aperta a mano, TalkBack legge solo la barra laterale`() {
    show()
    val before = compose.f8p87bHeardOutsideSidebar(view)
    assertTrue("a barra chiusa TalkBack trova il campo: $before", before.any { "Cerca nella posta" in it })
    assertTrue("a barra chiusa TalkBack trova l'avatar: $before", before.any { "Account" in it })
    assertTrue("a barra chiusa TalkBack trova le righe: $before", before.any { it == "Riga 0" })
    openByHand()
    val open = compose.f8p87bHeardOutsideSidebar(view)
    assertTrue("aperta a mano TalkBack non trova niente fuori dalla barra laterale: $open", open.isEmpty())
    // La barra laterale c'è, col suo nome di riquadro.
    assertTrue(
      compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Cartelle"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty(),
    )
    // Richiusa, torna tutto.
    compose.onRoot().performTouchInput { click(Offset(600f, 900f)) }
    compose.f8p87bSettle()
    assertTrue(closed())
    val after = compose.f8p87bHeardOutsideSidebar(view)
    assertTrue("richiusa TalkBack ritrova il campo, l'avatar e le righe: $after",
      after.any { "Cerca nella posta" in it } && after.any { "Account" in it } && after.any { it == "Riga 0" })
  }

  @Test fun `un tocco sul vetro vuoto della barra aperta a mano non la chiude`() {
    show()
    openByHand()
    val glass = panel()
    val menu = toggle()
    val first = compose.f8p87bBox("fluid-sidebar-sections")
    val spots = linkedMapOf(
      "accanto al ☰" to Offset(minOf(menu.right + 80f, glass.right - 16f), menu.center.y),
      "fra «Scrivi» e le zone" to Offset(glass.center.x, compose.onAllNodes(hasContentDescription("Scrivi"), useUnmergedTree = true)
        .fetchSemanticsNodes().first().boundsInRoot.bottom + 6f),
      "sotto le righe" to Offset(glass.center.x, maxOf((first?.bottom ?: glass.center.y) + 40f, glass.bottom - 120f)),
      "sul bordo in basso" to Offset(glass.center.x, glass.bottom - 3f),
    )
    val closedBy = ArrayList<String>()
    for ((name, at) in spots) {
      assertTrue("$name sta nel vetro: $at, $glass", glass.contains(at))
      compose.f8p87bTap(at)
      if (closed()) {
        closedBy += "$name $at"
        openByHand()
      }
    }
    assertTrue("un tocco nel vetro della barra laterale l'ha chiusa: $closedBy", closedBy.isEmpty())
    // Fuori dal vetro, sulla pagina velata, la richiude ancora.
    compose.f8p87bTap(Offset(glass.right + 100f, 900f))
    assertTrue(closed())
  }

  private fun copyWindow(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    return image
  }

  private fun save(image: Bitmap, name: String) {
    val out = File("build/f8-87b").apply { mkdirs() }
    File(out, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun Bitmap.rgb(at: Offset): IntArray = getPixel(at.x.toInt(), at.y.toInt()).let {
    intArrayOf((it shr 16) and 0xFF, (it shr 8) and 0xFF, it and 0xFF)
  }

  /** Il colore [under] col velo nero al 12% (il lato chiaro di `GlassPaintedScrim`) sopra, [times] volte. */
  private fun veiled(under: IntArray, times: Int = 1): IntArray = under.map {
    var c = it.toFloat()
    repeat(times) { c *= 1f - .12f }
    c
  }.map { Math.round(it) }.toIntArray()

  private fun near(a: IntArray, b: IntArray, tolerance: Int) = a.indices.all { abs(a[it] - b[it]) <= tolerance }

  private fun checkVeil(label: String, settleOpen: () -> Unit) {
    show()
    val avatarAt = avatar().center
    val pageAt = Offset(700f, 1000f)
    // Robolectric disegna solo quando gli si chiede una copia: la finestra disegnata prima del cambio.
    val shut = copyWindow()
    save(shut, "$label-chiusa.png")
    val red = shut.rgb(avatarAt)
    val page = shut.rgb(pageAt)
    assertTrue("a barra chiusa l'avatar è rosso pieno: ${red.toList()}", near(red, intArrayOf(0xD0, 0x30, 0x30), 3))
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    settleOpen()
    val open = copyWindow()
    save(open, "$label-aperta.png")
    val redOpen = open.rgb(avatarAt)
    val pageOpen = open.rgb(pageAt)
    println("F8.87b $label: avatar ${red.toList()} -> ${redOpen.toList()}, pagina ${page.toList()} -> ${pageOpen.toList()}")
    assertTrue(
      "$label: l'avatar sulla barra dell'host è velato come la pagina: ${redOpen.toList()}, atteso ${veiled(red).toList()}",
      near(redOpen, veiled(red), 4),
    )
    assertTrue(
      "$label: dove la barra dell'host è trasparente il velo non si somma: ${pageOpen.toList()}, atteso ${veiled(page).toList()}",
      near(pageOpen, veiled(page), 4),
    )
  }

  @Test fun `aperta a mano, la barra dell'host si vede velata come la pagina, senza velo doppio`() {
    checkVeil("velo") { compose.f8p87bSettle() }
  }

  @Test fun `col movimento ridotto il velo sulla barra dell'host arriva intero in un passo`() {
    reduced = true
    checkVeil("velo-ridotto") {
      // Due fotogrammi: il passo dello stato e quello del disegno, senza corsa.
      compose.waitForIdle()
      compose.f8p87bFrame()
      compose.f8p87bFrame()
    }
  }
}

/**
 * Il campo della ricerca in cima alla pagina della navigazione (F8.37, `SearchTabSelection`): stava sopra il velo della
 * barra laterale aperta a mano, quindi si toccava e TalkBack lo trovava.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
class F8p87bPageSearchFieldUnderVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var query by mutableStateOf("")

  @Before fun start() = f8p87bTalkBackOn()

  private fun show() {
    compose.mainClock.autoAdvance = false
    val items = zones + FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          FluidAdaptiveNavigation(
            items, "cerca", {},
            options = FluidAdaptiveNavigationOptions(sidebar = FluidNavigationSidebar(groups, "tutte", {}, title = "Cartelle")),
            searchActivation = FluidTabSearchActivation.SearchTabSelection,
            searchBarContent = { field ->
              FluidSearchField(query, { query = it }, field, placeholder = "Cerca nell'archivio", autoFocus = false)
            },
          ) { Box(Modifier.fillMaxSize().testTag("pagina")) { Text("Risultati") } }
        }
      }
    }
    compose.f8p87bSettle()
  }

  private fun panel() = compose.f8p87bBox("fluid-sidebar")!!
  private fun editors() = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()

  @Test fun `aperta a mano, il campo della pagina sta sotto il velo - il tocco la richiude e TalkBack non lo trova`() {
    show()
    val field = editors().first().boundsInRoot
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    compose.f8p87bSettle()
    assertEquals(280f, panel().width, .5f)
    val heard = compose.f8p87bHeardOutsideSidebar(view)
    assertTrue("TalkBack non trova il campo sotto il velo: $heard", heard.none { "Cerca nell'archivio" in it || it == "<editor>" })
    assertTrue("TalkBack non trova la pagina sotto il velo: $heard", heard.none { it == "Risultati" })
    val at = Offset(maxOf(field.center.x, panel().right + 40f), field.center.y)
    assertTrue("il punto sta nel campo: $at, $field", field.contains(at))
    compose.f8p87bTap(at)
    assertEquals("il tocco sul campo velato richiude la barra", 84f, panel().width, .5f)
    assertTrue(
      "il tocco non arriva al campo",
      editors().none { it.config.getOrNull(SemanticsProperties.Focused) == true },
    )
  }
}
