package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.pow
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidDarkCeiling

/**
 * Il velo raccoglie il colore medio già letto da F2 per l'ombra dello stesso pannello.
 *
 * F8.104 (M-108 di Pampa Mail) · Sul lato scuro la luce non porta il corpo sopra il soffitto del vetro
 * ([sidebarContentLightColor]).
 */
internal fun Modifier.sidebarContentLight(host: () -> GlassAdaptiveState?, amount: () -> Float): Modifier =
  drawWithCache {
    val sample = GlassAdaptiveMaterial()
    val radius = CornerRadius(FluidRadius.Group.toPx())
    onDrawBehind {
      if (host()?.fill(sample)?.measured == true) {
        drawRoundRect(sidebarContentLightColor(sample.color, sample.darkness).copy(alpha = .12f * amount()), cornerRadius = radius)
      }
    }
  }

/**
 * F8.104 (M-108 di Pampa Mail) · Il colore della luce del contenuto ([sidebarContentLight]) sul vetro che ha il lato
 * [darkness] (0 chiaro, 1 scuro). Sul lato scuro la luce non supera la luma del soffitto del corpo scuro dei grandi
 * (`GlassLiquidDarkCeiling`, 0,40): il colore medio dello sfondo, se è più chiaro, si scurisce fino a lì, con la sua
 * tinta. Fino alla F8.104 era il colore medio tal quale: sopra una pagina bianca la barra laterale del tablet in scuro
 * prendeva il 12% di bianco sopra un corpo già al soffitto (da `#66666A` a `#78787C`), e il testo chiaro del tema
 * (`#F2F2F5`) scendeva da 5,1 a 3,9:1, sotto i 4,5:1 che il soffitto promette. Sopra uno sfondo scuro, e sul lato
 * chiaro, non cambia niente. Pura.
 */
internal fun sidebarContentLightColor(color: Color, darkness: Float): Color {
  val side = if (darkness.isFinite()) darkness.coerceIn(0f, 1f) else 0f
  val luma = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
  val ceiling = GlassLiquidDarkCeiling
  if (side <= 0f || luma <= ceiling) return color
  val k = ceiling / luma
  val capped = Color(color.red * k, color.green * k, color.blue * k, color.alpha)
  return androidx.compose.ui.graphics.lerp(color, capped, side)
}

/** Il velo dell'accento sotto la riga scelta delle barre laterali ([FluidSidebarRow], `FluidNavigationSidebar`). */
internal const val SidebarSelectedWash: Float = 0.14f

/**
 * F8.104 (M-108 di Pampa Mail) · Il corpo **peggiore** che il vetro di una barra laterale o di un pannello lascia sotto
 * una riga, sul suo lato ([onDarkSide]): il grigio su cui l'inchiostro del lato ([FluidGlassInkOnDark] `#F2F2F5`,
 * [FluidGlassInkOnLight] `#121214`) fa **esattamente** i 4,5:1 che il vetro promette. Sullo scuro circa `#6F6F6F`
 * (luma 0,44), sul chiaro circa `#7C7C7C` (luma 0,49).
 *
 * È la promessa del materiale, non un conto sul velo: il soffitto del corpo scuro dei grandi sopra un contenuto chiaro
 * (`GlassLiquidDarkCeiling`, luma 0,40) è stato scelto perché il testo chiaro stia ad almeno 4,5:1 sul corpo **reso**,
 * con l'ombreggiatura e la saturazione, e il pavimento del velo chiaro (luma 0,55) fa lo stesso per il testo scuro. Sul
 * corpo reso il vetro scuro sta più chiaro del soffitto: in Robolectric, sopra una pagina bianca, il pannello ☰ in
 * scuro sta a circa `#6E6E71`, dove l'inchiostro del tema fa 4,6:1. Pura.
 */
internal fun sidebarWorstRowBody(onDarkSide: Boolean): Color {
  val ink = if (onDarkSide) FluidGlassInkOnDark else FluidGlassInkOnLight
  val promise = PuckLabelMinContrast
  val linear = if (onDarkSide) (ink.luminance() + 0.05f) / promise - 0.05f else promise * (ink.luminance() + 0.05f) - 0.05f
  val l = linear.coerceIn(0f, 1f)
  val c = if (l <= 0.0031308f) l * 12.92f else 1.055f * l.pow(1f / 2.4f) - 0.055f
  return Color(c, c, c)
}

/**
 * F8.104 (M-108 di Pampa Mail) · L'inchiostro del **nome della riga scelta** di una barra laterale di vetro
 * ([FluidSidebarRow] nel pannello ☰ e nella colonna, le sezioni di `FluidNavigationSidebar`): l'inchiostro delle altre
 * righe ([ink]), non l'accento, portato verso il bianco sullo scuro o il nero sul chiaro del minimo che serve per
 * 4,5:1 sulla riga peggiore: il velo dell'accento ([accent] al 14%) sopra [sidebarWorstRowBody]. L'accento resta
 * sulla piastrella dell'icona e sul velo; il nome si distingue dal peso (SemiBold) e dal velo.
 *
 * **Perché non l'accento.** Il vetro si adatta a quello che ha sotto, e quello che promette (il soffitto sullo scuro,
 * il pavimento sul chiaro) lo promette per l'inchiostro del tema. Un testo nell'accento sopra lo stesso vetro scuro e
 * una pagina bianca fa 1,4–2,5:1 coi quattro accenti di serie; portato a 4,5:1 diventerebbe un bianco appena tinto.
 * Fino alla F8.104 il pannello del telefono scriveva il nome nell'accento pieno (Iris in scuro sopra un avatar chiaro:
 * 2,6:1, misurato dai critici di Pampa Mail), e la barra laterale del tablet nell'accento portato a 4,5:1 sul grigio
 * dei riquadri di una pagina scura (R7-C3, Iris `#A7A9EB`): sopra il bianco 2,4:1. Come le zone della stessa barra, che
 * scrivono già la scelta con l'inchiostro su un velo; e come Apple, per cui il testo sul vetro è un'etichetta che si
 * adatta allo sfondo e il colore sta sui simboli (WWDC25, «Meet Liquid Glass» e «Build a UIKit app with the new
 * design»).
 *
 * Il velo dell'accento schiarisce la riga sullo scuro (e la scurisce sul chiaro con gli accenti scuri): l'inchiostro
 * scelto va quindi un poco oltre quello del tema. Sullo scuro il Blu `#F4F4F6`, Iris `#FBFBFC`, il Verde e l'Arancio il
 * bianco pieno (sul corpo peggiore il bianco ci fa 4,45 e 4,47:1, il massimo possibile); sul chiaro il Blu `#0D0D0F`,
 * Iris `#060606`, il Verde e l'Arancio l'inchiostro del tema. Pura.
 */
internal fun sidebarRowSelectedInk(ink: Color, accent: Color, onDarkSide: Boolean): Color {
  val row = accent.copy(alpha = SidebarSelectedWash).compositeOver(sidebarWorstRowBody(onDarkSide))
  return accentTextInk(ink, row, onDarkSide)
}

object FluidSidebarDefaults {
  /** L'aria fra la barra e i bordi della finestra: galleggia, non e' incollata. */
  val Margin: Dp = 12.dp
  val RowHeight: Dp = 44.dp

  /**
   * L'altezza di una riga che deve essere un bersaglio da 48 dp (QLT-21): si passa come `minHeight` a
   * [FluidSidebarRow]. [RowHeight] resta 44 dp, perche' cambiarla sposterebbe tutte le barre che esistono.
   */
  val ComfortableRowHeight: Dp = 48.dp

  /** Il rientro di un livello di annidamento: 16 dp, quanto lo spazio fra la piastrella e il testo piu' un poco. */
  val IndentPerLevel: Dp = 16.dp

  /**
   * Fin dove cresce il rientro: oltre il sesto livello le righe non si spostano piu'. Una barra larga
   * 360 dp con una cartella a dieci livelli di profondita' non deve lasciare al nome tre lettere.
   */
  const val MaxIndentLevels: Int = 6
}

/**
 * La barra laterale di una pagina larga: le sezioni dell'app e le sue cose di primo livello, in
 * una colonna di vetro.
 *
 * E' chrome — sta di fianco alla pagina, non dentro — quindi e' di vetro come il rail e la
 * pillola, mentre le liste della pagina non lo sono piu'. Il contenuto e' una `LazyColumn`: una
 * barra con cento materie deve scorrere, e la testa e il piede restano fermi.
 */
@Composable
fun FluidSidebar(
  backdrop: GlassBackdropState,
  modifier: Modifier = Modifier,
  header: (@Composable ColumnScope.() -> Unit)? = null,
  footer: (@Composable ColumnScope.() -> Unit)? = null,
  content: LazyListScope.() -> Unit,
) {
  val shape = ContinuousCornerShape(FluidRadius.Group)
  // F2.3b: la barra laterale e' un pannello laterale, e i pannelli laterali di Apple si adattano senza girare (WWDC25):
  // scurisce in continuo come un grande anche se il suo vetro e' quello flottante. Il contenuto la segue.
  val sidebarInk = rememberGlassInk(large = true)
  Column(
    modifier = modifier
      .fillMaxHeight()
      .windowInsetsPadding(WindowInsets.systemBars)
      .padding(FluidSidebarDefaults.Margin)
      .glassSurfaceInked(
        ink = sidebarInk,
        state = backdrop,
        tint = GlassDefaults.floatingTint(),
        shape = shape,
        role = GlassRole.Floating,
      )
      // F7.37: il ritaglio sulla GPU; la sagoma continua la disegna il vetro qui sopra.
      .fluidClip(shape)
      .sidebarContentLight({ sidebarInk.state }) { 1f },
  ) {
    GlassInkContent(sidebarInk, LocalContentColor.current) {
      if (header != null) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
          content = header,
        )
      }
      val scroll = rememberLazyListState()
      // D1: le misure della prima e dell'ultima voce dall'ultima volta che erano disposte. Solo scritte nel disegno.
      val ends = remember { intArrayOf(-1, -1, -1) }
      LazyColumn(
        state = scroll,
        modifier = Modifier.weight(1f).fillMaxWidth().fluidListEdges(
          abovePx = { scroll.sidebarDistanceToStart(ends) },
          belowPx = { scroll.sidebarDistanceToEnd(ends) },
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
      )
      if (footer != null) {
        FluidHairline()
        Column(modifier = Modifier.fillMaxWidth().padding(8.dp), content = footer)
      }
    }
  }
}

/**
 * Lo scorrimento che resta verso l'inizio, in px, per la fascia della barra. Esatto anche quando la prima voce è
 * appena uscita di vista: [ends]`[0]` ne tiene la misura dall'ultimo layout in cui era disposta. Più lontano vale
 * infinito, cioè la fascia piena. Nessuna allocazione: si legge e si scrive l'array già creato.
 */
private fun LazyListState.sidebarDistanceToStart(ends: IntArray): Float {
  val info = layoutInfo
  val items = info.visibleItemsInfo
  if (items.isNotEmpty() && items[0].index == 0) ends[0] = items[0].size
  if (!canScrollBackward) return 0f
  val offset = firstVisibleItemScrollOffset.toFloat()
  return when {
    firstVisibleItemIndex == 0 -> offset
    // La posizione della voce 1 comincia dopo la voce 0 e la sua spaziatura, come nella misura della LazyColumn.
    firstVisibleItemIndex == 1 && ends[0] >= 0 -> ends[0] + info.mainAxisItemSpacing + offset
    else -> Float.POSITIVE_INFINITY
  }
}

/**
 * Lo scorrimento che resta verso la fine, come [bottomEdgeRemainingPx] di FluidScreen. Quando l'ultima voce non è
 * ancora disposta ma lo era già stata ([ends]`[1]` è il suo indice, [ends]`[2]` la sua misura), si aggiunge alla
 * penultima. Una voce mai disposta resta sconosciuta e vale infinito.
 */
private fun LazyListState.sidebarDistanceToEnd(ends: IntArray): Float {
  val info = layoutInfo
  val items = info.visibleItemsInfo
  if (items.isEmpty()) return 0f
  val last = items[items.size - 1]
  val total = info.totalItemsCount
  if (last.index == total - 1) {
    ends[1] = last.index
    ends[2] = last.size
  }
  if (!canScrollForward) return 0f
  val known = last.index == total - 2 && ends[1] == total - 1
  return bottomEdgeRemainingPx(
    lastIndex = if (known) total - 1 else last.index,
    totalItems = total,
    lastEnd = last.offset + last.size + if (known) info.mainAxisItemSpacing + ends[2] else 0,
    viewportEnd = info.viewportEndOffset,
    afterContentPadding = info.afterContentPadding,
  )
}

/**
 * Il titolo di un gruppo di righe nella barra laterale: «Materie», «Altro».
 *
 * @param leading un segno prima del titolo: l'avatar o il colore di un account, quando il gruppo e'
 *   «le cartelle di questo account». Non e' toccabile (e' un titolo): se serve un'intestazione che
 *   si apre, e' una [FluidSidebarRow].
 * @param detail una parola o un numero a destra: «12», l'indirizzo dell'account.
 * @param uppercase il titolo in maiuscolo (di serie, com'e' sempre stato). Va spento quando il titolo e'
 *   un nome proprio o un indirizzo, che le maiuscole deformano.
 */
@Composable
fun FluidSidebarSection(
  title: String,
  modifier: Modifier = Modifier,
  leading: (@Composable () -> Unit)? = null,
  detail: String? = null,
  uppercase: Boolean = true,
) {
  // F8.79 (M-94): col testo grande il titolo va a capo a parola intera, senza spezzarne nessuna.
  val largeText = LocalDensity.current.fontScale >= FluidSidebarLargeTextScale
  val titleText: @Composable (Modifier) -> Unit = { textModifier ->
    if (largeText) {
      FluidWrappedLabel(
        text = if (uppercase) title.uppercase() else title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = textModifier,
        maxLines = Int.MAX_VALUE,
      )
    } else {
      Text(
        text = if (uppercase) title.uppercase() else title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = textModifier,
      )
    }
  }
  if (leading == null && detail == null) {
    // Il percorso di sempre: un testo solo, senza una Row in mezzo.
    titleText(modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp))
    return
  }
  Row(
    modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    leading?.invoke()
    titleText(Modifier.weight(1f))
    if (detail != null) {
      Text(
        text = detail,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // F8.79 (M-94): col testo grande il dettaglio (l'indirizzo dell'account) va a capo invece di uscire dalla riga.
        maxLines = if (largeText) 2 else 1,
        overflow = if (largeText) TextOverflow.Ellipsis else TextOverflow.Clip,
      )
    }
  }
}

/**
 * Una riga della barra laterale: una sezione dell'app, o una materia con la sua piastrella.
 *
 * La selezione e' un velo dell'accento dietro la riga, non una pillola di vetro: dentro una barra
 * gia' di vetro un secondo vetro non si vede, e un velo si legge anche con la coda dell'occhio.
 *
 * Per le righe annidate, con un contenuto proprio o piu' alte c'e' l'overload con `level`, `leading`,
 * `trailing` e `minHeight` (3.1.0). Questa firma e' quella della 3.0 e resta identica: [contextActions]
 * e' l'ultimo parametro, quindi una lambda finale (`FluidSidebarRow(…) { listOf(…) }`) e' sempre il menu.
 */
@Composable
fun FluidSidebarRow(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  /** Il colore della piastrella dell'icona: quello della materia. Senza, l'accento. */
  tint: Color? = null,
  /** Un numero o una parola a destra: «12», «oggi». */
  detail: String? = null,
  badge: String? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
) {
  FluidSidebarRow(
    label = label,
    selected = selected,
    onClick = onClick,
    modifier = modifier,
    icon = icon,
    tint = tint,
    detail = detail,
    badge = badge,
    level = 0,
    leading = null,
    trailing = null,
    minHeight = FluidSidebarDefaults.RowHeight,
    contextActions = contextActions,
  )
}

/**
 * La riga della barra laterale con il **testo evidenziato** (R38 · P-57, PampAI): [label] porta i suoi stili (le parole
 * trovate di una ricerca, quelle cambiate), come il titolo di `FluidListRow(title: AnnotatedString, …)`. Gli stili si
 * aggiungono a quelli della riga (corsivo e peso della riga scelta, colore del lato del vetro): uno stile della sua
 * stessa proprietà (un colore, un peso) vince. TalkBack legge il testo intero, senza gli stili.
 *
 * Per il resto è la riga della 3.1.0 (annidata, con [leading], [trailing] e [minHeight]), e [contextActions] resta
 * **l'ultimo** parametro: la lambda finale è il menu. Senza stili, e con gli stessi argomenti, disegna la stessa riga
 * dell'altro [FluidSidebarRow] con `String`, pixel per pixel.
 */
@Composable
fun FluidSidebarRow(
  label: AnnotatedString,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  /** Il colore della piastrella dell'icona: quello della materia. Senza, l'accento. */
  tint: Color? = null,
  /** Un numero o una parola a destra: «12», «oggi». */
  detail: String? = null,
  badge: String? = null,
  /**
   * Il livello di annidamento: 0 e' la riga di sempre, ogni livello in piu' la sposta di
   * [FluidSidebarDefaults.IndentPerLevel] (fino a [FluidSidebarDefaults.MaxIndentLevels]). Per le
   * cartelle dentro le cartelle. Il velo della selezione resta largo quanto la riga: e' la riga ad
   * essere scelta, non il rientro. Fuori scala (negativo) vale 0.
   */
  level: Int = 0,
  /**
   * Il contenuto prima del testo, **al posto** della piastrella di [icon]: un avatar, un pallino
   * di colore, la freccia che apre un gruppo. Se c'e', [icon] e [tint] non si disegnano.
   */
  leading: (@Composable () -> Unit)? = null,
  /**
   * Un contenuto in coda (un `FluidBadge` coi non letti), dopo [detail] e [badge]. Non cambia la
   * semantica della riga: se porta un numero, la riga lo dice una volta sola.
   */
  trailing: (@Composable () -> Unit)? = null,
  /**
   * L'altezza minima della riga; di serie [FluidSidebarDefaults.RowHeight] (44 dp). Una riga che e' il
   * bersaglio principale di una barra usabile col dito passa [FluidSidebarDefaults.ComfortableRowHeight]
   * (48 dp); col testo grande la riga cresce comunque.
   */
  minHeight: Dp = FluidSidebarDefaults.RowHeight,
  /** Il menu della riga tenuta premuta, come nell'altra firma. Ultimo, per la lambda finale. */
  contextActions: (() -> List<FluidContextAction>)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val shape = ContinuousCornerShape(FluidRadius.Control)
  val accent = tint ?: scheme.primary
  val contextMenu = contextActions?.let { rememberFluidContextMenu(it, tint = tint) }
  // F8.104 (M-108): il nome scelto nell'inchiostro delle altre righe, letto sulla riga peggiore del vetro del suo lato
  // ([sidebarRowSelectedInk]); fino alla F8.104 l'accento pieno. L'accento resta sulla piastrella e sul velo.
  val dark = GlassDefaults.isDarkSurface()
  val selectedInk = remember(scheme.onSurface, scheme.primary, dark) {
    sidebarRowSelectedInk(scheme.onSurface, scheme.primary, dark)
  }
  val wash by animateColorAsState(
    targetValue = if (selected) scheme.primary.copy(alpha = SidebarSelectedWash) else Color.Transparent,
    animationSpec = FluidMotion.flick(),
    label = "fluidSidebarSelection",
  )

  Row(
    modifier = modifier
      .fillMaxWidth()
      .background(wash, shape)
      .fluidClip(shape)
      .then(if (contextMenu != null) Modifier.fluidContextMenuAnchor(contextMenu) else Modifier)
      .fluidPressable(
        onClick = onClick,
        onLongClick = contextMenu?.let { menu -> { menu.open() } },
        pressedScale = 0.98f,
        role = Role.Tab,
      )
      .semantics { this.selected = selected }
      .heightIn(min = minHeight)
      .padding(
        start = 12.dp + FluidSidebarDefaults.IndentPerLevel * level.coerceIn(0, FluidSidebarDefaults.MaxIndentLevels),
        end = 12.dp,
        top = 8.dp,
        bottom = 8.dp,
      ),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (leading != null) {
      leading()
    } else if (icon != null) {
      Box(
        modifier = Modifier
          .size(26.dp)
          .clip(ContinuousCornerShape(8.dp))
          .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
      }
    }
    // F8.79 (M-94): col testo grande (130% e oltre) la voce va a capo a parola intera, fino a tre righe, come una lista di
    // iOS; al testo di serie e' una riga con i puntini, come prima. TalkBack legge il testo intero in ogni caso.
    val wrapLines = fluidSidebarWrapLines(LocalDensity.current.fontScale)
    if (wrapLines > 1) {
      FluidWrappedLabel(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        color = if (selected) selectedInk else scheme.onSurface,
        modifier = Modifier.weight(1f),
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = wrapLines,
      )
    } else {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) selectedInk else scheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    }
    if (detail != null) {
      Text(
        text = detail,
        style = MaterialTheme.typography.labelMedium,
        color = scheme.onSurfaceVariant,
        // Il dettaglio e' un numero o una parola: una riga, e col testo grande due (mai tagliato a meta' di una parola).
        maxLines = if (wrapLines > 1) 2 else 1,
        overflow = if (wrapLines > 1) TextOverflow.Ellipsis else TextOverflow.Clip,
      )
    }
    if (badge != null) {
      Text(
        text = badge,
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onPrimary,
        modifier = Modifier
          .clip(FluidCapsuleShape)
          .background(scheme.primary)
          .padding(horizontal = 7.dp, vertical = 2.dp),
      )
    }
    trailing?.invoke()
  }
}

/**
 * La riga della barra laterale con le aggiunte della 3.1.0 (pm-f1): annidata ([level]), con un
 * contenuto proprio prima del testo ([leading]) o in coda ([trailing]), e piu' alta ([minHeight]).
 * Con i valori di serie e' la riga dell'altro [FluidSidebarRow], pixel per pixel.
 *
 * **Perche' un overload e non parametri in coda.** L'ultimo parametro della firma della 3.0 e' una
 * lambda ([contextActions]): parametri aggiunti dopo di lei toglievano la lambda finale a chi la usava,
 * e inserirli prima spostava le chiamate posizionali. Qui i nuovi stanno fra [badge] e [contextActions],
 * che resta **l'ultimo**: la lambda finale e' il menu anche qui (`FluidSidebarRow(…, level = 1) { … }`).
 * Una chiamata scritta per la 3.0 sceglie sempre l'altra firma: con nove argomenti posizionali il nono
 * qui sarebbe [level], un `Int`; con meno, Kotlin preferisce la funzione che lascia meno parametri al
 * valore di serie. Le due, coi valori di serie, disegnano la stessa riga.
 */
@Composable
fun FluidSidebarRow(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  /** Il colore della piastrella dell'icona: quello della materia. Senza, l'accento. */
  tint: Color? = null,
  /** Un numero o una parola a destra: «12», «oggi». */
  detail: String? = null,
  badge: String? = null,
  /**
   * Il livello di annidamento: 0 e' la riga di sempre, ogni livello in piu' la sposta di
   * [FluidSidebarDefaults.IndentPerLevel] (fino a [FluidSidebarDefaults.MaxIndentLevels]). Per le
   * cartelle dentro le cartelle. Il velo della selezione resta largo quanto la riga: e' la riga ad
   * essere scelta, non il rientro. Fuori scala (negativo) vale 0.
   */
  level: Int = 0,
  /**
   * Il contenuto prima del testo, **al posto** della piastrella di [icon]: un avatar, un pallino
   * di colore, la freccia che apre un gruppo. Se c'e', [icon] e [tint] non si disegnano.
   */
  leading: (@Composable () -> Unit)? = null,
  /**
   * Un contenuto in coda (un `FluidBadge` coi non letti), dopo [detail] e [badge]. Non cambia la
   * semantica della riga: se porta un numero, la riga lo dice una volta sola.
   */
  trailing: (@Composable () -> Unit)? = null,
  /**
   * L'altezza minima della riga; di serie [FluidSidebarDefaults.RowHeight] (44 dp). Una riga che e' il
   * bersaglio principale di una barra usabile col dito passa [FluidSidebarDefaults.ComfortableRowHeight]
   * (48 dp); col testo grande la riga cresce comunque.
   */
  minHeight: Dp = FluidSidebarDefaults.RowHeight,
  /** Il menu della riga tenuta premuta, come nell'altra firma. Ultimo, per la lambda finale. */
  contextActions: (() -> List<FluidContextAction>)? = null,
) {
  FluidSidebarRow(
    label = AnnotatedString(label),
    selected = selected,
    onClick = onClick,
    modifier = modifier,
    icon = icon,
    tint = tint,
    detail = detail,
    badge = badge,
    level = level,
    leading = leading,
    trailing = trailing,
    minHeight = minHeight,
    contextActions = contextActions,
  )
}
