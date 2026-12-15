package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

// F8.19 · `notifiche-di-sistema`: il kit delle notifiche vere di Android (quelle dentro l'app sono `FluidNotificationHost`
// di engine-ui). Canali con parole comuni, notifiche raccolte per filo («3 nuovi voti» invece di tre sveglie), risposte
// rapide, pallino coerente, nessun passaggio sopra le modalità di concentrazione, e il riepilogo a orari scelti, **spento
// di serie**: tutto arriva subito finché l'utente non lo accende (la scheda: «un riepilogo che nasconde una cosa urgente
// è peggio di una notifica in più»). Il riferimento Apple è il Riepilogo programmato e le Full immersion di iOS.

/**
 * Come è andata una pubblicazione. Non è un `enum` (regola 3.11).
 */
class FluidNotifyResult private constructor(val name: String) {
  /** Vero se la notifica è (o sarà, al turno della porta del ritmo) a schermo. */
  val posted: Boolean get() = this == Posted

  override fun toString(): String = "FluidNotifyResult($name)"

  companion object {
    /**
     * Pubblicata, o in fila per il ritmo (al più quattro al secondo per l'app intera). La fila sta in memoria: se il
     * processo muore prima del suo turno (di solito meno di un secondo; con molte notifiche insieme qualche secondo), la
     * notifica non parte.
     */
    val Posted: FluidNotifyResult = FluidNotifyResult("posted")

    /** Messa da parte per il prossimo riepilogo, come ha scelto l'utente. */
    val InDigest: FluidNotifyResult = FluidNotifyResult("digest")

    /** Non mostrata: le notifiche dell'app sono spente (il permesso negato, o spente dall'utente). */
    val NotificationsOff: FluidNotifyResult = FluidNotifyResult("off")

    /**
     * Non mostrata: il canale è spento nelle impostazioni di Android, oppure non è dichiarato in
     * `FluidNotifyConfig.channels` (per esempio un canale tolto in un aggiornamento dell'app, arrivato da una notifica
     * push): l'app non cade.
     */
    val ChannelOff: FluidNotifyResult = FluidNotifyResult("channel-off")
  }
}

/**
 * Come l'app usa engine-notify: i suoi canali, l'icona, le parole e il gestore dei tocchi. Si passa a
 * [FluidNotify.install] dall'`Application.onCreate`, così un tocco che fa ripartire l'app trova il gestore.
 *
 * @param channels i canali dell'app, nell'ordine delle impostazioni.
 * @param smallIcon l'icona piccola della barra di stato (bianca su trasparente): di serie la campanella dell'engine. Le
 *   attività vive hanno le icone del loro genere.
 * @param color l'accento delle notifiche (l'icona e i tasti), o null; mai un fondo pieno (vietato ai Live Update).
 * @param labels le parole. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current], che Android tiene
 *   uguale a quella delle risorse dell'app), lette quando la configurazione nasce: di solito nell'`Application.onCreate`.
 * @param onEvent i tocchi dell'utente (tasti, risposte, promemoria): sul thread principale.
 * @param launchActivity l'attività da aprire al tocco di una notifica; di serie quella di avvio dell'app.
 * @param liveOnly R38 · MG-14 · se `true`, l'engine crea solo il canale Live (`fluid.live`) e non aggiunge «Promemoria»
 *   (`fluid.reminders`) né «Riepilogo» (`fluid.digest`). Di serie `false` (tutti e tre i canali dell'engine).
 * @param onEventAsync R38 · M-160 · gestore asincrono facoltativo per gli eventi delle notifiche: quando un tocco arriva
 *   in [FluidNotifyReceiver], il ricevitore tiene vivo il processo con `goAsync()` fino al completamento di questo
 *   callback (entro il timeout di sicurezza), così l'app può finire scritture asincrone su Room/clipboard a processo
 *   freddo. [onEvent] continua a girare in modo sincrono sul thread principale.
 * @param onBeforeOpenSettings R38 · M-161 · hook facoltativo invocato da `FluidNotifyCenter.open(fix)` subito prima di
 *   aprire le impostazioni di sistema (`startActivity`), così un'app con `FluidAppLock` può chiamare `allowLeaving()`.
 * @param usesLiveUpdates R39 · M-163 · falso per un'app che non pubblica mai Live Update: su Android 16+ la pagina delle
 *   impostazioni non mostra la riga «Live Update» e «Le notifiche non arrivano?» non ha il controllo «live» (il centro dice
 *   che non ci sono). Di serie `true`, come prima: la riga e il controllo compaiono su Android 16+. Non cambia ciò che
 *   `FluidLiveUpdates` pubblica.
 */
class FluidNotifyConfig(
  val channels: List<FluidNotifyChannel> = emptyList(),
  val smallIcon: Int = 0,
  val color: Int? = null,
  val labels: FluidNotifyLabels = FluidNotifyLabels.of(FluidLanguage.current),
  val onEvent: (FluidNotifyEvent) -> Unit = {},
  val launchActivity: Class<out Activity>? = null,
  val liveOnly: Boolean = false,
  val onEventAsync: (suspend (FluidNotifyEvent) -> Unit)? = null,
  val onBeforeOpenSettings: (() -> Unit)? = null,
  val usesLiveUpdates: Boolean = true,
) {
  @Deprecated("Compatibilità binaria R38 M-161", level = DeprecationLevel.HIDDEN)
  constructor(
    channels: List<FluidNotifyChannel> = emptyList(),
    smallIcon: Int = 0,
    color: Int? = null,
    labels: FluidNotifyLabels = FluidNotifyLabels.of(FluidLanguage.current),
    onEvent: (FluidNotifyEvent) -> Unit = {},
    launchActivity: Class<out Activity>? = null,
    liveOnly: Boolean = false,
    onEventAsync: (suspend (FluidNotifyEvent) -> Unit)? = null,
    onBeforeOpenSettings: (() -> Unit)? = null,
  ) : this(
    channels, smallIcon, color, labels, onEvent, launchActivity, liveOnly, onEventAsync, onBeforeOpenSettings,
    usesLiveUpdates = true,
  )

  @Deprecated("Compatibilità binaria R37", level = DeprecationLevel.HIDDEN)
  constructor(
    channels: List<FluidNotifyChannel> = emptyList(),
    smallIcon: Int = 0,
    color: Int? = null,
    labels: FluidNotifyLabels = FluidNotifyLabels.of(FluidLanguage.current),
    onEvent: (FluidNotifyEvent) -> Unit = {},
    launchActivity: Class<out Activity>? = null,
  ) : this(channels, smallIcon, color, labels, onEvent, launchActivity, liveOnly = false, onEventAsync = null, onBeforeOpenSettings = null)

  @Deprecated("Compatibilità binaria R38 MG-14", level = DeprecationLevel.HIDDEN)
  constructor(
    channels: List<FluidNotifyChannel> = emptyList(),
    smallIcon: Int = 0,
    color: Int? = null,
    labels: FluidNotifyLabels = FluidNotifyLabels.of(FluidLanguage.current),
    onEvent: (FluidNotifyEvent) -> Unit = {},
    launchActivity: Class<out Activity>? = null,
    liveOnly: Boolean = false,
  ) : this(channels, smallIcon, color, labels, onEvent, launchActivity, liveOnly = liveOnly, onEventAsync = null, onBeforeOpenSettings = null)
}

/**
 * Le notifiche dell'app: il punto d'ingresso di engine-notify. Uno per processo: [install] dall'`Application`, poi [get].
 *
 * ```kotlin
 * class App : Application() {
 *   override fun onCreate() {
 *     super.onCreate()
 *     FluidNotify.install(this, FluidNotifyConfig(channels = listOf(Voti, Circolari), onEvent = ::onNotifyEvent))
 *   }
 * }
 * FluidNotify.get(context).post(FluidNotifyMessage("voto-123", "voti", "Matematica: 8", thread = "voti"))
 * ```
 *
 * Dentro: [post] e [cancel] per le notifiche, [liveUpdates] per le attività vive, [reminders] per i promemoria, [center]
 * per le pagine di engine-ui. Il permesso delle notifiche (Android 13 e oltre) non lo chiede l'engine da solo: lo chiede
 * il tasto che ne ha bisogno, con `rememberFluidPermission(FluidPermission.Notifications, …)` di engine-ui (F8.11).
 */
class FluidNotify private constructor(context: Context, config: FluidNotifyConfig) {
  /** Il contesto dell'applicazione. */
  val context: Context = context.applicationContext

  /** La configurazione di adesso. */
  @Volatile
  var config: FluidNotifyConfig = config
    private set

  internal val handler = Handler(Looper.getMainLooper())
  internal val eventScope: CoroutineScope = CoroutineScope(SupervisorJob() + HandlerDispatcher(handler))
  internal var receiverTimeoutMs: Long = DefaultReceiverTimeoutMs
  internal val store = FluidNotifyStore(File(this.context.noBackupFilesDir, "fluid_notify.json"))
  internal var poster: FluidNotifyPoster = FluidNotifyPoster.System(this.context)
  internal val gate = FluidNotifyGate(clock = { elapsedNow() }, schedule = { delay, block -> handler.postDelayed(block, delay) })
  internal val foreground = FluidAppForeground(handler)
  private val openActions = FluidNotifyOpenActions(this.context)
  private val tidyAfterResume = Runnable { tidyConversations() }

  /** Il numero di questo processo: un tasto di una notifica di un processo morto non trova più la sua funzione. */
  internal val session: Long = Random.nextLong()

  // Gli orologi e la versione di Android: le prove li spostano.
  internal var sdk: Int = Build.VERSION.SDK_INT
  internal var elapsedNow: () -> Long = SystemClock::elapsedRealtime
  internal var wallNow: () -> Long = System::currentTimeMillis
  internal var zone: () -> ZoneId = ZoneId::systemDefault

  /** L'ultima volta che ogni filo ha suonato (`elapsedRealtime`), per la raffica. Solo sul principale. */
  private val threadAlerts = HashMap<String, Long>()

  /** I messaggi già pubblicati che aspettano ancora il loro riassunto. Solo sul principale. */
  private val digestPublished = LinkedHashMap<String, FluidNotifyMessage>()

  /**
   * Gli eventi arrivati prima che l'app installasse engine-notify (un processo fatto ripartire da un tocco, con l'install
   * in un'attività): aspettano il gestore vero invece di perdersi nel gestore vuoto di serie. Solo sul principale.
   */
  private val earlyEvents = ArrayList<FluidNotifyEvent>()

  /** Vero quando la configurazione l'ha data l'app ([install]), falso per quella di serie di [get]. */
  private var installedByApp = false

  /** R38 · M-160 · Raccoglitore dei job asincroni avviati durante il blocco corrente di [FluidNotifyReceiver]. Solo sul principale. */
  private var activeAsyncCollector: MutableList<Job>? = null

  /** Le attività vive fuori dall'app. */
  val liveUpdates: FluidLiveUpdates = FluidLiveUpdates(this)

  /** I promemoria. */
  val reminders: FluidReminders = FluidReminders(this)

  private val centerImpl = FluidNotifyCenterImpl(this)

  /** Il centro delle notifiche per le pagine di engine-ui (impostazioni, «Cosa succederà», «Le notifiche non arrivano?»). */
  val center: FluidNotifyCenter get() = centerImpl

  init {
    (this.context as? Application)?.let { foreground.attach(it) }
  }

  private fun start() {
    // Una scrittura fallita o un file rovinato si vedono in «Le notifiche non arrivano?» (R2, n. 11).
    store.onTrouble = { handler.post { centerImpl.refreshAll() } }
    ensureChannels()
    // Le conversazioni di un processo di prima senza più notifiche escono dal menu dell'icona.
    tidyConversations()
    // Le attività specchiate seguono l'app dentro e fuori; al rientro si riprova ciò che aspettava le notifiche.
    foreground.onChange = { outside ->
      liveUpdates.onOutsideChanged(outside)
      if (!outside) retryWaiting()
    }
    foreground.onResume = {
      // Il tocco con autoCancel non manda il deleteIntent. La tendina può togliere la notifica dopo il resume.
      handler.removeCallbacks(tidyAfterResume)
      handler.postDelayed(tidyAfterResume, ConversationCleanupDelayMs)
    }
    reminders.restore()
    armDigest()
    store.started()
  }

  /**
   * Le notifiche sono (forse) tornate: la pagina si rilegge ([FluidNotifyCenter.refresh]) o l'app torna in primo piano.
   * Arriva ciò che aspettava: le attività vive non pubblicate e le notifiche del riepilogo rimaste da consegnare dopo
   * averlo spento (R2, due minori). I promemoria scaduti nel frattempo no: sono persi, segnati «non mostrato» (la scelta
   * di Alessio). Sul principale.
   */
  internal fun retryWaiting() {
    if (!notificationsAllowed()) return
    liveUpdates.retryBlocked()
    val memory = store.read()
    if (!memory.digestEnabled && memory.digestQueue.isNotEmpty()) deliverDigest()
  }

  // --- i canali -------------------------------------------------------------------------------------------------------

  /** Tutti i canali: quelli dell'app, poi i canali dell'engine (solo Live con [FluidNotifyConfig.liveOnly], altrimenti Live, promemoria e riepilogo). */
  val channels: List<FluidNotifyChannel>
    get() = config.channels + if (config.liveOnly) {
      listOf(FluidLiveUpdates.channel(config.labels))
    } else {
      listOf(
        FluidLiveUpdates.channel(config.labels),
        FluidNotifyChannel(
          FluidNotifyChannel.RemindersId, config.labels.remindersChannel, config.labels.remindersChannelDescription,
          importance = FluidNotifyImportance.Urgent, digestible = false, category = NotificationCompat.CATEGORY_REMINDER,
        ),
        FluidNotifyChannel(
          FluidNotifyChannel.DigestId, config.labels.digestChannel, config.labels.digestChannelDescription,
          importance = FluidNotifyImportance.Normal, digestible = false,
        ),
      )
    }

  /** Il canale [id], o null. */
  fun channel(id: String): FluidNotifyChannel? = channels.firstOrNull { it.id == id }

  /**
   * Crea (o aggiorna nome e descrizione di) tutti i canali e i loro gruppi. Android usa l'importanza solo alla prima
   * creazione: dopo decide l'utente, e l'engine non la cambia mai.
   */
  @Synchronized
  fun ensureChannels() {
    val nm = notificationManager()
    val groups = channels.mapNotNull { it.group }.distinctBy { it.id }
    if (groups.isNotEmpty()) nm.createNotificationChannelGroups(groups.map { NotificationChannelGroup(it.id, it.name) })
    nm.createNotificationChannels(
      channels.map { channel ->
        NotificationChannel(channel.id, channel.name, channel.importance.androidImportance).apply {
          description = channel.description
          setShowBadge(channel.badge)
          channel.group?.let { group = it.id }
        }
      },
    )
  }

  @Synchronized
  private fun replaceConfig(config: FluidNotifyConfig) {
    this.config = config
    ensureChannels()
  }

  /**
   * Toglie il gruppo [id] di canali e le notifiche dei suoi canali, comprese quelle in attesa del riepilogo.
   * Si può chiamare da qualsiasi filo: la rimozione avviene sul principale. L'app esclude il gruppo dalle prossime
   * configurazioni finché l'account a cui appartiene resta fuori.
   */
  fun removeChannelGroup(id: String) = onMain {
    val nm = notificationManager()
    val onScreen = active()
    val removedIds = synchronized(this) {
      val previous = config
      val declared = previous.channels.filter { it.group?.id == id }
      val removed = (nm.notificationChannels.filter { it.group == id }.map { it.id } + declared.map { it.id }).toSet()
      nm.deleteNotificationChannelGroup(id)
      if (removed.isEmpty()) return@onMain
      if (declared.isNotEmpty()) {
        config = FluidNotifyConfig(
          channels = previous.channels.filterNot { it.group?.id == id },
          smallIcon = previous.smallIcon,
          color = previous.color,
          labels = previous.labels,
          onEvent = previous.onEvent,
          launchActivity = previous.launchActivity,
          liveOnly = previous.liveOnly,
          onEventAsync = previous.onEventAsync,
          onBeforeOpenSettings = previous.onBeforeOpenSettings,
          usesLiveUpdates = previous.usesLiveUpdates,
        )
      }
      store.update { memory ->
        memory.copy(
          digestQueue = memory.digestQueue.filterNot { it.channel in removed },
          digestChannels = memory.digestChannels - removed,
        )
      }
      removed
    }
    val notifications = onScreen.filter { it.notification.channelId in removedIds }
    notifications.forEach { poster.cancel(it.tag, it.id) }
    digestPublished.values.removeAll { it.channel in removedIds }
    notifications.mapNotNull { it.notification.group }.toSet()
      .filter { it == DigestGroup || it.startsWith(ThreadGroupPrefix) }
      .forEach(::summaryLater)
    armDigest()
    centerImpl.refreshAll()
    tidyConversations()
  }

  /** Vero se le notifiche dell'app sono accese (da Android 13: il permesso è concesso). */
  fun notificationsAllowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

  /**
   * Vero se il canale [channelId] è acceso. Un canale dichiarato che in Android non c'è (cancellato, o mai creato) si
   * ricrea: senza, Android scarterebbe la notifica in silenzio (R2). Un canale che non c'è e non è dichiarato: falso.
   */
  fun channelAllowed(channelId: String): Boolean {
    val nm = notificationManager()
    val existing = nm.getNotificationChannel(channelId)
      ?: if (channel(channelId) != null) runCatching { ensureChannels() }.let { nm.getNotificationChannel(channelId) } else null
    return existing != null && existing.importance != NotificationManager.IMPORTANCE_NONE
  }

  /** Vero se una notifica sul canale [channelId] si può mostrare adesso. */
  fun canPost(channelId: String): Boolean = notificationsAllowed() && channelAllowed(channelId)

  // --- le notifiche ---------------------------------------------------------------------------------------------------

  /**
   * Pubblica [message], o la mette nel riepilogo se l'utente l'ha chiesto per il suo canale (e non è urgente). Le
   * notifiche dello stesso filo si raccolgono; quelle che arrivano in raffica dopo la prima arrivano in silenzio.
   *
   * Un canale non dichiarato in `FluidNotifyConfig.channels` dà [FluidNotifyResult.ChannelOff] (prima faceva cadere
   * l'app). Si può chiamare da un filo qualsiasi: la notifica parte dal principale.
   */
  fun post(message: FluidNotifyMessage): FluidNotifyResult {
    val channel = channel(message.channel) ?: return FluidNotifyResult.ChannelOff
    if (!notificationsAllowed()) return FluidNotifyResult.NotificationsOff.also { blocked(channel.id) }
    if (!channelAllowed(channel.id)) return FluidNotifyResult.ChannelOff.also { blocked(channel.id) }
    val memory = store.read()
    val urgent = message.urgent ?: !channel.digestible
    if (memory.digestEnabled && !urgent && channel.digestible && channel.id in memory.digestChannels) {
      // Al più [FluidNotifyProfile.DigestQueueSize], le più recenti: Android non ne mostra di più per un'app.
      if (!enqueueDigest(message, channel)) return FluidNotifyResult.ChannelOff
      armDigest()
      centerImpl.refreshSettings()
      return FluidNotifyResult.InDigest
    }
    onMain { show(message, channel, digest = false) }
    return FluidNotifyResult.Posted
  }

  @Synchronized
  private fun enqueueDigest(message: FluidNotifyMessage, channel: FluidNotifyChannel): Boolean {
    if (!channelGroupUnchanged(channel)) return false
    store.update { memory ->
      val queue = memory.digestQueue.filterNot { it.id == message.id } + message
      memory.copy(digestQueue = queue.takeLast(FluidNotifyProfile.DigestQueueSize))
    }
    return true
  }

  private fun channelGroupUnchanged(channel: FluidNotifyChannel): Boolean =
    channel.group == null || this.channel(channel.id)?.group?.id == channel.group.id

  /**
   * Vero se il messaggio [messageId], pubblicato con [post], è a schermo adesso (R37 · FT-03): anche se è arrivato col
   * riepilogo. Falso se l'ha tolto [cancel], l'utente o Android, se aspetta ancora nel riepilogo o nella porta del ritmo,
   * e se la lettura delle notifiche a schermo fallisce. Confronta il tag esatto con cui [post] lo pubblica, senza che
   * l'app conosca il prefisso interno: un id diverso con lo stesso suffisso (`a/m1` contro `m1`) non si confonde. Parla
   * solo dei messaggi, non dei promemoria. Si può chiamare da un filo qualsiasi.
   *
   * **Risponde com'è adesso, non com'è dopo le chiamate già fatte** (R37 · FT-03, FW-14): [post] e [cancel] hanno effetto
   * nell'ordine in cui arrivano, ma [post] pubblica dal filo principale **dopo la porta del ritmo** e [cancel] ci va in
   * coda. Subito dopo un [post] la risposta può essere ancora «no» da qualsiasi filo, anche dal principale con la coda
   * vuota: la porta può rimandare l'uscita (più pubblicazioni del suo ritmo in poco tempo). Subito dopo un [cancel] da un
   * filo di sottofondo, o dal principale con altro già in coda, può essere ancora «sì»: è la risposta di prima.
   * Chi deve decidere se rimettere un avviso la chiede quando serve, non subito dopo averlo pubblicato o tolto.
   */
  fun isShowing(messageId: String): Boolean {
    val tag = MessageTagPrefix + messageId
    return runCatching { active().any { it.tag == tag && it.id == MessageNotificationId } }.getOrDefault(false)
  }

  /** Toglie la notifica [messageId] (e ricalcola il riassunto del suo filo). */
  fun cancel(messageId: String) = onMain {
    gate.cancel("msg/$messageId")
    digestPublished.remove(messageId)
    val thread = active().firstOrNull { it.tag == MessageTagPrefix + messageId }?.notification?.group
    poster.cancel(MessageTagPrefix + messageId, MessageNotificationId)
    if (store.read().digestQueue.any { it.id == messageId }) {
      store.update { it.copy(digestQueue = it.digestQueue.filterNot { q -> q.id == messageId }) }
    }
    thread?.let { summaryLater(it) }
    tidyConversations()
  }

  /**
   * Toglie tutte le notifiche del filo [thread]: quelle a schermo, anche se arrivate col riepilogo, e quelle che lo
   * aspettano ancora.
   */
  fun cancelThread(thread: String) = onMain {
    val key = ThreadGroupPrefix + thread
    gate.cancel("sum/$key")
    gate.cancelGroup(thread)
    digestPublished.values.removeAll { it.thread == thread }
    val onScreen = active()
    onScreen.filter { it.notification.group == key }.forEach { poster.cancel(it.tag, it.id) }
    // R5 · C5 (W4 Sol 1): consegnate dal riepilogo stanno nel suo gruppo, e il filo lo dicono i loro extra (anche a un
    // processo nuovo). Se ne vanno anche loro, e il riassunto del riepilogo dice solo ciò che resta.
    val fromDigest = onScreen.filter { it.notification.group == DigestGroup && it.notification.extras.getString(ExtraThread) == thread }
    fromDigest.forEach { poster.cancel(it.tag, it.id) }
    // CV-02 · Se Android o la disattivazione canale ha già tolto i figli del riepilogo prima di `cancelThread`, `fromDigest`
    // è vuoto ma il riassunto `DigestTag`/`SummaryNotificationId` resta orfano a schermo: va ripulito via `summaryLater`.
    val hasOrphanDigestSummary =
      onScreen.any { it.tag == DigestTag && it.id == SummaryNotificationId } &&
        onScreen.none { it.notification.group == DigestGroup && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }
    if (fromDigest.isNotEmpty() || hasOrphanDigestSummary) summaryLater(DigestGroup)
    store.update { it.copy(digestQueue = it.digestQueue.filterNot { q -> q.thread == thread }) }
    centerImpl.refreshSettings()
    tidyConversations()
  }

  // --- le conversazioni -----------------------------------------------------------------------------------------------
  //
  // La scelta di Alessio (R2, domanda 2, 26/11/2026): una notifica con `person` è una conversazione vera di Android. Android
  // le vuole legate a una scorciatoia dinamica di lunga vita con la `Person` (developer.android.com, «People and
  // conversations», fiducia alta): così entrano nella sezione «Conversazioni» e l'utente le può rendere prioritarie, anche
  // per Non disturbare. Le scorciatoie compaiono anche nel menu dell'icona dell'app, quindi restano poche e pulite: al più
  // `getMaxShortcutCountPerActivity` in tutto (quelle dell'app non si toccano mai; esce la conversazione usata meno di
  // recente), e una conversazione senza più notifiche a schermo esce dal menu. Esce solo la scorciatoia dinamica: la copia
  // che Android tiene per una conversazione (`removeDynamicShortcuts`, non `removeLongLivedShortcuts`) resta, così la scelta
  // «prioritaria» dell'utente non si perde fra un messaggio e l'altro.

  /** L'id di Android e la chiave della Person usano lo stesso valore. Quello nuovo ha un prefisso distinto. */
  private fun conversationId(person: String, key: String?): String {
    if (key == null) return ConversationShortcutPrefix + person.trim().lowercase()
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
    return StableConversationShortcutPrefix + Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
  }

  private fun isConversationShortcut(id: String): Boolean =
    id.startsWith(ConversationShortcutPrefix) || id.startsWith(StableConversationShortcutPrefix)

  /**
   * Pubblica, o rinfresca, la scorciatoia della conversazione con [person] prima della notifica, e ne dà l'id; null se non
   * c'è posto (il menu è pieno di scorciatoie dell'app) o se Android la rifiuta: allora la notifica resta un messaggio.
   */
  private fun conversationShortcut(id: String, person: String, sender: Person): String? = runCatching {
    val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
    if (max <= 0) return null
    tidyConversations(keep = id)
    val dynamic = ShortcutManagerCompat.getDynamicShortcuts(context)
    val ours = dynamic.filter { isConversationShortcut(it.id) }
    if (ours.none { it.id == id } && dynamic.size >= max) {
      // Il tetto: esce la conversazione usata meno di recente, mai una scorciatoia dell'app.
      val oldest = ours.minByOrNull { it.lastUsed() } ?: return null
      ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(oldest.id))
    }
    val stamp = maxOf(wallNow(), (ours.maxOfOrNull { it.lastUsed() } ?: 0L) + 1)
    val shortcut = ShortcutInfoCompat.Builder(context, id)
      .setShortLabel(person)
      .setLongLived(true)
      .setPerson(sender)
      .apply {
        val icon = sender.icon
        // Il collegamento nel launcher accetta solo bitmap o risorse. La Person può portare anche una URI.
        if (icon != null && icon.type in ShortcutIconTypes) setIcon(icon)
      }
      .setCategories(setOf(ConversationCategory))
      .setIntent(conversationIntent())
      .setExtras(PersistableBundle().apply { putLong(ExtraLastUsed, stamp) })
      .build()
    if (!ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)) return null
    id
  }.getOrNull()

  /**
   * Toglie dal menu dell'icona le conversazioni senza più notifiche a schermo (lette, tolte dall'utente o dall'app),
   * tranne [keep]. Sul principale.
   */
  internal fun tidyConversations(keep: String? = null) {
    runCatching {
      val candidates = ShortcutManagerCompat.getDynamicShortcuts(context).map { it.id }
        .filter { isConversationShortcut(it) && it != keep }
      if (candidates.isEmpty()) return@runCatching
      val live = active().mapNotNull { it.notification.shortcutId }.toSet()
      val stale = candidates.filterNot { it in live }
      if (stale.isNotEmpty()) ShortcutManagerCompat.removeDynamicShortcuts(context, stale)
    }
  }

  private fun ShortcutInfoCompat.lastUsed(): Long = extras?.getLong(ExtraLastUsed) ?: 0L

  /** Dove porta la scorciatoia dal menu dell'icona: l'app (Android vuole un'azione nell'`Intent`). */
  private fun conversationIntent(): Intent {
    val intent = config.launchActivity?.let { Intent(context, it) }
      ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
      ?: Intent().setPackage(context.packageName)
    if (intent.action == null) intent.action = Intent.ACTION_MAIN
    return intent
  }

  /**
   * Quante notifiche dell'app contano nel pallino dell'icona: quelle a schermo dei canali col pallino, messaggi e
   * promemoria (i riassunti e le attività in corso no).
   */
  fun badgeCount(): Int = active().count { sbn ->
    val n = sbn.notification
    val tag = sbn.tag.orEmpty()
    (tag.startsWith(MessageTagPrefix) || tag.startsWith(ReminderTagPrefix)) && (n.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
      channel(n.channelId)?.badge != false
  }

  /**
   * Un'attività dell'app aperta da una notifica (un tasto che apre l'app, `FluidNotifyAction.opensApp`) porta l'evento
   * nell'`Intent`: l'attività lo passa qui da `onCreate` e `onNewIntent`. Vero solo se l'azione è stata autorizzata
   * dall'engine.
   */
  fun handleIntent(intent: Intent?): Boolean {
    if (intent == null) return false
    val (proof, id, key) = try {
      Triple(
        intent.getStringExtra(FluidNotifyOpenActions.ExtraProof) ?: return false,
        intent.getStringExtra(FluidNotifyReceiver.ExtraOpenMessage) ?: return false,
        intent.getStringExtra(FluidNotifyReceiver.ExtraKey) ?: return false,
      )
    } catch (_: BadParcelableException) {
      return false
    }
    if (!openActions.accepts(id, key, proof)) return false
    intent.removeExtra(FluidNotifyOpenActions.ExtraProof)
    intent.removeExtra(FluidNotifyReceiver.ExtraOpenMessage)
    intent.removeExtra(FluidNotifyReceiver.ExtraKey)
    if (id.startsWith("reminder:")) {
      val reminderId = id.removePrefix("reminder:")
      dispatch(FluidNotifyEvent.ReminderAction(reminderId, key))
      // Eseguito: la notifica se ne va, come col tasto in sottofondo (R2).
      cancelReminderNotification(reminderId)
    } else {
      val messageId = id.removePrefix("message:")
      dispatch(FluidNotifyEvent.Action(messageId, key))
      cancel(messageId)
    }
    return true
  }

  private fun show(message: FluidNotifyMessage, channel: FluidNotifyChannel, digest: Boolean) {
    val thread = when {
      digest -> DigestGroup
      message.thread != null -> ThreadGroupPrefix + message.thread
      else -> null
    }
    gate.submit("msg/${message.id}", group = message.thread) {
      // Fra post e il turno della notifica l'app può aver tolto il gruppo del canale.
      if (!channelGroupUnchanged(channel)) return@submit
      // La raffica, decisa al turno della porta (quando le notifiche di prima sono già a schermo): dopo la prima del filo,
      // le altre entro la finestra arrivano in silenzio, raccolte. Se l'utente ha già scartato tutto il filo, la
      // notifica dopo suona di nuovo (R2).
      val alert = when {
        digest -> false
        thread == null -> true
        else -> threadAlert(thread)
      }
      digestPublished.remove(message.id)
      poster.notify(MessageTagPrefix + message.id, MessageNotificationId, buildMessage(message, channel, thread, alert))
      if (thread != null && !digest) summaryLater(thread)
    }
  }

  /** Vero se una notifica nuova del filo [thread] deve suonare; tiene [threadAlerts] corta (solo le raffiche vive). */
  private fun threadAlert(thread: String): Boolean {
    val now = elapsedNow()
    threadAlerts.entries.removeAll { now - it.value > FluidNotifyProfile.BurstWindowMs }
    val onScreen = active().any { it.notification.group == thread && it.tag?.startsWith(MessageTagPrefix) == true }
    val last = threadAlerts[thread]
    val alert = last == null || !onScreen
    if (alert) threadAlerts[thread] = now
    return alert
  }

  private fun buildMessage(message: FluidNotifyMessage, channel: FluidNotifyChannel, group: String?, alert: Boolean): Notification {
    val builder = NotificationCompat.Builder(context, channel.id)
      .setSmallIcon(smallIcon())
      .setContentTitle(message.title)
      .setContentText(message.text)
      .setWhen(message.timeMillis)
      .setShowWhen(true)
      .setAutoCancel(true)
      .setPriority(channel.importance.priority)
      .setContentIntent(openIntent(message.open, "msg:${message.id}"))
      .setCategory(channel.category ?: if (message.person != null) NotificationCompat.CATEGORY_MESSAGE else null)
    if (message.onlyAlertOnce) builder.setOnlyAlertOnce(true)
    config.color?.let { builder.setColor(it) }
    if (message.person == null || sdk < 28) {
      message.personIcon?.let { builder.setLargeIcon(it.toIcon(context)) }
    }
    if (message.person != null) {
      val me = Person.Builder().setName(config.labels.meName).build()
      val id = conversationId(message.person, message.conversationKey)
      val sender = Person.Builder().setName(message.person).setKey(id).setIcon(message.personIcon).build()
      // La conversazione vera: la scorciatoia prima della notifica, poi la notifica legata a lei (R2, domanda 2).
      conversationShortcut(id, message.person, sender)?.let { builder.setShortcutId(it) }
      // Chi la toglie avvisa l'engine: una conversazione senza più notifiche esce dal menu dell'icona.
      builder.setDeleteIntent(messagePendingIntent(FluidNotifyReceiver.ActionMessageDismissed, message.id, "", mutable = false))
      builder.setStyle(
        NotificationCompat.MessagingStyle(me).addMessage(message.text ?: message.title, message.timeMillis, sender)
          .setConversationTitle(message.title.takeIf { message.text != null }),
      )
    } else if ((message.text?.length ?: 0) > LongTextChars) {
      builder.setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
    }
    if (message.sensitive) {
      builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      builder.setPublicVersion(
        NotificationCompat.Builder(context, channel.id).setSmallIcon(smallIcon()).setContentTitle(channel.name).build(),
      )
      // Il segno per i riassunti: non devono ripetere ciò che la notifica nasconde (R2, n. 9).
      builder.addExtras(Bundle().apply { putBoolean(ExtraSensitive, true) })
    }
    // Il filo resta scritto nella notifica (R5 · C5): consegnata dal riepilogo sta nel suo gruppo, e `cancelThread` la
    // ritrova lo stesso, anche dopo un processo nuovo.
    message.thread?.let { builder.addExtras(Bundle().apply { putString(ExtraThread, it) }) }
    if (group != null) {
      builder.setGroup(group)
      // Un figlio della raffica tace: suona il primo, il riassunto non suona mai (GROUP_ALERT_CHILDREN).
      if (!alert) builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
    } else if (!alert) {
      // R6 · C2: una notifica sola che non deve suonare (il riepilogo spento consegna le attese): il gruppo «muto» di
      // Android, che lascia suonare solo un riassunto che non c'è.
      builder.setGroup(NotificationCompat.GROUP_KEY_SILENT)
      builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
      builder.setSilent(true)
    }
    message.reply?.let { reply ->
      val input = RemoteInput.Builder(ReplyKey).setLabel(reply.hint)
        .apply { if (reply.choices.isNotEmpty()) setChoices(reply.choices.toTypedArray()) }
        .build()
      builder.addAction(
        NotificationCompat.Action.Builder(0, reply.label, messagePendingIntent(FluidNotifyReceiver.ActionReply, message.id, ReplyKey, mutable = true))
          .addRemoteInput(input)
          .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
          .setShowsUserInterface(false)
          .build(),
      )
    }
    message.actions.take(if (message.reply != null) 2 else 3).forEach { action ->
      val pi = if (action.opensApp) {
        openIntent(message.open, "msg:${message.id}:${action.key}", eventId = "message:${message.id}", eventKey = action.key)
      } else {
        messagePendingIntent(FluidNotifyReceiver.ActionMessageAction, message.id, action.key, mutable = false)
      }
      builder.addAction(NotificationCompat.Action.Builder(0, action.label, pi).setShowsUserInterface(action.opensApp).build())
    }
    return builder.build()
  }

  /**
   * Il riassunto passa anche lui dalla porta del ritmo: tre messaggi in raffica ne chiedono uno solo, l'ultimo. Il gruppo
   * del riepilogo ha il suo riassunto ([refreshDigestSummary]): prima una notifica tolta dal riepilogo gliene faceva
   * pubblicare un secondo, «di filo», nello stesso gruppo (R5 · C5).
   */
  private fun summaryLater(group: String) {
    // R6 · C2: il gruppo «muto» di Android non è un filo, e non ha un riassunto.
    if (group == NotificationCompat.GROUP_KEY_SILENT) return
    gate.submit("sum/$group") { if (group == DigestGroup) refreshDigestSummary() else refreshSummary(group, alert = false) }
  }

  private fun refreshSummary(group: String, alert: Boolean) {
    val onScreen = active()
    val children = onScreen.filter {
      it.notification.group == group && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
    }
    val tag = SummaryTagPrefix + group
    if (children.isEmpty()) {
      poster.cancel(tag, SummaryNotificationId)
      return
    }
    // R38 · M-165 (Pampa Mail F6.6 C2 · CRITICO): non cancellare mai il riassunto sul passaggio 2 -> 1 perché Android
    // esegue il cascade-delete del figlio superstite. Se il riassunto non è ancora a schermo con 1 solo figlio non si
    // pubblica; se invece è già attivo lo si aggiorna in silenzio finché `children.isEmpty()` (coerente con
    // `refreshDigestSummary`).
    val summaryActive = onScreen.any { it.tag == tag && it.id == SummaryNotificationId }
    if (children.size == 1 && !summaryActive) {
      return
    }
    val effectiveAlert = if (children.size == 1) false else alert
    val newest = children.maxByOrNull { it.notification.`when` }!!.notification
    val channel = channel(newest.channelId) ?: return
    val style = NotificationCompat.InboxStyle()
    children.sortedByDescending { it.notification.`when` }.take(InboxLines).forEach { sbn -> style.addLine(summaryLine(sbn.notification)) }
    val summary = channel.summary(children.size)
    style.setBigContentTitle(summary)
    val builder = NotificationCompat.Builder(context, channel.id)
      .setSmallIcon(smallIcon())
      .setContentTitle(summary)
      .setContentText(if (newest.isSensitive()) publicTitle(newest) else newest.extras.getCharSequence(NotificationCompat.EXTRA_TITLE))
      .setStyle(style)
      .setGroup(group)
      .setGroupSummary(true)
      .setGroupAlertBehavior(if (effectiveAlert) NotificationCompat.GROUP_ALERT_SUMMARY else NotificationCompat.GROUP_ALERT_CHILDREN)
      .setOnlyAlertOnce(!effectiveAlert)
      .setAutoCancel(true)
      .setNumber(children.size)
      .setPriority(channel.importance.priority)
      .setCategory(channel.category)
      .setContentIntent(openIntent(null, "sum:$group"))
    config.color?.let { builder.setColor(it) }
    if (children.any { it.notification.isSensitive() }) protect(builder, channel.id, channel.name, children.size)
    poster.notify(tag, SummaryNotificationId, builder.build())
  }

  // R2 (review `muse-f8-prime`, n. 9): un riassunto non ripete ciò che una notifica sensibile nasconde a telefono
  // bloccato. Le sue righe portano la versione pubblica di quella notifica (il nome del canale), e il riassunto ha la sua
  // versione pubblica, senza contenuto: vale anche se l'utente nasconde i contenuti di un canale solo.

  private fun Notification.isSensitive(): Boolean = extras.getBoolean(ExtraSensitive)

  /** Il titolo pubblico di una notifica sensibile: il nome del suo canale, come la sua versione pubblica. */
  private fun publicTitle(notification: Notification): String =
    channel(notification.channelId)?.name ?: config.labels.digestChannel

  private fun summaryLine(notification: Notification): CharSequence {
    if (notification.isSensitive()) return publicTitle(notification)
    val extras = notification.extras
    return listOfNotNull(extras.getCharSequence(NotificationCompat.EXTRA_TITLE), extras.getCharSequence(NotificationCompat.EXTRA_TEXT))
      .joinToString(" · ")
  }

  private fun protect(builder: NotificationCompat.Builder, channelId: String, title: String, count: Int) {
    builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    builder.setPublicVersion(
      NotificationCompat.Builder(context, channelId).setSmallIcon(smallIcon()).setContentTitle(title).setNumber(count).build(),
    )
  }

  // --- il riepilogo ---------------------------------------------------------------------------------------------------

  /**
   * Il riepilogo è suonato: le notifiche messe da parte arrivano raccolte, con un riassunto che suona una volta.
   *
   * Dalla coda esce solo ciò che è stato pubblicato davvero, una notifica alla volta, al turno della porta del ritmo (R2,
   * review `muse-f8-prime`, n. 12: prima la coda si svuotava subito, e con le notifiche spente, o col processo morto a
   * metà, le attese erano perse). Con le notifiche (o il canale) spente restano in coda per il riepilogo dopo; una
   * notifica di un canale che l'app non dichiara più si toglie, perché non potrebbe uscire mai. Col riepilogo spento
   * conta solo il canale del messaggio, non quello del riepilogo (R5 · C5).
   *
   * **Col riepilogo spento** (R6 · C2, review R6 W2 Sol 4) ciò che aspettava esce in silenzio, ognuno nel suo filo come una
   * notifica qualunque, e **senza** il riassunto «Riepilogo · N notifiche»: prima, col canale Android «Riepilogo» acceso,
   * il riassunto arrivava lo stesso e poteva suonare. Lo stato del riepilogo si legge al turno di ogni pubblicazione, non
   * quando la consegna parte: spento a metà giro, il riassunto non esce.
   */
  internal fun deliverDigest() = onMain {
    val queue = store.read().digestQueue.filter { channel(it.channel) != null }
    store.update { memory -> memory.copy(digestQueue = memory.digestQueue.filter { channel(it.channel) != null }) }
    armDigest()
    centerImpl.refreshSettings()
    if (queue.isEmpty() || !notificationsAllowed()) return@onMain
    val ready = queue.filter { channelAllowed(it.channel) }
    if (ready.isEmpty()) return@onMain
    // Una nuova richiesta rimette il riassunto in fondo, dietro anche ai messaggi aggiunti alla coda.
    gate.cancel("digest")
    ready.forEach { message ->
      val channel = channel(message.channel) ?: return@forEach
      gate.submit("msg/${message.id}", group = message.thread) {
        // Col riepilogo acceso aspetta anche il canale «Riepilogo» (Muse A). Spento, quel canale non conta più (R5 · C5,
        // W4 Sol 2): ciò che aspettava esce sul canale del messaggio, in silenzio, invece di restare in coda per sempre.
        val digestOn = store.read().digestEnabled
        if (!channelGroupUnchanged(channel) || !canPost(channel.id)) return@submit
        if (digestOn && !channelAllowed(FluidNotifyChannel.DigestId)) return@submit
        if (digestOn) {
          poster.notify(MessageTagPrefix + message.id, MessageNotificationId, buildMessage(message, channel, DigestGroup, alert = false))
          digestPublished[message.id] = message
        } else {
          // R6 · C2: spento, niente gruppo del riepilogo e niente suo riassunto. Esce nel suo filo (che ha il suo riassunto,
          // muto) o da sola, e in silenzio: arriva tardi, e la persona ha appena tolto il riepilogo.
          val thread = message.thread?.let { ThreadGroupPrefix + it }
          poster.notify(MessageTagPrefix + message.id, MessageNotificationId, buildMessage(message, channel, thread, alert = false))
          if (thread != null) summaryLater(thread)
        }
        // Uscita: via dalla coda (solo questa versione: una più nuova con lo stesso id arrivata nel frattempo resta).
        store.update { memory -> memory.copy(digestQueue = memory.digestQueue.filterNot { it == message }) }
      }
    }
    gate.submit("digest") {
      val shown = digestPublished.values.toList()
      digestPublished.clear()
      // R6 · C2: il riassunto solo se il riepilogo è ancora acceso adesso, non solo il suo canale Android.
      if (shown.isNotEmpty() && store.read().digestEnabled && canPost(FluidNotifyChannel.DigestId)) showDigestSummary(shown)
      // L'allarme serve ancora se qualcosa è rimasto in coda o è arrivato nel frattempo.
      armDigest()
      centerImpl.refreshSettings()
    }
  }

  private fun showDigestSummary(shown: List<FluidNotifyMessage>) {
    fun channelName(message: FluidNotifyMessage) = channel(message.channel)?.name ?: config.labels.digestChannel
    val lines = shown.takeLast(InboxLines).reversed().map { message ->
      if (message.sensitive) channelName(message) else listOfNotNull(message.title, message.text).joinToString(" · ")
    }
    val last = shown.last()
    postDigestSummary(lines, shown.size, if (last.sensitive) channelName(last) else last.title, shown.any { it.sensitive }, alert = true)
  }

  /**
   * R5 · C5 (W4 Sol 1): il riassunto del riepilogo già consegnato, dopo che una sua notifica se n'è andata (`cancel`,
   * `cancelThread`, un tasto, una risposta): dice le notifiche ancora a schermo, senza suonare, e senza più notifiche se
   * ne va. Non nasce se non c'era (l'utente l'ha tolto, o il suo canale era spento); se il giro del riepilogo deve ancora
   * pubblicare il suo, lo fa lui. Sul principale, al turno della porta del ritmo.
   */
  private fun refreshDigestSummary() {
    if (gate.isWaiting("digest")) return
    val onScreen = active()
    if (onScreen.none { it.tag == DigestTag && it.id == SummaryNotificationId }) return
    val children = onScreen.filter {
      it.notification.group == DigestGroup && (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
    }.map { it.notification }.sortedByDescending { it.`when` }
    if (children.isEmpty()) {
      poster.cancel(DigestTag, SummaryNotificationId)
      return
    }
    val newest = children.first()
    val text = if (newest.isSensitive()) publicTitle(newest) else newest.extras.getCharSequence(NotificationCompat.EXTRA_TITLE)
    postDigestSummary(children.take(InboxLines).map { summaryLine(it) }, children.size, text, children.any { it.isSensitive() }, alert = false)
  }

  /** Pubblica il riassunto del riepilogo: [lines] dalla più recente; suona una volta solo se [alert]. */
  private fun postDigestSummary(lines: List<CharSequence>, count: Int, text: CharSequence?, sensitive: Boolean, alert: Boolean) {
    val style = NotificationCompat.InboxStyle()
    lines.forEach { style.addLine(it) }
    val title = config.labels.digestTitle(count)
    val builder = NotificationCompat.Builder(context, FluidNotifyChannel.DigestId)
      .setSmallIcon(smallIcon())
      .setContentTitle(title)
      .setContentText(text)
      .setStyle(style.setBigContentTitle(title))
      .setGroup(DigestGroup)
      .setGroupSummary(true)
      .setGroupAlertBehavior(if (alert) NotificationCompat.GROUP_ALERT_SUMMARY else NotificationCompat.GROUP_ALERT_CHILDREN)
      .setOnlyAlertOnce(!alert)
      .setAutoCancel(true)
      .setContentIntent(openIntent(null, "digest"))
    if (sensitive) protect(builder, FluidNotifyChannel.DigestId, config.labels.digestChannel, count)
    poster.notify(DigestTag, SummaryNotificationId, builder.build())
  }

  /** Arma (o toglie) l'allarme del prossimo riepilogo. */
  internal fun armDigest() {
    val memory = store.read()
    val am = context.getSystemService(AlarmManager::class.java)
    val pi = PendingIntent.getBroadcast(
      context, 0,
      Intent(FluidNotifyReceiver.ActionDigest).setClass(context, FluidNotifyReceiver::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    if (!memory.digestEnabled || memory.digestQueue.isEmpty()) {
      am.cancel(pi)
    } else {
      val next = fluidDigestNext(memory.digestTimes, wallNow(), zone())
      am.setWindow(AlarmManager.RTC_WAKEUP, next, FluidNotifyProfile.InexactWindowMs, pi)
    }
    updateRestoreReceiver()
  }

  // --- i promemoria ---------------------------------------------------------------------------------------------------

  /**
   * Mostra il promemoria (al turno della porta del ritmo, sempre sul principale: `schedule` e `restore` si possono
   * chiamare da un filo di sottofondo, R2 n. 13) e dice a [outcome] com'è andata, **quando si sa**, sul principale: vero
   * appena la notifica esce; falso se non si può mostrare (le notifiche o il canale spenti, adesso o al turno), e allora
   * il promemoria è perso (R2 n. 7). Se il promemoria è tolto mentre aspetta, non esce e [outcome] non arriva (R4).
   */
  internal fun showReminder(reminder: FluidStoredReminder, scheduledMillis: Long, outcome: (shown: Boolean) -> Unit) = onMain {
    val content = reminder.content
    val channelId = content.channel?.takeIf { channel(it) != null } ?: FluidNotifyChannel.RemindersId
    val channel = channel(channelId)
    val gateKey = "reminder/${reminder.id}"
    if (channel == null || !canPost(channelId)) {
      // Niente turno da aspettare (e un turno chiesto prima non serve più): si sa subito.
      gate.cancel(gateKey)
      if (channel != null) blocked(channelId)
      outcome(false)
      return@onMain
    }
    val builder = NotificationCompat.Builder(context, channelId)
      .setSmallIcon(config.smallIcon.takeIf { it != 0 } ?: R.drawable.fluid_notify_reminder)
      .setContentTitle(content.title)
      .setContentText(content.text)
      .setWhen(scheduledMillis)
      .setShowWhen(true)
      .setAutoCancel(true)
      .setCategory(channel.category ?: NotificationCompat.CATEGORY_REMINDER)
      .setPriority(channel.importance.priority)
      .setContentIntent(openIntent(content.open, "reminder:${reminder.id}"))
    config.color?.let { builder.setColor(it) }
    content.thread?.let { builder.setGroup(ThreadGroupPrefix + it) }
    content.actions.take(3).forEach { action ->
      val pi = if (action.opensApp) {
        openIntent(content.open, "reminder:${reminder.id}:${action.key}", eventId = "reminder:${reminder.id}", eventKey = action.key)
      } else {
        messagePendingIntent(FluidNotifyReceiver.ActionReminderAction, reminder.id, action.key, mutable = false)
      }
      builder.addAction(NotificationCompat.Action.Builder(0, action.label, pi).build())
    }
    val tag = ReminderTagPrefix + reminder.id
    val notification = builder.build()
    gate.submit(gateKey) {
      // Al turno: il promemoria può essere stato tolto, e il canale spento, mentre aspettava.
      if (store.read().reminders.none { it.id == reminder.id }) return@submit
      val shown = canPost(channelId)
      if (shown) poster.notify(tag, ReminderNotificationId, notification) else blocked(channelId)
      outcome(shown)
    }
  }

  internal fun cancelReminderNotification(id: String) = onMain {
    gate.cancel("reminder/$id")
    poster.cancel(ReminderTagPrefix + id, ReminderNotificationId)
  }

  internal fun remindersChanged() {
    updateRestoreReceiver()
    centerImpl.refreshReminders()
  }

  private fun updateRestoreReceiver() {
    val memory = store.read()
    fluidSetRestoreReceiver(context, memory.reminders.isNotEmpty() || (memory.digestEnabled && memory.digestQueue.isNotEmpty()))
  }

  // --- gli eventi e i tocchi ------------------------------------------------------------------------------------------

  internal fun dispatch(event: FluidNotifyEvent) = onMain {
    if (installedByApp) {
      val cfg = config
      cfg.onEvent(event)
      cfg.onEventAsync?.let { asyncHandler ->
        val job = launchEventAsync(asyncHandler, event)
        activeAsyncCollector?.add(job)
      }
    } else if (earlyEvents.size < MaxEarlyEvents) {
      // L'app non ha ancora installato engine-notify: l'evento aspetta il suo gestore (R2).
      earlyEvents += event
    }
  }

  /**
   * R38 · M-160 · Esegue [block] sul thread principale raccogliendo eventuali job [FluidNotifyConfig.onEventAsync]
   * avviati durante il blocco; chiama [onDone] solo quando tutti i job asincroni hanno terminato (anche con errore).
   */
  internal fun runWithAsyncEvents(block: () -> Unit, onDone: () -> Unit): List<Job> {
    val jobs = ArrayList<Job>()
    val previous = activeAsyncCollector
    activeAsyncCollector = jobs
    try {
      block()
    } finally {
      activeAsyncCollector = previous
    }
    val pendingJobs = jobs.filter { !it.isCompleted }
    if (pendingJobs.isEmpty()) {
      onDone()
    } else {
      val remaining = AtomicInteger(pendingJobs.size)
      pendingJobs.forEach { job ->
        job.invokeOnCompletion {
          if (remaining.decrementAndGet() == 0) onDone()
        }
      }
    }
    return jobs
  }

  private fun launchEventAsync(asyncHandler: suspend (FluidNotifyEvent) -> Unit, event: FluidNotifyEvent): Job =
    eventScope.launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        asyncHandler(event)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        // Un errore nel gestore asincrono dell'app non deve bloccare pending.finish() né chiudere lo scope.
      }
    }

  /** L'app ha installato engine-notify: gli eventi arrivati prima vanno al suo gestore (sincrono e asincrono). */
  private fun installedNow() = onMain {
    installedByApp = true
    val early = earlyEvents.toList()
    earlyEvents.clear()
    val cfg = config
    early.forEach { cfg.onEvent(it) }
    val asyncHandler = cfg.onEventAsync
    if (asyncHandler != null && early.isNotEmpty()) {
      val job = eventScope.launch(start = CoroutineStart.UNDISPATCHED) {
        for (event in early) {
          try {
            asyncHandler(event)
          } catch (e: CancellationException) {
            throw e
          } catch (_: Throwable) {
            // Ogni evento precoce è isolato: un errore non salta i successivi.
          }
        }
      }
      activeAsyncCollector?.add(job)
    }
  }

  internal fun onMessageAction(id: String, key: String) {
    dispatch(FluidNotifyEvent.Action(id, key))
    cancel(id)
  }

  internal fun onReply(id: String, text: String) {
    dispatch(FluidNotifyEvent.Reply(id, text))
    // Dopo una risposta la notifica se ne va, come su iOS: altrimenti Android la lascia con la rotella che gira.
    cancel(id)
  }

  /** Un tentativo di pubblicare con le notifiche spente: il centro lo rilegge (la pagina «Le notifiche non arrivano?»). */
  internal fun blocked(channelId: String) {
    centerImpl.refreshAll()
  }

  // --- gli intent -----------------------------------------------------------------------------------------------------

  /**
   * L'apertura al tocco: l'indirizzo [open] dentro l'app (`ACTION_VIEW` col pacchetto dell'app), o l'attività di avvio.
   * Un indirizzo `http`/`https` che nessuna attività dell'app apre va al browser al tocco del corpo. I tasti che aprono
   * l'app usano invece un'attività del suo pacchetto e portano [eventId] e [eventKey] fino a [handleIntent].
   * [unique] distingue i `PendingIntent` del corpo della notifica.
   */
  internal fun openIntent(open: String?, unique: String, eventId: String? = null, eventKey: String? = null): PendingIntent {
    val inApp = open?.let { address ->
      val view = Intent(Intent.ACTION_VIEW, Uri.parse(address)).setPackage(context.packageName)
      val target = runCatching {
        context.packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
      }.getOrNull()
      target?.takeIf { it.packageName == context.packageName }?.let {
        view.setComponent(ComponentName(it.packageName, it.name))
      }
    }
    val web = open?.takeIf { inApp == null && (it.startsWith("https://") || it.startsWith("http://")) }
    val actionIdentity = if (eventId != null && eventKey != null) "action:${eventId.length}:$eventId$eventKey" else null
    val intent = when {
      inApp != null -> inApp
      web != null && actionIdentity == null -> Intent(Intent.ACTION_VIEW, Uri.parse(web))
      config.launchActivity != null -> Intent(context, config.launchActivity)
      else -> context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val identity = actionIdentity ?: unique
    if (Build.VERSION.SDK_INT >= 29) {
      intent.identifier = identity
    } else if (intent.component != null) {
      // Su Android 8 e 9 non c'è Intent.identifier. Una categoria distingue gli intent espliciti senza cambiare l'URI.
      intent.addCategory("${context.packageName}.fluid.notify.$identity")
    }
    if (eventId != null && eventKey != null && intent.component?.packageName == context.packageName) {
      intent.putExtra(FluidNotifyReceiver.ExtraOpenMessage, eventId)
      intent.putExtra(FluidNotifyReceiver.ExtraKey, eventKey)
      intent.putExtra(FluidNotifyOpenActions.ExtraProof, openActions.sign(eventId, eventKey))
    }
    return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  }

  private fun messagePendingIntent(action: String, id: String, key: String, mutable: Boolean): PendingIntent {
    val intent = Intent(action).setClass(context, FluidNotifyReceiver::class.java)
      .setData(Uri.parse("fluid-notify://msg/" + Uri.encode(id) + "/" + Uri.encode(key)))
      .putExtra(FluidNotifyReceiver.ExtraId, id)
      .putExtra(FluidNotifyReceiver.ExtraKey, key)
    // La risposta rapida vuole un PendingIntent mutabile: Android ci scrive dentro il testo.
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
    return PendingIntent.getBroadcast(context, 0, intent, flags)
  }

  // --- servizi --------------------------------------------------------------------------------------------------------

  internal fun notificationManager(): NotificationManager = context.getSystemService(NotificationManager::class.java)

  internal fun active(): List<StatusBarNotification> = poster.active()

  private fun smallIcon(): Int = config.smallIcon.takeIf { it != 0 } ?: R.drawable.fluid_notify_reminder

  /** Quanti blocchi di [onMain] aspettano nella coda del thread principale (R37 · FW-14). */
  private val queuedOnMain = AtomicInteger(0)

  /** Quanti blocchi di [onMain] stanno eseguendo adesso sul principale, uno dentro l'altro. Lo tocca solo il principale. */
  private var runningOnMain = 0

  /**
   * Esegue [block] sul thread principale, **nell'ordine in cui le chiamate arrivano** (R37 · FW-14): se una chiamata è
   * già tornata quando parte la seguente, il suo blocco esegue per primo. Da un altro filo il blocco va in coda sul
   * principale. Dal principale va **subito** se in coda non c'è niente, e anche dentro un altro blocco (una chiamata
   * annidata resta quella di sempre); se invece in coda c'è altro, messo da un altro filo, si accoda dietro. Prima, dal
   * principale, partiva sempre subito e scavalcava ciò che un filo di sottofondo aveva appena chiesto: una `publish` dal
   * sottofondo seguita da una `remove` dal principale lasciava la notifica a schermo, orfana.
   */
  internal fun onMain(block: () -> Unit) {
    val onMainThread = Looper.myLooper() == Looper.getMainLooper()
    if (onMainThread && (runningOnMain > 0 || queuedOnMain.get() == 0)) {
      runOnMain(block)
      return
    }
    // Il conto sale prima di mettere in coda: chi arriva dopo, anche dal principale, lo vede.
    queuedOnMain.incrementAndGet()
    val posted = handler.post {
      queuedOnMain.decrementAndGet()
      runOnMain(block)
    }
    if (!posted) queuedOnMain.decrementAndGet()
  }

  private fun runOnMain(block: () -> Unit) {
    runningOnMain++
    try {
      block()
    } finally {
      runningOnMain--
    }
  }

  companion object {
    internal const val MessageTagPrefix = "fluid.msg/"
    internal const val SummaryTagPrefix = "fluid.sum/"
    internal const val ReminderTagPrefix = "fluid.rem/"
    internal const val ThreadGroupPrefix = "fluid.thread/"
    internal const val DigestGroup = "fluid.digest"
    internal const val DigestTag = "fluid.digest/summary"
    internal const val MessageNotificationId = 0x5F1E
    internal const val SummaryNotificationId = 0x5F1F
    internal const val ReminderNotificationId = 0x5F20
    internal const val ReplyKey = "fluid.reply"
    /** Il segno, negli extra di una notifica dell'engine, che il suo contenuto è sensibile (per i riassunti). */
    internal const val ExtraSensitive = "fluid.sensitive"
    /** Negli extra di una notifica dell'engine: il suo filo, anche quando sta nel gruppo del riepilogo (R5 · C5). */
    internal const val ExtraThread = "fluid.thread"
    /** Il prefisso delle scorciatoie delle conversazioni dell'engine: le altre sono dell'app, e non si toccano. */
    internal const val ConversationShortcutPrefix = "fluid.person/"
    private const val StableConversationShortcutPrefix = "fluid.conversation/"
    private val ShortcutIconTypes = setOf(IconCompat.TYPE_BITMAP, IconCompat.TYPE_ADAPTIVE_BITMAP, IconCompat.TYPE_RESOURCE)
    /** Negli extra di una scorciatoia di conversazione: quando l'ha usata l'ultima notifica (per il tetto). */
    private const val ExtraLastUsed = "fluid.lastUsed"
    /** `ShortcutInfo.SHORTCUT_CATEGORY_CONVERSATION`. */
    private const val ConversationCategory = "android.shortcut.conversation"
    private const val ConversationCleanupDelayMs = 700L
    private const val LongTextChars = 60
    private const val InboxLines = 5

    /** Quanti eventi aspettano al più l'install dell'app: un'app che non installa mai non accumula senza fine. */
    private const val MaxEarlyEvents = 32
    /** R38 · M-160 · Timeout di sicurezza per `goAsync()` in [FluidNotifyReceiver] (Android ANR scatta a ~10 s). */
    internal const val DefaultReceiverTimeoutMs = 8_000L

    @Volatile
    private var instance: FluidNotify? = null

    /**
     * Installa engine-notify con [config] (dall'`Application.onCreate`): crea i canali, rimette promemoria e riepilogo, e
     * comincia a seguire l'app dentro e fuori. Una seconda chiamata cambia la configurazione.
     */
    @JvmStatic
    fun install(context: Context, config: FluidNotifyConfig): FluidNotify = install(context, config, byApp = true)

    private fun install(context: Context, config: FluidNotifyConfig, byApp: Boolean): FluidNotify = synchronized(this) {
      val current = instance
      // Un'Application nuova vuol dire un processo nuovo (nelle prove Robolectric, una prova nuova): si riparte da capo.
      if (current != null && current.context !== context.applicationContext) reset()
      if (current != null && instance != null) {
        current.replaceConfig(config)
        if (byApp) current.installedNow()
        return current
      }
      FluidNotify(context, config).also {
        instance = it
        it.installedByApp = byApp
        it.start()
      }
    }

    /**
     * engine-notify dell'app; se l'app non l'ha installato, con la configurazione di serie. Un tocco arrivato prima
     * dell'[install] (un processo fatto ripartire da una notifica, con l'install in un'attività) aspetta l'install: il
     * suo evento arriva allora al gestore dell'app, invece di perdersi.
     */
    @JvmStatic
    fun get(context: Context): FluidNotify {
      val current = instance
      if (current != null && current.context === context.applicationContext) return current
      // F8.53 · Senza l'install dell'app le parole di serie vengono dalla lingua di [context].
      val config = current?.config ?: FluidNotifyConfig(labels = FluidNotifyLabels.of(FluidLanguage.of(context)))
      return install(context, config, byApp = current?.installedByApp ?: false)
    }

    internal fun peek(): FluidNotify? = instance

    internal fun reset() {
      instance?.let {
        it.eventScope.cancel()
        it.handler.removeCallbacksAndMessages(null)
        // Le scritture già chieste finiscono su disco: il «processo nuovo» delle prove le ritrova.
        it.store.flush()
      }
      instance = null
    }
  }
}

/**
 * Il prossimo istante del riepilogo dopo [nowMillis]: il primo orario della lista ([times], minuti dalla mezzanotte) che
 * viene dopo, oggi o domani, nella [zone]. Pura.
 */
internal fun fluidDigestNext(times: List<Int>, nowMillis: Long, zone: ZoneId): Long {
  val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
  val sorted = times.map { it.coerceIn(0, 24 * 60 - 1) }.distinct().sorted().ifEmpty { listOf(18 * 60) }
  for (dayOffset in 0..1) {
    val day = now.toLocalDate().plusDays(dayOffset.toLong())
    for (minutes in sorted) {
      val at = java.time.ZonedDateTime.of(day, java.time.LocalTime.of(minutes / 60, minutes % 60), zone)
      if (at.toInstant().toEpochMilli() > nowMillis) return at.toInstant().toEpochMilli()
    }
  }
  return nowMillis + 24L * 60 * 60 * 1000
}

/** Dove l'engine pubblica: il NotificationManager vero, o uno finto nelle prove. */
internal interface FluidNotifyPoster {
  fun notify(tag: String?, id: Int, notification: Notification)
  fun cancel(tag: String?, id: Int)
  fun active(): List<StatusBarNotification>

  class System(private val context: Context) : FluidNotifyPoster {
    private val manager: NotificationManager get() = context.getSystemService(NotificationManager::class.java)

    /** Quante pubblicazioni: per le prove del ritmo. */
    var count: Int = 0
      private set

    override fun notify(tag: String?, id: Int, notification: Notification) {
      count++
      runCatching { manager.notify(tag, id, notification) }
    }

    override fun cancel(tag: String?, id: Int) {
      runCatching { manager.cancel(tag, id) }
    }

    override fun active(): List<StatusBarNotification> =
      runCatching { manager.activeNotifications.toList() }.getOrDefault(emptyList())
  }
}

/** Dispatcher sul [Handler] principale dell'engine senza dipendere da `kotlinx-coroutines-android`. */
private class HandlerDispatcher(private val handler: Handler) : CoroutineDispatcher() {
  override fun dispatch(context: CoroutineContext, block: Runnable) {
    if (!handler.post(block)) {
      Dispatchers.IO.dispatch(context, block)
    }
  }
}

/** I ganci delle prove, usati da `FluidNotifyTesting`. */
internal object FluidNotifyTestHooks {
  fun reset() = FluidNotify.reset()

  fun setOutside(notify: FluidNotify, outside: Boolean) = notify.foreground.force(outside)

  fun postCount(notify: FluidNotify): Int = notify.gate.posted
}
