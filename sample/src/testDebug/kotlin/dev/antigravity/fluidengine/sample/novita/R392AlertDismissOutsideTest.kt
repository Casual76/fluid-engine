package dev.antigravity.fluidengine.sample.novita

import android.app.Dialog
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * R39.2 · P-141 · Verifica `dismissOnClickOutside` su [FluidAlert] (sia nella finestra `Dialog`
 * sia in [FluidGlassModalHost]), che Indietro continui sempre a chiamare `onDismissRequest`, che
 * il valore di serie resti `true` e che tutte le varianti pubbliche rispettino il parametro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R392AlertDismissOutsideTest {
  /**
   * Con la regola: ricompositore e orologio sono della prova. Con un'attivita' fatta a mano le finestre usavano quelli di
   * tutto il processo, e nella suite intera restavano fermi per colpa di una classe venuta prima.
   */
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val activity: ComponentActivity get() = compose.activity

  @After fun tearDown() = ShadowDialog.reset()

  private fun frames(count: Int = 12) {
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(16L * count)
    compose.waitForIdle()
  }

  private fun setContent(content: @Composable () -> Unit) = compose.runOnUiThread { activity.setContent(content = content) }

  private fun tapOutsideDialog(dialog: Dialog) {
    val now = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, -100f, -100f, 0)
    val up = MotionEvent.obtain(now, now + 16L, MotionEvent.ACTION_UP, -100f, -100f, 0)
    try {
      compose.runOnUiThread {
        dialog.dispatchTouchEvent(down)
        dialog.dispatchTouchEvent(up)
      }
    } finally {
      down.recycle()
      up.recycle()
    }
    frames()
  }

  private fun tapHostOutsideCard() {
    val content = activity.findViewById<View>(android.R.id.content)
    assertTrue("contenitore della finestra misurato: ${content.width}x${content.height}", content.width > 200 && content.height > 400)
    val x = content.width * 0.1f
    val y = content.height * 0.1f
    val now = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0).apply {
      source = InputDevice.SOURCE_TOUCHSCREEN
    }
    val up = MotionEvent.obtain(now, now + 16L, MotionEvent.ACTION_UP, x, y, 0).apply {
      source = InputDevice.SOURCE_TOUCHSCREEN
    }
    try {
      compose.runOnUiThread { content.dispatchTouchEvent(down) }
      frames(1)
      compose.runOnUiThread { content.dispatchTouchEvent(up) }
    } finally {
      down.recycle()
      up.recycle()
    }
    frames()
  }

  private fun pressDialogBack(dialog: Dialog) {
    compose.runOnUiThread {
      if (dialog is ComponentDialog) {
        dialog.onBackPressedDispatcher.onBackPressed()
      } else {
        @Suppress("DEPRECATION")
        dialog.onBackPressed()
      }
    }
    frames()
  }

  private fun setHostContent(
    onPageClick: () -> Unit = {},
    alert: @Composable () -> Unit,
  ): FluidGlassModalHostState {
    lateinit var modalHost: FluidGlassModalHostState
    setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        modalHost = host
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().clickable(onClick = onPageClick))
            alert()
            FluidGlassModalHost(host, null)
          }
        }
      }
    }
    frames(20)
    assertTrue("l'avviso deve risultare visibile nell'host", modalHost.isPresenting)
    return modalHost
  }

  @Test fun `Dialog con dismissOnClickOutside false ignora il tocco fuori ma Indietro chiude`() {
    var dismissed = 0
    setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidAlert(
          onDismissRequest = { dismissed++ },
          title = "Conferma",
          message = "Scegli un tasto",
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
          dismissOnClickOutside = false,
        )
      }
    }
    frames()
    val dialog = ShadowDialog.getLatestDialog()
    assertNotNull("Dialog creato", dialog)

    tapOutsideDialog(dialog)
    assertEquals("tocco fuori spento non deve chiamare onDismissRequest", 0, dismissed)

    pressDialogBack(dialog)
    assertEquals("Indietro continua sempre a chiamare onDismissRequest", 1, dismissed)
  }

  @Test fun `Dialog di serie chiude al tocco fuori come prima`() {
    var dismissed = 0
    setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidAlert(
          onDismissRequest = { dismissed++ },
          title = "Avviso",
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
        )
      }
    }
    frames()
    val dialog = ShadowDialog.getLatestDialog()
    assertNotNull("Dialog creato", dialog)

    tapOutsideDialog(dialog)
    assertEquals("valore di serie true chiude al tocco fuori", 1, dismissed)
  }

  @Test fun `FluidAlert in host con dismissOnClickOutside false ignora il tocco sullo scrim, blocca la pagina e chiude con Indietro`() {
    var dismissed = 0
    var pageClicks = 0
    setHostContent(onPageClick = { pageClicks++ }) {
      FluidAlert(
        onDismissRequest = { dismissed++ },
        title = "Nell'host",
        actions = listOf(FluidAlertAction("OK", {})),
        inHost = true,
        dismissOnClickOutside = false,
      )
    }

    // Angolo in alto a sinistra dentro il contenuto: fuori dalla card centrata.
    tapHostOutsideCard()
    assertEquals("tocco fuori spento non deve chiudere l'avviso nell'host", 0, dismissed)
    assertEquals("lo scrim resta modale e non lascia passare tocchi alla pagina sotto", 0, pageClicks)

    compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
    frames()
    assertEquals("Indietro continua sempre a chiamare onDismissRequest nell'host", 1, dismissed)
  }

  @Test fun `FluidAlert in host con sorgente e dismissOnClickOutside false ignora il tocco sullo scrim ma chiude con Indietro`() {
    var dismissed = 0
    setHostContent {
      val ns = rememberFluidGlassNamespace()
      val source = FluidTransitionSource("alert-src", ns)
      Box(Modifier.fluidTransitionSource("alert-src", ns))
      FluidAlert(
        onDismissRequest = { dismissed++ },
        title = "Dalla sorgente",
        actions = listOf(FluidAlertAction("OK", {})),
        inHost = true,
        source = source,
        dismissOnClickOutside = false,
      )
    }

    tapHostOutsideCard()
    assertEquals("tocco sullo scrim plain con dismissOnClickOutside false non chiude", 0, dismissed)

    compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
    frames()
    assertEquals("Indietro continua sempre a chiamare onDismissRequest anche con sorgente", 1, dismissed)
  }

  @Test fun `FluidAlert in host di serie chiude al tocco fuori`() {
    var dismissed = 0
    setHostContent {
      FluidAlert(
        onDismissRequest = { dismissed++ },
        title = "Nell'host di serie",
        actions = listOf(FluidAlertAction("OK", {})),
        inHost = true,
      )
    }

    tapHostOutsideCard()
    assertEquals("valore di serie true chiude al tocco fuori nell'host", 1, dismissed)
  }

  @Test fun `FluidAlert in host con sorgente di serie chiude al tocco fuori`() {
    var dismissed = 0
    setHostContent {
      val ns = rememberFluidGlassNamespace()
      val source = FluidTransitionSource("alert-src-default", ns)
      Box(Modifier.fluidTransitionSource("alert-src-default", ns))
      FluidAlert(
        onDismissRequest = { dismissed++ },
        title = "Dalla sorgente di serie",
        actions = listOf(FluidAlertAction("OK", {})),
        inHost = true,
        source = source,
      )
    }

    tapHostOutsideCard()
    assertEquals("valore di serie true chiude al tocco sullo scrim plain", 1, dismissed)
  }

  @Test fun `tutte le altre varianti pubbliche di FluidAlert rispettano dismissOnClickOutside false`() {
    val scenarios: List<Pair<String, @Composable (() -> Unit) -> Unit>> = listOf(
      "source" to { onDismiss ->
        FluidAlert(
          onDismissRequest = onDismiss,
          title = "Con sorgente",
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
          source = null,
          dismissOnClickOutside = false,
        )
      },
      "icon" to { onDismiss ->
        FluidAlert(
          onDismissRequest = onDismiss,
          title = "Con icona",
          icon = FluidIcons.Info,
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
          dismissOnClickOutside = false,
        )
      },
      "item" to { onDismiss ->
        FluidAlert(
          item = "Voce",
          onDismissRequest = onDismiss,
          title = { it },
          actions = { listOf(FluidAlertAction("OK", {})) },
          inHost = false,
          dismissOnClickOutside = false,
        )
      },
      "trailing-body" to { onDismiss ->
        FluidAlert(
          onDismissRequest = onDismiss,
          title = "Corpo",
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
          dismissOnClickOutside = false,
        ) { Text("Dettaglio") }
      },
      "icon-trailing-body" to { onDismiss ->
        FluidAlert(
          onDismissRequest = onDismiss,
          title = "Icona e corpo",
          icon = FluidIcons.Info,
          actions = listOf(FluidAlertAction("OK", {})),
          inHost = false,
          dismissOnClickOutside = false,
        ) { Text("Dettaglio") }
      },
      "item-trailing-body" to { onDismiss ->
        FluidAlert(
          item = "Voce",
          onDismissRequest = onDismiss,
          title = { it },
          actions = { listOf(FluidAlertAction("OK", {})) },
          inHost = false,
          dismissOnClickOutside = false,
        ) { Text(it) }
      },
    )

    for ((name, render) in scenarios) {
      ShadowDialog.reset()
      var dismissed = 0
      setContent {
        FluidTheme(EngineSettings(), systemBars = false) {
          render { dismissed++ }
        }
      }
      frames()
      val dialog = ShadowDialog.getLatestDialog()
      assertNotNull("Dialog mancante per variante $name", dialog)
      tapOutsideDialog(dialog)
      assertEquals("tocco fuori spento fallito per variante $name", 0, dismissed)
      pressDialogBack(dialog)
      assertEquals("Indietro fallito per variante $name", 1, dismissed)
    }
  }
}
