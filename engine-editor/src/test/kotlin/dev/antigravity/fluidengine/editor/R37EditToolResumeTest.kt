package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolsScope
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Modifier as JvmModifier
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
 * R37 · E-109 · «Modifica» nel visore dei file (`fluidImageEditTool`) che riapre una modifica dov'era:
 *
 * - aperto con `resume` lo strumento mostra la ricetta, `initial` resta la foto com'e' e `hasChanges` e' vero;
 * - `resume` e' **per pagina**, come `initial`: con due foto e la ricetta solo per la seconda, «Modifica» sulla prima
 *   parte dalla foto com'e', sulla seconda dalla ricetta, e la lambda si chiama con lo stesso indice e nello stesso
 *   momento di `initial`;
 * - senza `resume` parte da `initial`, come prima, e le forme di prima (anche quella del `sample`, con la sola lambda in
 *   coda) si risolvono ancora sulla firma di prima;
 * - dopo una ricreazione lo strumento ha il lavoro fatto, non di nuovo `resume`;
 * - la firma di prima resta pubblica e non sintetica (la prova per riflessione delle R36).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-xhdpi")
class R37EditToolResumeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val strings = FluidImageEditorStrings()
  private val photo = FluidEditorSource.bitmap(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888))

  /** La ricetta della sessione di prima: la foto girata a sinistra e un po' piu' luminosa. */
  private val recipe = FluidImageEdit(geometry = FluidCropGeometry().rotatedLeft()).with(FluidAdjustment.Exposure, 40f)

  private var editTool: FluidImageEditTool? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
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

  /** Aspetta [condition] in tempo vero (fino a 20 s), facendo girare l'orologio e il looper. */
  private fun await(what: String, condition: () -> Boolean) {
    val until = System.currentTimeMillis() + 20_000
    while (!condition() && System.currentTimeMillis() < until) {
      advance(32)
      Thread.sleep(5)
    }
    assertTrue("non e' arrivato: $what", condition())
  }

  /** Il visore con una foto e lo strumento «Modifica»; [register] dice come lo strumento e' scritto (la forma da provare). */
  private fun content(
    count: Int = 1, startPage: Int = 0, register: FluidViewerToolsScope.(FluidImageEditTool) -> Unit,
  ): @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings() }) {
      val edit = rememberFluidImageEditTool()
      editTool = edit
      // Un contenuto ricordato: il visore chiama `content` spesso (le trappole dei visori).
      val page = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize()) } }
      FluidFileViewer(count = count, initial = startPage, content = { page }, tools = { register(edit) }, onBack = {})
    }
  }

  private fun openTool() {
    advance(600)
    await("lo strumento nella capsula") {
      compose.onAllNodes(hasContentDescription("Modifica") and hasClickAction(), useUnmergedTree = false)
        .fetchSemanticsNodes().isNotEmpty()
    }
    compose.onAllNodes(hasContentDescription("Modifica") and hasClickAction())[0]
      .performSemanticsAction(SemanticsActions.OnClick)
    advance(400)
    await("l'editor nel visore") { editTool?.state != null }
  }

  // --- `resume` ------------------------------------------------------------------------------------------------------

  @Test fun `lo strumento aperto con resume mostra la ricetta e hasChanges e vero`() {
    compose.setContent(content { edit ->
      fluidImageEditTool(edit, source = { photo }, resume = { recipe }, label = "Modifica", strings = strings) { _, _ -> }
    })
    openTool()
    val state = editTool!!.state!!
    assertEquals("lo strumento mostra la ricetta ripresa", recipe, state.edit)
    assertEquals("la foto com'e' resta il punto di partenza", FluidImageEdit.Original, state.initial)
    assertTrue("la ricetta e' diversa dalla foto com'e'", state.hasChanges)
    assertFalse("la ripresa non e' un passo da annullare", state.canUndo)
    assertTrue("e' lo strumento dentro il visore: non il ritaglio", !state.cropOnly)
  }

  @Test fun `con resume e initial lo strumento riparte da resume e hasChanges guarda initial`() {
    val start = FluidImageEdit(geometry = FluidCropGeometry().flippedHorizontally())
    compose.setContent(content { edit ->
      fluidImageEditTool(edit, source = { photo }, initial = { start }, resume = { recipe }, label = "Modifica", strings = strings) { _, _ -> }
    })
    openTool()
    val state = editTool!!.state!!
    assertEquals(recipe, state.edit)
    assertEquals(start, state.initial)
    assertTrue(state.hasChanges)
    state.revertToOriginal()
    assertTrue("tornare all'originale non e' tornare alla partenza data", state.hasChanges)
    state.undo()
    assertEquals(recipe, state.edit)
  }

  @Test fun `senza resume lo strumento parte da initial come prima`() {
    compose.setContent(content { edit ->
      fluidImageEditTool(edit, source = { photo }, initial = { recipe }, label = "Modifica", strings = strings) { _, _ -> }
    })
    openTool()
    val state = editTool!!.state!!
    assertEquals(recipe, state.edit)
    assertEquals(recipe, state.initial)
    assertFalse("la ricetta data e' anche la partenza: niente da perdere", state.hasChanges)
  }

  @Test fun `la forma del sample con la sola lambda in coda si apre sulla foto com'e`() {
    // Come `F8p15Scenes`: `fluidImageEditTool(editTool, source = { … }) { i, edit -> … }`, e il nome si legge in italiano.
    compose.setContent(content { edit ->
      fluidImageEditTool(edit, source = { photo }) { _, _ -> }
    })
    openTool()
    val state = editTool!!.state!!
    assertEquals(FluidImageEdit.Original, state.edit)
    assertFalse(state.hasChanges)
  }

  // --- Per pagina ----------------------------------------------------------------------------------------------------

  private val second = FluidEditorSource.bitmap(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888))

  /** Due foto: la ricetta e' solo della seconda. Le chiamate di `initial` e `resume` si registrano in [calls]. */
  private fun twoPhotos(startPage: Int, calls: MutableList<String>): @Composable () -> Unit = content(count = 2, startPage = startPage) { edit ->
    fluidImageEditTool(
      edit,
      source = { i -> if (i == 0) photo else second },
      initial = { i -> calls += "initial:$i"; FluidImageEdit.Original },
      resume = { i -> calls += "resume:$i"; if (i == 1) recipe else null },
      label = "Modifica", strings = strings,
    ) { _, _ -> }
  }

  @Test fun `con due foto e la ricetta solo per la seconda Modifica sulla prima parte dalla foto com'e`() {
    val calls = mutableListOf<String>()
    compose.setContent(twoPhotos(startPage = 0, calls))
    advance(600)
    assertEquals("finche' lo strumento e' chiuso non si chiama niente: ${calls.toList()}", emptyList<String>(), calls.toList())
    openTool()
    val state = editTool!!.state!!
    assertEquals("la prima foto non ha ricetta: si apre com'e'", FluidImageEdit.Original, state.edit)
    assertFalse(state.hasChanges)
    assertTrue("la lambda e' chiamata per la pagina davanti: ${calls.toList()}", "resume:0" in calls)
    assertFalse("e non per l'altra: ${calls.toList()}", "resume:1" in calls)
  }

  @Test fun `con due foto e la ricetta solo per la seconda Modifica sulla seconda parte dalla ricetta`() {
    val calls = mutableListOf<String>()
    compose.setContent(twoPhotos(startPage = 1, calls))
    advance(600)
    assertEquals("finche' lo strumento e' chiuso non si chiama niente: ${calls.toList()}", emptyList<String>(), calls.toList())
    openTool()
    val state = editTool!!.state!!
    assertEquals("la seconda foto riparte dalla sua ricetta", recipe, state.edit)
    assertEquals(FluidImageEdit.Original, state.initial)
    assertTrue(state.hasChanges)
    assertTrue("la lambda e' chiamata per la pagina davanti: ${calls.toList()}", "resume:1" in calls)
    assertFalse("e non per l'altra: ${calls.toList()}", "resume:0" in calls)
  }

  @Test fun `resume si chiama con lo stesso indice e nello stesso momento di initial`() {
    val calls = mutableListOf<String>()
    compose.setContent(twoPhotos(startPage = 1, calls))
    openTool()
    advance(300)
    // Ogni volta che il visore compone lo strumento chiama `initial(i)` e subito dopo `resume(i)`, con lo stesso `i`.
    val all = calls.toList()
    assertTrue("almeno una chiamata: $all", all.isNotEmpty())
    assertEquals("a coppie: $all", 0, all.size % 2)
    all.chunked(2).forEach { (a, b) ->
      assertTrue("initial prima: $all", a.startsWith("initial:"))
      assertEquals("lo stesso indice: $all", a.removePrefix("initial:"), b.removePrefix("resume:"))
      assertTrue(b.startsWith("resume:"))
    }
  }

  @Test fun `«Fine» dello strumento da la ricetta ripresa e il lavoro fatto dopo`() {
    var done: Pair<Int, FluidImageEdit>? = null
    compose.setContent(content { edit ->
      fluidImageEditTool(edit, source = { photo }, resume = { recipe }, label = "Modifica", strings = strings) { i, e -> done = i to e }
    })
    openTool()
    val state = editTool!!.state!!
    state.flip()
    advance(100)
    compose.onAllNodes(hasContentDescription("Fine") and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
    advance(300)
    assertNotNull("«Fine» del visore chiama onDone", done)
    assertEquals(0, done!!.first)
    assertEquals("la ricetta data all'app e' quella con la modifica fatta sopra la ripresa", state.edit, done!!.second)
    assertNotEquals(recipe, done!!.second)
  }

  // --- La ricreazione ------------------------------------------------------------------------------------------------

  @Test fun `dopo una ricreazione lo strumento ha il lavoro fatto e non di nuovo resume`() {
    // La ricreazione a mano: con l'orologio fermo `StateRestorationTester` spegne e riaccende nello stesso fotogramma e non
    // succede niente. Qui il contenuto si toglie, si avanza, e si rimette con un registro che riparte dal salvato.
    var registry by mutableStateOf(SaveableStateRegistry(null) { true })
    var shown by mutableStateOf(true)
    val body = content { edit ->
      fluidImageEditTool(edit, source = { photo }, resume = { recipe }, label = "Modifica", strings = strings) { _, _ -> }
    }
    compose.setContent {
      CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { if (shown) body() }
    }
    openTool()
    val before = editTool!!.state!!
    before.rotateLeft()
    before.setAdjustment(FluidAdjustment.Exposure, 70f)
    before.commit()
    advance(200)
    val worked = before.edit
    assertNotEquals(recipe, worked)
    // Il processo si ricrea: il contenuto esce, lo stato salvato si porta in un registro nuovo, il contenuto rientra.
    val savedValues = registry.performSave()
    shown = false
    advance(300)
    registry = SaveableStateRegistry(savedValues) { true }
    shown = true
    advance(600)
    await("lo strumento ricreato") { editTool?.state != null && editTool?.state !== before }
    val after = editTool!!.state!!
    assertEquals("il lavoro fatto resta, resume non lo cancella", worked, after.edit)
    assertEquals(FluidImageEdit.Original, after.initial)
    assertTrue(after.hasChanges)
  }

  // --- Le firme ------------------------------------------------------------------------------------------------------

  private fun toolMethods() = Class.forName("dev.antigravity.fluidengine.editor.FluidImageEditTool" + "Kt").declaredMethods
    .filter { it.name == "fluidImageEditTool" }

  @Test fun `la firma di prima di fluidImageEditTool resta pubblica e non sintetica`() {
    val old = listOf(
      FluidViewerToolsScope::class.java, FluidImageEditTool::class.java, Function1::class.java, Function1::class.java,
      String::class.java, FluidImageEditorStrings::class.java, List::class.java, String::class.java, Function2::class.java,
    )
    val found = toolMethods().filter { it.parameterTypes.toList() == old }
    assertEquals("un solo metodo con la firma di prima (R36): ${toolMethods()}", 1, found.size)
    val method = found.single()
    assertFalse("la firma di prima non deve essere sintetica (DeprecationLevel.HIDDEN)", method.isSynthetic)
    assertTrue(JvmModifier.isPublic(method.modifiers))
    assertTrue(JvmModifier.isStatic(method.modifiers))
    assertEquals(Void.TYPE, method.returnType)
    // E quella nuova, con `resume` (per pagina: una funzione) dopo `initial`, c'e' accanto.
    val fresh = toolMethods().filter {
      it.parameterTypes.toList() == old.take(4) + Function1::class.java + old.drop(4)
    }
    assertEquals("la firma nuova c'e' accanto: ${toolMethods()}", 1, fresh.size)
    assertFalse(fresh.single().isSynthetic)
    assertTrue(JvmModifier.isPublic(fresh.single().modifiers))
  }
}
