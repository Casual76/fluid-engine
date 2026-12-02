package dev.antigravity.fluidengine.notify

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.io.File
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * R4 · I difetti di engine-notify trovati dalla review R4 (W3): il registro che dichiara mostrato un promemoria ancora in
 * coda (`w3/sol.md` n. 3) e la spia «Memoria dei promemoria» che non si spegne (`w3/giullare.md` n. 1).
 */
@RunWith(RobolectricTestRunner::class)
// F8.53 · Le parole di serie seguono la lingua del telefono: le prove controllano quelle italiane.
@Config(sdk = [34], qualifiers = "it")
class FluidNotifyR4Test {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify
  private val events = ArrayList<FluidNotifyEvent>()
  private val rome = ZoneId.of("Europe/Rome")

  private fun config() = FluidNotifyConfig(onEvent = { events += it })

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, config())
    notify.zone = { rome }
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)
  private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
  private fun shown(id: String): Notification? =
    shadowOf(manager()).getNotification("fluid.rem/$id", FluidNotify.ReminderNotificationId)
  private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
  private fun millis(text: String) = ZonedDateTime.of(LocalDateTime.parse(text), rome).toInstant().toEpochMilli()
  private fun alarmOf(id: String) = alarms().single {
    shadowOf(it.operation).savedIntent.getStringExtra(FluidNotifyReceiver.ExtraId) == id
  }
  private fun delivered() = events.filterIsInstance<FluidNotifyEvent.ReminderDelivered>().map { it.reminderId }
  private fun log() = notify.center.deliveries.value

  private fun flushStore() {
    notify.store.flush()
    idle()
  }

  /** Un processo nuovo: la porta del ritmo perde ciò che aspettava, poi l'app reinstalla. */
  private fun newProcess() {
    FluidNotifyTesting.reset()
    notify = FluidNotify.install(app, config())
    notify.zone = { rome }
  }

  private val ids = (1..5).map { "p$it" }

  /** Cinque promemoria alla stessa ora, e i cinque allarmi nello stesso secondo: la porta ne lascia uscire quattro. */
  private fun fiveAtOnce(): Long {
    val now = millis("2099-11-25T10:00")
    notify.wallNow = { now }
    for (id in ids) notify.reminders.schedule(id, FluidReminderTime.at(now + 60_000), FluidReminderContent("Promemoria $id"))
    val intents = ids.map { shadowOf(alarmOf(it).operation).savedIntent }
    notify.wallNow = { now + 60_000 }
    for (intent in intents) FluidNotifyReceiver().onReceive(app, intent)
    idle()
    return now
  }

  // --- w3/sol 3: il registro e la coda --------------------------------------------------------------------------------

  @Test
  fun r4_cinqueInsieme_ilQuintoNonÈMostratoFinchéAspetta() {
    fiveAtOnce()
    assertEquals("a schermo ce ne sono quattro", listOf("p1", "p2", "p3", "p4"), ids.filter { shown(it) != null })
    assertEquals(
      "il registro dice mostrati solo quelli usciti: ${log()}",
      setOf("p1", "p2", "p3", "p4"), log().filter { it.shown }.map { it.id }.toSet(),
    )
    assertEquals("l'evento arriva solo per quelli usciti", listOf("p1", "p2", "p3", "p4"), delivered())
    // Il turno del quinto arriva.
    idle(1_100)
    assertNotNull(shown("p5"))
    assertEquals(ids.toSet(), log().filter { it.shown }.map { it.id }.toSet())
    assertEquals("una volta ciascuno", 5, log().size)
    assertEquals(ids, delivered())
    assertTrue("finiti, escono dal programma", notify.center.reminders.value.isEmpty())
  }

  @Test
  fun r4_ilProcessoMuoreMentreIlQuintoAspetta_siRiprendeAlProssimoAvvio() {
    val now = fiveAtOnce()
    flushStore()
    events.clear()
    newProcess()
    notify.wallNow = { now + 5 * 60_000 }
    notify.reminders.restore()
    idle(1_100)
    assertNotNull("il quinto arriva al processo dopo", shown("p5"))
    assertEquals("una volta ciascuno: ${log().map { it.id }}", ids.toSet(), log().map { it.id }.toSet())
    assertEquals(5, log().size)
    assertTrue(log().all { it.shown })
    assertEquals(listOf("p5"), delivered())
  }

  @Test
  fun r4_ilCanaleSiSpegneMentreAspetta_ilRegistroDiceNonMostrato() {
    fiveAtOnce()
    manager().deleteNotificationChannel(FluidNotifyChannel.RemindersId)
    manager().createNotificationChannel(
      NotificationChannel(FluidNotifyChannel.RemindersId, "Promemoria", NotificationManager.IMPORTANCE_NONE),
    )
    idle(1_100)
    assertNull(shown("p5"))
    val fifth = log().single { it.id == "p5" }
    assertFalse("non mostrato: $fifth", fifth.shown)
    assertEquals("Le notifiche erano spente", fifth.reason)
    assertFalse("niente ReminderDelivered", "p5" in delivered())
    assertTrue("non resta in programma", notify.center.reminders.value.isEmpty())
  }

  @Test
  fun r4_toltoMentreAspetta_niente() {
    fiveAtOnce()
    notify.reminders.cancel("p5")
    idle(1_100)
    assertNull(shown("p5"))
    assertTrue("niente nel registro: ${log().map { it.id }}", log().none { it.id == "p5" })
    assertFalse("p5" in delivered())
    assertTrue(notify.center.reminders.value.isEmpty())
  }

  // Le guardie: non cadevano prima, devono restare verdi con la consegna rimandata.

  @Test
  fun r4_rimessoUgualeMentreAspetta_esceUnaVoltaSola() {
    val now = fiveAtOnce()
    // L'app rimette i suoi promemoria (come a ogni avvio) mentre il quinto aspetta il turno.
    notify.reminders.schedule("p5", FluidReminderTime.at(now + 60_000), FluidReminderContent("Promemoria p5"))
    idle(1_100)
    assertNotNull(shown("p5"))
    assertEquals(1, log().count { it.id == "p5" })
    assertEquals(1, delivered().count { it == "p5" })
    assertTrue(notify.center.reminders.value.isEmpty())
  }

  @Test
  fun r4_spostatoAvantiMentreAspetta_quelloNuovoRestaInProgramma() {
    val now = fiveAtOnce()
    notify.reminders.schedule("p5", FluidReminderTime.at(now + 3_600_000), FluidReminderContent("Promemoria p5, più tardi"))
    idle(1_100)
    assertEquals("l'ora nuova resta in programma", listOf("p5"), notify.center.reminders.value.map { it.id })
    assertEquals(now + 3_600_000, notify.center.reminders.value.single().atMillis)
    assertEquals(now + 3_600_000, alarmOf("p5").triggerAtMs)
    notify.wallNow = { now + 3_600_000 }
    FluidNotifyReceiver().onReceive(app, shadowOf(alarmOf("p5").operation).savedIntent)
    idle(1_100)
    assertEquals("l'ora nuova arriva", 1, log().count { it.id == "p5" && it.scheduledMillis == now + 3_600_000 })
    assertTrue(notify.center.reminders.value.isEmpty())
  }

  // --- w3/giullare 1: la spia del file rovinato -----------------------------------------------------------------------

  private fun storageCheck() = notify.center.health.value.checks.firstOrNull { it.id == "storage" }

  private fun installWith(text: String): File {
    FluidNotifyTesting.reset()
    val file = File(app.noBackupFilesDir, "fluid_notify.json")
    file.parentFile!!.mkdirs()
    file.writeText(text)
    notify = FluidNotify.install(app, config())
    notify.zone = { rome }
    return file
  }

  private val partlyBroken =
    """{"v":1,"reminders":[{"id":"rotto"},{"id":"buono","at":4102444800000,"content":{"title":"Buono","actions":[]},"exact":true,"alarm":false}]}"""

  @Test
  fun r4_laMemoriaRotta_siSpegneAllaPrimaScritturaDellApp() {
    val file = installWith(partlyBroken)
    flushStore()
    notify.center.refresh()
    assertNotNull("il file rovinato si vede, anche dopo il ripristino dell'avvio", storageCheck())
    val now = millis("2099-11-25T10:00")
    notify.wallNow = { now }
    notify.reminders.schedule("nuovo", FluidReminderTime.at(now + 3_600_000), FluidReminderContent("Nuovo"))
    flushStore()
    assertNull("la scrittura è riuscita e ha riscritto tutto: ${notify.center.health.value.checks.map { it.id }}", storageCheck())
    assertEquals("la copia del file com'era resta", partlyBroken, File(file.parentFile, "fluid_notify.json.bak").readText())
  }

  @Test
  fun r4_ilFileIlleggibileInTutto_siSpegneAllaPrimaScritturaDellApp() {
    installWith("non è json")
    flushStore()
    notify.center.refresh()
    assertNotNull(storageCheck())
    notify.center.setDigest(true, listOf(8 * 60, 18 * 60))
    flushStore()
    assertNull(storageCheck())
  }

  @Test
  fun r4_seLaScritturaFallisce_laSpiaRestaAccesa() {
    val file = installWith(partlyBroken)
    flushStore()
    // Il posto del file è occupato da una cartella piena: la scrittura fallisce, come col disco pieno.
    file.delete()
    file.mkdirs()
    File(file, "occupato").writeText("x")
    val now = millis("2099-11-25T10:00")
    notify.wallNow = { now }
    notify.reminders.schedule("nuovo", FluidReminderTime.at(now + 3_600_000), FluidReminderContent("Nuovo"))
    flushStore()
    notify.center.refresh()
    assertNotNull(storageCheck())
    File(file, "occupato").delete()
    file.delete()
    notify.reminders.schedule("ancora", FluidReminderTime.at(now + 7_200_000), FluidReminderContent("Ancora"))
    flushStore()
    assertNull(storageCheck())
  }
}
