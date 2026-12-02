package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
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
}

/** Il registro in memoria: per le prove e per un ospite che non deve ricordare. */
class InMemoryAiAssistConsentStore : AiAssistConsentStore {
  private val apps = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()
  private val pages = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()
  private val files = java.util.concurrent.ConcurrentHashMap<String, AiAssistConsentState>()

  override fun appConsent(packageName: String): AiAssistConsentState = apps[packageName] ?: AiAssistConsentState.NotAsked
  override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { apps[packageName] = consent }
  override fun pageConsent(packageName: String): AiAssistConsentState = pages[packageName] ?: AiAssistConsentState.NotAsked
  override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { pages[packageName] = consent }
  override fun fileConsent(packageName: String): AiAssistConsentState = files[packageName] ?: AiAssistConsentState.NotAsked
  override fun setFileConsent(packageName: String, consent: AiAssistConsentState) { files[packageName] = consent }
  override fun forget(packageName: String) { apps.remove(packageName); pages.remove(packageName); files.remove(packageName) }
  override fun known(): Set<String> = apps.keys + pages.keys + files.keys
}

/**
 * Il registro nelle `SharedPreferences` private dell'ospite (un file, [name]). Letture dalla copia in memoria, scritture
 * con `apply`. Un processo solo: l'Activity del consenso e il provider devono stare nello stesso processo dell'ospite.
 */
class SharedPreferencesAiAssistConsentStore(context: Context, name: String = "fluid-ai-assist-consents") : AiAssistConsentStore {
  private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

  override fun appConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(APP + packageName, null))
  override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { prefs.edit().putString(APP + packageName, AiAssistProtocol.consentId(consent)).apply() }
  override fun pageConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(PAGE + packageName, null))
  override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { prefs.edit().putString(PAGE + packageName, AiAssistProtocol.consentId(consent)).apply() }
  override fun fileConsent(packageName: String): AiAssistConsentState = AiAssistProtocol.consentOf(prefs.getString(FILE + packageName, null))
  override fun setFileConsent(packageName: String, consent: AiAssistConsentState) { prefs.edit().putString(FILE + packageName, AiAssistProtocol.consentId(consent)).apply() }
  override fun forget(packageName: String) { prefs.edit().remove(APP + packageName).remove(PAGE + packageName).remove(FILE + packageName).apply() }
  override fun known(): Set<String> = prefs.all.keys.mapNotNull { key ->
    when {
      key.startsWith(APP) -> key.removePrefix(APP)
      key.startsWith(PAGE) -> key.removePrefix(PAGE)
      key.startsWith(FILE) -> key.removePrefix(FILE)
      else -> null
    }
  }.toSet()

  private companion object {
    const val APP = "app:"
    const val PAGE = "page:"
    const val FILE = "file:"
  }
}

/**
 * Cio' che l'utente ha scelto nel foglio di PampAI, come lo legge l'app ([AiAssistConsent.resultOf]). F9.13: [file],
 * il sì per i file («non chiesto» da un PampAI di prima).
 */
data class AiAssistConsentAnswer(val app: AiAssistConsentState, val page: AiAssistConsentState, val file: AiAssistConsentState = AiAssistConsentState.NotAsked)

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

  /** Un tasto del foglio: cosa vuol dire per l'app, per la pagina e (F9.13) per i file. */
  data class Choice(val label: String, val allowApp: Boolean, val allowPage: Boolean, val allowFile: Boolean = false)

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
    ) : Step {
      /**
       * La domanda nella lingua del processo ([FluidLanguage.current]): l'italiano su un telefono in italiano, l'inglese
       * negli altri casi (F8.70; prima era sempre italiana). Per una lingua data, [question] con la lingua.
       */
      val question: String
        get() = question(FluidLanguage.current)

      /** F8.70 · La domanda in [language]: l'italiano di sempre, o l'inglese. */
      fun question(language: FluidLanguage): String = if (language == FluidLanguage.Italian) italianQuestion() else englishQuestion()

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
        return if (askApp && askPage && !askFile) {
          listOf(Choice(allow, true, true), Choice(language.pick("Senza la pagina", "Without the Page"), true, false), Choice(deny, false, false))
        } else {
          listOf(Choice(allow, true, true, allowFile = askFile), Choice(deny, false, false))
        }
      }
    }

    /** Gia' deciso: niente da chiedere. F9.13: anche [file], il sì per i file. */
    data class Decided(val app: AiAssistConsentState, val page: AiAssistConsentState, val file: AiAssistConsentState = AiAssistConsentState.NotAsked) : Step

    /** Non si chiede: chi chiama non si sa o non e' in tabella. */
    data object Refused : Step
  }

  /**
   * Cosa fare per una richiesta di [callingPackage] (dal sistema) che vuole anche la pagina se [withPage]. Un'app gia'
   * rifiutata non viene richiesta ([Step.Decided] col «no»).
   */
  fun begin(callingPackage: String?, withPage: Boolean = false, withFile: Boolean = false): Step {
    callingPackage ?: return Step.Refused
    val entry = host.policy.entryFor(callingPackage) ?: return Step.Refused
    val app = host.consents.appConsent(callingPackage)
    val page = host.consents.pageConsent(callingPackage)
    val file = host.consents.fileConsent(callingPackage)
    if (app == AiAssistConsentState.Denied) return Step.Decided(app, page, file)
    val askApp = app == AiAssistConsentState.NotAsked
    // Nella versione 1 la pagina non va insieme al file: una domanda col file non chiede la pagina.
    val askFile = withFile && file == AiAssistConsentState.NotAsked && AiAssistPolicy.ScopeFile in entry.scopes
    val askPage = !askFile && withPage && page == AiAssistConsentState.NotAsked && AiAssistPolicy.ScopePage in entry.scopes
    return if (askApp || askPage || askFile) {
      Step.Ask(
        callingPackage, entry.name, askApp, askPage, askFile, host.fileKeepDays, history = entry.requiresHistory,
        dictation = entry.requiresHistory && AiAssistPolicy.ScopeDictate in entry.scopes,
      )
    } else {
      Step.Decided(app, page, file)
    }
  }

  /**
   * La risposta dell'utente a [ask] con [choice]. Con «Non consentire» la prima volta, l'app e' rifiutata e la pagina
   * resta da chiedere (non serve piu'); con «Senza la pagina» l'app puo' chiedere e la pagina e' negata. F9.13: col file,
   * «Non consentire» la prima volta rifiuta l'app; con l'app gia' consentita rifiuta solo i file, e il «no» si ricorda.
   */
  fun answer(ask: Step.Ask, choice: Choice): Step.Decided {
    if (ask.askApp) host.setAppConsent(ask.packageName, if (choice.allowApp) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
    val appAllowed = host.consents.appConsent(ask.packageName) == AiAssistConsentState.Allowed
    if (ask.askPage && appAllowed) host.setPageConsent(ask.packageName, if (choice.allowPage) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
    if (ask.askFile && appAllowed) host.setFileConsent(ask.packageName, if (choice.allowFile) AiAssistConsentState.Allowed else AiAssistConsentState.Denied)
    return Step.Decided(host.consents.appConsent(ask.packageName), host.consents.pageConsent(ask.packageName), host.consents.fileConsent(ask.packageName))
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

    /**
     * La scelta letta dall'app, dal risultato dell'Activity di PampAI (aperta con `AiAssistClient.consentIntent()` e
     * `ActivityResultContracts.StartActivityForResult`): null se PampAI non c'e' o l'utente e' uscito senza scegliere.
     */
    fun resultOf(resultCode: Int, intent: Intent?): AiAssistConsentAnswer? {
      if (resultCode != Activity.RESULT_OK || intent == null) return null
      val page = intent.getStringExtra(EXTRA_CONSENT) ?: return null
      val app = intent.getStringExtra(EXTRA_APP_CONSENT)?.let { AiAssistProtocol.consentOf(it) } ?: AiAssistConsentState.Allowed
      val file = AiAssistProtocol.consentOf(intent.getStringExtra(EXTRA_FILE_CONSENT))
      return AiAssistConsentAnswer(app, AiAssistProtocol.consentOf(page), file)
    }
  }
}
