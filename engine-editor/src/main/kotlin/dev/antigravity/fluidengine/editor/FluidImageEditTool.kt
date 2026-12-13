package dev.antigravity.fluidengine.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope

/**
 * Il legame fra il visore dei file e l'editor: tiene lo stato dell'editor aperto, cosi' «Fine» del visore sa che
 * ricetta dare all'app. Uno per visore, con [rememberFluidImageEditTool].
 */
@Stable
class FluidImageEditTool internal constructor() {
  /** Lo stato dell'editor aperto nel visore, o null se lo strumento e' chiuso. */
  var state: FluidImageEditorState? by mutableStateOf(null)
    internal set
}

/** Il legame per un visore dei file. */
@Composable
fun rememberFluidImageEditTool(): FluidImageEditTool = remember { FluidImageEditTool() }

/**
 * **«Modifica» come strumento del visore dei file** (la scheda dell'idea: il visore ha il posto per gli strumenti). Il
 * tasto compare nella capsula in basso del visore; scelto, la pagina diventa l'editor (la sua seconda riga, la foto, la
 * ruota o la cornice, le schede) e la capsula del visore tiene «Fine». **«Fine» chiama [onDone]** con la ricetta;
 * indietro chiude lo strumento senza salvare, come «Annulla».
 *
 * ```kotlin
 * val edit = rememberFluidImageEditTool()
 * FluidFileViewer(count, content = …, tools = {
 *   if (isPhoto(current)) fluidImageEditTool(edit, source = { i -> FluidEditorSource.uri(files[i].uri) }) { i, ricetta ->
 *     scope.launch { edit.state?.export(nuovoFile(i)) }   // un file nuovo: l'originale resta
 *   }
 * }, onPageChange = { current = it })
 * ```
 *
 * @param source la foto della pagina [index]; null se la pagina non e' una foto (lo strumento non si apre).
 * @param initial la ricetta di **partenza** della pagina, di serie la foto com'e': `hasChanges`, «Ripristina originale»
 *   e la conferma di «Annulla» si misurano su questa.
 * @param label il nome del tasto; di serie (F8.53) nella lingua del processo: «Modifica» in italiano, «Edit» in inglese.
 * @param strings le parole dell'editor; di serie (F8.53) quelle della lingua del processo ([FluidImageEditorStrings.of]).
 */
fun FluidViewerToolsScope.fluidImageEditTool(
  tool: FluidImageEditTool,
  source: (index: Int) -> FluidEditorSource?,
  initial: (index: Int) -> FluidImageEdit = { FluidImageEdit.Original },
  label: String = FluidLanguage.current.pick("Modifica", "Edit"),
  strings: FluidImageEditorStrings = FluidImageEditorStrings.of(FluidLanguage.current),
  aspects: List<FluidCropAspect> = FluidCropAspect.Presets,
  id: String = "fluid-image-edit",
  onDone: (index: Int, edit: FluidImageEdit) -> Unit,
): Unit = fluidImageEditTool(tool, source, initial, { null }, label, strings, aspects, id, onDone)

/**
 * **«Modifica» che riapre una modifica dov'era** (R37, E-109): come la forma di prima, con [resume] per la ricetta della
 * sessione di prima **di ogni foto**. [initial] resta la ricetta di partenza (di serie la foto com'e'), quindi `hasChanges`,
 * «Ripristina originale» e la conferma di «Annulla» dicono la verita'; [resume] e' quello che l'editor mostra all'apertura.
 * Come in [rememberFluidImageEditorState], [resume] vale **solo alla prima composizione con quella foto**: dopo una
 * ricreazione vale lo stato salvato, cioe' il lavoro fatto nel frattempo.
 *
 * Come [initial], [resume] e' **per pagina**: il visore la chiama con l'indice della pagina davanti, nello stesso momento
 * in cui chiama [initial] (quando «Modifica» si apre su quella pagina). L'app dice quale ricetta ha ogni foto, e una foto
 * senza ricetta (null) si apre da [initial]:
 *
 * ```kotlin
 * fluidImageEditTool(edit, source = { i -> FluidEditorSource.uri(files[i].uri) },
 *   resume = { i -> ricette[files[i].id] }) { i, nuova -> … }
 * ```
 *
 * @param resume la ricetta con cui riaprire la modifica della pagina [index]; null (di serie, per ogni pagina) apre da
 *   [initial], come la forma di prima.
 */
fun FluidViewerToolsScope.fluidImageEditTool(
  tool: FluidImageEditTool,
  source: (index: Int) -> FluidEditorSource?,
  initial: (index: Int) -> FluidImageEdit = { FluidImageEdit.Original },
  resume: (index: Int) -> FluidImageEdit? = { null },
  label: String = FluidLanguage.current.pick("Modifica", "Edit"),
  strings: FluidImageEditorStrings = FluidImageEditorStrings.of(FluidLanguage.current),
  aspects: List<FluidCropAspect> = FluidCropAspect.Presets,
  id: String = "fluid-image-edit",
  onDone: (index: Int, edit: FluidImageEdit) -> Unit,
) {
  tool(
    id = id,
    icon = FluidIcons.Edit,
    label = label,
    onDone = { index -> tool.state?.let { onDone(index, it.edit) } },
  ) { index ->
    val src = source(index) ?: return@tool
    // `initial` e `resume` si chiamano insieme, con lo stesso indice, quando lo strumento si apre su questa pagina.
    EditToolBody(tool, src, initial(index), resume(index), strings, aspects)
  }
}

@Composable
private fun EditToolBody(
  tool: FluidImageEditTool, source: FluidEditorSource, initial: FluidImageEdit, resume: FluidImageEdit?,
  strings: FluidImageEditorStrings, aspects: List<FluidCropAspect>,
) {
  val state = rememberFluidImageEditorState(source, initial, resume)
  DisposableEffect(state) {
    tool.state = state
    onDispose { if (tool.state === state) tool.state = null }
  }
  EditorScaffold(state, onCancel = {}, onDone = {}, modifier = Modifier, strings = strings, aspects = aspects,
    onMarkup = null, subjectSelector = null, embedded = true)
}
