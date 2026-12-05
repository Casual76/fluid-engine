package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.96 (E-65 ed E-73 di Pampa Archive) · Le frasi per una persona di un video o di un audio che non si riproduce: il
 * testo di [FluidMediaSession.error]. Le usano i due lettori Media3 dell'engine, `FluidMedia3Session` (engine-viewer) e
 * `FluidPlaybackController` (engine-playback), al posto del messaggio di `PlaybackException` («Source error»). Nel registro
 * di Android vanno il codice tecnico e i nomi delle classi della catena di cause, mai il messaggio né l'eccezione con quelli
 * delle cause (per un file spostato è il percorso: R7-C2). Stanno qui, accanto al contratto della sessione, perché i due
 * moduli vedono engine-ui e non si vedono fra
 * loro: un'app che le cambia lo fa una volta per tutti e due.
 *
 * Di serie quelle della lingua del processo, italiano o inglese; un'app con parole sue le cambia una volta all'avvio:
 *
 * ```kotlin
 * FluidMediaErrorStrings.current = FluidMediaErrorStrings.english().copy(network = "Offline: try again later")
 * ```
 *
 * [describe] sceglie la frase dal codice di Media3 (`PlaybackException.errorCode`), un numero: qui Media3 non serve.
 */
@Immutable
data class FluidMediaErrorStrings(
  val notFound: String = "Il file non si trova: forse è stato spostato o eliminato",
  val noPermission: String = "Non c'è il permesso di leggere questo file",
  val network: String = "Il file non arriva: controlla la connessione e riprova",
  val unreadable: String = "Il file non si legge",
  val damaged: String = "Il file sembra rovinato",
  val unsupported: String = "Questo formato non si riproduce qui",
  val deviceCannot: String = "Questo dispositivo non riesce a riprodurre il file",
  val audioOutput: String = "L'audio del dispositivo non risponde: riprova tra poco",
  val protectedFile: String = "Il file è protetto e qui non si riproduce",
  val failed: String = "Il file non si riproduce",
) {
  /**
   * La frase di un errore di Media3 dal suo codice: file non trovato, permesso, rete, file che non si legge o rovinato,
   * formato non supportato, decodificatore del dispositivo, uscita audio, protezione (DRM); per gli altri [failed]. Un
   * codice dell'app (da `PlaybackException.CUSTOM_ERROR_CODE_BASE`, un milione, in su) tiene il suo [message], se c'è:
   * l'ha scritto l'app.
   */
  fun describe(errorCode: Int, message: String? = null): String = when {
    errorCode >= CustomErrorCodeBase -> message?.takeIf { it.isNotBlank() } ?: failed
    errorCode == 2005 -> notFound // ERROR_CODE_IO_FILE_NOT_FOUND
    errorCode == 2006 -> noPermission // ERROR_CODE_IO_NO_PERMISSION
    // Rete: connessione, attesa, risposta HTTP, tipo di contenuto, traffico in chiaro non permesso.
    errorCode in 2001..2004 || errorCode == 2007 -> network
    errorCode / 1000 == 2 -> unreadable // gli altri errori d'ingresso e uscita
    errorCode == 3003 || errorCode == 3004 -> unsupported // contenitore o manifest non supportato
    errorCode / 1000 == 3 -> damaged // contenitore o manifest rovinato
    errorCode == 4005 -> unsupported // ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
    errorCode / 1000 == 4 -> deviceCannot // decodificatore: non parte, non regge il formato, cede
    errorCode / 1000 == 5 -> audioOutput // AudioTrack
    errorCode / 1000 == 6 -> protectedFile // DRM
    else -> failed
  }

  companion object {
    /**
     * Le frasi in uso. Di serie quelle della lingua del processo ([FluidLanguage.current]), e seguono un cambio di
     * lingua; un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidMediaErrorStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidMediaErrorStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidMediaErrorStrings() }, { english() })

    /** `PlaybackException.CUSTOM_ERROR_CODE_BASE`: da qui in su i codici li sceglie l'app. */
    private const val CustomErrorCodeBase = 1_000_000

    /** Le frasi di una lingua: `FluidMediaErrorStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidMediaErrorStrings = ByLanguage.of(language)

    /** Le stesse frasi in inglese. */
    fun english(): FluidMediaErrorStrings = FluidMediaErrorStrings(
      notFound = "The file can’t be found: it may have been moved or deleted",
      noPermission = "There’s no permission to read this file",
      network = "The file can’t be reached: check the connection and try again",
      unreadable = "The file can’t be read",
      damaged = "The file seems to be damaged",
      unsupported = "This format can’t be played here",
      deviceCannot = "This device can’t play the file",
      audioOutput = "The device’s audio isn’t responding: try again shortly",
      protectedFile = "The file is protected and can’t be played here",
      failed = "The file can’t be played",
    )
  }
}
