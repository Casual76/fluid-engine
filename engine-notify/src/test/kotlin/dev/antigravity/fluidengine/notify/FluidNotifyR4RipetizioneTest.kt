package dev.antigravity.fluidengine.notify

import android.app.AlarmManager
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.FluidRecurrenceFrequency
import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * R4 · Un promemoria ogni giorno il cui allarme fa ripartire un processo morto: l'avvio (`install` → `restore`) consegna
 * l'occorrenza di oggi e arma quella di domani; il ricevitore, subito dopo, non deve consegnare quella di domani.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FluidNotifyR4RipetizioneTest {
  private lateinit var app: Application
  private val zone = ZoneId.systemDefault()

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    app = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun alarm() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.single {
    shadowOf(it.operation).savedIntent.getStringExtra(FluidNotifyReceiver.ExtraId) == "medicina"
  }

  @Test
  fun lAllarmeCheFaRipartireIlProcesso_nonAnticipaDomani() {
    val today = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MINUTES)
    var notify = FluidNotify.install(app, FluidNotifyConfig())
    notify.wallNow = { today.toEpochMilli() - 3_600_000 }
    notify.reminders.schedule(
      "medicina", FluidReminderTime.local(LocalDateTime.ofInstant(today, zone)), FluidReminderContent("Medicina"),
      repeat = FluidRecurrenceRule(FluidRecurrenceFrequency.Daily),
    )
    val intent = shadowOf(alarm().operation).savedIntent
    // Il processo muore; l'allarme suona e lo fa ripartire (l'orologio vero è un minuto dopo l'ora).
    FluidNotifyTesting.reset()
    notify = FluidNotify.install(app, FluidNotifyConfig())
    FluidNotifyReceiver().onReceive(app, intent)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_100))
    val log = notify.center.deliveries.value
    assertEquals("solo l'occorrenza di oggi: $log", listOf(today.toEpochMilli()), log.map { it.scheduledMillis })
    assertTrue("domani resta armato: ${alarm().triggerAtMs}", alarm().triggerAtMs > System.currentTimeMillis())
    assertEquals(notify.center.reminders.value.single().atMillis, alarm().triggerAtMs)
  }
}
