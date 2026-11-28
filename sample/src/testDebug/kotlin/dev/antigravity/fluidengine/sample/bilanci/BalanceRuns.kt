package dev.antigravity.fluidengine.sample.bilanci

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.sample.measure.MeasureScenario
import dev.antigravity.fluidengine.sample.measure.ScenarioActions
import dev.antigravity.fluidengine.sample.measure.ScenarioScene
import dev.antigravity.fluidengine.sample.novita.LocalDemoSyncDispatcher
import dev.antigravity.fluidengine.sample.novita.NewElementScene
import dev.antigravity.fluidengine.sample.novita.NewElementsPageAt
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * F7.28 · I due copioni di misura dei bilanci, uguali per tutti gli elementi: così una riga del registro vuol dire la
 * stessa cosa per ogni elemento.
 *
 * - **Una scena di «Misure»** ([measureScenario]), come `GlassNodeCountTest`: entrata (48 fotogrammi), per ogni tratto
 *   dello scenario il moto (il tratto vero, guidato dalla scena; stabile la seconda metà) e 20 fotogrammi di pausa, la
 *   posa alla fine (due campioni separati da 2 s), l'uscita (20 fotogrammi senza la scena), il rilascio (1 s dopo).
 * - **Un elemento nuovo** ([measureNewElement]): la scena della pagina «Elementi nuovi» com'è nella galleria; entrata
 *   (40 fotogrammi più 1 s), l'assestamento ([settle]), posa, moto (il dito trascina dal centro in su per 24 fotogrammi, 12 px ciascuno, senza
 *   lancio; stabili i fotogrammi 6–21), il dito alzato e 1,2 s fissi ([ReleaseToPoseMillis]), la **posa dopo il gesto**
 *   (`posa:dopo`, F7.32d), uscita e rilascio come sopra. La posa dopo il gesto è la guardia di chi non si ferma: un righello che dopo
 *   il rilascio continua a disegnare (F7.24b), un'animazione che dopo il tocco gira per sempre, una cattura rifatta a ogni
 *   fotogramma; la posa prima del gesto misura solo la scena appena montata. Il gesto è di serie quello verticale; una
 *   scena che si muove in un altro modo dichiara il suo ([BalanceGesture], F7.32e: la tendina di `confronto-tendina` si
 *   trascina in orizzontale, e il copione controlla che si sia spostata).
 */
internal object BalanceRuns {
  /** La pausa fra due tratti, come in `GlassNodeCountTest` (20 fotogrammi disegnati, non misurati). */

  /**
   * F7.32e (W1 sol 4 della review R4) · Dal dito alzato alla posa dopo il gesto: un istante fisso, sull'orologio della
   * prova. Fino a F7.32d dopo 1,2 s c'era anche l'assestamento ([settle]), che aspettava fino a 6 s che catture e
   * fabbriche smettessero di cambiare: un componente che dopo il rilascio ricatturava per 2 s ci finiva dentro, e la riga
   * restava a zero. In 1,2 s finiscono le molle e l'inerzia del rilascio (il dito lascia a circa 750 px/s); quello che
   * lavora ancora dopo cade nella posa, o la sua riga dice la cadenza.
   */
  const val ReleaseToPoseMillis = 1_200L
  private const val RestFrames = 20

  /**
   * Il palco di `GlassNodeCountTest`: il tema, la chrome, l'host dei modali e, sotto, il fondo azzurro con la sua
   * sorgente (se [source]); [content] al centro, con l'accesso al fondo.
   */
  @Composable
  private fun Stage(source: Boolean, content: @Composable (GlassBackdropState) -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val chrome = rememberFluidChromeController()
      val host = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
          Box(Modifier.fillMaxSize()) {
            if (source) Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color(0xFF7FA7D9)))
            Box(Modifier.fillMaxSize().fluidChromePages()) {
              Box(Modifier.align(Alignment.Center)) { content(backdrop) }
            }
            FluidGlassModalHost(host, chrome.activeBackdrop.value ?: backdrop)
          }
        }
      }
    }
  }

  /** Un componente da solo, fermo sul fondo azzurro: entrata, posa, uscita, rilascio (il moto non c'è). */
  fun measureComponent(harness: BalanceHarness, label: String, margin: Int, content: @Composable (GlassBackdropState) -> Unit): GlassBalanceMeter {
    val meter = harness.meter(label, margin)
    meter.begin("entrata")
    harness.show { Stage(source = true, content = content) }
    repeat(48) { harness.frame(meter) }
    meter.end()
    repeat(RestFrames) { harness.frame() }
    harness.quiet(meter)
    leave(harness, meter)
    return meter
  }

  @Composable
  private fun ScenarioStage(scenario: MeasureScenario, actions: ScenarioActions, scope: (CoroutineScope) -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      scope(rememberCoroutineScope())
      val chrome = rememberFluidChromeController()
      val host = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        ProvideFluidChrome(chrome, 0.dp, remember { FluidScrollToTopBus() }) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color(0xFF7FA7D9)))
            Box(Modifier.fillMaxSize().fluidChromePages()) {
              Box(Modifier.align(Alignment.Center)) { ScenarioScene(scenario, actions, 0.dp) }
            }
            FluidGlassModalHost(host, chrome.activeBackdrop.value ?: backdrop)
          }
        }
      }
    }
  }

  fun measureScenario(harness: BalanceHarness, scenario: MeasureScenario, margin: Int): GlassBalanceMeter {
    val actions = ScenarioActions()
    var scope: CoroutineScope? = null
    val meter = harness.meter(scenario.key, margin)
    meter.begin("entrata")
    harness.show { ScenarioStage(scenario, actions) { scope = it } }
    repeat(48) { harness.frame(meter) }
    meter.end()
    check(actions.ready) { "${scenario.key}: la scena di Misure non è pronta" }
    repeat(RestFrames) { harness.frame() }
    for (phase in scenario.phases) {
      val action = checkNotNull(actions.action(phase.name)) { "${scenario.key}/${phase.name}: azione mancante" }
      harness.runOnUi { checkNotNull(scope).launch { action() } }
      val frames = ((phase.journeyMillis + BalanceHarness.FrameMillis - 1) / BalanceHarness.FrameMillis).toInt()
      // Il moto stabile è la seconda metà del tratto, senza gli ultimi due fotogrammi: la prima metà ha la nascita di ciò
      // che si muove (il menu al distacco, il foglio che si prende), lecita una volta, con le sue fabbriche nel totale.
      meter.begin("moto:${phase.name}", stableFrames = frames / 2 until frames - 2)
      repeat(frames) { harness.frame(meter) }
      meter.end()
      repeat(RestFrames) { harness.frame() }
    }
    check(actions.failure == null) { "${scenario.key}: ${actions.failure}" }
    harness.quiet(meter)
    leave(harness, meter)
    return meter
  }

  /**
   * La scena com'è nella galleria. F7.32c: il lavoro dei motori finti di F8.21 sul filo principale di Robolectric
   * ([LocalDemoSyncDispatcher]), che avanza coi fotogrammi della prova invece che in tempo vero (F7.32g: anche la
   * capsula della rete di F8.20).
   */
  @Composable
  private fun ElementStage(scene: NewElementScene) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalDemoSyncDispatcher provides Dispatchers.Main) {
        Box(Modifier.fillMaxSize()) {
          NewElementsPageAt(onBack = {}, initial = scene.id)
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /**
   * [ready]: per una scena che arriva dopo un lavoro su fili veri, quando è pronta (F7.29). Il banco la aspetta
   * nell'entrata, dopo i primi 40 fotogrammi e prima del secondo d'attesa ([BalanceHarness.awaitReady]): l'entrata conta
   * sempre il suo arrivo, e posa, moto e uscita misurano sempre la scena intera.
   */
  fun measureNewElement(
    harness: BalanceHarness,
    scene: NewElementScene,
    margin: Int,
    ready: ((List<SemanticsNode>) -> Boolean)? = null,
    gesture: BalanceGesture = BalanceGesture.Vertical,
  ): GlassBalanceMeter = measureElement(harness, scene.id, margin, ready, gesture) { ElementStage(scene) }

  /**
   * F7.32d · Il copione di un elemento nuovo per [content] qualunque (le scene della galleria, la scena del PDF finto di
   * `GlassBalanceScenesTest`, le prove delle guardie): vedi l'intestazione.
   */
  fun measureElement(
    harness: BalanceHarness,
    id: String,
    margin: Int,
    ready: ((List<SemanticsNode>) -> Boolean)? = null,
    gesture: BalanceGesture = BalanceGesture.Vertical,
    /** Solo per la prova rossa di `GlassBalanceGuardsTest`: il copione di F7.32d, con l'assestamento dopo il gesto. */
    settleAfterGesture: Boolean = false,
    content: @Composable () -> Unit,
  ): GlassBalanceMeter {
    val meter = harness.meter(id, margin)
    harness.takeCappedWaits()
    meter.begin("entrata")
    // F7.32g · Il PC carico al suo peggio (BalanceOrderTest): per una scena senza `@sottofondo` il lavoro in sottofondo
    // dell'entrata resta fermo fino alla posa (o fino all'attesa della scena pronta, che lo aspetta in tempo vero).
    harness.holdBackground()
    harness.show(content)
    repeat(40) { harness.frame(meter) }
    if (ready != null) {
      harness.releaseBackground()
      harness.awaitReady(meter, id, ready)
    }
    harness.idle(1_000, drawEvery = 8, meter = meter)
    meter.end()
    settle(harness, meter)
    harness.releaseBackground()
    harness.quiet(meter)
    val view = harness.view()
    val finger = MaterialFinger(view)
    val before = harness.semantics()
    val start = gesture.start(before, IntSize(view.width, view.height))
    harness.runOnUi { finger.down(start) }
    meter.begin("moto", stableFrames = 6..21)
    for (i in 1..24) {
      harness.runOnUi { finger.move(start + gesture.step * i.toFloat()) }
      harness.frame(meter)
    }
    meter.end()
    harness.runOnUi { finger.up(start + gesture.step * 24f) }
    // F7.32d · La posa dopo il gesto: quello che lavora ancora dopo il rilascio (un'animazione che non si ferma, una
    // cattura a ogni fotogramma) cade qui. F7.32e: a un istante fisso dal rilascio, senza assestamento.
    harness.idle(ReleaseToPoseMillis, drawEvery = 4)
    if (settleAfterGesture) settle(harness, meter)
    harness.quiet(meter, "posa:dopo")
    gesture.moved?.invoke(before, harness.semantics())?.let { meter.violations += "$id/moto, il gesto ${gesture.name}: $it" }
    leave(harness, meter)
    return meter
  }

  /**
   * L'assestamento prima della posa (solo quella prima del gesto, F7.32e), non misurato: alcune scene finiscono di arrivare con un lavoro in sottofondo che va
   * in tempo vero (il testo letto da Tesseract, la sincronia simulata, la fotocamera finta dello scanner), mentre
   * l'orologio della prova corre. Si aspetta, mezzo secondo alla volta e al più 6 s, finché due finestre di fila non
   * cambiano niente (nodi, layer, byte, catture, fabbriche): da lì la posa è una posa.
   */
  private fun settle(harness: BalanceHarness, meter: GlassBalanceMeter) {
    var previous = meter.sample()
    repeat(12) {
      Thread.sleep(40)
      harness.idle(500, drawEvery = 8)
      val now = meter.sample()
      if (now == previous) return
      previous = now
    }
  }

  private fun leave(harness: BalanceHarness, meter: GlassBalanceMeter) {
    harness.releaseBackground()
    harness.clear()
    meter.begin("uscita")
    repeat(20) { harness.frame(meter) }
    meter.end()
    harness.idle(1_000, drawEvery = 8)
    meter.begin("rilascio")
    harness.frame(meter)
    meter.end()
    // F7.32f (W1 muse 5 della review R4) · Le attese della barriera arrivate al tetto: un lavoro in sottofondo che non è
    // finito, e la misura è andata avanti sul tempo vero. Fino a F7.32e si contavano e nessuno le leggeva.
    val capped = harness.takeCappedWaits()
    if (capped > 0) {
      meter.violations += "${meter.id}/barriera, il lavoro in sottofondo: $capped attese arrivate al tetto " +
        "(${BackgroundWork.capMillis} ms): non è finito, e la misura ha deciso sul tempo vero"
    }
  }
}

/**
 * F7.32e · Il gesto del moto di un elemento nuovo: da dove parte il dito ([start], dai nodi della semantica e dalla misura
 * della finestra, in px della finestra), il passo per fotogramma ([step], 24 passi), e che cosa deve essersi spostato dopo
 * il rilascio ([moved]: null va bene, altrimenti il problema, che il copione scrive fra le violazioni del moto). Di serie
 * [Vertical], il dito che trascina dal centro in su.
 */
internal class BalanceGesture(
  val name: String,
  val start: (nodes: List<SemanticsNode>, window: IntSize) -> Offset,
  val step: Offset,
  val moved: ((before: List<SemanticsNode>, after: List<SemanticsNode>) -> String?)? = null,
) {
  companion object {
    /** Il dito che trascina dal centro (al 60% dell'altezza) in su, 12 px a fotogramma, senza lancio. */
    val Vertical = BalanceGesture("verticale", { _, window -> Offset(window.width / 2f, window.height * 0.6f) }, Offset(0f, -12f))

    /**
     * F7.32e (W1 sol 4 della review R4) · La tendina di un confronto prima e dopo (`FluidBeforeAfter`), che si trascina
     * solo in orizzontale e solo dalla sua linea: il dito parte dalla linea del nodo che TalkBack chiama [description] e va
     * a sinistra di 6 px a fotogramma (144 px in tutto). Dopo il rilascio la tendina (il suo `ProgressBarRangeInfo`) deve
     * stare almeno un decimo più a sinistra: un gesto che non la sposta non ne misura il rilascio.
     */
    fun beforeAfter(description: String) = BalanceGesture(
      name = "orizzontale sulla tendina",
      start = { nodes, window ->
        val node = checkNotNull(nodes.withDescription(description)) { "la tendina «$description» non c'è: il gesto non sa da dove partire" }
        val bounds = node.boundsInWindow
        val fraction = node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current ?: 0.5f
        Offset(bounds.left + bounds.width * fraction, (maxOf(bounds.top, 0f) + minOf(bounds.bottom, window.height.toFloat())) / 2f)
      },
      step = Offset(-6f, 0f),
      moved = { before, after ->
        val from = before.withDescription(description)?.config?.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current
        val to = after.withDescription(description)?.config?.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.current
        if (from == null || to == null) {
          "la tendina «$description» non c'è (prima $from, dopo $to)"
        } else if (from - to < 0.1f) {
          "la tendina «$description» non si è spostata col dito: ${"%.2f".format(from)} → ${"%.2f".format(to)}"
        } else {
          null
        }
      },
    )

    private fun List<SemanticsNode>.withDescription(description: String): SemanticsNode? =
      firstOrNull { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(description) == true }
  }
}
