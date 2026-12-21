package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPearl
import dev.antigravity.fluidengine.ui.fluid.glassPearlLens
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.effects.blur
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Una Perla in scena: la simulazione, i numeri per gli shader, il pittore e il ciclo che la muove.
 *
 * La regola che tiene basso il costo: **il tempo vive qui, non nella composizione.** Il ciclo ([run]) fa un passo della
 * simulazione a fotogramma e scrive [frame], uno stato che si legge **solo nel disegno** (e nell'effetto della lente):
 * a centoventi fotogrammi al secondo si ridisegna un nodo, e niente ricompone. Quando i pezzi sono arrivati e niente li
 * sta per muovere il ciclo dorme, senza chiedere fotogrammi: fino al prossimo gesto a riposo, o finché lo stato cambia.
 */
internal class AriaPearl(state: FluidAriaState, size: AriaPearlSize) {
  val sim = AriaPearlSim(state, size, seed = 0)
  val uniforms = AriaPearlUniforms()
  val painter = AriaPearlPainter()
  private val optics = AriaPearlOptics()

  /** Sale di uno a ogni passo disegnabile. Si legge solo nel disegno e nell'effetto della lente. */
  val frame = mutableIntStateOf(0)

  /** Quanti passi ha fatto il ciclo da quando esiste: per le prove del costo (ferma, in pausa, piccola). */
  var steps: Int = 0
    private set

  /** Quanti di quei passi erano del respiro (lenti, segnati come vita d'ambiente): per le prove. */
  var breaths: Int = 0
    private set

  /** Vero se in questo momento la lente è montata (c'è un nodo del vetro che piega lo sfondo). Lo scrive il componente. */
  var lens: Boolean = false

  /**
   * Il registro della vita d'ambiente del vetro (F9.15c): i passi del respiro, che la Perla chiede da sola a pagina
   * ferma, si segnano qui, e il rilevatore del moto della finestra non li conta. Lo scrive il componente.
   */
  var ambient: FluidGlassAmbient? = null

  private val wake = Channel<Unit>(Channel.CONFLATED)
  private var sideDp = 0f
  private var density = 1f
  private var shadow = FluidAriaShadow.OfLight
  private var dense = false
  private var configured = false

  /**
   * Porta nella simulazione quello che la composizione ha deciso. Con [moving] falso (non animata, «Riduci movimento»,
   * fuori dallo schermo) ogni cambio arriva subito, senza passaggio; con [moving] vero il ciclo lo anima, e [still] dice
   * se verso la posa viva o verso quella ferma (una Perla che non è la prima della pagina).
   *
   * [backdropLum] è il lato del vetro o del tema attorno: quando gira, una Perla che si muove ci arriva sfumando
   * (`AriaPearlSim.backdrop`), e il ciclo si sveglia per farlo anche se la goccia stava dormendo. [shaded] è il verdetto
   * del compilatore sul corpo della goccia, chiesto da chi monta la Perla, in composizione: qui si prende lo shader
   * condiviso una volta, e il disegno non chiede più niente a nessuno.
   *
   * [breathing] dice se a riposo la Perla respira: sempre da grande; da media e da piccola solo dove il vetro
   * concede la vita d'ambiente (`FluidGlassAmbient.allowed`: il gradino più alto della sua scala automatica, senza
   * risparmio energetico), e lì solo a riposo, non in «finito». Quando cambia, il ciclo si sveglia: se la Perla dormiva
   * riprende a respirare, se respirava si posa e dorme.
   */
  fun apply(
    state: FluidAriaState,
    size: AriaPearlSize,
    sideDp: Float,
    density: Float,
    backdropLum: Float,
    shadow: FluidAriaShadow,
    dense: Boolean,
    still: Boolean,
    moving: Boolean,
    shaded: Boolean,
    breathing: Boolean,
    queued: Boolean = false,
  ) {
    val side = min(1f, max(0f, backdropLum))
    if (!moving) sim.clearCue()
    val posed = sim.state != state || sim.queued != queued || sim.size != size || sim.still != still || sim.breathing != breathing
    val turned = sim.backdrop != side
    val looked = this.sideDp != sideDp || this.density != density || this.shadow != shadow || this.dense != dense ||
      (painter.shader != null) != shaded
    if (configured && !posed && !turned && !looked) return
    sim.size = size
    sim.still = still
    sim.breathing = breathing
    sim.set(state, queued)
    sim.backdrop = side
    this.sideDp = sideDp
    this.density = density
    this.shadow = shadow
    this.dense = dense
    optics.set(sideDp)
    if (shaded) {
      if (painter.shader == null) painter.shader = FluidGlassPearl.bodyShader()
    } else {
      painter.shader = null
    }
    if (!moving || !configured) sim.snap()
    configured = true
    refresh()
    if (moving && (posed || turned)) wake.trySend(Unit)
  }

  /**
   * F9.16d · Il tuffo, adesso (vedi `AriaPearlSim.cue`): sveglia il ciclo se dormiva. In una Perla che non si muove non
   * fa niente.
   */
  fun cue() {
    if (sim.still) return
    sim.cue()
    wake.trySend(Unit)
  }

  /** R40 · K-18 · Consuma un tuffo in corso quando la Perla smette di muoversi. */
  fun clearCue() {
    sim.clearCue()
  }

  /** Ricalcola i numeri degli shader dalla simulazione e chiede il disegno. */
  private fun refresh() {
    uniforms.fill(sim, optics, density, sim.lum, shadow.contact, shadow.veil, shadow.light, shadow.glow, dense)
    frame.intValue++
  }

  /**
   * Il ciclo: un passo a fotogramma finché qualcosa si muove, poi il sonno. [level] è la voce, letta qui e solo qui.
   * Va lanciato in un effetto che vive finché la Perla può muoversi, e si cancella quando non si vede più.
   *
   * F8.48 (M-55): [timeScale] è la scala delle animazioni (`FluidMotionPolicy.durationScale`): a 0,5 la Perla vive al
   * doppio, a 2 alla metà. Il tempo della simulazione è quello dell'orologio diviso la scala; a 1 è quello di sempre.
   */
  suspend fun run(timeScale: () -> Float = { 1f }, level: () -> Float) {
    var last = 0L
    while (true) {
      val scale = timeScale().takeIf { it > 0f } ?: 1f
      if (sim.settled()) {
        last = 0L
        val quiet = sim.quietSeconds()
        if (quiet.isInfinite()) {
          wake.receive()
        } else {
          // Fra un gesto e l'altro nessun fotogramma: la Perla è ferma, e il tempo passa lo stesso.
          val nap = max(quiet, MinNapSeconds)
          if (withTimeoutOrNull((nap * scale * 1000f).toLong()) { wake.receive() } == null) sim.sleep(nap)
        }
        continue
      }
      // A riposo il respiro è lento e minuscolo: bastano trenta fotogrammi al secondo.
      val calm = sim.calm()
      if (calm) delay(CalmDelayMillis)
      withFrameNanos { now ->
        val dt = if (last == 0L) FirstFrameSeconds else min(max((now - last) / 1_000_000_000f / scale, 0f), MaxFrameSeconds)
        last = now
        // Un passo del respiro è vita d'ambiente: la Perla lo chiede da sola, a pagina ferma. Lo dice al vetro, se no
        // la finestra resterebbe «in moto» finché Aria è sullo schermo (vedi `FluidGlassAmbient`). I passi a ogni
        // fotogramma (un gesto, un passaggio, Aria che lavora) non si segnano: sono moto vero.
        if (calm) {
          ambient?.markFrame(now)
          breaths++
        }
        sim.step(dt, level())
        steps++
        refresh()
      }
    }
  }

  /**
   * L'effetto della lente sulla cattura del vetro: una sfocatura leggera (la cattura di una lastra non è mai a fuoco) e
   * lo shader che piega lo sfondo dentro la sagoma (`glassPearlLens`, la lente registrata nel vetro dell'engine). Legge [frame], quindi il nodo del vetro rifà la catena a ogni passo
   * **senza ricatturare**: un uniform nuovo non fa registrare di nuovo lo sfondo. È un oggetto solo per Perla, perché
   * il nodo confronta l'effetto per identità.
   */
  val lensEffects: BackdropEffectScope.() -> Unit = {
    frame.intValue
    val u = uniforms
    // La misura dello scope è già quella della cattura (scalata, se la lente lavora a scala ridotta). `this.size`: in un
    // inizializzatore di proprietà `size` da solo sarebbe il parametro del costruttore.
    val area = this.size
    val unit = area.minDimension / LensBox / 2f
    blur(LensBlur.toPx())
    glassPearlLens {
      setFloatUniform("uCenter", area.width / 2f + u.shake * unit, area.height / 2f)
      setFloatUniform("uUnit", unit)
      setFloatUniform("uPc", u.pieces)
      setFloatUniform("uPr", u.shapes)
      setFloatUniform("uRot", u.turns)
      setFloatUniform("uW2", u.waves[0], u.waves[1])
      setFloatUniform("uW3", u.waves[2], u.waves[3])
      setFloatUniform("uW4", u.waves[4], u.waves[5])
      setFloatUniform("uBox", u.box[0], u.box[1], u.box[2], u.box[3])
      setFloatUniform("uBevel", u.bevel)
      setFloatUniform("uRefr", u.refraction)
      setFloatUniform("uMag", u.magnify)
      setFloatUniform("uDisp", u.dispersion)
      setFloatUniform("uInset", LensInset)
    }
  }

  companion object {
    /** Quanto è chiaro quello che c'è dietro, sul lato scuro e sul lato chiaro del tema: l'`uLum` della goccia. */
    const val DarkBackdrop: Float = 0.08f
    const val LightBackdrop: Float = 0.92f

    /** Il nodo che disegna la goccia rispetto al lato: una volta e mezza, il margine oltre cui non si dipinge niente. */
    const val DrawBox: Float = 1.5f

    /** Il nodo della lente rispetto al lato: un quarto in più, perché sul bordo la lente legge fuori dalla sagoma. */
    const val LensBox: Float = 1.25f

    /** Il tetto dei pixel della cattura della lente: sotto i 262.144 delle catture grandi del vetro. */
    const val LensPixels: Float = 250_000f

    /** Quanto rientra la sagoma della lente da quella della goccia, in pixel della cattura. */
    const val LensInset: Float = 0.75f

    /** La sfocatura dello sfondo dentro la goccia. */
    val LensBlur = 1.5.dp

    /** Il primo fotogramma dopo un risveglio non sa quanto è passato: un passo a centoventi hertz. */
    const val FirstFrameSeconds: Float = 1f / 120f

    /** Il tetto al passo: tornando in primo piano i pezzi non si teletrasportano. */
    const val MaxFrameSeconds: Float = 0.05f

    /**
     * L'attesa fra due fotogrammi del respiro a riposo: 28 ms più il fotogramma dopo fanno un passo ogni 33 ms, cioè
     * trenta al secondo, su uno schermo a 60, a 90 e a 120 Hz (con 24 ms a 120 Hz erano quaranta).
     */
    const val CalmDelayMillis: Long = 28L

    /** Quanta parte della Perla deve essere in vista perché si muova. */
    const val VisibleFraction: Float = 0.05f

    private const val MinNapSeconds = 0.02f
  }
}

/**
 * Chi può muoversi: **una Perla sola per pagina**. Ogni Perla che potrebbe animarsi (animata, visibile, in primo piano)
 * entra in scena; guida l'ultima arrivata, e quando esce guida quella di prima. Le altre restano alla posa ferma.
 *
 * Di serie la scena è una per processo: una finestra di dialogo o un foglio in una finestra sua fanno parte della
 * stessa pagina, per chi guarda.
 */
internal class AriaStage {
  private val waiting = ArrayList<Any>()

  /** La Perla che si muove, o nessuna. È uno stato: chi lo legge in composizione ricompone quando cambia. */
  var leader: Any? by mutableStateOf(null)
    private set

  fun enter(who: Any) {
    waiting.remove(who)
    waiting.add(who)
    leader = who
  }

  fun leave(who: Any) {
    waiting.remove(who)
    if (leader === who) leader = waiting.lastOrNull()
  }
}

private val ProcessStage = AriaStage()

/** La scena delle Perle: una per processo. Le prove ne forniscono una nuova, per non ereditare quella di un'altra prova. */
internal val LocalAriaStage = staticCompositionLocalOf { ProcessStage }
