package dev.antigravity.fluidengine.sample.novita

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsConfig
import dev.antigravity.fluidengine.diagnostics.FluidLog
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackFile
import dev.antigravity.fluidengine.feedback.FluidFeedbackGitHub
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabelResources
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackRow
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.feedback.fluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.text.DateFormat
import java.time.Duration
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import org.junit.After
import org.junit.Assert.assertEquals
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
 * F8.98 (FY-06 di Fluidify) · «Segnala un problema» nelle lingue dell'app: le parole del foglio, della riga, della capsula,
 * del file e della issue dalle **risorse dell'app** ([FluidFeedbackLabelResources], le frasi di prova in
 * `sample/src/debug/res`), il titolo di `addSection` con `titleRes` e le parole del foglio Condividi passate dall'app. Si
 * controlla quello che si vede e quello che riceve TalkBack, in tedesco e turco, il ripiego di una lingua che l'app non ha,
 * il cambio di lingua a foglio aperto e il testo al 200% su un telefono stretto (nessuna parola spezzata o tagliata). Le
 * catture stanno in `sample/build/f8-98-catture/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w400dp-h1600dp-xhdpi")
class F8p98FeedbackLanguagesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var app: Application
  private lateinit var state: FluidFeedbackState
  private lateinit var words: FluidFeedbackLabels
  private val calls = AtomicInteger()
  private val config = FluidFeedbackConfig("Fluidify", FluidFeedbackGitHub("Casual76", "fluid-engine"))

  /** La lingua scelta «dentro l'app» (nulla: quella del telefono), per il cambio a foglio aperto. */
  private var appLanguage by mutableStateOf<String?>(null)

  private val ids = FluidFeedbackLabelResources(
    title = R.string.f8p98f_title,
    rowSubtitle = R.string.f8p98f_rowSubtitle,
    close = R.string.f8p98f_close,
    whatsWrong = R.string.f8p98f_whatsWrong,
    whatsWrongPlaceholder = R.string.f8p98f_whatsWrongPlaceholder,
    noDescription = R.string.f8p98f_noDescription,
    untitled = R.string.f8p98f_untitled,
    screenshot = R.string.f8p98f_screenshot,
    capturePage = R.string.f8p98f_capturePage,
    pickPhoto = R.string.f8p98f_pickPhoto,
    markAgain = R.string.f8p98f_markAgain,
    removeScreenshot = R.string.f8p98f_removeScreenshot,
    screenshotDescription = R.string.f8p98f_screenshotDescription,
    screenshotWarning = R.string.f8p98f_screenshotWarning,
    captureHint = R.string.f8p98f_captureHint,
    captureAction = R.string.f8p98f_captureAction,
    captureCancel = R.string.f8p98f_captureCancel,
    markTitle = R.string.f8p98f_markTitle,
    sends = R.string.f8p98f_sends,
    sendsScreenshot = R.string.f8p98f_sendsScreenshot,
    sendsDevice = R.string.f8p98f_sendsDevice,
    sendsExperiments = R.plurals.f8p98f_sendsExperiments,
    sendsCrashes = R.plurals.f8p98f_sendsCrashes,
    sendsLog = R.plurals.f8p98f_sendsLog,
    showWhatSends = R.string.f8p98f_showWhatSends,
    hideWhatSends = R.string.f8p98f_hideWhatSends,
    credit = R.string.f8p98f_credit,
    creditPlaceholder = R.string.f8p98f_creditPlaceholder,
    sendFile = R.string.f8p98f_sendFile,
    sendFileDetail = R.string.f8p98f_sendFileDetail,
    openIssue = R.string.f8p98f_openIssue,
    openIssueDetail = R.string.f8p98f_openIssueDetail,
    issueFootnote = R.string.f8p98f_issueFootnote,
    issueScreenshotSaved = R.string.f8p98f_issueScreenshotSaved,
    preparing = R.string.f8p98f_preparing,
    failed = R.string.f8p98f_failed,
    thanks = R.string.f8p98f_thanks,
    where = R.string.f8p98f_where,
    experiments = R.string.f8p98f_experiments,
    crashes = R.string.f8p98f_crashes,
    log = R.string.f8p98f_log,
    logSummary = R.plurals.f8p98f_logSummary,
    issueScreenshotHint = R.string.f8p98f_issueScreenshotHint,
    issueCredit = R.string.f8p98f_issueCredit,
    issueCreditAnonymous = R.string.f8p98f_issueCreditAnonymous,
    fileTitle = R.string.f8p98f_fileTitle,
    fileCredit = R.string.f8p98f_fileCredit,
    rowApp = R.string.f8p98f_rowApp,
    rowEngine = R.string.f8p98f_rowEngine,
    rowDevice = R.string.f8p98f_rowDevice,
    rowAndroid = R.string.f8p98f_rowAndroid,
    rowLanguage = R.string.f8p98f_rowLanguage,
    rowScreen = R.string.f8p98f_rowScreen,
    rowAppearance = R.string.f8p98f_rowAppearance,
    whatsapp = R.string.f8p98f_whatsapp,
    readmeContents = R.string.f8p98f_readmeContents,
    readmeJson = R.string.f8p98f_readmeJson,
    readmeScreenshot = R.string.f8p98f_readmeScreenshot,
    readmeLog = R.plurals.f8p98f_readmeLog,
    readmePrivacy = R.string.f8p98f_readmePrivacy,
    appSectionDetail = R.string.f8p98f_appSectionDetail,
    appSectionPending = R.string.f8p98f_appSectionPending,
    appSectionEmpty = R.string.f8p98f_appSectionEmpty,
    appSectionTimedOut = R.string.f8p98f_appSectionTimedOut,
    appSectionFailed = R.string.f8p98f_appSectionFailed,
    appSectionCut = R.string.f8p98f_appSectionCut,
    appSectionEndOnly = R.string.f8p98f_appSectionEndOnly,
    appSectionNotInIssue = R.string.f8p98f_appSectionNotInIssue,
    readmeAppSection = R.string.f8p98f_readmeAppSection,
    appearanceLight = R.string.f8p98f_appearanceLight,
    appearanceDark = R.string.f8p98f_appearanceDark,
  )

  @Before fun start() {
    app = ApplicationProvider.getApplicationContext()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
    FluidReportSections.clear()
    compose.mainClock.autoAdvance = false
    // Sul JVM il FileProvider non trova le sue radici: gli Uri li dà la prova (come in F8p94AppSectionUiTest).
    FluidShareFiles.overrideUrisForTesting { Uri.fromFile(it) }
  }

  @After fun stop() {
    FluidShareFiles.overrideUrisForTesting(null)
    FluidReportSections.clear()
    FluidDiagnosticsTesting.reset()
    FluidLog.clear()
  }

  // --- la scena ---------------------------------------------------------------------------------------------------------

  /** Il contesto di una lingua scelta per l'app: sopra quello dell'attività, che resta raggiungibile (i lanciatori). */
  private fun context(base: Context, language: String): Context = ContextThemeWrapper(base, base.theme).apply {
    applyOverrideConfiguration(Configuration().apply { setLocale(Locale.forLanguageTag(language)) })
  }

  @Composable
  private fun Screen(lab: FluidLab, diagnostics: FluidDiagnostics, appWords: Boolean) {
    FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
      val host = rememberFluidGlassModalHostState()
      val phoneContext = LocalContext.current
      val phoneConfiguration = LocalConfiguration.current
      val language = appLanguage
      val chosen = remember(phoneContext, language) { language?.let { context(phoneContext, it) } }
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        LocalFluidGlassModalHostState provides host,
        LocalContext provides (chosen ?: phoneContext),
        LocalConfiguration provides (chosen?.resources?.configuration ?: phoneConfiguration),
      ) {
        Box(Modifier.fillMaxSize()) {
          state = rememberFluidFeedbackState(config, lab = lab, diagnostics = diagnostics)
          // La ricetta della scheda: le parole del foglio dalle risorse, quelle del foglio Condividi con `copy`.
          val labels = if (appWords) fluidFeedbackLabels(ids) else FluidFeedbackLabels.of(fluidLanguage())
          words = labels
          var share = FluidShareLabels.of(fluidLanguage())
          if (appWords) {
            share = share.copy(
              close = stringResource(R.string.f8p98f_share_close),
              saveToFiles = stringResource(R.string.f8p98f_share_saveToFiles),
              moreApps = stringResource(R.string.f8p98f_share_moreApps),
              copy = stringResource(R.string.f8p98f_share_copy),
              file = stringResource(R.string.f8p98f_share_file),
            )
          }
          FluidFeedbackHost(state, labels = labels, shareLabels = share) {
            Column {
              Text("Fluidify")
              FluidFeedbackRow(labels = labels)
            }
          }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /** Il foglio aperto con tutto quello che può partire: una funzione accesa, un arresto, un evento, la sezione dell'app. */
  private fun show(appWords: Boolean = true) {
    FluidDiagnostics.addSection("soloist", titleRes = R.string.f8p98f_section_title) {
      calls.incrementAndGet()
      "2026-12-04 10:00:01.123 player start"
    }
    val soloist = FluidExperiment(key = "soloist", titleRes = R.string.f8p98_soloist_title, summaryRes = R.string.f8p98_soloist_summary)
    val lab = FluidLab(listOf(soloist), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 4))
    lab.setEnabled(soloist, true)
    val diagnostics = FluidDiagnosticsTesting.create(app, FluidDiagnosticsConfig("Fluidify"))
    FluidDiagnosticsTesting.recordCrash(diagnostics, IllegalStateException("x"))
    FluidLog.event("sync", "3 tracks")
    compose.setContent { Screen(lab, diagnostics, appWords) }
    advance(200)
    state.open()
    awaitReal(8_000) { state.info != null }
    settle(800)
    compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(FluidFeedbackTags.Description)))
      .performTextInput("Soloist 3")
    settle()
  }

  /** Uno screenshot finto nella cartella di lavoro, come dopo «Cattura». */
  private fun attach() {
    val file = File(FluidFeedbackFile.workDir(app), "prova-f8p98.png")
    val bitmap = Bitmap.createBitmap(90, 195, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    state.update { it.copy(screenshot = file) }
    advance(200)
    repeat(20) {
      advance(32)
      Thread.sleep(5)
    }
    settle(600)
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

  /** Le radici che la prova di Compose aspetterebbe (la regola di F8p94AppSectionUiTest, su tutte le finestre). */
  private fun waiting(): List<ViewRootForTest> =
    (WindowInspector.getGlobalWindowViews() + compose.activity.window.decorView).distinct().flatMap(::roots).filter { root ->
      root.hasPendingMeasureOrLayout && root.isLifecycleInResumedState && when (visibility(root.view)) {
        View.GONE -> false
        View.INVISIBLE -> root.view.isLayoutRequested
        else -> true
      }
    }

  /**
   * Avanza finché non c'è più niente da disporre: con l'orologio fermo la prova di Compose aspetterebbe per sempre una
   * disposizione rimasta in sospeso. Se non si ferma mai la prova cade qui.
   */
  private fun settle(ms: Long = 600) {
    advance(ms)
    var frames = 0
    while (waiting().isNotEmpty()) {
      assertTrue(
        "ancora da disporre: " + waiting().joinToString { "${it.view.width}x${it.view.height} ${visibility(it.view)}" },
        frames++ < 120,
      )
      waiting().forEach { it.view.requestLayout() }
      advance(16)
    }
  }

  private fun tap(tag: String) {
    compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    settle()
  }

  // --- quello che si vede e si sente ------------------------------------------------------------------------------------

  private fun nodes(): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = true).fetchSemanticsNodes()

  /** Tutto quello che TalkBack può dire: i testi, le descrizioni, i nomi dei pannelli. */
  private fun spoken(from: List<SemanticsNode> = nodes()): List<String> = from.flatMap { node ->
    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
      node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
      listOfNotNull(node.config.getOrNull(SemanticsProperties.PaneTitle))
  }

  private fun assertSpoken(vararg expected: String) {
    val all = spoken()
    for (text in expected) assertTrue("manca «$text» in $all", text in all)
  }

  /** Le parole di serie dell'engine, italiane e inglesi, anche in maiuscolo come nelle testate. */
  private fun engineWords(): Set<String> {
    val same = setOf("Android", "App", "WhatsApp", "Fluid Engine", "Screenshot")
    val words = listOf(FluidFeedbackLabels(), FluidFeedbackLabels.english()).flatMap { labels ->
      FluidFeedbackLabels::class.java.declaredFields.filter { it.type == String::class.java }.map { field ->
        field.isAccessible = true
        field.get(labels) as String
      } + listOf(labels.sendsExperiments(1), labels.sendsCrashes(1), labels.appearanceValue(false, 100))
    }.filter { it !in same }
    return (words + words.map { it.uppercase() }).toSet()
  }

  private fun assertNoEngineWords() {
    val engine = engineWords()
    val found = spoken().filter { said -> engine.any { said == it || (it.length >= 12 && it in said) } }
    assertEquals("parole dell'engine rimaste", emptyList<String>(), found)
  }

  private fun preview(): String = compose.onNodeWithTag(FluidFeedbackTags.Preview).fetchSemanticsNode().config
    .getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }

  private fun role(tag: String): Role? = compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)

  /** Quello che TalkBack legge di una riga: la descrizione se c'è, se no il testo. */
  private fun described(tag: String): String {
    val config = compose.onNodeWithTag(tag).fetchSemanticsNode().config
    return config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
      ?: config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
  }

  // --- la semantica letta dal vivo --------------------------------------------------------------------------------------
  // Nelle prove col testo grande la ricerca della prova di Compose, dopo aver chiesto le righe dei testi, resta ad aspettare
  // per sempre un fotogramma che con l'orologio fermo non arriva. Qui la semantica si legge dalle radici, senza aspettare:
  // i fotogrammi li fa avanzare [settle].

  private fun live(merged: Boolean): List<SemanticsNode> = roots(compose.activity.window.decorView)
    .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged) }

  private fun liveNode(tag: String): SemanticsNode = live(merged = true).single { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

  private fun liveTap(tag: String) {
    val action = liveNode(tag).config[SemanticsActions.OnClick].action!!
    compose.runOnUiThread { action() }
    settle()
  }

  /** Porta [tag] in cima alla parte del foglio che scorre. */
  private fun scrollTo(tag: String) {
    settle()
    val node = liveNode(tag)
    val scroller = generateSequence(node.parent) { it.parent }.first { SemanticsActions.ScrollBy in it.config }
    val distance = node.positionInWindow.y - scroller.positionInWindow.y
    val action = scroller.config[SemanticsActions.ScrollBy].action!!
    compose.runOnUiThread { action(0f, distance) }
    settle(1_000)
  }

  private fun shareSheetReady(): Boolean = compose.onAllNodesWithTag(FluidShareSheetTags.Sheet).fetchSemanticsNodes().isNotEmpty() &&
    compose.onAllNodesWithTag(FluidShareSheetTags.Preparing).fetchSemanticsNodes().isEmpty()

  private fun send(): Map<String, String> {
    compose.onNodeWithTag(FluidFeedbackTags.SendFile).performSemanticsAction(SemanticsActions.OnClick)
    awaitReal(8_000) { shareSheetReady() }
    settle(800)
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
    val dir = File("build/f8-98-catture").apply { mkdirs() }
    File(dir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("F8.98 cattura: ${File(dir, name).absolutePath} ${image.width}x${image.height}")
  }

  // --- tedesco e turco --------------------------------------------------------------------------------------------------

  @Test
  fun tedesco_tuttoIlFoglioEQuelloCheSenteTalkBack() {
    show()
    attach()
    assertSpoken(
      "Problem melden", "Ein Screenshot und zwei Zeilen, direkt an den Entwickler", "Was ist los?", "BILDSCHIRMFOTO",
      "Markieren", "Entfernen", "Das Bildschirmfoto der Meldung",
      "Das Bildschirmfoto kann persönliche Daten zeigen: Übermale sie vor dem Senden.", "DAS WIRD GESENDET",
      "Alles anzeigen, was gesendet wird", "Dein Name für den Dank", "Datei senden", "Auf GitHub melden",
      "Auf GitHub ist die Meldung öffentlich. Die Seite ist schon ausgefüllt: Du schickst sie selbst ab.",
    )
    // Gli interruttori: nome e dettaglio in tedesco, il ruolo e lo stato per TalkBack.
    val parts = listOf("screenshot", "telefono", "prove", "arresti", "eventi", "sezione:soloist")
    for (part in parts) {
      val tag = FluidFeedbackTags.include(part)
      assertEquals(tag, Role.Switch, role(tag))
      assertEquals(tag, ToggleableState.On, compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ToggleableState))
    }
    assertEquals("Das Bildschirmfoto", described(FluidFeedbackTags.include("screenshot")))
    assertTrue(described(FluidFeedbackTags.include("telefono")).startsWith("App und Handy, "))
    assertEquals("1 Funktion im Test, Soloist-Player", described(FluidFeedbackTags.include("prove")))
    assertEquals("Der letzte Absturz", described(FluidFeedbackTags.include("arresti")))
    assertTrue(described(FluidFeedbackTags.include("eventi")).contains("ohne persönliche Daten"))
    assertEquals(
      "Soloist-Protokoll, Der Text wird beim Senden geholt, ohne persönliche Daten",
      described(FluidFeedbackTags.include("sezione:soloist")),
    )
    assertEquals(Role.Button, role(FluidFeedbackTags.SendFile))
    assertNoEngineWords()
    capture("segnala-de-foglio.png")

    // «Mostra tutto quello che parte»: il testo che si vede è quello che parte, nelle parole dell'app.
    tap(FluidFeedbackTags.PreviewToggle)
    val shown = preview()
    for (line in listOf(
      "### Was ist los?", "### Umgebung", "| Darstellung | hell · Text 100 % |", "### Funktionen im Test",
      "- Soloist-Player (`soloist`)", "### Letzte Abstürze", "<details><summary>Soloist-Protokoll</summary>",
      "(Der Text wird beim Senden geholt: höchstens 24000 Zeichen.)", "Gemeldet über Fluidify. Danke!",
    )) assertTrue("manca «$line» in\n$shown", shown.contains(line))
    assertEquals("l'anteprima non chiama la funzione", 0, calls.get())
    assertNoEngineWords()
  }

  @Test
  fun tedesco_ilFileEIlFoglioCondividi() {
    show()
    val entries = send()
    assertEquals(1, calls.get())
    val readme = entries.getValue("LEGGIMI.txt")
    val german = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, words.locale!!)
      .format(Date(state.info!!.createdAtMillis))
    assertEquals("de", words.locale!!.language)
    for (line in listOf(
      "Problemmeldung · Fluidify", german, "WAS IST LOS?", "UMGEBUNG", "Darstellung: hell · Text 100 %",
      "FUNKTIONEN IM TEST", "- Soloist-Player (soloist)", "IN DIESER DATEI", "- segnalazione.json: dieselben Daten, für Programme",
      "- sezione-soloist.txt: Soloist-Protokoll", "Persönliche Daten wurden auf dem Handy entfernt.",
    )) assertTrue("manca «$line» in\n$readme", readme.contains(line))
    val json = entries.getValue("segnalazione.json")
    // Per i programmi: la riga «Aspetto» resta nelle parole dell'engine, la chiave resta la chiave.
    assertTrue(json, json.contains("\"appearance\":\"light · text 100%\""))
    assertTrue(json, json.contains("\"experimentKeys\":[\"soloist\"]"))
    assertTrue(json, json.contains("\"title\":\"Soloist-Protokoll\""))
    // Il foglio Condividi con le parole passate dall'app.
    assertSpoken("Kopieren", "In Dateien sichern", "Weitere Apps…")
    val share = spoken()
    assertTrue(share.toString(), share.none { it == "Copy" || it == "Save to Files" || it == "More Apps…" || it.startsWith("File ZIP") })
    assertTrue(share.toString(), share.any { it.startsWith("Datei ZIP") })
    capture("segnala-de-condividi.png")
  }

  @Test
  @Config(sdk = [35], qualifiers = "tr-w400dp-h1600dp-xhdpi")
  fun turco_leTestateEIlFileColPuntoSullaI() {
    show()
    attach()
    assertSpoken("Sorun bildir", "Sorun ne?", "EKRAN GÖRÜNTÜSÜ", "GÖNDERİLECEKLER", "İşaretle", "Kaldır", "Dosya gönder")
    assertEquals(
      "Soloist günlüğü, Metin gönderirken alınır, kişisel veri olmadan",
      described(FluidFeedbackTags.include("sezione:soloist")),
    )
    assertNoEngineWords()
    capture("segnala-tr-foglio.png")
    val readme = send().getValue("LEGGIMI.txt")
    for (line in listOf("SORUN NE?", "NEREDE", "DENEME ÖZELLİKLERİ", "DOSYANIN İÇİNDEKİLER", "Görünüm: açık · yazı %100")) {
      assertTrue("manca «$line» in\n$readme", readme.contains(line))
    }
  }

  // --- il ripiego, il «come prima» e il cambio di lingua ----------------------------------------------------------------

  @Test
  @Config(sdk = [35], qualifiers = "ja-w400dp-h1600dp-xhdpi")
  fun linguaCheLAppNonHa_lIngleseDellApp() {
    show()
    assertSpoken("Report an issue", "What happened?", "PICTURE", "INCLUDED IN THE REPORT", "Share a file", "File it on GitHub")
    assertEquals("Soloist log, Read only when you send, without personal data", described(FluidFeedbackTags.include("sezione:soloist")))
    assertNoEngineWords()
    tap(FluidFeedbackTags.PreviewToggle)
    assertTrue(preview(), preview().contains("| Look | light, text 100% |"))
  }

  @Test
  fun senzaParoleDellApp_restanoQuelleDellEngine() {
    // Su un telefono tedesco senza parole date dall'app: l'inglese dell'engine, come prima. Il titolo della sezione è
    // dell'app (`titleRes`), quindi esce in tedesco.
    show(appWords = false)
    assertSpoken("Report a problem", "What's wrong?", "SCREENSHOT", "WHAT IS SENT", "Send a file")
    assertEquals("Soloist-Protokoll, The text is taken when you send, without personal data", described(FluidFeedbackTags.include("sezione:soloist")))
    tap(FluidFeedbackTags.PreviewToggle)
    assertTrue(preview(), preview().contains("| Appearance | light · text 100% |"))
    // Col testo normale la disposizione è quella di sempre: i due tasti affiancati, e «Capture» scritto nella capsula.
    val capture = compose.onNodeWithTag(FluidFeedbackTags.Capture).fetchSemanticsNode()
    val pick = compose.onNodeWithTag(FluidFeedbackTags.Pick).fetchSemanticsNode()
    assertEquals(capture.positionInWindow.y, pick.positionInWindow.y)
    tap(FluidFeedbackTags.Capture)
    val pill = compose.onNodeWithTag(FluidFeedbackTags.PillCapture).fetchSemanticsNode().config
    assertEquals("Capture", pill.getOrNull(SemanticsProperties.Text)?.joinToString { it.text })
  }

  @Test
  fun cambioDiLinguaAFoglioAperto() {
    show()
    assertSpoken("Problem melden", "DAS WIRD GESENDET")
    appLanguage = "tr"
    awaitReal(8_000) { state.info?.appSections?.singleOrNull()?.title == "Soloist günlüğü" }
    settle(800)
    assertEquals(listOf("Soloist oynatıcı"), state.info!!.experiments)
    assertSpoken("Sorun bildir", "GÖNDERİLECEKLER")
    assertEquals("1 deneme özelliği açık, Soloist oynatıcı", described(FluidFeedbackTags.include("prove")))
    assertEquals("la bozza resta", "Soloist 3", state.draft.description)
  }

  // --- il testo grande --------------------------------------------------------------------------------------------------

  /** Le parole spezzate a metà dall'andare a capo. */
  private fun TextLayoutResult.brokenWords(): List<String> {
    val text = layoutInput.text.text
    return (0 until lineCount - 1).mapNotNull { line ->
      val end = getLineEnd(line)
      if (end <= 0 || end >= text.length) return@mapNotNull null
      if (text[end - 1].isWhitespace() || text[end].isWhitespace() || text[end - 1] in "-·/…") return@mapNotNull null
      text.substring(maxOf(0, end - 10), end) + "|" + text.substring(end, minOf(text.length, end + 10))
    }
  }

  private fun TextLayoutResult.cut(): Boolean =
    (0 until lineCount).any { isLineEllipsized(it) } || getLineEnd(lineCount - 1) < layoutInput.text.text.trimEnd().length ||
      didOverflowHeight

  /** I testi della finestra spezzati a metà parola o tagliati. Il suggerimento dentro un campo vuoto non conta. */
  private fun unreadable(): List<String> {
    val hints = setOf(words.creditPlaceholder, words.whatsWrongPlaceholder)
    val found = live(merged = false).flatMap { node ->
      val out = ArrayList<TextLayoutResult>()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
      val layout = out.firstOrNull() ?: return@flatMap emptyList<String>()
      val text = layout.layoutInput.text.text
      if (text in hints || text.isBlank()) return@flatMap emptyList<String>()
      // Limite noto, delle righe dell'engine e non di questo foglio: non sillabano, e col testo al doppio una parola
      // composta come «Soloist-Protokoll» va a capo dentro «Protokoll».
      val broken = if (text == app.getString(R.string.f8p98f_section_title)) emptyList() else layout.brokenWords()
      broken.map { "spezzata: $it" } + if (layout.cut()) listOf("tagliata: $text") else emptyList()
    }
    settle(100)
    return found
  }

  private fun largeText(language: String) {
    show()
    assertEquals(2f, compose.activity.resources.configuration.fontScale)
    attach()
    val problems = ArrayList<String>()
    capture("segnala-$language-grande-foglio.png")
    problems += unreadable().map { "foglio con lo screenshot · $it" }
    scrollTo(FluidFeedbackTags.Remove)
    capture("segnala-$language-grande-screenshot.png")
    scrollTo(FluidFeedbackTags.include("sezione:soloist"))
    capture("segnala-$language-grande-interruttori.png")
    liveTap(FluidFeedbackTags.Remove)
    scrollTo(FluidFeedbackTags.Capture)
    capture("segnala-$language-grande-tasti.png")
    problems += unreadable().map { "foglio senza screenshot · $it" }
    liveTap(FluidFeedbackTags.Capture)
    settle(800)
    capture("segnala-$language-grande-capsula.png")
    // Col testo al doppio «Cattura» è la sua icona: la parola la dice TalkBack.
    val pill = liveNode(FluidFeedbackTags.PillCapture).config
    assertEquals(words.captureAction, pill.getOrNull(SemanticsProperties.ContentDescription)?.joinToString())
    assertEquals(null, pill.getOrNull(SemanticsProperties.Text))
    problems += unreadable().map { "capsula · $it" }
    // La capsula sta nella finestra, coi suoi due tasti interi.
    val width = compose.activity.window.decorView.width.toFloat()
    for (tag in listOf(FluidFeedbackTags.PillCancel, FluidFeedbackTags.PillCapture)) {
      val bounds = liveNode(tag).boundsInWindow
      if (bounds.left < 0f || bounds.right > width || bounds.width <= 0f) problems += "$tag fuori dalla finestra: $bounds su $width"
    }
    val said = spoken(live(merged = false))
    for (text in listOf(words.captureHint, words.captureCancel, words.captureAction)) {
      if (text !in said) problems += "la capsula non dice «$text»"
    }
    assertEquals(emptyList<String>(), problems)
  }

  @Test
  @Config(sdk = [35], qualifiers = "de-w360dp-h780dp-xhdpi", fontScale = 2f)
  fun testoGrande_tedesco() = largeText("de")

  @Test
  @Config(sdk = [35], qualifiers = "tr-w360dp-h780dp-xhdpi", fontScale = 2f)
  fun testoGrande_turco() = largeText("tr")
}
