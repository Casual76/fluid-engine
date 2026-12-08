package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.layerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDragAnimation
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropFaces
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropLens
import dev.antigravity.fluidengine.ui.glass.interaction.glassDrop
import kotlin.math.roundToInt

/**
 * Una destinazione della navigazione: la barra a elenco ([FluidFloatingTabBar]) e il rail ([FluidTabRail]).
 *
 * @param icon l'icona della zona. Dalla 4.0 la barra la disegna a 28 dp e a inchiostro pieno anche quando la zona
 *   non e' quella scelta (R6): la taglia la decide la barra, non l'app.
 * @param badge il segno di «c'e' qualcosa» sull'icona della zona ([FluidTabBadge]); null (di serie)
 *   e la zona e' quella di sempre, stesso albero e stesse misure. In coda e con default: una voce
 *   costruita per posizione con tre argomenti compila come prima.
 * @param filledIcon la gemella **piena** di [icon] (`icon = FluidIcons.Home, filledIcon = FluidIcons.Filled.Home`), che
 *   la tab bar e il rail disegnano **su ogni scheda**, scelta o no: nella tab bar di Apple le icone sono tutte piene,
 *   anche quelle delle schede non scelte (ricerca R6, piano 3.14), e la scelta si distingue per la pillola e il colore,
 *   non per il riempimento. Null (di serie): [icon] su ogni scheda, come fino alla 3.x. In coda e con default, dalla
 *   4.0: le voci costruite per posizione con tre o quattro argomenti compilano come prima. [icon] resta l'icona della
 *   zona dove serve al tratto (un menu, una riga che la nomina).
 * @param role che cosa è la voce nella tab bar del telefono (F8.37). [FluidTabRole.Standard] (di serie): una scheda della
 *   pillola, come fino alla 4.0. [FluidTabRole.Search]: la ricerca, **il tondo a destra della pillola** come nella tab
 *   bar di iOS 26 (con una prominente rientra fra le schede); con `FluidTabSearchActivation.SearchTabSelection` e un
 *   `searchBarContent` sceglierla apre il campo, e Indietro torna alla destinazione di prima.
 *   [FluidTabRole.Prominent]: la destinazione prominente, nel tondo. Una sola voce per ruolo (`Search`, `Prominent`): la
 *   barra rifiuta la seconda. Nel tondo la voce non porta il segno ([badge]) e il suo nome per TalkBack è [label].
 *   Su rail, tab bar in alto e barra laterale ([FluidAdaptiveNavigation]) la ricerca è una destinazione come le altre;
 *   nella tab bar in alto è la lente in fondo, senza scritta. In coda e con default: le voci di prima compilano e si
 *   comportano come prima.
 */
@Immutable
data class FluidTabItem(
  val route: String,
  val label: String,
  val icon: ImageVector,
  val badge: FluidTabBadge? = null,
  val filledIcon: ImageVector? = null,
  val role: FluidTabRole = FluidTabRole.Standard,
)

/**
 * L'icona che la tab bar e il rail disegnano per la scheda: [FluidTabItem.filledIcon] se l'app l'ha data, altrimenti
 * [FluidTabItem.icon]. Scelta o no, la stessa (vedi [FluidTabItem.filledIcon]).
 *
 * Un parametro e non una ricerca della gemella piena nel set dell'engine: la ricerca coprirebbe solo le 31 icone piene
 * di `FluidIcons`, non quelle che un'app genera per se' (`gen_fluid_icons.py --app`) ne' una coppia Material
 * (`Icons.Outlined.Home` e `Icons.Rounded.Home`), e chiederebbe una tabella scritta a mano accanto a un set che nasce da
 * un generatore. Scritto dall'app vale per qualunque coppia.
 */
internal val FluidTabItem.barIcon: ImageVector get() = filledIcon ?: icon

/**
 * Il segno su una zona della barra o del rail: un pallino («ci sono novita'») o un numero.
 *
 * **Perche' esiste.** Una zona che ha qualcosa di nuovo mentre si e' altrove (la chat con un messaggio,
 * gli aggiornamenti di un negozio) non aveva modo di dirlo: l'icona e' un composable dell'app, ma la
 * scheda la costruisce la barra, e un segno disegnato dall'app dentro l'icona spariva sotto la pillola
 * (la riga che la pillola guarda e l'icona che ridisegna sopra di se' sono copie che l'app non vede),
 * e TalkBack non lo leggeva (una proprieta' su un discendente non sale al nodo della scheda). Qui il segno
 * lo disegna la barra con [FluidBadge], in tutte le copie, e la frase la mette lei sul nodo della zona.
 *
 * **Di serie solo a barra aperta (scelta voluta).** Ripiegata, la pillola mostra la sola zona in cui si e', e su
 * quella il segno non compare: un segno discreto deve potersi ignorare per sempre, e una pillola ripiegata
 * che si accende per una zona che non si vede direbbe una cosa che non si puo' leggere. Si riapre la barra
 * (scorrendo verso l'alto, o toccandola) e il segno e' li'. Anche TalkBack lo dice solo a barra aperta.
 *
 * **Anche ripiegata, quando l'app lo chiede** (F8.73, M-86 di Pampa Mail: «scrive una persona»): con
 * [showsWhenFolded] la pillola ripiegata porta **il pallino sull'icona della scheda ripiegata**, nello stesso angolo
 * in cui il segno sta a barra aperta, qualunque sia la scheda del segno. Ripiegata si vede sempre il pallino, anche
 * per un numero: sull'unica icona rimasta dice «c'e' qualcosa», il numero si legge riaprendo. TalkBack lo dice sulla
 * scheda ripiegata: la frase del segno se e' suo, altrimenti [contentDescription] o «Novita' in un'altra scheda»
 * ([FluidLabels.tabBadgeElsewhere]).
 *
 * **Non e' un bersaglio.** Il segno e' muto e non si tocca: il tocco e' della zona, e la zona si annuncia
 * con il suo nome e lo stato del segno («Chat, novita'»), una volta sola.
 *
 * @param count null: il **pallino**. Maggiore di zero: il numero («99+» oltre 99). Zero o meno: niente
 *   (ne' segno ne' frase), come [FluidBadge].
 * @param contentDescription la frase che TalkBack aggiunge al nome della zona; null usa le parole
 *   dell'engine ([FluidLabels.tabBadgeNew], [FluidLabels.tabBadgeCount]). Per un numero, la quantita' vera
 *   anche quando il disegno dice «99+».
 * @param color il colore del segno; di serie l'accento, reso leggibile sul vetro dalla regola di [FluidBadge].
 * @param showsWhenFolded vero: il segno si vede anche a pillola ripiegata, come pallino sull'icona della scheda
 *   ripiegata (vedi sopra). Falso (di serie): solo a barra aperta, come fino alla 4.0. In coda e con default: un segno
 *   costruito per posizione compila e si comporta come prima.
 */
@Immutable
data class FluidTabBadge(
  val count: Int? = null,
  val contentDescription: String? = null,
  val color: Color = Color.Unspecified,
  val showsWhenFolded: Boolean = false,
) {
  companion object {
    /** Il pallino senza numero: «ci sono novita'». */
    val Dot: FluidTabBadge = FluidTabBadge()
  }
}

/**
 * F8.73 (M-86) · Il segno che la scheda ripiegata [folded] porta, con la chiave della scheda di cui è: il primo segno
 * visibile ([FluidTabBadge.count] null o positivo) che chiede di vedersi anche ripiegato, prima quello della scheda
 * stessa; null se non ce n'è. Si disegna sempre come pallino, col colore del segno ([fluidFoldedTabDot]).
 */
internal fun fluidFoldedTabBadge(folded: Any?, badges: List<Pair<Any, FluidTabBadge?>>): Pair<Any, FluidTabBadge>? {
  val shown = badges.mapNotNull { (key, badge) ->
    badge?.takeIf { it.showsWhenFolded && (it.count == null || it.count > 0) }?.let { key to it }
  }
  return shown.firstOrNull { it.first == folded } ?: shown.firstOrNull()
}

/** Il pallino che la scheda ripiegata disegna per [badge]: senza numero, col suo colore. */
internal fun fluidFoldedTabDot(badge: FluidTabBadge): FluidTabBadge = FluidTabBadge(color = badge.color)

/**
 * La frase che la scheda ripiegata [folded] aggiunge al suo nome per il segno [badge] della scheda [owner] (F8.73):
 * quella del segno se è suo, altrimenti la frase dell'app ([FluidTabBadge.contentDescription]) o
 * [FluidLabels.tabBadgeElsewhere].
 */
internal fun fluidFoldedTabBadgePhrase(folded: Any?, owner: Any, badge: FluidTabBadge, labels: FluidLabels): String? =
  if (owner == folded) fluidTabBadgePhrase(badge, labels) else badge.contentDescription ?: labels.tabBadgeElsewhere

/**
 * La frase che una zona col segno aggiunge al suo nome per TalkBack, o null se non c'e' niente da dire
 * (nessun segno, o un numero a zero).
 *
 * Pura: e' la parte che decide se il segno parla, ed e' quella da provare senza una barra.
 */
internal fun fluidTabBadgePhrase(badge: FluidTabBadge?, labels: FluidLabels): String? {
  if (badge == null) return null
  val count = badge.count
  if (count != null && count <= 0) return null
  badge.contentDescription?.let { return it }
  return if (count == null) labels.tabBadgeNew else labels.tabBadgeCount.format(count)
}

/**
 * Il segno appoggiato all'angolo alto dell'icona di una zona, **senza cambiarne la misura**.
 *
 * La misura riportata e' quella dell'icona: il segno sporge e si disegna fuori, cosi' la scheda, la riga
 * nascosta e l'icona ridisegnata sopra la pillola restano allineate al pixel con o senza segno, e un numero
 * che col testo al 200% si allarga non sposta niente. Il lato e' quello di fine (a sinistra in RTL:
 * `placeRelative`). Muto: la frase la dice il nodo della zona.
 *
 * F8.73 (M-85): il segno sporge dall'icona, quindi uno strato posato **attorno** all'ancora (grande quanto l'icona) lo
 * taglia ai bordi dell'icona: con l'entrata della scheda (`animateEnterExitTab`, alfa e sfocatura, uno strato anche a
 * riposo) del pallino restava un quarto. Chi deve animare l'icona e il segno insieme passa lo stesso strato all'icona
 * (dentro [content]) e al segno (l'altra forma, con `markModifier`).
 */
@Composable
internal fun FluidTabBadgeAnchor(badge: FluidTabBadge, content: @Composable () -> Unit) =
  FluidTabBadgeAnchor(badge, Modifier, content)

/** [FluidTabBadgeAnchor] con [markModifier] sul segno (F8.73, M-85). */
@Composable
internal fun FluidTabBadgeAnchor(badge: FluidTabBadge, markModifier: Modifier, content: @Composable () -> Unit) {
  val density = LocalDensity.current
  val dotInsetPx = with(density) { TabBadgeDotInset.roundToPx() }
  val overlapPx = with(density) { TabBadgeOverlap.roundToPx() }
  Layout(
    content = {
      Box { content() }
      FluidBadge(count = badge.count, color = badge.color, modifier = markModifier)
    },
  ) { measurables, constraints ->
    val icon = measurables[0].measure(constraints)
    val mark = measurables.getOrNull(1)?.measure(Constraints())
    layout(icon.width, icon.height) {
      icon.placeRelative(0, 0)
      if (mark != null) {
        if (badge.count == null) {
          // Il pallino: centrato poco dentro l'angolo alto dell'icona.
          mark.placeRelative(
            x = icon.width - dotInsetPx - mark.width / 2,
            y = dotInsetPx - mark.height / 2,
          )
        } else {
          // Il numero: comincia poco oltre il centro dell'icona e cresce verso l'esterno.
          mark.placeRelative(
            x = icon.width - overlapPx,
            y = dotInsetPx - mark.height / 2,
          )
        }
      }
    }
  }
}

/** Il centro del pallino, dentro l'angolo alto dell'icona: 2 dp. */
private val TabBadgeDotInset = 2.dp

/** Quanto il numero si sovrappone all'icona, dal suo bordo di fine: 10 dp. */
private val TabBadgeOverlap = 10.dp

/**
 * Le misure della barra di prima e del rail.
 *
 * Il [FluidTabRail] è largo [RailWidth] (84 dp) e ogni scheda è alta almeno [Height] (64 dp).
 * Per la barra in basso i numeri giusti sono quelli di [FluidFloatingTabBarDefaults], e
 * [ContentInset] di qui ne riserva 2 dp in più di quanti la barra nuova ne occupi (4 fino alla 3.x, con la barra a 60).
 */
object FluidTabBarDefaults {
  val Height = 64.dp
  val HorizontalMargin = 14.dp
  /** Above the system's gesture handle, not against it. See [FluidFoldingTabBarDefaults]. */
  val BottomMargin = 16.dp
  val RailWidth = 84.dp

  /**
   * Lo spazio fra l'intestazione del rail (l'azione primaria, `FluidTabRail(header = …)`) e la capsula
   * delle schede: 8 dp, come lo spazio fra la pillola e il cerchio accanto nella barra in basso.
   */
  val RailHeaderSpacing = 8.dp

  /**
   * L'icona di una scheda del rail: 28 dp, il token della tab bar ([FluidMetrics.TabBarIconSize]; erano 24). Un nome
   * qui e non il token nudo perche' il rail e' un posto a se' (un'app puo' voler leggere la taglia che ci va) e perche'
   * una prova lo tiene d'occhio: se un giorno rail e barra si separano, e' una scelta e non una dimenticanza.
   */
  val RailIconSize = FluidMetrics.TabBarIconSize

  /** Vertical space a screen must leave free so its content clears the floating bar. */
  val ContentInset = Height + BottomMargin

  /** Gap between the bar's edge and the indicator inside it. */
  internal val IndicatorInset = 4.dp
}

/**
 * La barra di prima, sotto il nome che le app già chiamano.
 *
 * Adesso è [FluidFloatingTabBar] nella sua forma a elenco: chi la chiamava prende il vetro vero senza
 * toccare una riga — la rifrazione sotto la pillola, la riga tinta nascosta che la pillola campiona
 * attraverso se stessa, l'allungamento che segue il dito trascinato. Qui dentro non si decide più
 * niente su come appare la barra: è il motivo per cui un'app dipende da un engine invece di
 * copiarne uno, e un engine che migliora un componente lasciandone indietro il nome non ha
 * migliorato niente per chi lo usava.
 *
 * Deprecata e non cancellata, perché cancellarla farebbe pagare a ogni app un miglioramento che non
 * ha chiesto, con una scadenza che non ha scelto (la rimozione è prevista per la 3.0). Nel
 * frattempo funziona, *è* la barra nuova, e la deprecazione dice dove andare quando c'è un motivo
 * per andarci.
 *
 * **Cosa si vede cambiare**, letto da come le app la posano:
 *
 *  - **La larghezza.** Quella di prima riempiva la larghezza che le davi. La nuova è una capsula
 *    grande quanto le sue schede (fino a [FluidFloatingTabBarDefaults.TabWidth] ciascuna, di meno
 *    se non ci stanno) e sta al centro della larghezza offerta: con tre schede su un telefono è
 *    più stretta di prima, non una barra da lato a lato.
 *  - **L'altezza.** [FluidFloatingTabBarDefaults.OpenHeight] (62 dp dalla 4.0, 60 prima) invece di 64. È un
 *    pavimento: col carattere ingrandito la barra cresce invece di tagliare l'etichetta. Chi riserva lo spazio
 *    con [FluidTabBarDefaults.ContentInset] ne lascia 2 dp in più del necessario;
 *    [FluidFloatingTabBarDefaults.ContentInset] è il numero giusto.
 *  - **I margini restano di chi la posa.** Né la barra di prima né la nuova portano dentro di sé il
 *    margine laterale, quello in fondo o lo spazio della barra di sistema: `navigationBarsPadding()`
 *    e [FluidFloatingTabBarDefaults.HorizontalMargin] / [FluidFloatingTabBarDefaults.BottomMargin]
 *    li mette il contenitore, e restano gli stessi. Un'app che la posava senza margini la vedrà
 *    ancora senza margini, ma capsula e centrata invece che a filo.
 *  - **Non si ripiega.** La barra nuova sa ridursi a una pillola mentre la pagina scorre; qui
 *    nessuno la guida e resta aperta, come prima. Per farla ripiegare serve [FluidFloatingTabBar]
 *    chiamata direttamente, con una [rememberFluidFloatingTabBarScrollConnection] attaccata alla
 *    pagina con `nestedScroll` — che è anche ciò che le permette di tenere fermo il vetro mentre la
 *    pagina scorre.
 *  - **Cosa dice a chi non la vede.** Ogni scheda dice ancora se è quella scelta (`selected`). Non
 *    portano più il ruolo `Tab` né il tag di test `top_level_<rotta>`: sono proprietà del nodo
 *    della scheda, che la barra nuova costruisce da sé, e una proprietà messa su un discendente non
 *    ci sale. Un test che cercava il tag cerca la scheda dalla sua etichetta (`hasText`); [FluidTabRail]
 *    li tiene entrambi.
 *
 * Il rail per gli schermi larghi, [FluidTabRail], non ha un equivalente e resta.
 */
@Deprecated(
  message = "È FluidFloatingTabBar con la lista di schede, e ne ha il vetro: usa quella. Cambia la " +
    "forma (una capsula grande quanto le schede, al centro, non una barra da lato a lato) e non si " +
    "ripiega finché non le dai una scroll connection; i margini restano di chi la posa.",
  replaceWith = ReplaceWith(
    "FluidFloatingTabBar(items = items, selectedRoute = selectedRoute, onSelect = onSelect, " +
      "scrollConnection = rememberFluidFloatingTabBarScrollConnection(), backdrop = backdrop, " +
      "modifier = modifier, onReselect = onReselect)",
    "dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar",
    "dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection",
  ),
)
@Composable
fun FluidTabBar(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  backdrop: GlassBackdropState,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
) {
  // Una connessione che nessuna pagina porta con sé: la barra non ha niente da cui lasciarsi
  // ripiegare, e `Never` lo dice invece di lasciarlo dedurre.
  val scroll = rememberFluidFloatingTabBarScrollConnection(
    inlineBehavior = FluidFloatingTabBarInlineBehavior.Never,
  )
  FluidFloatingTabBar(
    items = items,
    selectedRoute = selectedRoute,
    onSelect = onSelect,
    scrollConnection = scroll,
    backdrop = backdrop,
    modifier = modifier,
    onReselect = onReselect,
  )
}

/**
 * Dice a chi non vede la barra se questa scheda è quella scelta.
 *
 * Per la barra a elenco di [FluidFloatingTabBar]: nasce da un DSL di composable e non ha il concetto
 * di selezione, quindi chi la riempie da una lista di [FluidTabItem] lo rimette. Va su un
 * discendente della scheda e non sulla scheda, che la barra costruisce al suo interno ed è un
 * `clickable`: unisce la semantica dei figli alla propria.
 *
 * Solo `selected`, e non per scelta: provato su un albero vero, `selected` sale dal figlio al nodo
 * unito, mentre `Role` e `testTag` no. Il ruolo `Tab` e il tag `top_level_<rotta>` restano quindi
 * delle schede dove la scheda è il nodo stesso, cioè quelle del rail ([FluidTabItemContent]).
 */
internal fun Modifier.fluidTabSelected(selected: Boolean): Modifier = this.semantics {
  this.selected = selected
}

/**
 * Where the lens sits, in the padded space inside the bar.
 *
 * Right to left is not a mirrored layout here but a mirrored *coordinate*: the indicator is placed
 * by a graphics-layer translation rather than by the layout system, so nothing flips it for us and
 * the arithmetic has to. Extracted because an RTL error in a draw-time expression is invisible until
 * someone actually runs the app in Arabic or Hebrew.
 */
internal fun tabIndicatorTranslation(
  value: Float,
  tabWidth: Float,
  barOffset: Float,
  containerWidth: Float,
  isLtr: Boolean,
): Float {
  val travel = value * tabWidth + barOffset
  return if (isLtr) travel else containerWidth - travel - tabWidth
}

@Composable
private fun FluidTabItemContent(
  item: FluidTabItem,
  selected: Boolean,
  labelStyle: TextStyle,
  labelLines: FluidRailLabelLines,
  grip: FluidPressGrip,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  // La frase del segno sul nodo della scheda, che e' questo: il segno disegnato e' muto.
  val badgePhrase = fluidTabBadgePhrase(item.badge, LocalFluidLabels.current)
  Box(
    modifier = modifier
      .fillMaxHeight()
      .testTag("top_level_${item.route}")
      .semantics {
        this.role = Role.Tab
        this.selected = selected
        if (badgePhrase != null) stateDescription = badgePhrase
      }
      .fluidPressable(onClick = onClick, pressedScale = 0.96f, grip = grip),
    contentAlignment = Alignment.Center,
  ) {
    FluidTabItemFace(item = item, selected = selected, labelStyle = labelStyle, labelLines = labelLines)
  }
}

/**
 * Come si vede una scheda del rail: l'icona e l'etichetta, senza tocco e senza semantica.
 *
 * Separata dal guscio che la rende premibile ([FluidTabItemContent]) perche' la goccia del rail, a
 * riposo piena, copre la scheda che le sta sotto e ne ridisegna la faccia sopra di se': e quella
 * copia non deve prendersi nessun tocco (una scheda gia' scelta che non risponde piu' al secondo
 * tocco perde il suo "torna in cima") ne' dirsi due volte a chi ascolta lo schermo.
 */
@Composable
private fun FluidTabItemFace(
  item: FluidTabItem,
  selected: Boolean,
  labelStyle: TextStyle,
  labelLines: FluidRailLabelLines,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // 4.0 (piano «iOS in Android», F1A.11): l'inchiostro del testo per tutte le schede, scelta o no, come la tab bar in
  // basso. Prima la scheda non scelta era in `onSurfaceVariant` (grigio) e si leggeva meno di quelle di Apple (R6,
  // 3,5-6,7:1 contro 15-17:1). A dire quale e' scelta basta la gemella piena e la goccia: il colore non serve piu'.
  // Un solo colore piatto vale anche per la copia ad accento (la riga tinta dal filtro): niente animazione da litigarci.
  val contentColor = fluidChromeInk()

  val density = LocalDensity.current
  val selectedLiftPx = with(density) { -1.5.dp.toPx() }
  val settle by animateFloatAsState(
    targetValue = if (selected) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.fluid(),
    label = "tab settle",
  )

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = RailLabelSidePadding),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(RailIconLabelSpacing),
  ) {
    val glyph: @Composable () -> Unit = {
      // La gemella piena su ogni zona, come nella barra in basso (4.0: in Apple sono piene anche le non scelte), e la sua
      // taglia: 28 dp, il token della tab bar (erano 24 scritti qui). Il rail e la barra sono la stessa barra su due
      // larghezze e le icone devono pesare uguale.
      FluidIcon(
        imageVector = item.barIcon,
        contentDescription = null,
        tint = contentColor,
        size = FluidTabBarDefaults.RailIconSize,
        modifier = Modifier
          .graphicsLayer {
            val scale = 0.94f + 0.06f * settle
            scaleX = scale
            scaleY = scale
            translationY = selectedLiftPx * settle
          },
      )
    }
    // Senza segno l'icona di sempre, senza un nodo in piu'. Col segno, il segno sta in tutte le copie
    // della faccia (la riga tinta che la goccia guarda e la scheda ridisegnata sopra di lei), muto.
    val badge = item.badge
    if (badge == null) glyph() else FluidTabBadgeAnchor(badge, glyph)
    Text(
      text = item.label,
      style = labelStyle,
      color = contentColor,
      // R36 · PN-02c: a capo a parola intera di serie; una parola sola che non ci sta, una riga coi puntini.
      maxLines = labelLines.maxLines,
      softWrap = labelLines.softWrap,
      overflow = labelLines.overflow,
    )
  }
}

/**
 * Wide-screen variant: the same material and the same drop, stood on its side.
 *
 * The indicator is a **drop** (3.0, fase 9: [glassDrop], Kyant's thumb, the recipe of the floating
 * bar's puck and of `FluidSlider`): full at rest — white on a light surface, grey on a dark one — and
 * a lens while it travels. It travels the way the puck does when a tab is tapped, press, cross and
 * settle, so the glass appears exactly while the selection is moving and is quiet when it is not.
 * Because a full face covers what is under it, the selected tab is drawn again on top of the resting
 * drop; the copy fades as the lens comes in, and what the lens bends is the invisible accent-tinted
 * copy of the tabs, so the label stays legible and takes the accent while it is held.
 *
 * **Segni sulle zone** (pm-f1/ge): [FluidTabItem.badge] si disegna sull'icona della scheda, nella scheda e
 * nelle sue due copie, e la frase va sul nodo della scheda (vedi [FluidTabBadge]). Il rail non si ripiega,
 * quindi il segno si vede sempre.
 *
 * Le etichette possono andare a capo. Le schede hanno una quota comune che cresce con il testo
 * più alto, così la goccia resta allineata. Quando la colonna è corta, le schede scorrono.
 *
 * Per un'azione **in testa** al rail c'e' l'overload con `header` (3.1.0). Questa firma e' quella della
 * 3.0 e resta identica: [onReselect] e' l'ultimo parametro, quindi una lambda finale
 * (`FluidTabRail(…) { item -> … }`, o `{ scrollToTop() }` con `it` implicito) e' sempre il reselect.
 */
@Composable
fun FluidTabRail(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  backdrop: GlassBackdropState,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
) {
  if (items.isEmpty()) return
  // F8.48 (M-56): sotto un modale o un menu aperto il rail sparisce per TalkBack, come la pagina (vedi FluidFloatingTabBar).
  FluidTabRailBody(items, selectedRoute, onSelect, backdrop, modifier.fluidGlassModalObscuredQuietly(), onReselect)
}

/**
 * Il rail **con un'intestazione** (3.1.0, pm-f1/ge): come l'altro [FluidTabRail], piu' [header].
 *
 * @param header l'azione primaria **in testa** al rail, sopra la capsula delle schede: «Scrivi», «Nuova
 *   nota». Sulla barra in basso e' il cerchio accanto alla pillola (`standaloneTab`); da 600 dp la barra
 *   diventa questo rail e l'azione deve avere ancora un posto fisso. Sta fuori dal vetro del rail, con
 *   [FluidTabBarDefaults.RailHeaderSpacing] sotto: e' un tasto, non una zona (niente goccia, niente
 *   selezione), quindi l'app ci mette il suo tasto di vetro (`FluidGlassIconButton`, con la sua
 *   `contentDescription`) centrato nella larghezza del rail. Null: il rail di sempre, stesso albero
 *   (comodo per `header = if (largo) { … } else null`). Con l'intestazione il `modifier` va al
 *   contenitore di tutti e due, e la capsula prende l'altezza che resta.
 *
 * **Perche' un overload e non un parametro in coda.** L'ultimo parametro della firma della 3.0 e' una
 * lambda ([onReselect]); un `header` aggiunto dopo di lei si prendeva la lambda finale, e una lambda che
 * ignora il suo argomento (`{ scrollToTop() }`) compilava ancora ma finiva nell'intestazione: il reselect
 * spariva senza un errore. Qui [header] e' **obbligatorio** e sta al **quinto** posto, dove la firma della
 * 3.0 ha un `Modifier`: nessuna chiamata scritta per la 3.0 puo' arrivare a questa funzione, e la lambda
 * finale resta [onReselect] anche qui. Si passa per nome: `FluidTabRail(…, backdrop = b, header = { … })`.
 */
@Composable
fun FluidTabRail(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  backdrop: GlassBackdropState,
  header: (@Composable ColumnScope.() -> Unit)?,
  modifier: Modifier = Modifier,
  onReselect: (FluidTabItem) -> Unit = {},
) {
  if (items.isEmpty()) return
  if (header == null) {
    FluidTabRailBody(items, selectedRoute, onSelect, backdrop, modifier.fluidGlassModalObscuredQuietly(), onReselect)
    return
  }
  Column(
    modifier = modifier.fluidGlassModalObscuredQuietly().width(FluidTabBarDefaults.RailWidth),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(FluidTabBarDefaults.RailHeaderSpacing),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      content = header,
    )
    FluidTabRailBody(items, selectedRoute, onSelect, backdrop, Modifier.weight(1f), onReselect)
  }
}

/** Il rail vero e proprio: la capsula di vetro, la goccia, le copie. */
@Composable
private fun FluidTabRailBody(
  items: List<FluidTabItem>,
  selectedRoute: String?,
  onSelect: (FluidTabItem) -> Unit,
  backdrop: GlassBackdropState,
  modifier: Modifier,
  onReselect: (FluidTabItem) -> Unit,
) {

  val tint = GlassDefaults.floatingTint()
  val accent = MaterialTheme.colorScheme.primary
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val dropFace = GlassDropFaces.forSurface(GlassDefaults.isDarkSurface())
  val lensAvailable = isRenderEffectSupported()
  // Senza una scheda che corrisponda alla rotta, la lente non si mostra: il rail resta in scena
  // anche su una nota, e una lente parcheggiata sulla prima scheda direbbe una cosa falsa.
  val hasSelection = items.any { it.route == selectedRoute }
  val selectedIndex = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)
  val lensAlpha by animateFloatAsState(
    targetValue = if (hasSelection) 1f else 0f,
    animationSpec = FluidMotion.flick(),
    label = "fluidTabRailLens",
  )

  val railGlass = rememberGlassBackdrop()
  val tabsGlass = rememberGlassBackdrop()
  val indicatorBackdrop = rememberCombinedGlassBackdrop(railGlass, tabsGlass)

  // La molla della goccia: il valore e' la scheda (0..n-1), la pressione e' quella che la fa lente.
  // Con una scheda sola l'intervallo e' vuoto, e un intervallo vuoto fa dividere per zero la molla.
  val drop = remember(scope, items.size) {
    GlassDragAnimation(
      animationScope = scope,
      initialValue = selectedIndex.toFloat(),
      valueRange = 0f..(items.size - 1).coerceAtLeast(1).toFloat(),
      visibilityThreshold = 0.001f,
      initialScale = 1f,
      pressedScale = if (reducedMotion) 1f else RailDropPressedScale,
    )
  }
  var syncedOnce by remember(drop) { mutableStateOf(false) }

  LaunchedEffect(selectedIndex, drop, reducedMotion) {
    // La prima volta la goccia nasce gia' al suo posto: premere e viaggiare senza andare da nessuna
    // parte la farebbe lampeggiare da lente appena il rail compare.
    if (!syncedOnce) {
      syncedOnce = true
      drop.snapToValue(selectedIndex.toFloat())
      return@LaunchedEffect
    }
    if (reducedMotion) {
      drop.snapToValue(selectedIndex.toFloat())
    } else if (drop.targetValue.roundToInt() != selectedIndex) {
      // Press, travel, release: la goccia diventa lente mentre la selezione si muove, come la
      // pillola della tab bar quando si tocca una scheda.
      drop.animateToValue(selectedIndex.toFloat())
    }
  }

  // Quale scheda sta sotto la goccia: quella che la faccia piena a riposo copre e che va ridisegnata
  // sopra. Derivato, cosi' si ricompone quando la goccia entra in una scheda nuova e non a ogni passo.
  val dropIndex by remember(drop, items.size) {
    derivedStateOf { drop.value.roundToInt().coerceIn(0, items.size - 1) }
  }

  val baseLabelStyle = MaterialTheme.typography.labelSmall.copy(
    fontWeight = FontWeight.Medium,
    textAlign = TextAlign.Center,
  )
  val measurer = rememberTextMeasurer(cacheSize = items.size)
  BoxWithConstraints(modifier = modifier.width(FluidTabBarDefaults.RailWidth)) {
    // F8.79 (M-94): col testo grande una parola piu' larga della scheda («Raccolte» al 200%) non si spezza piu' a meta'
    // («Racco / lte»): il testo si rimpicciolisce quanto basta perche' la parola piu' lunga stia su una riga, uguale per
    // tutte le schede, e mai sotto la taglia del 100%. Le parole piu' corte vanno a capo come prima, e al testo di serie
    // niente cambia.
    val labelWidth = (with(density) { maxWidth.roundToPx() } - 2 * with(density) { RailLabelSidePadding.roundToPx() }).coerceAtLeast(0)
    val labelStyle = remember(items.map { it.label }, baseLabelStyle, labelWidth, density) {
      fluidFitWordStyle(measurer, items.map { it.label }, baseLabelStyle, labelWidth, density)
    }
    // R36 · PN-02c (Pampa Notes): una parola sola che non ci sta nemmeno alla taglia del 100% («Registrazioni» al 200%)
    // resta su una riga coi puntini, invece di spezzarsi a meta' («Registrazio / ni»). Le altre vanno a capo come sempre.
    val labelLines = remember(items.map { it.label }, labelStyle, labelWidth) {
      items.map { item ->
        fluidRailLabelLines(item.label, labelWidth) { word ->
          measurer.measure(word, labelStyle, softWrap = false, maxLines = 1).size.width.toFloat()
        }
      }
    }
    val itemHeight = with(density) {
      val labelMaxHeight = items.indices.maxOf { index ->
        val lines = labelLines[index]
        measurer.measure(
          items[index].label,
          labelStyle,
          overflow = lines.overflow,
          softWrap = lines.softWrap,
          maxLines = lines.maxLines,
          constraints = Constraints(maxWidth = labelWidth),
        ).size.height
      }
      val faceHeight = labelMaxHeight + FluidTabBarDefaults.RailIconSize.roundToPx() + RailIconLabelSpacing.roundToPx()
      maxOf(FluidTabBarDefaults.Height.roundToPx(), faceHeight + 2 * RailIndicatorInset.roundToPx()).toDp()
    }
    val itemHeightPx = with(density) { itemHeight.roundToPx().toFloat() }
    val scrolls = itemHeight * items.size > maxHeight
    val grip = if (scrolls) FluidPressGrip.YieldsToScroll else FluidPressGrip.HoldsFinger
    val tabs: @Composable () -> Unit = {
      items.forEachIndexed { index, item ->
        FluidTabItemContent(
          item = item,
          selected = item.route == selectedRoute,
          labelStyle = labelStyle,
          labelLines = labelLines[index],
          grip = grip,
          modifier = Modifier.fillMaxWidth().height(itemHeight),
          onClick = {
            if (item.route == selectedRoute) onReselect(item) else onSelect(item)
          },
        )
      }
    }

    // Il vetro del rail resta fermo. Le schede, le loro copie e la goccia scorrono insieme.
    Box(
      Modifier.matchParentSize().glassSurface(
        state = backdrop,
        tint = tint,
        shape = ContinuousCornerShape(28.dp),
        role = GlassRole.Floating,
        exports = railGlass,
      ),
    )
    Box(Modifier.fillMaxSize().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = { tabs() },
      )

      val indicatorHeight = itemHeight - RailIndicatorInset * 2
      Column(
        modifier = Modifier
          .clearAndSetSemantics {}
          .alpha(0f)
          .layerBackdrop(tabsGlass.layerBackdrop!!)
          .fillMaxSize()
          .graphicsLayer(colorFilter = ColorFilter.tint(accent)),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = { tabs() },
      )

      // La goccia. La corsa sta in un layer *prima* del vetro (la scala e lo squash, invece, nel suo
      // `layerBlock`): il renderer inverte quella trasformazione quando campiona, quindi in ogni punto
      // la lente ha in mano la scheda che c'e' davvero dietro. L'alfa e' solo la sparizione della goccia
      // quando nessuna scheda e' scelta, e non scala niente.
      Box(
        modifier = Modifier
          .graphicsLayer {
            translationY = drop.value * itemHeightPx
            alpha = lensAlpha
          }
          .padding(horizontal = RailIndicatorInset + 2.dp, vertical = RailIndicatorInset)
          .then(
            if (lensAvailable) {
              Modifier.glassDrop(
                backdrop = indicatorBackdrop.backdrop,
                drag = drop,
                lensSize = GlassDropLens.Slider,
                face = dropFace,
                reducedMotion = { reducedMotion },
                shape = ContinuousCornerShape(22.dp),
              )
            } else {
              // Sotto API 31 non c'e' lente: la scheda scelta resta segnata da una pastiglia piena.
              Modifier
                .clip(ContinuousCornerShape(22.dp))
                .background(dropFace)
            },
          )
          .fillMaxWidth()
          .height(indicatorHeight),
      )

      // La scheda scelta, di nuovo, sopra la goccia a riposo. Decorativa e senza tocco: la scheda vera
      // sta sotto e ha l'una e l'altra cosa. Segue la goccia (corsa e crescita) e sfuma tre volte piu'
      // in fretta della sua pressione, come l'icona che la pillola della tab bar ridisegna sopra di se'.
      Box(
        modifier = Modifier
          .clearAndSetSemantics {}
          .graphicsLayer {
            translationY = drop.value * itemHeightPx
            scaleX = drop.scaleX
            scaleY = drop.scaleY
            alpha = lensAlpha * (1f - drop.pressProgress * 3f).coerceIn(0f, 1f)
          }
          .fillMaxWidth()
          .height(itemHeight),
        contentAlignment = Alignment.Center,
      ) {
        FluidTabItemFace(item = items[dropIndex], selected = true, labelStyle = labelStyle, labelLines = labelLines[dropIndex])
      }
    }
  }
}

private val RailIconLabelSpacing = 2.dp
private val RailLabelSidePadding = 4.dp

/**
 * R36 · PN-02c (Pampa Notes) · Come va a capo l'etichetta di una scheda del rail: i tre valori del suo `Text`.
 *
 * @property maxLines le righe al più.
 * @property softWrap se va a capo fra le parole.
 * @property overflow cosa succede al testo che non ci sta.
 */
@Immutable
internal data class FluidRailLabelLines(val maxLines: Int, val softWrap: Boolean, val overflow: TextOverflow) {
  companion object {
    /** A capo a parola intera, quante righe servono: com'è sempre stata un'etichetta del rail. */
    val Wrapping = FluidRailLabelLines(maxLines = Int.MAX_VALUE, softWrap = true, overflow = TextOverflow.Clip)

    /** Una parola sola più larga della riga: una riga, coi puntini, mai spezzata a metà. */
    val SingleWordEllipsis = FluidRailLabelLines(maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
  }
}

/**
 * R36 · PN-02c (Pampa Notes) · Come va a capo [label] in una riga del rail larga [availablePx]. Pura: [widthOf] dice quanto
 * è larga una parola, su una riga, **con lo stile che il rail usa davvero** (quello di [fluidFitWordStyle]).
 *
 * Col testo grande il rail rimpicciolisce le etichette perché la parola più lunga stia su una riga, ma non sotto la taglia
 * del 100% (F8.79). Una parola che non ci sta nemmeno lì («Registrazioni» al 200% in un rail da 76 dp) veniva spezzata dal
 * testo a metà, «Registrazio / ni», che non si legge come una parola. Ora:
 *
 *  - **una parola sola** più larga della riga, con lo stile dato (che per la parola più lunga è già la taglia più piccola
 *    che il rail si concede): [FluidRailLabelLines.SingleWordEllipsis], «Registrazi…». TalkBack legge sempre il nome intero;
 *  - **una parola sola che ci sta**, e **ogni etichetta di più parole**: [FluidRailLabelLines.Wrapping], come prima. Fra più
 *    parole il capo cade fra una parola e l'altra; il pavimento del 100% resta quello di [fluidFitWordStyle];
 *  - un'etichetta vuota o una riga senza larghezza (il primo passaggio di misura) non decidono niente: come prima.
 */
internal fun fluidRailLabelLines(label: String, availablePx: Int, widthOf: (word: String) -> Float): FluidRailLabelLines {
  if (availablePx <= 0) return FluidRailLabelLines.Wrapping
  val word = fluidWordsOf(label).singleOrNull() ?: return FluidRailLabelLines.Wrapping
  return if (widthOf(word) > availablePx) FluidRailLabelLines.SingleWordEllipsis else FluidRailLabelLines.Wrapping
}

/** Il respiro fra il bordo della scheda e la goccia: sopra e sotto. Ai lati sono due dp in piu'. */
private val RailIndicatorInset = 6.dp

/**
 * Quanto cresce la goccia del rail sotto il dito: quanto la pillola della tab bar (`78/56`), di cui e'
 * la parente piu' vicina. Un numero da giudicare in mano.
 */
private const val RailDropPressedScale = 78f / 56f

/** Padding a floating tab bar needs around itself. */
@Composable
fun fluidTabBarPadding(): PaddingValues = PaddingValues(
  horizontal = FluidTabBarDefaults.HorizontalMargin,
  vertical = FluidTabBarDefaults.BottomMargin,
)
