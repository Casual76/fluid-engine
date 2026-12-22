package dev.antigravity.fluidengine.ui.fluid

import android.app.Dialog
import android.os.Looper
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
import androidx.compose.runtime.Composer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * R39.2 · P-141 · Verifica `dismissOnClickOutside` su [FluidAlert] (sia nella finestra `Dialog`
 * sia in [FluidGlassModalHost]), che Indietro continui sempre a chiamare `onDismissRequest`, che
 * il valore di serie resti `true`, che tutte le varianti pubbliche accettino il parametro e che le
 * firme binarie precedenti (R38 e R39.1) siano conservate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R392P141AlertDismissOutsideTest {
  private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
  private val activity: ComponentActivity get() = controller.get()

  @After
  fun tearDown() {
    ShadowDialog.reset()
    controller.pause().stop().destroy()
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun frames(count: Int = 12) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    Snapshot.sendApplyNotifications()
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun tapOutsideDialog(dialog: Dialog) {
    val now = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, -100f, -100f, 0)
    val up = MotionEvent.obtain(now, now + 16L, MotionEvent.ACTION_UP, -100f, -100f, 0)
    try {
      dialog.dispatchTouchEvent(down)
      dialog.dispatchTouchEvent(up)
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
      content.dispatchTouchEvent(down)
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      content.dispatchTouchEvent(up)
    } finally {
      down.recycle()
      up.recycle()
    }
    frames()
  }

  private fun pressDialogBack(dialog: Dialog) {
    if (dialog is ComponentDialog) {
      dialog.onBackPressedDispatcher.onBackPressed()
    } else {
      @Suppress("DEPRECATION")
      dialog.onBackPressed()
    }
    frames()
  }

  private fun setHostContent(
    onPageClick: () -> Unit = {},
    alert: @Composable () -> Unit,
  ): FluidGlassModalHostState {
    lateinit var modalHost: FluidGlassModalHostState
    activity.setContent {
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

  @Test fun `tutte le firme pubbliche di FluidAlert hanno dismissOnClickOutside e conservano R38 e R39_1`() {
    val methods = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidSheetKt").declaredMethods
      .filter { it.name.substringBefore('-') == "FluidAlert" }
      .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }

    // 4 ponti R38 (senza FluidAlertInitialFocus)
    val r38 = methods.filter { params -> params.none { it == FluidAlertInitialFocus::class.java } }
    assertEquals(listOf(7, 8, 9, 9), r38.map { it.size }.sorted())

    // 7 ponti R39.1 (con FluidAlertInitialFocus, senza Boolean dismissOnClickOutside dopo initialFocus)
    val withFocus = methods.filter { params -> params.any { it == FluidAlertInitialFocus::class.java } }
    val r391 = withFocus.filter { params ->
      val idx = params.indexOf(FluidAlertInitialFocus::class.java)
      params.getOrNull(idx + 1) != java.lang.Boolean.TYPE
    }
    val r392 = withFocus.filter { params ->
      val idx = params.indexOf(FluidAlertInitialFocus::class.java)
      params.getOrNull(idx + 1) == java.lang.Boolean.TYPE
    }
    assertEquals("devono restare tutti i 7 ponti R39.1", 7, r391.size)
    assertEquals("devono esserci tutte le 7 varianti pubbliche R39.2", 7, r392.size)
    r391.forEach { old ->
      val idx = old.indexOf(FluidAlertInitialFocus::class.java)
      val expected = old.take(idx + 1) + java.lang.Boolean.TYPE + old.drop(idx + 1)
      assertTrue("manca la variante R39.2 per $old", r392.any { it == expected })
    }
  }

  @Test fun `Dialog con dismissOnClickOutside false ignora il tocco fuori ma Indietro chiude`() {
    var dismissed = 0
    activity.setContent {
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
    activity.setContent {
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

    activity.onBackPressedDispatcher.onBackPressed()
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

    activity.onBackPressedDispatcher.onBackPressed()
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
      activity.setContent {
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
