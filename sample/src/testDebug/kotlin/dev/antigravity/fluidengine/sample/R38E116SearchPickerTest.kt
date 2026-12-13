package dev.antigravity.fluidengine.sample

import android.content.Context
import android.os.Looper
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPickerBadge
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPickerSection
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPickerSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPickerTags
import dev.antigravity.fluidengine.ui.fluid.FluidSearchResultItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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
 * R38 · E-116 (`UI/FluidSearchPickerSheet.kt`):
 * - 380 voci (formati) con sezione «Consigliati» (`featured = true`) sempre in cima e gruppi per famiglia;
 * - badge per voce, chip di filtro per categoria (`FluidSearchCategory`), ricerca live senza accenti/maiuscole;
 * - regola del fuoco di E-108 bis (R37): di serie il campo non prende il fuoco da solo all'apertura né riapre la
 *   tastiera rientrando in composizione;
 * - semantica TalkBack (intestazioni `Heading`, righe `Role.Button`, voci disabilitate, `PaneTitle`, regione viva).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class R38E116SearchPickerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var visible by mutableStateOf(true)
  private var query by mutableStateOf("")
  private var picked: FluidSearchResultItem? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
    visible = true
    query = ""
    picked = null
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int = 600) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun build380Sections(): Pair<List<FluidSearchPickerSection>, Map<String, FluidSearchPickerBadge>> {
    val families = listOf(
      "doc" to "Documenti",
      "img" to "Immagini",
      "aud" to "Audio",
      "vid" to "Video",
      "arc" to "Archivi",
      "ebk" to "Ebook",
      "dat" to "Dati",
    )
    // 375 voci distribuite in 7 famiglie + 5 consigliati = 380 voci totali (PDF presente sia in Consigliati sia in Documenti).
    var n = 1
    val familySections = families.mapIndexed { idx, (fid, title) ->
      val count = if (idx == 0) 57 else 53
      val items = (0 until count).map { j ->
        val id = when {
          idx == 0 && j == 0 -> "pdf"
          idx == 1 && j == 0 -> "webp"
          idx == 6 && j == count - 1 -> "fmt-380"
          else -> "fmt-$n"
        }
        val itemTitle = when (id) {
          "pdf" -> "PDF"
          "webp" -> "WebP"
          "fmt-380" -> "Città JSON-LD"
          else -> "Formato $n"
        }
        n++
        FluidSearchResultItem(
          id = id,
          title = itemTitle,
          subtitle = "Famiglia $title",
          categoryId = fid,
          enabled = id != "fmt-3",
        )
      }
      FluidSearchPickerSection(id = fid, title = title, items = items)
    }
    val recommended = FluidSearchPickerSection(
      id = "consigliati",
      title = "Consigliati",
      featured = true,
      items = listOf(
        FluidSearchResultItem("pdf", "PDF", "Documento portatile", categoryId = "doc"),
        FluidSearchResultItem("webp", "WebP", "Immagine leggera", categoryId = "img"),
        FluidSearchResultItem("rec-docx", "DOCX", "Documento Word", categoryId = "doc"),
        FluidSearchResultItem("rec-png", "PNG", "Senza perdita", categoryId = "img"),
        FluidSearchResultItem("rec-zip", "ZIP", "Archivio compresso", categoryId = "arc"),
      ),
    )
    // Passiamo «Consigliati» IN FONDO apposta per verificare che `featured = true` lo porti in cima.
    val allSections = familySections + recommended
    val totalItems = allSections.sumOf { it.items.size }
    assertEquals(380, totalItems)
    val badges = mapOf(
      "pdf" to FluidSearchPickerBadge("Offline", Color(0xFF2E7D32)),
      "webp" to FluidSearchPickerBadge("Leggero", Color(0xFF1565C0), contentDescription = "Formato leggero"),
    )
    return allSections to badges
  }

  private fun show(
    sections: List<FluidSearchPickerSection>,
    badges: Map<String, FluidSearchPickerBadge>,
    autoFocus: Boolean = false,
  ) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidSearchPickerSheet(
              visible = visible,
              onDismissRequest = { visible = false },
              sections = sections,
              query = query,
              onQueryChange = { query = it },
              badges = badges,
              onPick = { picked = it },
              title = "Scegli il formato",
              autoFocus = autoFocus,
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(700)
  }

  private val imm get() = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
  private fun hideKeyboard() = compose.runOnIdle {
    imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
    Unit
  }

  @Test fun `380 voci con Consigliati in cima, badge, gruppi, ricerca senza accenti e TalkBack`() {
    val (sections, badges) = build380Sections()
    hideKeyboard()
    show(sections, badges, autoFocus = false)

    // E-108 bis: all'apertura di serie il campo NON ruba il fuoco e la tastiera resta chiusa.
    compose.onNode(hasSetTextAction()).assertIsNotFocused()
    assertFalse("all'apertura di serie la tastiera non si apre da sola", shadowOf(imm).isSoftInputVisible)

    // «Consigliati» sta in cima (sopra «Documenti») con semantica Heading.
    val recNode = compose.onNodeWithTag(FluidSearchPickerTags.section("consigliati"), useUnmergedTree = true)
    recNode.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    val docNode = compose.onNodeWithTag(FluidSearchPickerTags.section("doc"), useUnmergedTree = true)
    assertTrue("Consigliati sta sopra Documenti", recNode.fetchSemanticsNode().boundsInRoot.top < docNode.fetchSemanticsNode().boundsInRoot.top)

    // Badge mostrato sulla voce.
    compose.onAllNodesWithText("Offline", useUnmergedTree = true).fetchSemanticsNodes().let {
      assertTrue("badge Offline visibile", it.isNotEmpty())
    }

    // Semantica TalkBack su una voce: Role.Button.
    compose.onAllNodes(hasTestTag(FluidSearchPickerTags.item("pdf"))).fetchSemanticsNodes().first().let { node ->
      assertEquals(Role.Button, node.config.getOrNull(SemanticsProperties.Role))
    }

    // Filtro per categoria «Immagini»: sparisce «Consigliati», resta «Immagini».
    compose.onNodeWithTag(FluidSearchPickerTags.category("img")).performClick()
    advance(300)
    assertTrue(compose.onAllNodes(hasTestTag(FluidSearchPickerTags.section("consigliati"))).fetchSemanticsNodes().isEmpty())
    compose.onNodeWithTag(FluidSearchPickerTags.section("img")).assertIsDisplayed()

    // Secondo tocco sullo stesso chip toglie il filtro.
    compose.onNodeWithTag(FluidSearchPickerTags.category("img")).performClick()
    advance(300)
    compose.onNodeWithTag(FluidSearchPickerTags.section("consigliati")).assertIsDisplayed()

    // Ricerca su 380 voci (senza accenti: «citta» trova «Città JSON-LD» in fondo alle 380 voci!).
    compose.onNode(hasSetTextAction()).performClick()
    compose.onNode(hasSetTextAction()).performTextInput("citta")
    advance(300)
    compose.onNodeWithText("Città JSON-LD").assertIsDisplayed().performClick()
    advance(200)
    assertNotNull(picked)
    assertEquals("fmt-380", picked!!.id)

    // Ricerca senza corrispondenze: mostra stato vuoto con LiveRegion per TalkBack.
    picked = null
    compose.runOnIdle { query = "nessun-formato-xyz"; Snapshot.sendApplyNotifications() }
    advance(300)
    val emptyNode = compose.onNodeWithTag(FluidSearchPickerTags.Empty, useUnmergedTree = true)
    emptyNode.assertIsDisplayed().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
  }

  @Test fun `voce disabilitata non chiama onPick`() {
    val sections = listOf(
      FluidSearchPickerSection(
        id = "doc",
        title = "Documenti",
        items = listOf(
          FluidSearchResultItem("ok", "PDF", enabled = true),
          FluidSearchResultItem("off", "HEIC", enabled = false),
        ),
      ),
    )
    show(sections, emptyMap())
    val disabledNode = compose.onNodeWithTag(FluidSearchPickerTags.item("off"))
    disabledNode.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
    disabledNode.performClick()
    advance(200)
    assertNull("una voce disabilitata non si sceglie", picked)
  }

  @Test fun `E-108 bis con autoFocus vero il fuoco non si ripete dopo una ricomposizione mentre il foglio resta aperto`() {
    val sections = listOf(
      FluidSearchPickerSection(
        id = "doc",
        title = "Documenti",
        items = listOf(FluidSearchResultItem("pdf", "PDF")),
      ),
    )
    var bump by mutableStateOf(0)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidSearchPickerSheet(
              visible = visible,
              onDismissRequest = { visible = false },
              sections = sections,
              query = query,
              onQueryChange = { query = it },
              onPick = { picked = it },
              title = "Formati $bump",
              autoFocus = true,
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(700)
    // Togliamo il fuoco come se l'utente avesse chiuso la tastiera, poi ricomponiamo col foglio ancora aperto.
    compose.runOnIdle {
      compose.activity.window.decorView.clearFocus()
      imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
      bump++
      Snapshot.sendApplyNotifications()
    }
    advance(500)
    assertFalse("una ricomposizione col foglio già aperto non riapre la tastiera", shadowOf(imm).isSoftInputVisible)
  }

  @Test fun `R4 E-108 bis con autoFocus vero la chiusura non riapre la tastiera e la seconda apertura prende il fuoco`() {
    val sections = listOf(
      FluidSearchPickerSection(
        id = "doc",
        title = "Documenti",
        items = listOf(FluidSearchResultItem("pdf", "PDF")),
      ),
    )
    hideKeyboard()
    show(sections, emptyMap(), autoFocus = true)
    compose.onNode(hasSetTextAction()).assertIsFocused()

    // Chiudiamo la tastiera e togliamo il fuoco, poi chiudiamo il foglio (`visible = false`).
    compose.runOnIdle {
      compose.activity.window.decorView.clearFocus()
      imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
      visible = false
      Snapshot.sendApplyNotifications()
    }
    // Durante l'animazione di uscita la tastiera NON deve riaprirsi!
    repeat(20) {
      advance(32)
      assertFalse("chiudendo il foglio la tastiera non deve riaprirsi durante l'uscita", shadowOf(imm).isSoftInputVisible)
    }

    // Seconda apertura (`visible = true`): il latch deve essere ripartito e il fuoco automatico deve scattare di nuovo.
    compose.runOnIdle {
      visible = true
      Snapshot.sendApplyNotifications()
    }
    advance(700)
    compose.onNode(hasSetTextAction()).assertIsFocused()
  }
}
