package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import dev.antigravity.fluidengine.foundation.FluidLanguage

/**
 * Il registro delle scelte dell'utente per le app che chiedono a PampAI: il sì per **usare PampAI** da un'app (F9.1b:
 * la prima volta PampAI chiede) e il sì per **la pagina**. Sta in PampAI (l'ospite), mai nell'app: se lo tenesse l'app,
 * un'app potrebbe rispondersi da sola. PampAI lo scrive dall'Activity del consenso ([AiAssistConsent]) e dalle sue
 * impostazioni («App che usano PampAI»), passando da [AiAssistHost] perche' una revoca fermi anche le domande in corso.
 * Un «no» ([AiAssistConsentState.Denied]) si ricorda: PampAI non chiede piu'.
 */
interface AiAssistConsentStore {
  /** Il sì per usare PampAI da [packageName]. [AiAssistConsentState.Denied] e' anche «bloccata». */
  fun appConsent(packageName: String): AiAssistConsentState
  fun setAppConsent(packageName: String, consent: AiAssistConsentState)
  fun pageConsent(packageName: String): AiAssistConsentState
  fun setPageConsent(packageName: String, consent: AiAssistConsentState)

  /** Dimentica l'app: si torna a «non chiesto» per tutte le scelte (anche quella dei file). */
  fun forget(packageName: String)

  /** Le app di cui c'e' una scelta, per la pagina «App che usano PampAI». */
  fun known(): Set<String>

  /**
   * F9.13: il terzo sì, **per i file** di [packageName] (la riga «Può mandare i file»). Sta solo in PampAI. Di serie
   * «non chiesto»: un registro scritto prima di F9.13 non ha mai detto sì ai file.
   */
  fun fileConsent(packageName: String): AiAssistConsentState = AiAssistConsentState.NotAsked

  /** F9.13: scrive il sì per i file. Un registro che non lo sa tenere lo rifiuta: i file restano «non chiesto». */
  fun setFileConsent(packageName: String, consent: AiAssistConsentState) {
    throw UnsupportedOperationException("questo registro non tiene il sì per i file (F9.13)")
  }

  /**
   * R38 · P-31c · I bisogni che questo registro sa tenere: di serie solo `app`, `page` e `file`, come un registro scritto
   * prima della R38. Il foglio del sì non chiede un bisogno che il registro non sa tenere (niente foglio riaperto
   * all'infinito), e «App che usano PampAI» non ne mostra la riga. I due registri dell'engine li tengono tutti.
   */
  fun supportsNeed(need: String): Boolean = need in AiAssistConsentNeeds.Legacy

  /**
   * R38 · P-31c · Il sì di [packageName] per [need] ([AiAssistConsentNeeds]): `app`, `page` e `file` passano dai metodi di
   * sempre. Per un bisogno che il registro non sa tenere ([supportsNeed]) la risposta e' **«non concesso»**
   * ([AiAssistConsentState.Denied], fail-closed): niente parte, e niente si chiede.
   */
  fun needConsent(packageName: String, need: String): AiAssistConsentState = when (need) {
    AiAssistError.NeedsApp -> appConsent(packageName)
    AiAssistError.NeedsPage -> pageConsent(packageName)
    AiAssistError.NeedsFile -> fileConsent(packageName)
    else -> AiAssistConsentState.Denied
  }

  /**
   * R38 · P-31c · Scrive il sì per [need]. Un bisogno che il registro non sa tenere ([supportsNeed]) non si scrive e **non
   * lancia**: resta «non concesso». (La forma di prima `setFileConsent` di un registro che non tiene i file lancia ancora,
   * come nella R37.)
   */
  fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
    when (need) {
      AiAssistError.NeedsApp -> setAppConsent(packageName, consent)
      AiAssistError.NeedsPage -> setPageConsent(packageName, consent)
      AiAssistError.NeedsFile -> setFileConsent(packageName, consent)
      else -> Unit
    }
  }
}

/** Il deposito esterno avanza la revisione nella stessa scrittura del diniego app/trascrizione e di Dimentica. */
fun interface AiAssistTranscriptionRevisions {
  fun transcriptionRevision(packageName: String): Long
}

internal fun AiAssistConsentStore.transcriptionRevisionOf(pkg: String): Long? = when (this) {
  is InMemoryAiAssistConsentStore -> transcriptionRevision(pkg)
  is SharedPreferencesAiAssistConsentStore -> transcriptionRevision(pkg)
  is AiAssistTranscriptionRevisions -> transcriptionRevision(pkg)
  else -> null
}

/** Il registro in memoria: per le prove e per un ospite che non deve ricordare. */
class InMemoryAiAssistConsentStore : AiAssistConsentStore {
  private val revisions = java.util.concurrent.ConcurrentHashMap<String, Long>()
  internal fun transcriptionRevision(pkg: String): Long = revisions[pkg] ?: 0L
  private fun revoked(pkg: String) { revisions.merge(pkg, 1L, Long::plus) }

  private val apps = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()
  private val pages = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()
  private val files = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()

  /** R38 · P-31c: i sì nuovi, per «bisogno|pacchetto». */
  private val needs = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()

  override fun appConsent(packageName: String): AiAssistConsentState = apps[packageName] ?: AiAssistConsentState.NotAsked
  override fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
    if (consent != AiAssistConsentState.Allowed) revoked(packageName)
    apps[packageName] = consent
  }
  override fun pageConsent(packageName: String): AiAssistConsentState = pages[packageName] ?: AiAssistConsentState.NotAsked
  override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { pages[packageName] = consent }
  override fun fileConsent(packageName: String): AiAssistConsentState = files[packageName] ?: AiAssistConsentState.NotAsked
  override fun setFileConsent(packageName: String, consent: AiAssistConsentState) { files[packageName] = consent }

  override fun supportsNeed(need: String): Boolean = AiAssistConsentNeeds.known(need)

  override fun needConsent(packageName: String, need: String): AiAssistConsentState = when {
    need in AiAssistConsentNeeds.Legacy -> super.needConsent(packageName, need)
    !supportsNeed(need) -> AiAssistConsentState.Denied
    else -> needs["$need|$packageName"] ?: AiAssistConsentState.NotAsked
  }

  override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
    when {
      need in AiAssistConsentNeeds.Legacy -> super.setNeedConsent(packageName, need, consent)
      supportsNeed(need) -> {
        if (need == AiAssistError.NeedsTranscribe && consent != AiAssistConsentState.Allowed) revoked(packageName)
        needs["$need|$packageName"] = consent
      }
    }
  }

  override fun forget(packageName: String) {
    revoked(packageName)
    apps.remove(packageName); pages.remove(packageName); files.remove(packageName)
    needs.keys.removeAll { it.substringAfter('|') == packageName }
  }

  override fun known(): Set<String> = apps.keys + pages.keys + files.keys + needs.keys.map { it.substringAfter('|') }
}

/**
 * Il registro nelle `SharedPreferences` private dell'ospite (un file, [name]). Letture dalla copia in memoria, scritture
 * con `commit` per l'app, la trascrizione e la modifica delle foto (`image_edit`), `apply` per gli altri bisogni. Un
 * processo solo: l'Activity del consenso e il provider devono stare nello stesso processo dell'ospite.
 */
class SharedPreferencesAiAssistConsentStore(context: Context, name: String = "fluid-ai-assist-consents") : AiAssistConsentStore {
  private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

  override fun appConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(APP + packageName, null))
  internal fun transcriptionRevision(pkg: String): Long = prefs.getLong(REVISION + pkg, 0L)

  private fun persist(pkg: String, edit: SharedPreferences.Editor, revoke: Boolean) {
    if (revoke) edit.putLong(REVISION + pkg, transcriptionRevision(pkg) + 1)
    check(edit.commit()) { "Consenso non salvato" }
  }

  override fun setAppConsent(packageName: String, consent: AiAssistConsentState) = synchronized(this) {
    persist(packageName, prefs.edit().putString(APP + packageName, AiAssistProtocol.consentId(consent)),
      consent != AiAssistConsentState.Allowed)
  }
  override fun pageConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(PAGE + packageName, null))
  override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { prefs.edit().putString(PAGE + packageName, AiAssistProtocol.consentId(consent)).apply() }
  override fun fileConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(FILE + packageName, null))
  override fun setFileConsent(packageName: String, consent: AiAssistConsentState) { prefs.edit().putString(FILE + packageName, AiAssistProtocol.consentId(consent)).apply() }
  // R38 · P-31c: i sì nuovi con la chiave «need:<bisogno>:<pacchetto>»; app, pagina e file restano dove erano.
  override fun supportsNeed(need: String): Boolean = AiAssistConsentNeeds.known(need)

  override fun needConsent(packageName: String, need: String): AiAssistConsentState = when {
    need in AiAssistConsentNeeds.Legacy -> super.needConsent(packageName, need)
    !supportsNeed(need) -> AiAssistConsentState.Denied
    else -> AiAssistProtocol.consentOf(prefs.getString(needKey(need, packageName), null))
  }

  override fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState) {
    when {
      need in AiAssistConsentNeeds.Legacy -> super.setNeedConsent(packageName, need, consent)
      need == AiAssistError.NeedsTranscribe -> synchronized(this) {
        persist(packageName, prefs.edit().putString(needKey(need, packageName), AiAssistProtocol.consentId(consent)),
          consent != AiAssistConsentState.Allowed)
      }
      // R40 · P-127: anche il consenso per la modifica delle foto (in particolare il «no») si salva in modo sincrono.
      need == AiAssistError.NeedsImageEdit -> synchronized(this) {
        persist(packageName, prefs.edit().putString(needKey(need, packageName), AiAssistProtocol.consentId(consent)), revoke = false)
      }
      supportsNeed(need) -> prefs.edit().putString(needKey(need, packageName), AiAssistProtocol.consentId(consent)).apply()
    }
  }

  override fun forget(packageName: String) = synchronized(this) {
    val edit = prefs.edit().remove(APP + packageName).remove(PAGE + packageName).remove(FILE + packageName)
    prefs.all.keys.filter { it.startsWith(NEED) && it.substringAfter(NEED).substringAfter(':') == packageName }.forEach { edit.remove(it) }
    persist(packageName, edit, true)
  }

  override fun known(): Set<String> = prefs.all.keys.mapNotNull { key ->
    when {
      key.startsWith(APP) -> key.removePrefix(APP)
      key.startsWith(PAGE) -> key.removePrefix(PAGE)
      key.startsWith(FILE) -> key.removePrefix(FILE)
      key.startsWith(NEED) -> key.removePrefix(NEED).substringAfter(':')
      else -> null
    }
  }.toSet()

  private fun needKey(need: String, packageName: String) = "$NEED$need:$packageName"

  private companion object {
    const val REVISION = "transcription-revision:"
    const val APP = "app:"
    const val PAGE = "page:"
    const val FILE = "file:"
    const val NEED = "need:"
  }
}

/**
 * Cio' che l'utente ha scelto nel foglio di PampAI, come lo legge l'app ([AiAssistConsent.resultOf]). F9.13: [file],
 * il sì per i file («non chiesto» da un PampAI di prima).
 */
data class AiAssistConsentAnswer(
  val app: AiAssistConsentState,
  val page: AiAssistConsentState,
  val file: AiAssistConsentState = AiAssistConsentState.NotAsked,
  /**
   * R38 · P-31c: le risposte per i bisogni nuovi chiesti con `consentIntent(needs)` ([AiAssistConsentNeeds.Extended]).
   * Vuota da una PampAI di prima: allora quei bisogni valgono «non chiesto» ([state]).
   */
  val needs: Map<String, AiAssistConsentState> = emptyMap(),
) {
  /** La firma della R37, senza [needs]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(app: AiAssistConsentState, page: AiAssistConsentState, file: AiAssistConsentState = AiAssistConsentState.NotAsked) :
    this(app, page, file, emptyMap())

  /** La `copy` della R37, senza [needs] (che restano quelli di questa risposta). */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(app: AiAssistConsentState = this.app, page: AiAssistConsentState = this.page, file: AiAssistConsentState = this.file): AiAssistConsentAnswer =
    AiAssistConsentAnswer(app, page, file, needs)

  /** R38 · P-31c · La risposta per [need], uno qualunque di [AiAssistConsentNeeds.All]. */
  fun state(need: String): AiAssistConsentState = when (need) {
    AiAssistError.NeedsApp -> app
    AiAssistError.NeedsPage -> page
    AiAssistError.NeedsFile -> file
    else -> needs[need] ?: AiAssistConsentState.NotAsked
  }
}

/**
 * Le domande del consenso, nell'Activity di PampAI (come i luoghi dell'Account Pampa, F10.8). La domanda e' di PampAI,
 * come un permesso di Android e' del sistema. Sono due, e stanno **in un foglio solo** quando servono tutte e due (F9.1b,
 * scelta di Alessio):
 *
 * - **la prima volta che un'app usa PampAI**: «Fluid Weather vuole usare Aria: quando le chiedi qualcosa da Fluid
 *   Weather, la domanda va ad Aria e al tuo fornitore di IA, con la tua chiave. Consenti?»;
 * - **la pagina**: «ClasseViva vuole mandare ad Aria la pagina che hai davanti quando le chiedi qualcosa…»;
 * - **tutte e due** (la prima domanda porta anche la pagina): una domanda sola, coi tasti «Consenti», «Senza la pagina»
 *   e «Non consentire» ([Step.Ask.choices]).
 *
 * Chi chiede lo dice il sistema: l'app apre l'Activity con `startActivityForResult` (`AiAssistClient.consentIntent`) e
 * PampAI legge `Activity.callingPackage` con la firma ([callerOf]). Aperta in un altro modo, non chiede niente
 * ([Step.Refused]). **Dopo un «no» non chiede piu'**: un'app rifiutata riceve `not_authorized`, e l'utente cambia idea
 * da «App che usano PampAI». La grafica e' di PampAI; qui c'e' la logica. F9.11 e F9.11b: cio' che l'app vuole usare e'
 * l'assistente e il permesso e' suo, quindi le frasi dicono Aria; PampAI resta solo il nome dell'app e delle sue pagine.
 */
class AiAssistConsent(private val host: AiAssistHost) {

  /**
   * Un tasto del foglio: cosa vuol dire per l'app, per la pagina e (F9.13) per i file. R38 · P-31c: [allows] e' l'insieme
   * dei sì che il tasto da' ([AiAssistConsentNeeds.All]); di serie quello dei tre flag di prima. La risposta scrive solo i
   * bisogni che il foglio ha chiesto: un tasto che consente di piu' non allarga niente.
   */
  data class Choice(
    val label: String,
    val allowApp: Boolean,
    val allowPage: Boolean,
    val allowFile: Boolean = false,
    val allows: Set<String> = legacyAllows(allowApp, allowPage, allowFile),
  ) {
    /** La firma della R37, senza [allows]: mantenuta per la compatibilita' binaria. */
    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    constructor(label: String, allowApp: Boolean, allowPage: Boolean, allowFile: Boolean = false) :
      this(label, allowApp, allowPage, allowFile, legacyAllows(allowApp, allowPage, allowFile))

    /** La `copy` della R37: i tre flag nuovi cambiano anche [allows], i bisogni nuovi restano quelli di questo tasto. */
    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun copy(label: String = this.label, allowApp: Boolean = this.allowApp, allowPage: Boolean = this.allowPage, allowFile: Boolean = this.allowFile): Choice =
      Choice(label, allowApp, allowPage, allowFile, allows - AiAssistConsentNeeds.Legacy.toSet() + legacyAllows(allowApp, allowPage, allowFile))
  }

  sealed interface Step {
    /**
     * Da chiedere all'utente con [question] e i tasti [choices]; poi [answer]. F9.13: [askFile] chiede il sì per i file
     * (il terzo), con i giorni della copia ([keepDays]) presi dalle capacita' di PampAI.
     */
    data class Ask(
      val packageName: String,
      val appName: String,
      val askApp: Boolean,
      val askPage: Boolean,
      val askFile: Boolean = false,
      val keepDays: Int = AiAssistFileCapabilities.DefaultKeepDays,
      /**
       * F8.63 (K-02, K-05): l'app manda solo domande con `history` (la tastiera): la prima domanda dice anche che il
       * testo va al servizio scelto in PampAI, con le sue regole, e cosa resta in PampAI.
       */
      val history: Boolean = false,
      /**
       * F8.64 (K-01): l'app detta con Aria (l'ambito `dictate`): la prima domanda dice anche che l'audio e le parole per la
       * dettatura vanno al servizio scelto in PampAI, e distingue fra la cancellazione di PampAI (l'audio appena
       * trascritto) e le regole di conservazione del servizio.
       */
      val dictation: Boolean = false,
      /**
       * R38 · P-31c: i bisogni nuovi da chiedere in questo foglio ([AiAssistConsentNeeds.Extended]), gia' filtrati sugli
       * ambiti dell'app nella tabella di PampAI. Vuoto: il foglio di prima, con le domande di prima parola per parola.
       */
      val needs: Set<String> = emptySet(),
      /**
       * R38 · P-31c: quelli di [needs] che il foglio mostra come un interruttore dentro «Consenti» (la galleria della
       * tastiera, E6). Spento, PampAI risponde con [answer] passando i sì di [Choice.allows] senza quel bisogno.
       */
      val optional: Set<String> = emptySet(),
      /**
       * R38 · P-31c: tutti i bisogni nuovi della richiesta che l'app puo' avere (col loro ambito), anche quelli gia' decisi o
       * che il registro non sa tenere: la risposta ([AiAssistConsent.answer]) ne da' lo stato all'app.
       */
      val requested: Set<String> = needs,
    ) : Step {
      /** La firma della R37, senza [needs] e [optional]: mantenuta per la compatibilita' binaria. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      constructor(
        packageName: String,
        appName: String,
        askApp: Boolean,
        askPage: Boolean,
        askFile: Boolean = false,
        keepDays: Int = AiAssistFileCapabilities.DefaultKeepDays,
        history: Boolean = false,
        dictation: Boolean = false,
      ) : this(packageName, appName, askApp, askPage, askFile, keepDays, history, dictation, emptySet(), emptySet(), emptySet())

      /** La `copy` della R37: [needs] e [optional] restano quelli di questo foglio. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      fun copy(
        packageName: String = this.packageName,
        appName: String = this.appName,
        askApp: Boolean = this.askApp,
        askPage: Boolean = this.askPage,
        askFile: Boolean = this.askFile,
        keepDays: Int = this.keepDays,
        history: Boolean = this.history,
        dictation: Boolean = this.dictation,
      ): Ask = Ask(packageName, appName, askApp, askPage, askFile, keepDays, history, dictation, needs, optional, requested)

      /** R38 · P-31c · Tutti i sì che questo foglio chiede, quelli di prima compresi. */
      val asked: Set<String>
        get() = buildSet {
          if (askApp) add(AiAssistError.NeedsApp)
          if (askPage) add(AiAssistError.NeedsPage)
          if (askFile) add(AiAssistError.NeedsFile)
          addAll(needs)
        }

      /**
       * La domanda nella lingua del processo ([FluidLanguage.current]): l'italiano su un telefono in italiano, l'inglese
       * negli altri casi (F8.70; prima era sempre italiana). Per una lingua data, [question] con la lingua.
       */
      val question: String
        get() = question(FluidLanguage.current)

      /**
       * F8.70 · La domanda in [language]: l'italiano di sempre, o l'inglese. R38 · P-31c: con dei bisogni nuovi ([needs]) la
       * domanda si compone frase per frase ([AiAssistConsentNeeds]); senza, e' quella di prima, parola per parola.
       */
      fun question(language: FluidLanguage): String = when {
        needs.isNotEmpty() -> composedQuestion(language)
        language == FluidLanguage.Italian -> italianQuestion()
        else -> englishQuestion()
      }

      /** R38 · P-31c · Il foglio unico con i bisogni nuovi: chi chiede, cosa resta, una frase per bisogno, «Consenti?». */
      private fun composedQuestion(language: FluidLanguage): String {
        val en = language == FluidLanguage.English
        val parts = ArrayList<String>()
        parts += when {
          askApp && history && dictation -> if (en) {
            "$appName wants to use Aria. The text you send to Aria, the audio of your dictations and the words you use for " +
              "dictation go to the AI service chosen in PampAI, with your key, and that service may have its own retention " +
              "rules. PampAI deletes the audio as soon as it's transcribed. Only your “Ask Aria” chats stay in PampAI."
          } else {
            "$appName vuole usare Aria. Il testo che le mandi, l'audio delle dettature e le parole che usi per dettare vanno " +
              "al servizio di IA scelto in PampAI, con la tua chiave, e quel servizio può avere regole sue di conservazione. " +
              "PampAI cancella l'audio appena l'ha trascritto. In PampAI restano solo le chat di «Chiedi ad Aria»."
          }
          askApp && history -> if (en) {
            "$appName wants to use Aria. The text you send to Aria goes to the AI service chosen in PampAI, with your key, " +
              "and that service may have its own retention rules. Only your “Ask Aria” chats stay in PampAI."
          } else {
            "$appName vuole usare Aria. Il testo che le mandi va al servizio di IA scelto in PampAI, con la tua chiave, e " +
              "quel servizio può avere regole sue di conservazione. In PampAI restano solo le chat di «Chiedi ad Aria»."
          }
          askApp -> if (en) "$appName wants to use Aria." else "$appName vuole usare Aria."
          else -> if (en) "$appName wants to use Aria for something more." else "$appName vuole usare Aria per qualcosa in più."
        }
        if (askPage) {
          parts += if (en) "It can send Aria the page you're viewing when you ask something, and the page goes to your AI provider."
          else "Può mandarle la pagina che hai davanti quando le chiedi qualcosa, e la pagina va al tuo fornitore di IA."
        }
        if (askFile) {
          val days = if (en) "$keepDays ${if (keepDays == 1) "day" else "days"}" else "$keepDays ${if (keepDays == 1) "giorno" else "giorni"}"
          parts += if (en) {
            "It can send Aria the file you have open: the file goes to your AI provider, with your key, and in PampAI the chat " +
              "stays in “From apps” until you remove it, the copy of the file for up to $days after the last question."
          } else {
            "Può mandarle il file che hai aperto: il file va al tuo fornitore di IA, con la tua chiave, e in PampAI la chat " +
              "resta in «Dalle app» finché non la togli, la copia del file fino a $days dopo l'ultima domanda."
          }
        }
        AiAssistConsentNeeds.Extended.filter { it in needs }.forEach { parts += AiAssistConsentNeeds.sentence(it, language) }
        parts += if (en) "Allow?" else "Consenti?"
        return parts.joinToString(" ")
      }

      private fun englishQuestion(): String = when {
        askApp && history && dictation -> "$appName wants to use Aria. The text you send to Aria, the audio of your dictations " +
          "and the words you use for dictation go to the AI service chosen in PampAI, with your key, and that service may " +
          "have its own retention rules. PampAI deletes the audio as soon as it's transcribed. Only your “Ask Aria” chats " +
          "stay in PampAI, so you can continue them there; dictations, corrections, translations and everything else don't. Allow?"
        askApp && history -> "$appName wants to use Aria. The text you send to Aria goes to the AI service chosen in PampAI, " +
          "with your key, and that service may have its own retention rules. Only your “Ask Aria” chats stay in PampAI, so " +
          "you can continue them there; corrections, translations and everything else don't. Allow?"
        askFile -> {
          val head = if (askApp) "$appName wants to use Aria and send it the file you have open when you ask something."
          else "$appName wants to send Aria the file you have open when you ask something."
          "$head The file goes to your AI provider, with your key. In PampAI the chat stays in “From apps” until you remove " +
            "it, and the copy of the file for up to $keepDays ${if (keepDays == 1) "day" else "days"} after the last question. Allow?"
        }
        askApp && askPage -> "$appName wants to use Aria and send it the page you're viewing when you ask something. " +
          "Your questions and the page go to your AI provider, with your key. Allow?"
        askApp -> "$appName wants to use Aria: when you ask something from $appName, the question goes to Aria and to your " +
          "AI provider, with your key. Allow?"
        else -> "$appName wants to send Aria the page you're viewing when you ask something. The text goes to your AI provider. Allow?"
      }

      private fun italianQuestion(): String = when {
        askApp && history && dictation -> "$appName vuole usare Aria. Il testo che le mandi, l'audio delle dettature e le " +
          "parole che usi per dettare vanno al servizio di IA scelto in PampAI, con la tua chiave, e quel servizio può " +
          "avere regole sue di conservazione. PampAI cancella l'audio appena l'ha trascritto. In PampAI restano solo le " +
          "chat di «Chiedi ad Aria», per continuarle lì; dettature, correzioni, traduzioni e il resto non restano. Consenti?"
        askApp && history -> "$appName vuole usare Aria. Il testo che le mandi va al servizio di IA scelto in PampAI, " +
          "con la tua chiave, e quel servizio può avere regole sue di conservazione. In PampAI restano solo le chat di " +
          "«Chiedi ad Aria», per continuarle lì; correzioni, traduzioni e il resto non restano. Consenti?"
        askFile -> {
          val head = if (askApp) "$appName vuole usare Aria e mandarle il file che hai aperto quando le chiedi qualcosa."
          else "$appName vuole mandare ad Aria il file che hai aperto quando le chiedi qualcosa."
          "$head Il file va al tuo fornitore di IA, con la tua chiave. In PampAI la chat resta in «Dalle app» finché non " +
            "la togli, la copia del file fino a $keepDays ${if (keepDays == 1) "giorno" else "giorni"} dopo l'ultima domanda. Consenti?"
        }
        askApp && askPage -> "$appName vuole usare Aria e mandarle la pagina che hai davanti quando le chiedi qualcosa. " +
          "Le domande e la pagina vanno al tuo fornitore di IA, con la tua chiave. Consenti?"
        askApp -> "$appName vuole usare Aria: quando le chiedi qualcosa da $appName, la domanda va ad Aria e al tuo " +
          "fornitore di IA, con la tua chiave. Consenti?"
        else -> "$appName vuole mandare ad Aria la pagina che hai davanti quando le chiedi qualcosa. Il testo va al tuo fornitore di IA. Consenti?"
      }

      /**
       * I tasti, il primo e' quello principale. Con i file: «Consenti» e «Non consentire» (§ 7). F8.70: nella lingua del
       * processo, come [question] («Allow», «Without the Page», «Don't Allow» in inglese).
       */
      val choices: List<Choice>
        get() = choices(FluidLanguage.current)

      /** F8.70 · I tasti in [language]. Cambia solo l'etichetta: cosa vuol dire ogni tasto resta lo stesso. */
      fun choices(language: FluidLanguage): List<Choice> {
        val allow = language.pick("Consenti", "Allow")
        val deny = language.pick("Non consentire", "Don't Allow")
        // R38 · P-31c: i tasti che consentono danno anche i bisogni nuovi del foglio; quello che nega non da' niente.
        return if (askApp && askPage && !askFile) {
          listOf(
            Choice(allow, true, true, allows = legacyAllows(true, true, false) + needs),
            Choice(language.pick("Senza la pagina", "Without the Page"), true, false, allows = legacyAllows(true, false, false) + needs),
            Choice(deny, false, false),
          )
        } else {
          listOf(Choice(allow, true, true, allowFile = askFile, allows = legacyAllows(true, true, askFile) + needs), Choice(deny, false, false))
        }
      }
    }

    /**
     * Gia' deciso: niente da chiedere. F9.13: anche [file], il sì per i file. R38 · P-31c: [needs], le risposte per i
     * bisogni nuovi chiesti ([AiAssistConsentNeeds.Extended]); vuoto per una richiesta della forma di prima.
     *
     * R39-AB · [notSaved]: i bisogni per cui la risposta di questo foglio, **sì o no**, non è quella salvata. Se non è vuoto
     * il foglio non si chiude come fatto. [state] dice che cosa fare per ognuno:
     *
     * - [AiAssistConsentState.NotAsked] (con [app] ancora [AiAssistConsentState.Allowed], oppure su un foglio che chiedeva
     *   anche l'app `ask.askApp`): Aria sta ancora aprendo i suoi archivi (oppure «Dimentica l'app» è arrivato proprio
     *   durante [answer] sul foglio iniziale, senza lasciare consensi orfani). Richiamare [answer] con la stessa risposta,
     *   che scrive solo ciò che è ancora da chiedere;
     * - un'altra risposta: la scelta è stata fatta altrove (un altro foglio, «App che usano PampAI») e resta quella.
     *   Richiamare [answer] non la cambia. Dirlo, soprattutto dopo un «Non consentire» che trova il sì, e offrire
     *   «App che usano PampAI» per cambiarla.
     *
     * Con l'app bloccata ([app] è [AiAssistConsentState.Denied]) niente di questo foglio vale: dopo un sì [notSaved] contiene
     * solo [AiAssistError.NeedsApp], dopo un no è vuoto. Chiudere il foglio, non riprovare.
     *
     * R40 · P-116 · **App dimenticata col foglio aperto** ([app] è [AiAssistConsentState.NotAsked] su un foglio secondario
     * che non chiedeva l'app, `!ask.askApp`): nessun consenso secondario è stato salvato (zero orfani) e [notSaved] elenca
     * i bisogni del foglio rimasti [AiAssistConsentState.NotAsked]. Richiamare [answer] con lo stesso [Step.Ask] non può
     * autorizzare l'app e continuerebbe a non salvare nulla: chiudere il foglio (o ripartire da [begin]). Grazie al timbro
     * preso prima di `appAllowed` e verificato sotto lock per tutti e quattro i tipi di consenso (`app`, `page`, `file`,
     * bisogni estesi) e alla lettura atomica finale, PampAI non ha bisogno di pulizie postume (`withoutOrphans`) dopo [answer].
     */
    data class Decided(
      val app: AiAssistConsentState,
      val page: AiAssistConsentState,
      val file: AiAssistConsentState = AiAssistConsentState.NotAsked,
      val needs: Map<String, AiAssistConsentState> = emptyMap(),
      val notSaved: Set<String> = emptySet(),
    ) : Step {
      /** Senza [notSaved]: mantenuta per la compatibilita' binaria. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      constructor(
        app: AiAssistConsentState, page: AiAssistConsentState, file: AiAssistConsentState = AiAssistConsentState.NotAsked,
        needs: Map<String, AiAssistConsentState> = emptyMap(),
      ) : this(app, page, file, needs, emptySet())

      /** La `copy` senza [notSaved], che resta quello di questa decisione. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      fun copy(
        app: AiAssistConsentState = this.app, page: AiAssistConsentState = this.page, file: AiAssistConsentState = this.file,
        needs: Map<String, AiAssistConsentState> = this.needs,
      ): Decided = Decided(app, page, file, needs, notSaved)

      /** La firma della R37, senza [needs]: mantenuta per la compatibilita' binaria. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      constructor(app: AiAssistConsentState, page: AiAssistConsentState, file: AiAssistConsentState = AiAssistConsentState.NotAsked) :
        this(app, page, file, emptyMap(), emptySet())

      /** La `copy` della R37: [needs] restano quelli di questa decisione. */
      @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
      fun copy(app: AiAssistConsentState = this.app, page: AiAssistConsentState = this.page, file: AiAssistConsentState = this.file): Decided =
        Decided(app, page, file, needs, notSaved)

      /** R38 · P-31c · La risposta per [need], uno qualunque di [AiAssistConsentNeeds.All]. */
      fun state(need: String): AiAssistConsentState = when (need) {
        AiAssistError.NeedsApp -> app
        AiAssistError.NeedsPage -> page
        AiAssistError.NeedsFile -> file
        else -> needs[need] ?: AiAssistConsentState.NotAsked
      }
    }

    /** Non si chiede: chi chiama non si sa o non e' in tabella. */
    data object Refused : Step
  }

  /**
   * Cosa fare per una richiesta di [callingPackage] (dal sistema) che vuole anche la pagina se [withPage]. Un'app gia'
   * rifiutata non viene richiesta ([Step.Decided] col «no»). R38 · P-31c: e' la forma di prima di [begin] coi bisogni.
   */
  fun begin(callingPackage: String?, withPage: Boolean = false, withFile: Boolean = false): Step =
    begin(callingPackage, legacyNeeds(withPage, withFile))

  /**
   * R38 · P-31c · Cosa fare per una richiesta di [callingPackage] (dal sistema) che vuole i sì di [needs] (dall'Intent:
   * [needsOf]). Una sola strada per tutti i bisogni:
   *
   * - un bisogno sconosciuto, o senza il suo ambito nella tabella di PampAI ([AiAssistConsentNeeds.applies]), si scarta:
   *   **un'app non allarga il consenso da sola**;
   * - il sì per l'app si chiede sempre la prima volta, nello stesso foglio (un foglio solo, F9.1b);
   * - la pagina non va insieme al file (versione 1 dei file), come prima;
   * - un bisogno gia' deciso (sì o no) non si richiede: il no si ricorda, e si cambia da «App che usano PampAI».
   */
  fun begin(callingPackage: String?, needs: Set<String>): Step {
    callingPackage ?: return Step.Refused
    val entry = host.policy.entryFor(callingPackage) ?: return Step.Refused
    val requested = needs.filterTo(HashSet()) { it != AiAssistError.NeedsApp && AiAssistConsentNeeds.applies(entry, it) }
    val extended = AiAssistConsentNeeds.Extended.filter { it in requested }
    val app = host.needConsent(callingPackage, AiAssistError.NeedsApp)
    val page = host.consents.pageConsent(callingPackage)
    val file = host.consents.fileConsent(callingPackage)
    val states = extended.associateWith { host.needConsent(callingPackage, it) }
    if (app == AiAssistConsentState.Denied) return Step.Decided(app, page, file, states)
    val askApp = app == AiAssistConsentState.NotAsked
    // Nella versione 1 la pagina non va insieme al file: una domanda col file non chiede la pagina.
    val askFile = AiAssistError.NeedsFile in requested && file == AiAssistConsentState.NotAsked
    val askPage = !askFile && AiAssistError.NeedsPage in requested && page == AiAssistConsentState.NotAsked
    // Un bisogno che il registro non sa tenere non si chiede: resterebbe «non concesso» e il foglio tornerebbe all'infinito.
    val askNeeds = extended.filterTo(LinkedHashSet()) { states[it] == AiAssistConsentState.NotAsked && host.consents.supportsNeed(it) }
    return if (askApp || askPage || askFile || askNeeds.isNotEmpty()) {
      Step.Ask(
        callingPackage, entry.name, askApp, askPage, askFile, host.fileKeepDays, history = entry.requiresHistory,
        dictation = entry.requiresHistory && AiAssistPolicy.ScopeDictate in entry.scopes,
        needs = askNeeds,
        optional = askNeeds.filterTo(LinkedHashSet()) { it in AiAssistConsentNeeds.Optional },
        requested = extended.toCollection(LinkedHashSet()),
      )
    } else {
      Step.Decided(app, page, file, states)
    }
  }

  /**
   * La risposta dell'utente a [ask] con [choice]. Con «Non consentire» la prima volta, l'app e' rifiutata e la pagina
   * resta da chiedere (non serve piu'); con «Senza la pagina» l'app puo' chiedere e la pagina e' negata. F9.13: col file,
   * «Non consentire» la prima volta rifiuta l'app; con l'app gia' consentita rifiuta solo i file, e il «no» si ricorda.
   * R38 · P-31c: e' [answer] coi sì del tasto ([Choice.allows]).
   */
  fun answer(ask: Step.Ask, choice: Choice): Step.Decided = answer(ask, choice.allows)

  /**
   * R38 · P-31c · La risposta dell'utente a [ask]: [allowed] sono i sì dati (per esempio quelli di [Choice.allows], meno un
   * interruttore di [Step.Ask.optional] lasciato spento). Si scrivono **solo** i bisogni che il foglio ha chiesto
   * ([Step.Ask.asked]); col «no» all'app la prima volta gli altri restano da chiedere. Passa dall'ospite, cosi' un no ferma
   * subito il lavoro in corso e toglie i risultati di quel bisogno.
   */
  fun answer(ask: Step.Ask, allowed: Set<String>): Step.Decided {
    val pkg = ask.packageName
    fun state(yes: Boolean) = if (yes) AiAssistConsentState.Allowed else AiAssistConsentState.Denied
    // R38 · P-31c: ogni sì si rilegge prima di scriverlo. Un foglio rimasto aperto (o due fogli insieme) non cambia una
    // scelta gia' fatta altrove: il «Non consentire» di un foglio vecchio non blocca l'app che intanto ha detto sì.
    // R40 · P-116: tutti i timbri si scattano in un unico lock prima di leggere appAllowed e prima di stillOpen / supportsNeed:
    // una revoca o «Dimentica l'app» arrivata in mezzo rende Stale ogni scrittura seguente (bisogni, pagina, file) senza
    // lasciare orfani; inoltre onlyIfNotAsked ricontrolla NotAsked sotto lock, e i «no» controllano il solo timbro dell'app
    // così negare più bisogni coperti fra loro (es. images + gallery) sullo stesso foglio non si auto-invalida.
    val stamps = host.consentSheetStamps(pkg, ask.needs)
    fun stillOpen(need: String) = host.needConsent(pkg, need) == AiAssistConsentState.NotAsked
    if (ask.askApp && stillOpen(AiAssistError.NeedsApp)) {
      host.setAppConsent(pkg, state(AiAssistError.NeedsApp in allowed), stamps.app, onlyIfNotAsked = true)
    }
    val appAllowed = !(ask.askApp && AiAssistError.NeedsApp !in allowed) &&
      host.needConsent(pkg, AiAssistError.NeedsApp) == AiAssistConsentState.Allowed
    if (ask.askPage && appAllowed && stillOpen(AiAssistError.NeedsPage)) {
      val yes = AiAssistError.NeedsPage in allowed
      host.setPageConsent(pkg, state(yes), if (yes) stamps.page else stamps.app, onlyIfNotAsked = true)
    }
    if (ask.askFile && appAllowed && stillOpen(AiAssistError.NeedsFile)) {
      val yes = AiAssistError.NeedsFile in allowed
      host.setFileConsent(pkg, state(yes), if (yes) stamps.file else stamps.app, onlyIfNotAsked = true)
    }
    if (appAllowed) {
      ask.needs.filter { host.consents.supportsNeed(it) && stillOpen(it) }.forEach {
        val yes = it in allowed
        host.setNeedConsent(pkg, it, state(yes), if (yes) stamps.needs[it] else stamps.app, onlyIfNotAsked = true)
      }
    }
    val asked = ask.requested + ask.needs
    val decided = host.consentSnapshot(pkg, asked)
    // R39-AB: il no all'app vale per tutto, e lascia gli altri da chiedere. Ogni altra risposta, sì o no, che non e' quella
    // scritta si dice: l'archivio non ancora aperto, o una scelta fatta altrove che qui non si cambia (stillOpen).
    if (decided.app == AiAssistConsentState.Denied) {
      // C5: l'app bloccata (qui, o altrove mentre il foglio era aperto) ferma anche il resto, e riprovare non lo cambia. Un
      // sì che non vale si dice con l'app; un no c'e' gia'.
      val lostYes = ask.asked.any { it in allowed } && !(ask.askApp && AiAssistError.NeedsApp !in allowed)
      return if (lostYes) decided.copy(notSaved = setOf(AiAssistError.NeedsApp)) else decided
    }
    val unsaved = ask.asked.filterTo(LinkedHashSet()) {
      decided.state(it) != state(it in allowed) && (it !in ask.needs || host.consents.supportsNeed(it))
    }
    return if (unsaved.isEmpty()) decided else decided.copy(notSaved = unsaved)
  }

  companion object {
    /** L'azione dell'Activity del consenso di PampAI. */
    const val ACTION = "dev.antigravity.fluidengine.ai.action.ASSIST_CONSENT"

    /** L'extra della richiesta: l'app vuole anche mandare la pagina (un foglio solo per le due domande). */
    const val EXTRA_WITH_PAGE = "dev.antigravity.fluidengine.ai.extra.ASSIST_WITH_PAGE"

    /** L'extra del risultato per la pagina: `allowed`, `denied` o `not_asked`. */
    const val EXTRA_CONSENT = "dev.antigravity.fluidengine.ai.extra.ASSIST_CONSENT"

    /** L'extra del risultato per l'app (F9.1b). */
    const val EXTRA_APP_CONSENT = "dev.antigravity.fluidengine.ai.extra.ASSIST_APP_CONSENT"

    /** F9.13: l'extra della richiesta, l'app vuole mandare il file aperto (`consentIntent(file = true)`). */
    const val EXTRA_WITH_FILE = "dev.antigravity.fluidengine.ai.extra.ASSIST_WITH_FILE"

    /** F9.13: l'extra del risultato per i file. */
    const val EXTRA_FILE_CONSENT = "dev.antigravity.fluidengine.ai.extra.ASSIST_FILE_CONSENT"

    /**
     * R38 · P-31c: l'extra della richiesta coi bisogni (`String[]`, [AiAssistConsentNeeds.All]). C'e' solo quando l'app
     * chiede un bisogno nuovo; la pagina e il file restano anche in [EXTRA_WITH_PAGE] e [EXTRA_WITH_FILE], cosi' una PampAI
     * di prima chiede quello che sa.
     */
    const val EXTRA_NEEDS = "dev.antigravity.fluidengine.ai.extra.ASSIST_NEEDS"

    /** R38 · P-31c: l'extra del risultato per i bisogni nuovi: un `Bundle` bisogno → `allowed`, `denied` o `not_asked`. */
    const val EXTRA_NEEDS_CONSENT = "dev.antigravity.fluidengine.ai.extra.ASSIST_NEEDS_CONSENT"

    /** I sì dei tre flag della forma di prima. */
    internal fun legacyAllows(app: Boolean, page: Boolean, file: Boolean): Set<String> = buildSet {
      if (app) add(AiAssistError.NeedsApp)
      if (page) add(AiAssistError.NeedsPage)
      if (file) add(AiAssistError.NeedsFile)
    }

    /** I bisogni della forma di prima della richiesta (`consentIntent(page, file)`). */
    internal fun legacyNeeds(page: Boolean, file: Boolean): Set<String> = legacyAllows(app = false, page = page, file = file)

    /**
     * R38 · P-31c · I bisogni che la richiesta chiede, letti dall'Intent: quelli di [EXTRA_NEEDS] che questo engine conosce,
     * piu' la pagina e il file degli extra di prima. Il sì per l'app si chiede comunque la prima volta: non serve dirlo.
     * Cosa si chiede davvero lo decide [begin] con la tabella di PampAI.
     */
    fun needsOf(intent: Intent?): Set<String> {
      intent ?: return emptySet()
      return buildSet {
        intent.getStringArrayExtra(EXTRA_NEEDS)?.filterTo(this) { AiAssistConsentNeeds.known(it) && it != AiAssistError.NeedsApp }
        if (wantsPage(intent)) add(AiAssistError.NeedsPage)
        if (wantsFile(intent)) add(AiAssistError.NeedsFile)
      }
    }

    /** E' una richiesta di consenso? */
    fun isRequest(intent: Intent?): Boolean = intent?.action == ACTION

    /** La richiesta vuole anche la pagina? */
    fun wantsPage(intent: Intent?): Boolean = intent?.getBooleanExtra(EXTRA_WITH_PAGE, false) == true

    /** F9.13: la richiesta vuole il sì per i file? */
    fun wantsFile(intent: Intent?): Boolean = intent?.getBooleanExtra(EXTRA_WITH_FILE, false) == true

    /**
     * Chi chiede, dal sistema, se ha la stessa firma dell'ospite; altrimenti null. Senza `startActivityForResult` il
     * sistema non lo dice, e la risposta e' null. F10.13: con [policy] di un ospite di sviluppo vale anche un pacchetto
     * del suo elenco ([AiAssistPolicy.devSigners]) con l'impronta giusta.
     */
    fun callerOf(activity: Activity, policy: AiAssistPolicy? = null): String? {
      val pkg = activity.callingPackage ?: return null
      // Lo stesso pacchetto (un ospite di prova dentro l'app) e' sempre se stesso.
      if (pkg == activity.packageName) return pkg
      val same = runCatching { activity.packageManager.checkSignatures(activity.packageName, pkg) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false)
      if (same) return pkg
      if (policy != null && policy.acceptsDevSigner(pkg, AiAssistSigners.certificates(activity.packageManager, pkg))) return pkg
      return null
    }

    /** Il risultato da restituire all'app ([Activity.setResult] con `RESULT_OK`). */
    fun resultIntent(decided: Step.Decided): Intent = Intent()
      .putExtra(EXTRA_APP_CONSENT, AiAssistProtocol.consentId(decided.app))
      .putExtra(EXTRA_CONSENT, AiAssistProtocol.consentId(decided.page))
      .putExtra(EXTRA_FILE_CONSENT, AiAssistProtocol.consentId(decided.file))
      .also { out ->
        // R38 · P-31c: i bisogni nuovi, solo se ce ne sono (il risultato della forma di prima resta identico).
        if (decided.needs.isNotEmpty()) {
          out.putExtra(EXTRA_NEEDS_CONSENT, Bundle().apply { decided.needs.forEach { (need, state) -> putString(need, AiAssistProtocol.consentId(state)) } })
        }
      }

    /**
     * La scelta letta dall'app, dal risultato dell'Activity di PampAI (aperta con `AiAssistClient.consentIntent()` e
     * `ActivityResultContracts.StartActivityForResult`): null se PampAI non c'e' o l'utente e' uscito senza scegliere.
     */
    fun resultOf(resultCode: Int, intent: Intent?): AiAssistConsentAnswer? {
      if (resultCode != Activity.RESULT_OK || intent == null) return null
      val page = intent.getStringExtra(EXTRA_CONSENT) ?: return null
      val app = intent.getStringExtra(EXTRA_APP_CONSENT)?.let { AiAssistProtocol.consentOf(it) } ?: AiAssistConsentState.Allowed
      val file = AiAssistProtocol.consentOf(intent.getStringExtra(EXTRA_FILE_CONSENT))
      // R38 · P-31c: i bisogni nuovi; da una PampAI di prima non ci sono, e valgono «non chiesto».
      val needs = intent.getBundleExtra(EXTRA_NEEDS_CONSENT)?.let { b ->
        AiAssistConsentNeeds.Extended.filter { b.containsKey(it) }.associateWith { AiAssistProtocol.consentOf(b.getString(it)) }
      }.orEmpty()
      return AiAssistConsentAnswer(app, AiAssistProtocol.consentOf(page), file, needs)
    }
  }
}
