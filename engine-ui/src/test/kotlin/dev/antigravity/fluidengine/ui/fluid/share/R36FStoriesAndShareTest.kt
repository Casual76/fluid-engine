package dev.antigravity.fluidengine.ui.fluid.share

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.compose.runtime.Composable
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesLabels
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.fluidStoriesCustomActions
import dev.antigravity.fluidengine.ui.fluid.fluidStoriesEndHandler
import dev.antigravity.fluidengine.ui.fluid.fluidStoriesShowsPauseControl
import dev.antigravity.fluidengine.ui.fluid.fluidStoriesStateDescription
import dev.antigravity.fluidengine.ui.fluid.fluidStoriesTimerRunning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36-F · Test TDD per MG-06 (`FluidStories.onFinished` + coerenza TalkBack)
 * e CV-03b (`FluidShareSheet.onBeforeExternalLaunch` + `FluidShareActions.openInDefaultApp`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it")
class R36FStoriesAndShareTest {

  private class RecordingLaunchContext(
    base: Context,
    private val events: MutableList<String>,
  ) : ContextWrapper(base) {
    val startedIntents = mutableListOf<Intent>()

    override fun startActivity(intent: Intent) {
      events += "startActivity:${intent.action}"
      startedIntents += intent
    }
  }

  // --- MG-06: FluidStories --------------------------------------------------------------------

  @Test
  fun `MG-06 onFinished sull'ultima storia ferma a 1f senza chiudere e ferma il timer`() {
    val state = FluidStoriesState(initialIndex = 0, index = 2, paused = false)
    state.count = 3
    var closed = 0
    var finished = 0
    state.onEnd = fluidStoriesEndHandler(
      state = state,
      onFinished = { finished++ },
      close = { closed++ },
    )

    state.next()
    assertEquals("onFinished invocato una volta", 1, finished)
    assertEquals("onDismissRequest non deve essere invocato con onFinished presente", 0, closed)
    assertEquals("la barra dell'ultima storia resta piena a 1f", 1f, state.progress, 0f)
    assertFalse(
      "il timer si ferma a fine corsa sull'ultima storia evitando loop su onFinished",
      fluidStoriesTimerRunning(
        shown = true,
        paused = false,
        held = false,
        talkBack = false,
        resumed = true,
        closing = false,
        dragging = false,
        atLastEnd = true,
      ),
    )

    // Senza onFinished mantiene la chiusura predefinita.
    state.onEnd = fluidStoriesEndHandler(state = state, onFinished = null, close = { closed++ })
    state.next()
    assertEquals(1, closed)
  }

  @Test
  fun `MG-06 con TalkBack attivo omette Pausa da tasti, azioni custom e stateDescription`() {
    val labels = FluidStoriesLabels()

    assertFalse("con TalkBack il tasto Pausa non va mostrato", fluidStoriesShowsPauseControl(talkBack = true))
    assertTrue("senza TalkBack il tasto Pausa resta visibile", fluidStoriesShowsPauseControl(talkBack = false))

    val tbActions = fluidStoriesCustomActions(
      labels = labels,
      paused = false,
      talkBack = true,
      onNext = {},
      onPrevious = {},
      onTogglePause = {},
      onClose = {},
    ).map { it.label }
    assertEquals(listOf("Successiva", "Precedente", "Chiudi"), tbActions)

    val normalActions = fluidStoriesCustomActions(
      labels = labels,
      paused = false,
      talkBack = false,
      onNext = {},
      onPrevious = {},
      onTogglePause = {},
      onClose = {},
    ).map { it.label }
    assertEquals(listOf("Successiva", "Precedente", "Pausa", "Chiudi"), normalActions)

    assertEquals(
      "con TalkBack attivo non annuncia In pausa anche se state.paused fosse true",
      "Storia 2 di 4",
      fluidStoriesStateDescription(paused = true, talkBack = true, index = 1, count = 4, labels = labels),
    )
    assertEquals(
      "senza TalkBack mantiene In pausa",
      "In pausa",
      fluidStoriesStateDescription(paused = true, talkBack = false, index = 1, count = 4, labels = labels),
    )
  }

  // --- CV-03b: FluidShareSheet & FluidShareActions onBeforeExternalLaunch ---------------------

  @Test
  fun `CV-03b launchShareTarget invoca onBeforeExternalLaunch esattamente prima di startActivity`() {
    val events = mutableListOf<String>()
    val ctx = RecordingLaunchContext(RuntimeEnvironment.getApplication(), events)
    val item = FluidShareItem.text("https://example.org", title = "Link")
    val target = FluidShareTarget("dev.antigravity.mail", "dev.antigravity.mail.ShareActivity", "Pampa Mail", icon = null)

    val sent = launchShareTarget(ctx, item, target, onBeforeExternalLaunch = { events += "before" })

    assertTrue(sent)
    assertEquals(listOf("before", "startActivity:${Intent.ACTION_SEND}"), events)
  }

  @Test
  fun `CV-03b openChooser invoca onBeforeExternalLaunch esattamente prima di startActivity`() {
    val events = mutableListOf<String>()
    val ctx = RecordingLaunchContext(RuntimeEnvironment.getApplication(), events)
    val item = FluidShareItem.text("Appunto", title = "Nota")

    openChooser(
      context = ctx,
      item = item,
      labels = FluidShareLabels(),
      chooserActions = emptyList(),
      onBeforeExternalLaunch = { events += "before" },
    ) {
      events += "then"
    }

    assertEquals(listOf("before", "startActivity:${Intent.ACTION_CHOOSER}", "then"), events)
  }

  @Test
  fun `CV-03b launchShareSave invoca onBeforeExternalLaunch esattamente prima di CreateDocument e OpenDocumentTree`() {
    val singleEvents = mutableListOf<String>()
    val single = FluidShareItem.text("Contenuto", title = "Appunto")
    launchShareSave(
      item = single,
      onBeforeExternalLaunch = { singleEvents += "before" },
      launchMany = { singleEvents += "openTree" },
      launchOne = { name -> singleEvents += "createDoc:$name" },
    )
    assertEquals(listOf("before", "createDoc:Appunto.txt"), singleEvents)

    val multiEvents = mutableListOf<String>()
    val multi = FluidShareItem.files(
      uris = listOf(Uri.parse("content://test/a.jpg"), Uri.parse("content://test/b.jpg")),
      title = "2 foto",
      mimeType = "image/jpeg",
    )
    launchShareSave(
      item = multi,
      onBeforeExternalLaunch = { multiEvents += "before" },
      launchMany = { multiEvents += "openTree" },
      launchOne = { multiEvents += "createDoc" },
    )
    assertEquals(listOf("before", "openTree"), multiEvents)
  }

  @Test
  fun `CV-03b launchSharePrint invoca onBeforeExternalLaunch solo quando stampabile e subito prima di print`() {
    val app = RuntimeEnvironment.getApplication()
    val events = mutableListOf<String>()
    val printable = FluidShareItem.text("Documento da stampare", title = "Stampa")

    val ok = launchSharePrint(
      context = app,
      item = printable,
      onBeforeExternalLaunch = { events += "before" },
      hasPrintService = { true },
      print = { _, _, _ -> events += "print"; true },
    )
    assertTrue(ok)
    assertEquals(listOf("before", "print"), events)

    // Non stampabile (video): non deve invocare onBeforeExternalLaunch.
    events.clear()
    val video = FluidShareItem.file(Uri.parse("content://test/clip.mp4"), "clip.mp4", "video/mp4")
    val notPrintable = launchSharePrint(
      context = app,
      item = video,
      onBeforeExternalLaunch = { events += "before" },
      hasPrintService = { true },
      print = { _, _, _ -> events += "print"; true },
    )
    assertFalse(notPrintable)
    assertTrue("nessun hook su elemento non stampabile", events.isEmpty())
  }

  @Test
  fun `CV-03b openInDefaultApp invoca onBeforeExternalLaunch prima di startActivity solo se esiste un'altra app`() {
    val app: Application = RuntimeEnvironment.getApplication()
    val uri = Uri.parse("content://dev.prova.file/documento.pdf")
    val item = FluidShareItem.file(uri, "documento.pdf", "application/pdf")
    val other = ComponentName("com.altra.lettore", "com.altra.lettore.PdfActivity")
    val events = mutableListOf<String>()
    val recordingCtx = RecordingLaunchContext(app, events)

    // Caso 1: nessuna altra app installata -> nessun hook, solo onNoOtherApp.
    var notices = 0
    val actionNoApp = FluidShareActions.openInDefaultApp(
      context = recordingCtx,
      onNoOtherApp = { notices++ },
      onBeforeExternalLaunch = { events += "before-explicit" },
    )
    withFluidShareExternalLaunchHook({ events += "before-sheet" }) {
      actionNoApp.onClick(item)
    }
    assertEquals(1, notices)
    assertTrue("senza altre app non deve chiamare onBeforeExternalLaunch ne' startActivity: $events", events.isEmpty())

    // Caso 2: esiste un'altra app -> l'hook dello sheet + eventuale hook esplicito scattano prima di startActivity.
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(other)
    pm.addIntentFilterForActivity(
      other,
      IntentFilter(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("application/pdf")
      },
    )

    val actionSheetOnly = FluidShareActions.openInDefaultApp(context = recordingCtx, onNoOtherApp = { notices++ })
    withFluidShareExternalLaunchHook({ events += "before-sheet" }) {
      actionSheetOnly.onClick(item)
    }
    assertEquals(listOf("before-sheet", "startActivity:${Intent.ACTION_VIEW}"), events)

    // Caso 3: azione in-app dentro FluidShareSheet non invoca mai onBeforeExternalLaunch.
    events.clear()
    var inAppClicks = 0
    withFluidShareExternalLaunchHook({ events += "before-sheet" }) {
      inAppClicks++
    }
    assertEquals(1, inAppClicks)
    assertTrue("un'azione in-app non deve far scattare onBeforeExternalLaunch", events.isEmpty())
  }
}

/**
 * Verifica di compatibilita' sorgente per [FluidStories], [FluidShareSheet] e [FluidShareActions.openInDefaultApp].
 * R36 · La firma R35 di ciascuno e' di nuovo visibile e il parametro nuovo non ha un valore di serie: le chiamate senza
 * `onFinished`/`onBeforeExternalLaunch` vanno alla firma R35, e la lambda in coda resta `actions`, `people` e
 * `onNoOtherApp`. L'elenco completo delle forme (per posizione, con la lambda fra le parentesi o `null`) sta in
 * `R36CloseShareCompatTest`.
 */
@Composable
@Suppress("unused", "UNUSED_ANONYMOUS_PARAMETER")
private fun R36FStoriesAndShareCompatCompileCheck(
  stories: List<FluidStory>,
  item: FluidShareItem?,
  context: Context,
) {
  FluidStories(visible = true, stories = stories, onDismissRequest = {})
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, onFinished = {})
  FluidStories(visible = true, stories = stories, onDismissRequest = {}) { _ -> }
  FluidStories(true, stories, {}) { story -> }
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, onFinished = {}) { story -> }

  FluidShareSheet(item = item, onDismissRequest = {})
  FluidShareSheet(item = item, onDismissRequest = {}, onBeforeExternalLaunch = {})
  FluidShareSheet(
    item,
    {},
    emptyList(),
    FluidShareOptions(),
    FluidShareTrust.SameSigner,
    emptyList(),
    FluidShareLabels(),
    null,
    {},
    null,
  )
  FluidShareSheet(item, {}) { shared, close -> }
  FluidShareSheet(item = item, onDismissRequest = {}, onBeforeExternalLaunch = {}) { shared, close -> }
  FluidShareActions.openInDefaultApp(context)
  FluidShareActions.openInDefaultApp(context, onBeforeExternalLaunch = {})
  FluidShareActions.openInDefaultApp(context) { shared -> }
  FluidShareActions.openInDefaultApp(context, onBeforeExternalLaunch = {}) { shared -> }
}
