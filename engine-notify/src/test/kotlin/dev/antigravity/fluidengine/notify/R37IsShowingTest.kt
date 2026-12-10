package dev.antigravity.fluidengine.notify

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R37 · FT-03. `FluidNotify.isShowing(messageId)`: dice se un messaggio pubblicato con `post` è ancora a schermo, senza che
 * l'app di fuori conosca il tag interno (`fluid.msg/`). Una prova per caso: pubblicato, tolto con `cancel`, tolto dal
 * sistema o dall'utente, un id diverso con lo stesso suffisso, e `active()` che fallisce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R37IsShowingTest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify

  private val voti = FluidNotifyChannel(
    "voti", "Voti nuovi", "Quando arriva un voto",
    importance = FluidNotifyImportance.Urgent, summary = { n -> "$n nuovi voti" },
  )

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(voti)))
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)
  private fun idle(ms: Long = 1_500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  @Test
  fun ft03_aMessageOnScreenIsShowing() {
    notify.post(FluidNotifyMessage("m1", "voti", "Nuovo voto"))
    idle()
    assertTrue("FT-03: un messaggio pubblicato e a schermo", notify.isShowing("m1"))
    assertFalse("FT-03: un messaggio mai pubblicato", notify.isShowing("mai-pubblicato"))
  }

  @Test
  fun ft03_aMessageInAThreadIsShowingToo() {
    // Il filo sta nel gruppo della notifica, non nel tag: col filo la risposta non cambia.
    notify.post(FluidNotifyMessage("t1", "voti", "Primo", thread = "filo"))
    notify.post(FluidNotifyMessage("t2", "voti", "Secondo", thread = "filo"))
    idle(3_000)
    assertTrue(notify.isShowing("t1"))
    assertTrue(notify.isShowing("t2"))
  }

  @Test
  fun ft03_aMessageRemovedWithCancelIsNotShowing() {
    notify.post(FluidNotifyMessage("m1", "voti", "Nuovo voto"))
    notify.post(FluidNotifyMessage("m2", "voti", "Altro voto"))
    idle()
    assertTrue(notify.isShowing("m1"))

    notify.cancel("m1")
    idle()
    assertFalse("FT-03: tolto con cancel(messageId)", notify.isShowing("m1"))
    assertTrue("FT-03: l'altro messaggio resta a schermo", notify.isShowing("m2"))
  }

  @Test
  fun ft03_aMessageRemovedBySystemOrUserIsNotShowing() {
    notify.post(FluidNotifyMessage("m1", "voti", "Nuovo voto"))
    idle()
    assertTrue(notify.isShowing("m1"))

    // L'utente lo scarta dalla tendina (o Android lo toglie): sparisce da active() senza passare dall'engine.
    manager().cancel(FluidNotify.MessageTagPrefix + "m1", FluidNotify.MessageNotificationId)
    idle()
    assertFalse("FT-03: sparito da active() → non più a schermo", notify.isShowing("m1"))
  }

  @Test
  fun ft03_aDifferentIdWithTheSameSuffixIsNotShowing() {
    // Il tag è `fluid.msg/<id>`: cercare «un tag che finisce con /<id>» confondeva «a/m1» con «m1».
    notify.post(FluidNotifyMessage("a/m1", "voti", "Dell'altra"))
    idle()
    assertTrue(notify.isShowing("a/m1"))
    assertFalse("FT-03: «m1» non è «a/m1»", notify.isShowing("m1"))
    assertFalse("FT-03: nemmeno il suffisso senza barra", notify.isShowing("1"))
    assertFalse("FT-03: nemmeno un id che inizia uguale", notify.isShowing("a"))
  }

  @Test
  fun ft03_aReminderWithTheSameIdIsNotAMessage() {
    // I promemoria hanno un altro tag (`fluid.rem/`): `isShowing` parla solo dei messaggi di `post`.
    val tag = FluidNotify.ReminderTagPrefix + "pasta"
    val reminder = Notification.Builder(app, "voti").setSmallIcon(android.R.drawable.sym_def_app_icon).setContentTitle("Scola la pasta").build()
    manager().notify(tag, FluidNotify.ReminderNotificationId, reminder)
    assertTrue("il promemoria è davvero a schermo", notify.active().any { it.tag == tag })
    assertFalse("FT-03: un promemoria non è un messaggio", notify.isShowing("pasta"))
  }

  @Test
  fun ft03_whenActiveFailsTheAnswerIsFalse() {
    notify.post(FluidNotifyMessage("m1", "voti", "Nuovo voto"))
    idle()
    val real = notify.poster
    assertTrue(notify.isShowing("m1"))

    notify.poster = object : FluidNotifyPoster {
      override fun notify(tag: String?, id: Int, notification: Notification) = real.notify(tag, id, notification)
      override fun cancel(tag: String?, id: Int) = real.cancel(tag, id)
      override fun active(): List<StatusBarNotification> = throw SecurityException("il gestore delle notifiche non risponde")
    }
    assertFalse("FT-03: se active() fallisce, la risposta è false (non si lancia)", notify.isShowing("m1"))
  }
}
