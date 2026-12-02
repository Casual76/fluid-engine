package dev.antigravity.fluidengine.aiui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidComposerTray
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons

// L'allegato con la sua anteprima nel vassoio del composer (F6B.16). Alessio, 23 novembre 2026, sul vassoio
// dell'assistente con «Pianta del secondo piano»: «voglio anche le anteprime delle foto caricate». Prima l'allegato era
// una pillola alta 40 dp con l'icona del tipo e il nome ([FluidComposerPill]): un'anteprima ci starebbe in un francobollo.
// Qui è un riquadro da 64 dp, come in Messaggi: la foto ritagliata, o la miniatura del file accanto al suo nome.

/** Come si mostra un allegato nel vassoio del composer (F6B.16). */
enum class FluidComposerAttachmentStyle {
  /** Una foto o un video: l'anteprima riempie il riquadro, ritagliata, senza scritta (il nome lo legge TalkBack). */
  Photo,

  /** Un documento o un file qualunque: la miniatura (la prima pagina, il foglio, l'icona) accanto al nome. */
  File,
}

/**
 * Le misure dell'allegato con anteprima (F6B.16). **A occhio, scelta di F6B.16 (23 novembre 2026)**: 64 dp invece dei 40
 * della pillola (F6B.8b), perché a 40 una foto ritagliata non si riconosce; 64 è il riquadro delle anteprime nel campo
 * di Messaggi, e il vassoio cresce sopra il testo quanto serve.
 */
object FluidComposerAttachmentDefaults {
  /** L'altezza del riquadro, e il lato di una foto senza le sue proporzioni ([FluidComposerAttachment] `aspectRatio`). */
  val Height: Dp = 64.dp

  /**
   * Le proporzioni di una foto nel vassoio (F8.34), larghezza su altezza: fra 3:4 (48 dp) e 2:1 (128 dp) la foto si vede
   * intera; oltre si ritaglia a questi limiti. **A occhio, 29/11/2026**: sotto i 48 dp il cerchio della X (22 dp a 5 dp dal
   * bordo) e il centro della foto non ci stanno più insieme; oltre i 128 una panoramica prenderebbe il vassoio del telefono.
   */
  const val MinPhotoAspect: Float = 0.75f
  const val MaxPhotoAspect: Float = 2f

  /** L'anteprima di un file: un foglio verticale nel riquadro. */
  val FilePreviewWidth: Dp = 44.dp
  val FilePreviewHeight: Dp = 56.dp

  /** Quanto si allarga al più il nome di un file, che va a capo su due righe. */
  val FileLabelMaxWidth: Dp = 132.dp

  /** Il cerchio della X nell'angolo di una foto o di un documento (R6-C1: prima un documento aveva una X nuda accanto al nome). */
  val RemoveDisc: Dp = 22.dp
  val RemoveGlyph: Dp = 14.dp

  /**
   * Il bersaglio della X, sempre: un tasto suo da 48 dp. Su una foto è un cerchio da 48 dp che sta **nell'angolo e
   * sporge verso fuori** (F8.27c): dentro la foto prende solo l'angolo attorno alla X, il resto sta a destra e sopra.
   */
  val RemoveTarget: Dp = 48.dp

  /**
   * Il raggio del riquadro, **concentrico al campo del composer** (F8.34, scelta di Alessio del 29/11/2026): il raggio del
   * campo ([FluidComposerTray.FieldRadius], 26 dp) meno la distanza dal suo bordo, 16 dp sopra e ai lati ([PhotoRemoveOutset],
   * il vetro che la X chiede sopra di sé e che il vassoio tiene anche di lato): 10 dp. Prima era quello dei controlli
   * (`FluidRadius.Control`, 12 dp), a 6 dp dal bordo sinistro e a 16 da quello alto.
   */
  val Radius: Dp = FluidComposerTray.FieldRadius - PhotoRemoveOutset

  /** Il velo del cerchio della X: scuro su ogni foto e su ogni documento, come in iOS, con la X bianca. */
  val RemoveVeil: Color = Color.Black.copy(alpha = 0.55f)
}

/** Il cerchio della X di una foto: a 5 dp dal bordo alto e da quello destro (F6B.16). */
private val PhotoRemoveInset: Dp = 5.dp

/** L'anteprima di un file sta a 6 dp dal bordo sinistro del riquadro (F6B.16). */
private val FilePreviewInset: Dp = 6.dp

/**
 * R6-C1 · A destra del nome di un file, il posto del cerchio della X ([PhotoRemoveInset] + 22 dp) e 4 dp d'aria: il nome,
 * anche su due righe, non passa sotto il cerchio. Un getter: legge [FluidComposerAttachmentDefaults], come [FilePreviewRadius].
 */
private val FileRemoveRoom: Dp get() = PhotoRemoveInset + FluidComposerAttachmentDefaults.RemoveDisc + 4.dp

/**
 * Il raggio dell'anteprima di un file, concentrico al riquadro (F8.34): [FluidComposerAttachmentDefaults.Radius] meno la
 * distanza dal suo bordo ([FilePreviewInset], la maggiore delle due: 6 dp a sinistra, 4 sopra e sotto), 4 dp. Prima 6.
 * Un getter e non un valore: le costanti di questo file si inizializzano prima dell'oggetto, che legge [PhotoRemoveOutset].
 */
private val FilePreviewRadius: Dp get() = FluidComposerAttachmentDefaults.Radius - FilePreviewInset

/**
 * La larghezza di una foto alta [FluidComposerAttachmentDefaults.Height] con le proporzioni [aspectRatio] (F8.34): null, o
 * un numero che non è una proporzione, dà il quadrato di prima; le altre stanno fra
 * [FluidComposerAttachmentDefaults.MinPhotoAspect] e [FluidComposerAttachmentDefaults.MaxPhotoAspect]. Pura.
 */
internal fun fluidComposerPhotoWidth(aspectRatio: Float?): Dp {
  val height = FluidComposerAttachmentDefaults.Height
  if (aspectRatio == null || !aspectRatio.isFinite() || aspectRatio <= 0f) return height
  return height * aspectRatio.coerceIn(FluidComposerAttachmentDefaults.MinPhotoAspect, FluidComposerAttachmentDefaults.MaxPhotoAspect)
}

/**
 * Quanto il bersaglio della X di una foto sporge dal riquadro, a destra e sopra (F8.27c, 28/11/2026). Il bersaglio è un
 * cerchio da 48 dp: sporgendo di 16 dp il suo centro sta 8 dp dentro l'angolo della foto, sulla diagonale. Così copre il
 * cerchio della X (centro a 16 dp dall'angolo, raggio 11: al più 22,3 dp dal centro del bersaglio, che ne ha 24) e resta
 * a 9,9 dp dal centro della foto (33,9 − 24). Un quadrato da 48 avrebbe preso l'angolo verso il centro (a 5,7 dp) e
 * voluto 20 dp di spazio a destra.
 */
private val PhotoRemoveOutset: Dp = 16.dp

/**
 * Lo spazio a destra della foto per il bersaglio della sua X ([PhotoRemoveOutset], F8.27c): il riquadro è largo la foto più
 * questo spazio, ma se il vassoio non ne ha abbastanza cede prima lo spazio e poi la foto, che resta intera finché ci
 * sta (con un `padding` il vassoio pieno stringeva la foto). Da destra a sinistra lo spazio sta a sinistra.
 */
private fun Modifier.photoRemoveRoom(): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val width = (placeable.width + PhotoRemoveOutset.roundToPx()).coerceIn(constraints.minWidth, constraints.maxWidth)
  layout(width, placeable.height, trayRoomLines() + photoSeenLines(width, placeable.width)) { placeable.placeRelative(0, 0) }
}

/**
 * F8.34c (30/11/2026): dove finisce la foto che si vede, dalla parte dello spazio della X ([FluidComposerTray.SeenRight];
 * da destra a sinistra [FluidComposerTray.SeenLeft]). Alla fine di una fila che scorre fino al bordo
 * (`fluidComposerTrayScroll`) quello spazio entra nel margine: l'ultima foto si ferma a 16 dp dal vetro come la prima
 * (sul Tab S9 erano 32: margine più spazio). Senza spazio (un vassoio stretto lo toglie) niente riga.
 */
private fun MeasureScope.photoSeenLines(width: Int, photo: Int): Map<AlignmentLine, Int> = when {
  width <= photo -> emptyMap()
  layoutDirection == LayoutDirection.Ltr -> mapOf(FluidComposerTray.SeenRight to photo)
  else -> mapOf(FluidComposerTray.SeenLeft to width - photo)
}

/**
 * F8.27c, scelta di Alessio (28/11/2026, B): **con gli allegati il campo è più alto**, così il cerchio della X di una foto,
 * che sporge di [PhotoRemoveOutset] sopra il riquadro, sta tutto nel vetro e si tocca anche sopra la foto (oltre il bordo
 * del vetro il campo non lascia passare il tocco). Il riquadro lo chiede con [FluidComposerTray.RoomAbove]: il campo porta
 * il margine alto del vassoio da 6 a 16 dp. Lo chiedono anche i file, perché con gli allegati il vassoio abbia sempre
 * la stessa altezza (una foto aggiunta dopo un documento non lo fa crescere di nuovo).
 */
private fun MeasureScope.trayRoomLines(): Map<AlignmentLine, Int> =
  if (composerAttachmentAsksTrayRoom) mapOf(FluidComposerTray.RoomAbove to -PhotoRemoveOutset.roundToPx()) else emptyMap()

/**
 * Solo per le prove (F8.27c): spento, il riquadro non chiede vetro sopra di sé, com'era prima della scelta B, e la stessa
 * build fa vedere il prima e il dopo. Le app non lo toccano.
 */
internal var composerAttachmentAsksTrayRoom: Boolean = true

/**
 * Un allegato del vassoio del composer **con la sua anteprima** (F6B.16): per una foto la foto nel riquadro (intera nelle
 * sue proporzioni con [aspectRatio], F8.34; senza, ritagliata nel quadrato), per gli altri file la miniatura accanto al nome. L'anteprima la dà l'app in [preview]: il composer non legge file. Con
 * `engine-viewer` è la miniatura vera di `FluidFileThumbnails` (F6C.17), con la sua cache:
 *
 * ```
 * val px = with(LocalDensity.current) { FluidComposerAttachmentDefaults.Height.roundToPx() }
 * FluidComposerAttachment("Pianta", onRemove = { … }, style = FluidComposerAttachmentStyle.Photo) {
 *   rememberFluidFileThumbnail(file, px)?.let { FluidFileThumbnailImage(it) }
 * }
 * ```
 *
 * **Una foto si vede nelle sue proporzioni** (F8.34, 29/11/2026), se l'app le dà in [aspectRatio]: alta 64 dp e larga quanto
 * serve (fra 48 e 128 dp), intera, come in Messaggi. Sul Tab S9 la foto del razzo (3:2) ritagliata nel quadrato «sembrava
 * schiacciata». L'app le sa prima della miniatura (le misure del file, MediaStore): passarle subito evita che il riquadro
 * nasca quadrato e si allarghi quando arriva l'anteprima. L'anteprima la riempie con `ContentScale.Crop`, che a proporzioni
 * giuste non taglia niente. Senza [aspectRatio] la foto resta il quadrato ritagliato di prima.
 *
 * **Margini e angoli concentrici** (F8.34): nel campo del composer il vassoio tiene 16 dp di vetro sopra e ai lati degli
 * allegati, e il riquadro ha il raggio di 26 − 16 = 10 dp ([FluidComposerAttachmentDefaults.Radius]); l'anteprima di un file
 * dentro il riquadro, a 6 dp dal suo bordo, ha 10 − 6 = 4 dp.
 *
 * Il tocco sul riquadro apre l'allegato ([onOpen]); senza [onOpen] non fa niente. **Toglierlo è solo della X**, che ha
 * sempre il suo bersaglio da 48 dp (F8.27b, 28/11/2026: prima, senza [onOpen], il tocco sul riquadro toglieva
 * l'allegato come la pillola di prima, e sul Tab S9 chi toccava la foto per aprirla la perdeva, nella scena «Messaggio»
 * della galleria). Finché l'anteprima non c'è il riquadro mostra il suo fondo.
 *
 * **Su una foto il bersaglio della X sta nell'angolo e sporge verso fuori** (F8.27c, 28/11/2026), come la X degli allegati
 * in Messaggi e in Mail: il cerchio della X resta dov'è (22 dp, a 5 dp dall'angolo in alto a destra), e il suo bersaglio è
 * un cerchio da 48 dp col centro 8 dp dentro l'angolo, sulla diagonale: dentro la foto prende solo l'angolo attorno alla
 * X, e il resto sta a destra e sopra il riquadro. Il centro della foto, e quasi tutta la foto, la aprono (il bersaglio
 * resta a 9,9 dp dal centro; la X disegnata arriva a 11,6). Prima il bersaglio era un quadrato da 48 dp tutto dentro la
 * miniatura da 64 e ne copriva il 56%, centro compreso: sul Tab S9 toccare la foto nel mezzo la toglieva. Perché il
 * riquadro accanto non entri nel bersaglio, **una foto occupa 16 dp in più a destra** (80 × 64 dp in tutto, e [modifier]
 * vale per tutti e 80): lo spazio vuoto che si vede dopo la foto è quello della X. **Alla fine di una fila che scorre
 * fino al bordo** (`fluidComposerTrayScroll`) quello spazio entra nel margine del vassoio: l'ultima foto si ferma a 16 dp
 * dal vetro come la prima, non a 32 (F8.34c, 30/11/2026, dopo la prova sul Tab S9; la foto lo dice con
 * `FluidComposerTray.SeenRight`). In un vassoio senza posto cede prima
 * quello spazio, poi la foto; un vassoio che può riempirsi conviene che scorra (`fluidComposerTrayScroll`, come quello
 * del composer dell'assistente). Sopra, il bersaglio esce dal riquadro
 * di 16 dp senza occupare spazio nella riga, e **il riquadro chiede al campo del composer quei 16 dp di vetro sopra di sé**
 * ([FluidComposerTray.RoomAbove]; scelta di Alessio, 28/11/2026, B): il vassoio passa da 6 a 16 dp sopra gli allegati e il
 * campo, con gli allegati, è 10 dp più alto. Così il cerchio della X sta tutto nel vetro e si tocca anche sopra la foto:
 * oltre il bordo del vetro il campo non lascia passare il tocco. Lo chiede anche un file, perché con gli allegati il
 * vassoio abbia sempre la stessa altezza. Il vassoio non deve ritagliare in alto (`horizontalScroll` lascia sporgere 30
 * dp, e va bene). Da destra a sinistra tutto si specchia.
 *
 * **Un documento ha la stessa X di una foto** (R6-C1, scelta di Alessio del 30/11/2026, come Messaggi di iOS): il cerchio
 * scuro con la X bianca nell'angolo in alto a destra del riquadro, lo stesso bersaglio da 48 dp che sporge di 16 dp a
 * destra e sopra, e quindi anche lui 16 dp in più a destra. Il nome si ferma prima del cerchio. Prima un documento aveva
 * una X nuda in fondo alla riga, col bersaglio dentro il riquadro.
 *
 * **Quando compare si fa vedere intero** (F6B.16, dopo le riprese sul tablet del 23 novembre 2026): chiede al vassoio
 * che lo tiene di scorrere finché il riquadro, con la sua X e col margine del vassoio attorno (16 dp, F8.34b), sta tutto
 * dentro. In una fila che scorre fino al bordo del vetro (`fluidComposerTrayScroll`) l'ultimo aggiunto si ferma così a
 * 16 dp dal bordo, come la fila ferma; per una foto i 16 dp si contano dalla foto, perché dalla parte della X il suo
 * spazio vuoto fa già da margine (F8.34c). Il vassoio dell'assistente scorre di lato
 * sotto il chip del modello: sul telefono il PDF appena aggiunto usciva a destra con la X, finché non si scorreva a mano.
 * Così l'ultimo allegato aggiunto è sempre quello in vista; un vassoio che non scorre non si muove.
 *
 * @param label il nome: scritto accanto a un file, letto da TalkBack per una foto.
 * @param removeDescription ciò che TalkBack dice della X: di serie (F8.53) «Togli <nome>» o «Remove <nome>», secondo la
 *   lingua del telefono.
 * @param aspectRatio (F8.34) le proporzioni di una foto, larghezza su altezza; null: il quadrato. Per un file non conta.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FluidComposerAttachment(
  label: String,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
  style: FluidComposerAttachmentStyle = FluidComposerAttachmentStyle.File,
  removeDescription: String = fluidLanguage().pick("Togli $label", "Remove $label"),
  onOpen: (() -> Unit)? = null,
  aspectRatio: Float? = null,
  preview: @Composable BoxScope.() -> Unit,
) {
  val shape = ContinuousCornerShape(FluidComposerAttachmentDefaults.Radius)
  val well = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
  val ink = MaterialTheme.colorScheme.onSurface
  // L'allegato appena aggiunto si porta in vista nel vassoio, X compresa: al primo fotogramma, quando il riquadro è
  // posato e il vassoio sa quanto è lungo. F8.34b: col margine del vassoio attorno ([PhotoRemoveOutset], 16 dp), perché in
  // una fila che scorre fino al bordo del vetro (`fluidComposerTrayScroll`) l'ultimo allegato si fermi a 16 dp dal bordo e
  // non sotto la curva. F8.34c: dalla parte della X una foto ha già il suo spazio vuoto (16 dp), che fa da margine: si porta
  // in vista fino al margine dalla foto che si vede, non dal suo spazio (prima si fermava a 32 dp dal bordo).
  val reveal = remember { BringIntoViewRequester() }
  val size = remember { IntArray(2) }
  val density = LocalDensity.current
  val direction = LocalLayoutDirection.current
  val photo = style == FluidComposerAttachmentStyle.Photo
  LaunchedEffect(reveal) {
    withFrameNanos { }
    val margin = with(density) { PhotoRemoveOutset.toPx() }
    // Lo spazio della X è largo quanto il margine ([photoRemoveRoom]); un vassoio stretto che lo toglie non scorre.
    val room = if (photo) margin else 0f
    val ltr = direction == LayoutDirection.Ltr
    reveal.bringIntoView(
      if (size[0] > 0) {
        Rect(-margin + if (ltr) 0f else room, 0f, size[0] + margin - if (ltr) room else 0f, size[1].toFloat())
      } else null,
    )
  }
  val root = modifier.bringIntoViewRequester(reveal).onSizeChanged { size[0] = it.width; size[1] = it.height }
  val tile = Modifier
    .height(FluidComposerAttachmentDefaults.Height)
    .clip(shape)
    .background(well)
    // F8.27b: il riquadro apre e basta; senza `onOpen` non prende il tocco (togliere è della X).
    .then(if (onOpen != null) Modifier.fluidPressable(onClick = onOpen, role = Role.Button, haptic = null) else Modifier)
    .semantics { contentDescription = label }
  when (style) {
    // F8.27c: la X non è più figlia della foto (che ritaglia anche il tocco ai suoi angoli tondi) ma le sta accanto,
    // sopra di lei, e il suo bersaglio (un cerchio da 48 dp) sporge di PhotoRemoveOutset a destra e sopra. Lo spazio a
    // destra è del riquadro (il vicino comincia dopo); quello sopra no. Il gruppo tiene insieme foto e X per TalkBack:
    // prima la foto, poi la X.
    FluidComposerAttachmentStyle.Photo -> Box(root.photoRemoveRoom().semantics { isTraversalGroup = true }) {
      // F8.34: alta 64 dp e larga nelle sue proporzioni (il quadrato senza [aspectRatio]).
      Box(tile.size(width = fluidComposerPhotoWidth(aspectRatio), height = FluidComposerAttachmentDefaults.Height)) {
        Box(Modifier.matchParentSize(), content = preview)
      }
      ComposerAttachmentCornerRemove(onRemove, removeDescription)
    }
    // R6-C1, scelta di Alessio del 30/11: un documento ha la stessa X di una foto, come Messaggi di iOS: il cerchio scuro con
    // la X bianca nell'angolo in alto a destra, e lo stesso bersaglio che sporge (prima una X nuda in fondo alla riga). Il
    // nome si ferma prima del cerchio ([FileRemoveRoom]).
    FluidComposerAttachmentStyle.File -> Box(root.photoRemoveRoom().semantics { isTraversalGroup = true }) {
      Row(tile.padding(start = FilePreviewInset, end = FileRemoveRoom), verticalAlignment = Alignment.CenterVertically) {
        Box(
          Modifier.size(FluidComposerAttachmentDefaults.FilePreviewWidth, FluidComposerAttachmentDefaults.FilePreviewHeight)
            .clip(ContinuousCornerShape(FilePreviewRadius)),
          content = preview,
        )
        Spacer(Modifier.width(8.dp))
        Text(
          label, Modifier.widthIn(max = FluidComposerAttachmentDefaults.FileLabelMaxWidth),
          style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
      }
      ComposerAttachmentCornerRemove(onRemove, removeDescription)
    }
  }
}

/**
 * La X nell'angolo di un allegato (F8.27c per le foto, R6-C1 anche per i documenti): il bersaglio da 48 dp, un cerchio che
 * sporge di [PhotoRemoveOutset] a destra e sopra, e dentro il cerchio scuro da 22 dp con la X bianca, a [PhotoRemoveInset]
 * dall'angolo del riquadro. Da destra a sinistra si specchia (`offset` segue la direzione).
 */
@Composable
private fun BoxScope.ComposerAttachmentCornerRemove(onRemove: () -> Unit, description: String) {
  ComposerAttachmentRemove(onRemove, description,
    Modifier.align(Alignment.TopEnd).offset(x = PhotoRemoveOutset, y = -PhotoRemoveOutset), touch = CircleShape) {
    // Il cerchio dov'era (a PhotoRemoveInset dall'angolo del riquadro): dall'angolo del bersaglio, che sta più in fuori.
    Box(
      Modifier.padding(top = PhotoRemoveOutset + PhotoRemoveInset, end = PhotoRemoveOutset + PhotoRemoveInset)
        .size(FluidComposerAttachmentDefaults.RemoveDisc)
        .background(FluidComposerAttachmentDefaults.RemoveVeil, FluidCapsuleShape),
      contentAlignment = Alignment.Center,
    ) { FluidIcon(FluidIcons.Close, null, tint = Color.White, size = FluidComposerAttachmentDefaults.RemoveGlyph) }
  }
}

/**
 * La X dell'allegato: un tasto con il suo bersaglio da 48 dp, l'unico modo di togliere l'allegato (F8.27b: prima, col
 * riquadro che toglieva, era solo un segno). Con [touch] il bersaglio ha quella sagoma (F8.27c: il cerchio della X di una
 * foto): il ritaglio sta prima del tocco, e vale anche per lui.
 */
@Composable
private fun ComposerAttachmentRemove(
  onRemove: () -> Unit,
  description: String,
  modifier: Modifier,
  touch: Shape? = null,
  glyph: @Composable () -> Unit,
) {
  Box(
    modifier
      .size(FluidComposerAttachmentDefaults.RemoveTarget)
      .then(if (touch != null) Modifier.clip(touch) else Modifier)
      .fluidPressable(onClick = onRemove, role = Role.Button, haptic = null)
      .clearAndSetSemantics {
        contentDescription = description
        role = Role.Button
        onClick { onRemove(); true }
      },
    contentAlignment = Alignment.TopEnd,
  ) { glyph() }
}
