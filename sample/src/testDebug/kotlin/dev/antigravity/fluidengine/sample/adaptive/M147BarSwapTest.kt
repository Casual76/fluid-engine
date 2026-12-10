@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentAnchor
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentFlight
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPiece
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPlaneDriver
import dev.antigravity.fluidengine.ui.fluid.FluidGlassStage
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMenuOpensOn
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.contentFlightForCurrentLayout
import dev.antigravity.fluidengine.ui.fluid.fluidGlassContentHidden
import dev.antigravity.fluidengine.ui.fluid.fluidGlassContentHold
import dev.antigravity.fluidengine.ui.fluid.fluidGlassRestKey
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailUnread
import dev.antigravity.fluidengine.ui.fluid.icons.Print
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneFrame
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le finestre della prova: il Tab S9 in orizzontale (1205 × 753 dp, quello delle riprese) e l'AVD di Mail (1280 × 800 dp). */
private const val M147TabS9 = "it-w1205dp-h753dp-land-hdpi"
private const val M147Avd = "it-w1280dp-h800dp-land-xhdpi"

/** I nomi dei pezzi delle due barre, come TalkBack li legge. */
private const val M147Back = "Indietro"
private const val M147Avatar = "Account"
private const val M147Prompt = "Cerca nella posta"
private val M147MailButtons = listOf("Archivia", "Elimina", "Da leggere")

/**
 * M-147 · Il guscio di Pampa Mail come lo compone Mail sul tablet in orizzontale (`PampaMailShell`, `ZonePages`,
 * `InboxScreen`, `MailBeside`, `ConversationScreen`), coi soli pezzi dell'engine:
 *
 * - la radice di un `FluidNavHost` con la navigazione adattiva a sezioni (ripiegata con la mail aperta), `FluidTabPages`,
 *   e nella Posta `FluidListDetailScaffold` con le misure di Mail;
 * - **la barra della lista**: il titolo grande che sceglie l'account, il campo «Cerca nella posta» sempre in alto, il segno
 *   del sync dell'engine (`sync(...)`, quando [syncing]) e l'avatar fissato a destra col suo menu al tocco;
 * - **la mail accanto** in `FluidDetailContent` con l'ultima aperta tenuta per l'uscita (`rememberLastOpen`): prima
 *   «caricamento» (una `FluidScreen` col titolo e la «‹», senza tasti, come lo stato `Loading` di Mail), dopo [loadMs] la
 *   mail caricata (un'altra `FluidScreen`, col titolo, la «‹» e quattro tasti: tre e il «…» con dentro «Stampa», come
 *   `ReaderContent`). Con [loadMs] zero la mail è già caricata dal primo fotogramma.
 *
 * Con [manyFolders] la barra laterale ha tante cartelle da scorrere (M-148).
 */
internal class M147Shell(
  private val loadMs: Long = 200L,
  private val manyFolders: Boolean = false,
) {
  var zone by mutableStateOf("posta")
  var open by mutableStateOf<String?>(null)
  var syncing by mutableStateOf(false)

  /** Il movimento ridotto (`LocalFluidMotionPolicy` a zero, come `animator_duration_scale 0`): si sceglie prima di mostrare. */
  var reduced = false

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val groups = if (manyFolders) {
    (1..3).map { g ->
      FluidSidebarGroup("Casella $g", (1..8).map { FluidSidebarItem("c$g-$it", "Cartella $g.$it", FluidIcons.Inbox) })
    }
  } else {
    listOf(
      FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
      FluidSidebarGroup("Casella di prova", listOf(FluidSidebarItem("casella", "Posta in arrivo", FluidIcons.Inbox))),
    )
  }
  private val selectedFolder = if (manyFolders) "c1-1" else "tutte"
  private val sizes = FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp)

  @Composable
  fun Content() {
    val motion = if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
    CompositionLocalProvider(LocalFluidMotionPolicy provides motion) {
      val controller = rememberFluidNavController()
      FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
        composable("zone") {
          val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
          FluidAdaptiveNavigation(
            zones, zone, { zone = it.route },
            modifier = Modifier.fillMaxSize(),
            options = FluidAdaptiveNavigationOptions(
              primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
              sidebar = FluidNavigationSidebar(
                groups, selectedFolder, {}, collapsed = open != null && zone == "posta", title = "Cartelle", ambient = ambient,
              ),
            ),
          ) {
            FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) { key ->
              if (key == "posta") Posta() else Chat()
            }
          }
        }
      }
    }
  }

  /** `rememberLastOpen` di Mail: la mail aperta o, appena chiusa, l'ultima aperta (il pannello esce con lei). */
  @Composable
  private fun lastOpen(): String? {
    var last by remember { mutableStateOf(open) }
    val now = open
    if (now != null) SideEffect { last = now }
    return now ?: last
  }

  @Composable
  private fun Posta() {
    val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
    val shown = lastOpen()
    FluidListDetailScaffold(
      ambient = ambient,
      showDetail = open != null,
      sizes = sizes,
      list = { _ -> Inbox() },
      detail = {
        FluidDetailContent(item = shown, key = { it }) { thread ->
          if (thread == null) FluidDetailPlaceholder("Nessuna mail aperta", message = "Scegline una dalla lista")
          else MailPage(thread)
        }
      },
    )
  }

  /** La mail come `ConversationScreen` di Mail: «caricamento» col titolo della lista e la «‹», poi la mail coi suoi tasti. */
  @Composable
  private fun MailPage(thread: String) {
    var loaded by remember(thread) { mutableStateOf(loadMs <= 0L) }
    LaunchedEffect(thread) {
      if (!loaded) {
        delay(loadMs)
        loaded = true
      }
    }
    if (!loaded) {
      FluidScreen(title = "Offerta sintetica 202", onBack = { open = null }) {
        item(key = "loading") { Box(Modifier.fillMaxWidth().height(180.dp)) }
      }
    } else {
      FluidScreen(
        title = "Offerta sintetica 202",
        onBack = { open = null },
        toolbar = {
          button("archivia", FluidIcons.Archive, M147MailButtons[0], onClick = {})
          button("elimina", FluidIcons.Delete, M147MailButtons[1], onClick = {})
          button("non-letta", FluidIcons.MarkEmailUnread, M147MailButtons[2], onClick = {})
          overflow { button("stampa", FluidIcons.Print, "Stampa", onClick = {}) }
        },
      ) {
        items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
      }
    }
  }

  @Composable
  private fun Inbox() {
    val state = remember { LazyListState() }
    FluidScreen(
      title = "Posta in arrivo",
      listState = state,
      onRefresh = {},
      ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) },
      search = FluidSearchSpec.search(
        query = "",
        onQueryChange = {},
        prompt = M147Prompt,
        placement = FluidSearchPlacement.TopBar,
        behavior = FluidSearchBehavior.AlwaysVisible,
        expansion = FluidSearchExpansion.StayAtTop,
        active = false,
        onActiveChange = {},
      ),
      toolbar = {
        title(FluidToolbarTitleMode.Large, menu = { listOf(FluidContextAction("Tutte le caselle") {}) }, selectorHint = "Cambia account")
        if (syncing) sync(SyncStatus(SyncState.SYNCING), id = "sync", placement = FluidToolbarPlacement.Automatic)
        item(
          "account", label = M147Avatar, placement = FluidToolbarPlacement.PinnedTrailing,
          menu = { listOf(FluidContextAction("Impostazioni") {}) }, opensOn = FluidMenuOpensOn.Tap,
        ) {
          Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF9AA0A6)))
        }
      },
    ) {
      items(40) { index ->
        Row(
          Modifier.fillMaxWidth().height(64.dp).clickable { open = "mail-$index" },
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(Modifier.padding(horizontal = 12.dp).size(36.dp).clip(CircleShape).background(Color(0xFF1E5BD8)))
          Text("Giulio Fontana $index · Offerta sintetica")
        }
      }
    }
  }

  @Composable
  private fun Chat() {
    FluidScreen(title = "Chat") {
      items(30) { Text("Tutto tranquillo $it", Modifier.height(64.dp)) }
    }
  }
}

/**
 * Un pezzo di una barra in un fotogramma, nella radice: il suo nome ([what]: «‹», «avatar», «campo», un tasto della mail,
 * «sync»), la barra ([bar]), dove il layout lo posa, dove si disegna il suo vetro e dove il suo contenuto (null: non si
 * vede). [departed]: il contenuto di un pezzo uscito che il contenitore disegna ancora mentre svanisce.
 */
internal class M147Piece(
  val bar: String,
  val what: String,
  val layout: Rect,
  val glass: Rect?,
  val content: Rect?,
  val travelling: Boolean,
  val startAnchored: Boolean,
  val departed: Boolean = false,
  /** Un vetro a riposo rimasto dopo che il suo pezzo se n'è andato (o è stato rifatto): un vetro senza contenuto. */
  val orphan: Boolean = false,
  /** L'identità del pezzo (per il registro): un pezzo rifatto ne ha una nuova. */
  val id: String = "",
) {
  /** Quello che si vede del pezzo: il vetro e il contenuto insieme. */
  val drawn: Rect? get() = when {
    glass != null && content != null -> Rect(min(glass.left, content.left), min(glass.top, content.top),
      max(glass.right, content.right), max(glass.bottom, content.bottom))
    else -> glass ?: content
  }

  /** Lo scarto orizzontale fra vetro e contenuto (fra i centri, o fra i bordi d'inizio per il campo), o null. */
  val gap: Float? get() = when {
    glass == null || content == null -> null
    startAnchored -> glass.left - content.left
    else -> glass.center.x - content.center.x
  }

  override fun toString(): String = "%s:%s%s[layout %.0f..%.0f vetro %s contenuto %s%s%s%s]".format(
    bar, what, if (id.isEmpty()) "" else "@$id", layout.left, layout.right, glass?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-",
    content?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "nascosto",
    if (travelling) " in viaggio" else "", if (departed) " uscito" else "", if (orphan) " senza pezzo" else "",
  )
}

/**
 * M-147 (Pampa Mail sul Tab S9, R37) · **La barra in alto nel passaggio lista ↔ mail.** Aprendo e chiudendo una mail accanto
 * alla lista, col vetro sano (Robolectric non lo disegna: si guardano i posti, come in F8.103b), in **ogni fotogramma** e
 * per **ogni barra** in scena (quella della lista, quella della mail che carica e quella della mail caricata, anche mentre
 * nascono e muoiono; l'engine le espone alle prove con `FluidGlassContainerDiagnostics.trackForTesting`):
 *
 * - **ogni pezzo in vista ha vetro e contenuto, e il contenuto sta nel suo vetro**: mai un vetro vuoto (il cerchio dove va
 *   l'avatar o la «‹»), mai un contenuto senza vetro, mai un pezzo che manca (l'avatar, la «‹»), al più [Tolerance] px di
 *   scarto. Il segno del sync, che nasce dal campo e ci rientra condensandosi, può restare vuoto mentre viaggia, e nel
 *   fotogramma in cui è composto aspetta il viaggio che lo porta;
 * - **nessun vetro rimasto senza il suo pezzo**: il vetro a riposo di un pezzo uscito o rifatto (l'avatar rifatto dal
 *   modello della barra) che si disegna ancora senza un contenuto è un vetro vuoto. Robolectric non registra i contenuti,
 *   quindi quello di un pezzo uscito conta come disegnato se si vedeva quando è uscito (come fa il contenitore);
 * - **nessun pezzo sopra un altro**: il disegno di un pezzo di una barra non tocca quello di un pezzo dell'altra (la «‹»
 *   sulla fine del campo), e il contenuto di un pezzo non sta dentro il contenuto di un altro della sua barra (l'avatar
 *   dentro la fine del campo);
 * - **una «‹» sola**, e un solo avatar e un solo campo;
 * - **col movimento ridotto**, nel primo fotogramma la barra è già quella finale (ogni pezzo al suo posto di riposo, nessuno
 *   in più o in meno).
 *
 * I numeri di ogni fotogramma in `build/m-147/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = M147TabS9)
class M147BarSwapTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var shell = M147Shell()
  private val out = File("build/m-147").apply { mkdirs() }

  @Before fun startGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.trackForTesting = true
  }

  @After fun stopGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  // ---------------------------------------------------------------- il guscio e i fotogrammi

  private fun show(loadMs: Long = 200L, reduced: Boolean = false) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    shell = M147Shell(loadMs = loadMs)
    shell.reduced = reduced
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    settle(1_500)
  }

  private fun settle(ms: Int) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Un fotogramma a 60 Hz come in F8.103b: le scritture consegnate, le animazioni e la composizione; il layout lo fa la lettura. */
  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /** Un fotogramma lento come in F8.128: [steps] passi d'orologio senza layout, poi il layout una volta sola. */
  private fun slowFrame(steps: Int) {
    repeat(steps) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  private val windowWidth get() = compose.activity.window.decorView.width.toFloat()

  // ---------------------------------------------------------------- i pezzi delle barre

  /** Il nodo di layout dietro a coordinate di layout (per sapere se è posato in questo fotogramma). */
  private fun layoutInfoOf(coordinates: LayoutCoordinates): LayoutInfo? = runCatching {
    val getter = coordinates.javaClass.methods.firstOrNull { it.name.startsWith("getLayoutNode") && it.parameterCount == 0 }
      ?: return null
    getter.isAccessible = true
    getter.invoke(coordinates) as? LayoutInfo
  }.getOrNull()

  /** Posato in questo fotogramma, lui e tutti gli antenati: un campo tenuto composto e nascosto non si disegna. */
  private fun placed(coordinates: LayoutCoordinates): Boolean {
    val info = layoutInfoOf(coordinates) ?: return coordinates.isAttached
    return generateSequence(info) { it.parentInfo }.all { it.isPlaced }
  }

  private fun placed(node: SemanticsNode): Boolean = generateSequence(node.layoutInfo) { it.parentInfo }.all { it.isPlaced }

  private fun driverOf(plane: FluidGlassContainerState): FluidGlassPlaneDriver {
    val field = FluidGlassContainerState::class.java.getDeclaredField("driver").apply { isAccessible = true }
    return field.get(plane) as FluidGlassPlaneDriver
  }

  private fun piecesOf(plane: FluidGlassContainerState): Collection<FluidGlassPiece> {
    val field = FluidGlassContainerState::class.java.getDeclaredField("pieces").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    return (field.get(plane) as Collection<FluidGlassPiece>).toList()
  }

  /** I pezzi usciti il cui contenuto il contenitore disegna ancora (`departed`). */
  private fun departedOf(plane: FluidGlassContainerState): List<FluidGlassPiece> {
    val field = FluidGlassContainerState::class.java.declaredFields.firstOrNull { it.name.startsWith("departed") && !it.name.contains("Path") }
      ?: return emptyList()
    field.isAccessible = true
    @Suppress("UNCHECKED_CAST")
    return when (val value = field.get(plane)) {
      is androidx.compose.runtime.State<*> -> value.value as? List<FluidGlassPiece> ?: emptyList()
      is List<*> -> value.filterIsInstance<FluidGlassPiece>()
      else -> emptyList()
    }
  }

  private fun frameOf(driver: FluidGlassPlaneDriver): GlassPlaneFrame? = driver.frame

  @Suppress("UNCHECKED_CAST")
  private fun placedOf(plane: FluidGlassContainerState): Map<Any, Rect>? =
    FluidGlassContainerState::class.java.declaredFields.firstOrNull { it.name == "placedSurfaces" }
      ?.apply { isAccessible = true }?.get(plane) as? Map<Any, Rect>

  /** Dove si disegna adesso il vetro di [piece] nel contenitore (come `F8p103bShellTest.drawnGlass`), o null. */
  private fun drawnGlass(plane: FluidGlassContainerState, driver: FluidGlassPlaneDriver, piece: FluidGlassPiece): Rect? {
    val placed = placedOf(plane)
    val stage: FluidGlassStage? = plane.stage
    val frame: GlassPlaneFrame? = driver.frame
    if (stage != null && frame != null) {
      val flying = frame.pieces.firstOrNull { it.flightId.targetKey === piece }
      val field = stage.fields.firstOrNull { f -> f.flights.any { it.targetKey === piece } }
      if (flying != null && field != null) {
        val at = placed?.entries?.firstOrNull { (key, _) -> key.toString() == "FluidGlassStageSlotKey(index=${field.index})" }?.value
          ?: field.node
        return flying.bounds.translate(at.topLeft - field.node.topLeft)
      }
    }
    // M-147: prima del primo riposo il pezzo ha il suo vetro di nascita, una superficie con la sua chiave.
    if (plane.restFields.isEmpty() && stage == null) return placed?.get(piece)
    val planes = listOfNotNull(driver.rest, driver.origin)
    for (field in plane.restFields) {
      if (stage != null && field.key !in stage.resting) continue
      val bounds = if (field.key === piece) {
        planes.firstNotNullOfOrNull { p -> p.pieces.firstOrNull { it.key === piece }?.bounds }
      } else {
        planes.firstNotNullOfOrNull { p ->
          p.clusters.firstOrNull { fluidGlassRestKey(it) == field.key }?.pieces?.firstOrNull { it.key === piece }?.bounds
        }
      } ?: continue
      val at = placed?.get(field.key) ?: field.node
      if (field.key === piece) return at
      val drawn = field.physics?.planeShapeNow() ?: field.plane ?: return bounds.translate(at.topLeft - field.node.topLeft)
      val local = bounds.translate(-field.node.left, -field.node.top)
      val slab = drawn.slabs.minByOrNull {
        abs(it.frame.left - local.left) + abs(it.frame.right - local.right) + abs(it.frame.top - local.top) +
          abs(it.frame.bottom - local.bottom)
      } ?: continue
      return slab.frame.translate(at.topLeft)
    }
    return null
  }

  /** I nomi (descrizioni e testi) dei nodi di semantica posati in questo fotogramma, coi loro riquadri nella radice. */
  private fun labels(): List<Pair<String, Rect>> =
    nodes(SemanticsMatcher("ha un nome") {
      it.config.getOrNull(SemanticsProperties.ContentDescription) != null || it.config.getOrNull(SemanticsProperties.Text) != null ||
        it.config.getOrNull(SemanticsProperties.EditableText) != null
    }).filter(::placed).flatMap { node ->
      val rect = Rect(node.positionInRoot, node.size.toSize())
      (node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).map { it to rect }
    }

  /** Il nome breve di un pezzo dai nomi che ha dentro: «‹», «avatar», «campo», un tasto della mail, «…» o «sync». */
  private fun nameOf(inside: List<String>): String = when {
    M147Back in inside -> "‹"
    M147Avatar in inside -> "avatar"
    inside.any { it.contains(M147Prompt) } -> "campo"
    else -> M147MailButtons.firstOrNull { it in inside } ?: inside.firstOrNull()?.take(16) ?: "?"
  }

  /** Il nome dato a ogni pezzo quando era in scena: serve per i pezzi usciti, che non hanno più semantica. */
  private val pieceNames = IdentityHashMap<FluidGlassPiece, String>()
  private val barNames = IdentityHashMap<FluidGlassContainerState, String>()

  private fun barName(plane: FluidGlassContainerState, pieces: List<String>): String =
    barNames.getOrPut(plane) {
      val kind = when {
        "‹" in pieces && pieces.any { it in M147MailButtons } -> "mail"
        "‹" in pieces -> "carica"
        "campo" in pieces || "avatar" in pieces -> "lista"
        else -> "altra"
      }
      "$kind#${barNames.values.count { it.startsWith(kind) } + 1}"
    }

  /** Tutti i pezzi di tutte le barre in scena adesso, compresi i contenuti di quelli usciti che si vedono ancora. */
  private fun look(): List<M147Piece> {
    compose.waitForIdle()
    val named = labels()
    val result = ArrayList<M147Piece>()
    for (plane in FluidGlassContainerDiagnostics.trackedForTesting) {
      val box = plane.coordinates?.takeIf { it.isAttached && placed(it) } ?: continue
      val origin = box.positionInRoot()
      val driver: FluidGlassPlaneDriver = driverOf(plane)
      val flying: GlassPlaneFrame? = frameOf(driver)
      val pieces = piecesOf(plane).mapNotNull { piece ->
        val node = piece.coordinates?.takeIf { it.isAttached && placed(it) } ?: return@mapNotNull null
        val layout = box.localBoundingBoxOf(node, clipBounds = false)
        val inRoot = layout.translate(origin)
        // Il bersaglio di un tasto della barra (48 dp) è un po' più largo del suo vetro (46 dp).
        val inside = named.filter { (_, r) -> inRoot.inflate(6f).contains(r.center) && r.width <= inRoot.width * 1.35f + 2f }
          .map { it.first }
        val name = nameOf(inside).also { pieceNames[piece] = it }
        val flight: FluidGlassContentFlight? = piece.contentFlightForCurrentLayout(layout.width)
        val content = when {
          flight != null -> if (fluidGlassContentHidden(flight)) null else layout.translate(flight.offset)
          plane.renders && plane.measurePending -> fluidGlassContentHold(piece.content.place, layout)?.let(layout::translate) ?: layout
          else -> layout
        }
        val travelling = flying?.pieces?.any { it.flightId.targetKey === piece } == true
        Triple(piece, name, M147Piece("", name, inRoot, drawnGlass(plane, driver, piece)?.translate(origin),
          content?.translate(origin), travelling, piece.attributes.contentAnchor == FluidGlassContentAnchor.Start,
          id = Integer.toHexString(System.identityHashCode(piece)).takeLast(4)))
      }
      if (pieces.isEmpty()) continue
      val bar = barName(plane, pieces.map { it.second })
      pieces.forEach { (_, _, p) ->
        result += M147Piece(bar, p.what, p.layout, p.glass, p.content, p.travelling, p.startAnchored, id = p.id)
      }
      // I vetri a riposo che si disegnano ancora per un pezzo che non c'è più (il nodo rifatto, o uscito).
      val present = pieces.map { it.first }.toSet()
      val stage: FluidGlassStage? = plane.stage
      val placedNow = placedOf(plane)
      for (field in plane.restFields) {
        if (stage != null && field.key !in stage.resting) continue
        val members: List<Pair<FluidGlassPiece, Rect>> = if (field.key is FluidGlassPiece) {
          listOf(field.key as FluidGlassPiece to field.node)
        } else {
          listOfNotNull(driver.rest, driver.origin).firstNotNullOfOrNull { p -> p.clusters.firstOrNull { fluidGlassRestKey(it) == field.key } }
            ?.pieces?.mapNotNull { m -> (m.key as? FluidGlassPiece)?.let { it to m.bounds } }.orEmpty()
        }
        val shift = (placedNow?.get(field.key)?.topLeft ?: field.node.topLeft) - field.node.topLeft
        for ((gone, bounds) in members) {
          if (gone in present) continue
          val at = bounds.translate(shift).translate(origin)
          // Il suo contenuto, se si vedeva, il contenitore lo disegna ancora mentre esce (`departed`, dove stava). Robolectric
          // non registra i contenuti (non disegna), quindi si guarda l'aspetto che aveva: visibile, il vetro non è vuoto.
          val content = gone.content
          val shown = if (content.look.alpha * plane.contentFade() > 0.001f) content.place.takeUnless { it.isEmpty }?.translate(origin) ?: at else null
          result += M147Piece(bar, pieceNames[gone] ?: "?", at, at, shown, travelling = false, startAnchored = false,
            orphan = true, id = Integer.toHexString(System.identityHashCode(gone)).takeLast(4))
        }
      }
      val fade = plane.contentFade()
      for (gone in departedOf(plane)) {
        val content = gone.content
        if (content.look.alpha * fade <= 0.001f) continue
        val at = content.place.translate(origin)
        result += M147Piece(bar, pieceNames[gone] ?: "?", at, null, at, travelling = true, startAnchored = false, departed = true)
      }
    }
    return result
  }

  // ---------------------------------------------------------------- i controlli

  /** Il pezzo si vede: almeno un po' dentro la finestra. */
  private fun inWindow(piece: M147Piece): Boolean = piece.layout.right > 1f && piece.layout.left < windowWidth - 1f

  private fun overlap(a: Rect, b: Rect): Float {
    val w = min(a.right, b.right) - max(a.left, b.left)
    val h = min(a.bottom, b.bottom) - max(a.top, b.top)
    return if (w > 0f && h > 0f) w else 0f
  }

  /** I difetti di un fotogramma, ognuno una riga. */
  private fun defects(label: String, pieces: List<M147Piece>): List<String> {
    val wrong = ArrayList<String>()
    val shown = pieces.filter(::inWindow)
    for (p in shown) {
      if (p.orphan) {
        if (p.content == null) wrong += "$label ${p.bar} ${p.what}: un vetro vuoto, rimasto senza il suo pezzo $p"
        continue
      }
      if (p.departed) continue
      // Il segno del sync nasce dal campo e ci rientra: nel fotogramma in cui è composto aspetta il viaggio che lo porta.
      val sync = p.what != "‹" && p.what != "avatar" && p.what != "campo" && p.what !in M147MailButtons
      when {
        p.glass == null && p.content == null && sync -> Unit
        p.glass == null && p.content == null -> wrong += "$label ${p.bar} ${p.what}: manca (né vetro né contenuto) $p"
        p.glass == null -> wrong += "$label ${p.bar} ${p.what}: il contenuto senza il suo vetro $p"
        p.content == null && !(sync && p.travelling) -> wrong += "$label ${p.bar} ${p.what}: un vetro vuoto $p"
      }
      val gap = p.gap
      if (gap != null && abs(gap) > Tolerance) wrong += "$label ${p.bar} ${p.what}: il contenuto fuori dal suo vetro di %.0f px $p".format(gap)
    }
    // Nessun pezzo sopra un altro: fra due barre (il disegno), dentro una barra (i contenuti).
    for ((i, a) in shown.withIndex()) {
      for (b in shown.drop(i + 1)) {
        if (a.bar != b.bar) {
          val da = a.drawn ?: continue
          val db = b.drawn ?: continue
          val o = overlap(da, db)
          if (o > Tolerance) wrong += "$label ${a.bar} ${a.what} e ${b.bar} ${b.what}: uno sopra l'altro per %.0f px ($a, $b)".format(o)
        } else if (!a.departed && !b.departed && !a.orphan && !b.orphan) {
          val ca = a.content ?: continue
          val cb = b.content ?: continue
          val o = overlap(ca, cb)
          if (o > Tolerance) wrong += "$label ${a.bar}: il contenuto di ${a.what} dentro quello di ${b.what} per %.0f px ($a, $b)".format(o)
        }
      }
    }
    // Una «‹» sola, un avatar solo, un campo solo (anche fra un contenitore che esce e uno che entra).
    for (name in listOf("‹", "avatar", "campo")) {
      val seen = shown.filter { it.what == name && (it.glass != null || it.content != null) }
      if (seen.size > 1) wrong += "$label: ${seen.size} «$name» insieme: ${seen.joinToString()}"
    }
    return wrong
  }

  /** Nel primo fotogramma del movimento ridotto, la barra di riposo: gli stessi pezzi, ognuno al suo posto. */
  private fun sameAsRest(label: String, first: List<M147Piece>, rest: List<M147Piece>): List<String> {
    val wrong = ArrayList<String>()
    fun key(p: M147Piece) = "${p.bar.substringBefore('#')}:${p.what}"
    val a = first.filter { inWindow(it) && !it.departed && !it.orphan && (it.glass != null || it.content != null) }.groupBy(::key)
    val b = rest.filter { inWindow(it) && !it.departed && !it.orphan && (it.glass != null || it.content != null) }.groupBy(::key)
    for (k in a.keys + b.keys) {
      val x = a[k].orEmpty()
      val y = b[k].orEmpty()
      if (x.size != y.size) {
        wrong += "$label: «$k» ${x.size} volte nel primo fotogramma, ${y.size} a riposo (${x.joinToString()} contro ${y.joinToString()})"
        continue
      }
      for ((p, q) in x.zip(y)) {
        fun far(r: Rect?, s: Rect?) = (r == null) != (s == null) || (r != null && s != null &&
          (abs(r.left - s.left) > Tolerance || abs(r.right - s.right) > Tolerance))
        if (far(p.glass, q.glass) || far(p.content, q.content)) wrong += "$label: «$k» non è al posto di riposo ($p contro $q)"
      }
    }
    return wrong
  }

  // ---------------------------------------------------------------- un passaggio

  private class Run(val name: String, val frames: List<Pair<String, List<M147Piece>>>, val rest: List<M147Piece>)

  private fun pass(
    name: String,
    change: () -> Unit,
    frames: Int = 60,
    steps: IntArray? = null,
    during: (Int) -> Unit = {},
  ): Run {
    compose.runOnUiThread(change)
    val shots = ArrayList<Pair<String, List<M147Piece>>>()
    if (steps != null) {
      var ms = 0
      for ((i, n) in steps.withIndex()) {
        during(i + 1)
        slowFrame(n)
        ms += 16 * n
        shots += "f%02d(+%dms)".format(i + 1, ms) to look()
      }
    } else {
      for (i in 1..frames) {
        compose.runOnUiThread { during(i) }
        frame()
        shots += "f%02d(+%dms)".format(i, i * 16) to look()
      }
    }
    settle(800)
    return Run(name, shots, look())
  }

  private fun judge(run: Run, log: StringBuilder): List<String> {
    val wrong = ArrayList<String>()
    log.appendLine("== ${run.name}")
    for ((label, pieces) in run.frames) {
      log.appendLine("$label ${pieces.joinToString(" ")}")
      wrong += defects("${run.name} $label", pieces)
    }
    log.appendLine("riposo ${run.rest.joinToString(" ")}")
    wrong += defects("${run.name} riposo", run.rest)
    return wrong
  }

  private fun report(test: String, wrong: List<String>, log: StringBuilder) {
    val text = "$test: ${wrong.size} difetti\n" + wrong.joinToString("\n") + "\n\n" + log
    File(out, "$test.txt").writeText(text)
    println("M147 $test: ${wrong.size} difetti\n${wrong.take(60).joinToString("\n")}")
    assertTrue("${wrong.size} difetti:\n${wrong.take(40).joinToString("\n")}", wrong.isEmpty())
  }

  // ---------------------------------------------------------------- i casi

  /** Apre e chiude due volte a 60 Hz; la seconda volta col segno del sync che compare aprendo e se ne va chiudendo. */
  private fun openClose60(test: String) {
    show()
    val log = StringBuilder()
    val wrong = ArrayList<String>()
    wrong += judge(pass("apre", { shell.open = "mail-1" }), log)
    wrong += judge(pass("chiude", { shell.open = null }), log)
    wrong += judge(pass("apre-sync", { shell.open = "mail-3" }, during = { if (it == 4) shell.syncing = true }), log)
    wrong += judge(pass("chiude-sync", { shell.open = null }, during = { if (it == 4) shell.syncing = false }), log)
    report(test, wrong, log)
  }

  @Test fun `caso 1 - a 60 Hz ogni pezzo delle due barre ha vetro e contenuto, aprendo e chiudendo (Tab S9)`() =
    openClose60("60hz-tabs9")

  @Test @Config(qualifiers = M147Avd)
  fun `caso 1 - a 60 Hz ogni pezzo delle due barre ha vetro e contenuto, aprendo e chiudendo (AVD)`() = openClose60("60hz-avd")

  /** A fotogrammi lenti (i passi di F8.128): la mail che carica arriva dentro un fotogramma lungo. */
  private fun openCloseSlow(test: String) {
    show()
    val log = StringBuilder()
    val wrong = ArrayList<String>()
    wrong += judge(pass("apre-lenta", { shell.open = "mail-1" }, steps = SlowSteps), log)
    wrong += judge(pass("chiude-lenta", { shell.open = null }, steps = SlowSteps), log)
    report(test, wrong, log)
  }

  @Test fun `caso 2 - a fotogrammi lenti ogni pezzo ha vetro e contenuto (Tab S9)`() = openCloseSlow("lenti-tabs9")

  /**
   * Col movimento ridotto: nel primo fotogramma dopo il cambio la barra è già quella di riposo, e in nessun fotogramma un
   * pezzo manca, è vuoto o doppio. Con la mail già caricata ([loadMs] zero) e con quella che carica per 200 ms (la «‹» che
   * passa dalla barra del caricamento a quella della mail non deve sparire).
   */
  private fun reducedMotion(test: String, loadMs: Long) {
    show(loadMs = loadMs, reduced = true)
    val log = StringBuilder()
    val wrong = ArrayList<String>()
    for ((name, change) in listOf<Pair<String, () -> Unit>>("apre" to { shell.open = "mail-1" }, "chiude" to { shell.open = null })) {
      val run = pass("ridotto-$name", change, frames = 24)
      wrong += judge(run, log)
      if (loadMs <= 0L || name == "chiude") wrong += sameAsRest("ridotto-$name f01", run.frames.first().second, run.rest)
    }
    report(test, wrong, log)
  }

  @Test fun `caso 3 - col movimento ridotto la barra finale c'e' dal primo fotogramma (Tab S9)`() = reducedMotion("ridotto-tabs9", 0L)

  @Test fun `caso 4 - col movimento ridotto la mail che carica non lascia la barra senza la sua freccia (Tab S9)`() =
    reducedMotion("ridotto-carica-tabs9", 200L)

  /**
   * R38 · CV-04 · **Il viaggio del vetro in una barra stretta mentre il titolo si aggancia.** Una lista da 360 dp nel Tab S9
   * (la finestra è larga, quindi il titolo agganciato ha la precedenza): scorrendo, il titolo grande passa nella barra e il
   * campo si accorcia da 200 dp fino a 120; risalendo torna. In ogni fotogramma, come per il passaggio lista ↔ mail: ogni
   * pezzo ha vetro e contenuto, il contenuto sta nel suo vetro, un campo e un avatar soli. E il campo si accorcia davvero,
   * senza un salto fra due fotogrammi (a ~360 dp la regola di prima non c'era e il campo restava fermo a 120).
   */
  private fun narrowBarDocking(test: String, title: String) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    var list: LazyListState? = null
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val state = rememberLazyListState().also { list = it }
        Box(Modifier.width(360.dp).fillMaxHeight()) {
          FluidScreen(title = title, onBack = {}, listState = state, toolbar = {
            search(FluidSearchSpec.search("", {}, prompt = M147Prompt, placement = FluidSearchPlacement.TopBar,
              behavior = FluidSearchBehavior.AlwaysVisible))
            item(id = "account", label = M147Avatar, placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
          }) { items(40) { Box(Modifier.height(64.dp)) } }
        }
      }
    }
    settle(1_500)
    val density = compose.activity.resources.displayMetrics.density
    fun fieldDp(pieces: List<M147Piece>): Float = (pieces.firstOrNull { it.what == "campo" }?.layout?.width ?: -density) / density
    fun glassDp(pieces: List<M147Piece>): Float = (pieces.firstOrNull { it.what == "campo" }?.glass?.width ?: -density) / density
    // Il contenuto del campo che cresce, mentre il vetro lo raggiunge, e' piu' largo del vetro: il contenitore lo ritaglia sul
    // vetro in volo (`FluidGlassContentFlight.clip`), e il rettangolo non ritagliato che `look()` misura arriva sull'avatar.
    // Non e' un difetto: si tolgono solo quelle righe, e solo se il contenuto supera la fine del vetro.
    val clipped = Regex("""campo@\w+\[layout \d+\.\.\d+ vetro \d+\.\.(\d+) contenuto \d+\.\.(\d+)""")
    fun notClipped(line: String): Boolean {
      if (!line.contains("il contenuto di avatar dentro quello di campo")) return true
      val m = clipped.find(line) ?: return true
      return m.groupValues[2].toInt() <= m.groupValues[1].toInt() + 1
    }
    val log = StringBuilder()
    val wrong = ArrayList<String>()
    val topWidth = fieldDp(look())
    val down = pass("scorre", {}, frames = 90, during = { list!!.dispatchRawDelta(10f) })
    wrong += judge(down, log).filter(::notClipped)
    val docked = fieldDp(down.rest)
    val up = pass("risale", {}, frames = 90, during = { list!!.dispatchRawDelta(-10f) })
    wrong += judge(up, log).filter(::notClipped)
    val back = fieldDp(up.rest)
    log.appendLine("campo: in cima %.1f dp, agganciato %.1f dp, di nuovo in cima %.1f dp".format(topWidth, docked, back))
    // Nessun salto: fra due fotogrammi il campo non cambia di piu' di quanto il vetro puo' seguire (il campo si accorcia a poco a poco).
    for (run in listOf(down, up)) {
      // Il vetro del campo viaggia da una misura all'altra: fra due fotogrammi non salta (il posto invece cambia di colpo, e il vetro lo segue).
      val widths = run.frames.map { glassDp(it.second) }
      for ((i, pair) in widths.zipWithNext().withIndex()) {
        if (abs(pair.second - pair.first) > 12f) wrong += "${run.name} f%02d: il vetro del campo salta da %.1f a %.1f dp".format(i + 1, pair.first, pair.second)
      }
    }
    if (topWidth < 199f) wrong += "in cima il campo e' %.1f dp, almeno 200".format(topWidth)
    if (docked > topWidth - 20f) wrong += "agganciato il campo e' %.1f dp: non si e' accorciato (in cima %.1f)".format(docked, topWidth)
    if (abs(back - topWidth) > 1f) wrong += "risalendo il campo e' %.1f dp, in cima era %.1f".format(back, topWidth)
    report(test, wrong, log)
  }

  @Test fun `R38 CV-04 - barra stretta da 360 dp, il titolo lungo si aggancia scorrendo e il vetro del campo lo segue (Tab S9)`() =
    narrowBarDocking("cv04-stretta-lungo-tabs9", "Posta in arrivo - Account personale")

  @Test fun `R38 CV-04 - barra stretta da 360 dp, il titolo medio si aggancia scorrendo e il vetro del campo lo segue (Tab S9)`() =
    narrowBarDocking("cv04-stretta-medio-tabs9", "Posta in arrivo")

  private companion object {
    /** Il mezzo pixel del posto delle superfici, arrotondato, e il pixel intero del loro nodo (come F8.103b). */
    const val Tolerance = 2f

    /** I passi di 16 ms fra un fotogramma e l'altro di F8.128 (l'emulatore di Mail, 4–5 al secondo). */
    val SlowSteps = intArrayOf(1, 11, 12, 14, 17, 15, 15, 8, 3)
  }
}
