package dev.antigravity.fluidengine.ai.speech

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ReadyProvider
import dev.antigravity.fluidengine.ai.provider.TranscribeOptions
import dev.antigravity.fluidengine.ai.provider.Transcript
import dev.antigravity.fluidengine.ai.provider.TranscriptionTiming
import java.io.File
import dev.antigravity.fluidengine.ai.net.BadReason

/** Chi ha trascritto e cosa. */
data class Transcription(
  val text: String,
  val provider: ProviderId,
  val model: String,
  val transcript: Transcript? = null,
) {
  constructor(text: String, provider: ProviderId, model: String) : this(text, provider, model, null)

  fun copy(text: String = this.text, provider: ProviderId = this.provider, model: String = this.model): Transcription =
    Transcription(text, provider, model, transcript)
}

/**
 * La trascrizione segue l'ordine dei provider scelto per la voce: il primo con chiave prova, i
 * successivi sono riserva. Un diniego ([dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied]),
 * una chiave o una lingua rifiutata e un pezzo troppo grande fermano il giro. La lingua nulla lascia il
 * rilevamento al servizio.
 *
 * **Nota su `key_billing` e [kotlinx.coroutines.CancellationException] (P-31c / P-37):**
 * [dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied] estende intenzionalmente
 * [kotlinx.coroutines.CancellationException] affinché un diniego di fatturazione (`key_billing`) o di
 * selezione (`selection_changed`) non venga mangiato come failover silenzioso verso altri provider cloud.
 * I chiamanti che hanno un `catch (e: CancellationException) { throw e }` e vogliono gestire `key_billing`
 * (ad esempio chiedere lo stato della chiave o ripiegare su STT locale/Android nella dettatura breve) devono
 * intercettare [dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied] **prima** di
 * [kotlinx.coroutines.CancellationException].
 *
 * **R39 · P-88:** il diniego porta il servizio che l'ha pronunciato
 * ([dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied.provider]): per i log di un'app con piu' servizi,
 * `denied.provider` dice se a dire no e' stato Groq, Gemini, OpenRouter o Mistral. Se chi l'ha lanciato non lo sapeva,
 * lo mette qui `Transcriber`, dal servizio che stava interrogando.
 */
class Transcriber(private val providers: suspend () -> List<ReadyProvider>) {

  /** Firma storica. La riserva è ammessa solo per la dettatura. */
  suspend fun transcribe(audio: File, language: String?, hint: String?): Transcription = dictate(audio, language, hint)

  suspend fun dictate(
    audio: File,
    language: String?,
    hint: String?,
    timestamps: TranscriptionTiming = TranscriptionTiming.NONE,
    mime: String = "audio/wav",
  ): Transcription = run(audio, mime, language, hint, timestamps, longJob = false)

  /** Il percorso esteso è per un pezzo, anche con NONE. Un altro invio richiede una nuova scelta dell'ospite. */
  suspend fun transcribe(
    audio: File,
    language: String?,
    hint: String?,
    timestamps: TranscriptionTiming = TranscriptionTiming.NONE,
    mime: String = "audio/wav",
  ): Transcription = run(audio, mime, language, hint, timestamps, longJob = true)

  private suspend fun run(
    audio: File, mime: String, language: String?, hint: String?, timestamps: TranscriptionTiming, longJob: Boolean,
  ): Transcription {
    var last: AiError? = null
    for (ready in providers()) {
      val model = ready.sttModel ?: continue
      try {
        val options = TranscribeOptions(model, language, hint, timestamps, longJob)
        val transcript = ready.provider.transcribe(audio, mime, options)
        return Transcription(transcript.text.trim(), ready.provider.id, transcript.servedModel ?: model, transcript)
      } catch (denied: ProviderAdmissionDenied) {
        // R39 · P-88: un diniego di chi non sapeva di che servizio fosse (il registro del budget dell'app) lo impara qui,
        // da chi stava chiedendo. Lo stesso oggetto, lo stesso giro che si ferma: il servizio dopo non parte.
        throw denied.attributedTo(ready.provider.id)
      } catch (e: AiError) {
        if (longJob || e is AiError.Unauthorized || e is AiError.Parse ||
          (e is AiError.BadRequest && e.reason != BadReason.MODEL_UNAVAILABLE)) throw e
        last = e
      }
    }
    throw last ?: AiError.Unauthorized("nessun provider per la trascrizione")
  }

  companion object {
    /** Il prompt di Whisper vale al massimo 224 token: 800 caratteri ci stanno. */
    const val HINT_MAX_CHARS = 800

    /** Quanti nomi propri si danno a Whisper, di serie (3.0.0: e' un parametro di [hint]; FluidWeather ne dava 12). */
    const val MAX_HINT_WORDS = 20

    /**
     * Il suggerimento di vocabolario per Whisper: una frase sul dominio dell'app ("Domande sul
     * registro elettronico: voti, compiti, ...") e i nomi propri che l'utente potrebbe dire.
     */
    fun hint(domainHint: String, vocabulary: List<String>, maxWords: Int = MAX_HINT_WORDS): String {
      val words = vocabulary.filter { it.isNotBlank() }.take(maxWords.coerceAtLeast(0)).joinToString(", ")
      return (if (words.isEmpty()) domainHint else "$domainHint $words.").take(HINT_MAX_CHARS)
    }
  }
}
