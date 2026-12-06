package dev.antigravity.fluidengine.notify

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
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
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FluidNotifyConversationTest {
  private val account = FluidNotifyChannelGroup("account", "Posta")
  private val chat = FluidNotifyChannel("chat", "Chat", "Messaggi", group = account)
  private val mail = FluidNotifyChannel("mail", "Posta", "Nuove lettere", group = account)
  private val news = FluidNotifyChannel("news", "Notizie", "Aggiornamenti")
  private lateinit var app: Application
  private lateinit var notify: FluidNotify

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
    install()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  @Test
  fun dueMarcoHannoConversazioniDistinte() {
    notify.post(message("prima", "Marco", "chat-uno"))
    notify.post(message("seconda", "Marco", "chat-due"))
    idle()

    val first = shown("prima")!!
    val second = shown("seconda")!!
    assertNotNull(first.shortcutId)
    assertNotNull(second.shortcutId)
    assertNotEquals(first.shortcutId, second.shortcutId)
    assertEquals(setOf(first.shortcutId, second.shortcutId), shortcuts())
    assertEquals(first.shortcutId, sender(first).key)
    assertEquals(second.shortcutId, sender(second).key)
  }

  @Test
  fun dopoLaRicreazioneIlNomeNuovoMantieneLaStessaConversazione() {
    notify.post(message("prima", "Marco", "chat-uno"))
    idle()
    val id = shown("prima")!!.shortcutId
    assertNotNull(id)

    FluidNotifyTesting.reset()
    install()
    notify.post(message("seconda", "Marco Rossi", "chat-uno"))
    idle()

    val updated = shown("seconda")!!
    assertEquals(id, updated.shortcutId)
    assertEquals(id, sender(updated).key)
    assertEquals(setOf(id), shortcuts())
  }

  @Test
  fun toglieIlGruppoEISuoiCanali() {
    notify.post(message("prima", "Marco", "chat-uno"))
    idle()
    assertTrue(manager().notificationChannelGroups.any { it.id == account.id })

    notify.removeChannelGroup(account.id)
    idle()

    assertFalse(manager().notificationChannelGroups.any { it.id == account.id })
    assertNull(manager().getNotificationChannel(chat.id))
    assertNull(manager().getNotificationChannel(mail.id))
    assertNull(shown("prima"))
    notify.ensureChannels()
    assertEquals(FluidNotifyResult.ChannelOff, notify.post(message("dopo", "Marco", "chat-uno")))
    assertNull(manager().getNotificationChannel(chat.id))
    assertNotNull(manager().getNotificationChannel(news.id))
  }

  @Test
  fun laPersonContieneLiconaDelMittente() {
    val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
    bitmap.setPixel(1, 1, Color.RED)
    notify.post(message("foto", "Marco", "chat-uno", IconCompat.createWithBitmap(bitmap)))
    idle()

    val icon = sender(shown("foto")!!).icon
    assertNotNull(icon)
    assertEquals(IconCompat.TYPE_BITMAP, icon!!.type)
    val rendered = icon.loadDrawable(app) as BitmapDrawable
    assertEquals(Color.RED, rendered.bitmap.getPixel(1, 1))
  }

  @Test
  fun laPersonAccettaUnaUriSenzaPerdereLaScorciatoia() {
    val uri = Uri.parse("content://example.test/avatar")
    notify.post(message("foto", "Marco", "chat-uno", IconCompat.createWithContentUri(uri)))
    idle()

    val notification = shown("foto")!!
    assertNotNull(notification.shortcutId)
    assertEquals(uri, sender(notification).icon?.uri)
  }

  @Test
  fun unaNotificaSenzaConversazioneMostraLiconaGrande() {
    val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
    val icon = IconCompat.createWithBitmap(bitmap)
    notify.post(FluidNotifyMessage("foto", news.id, "Aggiornamento", personIcon = icon))
    idle()

    val notification = shown("foto")!!
    assertNotNull(notification.getLargeIcon())
    assertNull(notification.shortcutId)
  }

  @Test
  fun ilRiepilogoRitrovaLaConversazioneDopoLaRicreazione() {
    notify.post(message("prima", "Marco", "chat-uno"))
    idle()
    val id = shown("prima")!!.shortcutId
    assertNotNull(id)
    notify.center.setDigest(true, listOf(18 * 60))
    notify.center.setChannelInDigest(chat.id, true)
    assertEquals(FluidNotifyResult.InDigest, notify.post(message("in-coda", "Marco Rossi", "chat-uno")))

    FluidNotifyTesting.reset()
    install()
    notify.deliverDigest()
    idle()

    val delivered = shown("in-coda")!!
    assertEquals(id, delivered.shortcutId)
    assertEquals(id, sender(delivered).key)
    assertEquals(setOf(id), shortcuts())
  }

  @Test
  fun togliendoIlGruppoLeAtteseDelSuoCanaleNonEscono() {
    repeat(4) { notify.post(FluidNotifyMessage("notizia-$it", news.id, "Aggiornamento")) }
    notify.post(message("in-fila", "Marco", "chat-uno"))
    assertNull(shown("in-fila"))
    notify.center.setDigest(true, listOf(18 * 60))
    notify.center.setChannelInDigest(chat.id, true)
    notify.center.setChannelInDigest(news.id, true)
    assertEquals(FluidNotifyResult.InDigest, notify.post(message("nel-riepilogo", "Marco", "chat-uno")))
    val other = FluidNotifyMessage("altra", news.id, "Aggiornamento")
    assertEquals(FluidNotifyResult.InDigest, notify.post(other))

    notify.removeChannelGroup(account.id)
    idle()
    assertNull(shown("in-fila"))
    assertEquals(listOf(other), notify.store.read().digestQueue)
    notify.deliverDigest()
    idle()
    assertNull(shown("nel-riepilogo"))
    assertNotNull(shown(other.id))
  }

  private fun install() {
    notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(chat, mail, news)))
  }

  private fun manager() = app.getSystemService(NotificationManager::class.java)

  private fun shown(id: String): Notification? =
    shadowOf(manager()).getNotification(FluidNotify.MessageTagPrefix + id, FluidNotify.MessageNotificationId)

  private fun sender(notification: Notification) =
    NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)!!.messages.single().person!!

  private fun shortcuts() = app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.map { it.id }.toSet()

  private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

  private fun message(id: String, person: String, cid: String, icon: IconCompat? = null) =
    FluidNotifyMessage(
      id, chat.id, "Nuovo messaggio", "Ciao", person = person, personIcon = icon, conversationKey = cid,
    )
}
