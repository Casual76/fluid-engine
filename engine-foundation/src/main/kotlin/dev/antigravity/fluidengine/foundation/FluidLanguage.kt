package dev.antigravity.fluidengine.foundation

import android.content.Context
import android.os.LocaleList
import java.util.Locale

/**
 * F8.53 · La lingua delle parole che l'engine dice da sé: **l'italiano in un'app in italiano, l'inglese in tutti gli altri
 * casi** (R39 · FY-80: conta la lingua **dell'app**, quella delle risorse, anche se il sistema ne ha un'altra: app italiana su un
 * telefono in inglese → italiano; app inglese su un telefono italiano → inglese). È la regola delle app Pampa (scelta di Alessio del 1/12/2026): la lingua di ripiego è sempre
 * l'inglese.
 *
 * Di serie le liste di parole (`FluidLabels` e le altre `*Labels` e `*Strings`) seguono questa lingua: un'app che non passa
 * niente è in italiano su un telefono italiano e in inglese su uno francese. Un'app che passa le sue parole vince sempre.
 *
 * La lingua si legge **dalle risorse** ([of] con un `Context`): l'engine ha la stessa disposizione delle app,
 * `values/` in inglese e `values-it` in italiano, e la voce `fluid_language` dice quale delle due Android ha scelto. Così le
 * parole scritte in Kotlin non possono discordare dalle risorse, qualunque lista di lingue abbia il telefono: contano la
 * lingua scelta per l'app (`setApplicationLocales`, «Lingua dell'app» delle impostazioni), le lingue che l'app tiene
 * (`resourceConfigurations`) e la ricreazione dopo un cambio di lingua.
 */
enum class FluidLanguage(
  /** La sigla della lingua: `it` o `en`. */
  val tag: String,
) {
  Italian("it"),
  English("en");

  /** La Locale della lingua, senza paese: per i plurali e per scegliere le parole. */
  val locale: Locale get() = if (this == Italian) Locale.ITALIAN else Locale.ENGLISH

  /** Uno dei due valori, secondo la lingua. */
  fun <T> pick(italian: T, english: T): T = if (this == Italian) italian else english

  /**
   * La Locale per scrivere date e numeri dentro una frase in questa lingua: quella del telefono ([phone]) se è della stessa
   * lingua (it-CH, en-GB restano tali), altrimenti la lingua da sola. Su un telefono francese l'inglese scrive «Nov 24»,
   * non «24 nov.»: le parole e i nomi dei mesi non si mescolano.
   */
  fun formatLocale(phone: Locale?): Locale = if (phone != null && phone.language == tag) phone else locale

  companion object {
    /** La lingua di una Locale: `it` è l'italiano, ogni altra l'inglese. */
    @JvmStatic
    fun of(locale: Locale?): FluidLanguage = if (locale?.language == Italian.tag) Italian else English

    /**
     * La lingua che Android ha scelto per le risorse di [context] (la voce `fluid_language`: `en` in `values/`, `it` in
     * `values-it`). È quella da usare in un componente: segue la configurazione di [context], compresa la lingua dell'app.
     */
    @JvmStatic
    fun of(context: Context): FluidLanguage {
      val resources = context.resources
      val locales = resources.configuration.locales
      cache?.let { (key, language) -> if (key == locales) return language }
      val language = runCatching { resources.getString(R.string.fluid_language) }
        .map { if (it == Italian.tag) Italian else English }
        .getOrElse { of(if (locales.isEmpty) null else locales.get(0)) }
      cache = locales to language
      return language
    }

    /**
     * La lingua del processo, per le parole che non hanno né un `Context` né una composizione (le liste globali come
     * `FluidPdfStrings.current`, i messaggi d'errore, i valori di serie delle funzioni senza `Context`). È quella di
     * `Locale.getDefault()`, che Android tiene uguale alla lingua scelta per le risorse dell'app.
     *
     * R39 · FY-80 · **Dove c'è un `Context` o una composizione non va usata**: è la lingua del processo, che coincide con
     * quella dell'app solo di norma (un `Context` con una configurazione sua, una `Locale.setDefault` dell'app e una prova
     * possono discordare). Lì la lingua dell'app è [of] con il `Context`, o `fluidLanguage()` in una composizione.
     */
    @JvmStatic
    val current: FluidLanguage get() = of(Locale.getDefault())

    /**
     * La lingua scelta per una lista di lingue: la stessa per le stesse risorse. Una voce sola basta (una lista per volta,
     * quella della configurazione in uso); una lista nuova rilegge la risorsa.
     */
    @Volatile
    private var cache: Pair<LocaleList, FluidLanguage>? = null
  }
}

/**
 * F8.53 · Le parole di una lista nelle due lingue, fatte una volta sola per lingua. Le liste dell'engine lo usano per il loro
 * `of(lingua)`:
 *
 * ```kotlin
 * companion object {
 *   private val Words = FluidLanguageWords({ FluidHealthLabels() }, { english() })
 *   fun of(language: FluidLanguage): FluidHealthLabels = Words.of(language)
 * }
 * ```
 */
class FluidLanguageWords<T : Any>(italian: () -> T, english: () -> T) {
  private val italian by lazy(italian)
  private val english by lazy(english)

  /** Le parole nella lingua: sempre la stessa istanza per la stessa lingua. */
  fun of(language: FluidLanguage): T = if (language == FluidLanguage.Italian) italian else english
}
