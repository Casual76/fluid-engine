package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

/**
 * F8.97 · I tre difetti che Pampa Archive ha trovato adottando la R23, provati sul foglio vero (Robolectric, col dito) e
 * sulle regole dei nomi. Questa classe usa solo firme che c'erano già sulla base (`base-r24i`), così cade lì:
 * - E-70 · Indietro in «pronto» chiudeva l'attività senza passare da `onClose`; il percorso della sessione nasceva solo con
 *   la copia;
 * - E-71 · con `editableName` l'engine rinominava la copia prima di `onSave`;
 * - E-72 · la riga «Non arrivati: …» mostrava il nome dell'altra app con i caratteri di controllo e di direzione.
 */
// La prova legge le frasi italiane di serie dell'engine.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p97ShareInDefectsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val destinations = listOf(FluidShareInDestination("appunti", "Appunti"), FluidShareInDestination("scuola", "Scuola"))

  @Before fun start() {
    // Gli intent costruiti dalla prova non arrivano da un lancio Android.
    val activity = compose.activity
    ReflectionHelpers.setField(activity, "mInitialCaller", null)
    activity.setIntent(activity.intent)
    Robolectric.setupContentProvider(F8p88OtherApp::class.java, F8p88OtherApp.Authority)
    F8p88OtherApp.broken.clear()
    F8p88OtherApp.denied.clear()
    F8p88OtherApp.opened.clear()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** Una condivisione vera di un file: nel `ClipData` con la concessione di lettura, come fa `startActivity` (E-57). */
  private fun share(name: String): Intent {
    val uri = F8p88OtherApp.uri(name)
    return Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uri)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also { it.clipData = ClipData.newRawUri("", uri) }
  }

  /** Il lavoro della sessione (`Dispatchers.Main` del ViewModel) gira fuori dall'orologio di Compose: si fa girare a mano. */
  private fun settle(until: () -> Boolean) {
    compose.waitUntil(8_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      until()
    }
  }

  private fun ready() = runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess

  // --- E-70 · Indietro passa dal foglio --------------------------------------------------------------------------

  @Test fun backWhenReadyClosesThroughOnClose() {
    var closed = 0
    var reachedTheActivity = 0
    compose.runOnUiThread {
      // Quello che fa Android con un Indietro che nessuno prende: chiude l'attività. Qui lo si conta.
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          reachedTheActivity++
        }
      })
    }
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Portare il libro")
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(intent, FluidShareInPolicy())
        FluidShareInSheet(state, destinations, onSave = { _, _ -> }, onClose = { closed++ }, title = "Pampa Archive")
      }
    }
    settle { ready() }
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitUntil(5_000) { closed == 1 }
    assertEquals("Indietro in «pronto» non arriva all'attività: chiude il foglio, che lo dice all'app", 0, reachedTheActivity)
    // Il foglio si sta già chiudendo: un secondo Indietro torna ad Android, una volta sola.
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertEquals(1, closed)
    assertEquals(1, reachedTheActivity)
  }

  @Test fun theSessionFolderIsKnownBeforeTheCopyStarts() {
    val copies = File(compose.activity.filesDir, "arrivi-f8p97")
    var first: File? = null
    var phaseAtFirst: FluidShareInPhase? = null
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(share("a.jpg"), FluidShareInPolicy(), copiesIn = copies)
        if (phaseAtFirst == null) {
          phaseAtFirst = state.phase
          first = state.folder
        }
        FluidShareInSheet(state, destinations, onSave = { _, _ -> }, onClose = {}, title = "Pampa Archive")
      }
    }
    compose.waitForIdle()
    assertEquals(FluidShareInPhase.Reading, phaseAtFirst)
    assertNotNull("il percorso c'è già alla prima composizione, prima della lettura e della copia", first)
    assertEquals(copies, first!!.parentFile)
  }

  // --- E-71 · La copia non si rinomina prima di onSave -------------------------------------------------------------

  @Test fun theCopyKeepsItsNameUntilTheAppSaves() {
    var state: FluidShareInState? = null
    var savedFile: File? = null
    var existedAtSave = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val s = rememberFluidShareInState(share("Pagella.pdf"), FluidShareInPolicy())
        state = s
        FluidShareInSheet(
          s, destinations,
          onSave = { _, content ->
            savedFile = content.files.single()
            existedAtSave = File(s.folder, "Pagella.pdf").exists()
          },
          onClose = {}, title = "Pampa Archive", editableName = true,
        )
      }
    }
    settle { ready() && runCatching { compose.onNodeWithTag(FluidShareInTags.Name).assertExists() }.isSuccess }
    compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidShareInTags.Name))).performTextReplacement("Pagella primo quadrimestre")
    compose.waitForIdle()
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle { savedFile != null }
    assertEquals("la copia arriva a onSave col suo nome: la rinomina la fa l'app, dopo la sua scheda", "Pagella.pdf", savedFile!!.name)
    assertTrue("e sta ancora dov'era", existedAtSave)
    assertFalse("nessuna copia rinominata nella cartella dell'arrivo", File(state!!.folder, "Pagella primo quadrimestre.pdf").exists())
  }

  // --- E-72 · I nomi della riga «Non arrivati» ---------------------------------------------------------------------

  @Test fun theNotReceivedRowShowsCleanNames() {
    // «fattura‮fdp.exe» con U+202E si legge «fatturaexe.pdf»; un campanello (U+0007) e un cambio di riga (U+2028).
    val tricky = "fattura‮fdp.exe"
    val state = FluidShareInState(FluidShareInPolicy())
    val files = listOf(
      FluidIncomingFile(Uri.parse("content://x/1"), "application/pdf", tricky, 10L),
      FluidIncomingFile(Uri.parse("content://x/2"), "text/plain", "nota\u0007 due.txt", 10L),
    )
    state.incoming = FluidIncoming.Files(files)
    state.copies = files.map { FluidCopiedFile(it, null, FluidShareInProblem.Unreadable) }
    state.phase = FluidShareInPhase.Nothing
    val status = statusText(state, FluidShareInLabels(), failed = false)
    assertTrue(status, "Non arrivati" in status)
    val hidden = listOf('‮', '\u0007', ' ')
    assertFalse("niente caratteri di controllo o di direzione: $status", status.any { it in hidden })
    assertTrue(status, "fattura_fdp.exe (non si legge)" in status)
    // La stessa ripulitura delle copie: anche il nome della copia perde il cambio di direzione.
    val copyName = fluidIncomingName(files[0], 0)
    assertFalse(copyName, copyName.any { it in hidden })
    assertEquals("fattura_fdp.exe", copyName)
  }
}
