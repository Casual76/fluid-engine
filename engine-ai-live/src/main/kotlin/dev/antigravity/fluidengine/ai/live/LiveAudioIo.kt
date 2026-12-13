package dev.antigravity.fluidengine.ai.live

import kotlinx.coroutines.flow.Flow

/** Il formato di un flusso PCM: sempre 16 bit little-endian, mono. */
data class PcmSpec(val sampleRate: Int, val channels: Int = 1) {
  init {
    require(sampleRate > 0) { "frequenza non valida" }
    require(channels == 1) { "la voce dal vivo e' mono" }
  }

  /** I millisecondi di [bytes] byte in questo formato. */
  fun millisOf(bytes: Int): Long = bytes / 2L * 1000L / sampleRate
}

/** Un fotogramma del microfono: PCM 16 bit little-endian mono, alla frequenza [sampleRate] (20–40 ms ciascuno). */
class PcmFrame(val pcm: ByteArray, val sampleRate: Int) {
  init {
    require(sampleRate > 0 && pcm.size % 2 == 0) { "fotogramma PCM non valido" }
  }

  val millis: Long get() = pcm.size / 2L * 1000L / sampleRate

  override fun toString(): String = "PcmFrame(${pcm.size} byte, $sampleRate Hz)"
}

/** Chi cancella l'eco: la sorgente da se' ([Platform]), l'effetto `AcousticEchoCanceler` acceso ([Effect]), nessuno ([None]). */
enum class EchoCancel { Platform, Effect, None }

/** Cosa ha trovato l'audio all'apertura. Va nel registro diagnostico: niente audio, solo questo. */
data class LiveAudioReport(val echo: EchoCancel, val inputRate: Int, val route: LiveRoute)

/**
 * P-65a · **L'audio della voce dal vivo**, separato dalla sessione perche' la sessione si provi in JVM. Uno solo, qui in
 * engine-ai-live. In questa parte c'e' il contratto e il finto (`FakeLiveAudioIo` nei testFixtures); l'implementazione
 * Android (sorgente `VOICE_COMMUNICATION`, `MODE_IN_COMMUNICATION`, `AcousticEchoCanceler`, `AudioTrack` a 24 kHz, il
 * focus, le cuffie) e' della P-65b.
 *
 * Il ricampionamento del microfono a 16 kHz lo fa la sessione: i fotogrammi possono arrivare a 48 kHz.
 */
interface LiveAudioIo {
  /**
   * Apre microfono e riproduzione. [input] e' la frequenza preferita (16 kHz), [output] quella del servizio (24 kHz).
   * Un errore (il permesso, il dispositivo occupato) si lancia: la sessione non parte e lo dice.
   */
  fun open(input: PcmSpec, output: PcmSpec, route: LiveRoute): LiveAudioReport

  /** I fotogrammi del microfono, finche' l'audio e' aperto. Si raccoglie una volta. */
  val frames: Flow<PcmFrame>

  /** Accoda [pcm] (16 bit, alla frequenza di uscita) alla riproduzione. Non blocca. */
  fun play(pcm: ByteArray)

  /**
   * Svuota **subito** la coda di riproduzione (l'interruzione: obiettivo silenzio entro 150 ms). Restituisce i ms davvero
   * suonati **dall'apertura**, contati fino al taglio: la parte buttata non si conta.
   */
  fun flush(): Long

  /** I ms suonati dall'apertura, fino a adesso. */
  val playedMillis: Long

  /** 0–1, il livello dei campioni nel momento in cui vanno all'altoparlante (non quando arrivano): guida il fascio di P-78. */
  fun outputLevel(): Float

  /** Cambia l'uscita; restituisce quella davvero scelta (cuffie staccate: l'altoparlante). */
  fun setRoute(route: LiveRoute): LiveRoute

  /** Chiude tutto. Si puo' chiamare piu' volte; dopo, [frames] finisce. */
  fun close()
}
