package dev.antigravity.fluidengine.ui.glass.quality

/**
 * F7.26e–g · **Fin dove una GPU di fascia bassa ([GlassGpuClass.Low]) sale senza la prova dei fotogrammi.** Parte
 * Protetta ([GlassQualityPolicy.decision] d'avvio) e da lì sale **solo coi fotogrammi**. Con il vetro semplice
 * (CV-05) servono quattro minuti di moto e tre finestre buone prima di lasciare Protetto, e un livello che non regge
 * si chiude per l'intero processo ([GlassLowGpuTrial]). A profilo spento restano i trenta secondi e il freno F7.26h2.
 *
 * La storia: in F7.26e valeva [GlassOptics.Reduced] (la GPU bassa saliva alla prima posa coi soli segnali), perché a
 * 120 Hz la risalita coi fotogrammi non arrivava mai. F7.26g (review R3, D2) ha corretto la regola delle finestre sopra i
 * 60 Hz ([GlassFrameHistory]), e la risalita coi fotogrammi adesso arriva; la scelta l'ha presa l'orchestratore, il
 * 27 novembre. [GlassOptics.Reduced] qui rimette la salita coi segnali alla prima posa.
 */
internal val LowGpuSignalCeiling: GlassOptics = GlassOptics.Protected

/** CV-05 · Un solo interruttore per la ricetta semplice e il suo freno. */
private const val SimpleGlassOnLowGpu = true

/**
 * CV-05 · Fin dove una GPU bassa può ancora salire: una sola risposta per il processo, che vale per le finestre aperte e
 * per le future. La custodisce FluidGlassResources sotto lo stesso lock delle politiche.
 *
 * Ogni salita guadagnata coi fotogrammi è una prova del livello raggiunto, e la giudica la discesa misurata. Conta il
 * tempo di **movimento** passato lassù, mai l'orologio: chi sale, legge per un minuto e crolla al primo gesto ha retto
 * un istante, non un minuto.
 *  - Ha retto [ProvenNs] di moto, quanto ne chiede la salita: il livello è buono, la discesa non conta.
 *  - Prima, con due finestre cattive di fila: non regge, e non ci si riprova.
 *  - Prima, con tre ritardi di fila: può essere un inciampo (una pagina pesante che si apre). Il primo si perdona, il
 *    secondo no.
 */
internal class GlassLowGpuTrial(val enabled: Boolean = SimpleGlassOnLowGpu) {
  var ceiling = GlassOptics.Full
    private set
  val refused get() = ceiling == GlassOptics.Protected
  private val stumbles = IntArray(GlassOptics.entries.size)

  /** [level] è sceso per i fotogrammi dopo [heldNs] di movimento. */
  fun fell(level: GlassOptics, sustained: Boolean, heldNs: Long) {
    if (heldNs >= ProvenNs) stumbles[level.ordinal] = 0
    else if (sustained || ++stumbles[level.ordinal] == 2) refuse(level)
  }

  fun refuse(level: GlassOptics = GlassOptics.Reduced) { ceiling = minOf(ceiling, level.lower()) }

  companion object { const val ProvenNs = GlassFrameHistory.RecoveryNs * MaxRecoveryBrake }
}

/** Politica F7.10. Un solo proprietario serializza letture, frame ed eventi di finestra F7.11.
 * Il costruttore produce la prima [decision] anche prima che esista una finestra. I metodi
 * restituiscono il motivo solo quando cambia lo snapshot. Nessun timer, lavoro Android o lettura nel draw.
 *
 * [shaderCeiling] è il massimo della ricetta realmente utilizzabile (null = sonda ancora ignota).
 * [appCeiling] incorpora le restrizioni già risolte dal chiamante. Un livello consente una spesa,
 * non abilita una ricetta che il tier effettivo ha escluso.
 */
internal class GlassQualityPolicy(
  capacity: GlassDeviceCapacity,
  conditions: GlassConditions,
  shaderCeiling: GlassOptics?,
  appCeiling: GlassOptics,
  private val trial: GlassLowGpuTrial,
) {
  constructor(
    capacity: GlassDeviceCapacity = GlassDeviceCapacity(),
    conditions: GlassConditions = GlassConditions(),
    shaderCeiling: GlassOptics? = null,
    appCeiling: GlassOptics = GlassOptics.Full,
  ) : this(capacity, conditions, shaderCeiling, appCeiling, GlassLowGpuTrial())

  constructor() : this(GlassDeviceCapacity())

  private var device = capacity
  internal val lowGpuProfile get() = trial.enabled && device.gpu == GlassGpuClass.Low
  private val trialCeiling get() = if (lowGpuProfile) trial.ceiling else GlassOptics.Full
  private val riseBlocked get() = lowGpuProfile && decision.optics >= trial.ceiling
  private var signals = conditions
  private var technicalLimit = shaderCeiling
  private var appLimit = appCeiling
  private var lowRamSeen = capacity.lowRamDevice == true
  private var budgetDenied = false
  private val frames = GlassFrameHistory()
  private var visible = false
  private var moving = false
  private var display = -1
  private var period = 0L
  private var motionStart = 0L
  private var clock = -1L
  private var lastChange = -1L
  private var promotedAt = -1L
  private var rollbackAt = -1L
  private var retryDelayNs = 0L

  /** F7.26d, solo per la riga dei voti delle build di prova: quanti fotogrammi sono arrivati alla storia, quanti hanno votato. */
  internal val frameCalls get() = frames.calls
  internal val frameVotes get() = frames.votes
  internal fun describeFrames() = "${frames.describe()} tetto=$frameLevel moto=$moving"

  internal fun budgetRollbackAt(now: Long) = now >= 0 && rollbackAt == now
  private fun recentlyPromoted(now: Long) = promotedAt >= 0 && now - promotedAt in 0..5_000_000_000L
  internal val nextOptics get() = if (riseBlocked) decision.optics else minOf(decision.optics.higher(), technicalLimit ?: GlassOptics.Full, appLimit)
  /** Alla posa di recupero la pressione passata si toglie, se non ce n'è una nuova (vedi [publish]). */
  internal val nextMemoryProfile get() = memoryRow(memoryPressured && criticalReason() != null)

  private val validMemoryReading get() = signals.pressureThresholdBytes > 0 && signals.availableBytes >= 0 &&
    (device.totalRamBytes <= 0 || maxOf(signals.pressureThresholdBytes, signals.availableBytes) <= device.totalRamBytes)
  private val validHeap get() = signals.heapFraction in 0.0..1.0
  private val completeMemory get() = device.complete && validMemoryReading && validHeap && signals.lowMemory != null
  private val ampleMemory get() = completeMemory && signals.lowMemory == false && signals.heapFraction < 0.70 &&
    signals.availableBytes - signals.pressureThresholdBytes > signals.pressureThresholdBytes / 2
  private val cool get() = signals.thermal == GlassThermal.None || signals.thermal == GlassThermal.Light
  private fun healthy() = ampleMemory && cool && signals.powerSave == false && !budgetDenied

  private fun criticalReason(): GlassQualityReason? = when {
    signals.lowMemory == true || validMemoryReading && signals.availableBytes <= signals.pressureThresholdBytes ->
      GlassQualityReason.MemoryPressure
    validHeap && signals.heapFraction >= 0.85 -> GlassQualityReason.HeapPressure
    budgetDenied -> GlassQualityReason.VisibleBudgetDenied
    signals.thermal == GlassThermal.SevereOrWorse -> GlassQualityReason.SevereThermal
    else -> null
  }

  private var canRecover = healthy()
  private var prefetch = completeMemory && criticalReason() == null
  private fun physicalProfile() = if (lowRamSeen) GlassMemoryProfile.Protected else device.memoryCeiling

  /**
   * La riga dei tetti di memoria (F7.18). Dipende dalla **fascia del dispositivo** ([GlassDeviceCapacity.memoryCeiling]),
   * dalla pressione vera e dal tetto della sessione, **non** dal livello ottico.
   *
   * Fino a F7.17 la riga seguiva l'ottica ([level]): una cattura visibile negata portava l'ottica a Protetto, e con lei il
   * tetto del vetro da 24 o 48 MiB a 12. Il rifiuto si alimentava da solo: sul Tab S9 (8 GB, `memoryClass` 512 MiB, fascia
   * Pieno) il popover della capsula della data chiedeva 19,8 MB contro un tetto ormai di 12 MiB e non entrava mai, e il
   * pannello restava trasparente (24 novembre 2026, `limit=12582912`). Anche l'avvio Ridotto per la sola classe
   * multimediale assente o per un driver non riconosciuto dimezzava il tetto, e così un gesto con tre fotogrammi in
   * ritardo. Quelle sono ragioni per catture **più piccole** (la scala del livello, [GlassOptics.backgroundScaleCeiling]),
   * non per un tetto più basso: il tetto protegge dalla memoria che manca, e la memoria non manca.
   *
   * Restano: la fascia fisica (la RAM, l'heap e `isLowRamDevice`); la pressione critica del sistema (lowMemory,
   * disponibile sotto la soglia, heap all'85%) e la termica severa, come in F7.10, che tengono la riga Protetta fino alla
   * prossima posa di recupero ([memoryPressured]), come l'ottica; e il tetto della sessione dopo un'uscita per memoria
   * (F7.11), che arriva come [appLimit] e vale per tutta la vita della politica ([sessionMemory]).
   */
  @Suppress("UNUSED_PARAMETER")
  private fun memoryFor(level: GlassOptics): GlassMemoryProfile = memoryRow(memoryPressured)

  private fun memoryRow(pressured: Boolean): GlassMemoryProfile =
    minOf(physicalProfile(), if (pressured) GlassMemoryProfile.Protected else GlassMemoryProfile.Full, sessionMemory)

  private fun GlassOptics.memoryCeiling() = when (this) {
    GlassOptics.Full -> GlassMemoryProfile.Full
    GlassOptics.Reduced -> GlassMemoryProfile.Reduced
    GlassOptics.Protected -> GlassMemoryProfile.Protected
  }

  /** F7.18: il tetto più basso chiesto dalla sessione (l'uscita per memoria di F7.11). Scende soltanto. */
  private var sessionMemory = appCeiling.memoryCeiling()

  /** F7.18: una pressione vera (non un rifiuto visibile) ha portato la riga a Protetto; si toglie alla posa di recupero. */
  private var memoryPressured = criticalReason().let { it != null && it != GlassQualityReason.VisibleBudgetDenied }

  private fun initialOptics(): GlassOptics {
    val cold = when {
      criticalReason() != null || physicalProfile() == GlassMemoryProfile.Protected -> GlassOptics.Protected
      // F7.26: una GPU di fascia bassa (il 778G dell'A52s, le serie A) parte Protetta anche con la memoria che basta, e
      // risale coi fotogrammi (fino a [LowGpuSignalCeiling] anche coi soli segnali). Uno sconosciuto parte Ridotto.
      device.gpu == GlassGpuClass.Low -> GlassOptics.Protected
      physicalProfile() == GlassMemoryProfile.Full && device.recognizedGpuDriver && device.mediaPerformanceClass > 0 &&
        technicalLimit == GlassOptics.Full && canRecover -> GlassOptics.Full
      else -> GlassOptics.Reduced
    }
    return minOf(cold, appLimit, technicalLimit ?: GlassOptics.Full)
  }

  /**
   * F7.26, dalla review R2 (difetto 1) · **Il livello che i fotogrammi hanno concesso.** La politica scende per due
   * ragioni diverse: i fotogrammi in ritardo (la GPU non regge) e i segnali (pressione di memoria, heap, termica,
   * risparmio, un rifiuto del registro, una lettura che manca). Fino a F7.25 anche le discese da segnale risalivano solo
   * con la prova dei fotogrammi (trenta secondi di moto e tre finestre buone): in un'app che si legge e si scorre poco,
   * passata la pressione il vetro restava giù per tutta la vita della finestra.
   *
   * Questo è il tetto che vale per i fotogrammi: parte dal livello prudente del dispositivo (la fascia della memoria, la
   * GPU bassa fino a [LowGpuSignalCeiling], il Pieno solo se la GPU è riconosciuta) e si muove **solo** con i fotogrammi (scende con le discese da
   * ritardi, sale con la risalita misurata). Sotto di lui la distanza è dei segnali, e si recupera alla prima posa con i
   * segnali sani, senza chiedere altro moto ([onWindow]). Una GPU di punta ([GlassGpuClass.High]) ha il Pieno qui fin
   * dall'avvio: il suo avvio Ridotto (verdetti degli shader non ancora dati, classe multimediale assente) è prudenza da
   * segnale, non da fotogrammi.
   */
  private var frameLevel: GlassOptics = when {
    physicalProfile() == GlassMemoryProfile.Protected -> GlassOptics.Protected
    device.gpu == GlassGpuClass.Low -> LowGpuSignalCeiling
    device.gpu == GlassGpuClass.High -> GlassOptics.Full
    // Come il Pieno d'avvio, ma senza i segnali di adesso: una pressione già presente è una discesa da segnale.
    physicalProfile() == GlassMemoryProfile.Full && device.recognizedGpuDriver && device.mediaPerformanceClass > 0 &&
      technicalLimit == GlassOptics.Full -> GlassOptics.Full
    else -> GlassOptics.Reduced
  }

  /**
   * F7.26h2 · **Il freno della risalita** (review R4, D-2, la scelta A di Alessio). Sopra i 60 Hz una finestra buona
   * ammette due ritardi dell'app su 120 e una cattiva ne vuole quattro (F7.26g): un telefono fra il 2 e il 3 % di scatti
   * risaliva dopo trenta secondi, a Pieno tornava a quattro su 120 e riscendeva, ogni mezzo minuto. Se dopo una risalita
   * coi fotogrammi il vetro riscende per i fotogrammi entro [QuickFallNs], la risalita dopo vuole il doppio del tempo di
   * moto (e il doppio ancora a ogni ricaduta, fino a [MaxRecoveryBrake] volte, quattro minuti). Una risalita che regge più
   * di un minuto toglie il freno: alla posa dopo quel minuto, o alla discesa dopo. Le discese e le risalite da segnale non
   * lo toccano.
   *
   * CV-05 · Per uscire dal vetro semplice si parte sempre dal massimo, anche dopo una ricaduta: i fotogrammi buoni con
   * la ricetta economica dicono poco su quella di Ridotto. Ogni discesa misurata passa dal giudizio di [trial], che può
   * chiudere il livello in tutte le finestre, anche future. Qui il minuto del freno si conta in tempo di movimento.
   * Una discesa per memoria, calore o risparmio non chiude la prova e non ne apre una nuova: il moto già retto resta.
   */
  private var firstLowRise = true
  private var frameRiseAt = -1L
  private var recoveryBrake = 1

  /** CV-05 · Il movimento misurato a un livello, da quando ci si è saliti coi fotogrammi. -1: nessuna prova aperta. */
  private var reducedHeldNs = -1L
  private var fullHeldNs = -1L
  private var frameRiseMotion = 0L

  init { updateRecoveryTime() }

  private fun updateRecoveryTime() {
    val brake = if (lowGpuProfile && firstLowRise && frameLevel == GlassOptics.Protected) MaxRecoveryBrake else recoveryBrake
    frames.recoveryNs = GlassFrameHistory.RecoveryNs * brake
  }

  /** Una risalita coi fotogrammi che ha retto più di [QuickFallNs] toglie il freno, anche senza una discesa. */
  private fun releaseBrake(nowNs: Long) {
    if (recoveryBrake == 1 || frameRiseAt < 0 || sinceRise(nowNs) <= QuickFallNs) return
    recoveryBrake = 1
    updateRecoveryTime()
  }

  private fun sinceRise(nowNs: Long) = if (lowGpuProfile) frames.motionNs - frameRiseMotion else nowNs - frameRiseAt

  private fun brakeOnFall(reason: GlassQualityReason) {
    if (lowGpuProfile) {
      val level = decision.optics
      val held = if (level == GlassOptics.Full) fullHeldNs else reducedHeldNs
      // Un livello mai guadagnato coi fotogrammi (l'avvio prima di riconoscere la GPU) non era una prova.
      if (held >= 0) trial.fell(level, reason == GlassQualityReason.TwoBadWindows, held)
      fullHeldNs = -1L
      if (level == GlassOptics.Reduced) {
        reducedHeldNs = -1L
        firstLowRise = true
      }
    }
    if (frameRiseAt < 0) return
    recoveryBrake = if (sinceRise(clock) <= QuickFallNs) minOf(MaxRecoveryBrake, recoveryBrake * 2) else 1
    frameRiseAt = -1L
  }

  /** Il livello più alto che i segnali di adesso lascerebbero, sotto il tetto dei fotogrammi e i tetti tecnici. */
  private val signalCeiling get() = minOf(minOf(frameLevel, trialCeiling), technicalLimit ?: GlassOptics.Full, appLimit)

  /** Una discesa da segnale aspetta ancora la risalita: un livello sotto il tetto, la riga in pressione, il prefetch fermo. */
  private val signalPending get() = decision.optics < signalCeiling || memoryPressured || !prefetch

  var decision: GlassQualityDecision = initialOptics().let {
    GlassQualityDecision(it, memoryFor(it), device.heapReferenceBytes, prefetch)
  }
    private set
  val peakDeadlineOverrunNs get() = frames.peakOverrunNs

  /** Una nuova lettura Android può riaprire la risalita. Il veto del lettore ha un rilascio esplicito. */
  internal val needsRecoveryReading: Boolean
    get() = !budgetDenied && (!prefetch || memoryPressured ||
      (!riseBlocked && decision.optics < minOf(technicalLimit ?: GlassOptics.Full, appLimit)))

  /** Unica base tempi (ns monotoni) per le chiamate. Un riavvio del clock apre una nuova epoca. */
  private fun observeClock(nowNs: Long): Boolean {
    if (nowNs < 0) return false
    if (nowNs < clock) {
      frames.newEpoch()
      motionStart = nowNs
      lastChange = nowNs
      promotedAt = -1L
      if (rollbackAt >= 0) rollbackAt = nowNs
    }
    clock = nowNs
    return true
  }

  private fun publish(level: GlassOptics, reason: GlassQualityReason): GlassQualityReason? {
    if (reason == GlassQualityReason.SettledRecovery && criticalReason() == null) memoryPressured = false
    val memory = memoryFor(level)
    val heap = device.heapReferenceBytes
    if (level == decision.optics && memory == decision.memoryProfile &&
      heap == decision.heapReferenceBytes && prefetch == decision.allowPrefetch
    ) return null
    if (level > decision.optics) {
      // Una promozione precedente che ha retto chiude la sua serie di ricadute.
      if (promotedAt >= 0 && !recentlyPromoted(clock)) retryDelayNs = 0L
      promotedAt = clock
      rollbackAt = -1L
    } else if (level < decision.optics) {
      if (reason == GlassQualityReason.VisibleBudgetDenied && recentlyPromoted(clock)) {
        rollbackAt = clock
        retryDelayNs = if (retryDelayNs == 0L) 60_000_000_000L else minOf(240_000_000_000L, retryDelayNs * 2)
      } else {
        rollbackAt = -1L
        retryDelayNs = 0L
      }
      promotedAt = -1L
    }
    decision = GlassQualityDecision(level, memory, heap, prefetch)
    lastReason = reason
    lastChange = clock
    frames.resetVotes()
    return reason
  }

  /** F7.26: il motivo dell'ultimo cambio di [decision], per la riga di diagnostica dei cambi di livello. */
  internal var lastReason: GlassQualityReason? = null
    private set

  fun updateCapacity(nowNs: Long, value: GlassDeviceCapacity): GlassQualityReason? {
    if (!observeClock(nowNs)) return null
    val alreadyLow = lowGpuProfile
    val previousMemory = physicalProfile()
    device = value
    lowRamSeen = lowRamSeen || value.lowRamDevice == true
    // Una capacità che scende abbassa anche il tetto dei fotogrammi; una che sale no: quello si guadagna col moto.
    // La rilettura periodica dello stesso Low non cancella il livello guadagnato. Altrimenti, passato il
    // calore, la finestra dovrebbe pagare di nuovo quattro minuti per tornare alla ricetta che già reggeva.
    if (!alreadyLow || !lowGpuProfile || physicalProfile() < previousMemory) {
      if (physicalProfile() == GlassMemoryProfile.Protected) {
        frameLevel = GlassOptics.Protected
      } else if (value.gpu == GlassGpuClass.Low) {
        frameLevel = minOf(frameLevel, LowGpuSignalCeiling)
      }
    }
    if (!lowGpuProfile) firstLowRise = true
    updateRecoveryTime()
    return applyLimits(GlassQualityReason.Capacity)
  }

  fun updateConditions(nowNs: Long, value: GlassConditions): GlassQualityReason? {
    if (!observeClock(nowNs)) return null
    signals = value
    return applyLimits(GlassQualityReason.MissingSignals)
  }

  /** Passare false solo dopo una nuova ammissione del visibile, anche di dimensione ridotta. */
  fun setVisibleBudgetDenied(nowNs: Long, denied: Boolean): GlassQualityReason? {
    if (!observeClock(nowNs)) return null
    budgetDenied = denied
    return applyLimits(GlassQualityReason.VisibleBudgetDenied)
  }

  fun setCeilings(nowNs: Long, shader: GlassOptics?, app: GlassOptics): GlassQualityReason? {
    if (!observeClock(nowNs)) return null
    // Un campione assente non cancella un verdetto già ottenuto per questa ricetta.
    if (shader != null) technicalLimit = shader
    appLimit = app
    sessionMemory = minOf(sessionMemory, app.memoryCeiling())
    return applyLimits(GlassQualityReason.TechnicalCeiling)
  }

  private fun applyLimits(defaultReason: GlassQualityReason): GlassQualityReason? {
    canRecover = healthy()
    if (!canRecover) frames.invalidateRecovery()
    val critical = criticalReason()
    if (critical != null && critical != GlassQualityReason.VisibleBudgetDenied) memoryPressured = true
    if (critical != null || !completeMemory) prefetch = false
    if (critical != null) return publish(GlassOptics.Protected, critical)

    var target = decision.optics
    var reason = defaultReason
    if (target == GlassOptics.Full) {
      val restriction = when {
        signals.thermal == GlassThermal.Moderate -> GlassQualityReason.ModerateThermal
        signals.powerSave == true -> GlassQualityReason.PowerSave
        !completeMemory || signals.powerSave == null || signals.thermal == GlassThermal.Unknown ->
          GlassQualityReason.MissingSignals
        else -> null
      }
      if (restriction != null) {
        target = GlassOptics.Reduced
        reason = restriction
      }
    }
    val shader = technicalLimit ?: GlassOptics.Full
    if (shader < target) {
      target = shader
      reason = GlassQualityReason.TechnicalCeiling
    }
    if (appLimit < target) {
      target = appLimit
      reason = GlassQualityReason.AppCeiling
    }
    return publish(target, reason)
  }

  /** Cambiare refresh effettivo o display apre una nuova serie. Uscire dal moto offre la posa una volta sola. */
  fun onWindow(nowNs: Long, isVisible: Boolean, inMotion: Boolean, displayId: Int, periodNs: Long) =
    onWindow(nowNs, isVisible, inMotion, displayId, periodNs, retryFits = true)

  internal fun onWindow(
    nowNs: Long, isVisible: Boolean, inMotion: Boolean, displayId: Int, periodNs: Long,
    retryFits: Boolean,
  ): GlassQualityReason? {
    if (!observeClock(nowNs)) return null
    // F7.26h2 (review R4, Muse, P1): un altro display o la finestra che torna visibile aprono un'epoca nuova; un cambio di
    // sola frequenza no (GlassFrameHistory.refreshChanged): i trenta secondi e le finestre buone restano.
    val sameDisplay = display == displayId
    val epochChanged = visible != isVisible || !sameDisplay
    val refreshChanged = period != periodNs
    val changed = epochChanged || refreshChanged
    val wasMoving = moving
    visible = isVisible
    display = displayId
    period = periodNs
    moving = visible && inMotion && display >= 0 && period in 1..1_000_000_000L
    when {
      epochChanged && lowGpuProfile && sameDisplay -> frames.newEpochKeepingMotion()
      epochChanged -> frames.newEpoch()
      refreshChanged -> frames.refreshChanged()
    }
    if (changed || moving != wasMoving) {
      frames.breakSequence()
      motionStart = nowNs
    }
    if (!changed && wasMoving && !moving && canRecover && cooldownOver() &&
      retryFits && (rollbackAt < 0 || nowNs - rollbackAt >= retryDelayNs)) {
      releaseBrake(nowNs)
      if (lowGpuProfile && decision.optics < signalCeiling) return signalRise(oneStep = true)
      if (frames.recoveryReady && !riseBlocked) {
        prefetch = true
        val before = decision.optics
        val reason = publish(nextOptics, GlassQualityReason.SettledRecovery)
        frameLevel = maxOf(frameLevel, decision.optics)
        if (decision.optics > before) {
          frameRiseAt = nowNs
          frameRiseMotion = frames.motionNs
          if (lowGpuProfile && before == GlassOptics.Protected) {
            firstLowRise = false
            reducedHeldNs = 0L
          }
          if (decision.optics == GlassOptics.Full) fullHeldNs = 0L
          updateRecoveryTime()
        }
        return reason
      }
      // F7.26 (R2): la distanza dai segnali si recupera alla posa senza la prova dei fotogrammi. Un livello alla volta,
      // nello stesso punto in cui la risalita misurata cambia la cattura (la posa), con la stessa attesa dopo un cambio.
      if (signalPending) return signalRise(oneStep = true)
    }
    return null
  }

  /**
   * F7.26 (R2) · Quando la finestra di questa politica non si vede (in fondo, chiusa, o è la decisione d'avvio senza
   * finestra) la risalita da segnale non ha niente da mostrare: si applica alla lettura sana, fino al tetto dei
   * fotogrammi. Al ritorno in primo piano la finestra riparte già risalita. Lo chiama il registro dopo ogni lettura.
   */
  internal fun riseUnseen(nowNs: Long): GlassQualityReason? {
    if (!observeClock(nowNs) || visible || !canRecover || !signalPending) return null
    if (rollbackAt >= 0 && nowNs - rollbackAt < retryDelayNs) return null
    return signalRise(oneStep = false)
  }

  private fun signalRise(oneStep: Boolean): GlassQualityReason? {
    val ceiling = signalCeiling
    val target = when {
      decision.optics >= ceiling -> decision.optics
      oneStep -> minOf(decision.optics.higher(), ceiling)
      else -> ceiling
    }
    prefetch = true
    return publish(target, GlassQualityReason.SettledRecovery)
  }

  private fun cooldownOver() = lastChange < 0 || clock - lastChange >= 5_000_000_000L

  /** TOTAL_DURATION e DEADLINE sono durate, workNs è lavoro app misurabile in quel frame.
   * frameTimeNs è il vsync originale, nowNs l'ora di consegna. Un report perso spezza la consecutività.
   */
  fun onFrame(
    nowNs: Long, frameTimeNs: Long, totalDurationNs: Long, deadlineNs: Long, workNs: Long,
    evidence: GlassFrameEvidence, droppedReports: Int = 0,
  ): GlassQualityReason? {
    if (!observeClock(nowNs) || !moving || frameTimeNs !in motionStart..nowNs) return null
    val motionBefore = frames.motionNs
    val reason = frames.record(frameTimeNs, period, totalDurationNs, deadlineNs, workNs, evidence, droppedReports, canRecover)
    val step = frames.motionNs - motionBefore
    if (reducedHeldNs >= 0 && decision.optics > GlassOptics.Protected) reducedHeldNs += step
    if (fullHeldNs >= 0 && decision.optics == GlassOptics.Full) fullHeldNs += step
    if (reason == null) return null
    if (reason == GlassQualityReason.TwoBadWindows && !cooldownOver()) return null
    // Già al minimo (anche per calore): un voto negativo non è una ricaduta.
    if (lowGpuProfile && decision.optics == GlassOptics.Protected) return null
    brakeOnFall(reason)
    val published = publish(decision.optics.lower(), reason)
    // Una discesa da fotogrammi abbassa il tetto dei fotogrammi: da qui si risale solo col moto misurato.
    frameLevel = minOf(frameLevel, decision.optics)
    updateRecoveryTime()
    return published
  }
}

/** F7.26h2 · Una ricaduta entro un minuto da una risalita coi fotogrammi tira il freno ([GlassQualityPolicy]). Con CV-05 è di moto. */
private const val QuickFallNs = 60_000_000_000L

/** F7.26h2 · Il freno arriva al più a otto volte i trenta secondi: quattro minuti di moto. */
internal const val MaxRecoveryBrake = 8
