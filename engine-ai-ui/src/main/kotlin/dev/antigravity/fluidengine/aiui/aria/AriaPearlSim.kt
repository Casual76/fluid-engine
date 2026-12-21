package dev.antigravity.fluidengine.aiui.aria

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// La Perla, il logo vivo di Aria: la simulazione. Kotlin puro (niente Android, niente Compose), perché forme, passaggi e
// pause si provino sul JVM e perché il banco del vetro possa ridisegnare le stesse pose con lo shader vero.
//
// Com'è fatta (dal prototipo `perla.html`, 29 novembre 2026, scelto da Alessio):
//  - **otto pezzi tondi al massimo.** Un pezzo è un rettangolo tutto arrotondato (un cerchio o una capsula), come le
//    lastre di `FluidForm.Group`; lo shader li fonde con lo stesso smooth minimum dei menu liquidi;
//  - **ogni stato dice solo dove vogliono stare i pezzi** (la tabella delle pose, più sotto); settantadue molle (otto
//    pezzi per nove numeri) ce li portano. Per questo da qualunque stato si passa a qualunque altro, anche a metà di un
//    altro passaggio, senza una tabella di coppie e senza un taglio: cambia il bersaglio, non la posizione;
//  - **un pezzo che non serve rientra nel primo** (stesso centro, taglia zero): la goccia lo riassorbe;
//  - appena cambia lo stato le molle sono più morbide per mezzo secondo: è quello che fa vedere il liquido spostarsi;
//  - «finito» racconta un arrivo: quando lo stato cambia si tiene una fotografia di dove stavano i pezzi (otto pezzi per
//    sei numeri, copiati una volta), e le gocce tornano a casa da lì, una alla volta.
//
// Le unità: il quadrato del segno va da −1 a 1 sui due assi, y verso il basso. Un'unità è mezzo lato.

/** Quanti pezzi porta la Perla: la taglia degli array dello shader. */
internal const val AriaPieces: Int = 8

/** Quanti numeri ha un pezzo: i nove canali qui sotto, ognuno con la sua molla. */
internal const val AriaChannels: Int = 9

internal const val AriaX: Int = 0
internal const val AriaY: Int = 1
internal const val AriaHalfW: Int = 2
internal const val AriaHalfH: Int = 3
internal const val AriaRadius: Int = 4
internal const val AriaRotation: Int = 5
internal const val AriaBlend: Int = 6
internal const val AriaHole: Int = 7
internal const val AriaLight: Int = 8

/** Il raggio di fusione di serie fra due pezzi, in unità: quanto è lungo il ponte prima di rompersi. */
internal const val AriaDefaultBlend: Float = 0.16f

/** Il valore di «nessun foro»: sotto meno il mezzo lato di qualunque pezzo, quindi lo shader non apre l'anello. */
internal const val AriaNoHole: Float = -1.2f

/**
 * La taglia della Perla, dalla misura in dp: da piccola meno pezzi e più pieni (tre colonne invece di cinque, due lune
 * invece di tre), perché a 20–24 dp cinque colonne sono un grigio.
 */
internal enum class AriaPearlSize {
  Small, Medium, Large;

  companion object {
    /** Fino a 26 dp piccola (una barra, una pillola di stato), fino a 56 media (il posto scelto dalla pagina), poi grande. */
    fun of(sideDp: Float): AriaPearlSize = if (sideDp <= 26f) Small else if (sideDp <= 56f) Medium else Large
  }
}

/**
 * La simulazione di una Perla: i pezzi ([p]), le molle, gli orologi, e i numeri che lo shader legge oltre ai pezzi (il
 * bordo che ondeggia, il colore che scorre, il rosso dell'errore, l'alone).
 *
 * Non alloca dopo la costruzione: [step] gira a ogni fotogramma.
 *
 * @param seed sposta l'ordine dei gesti a riposo, perché due Perle non battano le ciglia insieme.
 */
internal class AriaPearlSim(
  state: FluidAriaState = FluidAriaState.Idle,
  size: AriaPearlSize = AriaPearlSize.Large,
  private val seed: Int = 0,
) {
  /** Lo stato verso cui i pezzi stanno andando. */
  var state: FluidAriaState = state
    private set

  /** Tre gocce in fila, ferme finché l'app non fa partire la domanda. */
  var queued: Boolean = false
    private set

  /** La taglia: cambiarla cambia solo i bersagli, e i pezzi ci arrivano fusi come in ogni altro passaggio. */
  var size: AriaPearlSize = size

  /**
   * La posa ferma dello stato: gli orologi non avanzano e i bersagli sono quelli di un istante scelto. È la posa di
   * «Riduci movimento», di una Perla non animata e di una Perla che non è la prima della pagina.
   */
  var still: Boolean = false
    set(value) {
      if (field && !value) {
        // Da ferma a viva: gli orologi ripartono dall'istante della posa ferma, così i pezzi non devono spostarsi per
        // raggiungere un altro momento dell'orbita o un'altra riga.
        time = StillTime
        stateTime = stillStateTime(state)
      }
      field = value
    }

  /**
   * Il respiro continuo. Da grande c'è sempre, a riposo e in «finito». Da media e da piccola c'è solo dove il vetro
   * concede la vita d'ambiente (F9.15c: il gradino più alto della sua scala automatica), e **solo a riposo**: in «finito»
   * il segnale torna tre volte e poi la Perla è ferma, com'era ([doneBreathing]). Dove non c'è, la Perla sta ferma fra un
   * gesto e l'altro.
   */
  var breathing: Boolean = true

  /** Il respiro in «finito»: solo da grande. Da media e da piccola, dopo i tre segnali, la Perla non chiede più niente. */
  private val doneBreathing: Boolean get() = breathing && size == AriaPearlSize.Large

  /**
   * Quanto è chiaro ciò che sta dietro la goccia, da 0 (buio) a 1 (chiaro): il lato del vetro o del tema attorno, come
   * lo decide chi la monta. È un **bersaglio**: [lum], il numero che arriva allo shader, ci va sfumando in
   * [LumSeconds] (F9.15b). Fino a F9.15 era uno scatto: la goccia che decolla da un vetro girato dal lato chiaro (un
   * foglio bianco sotto, col tema scuro) passava in un fotogramma dalla tinta fonda a quella luminosa, e all'atterraggio
   * tornava indietro (Opus 6 della review). Una Perla ferma ([snap]) ci arriva subito.
   */
  var backdrop: Float = 0.08f
    set(value) {
      val next = if (value < 0f) 0f else if (value > 1f) 1f else value
      if (next == field) return
      lumFrom = lum
      lumAge = 0f
      field = next
    }

  /** Il lato della goccia com'è adesso, fra quello di prima e [backdrop]: l'`uLum` dello shader. */
  var lum: Float = 0.08f
    private set
  private var lumFrom = 0.08f
  private var lumAge = LumSeconds

  /** Vero mentre il lato sta sfumando verso [backdrop]: chi anima deve continuare a chiedere fotogrammi. */
  val turning: Boolean get() = lumAge < LumSeconds

  /** I pezzi: [AriaPieces] × [AriaChannels] numeri, quelli che lo shader disegna. */
  val p: FloatArray = FloatArray(AriaPieces * AriaChannels)
  private val v = FloatArray(AriaPieces * AriaChannels)
  private val target = FloatArray(AriaPieces * AriaChannels)
  private val stiffness = FloatArray(AriaPieces)
  private val damping = FloatArray(AriaPieces)
  private val used = BooleanArray(AriaPieces)
  private val jumps = BooleanArray(AriaPieces)
  private val rows = IntArray(AriaPieces) { -1 }
  private val bands = FloatArray(5)

  // «Finito»: dove stavano i pezzi quando lo stato è cambiato (x, y, mezzo lato, mezzo lato, raggio, giro), quali erano
  // fuori dalla grande, dal più vicino al centro, e a che secondo la piccola esce accesa.
  private val home = FloatArray(AriaPieces * HomeChannels)
  private val away = IntArray(AriaPieces)
  private var awayCount = 0
  private var waveDirect = false

  // I numeri oltre i pezzi, com'è adesso (inseguono i bersagli qui sotto, senza molla: un filtro del primo ordine).
  var wave2: Float = 0f; private set
  var wave3: Float = 0f; private set
  var wave4: Float = 0f; private set
  var error: Float = 0f; private set
  var glow: Float = 0.5f; private set
  var tint: Float = 0.52f; private set

  /** Quanto sono bianchi e pieni i pezzi accesi, da 0 a 1: l'`uSolid` dello shader. Uno solo in «finito» da piccola. */
  var white: Float = 0f; private set

  /** Le fasi delle tre onde del bordo, in radianti. */
  var phase2: Float = 0f; private set
  var phase3: Float = 0f; private set
  var phase4: Float = 0f; private set

  /** Lo scossone orizzontale di tutto il segno, in unità (l'errore, all'arrivo). */
  var shake: Float = 0f; private set

  /** La fase del colore che scorre dentro la goccia. */
  var flow: Float = seed * 0.9f; private set

  private var goalWave2 = 0f
  private var goalWave3 = 0f
  private var goalWave4 = 0f
  private var goalError = 0f
  private var goalGlow = 0.5f
  private var goalTint = 0.52f
  private var goalWhite = 0f
  private var flowSpeed = 0.2f

  /** Il tempo dell'ambiente: respiro, gesti a riposo, la luce che si sposta. */
  var time: Float = 0f; private set

  /** Il tempo dello stato: orbite, turni, righe. */
  var stateTime: Float = 0f; private set

  /** Il tempo della voce: fa vibrare le colonne una diversa dall'altra. */
  private var voiceTime = 0f

  /** Da quanto è cambiato lo stato. */
  var sinceChange: Float = SettledAge; private set

  private var level = 0f

  /**
   * F9.16d · Da quanti secondi è partito il tuffo chiesto da fuori ([cue]); [CueSeconds] o più: nessuno. È il gesto del
   * riposo in cui la piccola si tuffa nella grande e riesce, quando lo chiede chi impagina la Perla (il logo toccato in
   * «Chiedi ad Aria»: una chat nuova), invece che al suo turno.
   */
  private var cueSince = CueSeconds

  init {
    snap()
  }

  /**
   * F9.16d · Il tuffo, adesso: la piccola si tuffa nella grande e riesce, in mezzo secondo, come nel gesto del riposo.
   * Si vede a riposo (è una posa del riposo, lo stato di una chat nuova) e solo in una Perla che si muove: ferma o con
   * «Riduci movimento» non c'è.
   */
  fun cue() {
    cueSince = 0f
  }

  /** R40 · K-18 · Consuma il tuffo in corso quando il moto si ferma, così non si congela per riprendere al ritorno. */
  fun clearCue() {
    cueSince = CueSeconds
  }

  /** Vero mentre il tuffo chiesto da fuori è in corso. */
  val cueing: Boolean get() = cueSince < CueSeconds

  /** Cambia lo stato: i bersagli sono quelli nuovi dal prossimo passo. Lo stesso stato non fa niente. */
  fun set(next: FluidAriaState, queued: Boolean = false) {
    if (next == state && this.queued == queued) return
    this.queued = queued
    if (next == FluidAriaState.Done) remember()
    state = next
    sinceChange = 0f
    stateTime = if (next == FluidAriaState.Answering) AnsweringStart else 0f
    rows.fill(-1)
  }

  /** La fotografia per «finito»: i pezzi fuori dalla grande (dal terzo in poi), in ordine di distanza dal centro. */
  private fun remember() {
    awayCount = 0
    for (i in 0 until AriaPieces) {
      val b = i * AriaChannels
      val h = i * HomeChannels
      home[h] = p[b + AriaX]
      home[h + 1] = p[b + AriaY]
      home[h + 2] = p[b + AriaHalfW]
      home[h + 3] = p[b + AriaHalfH]
      home[h + 4] = p[b + AriaRadius]
      home[h + 5] = p[b + AriaRotation]
      if (i >= 2 && min(p[b + AriaHalfW], p[b + AriaHalfH]) > 0.035f) away[awayCount++] = i
    }
    // Pochi pezzi: un ordinamento a inserzione, senza allocare.
    for (a in 1 until awayCount) {
      val piece = away[a]
      val far = reach(piece)
      var k = a - 1
      while (k >= 0 && reach(away[k]) > far) {
        away[k + 1] = away[k]
        k--
      }
      away[k + 1] = piece
    }
  }

  private fun reach(piece: Int): Float {
    val x = home[piece * HomeChannels]
    val y = home[piece * HomeChannels + 1]
    return x * x + y * y
  }

  /** Porta subito i pezzi sui bersagli, senza passaggio: la prima posa, e ogni cambio con «Riduci movimento». */
  fun snap() {
    sinceChange = SettledAge
    awayCount = 0
    cueSince = CueSeconds
    targets()
    target.copyInto(p)
    v.fill(0f)
    wave2 = goalWave2
    wave3 = goalWave3
    wave4 = goalWave4
    error = goalError
    glow = goalGlow
    tint = goalTint
    white = goalWhite
    lum = backdrop
    lumAge = LumSeconds
  }

  /**
   * Avanza di [dt] secondi con la voce a [voice] (0–1, conta solo in ascolto). I passi interni sono da 1/240 s: le molle
   * più rigide (le colonne, 36 rad/s) restano stabili anche a 30 fotogrammi al secondo.
   */
  fun step(dt: Float, voice: Float = 0f) {
    if (dt <= 0f) return
    level = if (voice < 0f) 0f else if (voice > 1f) 1f else voice
    val steps = max(1, (dt / SubStep).roundToInt())
    val h = dt / steps
    for (s in 0 until steps) {
      if (!still) {
        time += h
        stateTime += h
      }
      voiceTime += h
      sinceChange += h
      if (cueSince < CueSeconds) cueSince += h
      targets()
      val settle = smooth(sinceChange / SoftSeconds)
      for (i in 0 until AriaPieces) {
        val full = if (stiffness[i] > 0f) stiffness[i] else DefaultStiffness
        val om = lerp(min(full, SoftStiffness), full, settle)
        val ze = lerp(DefaultDamping, if (damping[i] > 0f) damping[i] else DefaultDamping, settle)
        val b = i * AriaChannels
        if (jumps[i] && p[b + AriaHalfW] < 0.05f && p[b + AriaHalfH] < 0.05f) {
          // Un pezzo riusato salta al suo posto quando è grande zero: nessuno lo vede partire.
          p[b + AriaX] = target[b + AriaX]; v[b + AriaX] = 0f
          p[b + AriaY] = target[b + AriaY]; v[b + AriaY] = 0f
          p[b + AriaRotation] = target[b + AriaRotation]; v[b + AriaRotation] = 0f
          p[b + AriaHole] = target[b + AriaHole]; v[b + AriaHole] = 0f
        }
        // Una capsula girata di mezzo giro è la stessa capsula: la molla prende la strada corta.
        while (p[b + AriaRotation] - target[b + AriaRotation] > HalfPi) p[b + AriaRotation] -= Pi
        while (p[b + AriaRotation] - target[b + AriaRotation] < -HalfPi) p[b + AriaRotation] += Pi
        for (c in 0 until AriaChannels) {
          val j = b + c
          v[j] += (-om * om * (p[j] - target[j]) - 2f * ze * om * v[j]) * h
          p[j] += v[j] * h
        }
        if (p[b + AriaHalfW] < 0f) p[b + AriaHalfW] = 0f
        if (p[b + AriaHalfH] < 0f) p[b + AriaHalfH] = 0f
        // Una goccia non è mai squadrata: il raggio è sempre il mezzo lato corto. Con una molla sua, in un passaggio fra
        // una capsula larga e una alta il raggio arrivava dopo i lati, e per qualche fotogramma il pezzo aveva gli angoli.
        p[b + AriaRadius] = min(p[b + AriaHalfW], p[b + AriaHalfH])
        v[b + AriaRadius] = 0f
        if (p[b + AriaLight] < 0f) p[b + AriaLight] = 0f
      }
      val a = 1f - exp(-h * 7f)
      // Lo scossone decide lui il bordo, istante per istante; negli altri stati l'onda insegue il suo bersaglio.
      val aw = if (waveDirect) 1f else a
      wave2 += (goalWave2 - wave2) * aw
      wave3 += (goalWave3 - wave3) * aw
      wave4 += (goalWave4 - wave4) * aw
      error += (goalError - error) * a
      glow += (goalGlow - glow) * a
      tint += (goalTint - tint) * a
      white += (goalWhite - white) * a
      if (lumAge < LumSeconds) {
        // Il lato sfuma anche in una Perla nella posa ferma: è un colore che cambia, non un pezzo che si muove.
        lumAge = min(LumSeconds, lumAge + h)
        lum = lerp(lumFrom, backdrop, smooth(lumAge / LumSeconds))
      }
      if (!still) flow += flowSpeed * h
    }
  }

  /**
   * Vero quando i pezzi sono arrivati e niente li sta per muovere: chi anima può smettere di chiedere fotogrammi. Mai
   * vero mentre lavora (ascolto, pensa, strumenti, risponde) e mentre respira da grande.
   */
  fun settled(): Boolean {
    if (turning) return false
    if (!still && movesByItself()) return false
    if (sinceChange < SoftSeconds) return false
    for (j in p.indices) {
      if (abs(p[j] - target[j]) > 0.002f || abs(v[j]) > 0.02f) return false
    }
    return abs(error - goalError) < 0.01f && abs(glow - goalGlow) < 0.01f && abs(tint - goalTint) < 0.01f &&
      abs(white - goalWhite) < 0.01f &&
      abs(wave2 - goalWave2) < 0.0005f && abs(wave3 - goalWave3) < 0.0005f && abs(wave4 - goalWave4) < 0.0005f
  }

  /**
   * Fra quanti secondi i bersagli si muoveranno di nuovo da soli, a Perla ferma: a riposo il prossimo gesto, negli stati
   * finiti mai ([Float.POSITIVE_INFINITY]). Zero se si stanno già muovendo.
   */
  fun quietSeconds(): Float {
    if (still) return Float.POSITIVE_INFINITY
    if (movesByItself()) return 0f
    return when (state) {
      FluidAriaState.Idle -> {
        val u = time - floor(time / IdleGestureEvery) * IdleGestureEvery
        IdleGestureEvery - IdleGestureSeconds - u
      }
      FluidAriaState.Done -> untilWindow(sinceChange - doneOut() - DoneFirstSignal, DoneSignalEvery)
      FluidAriaState.Error -> untilWindow(sinceChange - ErrorSettleSeconds, ErrorNodEvery)
      else -> Float.POSITIVE_INFINITY
    }
  }

  /**
   * Fra quanto comincia la prossima finestra di un segnale che torna ogni [every] secondi, [since] secondi dopo il primo;
   * dopo l'ultima delle [SignalRepeats] volte, mai più.
   */
  private fun untilWindow(since: Float, every: Float): Float {
    if (since < 0f) return -since
    val next = floor(since / every) + 1f
    return if (next >= SignalRepeats) Float.POSITIVE_INFINITY else next * every - since
  }

  /**
   * Vero mentre c'è solo il respiro (a riposo, dove la Perla respira; in «finito» solo da grande; niente gesto, niente
   * passaggio in corso): un moto lento e di poco più di un pixel, a cui bastano trenta fotogrammi al secondo.
   */
  fun calm(): Boolean {
    // Mentre il lato sfuma i fotogrammi servono tutti: tre decimi di secondo a trenta al secondo si vedrebbero a scalini.
    if (still || !breathing || turning) return false
    return when (state) {
      FluidAriaState.Idle -> sinceChange > CalmAfterSeconds && idleGesturePhase() <= 0f && !cueing
      // Finito, da grande: fra un cerchio e l'altro restano il respiro e la piccola che pulsa.
      FluidAriaState.Done -> doneBreathing && sinceChange > doneOut() + CalmAfterSeconds && doneSignal() < 0f
      else -> false
    }
  }

  /** Il tempo passa senza disegnare ([seconds] dormiti fra un gesto e l'altro): i pezzi erano fermi e lo restano. */
  fun sleep(seconds: Float) {
    if (still || seconds <= 0f) return
    time += seconds
    stateTime += seconds
    sinceChange += seconds
  }

  private fun movesByItself(): Boolean = when (state) {
    FluidAriaState.Listening, FluidAriaState.Thinking, FluidAriaState.Answering -> true
    FluidAriaState.UsingTools -> !queued
    FluidAriaState.Idle -> breathing || idleGesturePhase() > 0f || cueing
    // Finito: l'arrivo, poi (da grande) il respiro; da media e da piccola solo il segnale che torna ogni tanto.
    FluidAriaState.Done -> doneBreathing || sinceChange < doneOut() + DoneFirstSignal || doneSignal() >= 0f
    // Errore: lo scossone, poi un piccolo no ogni tanto.
    FluidAriaState.Error -> sinceChange < ErrorSettleSeconds || errorNod() >= 0f
  }

  /** A che secondo, dopo il cambio di stato, la piccola esce accesa: dopo che l'ultima goccia è tornata e il rimbalzo. */
  private fun doneOut(): Float = DoneFirstReturn + awayCount * DoneReturnEvery + 0.4f

  /**
   * Il segnale di «c'è una risposta», da 0 a 1 lungo la sua finestra, o meno uno fuori: un cerchio che parte dalla
   * piccola (da media e da grande), un battito della piccola (da piccola). Torna ogni [DoneSignalEvery] secondi,
   * [SignalRepeats] volte in tutto: poi la Perla resta com'è, con la piccola accesa, e non chiede più fotogrammi.
   */
  private fun doneSignal(): Float {
    val since = sinceChange - doneOut() - DoneFirstSignal
    if (since < 0f || since >= SignalRepeats * DoneSignalEvery) return -1f
    val f = (since - floor(since / DoneSignalEvery) * DoneSignalEvery) / DoneSignalEvery
    val window = if (size == AriaPearlSize.Small) DoneBeatShare else DoneRingShare
    return if (f < window) f / window else -1f
  }

  /**
   * Il piccolo no dell'errore, da 0 a 1 lungo la sua finestra, o meno uno fuori. Torna ogni [ErrorNodEvery] secondi,
   * [SignalRepeats] volte in tutto: poi la Perla resta rossa e a testa bassa, ferma.
   */
  private fun errorNod(): Float {
    val since = sinceChange - ErrorSettleSeconds
    if (since < 0f || since >= SignalRepeats * ErrorNodEvery) return -1f
    val f = (since - floor(since / ErrorNodEvery) * ErrorNodEvery) / ErrorNodEvery
    return if (f < ErrorNodShare) f / ErrorNodShare else -1f
  }

  /** Quanto è dentro il gesto a riposo, in secondi dall'inizio; zero o meno fuori dal gesto. */
  private fun idleGesturePhase(): Float {
    val u = time - floor(time / IdleGestureEvery) * IdleGestureEvery
    return u - (IdleGestureEvery - IdleGestureSeconds)
  }

  // ------------------------------------------------------------------------------------------------ i bersagli

  private fun targets() {
    for (i in 0 until AriaPieces) {
      used[i] = false
      jumps[i] = false
      stiffness[i] = 0f
      damping[i] = 0f
      val b = i * AriaChannels
      target[b + AriaBlend] = AriaDefaultBlend
      target[b + AriaHole] = AriaNoHole
      target[b + AriaLight] = 0f
      target[b + AriaRotation] = 0f
    }
    goalWave2 = 0f
    goalWave3 = 0f
    goalWave4 = 0f
    goalError = 0f
    goalGlow = 0.5f
    goalWhite = 0f
    goalTint = when (size) {
      AriaPearlSize.Small -> 0.74f
      AriaPearlSize.Medium -> 0.64f
      AriaPearlSize.Large -> 0.52f
    }
    flowSpeed = 0.2f
    shake = 0f
    waveDirect = false
    val small = size == AriaPearlSize.Small
    if (still) {
      // La posa ferma: un istante scelto per stato, quello in cui la sagoma si legge meglio.
      val t = StillTime
      phases(t)
      bands[0] = 0.5f; bands[1] = 0.85f; bands[2] = 0.65f; bands[3] = 0.95f; bands[4] = 0.45f
      pose(t = t, tt = stillStateTime(state), since = SettledAge, voice = 0.62f, small = small, moving = false)
    } else {
      phases(time)
      for (i in 0 until 5) {
        val wobble = 0.6f + 0.4f * sin(voiceTime * (7f + i * 1.7f) + i * 2.1f)
        bands[i] = clamp01(level * wobble)
      }
      pose(t = time, tt = stateTime, since = sinceChange, voice = level, small = small, moving = true)
    }
    // Chi non serve rientra nel primo pezzo: stesso centro, taglia zero.
    for (i in 0 until AriaPieces) {
      if (used[i]) continue
      val b = i * AriaChannels
      target[b + AriaX] = target[AriaX]
      target[b + AriaY] = target[AriaY]
      target[b + AriaHalfW] = 0f
      target[b + AriaHalfH] = 0f
      target[b + AriaRadius] = 0f
    }
  }

  private fun phases(t: Float) {
    phase2 = t * 0.7f
    phase3 = -t * 0.9f
    phase4 = t * 1.1f
  }

  private fun pose(t: Float, tt: Float, since: Float, voice: Float, small: Boolean, moving: Boolean) {
    when (state) {
      FluidAriaState.Idle -> idle(t, small, moving)
      FluidAriaState.Listening -> listening(voice, small)
      FluidAriaState.Thinking -> thinking(t, tt, small)
      FluidAriaState.UsingTools -> if (queued) {
        circle(0, -0.56f, 0f, 0.22f)
        circle(1, 0f, 0f, 0.22f)
        circle(2, 0.56f, 0f, 0.22f)
      } else usingTools(tt, small)
      FluidAriaState.Answering -> answering(tt, small)
      FluidAriaState.Done -> done(t, since, small, moving)
      FluidAriaState.Error -> failed(since, small, moving)
    }
  }

  /**
   * A riposo, «Compagna»: la grande respira, la piccola le galleggia accanto in alto a destra. Ogni [IdleGestureEvery]
   * secondi un gesto, a turno: batte le ciglia (si schiaccia un attimo), le batte due volte, la piccola si tuffa nella
   * grande e riesce, uno sguardo in su.
   */
  private fun idle(t: Float, small: Boolean, moving: Boolean) {
    val breath = if (breathing && moving) 1f else 0f
    val bigR = 0.60f + 0.014f * breath * sin(t * 1.35f)
    var bx = -0.14f
    var by = 0.14f
    var hx = bigR
    var hy = bigR
    var angle = -QuarterPi
    var r = if (small) 0.235f else 0.2f
    var dive = false
    if (moving) {
      val cycle = floor(t / IdleGestureEvery).toInt()
      val kind = (((cycle + seed) % 4) + 4) % 4
      val q = idleGesturePhase()
      if (q > 0f) {
        if ((kind == 0 || kind == 2) && q < 0.13f) { hy = bigR * 0.82f; hx = bigR * 1.05f }
        if (kind == 2 && q > 0.38f && q < 0.5f) { hy = bigR * 0.82f; hx = bigR * 1.05f }
        if (kind == 1 && q < 0.5f) dive = true
        if (kind == 3) {
          val g = hump(q / 1.4f)
          angle -= 0.6f * g
          bx += 0.03f * g
          by -= 0.03f * g
        }
      }
      // F9.16d · Il tuffo chiesto da fuori prende il posto del gesto del turno, se cadono insieme.
      if (cueing) dive = true
    }
    var sx = bx + cos(angle) * IdleCompanionReach + 0.02f * breath * sin(t * 0.83f + 1f)
    var sy = by + sin(angle) * IdleCompanionReach + 0.028f * breath * sin(t * 0.61f)
    if (dive) {
      sx = bx + 0.3f
      sy = by - 0.3f
      r = 0.16f
      hx = bigR + 0.035f
      hy = hx
    }
    pill(0, bx, by, hx, hy)
    circle(1, sx, sy, r)
    goalWave2 = 0.007f
    goalWave3 = 0.004f
    flowSpeed = 0.22f
    goalGlow = 0.5f
  }

  /**
   * Ascolta, «Colonne»: la goccia si divide in cinque colonne (tre da piccola) che salgono con la voce, più alte al
   * centro. Nel silenzio si riavvicinano e si fondono in una pastiglia sola.
   */
  private fun listening(voice: Float, small: Boolean) {
    val open = min(1f, voice * 2.4f + 0.12f)
    if (small) {
      val pitch = lerp(0.36f, 0.53f, open)
      column(2, -pitch, 0.17f, 0.8f * bands[1])
      column(0, 0f, 0.17f, 1f * bands[2])
      column(1, pitch, 0.17f, 0.75f * bands[3])
    } else {
      val pitch = lerp(0.225f, 0.335f, open)
      column(2, -2f * pitch, 0.118f, 0.55f * bands[0])
      column(3, -pitch, 0.118f, 0.85f * bands[1])
      column(0, 0f, 0.118f, 1f * bands[2])
      column(4, pitch, 0.118f, 0.8f * bands[3])
      column(1, 2f * pitch, 0.118f, 0.5f * bands[4])
    }
    flowSpeed = 0.4f
    goalGlow = 0.45f + 0.4f * voice
  }

  private fun column(i: Int, x: Float, halfW: Float, lift: Float) {
    pill(i, x, 0f, halfW, halfW + 0.05f + 0.6f * lift, blend = 0.07f)
    stiffness[i] = 36f
    damping[i] = 0.72f
  }

  /**
   * Pensa, «Orbita»: la grande si stringe e tre gocce (due da piccola) le girano attorno, ognuna col suo passo: si
   * toccano, si fondono, si staccano.
   */
  private fun thinking(t: Float, tt: Float, small: Boolean) {
    circle(0, 0f, 0f, 0.4f + 0.012f * sin(t * 2.3f))
    if (small) {
      moon(1, tt, 2.5f, 0.68f, 0.21f, 0f)
      moon(2, tt, -1.8f, 0.7f, 0.16f, 2.4f)
    } else {
      moon(1, tt, 2.5f, 0.72f, 0.17f, 0f)
      moon(2, tt, -1.8f, 0.78f, 0.125f, 2.2f)
      moon(3, tt, 3.3f, 0.66f, 0.095f, 4.1f)
    }
    flowSpeed = 0.9f
    goalGlow = 0.75f
  }

  private fun moon(i: Int, tt: Float, speed: Float, orbit: Float, r: Float, start: Float) {
    val a = speed * tt + start
    circle(i, cos(a) * orbit, sin(a) * orbit * 0.94f, r, blend = 0.2f)
    stiffness[i] = 30f
    damping[i] = 0.8f
  }

  /**
   * Usa strumenti, «Squadra»: tre gocce attorno al centro lavorano a turno (una si gonfia e si accende, poi la
   * successiva); la piccola fa la spola e riporta al centro quello che trovano. Da piccola la spola non c'è.
   */
  private fun usingTools(tt: Float, small: Boolean) {
    val turn = floor(tt / ToolsTurnSeconds)
    val u = tt / ToolsTurnSeconds - turn
    val active = turn.toInt() % 3
    val cy = 0.13f
    circle(0, 0f, cy, if (small) 0.2f else 0.19f)
    var wx = 0f
    var wy = 0f
    for (i in 0 until 3) {
      val angle = when (i) { 0 -> -HalfPi; 1 -> Pi / 6f; else -> Pi * 5f / 6f }
      val swell = if (i == active) hump(u) else 0f
      val reach = 0.52f + 0.1f * swell
      val x = cos(angle) * reach
      val y = cy + sin(angle) * reach
      val piece = 2 + i
      circle(piece, x, y, (if (small) 0.29f else 0.265f) + 0.035f * swell, blend = 0.17f)
      target[piece * AriaChannels + AriaLight] = 0.55f * swell
      stiffness[piece] = 28f
      if (i == active) { wx = x; wy = y }
    }
    if (!small) {
      val go = if (u < 0.5f) easeInOut(u / 0.5f) else 1f - easeInOut((u - 0.5f) / 0.5f)
      circle(1, lerp(0f, wx, go * 0.62f), lerp(cy, wy, go * 0.62f), 0.12f, blend = 0.14f)
      target[1 * AriaChannels + AriaLight] = 0.7f
      stiffness[1] = 34f
      damping[1] = 0.8f
    }
    flowSpeed = 0.6f
    goalGlow = 0.6f
  }

  /**
   * Risponde, «Righe»: la goccia si versa in righe di testo che si scrivono da sinistra a destra e salgono, come una
   * pagina che scorre. La piccola è la punta della penna, accesa.
   */
  private fun answering(tt: Float, small: Boolean) {
    val line = floor(tt / AnsweringLineSeconds).toInt()
    val f = tt / AnsweringLineSeconds - line
    val left = -0.78f
    val halfH = if (small) 0.17f else 0.145f
    var penX = left
    var penY = -0.5f
    for (j in line - 3..line) {
      if (j < 0) continue
      val piece = when (j % 4) { 0 -> 0; 1 -> 2; 2 -> 3; else -> 4 }
      val place = j - max(0, line - 2)
      var length = when (j % 7) { 0 -> 1f; 1 -> 0.84f; 2 -> 0.6f; 3 -> 0.95f; 4 -> 0.72f; 5 -> 1f; else -> 0.52f } * 1.5f
      val y = if (place < 0) -0.84f else -0.5f + 0.5f * place
      var h = halfH
      if (j == line) {
        length *= easeInOut(min(1f, f / 0.8f))
        penX = left + max(length, 2f * halfH) - halfH
        penY = y
      }
      if (place < 0) { length = 0f; h = 0f }
      pill(piece, left + max(length, 2f * h) / 2f, y, max(length / 2f, h), h, blend = 0.05f)
      stiffness[piece] = 26f
      damping[piece] = 0.85f
      if (rows[piece] != j) {
        rows[piece] = j
        jumps[piece] = true
      }
    }
    circle(1, penX + 0.02f, penY, if (small) 0.2f else 0.185f, blend = 0.12f)
    target[1 * AriaChannels + AriaLight] = 0.8f
    stiffness[1] = 30f
    damping[1] = 0.8f
    flowSpeed = 0.7f
    goalGlow = 0.7f
  }

  /**
   * Finito, «Ritorno» (scelta di Alessio del 29 novembre, secondo giro): le gocce che erano fuori tornano a casa una
   * alla volta, e a ogni arrivo la grande si gonfia e fa un lampo. Tornata intera fa un piccolo rimbalzo, come chi è
   * soddisfatto; la piccola esce per ultima e **resta accesa**. Poi, ogni [DoneSignalEvery] secondi, un segnale: «c'è
   * una risposta». Il segnale torna [SignalRepeats] volte e poi smette (nel prototipo non smetteva): una risposta può
   * restare non letta per minuti, e un segno che si muove per sempre terrebbe sveglia la Perla per niente. Resta la
   * piccola accesa, che lo dice da ferma.
   *
   * **Da piccola** (20–24 dp) il prototipo era troppo vicino al riposo: il cerchio che parte dalla piccola a quella
   * misura non si vede. I ritocchi, solo per la taglia piccola: la piccola è più grossa e accesa del tutto; quando esce
   * tutta la Perla fa un lampo netto; e al posto del cerchio la piccola **batte** (si gonfia, e la Perla si accende un
   * poco). Fra un battito e l'altro è ferma: non costa niente.
   */
  private fun done(t: Float, since: Float, small: Boolean, moving: Boolean) {
    val n = if (moving) awayCount else 0
    var arrived = 0
    var bump = 0f
    for (k in 0 until n) {
      val piece = away[k]
      val at = DoneFirstReturn + k * DoneReturnEvery
      if (since < at) {
        // Chi non è ancora partito aspetta dov'era, un filo più vicino.
        val h = piece * HomeChannels
        val b = piece * AriaChannels
        target[b + AriaX] = home[h] * 0.92f
        target[b + AriaY] = home[h + 1] * 0.92f
        target[b + AriaHalfW] = home[h + 2]
        target[b + AriaHalfH] = home[h + 3]
        target[b + AriaRadius] = home[h + 4]
        target[b + AriaRotation] = home[h + 5]
        target[b + AriaBlend] = 0.14f
        target[b + AriaLight] = 0.3f
        used[piece] = true
      } else {
        arrived++
        bump += hump((since - at) / 0.26f)
      }
    }
    val whole = DoneFirstReturn + n * DoneReturnEvery + 0.1f
    val out = whole + 0.3f
    val breath = if (doneBreathing && moving) 1f else 0f
    val settle = smooth((since - out + 0.12f) / 0.5f)
    // Da piccola, una volta a posto, la grande è un po' più piccola e più in basso a sinistra: lascia il posto
    // all'anello della goccia piccola, che non la deve toccare.
    val rest = if (small) lerp(1f, DoneSmallBig / 0.6f, settle) else 1f
    val radius = (lerp(0.6f - 0.045f * n, 0.6f, if (n > 0) arrived.toFloat() / n else 1f) + 0.05f * bump +
      (if (since > out) 0.012f * breath * sin(t * 1.35f) else 0f)) * rest
    var hx = radius
    var hy = radius
    // Il rimbalzo di chi è soddisfatto.
    if (since > whole && since < whole + 0.13f) { hx = radius * 1.1f; hy = radius * 0.88f }
    else if (since >= whole + 0.13f && since < whole + 0.26f) { hx = radius * 0.95f; hy = radius * 1.06f }
    val home = if (small) DoneSmallBigAway else 0.14f
    val bx = lerp(0f, -home, settle)
    val by = lerp(0.03f, home, settle)
    pill(0, bx, by, hx, hy)
    stiffness[0] = 19f
    damping[0] = 0.5f
    var glowBig = 0.3f * bump
    if (since > out) {
      val sx = 0.6f + 0.02f * breath * sin(t * 0.83f + 1f)
      val sy = -0.6f + 0.028f * breath * sin(t * 0.61f)
      val signal = if (moving) doneSignal() else -1f
      if (small) {
        // F9.15c (scelta di Alessio del 30 novembre): da piccola «finito» è un segno che si legge **da fermo**, anche
        // con «Riduci movimento»: la goccia piccola bianca piena, con un anello fermo attorno. In F9.15 era la goccia
        // del riposo un po' più grossa e più chiara, e da sola, nel tasto di una pagina, si leggeva come il riposo.
        // Il battito resta dove c'è movimento: la goccia e l'anello pulsano insieme, tre volte.
        val beat = if (signal >= 0f) hump(signal) else 0f
        val dx = sx - 0.6f + DoneSmallDotAway
        val dy = sy + 0.6f - DoneSmallDotAway
        circle(1, dx, dy, DoneSmallDot + 0.04f * beat)
        target[1 * AriaChannels + AriaLight] = 1f
        goalWhite = 1f
        // L'anello nasce dalla goccia quando lei esce, e poi sta. Finché non ha spessore il foro è più largo del pezzo:
        // non si vede.
        val grow = if (moving) easeOut(clamp01((since - out) / DoneSmallRingSeconds)) else 1f
        val outer = lerp(DoneSmallDot, DoneSmallRing, grow) + 0.05f * beat
        circle(5, dx, dy, outer, blend = 0.03f)
        target[5 * AriaChannels + AriaHole] = outer - DoneSmallRingWidth * grow + 0.015f * (1f - grow)
        stiffness[5] = 60f
        damping[5] = 1f
        jumps[5] = true
        // Il lampo netto all'uscita, e a ogni battito un lampo più leggero.
        glowBig += (if (moving) 0.9f * exp(-(since - out) * 3.5f) else 0f) + 0.28f * beat
      } else {
        circle(1, sx, sy, 0.2f)
        target[1 * AriaChannels + AriaLight] = 0.82f + 0.15f * (if (breath > 0f) sin(t * 2.2f) else 0.9f)
        // Il cerchio che parte dalla piccola. Fuori dalla sua finestra resta lì, senza spessore (il foro è più largo
        // del pezzo): non si vede, e non deve attraversare la goccia per tornare.
        if (signal >= 0f) {
          val o = easeOut(signal)
          val ring = lerp(0.2f, 0.52f, o)
          circle(5, sx, sy, ring, blend = 0.03f)
          target[5 * AriaChannels + AriaHole] = ring - lerp(0.055f, 0f, o)
        } else {
          circle(5, sx, sy, 0.2f, blend = 0.03f)
          target[5 * AriaChannels + AriaHole] = 0.215f
        }
        stiffness[5] = 60f
        damping[5] = 1f
        jumps[5] = true
      }
      stiffness[1] = 15f
      damping[1] = 0.4f
    } else {
      circle(1, bx + 0.12f, by - 0.12f, 0.13f, blend = 0.1f)
    }
    target[AriaLight] = glowBig
    flowSpeed = 0.3f
    goalGlow = 0.6f + 0.5f * bump
  }

  /**
   * Errore, «Scossone» (scelta di Alessio del 29 novembre, secondo giro): fa di no, forte, come gelatina, e si allunga
   * di lato mentre si scuote; la piccola resta indietro e scivola in basso. Poi torna intera, ma **a testa bassa e
   * rossa**; ogni [ErrorNodEvery] secondi un altro piccolo no, [SignalRepeats] volte in tutto (nel prototipo per
   * sempre), poi ferma.
   */
  private fun failed(since: Float, small: Boolean, moving: Boolean) {
    val nod = if (moving) errorNod() else -1f
    val again = if (nod >= 0f) 0.05f * sin(nod * TwoPi * 2f) * hump(nod) else 0f
    val swing = (if (moving) 0.17f * exp(-since * 3f) * sin(since * 27f) else 0f) + again
    val down = smooth((since - 0.5f) / 0.55f)
    shake = swing
    goalWave2 = min(0.075f, abs(swing) * 0.45f)
    phase2 = Pi
    waveDirect = true
    val bx = -0.14f
    val by = lerp(0.14f, 0.2f, down)
    pill(0, bx, by, 0.6f * lerp(1f, 1.035f, down), 0.6f * lerp(1f, 0.945f, down))
    stiffness[0] = 18f
    damping[0] = 0.5f
    val lag = (if (moving) 0.3f * exp(-since * 2.4f) * sin(since * 27f - 1.3f) else 0f) + again * 2.2f
    val angle = lerp(-QuarterPi, 0.62f, down)
    val reach = lerp(IdleCompanionReach, 0.93f, down)
    circle(1, bx + cos(angle) * reach - lag, by + sin(angle) * reach, if (small) 0.225f else 0.19f, blend = 0.2f)
    stiffness[1] = 22f
    damping[1] = 0.45f
    goalError = 1f
    flowSpeed = 0.05f
    goalGlow = 0.2f
    goalTint += 0.12f
  }

  private fun circle(i: Int, x: Float, y: Float, r: Float, blend: Float = AriaDefaultBlend) {
    pill(i, x, y, r, r, blend = blend)
  }

  private fun pill(i: Int, x: Float, y: Float, halfW: Float, halfH: Float, rotation: Float = 0f, blend: Float = AriaDefaultBlend) {
    val b = i * AriaChannels
    target[b + AriaX] = x
    target[b + AriaY] = y
    target[b + AriaHalfW] = halfW
    target[b + AriaHalfH] = halfH
    target[b + AriaRadius] = min(halfW, halfH)
    target[b + AriaRotation] = rotation
    target[b + AriaBlend] = blend
    used[i] = true
  }

  // ------------------------------------------------------------------------------------------------ la forma, sul JVM

  /**
   * La distanza con segno dal bordo della Perla nel punto ([x], [y]), in unità: negativa dentro. È lo stesso campo dello
   * shader (stessi pezzi, stessa fusione), per le prove e per il riquadro da disegnare. Non conta l'onda del bordo, che
   * sposta il contorno di meno di un centesimo di unità.
   */
  fun distance(x: Float, y: Float): Float {
    var d = 1.0e5f
    for (i in 0 until AriaPieces) {
      val b = i * AriaChannels
      val hx = p[b + AriaHalfW]
      val hy = p[b + AriaHalfH]
      val mh = min(hx, hy)
      if (mh < MinPiece) continue
      val r = min(p[b + AriaRadius], mh)
      val qx = x - p[b + AriaX]
      val qy = y - p[b + AriaY]
      val c = cos(p[b + AriaRotation])
      val s = sin(p[b + AriaRotation])
      val lx = c * qx + s * qy
      val ly = -s * qx + c * qy
      val ax = abs(lx) - (hx - r)
      val ay = abs(ly) - (hy - r)
      val ox = max(ax, 0f)
      val oy = max(ay, 0f)
      var sd = sqrt(ox * ox + oy * oy) + min(max(ax, ay), 0f) - r
      val hole = p[b + AriaHole]
      if (hole > -mh) {
        val inner = -(sd + mh - hole)
        val hh = clamp01(0.5f + 0.5f * (inner - sd) / 0.05f)
        sd = lerp(sd, inner, hh) + 0.05f * hh * (1f - hh)
      }
      val k = max(p[b + AriaBlend], 1.0e-4f)
      val h = clamp01(0.5f + 0.5f * (sd - d) / k)
      d = lerp(sd, d, h) - k * h * (1f - h)
    }
    return d
  }

  /**
   * Il riquadro dei pezzi visibili in [out] (sinistra, alto, destra, basso, in unità), allargato del ponte di fusione.
   * Falso se non c'è nessun pezzo. Serve a disegnare solo dove la Perla c'è: di solito metà del quadrato.
   */
  fun bounds(out: FloatArray): Boolean {
    var l = Float.POSITIVE_INFINITY
    var t = Float.POSITIVE_INFINITY
    var r = Float.NEGATIVE_INFINITY
    var bt = Float.NEGATIVE_INFINITY
    for (i in 0 until AriaPieces) {
      val b = i * AriaChannels
      val hx = p[b + AriaHalfW]
      val hy = p[b + AriaHalfH]
      if (min(hx, hy) < MinPiece) continue
      val c = abs(cos(p[b + AriaRotation]))
      val s = abs(sin(p[b + AriaRotation]))
      val ex = c * hx + s * hy
      val ey = s * hx + c * hy
      val x = p[b + AriaX] + shake
      val y = p[b + AriaY]
      l = min(l, x - ex)
      t = min(t, y - ey)
      r = max(r, x + ex)
      bt = max(bt, y + ey)
    }
    if (l > r) return false
    out[0] = l - BoundsPad
    out[1] = t - BoundsPad
    out[2] = r + BoundsPad
    out[3] = bt + BoundsPad
    return true
  }

  /** Quanti pezzi si vedono adesso. */
  fun visiblePieces(): Int {
    var n = 0
    for (i in 0 until AriaPieces) {
      val b = i * AriaChannels
      if (min(p[b + AriaHalfW], p[b + AriaHalfH]) >= MinPiece) n++
    }
    return n
  }

  /** Quanti pezzi vuole la posa verso cui si va (dopo l'ultimo [step] o [snap]). */
  fun wantedPieces(): Int {
    var n = 0
    for (i in 0 until AriaPieces) if (used[i]) n++
    return n
  }

  companion object {
    /** Il passo delle molle. */
    const val SubStep: Float = 1f / 240f

    /** Sotto questo mezzo lato un pezzo non si disegna: lo shader lo salta. */
    const val MinPiece: Float = 0.004f

    /** Ogni quanto arriva un gesto a riposo (il ritmo «normale» scelto da Alessio). */
    const val IdleGestureEvery: Float = 6.5f

    /** Quanto dura la finestra del gesto, alla fine di ogni giro. */
    const val IdleGestureSeconds: Float = 1.5f

    /** F9.16d · Quanto dura il tuffo chiesto da fuori: quanto quello del turno (mezzo secondo dentro, poi riesce). */
    const val CueSeconds: Float = 0.5f

    /** Per quanto, dopo un cambio di stato, le molle sono più morbide. */
    const val SoftSeconds: Float = 0.55f

    /** «Finito»: quando parte la prima goccia che torna, e ogni quanto la successiva. */
    const val DoneFirstReturn: Float = 0.14f
    const val DoneReturnEvery: Float = 0.14f

    /** «Finito»: quanto dopo l'uscita della piccola parte il primo segnale, e ogni quanto torna. */
    const val DoneFirstSignal: Float = 0.3f
    const val DoneSignalEvery: Float = 2.6f

    /** «Finito»: quanta parte del giro dura il cerchio (da media e da grande) e quanta il battito (da piccola). */
    const val DoneRingShare: Float = 0.36f
    const val DoneBeatShare: Float = 0.2f

    /**
     * «Finito» da piccola (F9.15c), in unità (mezzo lato del segno): il raggio della goccia piccola bianca, il raggio
     * esterno e lo spessore dell'anello fermo attorno, quanto la goccia sta dal centro (in su e a destra), e il raggio
     * e la distanza dal centro (in giù e a sinistra) della grande, che si fa da parte. A 20 dp un'unità sono 10 dp:
     * goccia da 4 dp, un vuoto da 1 dp e un anello da 1,5 dp. Lo spessore dell'anello è quello che sul chiaro lo tiene
     * sopra 3 a 1 contro il fondo (misurato sui pixel resi: 3,9 a 24 dp, 3,3 a 20 dp; con 0,12 erano 3,0 e 2,7).
     */
    const val DoneSmallDot: Float = 0.2f
    const val DoneSmallRing: Float = 0.45f
    const val DoneSmallRingWidth: Float = 0.15f
    const val DoneSmallDotAway: Float = 0.5f
    const val DoneSmallBig: Float = 0.52f
    const val DoneSmallBigAway: Float = 0.26f

    /** In quanto l'anello di «finito» da piccola nasce dalla goccia, quando c'è movimento. */
    const val DoneSmallRingSeconds: Float = 0.4f

    /** «Errore»: dopo quanto lo scossone è finito, ogni quanto torna il piccolo no, e quanta parte del giro dura. */
    const val ErrorSettleSeconds: Float = 2.4f
    const val ErrorNodEvery: Float = 3.2f
    const val ErrorNodShare: Float = 0.14f

    /**
     * Quante volte torna il segnale di «finito» e il piccolo no di «errore», prima che la Perla si fermi. Nel prototipo
     * tornano per sempre; qui tre volte (una decina di secondi), perché da ferma la Perla non deve costare niente.
     */
    const val SignalRepeats: Int = 3

    private const val HomeChannels = 6

    /** Dopo quanto dall'ultimo cambio di stato il riposo è «calmo»: il passaggio è finito, resta il respiro. */
    const val CalmAfterSeconds: Float = 1.5f

    /**
     * In quanto il lato della goccia ([lum]) arriva a quello nuovo quando il vetro o il tema attorno girano: tre decimi
     * di secondo, quanto ci mette il corpo di una lastra a passare da un lato all'altro (`GlassFlipTiming`, 300 ms).
     */
    const val LumSeconds: Float = 0.3f

    private const val SettledAge = 9f
    private const val StillTime = 0.6f
    private const val DefaultStiffness = 16f
    private const val SoftStiffness = 11f
    private const val DefaultDamping = 0.6f
    private const val AnsweringStart = 1.05f
    private const val AnsweringLineSeconds = 0.78f
    private const val ToolsTurnSeconds = 0.62f
    private const val IdleCompanionReach = 1.047f
    private const val BoundsPad = 0.08f
    private const val Pi = PI.toFloat()
    private const val TwoPi = (2.0 * PI).toFloat()
    private const val HalfPi = (PI / 2.0).toFloat()
    private const val QuarterPi = (PI / 4.0).toFloat()

    /** L'istante della posa ferma di ogni stato: quello in cui la sagoma si legge meglio (dal prototipo). */
    fun stillStateTime(state: FluidAriaState): Float = when (state) {
      FluidAriaState.Idle, FluidAriaState.Listening -> 1f
      FluidAriaState.Thinking -> 1.7f
      FluidAriaState.UsingTools -> 1.55f
      FluidAriaState.Answering -> 2.02f
      FluidAriaState.Done, FluidAriaState.Error -> 2f
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun clamp01(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

    private fun smooth(t: Float): Float {
      val x = clamp01(t)
      return x * x * (3f - 2f * x)
    }

    private fun easeInOut(t: Float): Float {
      val x = clamp01(t)
      return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }

    private fun easeOut(t: Float): Float = 1f - (1f - clamp01(t)).pow(3)

    /** Una gobba liscia da 0 a 1 e ritorno. */
    private fun hump(t: Float): Float {
      val s = sin(Pi * clamp01(t))
      return s * s
    }
  }
}
