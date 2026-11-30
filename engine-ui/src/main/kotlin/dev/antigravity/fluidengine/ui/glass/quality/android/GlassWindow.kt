package dev.antigravity.fluidengine.ui.glass.quality.android

import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import java.util.function.LongSupplier
import dev.antigravity.fluidengine.ui.glass.quality.GlassFrameEvidence
import dev.antigravity.fluidengine.ui.glass.quality.GlassQualityPolicy
import kotlin.math.roundToLong

/** Il decor possiede un osservatore senza disegno, dimensioni, input né accessibilità.
 * Riceve la visibilità della finestra anche prima dell'API 34 e per Dialog.hide() senza detach. */
internal class GlassWindow(
  private val process: FluidGlassResources,
  private val window: Window,
  val policy: GlassQualityPolicy,
) : DisplayManager.DisplayListener {
  val render = GlassRenderState(policy.decision.optics)
  var owners = 0
  var visibleDenied = false
  var scrollSources = 0
  /** F7.26: l'ultima decisione già scritta nella riga dei cambi di livello (solo col profilo simulato). */
  var noted: dev.antigravity.fluidengine.ui.glass.quality.GlassQualityDecision? = null
  var visible = false
    private set
  private val decor = window.decorView as ViewGroup
  private val displays = decor.context.getSystemService(DisplayManager::class.java)
  private val marker = object : View(decor.context) {
    override fun onAttachedToWindow() { super.onAttachedToWindow(); checkVisibility() }
    override fun onDetachedFromWindow() { synchronized(process) { setVisible(false) }; super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); checkVisibility() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
      super.onVisibilityChanged(changedView, visibility)
      if (changedView === decor) checkVisibility()
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); refreshDisplay() }
  }
  private var installed = false
  /** L'ora della finestra: quella di sistema; le prove la sostituiscono prima di aprire i fotogrammi (R5). */
  internal var clock: LongSupplier = FrameClock
  private var period = 0L
  private var displayId = -1
  private var epoch: WindowFrames? = null

  fun install() {
    marker.visibility = View.GONE
    marker.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    installed = true
    decor.addView(marker, ViewGroup.LayoutParams(0, 0))
    checkVisibility()
  }

  fun uninstall() {
    installed = false
    setVisible(false)
    // Una Dialog può smontare Compose mentre ViewGroup sta ancora iterando i figli nel detach.
    // I listener sono già chiusi; togliere la sentinella GONE solo dopo quella visita.
    Handler(decor.context.mainLooper).post { decor.removeView(marker) }
  }

  fun checkVisibility() = synchronized(process) {
    setVisible(installed && process.mayShow() && decor.isAttachedToWindow &&
      decor.windowVisibility == View.VISIBLE && decor.visibility == View.VISIBLE)
  }

  fun setVisible(value: Boolean) {
    if (visible == value) return
    visible = value
    if (value) {
      displays?.registerDisplayListener(this, Handler(decor.context.mainLooper))
      readDisplay()
      policy.onWindow(clock.asLong, true, false, displayId, period)
      startFrames()
    } else {
      stopFrames()
      displays?.unregisterDisplayListener(this)
      policy.onWindow(clock.asLong, false, false, displayId, period)
    }
    process.publish()
  }

  private fun readDisplay() {
    val display = decor.display
    val hz = display?.refreshRate ?: 0f
    period = if (hz.isFinite() && hz >= 1f) (1_000_000_000.0 / hz).roundToLong() else 0
    displayId = display?.displayId ?: -1
  }

  private fun refreshDisplay() = synchronized(process) {
    if (!visible) return@synchronized
    val oldPeriod = period
    val oldId = displayId
    readDisplay()
    if (period != oldPeriod || displayId != oldId) {
      // R5 (W1 Sol 4): sullo stesso display un cambio di sola frequenza (un pannello adattivo che scende da 120 a 60 Hz a
      // fine moto) non è una posa. Prima l'ascolto nuovo partiva fermo: la politica vedeva il cambio (niente risalita, per
      // regola) e poi nessuna posa, e col credito pronto il vetro restava giù fino al gesto dopo. Ora il moto passa
      // all'ascolto nuovo, e la posa arriva da lui: dal silenzio della finestra o dal fotogramma dopo un buco.
      val carry = displayId == oldId && epoch?.inMotion == true
      stopFrames()
      policy.onWindow(clock.asLong, true, carry, displayId, period)
      startFrames(carry)
    }
  }

  override fun onDisplayChanged(id: Int) = refreshDisplay()
  override fun onDisplayAdded(id: Int) = refreshDisplay()
  override fun onDisplayRemoved(id: Int) = refreshDisplay()

  private fun startFrames(carriedMotion: Boolean = false) {
    if (!decor.isHardwareAccelerated || period == 0L) return
    val listener = WindowFrames(process, policy, process.metricsHandler(), displayId, period, render, carriedMotion, clock)
    epoch = listener
    window.addOnFrameMetricsAvailableListener(listener, listener.handler)
    scrollChanged()
  }

  fun scrollChanged() {
    render.scrolling = scrollSources > 0
    epoch?.scrolling(render.scrolling)
  }

  private fun stopFrames() {
    val listener = epoch ?: return
    listener.close()
    epoch = null
    window.removeOnFrameMetricsAvailableListener(listener)
  }
}

/** Un oggetto per registrazione. Un callback Android già in coda vede la propria epoca chiusa.
 * Il passo di disegno è un indizio di moto anche per inerzia e animazioni senza dito. Due disegni
 * entro quattro periodi aprono la serie. Dopo quattro periodi senza disegno si valuta la posa.
 * Soglia prudenziale di F7.11 (24 novembre 2026), da verificare sul pannello a refresh variabile. */
internal class WindowFrames(
  private val process: FluidGlassResources,
  private val policy: GlassQualityPolicy,
  val handler: Handler,
  private val displayId: Int,
  private val period: Long,
  private val render: GlassRenderState? = null,
  /** R5: l'ascolto nasce nel mezzo di un moto (un cambio di sola frequenza, vedi `GlassWindow.refreshDisplay`). */
  carriedMotion: Boolean = false,
  private val clock: LongSupplier = FrameClock,
) : Window.OnFrameMetricsAvailableListener, Runnable {
  private val quietNs = 4 * period
  private val born = clock.asLong
  private var closed = false
  private var moving = false
  private var scrolling = false
  private var lastVsync = -1L
  private var lastDelivery = 0L
  private val timings = GlassFrameTimings()
  /** F7.26d: la diagnostica dei voti delle build di prova (in release la classe è vuota e le chiamate non si compilano). */
  private val votes = GlassFrameVotes(displayId, period, policy)

  /** Se la finestra è in una serie di moto (per il passaggio a un ascolto nuovo, R5). */
  val inMotion: Boolean get() = moving

  init {
    if (carriedMotion) {
      // La serie continua: il primo fotogramma entro quattro periodi nuovi la prosegue, il silenzio la chiude con la posa.
      moving = true
      lastVsync = born - 1
      lastDelivery = born
      render?.windowMotion = true
      schedulePose(quietNs)
    }
  }

  fun close() {
    closed = true
    render?.windowMotion = false
    handler.removeCallbacks(this)
  }

  fun scrolling(value: Boolean) {
    if (closed || scrolling == value) return
    scrolling = value
    handler.removeCallbacks(this)
    val now = clock.asLong
    if (value) {
      moving = true
      render?.windowMotion = true
      policy.onWindow(now, true, true, displayId, period)
    } else {
      lastVsync = -1
      pose(now, GlassFrameVotes.ScrollEnd)
    }
  }

  override fun onFrameMetricsAvailable(window: Window, metrics: FrameMetrics, dropped: Int) {
    synchronized(process) {
      if (closed) return
      val vsync = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
      val now = clock.asLong
      if (vsync < born || vsync <= lastVsync || vsync > now) {
        if (GlassVariantSignals.noting) votes.discarded(vsync, born, lastVsync, now)
        return
      }
      // F7.38b (C8b): un fotogramma chiesto da uno sfondo vivo non è moto. Non apre né allunga una serie e non vota: a
      // pagina ferma il passo del vetro (pesante apposta, e invisibile) faceva scendere il vetro per «finestre cattive».
      // Un moto vero sopra lo sfondo vota coi suoi fotogrammi, che non sono segnati ([GlassAmbientFrames]).
      if (render != null && render.ambient.contains(metrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP))) {
        if (GlassVariantSignals.noting) votes.still()
        return
      }
      val continuous = lastVsync >= 0 && vsync - lastVsync <= quietNs
      lastVsync = vsync
      lastDelivery = now
      if (!moving && continuous) {
        moving = true
        render?.windowMotion = true
        policy.onWindow(now, true, true, displayId, period)
        schedulePose(quietNs)
      } else if (moving && !scrolling && !continuous) {
        handler.removeCallbacks(this)
        pose(now, GlassFrameVotes.Gap)
      }
      if (!moving) {
        if (GlassVariantSignals.noting) votes.still()
        return
      }
      val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
      val modern = Build.VERSION.SDK_INT >= 31
      val deadline = if (modern) metrics.getMetric(FrameMetrics.DEADLINE) else period
      val work = appWork(metrics)
      // F7.26e: un ritardo è dell'app quando il suo lavoro da solo supera la scadenza, ma mai una scadenza più lunga della
      // coda di tre buffer. Sul Tab S9 col carico vero della GPU la scadenza di Android si allungava fino a 58 ms dietro i
      // fotogrammi lenti, e 30 ms di GPU per fotogramma restavano «non attribuiti»: nessuna discesa.
      val budget = minOf(deadline, AttributionPeriods * period)
      val evidence = when {
        !modern -> GlassFrameEvidence.Estimated
        total < 0 || deadline <= 0 || work !in 0..total -> GlassFrameEvidence.Incomplete
        metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L || (total > deadline && work <= budget) ->
          GlassFrameEvidence.Unattributed
        else -> GlassFrameEvidence.MeasuredApp
      }
      if (evidence == GlassFrameEvidence.MeasuredApp && dropped == 0) process.refreshForRecovery(policy, now)
      val elapsed = timings.duration(total, deadline, period, evidence)
      val appDuration = timings.duration(work, deadline, period, evidence)
      if (policy.onFrame(now, vsync, elapsed, deadline, appDuration, evidence, dropped) != null) process.publish()
      if (GlassVariantSignals.noting) votes.frame(metrics, dropped, total, deadline, work, evidence)
    }
  }

  // CPU e GPU possono sovrapporsi. Escludiamo l'attesa iniziale, swap e sync esterno.
  // Non sommare due tempi sovrapposti per attribuire all'app un ritardo del compositore.
  private fun appWork(metrics: FrameMetrics): Long {
    var cpu = 0L
    for (index in FrameMetrics.INPUT_HANDLING_DURATION..FrameMetrics.DRAW_DURATION) {
      val duration = metrics.getMetric(index)
      if (duration < 0) return -1
      cpu += duration
    }
    val commands = metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)
    if (commands < 0) return -1
    val gpu = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else 0L
    return if (gpu < 0) -1 else maxOf(cpu + commands, gpu)
  }

  // Un solo messaggio pendente, sul thread delle metriche. Non richiede mai un frame alla UI.
  private fun schedulePose(remainingNs: Long) {
    handler.postDelayed(this, (remainingNs + 999_999L) / 1_000_000L)
  }

  override fun run() {
    synchronized(process) {
      if (closed || !moving) return
      val now = clock.asLong
      val remaining = quietNs - (now - lastDelivery)
      if (remaining > 0) schedulePose(remaining) else pose(now, GlassFrameVotes.Quiet)
    }
  }

  private fun pose(now: Long, why: Int) {
    moving = false
    render?.windowMotion = false
    // Un dito può restare fermo a lungo prima del rilascio: la posa usa condizioni ancora recenti.
    process.refreshForRecovery(policy, now)
    if (policy.onWindow(now, true, false, displayId, period, process.retryFits(policy, render)) != null) {
      render?.rejectedUpgrade?.let { if (policy.decision.optics >= it.optics) render.rejectedUpgrade = null }
      process.publish()
    }
    // F7.26d: la riga della posa dopo la decisione, così dice il livello che ne è uscito.
    if (GlassVariantSignals.noting) votes.pose(why)
  }
}

private val FrameClock = LongSupplier(System::nanoTime)

/**
 * F7.26e · Quanti periodi del pannello vale al più la scadenza con cui si attribuisce un ritardo all'app: la coda di tre
 * buffer. Sui fotogrammi veri del Tab S9 (finestra del 26 novembre) separa lo scorrimento sano (V1: al più 2 ritardi
 * dell'app per finestra da 120, come prima) dal carico vero della GPU (V3: 344 ritardi su 368, la discesa subito).
 */
internal const val AttributionPeriods = 3L
