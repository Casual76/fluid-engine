package dev.antigravity.fluidengine.sample.r5

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyDigestInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyFix
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyLiveState
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R5 · C5 · Gli orari del riepilogo (review R5, W4 Opus 3): un orario non può prendere l'ora di un altro (si
 * fondevano, e il secondo non tornava più) né scavalcarlo (la scelta saltava nell'altra riga). Il centro finto mette in
 * ordine e toglie i doppioni come quello vero (`FluidNotifyCenterImpl.setDigest`).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R5C5DigestTimesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    compose.mainClock.autoAdvance = false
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

  private fun themed(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
  }

  private class Center(times: List<Int>) : FluidNotifyCenter {
    override val settings = MutableStateFlow(
      FluidNotifySettings(
        notificationsAllowed = true,
        channels = listOf(FluidNotifyChannelInfo("circolari", "Circolari", "Le comunicazioni della scuola", inDigest = true)),
        digest = FluidNotifyDigestInfo(enabled = true, times = times),
        live = FluidNotifyLiveState.Allowed,
      ),
    )
    override val reminders = MutableStateFlow(emptyList<FluidReminderInfo>())
    override val deliveries = MutableStateFlow(emptyList<FluidReminderDelivery>())
    override val health = MutableStateFlow(FluidNotifyHealth())

    val times: List<Int> get() = settings.value.digest.times

    override fun refresh() = Unit
    override fun setChannelInDigest(channelId: String, inDigest: Boolean) = Unit
    override fun setDigest(enabled: Boolean, times: List<Int>) {
      // Come `FluidNotifyCenterImpl`: in ordine e senza doppioni.
      val clean = times.map { it.coerceIn(0, 24 * 60 - 1) }.distinct().sorted()
      settings.value = settings.value.copy(digest = settings.value.digest.copy(enabled = enabled, times = clean))
    }
    override fun cancelReminder(id: String) = Unit
    override fun open(fix: FluidNotifyFix): Boolean = true
  }

  private fun stateIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

  /** Apre la riga che mostra [current] e, se il pop-up offre [choice], la sceglie; dice se l'offriva. */
  private fun pick(current: String, choice: String): Boolean {
    compose.onNode(stateIs(current)).performClick()
    advance(800)
    val offered = compose.onAllNodesWithText(choice).fetchSemanticsNodes().isNotEmpty()
    if (offered) {
      compose.onAllNodesWithText(choice)[0].performClick()
      advance(800)
    }
    return offered
  }

  @Test
  fun r5c5_ilPrimoOrario_nonPrendeLOraDelSecondo() {
    val center = Center(listOf(8 * 60, 9 * 60))
    themed { FluidNotificationSettingsPage(center = center, onBack = {}) }
    advance(400)
    val offered = pick("8:00", "9:00")
    assertEquals("restano due orari (prima si fondevano in uno)", listOf(8 * 60, 9 * 60), center.times)
    assertTrue("il primo orario non offre l'ora del secondo", !offered)
  }

  @Test
  fun r5c5_ilPrimoOrario_nonScavalcaIlSecondo() {
    val center = Center(listOf(8 * 60, 9 * 60))
    themed { FluidNotificationSettingsPage(center = center, onBack = {}) }
    advance(400)
    val offered = pick("8:00", "10:00")
    assertEquals("il primo resta il primo (prima la scelta saltava nella seconda riga)", listOf(8 * 60, 9 * 60), center.times)
    assertTrue(!offered)
  }

  @Test
  fun r5c5_ilSecondoOrario_nonScendeSottoIlPrimo() {
    val center = Center(listOf(8 * 60, 9 * 60))
    themed { FluidNotificationSettingsPage(center = center, onBack = {}) }
    advance(400)
    val offered = pick("9:00", "7:00")
    assertEquals(listOf(8 * 60, 9 * 60), center.times)
    assertTrue(!offered)
  }

  @Test
  fun r5c5_leOreFraIDueOrari_siScelgonoAncora() {
    val center = Center(listOf(8 * 60, 18 * 60))
    themed { FluidNotificationSettingsPage(center = center, onBack = {}) }
    advance(400)
    assertTrue(pick("8:00", "6:00"))
    assertEquals(listOf(6 * 60, 18 * 60), center.times)
    assertTrue(pick("18:00", "10:00"))
    assertEquals(listOf(6 * 60, 10 * 60), center.times)
  }
}
