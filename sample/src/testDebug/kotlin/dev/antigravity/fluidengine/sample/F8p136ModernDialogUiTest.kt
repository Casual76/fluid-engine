@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/**
 * Verifiche UI reali su albero Compose + Robolectric del dialogo moderno (4.0, F8.136):
 * - 2 scelte corte affiancate a pari larghezza, specchiate in RTL;
 * - 3 scelte impilate in colonna;
 * - auto-stack al 200% di scala testo e con etichette lunghe (principale in alto, Annulla in fondo);
 * - messaggio lungo scorrevole con tasti sempre visibili e cliccabili;
 * - rispetto di `reducedMotion` (scala ferma a 1,0);
 * - overload opzionale con icona + fallback `inHost = false`.
 *
 * Include inoltre la cattura multimediale (`-Df8p136.capture=true`) per generare gli screenshot DOPO
 * e i fotogrammi 60fps del video dimostrativo senza rallentare i test ordinari.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h844dp-xhdpi")
class F8p136ModernDialogUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var rootView: View

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(ms: Int) = repeat((ms + 15) / 16) { stepFrame() }

  private fun captureWindowBitmap(): Bitmap {
    val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(
      compose.activity.window,
      android.graphics.Rect(0, 0, rootView.width, rootView.height),
      bitmap,
      { result = it },
      Handler(Looper.getMainLooper()),
    )
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  @Test
  fun twoShortActionsSitSideBySideAtEqualWidthAndMirrorInRtl() {
    var direction by mutableStateOf(LayoutDirection.Ltr)
    compose.setContent {
      DialogHarness(dark = false, layoutDirection = direction) {
        FluidAlert(
          onDismissRequest = {},
          title = "Eliminare la nota?",
          message = "Questa azione rimuove la nota dal dispositivo.",
          actions = listOf(
            FluidAlertAction("Annulla", {}),
            FluidAlertAction("Elimina", {}, emphasis = FluidAlertAction.Emphasis.Destructive),
          ),
        )
      }
    }
    compose.waitForIdle()

    val cancelLtr = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot
    val deleteLtr = compose.onNodeWithText("Elimina").fetchSemanticsNode().boundsInRoot
    assertTrue("LTR: Annulla e Elimina sulla stessa riga", abs(cancelLtr.center.y - deleteLtr.center.y) <= 2f)
    assertTrue("LTR: Annulla a sinistra di Elimina", cancelLtr.right < deleteLtr.left)
    assertTrue("LTR: pari larghezza", abs(cancelLtr.width - deleteLtr.width) <= 3f)
    assertTrue("Altezza capsula >= 48 dp (96 px @xhdpi)", cancelLtr.height >= 95f)

    direction = LayoutDirection.Rtl
    compose.waitForIdle()

    val cancelRtl = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot
    val deleteRtl = compose.onNodeWithText("Elimina").fetchSemanticsNode().boundsInRoot
    assertTrue("RTL: Annulla e Elimina sulla stessa riga", abs(cancelRtl.center.y - deleteRtl.center.y) <= 2f)
    assertTrue("RTL: Annulla a destra di Elimina", deleteRtl.right < cancelRtl.left)
  }

  @Test
  fun threeActionsStackVerticallyInDeclaredOrder() {
    compose.setContent {
      DialogHarness(dark = true) {
        FluidAlert(
          onDismissRequest = {},
          title = "Salvare le modifiche?",
          message = "Puoi conservare la bozza, scartarla oppure continuare.",
          actions = listOf(
            FluidAlertAction("Salva", {}, emphasis = FluidAlertAction.Emphasis.Preferred),
            FluidAlertAction("Non salvare", {}, emphasis = FluidAlertAction.Emphasis.Destructive),
            FluidAlertAction("Annulla", {}),
          ),
        )
      }
    }
    compose.waitForIdle()

    val save = compose.onNodeWithText("Salva").fetchSemanticsNode().boundsInRoot
    val discard = compose.onNodeWithText("Non salvare").fetchSemanticsNode().boundsInRoot
    val cancel = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot

    assertTrue("Salva sopra Non salvare", save.bottom < discard.top)
    assertTrue("Non salvare sopra Annulla", discard.bottom < cancel.top)
    assertTrue("Tutte le capsule hanno la stessa larghezza piena", abs(save.width - cancel.width) <= 3f)
  }

  @Test
  fun twoActionsAutoStackAt200PercentFontWithPrimaryOnTop() {
    compose.setContent {
      DialogHarness(dark = false, fontScale = 2.0f) {
        FluidAlert(
          onDismissRequest = {},
          title = "Eliminare la nota?",
          message = "Questa azione rimuove la nota dal dispositivo.",
          actions = listOf(
            FluidAlertAction("Annulla", {}),
            FluidAlertAction("Elimina", {}, emphasis = FluidAlertAction.Emphasis.Destructive),
          ),
        )
      }
    }
    compose.waitForIdle()

    val delete = compose.onNodeWithText("Elimina").fetchSemanticsNode().boundsInRoot
    val cancel = compose.onNodeWithText("Annulla").fetchSemanticsNode().boundsInRoot

    assertTrue("Al 200% Elimina sale sopra Annulla (auto-stack)", delete.bottom < cancel.top)
    assertTrue("Nessuna sovrapposizione verticale", cancel.top - delete.bottom >= 16f)
    assertTrue("Capsule a piena larghezza", abs(delete.width - cancel.width) <= 3f)
  }

  @Test
  fun twoLongLabelsAutoStackWithoutOverlap() {
    compose.setContent {
      DialogHarness(dark = false, fontScale = 1.0f) {
        FluidAlert(
          onDismissRequest = {},
          title = "Sincronizzazione",
          message = "Scegli come gestire i documenti locali.",
          actions = listOf(
            FluidAlertAction("Mantieni solo sul telefono", {}),
            FluidAlertAction("Carica e sostituisci sul cloud", {}, emphasis = FluidAlertAction.Emphasis.Preferred),
          ),
        )
      }
    }
    compose.waitForIdle()

    val primary = compose.onNodeWithText("Carica e sostituisci sul cloud").fetchSemanticsNode().boundsInRoot
    val cancel = compose.onNodeWithText("Mantieni solo sul telefono").fetchSemanticsNode().boundsInRoot

    assertTrue("Etichette lunghe: scelta principale sopra Annulla", primary.bottom < cancel.top)
    assertTrue("Nessuna sovrapposizione", cancel.top - primary.bottom >= 16f)
  }

  @Test
  fun longMessageScrollsWhileActionsStayReachableAndClickable() {
    var confirmed by mutableStateOf(false)
    val longBody = (1..30).joinToString("\n\n") { i ->
      "Paragrafo $i: questa descrizione dettagliata verifica che il corpo scorra dentro la card lasciando i tasti sempre raggiungibili."
    }
    compose.setContent {
      DialogHarness(dark = false) {
        FluidAlert(
          onDismissRequest = {},
          title = "Note di rilascio",
          message = longBody,
          actions = listOf(
            FluidAlertAction("Chiudi", {}),
            FluidAlertAction("Accetta", { confirmed = true }, emphasis = FluidAlertAction.Emphasis.Preferred),
          ),
        )
      }
    }
    compose.waitForIdle()

    val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
    val acceptBounds = compose.onNodeWithText("Accetta").fetchSemanticsNode().boundsInRoot
    assertTrue("Tasto Accetta resta dentro lo schermo", acceptBounds.bottom <= root.bottom)
    compose.onNodeWithText("Accetta").performClick()
    compose.waitForIdle()
    assertTrue("Il click sul tasto Accetta esegue l'azione", confirmed)
  }

  @Test
  fun reducedMotionKeepsScaleConstantOnEnterAndExit() {
    var open by mutableStateOf(false)
    compose.setContent {
      DialogHarness(dark = false, reducedMotion = true) {
        if (open) {
          FluidAlert(
            onDismissRequest = { open = false },
            title = "Conferma rapida",
            message = "Con moto ridotto nessun ingrandimento.",
            modifier = Modifier.testTag("rm-alert"),
            actions = listOf(
              FluidAlertAction("Annulla", { open = false }),
              FluidAlertAction("Procedi", { open = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
            ),
          )
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false

    compose.runOnUiThread { open = true }
    stepFrame()
    stepFrame()
    val earlyWidth = compose.onNodeWithTag("rm-alert").fetchSemanticsNode().boundsInRoot.width
    advanceFrames(300)
    val settledWidth = compose.onNodeWithTag("rm-alert").fetchSemanticsNode().boundsInRoot.width
    assertEquals("Con reducedMotion la scala resta 1,0 fin dal primo fotogramma", settledWidth, earlyWidth, 1.5f)

    compose.runOnUiThread { open = false }
    advanceFrames(48)
    val exitingWidth = compose.onNodeWithTag("rm-alert").fetchSemanticsNode().boundsInRoot.width
    assertEquals("Anche in uscita nessuna scala con reducedMotion", settledWidth, exitingWidth, 1.5f)

    advanceFrames(250)
    compose.onAllNodesWithText("Conferma rapida").assertCountEquals(0)
  }

  @Test
  fun optionalIconOverloadAndPlatformFallbackRenderCleanly() {
    var tappedHost by mutableStateOf(false)
    var tappedPlatform by mutableStateOf(false)
    var useHost by mutableStateOf(true)
    compose.setContent {
      DialogHarness(dark = false) {
        FluidAlert(
          onDismissRequest = {},
          title = "Svuotare il cestino?",
          icon = FluidIcons.Delete,
          message = "14 elementi verranno rimossi.",
          inHost = useHost,
          actions = listOf(
            FluidAlertAction("Annulla", {}),
            FluidAlertAction(
              label = "Svuota ora",
              emphasis = FluidAlertAction.Emphasis.Preferred,
              onClick = { if (useHost) tappedHost = true else tappedPlatform = true },
            ),
          ),
        )
      }
    }
    compose.waitForIdle()
    compose.onNodeWithText("Svuota ora").performClick()
    compose.waitForIdle()
    assertTrue("Click in host", tappedHost)

    useHost = false
    compose.waitForIdle()
    compose.onNodeWithText("Svuota ora").performClick()
    compose.waitForIdle()
    assertTrue("Click nella Dialog di piattaforma", tappedPlatform)
  }

  @Test
  fun closingDialogFadesSmoothlyWithoutBackdropRecaptureOrPixelation() {
    val frameLog: Lazy<Boolean> = ReflectionHelpers.getStaticField(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    val previousFrameLog: Any? = ReflectionHelpers.getField(frameLog, "_value")
    val previousDiag = FluidGlassDiagnostics.enabled
    ReflectionHelpers.setField(frameLog, "_value", true)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    try {
      var dark by mutableStateOf(false)
      var open by mutableStateOf(false)
      compose.setContent {
        DialogHarness(dark = dark) {
          if (open) {
            FluidAlert(
              onDismissRequest = { open = false },
              title = if (dark) "Salvare le modifiche?" else "Pubblicare gli appunti?",
              message = if (dark) {
                "Puoi conservare la bozza, scartarla oppure continuare a scrivere."
              } else {
                "Tutti i membri del gruppo potranno leggere la versione aggiornata."
              },
              actions = if (dark) {
                listOf(
                  FluidAlertAction("Salva", { open = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
                  FluidAlertAction("Non salvare", { open = false }, emphasis = FluidAlertAction.Emphasis.Destructive),
                  FluidAlertAction("Annulla", { open = false }),
                )
              } else {
                listOf(
                  FluidAlertAction("Annulla", { open = false }),
                  FluidAlertAction("Pubblica", { open = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
                )
              },
            )
          }
        }
      }
      compose.waitForIdle()
      compose.mainClock.autoAdvance = false

      fun maxChannelDiffInRoi(a: Bitmap, b: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Int {
        var worst = 0
        for (y in top until bottom) {
          for (x in left until right) {
            val pa = a.getPixel(x, y)
            val pb = b.getPixel(x, y)
            val dr = abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF))
            val dg = abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF))
            val db = abs((pa and 0xFF) - (pb and 0xFF))
            val d = maxOf(dr, dg, db)
            if (d > worst) worst = d
          }
        }
        return worst
      }

      fun meanLumaInRoi(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Double {
        var sum = 0.0
        var count = 0
        for (y in top until bottom step 2) {
          for (x in left until right step 2) {
            val p = bmp.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            sum += 0.299 * r + 0.587 * g + 0.114 * b
            count++
          }
        }
        return sum / count.coerceAtLeast(1)
      }

      fun verifyTheme(isDark: Boolean, label: String) {
        compose.runOnUiThread {
          dark = isDark
          open = false
        }
        advanceFrames(260)
        val cleanPage = captureWindowBitmap()
        // Fascia della card colorata sopra il dialogo (100% fuori dall'impronta del pannello): misura pulita dello scrim.
        val cleanScrimLuma = meanLumaInRoi(cleanPage, 100, 320, 720, 520)

        compose.runOnUiThread { open = true }
        advanceFrames(680)
        val openBmp = captureWindowBitmap()
        val openScrimLuma = meanLumaInRoi(openBmp, 100, 320, 720, 520)
        val scrimDelta = cleanScrimLuma - openScrimLuma
        openBmp.recycle()
        assertTrue("$label: scrim attivo da aperto (delta=$scrimDelta)", scrimDelta > 8.0)

        ShadowLog.clear()
        compose.runOnUiThread { open = false }
        var closingCaptures = 0
        var closingBudgetDenials = 0
        val scrimFractions = ArrayList<Double>(16)
        var lastBmp: Bitmap? = null
        repeat(16) {
          val logBefore = ShadowLog.getLogsForTag("FluidGlassFrame").size
          stepFrame()
          val newLogs = ShadowLog.getLogsForTag("FluidGlassFrame").drop(logBefore).map { it.msg }
          closingCaptures += newLogs.count { "kind=capture " in it }
          closingBudgetDenials += newLogs.count { "kind=glassBudgetDenied " in it }
          lastBmp?.recycle()
          val bmp = captureWindowBitmap()
          val frac = ((cleanScrimLuma - meanLumaInRoi(bmp, 100, 320, 720, 520)) / scrimDelta).coerceIn(0.0, 1.2)
          scrimFractions += frac
          lastBmp = bmp
        }
        val finalBmp = checkNotNull(lastBmp)
        try {
          assertEquals(
            "$label: in chiusura il dialogo non deve rifare catture del fondale (padding/blur restano costanti)",
            0,
            closingCaptures,
          )
          assertEquals(
            "$label: in chiusura nessun degrado di budget/scala sul fondale",
            0,
            closingBudgetDenials,
          )
          // F8.136d: lo scrim sfuma in 150 ms CSS ease-out (0, 0, 0.58, 1) senza mai fare scalini bruschi.
          val maxStep = (1 until scrimFractions.size).maxOf { i -> abs(scrimFractions[i - 1] - scrimFractions[i]) }
          assertTrue(
            "$label: nessuno scatto dello scrim fra fotogrammi consecutivi (maxStep=$maxStep, fracs=$scrimFractions)",
            maxStep < 0.28,
          )
          val firstDropIdx = scrimFractions.indexOfFirst { it < 0.95 }
          assertTrue("$label: la dissolvenza dello scrim parte entro i primi fotogrammi ($scrimFractions)", firstDropIdx in 0..4)
          val after32ms = scrimFractions[(firstDropIdx + 1).coerceAtMost(scrimFractions.lastIndex)]
          assertTrue(
            "$label: a ~32 ms di uscita lo scrim ease-out e' ancora presente (~67%, non 29%): got $after32ms ($scrimFractions)",
            after32ms > 0.52,
          )
          val residual = maxChannelDiffInRoi(cleanPage, finalBmp, 80, 620, 740, 1080)
          assertEquals(
            "$label: a chiusura completata nessun residuo di vetro o pixelatura sopra la pagina",
            0,
            residual,
          )
        } finally {
          finalBmp.recycle()
        }

        // F8.136d: chiusura interrotta a metà apertura (~80 ms): 0 ricatture, 0 degrado budget, 0 residui.
        compose.runOnUiThread { open = true }
        advanceFrames(80)
        ShadowLog.clear()
        compose.runOnUiThread { open = false }
        var interruptCaptures = 0
        var interruptDenials = 0
        var interruptLast: Bitmap? = null
        repeat(16) {
          val logBefore = ShadowLog.getLogsForTag("FluidGlassFrame").size
          stepFrame()
          val newLogs = ShadowLog.getLogsForTag("FluidGlassFrame").drop(logBefore).map { it.msg }
          interruptCaptures += newLogs.count { "kind=capture " in it }
          interruptDenials += newLogs.count { "kind=glassBudgetDenied " in it }
          interruptLast?.recycle()
          interruptLast = captureWindowBitmap()
        }
        val interruptFinal = checkNotNull(interruptLast)
        try {
          assertEquals("$label (mid-open): 0 ricatture in chiusura", 0, interruptCaptures)
          assertEquals("$label (mid-open): 0 glassBudgetDenied in chiusura", 0, interruptDenials)
          assertEquals(
            "$label (mid-open): 0 residui a fine uscita",
            0,
            maxChannelDiffInRoi(cleanPage, interruptFinal, 80, 620, 740, 1080),
          )
        } finally {
          interruptFinal.recycle()
          cleanPage.recycle()
        }
      }

      verifyTheme(isDark = false, label = "Chiaro")
      verifyTheme(isDark = true, label = "Scuro")
    } finally {
      ReflectionHelpers.setField(frameLog, "_value", previousFrameLog)
      FluidGlassDiagnostics.enabled = previousDiag
      FluidGlassDiagnostics.resetForTesting()
    }
  }

  @Test
  fun captureDopoStillsAndAnimationFrames() {
    val captureEnabled = System.getenv("F8P136_CAPTURE") == "true" ||
      java.lang.Boolean.getBoolean("f8p136.capture")
    Assume.assumeTrue(captureEnabled)

    val mediaRoot = File(
      System.getenv("F8P136_MEDIA_DIR")
        ?: System.getProperty("f8p136.mediaDir")
        ?: File(System.getProperty("java.io.tmpdir"), "f8-136-media").absolutePath,
    )
    val dopoDir = File(mediaRoot, "dopo").apply { mkdirs() }
    val framesDir = File(
      System.getenv("F8P136_FRAMES_DIR")
        ?: System.getProperty("f8p136.framesDir")
        ?: File(System.getProperty("java.io.tmpdir"), "f8-136-frames").absolutePath,
    ).apply { mkdirs() }

    // 8 scene identiche al PRIMA + 2 scene con icona per mostrare il nuovo overload.
    var dark by mutableStateOf(false)
    var fontScale by mutableStateOf(1.0f)
    var scene by mutableStateOf("2tasti")
    var dialogOpen by mutableStateOf(true)

    compose.setContent {
      DialogHarness(dark = dark, fontScale = fontScale) {
        if (dialogOpen) {
          when (scene) {
            "2tasti" -> FluidAlert(
              onDismissRequest = { dialogOpen = false },
              title = "Eliminare la nota?",
              message = "Questa azione rimuove la nota dal dispositivo e non può essere annullata.",
              actions = listOf(
                FluidAlertAction("Annulla", { dialogOpen = false }),
                FluidAlertAction("Elimina", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Destructive),
              ),
            )
            "2tasti-primary" -> FluidAlert(
              onDismissRequest = { dialogOpen = false },
              title = "Pubblicare gli appunti?",
              message = "Tutti i membri del gruppo potranno leggere la versione aggiornata.",
              actions = listOf(
                FluidAlertAction("Annulla", { dialogOpen = false }),
                FluidAlertAction("Pubblica", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
              ),
            )
            "3tasti" -> FluidAlert(
              onDismissRequest = { dialogOpen = false },
              title = "Salvare le modifiche?",
              message = "Puoi conservare la bozza, scartarla oppure continuare a scrivere.",
              actions = listOf(
                FluidAlertAction("Salva", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
                FluidAlertAction("Non salvare", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Destructive),
                FluidAlertAction("Annulla", { dialogOpen = false }),
              ),
            )
            "contenuto" -> FluidAlert(
              onDismissRequest = { dialogOpen = false },
              title = "Svuotare il cestino?",
              message = "Gli elementi rimossi definitivamente non potranno essere recuperati.",
              actions = listOf(
                FluidAlertAction("Annulla", { dialogOpen = false }),
                FluidAlertAction("Svuota ora", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
              ),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                FluidSelectionMark(selected = true)
                Text(
                  text = "Non chiedere più per 30 giorni",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
            "icona" -> FluidAlert(
              onDismissRequest = { dialogOpen = false },
              title = "Svuotare il cestino?",
              icon = FluidIcons.Delete,
              message = "I 14 elementi nel cestino verranno eliminati in modo definitivo.",
              actions = listOf(
                FluidAlertAction("Annulla", { dialogOpen = false }),
                FluidAlertAction("Svuota ora", { dialogOpen = false }, emphasis = FluidAlertAction.Emphasis.Preferred),
              ),
            )
          }
        }
      }
    }

    fun snap(file: File) {
      advanceFrames(640)
      val bmp = captureWindowBitmap()
      FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bmp.recycle()
    }

    compose.waitForIdle()
    compose.mainClock.autoAdvance = false

    data class Shot(val name: String, val dark: Boolean, val font: Float, val scene: String)
    val shots = listOf(
      Shot("dopo-2tasti-chiaro-100.png", false, 1.0f, "2tasti"),
      Shot("dopo-2tasti-scuro-100.png", true, 1.0f, "2tasti"),
      Shot("dopo-2tasti-primary-chiaro-100.png", false, 1.0f, "2tasti-primary"),
      Shot("dopo-3tasti-chiaro-100.png", false, 1.0f, "3tasti"),
      Shot("dopo-3tasti-scuro-100.png", true, 1.0f, "3tasti"),
      Shot("dopo-2tasti-chiaro-200.png", false, 2.0f, "2tasti"),
      Shot("dopo-2tasti-scuro-200.png", true, 2.0f, "2tasti"),
      Shot("dopo-contenuto-chiaro-100.png", false, 1.0f, "contenuto"),
      Shot("dopo-icona-chiaro-100.png", false, 1.0f, "icona"),
      Shot("dopo-icona-scuro-100.png", true, 1.0f, "icona"),
    )

    shots.forEach { s ->
      compose.runOnUiThread { dialogOpen = false }
      advanceFrames(260)
      compose.runOnUiThread {
        dark = s.dark
        fontScale = s.font
        scene = s.scene
        dialogOpen = true
      }
      snap(File(dopoDir, s.name))
    }

    // Sequenza fotogramma per fotogramma (60fps reali, 16 ms/frame) per il video MP4 di apertura (~600 ms completi +
    // pausa chiara), pressione morbida 150 ms sul tasto, e chiusura completa 150 ms senza scatto sullo scrim.
    framesDir.listFiles()?.forEach { it.delete() }
    var frameIndex = 0
    fun captureFrames(count: Int) {
      repeat(count) {
        stepFrame()
        val bmp = captureWindowBitmap()
        val f = File(framesDir, String.format("frame_%04d.png", frameIndex++))
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
        bmp.recycle()
      }
    }

    // Clip 1: Chiaro — 2 tasti (Normal + Preferred), apertura completa 0.92 -> 1.0076 -> 1.0 (~600 ms) + pausa chiara,
    // pressione 150 ms su "Pubblica", chiusura 150 ms con scrim ease-out separato.
    compose.runOnUiThread {
      dialogOpen = false
      dark = false
      fontScale = 1.0f
      scene = "2tasti-primary"
    }
    advanceFrames(300)
    captureFrames(16) // ~256 ms pagina pulita

    compose.runOnUiThread { dialogOpen = true }
    captureFrames(64) // ~1024 ms: ~600 ms molla completa + ~370 ms pausa chiara da aperto

    // Pressione visibile sulla capsula Primary ("Pubblica").
    compose.onNodeWithText("Pubblica").performTouchInput { down(center) }
    captureFrames(20) // ~320 ms: affondo 150 ms (scale 0.97) + breve tenuta
    compose.onNodeWithText("Pubblica").performTouchInput { up() }
    captureFrames(30) // ~480 ms: chiusura completa 150 ms (pannello + scrim ease-out) + pagina pulita

    // Clip 2: Scuro — 3 tasti impilati (Preferred + Destructive + Normal), apertura completa, pressione "Salva", chiusura.
    compose.runOnUiThread {
      dialogOpen = false
      dark = true
      fontScale = 1.0f
      scene = "3tasti"
    }
    advanceFrames(260)
    captureFrames(16)

    compose.runOnUiThread { dialogOpen = true }
    captureFrames(64)

    compose.onNodeWithText("Salva").performTouchInput { down(center) }
    captureFrames(20)
    compose.onNodeWithText("Salva").performTouchInput { up() }
    captureFrames(30)

    assertTrue("Frame generati >= 240", frameIndex >= 240)
  }

  @Composable
  private fun DialogHarness(
    dark: Boolean,
    fontScale: Float = 1.0f,
    reducedMotion: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    dialog: @Composable () -> Unit,
  ) {
    val settings = EngineSettings(
      themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT,
      accentMode = AccentMode.CUSTOM_PRESET,
      customAccentName = "fluid",
    )
    val baseDensity = LocalDensity.current
    rootView = LocalView.current
    val hostState = rememberFluidGlassModalHostState()
    val backdrop = rememberGlassBackdrop()

    FluidTheme(settings = settings, systemBars = false) {
      CompositionLocalProvider(
        LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
        LocalLayoutDirection provides layoutDirection,
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f),
        LocalFluidGlassModalHostState provides hostState,
      ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val scheme = MaterialTheme.colorScheme
            val bgBrush = if (dark) {
              Brush.verticalGradient(listOf(Color(0xFF0E1624), Color(0xFF0A0D14), Color(0xFF080A0F)))
            } else {
              Brush.verticalGradient(listOf(Color(0xFFD5E1F4), Color(0xFFE7ECF5), Color(0xFFDCE2EE)))
            }
            val cardBrush = if (dark) {
              Brush.linearGradient(listOf(Color(0xFF21406A), Color(0xFF2D5B6B), Color(0xFF287C6A)))
            } else {
              Brush.linearGradient(listOf(Color(0xFF5386D8), Color(0xFFE38E0E), Color(0xFF39A96B)))
            }
            Column(
              modifier = Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop)
                .background(bgBrush)
                .padding(horizontal = 20.dp, vertical = 56.dp),
            ) {
              Text(text = "Note", style = MaterialTheme.typography.headlineLarge, color = scheme.onBackground)
              Text(
                text = "12 elementi nel taccuino",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(20.dp))
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(140.dp)
                  .clip(ContinuousCornerShape(FluidRadius.Card))
                  .background(cardBrush),
              )
              Spacer(modifier = Modifier.height(18.dp))
              FluidListGroup {
                FluidListRow(title = "Appunti della riunione", subtitle = "Modificato oggi alle 14:30", onClick = {})
                FluidListDivider()
                FluidListRow(title = "Lista della spesa", subtitle = "Pane, olio, mele, caffè", onClick = {})
                FluidListDivider()
                FluidListRow(title = "Progetto Liquid Glass", subtitle = "Dialoghi e tasti tridimensionali", onClick = {})
              }
            }
            dialog()
            FluidGlassModalHost(state = hostState, backdrop = backdrop)
          }
      }
    }
  }
}
