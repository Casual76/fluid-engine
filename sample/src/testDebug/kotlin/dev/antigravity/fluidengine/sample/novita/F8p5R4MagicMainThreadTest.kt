package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidSymbol
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.MicOff
import dev.antigravity.fluidengine.ui.fluid.icons.Notifications
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsActive
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsOff
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Method
import java.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 (W4 opus, difetto 1) · La prima Magic Replace di una coppia non calcola niente sul filo principale. Prima della
 * correzione il fotogramma del primo cambio (la campana che diventa barrata, il microfono muto) costruiva la geometria
 * dell'icona nuova e il piano (due maschere 96 × 96) prima di poter partire: al PC da 7 a 57 ms, su un fotogramma da
 * 8,3 ms a 120 Hz.
 *
 * La guardia è quella del banco di F7.28 (`GlassHotPathAllocationTest`): il contatore di HotSpot dei byte allocati dal
 * filo, per riflessione. Si misura il filo principale dal cambio d'icona alla fine dei due fotogrammi in cui la
 * sostituzione parte, al **primo** cambio della coppia e al **terzo** (piano e geometrie ormai in memoria in ogni caso):
 * il primo non deve costare più del terzo, salvo un margine per il JIT e le classi. Il tempo della CPU del filo è nel
 * messaggio, per il rapporto (al PC, non è il telefono). La mutazione: lo stesso conto con il piano costruito di proposito
 * sul filo principale, dentro il fotogramma, deve cadere.
 *
 * Prima del cambio la prova aspetta che il filo dei piani (`SymbolMagicWork`, in sottofondo) abbia finito il lavoro che
 * la pagina gli ha dato: quello che succede al telefono nel tempo fra la pagina che compare e il tocco. Fino alla F8.109
 * la prova lasciava un secondo di tempo vero (e mezzo dopo il primo cambio dell'icona dell'app): col PC carico non
 * bastava, il primo cambio trovava il lavoro a meta' e la prova cadeva senza un difetto dell'engine (F8.109). Ora
 * aspetta il lavoro stesso: un compito vuoto messo in coda sullo stesso filo, che passa solo quando quelli prima di lui
 * sono finiti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h900dp-xhdpi")
class F8p5R4MagicMainThreadTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var bell by mutableStateOf<ImageVector>(FluidIcons.Notifications)
  private var mic by mutableStateOf<ImageVector>(FluidIcons.Mic)
  private var warm by mutableStateOf<ImageVector>(FluidIcons.Notifications)

  /** Il microfono come lo disegnerebbe un'app col suo set: fuori dalle famiglie di FluidIcons. */
  private val appMic = copy(FluidIcons.Mic, "App.Mic")
  private val appMicOff = copy(FluidIcons.MicOff, "App.MicOff")
  private var app by mutableStateOf(appMic)

  private fun copy(icon: ImageVector, name: String): ImageVector {
    val builder = ImageVector.Builder(name, icon.defaultWidth, icon.defaultHeight, icon.viewportWidth, icon.viewportHeight)
    for (i in 0 until icon.root.size) {
      val path = icon.root[i] as VectorPath
      builder.addPath(pathData = path.pathData, fill = SolidColor(Color.Black))
    }
    return builder.build()
  }

  private val bean: Any = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
  private val allocated: Method = Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes")
  private val cpu: Method = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frame() {
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  /** Il filo dei piani della Magic Replace (privato nell'engine): `Dispatchers.Default.limitedParallelism(1)`. */
  private val work: CoroutineDispatcher = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSymbolEffectKt")
    .getDeclaredField("SymbolMagicWork").apply { isAccessible = true }.get(null) as CoroutineDispatcher

  /**
   * Aspetta il lavoro in sottofondo dei simboli in pagina (F8.109): qualche fotogramma perche' gli effetti partano e
   * mettano in coda i piani, poi un compito vuoto sullo stesso filo, che e' uno solo e li fa in ordine. Due giri: un
   * piano finito puo' riprendere sul filo principale e chiederne un altro.
   */
  private fun background() {
    repeat(2) {
      repeat(3) { frame() }
      runBlocking { withContext(work) { } }
    }
    repeat(3) { frame() }
  }

  private class Cost(val bytes: Long, val cpuMs: Double) {
    override fun toString() = "${bytes / 1024} KiB, ${"%.1f".format(cpuMs)} ms di CPU"
  }

  /** Il filo principale dal cambio alla fine dei due fotogrammi in cui la sostituzione parte. */
  private fun toggle(extra: () -> Unit = {}, change: () -> Unit): Cost {
    // In Robolectric la prova gira sul filo principale: il contatore del filo è quello del principale.
    assertTrue("sul filo principale", Looper.myLooper() == Looper.getMainLooper())
    val b0 = allocated.invoke(bean) as Long
    val c0 = cpu.invoke(bean) as Long
    change()
    Snapshot.sendApplyNotifications()
    frame()
    extra()
    frame()
    val bytes = (allocated.invoke(bean) as Long) - b0
    val cpuNs = (cpu.invoke(bean) as Long) - c0
    // La sostituzione finisce e il simbolo torna fermo.
    repeat(60) { frame() }
    return Cost(bytes, cpuNs / 1e6)
  }

  /** Il primo cambio non costa più del terzo, salvo il margine del JIT e delle classi. */
  private fun cheap(first: Cost, third: Cost): Boolean = first.bytes <= third.bytes * 2 + MarginBytes

  @Test fun `il primo cambio della campana e del microfono non costruisce il piano sul filo principale`() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Row {
          FluidSymbol(warm, null, size = 64.dp)
          FluidSymbol(bell, null, size = 64.dp)
          FluidSymbol(mic, null, size = 64.dp)
          FluidSymbol(app, null, size = 64.dp)
          // Il microfono muto dell'app gia' in pagina: al cambio la sua geometria c'e', resta solo il piano.
          FluidSymbol(appMicOff, null, size = 64.dp)
        }
      }
    }
    repeat(10) { frame() }
    background()
    // Il codice della Magic Replace caricato e compilato su un'altra coppia, che non si misura.
    toggle { warm = FluidIcons.NotificationsActive }
    toggle { warm = FluidIcons.Notifications }
    // F8.109: anche quello della sostituzione sfocata, su due icone non parenti (la campana e il microfono di FluidIcons).
    // Il primo cambio dell'icona dell'app e' la prima sostituzione sfocata della prova, e caricava la prima volta
    // `FluidGlassContentTransitionKt` (da `GlassContentCurves.blur`): in Robolectric ogni classe nuova passa dallo
    // strumentatore, che sul filo principale alloca fino a 880 KiB (JFR, F8.109). Col PC scarico la caricava prima
    // qualcos'altro, nel secondo di tempo vero; col PC carico no, e la prova cadeva a 670 KiB senza un piano costruito.
    toggle { warm = FluidIcons.Mic }
    background()
    toggle { warm = FluidIcons.Notifications }
    background()
    // La campana: primo cambio, ritorno, terzo cambio.
    val bellFirst = toggle { bell = FluidIcons.NotificationsOff }
    toggle { bell = FluidIcons.Notifications }
    val bellThird = toggle { bell = FluidIcons.NotificationsOff }
    // Il microfono.
    val micFirst = toggle { mic = FluidIcons.MicOff }
    toggle { mic = FluidIcons.Mic }
    val micThird = toggle { mic = FluidIcons.MicOff }
    // L'icona dell'app: il primo cambio e' la sostituzione sfocata, e il piano si fa in sottofondo per i successivi.
    val appFirst = toggle { app = appMicOff }
    background()
    toggle { app = appMic }
    val appThird = toggle { app = appMicOff }
    val report = "campana: primo cambio $bellFirst, terzo $bellThird; microfono: primo $micFirst, terzo $micThird; " +
      "microfono dell'app: primo $appFirst, terzo $appThird"
    println("R4 Magic Replace sul filo principale: $report")
    assertTrue("il primo cambio della campana costa come il terzo: $report", cheap(bellFirst, bellThird))
    assertTrue("il primo cambio del microfono costa come il terzo: $report", cheap(micFirst, micThird))
    assertTrue("il primo cambio del microfono dell'app costa come il terzo: $report", cheap(appFirst, appThird))

    // La mutazione: il piano costruito di proposito nel fotogramma del cambio fa cadere la guardia.
    val planner = Class.forName("dev.antigravity.fluidengine.ui.fluid.SymbolMagicPlanner")
    val geometry = Class.forName("dev.antigravity.fluidengine.ui.fluid.SymbolGeometryBuilder")
    val planInstance = planner.getField("INSTANCE").get(null)
    val geometryInstance = geometry.getField("INSTANCE").get(null)
    val of = geometry.getMethod("of", ImageVector::class.java)
    val build = planner.methods.first { it.name == "build" && it.parameterCount == 2 }
    val a = of.invoke(geometryInstance, FluidIcons.Mic)
    val b = of.invoke(geometryInstance, FluidIcons.MicOff)
    toggle { mic = FluidIcons.Mic }
    val mutated = toggle(extra = { build.invoke(planInstance, b, a) }) { mic = FluidIcons.MicOff }
    assertFalse("la guardia vede un piano costruito nel fotogramma: $mutated contro $micThird", cheap(mutated, micThird))
  }

  private companion object {
    /** Il margine per il JIT e le classi caricate la prima volta: un piano solo ne alloca più di 100 KiB. */
    const val MarginBytes = 24L * 1024
  }
}
