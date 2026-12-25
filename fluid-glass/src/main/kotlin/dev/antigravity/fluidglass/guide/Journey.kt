package dev.antigravity.fluidglass.guide

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.GuideSpring
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScene
import dev.antigravity.fluidglass.contract.Story
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.channels.Channel

/**
 * Un passaggio da un passo a un altro. Va avanti col tempo ([time], in secondi) e puo' tornare indietro: e' lo stesso passaggio percorso al
 * contrario, quindi non c'e' un punto da cui non si possa cambiare idea.
 */
@Stable
internal class Passage(val from: Step, val to: Step, val origin: Offset, val seamless: Boolean, val delay: Float, val length: Float) {
  var time by mutableFloatStateOf(0f)
  /** Vero mentre si torna a [from]. */
  var reversed by mutableStateOf(false)
  /** Vero mentre il gesto Indietro e' ancora sotto il dito: [time] la scrive lui. */
  var peeking by mutableStateOf(false)

  val front: Front? get() = if (seamless) null else Front(origin, ((time - delay) / length).coerceIn(0f, 1f))
  val end: Float get() = delay + length + .01f

  /**
   * Quanto si vedono le scritte dei due passi: chi va via se ne va subito, chi arriva aspetta che il colore sia passato (numeri della pagina). Se il colore
   * parte dopo ([delay], da un luogo aperto) aspettano anche loro: se no «Scegli un luogo» starebbe bianca sulla sabbia arancio.
   */
  fun presence(step: Step): Float = if (step == to) smooth(delay + .34f, delay + .74f, time) else 1f - smooth(0f, .18f, time)
}

/**
 * Dove siamo nel percorso, e come ci si muove. **Tutto lo stato del guscio sta qui**, e lo cambia un orologio solo ([run]): fronte, vetro, onde
 * avanzano nello stesso fotogramma, e quando sono fermi nessuno chiede piu' fotogrammi.
 *
 * I passi composti sono al massimo due: quello di adesso e quello dopo, gia' pronto e nascosto; durante un passaggio, i due del passaggio.
 */
@Stable
internal class Journey(
  start: Step, val story: Story, stage: Stage, val guide: GuideState, private val scenes: (Step) -> StepScene, private val wake: Channel<Unit>,
) {
  val input = JourneyInput(guide, ::awake)

  /** La finestra. La scrive solo la composizione ([resize]). */
  var stage: Stage by mutableStateOf(stage); private set
  /** L'ultima finestra per cui vetro e passaggio sono stati messi a posto ([settle]). */
  private var settled = stage
  /** Il passo di adesso. Durante un passaggio e' gia' quello che arriva. */
  var step: Step by mutableStateOf(start); private set
  var passage: Passage? by mutableStateOf(null); private set
  /** I passi composti, il piu' vecchio per primo. */
  var slots: List<Slot> by mutableStateOf(emptyList()); private set
  /** Quante volte si e' toccato lo schermo: l'invito ricomincia ad aspettare. */
  var touches by mutableIntStateOf(0); private set
  /** Vero finche' c'e' un dito sullo schermo, anche fermo: l'invito non compare. */
  var isTouched by mutableStateOf(false); private set
  var isAppearanceOpen by mutableStateOf(false)
  /** Vero se si sta usando la tastiera e non il dito. Lo sa la finestra. */
  var byKeyboard: () -> Boolean = { false }

  /** I passi che la sabbia ha gia' preparato, e per quale finestra: con un'altra non valgono piu'. */
  private var prepared: Prepared by mutableStateOf(Prepared(stage, emptySet()))
  /** Dove si vuole andare appena si puo': la sabbia non e' pronta, o c'e' ancora un passaggio in corso. */
  private var wanted: Wanted? by mutableStateOf(null)

  private class Wanted(val step: Step, val origin: Offset?, val seamless: Boolean)
  private class Prepared(val stage: Stage, val steps: Set<Step>)

  init {
    val first = slotOf(start)
    slots = listOf(first)
    guide.place(stage, first.scene.pose(stage))
    first.scene.startHour(story)?.let { input.hour = it }
    first.scene.arrive(first)
  }

  fun awake() { wake.trySend(Unit) }
  fun touched() { touches++; isTouched = true }
  fun released() { isTouched = false }

  val current: Slot get() = slots.first { it.step == step }
  /**
   * Il passo da preparare adesso: quello che qualcuno aspetta, quello di adesso, il prossimo, e quello prima, che chi riapre l'app a meta'
   * percorso non ha mai visto e il gesto Indietro mostra. Nullo se non c'e' niente da fare.
   */
  val toPrepare: Step? get() = listOfNotNull(wanted?.step, step, step.after, step.before).firstOrNull { !isReady(it) }
  val canGoBack: Boolean get() = step.before != null
  private fun isReady(step: Step) = step in prepared.steps && prepared.stage.sameWindow(stage)

  // --- comandi

  /** Al passo dopo. Prima chiede al passo di adesso se vuole pensarci lui. */
  fun next() { if (current.handler?.invoke() != true) step.after?.let { go(it, null, false) } }

  fun go(target: Step, origin: Offset?, seamless: Boolean) {
    val p = passage
    when {
      target == step && p?.reversed != true && wanted == null -> return
      // Si torna da dove si veniva: lo stesso passaggio, all'indietro.
      p != null && !p.seamless && target == (if (p.reversed) p.to else p.from) -> { wanted = null; turn(p) }
      // Un terzo passo: non se ne disegnano mai tre. Si finisce in fretta questo passaggio, poi si parte.
      p != null || !isReady(target) -> { wanted = Wanted(target, origin, seamless); awake() }
      else -> begin(target, origin, seamless)
    }
  }

  private fun begin(target: Step, origin: Offset?, seamless: Boolean, peek: Boolean = false) {
    wanted = null
    val from = step; val leaving = current
    leaving.leave()
    val arriving = slots.firstOrNull { it.step == target } ?: slotOf(target)
    val first = guide.pieces.firstOrNull()?.frame
    val open = first != null && first.width > stage.size.width
    if (from == Step.Engine) input.leaveScroll()
    val p = Passage(
      from, target, origin ?: first?.center?.takeUnless { open } ?: Offset(stage.size.width / 2f, stage.size.height / 2f), seamless,
      // Da un luogo aperto il colore aspetta che il luogo abbia lasciato un po' di posto.
      delay = if (open && !seamless) .35f else 0f, length = if (stage.landscape) .95f else .85f,
    )
    p.peeking = peek
    // Gia' con l'anteprima: la sabbia del passo prima si vede da subito, e chi si lascia non ha mai la stessa ora in gioco.
    arriving.scene.startHour(story)?.let { input.hour = it }
    slots = listOf(leaving, arriving); passage = p
    if (!peek) arrive(arriving) else awake()
    if (guide.reducedMotion && !peek) finish(p)
  }

  /** Il passo che arriva diventa quello di adesso, nello stesso fotogramma: la sua sabbia, poi il suo vetro. */
  private fun arrive(slot: Slot) {
    step = slot.step
    slot.renew()
    slot.scene.arrive(slot)
    guide.steer(slot.scene.pose(stage), Offset.Unspecified, if (slot.step == Step.Collect) ToCollect else GuideSpring.Passage)
    awake()
  }

  private fun turn(p: Passage) {
    current.leave()
    p.reversed = !p.reversed
    val slot = slots.first { it.step == if (p.reversed) p.from else p.to }
    if (p.from == Step.Engine) { if (p.reversed) input.returnScroll() else input.leaveScroll() }
    // Il passo a cui si torna continua da dov'era: niente si azzera, quindi niente salta.
    step = slot.step
    guide.steer(slot.scene.poseNow(stage), Offset.Unspecified, GuideSpring.Passage)
    if (guide.reducedMotion) finish(p) else awake()
  }

  private fun finish(p: Passage) {
    p.time = if (p.reversed) 0f else p.end
    passage = null
    slots = slots.filter { it.step == step }
    input.keepOnly(step)
  }

  // --- il gesto Indietro di Android

  private var peekedFrom: List<Offset> = emptyList()

  /** Il dito tira: si intravede il passo prima, e il vetro si sporge verso di lui. [edge] e' dove sta il dito. */
  fun peek(progress: Float, edge: Offset) {
    val before = step.before ?: return
    var p = passage
    if (p == null) {
      if (!isReady(before)) return
      peekedFrom = guide.pieces.map { it.frame.center }
      begin(before, edge, seamless = false, peek = true); p = passage
    }
    if (p == null || !p.peeking) return
    if (guide.reducedMotion) return
    p.time = p.delay + progress.coerceIn(0f, 1f) * PeekTime
    val goal = slots.first { it.step == p.to }.scene.pose(stage).pieces
    peekedFrom.forEachIndexed { i, from -> goal.getOrNull(i)?.let { guide.hold(i, lerp(from, it.frame.center, progress.coerceIn(0f, 1f) * PeekReach)) } }
    awake()
  }

  /** Il dito ha deciso: si va. Senza anteprima (i tre tasti, Android 13) e' un indietro qualunque. */
  fun commitBack() {
    val p = passage
    if (p == null || !p.peeking) { step.before?.let { go(it, null, false) }; return }
    p.peeking = false
    arrive(slots.first { it.step == p.to })
    if (guide.reducedMotion) finish(p)
  }

  /** Il dito ci ha ripensato: tutto torna dov'era, non dove il passo cominciava. */
  fun cancelBack() {
    val p = passage?.takeIf { it.peeking } ?: return
    p.peeking = false; p.reversed = true
    val slot = slots.first { it.step == p.from }
    val rest = slot.scene.poseNow(stage)
    // Nella fine il vetro torna a scorrere con la pagina: la sua meta si scrive senza lo scorrimento, come la posa.
    val scrolled = Offset(0f, if (p.from == Step.Engine) input.scroll else 0f)
    if (p.from == Step.Engine) input.returnScroll()
    guide.steer(rest.copy(pieces = rest.pieces.mapIndexed { i, s ->
      val by = (peekedFrom.getOrNull(i)?.plus(scrolled) ?: s.frame.center) - s.frame.center
      s.copy(frame = s.frame.translate(by))
    }), Offset.Unspecified, GuideSpring.Release)
    if (guide.reducedMotion) finish(p) else awake()
  }

  // --- la finestra e la sabbia

  /**
   * La finestra di adesso, componendo: cosi' scritte e tasti sono gia' al posto nuovo. Qui si scrive **solo** questo. Uno stato scritto
   * componendo e riscritto da un effetto nello stesso fotogramma non fa piu' ricomporre chi lo legge: Compose crede di averlo gia' fatto.
   */
  fun resize(stage: Stage) { if (stage != this.stage) this.stage = stage }

  /** Il resto, appena finito di comporre e prima di misurare e disegnare: niente viaggio, il vetro e' gia' al posto nuovo. */
  fun settle() {
    val before = settled; if (stage == before) return
    settled = stage
    // Sono cambiate solo le barre di sistema: si spostano i tasti, non il vetro.
    if (stage.sameWindow(before)) return
    passage?.let { p -> if (p.peeking) { p.peeking = false; p.reversed = true }; finish(p) }
    input.scroll = 0f
    guide.place(stage, current.scene.poseNow(stage))
  }

  fun prepared(step: Step, on: Stage) {
    if (!on.sameWindow(stage)) return
    prepared = Prepared(on, if (prepared.stage.sameWindow(on)) prepared.steps + step else setOf(step)); awake()
  }

  /** Il passo dopo si compone adesso, nascosto, mentre quello di adesso e' fermo. */
  fun warmNext() {
    val after = step.after ?: return
    if (passage == null && isReady(after) && slots.none { it.step == after }) slots = listOf(current, slotOf(after))
  }

  // --- il tempo

  /** L'orologio del guscio. Dorme finche' qualcuno non chiama [awake]; poi va a fotogrammi finche' c'e' qualcosa che si muove. */
  suspend fun run() {
    while (true) {
      wake.receive()
      var last = 0L
      do {
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val alive = withFrameNanos { now ->
          // Il primo fotogramma vale gia' un passo: aspettare il secondo sarebbe un ritardo che il dito sente.
          val dt = if (last == 0L) FirstStep else ((now - last) / 1e9f).coerceIn(0f, .05f)
          last = now
          advance(if (scale > 0f) dt / scale else dt)
        }
      } while (alive)
    }
  }

  /** Un fotogramma. Vero se ne serve un altro. */
  fun advance(dt: Float): Boolean {
    var alive = false
    passage?.let { p ->
      if (!p.peeking) {
        // Se qualcuno aspetta di andare altrove, il passaggio si chiude in fretta: si vede tutto, ma non si aspetta.
        val pace = if (wanted != null) 3f else 1f
        p.time += dt * pace * if (p.reversed) -1f else 1f
        if (p.time >= p.end || p.time <= 0f && p.reversed) finish(p) else alive = true
      }
    }
    wanted?.let { w -> if (passage == null && isReady(w.step)) { if (w.step == step) wanted = null else begin(w.step, w.origin, w.seamless); alive = true } }
    if (guide.advance(dt)) alive = true
    if (input.advance(dt)) alive = true
    return alive
  }

  /** Un passo composto: la scena e quello che le abbiamo prestato. */
  private fun slotOf(step: Step) = Slot(this, step, scenes(step))

  internal companion object {
    const val FirstStep = 1f / 120f
    /** Quanto si vede del passo prima quando il gesto Indietro e' tutto tirato: il tempo del fronte, in secondi, e la strada del vetro. */
    const val PeekTime = .12f
    const val PeekReach = .18f
    /** Dal luogo aperto al passo 8 non c'e' niente da raggiungere: la molla e' piu' lenta, come nella pagina. */
    val ToCollect = GuideSpring(.62f, .80f)
  }
}

/** La stessa finestra per vetro e sabbia: misure e densita'. Le barre di sistema non contano. */
private fun Stage.sameWindow(other: Stage) = size == other.size && density == other.density
