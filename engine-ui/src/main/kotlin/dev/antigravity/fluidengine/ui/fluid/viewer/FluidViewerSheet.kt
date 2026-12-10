package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPageSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidBottomInset
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidTopChromeBand
import dev.antigravity.fluidengine.ui.fluid.share.LocalFluidQrEncoder
import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePrecomposed
import dev.antigravity.fluidengine.ui.page.LocalSharedPage
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront

/**
 * F8.27 · Come si apre un file fuori da una rotta ([FluidFileViewer] con `onDismissRequest`).
 *
 * La scelta di Alessio del 28 novembre 2026: **il foglio è il modo di serie**, come Quick Look in Mail di iOS 26 (un
 * allegato, un file in PampAI, in Mail, in ClasseViva). Le griglie (la griglia delle foto, `FluidFileBrowser`) restano
 * con lo zoom dalla miniatura, cioè con [fluidFileViewerRoute]; la sovrapposizione di prima resta per chi la chiede.
 */
enum class FluidViewerPresentation {
  /**
   * Di serie: un foglio che sale dal basso fino sotto la barra di stato, con la pagina dietro che si scurisce. In alto a
   * sinistra la X che chiude, a destra il tasto che apre il foglio di condivisione (con «Apri nell'app predefinita»); gli
   * altri comandi («i», «•••», gli strumenti) in basso. Si chiude con la X, col back o tirandolo giù, quando il contenuto
   * non vuole il dito: una foto non ingrandita, un documento in cima, nessun pannello info aperto.
   */
  Sheet,

  /** La sovrapposizione di prima (F6C): il visore a tutto schermo sopra l'app, chiuso col dito o col pizzico. */
  Overlay,
}

/** Lo spazio fra il bordo alto del foglio e il vetro dei tasti in cima (la X, condividi): a occhio, 28/11/2026. */
internal val ViewerSheetChromeTop: Dp = 14.dp

/**
 * Dentro il foglio del visore: la chiusura (la X) e [holds], che il visore scrive: vero mentre il pannello info o uno
 * strumento sono aperti, e allora il dito in giu' non chiude il foglio. I tasti premuti restano interi dentro il foglio
 * perché il foglio dichiara il suo ritaglio (`fluidPressClip` di `FluidGlassModalSheet`, F7.35): niente qui.
 */
internal class ViewerSheetScope(
  val close: () -> Unit,
  val holds: androidx.compose.runtime.MutableState<() -> Boolean>,
  /** R5 · Il nome del file della pagina, che il visore scrive: è il nome del riquadro per TalkBack (null: «File»). */
  val title: androidx.compose.runtime.MutableState<String?> = mutableStateOf(null),
)

internal val LocalViewerSheet = staticCompositionLocalOf<ViewerSheetScope?> { null }

/**
 * Il foglio del visore. Il contenuto lo disegna l'host dei modali alla radice ([FluidGlassPageSheet]), che non vede i
 * `CompositionLocal` della pagina: quelli del visore (il pannello info, la ripresa, le parole, il QR del foglio di
 * condivisione) passano da qui. Quelli della pagina che non valgono in un foglio (la pagina dell'host, la barra ancorata,
 * la chrome della shell, la tab bar) si spengono: il foglio copre tutto.
 *
 * La chiusura chiesta (la X, il back, il dito) fa uscire il foglio, e [onDismissRequest] arriva **a uscita finita**, come
 * nella sovrapposizione: un'app che toglie il visore dalla composizione quando lo riceve non taglia l'uscita a metà.
 */
@Composable
internal fun ViewerSheet(onDismissRequest: () -> Unit, paneTitle: String?, body: @Composable () -> Unit) {
  var shown by remember { mutableStateOf(true) }
  val dismissed by rememberUpdatedState(onDismissRequest)
  val info = LocalViewerInfoSource.current
  val resume = LocalViewerResumeProvider.current
  val labels = LocalFluidLabels.current
  val qr = LocalFluidQrEncoder.current
  val close = remember { { shown = false } }
  val holds = remember { mutableStateOf<() -> Boolean>({ false }) }
  val title = remember { mutableStateOf<String?>(null) }
  FluidGlassPageSheet(visible = shown, onDismissRequest = close, paneTitle = title.value ?: paneTitle,
    held = { holds.value() }) {
    val closing by rememberUpdatedState(!shown)
    // Il contenuto esce di scena quando l'host ha finito l'uscita: è lì che l'app lo sa.
    DisposableEffect(Unit) { onDispose { if (closing) dismissed() } }
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scope = remember { ViewerSheetScope(close, holds, title) }
    val front = remember { mutableStateOf(true) }
    CompositionLocalProvider(
      LocalViewerInfoSource provides info,
      LocalViewerResumeProvider provides resume,
      LocalFluidLabels provides labels,
      LocalFluidQrEncoder provides qr,
      LocalSharedPage provides null,
      // Un foglio aperto da un visore in rotta (un file dentro un archivio) non è quella rotta.
      LocalViewerRoute provides null,
      LocalFluidPageBar provides null,
      LocalFluidPagePreparing provides false,
      LocalFluidPagePrecomposed provides false,
      LocalFluidRouteFront provides front,
      LocalFluidChromeController provides null,
      LocalFluidBottomInset provides 0.dp,
      // La barra in cima comincia dal bordo del foglio, non sotto la barra di stato (che il foglio non copre).
      LocalFluidTopChromeBand provides ViewerSheetChromeTop - statusBar,
      LocalViewerSheet provides scope,
    ) {
      Box(Modifier.fillMaxSize()) { body() }
    }
  }
}
