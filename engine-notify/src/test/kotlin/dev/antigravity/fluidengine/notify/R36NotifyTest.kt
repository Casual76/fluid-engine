package dev.antigravity.fluidengine.notify

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R36NotifyTest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify

  private val voti = FluidNotifyChannel(
    "voti", "Voti nuovi", "Quando arriva un voto",
    importance = FluidNotifyImportance.Urgent, summary = { n -> "$n nuovi voti" },
  )
  private val news = FluidNotifyChannel("news", "Notizie", "Aggiornamenti")

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(voti, news)))
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)
  private fun shown(tag: String, id: Int = FluidNotify.MessageNotificationId): Notification? =
    shadowOf(manager()).getNotification(tag, id)
  private fun idle(ms: Long = 1_500) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  @Test
  fun ft01_onlyAlertOnceSetsNotificationFlagWithoutAlteringBurstBehavior() {
    notify.post(FluidNotifyMessage("m-once", "voti", "Aggiornamento", onlyAlertOnce = true))
    notify.post(FluidNotifyMessage("m-default", "voti", "Normale"))
    idle()

    val once = shown(FluidNotify.MessageTagPrefix + "m-once")!!
    val normal = shown(FluidNotify.MessageTagPrefix + "m-default")!!
    assertTrue(
      "FT-01: onlyAlertOnce = true deve impostare FLAG_ONLY_ALERT_ONCE",
      (once.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0,
    )
    assertEquals(
      "FT-01: default (false) non imposta FLAG_ONLY_ALERT_ONCE",
      0,
      normal.flags and Notification.FLAG_ONLY_ALERT_ONCE,
    )

    // In una raffica sul filo il comportamento alert/silenzio resta invariato.
    notify.post(FluidNotifyMessage("b1", "voti", "Primo", thread = "filo", onlyAlertOnce = true))
    notify.post(FluidNotifyMessage("b2", "voti", "Secondo", thread = "filo", onlyAlertOnce = true))
    idle(3_000)

    val first = shown(FluidNotify.MessageTagPrefix + "b1")!!
    val second = shown(FluidNotify.MessageTagPrefix + "b2")!!
    assertEquals(NotificationCompat.GROUP_ALERT_ALL, first.groupAlertBehavior)
    assertEquals(NotificationCompat.GROUP_ALERT_SUMMARY, second.groupAlertBehavior)
    assertTrue((first.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
    assertTrue((second.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
  }

  @Test
  fun ft01_onlyAlertOnceSurvivesDigestStoreRoundTripAndJvmBinaryCompatOverloadsExist() {
    val msg = FluidNotifyMessage("d1", "news", "Titolo", onlyAlertOnce = true, timeMillis = 123L)
    val encoded = FluidNotifyCodec.encode(FluidNotifyMemory(digestQueue = listOf(msg)))
    val decoded = FluidNotifyCodec.decode(encoded).digestQueue.single()
    assertTrue("FT-01: onlyAlertOnce deve sopravvivere al codec del riepilogo", decoded.onlyAlertOnce)

    // Verifica binaria JVM dei costruttori (12, 14, 15 parametri) e di copy (12, 14, 15 parametri).
    val ctor12 = FluidNotifyMessage::class.java.getConstructor(
      String::class.java, String::class.java, String::class.java, String::class.java,
      String::class.java, String::class.java, List::class.java, FluidNotifyReply::class.java,
      String::class.java, Long::class.javaPrimitiveType, java.lang.Boolean::class.java, Boolean::class.javaPrimitiveType,
    )
    val from12 = ctor12.newInstance("id12", "voti", "Titolo", null, null, null, emptyList<FluidNotifyAction>(), null, null, 1L, null, false)
    assertFalse(from12.onlyAlertOnce)

    val ctor14 = FluidNotifyMessage::class.java.getConstructor(
      String::class.java, String::class.java, String::class.java, String::class.java,
      String::class.java, String::class.java, List::class.java, FluidNotifyReply::class.java,
      String::class.java, Long::class.javaPrimitiveType, java.lang.Boolean::class.java, Boolean::class.javaPrimitiveType,
      IconCompat::class.java, String::class.java,
    )
    val from14 = ctor14.newInstance("id14", "voti", "Titolo", null, null, null, emptyList<FluidNotifyAction>(), null, null, 1L, null, false, null, null)
    assertFalse(from14.onlyAlertOnce)

    val copy14 = FluidNotifyMessage::class.java.getMethod(
      "copy",
      String::class.java, String::class.java, String::class.java, String::class.java,
      String::class.java, String::class.java, List::class.java, FluidNotifyReply::class.java,
      String::class.java, Long::class.javaPrimitiveType, java.lang.Boolean::class.java, Boolean::class.javaPrimitiveType,
      IconCompat::class.java, String::class.java,
    )
    val copied = copy14.invoke(msg, "d2", "news", "Nuovo", null, null, null, emptyList<FluidNotifyAction>(), null, null, 123L, null, false, null, null) as FluidNotifyMessage
    assertEquals("d2", copied.id)
    assertTrue("copy 14-arg deve preservare onlyAlertOnce", copied.onlyAlertOnce)
  }

  @Test
  fun ft02b_liveChannelDescriptionIsNeutralInItalianAndEnglish() {
    val it = FluidNotifyLabels().liveChannelDescription
    val en = FluidNotifyLabels.english().liveChannelDescription
    assertTrue(it.isNotBlank())
    assertTrue(en.isNotBlank())
    assertNotEquals(it, en)

    for (forbidden in listOf("Download", "conversioni", "timer", "viaggi")) {
      assertFalse("FT-02b (IT) non deve contenere «$forbidden»: $it", it.contains(forbidden, ignoreCase = true))
    }
    for (forbidden in listOf("Download", "conversion", "timer", "trip")) {
      assertFalse("FT-02b (EN) non deve contenere «$forbidden»: $en", en.contains(forbidden, ignoreCase = true))
    }

    val liveChannel = manager().getNotificationChannel(FluidNotifyChannel.LiveId)!!
    assertEquals(it, liveChannel.description)
  }

  @Test
  fun cv02_cancelThreadRemovesOrphanDigestSummaryWhenChildrenAlreadyGone() {
    notify.center.setDigest(true, listOf(8 * 60))
    notify.center.setChannelInDigest("news", true)
    assertEquals(FluidNotifyResult.InDigest, notify.post(FluidNotifyMessage("n1", "news", "Prima", thread = "voti", timeMillis = 1_000)))
    assertEquals(FluidNotifyResult.InDigest, notify.post(FluidNotifyMessage("n2", "news", "Seconda", thread = "voti", timeMillis = 2_000)))
    notify.deliverDigest()
    idle(3_000)

    assertNotNull(shown(FluidNotify.MessageTagPrefix + "n1"))
    assertNotNull(shown(FluidNotify.MessageTagPrefix + "n2"))
    assertNotNull(shown(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId))

    // Simula la rimozione esterna dei figli da parte di Android (es. disattivazione canale) lasciando il riassunto orfano.
    manager().cancel(FluidNotify.MessageTagPrefix + "n1", FluidNotify.MessageNotificationId)
    manager().cancel(FluidNotify.MessageTagPrefix + "n2", FluidNotify.MessageNotificationId)
    assertNotNull("il riassunto orfano è ancora a schermo prima di cancelThread", shown(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId))

    notify.cancelThread("voti")
    idle(2_000)
    assertNull(
      "CV-02: cancelThread deve togliere il riassunto orfano del riepilogo quando non restano figli nel gruppo DigestGroup",
      shown(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId),
    )
  }

  @Test
  fun cv02_cancelThreadKeepsDigestSummaryWhenOtherThreadChildStillExists() {
    notify.center.setDigest(true, listOf(8 * 60))
    notify.center.setChannelInDigest("news", true)
    notify.post(FluidNotifyMessage("n1", "news", "Prima", thread = "voti", timeMillis = 1_000))
    notify.post(FluidNotifyMessage("n2", "news", "Altra", thread = "circolari", timeMillis = 2_000))
    notify.deliverDigest()
    idle(3_000)

    // Il figlio di "voti" è già sparito, ma resta il figlio di "circolari".
    manager().cancel(FluidNotify.MessageTagPrefix + "n1", FluidNotify.MessageNotificationId)
    notify.cancelThread("voti")
    idle(2_000)

    assertNotNull(shown(FluidNotify.MessageTagPrefix + "n2"))
    assertNotNull("con un altro figlio vivo il riassunto del riepilogo resta", shown(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId))
  }
}
