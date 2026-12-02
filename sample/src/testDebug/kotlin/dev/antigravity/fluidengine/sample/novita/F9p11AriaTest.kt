package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * F9.11 · «PampAI è l'app, Aria è l'assistente» (Alessio, 27/11/2026) nelle scene della galleria che lo mostrano: il
 * campo «Chiedi ad Aria…», il foglio «Cosa vede Aria», il tasto spento «Chiedi ad Aria» con «PampAI non c'è», il foglio
 * del sì («vuole usare Aria»), «Può chiedere ad Aria» nelle impostazioni del PampAI finto, «Aria si è fermata», «La
 * risposta di Aria» e le sezioni dell'indice. Dove si parla dell'app resta PampAI («Installa PampAI», «App che usano
 * PampAI», «PampAI finto»).
 *
 * Le catture, in chiaro e in scuro, finiscono in `sample/build/f9p11-pixels/` (vetro di ripiego, come in
 * [F9p1AssistUiTest]: col materiale `Liquid` Robolectric non compila le lastre).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F9p11AriaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val pkg: String get() = compose.activity.packageName

  @Before fun glass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    F9p1FakePampai.host(compose.activity).cancelAll()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(700) {
      if (condition()) return
      advance(32)
      Thread.sleep(4)
    }
    throw AssertionError("non è successo: $what")
  }

  private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  /** Una scena: il tema e il contenuto. `setContent` si chiama una volta sola per prova; la chiave butta lo stato. */
  private class Scene(val dark: Boolean, val content: @Composable () -> Unit)

  private var scene by mutableStateOf<Scene?>(null)
  private var started = false

  private fun show(dark: Boolean, content: @Composable () -> Unit) {
    scene = Scene(dark, content)
    if (!started) {
      started = true
      compose.mainClock.autoAdvance = false
      compose.setContent {
        val s = scene ?: return@setContent
        key(s) {
          FluidTheme(settings = EngineSettings(themeMode = if (s.dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
            CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
              val host = rememberFluidGlassModalHostState()
              CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
                Box(Modifier.fillMaxSize()) {
                  s.content()
                  FluidGlassModalHost(state = host, backdrop = null)
                }
              }
            }
          }
        }
      }
    }
    advance(600)
  }

  private fun open(dark: Boolean, id: String) = show(dark) { NewElementsPageAt(onBack = {}, initial = id) }

  private fun allowed() {
    F9p1FakePampai.host(compose.activity).setAppConsent(pkg, AiAssistConsentState.Allowed)
    F9p1FakePampai.host(compose.activity).setPageConsent(pkg, AiAssistConsentState.Allowed)
  }

  /** Il foglio del sì del PampAI finto per la galleria, la prima volta e con la pagina. */
  private fun consentStep(): AiAssistConsent.Step.Ask {
    val host = F9p1FakePampai.host(compose.activity)
    host.forget(pkg)
    return AiAssistConsent(host).begin(pkg, withPage = true) as AiAssistConsent.Step.Ask
  }

  private fun capture(name: String) {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    val dir = File("build/f9p11-pixels").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Tutto ciò che si legge (testi, descrizioni, stati, campi), nell'albero non unito. */
  private fun texts(): List<String> = compose.onAllNodes(SemanticsMatcher("tutti i nodi") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
    n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
      n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
      listOfNotNull(n.config.getOrNull(SemanticsProperties.StateDescription), n.config.getOrNull(SemanticsProperties.PaneTitle)) +
      listOfNotNull(n.config.getOrNull(SemanticsProperties.EditableText)?.text)
  }

  /** Senza badare alle maiuscole: i titoli di sezione ([dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader]) si disegnano in maiuscolo. */
  private fun assertShows(what: String) {
    val all = texts()
    assertTrue("«$what» non c'è fra: $all", all.any { it.contains(what, ignoreCase = true) })
  }

  /**
   * Nessun testo fa di PampAI chi riceve la domanda o la pagina, né (F9.11b) chi dà o chiede il permesso: è l'app, da
   * installare, aggiornare o aprire.
   */
  private fun assertNoAskToPampai(where: String) {
    val bad = texts().filter {
      Regex("\\b(a|ad) PampAI\\b").containsMatchIn(it) || it.contains("Cosa vede PampAI") || it.contains("PampAI si è fermata") ||
        it.contains("non ha autorizzato") || it.contains("sì in PampAI") || it.contains("PampAI chiede") || it.contains("PampAI finto chiede") ||
        it.contains("stanno in PampAI")
    }
    assertTrue("$where: $bad", bad.isEmpty())
  }

  @Test fun `i testi della galleria chiamano Aria l'assistente e PampAI l'app`() {
    allowed()
    open(dark = false, id = "pampai-chiedi")
    waitFor("il PampAI finto trovato") { has(F9p1Tags.OpenPampai) }
    advance(800)
    assertShows("Chiedi ad Aria…")
    assertShows("Passa ad Aria con la domanda")
    assertShows("Apri PampAI finto")
    assertShows("La prima volta Aria chiede se la galleria può usarla")
    assertNoAskToPampai("la pagina dei voti")
    compose.onNodeWithTag(F9p1Tags.PagePill).performSemanticsAction(SemanticsActions.OnClick)
    waitFor("il foglio di cosa passa") { has(F9p1Tags.PageSheet) }
    advance(600)
    assertShows("Cosa vede Aria")
    assertNoAskToPampai("il foglio della pagina")

    open(dark = false, id = "pampai-assente")
    waitFor("il tasto spento") { has(F9p1Tags.DisabledEntry) }
    assertShows("Chiedi ad Aria: PampAI non c'è")
    assertShows("Installa PampAI")
    assertShows("Se PampAI c'è ma Aria non è autorizzata per l'app")
    assertNoAskToPampai("senza PampAI")

    open(dark = false, id = "pampai-errori")
    assertShows("Aria si è fermata")
    assertNoAskToPampai("gli errori")

    val ask = consentStep()
    show(dark = false) { F9p1ConsentPage(ask, onAnswer = {}, onBack = {}) }
    assertShows("Fluid Glass vuole usare Aria e mandarle la pagina")
    assertShows("App che usano PampAI")
    assertNoAskToPampai("il foglio del sì")

    show(dark = false) { F9p1FakeSettingsPage(F9p1FakePampai.host(compose.activity), onBack = {}) }
    assertShows("Può chiedere ad Aria")
    assertShows("App che usano PampAI")
    assertShows("Non ancora chiesto: alla prima domanda Aria chiede")
    assertShows("Alla prossima domanda Aria chiede di nuovo")
    assertShows("Le scelte le tiene Aria, non l'app")
    assertNoAskToPampai("le impostazioni del PampAI finto")

    open(dark = false, id = "testo-arriva")
    assertShows("La risposta di Aria")

    open(dark = false, id = "")
    compose.onNode(hasScrollToKeyAction()).performScrollToKey("sezione-F9.1")
    advance(400)
    assertShows("F9.1 · Aria nelle app")
    compose.onNode(hasScrollToKeyAction()).performScrollToKey("sezione-F9.3")
    advance(400)
    assertShows("F9.3 · La memoria di Aria")
  }

  @Test fun `catture - le scene che cambiano, in chiaro e in scuro`() {
    for (dark in listOf(false, true)) {
      val side = if (dark) "scuro" else "chiaro"
      allowed()
      open(dark, "pampai-chiedi")
      waitFor("il PampAI finto trovato") { has(F9p1Tags.OpenPampai) }
      advance(800)
      capture("chiedi-$side")
      compose.onNodeWithTag(F9p1Tags.PagePill).performSemanticsAction(SemanticsActions.OnClick)
      waitFor("il foglio di cosa passa") { has(F9p1Tags.PageSheet) }
      advance(800)
      capture("cosa-vede-$side")

      open(dark, "pampai-assente")
      waitFor("il tasto spento") { has(F9p1Tags.DisabledEntry) }
      advance(400)
      capture("assente-$side")

      open(dark, "pampai-errori")
      capture("errori-$side")

      val ask = consentStep()
      show(dark) { F9p1ConsentPage(ask, onAnswer = {}, onBack = {}) }
      capture("foglio-del-si-$side")

      show(dark) { F9p1FakeSettingsPage(F9p1FakePampai.host(compose.activity), onBack = {}) }
      capture("app-che-usano-pampai-$side")

      open(dark, "testo-arriva")
      advance(1_200)
      capture("testo-arriva-$side")

      open(dark, "")
      compose.onNode(hasScrollToKeyAction()).performScrollToKey("sezione-F9.1")
      advance(400)
      capture("indice-f9-1-$side")
      compose.onNode(hasScrollToKeyAction()).performScrollToKey("sezione-F9.3")
      advance(400)
      capture("indice-f9-3-$side")
    }
  }

  /** Tocca una riga di «Gli errori» (il tag sta sul contenitore, il tocco su un nodo dentro). */
  private fun tapErrorRow(id: String) {
    val tag = F9p1Tags.errorRow(id)
    compose.onAllNodes(hasClickAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
      .onFirst().performSemanticsAction(SemanticsActions.OnClick)
    advance(64)
  }

  /**
   * F9.11b · Le risposte di Alessio del 28/11: anche il permesso è di Aria. Il tasto spento di un'app che l'utente ha
   * rifiutato dice «Aria non è autorizzata per quest'app» (senza azioni), e nella scena «Gli errori» le due righe del
   * permesso dicono «Aria non è autorizzata per quest'app» e «Per mandare la pagina ad Aria serve il tuo sì». Con le
   * catture, in chiaro e in scuro.
   */
  @Test fun `F9_11b - le frasi del permesso dicono Aria, con le catture`() {
    val host = F9p1FakePampai.host(compose.activity)
    for (dark in listOf(false, true)) {
      val side = if (dark) "scuro" else "chiaro"
      host.setAppConsent(pkg, AiAssistConsentState.Denied)
      open(dark, "pampai-chiedi")
      waitFor("il tasto spento dell'app rifiutata") { has(F9p1Tags.DisabledEntry) }
      advance(400)
      assertShows("Chiedi ad Aria: Aria non è autorizzata per quest'app")
      assertTrue("nessuna azione per un'app non autorizzata", !has(F9p1Tags.EntryAction))
      assertNoAskToPampai("il tasto spento")
      capture("non-autorizzata-$side")

      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      host.setPageConsent(pkg, AiAssistConsentState.Denied)
      open(dark, "pampai-errori")
      tapErrorRow("ambito")
      waitFor("la riga «Non autorizzata»") { texts().any { it.endsWith("· not_authorized") } }
      tapErrorRow("consenso")
      waitFor("la riga «Serve il sì»") { texts().any { it.endsWith("· consent_required") } }
      advance(400)
      assertShows("Aria non è autorizzata per quest'app · not_authorized")
      assertShows("Per mandare la pagina ad Aria serve il tuo sì · consent_required")
      assertNoAskToPampai("le righe del permesso")
      capture("errori-permesso-$side")
    }
    allowed()
  }
}
