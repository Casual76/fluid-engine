package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineBuild
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import java.util.Locale

/**
 * A third-party work the engine ships inside the app binary.
 *
 * Attribution is a licence condition for most of what is listed here, not a courtesy: Apache-2.0
 * asks for the notice to travel with the distribution, and the SIL OFL asks for the copyright line.
 * Putting the list in the engine rather than in each app is what stops it from being right in one
 * app and three versions stale in the other four.
 *
 * Since 3.0 one entry is not like the others: LibrePods is **GPL-3.0 and its code is in the engine**
 * (the buttons, see LICENSES/LibrePods.md), so an app that ships the engine is distributed under
 * GPL-3.0. The list is where the app says so.
 */
@Immutable
data class FluidLicense(
  val name: String,
  val author: String,
  val licence: String,
  val url: String,
  /** One line on what it actually does in the app, so the list is readable and not just legal. */
  val role: String,
)

/**
 * Everything `engine-ui` carries that somebody else wrote.
 *
 * Keep it in step with the files in `LICENSES/`: a notice that exists only in a Markdown file in a
 * repository has not accompanied the distribution, which is the thing the licence asked for.
 */
val FluidEngineLicenses: List<FluidLicense> = listOf(
  FluidLicense(
    name = "AndroidLiquidGlass (backdrop)",
    author = "Kyant — Copyright 2025",
    licence = "Apache License 2.0",
    url = "https://github.com/Kyant0/AndroidLiquidGlass",
    role = "Il vetro: cattura dello sfondo, lente rifrattiva, bordo speculare, spessore.",
  ),
  FluidLicense(
    name = "LibrePods",
    author = "LibrePods contributors — Copyright 2025",
    // GPL e non Apache: a differenza di Square, qui il codice c'e'. Dalla 3.0 i pulsanti sono il suo,
    // portati: chi distribuisce un'app con l'engine la distribuisce sotto GPL-3.0, e quest'elenco e'
    // dove l'app lo dice. Vedi LICENSES/LibrePods.md.
    licence = "GPL-3.0",
    url = "https://github.com/librepods-org/librepods",
    role = "I pulsanti (come crescono sotto il dito, lo seguono e vibrano) e le pagine (come si aprono, e il back che le tiene sotto il dito).",
  ),
  FluidLicense(
    // Dalla 4.0 i componenti dell'engine disegnano le icone del set `FluidIcons` (il tasto indietro per primo), che
    // sono tracciati di Material Symbols portati come vettori: Apache-2.0 chiede che l'avviso viaggi con l'app.
    // Vedi LICENSES/MaterialSymbols.md (commit delle sorgenti, peso, cosa abbiamo preso).
    name = "Material Symbols",
    author = "Google LLC",
    licence = "Apache License 2.0",
    url = "https://github.com/google/material-design-icons",
    role = "Le icone dell'engine (FluidIcons): Material Symbols arrotondate, peso 500, al tratto e piene.",
  ),
  FluidLicense(
    // Dalla 4.0 il bordo dello scorrimento (`FluidScrollEdge`) usa il nucleo della sfocatura progressiva di Haze,
    // portato come sorgente. Vedi LICENSES/Haze.md (commit, cosa abbiamo preso, cosa è cambiato).
    name = "Haze",
    author = "Chris Banes and the Haze project contributors — Copyright 2024–2026",
    licence = "Apache License 2.0",
    url = "https://github.com/chrisbanes/haze",
    role = "Il bordo dello scorrimento: la sfocatura che cresce verso il bordo, in due passate.",
  ),
  FluidLicense(
    // Dalla 4.0 (F8.1) l'immagine che arriva (`FluidAsyncImage`) decodifica le impronte ThumbHash, portate come
    // sorgente in `FluidThumbHash`. MIT chiede che l'avviso viaggi con l'app. Vedi LICENSES/ThumbHash.md.
    name = "ThumbHash",
    author = "Evan Wallace — Copyright 2023",
    licence = "MIT License",
    url = "https://github.com/evanw/thumbhash",
    role = "L'impronta sfocata di un'immagine che si carica, in poche decine di byte.",
  ),
  FluidLicense(
    name = "Inter",
    author = "Rasmus Andersson",
    licence = "SIL Open Font License 1.1",
    url = "https://github.com/rsms/inter",
    role = "La famiglia tipografica di tutta l'interfaccia.",
  ),
  FluidLicense(
    name = "Square",
    author = "Lelonio",
    // La qualifica sta dentro la licenza e non altrove perche' va letta **insieme** al nome:
    // "GPL-3.0" da solo, in un elenco di crediti, si legge come "hanno preso del codice GPL", che
    // non e' vero. In inglese come le altre due: un identificativo di licenza non si traduce, e
    // un'app tradotta non deve trovarsi una riga italiana in mezzo alle altre.
    licence = "GPL-3.0 (no code taken)",
    url = "https://github.com/Lelonio/Square",
    role = "Da qui abbiamo imparato come si porta davvero il vetro su Android.",
  ),
)

/**
 * The credits, as rows a settings page can drop into its own list.
 *
 * A `LazyListScope` extension rather than a screen, because every app already has an "informazioni"
 * page with its own header, its own version row and its own order, and a second screen would be one
 * more place to navigate to and forget about.
 *
 * F8.53: the default [title] and [footnote] **follow the phone's language** — Italian on an Italian
 * phone (or app), English everywhere else — from `FluidLabels.licensesTitle` and
 * `FluidLabels.licensesFootnote` (`%1$s` is the engine version). The section is not composable, so
 * the defaults are resolved inside the items, from the words in scope ([LocalFluidLabels]): labels
 * given at the root, or a language chosen with [LocalFluidLanguage], apply here too. A text equal
 * to the default counts as the default; any other text the app passes wins, and `null` still means
 * no footnote.
 *
 * @param glass il gruppo di vetro, su una pagina con un canvas ambientale, come `FluidListGroup(glass)`
 *   (3.0.1): era l'unico gruppo opaco di una pagina «informazioni» tutta di vetro.
 */
fun LazyListScope.fluidLicensesSection(
  title: String = FluidLabels.of(FluidLanguage.current).licensesTitle,
  footnote: String? = fluidLicensesFootnote(FluidLabels.of(FluidLanguage.current)),
  licences: List<FluidLicense> = FluidEngineLicenses,
  glass: Boolean = false,
) {
  // Le parole di serie sono quelle della lingua del processo; dentro gli item si rileggono da quelle in scope.
  val defaults = FluidLabels.of(FluidLanguage.current)
  val defaultTitle = title == defaults.licensesTitle
  val defaultFootnote = footnote != null && footnote == fluidLicensesFootnote(defaults)
  item(key = "fluid-licences-header") {
    FluidSectionHeader(title = if (defaultTitle) LocalFluidLabels.current.licensesTitle else title)
  }
  item(key = "fluid-licences-body") {
    FluidLicenseGroup(licences = licences, glass = glass)
  }
  if (footnote != null) {
    item(key = "fluid-licences-footnote") {
      FluidSectionFootnote(text = if (defaultFootnote) fluidLicensesFootnote(LocalFluidLabels.current) else footnote)
    }
  }
}

/** F8.53 · La nota sotto le licenze nelle parole [labels], con la versione dell'engine. */
private fun fluidLicensesFootnote(labels: FluidLabels): String =
  String.format(Locale.ROOT, labels.licensesFootnote, EngineBuild.VERSION)

/** The same list outside a lazy layout, for a page built out of a `Column`. [glass]: vedi [fluidLicensesSection]. */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidLicenseGroup(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
  glass: Boolean = false,
) {
  val uriHandler = LocalUriHandler.current
  FluidListGroup(modifier = modifier, glass = glass) {
    licences.forEachIndexed { index, licence ->
      if (index > 0) FluidListDivider()
      FluidListRow(
        title = licence.name,
        subtitle = "${licence.author} · ${licence.licence}",
        // Nessun "Apri" scritto: la riga ha gia' il chevron, e una riga di lista che dice due volte
        // la stessa cosa e' la cosa piu' facile da aggiungere e la piu' difficile da giustificare.
        onClick = { uriHandler.openUri(licence.url) },
      )
    }
  }
}

/**
 * The long form: what each work does, not only who wrote it.
 *
 * For an app that wants a real credits page rather than a compliance list.
 */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidLicenseDetails(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    licences.forEach { licence ->
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = licence.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = licence.role,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "${licence.author} · ${licence.licence}",
          modifier = Modifier.padding(top = 2.dp),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
