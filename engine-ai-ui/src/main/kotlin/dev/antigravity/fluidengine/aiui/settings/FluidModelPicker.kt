package dev.antigravity.fluidengine.aiui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.aiui.strings.fluidFormat
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidItemSpacing
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidListRow

/** Il nome di un modello per una riga delle impostazioni: dal catalogo se c'e', l'id altrimenti. */
fun ModelCatalogue?.fluidSummary(id: String?, strings: FluidAiSettingsStrings): String {
  if (id == null) return strings.modelAsChat
  val model = this?.chat?.firstOrNull { it.id == id } ?: this?.stt?.firstOrNull { it.id == id } ?: return id
  return if (model.free) "${model.displayName} · ${strings.metaFree}" else model.displayName
}

/** Un modello in una riga: nome, id, contesto, prezzo se esiste, cosa sa fare. */
@Composable
private fun ModelRow(
  model: ModelInfo,
  selected: Boolean,
  extra: String?,
  strings: FluidAiSettingsStrings,
  onClick: () -> Unit,
  badge: (@Composable () -> Unit)? = null,
  /** P-72 · Il marchio del modello: a inizio riga, e la spunta della scelta passa in coda. */
  brand: (@Composable () -> Unit)? = null,
) {
  // F8.53: i prezzi con la Locale delle frasi dell'engine («0,30 $» in italiano, «0.30 $» in inglese).
  val locale = fluidFormatLocale()
  val meta = buildList {
    FluidModelText.contextLabel(model.contextWindow)?.let { add(fluidFormat(strings.metaContext, it)) }
    if (model.kind != ModelKind.STT && model.pricePromptPerM != null) add(fluidFormat(strings.metaPrice, FluidModelText.priceLabel(model.pricePromptPerM, locale), FluidModelText.priceLabel(model.priceCompletionPerM, locale)))
    if (model.kind != ModelKind.STT && model.free) add(strings.metaFree)
    if (model.supportsReasoning) add(strings.metaReasons)
    if (model.supportsVision) add(strings.metaSees)
    if (model.supportsDocuments) add(strings.metaPdf)
    extra?.let { add(it) }
  }.joinToString(" · ")
  if (brand != null) {
    FluidListRow(
      title = model.displayName,
      subtitle = if (model.id == model.displayName) meta else "${model.id}${if (meta.isNotEmpty()) " · $meta" else ""}",
      onClick = onClick,
      leading = { FluidAiBrandTile(brand) },
      leadingTile = false,
      badge = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          badge?.invoke()
          FluidCheckSlot(selected, strings)
        }
      },
    )
    return
  }
  FluidListRow(
    title = model.displayName,
    subtitle = if (model.id == model.displayName) meta else "${model.id}${if (meta.isNotEmpty()) " · $meta" else ""}",
    onClick = onClick,
    leading = if (selected) {
      { FluidIcon(FluidIcons.Check, contentDescription = strings.chosen, tint = MaterialTheme.colorScheme.primary) }
    } else {
      null
    },
    badge = badge,
  )
}

/**
 * Il picker dei modelli, **nel vetro dell'engine** (`FluidGlassModalPortal`, un foglio): per Groq e
 * Gemini un elenco col preferito in testa; per OpenRouter ricerca, filtri (gli strumenti sono
 * obbligatori), sezioni Consigliati / Gratuiti / Tutti, e fino a due riserve per la chat.
 *
 * E' il picker di ClasseViva e PampAI (identici); FluidWeather aveva lo stesso in un suo foglio nero
 * (`BlackSheet`) e senza il filtro "Vede", che qui c'e'. Dichiaralo **sempre**, mai dentro un `let`:
 * smontarlo alla chiusura toglie l'animazione di uscita, e il portale con `item` e' fatto per questo
 * (le lambda composable sono contenitori mutabili: alla chiusura le catture sono gia' null).
 *
 * @param request cosa si sta scegliendo; null lo chiude.
 * @param selectedModel il modello oggi scelto per quella richiesta.
 * @param fallbacks le riserve di OpenRouter, e [onFallbacks] per cambiarle.
 */
@Composable
fun FluidModelPickerPortal(
  request: FluidModelPickRequest?,
  catalogues: Map<ProviderId, ModelCatalogue>,
  selectedModel: (FluidModelPickRequest) -> String?,
  fallbacks: List<String>,
  onSelect: (FluidModelPickRequest, String) -> Unit,
  onFallbacks: (List<String>) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  /** P-72 · Il marchio di ogni modello nelle righe ([FluidAiBrands.model]); di serie nessuno. */
  brands: FluidAiBrands = FluidAiBrands.None,
) {
  FluidGlassModalPortal(
    item = request,
    onDismissRequest = onDismiss,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = request?.let { pickerTitle(it, strings) },
  ) { current ->
    val catalogue = catalogues[current.provider] ?: ModelCatalogue(emptyList(), emptyList())
    val models = if (current.stt) catalogue.stt else catalogue.chat
    val selected = selectedModel(current)
    Column(modifier) {
      Text(
        text = pickerTitle(current, strings),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
      )
      current.tier?.let {
        Text(strings.tierHint(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
      }
      Spacer(Modifier.height(8.dp))
      if (current.provider == ProviderId.OPENROUTER && !current.stt) {
        FluidOpenRouterList(
          catalogue = catalogue,
          primary = selected,
          fallbacks = if (current.tier == ModelTier.CHAT || current.tier == null) fallbacks else emptyList(),
          withFallbacks = current.tier == ModelTier.CHAT || current.tier == null,
          strings = strings,
          onPrimary = { id ->
            onSelect(current, id)
            // Sceglierlo come primario lo toglie dalle riserve: non puo' essere riserva di se stesso.
            if (id in fallbacks) onFallbacks(FluidModelPicker.afterChoosingPrimary(fallbacks, id))
          },
          onFallbacks = onFallbacks,
          brands = brands,
          provider = current.provider,
        )
      } else {
        FluidSimpleModelList(
          models = models, selected = selected, strings = strings, onSelect = { onSelect(current, it); onDismiss() },
          brands = brands, provider = current.provider,
        )
      }
      Spacer(Modifier.height(16.dp))
    }
  }
}

/** La firma di prima della P-72, senza `brands`: mantenuta per la compatibilita' binaria. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidModelPickerPortal(
  request: FluidModelPickRequest?,
  catalogues: Map<ProviderId, ModelCatalogue>,
  selectedModel: (FluidModelPickRequest) -> String?,
  fallbacks: List<String>,
  onSelect: (FluidModelPickRequest, String) -> Unit,
  onFallbacks: (List<String>) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
) = FluidModelPickerPortal(request, catalogues, selectedModel, fallbacks, onSelect, onFallbacks, onDismiss, modifier, strings, FluidAiBrands.None)

/** R5 · I filtri del catalogo di OpenRouter nel `Bundle`: la ricerca e i tre interruttori. */
internal val FluidModelFilterSaver: Saver<FluidModelFilter, Any> = listSaver<FluidModelFilter, Any>(
  save = { listOf(it.query, it.onlyReasoning, it.onlyFree, it.onlyVision) },
  restore = { saved ->
    FluidModelFilter(
      query = saved.getOrNull(0) as? String ?: "",
      onlyReasoning = saved.getOrNull(1) as? Boolean ?: false,
      onlyFree = saved.getOrNull(2) as? Boolean ?: false,
      onlyVision = saved.getOrNull(3) as? Boolean ?: false,
    )
  },
)

/**
 * R5 · La scelta aperta nel picker nel `Bundle`: il servizio, il livello e se è la trascrizione. Un nome che non si
 * riconosce più (un servizio tolto in un aggiornamento) dà null: il picker resta chiuso.
 */
internal val FluidModelPickRequestSaver: Saver<FluidModelPickRequest?, Any> = listSaver<FluidModelPickRequest?, Any>(
  save = { request -> if (request == null) emptyList() else listOf(request.provider.name, request.tier?.name.orEmpty(), request.stt) },
  restore = { saved ->
    val provider = (saved.getOrNull(0) as? String)?.let { name -> ProviderId.entries.firstOrNull { it.name == name } }
    val tierName = saved.getOrNull(1) as? String
    val tier = tierName?.takeIf { it.isNotEmpty() }?.let { name -> ModelTier.entries.firstOrNull { it.name == name } }
    when {
      provider == null -> null
      !tierName.isNullOrEmpty() && tier == null -> null
      else -> FluidModelPickRequest(provider, tier, stt = saved.getOrNull(2) as? Boolean ?: false)
    }
  },
)

private fun pickerTitle(request: FluidModelPickRequest, strings: FluidAiSettingsStrings): String =
  "${request.provider.label} · ${if (request.stt) strings.modelTranscription else request.tier?.let { strings.tierLabel(it) } ?: strings.tierChat}"

/**
 * Le chiavi delle righe dei modelli di una sezione (R4, D3): l'id, con davanti quante volte e' gia' comparso. Un catalogo
 * puo' ripetere un modello, e due chiavi uguali in una lista pigra la fanno cadere.
 */
internal fun fluidModelKeys(prefix: String, models: List<ModelInfo>): List<String> {
  val seen = HashMap<String, Int>()
  return models.map { model ->
    val n = (seen[model.id] ?: 0) + 1
    seen[model.id] = n
    "$prefix:$n:${model.id}"
  }
}

/** L'elenco semplice di Groq e Gemini: il preferito in testa, un tocco sceglie. */
@Composable
fun FluidSimpleModelList(
  models: List<ModelInfo>,
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  /**
   * P-72 · Il marchio di ogni modello di [provider] ([FluidAiBrands.model]); di serie nessuno. **Senza [provider] non mostra
   * nessun marchio**, anche se [brands] e' passato: la funzione del modello vuole il servizio.
   */
  brands: FluidAiBrands = FluidAiBrands.None,
  /** Il servizio dei [models], per [brands]; null, di serie, nessun marchio. */
  provider: ProviderId? = null,
) {
  SimpleModelRows(models, selected, onSelect, modifier, strings, brands, provider) { null }
}

/** La firma di prima della P-72, senza `brands`: mantenuta per la compatibilita' binaria. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidSimpleModelList(
  models: List<ModelInfo>,
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
) = FluidSimpleModelList(models, selected, onSelect, modifier, strings, FluidAiBrands.None, null)

@Composable
internal fun SimpleModelRows(
  models: List<ModelInfo>,
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier,
  strings: FluidAiSettingsStrings,
  brands: FluidAiBrands = FluidAiBrands.None,
  provider: ProviderId? = null,
  detail: @Composable (ModelInfo) -> String?,
) {
  if (models.isEmpty()) {
    Text(strings.pickerNone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(8.dp))
    return
  }
  // R4, D3: una riga per elemento della lista, e se ne compongono quelle in vista. La lista non mette spazio fra gli
  // elementi, e le righe del gruppo nemmeno ([LocalFluidItemSpacing] a zero): restano a filo come nel gruppo di prima.
  CompositionLocalProvider(LocalFluidItemSpacing provides 0.dp) {
    LazyColumn(modifier = modifier.fillMaxWidth().heightIn(max = 460.dp)) {
      val keys = fluidModelKeys("m", models)
      fluidGroupedItems(count = models.size, key = { index -> keys[index] }, animateItems = false) { index ->
        val model = models[index]
        ModelRow(
          model = model, selected = model.id == selected, extra = detail(model), strings = strings, onClick = { onSelect(model.id) },
          brand = provider?.let { brands.model(it, model.id) },
        )
      }
    }
  }
}

/**
 * Il catalogo di OpenRouter: ricerca, filtri (i tool sono obbligatori e non si tolgono), sezioni
 * Consigliati / Gratuiti / Tutti, il primario e fino a due riserve. Le regole sono di
 * [FluidModelPicker] (provate); qui c'e' solo il disegno.
 *
 * @param fillHeight (R6-C2) la lista prende l'altezza che resta a chi la contiene, al posto del tetto di 440 dp: per un
 *   foglio che non scorre (`FluidSheetScaffold` con `scrollable = false`), dove [modifier] porta il `weight` della colonna.
 *   Cosi' la lista sta tutta nella parte visibile del foglio e gli ultimi modelli si raggiungono scorrendola.
 */
@Composable
fun FluidOpenRouterList(
  catalogue: ModelCatalogue,
  primary: String?,
  fallbacks: List<String>,
  withFallbacks: Boolean,
  onPrimary: (String) -> Unit,
  onFallbacks: (List<String>) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  fillHeight: Boolean = false,
  /** P-72 · Il marchio di ogni modello ([FluidAiBrands.model]); di serie nessuno. */
  brands: FluidAiBrands = FluidAiBrands.None,
  /** Il servizio del catalogo, per [brands]: di serie OpenRouter, il solo con questa lista. */
  provider: ProviderId = ProviderId.OPENROUTER,
) {
  // R5 (Opus W3 4): la ricerca e i filtri si salvano. Dentro il foglio dell'host tornano dopo una ricreazione (F8.29); con
  // un `remember` tornavano vuoti.
  var filter by rememberSaveable(stateSaver = FluidModelFilterSaver) { mutableStateOf(FluidModelFilter()) }
  val sections = remember(catalogue, filter) { FluidModelPicker.sections(catalogue, filter) }
  Column(modifier.fillMaxWidth()) {
    FluidTextField(
      value = filter.query,
      onValueChange = { filter = filter.copy(query = it) },
      placeholder = strings.pickerSearch,
      modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
      FluidChip(label = strings.filterTools, selected = true, onClick = {}, enabled = false)
      FluidChip(label = strings.filterReasoning, selected = filter.onlyReasoning, onClick = { filter = filter.copy(onlyReasoning = !filter.onlyReasoning) })
      FluidChip(label = strings.filterFree, selected = filter.onlyFree, onClick = { filter = filter.copy(onlyFree = !filter.onlyFree) })
      FluidChip(label = strings.filterVision, selected = filter.onlyVision, onClick = { filter = filter.copy(onlyVision = !filter.onlyVision) })
    }
    // R4, D3: una riga per elemento della lista (fino a 200 nella sezione «Tutti»), e se ne compongono quelle in vista;
    // scrivere nella ricerca ricompone quelle, non la sezione intera. Spazio zero fra gli elementi, come nel gruppo di
    // prima ([LocalFluidItemSpacing]): il vuoto dopo una sezione e' il suo elemento in fondo.
    CompositionLocalProvider(LocalFluidItemSpacing provides 0.dp) {
      LazyColumn(modifier = if (fillHeight) Modifier.fillMaxWidth().weight(1f, fill = false) else Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
        sections.forEach { (section, models) ->
          val title = when (section) {
            FluidModelSection.Recommended -> strings.sectionRecommended
            FluidModelSection.Free -> strings.sectionFree
            FluidModelSection.All -> strings.sectionAll
          }
          item(key = "h-$section") { FluidSectionHeader(title = title) }
          // Un modello puo' stare in piu' sezioni (un consigliato gratuito): la chiave porta la sezione.
          val keys = fluidModelKeys("g-$section", models)
          fluidGroupedItems(count = models.size, key = { index -> keys[index] }, animateItems = false) { index ->
            val model = models[index]
            val isPrimary = model.id == primary
            val isFallback = model.id in fallbacks
            ModelRow(
              model = model,
              selected = isPrimary,
              extra = if (isFallback) strings.fallbackTag else null,
              strings = strings,
              onClick = { onPrimary(model.id) },
              brand = brands.model(provider, model.id),
              badge = if (!withFallbacks || isPrimary) {
                null
              } else {
                {
                  FluidButton(
                    text = if (isFallback) strings.fallbackRemove else strings.fallbackAdd,
                    style = FluidButtonStyle.Plain,
                    size = FluidButtonSize.Small,
                    enabled = FluidModelPicker.canToggleFallback(fallbacks, model.id),
                    onClick = { onFallbacks(FluidModelPicker.toggleFallback(fallbacks, model.id)) },
                    // Un "Riserva" su ogni riga di una lista fino a 200 modelli: non c'e' un fuori da
                    // cui partire, il dito che scende qui deve poter scorrere il catalogo.
                    grip = FluidPressGrip.YieldsToScroll,
                  )
                }
              },
            )
          }
          item(key = "f-$section") {
            Column {
              if (withFallbacks && section == FluidModelSection.Recommended && fallbacks.size >= FluidModelPicker.MaxFallbacks) {
                Text(strings.fallbacksFull, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
              }
              Spacer(Modifier.height(8.dp))
            }
          }
        }
        if (sections.isEmpty()) {
          item {
            Text(strings.pickerNoMatch, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
          }
        }
      }
    }
  }
}

/** La firma di prima della P-72, senza `brands`: mantenuta per la compatibilita' binaria. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidOpenRouterList(
  catalogue: ModelCatalogue,
  primary: String?,
  fallbacks: List<String>,
  withFallbacks: Boolean,
  onPrimary: (String) -> Unit,
  onFallbacks: (List<String>) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings.of(fluidLanguage()),
  fillHeight: Boolean = false,
) = FluidOpenRouterList(catalogue, primary, fallbacks, withFallbacks, onPrimary, onFallbacks, modifier, strings, fillHeight, FluidAiBrands.None, ProviderId.OPENROUTER)
