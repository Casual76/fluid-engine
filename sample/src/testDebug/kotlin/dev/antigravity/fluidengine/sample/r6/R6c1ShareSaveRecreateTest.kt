package dev.antigravity.fluidengine.sample.r6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareOutcome
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetTags
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * R6-C1 (`review/R6/w1/sol.md` 3) · «Salva in File» del foglio di condivisione sopravvive a una ricreazione dell'attività
 * durante «Salvo…» (una rotazione in un'app senza `configChanges`, il tema, la lingua), come gli arrivi di R5-C2. Prima la
 * scrittura stava nello scope della composizione e «Salvo…» in un `remember`: la ricreazione cancellava lo scope, la copia
 * già partita finiva di scrivere, ma il foglio rifatto non riceveva né la spunta né l'errore, non diceva più «Salvo…» e
 * lasciava salvare una seconda volta. Ora: una scrittura sola, «Salvo…» anche nel foglio rifatto, un esito solo, e il
 * foglio si chiude da sé.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R6c1ShareSaveRecreateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun `una ricreazione durante Salvo non perde l'esito e non lascia salvare due volte`() {
    val target = Uri.parse("content://r6.salva.prova/Nota.txt")
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val writes = AtomicInteger(0)
    val sink = ByteArrayOutputStream()
    val slow = object : OutputStream() {
      override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
      override fun write(b: ByteArray, off: Int, len: Int) {
        writes.incrementAndGet()
        started.countDown()
        release.await(20, TimeUnit.SECONDS)
        synchronized(sink) { sink.write(b, off, len) }
      }
    }
    shadowOf(compose.activity.contentResolver).registerOutputStream(target, slow)
    var dismissed = 0
    val outcomes = mutableListOf<FluidShareOutcome>()
    var item by mutableStateOf<FluidShareItem?>(FluidShareItem.text("Una nota da salvare", title = "Nota"))
    val content: @Composable () -> Unit = {
      Hosted { FluidShareSheet(item, onDismissRequest = { dismissed++; item = null }, onShared = { outcomes += it }) }
    }
    compose.setContent(content)
    try {
      tap(FluidShareSheetTags.Save)
      val request = shadowOf(compose.activity).nextStartedActivityForResult
      assertNotNull("il selettore dei documenti", request)
      assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
      compose.runOnUiThread { shadowOf(compose.activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(target)) }
      compose.waitUntil(5_000) { started.count == 0L }
      compose.waitUntil(3_000) { hasText("Salvo…") }

      // Android rifà l'attività mentre il file si scrive.
      compose.activityRule.scenario.recreate()
      compose.setContent(content)
      settle()

      val saving = runCatching { compose.waitUntil(5_000) { hasText("Salvo…") } }.isSuccess
      assertTrue("dopo la ricreazione il foglio non dice più «Salvo…»", saving)
      // Il foglio rifatto non lascia partire un secondo salvataggio mentre il primo scrive.
      tap(FluidShareSheetTags.Save)
      assertNull("un secondo selettore dei documenti durante «Salvo…»", shadowOf(compose.activity).nextStartedActivityForResult)
      assertEquals("il foglio resta aperto mentre salva", 0, dismissed)
    } finally {
      release.countDown()
    }
    // La scrittura finisce nella sessione dell'attività (`Dispatchers.Main` del ViewModel), fuori dall'orologio di
    // Compose: il looper principale e le notifiche dello snapshot si fanno girare a mano, come in `R5c2RecreateTest`.
    compose.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      outcomes.any { it is FluidShareOutcome.Saved }
    }
    compose.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      dismissed == 1
    }
    assertEquals("un esito solo: $outcomes", 1, outcomes.size)
    assertEquals(listOf(target), (outcomes.single() as FluidShareOutcome.Saved).uris)
    assertEquals("una scrittura sola", "Una nota da salvare", synchronized(sink) { sink.toString(Charsets.UTF_8.name()) })
    assertEquals(1, writes.get())
  }

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

  private fun tap(tag: String) {
    compose.waitUntil(5_000) { exists(tag) }
    compose.onNodeWithTag(tag).performTouchInput { click() }
    compose.waitForIdle()
  }

  private fun hasText(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}
