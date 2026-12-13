package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · MG-14 (MyCloud Gallery) · `FluidNotifyConfig(..., liveOnly: Boolean = false)` con costruttore precedente
 * `@Deprecated(HIDDEN)`: con `liveOnly = true` crea solo il canale Live (`fluid.live`), senza «Promemoria» né
 * «Riepilogo».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R38MG14LiveOnlyTest {
  private lateinit var app: Application

  @Before fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
  }

  @After fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)

  @Test fun `FluidNotifyConfig espone liveOnly in coda e mantiene il costruttore precedente a 6 parametri`() {
    val ctors = FluidNotifyConfig::class.java.constructors
      .map { it.parameterTypes.toList() }
      .filterNot { it.lastOrNull()?.name?.endsWith("DefaultConstructorMarker") == true }
    val seven = ctors.firstOrNull { it.size == 7 }
    assertNotNull("manca il costruttore a 7 parametri con liveOnly", seven)
    assertEquals("il settimo parametro deve essere boolean (liveOnly)", java.lang.Boolean.TYPE, seven!!.last())
    assertTrue("il costruttore precedente a 6 parametri deve restare nel bytecode", ctors.any { it.size == 6 })
  }

  @Test fun `con liveOnly true install crea solo il canale Live senza Promemoria ne' Riepilogo`() {
    val notify = FluidNotify.install(app, FluidNotifyConfig(liveOnly = true))
    assertTrue(notify.config.liveOnly)
    val channelIds = notify.channels.map { it.id }
    assertEquals(listOf(FluidNotifyChannel.LiveId), channelIds)

    val nm = manager()
    assertNotNull("il canale Live deve esistere", nm.getNotificationChannel(FluidNotifyChannel.LiveId))
    assertNull("il canale Promemoria non deve essere creato", nm.getNotificationChannel(FluidNotifyChannel.RemindersId))
    assertNull("il canale Riepilogo non deve essere creato", nm.getNotificationChannel(FluidNotifyChannel.DigestId))

    // La diagnostica del centro non segnala canali inesistenti.
    notify.center.refresh()
    val healthIds = notify.center.health.value.checks.map { it.id }
    assertFalse("nessun controllo per Promemoria: $healthIds", "channel:${FluidNotifyChannel.RemindersId}" in healthIds)
    assertFalse("nessun controllo per Riepilogo: $healthIds", "channel:${FluidNotifyChannel.DigestId}" in healthIds)

    // M-158: la guardia `notify.sdk >= 36` resta attiva anche sotto Android 16 simulato.
    notify.sdk = 35
    assertFalse("sotto API 36 canPromote() resta false", notify.liveUpdates.canPromote())
  }

  @Test fun `removeChannelGroup preserva liveOnly e un promemoria senza canale non cade`() {
    val group = FluidNotifyChannelGroup("g-temp", "Temporaneo")
    val appChannel = FluidNotifyChannel("app-c", "App", "Canale app", group = group)
    val notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(appChannel), liveOnly = true))
    assertEquals(listOf("app-c", FluidNotifyChannel.LiveId), notify.channels.map { it.id })

    notify.removeChannelGroup("g-temp")
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertTrue("liveOnly deve restare true dopo removeChannelGroup", notify.config.liveOnly)
    assertEquals(listOf(FluidNotifyChannel.LiveId), notify.channels.map { it.id })

    var shown: Boolean? = null
    notify.showReminder(
      FluidStoredReminder(
        id = "rem-1",
        time = FluidReminderTime.at(1_000L),
        content = FluidReminderContent("Titolo", "Testo"),
        repeat = null,
        exact = false,
        alarm = false,
      ),
      scheduledMillis = 1_000L,
    ) { shown = it }
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    assertEquals("senza canale Promemoria showReminder risponde false senza NPE", false, shown)
  }

  @Test fun `di serie liveOnly e' false e crea tutti e tre i canali dell'engine`() {
    val notify = FluidNotify.install(app, FluidNotifyConfig())
    val ids = notify.channels.map { it.id }.toSet()
    assertTrue(FluidNotifyChannel.LiveId in ids)
    assertTrue(FluidNotifyChannel.RemindersId in ids)
    assertTrue(FluidNotifyChannel.DigestId in ids)
    val nm = manager()
    assertNotNull(nm.getNotificationChannel(FluidNotifyChannel.LiveId))
    assertNotNull(nm.getNotificationChannel(FluidNotifyChannel.RemindersId))
    assertNotNull(nm.getNotificationChannel(FluidNotifyChannel.DigestId))
  }
}
