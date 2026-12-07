@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidExpandableSearch
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPillDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSearchCategory
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSearchResultItem
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextFieldErrorStyle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Prove UI Compose/Robolectric SDK 35 per Ondata B · P6 (F8.142b — vero vetro liquido AGSL `GlassBody8`):
 * - Goccia `×` su [FluidTextField] che si stacca e si rifonde nel campo SDF (LTR + RTL) con bersaglio ≥ 48 dp;
 * - Scossa errore `200 ms` + rispetto di `reducedMotion`;
 * - [FluidInputErrorPill] in vetro liquido tinto (entrata, semantica, auto-hide, trigger ripetuto) e integrità di `Inline`;
 * - [FluidExpandableSearch] e overload espandibile di [FluidSearchField]: singolo corpo di vetro in tempo `quick`
 *   (~250 ms apertura / ~200 ms chiusura), filtro chip, selezione risultato, 100% e 200%, `reducedMotion`;
 * - Sonda `FluidGlassDiagnostics.totalCaptures`: **0 ricatture extra a riposo** per [FluidTextField],
 *   [FluidInputErrorPill] e [FluidExpandableSearch] sulla pipeline `drawBackdrop` reale.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h740dp-xhdpi")
class F8p142InputAndExpandableSearchUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var rootView: View

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(ms: Int) {
    repeat(((ms + 15) / 16).coerceAtLeast(1)) { stepFrame() }
  }

  @Composable
  private fun Harness(
    dark: Boolean = false,
    fontScale: Float = 1f,
    reducedMotion: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    content: @Composable () -> Unit,
  ) {
    val density = LocalDensity.current
    val settings = remember(dark) {
      EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
    }
    FluidTheme(settings = settings) {
      rootView = LocalView.current
      val pageBackdrop = rememberGlassBackdrop()
      val bgBrush = if (dark) {
        Brush.verticalGradient(listOf(Color(0xFF10131C), Color(0xFF171B28), Color(0xFF12141B)))
      } else {
        Brush.verticalGradient(listOf(Color(0xFFE9EFFA), Color(0xFFF3F6FC), Color(0xFFEEF1F7)))
      }
      CompositionLocalProvider(
        LocalDensity provides Density(density.density, fontScale),
        LocalLayoutDirection provides layoutDirection,
        LocalFluidLabels provides FluidLabels(),
        LocalFluidMotionPolicy provides FluidMotionPolicy(if (reducedMotion) 0f else 1f),
        LocalGlassBackdrop provides pageBackdrop,
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .glassBackdropSource(pageBackdrop)
              .background(bgBrush),
          )
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(20.dp),
          ) {
            content()
          }
        }
      }
    }
  }

  private val sampleCategories = listOf(
    FluidSearchCategory("note", "Note", FluidIcons.Description),
    FluidSearchCategory("file", "File", FluidIcons.Folder),
    FluidSearchCategory("posta", "Posta", FluidIcons.Inbox),
    FluidSearchCategory("contatti", "Persone", FluidIcons.Person),
  )

  private val sampleResults = listOf(
    FluidSearchResultItem("1", "Note di progetto", "Aggiornate 5 minuti fa", "note", "Note", FluidIcons.Description),
    FluidSearchResultItem("2", "Notizie settimanali", "Newsletter · 3 allegati", "posta", "Posta", FluidIcons.Inbox),
    FluidSearchResultItem("3", "Note vocali.m4a", "Archivio locale · 4,2 MB", "file", "File", FluidIcons.Folder),
    FluidSearchResultItem("4", "Nota spese dicembre", "Documento condiviso", "file", "File", FluidIcons.Folder),
  )

  @Test
  fun `goccia cancella si stacca quando compare del testo, si rifonde allo svuotamento e rispetta RTL`() {
    compose.mainClock.autoAdvance = false
    var text by mutableStateOf("")
    var direction by mutableStateOf(LayoutDirection.Ltr)

    compose.setContent {
      Harness(layoutDirection = direction) {
        FluidTextField(
          value = text,
          onValueChange = { text = it },
          placeholder = "Email",
          modifier = Modifier.testTag("campo"),
        )
      }
    }
    advanceFrames(200)

    compose.onNodeWithContentDescription("Cancella").assertDoesNotExist()

    compose.onNode(hasSetTextAction()).performTextInput("alessio@pampa.it")
    advanceFrames(500)
    assertEquals("alessio@pampa.it", text)

    val clearNode = compose.onNodeWithContentDescription("Cancella")
    clearNode.assertHasClickAction()
    clearNode.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    clearNode.assertWidthIsAtLeast(48.dp)
    clearNode.assertHeightIsAtLeast(48.dp)

    val fieldBoundsLtr = compose.onNodeWithTag("campo").fetchSemanticsNode().boundsInRoot
    val clearBoundsLtr = clearNode.fetchSemanticsNode().boundsInRoot
    assertTrue("in LTR la goccia × deve stare sul lato destro", clearBoundsLtr.center.x > fieldBoundsLtr.center.x)

    direction = LayoutDirection.Rtl
    advanceFrames(120)
    val fieldBoundsRtl = compose.onNodeWithTag("campo").fetchSemanticsNode().boundsInRoot
    val clearBoundsRtl = compose.onNodeWithContentDescription("Cancella").fetchSemanticsNode().boundsInRoot
    assertTrue("in RTL la goccia × deve stare sul lato sinistro", clearBoundsRtl.center.x < fieldBoundsRtl.center.x)

    compose.onNodeWithContentDescription("Cancella").performClick()
    advanceFrames(400)
    assertEquals("", text)
    compose.onNodeWithContentDescription("Cancella").assertDoesNotExist()
  }

  @Test
  fun `scossa errore 200 ms si avvia allo stato errore e si azzera con reducedMotion`() {
    compose.mainClock.autoAdvance = false
    var isError by mutableStateOf(false)
    var trigger by mutableIntStateOf(0)
    var reduced by mutableStateOf(false)

    compose.setContent {
      Harness(reducedMotion = reduced) {
        FluidTextField(
          value = "non-valida",
          onValueChange = {},
          label = "Email",
          isError = isError,
          supportingText = if (isError) "Inserisci un indirizzo email valido" else null,
          errorTrigger = trigger,
          errorStyle = FluidTextFieldErrorStyle.Pill,
          modifier = Modifier.testTag("campo-errore"),
        )
      }
    }
    advanceFrames(120)
    val restLeft = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left

    isError = true
    var sawDisplacement = false
    repeat(14) {
      stepFrame()
      val left = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left
      if (kotlin.math.abs(left - restLeft) > 0.25f) sawDisplacement = true
    }
    assertTrue("la scossa errore deve produrre uno spostamento orizzontale nei 200 ms", sawDisplacement)
    advanceFrames(180)
    assertEquals(restLeft, compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left, 0.5f)
    compose.onNodeWithText("Inserisci un indirizzo email valido").assertExists()

    reduced = true
    advanceFrames(64)
    trigger++
    var movedUnderReduced = false
    repeat(15) {
      stepFrame()
      val left = compose.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.left
      if (kotlin.math.abs(left - restLeft) > 0.25f) movedUnderReduced = true
    }
    assertFalse("con reducedMotion attivo il campo non deve mai tremare", movedUnderReduced)
  }

  @Test
  fun `pillola errore in vetro tinto supporta scomparsa automatica, re-trigger e lascia intatto Inline`() {
    compose.mainClock.autoAdvance = false
    val shownEvents = mutableListOf<Boolean>()
    var visible by mutableStateOf(false)
    var trigger by mutableIntStateOf(0)

    compose.setContent {
      Harness {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          FluidTextField(
            value = "abc",
            onValueChange = {},
            isError = true,
            supportingText = "Errore classico in linea",
          )
          FluidInputErrorPill(
            message = "Indirizzo non valido",
            visible = visible,
            hideAfterMillis = FluidInputErrorPillDefaults.AutoHideMillis,
            trigger = trigger,
            onShownChange = { shownEvents += it },
          )
        }
      }
    }
    advanceFrames(100)
    compose.onNodeWithText("Errore classico in linea").assertExists()
    compose.onNodeWithText("Indirizzo non valido").assertDoesNotExist()

    visible = true
    advanceFrames(300)
    compose.onNodeWithText("Indirizzo non valido").assertExists()
    assertEquals(listOf(true), shownEvents)

    advanceFrames(2300)
    compose.onNodeWithText("Indirizzo non valido").assertDoesNotExist()
    assertEquals(listOf(true, false), shownEvents)

    trigger++
    advanceFrames(300)
    compose.onNodeWithText("Indirizzo non valido").assertExists()
    assertEquals(listOf(true, false, true), shownEvents)
  }

  @Test
  fun `ricerca espandibile cresce verso il basso in un solo corpo di vetro in tempo quick e filtra risultati`() {
    compose.mainClock.autoAdvance = false
    var query by mutableStateOf("")
    var selectedCategory by mutableStateOf<String?>(null)
    var picked by mutableStateOf<FluidSearchResultItem?>(null)

    compose.setContent {
      Harness {
        FluidExpandableSearch(
          query = query,
          onQueryChange = { query = it },
          results = sampleResults,
          onResultClick = { picked = it },
          categories = sampleCategories,
          selectedCategoryId = selectedCategory,
          onCategorySelect = { selectedCategory = it },
          placeholder = "Cerca ovunque",
          modifier = Modifier.testTag("ricerca"),
        )
      }
    }
    advanceFrames(150)

    val closedBounds = compose.onNodeWithTag("ricerca").fetchSemanticsNode().boundsInRoot
    val density = rootView.resources.displayMetrics.density
    val closedDp = closedBounds.height / density
    assertTrue("da chiusa la barra deve stare intorno ai 52 dp, trovato $closedDp dp", closedDp in 50f..60f)

    compose.onNode(hasSetTextAction()).performTextInput("not")
    advanceFrames(80)
    val midOpenHeight = compose.onNodeWithTag("ricerca").fetchSemanticsNode().boundsInRoot.height
    advanceFrames(280)
    val openBounds = compose.onNodeWithTag("ricerca").fetchSemanticsNode().boundsInRoot
    assertTrue("a ~80 ms la barra deve essere già in espansione ($midOpenHeight > ${closedBounds.height})", midOpenHeight > closedBounds.height + 5f)
    assertTrue("da aperta deve contenere chip e risultati (${openBounds.height} > ${closedBounds.height * 2})", openBounds.height > closedBounds.height * 2.5f)

    val firstRowBounds = compose.onNodeWithText("Note di progetto").fetchSemanticsNode().boundsInRoot
    assertTrue("la riga deve stare dentro il corpo unico di vetro", firstRowBounds.top >= openBounds.top && firstRowBounds.bottom <= openBounds.bottom + 1f)

    compose.onNode(hasText("File") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
    advanceFrames(260)
    assertEquals("file", selectedCategory)
    compose.onNodeWithText("Note vocali.m4a").assertExists()
    compose.onNodeWithText("Note di progetto").assertDoesNotExist()

    compose.onNodeWithText("Note vocali.m4a").performClick()
    advanceFrames(80)
    assertEquals("3", picked?.id)

    // Goccia `×` staccata nella barra di ricerca: bersaglio >= 48 dp sul lato destro e cliccabile per svuotare.
    val searchClear = compose.onNodeWithContentDescription("Cancella")
    searchClear.assertHasClickAction()
    searchClear.assertWidthIsAtLeast(48.dp)
    searchClear.assertHeightIsAtLeast(48.dp)
    val searchClearBounds = searchClear.fetchSemanticsNode().boundsInRoot
    assertTrue("la goccia × della ricerca sta sul lato destro in LTR", searchClearBounds.center.x > openBounds.center.x)

    selectedCategory = null
    searchClear.performClick()
    advanceFrames(208)
    assertEquals("", query)
    val nearClosedBounds = compose.onNodeWithTag("ricerca").fetchSemanticsNode().boundsInRoot
    val remainingFraction = (nearClosedBounds.height - closedBounds.height) /
      (openBounds.height - closedBounds.height).coerceAtLeast(1f)
    assertTrue("a ~200 ms la chiusura deve lasciare meno del 6% ($remainingFraction)", remainingFraction <= 0.06f)
    advanceFrames(180)
    val reclosedBounds = compose.onNodeWithTag("ricerca").fetchSemanticsNode().boundsInRoot
    assertEquals("dopo la chiusura l'altezza deve tornare a quella chiusa", closedBounds.height, reclosedBounds.height, 1.5f)
    compose.onNodeWithContentDescription("Cancella").assertDoesNotExist()
  }

  @Test
  fun `chip filtro della ricerca emette aptica Tick e rimane reattivo con e senza reducedMotion`() {
    compose.mainClock.autoAdvance = false
    val played = mutableListOf<FluidHapticEvent>()
    val recorder = object : FluidHaptics {
      override val engine: FluidHapticEngine = FluidHapticEngine.Platform
      override fun play(event: FluidHapticEvent) {
        played += event
      }
    }
    var selectedCategory by mutableStateOf<String?>(null)
    var reduced by mutableStateOf(false)

    compose.setContent {
      Harness(reducedMotion = reduced) {
        CompositionLocalProvider(LocalFluidHaptics provides recorder) {
          FluidExpandableSearch(
            query = "not",
            onQueryChange = {},
            results = sampleResults,
            onResultClick = {},
            categories = sampleCategories,
            selectedCategoryId = selectedCategory,
            onCategorySelect = { selectedCategory = it },
            expanded = true,
            placeholder = "Cerca ovunque",
          )
        }
      }
    }
    advanceFrames(260)

    compose.onNode(hasText("Note") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
    advanceFrames(400)
    assertEquals("note", selectedCategory)
    assertTrue("la selezione del chip filtro deve emettere FluidHapticEvent.Tick ($played)", played.contains(FluidHapticEvent.Tick))

    played.clear()
    reduced = true
    advanceFrames(64)
    compose.onNode(hasText("Posta") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
    advanceFrames(64)
    assertEquals("posta", selectedCategory)
    assertTrue("anche con reducedMotion la selezione chip emette Tick ($played)", played.contains(FluidHapticEvent.Tick))
  }

  @Test
  fun `ricerca espandibile rispetta reducedMotion, scala 200 percento e overload retrocompatibile FluidSearchField`() {
    compose.mainClock.autoAdvance = false
    var expanded by mutableStateOf(false)
    var fieldExpanded by mutableStateOf(false)
    var fontScale by mutableStateOf(1f)
    var tapped by mutableStateOf(false)

    compose.setContent {
      Harness(fontScale = fontScale, reducedMotion = true) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          FluidExpandableSearch(
            query = if (expanded) "not" else "",
            onQueryChange = {},
            results = sampleResults.take(2),
            onResultClick = { tapped = true },
            categories = sampleCategories.take(2),
            selectedCategoryId = null,
            onCategorySelect = {},
            expanded = expanded,
            placeholder = "Cerca nei documenti",
            modifier = Modifier.testTag("exp-reduced"),
          )
          FluidSearchField(
            query = if (fieldExpanded) "doc" else "",
            onQueryChange = {},
            placeholder = "Cerca",
            autoFocus = false,
            resultsExpanded = fieldExpanded,
            resultsContent = {
              Column(Modifier.padding(12.dp)) {
                Text("Risultato da FluidSearchField")
              }
            },
            modifier = Modifier.testTag("sf-expandable"),
          )
        }
      }
    }
    advanceFrames(64)
    val closedH = compose.onNodeWithTag("exp-reduced").fetchSemanticsNode().boundsInRoot.height
    val sfClosedH = compose.onNodeWithTag("sf-expandable").fetchSemanticsNode().boundsInRoot.height

    expanded = true
    fieldExpanded = true
    advanceFrames(32)
    val openH = compose.onNodeWithTag("exp-reduced").fetchSemanticsNode().boundsInRoot.height
    val sfOpenH = compose.onNodeWithTag("sf-expandable").fetchSemanticsNode().boundsInRoot.height
    assertTrue("apertura istantanea con reducedMotion ($openH > $closedH)", openH > closedH * 2f)
    assertTrue("FluidSearchField con resultsContent cresce verso il basso ($sfOpenH > $sfClosedH)", sfOpenH > sfClosedH)
    compose.onNodeWithText("Risultato da FluidSearchField").assertExists()

    fontScale = 2.0f
    advanceFrames(64)
    val rootWidth = rootView.width.toFloat()
    val expBounds200 = compose.onNodeWithTag("exp-reduced").fetchSemanticsNode().boundsInRoot
    assertTrue("al 200% la barra non deve uscire dallo schermo", expBounds200.right <= rootWidth + 1f)
    compose.onNodeWithText("Note di progetto").performClick()
    advanceFrames(32)
    assertTrue("risultato cliccabile anche al 200%", tapped)
  }

  @Test
  fun `zero ricatture extra del fondale a riposo per FluidTextField, FluidInputErrorPill e FluidExpandableSearch`() {
    val enabled = FluidGlassDiagnostics.enabled
    val warm = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    // Come in F8p143: il compilatore SkSL di Robolectric rifiuta gli shader a 8 lastre («program is too large»);
    // si mantiene attiva la pipeline `drawBackdrop` reale con la sonda `totalCaptures`.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(
      accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"),
    )
    var inputText by mutableStateOf("")
    var showError by mutableStateOf(false)
    var searchExpanded by mutableStateOf(false)
    try {
      compose.mainClock.autoAdvance = false
      compose.setContent {
        Harness {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            FluidTextField(
              value = inputText,
              onValueChange = { inputText = it },
              placeholder = "Email",
              isError = showError,
              supportingText = if (showError) "Indirizzo non valido" else null,
              errorStyle = FluidTextFieldErrorStyle.Pill,
            )
            FluidExpandableSearch(
              query = if (searchExpanded) "not" else "",
              onQueryChange = {},
              results = sampleResults.take(2),
              onResultClick = {},
              categories = sampleCategories.take(2),
              selectedCategoryId = null,
              onCategorySelect = {},
              expanded = searchExpanded,
              placeholder = "Cerca ovunque",
            )
          }
        }
      }
      repeat(24) { stepFrame() }
      val view = compose.activity.window.decorView
      val node = RenderNode("F8.142b")
      node.setPosition(0, 0, view.width, view.height)
      fun draw() = compose.runOnUiThread {
        val canvas = node.beginRecording()
        try { view.draw(canvas) } finally { node.endRecording() }
      }
      fun step() {
        stepFrame()
        draw()
      }
      try {
        val start = FluidGlassDiagnostics.totalCaptures
        draw(); stepFrame(); draw()
        val ready = FluidGlassDiagnostics.totalCaptures
        assertTrue("controllo positivo: cattura iniziale del vetro (${ready - start})", ready - start >= 1)

        // 1. Riposo (campo vuoto + ricerca chiusa): 0 ricatture su 24 fotogrammi!
        repeat(24) { step() }
        val afterEmptyRest = FluidGlassDiagnostics.totalCaptures
        assertEquals("a riposo (vuoto + chiuso): 0 ricatture extra", ready, afterEmptyRest)

        // 2. Testo nel campo + pillola errore + ricerca espansa: assestamento e poi riposo -> 0 ricatture su 24 fotogrammi!
        compose.runOnUiThread {
          inputText = "alessio@pampa.it"
          showError = true
          searchExpanded = true
        }
        repeat(50) { step() }
        val settledOpen = FluidGlassDiagnostics.totalCaptures
        repeat(24) { step() }
        val afterOpenRest = FluidGlassDiagnostics.totalCaptures
        println(
          "F8.142b catture: iniziali=${ready - start} riposoVuoto=${afterEmptyRest - ready} " +
            "transizione=${settledOpen - afterEmptyRest} riposoAperto=${afterOpenRest - settledOpen}",
        )
        assertEquals("a riposo (goccia staccata + pillola + ricerca aperta): 0 ricatture extra", settledOpen, afterOpenRest)
      } finally {
        node.discardDisplayList()
      }
    } finally {
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.enabled = enabled
      FluidGlassDiagnostics.warmUpEnabled = warm
    }
  }
}
