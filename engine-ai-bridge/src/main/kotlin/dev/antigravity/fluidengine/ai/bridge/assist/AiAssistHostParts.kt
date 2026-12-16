package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.serialization.json.JsonObject

/**
 * R38 · P-31a · **Un pezzo dell'ospite** che porta una capacita' negoziata del protocollo 5 coi suoi metodi: il punto
 * d'aggancio dei pacchetti dopo, perche' aggiungano soprattutto file nuovi invece di toccare `AiAssistHost`,
 * `AiAssistHostProvider` e `negotiate`. PampAI li passa all'ospite (`AiAssistHost(parts = listOf(…))`) come oggi passa la
 * dettatura; un'app non ne puo' fare (il costruttore e' dell'engine).
 *
 * Ogni pezzo dice:
 * - [feature], la riga della tabella ([AiAssistFeature]): l'ospite la offre in `negotiate` solo col 5 e `assist_history`;
 * - [methods], i metodi nuovi del ponte (`image_edit`, `transcribe_status`, …): `AiAssistHostProvider.call` li smista
 *   **dopo lo stesso cancello** (firma, pacchetto dal sistema) e il pezzo rifa' la tabella, il blocco e il sì
 *   (`AiAssistHost.consentRefusal(pkg, needs)`);
 * - [scopeBlock], il suo blocco in `assist_scope` (`imageEdit`, `transcribe`, …), solo col 5;
 * - [consentChanged], la revoca di un sì (il «no» all'app o al suo bisogno): ferma subito il lavoro in corso. Arriva prima
 *   che l'ospite tolga i risultati di quel bisogno ([AiAssistResultRegistry.revokeNeed]);
 * - [callerGone], la morte dell'app che ha aperto una sua richiesta col canale di ritorno; [inFlight] e [cancelAll], i
 *   suoi lavori per [AiAssistHost.inFlight] e [AiAssistHost.cancelAll].
 *
 * Per consegnare un file il pezzo usa [AiAssistHost.publishResult] (pubblica solo se il sì c'e' ancora), dopo aver
 * prenotato il posto con `AiAssistResultRegistry.admit` prima di spendere.
 *
 * I pacchetti previsti: P-32 `assist_image_edit`, P-36a `assist_transcribe`, P-40 `assist_correct`, P-35 `assist_images` e
 * `assist_web`, P-39 `assist_dictate_chunks`. Il cliente impara la stessa capacita' con una riga in [AiAssistFeatures.Known].
 */
abstract class AiAssistHostPart internal constructor() {
  /** La capacita' che il pezzo porta. */
  internal abstract val feature: AiAssistFeature

  /** I metodi del pezzo (nome → chi risponde). Non possono avere il nome di un metodo dell'ospite. */
  internal open val methods: Map<String, AiAssistPartMethod> get() = emptyMap()

  /** Il pezzo riceve l'ospite, una volta, alla sua nascita (per il registro dei risultati, il sì, la tabella). */
  internal open fun attach(host: AiAssistHost) {}

  /**
   * R39-AB · Un metodo arrivato prima che il pezzo sia agganciato (il suo archivio si sta aprendo), da un'app che ha il sì.
   * Il pezzo può ricordare la richiesta per l'aggancio, senza aspettarlo e senza leggere l'archivio, e torna il rifiuto che
   * lo dice all'app. Null: niente da ricordare, l'app riceve il solito «non ancora pronto».
   */
  internal open fun whileOpening(packageName: String, method: String, request: JsonObject?): AiAssistError? = null

  /** Il blocco di `assist_scope` per [caller] (gia' nella tabella, non bloccato), col 5; null: niente. */
  internal open fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? = null

  /**
   * Un sì di [packageName] e' cambiato ([need] e' `app` per il sì all'app): una revoca ferma il lavoro in corso. Arriva
   * **prima** che l'ospite tolga i risultati di quel bisogno.
   */
  internal open fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {}

  /**
   * L'app [packageName] e' morta (il canale di ritorno della richiesta [sessionId], che non e' dell'ospite): il pezzo decide
   * se il lavoro va avanti (una modifica pagata presa, come la dettatura) o si ferma. Le immagini trovate le toglie l'ospite.
   */
  internal open fun callerGone(packageName: String, sessionId: String) {}

  /** I lavori del pezzo in corso per [packageName] (per [AiAssistHost.inFlight]). */
  internal open fun inFlight(packageName: String): Int = 0

  /**
   * R38 · P-32 · I lavori del pezzo che contano nei posti delle **domande** ([AiAssistLimits.maxPerApp], `maxTotal`) di
   * [packageName] (null: di tutte le app). Di serie nessuno: una trascrizione lunga non occupa i posti delle domande; una
   * modifica delle foto si (Allegato A § 4).
   */
  internal open fun askLoad(packageName: String?): Int = 0

  /** PampAI chiude, o l'utente spegne l'assistenza: il pezzo ferma tutti i suoi lavori ([AiAssistHost.cancelAll]). */
  internal open fun cancelAll() {}
}

/**
 * R38 · P-31a · Chi risponde a un metodo di un pezzo: il chiamante verificato dal sistema, la richiesta, il canale di
 * ritorno dell'app (se il metodo lo porta, come `image_edit`). Torna la risposta e, per un lavoro col canale di ritorno, la
 * sessione a cui il provider lega il gettone e la morte dell'app (come `dictate`).
 */
internal fun interface AiAssistPartMethod {
  fun call(caller: AiAssistCaller, request: JsonObject?, listener: AiAssistListener?): AiAssistHost.AskOutcome
}
