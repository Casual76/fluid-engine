package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithCache
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Menu
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedScrim
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlin.math.roundToInt

/**
 * F8.81 (M-97, D-84 di Pampa Mail) · Una sezione dell'app nella barra laterale della navigazione adattiva: una cartella,
 * una casella, «Tutte le caselle». Diversa da una zona ([FluidTabItem]): la zona cambia la pagina dell'app, la sezione
 * cambia cosa la pagina mostra.
 *
 * @param key l'identità della sezione: quella che torna in [FluidNavigationSidebar.selectedKey].
 * @param label il nome, intero anche per TalkBack.
 * @param icon l'icona, in una piastrella del colore [tint] (come `FluidSidebarRow`).
 * @param tint il colore della piastrella: quello della casella. Senza, l'accento.
 * @param detail un numero o una parola a destra: «12» non lette, «oggi».
 * @param level il rientro, per le cartelle dentro le cartelle (come `FluidSidebarRow(level = …)`).
 */
@Immutable
data class FluidSidebarItem(
  val key: String,
  val label: String,
  val icon: ImageVector,
  val tint: Color? = null,
  val detail: String? = null,
  val level: Int = 0,
)

/**
 * F8.81 · Un gruppo di sezioni della barra laterale, con la sua intestazione: «Tutte le caselle», o le cartelle di una
 * casella.
 *
 * @param title l'intestazione (per TalkBack è un titolo); null per un gruppo senza.
 * @param color il pallino prima dell'intestazione: il colore della casella. Null, nessun pallino.
 * @param uppercase l'intestazione in maiuscolo, come `FluidSidebarSection`; da spegnere per un nome proprio o un indirizzo.
 */
@Immutable
data class FluidSidebarGroup(
  val title: String?,
  val items: List<FluidSidebarItem>,
  val color: Color? = null,
  val uppercase: Boolean = true,
)

/**
 * F8.81 (M-97, D-84 di Pampa Mail) · **La barra laterale che unisce la navigazione e le sezioni dell'app**, come Gmail sul
 * tablet, al posto del rail più un pannello ☰ (`FluidDrawer`) o una seconda colonna (`FluidSidebar`). Si dà a
 * [FluidAdaptiveNavigationOptions.sidebar]; sul telefono non cambia niente (resta la pillola).
 *
 * Dentro, dall'alto: il tasto della barra (☰), l'azione primaria ([FluidAdaptiveNavigationOptions.primaryAction],
 * «Scrivi»), le zone (le `FluidTabItem` della navigazione, coi loro segni) e sotto le sezioni ([groups]).
 *
 * Due stati, e decide l'app ([collapsed]):
 * - **aperta** (`collapsed = false`), da [FluidNavigationSidebarDefaults.DockedFrom] (840 dp): icone e nomi, accanto alla
 *   pagina, che si sposta;
 * - **ripiegata in icone** (`collapsed = true`, o la finestra sotto gli 840 dp): come il rail, con le sole zone. Il ☰
 *   (o Invio sul ☰ da tastiera) la apre **a mano sopra la pagina**, velata; si richiude da sola dopo una scelta, toccando
 *   fuori, con Indietro, con Esc o con l'azione «chiudi» di TalkBack.
 *
 * Aperta accanto alla pagina, il ☰ la ripiega a mano; torna come la vuole l'app al prossimo cambio di [collapsed].
 *
 * @param groups le sezioni, in gruppi con l'intestazione. Vuoto: la barra ha solo le zone (si vedono anche ripiegata).
 * @param selectedKey la sezione scelta ([FluidSidebarItem.key]), o nessuna.
 * @param onSelect una sezione toccata. La barra aperta a mano si richiude da sola.
 * @param collapsed la barra ripiegata in icone: per Mail, una mail aperta accanto alla lista.
 * @param title il nome della barra aperta sopra la pagina, per TalkBack («Cartelle»); di serie [FluidLabels.sidebar].
 * @param ambient il fondale **della finestra**, sotto la barra e sotto le pagine (un fondale solo): dentro,
 *   `FluidAmbientSurface` e `FluidListDetailScaffold` non ne dipingono un secondo e le `FluidScreen` lo lasciano vedere.
 *   Null: sotto la barra lo sfondo del tema, come per il rail.
 */
@Immutable
data class FluidNavigationSidebar(
  val groups: List<FluidSidebarGroup> = emptyList(),
  val selectedKey: String? = null,
  val onSelect: (FluidSidebarItem) -> Unit = {},
  val collapsed: Boolean = false,
  val title: String? = null,
  val ambient: FluidAmbient? = null,
)

/** F8.81 · Le misure e le soglie della barra laterale della navigazione adattiva ([FluidNavigationSidebar]). */
object FluidNavigationSidebarDefaults {
  /** Da questa larghezza di finestra la barra prende il posto della pillola: 600 dp, dove compare il rail. */
  val From: Dp = FluidPaneDefaults.MediumBreakpoint

  /**
   * Da questa larghezza la barra può stare **aperta accanto alla pagina**: 840 dp, la classe «expanded» di Material e la
   * soglia dei due pannelli di Pampa Mail. Sotto, una barra aperta da 304 dp lascerebbe alla lista meno di un telefono:
   * resta ripiegata, e si apre a mano sopra la pagina.
   */
  val DockedFrom: Dp = 840.dp

  /** La larghezza del vetro della barra aperta: 280 dp, la colonna della barra laterale ([FluidPaneSizes.side]). */
  val ExpandedWidth: Dp = FluidPaneSizes().side

  /** La larghezza del vetro della barra ripiegata: quella del rail (84 dp). */
  val CollapsedWidth: Dp = FluidTabBarDefaults.RailWidth

  /** L'aria fra la barra e i bordi della finestra, come il rail e la barra laterale. */
  val Margin: Dp = FluidSidebarDefaults.Margin

  /** Lo spazio che la barra ripiegata toglie alla pagina: quello del rail (112 dp), così niente si sposta passando al rail. */
  val CollapsedColumn: Dp = FluidPaneSizes().rail

  /** Lo spazio che la barra aperta toglie alla pagina: il vetro e i due margini (304 dp). */
  val ExpandedColumn: Dp = ExpandedWidth + Margin * 2

  /** L'altezza di una riga: un bersaglio da 48 dp. Col testo grande la riga cresce. */
  val RowHeight: Dp = FluidSidebarDefaults.ComfortableRowHeight
}

/**
 * La molla della barra laterale e dei pannelli che si muovono con lei (`FluidListDetailScaffold(showDetail = …)`): quella
 * del pannello laterale e delle pagine ([FluidMotion.DrawerTravel], criticamente smorzata, risposta 0,34 s). La stessa
 * molla, partita nello stesso fotogramma, tiene le larghezze insieme: il bordo della lista e quello della barra arrivano
 * nello stesso istante.
 */
internal val FluidSidebarTravel: SpringSpec<Float> = FluidMotion.DrawerTravel

/** Se la barra sta aperta accanto alla pagina in una finestra larga [windowWidth]. Pura. */
internal fun fluidSidebarDocked(windowWidth: Dp, collapsed: Boolean): Boolean =
  !collapsed && windowWidth >= FluidNavigationSidebarDefaults.DockedFrom

/** Lo spazio che la barra toglie alla pagina quando è aperta per [dock] (0 ripiegata, 1 aperta). Pura. */
internal fun fluidSidebarColumn(dock: Float): Dp =
  lerp(FluidNavigationSidebarDefaults.CollapsedColumn, FluidNavigationSidebarDefaults.ExpandedColumn, dock.coerceIn(0f, 1f))

/** La larghezza del vetro della barra aperta per [reveal] (accanto alla pagina o sopra). Pura. */
internal fun fluidSidebarWidth(reveal: Float): Dp =
  lerp(FluidNavigationSidebarDefaults.CollapsedWidth, FluidNavigationSidebarDefaults.ExpandedWidth, reveal.coerceIn(0f, 1f))

/**
 * Quanto si vedono i nomi e le sezioni alla barra aperta per [reveal]: niente fino al 40% della corsa, poi in proporzione.
 * Così in apertura arrivano quando il vetro ha già fatto posto, e in chiusura se ne vanno prima che il vetro li stringa:
 * nessun nome si legge tagliato a metà. Pura.
 */
internal fun fluidSidebarInk(reveal: Float): Float = ((reveal - .4f) / .6f).coerceIn(0f, 1f)

/** Il centro delle icone, dal bordo d'inizio del vetro: il centro del vetro ripiegato. Fermo in tutti e due gli stati. */
private val IconCenter: Dp = FluidNavigationSidebarDefaults.CollapsedWidth / 2
private val IconBox: Dp = 48.dp
private val IconStart: Dp = IconCenter - IconBox / 2
private val RowEnd: Dp = 16.dp

/**
 * Il movimento della barra: quanto è aperta accanto alla pagina ([dock]) e quanto è aperta a mano sopra ([overlay]).
 * Vive in [FluidAdaptiveNavigation] fuori dalla barra, così una pagina che la copre (F8.57) non lo azzera.
 */
@Stable
internal class AdaptiveSidebarMotion(docked: Boolean) {
  val dock = Animatable(if (docked) 1f else 0f)
  val overlay = Animatable(0f)

  /** Aperta accanto alla pagina, a riposo: dove la corsa arriva. Cambia nel fotogramma della decisione. */
  var docked by mutableStateOf(docked)

  /** Quanto la barra è aperta adesso, accanto o sopra. Si legge in disegno o in layout. */
  fun reveal(): Float = maxOf(dock.value, overlay.value)

  /** Lo spazio che la barra toglie alla pagina adesso. */
  fun column(): Dp = fluidSidebarColumn(dock.value)

  /** Lo spazio che toglierà a riposo. */
  fun restColumn(): Dp = fluidSidebarColumn(if (docked) 1f else 0f)
}

/**
 * F8.81 · Di quanto la pagina è più stretta adesso di quanto sarà a riposo, mentre la barra laterale si apre o si ripiega:
 * la colonna di adesso meno quella d'arrivo. `FluidListDetailScaffold` lo aggiunge alla sua larghezza per decidere uno o
 * due pannelli sulla misura d'arrivo: a metà corsa la scelta non cambia, e la lista non salta. Null fuori dalla barra.
 */
internal val LocalFluidAdaptiveColumnDrift = compositionLocalOf<(() -> Dp)?> { null }

/**
 * F8.81 · Il fondale della finestra c'è già ([FluidNavigationSidebar.ambient]): `FluidAmbientSurface` non ne dipinge un
 * secondo, e il suo contenuto trova quello della finestra in `LocalFluidCanvasBackdrop`.
 */
internal val LocalFluidWindowAmbient = compositionLocalOf { false }

/**
 * Il vetro della barra laterale, a sinistra della navigazione (a destra in RTL), sotto la barra di stato e sopra quella di
 * navigazione, con il velo sopra la pagina quando è aperta a mano.
 *
 * **Il vetro segue la forma in ogni fotogramma**: la sua larghezza si legge in layout dal movimento ([motion]), senza
 * ricomporre niente. Il contenuto è misurato sempre alla larghezza della barra aperta: le righe non vanno a capo di nuovo
 * mentre il vetro si allarga, le icone stanno ferme al centro del vetro ripiegato e i nomi entrano scoperti dal vetro, come
 * il rail largo di Material 3 Expressive. Il tocco di una riga vale solo dentro il vetro ([sidebarReach]).
 *
 * Niente vetro sopra vetro: «Scrivi» è una capsula tinta, la scelta un velo dell'inchiostro, come `FluidSidebarRow`.
 */
@Composable
internal fun AdaptiveSectionsSidebar(
  motion: AdaptiveSidebarMotion,
  items: List<FluidTabItem>,
  selectedRoute: String?,
  sidebar: FluidNavigationSidebar,
  primaryAction: FluidNavigationPrimaryAction?,
  backdrop: GlassBackdropState,
  expanded: Boolean,
  overlay: Boolean,
  statusTop: Dp,
  onToggle: () -> Unit,
  onDismiss: () -> Unit,
  onSelectZone: (FluidTabItem) -> Unit,
  onSelectSection: (FluidSidebarItem) -> Unit,
  onPrimary: () -> Unit,
) {
  val labels = LocalFluidLabels.current
  val veil = GlassPaintedScrim.color(GlassDefaults.isDarkSurface())
  Box(Modifier.fillMaxSize()) {
    // Il velo sopra la pagina, solo con la barra aperta a mano: in proporzione alla corsa, anche sotto la barra di stato.
    Box(
      Modifier.fillMaxSize()
        .drawBehind {
          val amount = motion.overlay.value
          if (amount <= 0f) return@drawBehind
          val above = statusTop.toPx()
          drawRect(veil.copy(alpha = veil.alpha * amount), topLeft = Offset(0f, -above), size = Size(size.width, size.height + above))
        }
        .then(if (overlay) Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } } else Modifier),
    )
    val shape = FluidNavigationSidebarGlassShape
    val ink = rememberGlassInk(large = true)
    val title = sidebar.title ?: labels.sidebar
    // Aperta a mano, il fuoco entra nella barra (un bersaglio invisibile, come nel pannello ☰ e nei modali): il primo Tab
    // da tastiera è già dentro, ed Esc la trova.
    val focusTarget = remember { FocusRequester() }
    LaunchedEffect(overlay) {
      if (overlay) runCatching { focusTarget.requestFocus() }
    }
    Box(
      Modifier
        // R7-C3 (review R7, W2 difetto 2): anche i tasti di sistema sul fianco d'inizio. La pagina comincia dopo di loro
        // (lo `start` di FluidAdaptiveNavigation); fino alla R7 il ☰ e il vetro finivano sotto i tasti.
        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start))
        .padding(FluidNavigationSidebarDefaults.Margin)
        .fillMaxHeight()
        // La larghezza del vetro, letta in layout: un fotogramma di movimento non ricompone niente.
        .layout { measurable, constraints ->
          val width = fluidSidebarWidth(motion.reveal()).roundToPx().coerceAtMost(constraints.maxWidth)
          val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
          layout(width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        .testTag(FluidNavigationSidebarTags.Panel)
        .semantics {
          isTraversalGroup = true
          if (overlay) {
            paneTitle = title
            dismiss(label = labels.closeSidebar) {
              onDismiss()
              true
            }
          }
        }
        .then(
          if (overlay) {
            Modifier.onPreviewKeyEvent { event ->
              if (event.key == Key.Escape && event.type == KeyEventType.KeyUp) {
                onDismiss()
                true
              } else {
                false
              }
            }
          } else {
            Modifier
          },
        )
        // F8.48 (M-56): sotto un modale o un menu aperto la barra sparisce per TalkBack, come il rail.
        .fluidGlassModalObscuredQuietly()
        .glassSurfaceInked(ink = ink, state = backdrop, tint = GlassDefaults.floatingTint(), shape = shape, role = GlassRole.Floating)
        // Il ritaglio sulla GPU: taglia anche i tocchi, così una riga misurata larga non si tocca fuori dal vetro.
        .fluidClip(shape)
        // F8.87b: il vetro trattiene i suoi tocchi. Sul vetro vuoto (accanto al ☰, fra «Scrivi» e le zone, sotto il bordo)
        // il tocco non trovava nessuno e arrivava al velo sotto, che richiudeva la barra aperta a mano. Le righe e lo
        // scorrimento li ricevono come prima: qui non si consuma niente.
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
        // ENG-NEW-04 (Pampa Mail, R36): la luce del contenuto entra con la misura del vetro, e aperta a mano sopra la pagina
        // la barra ha un fondo suo (vedi [navigationSidebarLight]).
        .navigationSidebarLight(ink, motion, GlassDefaults.isDarkSurface()),
    ) {
      Box(Modifier.size(1.dp).focusRequester(focusTarget).focusable())
      GlassInkContent(ink, adaptiveTabsInk()) {
        SidebarBody(
          motion, items, selectedRoute, sidebar, primaryAction, expanded, onToggle, onSelectZone, onSelectSection, onPrimary,
        )
      }
    }
  }
}

/**
 * ENG-NEW-04 (Pampa Mail, R36) · Quello che la barra laterale stende sul suo vetro, sotto le righe:
 *
 * - **la luce del contenuto** (F8.104, [sidebarContentLightColor]), che **entra con la misura** del vetro
 *   ([fluidSidebarContentLightAlpha]): fino alla R36 compariva al 12% nel fotogramma della prima lettura della sonda,
 *   mentre il corpo del vetro ci arrivava in ~300 ms (`measureShare`): un salto di opacità del pannello all'apertura;
 * - **aperta a mano sopra la pagina, un fondo** del lato del vetro, in proporzione alla corsa ([fluidSidebarOverlayFloorAlpha]):
 *   il vetro flottante, sottile come quello accanto alla pagina, lasciava leggere sotto le voci gli avatar della lista, e
 *   la sua lettura adattiva cambiava mentre la lista sotto passava. Accanto alla pagina (la corsa sopra a zero) non c'è.
 *
 * In disegno, senza ricomporre niente; dentro la forma del vetro.
 */
private fun Modifier.navigationSidebarLight(ink: GlassInk, motion: AdaptiveSidebarMotion, darkTheme: Boolean): Modifier =
  drawWithCache {
    val sample = GlassAdaptiveMaterial()
    val radius = CornerRadius(FluidRadius.Group.toPx())
    onDrawBehind {
      val measured = ink.state?.fill(sample)?.measured == true
      val side = if (measured && sample.darkness.isFinite()) sample.darkness else if (darkTheme) 1f else 0f
      val floor = fluidSidebarOverlayFloorAlpha(motion.overlay.value)
      if (floor > 0f) {
        drawRoundRect(lerp(SidebarFloorLight, SidebarFloorDark, side.coerceIn(0f, 1f)).copy(alpha = floor), cornerRadius = radius)
      }
      val light = fluidSidebarContentLightAlpha(measured, sample.measureShare, motion.reveal(), motion.overlay.value)
      if (light > 0f) {
        drawRoundRect(sidebarContentLightColor(sample.color, sample.darkness).copy(alpha = light), cornerRadius = radius)
      }
    }
  }

/** ENG-NEW-04 · La luce del contenuto sul vetro della barra laterale, al più (F8.104). */
internal const val SidebarContentLightAlpha: Float = 0.12f

/**
 * ENG-NEW-04 · Quanto si vede la luce del contenuto: [SidebarContentLightAlpha] per quanto la barra è aperta ([reveal]),
 * niente senza misura. **Sul pannello aperto a mano sopra la pagina** ([overlay] > 0) anche per la quota della misura del
 * vetro ([measureShare], che sale in ~300 ms dopo una prima lettura arrivata tardi): lì la luce entrava di colpo. Sulla
 * barra accanto alla pagina ([overlay] 0) è quella della R35, al bit. Pura.
 */
internal fun fluidSidebarContentLightAlpha(measured: Boolean, measureShare: Float, reveal: Float, overlay: Float): Float =
  if (!measured) 0f
  else SidebarContentLightAlpha * reveal.coerceIn(0f, 1f) * (if (overlay > 0f) measureShare.coerceIn(0f, 1f) else 1f)

/** ENG-NEW-04 · Il fondo della barra aperta a mano sopra la pagina, a corsa piena. */
internal const val SidebarOverlayFloorAlpha: Float = 0.55f

/**
 * ENG-NEW-04 · Quanto fondo ha la barra aperta a mano sopra la pagina per la corsa [overlay] (0 accanto alla pagina, 1
 * aperta sopra): [SidebarOverlayFloorAlpha] in proporzione, continuo, mai un salto. Pura.
 */
internal fun fluidSidebarOverlayFloorAlpha(overlay: Float): Float =
  SidebarOverlayFloorAlpha * overlay.coerceIn(0f, 1f)

/** ENG-NEW-04 · Il fondo della barra aperta sopra la pagina, sul lato chiaro e sul lato scuro del vetro. */
private val SidebarFloorLight = Color(0xFFF2F2F7)
private val SidebarFloorDark = Color(0xFF1C1C1E)

/**
 * La forma del vetro della barra laterale. F8.93 (M-104): la stessa forma taglia la barra dell'host quando la barra laterale
 * è aperta a mano sopra la pagina (`fluidPageBarBesideNavigation`).
 */
internal val FluidNavigationSidebarGlassShape: Shape = ContinuousCornerShape(FluidRadius.Group)

/** I tag di test della barra laterale. */
internal object FluidNavigationSidebarTags {
  const val Panel = "fluid-sidebar"
  const val Toggle = "fluid-sidebar-toggle"
  const val Sections = "fluid-sidebar-sections"

  fun section(key: String) = "fluid-sidebar-section-$key"
}

@Composable
private fun SidebarBody(
  motion: AdaptiveSidebarMotion,
  items: List<FluidTabItem>,
  selectedRoute: String?,
  sidebar: FluidNavigationSidebar,
  primaryAction: FluidNavigationPrimaryAction?,
  expanded: Boolean,
  onToggle: () -> Unit,
  onSelectZone: (FluidTabItem) -> Unit,
  onSelectSection: (FluidSidebarItem) -> Unit,
  onPrimary: () -> Unit,
) {
  val reveal = remember(motion) { { motion.reveal() } }
  // Le sezioni si compongono solo quando la barra è (o sta diventando) aperta: ripiegata ferma non costano niente e
  // TalkBack non le trova. Derivato: si ricompone al passaggio dello zero, non a ogni fotogramma.
  val opened by remember(motion) { derivedStateOf { motion.reveal() > 0f } }
  // F8.109 (M-114 di Pampa Mail): la barretta che dice «sotto c'e' altro» ([sidebarScrollCue]).
  val scroll = rememberScrollState()
  val cue = remember { Animatable(0f) }
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // M-148 (Pampa Mail, R37): il lampo d'apertura solo quando la barra l'ha aperta la persona (il ☰); riaperta dall'app
  // (una mail chiusa accanto alla lista: `collapsed` torna falso) o dalla finestra no, e lo scorrimento che l'engine fa da
  // sé (la sezione scelta portata in vista) non conta. Fino alla R37, chiudendo una mail sul Tab S9 la barretta compariva
  // per ~1,3 s senza che nessuno scorresse.
  val cueRun = remember { SidebarCueRun() }
  // Revisione della R37 · M-148: una richiesta del ☰ che non ha portato a un'apertura (la barra di nuovo ripiegata, o mai
  // aperta) si spegne: il lampo resta della persona, non della prossima apertura dell'app.
  SideEffect { if (!expanded) cueRun.handOpen = false }
  LaunchedEffect(opened, reducedMotion) {
    if (!opened) {
      cue.snapTo(0f)
      return@LaunchedEffect
    }
    val flash = cueRun.takeHandOpen()
    sidebarScrollCueRun(
      cue, reducedMotion, overflows = { scroll.maxValue > 0 },
      moving = { scroll.isScrollInProgress && !cueRun.selfScrolling }, flash = flash,
    )
  }
  val cueInk = LocalContentColor.current
  Layout(
    modifier = Modifier.fillMaxSize(),
    content = {
      Column(Modifier.fillMaxHeight().padding(vertical = 8.dp)) {
        SidebarToggle(expanded) {
          // Revisione della R37 · M-148: il ☰ chiede il lampo solo per un'apertura che parte da chiusa. Toccato mentre la
          // barra si sta ancora ripiegando (`opened` vero), la riapre senza che l'effetto della barretta riparta: la
          // richiesta restava accesa e il lampo scattava alla prossima apertura fatta dall'app (una mail chiusa).
          if (!expanded && !opened) cueRun.handOpen = true
          onToggle()
        }
        if (primaryAction != null) {
          Spacer(Modifier.height(4.dp))
          SidebarPrimary(primaryAction, reveal, onPrimary)
        }
        Spacer(Modifier.height(12.dp))
        Column(
          Modifier.weight(1f).fillMaxWidth()
            .sidebarScrollCue(scroll, cueInk) { cue.value * fluidSidebarInk(motion.reveal()) }
            .fluidListEdges(
              abovePx = { if (scroll.maxValue == Int.MAX_VALUE) 0f else scroll.value.toFloat() },
              belowPx = {
                val max = scroll.maxValue
                if (max == Int.MAX_VALUE) 0f else (max - scroll.value).toFloat()
              },
            )
            .verticalScroll(scroll),
        ) {
          Column(Modifier.fillMaxWidth().selectableGroup()) {
            items.forEach { item ->
              androidx.compose.runtime.key(item.route) {
                SidebarZoneRow(item, item.route == selectedRoute, reveal) { onSelectZone(item) }
              }
            }
          }
          if (sidebar.groups.isNotEmpty() && (opened || expanded)) {
            CompositionLocalProvider(LocalSidebarCueRun provides cueRun) { SidebarSections(sidebar, reveal, onSelectSection) }
          }
        }
      }
    },
  ) { measurables, constraints ->
    // Sempre alla larghezza della barra aperta: le righe non cambiano misura mentre il vetro si allarga o si stringe.
    val width = FluidNavigationSidebarDefaults.ExpandedWidth.roundToPx()
    val placeables = measurables.map {
      it.measure(Constraints(minWidth = width, maxWidth = width, minHeight = constraints.minHeight, maxHeight = constraints.maxHeight))
    }
    layout(constraints.maxWidth, constraints.maxHeight) { placeables.forEach { it.placeRelative(0, 0) } }
  }
}

/**
 * F8.109 (M-114 di Pampa Mail) · Il segno che la barra laterale scorre. Sul telefono in orizzontale, o col testo grande,
 * le zone e le sezioni non ci stanno e la barra scorre; prima nessun segno lo diceva, e la casella scelta restava tagliata
 * sul bordo in basso. Come le liste di iOS: una barretta sottile sul bordo di fine, lunga quanto la parte che si vede, che
 * **compare quando la barra si apre** (il `flashScrollIndicators` di UIKit) e **mentre si scorre**, e se ne va da sola
 * un secondo dopo ([SidebarScrollCueHoldMillis]). Se tutto ci sta, niente barretta.
 *
 * Disegnata nella cornice che scorre, sopra il contenuto, nell'inchiostro del vetro a un terzo
 * ([SidebarScrollCueAlpha]): non sposta niente e non prende tocchi. [alpha] e' la sua presenza (la barretta per quanto la
 * barra e' aperta).
 */
private fun Modifier.sidebarScrollCue(scroll: ScrollState, ink: Color, alpha: () -> Float): Modifier = drawWithContent {
  drawContent()
  val shown = alpha()
  if (shown <= 0.01f) return@drawWithContent
  val thumb = sidebarScrollCueThumb(
    viewport = size.height,
    maxScroll = scroll.maxValue,
    scroll = scroll.value,
    inset = SidebarScrollCueInset.toPx(),
    minLength = SidebarScrollCueMinLength.toPx(),
  ) ?: return@drawWithContent
  val width = SidebarScrollCueWidth.toPx()
  val end = SidebarScrollCueEnd.toPx()
  val x = if (layoutDirection == LayoutDirection.Ltr) size.width - end - width else end
  drawRoundRect(
    color = ink.copy(alpha = ink.alpha * SidebarScrollCueAlpha * shown.coerceIn(0f, 1f)),
    topLeft = Offset(x, thumb.first),
    size = Size(width, thumb.second),
    cornerRadius = CornerRadius(width / 2f),
  )
}

/**
 * Dove sta la barretta: l'inizio e la lunghezza, in pixel della cornice; nulla se il contenuto ci sta. Lunga quanto la
 * parte che si vede sul totale, mai meno di [minLength], e scende con lo scorrimento.
 */
internal fun sidebarScrollCueThumb(viewport: Float, maxScroll: Int, scroll: Int, inset: Float, minLength: Float): Pair<Float, Float>? {
  if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return null
  val track = viewport - inset * 2f
  if (track <= 0f) return null
  val length = (track * viewport / (viewport + maxScroll)).coerceIn(minOf(minLength, track), track)
  val top = inset + (track - length) * (scroll.coerceIn(0, maxScroll).toFloat() / maxScroll)
  return top to length
}

/**
 * M-148 · Chi ha aperto la barra e chi la fa scorrere, per la barretta ([sidebarScrollCueRun]): [handOpen] lo scrive il ☰
 * quando apre (e lo consuma l'apertura, [takeHandOpen]); [selfScrolling] è vero mentre l'engine porta in vista la sezione
 * scelta. Non è stato: lo leggono l'effetto della barretta e lo scorrimento, mai la composizione.
 */
internal class SidebarCueRun {
  var handOpen: Boolean = false

  /** Gli scorrimenti dell'engine in corso (la sezione scelta portata in vista). */
  private var selfScrolls = 0
  val selfScrolling: Boolean get() = selfScrolls > 0

  /** Vero se l'apertura di adesso l'ha chiesta il ☰; la richiesta vale per un'apertura sola. */
  fun takeHandOpen(): Boolean = handOpen.also { handOpen = false }

  /** [block] scorre la barra per conto dell'engine: la barretta non lo conta come uno scorrimento. */
  suspend fun self(block: suspend () -> Unit) {
    selfScrolls++
    try {
      block()
    } finally {
      selfScrolls--
    }
  }
}

/** M-148 · Il [SidebarCueRun] della barra, per le sezioni che portano in vista la scelta; null fuori dalla barra. */
private val LocalSidebarCueRun = compositionLocalOf<SidebarCueRun?> { null }

/**
 * Quando si vede la barretta: con [flash] appena la barra si apre e c'e' da scorrere (il lampo d'apertura, solo quando
 * l'ha aperta la persona: M-148), poi a ogni scorrimento; se ne va [SidebarScrollCueHoldMillis] dopo l'ultimo movimento.
 * Col movimento ridotto compare e se ne va senza dissolvenza.
 */
internal suspend fun sidebarScrollCueRun(
  cue: Animatable<Float, AnimationVector1D>,
  reducedMotion: Boolean,
  overflows: () -> Boolean,
  moving: () -> Boolean,
  flash: Boolean = true,
) {
  snapshotFlow { overflows() }.first { it }
  suspend fun show() = if (reducedMotion) cue.snapTo(1f) else cue.animateTo(1f, FluidMotion.fadeIn(SidebarScrollCueFadeInMillis))
  suspend fun hide() = if (reducedMotion) cue.snapTo(0f) else cue.animateTo(0f, FluidMotion.fadeOut(SidebarScrollCueFadeOutMillis))
  if (flash) show()
  snapshotFlow { moving() }.collectLatest { now ->
    if (now) {
      show()
    } else if (cue.targetValue > 0f || cue.value > 0f) {
      delay(SidebarScrollCueHoldMillis)
      hide()
    }
  }
}

/** Quanto resta la barretta dopo l'apertura o dopo l'ultimo scorrimento: un secondo, come le liste di iOS. */
internal const val SidebarScrollCueHoldMillis = 1_000L
internal const val SidebarScrollCueFadeInMillis = 120
internal const val SidebarScrollCueFadeOutMillis = 300
/** L'inchiostro del vetro a un terzo: si vede sul chiaro e sullo scuro senza diventare una riga del contenuto. */
internal const val SidebarScrollCueAlpha = 0.35f
internal val SidebarScrollCueWidth = 3.dp
internal val SidebarScrollCueEnd = 3.dp
internal val SidebarScrollCueInset = 6.dp
internal val SidebarScrollCueMinLength = 24.dp

/**
 * Il tocco e TalkBack della riga valgono quanto la parte scoperta dal vetro: la riga è misurata larga (i nomi non vanno a
 * capo di nuovo durante la corsa), ma dice di essere larga [collapsed] più la parte che il vetro ha già scoperto. Va
 * **prima** dei modificatori del tocco e della semantica, che così vedono la misura stretta; il disegno della riga, che
 * viene dopo, resta largo (il vetro lo ritaglia).
 */
private fun Modifier.sidebarReach(reveal: () -> Float, collapsed: Dp): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val narrow = collapsed.roundToPx().coerceAtMost(placeable.width)
  val width = (narrow + (placeable.width - narrow) * reveal().coerceIn(0f, 1f)).roundToInt()
  layout(width, placeable.height) { placeable.placeRelative(0, 0) }
}

/** Il nome di una riga: una riga coi puntini, o col testo grande a capo a parola intera (F8.79). */
@Composable
private fun SidebarLabel(text: String, modifier: Modifier, selected: Boolean = false) {
  val wrap = fluidSidebarWrapLines(LocalDensity.current.fontScale)
  val color = LocalContentColor.current
  val weight = if (selected) FontWeight.SemiBold else FontWeight.Normal
  if (wrap > 1) {
    FluidWrappedLabel(text, MaterialTheme.typography.bodyLarge, color, modifier, fontWeight = weight, maxLines = wrap)
  } else {
    Text(text, modifier, color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = weight, maxLines = 1,
      overflow = TextOverflow.Ellipsis)
  }
}

/** Il ☰ in cima: dice lo stato della barra (aperta, ripiegata) e ha le azioni di TalkBack «espandi» e «comprimi». */
@Composable
private fun SidebarToggle(expanded: Boolean, onToggle: () -> Unit) {
  val labels = LocalFluidLabels.current
  Box(
    Modifier.padding(start = IconStart).size(IconBox)
      .testTag(FluidNavigationSidebarTags.Toggle)
      .semantics(mergeDescendants = true) {
        contentDescription = labels.sidebar
        stateDescription = if (expanded) labels.sidebarExpanded else labels.sidebarCollapsed
        role = Role.Button
        if (expanded) {
          collapse {
            onToggle()
            true
          }
        } else {
          expand {
            onToggle()
            true
          }
        }
      }
      .fluidPressable(onClick = onToggle, role = Role.Button, focusShape = CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    FluidIcon(FluidIcons.Menu, null)
  }
}

/**
 * L'azione primaria: un tondo ripiegata, una capsula col nome aperta (il tasto «Scrivi» di Gmail sul tablet). Tinta, non
 * di vetro: sta già sul vetro della barra.
 */
@Composable
private fun SidebarPrimary(action: FluidNavigationPrimaryAction, reveal: () -> Float, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  Box(Modifier.padding(start = IconStart)) {
    Row(
      Modifier
        .fluidPressable(onClick = onClick, role = Role.Button, focusShape = FluidCapsuleShape)
        .semantics(mergeDescendants = true) { contentDescription = action.label }
        .fluidClip(FluidCapsuleShape)
        .background(scheme.primaryContainer)
        .sidebarReach(reveal, IconBox)
        .heightIn(min = IconBox)
        .padding(end = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(Modifier.size(IconBox), contentAlignment = Alignment.Center) {
        FluidIcon(action.icon, null, tint = scheme.onPrimaryContainer)
      }
      Text(
        action.label,
        Modifier.graphicsLayer { alpha = fluidSidebarInk(reveal()) },
        color = scheme.onPrimaryContainer,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
      )
    }
  }
}

/**
 * Il velo della riga: una pastiglia attorno all'icona a barra ripiegata (come l'indicatore del rail di Material), tutta la
 * riga a barra aperta. La scelta è l'inchiostro all'8,5%, come le voci della barra laterale in alto; il dito, il puntatore e
 * il fuoco da tastiera ci aggiungono il loro.
 */
private fun Modifier.sidebarWash(
  reveal: () -> Float, ink: Color, chosen: () -> Float, pressed: Boolean, hovered: Boolean, focused: Boolean, focus: Color,
): Modifier = drawBehind {
  val alpha = .085f * chosen().coerceIn(0f, 1f) + (if (pressed) .06f else if (hovered) .04f else 0f)
  if (alpha <= 0.001f && !focused) return@drawBehind
  val t = reveal().coerceIn(0f, 1f)
  val center = IconCenter.toPx()
  val half = 28.dp.toPx()
  val inset = 4.dp.toPx()
  val start = center - half + (8.dp.toPx() - (center - half)) * t
  val end = center + half + (size.width - 8.dp.toPx() - (center + half)) * t
  val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - end
  val right = if (layoutDirection == LayoutDirection.Ltr) end else size.width - start
  val height = size.height - 2 * inset
  val radius = CornerRadius(minOf(height / 2, 20.dp.toPx()))
  if (alpha > 0f) {
    drawRoundRect(ink.copy(alpha = alpha), topLeft = Offset(left, inset), size = Size(right - left, height), cornerRadius = radius)
  }
  if (focused) {
    val stroke = 2.dp.toPx()
    drawRoundRect(
      focus, topLeft = Offset(left + stroke / 2, inset + stroke / 2), size = Size(right - left - stroke, height - stroke),
      cornerRadius = radius, style = Stroke(stroke),
    )
  }
}

/** Una zona: una scheda per TalkBack (ruolo e scelta, come nel rail), con il suo segno sull'icona. */
@Composable
private fun SidebarZoneRow(item: FluidTabItem, selected: Boolean, reveal: () -> Float, onClick: () -> Unit) {
  val labels = LocalFluidLabels.current
  val ink = LocalContentColor.current
  val focus = MaterialTheme.colorScheme.primary
  val haptics = LocalFluidHaptics.current
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val chosenAlpha = animateFloatAsState(
    targetValue = if (selected) 1f else 0f,
    animationSpec = if (reduced) snap() else FluidMotion.color(),
    label = "fluidNavigationSidebarZone",
  )
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val hovered by interaction.collectIsHoveredAsState()
  val focused by interaction.collectIsFocusedAsState()
  val phrase = fluidTabBadgePhrase(item.badge, labels)
  Row(
    Modifier
      .testTag("top_level_${item.route}")
      .selectable(selected, interactionSource = interaction, indication = null, role = Role.Tab) {
        haptics.play(FluidHapticEvent.Tap)
        onClick()
      }
      .then(if (phrase == null) Modifier else Modifier.semantics { stateDescription = phrase })
      .sidebarReach(reveal, FluidNavigationSidebarDefaults.CollapsedWidth)
      .fillMaxWidth()
      .sidebarWash(reveal, ink, { if (reduced) (if (selected) 1f else 0f) else chosenAlpha.value }, pressed, hovered, focused, focus)
      .heightIn(min = FluidNavigationSidebarDefaults.RowHeight)
      .padding(start = IconStart, end = RowEnd),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(IconBox), contentAlignment = Alignment.Center) {
      val glyph: @Composable () -> Unit = { FluidIcon(item.barIcon, null, size = FluidMetrics.BarIconSize) }
      if (item.badge != null) FluidTabBadgeAnchor(item.badge, glyph) else glyph()
    }
    SidebarLabel(
      item.label,
      Modifier.weight(1f).padding(start = 4.dp, top = 6.dp, bottom = 6.dp).graphicsLayer { alpha = fluidSidebarInk(reveal()) },
      selected,
    )
  }
}

/**
 * Le sezioni sotto le zone: un elenco per TalkBack (quante sono, e la posizione di ognuna), con le intestazioni come
 * titoli. Compaiono col nome delle zone.
 */
@Composable
private fun SidebarSections(sidebar: FluidNavigationSidebar, reveal: () -> Float, onSelect: (FluidSidebarItem) -> Unit) {
  val total = sidebar.groups.sumOf { it.items.size }
  Column(
    Modifier.fillMaxWidth()
      .testTag(FluidNavigationSidebarTags.Sections)
      .graphicsLayer { alpha = fluidSidebarInk(reveal()) }
      .semantics { collectionInfo = CollectionInfo(rowCount = total, columnCount = 1) },
  ) {
    FluidHairline(Modifier.padding(start = 20.dp, end = RowEnd, top = 8.dp, bottom = 4.dp))
    var index = 0
    sidebar.groups.forEach { group ->
      if (group.title != null) SidebarGroupTitle(group)
      group.items.forEach { item ->
        val row = index++
        androidx.compose.runtime.key(item.key) {
          SidebarSectionRow(item, item.key == sidebar.selectedKey, row) { onSelect(item) }
        }
      }
    }
  }
}

@Composable
private fun SidebarGroupTitle(group: FluidSidebarGroup) {
  val title = group.title ?: return
  val text = if (group.uppercase) title.uppercase() else title
  val wrap = fluidSidebarWrapLines(LocalDensity.current.fontScale)
  Row(
    // Un titolo per TalkBack, col suo testo dentro (unito): si legge «Lavoro, titolo».
    Modifier.fillMaxWidth().padding(start = 20.dp, end = RowEnd, top = 16.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    val color = group.color
    if (color != null) Box(Modifier.size(10.dp).background(color, CircleShape))
    val style = MaterialTheme.typography.labelSmall
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    if (wrap > 1) {
      FluidWrappedLabel(text, style, ink, Modifier.weight(1f), maxLines = Int.MAX_VALUE)
    } else {
      Text(text, Modifier.weight(1f), color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/**
 * R7-C3 · F8.104 (M-108 di Pampa Mail) · Il nome della sezione scelta: dalla R7-C3 alla F8.104 l'accento portato a 4,5:1
 * sul velo sopra la pellicola della barra e il grigio dei riquadri di una pagina scura (Iris `#A7A9EB`); ma il vetro
 * della barra si adatta a quello che ha sotto, e sopra una pagina bianca, col corpo al soffitto, quel nome faceva 2,4:1.
 * Ora e' l'inchiostro delle altre righe letto sulla riga peggiore del vetro ([sidebarRowSelectedInk]), la stessa regola
 * di [FluidSidebarRow] nel pannello del telefono; l'accento resta sulla piastrella e sul velo.
 */
/** Una sezione: un elemento dell'elenco per TalkBack, scelto o no, con la piastrella del suo colore. */
@Composable
private fun SidebarSectionRow(item: FluidSidebarItem, selected: Boolean, row: Int, onClick: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val accent = item.tint ?: scheme.primary
  val wrap = fluidSidebarWrapLines(LocalDensity.current.fontScale)
  val shape = ContinuousCornerShape(FluidRadius.Control)
  // F8.104 (M-108): il nome scelto nell'inchiostro delle altre righe, letto sulla riga peggiore del vetro del suo lato
  // ([sidebarRowSelectedInk]). Dentro il contenuto della barra `isDarkSurface` dice il lato del vetro.
  val dark = GlassDefaults.isDarkSurface()
  val ink = LocalContentColor.current
  val selectedInk = remember(ink, scheme.primary, dark) { sidebarRowSelectedInk(ink, scheme.primary, dark) }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val washAlpha = animateFloatAsState(
    targetValue = if (selected) SidebarSelectedWash else 0f,
    animationSpec = if (reduced) snap() else FluidMotion.color(),
    label = "fluidNavigationSidebarSectionWash",
  )
  val animatedInk by animateColorAsState(
    targetValue = if (selected) selectedInk else ink,
    animationSpec = if (reduced) snap() else FluidMotion.color(),
    label = "fluidNavigationSidebarSectionInk",
  )
  val labelInk = if (reduced) (if (selected) selectedInk else ink) else animatedInk
  // F8.109 (M-114 di Pampa Mail): la sezione scelta si porta in vista quando la barra si apre (le sezioni nascono con
  // lei) e quando la scelta cambia. Sul telefono in orizzontale, col testo grande, la casella scelta stava sotto il bordo
  // e «TUTTE LE CASELLE» tagliata a meta'. Dopo un fotogramma: prima la riga non e' ancora posata, e la richiesta non sa
  // dove portarla. Una riga gia' in vista non sposta niente.
  val bring = remember { BringIntoViewRequester() }
  val cueRun = LocalSidebarCueRun.current
  LaunchedEffect(selected) {
    if (!selected) return@LaunchedEffect
    withFrameNanos { }
    // M-148: lo scorrimento è dell'engine, non della persona: la barretta non compare.
    if (cueRun != null) cueRun.self { bring.bringIntoView() } else bring.bringIntoView()
  }
  Row(
    Modifier
      .bringIntoViewRequester(bring)
      .testTag(FluidNavigationSidebarTags.section(item.key))
      .padding(horizontal = 8.dp)
      .fillMaxWidth()
      .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        onDrawBehind {
          val a = if (reduced) (if (selected) SidebarSelectedWash else 0f) else washAlpha.value
          if (a > 0.001f) drawOutline(outline, color = scheme.primary.copy(alpha = a))
        }
      }
      // Il dito, il puntatore (mezzo velo) e il fuoco da tastiera come le righe delle liste; un Tap al tocco.
      .fluidRowPressable(onClick = onClick, shape = shape)
      .semantics {
        this.selected = selected
        collectionItemInfo = CollectionItemInfo(row, 1, 0, 1)
      }
      .heightIn(min = FluidNavigationSidebarDefaults.RowHeight)
      .padding(start = IconStart - 8.dp + FluidSidebarDefaults.IndentPerLevel * item.level.coerceIn(0, FluidSidebarDefaults.MaxIndentLevels), end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(IconBox), contentAlignment = Alignment.Center) {
      Box(Modifier.size(26.dp).fluidClip(ContinuousCornerShape(8.dp)).background(accent.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
        FluidIcon(item.icon, null, tint = accent, size = 16.dp)
      }
    }
    CompositionLocalProvider(LocalContentColor provides labelInk) {
      SidebarLabel(item.label, Modifier.weight(1f).padding(start = 4.dp, top = 6.dp, bottom = 6.dp), selected)
    }
    val detail = item.detail
    if (detail != null) {
      Text(
        detail,
        Modifier.padding(start = 8.dp),
        color = scheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
        maxLines = if (wrap > 1) 2 else 1,
        overflow = if (wrap > 1) TextOverflow.Ellipsis else TextOverflow.Clip,
      )
    }
  }
}
