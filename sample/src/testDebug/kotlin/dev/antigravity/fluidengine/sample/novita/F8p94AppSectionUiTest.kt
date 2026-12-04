package dev.antigravity.fluidengine.sample.novita

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidLog
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackGitHub
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * F8.94 (FY-04 di Fluidify) · La sezione di testo dell'app nel foglio di «Segnala un problema»: il suo interruttore, il
 * testo chiesto solo all'invio (non all'apertura né con «Mostra tutto quello che parte»), nello ZIP e nella issue; spenta
 * non si chiede e resta spenta dopo una ricreazione; la issue aspetta il testo col tasto che lo dice; chiuso il foglio non
 * si apre niente da solo. Le catture in `sample/build/f8-94-catture/` si guardano al PC.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h1400dp-xhdpi")
class F8p94AppSectionUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var app: Application
  private val calls = AtomicInteger()
  private val config = FluidFeedbackConfig("Fluidify", FluidFeedbackGitHub("Casual76", "fluid-engine"))
  private val sectionTag = FluidFeedbackTags.include("sezione:soloist")
  private lateinit var state: FluidFeedbackState

  @Before fun start() {
    app = ApplicationProvider.getApplicationContext()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
    FluidReportSections.clear()
    compose.mainClock.autoAdvance = false
    // Sul JVM il FileProvider non trova le sue radici: gli Uri li dà la prova (come in F8p10StagingTest).
    FluidShareFiles.overrideUrisForTesting { Uri.fromFile(it) }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidReportSections.clear()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
  }

  private fun addSoloist(text: suspend () -> String = { "2026-12-03 12:00:01.123 engine avvio\naccount marta.rossi@example.com" }) {
    FluidDiagnostics.addSection("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
      calls.incrementAndGet()
      text()
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun awaitReal(timeoutMillis: Long, condition: () -> Boolean) {
    val end = System.nanoTime() + timeoutMillis * 1_000_000
    while (!condition()) {
      assertTrue("non è successo in $timeoutMillis ms veri", System.nanoTime() < end)
      advance(16)
      Thread.sleep(5)
    }
  }

  @Composable
  private fun Screen(theme: ThemeMode) {
    FluidTheme(settings = EngineSettings(themeMode = theme), systemBars = false) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        LocalFluidGlassModalHostState provides host,
      ) {
        Box(Modifier.fillMaxSize()) {
          state = rememberFluidFeedbackState(config, diagnostics = null)
          FluidFeedbackHost(state) { Text("Pagina") }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun roots(view: View): List<ViewRootForTest> = listOfNotNull(view as? ViewRootForTest) +
    ((view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { roots(group.getChildAt(it)) } }.orEmpty())

  private fun visibility(view: View): Int {
    val chain = generateSequence(view) { it.parent as? View }.map { it.visibility }.toList()
    return when {
      View.GONE in chain -> View.GONE
      View.INVISIBLE in chain -> View.INVISIBLE
      else -> View.VISIBLE
    }
  }

  /** Le radici che la prova di Compose aspetterebbe (la stessa regola del suo `ComposeIdlingResource`). */
  private fun waiting(): List<ViewRootForTest> = roots(compose.activity.window.decorView).filter { root ->
    root.hasPendingMeasureOrLayout && root.isLifecycleInResumedState && when (visibility(root.view)) {
      View.GONE -> false
      View.INVISIBLE -> root.view.isLayoutRequested
      else -> true
    }
  }

  /**
   * Avanza i fotogrammi finché la finestra non ha più niente da disporre. Serve prima di leggere la semantica dopo un
   * cambio: con l'orologio fermo la prova di Compose aspetta per sempre una disposizione rimasta in sospeso. Se non si
   * ferma mai (qualcosa che si ridispone a ogni fotogramma) la prova cade qui, invece di restare appesa.
   */
  private fun settle(ms: Long = 600) {
    advance(ms)
    var frames = 0
    while (waiting().isNotEmpty()) {
      assertTrue(
        "ancora da disporre dopo $frames fotogrammi in più: " + waiting().joinToString { root ->
          "${root.view.javaClass.simpleName} ${root.view.width}x${root.view.height} visibilità ${visibility(root.view)} " +
            "richiesta ${root.view.isLayoutRequested}"
        },
        frames++ < 120,
      )
      // Come la prova di Compose in Robolectric: senza chiederlo, una disposizione rimasta in sospeso non parte.
      waiting().forEach { it.view.requestLayout() }
      advance(16)
    }
  }

  /** Il foglio aperto, con le informazioni raccolte e una frase scritta. */
  private fun open() {
    advance(200)
    state.open()
    awaitReal(8_000) { state.info != null }
    settle(800)
    compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidFeedbackTags.Description)))
      .performTextInput("Soloist non parte")
    settle()
  }

  private fun show(theme: ThemeMode = ThemeMode.LIGHT) {
    compose.setContent { Screen(theme) }
    open()
  }

  private fun tap(tag: String) {
    compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    settle()
  }

  private fun toggle(tag: String): ToggleableState? =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState)

  private fun preview(): String = compose.onNodeWithTag(FluidFeedbackTags.Preview).fetchSemanticsNode().config
    .getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }

  private fun shareSheetReady(): Boolean = compose.onAllNodesWithTag(FluidShareSheetTags.Sheet).fetchSemanticsNodes().isNotEmpty() &&
    compose.onAllNodesWithTag(FluidShareSheetTags.Preparing).fetchSemanticsNodes().isEmpty()

  private fun zip(): Map<String, String> {
    val file = File(app.cacheDir, FluidShareFiles.Folder).walkTopDown().filter { it.isFile && it.name.endsWith(".zip") }
      .maxByOrNull { it.lastModified() }!!
    return ZipInputStream(file.inputStream()).use { z ->
      generateSequence { z.nextEntry }.map { it.name to String(z.readBytes(), Charsets.UTF_8) }.toList()
    }.toMap()
  }

  private fun copyWindow(): Bitmap {
    Snapshot.sendApplyNotifications()
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun capture(name: String) {
    // Un disegno a perdere prima (il primo può uscire vuoto).
    copyWindow()
    advance(1_000)
    val image = copyWindow()
    val dir = File("build/f8-94-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.94 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  @Test
  fun sezione_ilTestoSiChiedeSoloAllInvio() {
    addSoloist()
    FluidLog.event("sync", "Sincronizzati 3 brani")
    show()
    // Un interruttore col nome della sezione, acceso; la funzione non si è chiamata.
    assertEquals(ToggleableState.On, toggle(sectionTag))
    val row = compose.onNodeWithTag(sectionTag).fetchSemanticsNode().config
    assertEquals(
      listOf("Registro di Soloist, Il testo si prende quando mandi, senza dati personali"),
      row.getOrNull(SemanticsProperties.ContentDescription),
    )
    tap(FluidFeedbackTags.PreviewToggle)
    val shown = preview()
    assertTrue(shown, shown.contains("Registro di Soloist"))
    assertTrue(shown, shown.contains("Il testo si prende quando mandi"))
    assertFalse(shown, shown.contains("engine avvio"))
    assertEquals("né l'apertura né l'anteprima chiamano la funzione", 0, calls.get())
    capture("it-chiaro-anteprima.png")

    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(8_000) { shareSheetReady() }
    settle(800)
    assertEquals(1, calls.get())
    val entries = zip()
    assertEquals("2026-12-03 12:00:01.123 engine avvio\r\naccount «[email]»\r\n", entries.getValue("sezione-soloist.txt"))
    assertTrue(entries.getValue("LEGGIMI.txt").contains("- sezione-soloist.txt: Registro di Soloist"))
  }

  @Test
  fun sezione_catturaInScuro() {
    addSoloist()
    show(ThemeMode.DARK)
    capture("it-scuro-foglio.png")
    tap(FluidFeedbackTags.PreviewToggle)
    capture("it-scuro-anteprima.png")
    assertEquals(0, calls.get())
  }

  @Test
  fun sezione_spentaNonSiChiedeERestaSpentaDopoUnaRicreazione() {
    addSoloist()
    val restoration = StateRestorationTester(compose)
    restoration.setContent { Screen(ThemeMode.LIGHT) }
    open()
    tap(sectionTag)
    assertEquals(setOf("soloist"), state.draft.excludedSections)
    assertEquals(ToggleableState.Off, toggle(sectionTag))
    restoration.emulateSavedInstanceStateRestore()
    awaitReal(8_000) { state.info != null }
    settle(800)
    assertEquals(setOf("soloist"), state.draft.excludedSections)
    assertEquals(ToggleableState.Off, toggle(sectionTag))
    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(8_000) { shareSheetReady() }
    assertEquals("spenta: la funzione non si chiama", 0, calls.get())
    assertNull(zip()["sezione-soloist.txt"])
  }

  @Test
  fun sezione_laIssueAspettaIlTestoEPoiSiApre() {
    val gate = CompletableDeferred<Unit>()
    addSoloist { gate.await(); "2026-12-03 12:00:01.123 engine avvio" }
    show()
    compose.onNodeWithTag(FluidFeedbackTags.OpenIssue).performClick()
    awaitReal(4_000) { calls.get() == 1 }
    advance(200)
    // Mentre aspetta: niente browser, e i due tasti spenti.
    assertNull(shadowOf(app).peekNextStartedActivity())
    for (tag in listOf(FluidFeedbackTags.OpenIssue, FluidFeedbackTags.SendFile)) {
      assertNotNull(tag, compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled))
    }
    gate.complete(Unit)
    awaitReal(8_000) { shadowOf(app).peekNextStartedActivity() != null }
    advance(400)
    val started: Intent = shadowOf(app).nextStartedActivity
    val body = started.data!!.getQueryParameter("body")!!
    assertTrue(body, body.contains("<details><summary>Registro di Soloist</summary>"))
    assertTrue(body, body.contains("2026-12-03 12:00:01.123 engine avvio"))
    assertEquals(1, calls.get())
    assertFalse(state.isOpen)
  }

  @Test
  fun sezione_chiusoIlFoglioNonSiApreNienteDaSolo() {
    val gate = CompletableDeferred<Unit>()
    val done = CompletableDeferred<Unit>()
    addSoloist {
      gate.await()
      done.complete(Unit)
      "tardi"
    }
    show()
    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(4_000) { calls.get() == 1 }
    state.close()
    advance(800)
    gate.complete(Unit)
    awaitReal(4_000) { done.isCompleted }
    // Il tempo di scrivere lo ZIP, se mai saltasse fuori.
    repeat(40) {
      advance(32)
      Thread.sleep(10)
    }
    assertTrue(compose.onAllNodesWithTag(FluidShareSheetTags.Sheet).fetchSemanticsNodes().isEmpty())
    assertFalse(state.isOpen)
    assertEquals("la bozza resta", "Soloist non parte", state.draft.description)
  }
}
