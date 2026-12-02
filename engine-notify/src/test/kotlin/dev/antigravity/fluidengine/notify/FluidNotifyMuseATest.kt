package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.live.FluidLiveKind
import dev.antigravity.fluidengine.foundation.live.FluidLiveOutcome
import dev.antigravity.fluidengine.foundation.live.FluidLiveTime
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBroadcastPendingResult

@RunWith(RobolectricTestRunner::class)
// F8.53 · Le parole di serie seguono la lingua del telefono: le prove controllano quelle italiane.
@Config(sdk = [34], qualifiers = "it")
class FluidNotifyMuseATest {
  private lateinit var app: Application
  private lateinit var notify: FluidNotify
  private val events = mutableListOf<FluidNotifyEvent>()
  private val config = FluidNotifyConfig(
    channels = listOf(FluidNotifyChannel("chat", "Chat", "Messaggi"), FluidNotifyChannel("news", "Notizie", "Aggiornamenti")),
    onEvent = { events += it },
    launchActivity = Activity::class.java,
  )

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    notify = FluidNotify.install(app, config)
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun manager() = app.getSystemService(NotificationManager::class.java)

  private fun message(id: String): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.MessageTagPrefix + id, FluidNotify.MessageNotificationId)

  private fun summary(): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.DigestTag, FluidNotify.SummaryNotificationId)

  private fun live(id: String): Notification? =
    shadowOf(manager()).getNotification(FluidLiveUpdates.LiveTagPrefix + id, FluidLiveUpdates.LiveNotificationId)

  private fun advance(ms: Long = 1_100) =
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  private fun fillWindow() {
    repeat(FluidNotifyProfile.MaxPostsPerSecond) { notify.post(FluidNotifyMessage("fill-$it", "chat", "Messaggio")) }
  }

  @Test
  fun actionWithoutProofIsIgnoredAndTheIssuedActionSurvivesProcessRestart() {
    notify.post(
      FluidNotifyMessage("example", "chat", "Messaggio",
        actions = listOf(FluidNotifyAction("Apri", "example", opensApp = true))),
    )
    val action = message("example")!!.actions.single().actionIntent
    assertTrue(action.isImmutable)
    val issued = shadowOf(action).savedIntent
    assertEquals(Activity::class.java.name, issued.component?.className)

    val unauthenticated = Intent(issued).apply { removeExtra("fluid.notify.auth") }
    assertFalse(notify.handleIntent(unauthenticated))
    val modified = Intent(issued).putExtra(FluidNotifyReceiver.ExtraKey, "different-key")
    assertFalse(notify.handleIntent(modified))
    assertTrue(events.isEmpty())
    assertNotNull(message("example"))

    FluidNotifyTesting.reset()
    notify = FluidNotify.install(app, config)
    assertTrue(notify.handleIntent(issued))
    assertFalse(notify.handleIntent(issued))
    assertEquals(1, events.filterIsInstance<FluidNotifyEvent.Action>().size)
    assertNull(message("example"))
  }

  @Test
  @Config(sdk = [28])
  fun openAppActionsStayDistinctOnAndroidNine() {
    notify.post(
      FluidNotifyMessage("example", "chat", "Messaggio", actions = listOf(
        FluidNotifyAction("Prima", "Aa", opensApp = true),
        FluidNotifyAction("Seconda", "BB", opensApp = true),
      )),
    )
    val actions = message("example")!!.actions
    assertFalse(actions[0].actionIntent == actions[1].actionIntent)
    actions.forEach { assertTrue(notify.handleIntent(shadowOf(it.actionIntent).savedIntent)) }
    assertEquals(listOf("Aa", "BB"), events.filterIsInstance<FluidNotifyEvent.Action>().map { it.key })
  }

  @Test
  fun theBrowserGetsTheLinkWhileTheOpenAppActionTargetsTheApp() {
    val url = "https://example.com/article"
    notify.post(
      FluidNotifyMessage("article", "news", "Notizia", open = url,
        actions = listOf(FluidNotifyAction("Apri", "article", opensApp = true))),
    )
    val notification = message("article")!!
    val content = shadowOf(notification.contentIntent).savedIntent
    assertEquals(url, content.dataString)
    assertNull(content.extras)
    val action = shadowOf(notification.actions.single().actionIntent).savedIntent
    assertEquals(app.packageName, action.component?.packageName)
    assertTrue(notify.handleIntent(action))
  }

  @Suppress("DEPRECATION")
  @Test
  fun notificationReceiversArePrivate() {
    for (receiver in listOf(FluidNotifyReceiver::class.java, FluidNotifyRestoreReceiver::class.java)) {
      val info = app.packageManager.getReceiverInfo(ComponentName(app, receiver), PackageManager.MATCH_DISABLED_COMPONENTS)
      assertFalse(info.exported)
    }
  }

  @Test
  fun cancellingAThreadAlsoCancelsItsRateLimitedMessages() {
    fillWindow()
    notify.post(FluidNotifyMessage("pending", "chat", "Letto", thread = "read"))
    notify.post(FluidNotifyMessage("other", "chat", "Da leggere", thread = "unread"))
    assertNull(message("pending"))
    notify.cancelThread("read")
    advance()
    assertNull(message("pending"))
    assertNotNull(message("other"))

    notify.post(FluidNotifyMessage("later", "chat", "Nuovo", thread = "read"))
    advance()
    assertNotNull(message("later"))
  }

  @Test
  fun cancellingAThreadAlsoCancelsItsDigestChildrenAndTheirPreview() {
    digestOn()
    fillWindow()
    notify.post(FluidNotifyMessage("pending", "news", "Letto", thread = "read"))
    notify.post(FluidNotifyMessage("other", "news", "Da leggere", thread = "unread"))
    notify.deliverDigest()
    notify.cancelThread("read")
    advance()
    assertNull(message("pending"))
    assertNotNull(message("other"))
    assertEquals(listOf("Da leggere"), summary()!!.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.toList())
  }

  @Test
  fun disablingAMessageChannelAtTheTurnLeavesItsDigestEntryWaiting() {
    digestOn()
    fillWindow()
    notify.post(FluidNotifyMessage("item", "news", "Notizia"))
    notify.deliverDigest()
    turnOff("news")
    advance()
    assertEquals(listOf("item"), notify.store.read().digestQueue.map { it.id })
    assertNull(message("item"))
    assertNull(summary())
  }

  @Test
  fun disablingTheDigestChannelAtTheTurnLeavesItsEntriesWaiting() {
    digestOn()
    fillWindow()
    notify.post(FluidNotifyMessage("item", "news", "Notizia"))
    notify.deliverDigest()
    turnOff(FluidNotifyChannel.DigestId)
    advance()
    assertEquals(listOf("item"), notify.store.read().digestQueue.map { it.id })
    assertNull(message("item"))
    assertNull(summary())
  }

  @Test
  fun aTimerPausedInsideFreezesBeforeTheAppGoesOutside() {
    FluidNotifyTesting.setOutside(notify, false)
    var now = 10_000L
    notify.elapsedNow = { now }
    notify.liveUpdates.whenOutside.publish(
      FluidLiveUpdate("timer", FluidLiveKind.Timer, "Pasta", time = FluidLiveTime.until(70_000L), paused = true),
    )
    assertNull(live("timer"))
    now += 20_000L
    FluidNotifyTesting.setOutside(notify, true)
    assertEquals("In pausa · 1:00", live("timer")?.extras?.getCharSequence(Notification.EXTRA_TEXT))
  }

  @Test
  fun aTimerPausedWhileNotificationsAreOffFreezesBeforeTheyReturn() {
    val system = shadowOf(manager())
    system.setNotificationsEnabled(false)
    var now = 10_000L
    notify.elapsedNow = { now }
    notify.liveUpdates.publish(
      FluidLiveUpdate("timer", FluidLiveKind.Timer, "Pasta", time = FluidLiveTime.until(70_000L), paused = true),
    )
    assertNull(live("timer"))
    now += 20_000L
    system.setNotificationsEnabled(true)
    notify.center.refresh()
    assertEquals("In pausa · 1:00", live("timer")?.extras?.getCharSequence(Notification.EXTRA_TEXT))
  }

  @Test
  fun finishingWhileNotificationsAreOffDoesNotReappear() {
    val system = shadowOf(manager())
    system.setNotificationsEnabled(false)
    notify.liveUpdates.publish(FluidLiveUpdate("job", FluidLiveKind.Transfer, "Converto"))
    notify.liveUpdates.finish("job", FluidLiveOutcome.succeeded())
    manager().cancel(FluidLiveUpdates.LiveTagPrefix + "job", FluidLiveUpdates.LiveNotificationId)
    val postCount = FluidNotifyTesting.postCount(notify)
    system.setNotificationsEnabled(true)
    notify.center.refresh()
    advance()
    assertNull(live("job"))
    assertEquals(postCount, FluidNotifyTesting.postCount(notify))
  }

  @Test
  fun afterAutoCancelTheConversationDisappearsFromTheLauncherMenuOnResume() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup()
    notify.post(FluidNotifyMessage("item", "chat", "Ciao", person = "Ada"))
    val shortcuts = app.getSystemService(ShortcutManager::class.java)
    assertEquals(1, shortcuts.dynamicShortcuts.size)

    // Il sistema autocancella la notifica senza inviare il PendingIntent di chiusura.
    activity.pause().resume()
    manager().cancel(FluidNotify.MessageTagPrefix + "item", FluidNotify.MessageNotificationId)
    advance()
    assertTrue(shortcuts.dynamicShortcuts.isEmpty())
  }

  @Test
  fun theAlarmBroadcastStaysAliveUntilItsDeliveryRecordIsWritten() {
    val now = notify.wallNow()
    notify.reminders.schedule("alarm", FluidReminderTime.at(now + 60_000), FluidReminderContent("Sveglia"))
    val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.single()
    notify.wallNow = { now + 60_000 }

    val receiver = FluidNotifyReceiver()
    val resultType = BroadcastReceiver.PendingResult::class.java
    val result = resultType.getDeclaredConstructor().newInstance()
    BroadcastReceiver::class.java.getMethod("setPendingResult", resultType).invoke(receiver, result)
    receiver.onReceive(app, shadowOf(alarm.operation).savedIntent)
    assertTrue(shadowOf(receiver).wentAsync())
    val completion = Shadow.extract<ShadowBroadcastPendingResult>(result).future
    completion.get(5, TimeUnit.SECONDS)
    val persisted = FluidNotifyCodec.decode(File(app.noBackupFilesDir, "fluid_notify.json").readText())
    assertEquals(listOf("alarm"), persisted.deliveries.map { it.id })
  }

  private fun digestOn() {
    notify.center.setDigest(true, listOf(8 * 60))
    notify.center.setChannelInDigest("news", true)
  }

  private fun turnOff(channel: String) {
    manager().deleteNotificationChannel(channel)
    manager().createNotificationChannel(NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_NONE))
  }
}
