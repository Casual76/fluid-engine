@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.time.Duration

/**
 * F8.27b · La nascita del foglio del visore, fotogramma per fotogramma (16 ms, l'orologio delle prove), con **un fondale
 * vero sotto l'host dei modali, come nella galleria** (le prove di F8.27 usavano `backdrop = null`, e lì il difetto non
 * c'era).
 *
 * Il difetto visto sul Tab S9 (finestra R8, 28/11, `f827-salita-bench.pftrace`): la salita perdeva 6–8 fotogrammi nei primi
 * 100 ms. Il primo fotogramma componeva e misurava il visore (29–35 ms, prima della molla: va bene così); ma il secondo,
 * **il primo della salita**, lo ricomponeva da capo (il contenuto dimenticato e rifatto, 3,5 ms di composizione e 9–10 di
 * misura), perché il foglio sapeva di essere una «pagina» solo dal layout del primo fotogramma: il primo lo componeva dentro
 * il vetro del foglio, il secondo fuori. Poi, nel primo quarto della corsa, l'opacità sotto 1 faceva disegnare ad Android
 * tutto il foglio in uno strato suo grande quanto lo schermo (`drawLayer [graphicsLayer] 1080 × 2245`, 17–22 ms di
 * RenderThread). Qui, per ogni fotogramma: quante volte il contenuto è nato e morto, quante volte si è misurato, se al primo
 * fotogramma stava nel vetro del foglio, lo strato esterno del foglio (come compone l'opacità), il bordo alto del foglio e
 * il vetro prenotato nel bilancio.
 *
 * La posizione del foglio nei primi fotogrammi qui non può andare in rosso: l'orologio delle prove non sente quanto costa un
 * fotogramma (sul tablet il primo fotogramma visibile arrivava già a metà corsa perché i fotogrammi della salita erano
 * cari). Resta come guardia: il foglio è fuori dallo schermo nel fotogramma che lo compone e nel primo della molla, poi
 * entra dal fondo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class F8p27bSheetBirthTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val statusBarPx = 48
  private val open = mutableStateOf(false)
  private val counts = F8p27bCounts()

  private val photo = FluidViewerContent.Image(aspectRatio = 1.5f) { CountingPhoto(counts) }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun show() {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        // Come la galleria (`GalleryActivity`): la pagina registra il suo vetro e l'host dei modali lo riceve.
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(MaterialTheme.colorScheme.background)) {
              Text("La pagina sotto il foglio")
            }
            if (open.value) FluidFileViewer(count = 1, content = { photo }, onDismissRequest = { open.value = false })
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.runOnUiThread {
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(view, insets)
    }
    compose.mainClock.autoAdvance = false
    advance(600)
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private val sheetPane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")

  /** Il bordo alto del foglio (il nodo col nome del riquadro sta dentro lo strato che lo muove); fuori scena, il fondo. */
  private fun sheetTop(): Int =
    compose.onAllNodes(sheetPane, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
      ?.toInt()?.coerceIn(0, view.height) ?: view.height

  /**
   * Lo strato esterno del foglio, quello che lo trasla e lo sfuma (il primo strato fra i modificatori del nodo col nome del
   * riquadro): come compone l'opacità, e l'opacità. Per riflessione, come `F6b15FieldsUiTest`.
   */
  private fun sheetLayer(): GraphicsLayer? {
    val node = compose.onAllNodes(sheetPane, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return null
    for (info in node.layoutInfo.getModifierInfo()) {
      val owned = info.extra ?: continue
      val field = owned.javaClass.declaredFields.firstOrNull { it.type.name.endsWith("layer.GraphicsLayer") } ?: continue
      field.isAccessible = true
      return field.get(owned) as? GraphicsLayer
    }
    return null
  }

  private fun glassBytes(): Long = FluidGlassResources.get(compose.activity).budget.usage(FluidMemoryCategory.GLASS).usedBytes

  private data class Frame(
    val index: Int,
    val top: Int,
    val born: Int,
    val gone: Int,
    val measured: Int,
    val strategy: String,
    val alpha: Float,
    val glassKb: Long,
  )

  @Test fun `la salita parte dal fondo e i suoi primi fotogrammi non rifanno il visore`() {
    show()
    val height = view.height
    val glassBefore = glassBytes()
    compose.runOnUiThread { open.value = true }
    Snapshot.sendApplyNotifications()
    val frames = (0 until 24).map { i ->
      advance(16)
      val layer = sheetLayer()
      Frame(
        index = i,
        top = sheetTop(),
        born = counts.born,
        gone = counts.gone,
        measured = counts.measured,
        strategy = layer?.compositingStrategy?.let { strategyName(it) } ?: "-",
        alpha = layer?.alpha ?: -1f,
        glassKb = (glassBytes() - glassBefore) / 1024,
      )
    }
    val table = frames.joinToString("\n") {
      "f%02d %4d ms  bordo %4d px  nato %d  morto %d  misure %d  strato %-13s alfa %.2f  vetro +%d kB".format(
        java.util.Locale.ROOT, it.index, it.index * 16, it.top, it.born, it.gone, it.measured, it.strategy, it.alpha,
        it.glassKb,
      )
    } + "\nnel vetro del foglio, composizione per composizione: ${counts.inSheetGlass}"
    println("F8.27b · la nascita del foglio\n$table")

    val composed = frames.indexOfFirst { it.born > 0 }
    assertTrue("il contenuto si compone:\n$table", composed >= 0)
    val travel = height - frames.last().top
    // In cima: sotto la barra di stato, che Robolectric rimette a zero dopo l'apertura (allora il foglio si ferma allo
    // spazio di 6 dp dal bordo, 12 px). Qui conta che arrivi e si fermi; il posto esatto lo prova F8p27SheetFramesTest.
    assertTrue(
      "il foglio arriva in cima e si ferma:\n$table",
      frames.last().top <= statusBarPx + 40 && frames.takeLast(4).map { it.top }.distinct().size == 1,
    )

    // 1 · Il fotogramma che compone il visore lo tiene sotto lo schermo, e anche il primo della molla: la salita parte dal
    //     fondo, dopo il lavoro.
    assertTrue("fuori dallo schermo mentre si compone:\n$table", frames[composed].top >= height)
    assertTrue("fuori dallo schermo al primo fotogramma della molla:\n$table", frames[composed + 1].top >= height)
    val firstSeen = frames.first { it.top < height }
    assertTrue(
      "il primo fotogramma visibile è nel primo quarto della corsa:\n$table",
      height - firstSeen.top < travel / 4,
    )

    // 2 · Il visore si compone una volta sola, e fuori dal vetro del foglio (che un foglio pagina non ha).
    assertFalse(
      "al primo fotogramma il contenuto sta già fuori dal vetro del foglio: ${counts.inSheetGlass}",
      counts.inSheetGlass.first(),
    )
    assertEquals("il visore nasce una volta sola (non si butta via al primo fotogramma della salita):\n$table", 1, frames.last().born)
    assertEquals("e non muore durante la salita:\n$table", 0, frames.last().gone)

    // 3 · Dal primo fotogramma della molla all'arrivo niente si rimisura: il lavoro è tutto nel fotogramma della nascita.
    val atBirth = frames[composed].measured
    assertTrue(
      "i fotogrammi della salita non rimisurano il visore:\n$table",
      frames.drop(composed + 1).all { it.measured == atBirth },
    )

    // 4 · M1b (R5, `review/R5/w2/opus.md` 8): in salita il foglio pagina è opaco in ogni fotogramma in cui si vede, come
    //     il foglio di Apple. Prima sfumava nel primo quarto della corsa con l'opacità a ogni disegno (`ModulateAlpha`, che
    //     F8.27b aveva messo per non disegnare il foglio in uno strato grande quanto lo schermo), e il fondo del foglio e
    //     quello del visore sfumavano ognuno per conto suo: la striscia in cima più scura, la X e il nome più tenui. Opaco,
    //     non serve né lo strato né l'opacità a ogni disegno; l'uscita sfuma ancora nell'ultimo quarto (`ModulateAlpha`).
    val seen = frames.filter { it.top < height }
    assertTrue("il foglio si vede salire:\n$table", seen.isNotEmpty())
    assertTrue("in salita il foglio pagina è opaco:\n$table", seen.all { it.alpha == 1f })
    assertTrue(
      "se sfuma, niente strato intero (l'opacità a ogni disegno):\n$table",
      frames.filter { it.alpha > 0f && it.alpha < 1f }.all { it.strategy == "ModulateAlpha" },
    )
  }

  private fun strategyName(strategy: CompositingStrategy): String = when (strategy) {
    CompositingStrategy.ModulateAlpha -> "ModulateAlpha"
    CompositingStrategy.Offscreen -> "Offscreen"
    else -> "Auto"
  }
}

/** Quello che il contenuto del foglio dice di sé: nascite, morti, misure e se stava nel vetro del foglio. */
internal class F8p27bCounts {
  var born = 0
  var gone = 0
  var measured = 0
  val inSheetGlass = mutableListOf<Boolean>()
}

/**
 * La «foto» del visore della prova: conta quante volte nasce e muore (un `RememberObserver`), quante volte si misura, e
 * annota a ogni composizione se sta nel vetro di un pannello (`LocalFluidCanvasIsGlass`).
 */
@Composable
private fun CountingPhoto(c: F8p27bCounts) {
  c.inSheetGlass += LocalFluidCanvasIsGlass.current
  remember {
    object : RememberObserver {
      override fun onRemembered() { c.born++ }
      override fun onForgotten() { c.gone++ }
      override fun onAbandoned() = Unit
    }
  }
  Box(
    Modifier.fillMaxSize()
      .layout { measurable, constraints ->
        c.measured++
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
      .background(Color(0xFF2B3A55)),
  )
}
