package dev.antigravity.fluidengine.foundation

/**
 * F8.78 (M-92 di Pampa Mail, decisione D-81) · Le voci dell'aspetto che l'aspetto comune (Pampa Store) può scegliere per
 * tutte le app Pampa, ognuna con i campi di [EngineSettings] che la fanno.
 *
 * Con lo Store, ogni voce **segue lo Store** finché l'app non la cambia da sé; cambiata dall'app diventa un'**eccezione
 * locale**, che vale solo per quell'app e vince sullo Store, finché l'utente non torna a seguire lo Store. Restano
 * sempre dell'app (lo Store non li sceglie): il nero assoluto ([EngineSettings.amoledEnabled]), l'aptica e la sua forza.
 * La famiglia d'icone dello Store non è qui: non è un campo del tema.
 */
enum class EngineAppearanceItem {
  /** Chiaro, scuro o sistema ([EngineSettings.themeMode]). `AMOLED` vale «scuro»: il nero vero resta dell'app. */
  Theme,

  /** L'accento: [EngineSettings.accentMode], [EngineSettings.customAccentName] e [EngineSettings.dynamicColorEnabled]. */
  Accent,

  /** Il cursore del vetro ([EngineSettings.glassPreference]). */
  Glass,

  /** La grandezza del testo ([EngineSettings.textScale]). */
  TextScale,

  /** Il contrasto alto ([EngineSettings.highContrast]). */
  Contrast,

  /** «Riduci movimento» ([EngineSettings.reducedMotion]). */
  Motion,
  ;

  companion object {
    /** Tutte le voci: «torna a seguire Pampa Store» di serie le toglie tutte. */
    val All: Set<EngineAppearanceItem> = entries.toSet()

    /**
     * Le voci che cambiano da [before] a [after]. Il tema si confronta come lo mostra la sezione Aspetto: `AMOLED` è
     * «scuro», quindi accendere o spegnere il nero non cambia la voce del tema.
     */
    fun changed(before: EngineSettings, after: EngineSettings): Set<EngineAppearanceItem> = buildSet {
      if (themeChoiceOf(before) != themeChoiceOf(after)) add(Theme)
      if (before.accentMode != after.accentMode || before.customAccentName != after.customAccentName ||
        before.dynamicColorEnabled != after.dynamicColorEnabled
      ) {
        add(Accent)
      }
      if (before.glassPreference != after.glassPreference) add(Glass)
      if (before.textScale != after.textScale) add(TextScale)
      if (before.highContrast != after.highContrast) add(Contrast)
      if (before.reducedMotion != after.reducedMotion) add(Motion)
    }

    /** I nomi delle voci, per salvarle (un insieme di stringhe). */
    fun namesOf(items: Set<EngineAppearanceItem>): Set<String> = items.mapTo(LinkedHashSet()) { it.name }

    /** Le voci da nomi salvati; un nome che non si conosce più (una voce tolta da un engine nuovo) si salta. */
    fun fromNames(names: Collection<String>?): Set<EngineAppearanceItem> =
      names.orEmpty().mapNotNullTo(LinkedHashSet()) { name -> entries.firstOrNull { it.name == name } }

    private fun themeChoiceOf(settings: EngineSettings): ThemeMode =
      if (settings.themeMode == ThemeMode.AMOLED) ThemeMode.DARK else settings.themeMode
  }
}

/**
 * F8.78 · **Chi decide** ogni voce dell'aspetto quando c'è l'aspetto comune di Pampa Store: è quello che la sezione
 * Aspetto dell'engine (`fluidAppearanceSection(shared = …)`) scrive sotto ogni voce. Senza Store non c'è (`null`): la
 * sezione è quella di sempre.
 *
 * @param shared le voci che lo Store sceglie adesso (un valore comune, o l'eccezione dell'app tenuta nello Store).
 * @param local le eccezioni locali: le voci che l'app ha cambiato da sé. Vincono sullo Store.
 */
data class EngineAppearanceOrigin(
  val shared: Set<EngineAppearanceItem> = emptySet(),
  val local: Set<EngineAppearanceItem> = emptySet(),
) {
  /** La voce è un'eccezione di quest'app: vale il valore dell'app, anche se lo Store ne ha uno. */
  fun isLocal(item: EngineAppearanceItem): Boolean = item in local

  /** Il valore che si vede viene dallo Store: lo Store lo sceglie e l'app non l'ha cambiato. */
  fun isFromShared(item: EngineAppearanceItem): Boolean = item in shared && item !in local

  /** Almeno un'eccezione locale: è il momento della riga «Torna a seguire Pampa Store». */
  val hasLocal: Boolean get() = local.isNotEmpty()
}
