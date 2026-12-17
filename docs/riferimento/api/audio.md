<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/audio.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-audio

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-audio/audio/FluidAudioEnvelopes.kt`

- `object FluidAudioEnvelopes` — L'**onda di un file** (F8.13): l'inviluppo che disegnano `FluidAudioWaveform` e `FluidAudioTimeline`, per un audio che non è stato registrato adesso.
  - `fun sidecar(audio: File): File` — Il file dell'onda salvata accanto a [audio]: lo stesso nome con `.fluidwave` in coda.
  - `fun save(audio: File, envelope: FluidAudioEnvelope)` — Salva [envelope] accanto ad [audio].
  - `suspend fun load(audio: File, bucketMillis: Int = FluidAudioEnvelope.DefaultBucketMillis): FluidAudioEnvelope?` — L'onda di [audio]: quella salvata accanto se c'è e non è più vecchia del file, se no decodificata (e salvata, se si può scrivere nella cartella). Null se il file non si legge.
  - `suspend fun decode(context: Context, uri: Uri, bucketMillis: Int = FluidAudioEnvelope.DefaultBucketMillis): FluidAudioEnvelope?` — L'onda di un audio qualunque per [uri] (`content://`, `file://`, `android.resource://`), decodificato.
  - `fun fromWav(input: InputStream, bucketMillis: Int = FluidAudioEnvelope.DefaultBucketMillis): FluidAudioEnvelope` — L'onda di un WAV letto da [input]: PCM intero a 8, 16, 24 o 32 bit, da 1 a 8 canali (mescolati). Un WAV d'altro tipo (in virgola mobile, compresso) è un'[IOException]: lo si passa a [decode].
  - `fun slice(envelope: FluidAudioEnvelope, fromMillis: Long, toMillis: Long): FluidAudioEnvelope` — Il tratto [fromMillis]..[toMillis] di [envelope], ripartendo da zero: l'onda di un file tagliato.
- `object FluidAudioTrim` — Il **taglio** di un file registrato fra due tempi (F8.13): quello che il registratore fa ai silenzi in testa e in coda. Il WAV si taglia copiando i byte; l'AAC in M4A copiando i pacchetti con `MediaExtractor` e `MediaMuxer`, senza ricodificare (un pacchetto AAC è 21 ms a 48 kHz: il taglio cade al pacchetto più vicino). Il file si sostituisce solo a taglio riuscito, in un'unica operazione atomica.
  - `fun trim(file: File, format: FluidRecordingFormat, fromMillis: Long, toMillis: Long): Boolean` — Taglia [file] a [fromMillis]..[toMillis]. Se non riesce, restituisce falso e il file resta com'era. Due chiamate sullo stesso file operano in ordine.

## `engine-audio/audio/FluidAudioRecorder.kt`

- `data class FluidRecorderConfig(val sampleRate: Int = 48_000, val format: FluidRecordingFormat = FluidRecordingFormat.Aac, val aacBitRate: Int = FluidRecordingQuality.Standard.bitRate, val trimSilence: Boolean = false, val saveEnvelope: Boolean = true, val frameMillis: Int = FluidAudioEnvelope.DefaultBucketMillis, val microphone: FluidMicrophoneConfig = FluidMicrophoneConfig())` — Come si registra con [FluidAudioRecorder].
  - `val quality: FluidRecordingQuality?` — La preimpostazione di questa configurazione, o null se il formato non è una delle quattro.
  - `fun with(quality: FluidRecordingQuality): FluidRecorderConfig` — La stessa configurazione con la qualità [quality]: il formato, i bit al secondo e la frequenza.
- `data class FluidRecording(val file: File, val durationMillis: Long, val envelope: FluidAudioEnvelope, val format: FluidRecordingFormat, val trimmed: Boolean = false, val complete: Boolean = true)` — Una registrazione finita: il file, quanto dura, la sua onda. [durationMillis] ed [envelope] dicono quel che il file fa riascoltare davvero, anche quando non è [complete].
  - `fun copy(file: File = this.file, durationMillis: Long = this.durationMillis, envelope: FluidAudioEnvelope = this.envelope, format: FluidRecordingFormat = this.format, trimmed: Boolean = this.trimmed): FluidRecording` — **DEPRECATO: Firma mantenuta per la compatibilità binaria.**
- `sealed interface FluidRecorderStatus` — Dove è un [FluidAudioRecorder].
  - `data object Idle : FluidRecorderStatus` — Niente in corso.
  - `data class Recording(val file: File) : FluidRecorderStatus` — Registra in [file].
  - `data class Paused(val file: File, val interrupted: Boolean) : FluidRecorderStatus` — In pausa. [interrupted] vero se l'ha decisa il telefono (una chiamata, un'altra app col suono o col microfono).
  - `data class Finished(val recording: FluidRecording) : FluidRecorderStatus` — Finita: la registrazione è pronta.
  - `data class Failed(val reason: FluidMicrophoneFailure, val cause: Throwable? = null) : FluidRecorderStatus` — Il microfono non ha collaborato, o il file non si è potuto scrivere.
- `class FluidAudioRecorder(private val source: FluidPcmSource, val config: FluidRecorderConfig = FluidRecorderConfig(), private val clock: () -> Long = System::nanoTime)` — Il **registratore** di un memo (F8.13, idea `registratore-vocale`): registra in un file solo, con **pausa e ripresa** (la ripresa scrive in coda, senza buchi), l'**onda viva** ([envelope], che cresce mentre registra), il **livello che non satura** ([FluidAudioLevel]) e l'avviso quando il suono taglia ([clipping]), le **interruzioni** del telefono (va in pausa da solo, [FluidRecorderStatus.Paused] con `interrupted`),…
  - `val status: StateFlow<FluidRecorderStatus>` — Dove è il registratore.
  - `val clipping: StateFlow<Boolean>` — Vero quando nell'ultimo secondo un campione ha toccato il fondo scala: il suono è troppo forte o troppo vicino.
  - `val closing: StateFlow<Boolean>` — R39-AB · Vero mentre [stop] chiude il file. Di solito un attimo; qualche secondo se il codificatore non risponde. Il microfono si spegne appena finisce l'ultimo blocco (se è il codificatore a tenerlo fermo, al più due secondi e mezzo) e [status] resta quello di prima, finché non diventa `Finished` o `Failed`. Intanto [start] e [resume] sono falsi e [discard] non fa niente.
  - `val envelope: FluidGrowingAudioEnvelope` — L'onda della registrazione in corso: un valore ogni [FluidRecorderConfig.frameMillis], già nella scala che non satura.
- `val recordingConfig: FluidRecorderConfig get()` — La configurazione della registrazione in corso (o dell'ultima): [config] con la qualità scelta a [start].
- `fun elapsedMillis(): Long` — Il tempo registrato, in millisecondi: un orologio che scorre liscio mentre registra (non a scatti di 20 ms come i campioni) e si ferma in pausa. A fine registrazione è la durata del file.
- `fun start(target: File, quality: FluidRecordingQuality? = null): Boolean` — Comincia una registrazione in [target] (la cartella si crea). Falso se c'è già una registrazione in corso, se il file non si apre o se il microfono non parte ([status] dice perché). Falso anche mentre [stop] chiude ancora quella di prima ([closing]): non aspetta e non cambia [status], il microfono resta spento. Riprovare quando [closing] è falso.
- `fun pause()` — Mette in pausa: il microfono si spegne (e con lui l'indicatore della privacy), il file resta aperto.
- `fun resume(): Boolean` — Riprende dopo una pausa, scrivendo in coda allo stesso file. Falso se il microfono non riparte, o durante [closing].
- `suspend fun stop(): FluidRecording?` — Finisce: chiude il file, toglie i silenzi se richiesto, salva l'onda accanto. Torna la registrazione, anche quando manca qualcosa ([FluidRecording.complete] falso), o null se non ce n'era una, se il file non si apre ([status] lo dice) o se intanto [discardEvenIfSaving] l'ha buttata. Da solo non cancella mai dell'audio: un file che non si apre resta sul disco. Sospende sul thread di IO; intanto [closing] è vero.
- `fun discard()` — Butta la registrazione in corso: il file si cancella, il registratore torna a riposo, e quando torna il microfono è spento. È anche la pulizia di una schermata che se ne va, quindi **non tocca ciò che si è chiesto di salvare**: dopo [stop], finché [closing] è vero, non fa niente e il salvataggio va avanti. Una registrazione già consegnata ([FluidRecorderStatus.Finished]) resta: quel file è dell'app.
- `fun discardEvenIfSaving(): Boolean` — R39-AB · **Butta la registrazione anche mentre [stop] la sta salvando.** Solo per un gesto chiaro della persona (il tasto «Annulla» accanto a «Salvo…»): mai come pulizia all'uscita di una schermata, dove va [discard].
- `fun reset()` — Dopo una registrazione finita o fallita, torna a riposo (l'onda resta finché non se ne comincia un'altra). Dopo una cattura fallita da sola, il file scritto fin lì si butta: per tenerlo, [stop] prima. Durante [closing] non fa niente.

## `engine-audio/audio/FluidAudioWriters.kt`

- `enum class FluidRecordingFormat(val extension: String, val mimeType: String)` — In che file finisce una registrazione. Nuovo nella 4.0 (F8.13).
  - `companion object`
    - `fun of(quality: FluidRecordingQuality): FluidRecordingFormat` — Il formato di una preimpostazione: WAV per quella senza perdita, AAC per le altre.
- `class FluidAacWriter(private val file: File, private val sampleRate: Int, bitRate: Int) : FluidAudioWriter` — L'AAC in M4A scritto mentre si registra: il codificatore di Android in modo sincrono sul thread della cattura, e il contenitore MP4 di `MediaMuxer`. I tempi dei pacchetti vengono dal conto dei campioni scritti, quindi una pausa non lascia buchi nel file.

## `engine-audio/audio/FluidMicrophone.kt`

- `interface FluidPcmSource` — L'unico punto Android della cattura: un microfono che dà campioni PCM 16 bit mono. Il registratore lo usa da un thread suo; un microfono finto (le prove, una sorgente diversa) implementa questa interfaccia.
  - `fun start(sampleRate: Int): Boolean` — Vero se il microfono è partito a [sampleRate] Hz.
  - `fun read(frame: ShortArray): Int` — Bloccante: quanti campioni ha scritto in [frame]; < 0 è un errore, 0 è «niente per ora».
  - `fun stop()`
  - `val failure: FluidMicrophoneFailure get()` — Perché non si è potuto registrare, quando [start] o [read] falliscono.
  - `var onInterrupted: (() -> Unit)?` — Chiamata (da un thread qualunque) quando il telefono si riprende il microfono o il suono: il registratore va in pausa.
- `enum class FluidMicrophoneFailure` — Cosa dire all'utente quando il microfono non collabora. Nuovo nella 4.0 (F8.13).
- `data class FluidMicrophoneConfig(val audioSource: Int = MediaRecorder.AudioSource.MIC, val noiseSuppression: Boolean = false, val gainControl: Boolean = false, val requestFocus: Boolean = true)` — Come si apre il microfono di [FluidMicrophone].
  - `companion object`
    - `val speech: FluidMicrophoneConfig` — Il microfono di un assistente: la sorgente del riconoscimento, col soppressore e il guadagno (come `engine-ai`).
- `class FluidMicrophone(context: Context, private val config: FluidMicrophoneConfig = FluidMicrophoneConfig()) : FluidPcmSource` — Il microfono vero: `AudioRecord` a 16 bit mono, il thread di lettura alla priorità audio (rimessa com'era a fine lettura), e le due interruzioni che Android sa dire: - il **fuoco audio** perso (un'altra app comincia a suonare, una chiamata): [onInterrupted];

## `engine-audio/audio/FluidTranscriptionAudio.kt`

- `class FluidTranscriptionPart internal constructor(val file: File, val startMillis: Long, val endMillis: Long, val bytes: Long, val sha256: String)` — Un M4A chiuso e rinominato. Intervallo `[startMillis, endMillis)` nella registrazione originale.
- `object FluidTranscriptionAudio` — Prepara AAC-LC mono a 16 kHz, 48 kbit/s dalla prima traccia audio del file. Lavora su Dispatchers.IO in flusso, senza sovrapposizioni. Usare una cartella privata per lavoro. Il destinatario riceve un file alla volta su IO e ne assume la gestione al ritorno. Annullare la coroutine per interrompere. L'errore o l'annullamento elimina il pezzo non consegnato. Un flusso vuoto o senza conferma di fine è un errore.
  - `suspend fun prepare(source: File, directory: File, onPart: (FluidTranscriptionPart) -> Unit)` — Pezzi brevi da 30 s, sotto il limite di 35 s. La dettatura P-39 richiede invece WAV.
  - `suspend fun prepareLong(source: File, directory: File, onPart: (FluidTranscriptionPart) -> Unit)` — Trascrizione lunga P-36. Tagli ogni dieci minuti, salvo l'ultimo pezzo.
  - `suspend fun prepareLong(source: FileDescriptor, directory: File, onPart: (FluidTranscriptionPart) -> Unit)` — Come [prepareLong] sul descrittore dell'originale già verificato da PampAI. Lo chiude il chiamante.
