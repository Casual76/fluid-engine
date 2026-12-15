package dev.antigravity.fluidengine.ai.local

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * **Il servizio in primo piano della trascrizione sul telefono**: il tipo e la notifica muta. Il servizio lo fa PampAI
 * (avvertenza del rapporto P-38a § 2.4: dietro un'attivita' Android congela il processo); l'engine da' il tipo giusto per
 * la versione di Android e una notifica che non suona mai (C5: l'avanzamento lo mostra l'app che chiama).
 *
 * - **Android 15 e dopo: `mediaProcessing`** («lavori lunghi su file multimediali»), con il permesso
 *   `FOREGROUND_SERVICE_MEDIA_PROCESSING` e `Service.onTimeout` per il tetto di sei ore al giorno;
 * - **Android 10–14: `dataSync`**, con `FOREGROUND_SERVICE_DATA_SYNC` (che comprende l'elaborazione di file locali);
 * - prima: nessun tipo.
 *
 * ```
 * // nel servizio di PampAI: la funzione della piattaforma, protetta dal livello di Android (minSdk 26)
 * val notification = LocalSpeechForeground.notification(this)
 * if (Build.VERSION.SDK_INT >= 29) {
 *   startForeground(LocalSpeechForeground.NotificationId, notification, LocalSpeechForeground.serviceType())
 * } else {
 *   startForeground(LocalSpeechForeground.NotificationId, notification)
 * }
 * ```
 *
 * **Perche' non `ServiceCompat.startForeground`** (R39, E-158): in `androidx.core` 1.18 `ServiceCompat$Api34Impl` applica ai
 * tipi la maschera `type & 0x40000FFF`, cioe' solo i tipi di Android 14. `mediaProcessing` (`0x2000`, Android 15) viene
 * azzerato e `startForeground` lancia `InvalidForegroundServiceTypeException` su Android 15 e dopo. `Service.startForeground(id,
 * notification, type)` della piattaforma (da Android 10, API 29) passa il tipo cosi' com'e'; prima di Android 10 non c'e'
 * tipo e basta la forma a due parametri.
 */
object LocalSpeechForeground {
  /** Il canale, silenzioso. */
  const val ChannelId: String = "fluid-local-speech"

  /** L'id della notifica del servizio. */
  const val NotificationId: Int = 0x00F8_3801

  /** Il tipo del servizio in primo piano per [sdk]. */
  fun serviceType(sdk: Int = Build.VERSION.SDK_INT): Int = when {
    sdk >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
    sdk >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    else -> 0
  }

  /** Il permesso che il manifesto dell'app deve dichiarare per [serviceType] su [sdk] (null sotto Android 14). */
  fun permission(sdk: Int = Build.VERSION.SDK_INT): String? = when {
    sdk >= 35 -> "android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING"
    sdk >= 34 -> "android.permission.FOREGROUND_SERVICE_DATA_SYNC"
    else -> null
  }

  /**
   * La notifica muta: il canale a importanza bassa (creato se manca), nessun suono e nessuna vibrazione, sempre li' finche'
   * il servizio gira. [progress] fra 0 e 1, o null per la barra senza misura; [contentIntent] il tocco (di serie apre l'app).
   */
  fun notification(
    context: Context,
    progress: Float? = null,
    title: CharSequence? = null,
    text: CharSequence? = null,
    contentIntent: PendingIntent? = null,
  ): Notification {
    ensureChannel(context)
    val launch = contentIntent ?: context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
      PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    return NotificationCompat.Builder(context, ChannelId)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle(title ?: context.getString(R.string.fluid_local_speech_title))
      .setContentText(text ?: context.getString(R.string.fluid_local_speech_text))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
      .setProgress(100, ((progress ?: 0f).coerceIn(0f, 1f) * 100f).toInt(), progress == null)
      .apply { launch?.let(::setContentIntent) }
      .build()
  }

  /** Crea il canale silenzioso, se manca. */
  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(ChannelId) != null) return
    manager.createNotificationChannel(
      NotificationChannel(ChannelId, context.getString(R.string.fluid_local_speech_channel), NotificationManager.IMPORTANCE_LOW).apply {
        description = context.getString(R.string.fluid_local_speech_channel_description)
        setSound(null, null)
        enableVibration(false)
        setShowBadge(false)
      },
    )
  }
}
