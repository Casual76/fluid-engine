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
import org.junit.Assert.assertEquals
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
 * F7.38b (C8b) · **Uno sfondo vivo da solo non è moto.** Sul Tab S9 (R10, tablet-B, profilo vero) a pagina ferma su
 * «Aurora» il vetro scendeva da Pieno a Ridotto a 34,8 s e a Protetto a 56,5 s, sempre con `moto=false` e il pannello a
 * 120 Hz, per «due finestre cattive». Il rilevatore del moto della finestra vedeva i passi dello sfondo (uno ogni quattro
 * periodi, proprio la sua soglia) e il passo del vetro in mezzo come una serie di moto, e la politica votava quei
 * fotogrammi: i passi del vetro, pesanti apposta e invisibili (F7.38), arrivano tardi, e le finestre risultavano cattive.
 *
 * Qui la pagina viva è fatta di fotogrammi con le misure del tablet: a 120 Hz, ogni 100 ms un passo visibile leggero ogni
 * quattro periodi e un passo del vetro due periodi dopo il primo, con 10 ms di lavoro dell'app (in ritardo). I passi li
 * segna l'orologio dello sfondo ([GlassAmbientFrames]). Il livello non deve scendere. E il governatore deve restare vivo:
 * un moto vero in ritardo sopra la stessa pagina lo fa scendere come prima.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class C8bAmbientPageTest {
  private val app: Application get() = RuntimeEnvironment.getApplication()
  private val period = 8_333_333L

  @Before fun newProcess() {
    RuntimeEnvironment.getApplication()
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
  }

  private fun prepare() {
    val am = app.getSystemService(ActivityManager::class.java)!!
    // R36 · La lettura del vetro usa l'heap vero di questa JVM (`heapFraction`, sopra 0,70 la memoria non e' piu'
    // «ampia»). Dopo migliaia di prove nella stessa JVM i rifiuti non ancora raccolti la portano oltre, e il dispositivo
    // finto pareva sotto pressione: la prova partiva gia' da Protetto. Si raccoglie prima di leggere, cosi' conta solo il
    // vivo, come all'avvio di un processo vero.
    System.gc()
    shadowOf(am).setIsLowRamDevice(false)
    shadowOf(am).setMemoryClass(512)
    shadowOf(am).setMemoryInfo(ActivityManager.MemoryInfo().apply {
      totalMem = 8L shl 30
      availMem = 4L shl 30
      threshold = 256L shl 20
    })
    shadowOf(app.getSystemService(PowerManager::class.java)!!).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_NONE)
  }

  /**
   * [seconds] di pagina viva; con [scrollLate] in più un fotogramma non dello sfondo a ogni periodo, in ritardo (un moto
   * vero che il telefono non regge). Il livello all'inizio e alla fine.
   */
  private fun livePage(seconds: Int, scrollLate: Boolean = false): Pair<GlassOptics, GlassOptics> {
    prepare()
    val resources = GlassStartup().create(app)
    val controller = Robolectric.buildActivity(Activity::class.java).setup()
    val window = controller.get().window
    val decor = window.decorView
    val info = ReflectionHelpers.getField<Any>(decor, "mAttachInfo")
    decor.visibility = View.GONE
    ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
    ReflectionHelpers.setField(info, "mHardwareAccelerated", true)
    val owner = ReflectionHelpers.getField<Map<Window, GlassWindow>>(resources, "windows").getValue(window)
    // L'ora della prova sta su una griglia di vsync a 120 Hz.
    var now = (System.nanoTime() / period + 10) * period
    owner.clock = LongSupplier { now }
    shadowOf(decor.display).setRefreshRate(120f)
    decor.visibility = View.VISIBLE
    decor.dispatchWindowVisibilityChanged(View.VISIBLE)
    val listeners = ReflectionHelpers.getField<Set<Window.OnFrameMetricsAvailableListener>>(
      shadowOf(window) as ShadowWindow, "onFrameMetricsAvailableListeners")
    val ambient = resources.renderState(window).ambient
    fun frame(vsync: Long, workNs: Long, live: Boolean) {
      if (live) ambient.mark(vsync)
      now = vsync + 1_000_000L
      val metrics = FrameMetricsBuilder()
        .setMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP, vsync)
        .setMetric(FrameMetrics.VSYNC_TIMESTAMP, vsync)
        .setMetric(FrameMetrics.DEADLINE, period)
        .setMetric(FrameMetrics.DRAW_DURATION, workNs)
        .build()
      (listeners.single() as WindowFrames).onFrameMetricsAvailable(window, metrics, 0)
    }
    try {
      val start = resources.decision(window).optics
      var base = now + period
      repeat(seconds * 10) {
        // Un ciclo di 100 ms (12 periodi): passi visibili a 0, 4 e 8 periodi (2,5 ms), il passo del vetro a 2 (10 ms).
        for (k in 0 until 12) {
          val vsync = base + k * period
          when (k) {
            0, 4, 8 -> frame(vsync, 2_500_000L, live = true)
            2 -> frame(vsync, 10_000_000L, live = true)
            else -> if (scrollLate) frame(vsync, 10_000_000L, live = false)
          }
        }
        base += 12 * period
      }
      return start to resources.decision(window).optics
    } finally {
      controller.pause().stop().destroy()
    }
  }

  @Test fun loSfondoVivoDaSoloNonFaScendereIlVetro() {
    val (start, end) = livePage(seconds = 30)
    println("C8b · 30 s di pagina viva ferma a 120 Hz: $start -> $end")
    assertEquals("a pagina ferma lo sfondo vivo non fa scendere il vetro ($start -> $end)", start, end)
  }

  @Test fun unMotoVeroInRitardoSopraLoSfondoVivoLoFaScendere() {
    val (start, end) = livePage(seconds = 10, scrollLate = true)
    println("C8b · 10 s di moto vero in ritardo sopra la pagina viva: $start -> $end")
    assertTrue("il governatore resta vivo: un moto vero in ritardo fa scendere il vetro ($start -> $end)", end < start)
  }
}
