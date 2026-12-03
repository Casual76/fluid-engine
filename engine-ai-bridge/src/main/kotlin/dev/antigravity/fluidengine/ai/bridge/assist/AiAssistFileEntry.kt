package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage

/** Il nome di un file come puo' passare (§ 5.1): senza cartelle, senza caratteri di controllo, al piu' 120 caratteri. */
object AiAssistFileNames {
  const val MaxChars = 120

  private val Control = Regex("[\\p{Cc}\\p{Cf}]")

  /** «../../Contratto\taffitto.pdf» → «Contratto affitto.pdf». Mai vuoto: «file». */
  fun clean(name: String): String {
    val last = name.replace('\\', '/').substringAfterLast('/')
    val clean = last.replace(Control, " ").replace(Regex("\\s+"), " ").trim().trimStart('.').trim()
    val cut = if (clean.length > MaxChars) clean.take(MaxChars - 1).trimEnd() + "…" else clean
    return cut.ifEmpty { "file" }
  }
}

/**
 * Le proposte della card dopo un errore dei file (§ 4.4 e § 12): cosa offrire alla persona. Il visore non riceve mai il
 * nome del modello: dove PampAI propone «Torna a <modello di prima>», l'app offre [OpenPampai].
 */
object AiAssistFileOffer {
  /** Rimandare lo stesso file come testo, nella stessa chat (`file_needs_text`). */
  const val SendAsText = "send_as_text"

  /** Il foglio delle pagine (`file_pages`). */
  const val ChoosePages = "choose_pages"

  /** Aprire la chat in PampAI, dove la proposta ha il nome del modello. */
  const val OpenPampai = "open_pampai"

  /** «Leggi testo» del visore, per un PDF senza testo. */
  const val ReadText = "read_text"

  /** Riprovare con un indirizzo nuovo e un `sendId` nuovo. */
  const val Retry = "retry"

  /** Rimandare il file scaduto con la domanda (§ 8.4). */
  const val Resend = "resend"

  /** La chat non c'e' piu': pillola e domanda vanno in una chat nuova. */
  const val NewChat = "new_chat"

  /** Il foglio del sì di PampAI. */
  const val Consent = "consent"

  /** Aggiornare PampAI. */
  const val UpdatePampai = "update_pampai"

  /** «Continua in PampAI», a risposta finita o fermata. */
  const val ContinueInPampai = "continue_in_pampai"

  /**
   * Cosa offrire per [error]. [followUp] e' vero per una domanda dopo la prima nella stessa chat (allora le pagine si
   * possono anche cambiare aprendo PampAI); [canReadText] se il visore ha «Leggi testo»; [open] se PampAI ha l'Activity
   * di passaggio (`files.open`).
   */
  fun forError(error: AiAssistError, followUp: Boolean = false, canReadText: Boolean = false, open: Boolean = true): List<String> {
    val list = when (error.code) {
      AiAssistError.FileNeedsText -> listOf(SendAsText, OpenPampai)
      AiAssistError.FileNoReader -> listOf(OpenPampai)
      AiAssistError.FilePages -> if (followUp) listOf(ChoosePages, OpenPampai) else listOf(ChoosePages)
      AiAssistError.FileNoText -> if (canReadText) listOf(ReadText) else emptyList()
      AiAssistError.FileUnreadable, AiAssistError.FileChanged -> listOf(Retry)
      AiAssistError.FileExpired -> listOf(Resend)
      AiAssistError.ChatNotFound -> listOf(NewChat)
      AiAssistError.ConsentRequired -> listOf(Consent)
      AiAssistError.NeedsUpdate -> listOf(UpdatePampai)
      else -> emptyList()
    }
    return if (open) list else list.filter { it != OpenPampai }
  }
}

/**
 * Come si mostra il tasto «Chiedi ad Aria» nel visore di un file (§ 15): acceso, o spento con la riga e il tasto
 * accanto. Parte da [AiAssistEntry] (PampAI assente, vecchia, senza chiave, l'app non autorizzata) e aggiunge i casi dei
 * file: PampAI senza la 4, il «no» ai file, la cartella sicura, e il [plan] del file (tipo non leggibile, troppo grande,
 * foto senza un modello che la guardi, PDF senza testo).
 *
 * @param appName il nome dell'app per «Aggiorna <app>», quando PampAI parla un blocco `files` che l'app non conosce.
 *
 * Le parole sono nella lingua [language] di [of]: di serie quella del telefono (F8.86, [FluidLanguage.current]).
 */
object AiAssistFileEntry {
  const val ActionUpdateApp = "update_app"

  fun of(status: AiAssistStatus?, plan: AiAssistFilePlan?, language: String = FluidLanguage.current.tag, appName: String? = null): AiAssistEntry {
    status ?: return AiAssistEntry(enabled = false)
    val en = AiAssistTexts.en(language)
    // Prima quello che vale per ogni domanda: PampAI assente, vecchia, senza chiave, non autorizzata.
    val base = AiAssistEntry.of(status, language)
    if (!base.enabled) return base
    if (status.filesVersionUnknown) {
      val label = appName?.let { if (en) "Update $it" else "Aggiorna $it" } ?: if (en) "Update the app" else "Aggiorna l'app"
      val note = if (en) "To read files with Aria, this app needs an update" else "Per leggere i file con Aria, quest'app va aggiornata"
      return AiAssistEntry(false, note, ActionUpdateApp, label)
    }
    val files = status.files ?: return AiAssistEntry(
      false,
      AiAssistTexts.message(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsFile)), language),
      AiAssistEntry.ActionUpdate,
      AiAssistTexts.action(AiAssistEntry.ActionUpdate, language),
    )
    if (files.consent == AiAssistConsentState.Denied) {
      return AiAssistEntry(false, AiAssistTexts.fileDenied(language), AiAssistEntry.ActionOpen, AiAssistTexts.action(AiAssistEntry.ActionOpen, language))
    }
    plan?.error?.let { return AiAssistEntry(false, it.message(language)) }
    return AiAssistEntry(enabled = true)
  }
}
