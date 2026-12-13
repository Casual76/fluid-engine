package dev.antigravity.fluidengine.imelink

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.util.Log
import java.util.Locale

/**
 * R38 · K-13 · Le impostazioni della voce condivise (§ 5 del contratto v1). Lingua, stile e vocabolario della
 * dettatura stanno nella tastiera, l'unica fonte sul telefono; le app firmate Pampa li leggono dal suo provider. Niente
 * login, niente rete.
 *
 * Il provider è uno solo, esportato e **in sola lettura**: autorità [Authority] (nella variante di prova
 * [DebugAuthority]), `readPermission` [ReadPermission] con `protectionLevel="signature"`, **che dichiara solo la
 * tastiera** (il manifest del modulo porta solo il `uses-permission`). La tastiera controlla anche la firma di chi
 * chiama ([isCallerTrusted]): due serrature.
 *
 * - `content://…/settings/1` ([SettingsPath]) dà una riga con [ColumnRevision], [ColumnLanguage], [ColumnLanguages],
 *   [ColumnStyle], [ColumnCustomInstruction], [ColumnSilenceMs];
 * - `content://…/vocabulary/1` ([VocabularyPath]) dà una riga per parola, colonna [ColumnWord];
 * - a ogni cambio la tastiera manda `notifyChange` sugli URI.
 *
 * **La scrittura delle colonne la fissa il modulo:** [ColumnLanguages] è una stringa con i tag BCP-47 separati da
 * virgole, la principale per prima (un tag non contiene mai virgole); [ColumnCustomInstruction] è null se lo stile non
 * è `custom`. La tastiera costruisce le righe con [settingsCursor] e [vocabularyCursor], così i due lati non divergono.
 */
object FluidVoiceSettingsContract {

  /** L'autorità del provider della Fluid Keyboard. */
  const val Authority: String = "dev.pampa.keyboard.voice"

  /** L'autorità della variante di prova (`dev.pampa.keyboard.debug`). */
  const val DebugAuthority: String = "dev.pampa.keyboard.debug.voice"

  /** Il permesso di lettura. Lo dichiara **solo** la tastiera, con `protectionLevel="signature"`. */
  const val ReadPermission: String = "dev.pampa.keyboard.permission.READ_VOICE_SETTINGS"

  /** Il percorso della riga delle impostazioni, con la versione del contratto. */
  const val SettingsPath: String = "settings/1"

  /** Il percorso del vocabolario, con la versione del contratto. */
  const val VocabularyPath: String = "vocabulary/1"

  /** `long`, cresce a ogni cambio. */
  const val ColumnRevision: String = "revision"

  /** La lingua principale della tastiera, BCP-47 corto (`it`). */
  const val ColumnLanguage: String = "language"

  /** Le lingue attive, la principale per prima: tag separati da virgole. */
  const val ColumnLanguages: String = "languages"

  /** Lo stile: uno di [Styles]. */
  const val ColumnStyle: String = "style"

  /** L'istruzione dello stile personalizzato, al più [MaxCustomInstructionLength] caratteri; solo con `custom`. */
  const val ColumnCustomInstruction: String = "custom_instruction"

  /** Il silenzio che chiude la dettatura, uno di [SilenceValues]. */
  const val ColumnSilenceMs: String = "silence_ms"

  /** Una parola del vocabolario. */
  const val ColumnWord: String = "word"

  /** Gli stili, gli stessi codici del protocollo 5 (K-01). */
  val Styles: List<String> = listOf("auto", "clean", "chat", "email", "notes", "custom")

  /** Lo stile personalizzato: l'unico che ha un'istruzione. */
  const val StyleCustom: String = "custom"

  /** I silenzi ammessi, in millisecondi. */
  val SilenceValues: List<Int> = listOf(4_000, 8_000, 15_000)

  /** Il tetto dell'istruzione personalizzata (§ 5.1). */
  const val MaxCustomInstructionLength: Int = 500

  /**
   * Il tetto del vocabolario (§ 5.1): lo stesso che la tastiera usa per K-01 (`AiAssistDictation.MaxVocabularyWords` di
   * engine-ai-bridge, 400 parole). Il modulo non dipende dal ponte: la parità la tiene una prova. Il lettore si ferma qui.
   */
  const val MaxVocabularyWords: Int = 400

  /**
   * Il tetto di una parola del vocabolario, in caratteri, quello di K-01 (`AiAssistDictation.MaxWordChars`, 64): una
   * parola più lunga si scarta.
   */
  const val MaxWordLength: Int = 64

  /** L'autorità del provider del pacchetto tastiera [keyboardPackage]. */
  fun authorityOf(keyboardPackage: String): String = "$keyboardPackage.voice"

  /** `content://[authority]/settings/1`. */
  fun settingsUri(authority: String = Authority): Uri = Uri.parse("content://$authority/$SettingsPath")

  /** `content://[authority]/vocabulary/1`. */
  fun vocabularyUri(authority: String = Authority): Uri = Uri.parse("content://$authority/$VocabularyPath")

  /** Lato tastiera: la riga di `settings/1` per [settings] (il vocabolario va in [vocabularyCursor]). */
  fun settingsCursor(settings: FluidVoiceSettings): Cursor =
    MatrixCursor(arrayOf(ColumnRevision, ColumnLanguage, ColumnLanguages, ColumnStyle, ColumnCustomInstruction, ColumnSilenceMs)).apply {
      addRow(
        arrayOf<Any?>(
          settings.revision,
          settings.language,
          settings.languages.joinToString(","),
          settings.style,
          settings.customInstruction.takeIf { settings.style == StyleCustom },
          settings.silenceMs,
        ),
      )
    }

  /** Lato tastiera: le righe di `vocabulary/1`, una per parola. */
  fun vocabularyCursor(words: List<String>): Cursor = MatrixCursor(arrayOf(ColumnWord)).apply {
    words.forEach { addRow(arrayOf<Any?>(it)) }
  }

  /**
   * Lato tastiera, dentro `query` del provider: chi chiama (`Binder.getCallingUid`) è firmato Pampa? È la seconda
   * serratura, accanto al permesso: vale anche se il permesso arrivasse a un'app che non lo merita.
   */
  fun isCallerTrusted(context: Context): Boolean = FluidImeLinkTrust.isPampaSigned(context.packageManager, Binder.getCallingUid())
}

/**
 * R38 · K-13 · Le impostazioni della voce lette dalla tastiera (§ 5.1), o i valori di serie dell'app quando il provider
 * non risponde ([source]).
 *
 * I dati del provider **si usano solo per la dettatura in corso** (§ 6.6): il vocabolario e l'istruzione possono andare
 * nella richiesta al servizio di trascrizione scelto dall'utente, ma non si salvano, non si sincronizzano e non finiscono
 * nei registri. Per questo [toString] dice solo da dove vengono e la revisione. In incognito l'app non usa il
 * vocabolario ([FluidVoiceLink.incognito]).
 *
 * @property revision cresce a ogni cambio; -1 nei valori di serie.
 * @property language la lingua principale, BCP-47 corto (`it`).
 * @property languages le lingue attive, la principale per prima.
 * @property style uno di [FluidVoiceSettingsContract.Styles].
 * @property customInstruction l'istruzione dello stile `custom`, al più 500 caratteri; null con gli altri stili.
 * @property silenceMs il silenzio che chiude la dettatura: 4 000, 8 000 o 15 000.
 * @property vocabulary le parole dell'utente che aiutano la dettatura.
 */
class FluidVoiceSettings(
  val revision: Long,
  val language: String,
  val languages: List<String>,
  val style: String,
  val customInstruction: String?,
  val silenceMs: Int,
  val vocabulary: List<String>,
  val source: Source = Source.Keyboard,
) {
  /** Da dove vengono i valori. */
  enum class Source {
    /** Dal provider della tastiera. */
    Keyboard,

    /** Nessuna tastiera Pampa affidabile ha il provider (assente, o firma sbagliata). */
    NoKeyboard,

    /** Il permesso di lettura non c'è (per esempio l'app installata prima della tastiera: da provare in T15.2). */
    PermissionDenied,

    /** Prima dello sblocco (Direct Boot): le impostazioni sono nella memoria cifrata con lo sblocco. */
    Locked,

    /** Il provider c'è ma non ha risposto bene. */
    Unavailable,
  }

  /** Vengono dalla tastiera. */
  val fromKeyboard: Boolean get() = source == Source.Keyboard

  /** Una copia con altri valori. */
  fun copy(
    revision: Long = this.revision,
    language: String = this.language,
    languages: List<String> = this.languages,
    style: String = this.style,
    customInstruction: String? = this.customInstruction,
    silenceMs: Int = this.silenceMs,
    vocabulary: List<String> = this.vocabulary,
    source: Source = this.source,
  ): FluidVoiceSettings = FluidVoiceSettings(revision, language, languages, style, customInstruction, silenceMs, vocabulary, source)

  override fun equals(other: Any?): Boolean = other is FluidVoiceSettings && revision == other.revision && language == other.language &&
    languages == other.languages && style == other.style && customInstruction == other.customInstruction &&
    silenceMs == other.silenceMs && vocabulary == other.vocabulary && source == other.source

  override fun hashCode(): Int = listOf(revision, language, languages, style, customInstruction, silenceMs, vocabulary, source).hashCode()

  /** Mai i valori: niente dati dell'utente nei registri (§ 6.4, § 6.6). */
  override fun toString(): String = "FluidVoiceSettings(source=$source, revision=$revision)"

  companion object {
    /**
     * I valori di serie del modulo: la lingua del telefono, stile `auto`, nessuna istruzione, silenzio 8 000 ms (il
     * valore di mezzo), vocabolario vuoto. Un'app che ha i suoi li passa a [FluidVoiceSettingsReader].
     */
    fun defaults(locale: Locale = Locale.getDefault(), source: Source = Source.NoKeyboard): FluidVoiceSettings {
      val language = locale.language.ifEmpty { "it" }
      return FluidVoiceSettings(-1L, language, listOf(language), "auto", null, 8_000, emptyList(), source)
    }
  }
}

/**
 * R38 · K-13 · L'aiuto di lettura lato app (§ 5.2): legge le impostazioni della voce dal provider della tastiera, le
 * osserva, e quando il provider non risponde usa i valori di serie ([defaults]) e lo dice nel registro di prova
 * (solo il motivo, mai i valori).
 *
 * Prima di chiedere controlla che il provider sia **di una tastiera Pampa affidabile** (un pacchetto di
 * [FluidImeLinkTrust.KeyboardPackages] con la firma Pampa), così un'app che si prendesse l'autorità a tastiera assente
 * non verrebbe mai letta. Si preferisce la tastiera attiva, se è in elenco e affidabile; altrimenti l'ordine fisso, la
 * tastiera vera prima della variante di prova.
 *
 * [read] legge dal disco di un'altra app: chiamalo fuori dal thread principale.
 */
class FluidVoiceSettingsReader(
  context: Context,
  private val defaults: FluidVoiceSettings = FluidVoiceSettings.defaults(),
) {
  private val appContext = context.applicationContext

  /** La revisione dell'ultima lettura dalla tastiera, o null se non c'è stata. */
  @Volatile
  var lastRevision: Long? = null
    private set

  /**
   * La `revision` di un segnale `dev.pampa.voice.settings` ([FluidVoiceLink.Listener.onSettingsChanged]) è nuova?
   * Se sì l'app rilegge con [read].
   */
  fun isNewRevision(revision: Long): Boolean = revision != lastRevision

  /**
   * L'autorità del provider affidabile, o null se nessuna tastiera Pampa affidabile ce l'ha. Prima quella della tastiera
   * attiva, se è in elenco (i segnali `settings` portano la sua `revision`); poi l'ordine fisso, la tastiera vera prima
   * della variante di prova.
   */
  fun trustedAuthority(): String? {
    val pm = appContext.packageManager
    val active = FluidImeLinkTrust.activeKeyboardPackage(appContext)?.takeIf { it in FluidImeLinkTrust.KeyboardPackages }
    val order = listOfNotNull(active) + FluidImeLinkTrust.KeyboardPackages.filter { it != active }
    return order.firstNotNullOfOrNull { keyboard ->
      val authority = FluidVoiceSettingsContract.authorityOf(keyboard)
      val owner = runCatching { pm.resolveContentProvider(authority, 0)?.packageName }.getOrNull()
      authority.takeIf { owner == keyboard && FluidImeLinkTrust.isPampaSigned(pm, keyboard) }
    }
  }

  /** Le impostazioni dalla tastiera, o i valori di serie col motivo in [FluidVoiceSettings.source]. */
  fun read(): FluidVoiceSettings {
    if (!isUserUnlocked()) return fallback(FluidVoiceSettings.Source.Locked)
    val authority = trustedAuthority() ?: return fallback(FluidVoiceSettings.Source.NoKeyboard)
    if (appContext.checkSelfPermission(FluidVoiceSettingsContract.ReadPermission) != PackageManager.PERMISSION_GRANTED) {
      return fallback(FluidVoiceSettings.Source.PermissionDenied)
    }
    return try {
      val settings = querySettings(authority) ?: return fallback(FluidVoiceSettings.Source.Unavailable)
      val vocabulary = queryVocabulary(authority) ?: return fallback(FluidVoiceSettings.Source.Unavailable)
      settings.copy(vocabulary = vocabulary).also { lastRevision = it.revision }
    } catch (_: SecurityException) {
      fallback(FluidVoiceSettings.Source.PermissionDenied)
    } catch (_: RuntimeException) {
      fallback(FluidVoiceSettings.Source.Unavailable)
    }
  }

  /**
   * Osserva i cambi (`notifyChange` della tastiera) sul provider della tastiera affidabile ([trustedAuthority]).
   * [onChange] arriva su [handler] (di serie il thread principale); poi l'app rilegge con [read]. Chiudi il risultato
   * per smettere.
   *
   * **Non fa mai cadere l'app.** Da Android 8 il sistema lancia `SecurityException` se si osserva un'autorità che non
   * c'è o senza il permesso di lettura: il modulo osserva solo il provider della tastiera affidabile, solo col permesso,
   * e se il sistema dice no lo scrive nel registro (solo il motivo) e restituisce un risultato che non osserva niente.
   * Senza tastiera o senza permesso non osserva niente: l'app richiama `observe` quando le cose cambiano (al rientro
   * nell'app, o al primo segnale `settings` della tastiera).
   */
  fun observe(handler: Handler? = Handler(Looper.getMainLooper()), onChange: () -> Unit): AutoCloseable {
    val authority = trustedAuthority() ?: return idle("nessuna tastiera Pampa affidabile")
    if (appContext.checkSelfPermission(FluidVoiceSettingsContract.ReadPermission) != PackageManager.PERMISSION_GRANTED) {
      return idle("permesso di lettura mancante")
    }
    val callback = onChange
    val observer = object : ContentObserver(handler) {
      override fun onChange(selfChange: Boolean) = callback()
    }
    val resolver = appContext.contentResolver
    try {
      resolver.registerContentObserver(Uri.parse("content://$authority/"), true, observer)
    } catch (_: SecurityException) {
      return idle("il sistema rifiuta l'osservatore")
    }
    return AutoCloseable { runCatching { resolver.unregisterContentObserver(observer) } }
  }

  private fun idle(reason: String): AutoCloseable {
    runCatching { Log.i(LogTag, "impostazioni della voce: nessun osservatore ($reason)") }
    return AutoCloseable {}
  }

  private fun fallback(reason: FluidVoiceSettings.Source): FluidVoiceSettings {
    runCatching { Log.i(LogTag, "impostazioni della voce: valori di serie (${reason.name})") }
    return defaults.copy(source = reason)
  }

  private fun isUserUnlocked(): Boolean =
    runCatching { appContext.getSystemService(UserManager::class.java)?.isUserUnlocked != false }.getOrDefault(true)

  private fun querySettings(authority: String): FluidVoiceSettings? =
    appContext.contentResolver.query(FluidVoiceSettingsContract.settingsUri(authority), null, null, null, null)?.use { c ->
      if (!c.moveToFirst()) return null
      val revision = c.long(FluidVoiceSettingsContract.ColumnRevision) ?: return null
      val language = c.string(FluidVoiceSettingsContract.ColumnLanguage)?.takeIf(::isLanguageTag) ?: defaults.language
      val others = c.string(FluidVoiceSettingsContract.ColumnLanguages).orEmpty().split(',').map { it.trim() }.filter(::isLanguageTag)
      val languages = (listOf(language) + others.filter { it != language }).distinct()
      val style = c.string(FluidVoiceSettingsContract.ColumnStyle)?.takeIf { it in FluidVoiceSettingsContract.Styles } ?: defaults.style
      val instruction = c.string(FluidVoiceSettingsContract.ColumnCustomInstruction)
        ?.takeIf { style == FluidVoiceSettingsContract.StyleCustom }
        ?.let(::cutInstruction)
      val silence = c.long(FluidVoiceSettingsContract.ColumnSilenceMs)?.toInt()?.takeIf { it in FluidVoiceSettingsContract.SilenceValues } ?: defaults.silenceMs
      FluidVoiceSettings(revision, language, languages, style, instruction, silence, emptyList(), FluidVoiceSettings.Source.Keyboard)
    }

  private fun queryVocabulary(authority: String): List<String>? =
    appContext.contentResolver.query(FluidVoiceSettingsContract.vocabularyUri(authority), null, null, null, null)?.use { c ->
      val column = c.getColumnIndex(FluidVoiceSettingsContract.ColumnWord)
      if (column < 0) return null
      val words = ArrayList<String>()
      while (words.size < FluidVoiceSettingsContract.MaxVocabularyWords && c.moveToNext()) {
        val word = c.getString(column)?.trim().orEmpty()
        if (word.isNotEmpty() && word.length <= FluidVoiceSettingsContract.MaxWordLength) words += word
      }
      words
    }

  private fun Cursor.string(column: String): String? = getColumnIndex(column).takeIf { it >= 0 }?.let { if (isNull(it)) null else getString(it) }

  private fun Cursor.long(column: String): Long? = getColumnIndex(column).takeIf { it >= 0 }?.let { if (isNull(it)) null else getLong(it) }

  /** BCP-47 è solo ASCII: lettere, cifre e `-`. */
  private fun isLanguageTag(tag: String): Boolean = tag.length in 2..35 && tag.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' }

  /** Il tetto dell'istruzione su un confine di carattere: un'emoji alla posizione 500 non si spezza (resta fuori). */
  private fun cutInstruction(text: String): String {
    val max = FluidVoiceSettingsContract.MaxCustomInstructionLength
    if (text.length <= max) return text
    val end = if (Character.isHighSurrogate(text[max - 1]) && Character.isLowSurrogate(text[max])) max - 1 else max
    return text.substring(0, end)
  }

  private companion object {
    const val LogTag = "FluidImeLink"
  }
}
