package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage

/**
 * R38 · P-31c · **La tabella dei sì per bisogno**: una riga per ogni risposta che il foglio del consenso di PampAI sa
 * chiedere. E' l'unica implementazione di tutto il giro del sì: la richiesta dell'app (`AiAssistClient.consentIntent(needs)`),
 * il foglio ([AiAssistConsent.begin], la domanda, i tasti), la risposta ([AiAssistConsent.answer]), il registro
 * ([AiAssistConsentStore.needConsent]), gli extra dell'Intent, la revoca ([AiAssistHost.setNeedConsent]) e l'elenco «App
 * che usano PampAI» ([AiAssistHost.consentsOf]).
 *
 * Le risposte di prima restano: [AiAssistError.NeedsApp], [AiAssistError.NeedsPage], [AiAssistError.NeedsFile]. Le nuove
 * ([Extended]) sono `image_edit` (P-32), `images` e `web` (P-35), `gallery` (P-35 § 4, l'interruttore «Cercare anche nelle
 * tue foto di MyCloud Gallery»), `transcribe` (P-36) e `correct` (P-40).
 *
 * **Un'app non allarga il consenso da sola** (regola del ponte): il foglio chiede un bisogno solo se l'app ha nella tabella
 * di PampAI ([AiAssistPolicy]) l'ambito di quel bisogno ([scopeOf]); un bisogno sconosciuto o senza ambito si scarta in
 * silenzio, e la risposta scrive solo i bisogni che il foglio ha chiesto. L'ospite decide sempre dal suo registro.
 *
 * **Per un pacchetto dopo** che porta una capacita' nuova col suo sì: aggiunge qui la riga (costante in [AiAssistError],
 * ambito in [AiAssistPolicy], frasi in [sentence], [consentText] e [updateText], i tipi di risultato in [resultKinds]), e
 * tutto il resto del giro funziona senza cambiare.
 */
object AiAssistConsentNeeds {

  /** Le risposte di sempre (F9.1b, F9.13). */
  val Legacy: List<String> = listOf(AiAssistError.NeedsApp, AiAssistError.NeedsPage, AiAssistError.NeedsFile)

  /** R38 · P-31c: le risposte nuove, nell'ordine in cui il foglio le dice. */
  val Extended: List<String> = listOf(
    AiAssistError.NeedsImageEdit, AiAssistError.NeedsImages, AiAssistError.NeedsGallery, AiAssistError.NeedsWeb,
    AiAssistError.NeedsTranscribe, AiAssistError.NeedsCorrect,
  )

  /** Tutte le risposte che questo engine conosce. */
  val All: List<String> = Legacy + Extended

  /**
   * I bisogni che il foglio offre come un interruttore dentro il «Consenti» (spento: il resto si consente lo stesso): oggi
   * solo la galleria della tastiera (E6, «un sì una volta»). La pagina della forma di prima ha il suo tasto «Senza la pagina».
   */
  val Optional: Set<String> = setOf(AiAssistError.NeedsGallery)

  /** E' un bisogno che questo engine conosce? */
  fun known(need: String): Boolean = need in All

  /**
   * L'ambito di [AiAssistPolicy] che permette di chiedere [need]; null per [AiAssistError.NeedsApp] (basta essere nella
   * tabella) e per un bisogno sconosciuto. La galleria sta dentro le immagini.
   */
  fun scopeOf(need: String): String? = when (need) {
    AiAssistError.NeedsPage -> AiAssistPolicy.ScopePage
    AiAssistError.NeedsFile -> AiAssistPolicy.ScopeFile
    AiAssistError.NeedsImageEdit -> AiAssistPolicy.ScopeImageEdit
    AiAssistError.NeedsImages, AiAssistError.NeedsGallery -> AiAssistPolicy.ScopeImages
    AiAssistError.NeedsWeb -> AiAssistPolicy.ScopeWeb
    AiAssistError.NeedsTranscribe -> AiAssistPolicy.ScopeTranscribe
    AiAssistError.NeedsCorrect -> AiAssistPolicy.ScopeCorrect
    else -> null
  }

  /** [need] vale per l'app di [entry]: l'app c'e' sempre, gli altri bisogni solo col loro ambito. */
  fun applies(entry: AiAssistPolicy.Entry, need: String): Boolean = when {
    need == AiAssistError.NeedsApp -> true
    !known(need) -> false
    else -> scopeOf(need)?.let { it in entry.scopes } == true
  }

  /** I bisogni dell'app di [entry], per le righe di «App che usano PampAI» (l'app per prima). */
  fun forApp(entry: AiAssistPolicy.Entry): List<String> = All.filter { applies(entry, it) }

  /**
   * R38 · P-31a · I bisogni i cui risultati se ne vanno col «no» a [need]: [need] stesso e quelli che ci stanno dentro (la
   * galleria sta dentro le immagini: il «no» alle immagini toglie anche quelle trovate nella galleria). La voce del
   * risultato dice il suo bisogno (`AiAssistResultRecord.need`, [AiAssistResultRegistry.revokeNeed]).
   */
  fun covered(need: String): Set<String> = when (need) {
    AiAssistError.NeedsImages -> setOf(AiAssistError.NeedsImages, AiAssistError.NeedsGallery)
    else -> setOf(need)
  }

  /** R38 · P-31a · Il contrario di [covered]: i bisogni il cui «no» toglie anche i risultati di [need] (lui compreso). */
  fun coveredBy(need: String): Set<String> = All.filterTo(LinkedHashSet()) { need in covered(it) } + need

  /**
   * R38 · P-31a · I tipi di risultato ([AiAssistResult]) che appartengono a [need], per le voci **senza** bisogno: togliere
   * quel sì li cancella e ne toglie i permessi (la modifica delle foto le sue copie, le immagini le immagini trovate e le
   * miniature, la trascrizione il JSON). Le voci col loro bisogno seguono [covered].
   */
  fun resultKinds(need: String): Set<String> = when (need) {
    AiAssistError.NeedsImageEdit -> setOf(AiAssistResult.KindEdit)
    AiAssistError.NeedsImages -> setOf(AiAssistResult.KindImage, AiAssistResult.KindThumb)
    AiAssistError.NeedsTranscribe -> setOf(AiAssistResult.KindTranscript)
    else -> emptySet()
  }

  /** La frase del foglio per un bisogno nuovo ([Extended]), dentro la domanda di [AiAssistConsent.Step.Ask]. */
  internal fun sentence(need: String, language: FluidLanguage): String {
    val en = language == FluidLanguage.English
    return when (need) {
      AiAssistError.NeedsImageEdit -> if (en) {
        "The photos you want to edit go to the AI service chosen in PampAI, with your key: the photo leaves the phone, the " +
          "service may have its own retention rules and an edit may cost. PampAI doesn't keep the photo."
      } else {
        "Le foto che vuoi modificare vanno al servizio di IA scelto in PampAI, con la tua chiave: la foto lascia il telefono, " +
          "il servizio può avere regole sue di conservazione e una modifica può costare. PampAI non tiene la foto."
      }
      AiAssistError.NeedsImages -> if (en) {
        "Aria can look for images for you: the search goes to the search engine, and the images come from their own sites."
      } else {
        "Aria può cercare immagini per te: la ricerca va al motore di ricerca, e le immagini arrivano dai siti d'origine."
      }
      AiAssistError.NeedsGallery -> if (en) {
        "Aria can also search your MyCloud Gallery pictures: only you see what it finds, and the AI service receives neither faces nor pictures."
      } else {
        "Aria può cercare anche nelle tue foto di MyCloud Gallery: quello che trova lo vedi solo tu, e il servizio di IA non riceve né volti né foto."
      }
      AiAssistError.NeedsWeb -> if (en) {
        "Aria can search the web for you: the search goes to the search engine, and the pages come from their own sites."
      } else {
        "Aria può cercare sul web per te: la ricerca va al motore di ricerca, e le pagine arrivano dai siti d'origine."
      }
      AiAssistError.NeedsTranscribe -> if (en) {
        "The recordings you want to transcribe go to the transcription service chosen in PampAI, with your key, and that " +
          "service may have its own retention rules; a transcription may cost."
      } else {
        "Le registrazioni che vuoi trascrivere vanno al servizio di trascrizione scelto in PampAI, con la tua chiave, e quel " +
          "servizio può avere regole sue di conservazione; una trascrizione può costare."
      }
      AiAssistError.NeedsCorrect -> if (en) {
        "To fix the words of a transcript, its text, title, notes and your Vocabulary go to the AI service chosen in PampAI, with your key."
      } else {
        "Per correggere le parole di una trascrizione, il testo, il titolo, gli appunti e il tuo Vocabolario vanno al servizio di IA scelto in PampAI, con la tua chiave."
      }
      else -> ""
    }
  }

  /** «Per … serve il tuo sì», per `consent_required` con un bisogno nuovo. */
  internal fun consentText(need: String, en: Boolean): String? = when (need) {
    AiAssistError.NeedsImageEdit -> if (en) "Editing photos with Aria needs your OK" else "Per modificare le foto con Aria serve il tuo sì"
    AiAssistError.NeedsImages -> if (en) "Looking for images with Aria needs your OK" else "Per cercare immagini con Aria serve il tuo sì"
    AiAssistError.NeedsGallery -> if (en) "Searching your pictures with Aria needs your OK" else "Per cercare nelle tue foto con Aria serve il tuo sì"
    AiAssistError.NeedsWeb -> if (en) "Searching the web with Aria needs your OK" else "Per cercare sul web con Aria serve il tuo sì"
    AiAssistError.NeedsTranscribe -> if (en) "Transcribing with Aria needs your OK" else "Per trascrivere con Aria serve il tuo sì"
    AiAssistError.NeedsCorrect -> if (en) "Fixing transcripts with Aria needs your OK" else "Per correggere le trascrizioni con Aria serve il tuo sì"
    else -> null
  }

  /** «Per … PampAI va aggiornata», per `needs_update` con la capacita' di un bisogno nuovo. */
  internal fun updateText(need: String, en: Boolean): String? = when (need) {
    AiAssistError.NeedsImageEdit -> if (en) "To edit photos with Aria, PampAI needs an update" else "Per modificare le foto con Aria, PampAI va aggiornata"
    AiAssistError.NeedsImages, AiAssistError.NeedsGallery -> if (en) "To look for images with Aria, PampAI needs an update" else "Per cercare immagini con Aria, PampAI va aggiornata"
    AiAssistError.NeedsWeb -> if (en) "To search the web with Aria, PampAI needs an update" else "Per cercare sul web con Aria, PampAI va aggiornata"
    AiAssistError.NeedsTranscribe -> if (en) "To transcribe with Aria, PampAI needs an update" else "Per trascrivere con Aria, PampAI va aggiornata"
    AiAssistError.NeedsCorrect -> if (en) "To fix transcripts with Aria, PampAI needs an update" else "Per correggere le trascrizioni con Aria, PampAI va aggiornata"
    else -> null
  }
}
