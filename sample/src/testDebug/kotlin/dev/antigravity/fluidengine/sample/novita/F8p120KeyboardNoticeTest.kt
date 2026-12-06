package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.120 (W3 di Fluidify sul Tab S9, R30) · L'avviso con «Annulla» e la tastiera. In orizzontale la persona toglie una voce
 * dalle ricerche recenti, l'avviso sale in basso; poi tocca il campo di ricerca, che in Fluidify sta nella barra in basso
 * e sale con la tastiera: l'avviso, alto due righe, copriva il campo. Qui la stessa radice: la pagina, la barra a schede in
 * modo ricerca col campo dentro, alzata da `imePadding()` come in Fluidify, e l'host degli avvisi in alto.
 *
 * La causa: un pezzo in basso contava solo se stava nella metà bassa della **finestra**. Con la tastiera alta quasi metà
 * schermo la barra agganciata sopra di lei finisce nella metà alta, e l'avviso la ignorava.
 *
 * Usa solo le API che c'erano già, perché giri anche sulla base (`base-r31i`): lì le prove sul campo coperto e sulla
 * forma compatta cadono; le guardie (la forma piena a tastiera chiusa, il campo in alto, il campo senza fuoco) passano
 * prima e dopo. Tablet 1205 × 753 dp (il Tab S9 in orizzontale) e telefono in orizzontale; densità 2, in Robolectric non
 * ci sono barra di stato né tasti di sistema.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-xhdpi")
class F8p120KeyboardNoticeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private lateinit var root: View
  private val fieldFocus = FocusRequester()
  private var undone = 0

  private val bar = "f8p120-prova:barra"
  private val field = "f8p120-prova:campo"
  private val message = "Moonbelt Immolator tolto dalle ricerche recenti"

  // --- La radice ------------------------------------------------------------------------------------------------------

  private fun frames(ms: Int) = repeat((ms + 15) / 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    // La forma decisa dal layout passa per un effetto e una ricomposizione: a orologio fermo la catena resta indietro
    // senza aspettare la quiete a ogni fotogramma (come nelle prove di F9.16).
    compose.waitForIdle()
  }

  /**
   * La radice di Fluidify in ricerca: la lista dei risultati, la barra a schede in modo ricerca col campo dentro (il tasto
   * Home e la capsula), in un contenitore con `imePadding()` che la porta sopra la tastiera, e l'host degli avvisi.
   */
  private fun searching() = setRoot {
    val tabScroll = rememberFluidFloatingTabBarScrollConnection()
    FluidScreen(title = "Cerca") {
      items(30) { index -> FluidListGroup { FluidListRow(title = "Risultato ${index + 1}", subtitle = "Brano") } }
    }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
      FluidFloatingTabBar(
        selectedTabKey = "home",
        scrollConnection = tabScroll,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp).padding(bottom = 8.dp).testTag(bar),
        searchMode = true,
        searchBarContent = { fieldModifier ->
          var query by remember { mutableStateOf("") }
          BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            modifier = fieldModifier.padding(horizontal = 16.dp).focusRequester(fieldFocus).testTag(field),
          )
        },
      ) {
        tab(key = "home", title = { Text("Home") }, icon = { FluidIcon(FluidIcons.Inbox, null) }, onClick = {})
        tab(key = "libreria", title = { Text("Libreria") }, icon = { FluidIcon(FluidIcons.Inbox, null) }, onClick = {})
      }
    }
  }

  /** Una pagina con un campo dell'engine a [fieldTop] dp dall'alto, senza niente in basso. */
  private fun form(fieldTop: Int) = setRoot {
    Column(Modifier.fillMaxSize()) {
      Spacer(Modifier.height(fieldTop.dp))
      var text by remember { mutableStateOf("") }
      FluidTextField(
        value = text,
        onValueChange = { text = it },
        placeholder = "Oggetto",
        modifier = Modifier.padding(horizontal = 16.dp).focusRequester(fieldFocus).testTag(field),
      )
    }
  }

  private fun setRoot(content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        host = notices
        scope = rememberCoroutineScope()
        root = LocalView.current
        CompositionLocalProvider(LocalFluidNotificationHostState provides notices) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidNotificationHost(state = notices, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    frames(600)
  }

  // --- Gli avvisi e la tastiera ---------------------------------------------------------------------------------------

  /** «… tolto dalle ricerche recenti · Annulla», come lo pubblica Fluidify. */
  private fun removed(duration: Long = 600_000L) = FluidNotification(
    id = "tolto", title = "", message = message, durationMillis = duration,
    inlineActions = listOf(FluidNotificationAction("Annulla") { undone++ }),
  )

  private fun publish(notification: FluidNotification = removed(), settle: Int = 900) {
    compose.runOnUiThread { scope.launch { host.show(notification) } }
    frames(settle)
  }

  private fun focusField() {
    compose.runOnUiThread { fieldFocus.requestFocus() }
    frames(100)
  }

  private fun keyboard(heightDp: Float) {
    compose.runOnUiThread {
      val px = (heightDp * density).toInt()
      ViewCompat.dispatchApplyWindowInsets(
        root,
        WindowInsetsCompat.Builder()
          .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
          .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
          .build(),
      )
    }
    frames(600)
  }

  // --- Le misure ------------------------------------------------------------------------------------------------------

  private val density get() = root.resources.displayMetrics.density
  private fun dp(px: Float) = px / density
  private fun Rect.dp() = "${dp(top).toInt()}–${dp(bottom).toInt()} dp"

  private val cardMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

  /** Le card che si vedono: quelle posate (una card che aspetta il suo posto non è posata). */
  private fun shownCards(): List<SemanticsNode> =
    compose.onAllNodes(cardMatcher).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced && it.boundsInRoot.height > 0f }

  private fun cardBounds(): Rect = shownCards().single().boundsInRoot
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun screen(): Rect = compose.onRoot().fetchSemanticsNode().boundsInRoot

  private fun assertUncovered(card: Rect, part: Rect, what: String) {
    assertTrue("l'avviso copre $what: card ${card.dp()}, $what ${part.dp()}", card.bottom <= part.top + 0.5f || card.top >= part.bottom - 0.5f)
  }

  // --- Le prove che cadono sulla base ---------------------------------------------------------------------------------

  @Test fun `in orizzontale la tastiera che sale dopo l'avviso non gli fa coprire il campo agganciato sopra`() {
    searching()
    publish()
    focusField()
    keyboard(360f)
    val card = cardBounds()
    val keyboardTop = screen().bottom - 360f * density
    assertTrue("la barra non è salita con la tastiera: ${bounds(bar).dp()}", bounds(bar).bottom <= keyboardTop + 0.5f)
    assertUncovered(card, bounds(bar), "la barra col campo")
    assertUncovered(card, bounds(field), "il campo con il fuoco")
    assertEquals("la card non sta 8 dp sopra la barra: card ${card.dp()}, barra ${bounds(bar).dp()}",
      8f, dp(bounds(bar).top - card.bottom), 1f)
  }

  @Test fun `con poco spazio sopra la tastiera l'avviso si fa compatto su una riga`() {
    searching()
    publish()
    focusField()
    keyboard(360f)
    val card = cardBounds()
    val text = compose.onNodeWithText(message).fetchSemanticsNode().boundsInRoot
    val undo = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot
    assertTrue("la card non è compatta: alta ${dp(card.height)} dp", dp(card.height) <= 72f)
    assertTrue("«Annulla» non sta sulla riga del testo: testo ${text.dp()}, Annulla ${undo.dp()}",
      abs(text.center.y - undo.center.y) <= 8f * density)
    assertTrue("«Annulla» è più basso di 48 dp: ${dp(undo.height)}", dp(undo.height) >= 47.5f)
    assertTrue("«Annulla» non sta a destra del testo", undo.left >= text.right - 0.5f)
  }

  @Config(qualifiers = Portrait)
  @Test fun `un campo con il fuoco in basso nella pagina non finisce sotto l'avviso`() {
    form(fieldTop = 480)
    publish()
    focusField()
    keyboard(320f)
    val card = cardBounds()
    assertUncovered(card, bounds(field), "il campo con il fuoco")
    assertTrue("la card sta sotto il campo: card ${card.dp()}, campo ${bounds(field).dp()}", card.bottom <= bounds(field).top)
  }

  @Config(qualifiers = "it-w900dp-h400dp-land-xhdpi")
  @Test fun `senza posto nemmeno per la forma compatta l'avviso aspetta, non copre il campo e non scade`() {
    searching()
    publish(removed(duration = 2_000L))
    focusField()
    keyboard(300f)
    shownCards().forEach { assertUncovered(it.boundsInRoot, bounds(bar), "la barra col campo") }
    frames(5_000)
    keyboard(0f)
    frames(300)
    assertEquals("l'avviso è scaduto mentre aspettava il suo posto", 1, shownCards().size)
    assertUncovered(cardBounds(), bounds(bar), "la barra")
  }

  // --- Le guardie: passano sulla base e dopo --------------------------------------------------------------------------

  @Test fun `a tastiera chiusa l'avviso ha la forma piena, con Annulla largo sotto il testo`() {
    searching()
    publish()
    val card = cardBounds()
    val text = compose.onNodeWithText(message).fetchSemanticsNode().boundsInRoot
    val undo = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot
    assertTrue("«Annulla» non sta sotto il testo: testo ${text.dp()}, Annulla ${undo.dp()}", undo.top >= text.bottom)
    assertTrue("la card a tastiera chiusa non è piena: alta ${dp(card.height)} dp", dp(card.height) > 100f)
    assertUncovered(card, bounds(bar), "la barra")
  }

  @Test fun `chiusa la tastiera l'avviso torna pieno sopra la barra`() {
    searching()
    publish()
    focusField()
    keyboard(360f)
    keyboard(0f)
    val card = cardBounds()
    val text = compose.onNodeWithText(message).fetchSemanticsNode().boundsInRoot
    val undo = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot
    assertTrue("«Annulla» non è tornato sotto il testo: testo ${text.dp()}, Annulla ${undo.dp()}", undo.top >= text.bottom)
    assertEquals("la card non sta 8 dp sopra la barra: card ${card.dp()}, barra ${bounds(bar).dp()}",
      8f, dp(bounds(bar).top - card.bottom), 1f)
  }

  @Config(qualifiers = Portrait)
  @Test fun `un campo con il fuoco in alto lascia l'avviso sopra la tastiera`() {
    form(fieldTop = 100)
    publish()
    focusField()
    keyboard(320f)
    val card = cardBounds()
    val keyboardTop = screen().bottom - 320f * density
    assertUncovered(card, bounds(field), "il campo con il fuoco")
    assertEquals("la card non sta 8 dp sopra la tastiera: card ${card.dp()}", 8f, dp(keyboardTop - card.bottom), 1f)
  }

  @Config(qualifiers = Portrait)
  @Test fun `un campo senza fuoco non sposta l'avviso`() {
    form(fieldTop = 480)
    publish()
    keyboard(320f)
    val keyboardTop = screen().bottom - 320f * density
    assertEquals("la card non sta 8 dp sopra la tastiera: card ${cardBounds().dp()}", 8f, dp(keyboardTop - cardBounds().bottom), 1f)
  }

  private companion object {
    /** Il telefono in verticale (400 × 900 dp): le prove del campo nella pagina. */
    const val Portrait = "it-w400dp-h900dp-port-xhdpi"
  }
}
