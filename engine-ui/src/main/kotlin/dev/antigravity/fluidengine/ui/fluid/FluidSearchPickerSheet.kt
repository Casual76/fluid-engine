package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.theme.FluidGroupSegment
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import java.text.Normalizer
import java.util.Locale

/**
 * R38 · E-116 · Tag semantici e di test di [FluidSearchPickerSheet].
 */
object FluidSearchPickerTags {
  /** Radice del contenuto del foglio di scelta. */
  const val Root = "fluid-search-picker:root"
  /** Campo di ricerca in cima al foglio. */
  const val Search = "fluid-search-picker:search"
  /** Lista pigra dei gruppi e delle voci. */
  const val List = "fluid-search-picker:list"
  /** Stato vuoto annunciato da TalkBack quando la ricerca non trova nulla. */
  const val Empty = "fluid-search-picker:empty"
  /** Intestazione di una sezione ([FluidSearchPickerSection.id]). */
  fun section(id: String) = "fluid-search-picker:section:$id"
  /** Chip filtro di una categoria ([FluidSearchCategory.id]). */
  fun category(id: String) = "fluid-search-picker:category:$id"
  /** Riga di una voce ([FluidSearchResultItem.id]). */
  fun item(id: String) = "fluid-search-picker:item:$id"
}

/**
 * R38 · E-116 · Una sezione di [FluidSearchPickerSheet] (per esempio «Consigliati» o una famiglia di formati).
 *
 * Le sezioni con [featured] vero vengono portate automaticamente in cima nell'ordine relativo dato dal chiamante.
 * Una voce può comparire sia in una sezione [featured] sia nel proprio gruppo: le chiavi interne della lista combinano
 * id sezione e id voce, evitando duplicati.
 */
@Immutable
data class FluidSearchPickerSection(
  val id: String,
  val title: String,
  val items: List<FluidSearchResultItem>,
  val featured: Boolean = false,
  val icon: ImageVector? = null,
)

/**
 * R38 · E-116 · Un distintivo breve mostrato a destra di una voce in [FluidSearchPickerSheet] (es. «Offline», «Leggero»).
 *
 * Il contrasto del riempimento (≥ 3:1 dalle superfici) e del testo (≥ 4,5:1 sul riempimento) è calcolato da
 * [fluidBadgeColors] senza vetro annidato dentro il foglio.
 */
@Immutable
data class FluidSearchPickerBadge(
  val text: String,
  val color: Color = Color.Unspecified,
  val contentDescription: String? = null,
)

/**
 * **Foglio di scelta con ricerca, gruppi e badge** (R38 · E-116): compone [FluidGlassSheet], [FluidSearchField] e i
 * tipi di [FluidExpandableSearch] ([FluidSearchCategory], [FluidSearchResultItem]) per elenchi lunghi divisi per
 * famiglia (per esempio 380 formati del convertitore con «Consigliati» in cima, lingue o cartelle recenti).
 *
 * - **Ordine dei gruppi.** Le sezioni con [FluidSearchPickerSection.featured] vero compaiono sempre in cima; sotto
 *   seguono gli altri gruppi nell'ordine dato.
 * - **Ricerca e filtri.** La ricerca è senza distinzione tra maiuscole, minuscole e accenti su titolo, sottotitolo,
 *   etichetta di categoria, nome del gruppo e testo dell'eventuale badge. Se [categories] è vuoto e ci sono più gruppi,
 *   la barra dei chip filtro viene derivata automaticamente dai gruppi; un secondo tocco sul chip scelto toglie il
 *   filtro.
 * - **Regola del fuoco di E-108 bis (R37).** Di serie [autoFocus] è `false`: all'apertura il campo non ruba il fuoco e
 *   la tastiera resta chiusa, così l'utente vede subito «Consigliati» e i gruppi. Anche con `autoFocus = true`, il fuoco
 *   viene chiesto **una sola volta** per sessione di apertura del foglio: ricomposizioni o rotazioni mentre il foglio
 *   resta aperto non rubano il fuoco e non riaprono la tastiera.
 * - **Prestazioni e TalkBack.** Tutte le voci stanno in una `LazyColumn` con chiavi stabili `"sec:<id>"` e
 *   `"<secId>:<itemId>"`. Le intestazioni portano semantica `Heading`, le voci `Role.Button` (e `Disabled` se
 *   `enabled = false`), e lo stato vuoto annuncia `LiveRegionMode.Polite`.
 *
 * @param visible mostra o nasconde il [FluidGlassSheet].
 * @param onDismissRequest chiamato quando l'utente chiude il foglio.
 * @param sections i gruppi di voci; le sezioni [FluidSearchPickerSection.featured] salgono in cima.
 * @param query testo corrente della ricerca.
 * @param onQueryChange aggiornamento della ricerca.
 * @param onPick chiamato al tocco di una voce abilitata.
 * @param badges mappa opzionale `item.id -> FluidSearchPickerBadge` per i distintivi accanto alle voci.
 * @param title titolo opzionale in cima al foglio (usato anche come `paneTitle` per TalkBack se [paneTitle] non cambia).
 * @param placeholder segnaposto opzionale del [FluidSearchField] (di serie [FluidSearchLabels.search]).
 * @param categories chip filtro espliciti; se vuoto e ci sono più gruppi, derivati dai gruppi non `featured`.
 * @param selectedCategoryId categoria attiva controllata dal chiamante; se [onCategorySelect] è `null`, gestita dal
 *   foglio con `rememberSaveable`.
 * @param onCategorySelect cambio categoria (`null` quando il filtro viene tolto); `null` = gestione interna.
 * @param emptyMessage testo mostrato quando nessuna voce corrisponde; di serie [FluidSearchLabels.noResults].
 * @param detents altezze di riposo del [FluidGlassSheet]; di serie [FluidSheetDetent.Large].
 * @param autoFocus di serie `false` (regola E-108 bis); se `true` richiede il fuoco al più una volta per apertura.
 */
@Composable
fun FluidSearchPickerSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  sections: List<FluidSearchPickerSection>,
  query: String,
  onQueryChange: (String) -> Unit,
  onPick: (FluidSearchResultItem) -> Unit,
  modifier: Modifier = Modifier,
  badges: Map<String, FluidSearchPickerBadge> = emptyMap(),
  title: String? = null,
  placeholder: String? = null,
  categories: List<FluidSearchCategory> = emptyList(),
  selectedCategoryId: String? = null,
  onCategorySelect: ((String?) -> Unit)? = null,
  emptyMessage: String? = null,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  autoFocus: Boolean = false,
  labels: FluidSearchLabels = LocalFluidLabels.current.search,
  paneTitle: String? = title,
) {
  // E-108 bis (R37): il fuoco automatico (se richiesto) scatta al piu' una volta per apertura del foglio;
  // salvato nello stato per resistere a ricomposizioni e rotazioni finche' il foglio resta visibile.
  var autoFocused by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(visible) {
    if (!visible) autoFocused = false
  }

  var internalCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
  val activeCategoryId = if (onCategorySelect != null) selectedCategoryId else internalCategoryId
  val selectCategory: (String) -> Unit = { id ->
    val next = if (activeCategoryId == id) null else id
    if (onCategorySelect != null) onCategorySelect(next) else internalCategoryId = next
  }

  FluidGlassSheet(
    visible = visible,
    onDismissRequest = onDismissRequest,
    detents = detents,
    selectedDetent = selectedDetent,
    onSelectedDetentChange = onSelectedDetentChange,
    paneTitle = paneTitle ?: title ?: labels.search,
  ) {
    // R4 · E-108 bis: richiedere `visible` evita che il reset di `autoFocused` durante l'animazione di uscita
    // riapra la tastiera o bruci il latch prima della riapertura successiva.
    val grantAutoFocus = visible && autoFocus && !autoFocused
    LaunchedEffect(grantAutoFocus) {
      if (grantAutoFocus) {
        withFrameNanos { }
        autoFocused = true
      }
    }

    val orderedSections = remember(sections) { fluidSearchPickerOrderSections(sections) }
    val resolvedCategories = remember(categories, orderedSections) {
      if (categories.isNotEmpty()) {
        categories
      } else {
        val groups = orderedSections.filterNot { it.featured }.ifEmpty { orderedSections }
        if (groups.size > 1) groups.map { FluidSearchCategory(it.id, it.title, it.icon) } else emptyList()
      }
    }
    val filteredSections = remember(orderedSections, query, activeCategoryId, badges) {
      fluidSearchPickerFilterSections(orderedSections, query, activeCategoryId, badges)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(query, activeCategoryId) {
      if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
        listState.scrollToItem(0)
      }
    }

    Column(
      modifier = modifier
        .fillMaxWidth()
        .weight(1f)
        .testTag(FluidSearchPickerTags.Root),
    ) {
      if (!title.isNullOrBlank()) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 10.dp)
            .semantics { heading() },
        )
      }

      FluidSearchField(
        query = query,
        onQueryChange = onQueryChange,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp)
          .testTag(FluidSearchPickerTags.Search),
        placeholder = placeholder ?: labels.search,
        labels = labels,
        autoFocus = grantAutoFocus,
      )

      if (resolvedCategories.isNotEmpty()) {
        PickerCategoryStrip(
          categories = resolvedCategories,
          selectedCategoryId = activeCategoryId,
          onSelect = selectCategory,
        )
      } else {
        Spacer(Modifier.height(8.dp))
      }

      if (filteredSections.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(horizontal = 24.dp, vertical = 28.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = emptyMessage ?: labels.noResults,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .testTag(FluidSearchPickerTags.Empty)
              .semantics { liveRegion = LiveRegionMode.Polite },
          )
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .testTag(FluidSearchPickerTags.List),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
        ) {
          for (section in filteredSections) {
            item(key = "sec:${section.id}", contentType = "section") {
              PickerSectionHeader(section)
            }
            itemsIndexed(
              items = section.items,
              key = { _, item -> "${section.id}:${item.id}" },
              contentType = { _, _ -> "item" },
            ) { index, item ->
              val segment = when {
                section.items.size == 1 -> FluidGroupSegment.Whole
                index == 0 -> FluidGroupSegment.First
                index == section.items.lastIndex -> FluidGroupSegment.Last
                else -> FluidGroupSegment.Middle
              }
              FluidListGroup(segment = segment) {
                if (index > 0) FluidListDivider()
                PickerResultRow(
                  item = item,
                  badge = badges[item.id],
                  onPick = onPick,
                )
              }
            }
            item(key = "sp:${section.id}", contentType = "spacer") {
              Spacer(Modifier.height(12.dp))
            }
          }
        }
      }
    }
  }
}

/** Ordina stabilmente le sezioni portando quelle `featured` in cima. Pura. */
internal fun fluidSearchPickerOrderSections(
  sections: List<FluidSearchPickerSection>,
): List<FluidSearchPickerSection> {
  if (sections.size <= 1) return sections
  val featured = sections.filter { it.featured }
  if (featured.isEmpty() || featured.size == sections.size) return sections
  return featured + sections.filterNot { it.featured }
}

/**
 * Filtra [sections] per categoria [selectedCategoryId] e [query] (multi-parola, senza distinzione di maiuscole né
 * accenti) controllando titolo, sottotitolo, etichetta di categoria, titolo della sezione e testo dell'eventuale badge.
 * Le sezioni `featured` precedono sempre le altre e i gruppi rimasti vuoti vengono omessi. Pura.
 */
internal fun fluidSearchPickerFilterSections(
  sections: List<FluidSearchPickerSection>,
  query: String,
  selectedCategoryId: String?,
  badges: Map<String, FluidSearchPickerBadge>,
): List<FluidSearchPickerSection> {
  val ordered = fluidSearchPickerOrderSections(sections)
  val tokens = fluidSearchPickerNormalize(query)
    .split(WhitespaceRegex)
    .filter { it.isNotEmpty() }

  return buildList(ordered.size) {
    for (section in ordered) {
      if (selectedCategoryId != null && section.featured && section.id != selectedCategoryId) {
        continue
      }
      val sectionMatchesCategory = selectedCategoryId == null || section.id == selectedCategoryId
      val sectionTitleFolded = if (tokens.isEmpty()) "" else fluidSearchPickerNormalize(section.title)
      val matched = section.items.filter { item ->
        val categoryOk = sectionMatchesCategory || item.categoryId == selectedCategoryId
        if (!categoryOk) return@filter false
        if (tokens.isEmpty()) return@filter true
        val haystack = buildString {
          append(fluidSearchPickerNormalize(item.title))
          item.subtitle?.let { append(' ').append(fluidSearchPickerNormalize(it)) }
          item.categoryLabel?.let { append(' ').append(fluidSearchPickerNormalize(it)) }
          if (sectionTitleFolded.isNotEmpty()) append(' ').append(sectionTitleFolded)
          badges[item.id]?.text?.let { append(' ').append(fluidSearchPickerNormalize(it)) }
        }
        tokens.all { token -> haystack.contains(token) }
      }
      if (matched.isNotEmpty()) {
        add(section.copy(items = matched))
      }
    }
  }
}

internal fun fluidSearchPickerNormalize(text: String): String {
  if (text.isBlank()) return ""
  val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
  val sb = StringBuilder(decomposed.length)
  for (ch in decomposed) {
    if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
      sb.append(ch)
    }
  }
  return sb.toString().lowercase(Locale.ROOT)
}

@Composable
private fun PickerSectionHeader(section: FluidSearchPickerSection) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = 6.dp)
      .testTag(FluidSearchPickerTags.section(section.id))
      .semantics(mergeDescendants = true) { heading() },
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (section.icon != null) {
      FluidIcon(
        imageVector = section.icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
    }
    Text(
      text = section.title,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PickerCategoryStrip(
  categories: List<FluidSearchCategory>,
  selectedCategoryId: String?,
  onSelect: (String) -> Unit,
) {
  val scroll = rememberScrollState()
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(scroll)
      .padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    for (category in categories) {
      key(category.id) {
        PickerCategoryChip(
          category = category,
          isSelected = category.id == selectedCategoryId,
          onClick = { onSelect(category.id) },
        )
      }
    }
  }
}

@Composable
private fun PickerCategoryChip(
  category: FluidSearchCategory,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  val motion = LocalFluidMotionPolicy.current
  val reducedMotion = motion.reducedMotion

  val selectionScale = remember { Animatable(1f) }
  var wasSelected by remember { mutableStateOf(isSelected) }
  LaunchedEffect(isSelected, reducedMotion) {
    val newlySelected = isSelected && !wasSelected
    val newlyDeselected = !isSelected && wasSelected
    wasSelected = isSelected
    when {
      reducedMotion -> selectionScale.snapTo(1f)
      newlySelected -> {
        selectionScale.animateTo(
          targetValue = FluidExpandableSearchMotion.ChipSelectDipScale,
          animationSpec = FluidExpandableSearchMotion.chipSelectDipSpec(motion.specScale),
        )
        selectionScale.animateTo(
          targetValue = 1f,
          animationSpec = FluidExpandableSearchMotion.chipSelectBounceSpec(),
          initialVelocity = FluidExpandableSearchMotion.ChipSelectBounceVelocity,
        )
      }
      newlyDeselected -> selectionScale.animateTo(1f, FluidMotion.snappy())
    }
  }

  val tintProgress by animateFloatAsState(
    targetValue = if (isSelected) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.instant(),
    label = "picker category chip tint",
  )

  val unselectedBg = scheme.onSurface.copy(alpha = if (darkSide) 0.10f else 0.06f)
  val selectedBg = scheme.primary.copy(alpha = if (darkSide) 0.28f else 0.14f)
  val bg = lerp(unselectedBg, selectedBg, tintProgress)
  val selectedBorder = scheme.primary.copy(alpha = if (darkSide) 0.45f else 0.30f)
  val borderColor = lerp(Color.Transparent, selectedBorder, tintProgress)
  val ink = lerp(scheme.onSurface, scheme.primary, tintProgress)

  Row(
    modifier = Modifier
      .testTag(FluidSearchPickerTags.category(category.id))
      .graphicsLayer {
        val s = if (reducedMotion) 1f else selectionScale.value
        scaleX = s
        scaleY = s
      }
      .heightIn(min = 36.dp)
      .fluidPressable(
        onClick = onClick,
        role = Role.Button,
        haptic = FluidHapticEvent.Tick,
        focusShape = FluidCapsuleShape,
        grip = FluidPressGrip.YieldsToScroll,
      )
      .semantics { selected = isSelected }
      .fluidClip(FluidCapsuleShape)
      .background(bg, FluidCapsuleShape)
      .then(if (tintProgress > 0.01f) Modifier.border(0.75.dp, borderColor, FluidCapsuleShape) else Modifier)
      .padding(horizontal = 12.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (category.icon != null) {
      FluidIcon(
        imageVector = category.icon,
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(15.dp),
      )
    }
    Text(
      text = category.label,
      style = MaterialTheme.typography.labelLarge.copy(
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
      ),
      color = ink,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PickerResultRow(
  item: FluidSearchResultItem,
  badge: FluidSearchPickerBadge?,
  onPick: (FluidSearchResultItem) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  val rowAlpha = if (item.enabled) 1f else 0.45f
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = FluidExpandableSearchDefaults.ResultRowMinHeight)
      .testTag(FluidSearchPickerTags.item(item.id))
      .fluidRowPressable(
        onClick = { if (item.enabled) onPick(item) },
        enabled = item.enabled,
        role = Role.Button,
      )
      .padding(horizontal = 14.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (item.icon != null) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .background(
            scheme.onSurface.copy(alpha = (if (darkSide) 0.10f else 0.06f) * rowAlpha),
            ContinuousCornerShape(10.dp),
          ),
        contentAlignment = Alignment.Center,
      ) {
        FluidIcon(
          imageVector = item.icon,
          contentDescription = null,
          tint = scheme.onSurface.copy(alpha = 0.80f * rowAlpha),
          modifier = Modifier.size(18.dp),
        )
      }
    }
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
        color = scheme.onSurface.copy(alpha = rowAlpha),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (!item.subtitle.isNullOrBlank()) {
        Text(
          text = item.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = scheme.onSurfaceVariant.copy(alpha = rowAlpha),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (badge != null && badge.text.isNotBlank()) {
      PickerBadgePill(badge = badge, alpha = rowAlpha)
    } else if (!item.categoryLabel.isNullOrBlank()) {
      Text(
        text = item.categoryLabel,
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSurfaceVariant.copy(alpha = 0.85f * rowAlpha),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun PickerBadgePill(badge: FluidSearchPickerBadge, alpha: Float) {
  val scheme = MaterialTheme.colorScheme
  val base = if (badge.color != Color.Unspecified) badge.color else scheme.primary
  val film = GlassDefaults.glassFilm()
  val colors = remember(base, scheme, film) { fluidBadgeColors(base, scheme, film) }
  val semanticsModifier = if (badge.contentDescription != null) {
    Modifier.clearAndSetSemantics { contentDescription = badge.contentDescription }
  } else {
    Modifier
  }
  Box(
    modifier = semanticsModifier
      .graphicsLayer { this.alpha = alpha }
      .defaultMinSize(minHeight = 20.dp)
      .clip(FluidCapsuleShape)
      .background(colors.fill)
      .padding(horizontal = 8.dp, vertical = 2.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = badge.text,
      color = colors.ink,
      style = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      ),
      maxLines = 1,
      softWrap = false,
    )
  }
}

private val WhitespaceRegex = Regex("\\s+")
