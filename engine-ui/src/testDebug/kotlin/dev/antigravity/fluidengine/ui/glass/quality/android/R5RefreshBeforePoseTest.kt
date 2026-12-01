package dev.antigravity.fluidengine.ui.glass.quality.android

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.PowerManager
import android.view.FrameMetrics
import android.view.View
import android.view.Window
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import java.util.function.LongSupplier
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.FrameMetricsBuilder
import org.robolectric.shadows.ShadowWindow
import org.robolectric.util.ReflectionHelpers

/**
 * R5 (W1 Sol 4) · **Un cambio di frequenza prima della posa non salta la risalita.** Su un pannello adattivo, a fine moto,
 * l'avviso «da 120 a 60 Hz» può arrivare prima della posa. La finestra chiudeva l'ascolto dei fotogrammi e ne apriva uno
 * nuovo fermo: la politica vedeva un cambio di frequenza (niente risalita, per regola) e poi nessuna posa, perché l'ascolto
 * nuovo non sapeva del moto. Il vetro restava al livello di prima fino al gesto dopo, col credito già pronto.
 *
 * I tre ordini: la posa e poi la frequenza (il caso del pacchetto F7.26h2), la frequenza e poi la posa (il difetto), la
 * frequenza col dito ancora giù e poi la posa. Tutti e tre devono risalire allo stesso livello.
 * La quota di heap del dispositivo di prova resta fissa, come la memoria disponibile e la temperatura.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [RecoveryTestHeap::class])
class R5RefreshBeforePoseTest {
  private val app: Application get() = RuntimeEnvironment.getApplication()

  @Before fun newProcess() {
    RuntimeEnvironment.getApplication()
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
  }

  private fun prepare() {
    val am = app.getSystemService(ActivityManager::class.java)!!
    shadowOf(am).setIsLowRamDevice(false)
    shadowOf(am).setMemoryClass(512)
    shadowOf(am).setMemoryInfo(ActivityManager.MemoryInfo().apply {
      totalMem = 8L shl 30
      availMem = 4L shl 30
      threshold = 256L shl 20
    })
    shadowOf(app.getSystemService(PowerManager::class.java)!!).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_NONE)
  }

  private enum class Order { PoseThenRefresh, RefreshThenPose, RefreshWhileMoving }

  /** Il livello all'inizio e dopo la posa. */
  private fun scenario(order: Order): Pair<GlassOptics, GlassOptics> {
    prepare()
    val resources = GlassStartup().create(app)
    val controller = Robolectric.buildActivity(Activity::class.java).setup()
    val window = controller.get().window
    val decor = window.decorView
    val info = ReflectionHelpers.getField<Any>(decor, "mAttachInfo")
    // Senza WindowManager di sistema Robolectric lascia GONE in AttachInfo; e non ha RenderThread: il decor accelerato.
    decor.visibility = View.GONE
    ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
    ReflectionHelpers.setField(info, "mHardwareAccelerated", true)
    val owner = ReflectionHelpers.getField<Map<Window, GlassWindow>>(resources, "windows").getValue(window)
    var now = System.nanoTime() + 1_000_000L
    owner.clock = LongSupplier { now }
    shadowOf(decor.display).setRefreshRate(120f)
    decor.visibility = View.VISIBLE
    decor.dispatchWindowVisibilityChanged(View.VISIBLE)
    val listeners = ReflectionHelpers.getField<Set<Window.OnFrameMetricsAvailableListener>>(
      shadowOf(window) as ShadowWindow, "onFrameMetricsAvailableListeners")
    fun live() = listeners.single() as WindowFrames
    fun frames(count: Int, period: Long) {
      val frames = live()
      repeat(count) {
        now += period
        val metrics = FrameMetricsBuilder()
          .setMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP, now)
          .setMetric(FrameMetrics.VSYNC_TIMESTAMP, now)
          .setMetric(FrameMetrics.DEADLINE, period)
          .setMetric(FrameMetrics.DRAW_DURATION, period / 4)
          .build()
        frames.onFrameMetricsAvailable(window, metrics, 0)
      }
    }
    fun refresh(hz: Float) {
      shadowOf(decor.display).setRefreshRate(hz)
      owner.onDisplayChanged(decor.display.displayId)
    }
    /** Il silenzio della finestra: passano quattro periodi senza fotogrammi e scatta l'attesa dell'ascolto. */
    fun quiet(period: Long) {
      now += 4 * period + 1
      live().run()
    }
    try {
      val start = resources.decision(window).optics
      val fast = 8_333_333L
      val slow = 16_666_667L
      // Trentacinque secondi di moto a 120 Hz, tutti in tempo: il credito della risalita c'è.
      frames(35 * 120, fast)
      when (order) {
        Order.PoseThenRefresh -> { quiet(fast); refresh(60f) }
        Order.RefreshThenPose -> { refresh(60f); quiet(slow) }
        Order.RefreshWhileMoving -> { refresh(60f); frames(60, slow); quiet(slow) }
      }
      return start to resources.decision(window).optics
    } finally {
      controller.pause().stop().destroy()
    }
  }

  private fun rises(order: Order, what: String) {
    val (start, end) = scenario(order)
    println("R5 W1 Sol 4 · $what: $start -> $end")
    assertTrue("la prova parte sotto il Pieno ($start)", start < GlassOptics.Full)
    assertTrue("$what: la posa col credito pronto risale ($start -> $end)", end > start)
  }

  @Test fun laPosaPrimaDelCambioDiFrequenzaRisale() = rises(Order.PoseThenRefresh, "posa, poi 60 Hz")

  @Test fun ilCambioDiFrequenzaPrimaDellaPosaNonSaltaLaRisalita() = rises(Order.RefreshThenPose, "60 Hz, poi la posa")

  @Test fun ilCambioDiFrequenzaColDitoGiuNonSaltaLaRisalita() = rises(Order.RefreshWhileMoving, "60 Hz col dito giù, poi la posa")
}
