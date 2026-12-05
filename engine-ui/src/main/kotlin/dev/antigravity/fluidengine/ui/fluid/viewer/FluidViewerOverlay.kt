package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop

// F9.17 · Il posto di chi sta **sopra il file** del visore: lo slot `overlay` di `FluidFileViewer` (la richiesta E-15 di
// Pampa Archive, per «Chiedi ad Aria» dentro i visori). Come lo slot `overlay` di `FluidScreen`: una scatola grande quanto
// il visore, col fondale del visore (il file) per il vetro di chi ci sta. In più, quello che in un visore serve:
//
// - **lo spazio in fondo**: la scatola finisce sulla cima della capsula in basso (gli strumenti, «•••», «i»), e toglie
//   quel tratto dagli inset. Chi si appoggia in fondo con `navigationBarsPadding()` e `imePadding()` (la superficie di
//   Aria) sta così subito sopra la capsula, e sopra la tastiera quando c'è, senza contare niente due volte. Il posto resta
//   quello anche quando le barre si nascondono al tocco: niente salta;
// - **il tocco sul file** ([FluidViewerFileTouch]): chi si è aperto sopra il file si richiude, e quel tocco non nasconde
//   anche le barre. Scorrere il file no (F9.16d, seguito): una regola sola in tutto l'engine, Aria si chiude toccando
//   fuori o con l'indietro, mai scorrendo;
// - **l'indietro**: un `BackHandler` composto dentro lo slot viene prima dello strumento attivo e del visore.

/**
 * Chi sta nello slot `overlay` di un visore e che cosa vuole dal dito che torna al file. Uno per visore.
 */
@Stable
internal class ViewerOverlayHost {
  private class Hold(val enabled: State<Boolean>, val onTouch: State<() -> Unit>)

  private val holds = mutableStateListOf<Hold>()

  /**
   * Il gesto in corso sul file è cominciato mentre qualcuno, sopra, lo teneva (una superficie aperta): quel gesto non
   * nasconde le barre e non chiude il visore o il foglio; se è un tocco, lo fa rientrare ([tapped]). Uno scorrimento lo
   * lascia aperto. Vale fino al prossimo contatto.
   */
  var claimed: Boolean by mutableStateOf(false)
    private set

  /** Qualcuno, sopra il file, lo sta tenendo. */
  val holding: Boolean get() = holds.any { it.enabled.value }

  fun add(enabled: State<Boolean>, onTouch: State<() -> Unit>): Any = Hold(enabled, onTouch).also { holds += it }

  fun remove(token: Any) {
    holds.removeAll { it === token }
  }

  /** Il file torna a chi lo usa (un tocco, uno strumento che si apre): chi lo teneva lo lascia. Vero se qualcuno lo teneva. */
  fun release(): Boolean {
    var held = false
    for (hold in holds.toList()) {
      if (hold.enabled.value) {
        held = true
        hold.onTouch.value()
      }
    }
    return held
  }

  /**
   * Il primo contatto di un gesto sul file: chi lo tiene **non** si richiude ancora. Fino a F9.16d si richiudeva qui, e
   * così anche all'inizio di uno scorrimento o di uno sfoglio.
   */
  fun down() {
    claimed = holding
  }

  /** Il gesto è finito senza spostarsi: un tocco sul file. Chi lo teneva lo lascia, e il tocco resta suo. */
  fun tapped() {
    if (claimed) release()
  }
}

internal val LocalViewerOverlay = staticCompositionLocalOf<ViewerOverlayHost?> { null }

/**
 * F9.17 · Per chi sta nello slot `overlay` di [FluidFileViewer] e **si apre sopra il file** (una superficie come «Chiedi ad
 * Aria»). Mentre [enabled] è vero:
 *
 * - il dito che **tocca** il file chiama [onTouch] (di solito: richiuditi): un tocco è il dito che si alza senza essersi
 *   spostato oltre la soglia del tocco, anche dopo una pressione lunga;
 * - **scorrerlo** (le pagine di un PDF, una foto ingrandita) **o sfogliarlo** verso un altro file **no** (F9.16d, seguito,
 *   scelta di Alessio del 1° dicembre 2026): la regola è una sola in tutto l'engine, Aria si chiude toccando fuori o con
 *   l'indietro, mai scorrendo. Fino ad allora qui bastava il primo contatto;
 * - mentre chi sta sopra è aperto un gesto sul file **non nasconde le barre** del visore e non chiude il visore o il
 *   foglio: il tocco dopo, a superficie richiusa, torna a fare quello che fa sempre;
 * - aprire uno strumento del visore chiama [onTouch] allo stesso modo;
 * - l'accessorio della pagina ([FluidViewerPageAccessory], il tasto di «Leggi testo») si ritira, per non stare sotto la
 *   superficie.
 *
 * Il gesto non si consuma: il file lo riceve come sempre. Fuori dallo slot di un visore non fa niente, quindi un
 * componente può chiamarla sempre (la superficie di Aria lo fa da sé).
 */
@Composable
fun FluidViewerFileTouch(enabled: Boolean, onTouch: () -> Unit) {
  val host = LocalViewerOverlay.current ?: return
  val on = rememberUpdatedState(enabled)
  val action = rememberUpdatedState(onTouch)
  DisposableEffect(host) {
    val token = host.add(on, action)
    onDispose { host.remove(token) }
  }
}

/**
 * Sul file del visore: il primo contatto di ogni gesto avvisa chi sta sopra ([ViewerOverlayHost.down]); se il dito si
 * alza senza essersi spostato oltre la soglia del tocco è un tocco, e chi sta sopra si richiude ([ViewerOverlayHost.tapped]).
 * Se si sposta è uno scorrimento (le pagine, lo sfoglio), e chi sta sopra resta; così anche se un secondo dito tocca il
 * file (il pizzico, R7-C4): un tocco è solo il gesto rimasto a un dito. Si guarda nel passaggio iniziale: il
 * tocco arriva a chi sta sopra prima che il visore decida se nascondere le barre. Non consuma niente.
 */
internal fun Modifier.viewerOverlayTouch(host: ViewerOverlayHost): Modifier = pointerInput(host) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    host.down()
    val slop = viewConfiguration.touchSlop
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      // R7-C4 (W4 5): un secondo dito è un uso del file (il pizzico che ingrandisce una foto), come lo scorrimento: chi
      // sta sopra resta. Prima si guardava solo il primo dito: fermo mentre il secondo allargava, alla sua uscita era un
      // «tocco» e Aria tornava alla goccia. Le barre restano anche loro: il gesto resta di chi stava sopra ([claimed]).
      if (event.changes.any { it.id != down.id && it.pressed }) return@awaitEachGesture
      val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
      if (!change.pressed) {
        host.tapped()
        return@awaitEachGesture
      }
      if ((change.position - down.position).getDistance() > slop) return@awaitEachGesture
    }
  }
}

/**
 * Lo slot: sopra il file e sopra il telaio (la Perla di Aria vola dal suo tasto nella barra fino in fondo), sotto il
 * pannello informazioni e i modali. [bottomBar] dice se il visore ha la capsula in basso: allora la scatola finisce sulla
 * sua cima ([viewerBottomCapsuleTop]), che non cambia quando le barre si nascondono.
 */
@Composable
internal fun BoxScope.ViewerOverlaySlot(
  host: ViewerOverlayHost,
  backdrop: GlassBackdropState,
  bottomBar: Boolean,
  overlay: @Composable BoxScope.(GlassBackdropState) -> Unit,
) {
  val lift = if (bottomBar) viewerBottomCapsuleTop() else 0.dp
  CompositionLocalProvider(
    LocalViewerOverlay provides host,
    // Il vetro di chi sta qui campiona il file, come i tasti del telaio e l'accessorio della pagina.
    LocalGlassBackdrop provides backdrop,
    LocalFluidCanvasBackdrop provides null,
  ) {
    Box(Modifier.matchParentSize().padding(bottom = lift).consumeWindowInsets(PaddingValues(bottom = lift))) {
      overlay(backdrop)
    }
  }
}
