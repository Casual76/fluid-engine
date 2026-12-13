package dev.antigravity.fluidengine.ai.local

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · P-38b · Le parti di `engine-ai-local` che toccano Android: il tipo del servizio in primo piano e la notifica muta
 * (il servizio lo fa PampAI), il cancello letto dal telefono, e la telemetria di ONNX Runtime che non entra nell'app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38P38bAndroidTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun `il tipo del servizio per versione di Android`() {
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, LocalSpeechForeground.serviceType(35))
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, LocalSpeechForeground.serviceType(37))
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, LocalSpeechForeground.serviceType(34))
    assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, LocalSpeechForeground.serviceType(29))
    assertEquals(0, LocalSpeechForeground.serviceType(28))
    assertEquals("android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING", LocalSpeechForeground.permission(35))
    assertEquals("android.permission.FOREGROUND_SERVICE_DATA_SYNC", LocalSpeechForeground.permission(34))
    assertNull(LocalSpeechForeground.permission(33))
  }

  @Test @Config(qualifiers = "it")
  fun `la notifica e' muta, nel canale silenzioso, in italiano`() {
    val notification = LocalSpeechForeground.notification(context, progress = 0.4f)
    val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(LocalSpeechForeground.ChannelId)
    assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    assertNull(channel.sound)
    assertFalse(channel.shouldVibrate())
    assertEquals("Trascrizione sul dispositivo", channel.name.toString())
    assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    assertEquals(Notification.GROUP_ALERT_SUMMARY, notification.groupAlertBehavior)
    assertEquals("Trascrizione su questo dispositivo", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    assertEquals(40, notification.extras.getInt(Notification.EXTRA_PROGRESS))
  }

  @Test @Config(qualifiers = "en")
  fun `the notification in English`() {
    Locale.setDefault(Locale.ENGLISH)
    val notification = LocalSpeechForeground.notification(context)
    assertEquals("Transcribing on this device", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
    assertTrue("senza misura: barra indeterminata", notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
  }

  @Test fun `il provider di telemetria di ONNX Runtime non entra nell'app`() {
    val providers = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS).providers.orEmpty()
    assertTrue(providers.map { it.name }.toString(), providers.none { it.name == "ai.onnxruntime.TelemetryInitializer" })
  }

  @Test fun `il cancello legge il telefono`() {
    val snapshot = LocalDeviceSnapshot.read(context)
    assertTrue(snapshot.batteryPercent in 0..100)
    assertTrue(snapshot.abis.isNotEmpty())
    assertTrue(snapshot.thermalStatus >= 0)
  }
}
