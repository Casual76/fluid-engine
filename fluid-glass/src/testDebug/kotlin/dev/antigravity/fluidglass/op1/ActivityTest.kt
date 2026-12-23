@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.MainActivity
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'app vera, dall'Activity e col suo orologio: niente banco di Compose, che fermerebbe i fotogrammi mentre l'Activity trattiene il primo disegno.
 * Lanciarla e' gia' una prova: `launch` torna solo quando nessuno chiede piu' fotogrammi, quindi il primo disegno e' stato lasciato andare e da
 * ferma l'app non fa niente.
 *
 * **Un solo lancio per processo**: l'orologio vero di Compose e' uno per processo, e Robolectric fra una prova e l'altra lo lascia morto. Una seconda
 * prova che lancia un'Activity senza banco di Compose va in una classe sua (ogni classe ha il suo processo, `forkEvery` in build.gradle).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class ActivityTest {
  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun View.roots(): List<RootForTest> = listOfNotNull(this as? RootForTest) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).roots() } else emptyList()
  private fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
  private fun Activity.named(name: String) = window.decorView.roots().flatMap { it.semanticsOwner.unmergedRootSemanticsNode.all() }
    .firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true }

  private fun ActivityScenario<MainActivity>.wait(what: String, done: (MainActivity) -> Boolean) {
    val stop = System.nanoTime() + 60_000_000_000L; var ok = false
    while (!ok) {
      check(System.nanoTime() < stop) { "mai: $what" }
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); Thread.sleep(2); onActivity { ok = done(it) }
    }
  }

  @Test fun `si apre sul primo passo, e ricreata riprende da dove era`() {
    ActivityScenario.launch(MainActivity::class.java).use { app ->
      app.wait("il primo passo") { it.named("Tocca la goccia") != null }
      app.onActivity { it.named("Tocca la goccia")!!.config[SemanticsActions.OnClick].action!!() }
      app.wait("il passo 2, salvato") { it.named("Passo 2 di 8") != null && JourneyPrefs(it).resume == Step.Sun }
      app.recreate()
      app.wait("di nuovo il passo 2") { it.named("Passo 2 di 8") != null }
      app.onActivity { assertEquals(null, it.named("Tocca la goccia")) }
    }
  }

  @Test fun `chiede solo quello che serve ad aggiornarsi`() {
    val app = RuntimeEnvironment.getApplication()
    assertEquals("dev.antigravity.fluidglass.preview", app.packageName)
    val asked = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
    assertFalse("$asked", asked.any { p -> listOf("CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS", "LOCATION").any { it in p } })
    println("permessi: ${asked.sorted()}")
  }
}
