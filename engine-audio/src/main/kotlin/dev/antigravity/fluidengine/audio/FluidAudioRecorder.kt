package dev.antigravity.fluidengine.audio

import android.content.Context
import dev.antigravity.fluidengine.foundation.audio.FluidAudioEnvelope
import dev.antigravity.fluidengine.foundation.audio.FluidAudioLevel
import dev.antigravity.fluidengine.foundation.audio.FluidAudioSilence
import dev.antigravity.fluidengine.foundation.audio.FluidGrowingAudioEnvelope
import dev.antigravity.fluidengine.foundation.audio.FluidRecordingQuality
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Come si registra con [FluidAudioRecorder].
 *
 * @param sampleRate 48 kHz di serie, quella dei microfoni dei telefoni di oggi: niente ricampionamento.
 * @param format AAC in M4A di serie (la «Compressa» di Memo Vocali), o WAV.
 * @param aacBitRate 96 kbit/s di serie, mono ([FluidRecordingQuality.Standard]): la via di mezzo scelta da Alessio il 25
 *   novembre 2026, circa 44 MB all'ora. Le quattro preimpostazioni (voce per l'IA, standard, alta, senza perdita) si
 *   mettono con [with]; la qualità di una registrazione sola, con `FluidAudioRecorder.start(file, quality)`.
 * @param trimSilence a [FluidAudioRecorder.stop], toglie il silenzio in testa e in coda ([FluidAudioSilence.trimBounds]).
 *   Spento di serie: un memo che comincia con una pausa la tiene, come in Memo Vocali.
 * @param saveEnvelope salva l'onda accanto al file ([FluidAudioEnvelopes.sidecar]): riaprendo la registrazione l'onda
 *   c'è subito, senza decodificare.
 * @param frameMillis ogni quanto il thread della cattura legge il microfono: 20 ms, un valore dell'onda per lettura.
 */
data class FluidRecorderConfig(
  val sampleRate: Int = 48_000,
  val format: FluidRecordingFormat = FluidRecordingFormat.Aac,
  val aacBitRate: Int = FluidRecordingQuality.Standard.bitRate,
  val trimSilence: Boolean = false,
  val saveEnvelope: Boolean = true,
  val frameMillis: Int = FluidAudioEnvelope.DefaultBucketMillis,
  val microphone: FluidMicrophoneConfig = FluidMicrophoneConfig(),
) {
  /** La preimpostazione di questa configurazione, o null se il formato non è una delle quattro. */
  val quality: FluidRecordingQuality?
    get() = FluidRecordingQuality.of(format == FluidRecordingFormat.Wav, aacBitRate, sampleRate)

  /** La stessa configurazione con la qualità [quality]: il formato, i bit al secondo e la frequenza. */
  fun with(quality: FluidRecordingQuality): FluidRecorderConfig = copy(
    format = FluidRecordingFormat.of(quality),
    aacBitRate = if (quality.lossless) aacBitRate else quality.bitRate,
    sampleRate = quality.sampleRate,
  )
}

/**
 * Una registrazione finita: il file, quanto dura, la sua onda. [durationMillis] ed [envelope] dicono quel che il file fa
 * riascoltare davvero, anche quando non è [complete].
 */
data class FluidRecording(
  val file: File,
  val durationMillis: Long,
  val envelope: FluidAudioEnvelope,
  val format: FluidRecordingFormat,
  /** Vero se a [FluidAudioRecorder.stop] si sono tolti silenzi in testa o in coda. */
  val trimmed: Boolean = false,
  /**
   * R39-AB · Falso se la registrazione si apre ma può mancare qualcosa: la cattura si era fermata da sola (disco pieno,
   * codificatore rotto), oppure il codificatore non ha confermato la fine entro pochi secondi. L'app la salva come le
   * altre e, se vuole, lo dice alla persona.
   */
  val complete: Boolean = true,
) {
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    file: File, durationMillis: Long, envelope: FluidAudioEnvelope, format: FluidRecordingFormat, trimmed: Boolean = false,
  ) : this(file, durationMillis, envelope, format, trimmed, true)

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    file: File = this.file, durationMillis: Long = this.durationMillis, envelope: FluidAudioEnvelope = this.envelope,
    format: FluidRecordingFormat = this.format, trimmed: Boolean = this.trimmed,
  ): FluidRecording = FluidRecording(file, durationMillis, envelope, format, trimmed, complete)
}

/** Dove è un [FluidAudioRecorder]. */
sealed interface FluidRecorderStatus {
  /** Niente in corso. */
  data object Idle : FluidRecorderStatus

  /** Registra in [file]. */
  data class Recording(val file: File) : FluidRecorderStatus

  /** In pausa. [interrupted] vero se l'ha decisa il telefono (una chiamata, un'altra app col suono o col microfono). */
  data class Paused(val file: File, val interrupted: Boolean) : FluidRecorderStatus

  /** Finita: la registrazione è pronta. */
  data class Finished(val recording: FluidRecording) : FluidRecorderStatus

  /** Il microfono non ha collaborato, o il file non si è potuto scrivere. */
  data class Failed(val reason: FluidMicrophoneFailure, val cause: Throwable? = null) : FluidRecorderStatus
}

/**
 * Il **registratore** di un memo (F8.13, idea `registratore-vocale`): registra in un file solo, con **pausa e ripresa**
 * (la ripresa scrive in coda, senza buchi), l'**onda viva** ([envelope], che cresce mentre registra), il **livello che non
 * satura** ([FluidAudioLevel]) e l'avviso quando il suono taglia ([clipping]), le **interruzioni** del telefono (va in
 * pausa da solo, [FluidRecorderStatus.Paused] con `interrupted`), e il **taglio dei silenzi** in testa e in coda a fine
 * registrazione, se l'app lo chiede ([FluidRecorderConfig.trimSilence]).
 *
 * È la cattura di `engine-ai` resa comune: lo stesso `AudioRecord` in frame da 20 ms, ma per minuti e ore invece che per
 * una domanda, e senza la decisione di fermarsi da sola.
 *
 * **Thread.** I comandi ([start], [pause], [resume], [stop], [discard], [reset]) si chiamano da un thread qualunque. Non
 * tornano tutti subito (R1, 26 novembre 2026): [start] e [resume] aspettano che il microfono si apra (di solito qualche
 * decina di millisecondi, di più su alcuni telefoni), [pause] e [discard] che il thread della cattura finisca la lettura in
 * corso (al più [FluidRecorderConfig.frameMillis]); [stop] sospende finché il file non è chiuso, e intanto ([closing]) gli
 * altri comandi tornano subito: [start] e [resume] falsi, [pause], [discard] e [reset] senza effetto. Dal thread principale è
 * un'attesa breve al tocco; chi non la vuole li chiama da un altro thread, in fila (per esempio
 * `Dispatchers.Default.limitedParallelism(1)`), e legge l'esito da [status]. La lettura del microfono ha un thread suo,
 * alla priorità audio, che scrive il file e l'onda. [status] e [clipping] sono `StateFlow`; il tempo è un orologio
 * ([elapsedMillis]) che l'interfaccia legge a ogni fotogramma, non uno stato.
 *
 * **Se qualcosa si rompe.** Un microfono perso o preso da un'altra app mette in pausa ([FluidRecorderStatus.Paused]); un
 * errore vero (il file che non si scrive, il codificatore che si ferma) dà [FluidRecorderStatus.Failed], e il file scritto
 * fin lì resta finché l'app decide: [stop] lo chiude e lo consegna; [discard], [reset] o un nuovo [start] lo buttano
 * (scelta di Alessio del 26 novembre 2026: un file a metà che nessuno ha chiesto non resta sul disco).
 *
 * **[stop] non butta mai l'audio** (R39-AB). Se il codificatore non conferma la fine, o si era fermato, il file si chiude
 * con quel che c'è e si consegna, con [FluidRecording.complete] falso. Se il file non si riesce a rendere apribile (l'indice
 * dell'M4A che non si scrive) [stop] torna null, lo stato è [FluidRecorderStatus.Failed], e il file resta dove l'app l'aveva
 * chiesto. L'AAC si ferma da solo poco prima che il disco finisca, finché si può ancora chiudere: lo stato è `Failed` e
 * [stop] consegna la registrazione fino a lì.
 *
 * **Se il processo muore registrando** (il sistema chiude l'app, un crash altrove, la batteria): il WAV
 * ([FluidRecordingFormat.Wav]) resta sul disco e si ascolta fino all'ultimo secondo, perché le misure dell'intestazione si
 * riscrivono ogni secondo; l'AAC ([FluidRecordingFormat.Aac]) resta sul disco ma non si apre, perché il contenitore MP4
 * scrive il suo indice solo alla fine. Per una lezione lunga che non si può perdere, il WAV ([FluidRecordingQuality.Lossless]);
 * all'app resta decidere cosa fare dei file rimasti a metà al prossimo avvio.
 *
 * **Cosa resta all'app**: il permesso del microfono (chiesto al tasto), il servizio in primo piano di tipo `microphone`
 * per registrare a schermo spento o fuori dall'app (Android zittisce il microfono di un'app in sottofondo senza), dove
 * salvare, e il nome del memo.
 */
class FluidAudioRecorder(
  private val source: FluidPcmSource,
  val config: FluidRecorderConfig = FluidRecorderConfig(),
  private val clock: () -> Long = System::nanoTime,
) {

  /** Il registratore col microfono vero del telefono, aperto con [FluidRecorderConfig.microphone]. */
  constructor(context: Context, config: FluidRecorderConfig = FluidRecorderConfig()) :
    this(FluidMicrophone(context, config.microphone), config)

  private val _status = MutableStateFlow<FluidRecorderStatus>(FluidRecorderStatus.Idle)

  /** Dove è il registratore. */
  val status: StateFlow<FluidRecorderStatus> = _status.asStateFlow()

  private val _clipping = MutableStateFlow(false)

  /** Vero quando nell'ultimo secondo un campione ha toccato il fondo scala: il suono è troppo forte o troppo vicino. */
  val clipping: StateFlow<Boolean> = _clipping.asStateFlow()

  private val _closing = MutableStateFlow(false)

  /**
   * R39-AB · Vero mentre [stop] chiude il file. Di solito un attimo; qualche secondo se il codificatore non risponde. Il
   * microfono si spegne appena finisce l'ultimo blocco (se è il codificatore a tenerlo fermo, al più due secondi e mezzo) e
   * [status] resta quello di prima, finché non diventa `Finished` o `Failed`. Intanto [start] e [resume] sono falsi e
   * [discard] non fa niente. Nell'interfaccia: «Salvo…», con «Fine» e il tasto rosso spenti; un «Annulla» acceso chiama
   * [discardEvenIfSaving], e allora resta vero, con [status] già `Idle`, finché il microfono e il file non sono liberi.
   */
  val closing: StateFlow<Boolean> = _closing.asStateFlow()

  /** L'onda della registrazione in corso: un valore ogni [FluidRecorderConfig.frameMillis], già nella scala che non satura. */
  val envelope: FluidGrowingAudioEnvelope = FluidGrowingAudioEnvelope(config.frameMillis)

  private val lock = Any()

  /** Una chiusura in corso. Finché non è [discarded] il nome [target] è suo; dopo può essere di un altro registratore. */
  private class Closing(val target: File, val output: FluidAudioWriter) {
    val result = CompletableDeferred<FluidRecording?>()

    /** Vero quando uno [stop] la sta facendo. Sotto [lock]. */
    var taken = false
    @Volatile var discarded = false
      private set

    /** Fa [change] sul file o accanto, solo se il nome è ancora suo. Solo passi brevi: chi annulla aspetta questi. */
    @Synchronized fun onDisk(change: () -> Unit) {
      if (!discarded) change()
    }

    /** Toglie il file adesso, mentre è ancora suo. Chi ci sta scrivendo finisce su un file senza nome. */
    @Synchronized fun discard() {
      if (discarded) return
      discarded = true
      target.delete()
      FluidAudioEnvelopes.sidecar(target).delete()
    }
  }

  /** La chiusura in corso, sotto [lock]. Finché c'è, [file], [writer] e i numeri della registrazione sono solo suoi. */
  private var closingJob: Closing? = null

  /** Gli [stop] chiamati e non ancora arrivati al lavoro in fondo. Si alza senza lucchetto: chi salva non aspetta. */
  private val saves = AtomicInteger()

  /** Vero da quando si chiede di salvare a quando il file è consegnato. Sotto [lock]. */
  private val saving: Boolean get() = closingJob != null || saves.get() > 0

  /** Il posto libero dove si registra, in byte. 0 o meno: non si sa. Le prove lo cambiano. */
  internal var freeSpace: (File) -> Long = { it.absoluteFile.parentFile?.usableSpace ?: 0L }

  /** Vero se all'inizio il disco ha detto quanto posto ha: solo allora un posto finito ferma l'AAC ([spaceLeft]). */
  private var measured = false

  /** La configurazione della registrazione in corso: [config], con la qualità passata a [start] se c'era. */
  @Volatile private var active: FluidRecorderConfig = config

  /** La configurazione della registrazione in corso (o dell'ultima): [config] con la qualità scelta a [start]. */
  val recordingConfig: FluidRecorderConfig get() = active
  private var file: File? = null
  @Volatile private var writer: FluidAudioWriter? = null
  private var thread: Thread? = null
  @Volatile private var running = false

  /** I campioni scritti nel file finora. */
  @Volatile private var written = 0L

  /** Il tempo registrato prima dell'ultima ripresa, e quando è ripartito l'orologio. */
  @Volatile private var accumulatedNanos = 0L
  @Volatile private var resumedAtNanos = 0L
  @Volatile private var lastClipNanos = Long.MIN_VALUE

  init {
    source.onInterrupted = { interrupt() }
  }

  /**
   * Il tempo registrato, in millisecondi: un orologio che scorre liscio mentre registra (non a scatti di 20 ms come i
   * campioni) e si ferma in pausa. A fine registrazione è la durata del file.
   */
  fun elapsedMillis(): Long {
    val base = accumulatedNanos
    val started = resumedAtNanos
    val live = if (running && started != 0L) clock() - started else 0L
    val clockMs = (base + live) / 1_000_000L
    // L'orologio non scappa avanti ai campioni piu' di un quarto di secondo (un microfono che si e' fermato).
    val samplesMs = written * 1000L / active.sampleRate
    return clockMs.coerceIn(samplesMs - 250L, samplesMs + 250L).coerceAtLeast(0L)
  }

  /**
   * Comincia una registrazione in [target] (la cartella si crea). Falso se c'è già una registrazione in corso, se il
   * file non si apre o se il microfono non parte ([status] dice perché). Falso anche mentre [stop] chiude ancora quella di
   * prima ([closing]): non aspetta e non cambia [status], il microfono resta spento. Riprovare quando [closing] è falso.
   */
  fun start(target: File, quality: FluidRecordingQuality? = null): Boolean = synchronized(lock) {
    if (saving) return false
    if (_status.value is FluidRecorderStatus.Recording || _status.value is FluidRecorderStatus.Paused) return false
    closeLeftover()
    active = if (quality != null) config.with(quality) else config
    target.parentFile?.mkdirs()
    measured = freeSpace(target) > 0L
    val opened = try {
      if (!spaceLeft(target, 0L)) throw IOException(NoSpace)
      openWriter(target)
    } catch (error: Exception) {
      _status.value = FluidRecorderStatus.Failed(FluidMicrophoneFailure.Unknown, error)
      return false
    }
    file = target
    writer = opened
    envelope.clear()
    written = 0L
    accumulatedNanos = 0L
    resumedAtNanos = 0L
    _clipping.value = false
    if (!launch { _status.value = FluidRecorderStatus.Recording(target) }) {
      opened.abandon()
      writer = null
      file = null
      return false
    }
    true
  }

  /** Mette in pausa: il microfono si spegne (e con lui l'indicatore della privacy), il file resta aperto. */
  fun pause() {
    pauseInternal(interrupted = false)
  }

  /** Riprende dopo una pausa, scrivendo in coda allo stesso file. Falso se il microfono non riparte, o durante [closing]. */
  fun resume(): Boolean = synchronized(lock) {
    if (saving) return false
    val paused = _status.value as? FluidRecorderStatus.Paused ?: return false
    launch { _status.value = FluidRecorderStatus.Recording(paused.file) }
  }

  /**
   * Finisce: chiude il file, toglie i silenzi se richiesto, salva l'onda accanto. Torna la registrazione, anche quando
   * manca qualcosa ([FluidRecording.complete] falso), o null se non ce n'era una, se il file non si apre ([status] lo dice)
   * o se intanto [discardEvenIfSaving] l'ha buttata. Da solo non cancella mai dell'audio: un file che non si apre resta sul
   * disco. Sospende sul thread di IO; intanto [closing] è vero. Un secondo [stop] aspetta il primo e torna lo stesso: chi
   * aggiunge il risultato a un elenco lo aggiunga una volta sola.
   *
   * **Salvare vale dalla chiamata**, e va fino in fondo anche se la coroutine si annulla (la schermata che si chiude): la
   * registrazione si ritrova in [status], `Finished`. Dopo, nessuna pulizia la butta: né [discard], né [reset], né [start].
   */
  suspend fun stop(): FluidRecording? {
    // Prima di cambiare thread: fra qui e il lavoro in fondo la schermata può già chiamare la sua pulizia.
    val asked = writer != null
    if (asked) {
      saves.incrementAndGet()
      _closing.value = true
    }
    return withContext(NonCancellable + Dispatchers.IO) { save(asked) }
  }

  private suspend fun save(asked: Boolean): FluidRecording? {
    var mine = false
    val job = synchronized(lock) {
      if (asked) saves.decrementAndGet()
      val job = closingJob ?: beginClosing()
      if (job == null) {
        // Non c'era niente, o l'ha preso chi è arrivato prima.
        if (saves.get() == 0) _closing.value = false
      } else if (!job.taken) {
        job.taken = true
        mine = true
      }
      job
    } ?: return null
    if (!mine) return job.result.await()
    var outcome: FluidRecorderStatus = FluidRecorderStatus.Failed(FluidMicrophoneFailure.Unknown)
    try {
      outcome = close(job)
    } finally {
      settle(job, outcome)
    }
    return job.result.await()
  }

  /** La registrazione in corso passa alla chiusura. Null se non c'è. Sotto il lucchetto. */
  private fun beginClosing(): Closing? {
    val job = Closing(file ?: return null, writer ?: return null)
    closingJob = job
    _closing.value = true
    return job
  }

  /**
   * La chiusura, **fuori dal lucchetto**: può durare secondi (un codificatore che non risponde), e chi tocca «Annulla» sul
   * thread principale non deve aspettarla. Può leggere [written], [envelope] e [active] perché finché [closingJob] c'è nessun
   * altro comando li cambia, tranne [discardEvenIfSaving], che butta tutto. Da quel momento il percorso può essere di un
   * altro registratore: ogni cosa che si scrive o si toglie **per nome** passa da [Closing.onDisk].
   */
  private fun close(job: Closing): FluidRecorderStatus {
    halt()
    // Una cattura che si era fermata da sola ha perso almeno il blocco che non si è scritto.
    val whole = _status.value !is FluidRecorderStatus.Failed
    val closed = job.output.closeKeeping { job.onDisk { job.target.delete() } }
    if (closed.samples == 0L && !closed.complete) {
      return FluidRecorderStatus.Failed(FluidMicrophoneFailure.Unknown, closed.error)
    }
    val target = job.target
    var shape: FluidAudioEnvelope = envelope.snapshot()
    var duration = written * 1000L / active.sampleRate
    if (!closed.complete) {
      duration = minOf(duration, closed.samples * 1000L / active.sampleRate)
      shape = FluidAudioEnvelopes.slice(shape, 0L, duration)
    }
    var trimmed = false
    if (config.trimSilence && !job.discarded) {
      val bounds = FluidAudioSilence.trimBounds(shape)
      if (bounds != null && (bounds.first > 0L || bounds.last + 1 < shape.durationMillis)) {
        val cut = runCatching { FluidAudioTrim.trim(target, active.format, bounds.first, bounds.last + 1, job::onDisk) }.getOrDefault(false)
        if (cut) {
          shape = FluidAudioEnvelopes.slice(shape, bounds.first, bounds.last + 1)
          duration = bounds.last + 1 - bounds.first
          trimmed = true
        }
      }
    }
    if (!target.isFile) {
      return FluidRecorderStatus.Failed(FluidMicrophoneFailure.Unknown, IOException("Registrazione non disponibile"))
    }
    if (config.saveEnvelope) job.onDisk { runCatching { FluidAudioEnvelopes.save(target, shape) } }
    return FluidRecorderStatus.Finished(
      FluidRecording(target, duration, shape, active.format, trimmed, complete = whole && closed.complete),
    )
  }

  /** Scrive com'è finita la chiusura, in un colpo solo: o [discardEvenIfSaving] è arrivato prima, o il file è consegnato. */
  private fun settle(job: Closing, outcome: FluidRecorderStatus) {
    val delivered = synchronized(lock) {
      file = null
      writer = null
      closingJob = null
      val recording = (outcome as? FluidRecorderStatus.Finished)?.recording.takeUnless { job.discarded }
      if (job.discarded) {
        // Il file è già via ([discardEvenIfSaving]): qui il suo nome può essere di un altro. La cattura può avere aggiunto
        // un ultimo blocco.
        wipe()
      } else {
        if (recording != null) accumulatedNanos = recording.durationMillis * 1_000_000L
        _status.value = outcome
      }
      // Per ultimo: chi guarda non vede mai «non sto chiudendo» con lo stato di prima.
      _closing.value = saves.get() > 0
      recording
    }
    job.result.complete(delivered)
  }

  /** Niente più onda e tempo: il registratore è a riposo. Sotto il lucchetto. */
  private fun wipe() {
    envelope.clear()
    written = 0L
    accumulatedNanos = 0L
    _status.value = FluidRecorderStatus.Idle
  }

  /**
   * Butta la registrazione in corso: il file si cancella, il registratore torna a riposo, e quando torna il microfono è
   * spento. È anche la pulizia di una schermata che se ne va, quindi **non tocca ciò che si è chiesto di salvare**: dopo
   * [stop], finché [closing] è vero, non fa niente e il salvataggio va avanti. Una registrazione già consegnata
   * ([FluidRecorderStatus.Finished]) resta: quel file è dell'app. Per un «Annulla» toccato apposta: [discardEvenIfSaving].
   */
  fun discard() {
    synchronized(lock) {
      if (saving) return
      halt()
      writer?.abandon()
      writer = null
      file?.let { FluidAudioEnvelopes.sidecar(it).delete() }
      file = null
      wipe()
    }
  }

  /**
   * R39-AB · **Butta la registrazione anche mentre [stop] la sta salvando.** Solo per un gesto chiaro della persona (il tasto
   * «Annulla» accanto a «Salvo…»): mai come pulizia all'uscita di una schermata, dove va [discard].
   *
   * Torna subito. Il file si cancella adesso, [status] è [FluidRecorderStatus.Idle] e quello [stop] torna null. Fuori da un
   * salvataggio fa come [discard]. Falso solo se è arrivato tardi: la registrazione è già consegnata
   * ([FluidRecorderStatus.Finished]), il file è dell'app e qui non si tocca.
   *
   * **Il microfono.** Di solito si spegne entro un blocco ([FluidRecorderConfig.frameMillis]). Se in quel momento è il
   * codificatore a essere fermo può restare acceso fino a due secondi e mezzo, con [status] già `Idle`; quell'audio si
   * butta. [closing] lo dice: è spento per certo quando [closing] è falso. Chi mostra la spia del microfono la tenga accesa
   * finché [closing] è vero; fino ad allora anche [start] è falso.
   */
  fun discardEvenIfSaving(): Boolean {
    synchronized(lock) {
      if (saving) {
        val job = closingJob ?: beginClosing()
        if (job != null) {
          job.discard()
          resumedAtNanos = 0L
          wipe()
          return true
        }
      }
      if (_status.value is FluidRecorderStatus.Finished) return false
      discard()
      return true
    }
  }

  /**
   * Dopo una registrazione finita o fallita, torna a riposo (l'onda resta finché non se ne comincia un'altra). Dopo una
   * cattura fallita da sola, il file scritto fin lì si butta: per tenerlo, [stop] prima. Durante [closing] non fa niente.
   */
  fun reset() {
    synchronized(lock) {
      if (saving) return
      if (_status.value is FluidRecorderStatus.Finished || _status.value is FluidRecorderStatus.Failed) {
        closeLeftover()
        _status.value = FluidRecorderStatus.Idle
      }
    }
  }

  /**
   * Butta lo scrittore che una cattura fallita da sola ([failAsync] → [FluidRecorderStatus.Failed]) ha lasciato aperto,
   * se né [stop] né [discard] l'hanno preso (R1, scelta di Alessio del 26 novembre 2026): il file a metà si chiude e si
   * cancella, invece di restare aperto fino al garbage collector. Sotto il lucchetto.
   */
  private fun closeLeftover() {
    val output = writer ?: return
    halt()
    writer = null
    file = null
    output.abandon()
  }

  private fun interrupt() {
    pauseInternal(interrupted = true)
  }

  private fun pauseInternal(interrupted: Boolean) = synchronized(lock) {
    if (saving) return@synchronized
    val recording = _status.value as? FluidRecorderStatus.Recording ?: return@synchronized
    halt()
    _status.value = FluidRecorderStatus.Paused(recording.file, interrupted)
  }

  private fun openWriter(target: File): FluidAudioWriter = when (active.format) {
    FluidRecordingFormat.Wav -> FluidWavWriter(target, active.sampleRate)
    FluidRecordingFormat.Aac -> FluidAacWriter(target, active.sampleRate, active.aacBitRate)
  }

  /**
   * R39-AB · Vero se c'è ancora il posto per chiudere un file di [samples] campioni ([aacClosingBytes]). Il WAV non ne ha
   * bisogno: la sua intestazione sta già sul disco. Un disco che non dice quanto posto ha non ferma niente.
   */
  private fun spaceLeft(target: File, samples: Long): Boolean =
    !measured || active.format != FluidRecordingFormat.Aac || freeSpace(target) >= aacClosingBytes(samples)

  /**
   * Fa partire il thread della cattura; il microfono lo apre lui. Vero se il microfono è partito, e allora [recording]
   * scrive lo stato prima che la cattura cominci (R1): un microfono perso o un file che non si scrive al primo blocco
   * trovano già `Recording`, e il loro `Paused` o `Failed` non si perde sotto un `Recording` scritto dopo.
   */
  private fun launch(recording: () -> Unit): Boolean {
    val ready = java.util.concurrent.CountDownLatch(1)
    val go = java.util.concurrent.CountDownLatch(1)
    var started = false
    running = true
    val capture = Thread({
      started = source.start(active.sampleRate)
      ready.countDown()
      if (!started) {
        running = false
        return@Thread
      }
      try {
        go.await()
        capture()
      } finally {
        source.stop()
      }
    }, "FluidAudioRecorder")
    capture.start()
    ready.await()
    if (!started) {
      capture.join()
      _status.value = FluidRecorderStatus.Failed(source.failure)
      return false
    }
    thread = capture
    resumedAtNanos = clock()
    recording()
    go.countDown()
    return true
  }

  /** Ferma il thread della cattura e aspetta che abbia scritto l'ultimo blocco. */
  private fun halt() {
    val capture = thread ?: return
    running = false
    if (capture !== Thread.currentThread()) capture.join()
    thread = null
    resumedAtNanos = 0L
    // L'orologio si allinea ai campioni: in pausa il tempo mostrato e' esattamente quello del file.
    accumulatedNanos = written * 1_000_000_000L / active.sampleRate
  }

  private fun capture() {
    val frameSamples = (active.sampleRate * config.frameMillis / 1000).coerceAtLeast(1)
    val frame = ShortArray(frameSamples)
    // Un valore dell'onda ogni `frameSamples` campioni, anche se il microfono ne da' di piu' o di meno per lettura.
    var bucketFill = 0
    var bucketSum = 0.0
    var silentReads = 0
    // Il posto sul disco si guarda una volta per secondo di audio.
    var spaceCheck = written + active.sampleRate
    while (running) {
      val n = source.read(frame)
      if (n < 0) {
        failAsync(source.failure)
        return
      }
      if (n == 0) {
        if (++silentReads >= EmptyReadsLimit) {
          failAsync(FluidMicrophoneFailure.Lost)
          return
        }
        continue
      }
      silentReads = 0
      try {
        if (written >= spaceCheck) {
          spaceCheck = written + active.sampleRate
          if (file?.let { spaceLeft(it, written) } == false) throw IOException(NoSpace)
        }
        writer?.write(frame, n)
      } catch (error: Exception) {
        // Anche le eccezioni del codificatore (IllegalStateException, CodecException): sul thread della cattura una
        // non presa chiuderebbe l'app (R1).
        failAsync(FluidMicrophoneFailure.Unknown, error)
        return
      }
      written += n
      if (FluidAudioLevel.isClipping(FluidAudioLevel.peak(frame, 0, n))) lastClipNanos = clock()
      var i = 0
      while (i < n) {
        val take = minOf(n - i, frameSamples - bucketFill)
        for (k in i until i + take) {
          val s = frame[k].toDouble()
          bucketSum += s * s
        }
        bucketFill += take
        i += take
        if (bucketFill == frameSamples) {
          val rms = (kotlin.math.sqrt(bucketSum / frameSamples) / 32768.0).toFloat()
          envelope.append(FluidAudioLevel.fromRms(rms))
          bucketFill = 0
          bucketSum = 0.0
        }
      }
      val clipped = clock() - lastClipNanos < ClipHoldNanos && lastClipNanos != Long.MIN_VALUE
      if (clipped != _clipping.value) _clipping.value = clipped
    }
  }

  /**
   * Un errore dal thread della cattura: la pausa (il file scritto finora resta, si puo' riprendere o finire) o lo stato
   * che lo dice. Senza prendere il lucchetto: chi l'ha preso puo' star aspettando proprio questo thread.
   */
  private fun failAsync(reason: FluidMicrophoneFailure, cause: Throwable? = null) {
    running = false
    resumedAtNanos = 0L
    accumulatedNanos = written * 1_000_000_000L / active.sampleRate
    val current = _status.value
    if (current is FluidRecorderStatus.Recording) {
      val next = if (reason == FluidMicrophoneFailure.Busy || reason == FluidMicrophoneFailure.Lost) {
        FluidRecorderStatus.Paused(current.file, interrupted = true)
      } else {
        FluidRecorderStatus.Failed(reason, cause)
      }
      _status.compareAndSet(current, next)
    }
  }

  private companion object {
    /** Letture vuote di fila prima di dire perso il microfono: mezzo secondo a 20 ms. */
    const val EmptyReadsLimit = 25

    /** Lo stesso testo del sistema, così un'app riconosce il disco pieno in un modo solo. */
    const val NoSpace = "ENOSPC (No space left on device)"

    /** Quanto resta acceso l'avviso del suono che taglia dopo l'ultimo campione tagliato. */
    const val ClipHoldNanos = 1_000_000_000L
  }
}
