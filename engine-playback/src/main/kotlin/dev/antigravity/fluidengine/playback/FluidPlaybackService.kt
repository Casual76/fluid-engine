package dev.antigravity.fluidengine.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Il **servizio di riproduzione** di `engine-playback` (F8.13): un `MediaSessionService` di Media3 con un ExoPlayer, già
 * dichiarato nel manifesto del modulo. L'app non lo avvia mai a mano: lo avvia [FluidPlaybackController] collegandosi, e
 * il sistema (la notifica, la schermata di blocco, i tasti delle cuffie, l'orologio, l'auto) attraverso la sessione.
 *
 * Quello che fa da solo:
 *  - **la notifica e la schermata di blocco** con Play, e meno e più 15 secondi ai lati (le icone di Media3), e il tocco
 *    che riapre l'app ([FluidPlaybackConfig.sessionActivity]);
 *  - **la cuffia che si stacca** mette in pausa (`AUDIO_BECOMING_NOISY`), e così **una chiamata** o un'altra app che
 *    suona (il fuoco audio, che il parlato cede mettendosi in pausa);
 *  - **la velocità** (dal controllo) e **il salto dei silenzi** ([FluidPlayback.CommandSkipSilence], il «Salta silenzi» di
 *    Memo Vocali, fatto dal lettore senza toccare il file);
 *  - **il timer di spegnimento** ([FluidPlayback.CommandSleepTimer]): fra tot minuti, o a fine elemento;
 *  - **la coda ricordata**: l'elenco, l'elemento e il punto si salvano mentre si ascolta e a ogni cambio della coda (anche
 *    da fermi), e tornano alla ripresa di sistema (Play sulle cuffie con l'app chiusa) e all'avvio, fermi
 *    ([FluidPlaybackConfig.restoreOnStart]): niente che suona da solo. Una coda svuotata si dimentica. L'elenco si
 *    scrive solo quando cambia, fuori dal filo principale; ogni 5 secondi, a ogni salto e a ogni cambio di elemento
 *    solo l'elemento e il punto (R4: prima il JSON di tutta la coda, sul filo principale, a ogni salvataggio).
 *
 * **Chi si collega** (R1, 26 novembre 2026). Il servizio è esportato perché lo trovino il sistema, l'orologio e l'auto,
 * ma non risponde a tutti allo stesso modo:
 *  - **l'app stessa** (il suo uid: l'interfaccia col suo controllo, la notifica di Media3) ha tutto, la coda e i comandi
 *    dell'engine compresi;
 *  - **il sistema e chi ha il permesso di comandare i media** (la tendina, la schermata di blocco, il Bluetooth, chi
 *    ascolta le notifiche come l'app dell'orologio, Android Auto) vede il titolo e comanda l'ascolto (Play, i salti, la
 *    velocità), ma non cambia la coda e non manda i comandi dell'engine;
 *  - **le altre app** non si collegano: niente titoli dei memo, niente comandi.
 *
 * **Quando esce dal primo piano** (F8.60, la richiesta E-41 di Pampa Archive). Mentre suona il servizio sta in primo
 * piano con la notifica, come vuole Android per la musica in sottofondo. Poi:
 *  - **a coda finita** (l'ultimo elemento arrivato in fondo) **e dopo Stop** ([FluidPlaybackController.stop], il tasto
 *    Stop delle cuffie o dell'auto) esce **subito** dal primo piano, toglie la notifica e si ferma: il sistema può
 *    chiudere l'app quando vuole. La coda e il punto restano ricordati, e Play (nell'app, o dalle cuffie con la ripresa
 *    di sistema) riparte da lì. Prima restava in primo piano per i 10 minuti di serie di Media3 dalla 1.6
 *    (`MediaSessionService.DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS`), e intanto `am kill` non chiudeva l'app;
 *  - **in pausa** fa quello che decide Media3: dalla 1.6 resta in primo piano fino a 10 minuti, così Play nella notifica
 *    o sulle cuffie riprende anche con l'app in secondo piano (da Android 12 un servizio fuori dal primo piano non ci
 *    può tornare da solo); con la 1.5.1 esce subito dal primo piano e la notifica resta, da togliere col dito.
 *
 * **Un avvio tardivo di Media3 dopo Stop** (R39, E-159). Con la 1.11.1 Media3 può richiamare `startForegroundService` dopo
 * che il servizio si è fermato da sé: lo trova avviato, fuori dal primo piano e senza clienti. Con l'ascolto già chiuso e
 * per il solo intento che il gestore delle notifiche manda a sé, [onStartCommand] ferma il servizio come
 * `MediaSessionService.stopSelfSafely()` (primo piano con una notifica muta, poi fuori, poi `stopSelf`): niente
 * `ForegroundServiceDidNotStartInTimeException` su Android 12+. Un tasto delle cuffie o un'azione della notifica non
 * cambiano.
 *
 * Media3 1.5.1 crede al nome del pacchetto che un controllo dice di avere (e da quel nome decide «fidato»): qui il nome
 * deve essere di chi chiama.
 *
 * Android Auto mostra solo le app passate dalla sua revisione (o col modo sviluppatore): la sessione è quella giusta, ma
 * l'app nell'auto va chiesta a Google, quando servirà.
 */
@OptIn(UnstableApi::class)
open class FluidPlaybackService : MediaSessionService() {

  /** La sessione, finché il servizio vive. Per le prove e per chi estende il servizio. */
  var session: MediaSession? = null
    private set

  /** Il lettore, finché il servizio vive. */
  val player: ExoPlayer? get() = session?.player as? ExoPlayer

  /** Le risposte della sessione (per le prove). */
  internal val callback = FluidPlaybackCallback()

  private lateinit var store: FluidPlaybackStore

  /**
   * R4 · La coda dell'ultimo salvataggio (solo dal filo principale): finché il lettore ha la stessa, si salvano solo
   * l'elemento e il punto.
   */
  private var savedQueue: List<MediaItem>? = null
  private val main = Handler(Looper.getMainLooper())
  private var sleepAt: Long? = null

  /**
   * F8.60 · Il lettore ha suonato (o caricato) da quando è nato: uno `STATE_IDLE` dopo vuol dire Stop. La coda ricordata,
   * riaperta ferma e mai preparata, è `STATE_IDLE` senza essere stata fermata.
   */
  private var started = false
  private var sleepAtEndOfItem = false
  private val sleep = Runnable { fireSleep() }
  private val saver = object : Runnable {
    override fun run() {
      saveNow()
      if (player?.isPlaying == true) main.postDelayed(this, SaveEveryMillis)
    }
  }

  override fun onCreate() {
    super.onCreate()
    val config = FluidPlayback.config
    store = FluidPlaybackStore(this)
    val httpFactory = DefaultHttpDataSource.Factory().setUserAgent(MediaUserAgent)
    val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, httpFactory))
    val exo = ExoPlayer.Builder(this)
      .setMediaSourceFactory(mediaSourceFactory)
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(if (config.speech) C.AUDIO_CONTENT_TYPE_SPEECH else C.AUDIO_CONTENT_TYPE_MUSIC)
          .build(),
        /* handleAudioFocus = */ true,
      )
      .setHandleAudioBecomingNoisy(true)
      .setSeekBackIncrementMs(config.skipBackMillis)
      .setSeekForwardIncrementMs(config.skipForwardMillis)
      .setWakeMode(if (config.networkWakeLock) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
      .build()
    exo.addListener(object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        main.removeCallbacks(saver)
        if (isPlaying) main.postDelayed(saver, SaveEveryMillis) else saveNow()
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        saveNow()
        if (sleepAtEndOfItem && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
          // La transizione automatica vuol dire che l'elemento è finito: il timer a fine elemento scatta.
          fireSleep()
        }
      }

      override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) saveNow()
      }

      override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        // La coda cambiata anche da ferma (R1): elementi aggiunti, tolti, spostati, la coda svuotata.
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveNow(forgetIfEmpty = true, queueChanged = true)
      }

      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // PN-01a: con pauseAtEndOfMediaItems = true Media3 ferma un elemento non finale qui senza
        // onMediaItemTransition(AUTO) ne' STATE_ENDED: il timer a fine elemento deve scattare comunque.
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAtEndOfItem) {
          fireSleep()
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY) started = true
        if (playbackState == Player.STATE_ENDED) {
          if (sleepAtEndOfItem) fireSleep()
          saveNow()
        }
        followClosed()
      }

      override fun onPlayerErrorChanged(error: PlaybackException?) = followClosed()
    })
    val created = MediaSession.Builder(this, exo)
      .setId(SessionId)
      .setCallback(callback)
      .setMediaButtonPreferences(skipButtons(config))
      .apply { sessionActivity(config)?.let(::setSessionActivity) }
      .build()
    session = created
    setMediaNotificationProvider(
      DefaultMediaNotificationProvider.Builder(this)
        .setChannelName(R.string.fluid_playback_channel)
        .build(),
    )
    publishExtras()
    if (config.restoreOnStart) {
      store.load()?.let { saved ->
        // È già quella ricordata: il cambio di coda che segue non la riscrive.
        savedQueue = saved.mediaItems
        exo.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
        // Fermo: la coda c'è, il punto è giusto, ma non suona finché qualcuno non preme Play.
        exo.playWhenReady = false
      }
    }
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

  /**
   * F8.60 (E-41) · Vero quando l'ascolto è **chiuso**: la coda è finita, o qualcuno ha premuto Stop (`STATE_IDLE` dopo
   * aver suonato, senza errore). Allora il servizio non ha motivo di restare in primo piano. Vedi «Quando esce dal primo
   * piano» in testa alla classe.
   */
  internal val closed: Boolean
    get() {
      val exo = player ?: return false
      return playbackClosed(exo.playbackState, started, exo.playerError != null)
    }

  /**
   * F8.60 (E-41) · Vero mentre il controllo della notifica di Media3 non vede la coda ([followClosed]).
   */
  private var notificationClosed = false

  /**
   * F8.60 (E-41) · Con l'ascolto chiuso ([closed]) il **controllo della notifica** di Media3 (quello con cui Media3 legge
   * il lettore per la notifica e per il primo piano) **non vede più la coda**: gli si tolgono `COMMAND_GET_TIMELINE` e
   * `COMMAND_GET_CURRENT_MEDIA_ITEM`. Con la coda vuota Media3 toglie da sé la notifica ed esce dal primo piano
   * (`stopForeground` con la notifica rimossa): è la strada che dice la sua guida («per togliere subito la notifica,
   * svuotare la coda»), ma senza svuotarla davvero. L'interfaccia, il sistema e la coda ricordata vedono tutto come prima.
   * Poi il servizio si ferma (`stopSelf`): resta vivo finché l'interfaccia è collegata, e il sistema può chiudere l'app.
   * Appena il lettore torna a caricare o a suonare la coda torna visibile, e Media3 rimette notifica e primo piano.
   *
   * Perché non sovrascrivere `onUpdateNotification`: dalla 1.6 Media3 ricorda per sempre che il metodo di serie è stato
   * chiamato una volta, e da lì pubblica la notifica comunque. Né basta il tempo di Media3
   * (`setForegroundServiceTimeoutMs`, dalla 1.6): non ferma un'attesa già partita con una pausa, e varrebbe anche per
   * la pausa, che invece resta com'è.
   */
  private fun followClosed() {
    val current = session ?: return
    val hide = closed
    if (hide == notificationClosed) return
    notificationClosed = hide
    current.mediaNotificationControllerInfo?.let { notification ->
      current.setAvailableCommands(notification, AppSessionCommands, notificationPlayerCommands(hide))
    }
    if (hide) stopSelf()
  }

  /**
   * R39 · E-159 (Pampa Archive, confermata sul Tab S9) · Un avvio tardivo di Media3 con l'ascolto già chiuso.
   *
   * Quando Media3 1.11.1 porta il servizio in primo piano chiama `startForegroundService` con il proprio intento, e può
   * farlo **dopo** lo `stopSelf()` di [followClosed]: la notifica si è appena tolta, ma la richiesta di avvio era già
   * partita. Il servizio resta avviato, fuori dal primo piano e senza clienti (`startRequested=true`, `primo piano=false`,
   * `collegamenti=0`), finché non lo ferma qualcun altro; e Android 12+ chiude l'app con
   * `ForegroundServiceDidNotStartInTimeException` se una `startForegroundService` non vede un `startForeground` in pochi
   * secondi.
   *
   * Qui, con la notifica già chiusa ([notificationClosed], e il lettore ancora chiuso: se intanto è ripartito, non si
   * tocca niente) e solo per l'intento che il gestore delle notifiche manda a sé ([isMediaNotificationStart]), il servizio
   * si ferma **come `MediaSessionService.stopSelfSafely()`** della 1.11.1 (privato, quindi rifatto qui): prima in primo
   * piano con una notifica muta e subito tolta, poi fuori dal primo piano, poi `stopSelf`. Mai per `ACTION_MEDIA_BUTTON`,
   * per le azioni dei tasti della notifica o per quelle personalizzate: quelle hanno un'azione, e le gestisce Media3.
   *
   * `super` va sempre per primo: Media3 tiene lì il conto dell'avvio e, con un intento vecchio di un'altra istanza, si
   * ferma da sé (il passaggio sicuro qui sotto, ripetuto, non fa danni). Con la 1.5.1 l'intento è lo stesso, solo senza
   * l'uid: vale lo stesso.
   */
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val result = super.onStartCommand(intent, flags, startId)
    if (notificationClosed && closed && isMediaNotificationStart(intent)) {
      stopSelfSafely(startId)
      // Se il processo muore prima che il sistema abbia fermato il servizio, non lo si ricrea per niente.
      return START_NOT_STICKY
    }
    return result
  }

  /**
   * R39 · E-159 · Vero per l'intento che il gestore delle notifiche di Media3 manda al servizio per entrare in primo piano
   * (`startSelfIntent`): esplicito verso **questa** classe (anche quella di un'app che estende il servizio), **senza
   * azione e senza dato**. Dalla 1.11 porta anche l'uid dell'istanza, ma non lo si controlla: senza azione né dato, per
   * Media3 non c'è niente da eseguire, qualunque cosa porti. Un tasto delle cuffie (`ACTION_MEDIA_BUTTON`), un'azione
   * della notifica o un comando personalizzato hanno un'azione: non sono mai questo.
   */
  internal fun isMediaNotificationStart(intent: Intent?): Boolean {
    if (intent == null || intent.action != null || intent.data != null) return false
    val target = intent.component ?: return false
    return target.className == javaClass.name && target.packageName == packageName
  }

  /**
   * R39 · E-159 · Ferma il servizio come `MediaSessionService.stopSelfSafely()` (Media3 1.11.1), che è privato:
   * 1. entra in primo piano con una notifica muta, di tipo `mediaPlayback` (da Android 10; prima senza tipo): chi ha
   *    chiamato `startForegroundService` ottiene il suo `startForeground` in tempo;
   * 2. esce dal primo piano togliendo la notifica;
   * 3. `stopSelf(startId)`: si ferma solo se nessun altro avvio è arrivato nel frattempo (un tasto delle cuffie che
   *    ripartisse subito non si perde).
   * Se Android non lascia entrare in primo piano (da Android 12, `ForegroundServiceStartNotAllowedException`), si ferma
   * lo stesso: è un'eccezione di stato, come per Media3. Il registro porta solo il nome del tipo di eccezione.
   */
  private fun stopSelfSafely(startId: Int) {
    try {
      ensureShutdownChannel()
      val notification = shutdownNotification()
      if (Build.VERSION.SDK_INT >= 29) {
        startForeground(ShutdownNotificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
      } else {
        startForeground(ShutdownNotificationId, notification)
      }
      stopForeground(STOP_FOREGROUND_REMOVE)
    } catch (e: RuntimeException) {
      Log.w(LogTag, "Chiusura sicura del servizio: ${e.javaClass.simpleName}")
    } finally {
      stopSelf(startId)
    }
  }

  /** R39 · E-159 · Il canale di Media3 (`default_channel_id`), se manca: la notifica di chiusura deve averne uno (Android 8+). */
  private fun ensureShutdownChannel() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID) != null) return
    val channel = NotificationChannel(
      DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID,
      getString(R.string.fluid_playback_channel),
      NotificationManager.IMPORTANCE_LOW,
    )
    if (Build.VERSION.SDK_INT <= 27) channel.setShowBadge(false)
    manager.createNotificationChannel(channel)
  }

  /** R39 · E-159 · La notifica di chiusura, come quella di Media3: muta, segreta, non fissa, rimandata (Android 12+). */
  private fun shutdownNotification(): Notification {
    val builder = Notification.Builder(this, DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID)
      .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
      .setOnlyAlertOnce(true)
      .setVisibility(Notification.VISIBILITY_SECRET)
      .setOngoing(false)
    if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED)
    return builder.build()
  }

  override fun onDestroy() {
    saveNow()
    // Come per le preferenze scritte con `apply()`, che il sistema aspetta quando il servizio si ferma: la coda in
    // scrittura arriva su disco prima che il processo possa morire.
    store.flush()
    main.removeCallbacksAndMessages(null)
    session?.run {
      player.release()
      release()
    }
    session = null
    super.onDestroy()
  }

  /** Accende o spegne il salto dei silenzi. */
  fun setSkipSilence(enabled: Boolean) {
    player?.skipSilenceEnabled = enabled
    publishExtras()
  }

  /** Il timer: fra [minutes] minuti (0 lo spegne), o a fine elemento con [endOfItem]. */
  fun setSleepTimer(minutes: Int, endOfItem: Boolean = false) {
    main.removeCallbacks(sleep)
    sleepAt = null
    sleepAtEndOfItem = false
    player?.pauseAtEndOfMediaItems = false
    when {
      endOfItem -> {
        sleepAtEndOfItem = true
        player?.pauseAtEndOfMediaItems = true
      }
      minutes > 0 -> {
        val delay = minutes * 60_000L
        sleepAt = System.currentTimeMillis() + delay
        main.postDelayed(sleep, delay)
      }
    }
    publishExtras()
  }

  private fun fireSleep() {
    player?.pause()
    main.removeCallbacks(sleep)
    sleepAt = null
    sleepAtEndOfItem = false
    player?.pauseAtEndOfMediaItems = false
    publishExtras()
  }

  private fun publishExtras() {
    val extras = Bundle().apply {
      sleepAt?.let { putLong(FluidPlayback.ExtraSleepAt, it) }
      putBoolean(FluidPlayback.ExtraSleepAtEndOfItem, sleepAtEndOfItem)
      putBoolean(FluidPlayback.ExtraSkipSilence, player?.skipSilenceEnabled == true)
    }
    session?.setSessionExtras(extras)
  }

  /**
   * Salva la coda. Vuota non scrive niente (un servizio che parte e finisce senza coda, con [FluidPlaybackConfig.restoreOnStart]
   * spento, lascia quella ricordata alla ripresa di sistema), salvo [forgetIfEmpty]: l'app l'ha svuotata, e al riavvio non
   * deve tornare quella di prima.
   *
   * R4 · L'elenco si riscrive solo con [queueChanged] (il lettore dice che la coda è cambiata) e se è davvero un altro:
   * la copia si prende qui (i `MediaItem` sono immutabili), il JSON e la scrittura vanno sul filo delle scritture dello
   * store. Le altre volte (ogni 5 s mentre suona, i salti, i cambi di elemento) si scrivono solo l'elemento e il punto,
   * due valori in un file piccolo. Prima, ogni volta, il JSON di tutta la coda sul filo principale: con 3 000 elementi
   * 4–7 ms al PC, qualche fotogramma su un telefono, ogni 5 secondi.
   */
  private fun saveNow(forgetIfEmpty: Boolean = false, queueChanged: Boolean = false) {
    val exo = player ?: return
    if (exo.mediaItemCount == 0) {
      if (forgetIfEmpty) {
        savedQueue = null
        store.clearLater()
      }
      return
    }
    var items = savedQueue
    if (queueChanged || items == null) {
      val now = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it) }
      if (now != items) {
        store.saveQueueLater(now)
        savedQueue = now
      }
      items = now
    }
    // PN-01b: a coda finita (STATE_ENDED) si ricorda dall'inizio (indice 0, posizione 0L).
    val ended = exo.playbackState == Player.STATE_ENDED
    val index = if (ended) 0 else exo.currentMediaItemIndex
    val position = if (ended) 0L else exo.currentPosition.coerceAtLeast(0L)
    store.savePoint(items, index, position)
  }

  private fun sessionActivity(config: FluidPlaybackConfig): PendingIntent? {
    config.sessionActivity?.let { return it(this) }
    val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
    launch.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  }

  /**
   * Chi è [controller] per la sessione (R1): l'app stessa, il sistema o un'altra app. Vedi «Chi si collega» in testa alla
   * classe.
   */
  internal fun accessOf(session: MediaSession, controller: MediaSession.ControllerInfo): FluidPlaybackAccess {
    if (controller.uid == Process.myUid()) return FluidPlaybackAccess.App
    // Prima di Android 9 la sessione di piattaforma non dice chi la comanda: ci arriva solo chi ne ha già il gettone (il
    // sistema, chi ascolta le notifiche). Senza uid: un controllo di Media3 ne ha sempre uno.
    if (controller.packageName == MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME && controller.uid < 0) {
      return FluidPlaybackAccess.System
    }
    // Media3 1.5.1 prende per buono il pacchetto che un controllo dice di essere. Chi si collega a questo servizio lo
    // vediamo (Android rende visibile chi si lega a un nostro servizio): il nome deve essere del suo uid. Un uid che non
    // si vede (un controllo della sessione di piattaforma, che il sistema ha già identificato) resta al giudizio di Media3.
    val packages = runCatching { packageManager.getPackagesForUid(controller.uid) }.getOrNull()
    if (packages != null && controller.packageName !in packages) return FluidPlaybackAccess.None
    val system = controller.isTrusted || session.isAutomotiveController(controller) || session.isAutoCompanionController(controller)
    return if (system) FluidPlaybackAccess.System else FluidPlaybackAccess.None
  }

  /** Le risposte della sessione: chi si collega, gli elementi che arrivano, i comandi dell'engine, la ripresa. */
  internal inner class FluidPlaybackCallback : MediaSession.Callback {

    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
      when (accessOf(session, controller)) {
        FluidPlaybackAccess.App -> MediaSession.ConnectionResult.AcceptedResultBuilder(session)
          .setAvailableSessionCommands(AppSessionCommands)
          .apply {
            // F8.60: il controllo della notifica che si collega con l'ascolto già chiuso non vede la coda.
            if (session.isMediaNotificationController(controller)) {
              setAvailablePlayerCommands(notificationPlayerCommands(notificationClosed))
            }
          }
          .setMediaButtonPreferences(skipButtons(FluidPlayback.config))
          .build()
        FluidPlaybackAccess.System -> MediaSession.ConnectionResult.AcceptedResultBuilder(session)
          .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS)
          .setAvailablePlayerCommands(SystemPlayerCommands)
          .setMediaButtonPreferences(skipButtons(FluidPlayback.config))
          .build()
        FluidPlaybackAccess.None -> MediaSession.ConnectionResult.reject()
      }

    override fun onAddMediaItems(
      mediaSession: MediaSession,
      controller: MediaSession.ControllerInfo,
      mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems.map(::resolve).toMutableList())

    override fun onCustomCommand(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
      customCommand: SessionCommand,
      args: Bundle,
    ): ListenableFuture<SessionResult> {
      when (customCommand.customAction) {
        FluidPlayback.CommandSleepTimer -> setSleepTimer(args.getInt(FluidPlayback.ArgMinutes, 0), args.getBoolean(FluidPlayback.ArgEndOfItem, false))
        FluidPlayback.CommandSkipSilence -> setSkipSilence(args.getBoolean(FluidPlayback.ArgEnabled, false))
        else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
      }
      return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onPlaybackResumption(
      mediaSession: MediaSession,
      controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
      val saved = store.load() ?: MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
      return Futures.immediateFuture(saved)
    }
  }

  internal companion object {
    const val SessionId = "fluid-playback"

    /** R40 (seguito R39.1) · User-Agent fisso sugli stream HTTP/HTTPS, senza modello del telefono, build né nome app. */
    const val MediaUserAgent = "FluidEngine-Media/1"

    /**
     * R39 · E-159 · Il numero della notifica di chiusura: lo stesso che usa Media3 (`SHUTDOWN_NOTIFICATION_ID`, 1.11.1), così
     * se la chiusura la fa anche lui le due si sostituiscono invece di sommarsi.
     */
    const val ShutdownNotificationId = 20938
    private const val LogTag = "FluidPlayback"

    /**
     * F8.60 (E-41) · L'ascolto è chiuso: la coda è finita ([Player.STATE_ENDED]), o il lettore è tornato fermo
     * ([Player.STATE_IDLE]) dopo aver suonato ([started]) e non per un errore ([failed]): è Stop. Un errore lascia la
     * notifica come la vuole Media3, col messaggio.
     */
    fun playbackClosed(state: Int, started: Boolean, failed: Boolean): Boolean =
      state == Player.STATE_ENDED || (state == Player.STATE_IDLE && started && !failed)
    const val SaveEveryMillis = 5_000L

    /** I comandi della sessione per l'app stessa: quelli di Media3 e i due dell'engine. */
    val AppSessionCommands: SessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
      .add(SessionCommand(FluidPlayback.CommandSleepTimer, Bundle.EMPTY))
      .add(SessionCommand(FluidPlayback.CommandSkipSilence, Bundle.EMPTY))
      .build()

    /**
     * F8.60 (E-41) · I comandi del lettore per il controllo della notifica di Media3: tutti, o con l'ascolto chiuso
     * ([closed]) senza la coda e l'elemento, così che Media3 la veda vuota e tolga notifica e primo piano.
     */
    fun notificationPlayerCommands(closed: Boolean): Player.Commands =
      if (!closed) {
        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
      } else {
        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
          .removeAll(Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
          .build()
      }

    /** I comandi del lettore per il sistema: l'ascolto e il titolo sì, la coda no (la decide l'app). */
    val SystemPlayerCommands: Player.Commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
      .removeAll(Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_SET_MEDIA_ITEM)
      .build()

    /** Meno e più 15 secondi ai lati di Play, come comandi del lettore (le icone e i posti sono di Media3). */
    fun skipButtons(config: FluidPlaybackConfig): ImmutableList<CommandButton> = ImmutableList.of(
      CommandButton.Builder(iconForBack(config.skipBackMillis))
        .setPlayerCommand(Player.COMMAND_SEEK_BACK)
        .setDisplayName("−${config.skipBackMillis / 1000}")
        .setSlots(CommandButton.SLOT_BACK)
        .build(),
      CommandButton.Builder(iconForForward(config.skipForwardMillis))
        .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
        .setDisplayName("+${config.skipForwardMillis / 1000}")
        .setSlots(CommandButton.SLOT_FORWARD)
        .build(),
    )

    private fun iconForBack(millis: Long): Int = when (millis) {
      5_000L -> CommandButton.ICON_SKIP_BACK_5
      10_000L -> CommandButton.ICON_SKIP_BACK_10
      15_000L -> CommandButton.ICON_SKIP_BACK_15
      30_000L -> CommandButton.ICON_SKIP_BACK_30
      else -> CommandButton.ICON_SKIP_BACK
    }

    private fun iconForForward(millis: Long): Int = when (millis) {
      5_000L -> CommandButton.ICON_SKIP_FORWARD_5
      10_000L -> CommandButton.ICON_SKIP_FORWARD_10
      15_000L -> CommandButton.ICON_SKIP_FORWARD_15
      30_000L -> CommandButton.ICON_SKIP_FORWARD_30
      else -> CommandButton.ICON_SKIP_FORWARD
    }

    /**
     * Un elemento arrivato da un controllo: l'indirizzo viaggia nei metadati della richiesta (Media3 non porta quello
     * locale attraverso la sessione), e qui torna al suo posto.
     */
    fun resolve(item: MediaItem): MediaItem {
      if (item.localConfiguration != null) return item
      val uri = item.requestMetadata.mediaUri ?: return item
      return item.buildUpon().setUri(uri).build()
    }
  }
}

/** Chi è un controllo per la sessione (R1): vedi «Chi si collega» in [FluidPlaybackService]. */
internal enum class FluidPlaybackAccess {
  /** L'app stessa: tutto. */
  App,

  /** Il sistema e chi può comandare i media: il titolo e l'ascolto, non la coda né i comandi dell'engine. */
  System,

  /** Un'altra app: non si collega. */
  None,
}

/**
 * La coda ricordata: gli elementi (con l'indirizzo e i metadati che servono alla notifica), quale si ascoltava e dove.
 *
 * R4 · In due file di preferenze del modulo. La coda, in JSON, in un file suo (`fluid-playback-coda`): si scrive solo
 * quando cambia, sul filo delle scritture ([Writer]), con `commit()`, così il filo principale non ha niente da
 * aspettare quando un'attività si ferma. L'elemento e il punto in un file piccolo (`fluid-playback`), scritti dal filo
 * principale ogni 5 s mentre suona: prima stavano nello stesso file della coda, e ogni `apply()` riscriveva su disco
 * anche la coda (1,3 MB con 5 000 elementi). Una coda salvata prima di R4 (nel file piccolo) si legge ancora e passa al
 * file suo.
 */
internal class FluidPlaybackStore(context: Context) {
  /** L'elemento e il punto (e, prima di R4, la coda). */
  private val prefs = context.getSharedPreferences("fluid-playback", Context.MODE_PRIVATE)

  /** R4 · La coda. */
  private val queuePrefs = context.getSharedPreferences("fluid-playback-coda", Context.MODE_PRIVATE)

  /**
   * Salva [items], con [index] e [positionMillis] dell'elemento che si ascolta, subito e su questo filo. Un elemento
   * senza indirizzo (messo da fuori con la sola `mediaId`) non si può riaprire e non si salva: l'indice si conta fra
   * quelli salvati (R1), e se è proprio quello che si ascoltava si riprende dal successivo, dall'inizio.
   */
  fun save(items: List<MediaItem>, index: Int, positionMillis: Long) {
    if (writeQueue(items)) savePoint(items, index, positionMillis) else clear()
  }

  /**
   * R4 · La coda è cambiata: il JSON e la scrittura vanno in fila sul filo delle scritture. [items] è una copia di chi
   * chiama, che nessuno cambia dopo.
   */
  fun saveQueueLater(items: List<MediaItem>) {
    Writer.execute { writeQueue(items) }
  }

  /**
   * R4 · L'elemento e il punto di [items], la coda già salvata: due valori di un file piccolo, dal filo principale. La
   * coda non si tocca, e degli elementi si guarda solo se hanno l'indirizzo (niente JSON, niente titoli).
   */
  fun savePoint(items: List<MediaItem>, index: Int, positionMillis: Long) {
    var savedIndex = 0
    var position = positionMillis
    for (i in 0..minOf(index, items.lastIndex)) {
      val remembered = items[i].remembered()
      if (i < index && remembered) savedIndex++
      if (i == index && !remembered) position = 0L
    }
    prefs.edit()
      .putInt(KeyIndex, savedIndex)
      .putLong(KeyPosition, position)
      .apply()
  }

  /** Scrive la coda (vero), o la dimentica se non c'è niente da ricordare (falso). Sul filo di chi chiama. */
  private fun writeQueue(items: List<MediaItem>): Boolean {
    val array = JSONArray()
    for (item in items) {
      val fluid = item.toFluidPlaybackItem() ?: continue
      array.put(
        JSONObject()
          .put("id", fluid.id)
          .put("uri", fluid.uri.toString())
          .put("title", fluid.title)
          .putOpt("subtitle", fluid.subtitle)
          .putOpt("artwork", fluid.artworkUri?.toString())
          .putOpt("duration", fluid.durationMillis)
          .putOpt("mime", fluid.mimeType),
      )
    }
    if (array.length() == 0) {
      queuePrefs.edit().clear().commit()
      return false
    }
    queuePrefs.edit().putString(KeyQueue, array.toString()).commit()
    // La coda di prima di R4, nel file piccolo: ora ha il suo.
    if (prefs.contains(KeyQueue)) prefs.edit().remove(KeyQueue).commit()
    return true
  }

  @OptIn(UnstableApi::class)
  fun load(): MediaSession.MediaItemsWithStartPosition? {
    flush()
    val raw = queuePrefs.getString(KeyQueue, null)
      ?: prefs.getString(KeyQueue, null)?.also(::moveLegacyQueue)
      ?: return null
    val items = runCatching {
      val array = JSONArray(raw)
      (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        FluidPlaybackItem(
          id = o.getString("id"),
          uri = Uri.parse(o.getString("uri")),
          title = o.optString("title"),
          subtitle = o.optString("subtitle").takeIf { o.has("subtitle") },
          artworkUri = o.optString("artwork").takeIf { o.has("artwork") }?.let(Uri::parse),
          durationMillis = if (o.has("duration")) o.getLong("duration") else null,
          mimeType = o.optString("mime").takeIf { o.has("mime") },
        ).toMediaItem()
      }
    }.getOrNull() ?: return null
    if (items.isEmpty()) return null
    val index = prefs.getInt(KeyIndex, 0).coerceIn(0, items.lastIndex)
    return MediaSession.MediaItemsWithStartPosition(items, index, prefs.getLong(KeyPosition, 0L).coerceAtLeast(0L))
  }

  /** R4 · La coda di prima di R4 passa al file suo, così che il punto, scritto ogni 5 s, non la riscriva più. */
  private fun moveLegacyQueue(raw: String) {
    Writer.execute {
      if (!queuePrefs.contains(KeyQueue)) queuePrefs.edit().putString(KeyQueue, raw).commit()
      prefs.edit().remove(KeyQueue).commit()
    }
  }

  /** Dimentica tutto, subito. */
  fun clear() {
    flush()
    queuePrefs.edit().clear().commit()
    prefs.edit().clear().commit()
  }

  /** R4 · Dal filo principale: dimentica il punto adesso e la coda in fila, dopo le scritture già chieste. */
  fun clearLater() {
    prefs.edit().clear().apply()
    Writer.execute { queuePrefs.edit().clear().commit() }
  }

  /**
   * R4 · Aspetta che le scritture già chieste siano su disco (al più cinque secondi). Dal filo delle scritture non
   * aspetta (aspetterebbe sé stesso).
   */
  fun flush() {
    if (Thread.currentThread().name == WriterName) return
    runCatching { Writer.submit(Runnable {}).get(5, TimeUnit.SECONDS) }
  }

  private companion object {
    const val KeyQueue = "queue"
    const val KeyIndex = "index"
    const val KeyPosition = "position"
    const val WriterName = "fluid-playback-store"

    /** R4 · Il filo delle scritture della coda, uno per il processo; si spegne da solo quando non c'è niente da scrivere. */
    val Writer: ThreadPoolExecutor = ThreadPoolExecutor(
      1, 1, 2L, TimeUnit.SECONDS, LinkedBlockingQueue(),
      { runnable -> Thread(runnable, WriterName).apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }
  }
}

/** Se l'elemento si può ricordare: ha un indirizzo (la stessa condizione di [toFluidPlaybackItem]). */
private fun MediaItem.remembered(): Boolean = (localConfiguration?.uri ?: requestMetadata.mediaUri) != null
