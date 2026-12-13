package dev.antigravity.fluidengine.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.navArgument
import dev.antigravity.fluidengine.foundation.FluidFormat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidFastScroller
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonLeading
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonList
import dev.antigravity.fluidengine.ui.fluid.FluidSkeletonTile
import dev.antigravity.fluidengine.ui.fluid.fluidFileGlyph
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenResult
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenWith
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareIntents
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.rememberFluidNoOtherAppNotice
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FormatListBulleted
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSelectionState
import dev.antigravity.fluidengine.ui.theme.FluidSelectionWashAlpha
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoRow
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoSection
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerThumbnail
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidFileViewerRoute
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidViewerThumbnail
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidGroupSegment
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.viewer.FluidFileThumbnailImage
import dev.antigravity.fluidengine.viewer.FluidThumbnailSource
import dev.antigravity.fluidengine.viewer.LocalFluidThumbnailSource
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerType
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.rememberFluidFileThumbnail
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import dev.antigravity.fluidengine.viewer.rememberFluidViewerResume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.util.Locale

/**
 * Le parole dello sfoglia-file (F8.18). Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano,
 * altrimenti inglese ([of]). `FluidFileBrowserStrings()` resta l'italiano, [english] l'inglese; un'app in un'altra
 * lingua passa le sue. I numeri sono già formattati da chi chiama.
 */
@Immutable
class FluidFileBrowserStrings(
  val browse: String = "Sfoglia",
  val recents: String = "Recenti",
  val locations: String = "Posizioni",
  val addLocation: String = "Aggiungi una posizione…",
  val addLocationDetail: String = "Una cartella del telefono o di un'app, come Drive",
  val removeLocation: String = "Togli dalle posizioni",
  val locationsFootnote: String = "Le cartelle che aggiungi restano qui. Tieni premuto su una cartella per toglierla: " +
    "i file restano dove sono.",
  val phone: String = "Sul telefono",
  val downloads: String = "Download",
  val media: String = "Foto e video",
  val folder: String = "Cartella",
  val more: String = "Altro",
  val select: String = "Seleziona",
  val icons: String = "Icone",
  val list: String = "Elenco",
  val name: String = "Nome",
  val kind: String = "Tipo",
  val date: String = "Data",
  val size: String = "Dimensione",
  val ascendingName: String = "Dalla A alla Z",
  val descendingName: String = "Dalla Z alla A",
  val newestFirst: String = "Prima i più recenti",
  val oldestFirst: String = "Prima i meno recenti",
  val largestFirst: String = "Prima i più grandi",
  val smallestFirst: String = "Prima i più piccoli",
  /**
   * Il campo di ricerca della cartella che si chiama così (R4: «Cerca», come File di iOS: il titolo della pagina dice già
   * dove si cerca, e «Cerca in» davanti a un nome come «In Fluid Glass» o «Su iPhone» ripeteva la preposizione).
   */
  val searchIn: (String) -> String = { "Cerca" },
  val items: (Int) -> String = { if (it == 1) "1 elemento" else "$it elementi" },
  val loading: String = "Caricamento",
  /**
   * F8.43 (E-24) · La riga in fondo a un elenco incompleto: quanti elementi la sorgente non è riuscita a leggere. Il
   * perché, se la sorgente lo dice, segue dopo un punto in mezzo («3 elementi non letti · Accesso negato»).
   */
  val unread: (Int) -> String = { if (it == 1) "1 elemento non letto" else "$it elementi non letti" },
  val failedTitle: String = "Non riesco a leggere la cartella",
  val failedDetail: String = "La posizione non risponde o il permesso non c'è più.",
  val retry: String = "Riprova",
  val emptyTitle: String = "Cartella vuota",
  val emptyDetail: String = "Qui non c'è ancora niente.",
  val noResults: (String) -> String = { "Nessun risultato per «$it»" },
  val noResultsDetail: String = "Prova con un'altra parola.",
  val noRecentsTitle: String = "Ancora niente",
  val noRecentsDetail: String = "I file che apri compaiono qui, dal più recente.",
  val open: String = "Apri",
  val share: String = "Condividi",
  /**
   * F8.30b · L'avviso di «Condividi» quando nessun'altra app riceve i file scelti: questa app non compare fra le scelte
   * (la regola di `FluidOpenWith`) e un foglio vuoto non si apre.
   */
  val noOtherAppToShare: String = "Nessun'altra app riceve questi file",
  val scrubber: String = "Scorri la cartella",
  val infoFile: String = "File",
  /** F8.96 (E-66) · Il titolo della sezione di una cartella nel pannello «Informazioni» (per un file è [infoFile]). */
  val infoFolder: String = "Cartella",
  val infoKind: String = "Tipo",
  val infoSize: String = "Dimensione",
  val infoModified: String = "Modificato",
  val infoWhere: String = "Posizione",
  val infoDetails: String = "Dettagli",
  /** Il nome di un tipo per TalkBack e per il pannello info. */
  val kindName: (FluidFileKind) -> String = { kind ->
    when (kind) {
      FluidFileKind.Image -> "Immagine"
      FluidFileKind.Video -> "Video"
      FluidFileKind.Audio -> "Audio"
      FluidFileKind.Pdf -> "PDF"
      FluidFileKind.Document -> "Documento"
      FluidFileKind.Spreadsheet -> "Foglio di calcolo"
      FluidFileKind.Presentation -> "Presentazione"
      FluidFileKind.Archive -> "Archivio"
      FluidFileKind.Text -> "Testo"
      FluidFileKind.Executable -> "Eseguibile"
      else -> "File"
    }
  },
  /** R38 · E-118 · Il tasto principale della modalità «scegli una cartella» (`pickFolder = true`). */
  val pickThisFolder: String = "Scegli questa cartella",
) {
  /** R38 · E-118 · Firma JVM della R37 a 50 campi (incluso il costruttore sintetico di default a 53 parametri) mantenuta per compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    browse: String = "Sfoglia",
    recents: String = "Recenti",
    locations: String = "Posizioni",
    addLocation: String = "Aggiungi una posizione…",
    addLocationDetail: String = "Una cartella del telefono o di un'app, come Drive",
    removeLocation: String = "Togli dalle posizioni",
    locationsFootnote: String = "Le cartelle che aggiungi restano qui. Tieni premuto su una cartella per toglierla: " +
      "i file restano dove sono.",
    phone: String = "Sul telefono",
    downloads: String = "Download",
    media: String = "Foto e video",
    folder: String = "Cartella",
    more: String = "Altro",
    select: String = "Seleziona",
    icons: String = "Icone",
    list: String = "Elenco",
    name: String = "Nome",
    kind: String = "Tipo",
    date: String = "Data",
    size: String = "Dimensione",
    ascendingName: String = "Dalla A alla Z",
    descendingName: String = "Dalla Z alla A",
    newestFirst: String = "Prima i più recenti",
    oldestFirst: String = "Prima i meno recenti",
    largestFirst: String = "Prima i più grandi",
    smallestFirst: String = "Prima i più piccoli",
    searchIn: (String) -> String = { "Cerca" },
    items: (Int) -> String = { if (it == 1) "1 elemento" else "$it elementi" },
    loading: String = "Caricamento",
    unread: (Int) -> String = { if (it == 1) "1 elemento non letto" else "$it elementi non letti" },
    failedTitle: String = "Non riesco a leggere la cartella",
    failedDetail: String = "La posizione non risponde o il permesso non c'è più.",
    retry: String = "Riprova",
    emptyTitle: String = "Cartella vuota",
    emptyDetail: String = "Qui non c'è ancora niente.",
    noResults: (String) -> String = { "Nessun risultato per «$it»" },
    noResultsDetail: String = "Prova con un'altra parola.",
    noRecentsTitle: String = "Ancora niente",
    noRecentsDetail: String = "I file che apri compaiono qui, dal più recente.",
    open: String = "Apri",
    share: String = "Condividi",
    noOtherAppToShare: String = "Nessun'altra app riceve questi file",
    scrubber: String = "Scorri la cartella",
    infoFile: String = "File",
    infoFolder: String = "Cartella",
    infoKind: String = "Tipo",
    infoSize: String = "Dimensione",
    infoModified: String = "Modificato",
    infoWhere: String = "Posizione",
    infoDetails: String = "Dettagli",
    kindName: (FluidFileKind) -> String = { kind ->
      when (kind) {
        FluidFileKind.Image -> "Immagine"
        FluidFileKind.Video -> "Video"
        FluidFileKind.Audio -> "Audio"
        FluidFileKind.Pdf -> "PDF"
        FluidFileKind.Document -> "Documento"
        FluidFileKind.Spreadsheet -> "Foglio di calcolo"
        FluidFileKind.Presentation -> "Presentazione"
        FluidFileKind.Archive -> "Archivio"
        FluidFileKind.Text -> "Testo"
        FluidFileKind.Executable -> "Eseguibile"
        else -> "File"
      }
    },
  ) : this(
    browse, recents, locations, addLocation, addLocationDetail, removeLocation, locationsFootnote, phone, downloads,
    media, folder, more, select, icons, list, name, kind, date, size, ascendingName, descendingName, newestFirst,
    oldestFirst, largestFirst, smallestFirst, searchIn, items, loading, unread, failedTitle, failedDetail, retry,
    emptyTitle, emptyDetail, noResults, noResultsDetail, noRecentsTitle, noRecentsDetail, open, share,
    noOtherAppToShare, scrubber, infoFile, infoFolder, infoKind, infoSize, infoModified, infoWhere, infoDetails,
    kindName, pickThisFolder = "Scegli questa cartella",
  )

  operator fun component1(): String = browse
  operator fun component2(): String = recents
  operator fun component3(): String = locations
  operator fun component4(): String = addLocation
  operator fun component5(): String = addLocationDetail
  operator fun component6(): String = removeLocation
  operator fun component7(): String = locationsFootnote
  operator fun component8(): String = phone
  operator fun component9(): String = downloads
  operator fun component10(): String = media
  operator fun component11(): String = folder
  operator fun component12(): String = more
  operator fun component13(): String = select
  operator fun component14(): String = icons
  operator fun component15(): String = list
  operator fun component16(): String = name
  operator fun component17(): String = kind
  operator fun component18(): String = date
  operator fun component19(): String = size
  operator fun component20(): String = ascendingName
  operator fun component21(): String = descendingName
  operator fun component22(): String = newestFirst
  operator fun component23(): String = oldestFirst
  operator fun component24(): String = largestFirst
  operator fun component25(): String = smallestFirst
  operator fun component26(): (String) -> String = searchIn
  operator fun component27(): (Int) -> String = items
  operator fun component28(): String = loading
  operator fun component29(): (Int) -> String = unread
  operator fun component30(): String = failedTitle
  operator fun component31(): String = failedDetail
  operator fun component32(): String = retry
  operator fun component33(): String = emptyTitle
  operator fun component34(): String = emptyDetail
  operator fun component35(): (String) -> String = noResults
  operator fun component36(): String = noResultsDetail
  operator fun component37(): String = noRecentsTitle
  operator fun component38(): String = noRecentsDetail
  operator fun component39(): String = open
  operator fun component40(): String = share
  operator fun component41(): String = noOtherAppToShare
  operator fun component42(): String = scrubber
  operator fun component43(): String = infoFile
  operator fun component44(): String = infoFolder
  operator fun component45(): String = infoKind
  operator fun component46(): String = infoSize
  operator fun component47(): String = infoModified
  operator fun component48(): String = infoWhere
  operator fun component49(): String = infoDetails
  operator fun component50(): (FluidFileKind) -> String = kindName
  operator fun component51(): String = pickThisFolder

  fun copy(
    browse: String = this.browse,
    recents: String = this.recents,
    locations: String = this.locations,
    addLocation: String = this.addLocation,
    addLocationDetail: String = this.addLocationDetail,
    removeLocation: String = this.removeLocation,
    locationsFootnote: String = this.locationsFootnote,
    phone: String = this.phone,
    downloads: String = this.downloads,
    media: String = this.media,
    folder: String = this.folder,
    more: String = this.more,
    select: String = this.select,
    icons: String = this.icons,
    list: String = this.list,
    name: String = this.name,
    kind: String = this.kind,
    date: String = this.date,
    size: String = this.size,
    ascendingName: String = this.ascendingName,
    descendingName: String = this.descendingName,
    newestFirst: String = this.newestFirst,
    oldestFirst: String = this.oldestFirst,
    largestFirst: String = this.largestFirst,
    smallestFirst: String = this.smallestFirst,
    searchIn: (String) -> String = this.searchIn,
    items: (Int) -> String = this.items,
    loading: String = this.loading,
    unread: (Int) -> String = this.unread,
    failedTitle: String = this.failedTitle,
    failedDetail: String = this.failedDetail,
    retry: String = this.retry,
    emptyTitle: String = this.emptyTitle,
    emptyDetail: String = this.emptyDetail,
    noResults: (String) -> String = this.noResults,
    noResultsDetail: String = this.noResultsDetail,
    noRecentsTitle: String = this.noRecentsTitle,
    noRecentsDetail: String = this.noRecentsDetail,
    open: String = this.open,
    share: String = this.share,
    noOtherAppToShare: String = this.noOtherAppToShare,
    scrubber: String = this.scrubber,
    infoFile: String = this.infoFile,
    infoFolder: String = this.infoFolder,
    infoKind: String = this.infoKind,
    infoSize: String = this.infoSize,
    infoModified: String = this.infoModified,
    infoWhere: String = this.infoWhere,
    infoDetails: String = this.infoDetails,
    kindName: (FluidFileKind) -> String = this.kindName,
    pickThisFolder: String = this.pickThisFolder,
  ): FluidFileBrowserStrings = FluidFileBrowserStrings(
    browse, recents, locations, addLocation, addLocationDetail, removeLocation, locationsFootnote, phone, downloads,
    media, folder, more, select, icons, list, name, kind, date, size, ascendingName, descendingName, newestFirst,
    oldestFirst, largestFirst, smallestFirst, searchIn, items, loading, unread, failedTitle, failedDetail, retry,
    emptyTitle, emptyDetail, noResults, noResultsDetail, noRecentsTitle, noRecentsDetail, open, share,
    noOtherAppToShare, scrubber, infoFile, infoFolder, infoKind, infoSize, infoModified, infoWhere, infoDetails,
    kindName, pickThisFolder,
  )

  /** R38 · E-118 · `copy` della R37 a 50 campi mantenuta per compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    browse: String = this.browse,
    recents: String = this.recents,
    locations: String = this.locations,
    addLocation: String = this.addLocation,
    addLocationDetail: String = this.addLocationDetail,
    removeLocation: String = this.removeLocation,
    locationsFootnote: String = this.locationsFootnote,
    phone: String = this.phone,
    downloads: String = this.downloads,
    media: String = this.media,
    folder: String = this.folder,
    more: String = this.more,
    select: String = this.select,
    icons: String = this.icons,
    list: String = this.list,
    name: String = this.name,
    kind: String = this.kind,
    date: String = this.date,
    size: String = this.size,
    ascendingName: String = this.ascendingName,
    descendingName: String = this.descendingName,
    newestFirst: String = this.newestFirst,
    oldestFirst: String = this.oldestFirst,
    largestFirst: String = this.largestFirst,
    smallestFirst: String = this.smallestFirst,
    searchIn: (String) -> String = this.searchIn,
    items: (Int) -> String = this.items,
    loading: String = this.loading,
    unread: (Int) -> String = this.unread,
    failedTitle: String = this.failedTitle,
    failedDetail: String = this.failedDetail,
    retry: String = this.retry,
    emptyTitle: String = this.emptyTitle,
    emptyDetail: String = this.emptyDetail,
    noResults: (String) -> String = this.noResults,
    noResultsDetail: String = this.noResultsDetail,
    noRecentsTitle: String = this.noRecentsTitle,
    noRecentsDetail: String = this.noRecentsDetail,
    open: String = this.open,
    share: String = this.share,
    noOtherAppToShare: String = this.noOtherAppToShare,
    scrubber: String = this.scrubber,
    infoFile: String = this.infoFile,
    infoFolder: String = this.infoFolder,
    infoKind: String = this.infoKind,
    infoSize: String = this.infoSize,
    infoModified: String = this.infoModified,
    infoWhere: String = this.infoWhere,
    infoDetails: String = this.infoDetails,
    kindName: (FluidFileKind) -> String = this.kindName,
  ): FluidFileBrowserStrings = copy(
    browse, recents, locations, addLocation, addLocationDetail, removeLocation, locationsFootnote, phone, downloads,
    media, folder, more, select, icons, list, name, kind, date, size, ascendingName, descendingName, newestFirst,
    oldestFirst, largestFirst, smallestFirst, searchIn, items, loading, unread, failedTitle, failedDetail, retry,
    emptyTitle, emptyDetail, noResults, noResultsDetail, noRecentsTitle, noRecentsDetail, open, share,
    noOtherAppToShare, scrubber, infoFile, infoFolder, infoKind, infoSize, infoModified, infoWhere, infoDetails,
    kindName, pickThisFolder = this.pickThisFolder,
  )

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FluidFileBrowserStrings) return false
    return browse == other.browse &&
      recents == other.recents &&
      locations == other.locations &&
      addLocation == other.addLocation &&
      addLocationDetail == other.addLocationDetail &&
      removeLocation == other.removeLocation &&
      locationsFootnote == other.locationsFootnote &&
      phone == other.phone &&
      downloads == other.downloads &&
      media == other.media &&
      folder == other.folder &&
      more == other.more &&
      select == other.select &&
      icons == other.icons &&
      list == other.list &&
      name == other.name &&
      kind == other.kind &&
      date == other.date &&
      size == other.size &&
      ascendingName == other.ascendingName &&
      descendingName == other.descendingName &&
      newestFirst == other.newestFirst &&
      oldestFirst == other.oldestFirst &&
      largestFirst == other.largestFirst &&
      smallestFirst == other.smallestFirst &&
      searchIn == other.searchIn &&
      items == other.items &&
      loading == other.loading &&
      unread == other.unread &&
      failedTitle == other.failedTitle &&
      failedDetail == other.failedDetail &&
      retry == other.retry &&
      emptyTitle == other.emptyTitle &&
      emptyDetail == other.emptyDetail &&
      noResults == other.noResults &&
      noResultsDetail == other.noResultsDetail &&
      noRecentsTitle == other.noRecentsTitle &&
      noRecentsDetail == other.noRecentsDetail &&
      open == other.open &&
      share == other.share &&
      noOtherAppToShare == other.noOtherAppToShare &&
      scrubber == other.scrubber &&
      infoFile == other.infoFile &&
      infoFolder == other.infoFolder &&
      infoKind == other.infoKind &&
      infoSize == other.infoSize &&
      infoModified == other.infoModified &&
      infoWhere == other.infoWhere &&
      infoDetails == other.infoDetails &&
      kindName == other.kindName &&
      pickThisFolder == other.pickThisFolder
  }

  override fun hashCode(): Int {
    var result = browse.hashCode()
    result = 31 * result + recents.hashCode()
    result = 31 * result + locations.hashCode()
    result = 31 * result + addLocation.hashCode()
    result = 31 * result + addLocationDetail.hashCode()
    result = 31 * result + removeLocation.hashCode()
    result = 31 * result + locationsFootnote.hashCode()
    result = 31 * result + phone.hashCode()
    result = 31 * result + downloads.hashCode()
    result = 31 * result + media.hashCode()
    result = 31 * result + folder.hashCode()
    result = 31 * result + more.hashCode()
    result = 31 * result + select.hashCode()
    result = 31 * result + icons.hashCode()
    result = 31 * result + list.hashCode()
    result = 31 * result + name.hashCode()
    result = 31 * result + kind.hashCode()
    result = 31 * result + date.hashCode()
    result = 31 * result + size.hashCode()
    result = 31 * result + ascendingName.hashCode()
    result = 31 * result + descendingName.hashCode()
    result = 31 * result + newestFirst.hashCode()
    result = 31 * result + oldestFirst.hashCode()
    result = 31 * result + largestFirst.hashCode()
    result = 31 * result + smallestFirst.hashCode()
    result = 31 * result + searchIn.hashCode()
    result = 31 * result + items.hashCode()
    result = 31 * result + loading.hashCode()
    result = 31 * result + unread.hashCode()
    result = 31 * result + failedTitle.hashCode()
    result = 31 * result + failedDetail.hashCode()
    result = 31 * result + retry.hashCode()
    result = 31 * result + emptyTitle.hashCode()
    result = 31 * result + emptyDetail.hashCode()
    result = 31 * result + noResults.hashCode()
    result = 31 * result + noResultsDetail.hashCode()
    result = 31 * result + noRecentsTitle.hashCode()
    result = 31 * result + noRecentsDetail.hashCode()
    result = 31 * result + open.hashCode()
    result = 31 * result + share.hashCode()
    result = 31 * result + noOtherAppToShare.hashCode()
    result = 31 * result + scrubber.hashCode()
    result = 31 * result + infoFile.hashCode()
    result = 31 * result + infoFolder.hashCode()
    result = 31 * result + infoKind.hashCode()
    result = 31 * result + infoSize.hashCode()
    result = 31 * result + infoModified.hashCode()
    result = 31 * result + infoWhere.hashCode()
    result = 31 * result + infoDetails.hashCode()
    result = 31 * result + kindName.hashCode()
    result = 31 * result + pickThisFolder.hashCode()
    return result
  }

  override fun toString(): String =
    "FluidFileBrowserStrings(browse=$browse, recents=$recents, locations=$locations, folder=$folder, " +
      "open=$open, share=$share, pickThisFolder=$pickThisFolder)"

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidFileBrowserStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidFileBrowserStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidFileBrowserStrings = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese, come File di iOS in inglese. */
    fun english(): FluidFileBrowserStrings = FluidFileBrowserStrings(
      browse = "Browse",
      recents = "Recents",
      locations = "Locations",
      addLocation = "Add a location…",
      addLocationDetail = "A folder on the phone or in an app, like Drive",
      removeLocation = "Remove from locations",
      locationsFootnote = "The folders you add stay here. Touch and hold a folder to remove it: " +
        "the files stay where they are.",
      phone = "On this phone",
      downloads = "Downloads",
      media = "Photos and videos",
      folder = "Folder",
      more = "More",
      select = "Select",
      icons = "Icons",
      list = "List",
      name = "Name",
      kind = "Kind",
      date = "Date",
      size = "Size",
      ascendingName = "A to Z",
      descendingName = "Z to A",
      newestFirst = "Newest first",
      oldestFirst = "Oldest first",
      largestFirst = "Largest first",
      smallestFirst = "Smallest first",
      searchIn = { "Search" },
      items = { if (it == 1) "1 item" else "$it items" },
      loading = "Loading",
      unread = { if (it == 1) "1 item couldn't be read" else "$it items couldn't be read" },
      failedTitle = "Can't read the folder",
      failedDetail = "The location isn't responding, or the permission is gone.",
      retry = "Try again",
      emptyTitle = "Empty folder",
      emptyDetail = "Nothing here yet.",
      noResults = { "No results for “$it”" },
      noResultsDetail = "Try a different word.",
      noRecentsTitle = "Nothing yet",
      noRecentsDetail = "Files you open show up here, most recent first.",
      open = "Open",
      share = "Share",
      noOtherAppToShare = "No other app can receive these files",
      scrubber = "Scroll the folder",
      infoFile = "File",
      infoFolder = "Folder",
      infoKind = "Kind",
      infoSize = "Size",
      infoModified = "Modified",
      infoWhere = "Where",
      infoDetails = "Details",
      kindName = { kind ->
        when (kind) {
          FluidFileKind.Image -> "Image"
          FluidFileKind.Video -> "Video"
          FluidFileKind.Audio -> "Audio"
          FluidFileKind.Pdf -> "PDF"
          FluidFileKind.Document -> "Document"
          FluidFileKind.Spreadsheet -> "Spreadsheet"
          FluidFileKind.Presentation -> "Presentation"
          FluidFileKind.Archive -> "Archive"
          FluidFileKind.Text -> "Text"
          FluidFileKind.Executable -> "Executable"
          else -> "File"
        }
      },
      pickThisFolder = "Choose this folder",
    )
  }
}

/**
 * Lo stato dello sfoglia-file: come si mostrano le cartelle ([layout]) e in che ordine ([sort]), uguali per tutte come
 * in File, e le cartelle aperte, tenute (al più [MaxFolders]) perché tornando indietro siano ancora lì, allo stesso
 * punto. [layout], [sort] e la ricerca di ogni cartella aperta sopravvivono alla ricreazione; le cartelle si rileggono.
 */
@Stable
class FluidFileBrowserState internal constructor(
  private val scope: CoroutineScope,
  layout: FluidFileLayout = FluidFileLayout.Grid,
  sort: FluidFileSort = FluidFileSort(),
  /**
   * R4 (Muse 41): le ricerche delle cartelle aperte prima di una ricreazione, per chiave di cartella. Ognuna torna quando
   * la sua cartella si riapre; prima il campo si svuotava girando il telefono.
   */
  private val restoredQueries: MutableMap<String, String> = HashMap(),
) {
  var layout: FluidFileLayout by mutableStateOf(layout)
  var sort: FluidFileSort by mutableStateOf(sort)
    private set

  private val folders = LinkedHashMap<String, FluidFileFolderState>(16, 0.75f, true)
  internal val known = HashMap<String, FluidFileSource>()
  internal val folderItems = HashMap<String, FluidFileItem>()

  /** R38 · E-118 · Ricorda il [FluidFileItem] originale di una sottocartella aperta per restituirlo con `pickFolder`. */
  internal fun rememberFolderItem(sourceId: String, item: FluidFileItem) {
    if (item.isFolder) folderItems["$sourceId/${item.id}"] = item
  }

  /** R38 · E-118 · Il [FluidFileItem] ricordato per la cartella [folder] di [sourceId], se noto. */
  internal fun folderItem(sourceId: String, folder: String?): FluidFileItem? =
    folder?.let { folderItems["$sourceId/$it"] }

  /** Cambia l'ordine di tutte le cartelle aperte (i Recenti hanno il loro, dall'ultimo aperto, come in File). */
  fun sortBy(sort: FluidFileSort) {
    this.sort = sort
    folders.values.filter { it.source.id != FluidFileRecents.SourceId }.forEach { it.sortBy(sort) }
  }

  /** La cartella [folder] (null: la radice) di [source], aperta o ritrovata. */
  fun folder(source: FluidFileSource, folder: String?, name: String): FluidFileFolderState {
    known[source.id] = source
    val key = "${source.id}/${folder.orEmpty()}"
    val recents = source.id == FluidFileRecents.SourceId
    val state = folders.getOrPut(key) {
      FluidFileFolderState(source, folder, name, scope, if (recents) FluidFileSort.of(FluidFileSortKey.Date) else sort,
        initialQuery = restoredQueries.remove(key).orEmpty())
    }
    while (folders.size > MaxFolders) folders.remove(folders.keys.first())
    if (!recents) state.sortBy(sort)
    return state
  }

  /**
   * F8.49 (E-36 di Pampa Archive) · La cartella [folder] (null: la radice) della sorgente [sourceId] **se è già aperta**,
   * altrimenti null: non la crea e non cambia niente (l'ordine, la ricerca, quali cartelle restano tenute). Serve a
   * «Mostra nella cartella»: l'app guarda se la cartella c'è, con le righe già lette ([FluidFileFolderState.items]) e il
   * punto della lista ([FluidFileFolderState.listState]), prima di andarci. Null per una cartella mai aperta, o uscita fra
   * le [MaxFolders] tenute. Per aprirla c'è [folder].
   *
   * ```kotlin
   * val open = state.openedFolder(source.id, "/Download")
   * ```
   */
  // Si scorre invece di chiedere per chiave: la mappa tiene le cartelle in ordine d'uso, e una lettura per chiave la
  // sposterebbe in fondo.
  fun openedFolder(sourceId: String, folder: String?): FluidFileFolderState? {
    val key = "$sourceId/${folder.orEmpty()}"
    return folders.entries.firstOrNull { it.key == key }?.value
  }

  /** La cartella già aperta, per la rotta che la mostra: a differenza di [openedFolder] conta come uso. */
  internal fun opened(sourceId: String, folder: String?): FluidFileFolderState? = folders["$sourceId/${folder.orEmpty()}"]

  companion object {
    /** Le cartelle tenute aperte: 12, a occhio (25 novembre 2026). */
    const val MaxFolders: Int = 12

    internal fun saver(scope: CoroutineScope) = listSaver<FluidFileBrowserState, Any>(
      save = { state ->
        // Le ricerche in corso, a coppie «cartella, testo»: quelle delle cartelle aperte, piu' quelle non ancora riaperte
        // da una ricreazione di prima.
        val queries = LinkedHashMap(state.restoredQueries)
        state.folders.forEach { (key, folder) -> if (folder.query.isBlank()) queries.remove(key) else queries[key] = folder.query }
        listOf(state.layout.toString(), state.sort.key.toString(), state.sort.descending) +
          queries.entries.take(MaxFolders).flatMap { listOf(it.key, it.value) }
      },
      restore = { saved ->
        val layout = if (saved[0] == FluidFileLayout.List.toString()) FluidFileLayout.List else FluidFileLayout.Grid
        val key = FluidFileSortKey.all.firstOrNull { it.toString() == saved[1] } ?: FluidFileSortKey.Name
        val queries = saved.drop(3).chunked(2).filter { it.size == 2 }.associateTo(HashMap()) { it[0] as String to it[1] as String }
        FluidFileBrowserState(scope, layout, FluidFileSort(key, saved[2] as Boolean), queries)
      },
    )
  }
}

/** Uno stato dello sfoglia-file che sopravvive alla ricreazione (vista e ordine). */
@Composable
fun rememberFluidFileBrowserState(
  layout: FluidFileLayout = FluidFileLayout.Grid,
  sort: FluidFileSort = FluidFileSort(),
): FluidFileBrowserState {
  val scope = rememberCoroutineScope()
  return rememberSaveable(saver = FluidFileBrowserState.saver(scope)) { FluidFileBrowserState(scope, layout, sort) }
}

/** I tag delle prove (e delle riprese). */
object FluidFileBrowserTags {
  /** La scheda «Sfoglia»: le posizioni. */
  const val Browse = "fluid-files:sfoglia"
  /** La scheda «Recenti»: i file aperti, dal più recente. */
  const val Recents = "fluid-files:recenti"
  /** Il segmentato «Recenti | Sfoglia» in cima alla prima pagina (F8.18b). */
  const val Tabs = "fluid-files:schede"
  const val AddLocation = "fluid-files:aggiungi"
  const val Folder = "fluid-files:cartella"
  fun location(id: String) = "fluid-files:posizione:$id"
  fun item(id: String) = "fluid-files:elemento:$id"
  /** F8.43 (E-24): la riga dell'elenco incompleto ([FluidFileUnreadNote]). */
  const val Unread = "fluid-files:non-letti"
  /** F8.56 (E-38): l'icona del tipo che sta al posto della miniatura che non c'è, in una tessera o in una riga. */
  fun typeIcon(id: String) = "fluid-files:icona:$id"
  /** F8.62 (E-48): il posto del tasto del menu a fine riga ([FluidFileRow] con `menuButton`). */
  fun itemMenu(id: String) = "fluid-files:menu:$id"
  /** R38 · E-118: il tasto «Scegli questa cartella» nella modalità `pickFolder = true`. */
  const val PickFolder = "fluid-files:scegli-cartella"
}

/**
 * R38 · E-118 · Costruisce il [FluidFileItem] che rappresenta la cartella attualmente aperta [folder] quando l'utente
 * conferma «Scegli questa cartella» in `FluidFileBrowser(pickFolder = true)`. Se la sottocartella è già stata
 * incontrata durante la navigazione ([cached]), ne conserva i metadati originali (`uri`, `childCount`, `revision`);
 * per la radice di una sorgente nota (`FluidAppFolderSource`, `FluidDocumentTreeSource`) valorizza l'`uri` della radice.
 */
internal fun fluidCurrentFolderItem(folder: FluidFileFolderState, cached: FluidFileItem?): FluidFileItem {
  val id = folder.folder.orEmpty()
  val computedUri = when (val src = folder.source) {
    is FluidAppFolderSource -> {
      val target = if (id.isEmpty()) src.root else File(src.root, id)
      Uri.fromFile(target)
    }
    is FluidDocumentTreeSource -> {
      DocumentsContract.buildDocumentUriUsingTree(src.treeUri, if (id.isEmpty()) src.rootId else id)
    }
    else -> null
  }
  if (cached != null && cached.isFolder && cached.id == id) {
    return if (cached.uri != null || computedUri == null) cached else cached.copy(uri = computedUri)
  }
  return FluidFileItem(
    id = id,
    name = folder.name,
    isFolder = true,
    uri = computedUri,
  )
}

/**
 * R38 · E-118 · Regola pura di selezionabilità di un elemento nello sfoglia-file: in modalità normale solo i file sono
 * selezionabili, in modalità «scegli una cartella» ([pickFolder]) solo le cartelle.
 */
internal fun fluidSelectableInMode(item: FluidFileItem, pickFolder: Boolean): Boolean =
  if (pickFolder) item.isFolder else !item.isFolder

/**
 * **Lo sfoglia-file** (F8.18, `sfoglia-file`): la pagina di vetro per sfogliare, cercare e scegliere i file, come File di
 * iOS 26 (`UIDocumentBrowserViewController`; per scegliere, `fileImporter` di SwiftUI). Una pagina intera con le sue
 * rotte, da mettere dove l'app vuole (una scheda, una rotta, un foglio): tutto si muove con le pagine di `FluidNavHost`.
 *
 * - **Recenti | Sfoglia** in alto (F8.18b, scelta di Alessio): un segmentato sotto il titolo, come le schede di File
 *   sull'iPhone. Si apre sui **Recenti** se ce n'è almeno uno, se no su **Sfoglia**, e la scheda scelta resta tornando
 *   indietro. **Recenti** è una cartella come le altre (griglia o elenco, ricerca, selezione) con i file aperti, dal più
 *   recente. **Sfoglia** sono le **posizioni**: le sorgenti dell'app ([sources]: la sua cartella, un cloud, gli
 *   allegati) e le cartelle concesse dall'utente ([locations], col selettore di sistema: il telefono e le app con un
 *   `DocumentsProvider`), con «Aggiungi una posizione…» in fondo.
 * - **Una cartella**: il nome in alto (il titolo grande che si ritira), **Icone** (la griglia con le miniature vere di
 *   `engine-viewer`) o **Elenco**, l'ordine (nome, tipo, data, dimensione, il secondo tocco inverte) e «Seleziona» nel
 *   menu «•••», «Cerca» sotto il titolo (R4: come File di iOS), lo scorrimento rapido per le cartelle lunghe. Le cartelle stanno prima dei
 *   file. Migliaia di file arrivano a pagine ([FluidFileFolderState]); mentre si aspetta, le tessere vuote; se la
 *   posizione non risponde, «Riprova».
 * - **Aprire**: un file si apre nei visori dell'engine **dalla sua miniatura e ci torna** (il viaggio d'oro di F6C.10),
 *   sfogliando gli altri file della cartella (quelli che si vedono, anche filtrati dalla ricerca), col pannello info,
 *   «Condividi» e «Apri con…»; e **riparte dal punto in cui era stato lasciato** (`rememberFluidViewerResume`). Il
 *   tipo decide il preset; con i moduli di famiglia (`engine-viewer-all`) si aprono anche Office, archivi e il resto.
 * - **Scegliere** ([onPick]): come il selettore di documenti di iOS, un tocco su un file lo sceglie; per sceglierne
 *   più d'uno, «Seleziona» e poi «Apri».
 *
 * **Il confine** (la scheda dell'idea): l'engine sfoglia, ordina, cerca, sceglie e apre. Copiare, spostare,
 * rinominare, cancellare sono dell'app: li dà come azioni della selezione ([selectionActions]).
 *
 * @param sources le sorgenti dell'app, in cima alle posizioni.
 * @param locations le cartelle concesse ([rememberFluidFileLocations]); null: niente «Aggiungi una posizione…».
 * @param recents i recenti ([rememberFluidFileRecents]); null: niente «Recenti» e niente schede, solo «Sfoglia».
 * @param onBack il tasto indietro della prima pagina (Recenti o Sfoglia); null se è la radice dell'app.
 * @param onPick la scelta dei file (il modo `fileImporter`): un tocco su un file lo consegna, la selezione ne consegna
 *   più d'uno; null, lo sfoglia-file apre i file nel visore.
 * @param selectionActions le azioni dell'app sui file scelti (Sposta, Elimina…), nella barra della selezione.
 * @param openWith «Apri con…» di un file nel visore; [share] «Condividi» di un file o dei file scelti. Di serie si
 *   condividono gli indirizzi `content://` col foglio di sistema; un file dell'app (`file://`) ha bisogno del
 *   `FileProvider` dell'app, quindi di [share].
 * @param media il contenuto di un video o di un audio col player dell'app (come in `rememberFluidViewerFiles`).
 * @param addLocationHint dove apre il selettore di «Aggiungi una posizione…» (di serie la memoria interna); null, dove
 *   vuole il sistema.
 * @param pickFolder R38 · E-118 · modalità «scegli una cartella»: si naviga nelle posizioni e nelle sottocartelle, i
 *   file non si scelgono né aprono il visore, e in ogni cartella compare il tasto «Scegli questa cartella»
 *   ([FluidFileBrowserStrings.pickThisFolder], tag [FluidFileBrowserTags.PickFolder]) che consegna la cartella corrente
 *   a [onPick] (anche se vuota).
 */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidFileBrowser(
  modifier: Modifier = Modifier,
  state: FluidFileBrowserState = rememberFluidFileBrowserState(),
  sources: List<FluidFileSource> = emptyList(),
  locations: FluidFileLocations? = rememberFluidFileLocations(),
  recents: FluidFileRecents? = rememberFluidFileRecents(),
  onBack: (() -> Unit)? = null,
  onPick: ((List<FluidFileItem>) -> Unit)? = null,
  selectionActions: (FluidToolbarScope.(List<FluidFileItem>) -> Unit)? = null,
  openWith: ((FluidViewerFile) -> Unit)? = null,
  share: ((List<FluidFileItem>) -> Unit)? = null,
  media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  addLocationHint: Uri? = FluidFileLocations.PhoneHint,
) = FluidFileBrowser(
  modifier = modifier,
  state = state,
  sources = sources,
  locations = locations,
  recents = recents,
  onBack = onBack,
  onPick = onPick,
  selectionActions = selectionActions,
  openWith = openWith,
  share = share,
  media = media,
  strings = strings,
  addLocationHint = addLocationHint,
  pickFolder = false,
)

@Composable
fun FluidFileBrowser(
  modifier: Modifier = Modifier,
  state: FluidFileBrowserState = rememberFluidFileBrowserState(),
  sources: List<FluidFileSource> = emptyList(),
  locations: FluidFileLocations? = rememberFluidFileLocations(),
  recents: FluidFileRecents? = rememberFluidFileRecents(),
  onBack: (() -> Unit)? = null,
  onPick: ((List<FluidFileItem>) -> Unit)? = null,
  selectionActions: (FluidToolbarScope.(List<FluidFileItem>) -> Unit)? = null,
  openWith: ((FluidViewerFile) -> Unit)? = null,
  share: ((List<FluidFileItem>) -> Unit)? = null,
  media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  addLocationHint: Uri? = FluidFileLocations.PhoneHint,
  pickFolder: Boolean = false,
) {
  val context = LocalContext.current
  // F8.30b: senza un'altra app che riceve i file, l'avviso è la notifica di vetro dell'engine (il Toast solo senza).
  val shareNotice = rememberFluidNoOtherAppNotice(strings.noOtherAppToShare)
  val shareWithSystem: (List<FluidFileItem>) -> Unit = { items ->
    shareItems(context, items, title = strings.items(items.size), onNoOtherApp = { shareNotice(null) })
  }
  val nav = rememberFluidNavController()
  val namespace = rememberFluidGlassNamespace()
  locations?.words = strings
  recents?.words = strings
  val currentSources by rememberUpdatedState(sources)
  val currentLocations by rememberUpdatedState(locations)
  val currentRecents by rememberUpdatedState(recents)
  val currentPick by rememberUpdatedState(onPick)
  val currentPickFolder by rememberUpdatedState(pickFolder)
  val currentActions by rememberUpdatedState(selectionActions)
  val currentShare by rememberUpdatedState(share)
  val currentOpenWith by rememberUpdatedState(openWith)
  val currentMedia by rememberUpdatedState(media)
  val currentStrings by rememberUpdatedState(strings)
  val currentBack by rememberUpdatedState(onBack)
  // Una volta al giorno (alla prima apertura del processo): fuori i recenti dei file che non ci sono più.
  LaunchedEffect(recents) { recents?.let { if (it.entries.isNotEmpty()) it.prune(context) } }

  fun sourceById(id: String): FluidFileSource? =
    currentSources.firstOrNull { it.id == id } ?: currentLocations?.sources?.firstOrNull { it.id == id }
      ?: currentRecents?.source?.takeIf { it.id == id } ?: state.known[id]

  // F8.89 (E-60, E-61): la sorgente vera di un elemento; per un recente quella da cui è stato aperto.
  fun originOf(folder: FluidFileFolderState, item: FluidFileItem): FluidFileSource? =
    if (folder.source.id == FluidFileRecents.SourceId) currentRecents?.sourceOf(item)?.let(::sourceById) else folder.source

  // F8.89 (E-60): le miniature già fatte della sorgente della cartella, o quelle date dall'app intorno allo sfoglia-file.
  // Nei recenti si chiedono alla sorgente di ogni file.
  val outerThumbnails = LocalFluidThumbnailSource.current
  val currentOuterThumbnails by rememberUpdatedState(outerThumbnails)
  val recentThumbnails = remember {
    FluidThumbnailSource { context, file, sizePx ->
      val origin = currentRecents?.entries?.firstOrNull { it.item.uri == file.uri }?.sourceId?.let(::sourceById)
      (origin?.thumbnails ?: currentOuterThumbnails)?.thumbnail(context, file, sizePx)
    }
  }
  fun thumbnailsOf(folder: FluidFileFolderState): FluidThumbnailSource? =
    if (folder.source.id == FluidFileRecents.SourceId) recentThumbnails else folder.source.thumbnails ?: outerThumbnails

  fun folderOf(entry: NavBackStackEntry): FluidFileFolderState? {
    val sourceId = entry.arguments?.getString(ArgSource)?.let(Uri::decode) ?: return null
    val folder = entry.arguments?.getString(ArgFolder)?.let(Uri::decode)?.takeUnless { it == RootFolder }
    state.opened(sourceId, folder)?.let { return it }
    val source = sourceById(sourceId) ?: return null
    val name = entry.arguments?.getString(ArgName)?.let(Uri::decode) ?: source.title
    return state.folder(source, folder, name)
  }

  val open: (FluidFileFolderState, FluidFileItem) -> Unit = { folder, item ->
    val pick = currentPick
    if (item.isFolder) {
      state.rememberFolderItem(folder.source.id, item)
      nav.navigate(folderRoute(folder.source.id, item.id, item.name))
    } else if (currentPickFolder) {
      // R38 · E-118: in modalità «scegli una cartella» i file non si scelgono né aprono il visore.
    } else if (pick != null) {
      // Come il selettore di documenti di iOS: un tocco sceglie il file. Più file: «Seleziona».
      pick(listOf(item))
    } else {
      val index = folder.files.indexOfFirst { it.id == item.id }
      if (index >= 0) {
        val origin = if (folder.source.id == FluidFileRecents.SourceId) currentRecents?.sourceOf(item) ?: folder.source.id
          else folder.source.id
        currentRecents?.record(origin, item)
        nav.navigate(viewerRoute(folder.source.id, folder.folder, index))
      }
    }
  }

  FluidNavHost(nav, BrowseRoute, modifier.fillMaxSize()) {
    composable(BrowseRoute) {
      val recents = currentRecents.takeUnless { currentPickFolder }
      // F8.18b: «Recenti | Sfoglia» in alto, come le schede di File sull'iPhone. Si apre sui Recenti se ce n'è uno; la
      // scheda resta tornando da una cartella o da un file (è salvata con la pagina). In modalità `pickFolder` i Recenti
      // contengono solo file, quindi la radice mostra direttamente Sfoglia.
      var tab by rememberSaveable { mutableStateOf(if (recents?.entries?.isNotEmpty() == true) TabRecents else TabBrowse) }
      val tabs: (LazyListScope.() -> Unit)? = if (recents == null) null else ({
        item(key = "schede") { RootTabs(tab, { tab = it }, currentStrings) }
      })
      if (recents != null && tab == TabRecents) {
        val folder = remember(recents, state) { state.folder(recents.source, null, currentStrings.recents) }
        WithThumbnails(thumbnailsOf(folder), { item -> originOf(folder, item)?.viewerOptions(item) }) {
          FolderPage(folder, state, namespace, currentStrings, onBack = currentBack, header = tabs,
            modifier = Modifier.testTag(FluidFileBrowserTags.Recents),
            onOpen = { open(folder, it) }, onPick = currentPick, selectionActions = currentActions,
            share = { items -> currentShare?.invoke(items) ?: shareWithSystem(items) },
            canShare = { items -> currentShare != null || items.all { it.uri?.scheme == "content" } },
            pickFolder = currentPickFolder)
        }
      } else {
        BrowsePage(
          sources = currentSources,
          locations = currentLocations,
          strings = currentStrings,
          onBack = currentBack,
          hint = addLocationHint,
          header = tabs,
          onOpen = { source -> nav.navigate(folderRoute(source.id, null, source.title)) },
        )
      }
    }
    composable(FolderRoutePattern, arguments = listOf(
      navArgument(ArgSource) { type = NavType.StringType },
      navArgument(ArgFolder) { type = NavType.StringType },
      navArgument(ArgName) { type = NavType.StringType },
    )) { entry ->
      val folder = remember(entry) { folderOf(entry) }
      if (folder == null) {
        FluidScreen(title = currentStrings.folder, onBack = { nav.popBackStack() }) {
          item { FluidEmptyState(currentStrings.failedTitle, currentStrings.failedDetail) }
        }
      } else {
        WithThumbnails(thumbnailsOf(folder), { item -> originOf(folder, item)?.viewerOptions(item) }) {
          FolderPage(folder, state, namespace, currentStrings, onBack = { nav.popBackStack() },
            onOpen = { open(folder, it) }, onPick = currentPick, selectionActions = currentActions,
            share = { items -> currentShare?.invoke(items) ?: shareWithSystem(items) },
            canShare = { items -> currentShare != null || items.all { it.uri?.scheme == "content" } },
            pickFolder = currentPickFolder)
        }
      }
    }
    fluidFileViewerRoute(ViewerRoutePattern, arguments = listOf(
      navArgument(ArgSource) { type = NavType.StringType },
      navArgument(ArgFolder) { type = NavType.StringType },
      navArgument(ArgIndex) { type = NavType.IntType },
    ), initial = { it.arguments?.getInt(ArgIndex) ?: 0 }, thumbnail = { entry, index ->
      val folder = folderOf(entry)
      folder?.files?.getOrNull(index)?.let { FluidViewerThumbnail(thumbnailKey(folder, it), namespace) }
    }) { entry ->
      val folder = remember(entry) { folderOf(entry) }
      if (folder != null) {
        FileViewerPage(folder, currentStrings, onBack = { nav.popBackStack() },
          openWith = currentOpenWith, media = currentMedia,
          share = currentShare?.let { callback -> { file: FluidViewerFile -> callback(folder.files.filter { it.uri == file.uri }) } },
          onShown = { item ->
            val origin = if (folder.source.id == FluidFileRecents.SourceId) currentRecents?.sourceOf(item) ?: folder.source.id
              else folder.source.id
            currentRecents?.record(origin, item)
          },
          onUnreadable = { uri -> currentRecents?.forget(uri) },
          viewerOptions = { item -> originOf(folder, item)?.viewerOptions(item) })
      }
    }
  }
}

/**
 * F8.89 (E-60): le tessere sotto chiedono le miniature a [source] (null: come sopra). R38 · E-136 (revisione B3): e le fanno
 * con le opzioni del visore di ogni file ([options], `FluidFileSource.viewerOptions`): le famiglie ammesse e la scelta dai
 * soli byte di una cartella sicura valgono anche per la sua griglia.
 */
@Composable
private fun WithThumbnails(source: FluidThumbnailSource?, options: (FluidFileItem) -> FluidViewerOptions?, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalFluidThumbnailSource provides source, LocalItemViewerOptions provides options, content = content)
}

/** R38 · E-136 · Le opzioni del visore di un elemento, per la sua tessera ([WithThumbnails]). */
private val LocalItemViewerOptions = androidx.compose.runtime.staticCompositionLocalOf<(FluidFileItem) -> FluidViewerOptions?> { { null } }

/** Il segmentato «Recenti | Sfoglia» della prima pagina (F8.18b), sotto il titolo grande. */
@Composable
private fun RootTabs(tab: String, onTab: (String) -> Unit, strings: FluidFileBrowserStrings) {
  FluidSegmentedControl(
    options = listOf(TabRecents, TabBrowse),
    selected = tab,
    onSelect = onTab,
    modifier = Modifier.fillMaxWidth().testTag(FluidFileBrowserTags.Tabs),
    label = { if (it == TabRecents) strings.recents else strings.browse },
  )
}

@Composable
private fun BrowsePage(
  sources: List<FluidFileSource>,
  locations: FluidFileLocations?,
  strings: FluidFileBrowserStrings,
  onBack: (() -> Unit)?,
  hint: Uri?,
  header: (LazyListScope.() -> Unit)?,
  onOpen: (FluidFileSource) -> Unit,
) {
  val scope = rememberCoroutineScope()
  val add = if (locations != null) rememberFluidAddLocation(locations, hint, onAdded = onOpen) else null
  val granted = locations?.sources.orEmpty()
  FluidScreen(title = strings.browse, onBack = onBack, modifier = Modifier.testTag(FluidFileBrowserTags.Browse)) {
    header?.invoke(this)
    item(key = "posizioni") {
      Column {
        FluidSectionHeader(strings.locations)
        FluidListGroup {
          var first = true
          for (source in sources + granted) {
            if (!first) FluidListDivider()
            first = false
            val removable = locations?.owns(source) == true
            FluidListRow(source.title, source.subtitle ?: "", modifier = Modifier.testTag(FluidFileBrowserTags.location(source.id)),
              // Come Sfoglia di File: l'icona nel colore dell'accento, senza tessera.
              leading = { FluidIcon(source.icon ?: FluidIcons.Folder, null, tint = MaterialTheme.colorScheme.primary) },
              leadingTile = false, onClick = { onOpen(source) },
              contextActions = if (removable) ({
                listOf(FluidContextAction(strings.removeLocation, destructive = true) {
                  scope.launch { locations?.remove(source) }
                })
              }) else null)
          }
          if (add != null) {
            if (!first) FluidListDivider()
            FluidListRow(strings.addLocation, strings.addLocationDetail, modifier = Modifier.testTag(FluidFileBrowserTags.AddLocation),
              leading = { FluidIcon(FluidIcons.Add, null, tint = MaterialTheme.colorScheme.primary) }, leadingTile = false,
              disclosure = false, onClick = add)
          }
        }
        if (add != null) FluidSectionFootnote(strings.locationsFootnote)
      }
    }
  }
}

@Composable
private fun FolderPage(
  folder: FluidFileFolderState,
  state: FluidFileBrowserState,
  namespace: dev.antigravity.fluidengine.ui.fluid.FluidGlassNamespace,
  strings: FluidFileBrowserStrings,
  onBack: (() -> Unit)?,
  onOpen: (FluidFileItem) -> Unit,
  onPick: ((List<FluidFileItem>) -> Unit)?,
  selectionActions: (FluidToolbarScope.(List<FluidFileItem>) -> Unit)?,
  share: (List<FluidFileItem>) -> Unit,
  canShare: (List<FluidFileItem>) -> Boolean,
  /** F8.18b: le schede «Recenti | Sfoglia», quando la cartella è la scheda Recenti della prima pagina. */
  header: (LazyListScope.() -> Unit)? = null,
  modifier: Modifier = Modifier.testTag(FluidFileBrowserTags.Folder),
  pickFolder: Boolean = false,
) {
  LaunchedEffect(folder) { folder.start() }
  LaunchedEffect(folder) { folder.source.changes(folder.folder).collect { folder.refresh() } }
  val selection = rememberFluidSelectionState<String>()
  var selecting by rememberSaveable { mutableStateOf(false) }
  val items = folder.items
  val chosen = { items.filter { selection.isSelected(it.id) && fluidSelectableInMode(it, pickFolder) } }
  val locale = fluidFormatLocale()
  val grid = state.layout == FluidFileLayout.Grid
  val recents = folder.source.id == FluidFileRecents.SourceId
  val showPickFolder = pickFolder && onPick != null && !selecting && !recents
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val columns = FluidFileBrowserDefaults.gridColumns(maxWidth - 32.dp)
    val cellPx = with(LocalDensity.current) { ((maxWidth - 32.dp) / columns).roundToPx() }
    FluidScreen(
      title = folder.name,
      onBack = onBack,
      listState = folder.listState,
      // In elenco le righe stanno in un gruppo solo (i pezzi del gruppo si toccano); in griglia lo spazio fra le file.
      itemSpacing = if (grid) GridSpacing else 0.dp,
      extraBottomPadding = if (showPickFolder) 80.dp else 0.dp,
      modifier = modifier,
      toolbar = {
        if (selecting) {
          selection(selection, count = items.count { selection.isSelected(it.id) }, onSelectAll = {
            items.filter { fluidSelectableInMode(it, pickFolder) }.forEach { selection.select(it.id) }
          }, onDone = { selecting = false }) {
            val picked = chosen()
            if (onPick != null) button("fluid-files.open", FluidIcons.Check, strings.open, { onPick(picked) },
              placement = FluidToolbarPlacement.BottomBar, enabled = picked.isNotEmpty())
            if (!pickFolder && canShare(picked)) button("fluid-files.share", FluidIcons.Share, strings.share, { share(picked) },
              placement = FluidToolbarPlacement.BottomBar, enabled = picked.isNotEmpty())
            selectionActions?.invoke(this, picked)
          }
        } else {
          action("fluid-files.more", FluidIcons.MoreHoriz, strings.more) {
            folderMenu(state, folder, strings, onSelect = { selecting = true }, pickFolder = pickFolder)
          }
          search(
            FluidSearchSpec.search(
              query = folder.query,
              onQueryChange = folder::search,
              prompt = strings.searchIn(folder.name),
              // R38 · E-118: in modalità `pickFolder` il tasto «Scegli questa cartella» occupa il fondo dello schermo,
              // quindi la ricerca sta nella barra in alto senza sovrapporsi al tasto né rubarne i tocchi.
              placement = if (showPickFolder) FluidSearchPlacement.TopBar else FluidSearchPlacement.Automatic,
            ),
          )
        }
      },
      overlay = { backdrop ->
        if (items.size >= FastScrollFrom) FluidFastScroller(folder.listState, label = { index ->
          scrubLabel(folder.listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key, items, columns,
            grid, folder.sort, locale)
        }, backdrop = backdrop, contentDescription = strings.scrubber)
        if (showPickFolder) {
          FluidGlassButton(
            text = strings.pickThisFolder,
            onClick = {
              val cached = state.folderItem(folder.source.id, folder.folder)
              onPick.invoke(listOf(fluidCurrentFolderItem(folder, cached)))
            },
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .padding(horizontal = 16.dp, vertical = 16.dp)
              .testTag(FluidFileBrowserTags.PickFolder),
            backdrop = backdrop,
            enabled = folder.failure == null,
            style = FluidGlassButtonStyle.Prominent,
          )
        }
      },
    ) {
      header?.invoke(this)
      when {
        items.isEmpty() && folder.failure != null -> item(key = "errore") {
          FluidEmptyState(strings.failedTitle, strings.failedDetail, strings.retry, folder::retry)
        }
        items.isEmpty() && !folder.complete -> item(key = "attesa") {
          if (grid) GridSkeleton(columns) else FluidSkeletonList(rows = 8, leading = FluidSkeletonLeading.Tile, label = strings.loading)
        }
        items.isEmpty() -> item(key = "vuota") {
          when {
            folder.query.isNotBlank() -> FluidEmptyState(strings.noResults(folder.query), strings.noResultsDetail)
            recents -> FluidEmptyState(strings.noRecentsTitle, strings.noRecentsDetail)
            else -> FluidEmptyState(strings.emptyTitle, strings.emptyDetail)
          }
        }
        grid -> {
          val rows = (items.size + columns - 1) / columns
          items(rows, key = { row -> "r:$row:$columns" }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GridSpacing)) {
              for (column in 0 until columns) {
                val item = items.getOrNull(row * columns + column)
                if (item == null) {
                  Spacer(Modifier.weight(1f))
                } else {
                  val selectable = fluidSelectableInMode(item, pickFolder)
                  val tileModifier = Modifier.weight(1f)
                    .then(
                      if (pickFolder && !item.isFolder) {
                        Modifier.graphicsLayer { alpha = 0.48f }.semantics { disabled() }
                      } else {
                        Modifier
                      },
                    )
                  FluidFileTile(item, modifier = tileModifier, selecting = selecting,
                    selected = selection.isSelected(item.id),
                    thumbnail = FluidViewerThumbnail(thumbnailKey(folder, item), namespace), thumbnailSizePx = cellPx,
                    strings = strings, selectable = selectable) {
                    if (selecting) { if (selectable) selection.toggle(item.id) } else onOpen(item)
                  }
                }
              }
            }
          }
        }
        else -> {
          items(items.size, key = { "i:" + items[it].id }) { index ->
            val item = items[index]
            val selectable = fluidSelectableInMode(item, pickFolder)
            val rowModifier = if (pickFolder && !item.isFolder) {
              Modifier.graphicsLayer { alpha = 0.48f }.semantics { disabled() }
            } else {
              Modifier
            }
            val segment = when {
              items.size == 1 -> FluidGroupSegment.Whole
              index == 0 -> FluidGroupSegment.First
              index == items.size - 1 -> FluidGroupSegment.Last
              else -> FluidGroupSegment.Middle
            }
            FluidListGroup(segment = segment) {
              if (index > 0) FluidListDivider()
              FluidFileRow(item, modifier = rowModifier, selecting = selecting, selected = selection.isSelected(item.id),
                thumbnail = FluidViewerThumbnail(thumbnailKey(folder, item), namespace), thumbnailSizePx = cellPx / 2,
                strings = strings, selectable = selectable) {
                if (selecting) { if (selectable) selection.toggle(item.id) } else onOpen(item)
              }
            }
          }
        }
      }
      if (items.isNotEmpty() && !folder.complete) item(key = "altre") { FluidFileLoadMoreRow(folder, strings) }
      // F8.43 (E-24): l'elenco incompleto lo dice in fondo, con una riga discreta.
      folder.unread?.let { unread -> item(key = "non-letti") { FluidFileUnreadNote(unread, strings) } }
    }
  }
}

private fun folderMenu(state: FluidFileBrowserState, folder: FluidFileFolderState, strings: FluidFileBrowserStrings,
  onSelect: () -> Unit, pickFolder: Boolean = false) = buildList {
  // I Recenti hanno il loro ordine; le cartelle quello di tutte, come in File.
  val own = folder.source.id == FluidFileRecents.SourceId
  val sort = if (own) folder.sort else state.sort
  val sortBy: (FluidFileSort) -> Unit = { if (own) folder.sortBy(it) else state.sortBy(it) }
  if (!pickFolder) {
    add(FluidContextAction(strings.select, icon = FluidIcons.CheckCircle) { onSelect() })
  }
  add(FluidContextAction(strings.icons, icon = FluidIcons.GridView, startsSection = !pickFolder,
    selected = state.layout == FluidFileLayout.Grid) { state.layout = FluidFileLayout.Grid })
  add(FluidContextAction(strings.list, icon = FluidIcons.FormatListBulleted,
    selected = state.layout == FluidFileLayout.List) { state.layout = FluidFileLayout.List })
  FluidFileSortKey.all.forEachIndexed { i, key ->
    val chosen = sort.key == key
    val label = when (key) {
      FluidFileSortKey.Kind -> strings.kind
      FluidFileSortKey.Date -> strings.date
      FluidFileSortKey.Size -> strings.size
      else -> strings.name
    }
    add(FluidContextAction(label, startsSection = i == 0, selected = chosen,
      subtitle = if (chosen) sortDirection(sort, strings) else null) {
      sortBy(if (chosen) sort.reversed() else FluidFileSort.of(key))
    })
  }
}

private fun sortDirection(sort: FluidFileSort, strings: FluidFileBrowserStrings): String = when (sort.key) {
  FluidFileSortKey.Date -> if (sort.descending) strings.newestFirst else strings.oldestFirst
  FluidFileSortKey.Size -> if (sort.descending) strings.largestFirst else strings.smallestFirst
  else -> if (sort.descending) strings.descendingName else strings.ascendingName
}

/** L'etichetta della bolla dello scorrimento rapido: l'iniziale, il mese, la dimensione o l'estensione. */
private fun scrubLabel(key: Any?, items: List<FluidFileItem>, columns: Int, grid: Boolean, sort: FluidFileSort,
  locale: Locale): String? {
  val text = key as? String ?: return null
  val item = when {
    text.startsWith("r:") -> text.removePrefix("r:").substringBefore(':').toIntOrNull()?.let { items.getOrNull(it * columns) }
    text.startsWith("i:") -> text.removePrefix("i:").let { id -> items.firstOrNull { it.id == id } }
    else -> null
  } ?: return null
  if (!grid && !text.startsWith("i:")) return null
  return when (sort.key) {
    FluidFileSortKey.Date -> item.modifiedAtMillis?.let {
      java.text.SimpleDateFormat("LLLL yyyy", locale).format(java.util.Date(it))
    }
    FluidFileSortKey.Size -> item.sizeBytes?.let { fluidFormatFileSize(it, locale) }
    FluidFileSortKey.Kind -> item.name.substringAfterLast('.', "").uppercase(locale).ifEmpty { null }
    else -> item.name.firstOrNull()?.uppercase(locale)
  }
}

@Composable
private fun GridSkeleton(columns: Int) {
  Column(verticalArrangement = Arrangement.spacedBy(GridSpacing)) {
    repeat(3) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GridSpacing)) {
        repeat(columns) { FluidSkeletonTile(Modifier.weight(1f)) }
      }
    }
  }
}

/** Il nome per TalkBack di un elemento: nome, tipo, data e dimensione (o quanti elementi ha una cartella). */
private fun describe(item: FluidFileItem, strings: FluidFileBrowserStrings, locale: Locale, facts: String? = null): String =
  listOfNotNull(
    item.name,
    if (item.isFolder) strings.folder else strings.kindName(item.kind),
  ).plus(
    // F8.62 (E-49): con un sottotitolo dell'app TalkBack dice quello, come lo si legge sotto il nome.
    if (facts != null) listOfNotNull(facts.takeIf { it.isNotBlank() }) else listOfNotNull(
      item.modifiedAtMillis?.let { FluidFormat.date(Instant.ofEpochMilli(it), locale = locale) },
      if (item.isFolder) item.childCount?.let(strings.items) else item.sizeBytes?.let { fluidFormatFileSize(it, locale) },
    ),
  ).joinToString(", ")

/** La chiave del viaggio d'oro di un file: sorgente, cartella, file. */
private fun thumbnailKey(folder: FluidFileFolderState, item: FluidFileItem): String =
  "fluid-files:${folder.source.id}/${folder.folder.orEmpty()}/${item.id}"

/**
 * La miniatura di un elemento: il contenuto vero del file, o la cartella. Riempie la sua scatola. Finché la miniatura di
 * un file non c'è, e quando non ci sarà (un file senza indirizzo, una lettura che non va), l'icona del tipo (F8.56, E-38:
 * prima restava un quadrato vuoto), della misura che le dà [icon] (di serie quella delle icone, 24 dp).
 */
@Composable
private fun ItemThumbnail(item: FluidFileItem, sizePx: Int, modifier: Modifier, icon: Modifier = Modifier) {
  if (item.isFolder) {
    Box(modifier, contentAlignment = Alignment.Center) { FluidFileFolderGlyph(Modifier.fillMaxSize(0.82f)) }
  } else {
    val thumbnail = rememberFluidFileThumbnail(item.viewerFile(), sizePx,
      options = LocalItemViewerOptions.current(item) ?: FluidViewerOptions())
    Box(modifier, contentAlignment = Alignment.Center) {
      if (thumbnail != null) {
        FluidFileThumbnailImage(thumbnail, Modifier.fillMaxSize())
      } else {
        // Muta per TalkBack: il tipo lo dice già la tessera o la riga intorno.
        FluidIcon(fluidFileGlyph(item.kind, item.name, item.mimeType), null, icon.testTag(FluidFileBrowserTags.typeIcon(item.id)),
          tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

/**
 * I numeri dello sfoglia-file (F8.43, E-23), per un'app che compone le sue pagine con [FluidFileTile] e [FluidFileRow]
 * e vuole la stessa griglia.
 */
object FluidFileBrowserDefaults {
  /**
   * La tessera della griglia: almeno 112 dp, come le icone di File sull'iPhone (tre colonne a 390 pt di larghezza, viste
   * nelle schermate di iOS 26; a occhio, 25 novembre 2026). Sul tablet le colonne crescono fino a otto.
   */
  val GridCellWidth: Dp = 112.dp

  /** Lo spazio fra le tessere, di lato e fra le file. */
  val GridSpacing: Dp = 12.dp

  /** La miniatura di una riga dell'elenco: 44 dp, il bersaglio di Apple. A occhio, 25 novembre 2026. */
  val RowThumbnail: Dp = 44.dp

  /** Le colonne della griglia: almeno tre. */
  const val MinColumns: Int = 3

  /** Le colonne della griglia: al più otto. */
  const val MaxColumns: Int = 8

  /**
   * Quante colonne di tessere stanno in [contentWidth], la larghezza della colonna della pagina **senza** i margini (in
   * una `FluidScreen` di serie, la larghezza meno 32 dp).
   */
  fun gridColumns(contentWidth: Dp): Int = (contentWidth / GridCellWidth).toInt().coerceIn(MinColumns, MaxColumns)
}

/**
 * **La cartella disegnata** dello sfoglia-file (F8.43, E-23: prima privata): la cartella piena come quelle di File di
 * iOS, il dorso con la linguetta e il davanti, nel colore dell'accento, il dorso più chiaro. Disegnata perché il set di
 * icone dell'engine ha solo la cartella al tratto. Le proporzioni sono a occhio dalle schermate di iOS 26 (25 novembre
 * 2026): larga 1, alta 0,78, linguetta al 40 %. Riempie la sua scatola in larghezza e sta al centro in altezza; non dice
 * niente a TalkBack (lo dice la tessera o la riga intorno).
 */
@Composable
fun FluidFileFolderGlyph(modifier: Modifier = Modifier) {
  val front = MaterialTheme.colorScheme.primary
  val back = androidx.compose.ui.graphics.lerp(front, MaterialTheme.colorScheme.surface, 0.35f)
  androidx.compose.foundation.Canvas(modifier) {
    val w = size.width
    val h = minOf(size.height, w * 0.78f)
    val top = (size.height - h) / 2f
    val radius = androidx.compose.ui.geometry.CornerRadius(w * 0.07f)
    drawRoundRect(back, androidx.compose.ui.geometry.Offset(0f, top), androidx.compose.ui.geometry.Size(w * 0.42f, h * 0.3f), radius)
    drawRoundRect(back, androidx.compose.ui.geometry.Offset(0f, top + h * 0.1f), androidx.compose.ui.geometry.Size(w, h * 0.9f), radius)
    drawRoundRect(front, androidx.compose.ui.geometry.Offset(0f, top + h * 0.22f), androidx.compose.ui.geometry.Size(w, h * 0.78f), radius)
  }
}

/**
 * **La tessera di un file o di una cartella** nella griglia «Icone» dello sfoglia-file (F8.43, E-23: prima privata): la
 * miniatura vera del file (o [FluidFileFolderGlyph]), il nome su due righe col taglio in mezzo, la data e la dimensione
 * (per una cartella quanti elementi ha). Dove la miniatura non c'è (ancora, o mai: un file senza indirizzo, una lettura
 * che non va) c'è l'icona del tipo (F8.56, E-38; [FluidFileBrowserTags.typeIcon]). TalkBack legge nome, tipo, data e
 * dimensione in una frase sola; in selezione la tessera porta il segno e dice se è scelta. Il tag delle prove è
 * [FluidFileBrowserTags.item].
 *
 * Larga quanto le dà chi la mette (di solito `Modifier.weight(1f)` in una fila di [FluidFileBrowserDefaults.gridColumns]
 * colonne, con [FluidFileBrowserDefaults.GridSpacing] fra l'una e l'altra), alta quanto serve.
 *
 * ```
 * FluidFileTile(item, Modifier.fillMaxWidth(), selecting = scegliendo, selected = item.id in scelti,
 *   selectable = true,                       // anche le cartelle
 *   onLongClick = { scegli(item) },
 *   menuButton = { TastoMenu("Azioni per ${item.name}") { menu.open() } }) { apri(item) }
 * ```
 *
 * @param selected la tessera è scelta: se in selezione ([selecting]) e l'elemento si può scegliere ([selectable]) porta il
 *   segno pieno, dice «selezionato» a TalkBack e ha **il velo dell'accento** di una `FluidListRow` scelta
 *   ([FluidSelectionWashAlpha]) dietro tutta la tessera (F8.80, E-53). Fuori dalla selezione non conta.
 * @param thumbnail la chiave del viaggio d'oro verso il visore (`FluidViewerThumbnail`); null: niente viaggio.
 * @param thumbnailSizePx il lato in pixel a cui caricare la miniatura (la larghezza della colonna); 0, di serie: quello
 *   di [FluidFileBrowserDefaults.GridCellWidth].
 * @param onLongClick la pressione lunga (il menu dell'app); null: nessuna.
 * @param selectable se in selezione ([selecting]) l'elemento si può scegliere: porta il segno e dice «selezionato»
 *   secondo [selected]. Di serie i file sì e le cartelle no, come lo sfoglia-file; vero anche per una cartella, per
 *   un'app che sceglie pure le cartelle (F8.56, E-38). Il tocco resta [onClick]: lo decide l'app cosa fa in selezione.
 * @param menuButton **il posto del tasto del menu dell'elemento** (F8.56, E-38), nell'angolo in alto a destra della
 *   miniatura: un quadrato di 48 dp che il contenuto riempie (il tasto è grande almeno quanto il bersaglio di un dito;
 *   la grafica, più piccola, va centrata dentro). Il suo tocco è suo, non apre l'elemento e non fa la pressione lunga.
 *   Il tasto dà il proprio nome per TalkBack (`contentDescription`), che lo trova come un elemento a parte. In selezione
 *   non c'è. null, di serie: niente.
 */
@Composable
fun FluidFileTile(
  item: FluidFileItem,
  modifier: Modifier = Modifier,
  selecting: Boolean = false,
  selected: Boolean = false,
  thumbnail: FluidViewerThumbnail? = null,
  thumbnailSizePx: Int = 0,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  onLongClick: (() -> Unit)? = null,
  selectable: Boolean = !item.isFolder,
  menuButton: (@Composable () -> Unit)? = null,
  onClick: () -> Unit,
) {
  val locale = fluidFormatLocale()
  val sizePx = if (thumbnailSizePx > 0) thumbnailSizePx
    else with(LocalDensity.current) { FluidFileBrowserDefaults.GridCellWidth.roundToPx() }
  val shape = ContinuousCornerShape(FluidRadius.Small)
  val description = describe(item, strings, locale)
  // F8.80 (E-53): il velo dell'accento di una riga scelta (`FluidListRow`), dietro tutta la tessera; stesso colore, stessa
  // dissolvenza. Solo se in selezione e l'elemento si può scegliere, come il segno e il «selezionato».
  val wash by animateColorAsState(
    targetValue = if (selecting && selectable && selected) {
      MaterialTheme.colorScheme.primary.copy(alpha = FluidSelectionWashAlpha)
    } else {
      Color.Transparent
    },
    animationSpec = FluidMotion.crossFade(),
    label = "fluidFileTileSelection",
  )
  val menu = menuButton.takeUnless { selecting }
  Box(
    modifier.testTag(FluidFileBrowserTags.item(item.id))
      .fluidPressable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
      .drawBehind {
        if (wash.alpha > 0f) {
          // Sporge di 4 dp dai lati e sopra e sotto: il nome sta largo quanto la tessera e senza un po' d'aria toccherebbe
          // il bordo del velo. Fra due tessere ci sono 12 dp (`GridSpacing`), quindi i veli non si toccano.
          val out = TileWashOutset.toPx()
          drawRoundRect(
            color = wash,
            topLeft = Offset(-out, -out),
            size = Size(size.width + 2 * out, size.height + 2 * out),
            cornerRadius = CornerRadius((FluidRadius.Small + TileWashOutset).toPx()),
          )
        }
      }
      .semantics(mergeDescendants = true) {
        contentDescription = description
        if (selecting && selectable) this.selected = selected
      },
    contentAlignment = Alignment.TopEnd,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Box(
        Modifier.fillMaxWidth().then(if (menu != null) Modifier.heightIn(min = MenuButtonTarget) else Modifier).aspectRatio(1f),
        contentAlignment = Alignment.Center,
      ) {
        val thumb = if (item.isFolder) Modifier.fillMaxSize()
          else Modifier.fillMaxSize(0.92f)
            .then(if (thumbnail != null) Modifier.fluidViewerThumbnail(thumbnail, shape) else Modifier)
            .shadow(1.dp, shape).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        // L'icona del tipo cresce con la tessera (le densità del pizzico), come le icone dei file di File di iOS.
        ItemThumbnail(item, sizePx, thumb, icon = Modifier.fillMaxSize(TileTypeIconFraction))
        if (selecting && selectable) FluidSelectionMark(selected, Modifier.align(Alignment.BottomEnd).padding(4.dp),
          contentDescription = null)
      }
      Spacer(Modifier.height(6.dp))
      Text(item.name, Modifier.clearAndSetSemantics {}, maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface)
      val date = item.modifiedAtMillis?.let { FluidFormat.date(Instant.ofEpochMilli(it), locale = locale) }
      val size = if (item.isFolder) item.childCount?.let(strings.items) else item.sizeBytes?.let { fluidFormatFileSize(it, locale) }
      for (line in listOfNotNull(date, size)) {
        Text(line, Modifier.clearAndSetSemantics {}, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
          style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Spacer(Modifier.height(10.dp))
    }
    // Il tasto ha un proprio nodo e la didascalia comincia sotto tutto il suo bersaglio.
    if (menu != null) {
      Box(
        Modifier.size(MenuButtonTarget).clipToBounds().testTag(FluidFileBrowserTags.itemMenu(item.id)),
        propagateMinConstraints = true,
      ) { menu() }
    }
  }
}

/**
 * **La riga di un file o di una cartella** nella vista «Elenco» dello sfoglia-file (F8.43, E-23: prima privata): una
 * `FluidListRow` con la miniatura da 44 dp (o [FluidFileFolderGlyph]), il nome su due righe, «data · dimensione» sotto
 * (o il sottotitolo dell'app, F8.62), la freccia per una cartella; dove la miniatura non c'è, l'icona del tipo (F8.56); a
 * fine riga, se c'è, il posto del tasto del menu (F8.62). Va dentro un `FluidListGroup`, come
 * ogni riga. TalkBack e il tag delle prove come [FluidFileTile].
 *
 * ```
 * FluidFileRow(item, selecting = scegliendo, selected = item.id in scelti,
 *   selectable = true,                       // anche le cartelle
 *   onLongClick = { scegli(item) },
 *   customActions = listOf(CustomAccessibilityAction("Seleziona") { scegli(item); true })) { apri(item) }
 * ```
 *
 * @param selected la riga è scelta: se in selezione ([selecting]) e l'elemento si può scegliere ([selectable]) porta il
 *   segno pieno, dice «selezionato» a TalkBack e ha **il velo dell'accento di `FluidListRow(selected = true)`** (F8.80,
 *   E-53: prima il velo lo rifaceva l'app). Fuori dalla selezione, o per una cartella che non si sceglie, non conta.
 * @param thumbnailSizePx il lato in pixel a cui caricare la miniatura; 0, di serie: il doppio di
 *   [FluidFileBrowserDefaults.RowThumbnail], per lo schermo fitto.
 * @param contextActions il menu della pressione lunga (quello di `FluidListRow`); null: nessuno.
 * @param onLongClick la pressione lunga (F8.56, E-37), come in `FluidListRow`: con [contextActions] la pressione lunga
 *   apre il menu, e [onLongClick] vale se il menu non si apre. null, di serie: nessuna. TalkBack ha la sua azione
 *   («tocca due volte e tieni premuto»); per darle un nome si aggiunge in [customActions].
 * @param selectable se in selezione ([selecting]) l'elemento si può scegliere: porta il segno e dice «selezionato»
 *   secondo [selected]; se no, al posto del segno resta lo spazio. Di serie i file sì e le cartelle no, come lo
 *   sfoglia-file; vero anche per una cartella (F8.56, E-37).
 * @param customActions le azioni di TalkBack **sulla riga** (F8.56, E-37), ognuna col suo nome («Seleziona», «Altre
 *   azioni»): quelle di `FluidListRow`.
 * @param subtitle **il sottotitolo dell'app** (F8.62, E-49 di Pampa Archive), al posto di «data · dimensione»: per
 *   «Recenti», «Download › Lavoro · 1 dic 2026». TalkBack dice nome, tipo e questo sottotitolo. null, di serie: «data ·
 *   dimensione», come prima.
 * @param disclosure **la freccia** a fine riga (F8.62, E-48 di Pampa Archive). Di serie c'è sulle cartelle, anche
 *   quando accanto c'è [menuButton]: «›» dice che la riga si apre, «⌄» che ha un menu. `false` la toglie (la riga
 *   dell'archivio prima di F8.62). In selezione non c'è mai.
 * @param menuButton **il posto del tasto del menu dell'elemento** a fine riga (F8.62, E-48), dopo la freccia: un
 *   quadrato di 48 dp che il contenuto riempie, come in [FluidFileTile]; la grafica, più piccola, va centrata dentro. Il
 *   suo tocco è suo: non apre l'elemento e non fa la pressione lunga. Per TalkBack, o il tasto dà il suo nome, o lo si
 *   toglie (`clearAndSetSemantics {}`) e il menu va fra le [customActions] della riga. In selezione non c'è (la riga
 *   prende tutta la larghezza). null, di serie: niente, e la riga è com'era.
 */
@Composable
fun FluidFileRow(
  item: FluidFileItem,
  modifier: Modifier = Modifier,
  selecting: Boolean = false,
  selected: Boolean = false,
  thumbnail: FluidViewerThumbnail? = null,
  thumbnailSizePx: Int = 0,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  contextActions: (() -> List<FluidContextAction>)? = null,
  onLongClick: (() -> Unit)? = null,
  selectable: Boolean = !item.isFolder,
  customActions: List<CustomAccessibilityAction> = emptyList(),
  subtitle: String? = null,
  disclosure: Boolean = item.isFolder,
  menuButton: (@Composable () -> Unit)? = null,
  onClick: () -> Unit,
) {
  if (menuButton == null) {
    FileRowContent(item, modifier, selecting, selected, thumbnail, thumbnailSizePx, strings, contextActions, onLongClick,
      selectable, customActions, subtitle, disclosure, onClick)
    return
  }
  // F8.62 (E-48): il tasto sta accanto alla riga, non dentro: il suo tocco non è quello della riga, e la riga resta un
  // nodo solo per TalkBack. La struttura non cambia entrando in selezione: sparisce solo il tasto.
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f)) {
      FileRowContent(item, modifier, selecting, selected, thumbnail, thumbnailSizePx, strings, contextActions, onLongClick,
        selectable, customActions, subtitle, disclosure, onClick)
    }
    if (!selecting) {
      Box(Modifier.testTag(FluidFileBrowserTags.itemMenu(item.id)).size(MenuButtonTarget), propagateMinConstraints = true) {
        menuButton()
      }
    }
  }
}

@Composable
private fun FileRowContent(
  item: FluidFileItem,
  modifier: Modifier,
  selecting: Boolean,
  selected: Boolean,
  thumbnail: FluidViewerThumbnail?,
  thumbnailSizePx: Int,
  strings: FluidFileBrowserStrings,
  contextActions: (() -> List<FluidContextAction>)?,
  onLongClick: (() -> Unit)?,
  selectable: Boolean,
  customActions: List<CustomAccessibilityAction>,
  subtitle: String?,
  disclosure: Boolean,
  onClick: () -> Unit,
) {
  val locale = fluidFormatLocale()
  val sizePx = if (thumbnailSizePx > 0) thumbnailSizePx
    else with(LocalDensity.current) { (FluidFileBrowserDefaults.RowThumbnail * 2).roundToPx() }
  val shape = ContinuousCornerShape(FluidRadius.Small)
  val facts = subtitle ?: run {
    val date = item.modifiedAtMillis?.let { FluidFormat.date(Instant.ofEpochMilli(it), locale = locale) }
    val size = if (item.isFolder) item.childCount?.let(strings.items) else item.sizeBytes?.let { fluidFormatFileSize(it, locale) }
    listOfNotNull(date, size).joinToString(" · ")
  }
  val description = describe(item, strings, locale, subtitle)
  FluidListRow(
    title = item.name,
    subtitle = facts,
    modifier = modifier.testTag(FluidFileBrowserTags.item(item.id)).semantics {
      contentDescription = description
      if (selecting && selectable) this.selected = selected
    },
    // F8.80 (E-53): il velo dell'accento e il «selezionato» di una FluidListRow scelta, di serie. Solo una riga che si può
    // scegliere ed è in selezione è «scelta»: fuori dalla selezione, o per una cartella che non si sceglie, niente velo.
    selected = selecting && selectable && selected,
    titleMaxLines = 2,
    leadingTile = false,
    leading = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (selecting) {
          if (selectable) FluidSelectionMark(selected, contentDescription = null) else Spacer(Modifier.size(24.dp))
          Spacer(Modifier.size(12.dp))
        }
        val thumb = if (item.isFolder) Modifier.size(RowThumbnail)
          else Modifier.size(RowThumbnail)
            .then(if (thumbnail != null) Modifier.fluidViewerThumbnail(thumbnail, shape) else Modifier)
            .clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ItemThumbnail(item, sizePx, thumb)
      }
    },
    disclosure = disclosure && !selecting,
    contextActions = contextActions,
    onClick = onClick,
    onLongClick = onLongClick,
    customActions = customActions,
  )
}

/**
 * **La riga «Caricamento» in fondo a una cartella a pagine** (F8.43, E-21): finché è in composizione (la lista pigra la
 * prepara poco prima che arrivi in vista) chiede la pagina dopo **a ogni pagina che arriva**
 * ([FluidFileFolderState.pagesRead]), anche a una fatta solo di elementi già visti; dopo un errore diventa «Riprova». Va
 * in fondo alla lista, come item, finché la cartella non è completa:
 * `if (items.isNotEmpty() && !folder.complete) item { FluidFileLoadMoreRow(folder) }`.
 */
@Composable
fun FluidFileLoadMoreRow(
  folder: FluidFileFolderState,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  modifier: Modifier = Modifier,
) {
  // E-21: legato alle pagine arrivate e non agli elementi. Una pagina di soli elementi già visti (un inventario riletto
  // da capo) non cambia il conto degli elementi: legato a quello, l'effetto non ripartiva e la cartella restava a metà.
  LaunchedEffect(folder, folder.pagesRead, folder.failure) { if (folder.failure == null) folder.loadMore() }
  if (folder.failure != null) {
    FluidEmptyState(strings.failedTitle, strings.failedDetail, strings.retry, folder::retry)
  } else {
    Text(strings.loading, modifier.fillMaxWidth().padding(vertical = 16.dp), textAlign = TextAlign.Center,
      style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/**
 * **La riga discreta di un elenco incompleto** (F8.43, E-24): «3 elementi non letti · Accesso negato», piccola e
 * centrata, nell'inchiostro secondario, in fondo alla cartella. Lo sfoglia-file la mette da sé quando la sorgente lo dice
 * ([FluidFilePage.unread]); un'app che compone le sue pagine la mette dove vuole.
 */
@Composable
fun FluidFileUnreadNote(
  unread: FluidFileUnread,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(fluidLanguage()),
  modifier: Modifier = Modifier,
) {
  val text = listOfNotNull(strings.unread(unread.count), unread.reason?.takeIf { it.isNotBlank() }).joinToString(" · ")
  Text(text, modifier.fillMaxWidth().testTag(FluidFileBrowserTags.Unread).padding(vertical = 12.dp),
    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FileViewerPage(
  folder: FluidFileFolderState,
  strings: FluidFileBrowserStrings,
  onBack: () -> Unit,
  openWith: ((FluidViewerFile) -> Unit)?,
  media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)?,
  share: ((FluidViewerFile) -> Unit)?,
  onShown: (FluidFileItem) -> Unit,
  onUnreadable: (Uri) -> Unit,
  viewerOptions: (FluidFileItem) -> FluidViewerOptions?,
) {
  LaunchedEffect(folder) { folder.start() }
  val items = folder.files
  val files = remember(items) { items.mapNotNull { it.viewerFile() } }
  // F8.89 (E-61): le opzioni del visore per ogni file, dalla sua sorgente (FluidFileSource.viewerOptions).
  val byUri = remember(items) { items.filter { it.uri != null }.associateBy { it.uri } }
  val opened = rememberFluidViewerFiles(files, openWith = openWith, share = share, media = media,
    optionsFor = { file -> byUri[file.uri]?.let(viewerOptions) })
  val resume = rememberFluidViewerResume(opened)
  val locale = fluidFormatLocale()
  // Un file che il visore non riesce più a leggere esce dai recenti (la ripresa toglie da sé la sua posizione).
  val currentUnreadable by rememberUpdatedState(onUnreadable)
  LaunchedEffect(opened) {
    snapshotFlow {
      (0 until opened.count).mapNotNull { index ->
        opened.document(index)?.takeIf { it.failure?.failure == FluidViewerFailure.Unreadable }?.file?.uri
      }
    }.collect { gone -> gone.forEach { currentUnreadable(it) } }
  }
  FluidViewerResumeProvider(resume = resume) {
    FluidViewerInfoProvider(info = { index ->
      items.getOrNull(index)?.let { item -> fileInfo(item, opened.document(index), folder, strings, locale) }
    }) {
      FluidFileViewer(
        count = opened.count,
        content = opened::content,
        onBack = onBack,
        onPageChange = { index -> items.getOrNull(index)?.let(onShown) },
        fileActions = { index -> opened.fileActions(index) },
      )
    }
  }
}

/**
 * **Le informazioni di un file o di una cartella** per il pannello «Informazioni» (F8.43, E-26): quelle che lo
 * sfoglia-file dà al visore, ora pubbliche, per aprire lo stesso pannello **fuori dal visore** (da Sfoglia, dai Recenti)
 * col foglio `FluidFileInfoSheet` di engine-ui. Tipo, dimensione (per una cartella quanti elementi ha), data di modifica
 * e posizione; con un [document] già aperto dal visore anche i dettagli letti dalla famiglia (pagine, autore, …).
 *
 * ```
 * var info by remember { mutableStateOf<FluidViewerInfo?>(null) }
 * FluidFileTile(item, onLongClick = { info = fluidFileItemInfo(item, where = "Archivio › Foto") }) { … }
 * FluidFileInfoSheet(info, onDismissRequest = { info = null })
 * ```
 *
 * @param where dove sta l'elemento, già nelle parole dell'app («Su questo telefono › Download»); null: la riga non c'è.
 * @param strings e [locale]: di serie (F8.53) le parole e la Locale della lingua del processo; da un composable si
 *   passano quelle della pagina (`FluidFileBrowserStrings.of(fluidLanguage())`, `fluidFormatLocale()`).
 */
fun fluidFileItemInfo(
  item: FluidFileItem,
  where: String?,
  strings: FluidFileBrowserStrings = FluidFileBrowserStrings.of(FluidLanguage.current),
  locale: Locale = FluidLanguage.current.formatLocale(Locale.getDefault()),
  document: FluidViewerDocument? = null,
): FluidViewerInfo {
  val kind = if (item.isFolder) strings.folder else strings.kindName(item.kind)
  val size = if (item.isFolder) item.childCount?.let(strings.items) else item.sizeBytes?.let { fluidFormatFileSize(it, locale) }
  val date = item.modifiedAtMillis?.let { FluidFormat.date(Instant.ofEpochMilli(it), locale = locale) }
  // F8.96 (E-66): la sezione del file per il pannello (describesFile), che ci aggiunge il nome e non ripete tipo e
  // dimensione in una seconda «File»; per una cartella si chiama «Cartella».
  val file = FluidViewerInfoSection(if (item.isFolder) strings.infoFolder else strings.infoFile, listOfNotNull(
    FluidViewerInfoRow(strings.infoKind, kind),
    size?.let { FluidViewerInfoRow(strings.infoSize, it, if (item.isFolder) it else item.sizeBytes.toString()) },
    date?.let { FluidViewerInfoRow(strings.infoModified, it) },
    where?.let { FluidViewerInfoRow(strings.infoWhere, it) },
  ), describesFile = true)
  val details = document?.details.orEmpty().groupBy { it.section ?: strings.infoDetails }.map { (title, rows) ->
    FluidViewerInfoSection(title, rows.map { FluidViewerInfoRow(it.label, it.value) })
  }
  return FluidViewerInfo(
    file = FluidFileInfo(item.name, item.mimeType, if (item.isFolder) null else item.sizeBytes,
      modifiedAtMillis = item.modifiedAtMillis),
    subtitle = where,
    facts = listOfNotNull(kind, size, date),
    sections = listOf(file) + details,
  )
}

/** Il pannello info di un file del visore: [fluidFileItemInfo] con la posizione della cartella. */
private fun fileInfo(
  item: FluidFileItem,
  document: FluidViewerDocument?,
  folder: FluidFileFolderState,
  strings: FluidFileBrowserStrings,
  locale: Locale,
): FluidViewerInfo {
  val where = if (folder.folder == null) folder.source.title else "${folder.source.title} › ${folder.name}"
  return fluidFileItemInfo(item, where, strings, locale, document)
}

/**
 * Condivide gli indirizzi `content://` col foglio di sistema (un file dell'app ha bisogno del `FileProvider`), con la
 * regola di `FluidOpenWith` (F8.30b): **mai questa app** fra le scelte (`FluidShareIntents.chooser`, che toglie le sue
 * attività), e se nessun'altra app riceve i file nessun foglio vuoto, ma [onNoOtherApp]. Un file solo va col suo nome e
 * il suo tipo; più file col tipo generico e [title] («3 elementi»).
 */
internal fun shareItems(
  context: Context,
  items: List<FluidFileItem>,
  title: String? = null,
  onNoOtherApp: () -> Unit = {
    FluidOpenWith.showNoOtherApp(context, FluidFileBrowserStrings.of(FluidLanguage.of(context)).noOtherAppToShare)
  },
): FluidOpenResult {
  val shared = items.mapNotNull { item -> item.uri?.takeIf { it.scheme == "content" }?.let { item to it } }
  if (shared.isEmpty()) return FluidOpenResult.Failed
  val item = if (shared.size == 1) {
    val (file, uri) = shared.first()
    FluidShareItem.file(uri, file.name, file.mimeType ?: "*/*", sizeBytes = file.sizeBytes)
  } else {
    FluidShareItem.files(shared.map { it.second },
      title ?: FluidLanguage.of(context).pick("${shared.size} file", "${shared.size} files"), "*/*")
  }
  if (FluidOpenWith.otherApps(context, FluidShareIntents.send(item)).isEmpty()) {
    onNoOtherApp()
    return FluidOpenResult.NoOtherApp
  }
  return try {
    // Il titolo del foglio di Android: il nome di un file solo, o «3 elementi».
    context.startActivity(FluidShareIntents.chooser(context, item, item.title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    FluidOpenResult.Chooser
  } catch (_: ActivityNotFoundException) {
    onNoOtherApp()
    FluidOpenResult.NoOtherApp
  } catch (_: SecurityException) {
    FluidOpenResult.Failed
  }
}

private const val BrowseRoute = "fluid-files/sfoglia"
private const val ArgSource = "source"
private const val ArgFolder = "folder"
private const val ArgName = "name"
private const val ArgIndex = "index"
private const val RootFolder = "~"
private const val FolderRoutePattern = "fluid-files/cartella/{$ArgSource}/{$ArgFolder}/{$ArgName}"
private const val ViewerRoutePattern = "fluid-files/file/{$ArgSource}/{$ArgFolder}/{$ArgIndex}"

private fun folderRoute(source: String, folder: String?, name: String) =
  "fluid-files/cartella/${Uri.encode(source)}/${Uri.encode(folder ?: RootFolder)}/${Uri.encode(name)}"

private fun viewerRoute(source: String, folder: String?, index: Int) =
  "fluid-files/file/${Uri.encode(source)}/${Uri.encode(folder ?: RootFolder)}/$index"

private val GridSpacing: Dp = FluidFileBrowserDefaults.GridSpacing
private val RowThumbnail: Dp = FluidFileBrowserDefaults.RowThumbnail
/** F8.56: il posto del tasto del menu su una tessera, il bersaglio minimo di un dito (48 dp). */
private val MenuButtonTarget: Dp = 48.dp
/** F8.56: quanto della miniatura occupa l'icona del tipo quando la miniatura non c'è: a occhio (1 dicembre 2026). */
private const val TileTypeIconFraction = 0.42f
/** F8.80 (E-53): di quanto il velo di una tessera scelta sporge dai suoi lati (ci sono 12 dp fra una tessera e l'altra). */
private val TileWashOutset: Dp = 4.dp
/** Da quanti elementi compare lo scorrimento rapido. */
private const val FastScrollFrom = 60

/** Le due schede della prima pagina (F8.18b), salvate con lei. */
private const val TabRecents = "recenti"
private const val TabBrowse = "sfoglia"
