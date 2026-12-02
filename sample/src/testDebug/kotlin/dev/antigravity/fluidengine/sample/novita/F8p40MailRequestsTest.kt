package dev.antigravity.fluidengine.sample.novita

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.SyncStatus
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidStepProgress
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncAction
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.40 · Le richieste di Pampa Mail per la sua fase grafica (M-05, M-08…M-12, M-14), provate nei componenti veri.
 *
 * Ogni prova dice nel nome la richiesta. Quelle di M-06 (il segno a inizio riga nei menu) stanno in
 * `F8p40MenuLeadingTest`, perche' usano un'API che prima non c'era.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "it-w360dp-h640dp-xhdpi")
class F8p40MailRequestsTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val density: Float get() = compose.density.density

  @Composable
  private fun Light(brand: AccentPreset? = null, content: @Composable () -> Unit) {
    val settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }
    if (brand == null) FluidTheme(settings = settings, content = content)
    else FluidTheme(settings = settings, brand = brand, content = content)
  }

  private fun layoutOf(text: String): TextLayoutResult {
    val node = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().first()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    return layouts.first()
  }

  private fun textColor(text: String): Color = layoutOf(text).layoutInput.style.color

  private fun present(text: String): Boolean =
    compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun boundsOf(text: String): Rect =
    compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInWindow

  private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
  }

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result ->
        assertEquals(PixelCopy.SUCCESS, result)
      }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    return bitmap
  }

  private fun Bitmap.at(x: Float, y: Float): Color = Color(getPixel(x.toInt(), y.toInt()))

  // --- M-05 · Il dettaglio della sincronizzazione dice il vero ------------------------------------------------

  private var error = Color.Unspecified

  /** Il dettaglio aperto toccando l'indicatore, nel foglio di vetro dell'host dei modali. */
  private fun openSyncDetails(status: SyncStatus) {
    compose.setContent {
      Light {
        error = MaterialTheme.colorScheme.error
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.padding(40.dp)) { FluidSyncAction(status = status, modifier = Modifier.testTag("sync")) }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("sync").performClick()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_000)
    compose.waitForIdle()
  }

  private val allUpToDate = "Tutti i dati risultano aggiornati."
  private val aMinuteAgo: Long get() = System.currentTimeMillis() - 60_000L

  @Test
  fun `M-05 - dopo un aggiornamento riuscito il dettaglio dice che tutto e' aggiornato`() {
    openSyncDetails(SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = aMinuteAgo))
    assertTrue("il dettaglio non si e' aperto", present("Aggiornato 1 min fa"))
    assertTrue(present(allUpToDate))
  }

  @Test
  fun `M-05 - offline il dettaglio non dice che tutto e' aggiornato`() {
    openSyncDetails(SyncStatus(state = SyncState.OFFLINE, lastSuccessfulSyncEpochMillis = aMinuteAgo))
    assertFalse("offline: «$allUpToDate»", present(allUpToDate))
  }

  @Test
  fun `M-05 - a meta' il dettaglio non dice che tutto e' aggiornato`() {
    openSyncDetails(SyncStatus(state = SyncState.PARTIAL, lastSuccessfulSyncEpochMillis = aMinuteAgo))
    assertFalse("parziale: «$allUpToDate»", present(allUpToDate))
  }

  @Test
  fun `M-05 - in errore il dettaglio non dice che tutto e' aggiornato`() {
    openSyncDetails(SyncStatus(state = SyncState.ERROR, lastSuccessfulSyncEpochMillis = aMinuteAgo))
    assertFalse("errore: «$allUpToDate»", present(allUpToDate))
  }

  @Test
  fun `M-05 - mai aggiornato il dettaglio non dice che tutto e' aggiornato`() {
    openSyncDetails(SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = null))
    assertFalse("mai aggiornato: «$allUpToDate»", present(allUpToDate))
  }

  @Test
  fun `M-05 - il messaggio offline del dettaglio non ha il tono del pericolo`() {
    openSyncDetails(
      SyncStatus(state = SyncState.OFFLINE, lastSuccessfulSyncEpochMillis = aMinuteAgo, message = "Le modifiche partono appena torna la rete."),
    )
    assertTrue(present("Le modifiche partono appena torna la rete."))
    // Il titolo del messaggio e' «Nessuna connessione»: nel colore dell'errore era un allarme per una cosa che si aggiusta da se'.
    assertNotEquals("offline nel colore dell'errore", error, textColor("Nessuna connessione"))
  }

  // --- M-08 · «Torna all'inizio» fratello dei controlli --------------------------------------------------------

  @Test
  fun `M-08 - Torna all'inizio non contiene ne' il titolo ne' i tasti della barra, e riporta in cima`() {
    val list = LazyListState()
    var account = 0
    compose.setContent {
      Light {
        FluidScreen(
          title = "Posta",
          listState = list,
          actions = { FluidBarAction(icon = FluidIcons.Info, contentDescription = "Account e impostazioni", onClick = { account++ }) },
        ) {
          items(80) { Text("Riga $it", Modifier.height(48.dp)) }
        }
      }
    }
    compose.waitForIdle()
    compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(40)
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_000)
    compose.waitForIdle()
    assertTrue("la lista non e' scesa", list.firstVisibleItemIndex > 10)

    val top = compose.onNodeWithContentDescription("Torna all'inizio").fetchSemanticsNode()
    val merged = top.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertFalse("il titolo si legge dentro «Torna all'inizio»: $merged", "Posta" in merged)
    fun SemanticsNode.below(): List<SemanticsNode> = children.flatMap { listOf(it) + it.below() }
    val inside = top.below().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
    assertFalse("i tasti stanno dentro «Torna all'inizio»: $inside", "Account e impostazioni" in inside)
    // Un nodo a se', un pulsante col suo nome e basta.
    assertEquals(listOf("Torna all'inizio"), top.config.getOrNull(SemanticsProperties.ContentDescription))

    // Il tasto della barra fa il suo e non riporta in cima.
    compose.onNodeWithContentDescription("Account e impostazioni").performClick()
    compose.waitForIdle()
    assertEquals(1, account)
    assertTrue(list.firstVisibleItemIndex > 10)

    // Il dito sul titolo agganciato riporta in cima, come prima.
    val title = compose.onNodeWithContentDescription("Torna all'inizio").fetchSemanticsNode().boundsInRoot
    compose.onNodeWithContentDescription("Torna all'inizio").performTouchInput { click(Offset(width / 2f, height / 2f)) }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(2_000)
    compose.waitForIdle()
    assertTrue("riga del titolo vuota: $title", title.height > 0f)
    assertEquals(0, list.firstVisibleItemIndex)
    assertEquals(1, account)
  }

  // --- M-09 · La notifica senza titolo e senza azioni sta su una riga ----------------------------------------

  @Test
  fun `M-09 - una notifica senza titolo e senza azioni e' una riga sola, centrata sull'icona e sulla X`() {
    compose.setContent {
      Light {
        val state = rememberFluidNotificationHostState()
        LaunchedEffect(state) { state.show(FluidNotification(id = "n", title = "", message = "Messaggio archiviato")) }
        FluidNotificationHost(state = state)
      }
    }
    compose.waitUntil(5_000) { present("Messaggio archiviato") }
    compose.mainClock.advanceTimeBy(800)
    compose.waitForIdle()
    // Niente testo vuoto al posto del titolo.
    val empty = compose.onAllNodes(hasText("", substring = false), useUnmergedTree = true).fetchSemanticsNodes()
      .filter { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().all { it.text.isEmpty() } }
    assertTrue("un titolo vuoto occupa una riga (${empty.size})", empty.isEmpty())
    // La frase sta sulla riga dell'icona e della X, non sotto una riga vuota.
    val message = boundsOf("Messaggio archiviato")
    val close = compose.onNodeWithContentDescription("Chiudi notifica", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val offset = abs(message.center.y - close.center.y) / density
    assertTrue("la frase sta $offset dp sotto il centro della X", offset <= 1.5f)
    assertEquals(1, layoutOf("Messaggio archiviato").lineCount)
  }

  // --- M-10 · FluidStepProgress va a capo ----------------------------------------------------------------------

  @Test
  fun `M-10 - col testo al 200 per cento etichetta e dettaglio vanno a capo invece di troncarsi`() {
    compose.setContent {
      Light {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
          Box(Modifier.width(320.dp).padding(8.dp)) {
            FluidStepProgress(step = 2, steps = 4, detail = "Aggiunta account")
          }
        }
      }
    }
    compose.waitForIdle()
    for (text in listOf("Passo 2 di 4", "Aggiunta account")) {
      val layout = layoutOf(text)
      assertFalse("«$text» troncato al 200% (${layout.lineCount} righe)", layout.hasVisualOverflow)
      assertTrue("«$text» su ${layout.lineCount} righe", layout.lineCount <= 2)
    }
  }

  // --- M-11 · Il tono Warning si legge in chiaro -------------------------------------------------------------

  @Test
  fun `M-11 - il tono Warning ha almeno 4,5 a 1 su ogni superficie chiara che lo porta`() {
    // I quattro accenti dell'engine e uno quasi nero, il caso peggiore per le superfici (che prendono un filo di accento).
    val brands = fluidAccentPresets + AccentPreset("notte", "Notte", Color(0xFF1C1C1E), Color(0xFF8E8E93))
    var brand by mutableStateOf(brands.first())
    var scheme: ColorScheme? = null
    compose.setContent {
      key(brand) {
        Light(brand) {
          scheme = MaterialTheme.colorScheme
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FluidStatusBadge(label = "Attenzione", tone = FluidTone.Warning, modifier = Modifier.testTag("badge"))
            FluidInlineMessage(message = "Il server risponde piano.", title = "Rete lenta", tone = FluidTone.Warning)
            FluidSyncNotice(
              status = SyncStatus(state = SyncState.PARTIAL, lastSuccessfulSyncEpochMillis = aMinuteAgo, message = "Due cartelle no."),
            )
            FluidMetricTile(label = "Spazio", value = "92%", detail = "quasi pieno", tone = FluidTone.Warning, modifier = Modifier.testTag("tile"))
          }
        }
      }
    }
    val seen = mutableListOf<String>()
    for (b in brands) {
      brand = b
      compose.waitForIdle()
      val ink = textColor("Attenzione")
      // Lo stesso inchiostro nel titolo dell'avviso, nell'avviso di sincronizzazione e nel valore della piastrella.
      assertEquals(ink, textColor("Rete lenta"))
      assertEquals(ink, textColor("Aggiornamento non riuscito"))
      assertEquals(ink, textColor("92%"))
      val shot = window()
      val badge = compose.onNodeWithTag("badge").fetchSemanticsNode().boundsInWindow
      val container = shot.at(badge.left + 4f * density, badge.center.y)
      val tile = compose.onNodeWithTag("tile").fetchSemanticsNode().boundsInWindow
      val tileFill = shot.at(tile.center.x, tile.top + 6f * density)
      val cs = scheme!!
      val grounds = listOf(
        "contenitore del tono (badge)" to container,
        "contenitore del tono (piastrella)" to tileFill,
        "card in evidenza" to cs.surfaceContainerHigh,
        "fondo" to cs.background,
        "superficie" to cs.surface,
        "gruppo" to cs.surfaceContainerLowest,
        "surfaceContainerLow" to cs.surfaceContainerLow,
        "surfaceContainer" to cs.surfaceContainer,
      )
      for ((name, ground) in grounds) {
        val ratio = contrast(ink, ground)
        seen += "${b.name}/$name ${"%.2f".format(ratio)}"
        assertTrue("${b.name}: Warning su $name a ${"%.2f".format(ratio)}:1", ratio >= 4.5f)
      }
    }
    println("F8.40 M-11, contrasto del tono Warning in chiaro: ${seen.joinToString("; ")}")
  }

  // --- M-12 · La X degli avvisi ha un bersaglio da 48 dp -----------------------------------------------------

  @Test
  fun `M-12 - la X di un avviso ha un bersaglio di almeno 48 dp e il tocco al bordo la prende`() {
    var dismissed = 0
    compose.setContent {
      Light {
        Box(Modifier.padding(16.dp)) {
          FluidInlineMessage(message = "Una versione nuova e' pronta.", onDismiss = { dismissed++ })
        }
      }
    }
    compose.waitForIdle()
    val x = compose.onNodeWithContentDescription("Nascondi")
    val node = x.fetchSemanticsNode()
    val touch = node.touchBoundsInRoot
    val drawn = node.boundsInRoot
    println(
      "F8.40 M-12, la X: disegno ${drawn.width / density} x ${drawn.height / density} dp, " +
        "bersaglio ${touch.width / density} x ${touch.height / density} dp",
    )
    assertTrue("bersaglio largo ${touch.width / density} dp", touch.width / density >= 47.5f)
    assertTrue("bersaglio alto ${touch.height / density} dp", touch.height / density >= 47.5f)
    // Il dito a 22 dp dal centro, dentro i 48 ma fuori dai 40 del disegno di Material: la X lo prende.
    x.performTouchInput { click(Offset(width / 2f - 22f * density, height / 2f)) }
    compose.waitForIdle()
    x.performTouchInput { click(Offset(width / 2f, height / 2f + 22f * density)) }
    compose.waitForIdle()
    assertEquals(2, dismissed)
  }

  // --- M-14 · La galleria tiene la voce ------------------------------------------------------------------------

  @Test
  fun `M-14 - la galleria di debug tiene RECORD_AUDIO per il registratore e la voce`() {
    val app = compose.activity.application
    val requested = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
      .requestedPermissions.orEmpty().toList()
    assertTrue("la galleria di debug non puo' piu' ascoltare: $requested", Manifest.permission.RECORD_AUDIO in requested)
  }
}
