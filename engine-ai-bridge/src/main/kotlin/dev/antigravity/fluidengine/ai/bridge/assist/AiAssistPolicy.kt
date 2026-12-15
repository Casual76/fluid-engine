package dev.antigravity.fluidengine.ai.bridge.assist

/**
 * La tabella delle app che possono chiedere a PampAI, con cosa possono chiedere (l'**ambito**). Sta nel codice, rivista
 * in git, come quella dell'Account Pampa (`AppPolicy` di `engine-account-host`). Il pacchetto di chi chiama lo dice il
 * sistema (l'uid di Binder), mai l'app. Le varianti di sviluppo (`.debug`, `.dev`) contano solo se l'ospite stesso e'
 * una build di sviluppo ([devBuild]).
 *
 * La tabella di serie ([DEFAULT]) e' una scelta di prodotto (domanda 2 di F9.1): le app con testo dell'utente
 * (ClasseViva, Pampa Notes, Pampa Mail) hanno tutti gli ambiti, le altre rispondono e usano i loro tool. F8.123 (M-15):
 * Pampa Mail anche [ScopeFile]. R36: Pampa Notes anche [ScopeFile] (PN-03); Fluid Weather anche [ScopeChat] (FW-07),
 * senza [Entry.requiresHistory], cosi' le sue domande della 3 restano.
 * La forma canonica per un ospite che usa la tabella e i firmatari di serie e' `AiAssistPolicy(devBuild = ...)`.
 *
 * F8.63 (K-03): **Fluid Keyboard** ([KeyboardPackage]) con gli ambiti della tastiera: domande, strumenti di scrittura,
 * traduzione, dettatura (per K-01) e chat di testo; niente strumenti delle app, niente pagina, niente file. E' la prima
 * app con [Entry.requiresHistory]: ogni sua domanda passa dal protocollo 5, con `history`, e niente finisce in «Dalle
 * app». La `.debug` (firmata anche lei con `pampa.jks`) vale solo con un PampAI di sviluppo.
 */
class AiAssistPolicy(
  val apps: Map<String, Entry> = DEFAULT,
  val devBuild: Boolean = false,
  /**
   * F10.13 · la firma di sviluppo (§ 20 della bozza di F9.13): i pacchetti di sviluppo che l'ospite accetta **anche con
   * un'altra firma**, con le impronte SHA-256 del loro certificato (esadecimale minuscolo). Vale **solo** se l'ospite
   * stesso e' una build di sviluppo ([devBuild]): la PampAI vera non lo legge, e li' il cancello resta «stessa firma».
   * Le impronte sono dati pubblici (le legge chiunque dall'APK), non segreti.
   */
  val devSigners: Map<String, Set<String>> = DEV_SIGNERS,
) {

  /**
   * Un'app della tabella: il pacchetto, il nome per le domande all'utente, gli ambiti `Scope*`.
   *
   * @param requiresHistory F8.63 (K-05): l'app manda **solo** domande del protocollo 5, con `history`. Una sua domanda
   *   della 3 o della 4 si rifiuta (`failed`) prima di partire, e niente finisce nella chat «Dalle app» (D-16 della
   *   tastiera). Il foglio del sì dice che il testo va al servizio scelto in PampAI e cosa resta.
   */
  data class Entry(val packageName: String, val name: String, val scopes: Set<String>, val requiresHistory: Boolean = false)

  /** La voce di [packageName], con le varianti di sviluppo solo se [devBuild]. */
  fun entryFor(packageName: String): Entry? {
    apps[packageName]?.let { return it }
    if (!devBuild) return null
    val base = DEV_SUFFIXES.firstNotNullOfOrNull { s -> packageName.takeIf { it.endsWith(s) }?.removeSuffix(s) } ?: return null
    return apps[base]?.copy(packageName = packageName)
  }

  /** [packageName] puo' usare [scope]? */
  fun allows(packageName: String, scope: String): Boolean = entryFor(packageName)?.scopes?.contains(scope) == true

  /**
   * F10.13: l'ospite di sviluppo accetta [packageName] con un'altra firma? Solo se l'ospite e' una build di sviluppo,
   * il pacchetto e' nell'elenco ([devSigners]) e una delle impronte del suo certificato ([certificates], SHA-256) e'
   * quella dell'elenco. Fuori dallo sviluppo sempre falso.
   */
  fun acceptsDevSigner(packageName: String, certificates: Set<String>): Boolean {
    if (!devBuild) return false
    val expected = devSigners[packageName] ?: return false
    return certificates.any { it.lowercase().replace(":", "") in expected.map { e -> e.lowercase().replace(":", "") } }
  }

  companion object {
    /** F9.13: l'app puo' mandare ad Aria il file aperto (serve anche il sì dell'utente per i file). */
    const val ScopeFile = "file"

    /** L'impronta SHA-256 del certificato di `pampa.jks` (CN=Pampa, O=PampaStore, C=IT): un dato pubblico. */
    const val PampaCertSha256 = "825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43"

    /** F10.13: la build di sviluppo di Pampa Archive, firmata con `pampa.jks`. */
    const val ArchiveDevPackage = "dev.pampa.archive.debug"

    /** F8.123 (M-15): Pampa Mail. */
    const val MailPackage = "dev.pampa.mail"

    /** F8.63 (K-03): Fluid Keyboard. */
    const val KeyboardPackage = "dev.pampa.keyboard"

    /** F8.63 (K-03): la build di prova della tastiera, firmata con `pampa.jks`: solo con un PampAI di sviluppo. */
    const val KeyboardDevPackage = "dev.pampa.keyboard.debug"

    /**
     * F10.13: l'elenco dell'ospite di sviluppo (la PampAI di prova della galleria). F8.63: anche la build di prova della
     * tastiera, con la stessa impronta.
     */
    val DEV_SIGNERS: Map<String, Set<String>> = mapOf(
      ArchiveDevPackage to setOf(PampaCertSha256),
      KeyboardDevPackage to setOf(PampaCertSha256),
    )

    /** Una domanda libera. */
    const val ScopeAnswer = "answer"

    /** Riscrivere un testo dell'utente. */
    const val ScopeRewrite = "rewrite"

    /** Riassumere un testo. */
    const val ScopeSummarize = "summarize"

    /** PampAI usa i tool dell'app che chiama. */
    const val ScopeTools = "tools"

    /** L'app puo' mandare la pagina (serve anche il sì dell'utente). */
    const val ScopePage = "page"

    /** F8.63 (K-02): tradurre un testo (`translate`, protocollo 5). */
    const val ScopeTranslate = "translate"

    /**
     * F8.63 (K-03): la dettatura (`dictate`). F8.64 (K-01): il metodo `dictate` del ponte, con la capacita'
     * `assist_dictate`; un PampAI che non la sa risponde `needs_update` (`needs = [dictate]`). Sta nella voce della
     * tastiera da F8.63, cosi' K-01 non ha cambiato la tabella.
     */
    const val ScopeDictate = "dictate"

    /**
     * F8.63 (K-05): aprire chat di **testo** senza file (protocollo 5, `history = full`). Nella tabella di serie la
     * tastiera e, da R36 (FW-07), Fluid Weather.
     */
    const val ScopeChat = "chat"

    /** F8.148: puo' trasferire la propria cronologia di chat. Si concede app per app. */
    const val ScopeImport = "import"

    // R38 · P-31c · Gli ambiti dei sì nuovi ([AiAssistConsentNeeds]). Sono tutti **fuori da [AllScopes]** e nella tabella
    // di serie valgono solo per le app indicate: li concedono, app per app, i pacchetti che portano la capacita' (P-32 la
    // modifica delle foto, P-35 immagini e web, P-36 la trascrizione, P-40 la correzione). Senza l'ambito il foglio del sì
    // non chiede quel bisogno: un'app non allarga il consenso da sola.

    /** R38 · P-31c: modificare le foto con Aria (`assist_image_edit`, P-32). */
    const val ScopeImageEdit = "image_edit"

    /** R38 · P-31c: Aria restituisce immagini all'app (`assist_images`, P-35); vale anche per la ricerca nella galleria. */
    const val ScopeImages = "images"

    /** R38 · P-31c: Aria cerca sul web per l'app (`assist_web`, P-35, H3). */
    const val ScopeWeb = "web"

    /** R38 · P-31c: la trascrizione lunga (`assist_transcribe`, P-36). */
    const val ScopeTranscribe = "transcribe"

    /** R38 · P-31c: la correzione delle trascrizioni (`assist_correct`, P-40). */
    const val ScopeCorrect = "correct"

    /**
     * Gli ambiti delle domande di testo (F9.1). F9.13: [ScopeFile] **non** ci sta di serie, si concede app per app
     * (Pampa Archive, ClasseViva Expressive, Pampa Mail, MyCloud Gallery e da R36 Pampa Notes).
     */
    val AllScopes: Set<String> = setOf(ScopeAnswer, ScopeRewrite, ScopeSummarize, ScopeTools, ScopePage)

    /** L'ambito che serve per un compito; null se il compito non e' conosciuto. */
    fun scopeFor(kind: String): String? = when (kind) {
      AiAssistTask.KindAnswer -> ScopeAnswer
      AiAssistTask.KindRewrite -> ScopeRewrite
      AiAssistTask.KindSummarize -> ScopeSummarize
      AiAssistTask.KindTranslate -> ScopeTranslate
      AiAssistTask.KindDictate -> ScopeDictate
      else -> null
    }

    val DEV_SUFFIXES = listOf(".debug", ".dev", ".e4")

    private val Answering = setOf(ScopeAnswer, ScopeTools, ScopePage)

    /** La tabella di partenza (stessi pacchetti dell'Account Pampa). */
    val DEFAULT: Map<String, Entry> = listOf(
      Entry("dev.antigravity.classevivaexpressive", "ClasseViva Expressive", AllScopes + ScopeFile + ScopeImport),
      Entry("dev.antigravity.fluidtransit", "Fluid Transit", Answering),
      // R36 (FW-07): Fluid Weather apre anche chat di testo col 5. Niente `requiresHistory`: le sue domande della 3 (coi suoi
      // strumenti e la pagina, che restano in «Dalle app») passano come prima.
      Entry("dev.pampa.fluidweather", "Fluid Weather", Answering + ScopeChat),
      // R36 (PN-03): Pampa Notes manda ad Aria anche il file aperto (una nota, un allegato), col suo sì per i file.
      Entry("dev.pampa.pampanotes", "Pampa Notes", AllScopes + ScopeFile + ScopeTranscribe + ScopeCorrect),
      // F8.123 (M-15 c): Mail manda ad Aria anche il file aperto (un allegato, una mail come `message/rfc822`).
      Entry(MailPackage, "Pampa Mail", AllScopes + ScopeFile),
      // R38 · P-32 (A8): la galleria modifica le foto con Aria (col suo sì per le foto).
      Entry("dev.pampa.mycloudgallery", "MyCloud Gallery", Answering + ScopeFile + ScopeImageEdit),
      Entry("com.p2r3.convert", "Universal Converter", Answering),
      // F10.13 (E-01 del piano dell'archivio): risponde e manda il file aperto, senza strumenti ne' pagina. La `.debug`
      // vale solo con un ospite di sviluppo, come le altre.
      Entry("dev.pampa.archive", "Pampa Archive", setOf(ScopeAnswer, ScopeFile)),
      // F8.63 (K-03 della tastiera): domande, scrittura, traduzione, dettatura (K-01) e chat di testo, sempre col 5.
      // R38 · P-32 (A8): anche la modifica delle foto, solo con l'istruzione di testo (senza maschera).
      // R38 · P-35 (H3): immagini nelle risposte e ricerca web di testo (fuori da AllScopes, solo Fluid Keyboard).
      Entry(
        KeyboardPackage,
        "Fluid Keyboard",
        setOf(ScopeAnswer, ScopeRewrite, ScopeTranslate, ScopeDictate, ScopeChat, ScopeImageEdit, ScopeImages, ScopeWeb),
        requiresHistory = true,
      ),
    ).associateBy { it.packageName }
  }
}
