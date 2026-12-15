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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineBuild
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
 *
 * R37 · E-114: [sourceUrl] is where the **source code** is, for a work whose licence asks that it be offered (GPL-3.0,
 * GPL-2.0-only): the list shows it as a «Sorgenti» link ([FluidLabels.licensesSources]) beside the row's own link, [url].
 * Null (the default): no link, the row is as it always was.
 *
 * R39 · E-153: [maven] is the **Maven coordinates** (`group:name`) of the library, for a work an app gets from a Maven
 * repository. It is data, not text on the row: an app that builds its own «Libraries» list from a `licensee` report uses it
 * to leave out what the engine already lists, so ARCore, CameraX, Filament, XZ and the others do not appear twice
 * ([mavenCoordinates] splits it). Null (the default): not a Maven library (a model, a font, native code copied into the
 * module, a service) or not known.
 */
@Immutable
data class FluidLicense(
  val name: String,
  val author: String,
  val licence: String,
  val url: String,
  /** One line on what it actually does in the app, so the list is readable and not just legal. */
  val role: String,
  /** R37 · E-114 · Where the source code of this work is, or null. Shown as the «Sorgenti» link. */
  val sourceUrl: String? = null,
  /**
   * R39 · E-153 · The Maven coordinates, `group:name` (for example `com.google.zxing:core`), or null. A work that is
   * several artifacts of one project lists them all, separated by a comma: `androidx.camera:camera-core,
   * androidx.camera:camera-view`. Not shown on the row.
   */
  val maven: String? = null,
) {
  /** R39 · E-153 · [maven] as a list of `group:name`, each one trimmed; empty when [maven] is null or blank. */
  val mavenCoordinates: List<String>
    get() = maven?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

  // R37 · E-114 / R39 · E-153: ogni campo nuovo e' l'ultimo, quindi i `componentN` di prima restano dove erano. I costruttori
  // e le `copy` delle versioni precedenti (a cinque campi della R36, a sei con `sourceUrl` della R37) restano sul JVM per i
  // binari gia' compilati, ciascuno col suo ponte dei valori di serie; nascosti al sorgente con `DeprecationLevel.HIDDEN`,
  // che vede solo il costruttore e la `copy` con `maven`.
  @Deprecated("La firma della R36, per i binari gia' compilati: usa il costruttore con maven", level = DeprecationLevel.HIDDEN)
  constructor(name: String, author: String, licence: String, url: String, role: String) :
    this(name, author, licence, url, role, null, null)

  @Deprecated("La firma della R37, per i binari gia' compilati: usa il costruttore con maven", level = DeprecationLevel.HIDDEN)
  constructor(name: String, author: String, licence: String, url: String, role: String, sourceUrl: String? = null) :
    this(name, author, licence, url, role, sourceUrl, null)

  @Deprecated("La firma della R36, per i binari gia' compilati: usa copy con maven", level = DeprecationLevel.HIDDEN)
  fun copy(
    name: String = this.name,
    author: String = this.author,
    licence: String = this.licence,
    url: String = this.url,
    role: String = this.role,
  ): FluidLicense = FluidLicense(name, author, licence, url, role, sourceUrl, maven)

  @Deprecated("La firma della R37, per i binari gia' compilati: usa copy con maven", level = DeprecationLevel.HIDDEN)
  fun copy(
    name: String = this.name,
    author: String = this.author,
    licence: String = this.licence,
    url: String = this.url,
    role: String = this.role,
    sourceUrl: String? = this.sourceUrl,
  ): FluidLicense = FluidLicense(name, author, licence, url, role, sourceUrl, maven)
}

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
    // Testo MIT distribuito in assets/fluid-engine/licenses/libraries-dev-MIT.txt.
    name = "Libraries.dev",
    author = "Jakub Antalik",
    licence = "MIT",
    url = "https://github.com/Jakubantalik/Libraries.dev",
    role = "Palette, tarature e modelli visivi per Voice Glow e Onde di distorsione (Distortion Waves).",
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
 * F8.119: omitted [title] and [footnote] use the words in scope ([LocalFluidLabels]) when each
 * item is composed. A title or footnote passed explicitly takes precedence, and a `null` footnote
 * omits its row. In `FluidLabels.licensesFootnote`, `%1$s` is the engine version.
 *
 * @param glass il gruppo di vetro, su una pagina con un canvas ambientale, come `FluidListGroup(glass)`
 *   (3.0.1): era l'unico gruppo opaco di una pagina «informazioni» tutta di vetro.
 * @param key R37 · E-114 · il prefisso delle chiavi delle tre voci della sezione (`<key>-header`, `<key>-body`,
 *   `<key>-footnote`). Di serie `fluid-licences`, cioe' le chiavi di sempre. **Due sezioni nella stessa `LazyColumn`**
 *   (le licenze dell'engine e quelle dei programmi dell'app, o due gruppi di programmi) vogliono due chiavi diverse:
 *   con la stessa Compose lancia «Key … was already used».
 * @param onOpenFailed R39 · E-152 · cosa fare quando un link (la riga della licenza, «Sorgenti») non si apre perché nessuna
 *   app lo apre. Di serie null: lo dice l'engine, «Nessuna app apre questo collegamento» (la card di vetro se la pagina ha
 *   l'host degli avvisi, se no un `Toast`). Con una funzione, riceve l'indirizzo e decide l'app: l'engine non mostra niente.
 *   In ogni caso il tocco non chiude l'app.
 */
fun LazyListScope.fluidLicensesSection(
  title: String = LicenseTextFromResources,
  footnote: String? = LicenseTextFromResources,
  licences: List<FluidLicense> = FluidEngineLicenses,
  glass: Boolean = false,
  key: String = FluidLicensesDefaultKey,
  onOpenFailed: ((String) -> Unit)? = null,
) {
  val keys = fluidLicensesItemKeys(key)
  item(key = keys[0]) {
    FluidSectionHeader(title = if (title === LicenseTextFromResources) LocalFluidLabels.current.licensesTitle else title)
  }
  item(key = keys[1]) {
    FluidLicenseGroup(licences = licences, glass = glass, onOpenFailed = onOpenFailed)
  }
  if (footnote != null) {
    item(key = keys[2]) {
      FluidSectionFootnote(text = if (footnote === LicenseTextFromResources) fluidLicensesFootnote(LocalFluidLabels.current) else footnote)
    }
  }
}

// La firma della R37 (con `key`, senza `onOpenFailed`), per i binari gia' compilati e il suo ponte dei valori di serie.
// Nascosta al sorgente: chi compila vede solo quella con `onOpenFailed`.
@Deprecated("La firma della R37, per i binari gia' compilati: usa quella con onOpenFailed", level = DeprecationLevel.HIDDEN)
fun LazyListScope.fluidLicensesSection(
  title: String = LicenseTextFromResources,
  footnote: String? = LicenseTextFromResources,
  licences: List<FluidLicense> = FluidEngineLicenses,
  glass: Boolean = false,
  key: String = FluidLicensesDefaultKey,
) = fluidLicensesSection(title, footnote, licences, glass, key, null)

// La firma della R36, per i binari gia' compilati (con il suo ponte dei valori di serie): senza `key`, quindi con le
// chiavi di sempre. Nascosta al sorgente: chi compila vede solo quella con `onOpenFailed`.
@Deprecated("La firma della R36, per i binari gia' compilati: usa quella con key e onOpenFailed", level = DeprecationLevel.HIDDEN)
fun LazyListScope.fluidLicensesSection(
  title: String = LicenseTextFromResources,
  footnote: String? = LicenseTextFromResources,
  licences: List<FluidLicense> = FluidEngineLicenses,
  glass: Boolean = false,
) = fluidLicensesSection(title, footnote, licences, glass, FluidLicensesDefaultKey, null)

/** R37 · E-114 · Il prefisso di serie delle chiavi di una sezione: quello che le chiavi avevano prima del parametro `key`. */
private const val FluidLicensesDefaultKey = "fluid-licences"

/**
 * R37 · E-114 · Le chiavi delle tre voci di una sezione di licenze (intestazione, corpo, nota) per il prefisso [key]. Pura:
 * di serie sono `fluid-licences-header`, `fluid-licences-body` e `fluid-licences-footnote`.
 */
internal fun fluidLicensesItemKeys(key: String = FluidLicensesDefaultKey): List<String> =
  listOf("$key-header", "$key-body", "$key-footnote")

// Distingue un argomento omesso anche da un testo esplicito identico a quello di serie.
private val LicenseTextFromResources = String(charArrayOf())

/** F8.53 · La nota sotto le licenze nelle parole [labels], con la versione dell'engine. */
private fun fluidLicensesFootnote(labels: FluidLabels): String =
  String.format(Locale.ROOT, labels.licensesFootnote, EngineBuild.VERSION)

/**
 * The same list outside a lazy layout, for a page built out of a `Column`. [glass] e [onOpenFailed]: vedi
 * [fluidLicensesSection]. R39 · E-152: la riga e «Sorgenti» aprono il link con [rememberFluidSafeUriOpener], quindi
 * un indirizzo che nessuna app apre non chiude l'app.
 */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidLicenseGroup(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
  glass: Boolean = false,
  onOpenFailed: ((String) -> Unit)? = null,
) {
  val open = rememberFluidSafeUriOpener(onOpenFailed)
  val sourcesWord = LocalFluidLabels.current.licensesSources
  FluidListGroup(modifier = modifier, glass = glass) {
    licences.forEachIndexed { index, licence ->
      if (index > 0) FluidListDivider()
      val sourceUrl = licence.sourceUrl
      FluidListRow(
        title = licence.name,
        subtitle = "${licence.author} · ${licence.licence}",
        // R37 · E-114: i sorgenti, un tasto di testo accanto alla freccia della riga, che apre il link della licenza.
        // Il nome per TalkBack dice di quale opera sono («Sorgenti, LibrePods»): due tasti uguali non si distinguono.
        badge = sourceUrl?.let { source ->
          {
            FluidButton(
              text = sourcesWord,
              onClick = { open(source) },
              modifier = Modifier.semantics { contentDescription = "$sourcesWord, ${licence.name}" },
              style = FluidButtonStyle.Plain,
              size = FluidButtonSize.Small,
              grip = FluidPressGrip.YieldsToScroll,
            )
          }
        },
        // Nessun "Apri" scritto: la riga ha gia' il chevron, e una riga di lista che dice due volte
        // la stessa cosa e' la cosa piu' facile da aggiungere e la piu' difficile da giustificare.
        onClick = { open(licence.url) },
      )
    }
  }
}

// La firma della R37 (senza `onOpenFailed`), per i binari gia' compilati, col suo ponte dei valori di serie. Nascosta al
// sorgente: chi compila vede solo quella con `onOpenFailed`.
@Composable
@Deprecated("La firma della R37, per i binari gia' compilati: usa quella con onOpenFailed", level = DeprecationLevel.HIDDEN)
@Suppress("ModifierParameter")
fun FluidLicenseGroup(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
  glass: Boolean = false,
) = FluidLicenseGroup(licences, modifier, glass, null)

/**
 * The long form: what each work does, not only who wrote it.
 *
 * For an app that wants a real credits page rather than a compliance list. R39 · E-152: «Sorgenti» apre il link con
 * [rememberFluidSafeUriOpener]; [onOpenFailed] come in [fluidLicensesSection].
 */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidLicenseDetails(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
  onOpenFailed: ((String) -> Unit)? = null,
) {
  val open = rememberFluidSafeUriOpener(onOpenFailed)
  val sourcesWord = LocalFluidLabels.current.licensesSources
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
        // R37 · E-114: i sorgenti, come testo di accento sotto la riga dell'autore e della licenza.
        licence.sourceUrl?.let { source ->
          Text(
            text = sourcesWord,
            modifier = Modifier
              .fluidPressable(onClick = { open(source) }, role = Role.Button, pressedScale = 1f)
              .semantics { contentDescription = "$sourcesWord, ${licence.name}" }
              .padding(vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

// La firma della R37 (senza `onOpenFailed`), per i binari gia' compilati, col suo ponte dei valori di serie. Nascosta al
// sorgente: chi compila vede solo quella con `onOpenFailed`.
@Composable
@Deprecated("La firma della R37, per i binari gia' compilati: usa quella con onOpenFailed", level = DeprecationLevel.HIDDEN)
@Suppress("ModifierParameter")
fun FluidLicenseDetails(
  licences: List<FluidLicense> = FluidEngineLicenses,
  modifier: Modifier = Modifier,
) = FluidLicenseDetails(licences, modifier, null)
