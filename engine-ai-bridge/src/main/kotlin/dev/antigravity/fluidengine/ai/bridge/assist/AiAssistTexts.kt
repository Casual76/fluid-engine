package dev.antigravity.fluidengine.ai.bridge.assist

/**
 * Le parole degli errori dell'assistenza, in italiano e in inglese. Sono dell'engine e non di PampAI: l'ospite manda
 * solo il codice ([AiAssistError.code]), cosi' nessun testo di un fornitore (che potrebbe portare una chiave) arriva
 * all'app. Un'app che vuole parole sue le scrive a partire dal codice.
 *
 * F9.11 (scelta di Alessio del 27/11/2026): **PampAI è l'app, Aria è l'assistente.** Dove l'assistente risponde, aspetta
 * o si ferma le parole dicono Aria («Aria non ha risposto in tempo»); dove si parla dell'app da installare,
 * aggiornare o aprire resta PampAI («Installa PampAI», «PampAI non c'è»). F9.11b (28/11): anche il permesso è di Aria
 * («Aria non è autorizzata per quest'app», «Per mandare la pagina ad Aria serve il tuo sì»).
 */
object AiAssistTexts {

  /** Le parole per [error] nella lingua [language] (`it` di serie; `en` per l'inglese, ogni altra lingua cade sull'italiano). */
  fun message(error: AiAssistError, language: String = "it"): String {
    val en = language.lowercase().startsWith("en")
    return when (error.code) {
      AiAssistError.NotInstalled -> if (en) "PampAI isn't installed" else "PampAI non c'è"
      AiAssistError.NeedsUpdate -> if (en) "PampAI needs an update" else "PampAI va aggiornata"
      AiAssistError.NotAuthorized -> if (en) "Aria isn't authorized for this app" else "Aria non è autorizzata per quest'app"
      AiAssistError.ConsentRequired -> when {
        AiAssistError.NeedsApp in error.needs -> if (en) "Using Aria from this app needs your OK" else "Per usare Aria da quest'app serve il tuo sì"
        else -> if (en) "Sending this page to Aria needs your OK" else "Per mandare la pagina ad Aria serve il tuo sì"
      }
      AiAssistError.NotReady -> error.reason?.takeIf { it.isNotBlank() }?.let { if (en) "Aria isn't ready: $it" else "Aria non è pronta: $it" }
        ?: if (en) "Aria isn't ready: open PampAI and add a key" else "Aria non è pronta: apri PampAI e aggiungi una chiave"
      AiAssistError.LimitReached -> if (en) "Limit reached: try again ${retry(error.retryAfterMillis, true)}" else "Limite raggiunto: riprova ${retry(error.retryAfterMillis, false)}"
      AiAssistError.Busy -> if (en) "Aria is busy: try again ${retry(error.retryAfterMillis, true)}" else "Aria è occupata: riprova ${retry(error.retryAfterMillis, false)}"
      AiAssistError.TooLarge -> if (en) "The text is too long for Aria" else "Il testo è troppo lungo per Aria"
      AiAssistError.Cancelled -> if (en) "Cancelled" else "Annullata"
      AiAssistError.Timeout -> if (en) "Aria didn't answer in time" else "Aria non ha risposto in tempo"
      AiAssistError.Interrupted -> if (en) "Aria stopped" else "Aria si è fermata"
      else -> if (en) "Aria couldn't answer" else "Aria non è riuscita a rispondere"
    }
  }

  /** L'etichetta di un'azione del tasto spento ([AiAssistEntry.action]). */
  fun action(id: String, language: String = "it"): String {
    val en = language.lowercase().startsWith("en")
    return when (id) {
      AiAssistEntry.ActionInstall -> if (en) "Install PampAI" else "Installa PampAI"
      AiAssistEntry.ActionUpdate -> if (en) "Update PampAI" else "Aggiorna PampAI"
      else -> if (en) "Open PampAI" else "Apri PampAI"
    }
  }

  /**
   * La spiegazione breve quando PampAI non c'e' e nemmeno Pampa Store (F9.1b): `AiAssistClient.installIntent()` e' null.
   */
  fun installHint(language: String = "it"): String =
    if (language.lowercase().startsWith("en")) "Aria, the assistant of the Pampa apps, lives in the PampAI app: it installs from Pampa Store, which isn't on this phone. Install Pampa Store first, then PampAI from it."
    else "Aria, l'assistente delle app Pampa, sta nell'app PampAI: si installa da Pampa Store, che su questo telefono non c'è. Installa prima Pampa Store, poi PampAI da lì."

  /** «fra 2 minuti», «fra 30 secondi», «fra poco». */
  internal fun retry(millis: Long?, en: Boolean): String {
    val ms = millis?.takeIf { it > 0 } ?: return if (en) "shortly" else "fra poco"
    val seconds = ((ms + 999) / 1000).toInt()
    return when {
      seconds < 60 -> if (en) "in $seconds ${if (seconds == 1) "second" else "seconds"}" else "fra $seconds ${if (seconds == 1) "secondo" else "secondi"}"
      else -> {
        val minutes = (seconds + 59) / 60
        if (en) "in $minutes ${if (minutes == 1) "minute" else "minutes"}" else "fra $minutes ${if (minutes == 1) "minuto" else "minuti"}"
      }
    }
  }
}
