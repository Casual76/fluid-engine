package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.editor.icons.AspectRatio
import dev.antigravity.fluidengine.editor.icons.Compare
import dev.antigravity.fluidengine.editor.icons.Crop
import dev.antigravity.fluidengine.editor.icons.CropLandscape
import dev.antigravity.fluidengine.editor.icons.CropPortrait
import dev.antigravity.fluidengine.editor.icons.Draw
import dev.antigravity.fluidengine.editor.icons.Flip
import dev.antigravity.fluidengine.editor.icons.InvertColors
import dev.antigravity.fluidengine.editor.icons.Rotate90DegreesCcw
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidBeforeAfter
import dev.antigravity.fluidengine.ui.fluid.FluidBeforeAfterLabels
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentTransition
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRulerDial
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.CleaningServices
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.DeleteSweep
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Redo
import dev.antigravity.fluidengine.ui.fluid.icons.Tune
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuButton
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront

/**
 * Le misure della testata e della barra in basso, dalle schermate di Foto in iOS 26 e 27 («Ritaglia» e «Regola»,
 * `sessioni/f8-2/riferimenti`, 1,132 px per punto): «Annulla» e «Fine» in alto ai lati; sotto, le capsule di vetro da
 * 44 pt (a sinistra annulla e ripristina, o specchio e rotazione; a destra le proporzioni e «•••») col titolo della
 * scheda in grigio al centro; in basso le schede in una capsula di vetro, con un triangolo sopra quella scelta.
 */
internal object EditorChromeLook {
  val Side = 16.dp
  val Row = 44.dp
  val RowGap = 8.dp
  val CapsuleIcon = 22.dp
  val RulerHeight = 48.dp
  val ControlsGap = 10.dp
  val ModeBarHeight = 58.dp
  val ModeItemWidth = 76.dp
  val ModeMarker = 5.dp
  val LabelMargin = 12.dp
  /** L'etichetta sopra la foto («ESPOSIZIONE»): grigia traslucida, come in Foto. */
  const val LabelScrim = 0.42f
  /** Il titolo della scheda in alto («REGOLA») e le scritte spente. */
  const val TitleInk = 0.5f
  /** Nel visore dei file: il posto della capsula in basso del visore (28 dp dal fondo, alta 48, piu' 8 di respiro). */
  val ViewerBottomRoom = 84.dp
}

/**
 * L'**editor delle foto**, come «Modifica» di Foto in iOS 26 (idea `ritaglia-e-regola`, F8.15): una pagina intera con
 * - in alto «Annulla» e «Fine»; sotto, annulla e ripristina (o, in «Ritaglia», specchio e rotazione di 90°), il titolo
 *   della scheda, le proporzioni, «Annota» se l'app la offre ([onMarkup]) e «•••» (Ripristina originale, il confronto
 *   a tendina);
 * - la foto: in «Regola» il ritaglio, e **tenendola premuta l'originale**; in «Ritaglia» la cornice con le maniglie (le
 *   proporzioni si rispettano), la foto che si sposta e si pizzica sotto, la rotazione a due dita;
 * - in «Regola» la **ruota delle regolazioni** (prima «Auto») e il righello col neutro; in «Ritaglia» il righello di
 *   «Raddrizza» (±45°) o la fila delle proporzioni;
 * - in basso le schede «Regola» e «Ritaglia».
 *
 * **Il dito resta nitido**: la foto si ricalcola a ogni fotogramma mentre il righello gira (lo shader AGSL da Android 13,
 * altrimenti il calcolo ridotto sulla CPU, e quello pieno quando il dito si ferma); niente si sfoca sotto il dito. Si
 * sfoca solo cio' che cambia da se': l'etichetta sopra la foto quando cambia regolazione, le icone delle capsule quando
 * cambia scheda.
 *
 * **L'originale resta**: l'editor non scrive niente. [onDone] da' la ricetta ([FluidImageEdit]); l'app salva un file
 * nuovo con [FluidImageEditorState.export] e, se vuole riaprire la modifica, tiene la ricetta ([FluidImageEdit.encode]).
 * [onCancel] arriva dopo la conferma «Annulla modifiche» se c'era qualcosa da perdere.
 *
 * Per il solo ritaglio passa uno stato da [rememberFluidImageCropperState].
 *
 * @param aspects le proporzioni offerte in «Ritaglia» (di serie quelle di Foto e il tondo).
 * @param onMarkup «Annota»: l'app salva la foto in PNG nella sua cache ([FluidImageEditorState.export] con
 *   [FluidImageExport.Format.Png]) e apre il disegno (`engine-ink`) su quell'URI: l'accordo con F8.16, un file PNG nella
 *   cache nei due versi. Null, niente tasto.
 */
@Composable
fun FluidImageEditor(
  state: FluidImageEditorState,
  onCancel: () -> Unit,
  onDone: (FluidImageEdit) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidImageEditorStrings = FluidImageEditorStrings.of(fluidLanguage()),
  aspects: List<FluidCropAspect> = FluidCropAspect.Presets,
  onMarkup: (() -> Unit)? = null,
  subjectSelector: FluidSubjectSelector? = null,
) = EditorScaffold(state, onCancel, onDone, modifier, strings, aspects, onMarkup, subjectSelector, embedded = false)

@Deprecated("Usa la firma con subjectSelector facoltativo.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidImageEditor(
  state: FluidImageEditorState,
  onCancel: () -> Unit,
  onDone: (FluidImageEdit) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidImageEditorStrings = FluidImageEditorStrings.of(fluidLanguage()),
  aspects: List<FluidCropAspect> = FluidCropAspect.Presets,
  onMarkup: (() -> Unit)? = null,
) = FluidImageEditor(state, onCancel, onDone, modifier, strings, aspects, onMarkup, subjectSelector = null)

/**
 * Il corpo dell'editor. [embedded]: dentro il visore dei file, che ha gia' indietro, il titolo e «Fine» (la riga di
 * «Annulla» e «Fine» non c'e', e in basso resta il posto della capsula del visore).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorScaffold(
  state: FluidImageEditorState,
  onCancel: () -> Unit,
  onDone: (FluidImageEdit) -> Unit,
  modifier: Modifier,
  strings: FluidImageEditorStrings,
  aspects: List<FluidCropAspect>,
  onMarkup: (() -> Unit)?,
  subjectSelector: FluidSubjectSelector? = null,
  embedded: Boolean,
) {
  val scheme = MaterialTheme.colorScheme
  val backdrop = rememberGlassBackdrop()
  val menu = rememberFluidMorphMenuState()
  val ns = rememberFluidGlassNamespace()
  var confirmDiscard by remember { mutableStateOf(false) }
  val cancel = {
    if (state.hasChanges) confirmDiscard = true else onCancel()
  }
  LaunchedEffect(state, subjectSelector, state.selectorUnavailableReason) {
    val autoAvailable = subjectSelector != null && state.selectorUnavailableReason == null
    if (!autoAvailable && state.selectionTool.isTap) {
      state.selectionTool = FluidSelectionTool.BrushAdd
    }
  }
  // R37 · E-110: Indietro è dell'editor solo nella pagina davanti (`LocalFluidRouteFront`): un pannello affiancato non
  // scelto, una pagina in movimento o coperta non lo prende alla pagina che si vede. Il gestore si spegne e si riaccende al
  // suo posto: un modale aperto dopo resta davanti anche quando la pagina dell'editor torna davanti.
  val front by LocalFluidRouteFront.current
  FluidBackHandler(enabled = front && (!embedded || state.aspectPanel || state.splitCompare)) {
    when {
      state.aspectPanel -> state.aspectPanel = false
      state.splitCompare -> state.splitCompare = false
      else -> cancel()
    }
  }
  Box(modifier.fillMaxSize()) {
    // Il fondo e' la sola cosa che il vetro della testata rifrange: la foto che cambia a ogni fotogramma non e' una
    // sorgente del vetro (F7: niente sorgenti a schermo intero sempre registrate). F7.24: e ha uno strato suo. La sorgente
    // si riregistra (e i cinque vetri ricatturano) ogni volta che si riregistra lo strato in cui sta: senza, la foto che
    // cambia a ogni valore del righello la trascinava con se' a ogni fotogramma.
    Box(Modifier.fillMaxSize().graphicsLayer().background(scheme.background).glassBackdropSource(backdrop))
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
      // R40 · E-212 (analogo a F8.62): `statusBarsPadding()` legge solo gli inset non ancora consumati; dentro
      // `FluidAdaptiveNavigation` (tablet con rail o in orizzontale con tab bar in alto) la barra di stato è consumata
      // dalla colonna padre e la pagina è rimessa a finestra intera, quindi valeva zero. Usiamo gli inset grezzi (anche
      // a barre nascoste) sommati alla fascia superiore (che in `FluidViewerSheet` è negativa per togliere la status bar
      // già fuori dal foglio: `.coerceAtLeast(0.dp)` va quindi applicato dopo la somma).
      val visibleStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
      val rawTopBand = FluidScreenDefaults.topBarHeight() - FluidScreenDefaults.ControlRowHeight - visibleStatusTop
      val statusTop = maxOf(
        WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding(),
        visibleStatusTop,
      )
      val topInset = (statusTop + rawTopBand).coerceAtLeast(0.dp)
      val bottomInset = maxOf(
        WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding(),
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
      )
      Column(Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)) {
        if (embedded) {
          Spacer(Modifier.height(EditorChromeLook.Row + EditorChromeLook.RowGap))
        } else {
          EditorTopBar(state, strings, onCancel = cancel, onDone = { onDone(state.edit) }, cancelSource = ns)
          Spacer(Modifier.height(EditorChromeLook.RowGap))
        }
        EditorSecondBar(state, strings, menu, backdrop, if (state.cropOnly) null else onMarkup)
        Box(Modifier.weight(1f).fillMaxWidth().testTag(FluidImageEditorTags.Photo)) {
          when {
            // R1: una foto che non si apre (il permesso scaduto, il file che arriva) ha «Riprova», come le cartelle dei file.
            state.loadError != null -> Column(
              Modifier.align(Alignment.Center),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(strings.loadFailed, color = scheme.onBackground.copy(alpha = EditorChromeLook.TitleInk))
              FluidButton(text = strings.retry, onClick = { state.retryLoad() }, style = FluidButtonStyle.Plain)
            }
            state.image == null -> Text(
              strings.loading, Modifier.align(Alignment.Center),
              color = scheme.onBackground.copy(alpha = EditorChromeLook.TitleInk),
            )
            state.splitCompare && state.mode == FluidEditorMode.Adjust -> EditorSplit(state, strings)
            else -> EditorPhoto(state, strings, subjectSelector = subjectSelector)
          }
          if (state.image != null && state.mode == FluidEditorMode.Adjust && !state.splitCompare) {
            EditorPhotoLabel(state, strings, Modifier.align(Alignment.BottomCenter).padding(bottom = EditorChromeLook.LabelMargin))
          } else if (state.image != null && state.mode == FluidEditorMode.Select) {
            EditorSelectStatusBanner(state, subjectSelector, Modifier.align(Alignment.BottomCenter).padding(bottom = EditorChromeLook.LabelMargin))
          }
        }
        Spacer(Modifier.height(EditorChromeLook.ControlsGap))
        Box(Modifier.fillMaxWidth().height(EditorStripLook.Item + EditorChromeLook.RulerHeight + EditorChromeLook.ControlsGap)) {
          when {
            state.mode == FluidEditorMode.Adjust -> Column {
              EditorAdjustStrip(state, strings)
              Spacer(Modifier.height(EditorChromeLook.ControlsGap))
              EditorAdjustRuler(state, strings)
            }
            state.mode == FluidEditorMode.Select -> EditorSelectControls(state, subjectSelector)
            state.aspectPanel -> EditorAspectPanel(state, strings, aspects, Modifier.align(Alignment.BottomCenter))
            else -> EditorStraighten(state, strings, Modifier.align(Alignment.BottomCenter))
          }
        }
        if (!state.cropOnly) {
          Spacer(Modifier.height(EditorChromeLook.ControlsGap))
          EditorModeBar(state, strings, subjectSelector, Modifier.align(Alignment.CenterHorizontally))
        }
        Spacer(Modifier.height(if (embedded) EditorChromeLook.ViewerBottomRoom else EditorChromeLook.ControlsGap))
      }
    }
    FluidMorphMenuHost(state = menu, backdrop = backdrop)
    FluidConfirmationDialog(
      visible = confirmDiscard,
      onDismissRequest = { confirmDiscard = false },
      source = FluidTransitionSource(FluidImageEditorTags.Cancel, ns),
      title = strings.discardTitle,
      actions = listOf(FluidAlertAction(strings.discard, onCancel, FluidAlertAction.Emphasis.Destructive)),
      cancelLabel = strings.keepEditing,
    )
  }
}

@Composable
private fun EditorTopBar(
  state: FluidImageEditorState, strings: FluidImageEditorStrings, onCancel: () -> Unit, onDone: () -> Unit,
  cancelSource: dev.antigravity.fluidengine.ui.fluid.FluidGlassNamespace,
) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = EditorChromeLook.Side).height(EditorChromeLook.Row),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FluidGlassButton(
      strings.cancel, onCancel,
      Modifier.testTag(FluidImageEditorTags.Cancel).fluidTransitionSource(FluidImageEditorTags.Cancel, cancelSource),
    )
    Spacer(Modifier.weight(1f))
    FluidGlassButton(
      strings.done, onDone, Modifier.testTag(FluidImageEditorTags.Done),
      enabled = state.isReady, style = FluidGlassButtonStyle.Prominent,
    )
  }
}

/** La seconda riga: le capsule di vetro e il titolo della scheda. Le icone che cambiano con la scheda si sfocano. */
@Composable
private fun EditorSecondBar(
  state: FluidImageEditorState, strings: FluidImageEditorStrings,
  menu: dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState,
  backdrop: GlassBackdropState, onMarkup: (() -> Unit)?,
) {
  val scheme = MaterialTheme.colorScheme
  val mode = state.mode
  val selectTitle = stringResource(R.string.fluid_editor_select)
  val invertLabel = stringResource(R.string.fluid_editor_select_invert)
  val clearLabel = stringResource(R.string.fluid_editor_select_clear)
  Box(Modifier.fillMaxWidth().padding(horizontal = EditorChromeLook.Side).height(EditorChromeLook.Row)) {
    Row(Modifier.align(Alignment.CenterStart).fluidGlass(FluidGlass.Regular, FluidCapsuleShape)) {
      FluidGlassContentTransition(mode, key = { it.id }) { m ->
        Row {
          when (m) {
            FluidEditorMode.Crop -> {
              CapsuleIcon(FluidIcons.Flip, strings.flip, FluidImageEditorTags.Flip, enabled = state.isReady) { state.flip() }
              CapsuleIcon(FluidIcons.Rotate90DegreesCcw, strings.rotate, FluidImageEditorTags.Rotate, enabled = state.isReady) {
                state.rotateLeft()
              }
            }
            FluidEditorMode.Select -> {
              CapsuleIcon(FluidIcons.Undo, strings.undo, FluidImageEditorTags.Undo, enabled = state.canUndoSelection) {
                state.undoSelection()
              }
              CapsuleIcon(FluidIcons.Redo, strings.redo, FluidImageEditorTags.Redo, enabled = state.canRedoSelection) {
                state.redoSelection()
              }
            }
            else -> {
              CapsuleIcon(FluidIcons.Undo, strings.undo, FluidImageEditorTags.Undo, enabled = state.canUndo) { state.undo() }
              CapsuleIcon(FluidIcons.Redo, strings.redo, FluidImageEditorTags.Redo, enabled = state.canRedo) { state.redo() }
            }
          }
        }
      }
    }
    Box(Modifier.align(Alignment.Center)) {
      when (mode) {
        FluidEditorMode.Crop -> {
          // Si legge solo «e' cambiata?»: la riga non si ricompone a ogni fotogramma mentre il dito sposta la foto (F8.15b).
          val changed by remember(state) { derivedStateOf { !state.edit.geometry.isIdentity } }
          Text(
            strings.reset.uppercase(),
            color = if (changed) scheme.primary else Color.Transparent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
              .testTag(FluidImageEditorTags.Reset)
              .fluidPressable(onClick = { state.resetGeometry() }, enabled = changed, role = Role.Button)
              .padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
        FluidEditorMode.Select -> {
          Text(
            selectTitle.uppercase(),
            color = scheme.onBackground.copy(alpha = EditorChromeLook.TitleInk),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
          )
        }
        else -> {
          Text(
            strings.adjust.uppercase(),
            color = scheme.onBackground.copy(alpha = EditorChromeLook.TitleInk),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
          )
        }
      }
    }
    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
      if (onMarkup != null || mode == FluidEditorMode.Crop || mode == FluidEditorMode.Select) {
        Row(Modifier.fluidGlass(FluidGlass.Regular, FluidCapsuleShape)) {
          if (mode == FluidEditorMode.Crop) {
            CapsuleIcon(FluidIcons.AspectRatio, strings.aspect, FluidImageEditorTags.Aspect, enabled = state.isReady,
              selected = state.aspectPanel) { state.aspectPanel = !state.aspectPanel }
          } else if (mode == FluidEditorMode.Select) {
            CapsuleIcon(FluidIcons.InvertColors, invertLabel, FluidImageEditorTags.SelectInvert, enabled = state.isReady) {
              state.invertSelection()
            }
            CapsuleIcon(FluidIcons.DeleteSweep, clearLabel, FluidImageEditorTags.SelectClear, enabled = state.hasSelection) {
              state.clearSelection()
            }
          }
          if (onMarkup != null) CapsuleIcon(FluidIcons.Draw, strings.markup, "fluid-editor:annota", state.isReady) { onMarkup() }
        }
        Spacer(Modifier.width(8.dp))
      }
      FluidMorphMenuButton(
        state = menu,
        actions = {
          buildList {
            if (state.mode == FluidEditorMode.Adjust) {
              add(FluidContextAction(if (state.splitCompare) strings.splitCompareOff else strings.splitCompare, FluidIcons.Compare) {
                state.splitCompare = !state.splitCompare
              })
            }
            add(FluidContextAction(strings.revert, destructive = true, enabled = !state.edit.isOriginal, startsSection = true) {
              state.revertToOriginal()
            })
          }
        },
        onClick = {},
        icon = FluidIcons.MoreHoriz,
        backdrop = backdrop,
        opensOnTap = true,
        modifier = Modifier.testTag(FluidImageEditorTags.More),
      )
    }
  }
}

/**
 * Un tasto dentro una capsula di vetro: 44 dp, l'icona a 22.
 *
 * R38 · MG-18 (D6): [selected] è `null` sui comandi d'azione (Annulla, Ripristina, Ruota, Specchia, Annota, Inverti,
 * Cancella), che così espongono solo `Role.Button`, etichetta, azione e stato abilitato/disabilitato senza proprietà
 * `Selected` né `ToggleableState`. Sulle scelte reali e sul pannello proporzioni [selected] vale `true` o `false`.
 */
@Composable
private fun CapsuleIcon(
  icon: ImageVector, label: String, tag: String, enabled: Boolean, selected: Boolean? = null, onClick: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Box(
    Modifier
      .size(EditorChromeLook.Row)
      .testTag(tag)
      .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button)
      .semantics {
        contentDescription = label
        if (selected != null) this.selected = selected
      },
    contentAlignment = Alignment.Center,
  ) {
    FluidIcon(
      icon, null, size = EditorChromeLook.CapsuleIcon,
      tint = when {
        !enabled -> scheme.onBackground.copy(alpha = 0.3f)
        selected == true -> scheme.primary
        else -> scheme.onBackground
      },
    )
  }
}

/**
 * L'etichetta sopra la foto: il nome della regolazione al centro della ruota, o «ORIGINALE» mentre si tiene premuto.
 * Cambia da se' (la decide la ruota, non il dito sull'etichetta): entra sfocata.
 */
@Composable
private fun EditorPhotoLabel(state: FluidImageEditorState, strings: FluidImageEditorStrings, modifier: Modifier) {
  val text = when {
    state.showingOriginal -> strings.original
    state.selected == null -> strings.auto
    else -> strings.adjustmentName(state.selected!!)
  }.uppercase()
  Box(
    modifier
      .testTag(FluidImageEditorTags.Label)
      .background(Color.Black.copy(alpha = EditorChromeLook.LabelScrim), FluidCapsuleShape)
      .padding(horizontal = 10.dp, vertical = 4.dp),
  ) {
    FluidGlassContentTransition(text) { t ->
      Text(t, color = Color.White, style = FluidTextStyles.uppercaseCaption)
    }
  }
}

/** Il righello di «Raddrizza»: ±45°, il neutro attira, la cornice resta dentro la foto. */
@Composable
private fun EditorStraighten(state: FluidImageEditorState, strings: FluidImageEditorStrings, modifier: Modifier) {
  // L'angolo come lambda (F8.15c): ne' spostare la foto ne' girare il righello ricompongono questa parte.
  FluidRulerDial(
    value = { state.edit.geometry.angle },
    onValueChange = { v ->
      if (!state.interacting) state.beginGesture()
      state.setStraighten(v)
    },
    valueRange = -45f..45f,
    step = 1f,
    majorEvery = 10,
    neutralValue = 0f,
    onValueChangeFinished = { state.endGesture() },
    valueText = { strings.degrees(it) },
    contentDescription = strings.straighten,
    modifier = modifier.testTag(FluidImageEditorTags.Straighten),
  )
}

/** La fila delle proporzioni, come in Foto: i due tasti verticale e orizzontale, poi i nomi; quello scelto in grigio. */
@Composable
private fun EditorAspectPanel(
  state: FluidImageEditorState, strings: FluidImageEditorStrings, aspects: List<FluidCropAspect>, modifier: Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  // Solo le proporzioni e le rotazioni di 90°: il resto della ricetta cambia a ogni fotogramma dei gesti (F8.15b).
  val g by remember(state) { derivedStateOf { state.edit.geometry.let { FluidCropGeometry(it.quarterTurns, aspect = it.aspect) } } }
  val size = state.sourceSize
  val ratio = size?.let { (w, h) -> g.orientedSize(w, h).let { (ow, oh) -> ow.toFloat() / oh } } ?: 1f
  val canTurn = !g.aspect.isFreeform && g.aspect.width != g.aspect.height
  val portrait = g.aspect.isPortrait(ratio)
  Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      CapsuleIcon(FluidIcons.CropPortrait, strings.portrait, FluidImageEditorTags.aspect("verticale"), canTurn, portrait) {
        state.setAspectPortrait(true)
      }
      CapsuleIcon(FluidIcons.CropLandscape, strings.landscape, FluidImageEditorTags.aspect("orizzontale"), canTurn, !portrait) {
        state.setAspectPortrait(false)
      }
    }
    Spacer(Modifier.height(8.dp))
    val list = rememberLazyListState()
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(6.dp),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = EditorChromeLook.Side)) {
      items(aspects, key = { it.id }) { a ->
        val chosen = a.width == g.aspect.width && a.height == g.aspect.height && a.round == g.aspect.round ||
          (a.width > 0 && a.width == g.aspect.height && a.height == g.aspect.width && a.round == g.aspect.round)
        Text(
          strings.aspectName(a).uppercase(),
          color = if (chosen) scheme.onBackground else scheme.onBackground.copy(alpha = 0.55f),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .testTag(FluidImageEditorTags.aspect(a.id))
            .background(if (chosen) scheme.onBackground.copy(alpha = 0.12f) else Color.Transparent, FluidCapsuleShape)
            .fluidPressable(onClick = { state.setAspect(if (!portrait == (a.width >= a.height) || a.width <= 0) a else a.rotated()) },
              role = Role.Button)
            .semantics { selected = chosen }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }
  }
}

/** R38 · P-34 · Messaggio di stato / indisponibilità sopra la foto in modalità «Seleziona». */
@Composable
private fun EditorSelectStatusBanner(
  state: FluidImageEditorState,
  subjectSelector: FluidSubjectSelector?,
  modifier: Modifier,
) {
  val text = when {
    state.isPreparingSubject -> stringResource(R.string.fluid_editor_select_preparing)
    state.isSelectingSubject -> stringResource(R.string.fluid_editor_select_working)
    state.selectorUnavailableReason == FluidSubjectSelectorException.Reason.ModelMissing ->
      stringResource(R.string.fluid_editor_select_unavailable_missing)
    state.selectorUnavailableReason == FluidSubjectSelectorException.Reason.ModelCorrupted ->
      stringResource(R.string.fluid_editor_select_unavailable_corrupted)
    state.selectorUnavailableReason == FluidSubjectSelectorException.Reason.LowMemory ->
      stringResource(R.string.fluid_editor_select_unavailable_memory)
    state.selectorUnavailableReason != null ->
      stringResource(R.string.fluid_editor_select_unavailable_generic)
    state.subjectLimitReached -> stringResource(R.string.fluid_editor_select_limit_reached)
    subjectSelector != null && state.selectionTool.isTap -> stringResource(R.string.fluid_editor_select_tap_hint)
    else -> null
  } ?: return
  Box(
    modifier
      .testTag(FluidImageEditorTags.SelectStatus)
      .background(Color.Black.copy(alpha = EditorChromeLook.LabelScrim), FluidCapsuleShape)
      .padding(horizontal = 12.dp, vertical = 5.dp),
  ) {
    Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
  }
}

/** R38 · P-34 · I controlli in basso della scheda «Seleziona»: strumenti di selezione e righello del pennello. */
@Composable
private fun EditorSelectControls(
  state: FluidImageEditorState,
  subjectSelector: FluidSubjectSelector?,
) {
  val autoAvailable = subjectSelector != null && state.selectorUnavailableReason == null
  val minBrush = EditorSelectionLayer.MinBrushFraction
  val maxBrush = EditorSelectionLayer.MaxBrushFraction
  val brushSizeDesc = stringResource(R.string.fluid_editor_select_brush_size)
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = EditorChromeLook.Side),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.height(EditorStripLook.Item),
    ) {
      if (autoAvailable) {
        item(key = FluidSelectionTool.TapAdd.id) {
          SelectToolChip(
            icon = FluidIcons.AutoAwesome,
            label = stringResource(R.string.fluid_editor_select_short_tap),
            contentDesc = stringResource(R.string.fluid_editor_select_tap_subject),
            tag = FluidImageEditorTags.SelectTapAdd,
            selected = state.selectionTool == FluidSelectionTool.TapAdd,
          ) { state.selectionTool = FluidSelectionTool.TapAdd }
        }
        item(key = FluidSelectionTool.TapSubtract.id) {
          SelectToolChip(
            icon = FluidIcons.Close,
            label = stringResource(R.string.fluid_editor_select_short_exclude),
            contentDesc = stringResource(R.string.fluid_editor_select_tap_exclude),
            tag = FluidImageEditorTags.SelectTapSubtract,
            selected = state.selectionTool == FluidSelectionTool.TapSubtract,
          ) { state.selectionTool = FluidSelectionTool.TapSubtract }
        }
      }
      item(key = FluidSelectionTool.BrushAdd.id) {
        SelectToolChip(
          icon = FluidIcons.Draw,
          label = stringResource(R.string.fluid_editor_select_short_add),
          contentDesc = stringResource(R.string.fluid_editor_select_brush_add),
          tag = FluidImageEditorTags.SelectBrushAdd,
          selected = state.selectionTool == FluidSelectionTool.BrushAdd,
        ) { state.selectionTool = FluidSelectionTool.BrushAdd }
      }
      item(key = FluidSelectionTool.BrushSubtract.id) {
        SelectToolChip(
          icon = FluidIcons.CleaningServices,
          label = stringResource(R.string.fluid_editor_select_short_remove),
          contentDesc = stringResource(R.string.fluid_editor_select_brush_subtract),
          tag = FluidImageEditorTags.SelectBrushSubtract,
          selected = state.selectionTool == FluidSelectionTool.BrushSubtract,
        ) { state.selectionTool = FluidSelectionTool.BrushSubtract }
      }
    }
    Spacer(Modifier.height(EditorChromeLook.ControlsGap))
    Box(Modifier.fillMaxWidth().height(EditorChromeLook.RulerHeight), contentAlignment = Alignment.BottomCenter) {
      if (state.selectionTool.isBrush) {
        FluidRulerDial(
          value = { ((state.brushSize - minBrush) / (maxBrush - minBrush) * 99f + 1f).coerceIn(1f, 100f) },
          onValueChange = { v ->
            val frac = minBrush + ((v - 1f) / 99f).coerceIn(0f, 1f) * (maxBrush - minBrush)
            state.brushSize = frac
          },
          valueRange = 1f..100f,
          step = 1f,
          majorEvery = 10,
          neutralValue = 25f,
          onValueChangeFinished = {},
          valueText = { "${it.roundToInt()}%" },
          contentDescription = brushSizeDesc,
          modifier = Modifier.testTag(FluidImageEditorTags.SelectBrushSize),
        )
      } else {
        Text(
          text = stringResource(
            if (state.selectionTool == FluidSelectionTool.TapSubtract) R.string.fluid_editor_select_tap_exclude
            else R.string.fluid_editor_select_tap_hint,
          ),
          color = MaterialTheme.colorScheme.onBackground.copy(alpha = EditorChromeLook.TitleInk),
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.align(Alignment.Center),
        )
      }
    }
  }
}

@Composable
private fun SelectToolChip(
  icon: ImageVector,
  label: String,
  contentDesc: String,
  tag: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val ink = if (selected) scheme.primary else scheme.onBackground.copy(alpha = 0.72f)
  Row(
    Modifier
      .testTag(tag)
      .background(if (selected) scheme.primary.copy(alpha = 0.14f) else scheme.onBackground.copy(alpha = 0.06f), FluidCapsuleShape)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .semantics(mergeDescendants = true) {
        contentDescription = contentDesc
        this.selected = selected
      }
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    FluidIcon(icon, null, size = 18.dp, tint = ink)
    Text(label, color = ink, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
  }
}

/** Le schede in basso: «Regola», «Ritaglia» e «Seleziona», in una capsula di vetro; un triangolo nell'accento sopra quella scelta. */
@Composable
private fun EditorModeBar(
  state: FluidImageEditorState,
  strings: FluidImageEditorStrings,
  subjectSelector: FluidSubjectSelector?,
  modifier: Modifier,
) {
  val selectLabel = stringResource(R.string.fluid_editor_select)
  Row(
    modifier.height(EditorChromeLook.ModeBarHeight).fluidGlass(FluidGlass.Regular, FluidCapsuleShape)
      .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ModeItem(state, FluidEditorMode.Adjust, FluidIcons.Tune, strings.adjust, FluidImageEditorTags.ModeAdjust, subjectSelector)
    ModeItem(state, FluidEditorMode.Crop, FluidIcons.Crop, strings.crop, FluidImageEditorTags.ModeCrop, subjectSelector)
    ModeItem(state, FluidEditorMode.Select, FluidIcons.AutoAwesome, selectLabel, FluidImageEditorTags.ModeSelect, subjectSelector)
  }
}

@Composable
private fun ModeItem(
  state: FluidImageEditorState,
  mode: FluidEditorMode,
  icon: ImageVector,
  label: String,
  tag: String,
  subjectSelector: FluidSubjectSelector?,
) {
  val scheme = MaterialTheme.colorScheme
  val chosen = state.mode == mode
  val ink = if (chosen) scheme.onBackground else scheme.onBackground.copy(alpha = 0.55f)
  val accent = scheme.primary
  Column(
    Modifier
      .width(EditorChromeLook.ModeItemWidth)
      .testTag(tag)
      .fluidPressable(onClick = {
        state.mode = mode
        state.aspectPanel = false
        if (mode != FluidEditorMode.Adjust) state.splitCompare = false
        if (mode == FluidEditorMode.Select) {
          val autoAvailable = subjectSelector != null && state.selectorUnavailableReason == null
          if (!autoAvailable && state.selectionTool.isTap) {
            state.selectionTool = FluidSelectionTool.BrushAdd
          }
        }
      }, role = Role.Tab)
      .semantics(mergeDescendants = true) { selected = chosen }
      .drawBehind {
        if (chosen) {
          val s = EditorChromeLook.ModeMarker.toPx()
          val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width / 2 - s, 0f)
            lineTo(size.width / 2 + s, 0f)
            lineTo(size.width / 2, s)
            close()
          }
          drawPath(path, accent)
        }
      }
      .padding(vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    FluidIcon(icon, null, tint = ink, size = 22.dp)
    Text(label, color = ink, style = MaterialTheme.typography.labelSmall, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal)
  }
}

/**
 * Il confronto a tendina dentro l'editor: la stessa cornice, a sinistra senza regolazioni e a destra con. La foto la
 * disegna [EditorFlatPhoto]; la tendina e' [FluidBeforeAfter] di engine-ui.
 */
@Composable
private fun EditorSplit(state: FluidImageEditorState, strings: FluidImageEditorStrings) {
  val img = state.image ?: return
  BoxWithConstraints(Modifier.fillMaxSize().testTag(FluidImageEditorTags.Split)) {
    val density = LocalDensity.current
    val w = constraints.maxWidth.toFloat()
    val h = constraints.maxHeight.toFloat()
    // La geometria sola: il righello delle regolazioni non ricompone la tendina (F8.15b).
    val g by remember(state) { derivedStateOf { state.edit.geometry } }
    val (ow, oh) = g.orientedSize(img.width, img.height)
    val view = CropMath.fit(ScreenRect(0f, 0f, w, h), 0f, 0f, g, ow, oh)
    val frame = CropMath.frame(view, g, ow, oh)
    Box(
      Modifier
        .offset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
        .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() }),
    ) {
      FluidBeforeAfter(
        before = { EditorFlatPhoto(state, img, view, frame, adjusted = false) },
        after = { EditorFlatPhoto(state, img, view, frame, adjusted = true) },
        labels = FluidBeforeAfterLabels(before = strings.original, after = strings.edited),
      )
    }
  }
}

/** La foto ritagliata, con o senza regolazioni, nel riquadro della cornice (per la tendina). */
@Composable
private fun EditorFlatPhoto(state: FluidImageEditorState, img: EditorImage, view: CropView, frame: ScreenRect, adjusted: Boolean) {
  val shader = if (adjusted) rememberAdjustShader(img) else null
  val cpu = if (adjusted && shader == null) rememberCpuPreview(state, img) else null
  val holder = remember { FlatHolder() }
  Box(
    Modifier.fillMaxSize().drawBehind {
      val g = state.edit.geometry
      CropMath.matrix(view, g, g.sourceToOriented(img.width, img.height), holder.values)
      holder.matrix.setValues(holder.values)
      drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        nc.save()
        nc.translate(-frame.left, -frame.top)
        nc.concat(holder.matrix)
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          shader.update(state.edit.adjustments, img.toOutputFraction(g), img.sharpRadius(g))
          shader.draw(nc)
        } else {
          val bitmap = cpu?.value
          if (bitmap != null && adjusted) {
            nc.scale(img.width.toFloat() / bitmap.width, img.height.toFloat() / bitmap.height)
            nc.drawBitmap(bitmap, 0f, 0f, holder.paint)
          } else {
            nc.drawBitmap(img.preview, 0f, 0f, holder.paint)
          }
        }
        nc.restore()
      }
    },
  )
}

private class FlatHolder {
  val values = FloatArray(9)
  val matrix = Matrix()
  val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
}

/** Lo shader dell'anteprima per [img], da Android 13 (null sotto, o se lo shader non si compila). */
@Composable
internal fun rememberAdjustShader(img: EditorImage): AdjustShader? = remember(img) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && EditorRendering.gpuAllowed) {
    runCatching { AdjustShader(img.preview, img.definitionBitmap) }.getOrNull()
  } else null
}

/**
 * L'anteprima della CPU per [img]: ridotta mentre il dito muove ([EditorRendering.CpuMovingScale]), piena quando si
 * ferma. Il calcolo e' fuori dal thread principale; un valore nuovo scarta quello vecchio a meta'.
 */
@Composable
internal fun rememberCpuPreview(state: FluidImageEditorState, img: EditorImage): androidx.compose.runtime.State<Bitmap?> {
  val out = remember(img) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(img) {
    snapshotFlow {
      val e = state.edit
      val needsGeometry = e.adjustments[FluidAdjustment.Vignette] != 0f || e.adjustments[FluidAdjustment.Sharpness] != 0f
      Triple(e.adjustments, if (needsGeometry) e.geometry else null, state.interacting)
    }.collectLatest { (adjustments, geometry, moving) ->
      out.value = if (adjustments.isNeutral) null
      else EditorCompute.renderPreview(img, adjustments, geometry ?: state.edit.geometry,
        if (moving) EditorRendering.CpuMovingScale else 1f)
    }
  }
  return out
}
