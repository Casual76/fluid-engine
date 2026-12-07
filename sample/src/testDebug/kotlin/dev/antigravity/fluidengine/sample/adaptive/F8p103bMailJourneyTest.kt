@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import android.util.Log
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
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
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.contentFlightForCurrentLayout
import dev.antigravity.fluidengine.ui.fluid.fluidGlassContentHidden
import dev.antigravity.fluidengine.ui.fluid.fluidGlassContentHold
import dev.antigravity.fluidengine.ui.fluid.fluidGlassRestKey
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassPlaneFrame
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageBarSlot
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

/**
 * F8.103b · Il guscio di Pampa Mail più vicino a quello vero di F8.103 ([MailShellHarness]): la mail accanto alla lista sta
 * in `FluidDetailContent` (come `MailBeside` di Mail: «Nessuna mail aperta» o la mail, con l'ultima aperta tenuta per
 * l'uscita) e passa da «caricamento» (una `FluidScreen` col solo «‹») a «caricata» (la `FluidScreen` col titolo) dopo
 * [loadMs]; il segno del sync è il pezzo dell'engine (`sync(...)` della barra, come Mail). Il resto come in F8.103.
 */
internal class MailJourneyHarness(
  private val mailDetail: Boolean = true,
  private val loadMs: Long = 120L,
  /**
   * F8.128: la mail si apre come **pagina** sopra le zone, nello stesso host (`PampaMailShell` a una colonna, il telefono:
   * `openConversation` scrive la mail aperta e fa `navigate` della conversazione). Si apre con [openAsPage] e si chiude
   * con [closePage].
   */
  private val mailAsPage: Boolean = false,
) {
  var zone by mutableStateOf("posta")
  var open by mutableStateOf<String?>(null)
  var query by mutableStateOf("")
  var syncing by mutableStateOf(false)

  /** La ricerca della Posta aperta (il campo col fuoco e la tastiera). */
  var searching by mutableStateOf(false)
  var list: LazyListState? = null

  /** Il contenitore del vetro della barra della lista (letto dal contenuto dell'avatar), per la diagnosi. */
  var barPlane: FluidGlassContainerState? = null

  /** Il posto della barra della lista (la scheda della Posta): dal suo `host` si legge la barra che l'host mostra. */
  var inboxBar: FluidPageBarSlot? = null

  /** F8.128: la pila del guscio, per la mail come pagina. */
  private var nav: NavHostController? = null

  /** F8.128: apre [thread] come pagina sopra le zone, come Mail sul telefono. */
  fun openAsPage(thread: String) {
    open = thread
    nav?.navigate("mail")
  }

  /** F8.128: chiude la pagina della mail («‹» o il gesto confermato), e la mail aperta si azzera come in Mail. */
  fun closePage() {
    nav?.popBackStack()
    open = null
  }

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val groups = listOf(
    FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
    FluidSidebarGroup("Casella di prova", listOf(FluidSidebarItem("casella", "Posta in arrivo", FluidIcons.Inbox))),
  )
  private val sizes = FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp)

  @Composable
  fun Content() {
    val controller = rememberFluidNavController()
    nav = controller
    FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
      composable("zone") {
        val ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) }
        FluidAdaptiveNavigation(
          zones, zone, { zone = it.route },
          modifier = Modifier.fillMaxSize(),
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(
              groups, "tutte", {}, collapsed = open != null && zone == "posta", title = "Cartelle", ambient = ambient,
            ),
          ),
        ) {
          FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) { key ->
            if (key == "posta") Posta() else Chat()
          }
        }
      }
      if (mailAsPage) composable("mail") {
        FluidScreen(title = "Offerta sintetica 202", onBack = ::closePage) {
          items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
        }
      }
    }
  }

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
        if (mailDetail) {
          FluidDetailContent(item = shown, key = { it }) { thread ->
            if (thread == null) FluidDetailPlaceholder("Nessuna mail aperta", message = "Scegline una dalla lista")
            else MailPage(thread)
          }
        } else {
          FluidScreen(title = "Offerta sintetica 202", onBack = { open = null }) {
            items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
          }
        }
      },
    )
  }

  /** La mail come `ConversationScreen` di Mail: prima «caricamento» (titolo vuoto, la «‹»), poi la mail col suo titolo. */
  @Composable
  private fun MailPage(thread: String) {
    var loaded by remember(thread) { mutableStateOf(false) }
    LaunchedEffect(thread) {
      delay(loadMs)
      loaded = true
    }
    if (!loaded) {
      FluidScreen(title = "", onBack = { open = null }) {
        item(key = "loading") { Box(Modifier.fillMaxWidth().height(180.dp)) }
      }
    } else {
      FluidScreen(title = "Your delivery 132", onBack = { open = null }) {
        items(12) { Text("Riga della mail $it", Modifier.height(48.dp)) }
      }
    }
  }

  @Composable
  private fun MarkedRow(text: String, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.padding(horizontal = 12.dp).size(36.dp).clip(CircleShape).background(ink))
      Text(text)
    }
  }

  @Composable
  private fun Inbox() {
    val state = remember { LazyListState() }
    list = state
    val pageBar = LocalFluidPageBar.current
    SideEffect { inboxBar = pageBar }
    FluidScreen(
      title = "Posta in arrivo",
      listState = state,
      onRefresh = {},
      ambient = remember { FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f) },
      search = FluidSearchSpec.search(
        query = query,
        onQueryChange = { query = it },
        prompt = "Cerca nella posta",
        placement = FluidSearchPlacement.TopBar,
        behavior = FluidSearchBehavior.AlwaysVisible,
        expansion = FluidSearchExpansion.StayAtTop,
        active = searching,
        onActiveChange = { searching = it },
      ),
      toolbar = {
        title(FluidToolbarTitleMode.Large, menu = { listOf(FluidContextAction("Tutte le caselle") {}) }, selectorHint = "Cambia account")
        if (syncing) sync(SyncStatus(SyncState.SYNCING), id = "sync", placement = FluidToolbarPlacement.Automatic)
        item(
          "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing,
          menu = { listOf(FluidContextAction("Impostazioni") {}) }, opensOn = FluidMenuOpensOn.Tap,
        ) {
          val plane = LocalFluidGlassContainer.current
          SideEffect { barPlane = plane }
          Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF9AA0A6)))
        }
      },
    ) {
      items(40) { index ->
        MarkedRow("Giulio Fontana $index · Offerta sintetica", Color(0xFF1E5BD8), Modifier.clickable { open = "mail-$index" })
      }
    }
  }

  @Composable
  private fun Chat() {
    FluidScreen(title = "Chat") {
      items(30) { MarkedRow("Tutto tranquillo $it", Color(0xFF2E9E44)) }
    }
  }
}

/** Un pezzo della barra in un fotogramma: dove sta nel layout, dove sta il suo vetro e dove si disegna il suo contenuto. */
internal class F8p103bPieceLook(
  val id: String,
  val layout: Rect,
  val glass: Rect?,
  val content: Rect?,
  val travelling: Boolean,
  /** F8.107: il contenuto del pezzo è ancorato all'inizio (il campo della ricerca, `FluidGlassContentAnchor.Start`). */
  val startAnchored: Boolean = false,
) {
  /**
   * Lo scarto orizzontale fra il vetro e il contenuto, in px (null senza vetro o senza contenuto): fra i centri, o fra i bordi
   * d'inizio per un contenuto ancorato all'inizio. F8.107: il campo della barra in alto, col titolo agganciato, cambia
   * larghezza con la colonna e col segno del sync; in viaggio il suo contenuto resta all'inizio del vetro che si allarga o si
   * stringe (F4A.2b), e i centri non coincidono anche col contenuto al suo posto. A larghezze uguali è lo stesso numero.
   */
  val gap: Float? get() = when {
    glass == null || content == null -> null
    startAnchored -> glass.left - content.left
    else -> glass.center.x - content.center.x
  }

  /** Lo scarto orizzontale fra il centro del vetro e quello del layout (dove il pezzo sta adesso), in px. */
  val behind: Float? get() = glass?.let { it.center.x - layout.center.x }

  /**
   * F8.107 · Il pezzo aspetta il passo dell'orologio **col suo contenuto**: il layout l'ha spostato o ristretto senza che il
   * contenitore cambiasse misura (il campo che si stringe perché accanto nasce il segno del sync), il contenuto resta dove
   * il vetro lo mostra ([fluidGlassContentHold], la regola del giro di correzione di F3) e il viaggio parte al passo dopo.
   * Vetro e contenuto sono insieme: non è un vetro rimasto indietro. Prima di F8.107 in questo guscio non succedeva, perché
   * il campo aveva spazio in avanzo e non cambiava misura.
   */
  val heldWithGlass: Boolean get() {
    val g = glass ?: return false
    val c = content ?: return false
    val gap = gap ?: return false
    return abs(gap) <= 2f && abs(c.left - layout.left) > 2f && c.top < g.bottom && g.top < c.bottom
  }

  override fun toString(): String = "%s[layout %.0f..%.0f vetro %s contenuto %s%s]".format(
    id, layout.left, layout.right, glass?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-",
    content?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "nascosto",
    if (travelling) " in viaggio" else "",
  )
}

/**
 * La base delle prove di F8.103b: il guscio di [MailJourneyHarness], i fotogrammi come quelli di F8.103 (le scritture
 * consegnate, le animazioni e la composizione, poi il layout), e i posti dei vetri della barra della lista letti dal suo
 * contenitore, **anche in viaggio** (il fotogramma del palco: dove il piano porta ogni vetro, e di quanto sposta il suo
 * contenuto). Robolectric col vetro sano non disegna i programmi del piano («program is too large»): si guardano i posti.
 */
abstract class F8p103bShellTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  internal open val shell = MailJourneyHarness()
  protected lateinit var view: View

  @Before fun startGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stopGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  protected fun show() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    settle(1_500)
  }

  protected fun settle(ms: Int) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Un fotogramma come in F8.103: le scritture consegnate, le animazioni e la composizione; il layout lo fa la lettura. */
  protected fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  protected fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  protected fun inBar(matcher: SemanticsMatcher): Rect? = nodes(matcher).firstOrNull { it.boundsInRoot.top < 200f }?.boundsInRoot

  protected fun listColumn(): Rect? =
    nodes(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and hasAnyDescendant(hasText("Giulio Fontana", substring = true)))
      .firstOrNull()?.boundsInRoot

  protected fun scroll() {
    val listNode = nodes(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and
      hasAnyDescendant(hasText("Giulio Fontana", substring = true))).first()
    compose.runOnUiThread { listNode.config[SemanticsActions.ScrollBy].action?.invoke(0f, 900f) }
    settle(600)
  }

  private fun driverOf(plane: FluidGlassContainerState): FluidGlassPlaneDriver {
    val field = FluidGlassContainerState::class.java.getDeclaredField("driver").apply { isAccessible = true }
    return field.get(plane) as FluidGlassPlaneDriver
  }

  private fun piecesOf(plane: FluidGlassContainerState): Collection<FluidGlassPiece> {
    val field = FluidGlassContainerState::class.java.getDeclaredField("pieces").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    return (field.get(plane) as Collection<FluidGlassPiece>).toList()
  }

  private fun idOf(piece: FluidGlassPiece): String =
    piece.attributes.id?.id?.toString()?.substringAfterLast('.')?.take(24) ?: "senza-id"

  /**
   * Dove l'ultimo layout ha posato le superfici del contenitore (F8.103b), o null sulla base, che non lo annota: lì le
   * superfici stanno al nodo con cui sono state composte (o a quello del riposo seguito, che è lo stesso dei grappoli).
   */
  @Suppress("UNCHECKED_CAST")
  private fun placedOf(plane: FluidGlassContainerState): Map<Any, Rect>? =
    FluidGlassContainerState::class.java.declaredFields.firstOrNull { it.name == "placedSurfaces" }
      ?.apply { isAccessible = true }?.get(plane) as? Map<Any, Rect>

  /**
   * Dove si disegna adesso il vetro di [piece], nel contenitore: nel campo del palco che lo porta se viaggia (il fotogramma
   * del viaggio, spostato quanto il layout ha spostato la superficie del campo), altrimenti nel grappolo a riposo che porta
   * il vetro (spento durante un viaggio, salvo i grappoli fermi). Null se nessuna superficie lo disegna.
   *
   * Nel grappolo a riposo: per un pezzo solo la superficie stessa, come il layout l'ha misurata e posata (la forma la
   * riempie); per più pezzi la lastra che il corpo del grappolo disegna adesso (`planeShapeNow`, nelle coordinate del nodo),
   * la più vicina al posto del pezzo nel riposo, spostata dove la superficie è posata. Così un grappolo che ha cambiato
   * misura e si disegna con la misura o le lastre di prima si vede.
   */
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

  /**
   * I pezzi della barra della lista adesso, nella radice: il layout (il nodo), il vetro (dove una superficie lo disegna,
   * [drawnGlass]) e il contenuto (il nodo spostato dal volo, o trattenuto dove il vetro lo mostra ancora come fa il disegno
   * del pezzo; null se non si vede).
   */
  internal fun barLooks(): List<F8p103bPieceLook> {
    compose.waitForIdle()
    val plane: FluidGlassContainerState = shell.barPlane ?: return emptyList()
    val box = plane.coordinates?.takeIf { it.isAttached } ?: return emptyList()
    val origin = box.positionInRoot()
    val driver: FluidGlassPlaneDriver = driverOf(plane)
    val frame: GlassPlaneFrame? = driver.frame
    return piecesOf(plane).mapNotNull { piece ->
      val node = piece.coordinates?.takeIf { it.isAttached } ?: return@mapNotNull null
      val layout = box.localBoundingBoxOf(node, clipBounds = false)
      val flight: FluidGlassContentFlight? = piece.contentFlightForCurrentLayout(layout.width)
      val content = when {
        flight != null -> if (fluidGlassContentHidden(flight)) null else layout.translate(flight.offset)
        plane.renders && plane.measurePending -> fluidGlassContentHold(piece.content.place, layout)?.let(layout::translate) ?: layout
        else -> layout
      }
      val travelling = frame?.pieces?.any { it.flightId.targetKey === piece } == true
      F8p103bPieceLook(
        idOf(piece), layout.translate(origin), drawnGlass(plane, driver, piece)?.translate(origin), content?.translate(origin),
        travelling, piece.attributes.contentAnchor == FluidGlassContentAnchor.Start,
      )
    }
  }

  internal fun counters(): String =
    "viaggi=${FluidGlassContainerDiagnostics.totalJourneys} ripartiti=${FluidGlassContainerDiagnostics.totalRetargets} " +
      "arrivi=${FluidGlassContainerDiagnostics.totalArrivals}"

  internal fun lastJourney(): String = FluidGlassContainerDiagnostics.lastJourney.joinToString { "${it.fromId}->${it.toId} ${it.change}" }
}

/**
 * F8.103b (M-103 e M-105 di Pampa Mail, sull'emulatore con la R28) · Con un viaggio dei vetri della barra **durante** il
 * passaggio (la colonna della lista che si stringe o si allarga mentre la barra laterale si ripiega o si riapre), in ogni
 * fotogramma il contenuto di ogni pezzo della barra sta nel suo vetro, e il vetro di chi non viaggia sta sul suo pezzo.
 *
 * Il viaggio è quello di Mail: aprire una mail la segna come letta e fa partire il sync, e il segno del sync compare nella
 * barra (o se ne va) mentre la colonna si muove. Sulla R28 il pezzo nuovo fermava il seguito del layout di F8.103 (i pezzi
 * non erano «gli stessi»), il viaggio partiva dal posto del fotogramma prima e, in viaggio, palco e contenuti restavano
 * indietro di uno spostamento del layout: «Cerca nella posta» fuori dalla sua capsula, l'avatar staccato dal suo disco.
 * Robolectric non disegna il vetro sano: si misurano i posti (le superfici dove il layout le posa, il fotogramma del
 * viaggio, il contenuto spostato dal volo o trattenuto). Numeri in `build/f8-103b/segue/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-land-xhdpi")
class F8p103bJourneyFollowsTest : F8p103bShellTest() {
  private val out = File("build/f8-103b/segue").apply { mkdirs() }

  /** In quanti fotogrammi [run] ha visto il titolo agganciato. */
  private var titleSeen = 0

  /**
   * Il titolo agganciato nella barra della lista (la lista scorsa), se si vede: nella colonna della lista e largo più di
   * zero. La voce «Posta in arrivo» della barra laterale ripiegata ha lo stesso testo, fuori dalla colonna e larga zero.
   */
  private fun dockedTitle(): Rect? {
    val column = listColumn() ?: return null
    return titleCandidates().firstOrNull { it.top < 200f && it.width > 0f && it.right > column.left + 1f }
  }

  /** Tutti i nodi «Posta in arrivo» che non sono un titolo grande, coi loro riquadri: per il registro. */
  private fun titleCandidates(): List<Rect> = nodes(hasText("Posta in arrivo") and !isHeading()).map { it.boundsInRoot }

  /**
   * [count] fotogrammi dopo [change], con [during] prima di ognuno: i fotogrammi in cui un contenuto è fuori dal suo vetro,
   * il vetro di un pezzo fermo è lontano dal pezzo o (con [title]) un vetro della barra copre il titolo agganciato.
   */
  private fun run(name: String, count: Int, change: () -> Unit, during: (Int) -> Unit = {}, title: Boolean = false): List<String> {
    val wrong = ArrayList<String>()
    val log = StringBuilder()
    change()
    for (i in 1..count) {
      during(i)
      frame()
      val looks = barLooks()
      val docked = if (title) dockedTitle() else null
      if (docked != null) titleSeen++
      log.appendLine("f%02d lista=%s titolo=%s %s".format(i, listColumn()?.let { "%.0f..%.0f".format(it.left, it.right) },
        docked?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-", looks.joinToString(" ")) +
        if (title) " candidati=" + titleCandidates().joinToString { "%.0f..%.0f@%.0f".format(it.left, it.right, it.top) } else "")
      for (look in looks) {
        val gap = look.gap
        if (gap != null && abs(gap) > Tolerance) {
          wrong += "$name f%02d %s: il contenuto è staccato dal suo vetro di %.0f px (%s)".format(i, look.id, gap, look)
        }
        val behind = look.behind
        if (!look.travelling && look.content != null && behind != null && abs(behind) > Tolerance && !look.heldWithGlass) {
          wrong += "$name f%02d %s: il vetro fermo è lontano dal suo pezzo di %.0f px (%s)".format(i, look.id, behind, look)
        }
        val glass = look.glass
        if (docked != null && glass != null && glass.top < docked.bottom && docked.top < glass.bottom) {
          val cover = minOf(glass.right, docked.right) - maxOf(glass.left, docked.left)
          if (cover > Tolerance) wrong += "$name f%02d %s: il vetro copre %.0f px del titolo agganciato (%s)".format(i, look.id, cover, look)
        }
      }
    }
    File(out, "$name.txt").writeText(log.toString())
    return wrong
  }

  private fun report(wrong: List<String>) {
    File(out, "esito-${wrong.size}.txt").writeText(wrong.joinToString("\n"))
    assertTrue("${wrong.size} fotogrammi sbagliati:\n${wrong.take(12).joinToString("\n")}", wrong.isEmpty())
  }

  @Test fun `col segno del sync che compare mentre la colonna si muove il contenuto resta nel suo vetro, aprendo e chiudendo`() {
    show()
    val wrong = mutableListOf<String>()
    wrong += run("compare-aprendo", 40, { shell.open = "mail-1" }, { i -> if (i == 4) shell.syncing = true })
    settle(1_200)
    wrong += run("se-ne-va-chiudendo", 40, { shell.open = null }, { i -> if (i == 4) shell.syncing = false })
    report(wrong)
  }

  @Test fun `col segno del sync che va e viene durante il passaggio il contenuto resta nel suo vetro`() {
    show()
    val opening = { i: Int -> if (i == 1) shell.syncing = true else if (i == 12) shell.syncing = false }
    val wrong = mutableListOf<String>()
    wrong += run("va-e-viene-aprendo", 40, { shell.open = "mail-1" }, opening)
    settle(1_200)
    wrong += run("va-e-viene-chiudendo", 40, { shell.open = null }, opening)
    report(wrong)
  }

  /**
   * M-105 chiudendo (`21-`): con la lista scorsa il titolo agganciato torna nella barra, e nessun vetro in ritardo gli sta
   * sopra (il disco vuoto accanto al titolo era il vetro dell'avatar rimasto indietro). Se il titolo non si vede mai la
   * prova non guarda il caso, e cade. Solo sull'emulatore: sul Tab S9 in questo guscio il titolo agganciato non ha posto
   * (la barra della lista, stretta, è tutta del campo, del segno del sync e dell'avatar).
   */
  @Test fun `con la lista scorsa chiudendo nessun vetro della barra resta sopra il titolo agganciato`() {
    show()
    scroll()
    shell.open = "mail-1"
    settle(1_200)
    titleSeen = 0
    val wrong = mutableListOf<String>()
    wrong += run("scorsa-chiudendo", 40, { shell.open = null }, { i -> if (i == 4) shell.syncing = true }, title = true)
    if (titleSeen == 0) wrong += "scorsa-chiudendo: il titolo agganciato non si vede mai, la prova non guarda il caso"
    report(wrong)
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-hdpi")
  fun `sul Tab S9 col segno del sync che compare il contenuto resta nel suo vetro`() {
    show()
    val wrong = mutableListOf<String>()
    wrong += run("tablet-compare-aprendo", 40, { shell.open = "mail-1" }, { i -> if (i == 4) shell.syncing = true })
    settle(1_200)
    wrong += run("tablet-se-ne-va-chiudendo", 40, { shell.open = null }, { i -> if (i == 4) shell.syncing = false })
    report(wrong)
  }

  private companion object {
    /** Il mezzo pixel del posto delle superfici, arrotondato, e il pixel intero del loro nodo. */
    const val Tolerance = 2f
  }
}

/**
 * F8.103b (il cambio di zona di Pampa Mail in verticale, `24-` sull'emulatore con la R28) · Tornando dalla Chat alla
 * Posta in verticale (la lista in una colonna: la barra in alto la disegna l'host), **dal fotogramma in cui si vede la
 * Posta il campo e l'avatar hanno il loro vetro e il loro contenuto**, in tre ritorni su tre.
 *
 * La Posta si vede dal fotogramma in cui la barra dell'host è la sua (F8.82 e F8.103: la barra e la pagina cambiano nello
 * stesso fotogramma, la fine della consegna di `FluidTabPages`). Il campo della barra in alto ha un contenitore del vetro
 * suo, che la Chat non ha: sulla R28 nasceva in quel fotogramma, e il contenitore posa il vetro di riposo e scopre il
 * contenuto al suo primo passo d'orologio, al fotogramma dopo. Robolectric non disegna il vetro sano: si guarda se il
 * contenitore ha un vetro per ogni pezzo e se il contenuto del pezzo si vede. Numeri in `build/f8-103b/zona/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-port-xhdpi")
class F8p103bZoneSwitchTest : F8p103bShellTest() {
  private val out = File("build/f8-103b/zona").apply { mkdirs() }

  /** La barra dell'host è quella della Posta, cioè la Posta si vede. */
  private fun postaShown(): Boolean = shell.inboxBar?.host?.spec?.title == "Posta in arrivo"

  private fun returns(label: String) {
    show()
    val log = StringBuilder()
    val wrong = mutableListOf<String>()
    repeat(3) { round ->
      shell.zone = "chat"
      settle(800)
      shell.zone = "posta"
      for (i in 1..6) {
        frame()
        val looks = barLooks()
        val shown = postaShown()
        val field = inBar(hasText("Cerca nella posta", substring = true))
        log.appendLine("ritorno %d f%02d posta=%s campo=%s %s".format(round + 1, i, shown,
          field?.let { "%.0f..%.0f".format(it.left, it.right) } ?: "-", looks.joinToString(" ")))
        if (!shown) continue
        if (looks.size < 2) wrong += "ritorno %d f%02d: si vede la Posta e la barra ha %d pezzi (%s)".format(round + 1, i, looks.size, looks)
        for (look in looks) {
          if (look.glass == null || look.content == null) {
            wrong += "ritorno %d f%02d %s: si vede la Posta, il pezzo no (%s)".format(round + 1, i, look.id, look)
          }
        }
      }
      settle(800)
    }
    File(out, "$label.txt").writeText(log.toString())
    File(out, "$label-esito-${wrong.size}.txt").writeText(wrong.joinToString("\n"))
    assertTrue("${wrong.size} fotogrammi sbagliati:\n${wrong.take(12).joinToString("\n")}\n$log", wrong.isEmpty())
  }

  @Test fun `in verticale tornando dalla Chat campo e avatar arrivano insieme alla Posta`() = returns("emulatore")

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-hdpi")
  fun `sul Tab S9 in verticale tornando dalla Chat campo e avatar arrivano insieme alla Posta`() = returns("tablet")

  /**
   * La protezione della correzione: con la ricerca della Posta aperta, nella Chat la barra non tiene il campo composto e
   * nascosto (terrebbe il fuoco e la tastiera sopra una pagina senza campo), come prima. Il contenitore del vetro della barra
   * della Posta non è più nella finestra. Passa anche sulla base, che non lo tiene mai.
   */
  @Test fun `in verticale con la ricerca aperta la Chat non tiene il campo della Posta`() {
    show()
    shell.searching = true
    settle(800)
    val plane = shell.barPlane
    assertTrue("nella Posta il contenitore del vetro della barra c'è", plane?.coordinates?.isAttached == true)
    shell.zone = "chat"
    settle(800)
    assertFalse("nella Chat il campo della Posta con la ricerca aperta è ancora composto",
      plane?.coordinates?.isAttached == true)
  }
}

/**
 * F8.103b · Diagnosi: aprendo e chiudendo una mail, fotogramma per fotogramma, le decisioni di **tutti** i contenitori del
 * vetro (il diario `FluidGlassFrame`, acceso solo qui) e i posti dei vetri della barra della lista. Sul Tab S9 (come
 * F8.103) e sull'emulatore di Mail in orizzontale (`wm size 2560x1600`, densità 320: 1280 × 800 dp, quello delle catture),
 * con la mail di F8.103 o quella di Mail, col segno del sync e senza, e col segno che compare o va e viene all'apertura
 * (Mail segna la mail come letta e sincronizza). Gira solo con `F8P103B_DIAGNOSI`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-land-xhdpi")
class F8p103bJourneyDiagTest : F8p103bShellTest() {
  private var harness = MailJourneyHarness()
  override val shell: MailJourneyHarness get() = harness
  private var cursor = 0
  private val names = HashMap<String, String>()

  @Before fun onlyWhenAsked() {
    assumeTrue("la diagnosi gira solo con F8P103B_DIAGNOSI", System.getenv("F8P103B_DIAGNOSI")?.isNotBlank() == true)
    ShadowLog.setLoggable("FluidGlassFrame", Log.VERBOSE)
  }

  /** Le righe nuove del diario: i cambi di ogni contenitore (non «Nothing»), i pezzi che entrano ed escono, i seguiti. */
  private fun diary(): String {
    val all = ShadowLog.getLogsForTag("FluidGlassFrame")
    val fresh = all.drop(cursor)
    cursor = all.size
    val out = StringBuilder()
    for (item in fresh) {
      val msg = item.msg
      val kind = Regex("kind=(\\S+)").find(msg)?.groupValues?.get(1) ?: continue
      val id = Regex("id=(\\d+)").find(msg)?.groupValues?.get(1) ?: continue
      val name = names.getOrPut(id) { "C${names.size + 1}" }
      val rest = msg.substringAfter("id=$id").trim()
      when (kind) {
        "change" -> if (!rest.startsWith("change=Nothing")) out.append("    $name $rest\n")
        "follow" -> out.append("    $name seguito $rest\n")
        "follow.try" -> if (rest.contains("journey=true")) out.append("    $name seguito saltato (viaggio)\n")
        "piece.attach", "piece.detach" -> out.append("    $name $kind $rest\n")
        else -> {}
      }
    }
    return out.toString()
  }

  private fun record(count: Int, change: () -> Unit, during: (Int) -> Unit): String {
    val log = StringBuilder()
    diary()
    log.appendLine("riposo lista=${listColumn()?.let { "%.0f..%.0f".format(it.left, it.right) }} ${barLooks()}")
    change()
    for (i in 1..count) {
      during(i)
      frame()
      val looks = barLooks()
      val back = nodes(hasContentDescription("Indietro")).firstOrNull()?.boundsInRoot
      log.appendLine("f%02d lista=%s indietro=%s %s".format(i, listColumn()?.let { "%.0f..%.0f".format(it.left, it.right) },
        back?.let { "%.0f..%.0f".format(it.left, it.right) }, looks.joinToString(" ")))
      log.append(diary())
    }
    return log.toString()
  }

  private fun run(
    name: String,
    mailDetail: Boolean,
    syncing: Boolean,
    scrolled: Boolean = false,
    opening: (Int) -> Unit = {},
    closing: (Int) -> Unit = {},
  ) {
    harness = MailJourneyHarness(mailDetail = mailDetail)
    harness.syncing = syncing
    show()
    if (scrolled) scroll()
    val open = record(40, { harness.open = "mail-1" }, opening)
    settle(1_200)
    val close = record(40, { harness.open = null }, closing)
    val out = File("build/f8-103b/diagnosi").apply { mkdirs() }
    val legend = names.entries.joinToString { "${it.value}=${it.key}" }
      .plus(" barra=" + (shell.barPlane?.let { System.identityHashCode(it).toString() } ?: "-"))
    File(out, "$name.txt").writeText("contenitori $legend\napre\n$open\nchiude\n$close")
  }

  @Test fun emulatoreMailDiMail() = run("emulatore-mail-di-mail", mailDetail = true, syncing = false)

  @Test fun emulatoreMailDiMailColSegno() = run("emulatore-mail-di-mail-segno", mailDetail = true, syncing = true)

  /** Il segno compare all'apertura (la mail segnata come letta fa partire il sync) e se ne va dopo 15 fotogrammi. */
  @Test fun emulatoreSegnoVaEViene() = run(
    "emulatore-segno-va-e-viene", mailDetail = true, syncing = false,
    opening = { i -> if (i == 1) harness.syncing = true else if (i == 15) harness.syncing = false },
    closing = { i -> if (i == 1) harness.syncing = true else if (i == 15) harness.syncing = false },
  )

  /** Il segno compare all'apertura e resta. */
  @Test fun emulatoreSegnoCompare() = run(
    "emulatore-segno-compare", mailDetail = true, syncing = false,
    opening = { i -> if (i == 4) harness.syncing = true },
    closing = { i -> if (i == 4) harness.syncing = false },
  )

  @Test fun emulatoreScorsa() = run("emulatore-scorsa", mailDetail = true, syncing = false, scrolled = true)

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-hdpi")
  fun tabletMailDiMail() = run("tablet-mail-di-mail", mailDetail = true, syncing = false)
}
