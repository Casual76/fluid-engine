package dev.antigravity.fluidengine.sample.r4

import android.Manifest
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.foundation.FluidPermissionStatus
import dev.antigravity.fluidengine.foundation.FluidRecurrenceDay
import dev.antigravity.fluidengine.foundation.FluidRecurrenceEnd
import dev.antigravity.fluidengine.foundation.FluidRecurrenceFrequency
import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyChannelInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyDigestInfo
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyFix
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyHealth
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyLiveState
import dev.antigravity.fluidengine.foundation.notify.FluidNotifySettings
import dev.antigravity.fluidengine.foundation.notify.FluidReminderDelivery
import dev.antigravity.fluidengine.foundation.notify.FluidReminderInfo
import dev.antigravity.fluidengine.sharein.FluidShareInDestination
import dev.antigravity.fluidengine.sharein.FluidShareInPolicy
import dev.antigravity.fluidengine.sharein.FluidShareInSheet
import dev.antigravity.fluidengine.sharein.FluidShareInTags
import dev.antigravity.fluidengine.sharein.rememberFluidShareInState
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageTags
import dev.antigravity.fluidengine.ui.fluid.FluidPermission
import dev.antigravity.fluidengine.ui.fluid.FluidPermissionState
import dev.antigravity.fluidengine.ui.fluid.FluidRecurrenceSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPermissionSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPermission
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * Una ricreazione come quella di una rotazione, a orologio fermo: lo stato salvabile si salva, il contenuto esce davvero
 * dalla composizione (qualche fotogramma vero) e rientra con lo stato salvato. È la `Recreation` di `R2F5aFieldsUiTest`.
 */
private class P3Recreation {
  var registry by mutableStateOf(newRegistry(null))
  var shown by mutableStateOf(true)

  private fun newRegistry(saved: Map<String, List<Any?>>?) =
    SaveableStateRegistry(saved) { it is java.io.Serializable || it is android.os.Parcelable }

  @Composable
  fun Host(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { if (shown) content() }
  }

  fun recreate(frames: (Long) -> Unit) {
    val saved = registry.performSave()
    shown = false
    frames(64)
    registry = newRegistry(saved)
    shown = true
    frames(64)
  }
}

/**
 * R4 · Muse, pacchetto P3 (`smistamento-muse-a.md`, W3 2, 4, 5, 45): lo stato che si perde e il tasto Indietro. Ogni
 * prova è caduta sul codice di `76b156a`: Indietro durante il salvataggio di share-in, «Ripeti» su una regola importata
 * dove si cambia solo la fine, «Apri Impostazioni» con una risposta muta per visita, il messaggio delle impostazioni non
 * aperte dopo una rotazione.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R4MuseP3UiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    Locale.setDefault(Locale.ITALY)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  /** I fotogrammi a mano, per le prove a orologio fermo. */
  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  @Composable
  private fun Harness(memory: FluidFirstUseMemory? = null, content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
        LocalFluidGlassModalHostState provides host,
        LocalFluidFirstUseMemory provides (memory ?: LocalFluidFirstUseMemory.current),
        LocalActivityResultRegistryOwner provides owner,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  // --- W3 2 · share-in: Indietro durante il salvataggio --------------------------------------------------------------

  private val destinations = listOf(FluidShareInDestination("note", "Note"), FluidShareInDestination("scuola", "Scuola"))

  @Test fun `share-in - Indietro durante il salvataggio non chiude e il salvataggio arriva in fondo`() {
    val gate = CompletableDeferred<Unit>()
    var closed = 0
    var saved = 0
    var cancelled = false
    var reachedTheActivity = 0
    compose.runOnUiThread {
      // Quello che fa Android con un Indietro che nessuno prende: chiude l'attività di ricezione, e con lei lo scope del
      // foglio e il salvataggio a metà. Qui lo si conta invece di chiudere.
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
        FluidShareInSheet(
          state,
          destinations,
          onSave = { _, _ ->
            try {
              gate.await()
              saved++
            } catch (c: CancellationException) {
              cancelled = true
              throw c
            }
          },
          onClose = { closed++ },
          title = "Fluid Glass",
        )
      }
    }
    compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess }
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    compose.waitForIdle()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertEquals("Indietro a metà salvataggio arriva all'attività, che si chiuderebbe", 0, reachedTheActivity)
    assertEquals(0, closed)
    gate.complete(Unit)
    // R5 (C2): il salvataggio finisce nella sessione dell'arrivo (`Dispatchers.Main` del ViewModel), fuori dall'orologio
    // di Compose: sotto Robolectric il looper principale e le notifiche dello snapshot si fanno girare a mano, come in
    // `R4AttachmentStripTest`.
    compose.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      closed == 1
    }
    assertEquals(1, saved)
    assertFalse("il salvataggio non si cancella", cancelled)
    // Finito il salvataggio, Indietro torna all'attività come sempre.
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertEquals(1, reachedTheActivity)
  }

  // --- W3 4 · «Ripeti» su una regola importata -----------------------------------------------------------------------

  @Test fun `Ripeti - cambiare solo la fine tiene il resto di una regola importata`() {
    compose.mainClock.autoAdvance = false
    // «L'ultimo giorno lavorativo del mese», come arriva da Outlook: il pannello non la sa mostrare.
    val lastWorkday = FluidRecurrenceRule(
      FluidRecurrenceFrequency.Monthly,
      daysOfWeek = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        .map { FluidRecurrenceDay(it) },
      setPositions = listOf(-1),
    )
    var confirmed: FluidRecurrenceRule? = null
    var open by mutableStateOf(true)
    compose.setContent {
      Harness {
        FluidRecurrenceSheet(
          visible = open,
          onDismissRequest = { open = false },
          onConfirm = { confirmed = it; open = false },
          start = LocalDate.of(2026, 11, 24),
          initialRule = lastWorkday,
          locale = Locale.ITALY,
        )
      }
    }
    advance(900)
    val after = hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
      (hasText("Dopo") or hasAnyDescendant(hasText("Dopo")))
    compose.onNode(after).performSemanticsAction(SemanticsActions.OnClick)
    advance(400)
    compose.onNode(hasText("Fine") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    advance(600)
    assertEquals(lastWorkday.copy(end = FluidRecurrenceEnd.AfterCount(10)), confirmed)
  }

  // --- W3 5 · i permessi: una risposta muta per visita ---------------------------------------------------------------

  /** Il dialogo di Android finto, come in `F8p11R2FirstUseTest`: ricorda cosa gli si chiede e risponde a comando. */
  private inner class P3Registry : ActivityResultRegistry() {
    val asked = mutableListOf<List<String>>()
    private var code = -1

    override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
      @Suppress("UNCHECKED_CAST")
      asked += (input as Array<String>).toList()
      code = requestCode
    }

    fun answer(permissions: List<String>, granted: Set<String>, rationale: Boolean) {
      val app = shadowOf(compose.activity.application)
      val pm = shadowOf(compose.activity.packageManager)
      permissions.forEach { permission ->
        if (permission in granted) app.grantPermissions(permission) else app.denyPermissions(permission)
        pm.setShouldShowRequestPermissionRationale(permission, rationale && permission !in granted)
      }
      compose.runOnIdle { dispatchResult(code, permissions.associateWith { it in granted }) }
      settle()
    }
  }

  private val registry = P3Registry()
  private val owner = object : ActivityResultRegistryOwner {
    override val activityResultRegistry: ActivityResultRegistry get() = registry
  }
  private val location = listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
  private val reason = "Fluid Transit usa la posizione approssimativa per mostrarti le fermate qui vicino."

  /** La chiave del conto nella memoria della prima volta: un nome stabile, come le altre. */
  private val unansweredKey = "permission.location-coarse.unanswered"

  /**
   * Il permesso già negato per sempre prima dell'app: Android risponde senza mostrare niente. Una risposta muta, poi la
   * persona esce dalla pagina e ci torna un altro giorno (un albero nuovo, la stessa memoria, nessuno stato salvato):
   * alla seconda risposta muta compare «Apri Impostazioni», come a due tocchi di fila.
   */
  @Test fun `permessi - una risposta muta per visita porta lo stesso ad Apri Impostazioni`() {
    val memory = FluidFirstUseMemory.inMemory()
    var visit by mutableIntStateOf(0)
    lateinit var state: FluidPermissionState
    compose.setContent {
      Harness(memory) {
        key(visit) {
          state = rememberFluidPermission(FluidPermission.ApproximateLocation, reason = reason, explain = false)
          FluidButton("Fermate qui vicino", onClick = { state.request() }, modifier = Modifier.fluidPermissionSource(state))
        }
      }
    }
    settle()
    compose.onNodeWithText("Fermate qui vicino").performClick()
    settle()
    registry.answer(location, granted = emptySet(), rationale = false)
    assertEquals(FluidPermissionStatus.NeverAsked, state.status)

    compose.runOnIdle { visit++ }
    settle()
    compose.onNodeWithText("Fermate qui vicino").performClick()
    settle()
    assertEquals(2, registry.asked.size)
    registry.answer(location, granted = emptySet(), rationale = false)
    assertEquals(FluidPermissionStatus.DeniedForever, state.status)
    compose.onNodeWithText("Accesso alla posizione non consentito").assertExists()
  }

  /** Una risposta vera (qui un no con la spiegazione di Android) azzera il conto delle risposte mute. */
  @Test fun `permessi - una risposta vera azzera il conto delle risposte mute`() {
    val memory = FluidFirstUseMemory.inMemory()
    lateinit var state: FluidPermissionState
    compose.setContent {
      Harness(memory) {
        state = rememberFluidPermission(FluidPermission.ApproximateLocation, reason = reason, explain = false)
        FluidButton("Fermate qui vicino", onClick = { state.request() }, modifier = Modifier.fluidPermissionSource(state))
      }
    }
    settle()
    compose.onNodeWithText("Fermate qui vicino").performClick()
    settle()
    registry.answer(location, granted = emptySet(), rationale = false)
    assertEquals("la risposta muta è nella memoria della prima volta", "1", runBlocking { memory.read(unansweredKey) })
    compose.onNodeWithText("Fermate qui vicino").performClick()
    settle()
    registry.answer(location, granted = emptySet(), rationale = true)
    assertEquals(FluidPermissionStatus.Denied, state.status)
    assertNull(runBlocking { memory.read(unansweredKey) })
  }

  // --- W3 45 · il messaggio delle impostazioni non aperte -------------------------------------------------------------

  private class P3Center : FluidNotifyCenter {
    override val settings = MutableStateFlow(
      FluidNotifySettings(
        notificationsAllowed = true,
        channels = listOf(FluidNotifyChannelInfo("circolari", "Circolari", "Le comunicazioni della scuola", inDigest = true)),
        digest = FluidNotifyDigestInfo(enabled = true, times = listOf(8 * 60, 18 * 60)),
        live = FluidNotifyLiveState.Allowed,
      ),
    )
    override val reminders = MutableStateFlow(emptyList<FluidReminderInfo>())
    override val deliveries = MutableStateFlow(emptyList<FluidReminderDelivery>())
    override val health = MutableStateFlow(FluidNotifyHealth())

    override fun refresh() = Unit
    override fun setChannelInDigest(channelId: String, inDigest: Boolean) = Unit
    override fun setDigest(enabled: Boolean, times: List<Int>) = Unit
    override fun cancelReminder(id: String) = Unit

    /** Un telefono che non apre le impostazioni di Android da qui. */
    override fun open(fix: FluidNotifyFix): Boolean = false
  }

  @Test fun `notifiche - il messaggio delle impostazioni non aperte resta dopo una rotazione`() {
    compose.mainClock.autoAdvance = false
    val center = P3Center()
    val tester = P3Recreation()
    compose.setContent { tester.Host { Harness { FluidNotificationSettingsPage(center = center, onBack = {}) } } }
    advance(400)
    compose.onNodeWithTag(FluidNotifyPageTags.channel("circolari")).performClick()
    advance(600)
    fun message() = compose.onAllNodesWithText("Non riesco ad aprire le impostazioni", substring = true).fetchSemanticsNodes()
    assertTrue("il messaggio c'è prima della rotazione", message().isNotEmpty())
    tester.recreate { advance(it) }
    advance(600)
    assertTrue("il messaggio resta dopo la rotazione", message().isNotEmpty())
  }
}
