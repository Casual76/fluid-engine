/*
 * engine-share-in (4.0, F8.10, `arrivi-da-altre-app`): cio' che arriva da un'altra app, letto in un modo solo.
 * Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.sharein

import android.app.Activity
import android.app.ComponentCaller
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Un file arrivato, prima della copia: l'Uri dell'altra app, il tipo, il nome e il peso se l'app li dice.
 *
 * F8.88 (E-57), R38 (M-149) · [notGranted] e [refused] sono veri se l'Uri è stato **rifiutato** per sicurezza:
 * `file://` (o altro schema non `content://`), un provider dell'app stessa non dichiarato in
 * [FluidShareInPolicy.trustedAuthorities], oppure un Uri che chi ha condiviso non aveva il permesso di farci leggere
 * (o che non si è potuto verificare). Questi Uri restano nella lista solo per mostrare all'utente che non sono
 * arrivati, ma non vengono mai interrogati né aperti da [FluidShareIn.read] o [FluidShareIn.copy].
 *
 * **Avvertenza per chi copia da sé (M-149):** un'app che legge [FluidIncoming.Files] e apre gli Uri senza passare da
 * [FluidShareIn.copy] deve **sempre** scartare ogni file con [refused] o [notGranted] vero e verificare comunque
 * [fluidUnsafeUri] (o [FluidShareIn.isUnsafeUri]) prima di aprire qualsiasi Uri col `ContentResolver`.
 */
@Immutable
class FluidIncomingFile internal constructor(
  val uri: Uri,
  val mimeType: String?,
  val name: String?,
  val sizeBytes: Long?,
  val notGranted: Boolean,
  val refused: Boolean = notGranted,
) {
  constructor(uri: Uri, mimeType: String?, name: String?, sizeBytes: Long?) :
    this(uri, mimeType, name, sizeBytes, notGranted = false, refused = false)

  override fun toString(): String =
    "FluidIncomingFile($name, $mimeType, $sizeBytes B${if (refused) ", rifiutato" else if (notGranted) ", senza permesso" else ""})"
}

/** Perche' qualcosa non e' arrivato o non si tiene. */
enum class FluidShareInProblem {
  /** L'intent non e' una condivisione (un'azione che l'engine non conosce). */
  NotAShare,

  /** Una condivisione vuota: niente testo, niente file. */
  Empty,

  /** Un tipo che l'app non accetta ([FluidShareInPolicy.acceptedTypes]). */
  TypeNotAccepted,

  /** Un file oltre il tetto ([FluidShareInPolicy.maxFileBytes] o [FluidShareInPolicy.maxTotalBytes]). */
  TooLarge,

  /** Oltre il numero massimo di file ([FluidShareInPolicy.maxFiles]). */
  TooMany,

  /** Il file non si legge: il permesso manca o e' scaduto, o l'altra app non risponde. */
  Unreadable,

  /**
   * Un `file://`, un Uri dell'app stessa, o (F8.88, E-57) un Uri che chi ha condiviso non poteva farci leggere: mai letti,
   * sono la strada per far leggere all'app file che non deve dare. Quando nessuno e' arrivato, [FluidIncoming.Unsupported.names]
   * (R39, E-157) porta i nomi ripuliti, letti solo dal testo degli indirizzi.
   */
  UnsafeUri,

  /** F8.88 (E-59) · Lo spazio libero del telefono è finito (o stava per finire) durante la copia: il file a metà si toglie. */
  NoSpace,
}

/**
 * Cio' che e' arrivato, in una delle quattro forme in cui Android consegna (`SEND`, `SEND_MULTIPLE`, `PROCESS_TEXT`,
 * `VIEW`): un testo, un link, dei file, o niente che si possa tenere. Lo legge [FluidShareIn.read].
 */
sealed class FluidIncoming {
  /** Un testo; [selection] vero se viene dal menu del testo selezionato (`PROCESS_TEXT`), [readOnly] se non si puo' sostituire. */
  class Text(val text: String, val subject: String?, val selection: Boolean = false, val readOnly: Boolean = true) : FluidIncoming()

  /** Un link, col titolo che l'app di partenza gli da' (Chrome lo mette nell'oggetto). */
  class Link(val url: String, val title: String?) : FluidIncoming()

  /**
   * Dei file, con il testo che li accompagna se c'e'. [viewed] vero per «apri con» (`VIEW`).
   *
   * **Sicurezza (M-149):** in una condivisione mista (`SEND_MULTIPLE`) [files] può contenere anche gli Uri rifiutati
   * (`file://`, provider dell'app stessa, o senza permesso di chi ha condiviso) per mostrarli nella riga «Non arrivati»;
   * questi elementi hanno [FluidIncomingFile.refused] e [FluidIncomingFile.notGranted] a `true`. Chi copia i file da sé
   * senza [FluidShareIn.copy] deve saltarli sempre e ricontrollare [fluidUnsafeUri] prima di aprire l'Uri.
   */
  class Files(val files: List<FluidIncomingFile>, val text: String? = null, val viewed: Boolean = false) : FluidIncoming()

  /**
   * Niente da tenere, e perche'. [detail] e' un'indicazione tecnica (lo schema dell'indirizzo rifiutato, l'azione sconosciuta).
   *
   * **R39 · E-157 · [names]:** con [FluidShareInProblem.UnsafeUri] (nessun indirizzo concesso: un solo `SEND`, un
   * `SEND_MULTIPLE`, un «apri con» rifiutato) sono i nomi di quello che non e' arrivato, **ripuliti**, per dire «Non
   * arrivati: prova-arrivo.bin (non sicuro)» invece di un «non sicuro» senza nome. Vuoto per ogni altro motivo, e quando
   * dell'indirizzo non si legge un nome. Sono nell'ordine dell'arrivo, al massimo [FluidShareIn.MaxRefusedNames] (venti).
   *
   * Perche' e' sicuro: il nome viene **solo** da `uri.lastPathSegment`, il testo dell'indirizzo che l'altra app ha scritto, mai
   * da una `query` al `ContentResolver` (che aprirebbe il provider dell'altra app, o uno nostro non dichiarato fidato): nessun
   * codice altrui gira e nessun dato nostro viene letto. E' ripulito come i nomi mostrati dal foglio (`fluidDisplayName`: niente
   * caratteri di controllo ne' cambi di direzione del testo), senza percorsi (solo l'ultimo pezzo, anche dopo `%2F` e `\`),
   * senza punti e spazi ai bordi e nei 255 byte di Android. Non porta niente piu' di quello che l'altra app ha scritto: la
   * persona legge un nome che l'altra app ha dato, accanto a «non sicuro».
   */
  class Unsupported(val problem: FluidShareInProblem, val detail: String = "", val names: List<String> = emptyList()) : FluidIncoming() {
    @Deprecated("Aggiunto `names` in coda: la firma di prima resta per chi e' gia' compilato.", level = DeprecationLevel.HIDDEN)
    constructor(problem: FluidShareInProblem, detail: String = "") : this(problem, detail, emptyList())
  }
}

/**
 * Lettura e copia degli arrivi da altre app (4.0, F8.10). Il flusso di un'attivita' che riceve:
 *
 * 1. [read] l'intent (le quattro forme, i nomi e i pesi dei file);
 * 2. [copy] subito i file nella cartella dell'app, perche' il permesso di lettura vale solo finche' l'attivita' vive;
 * 3. il foglio ([FluidShareInSheet]) mostra l'anteprima e la destinazione; l'app salva davvero.
 *
 * Lo stato che fa tutto questo e' [rememberFluidShareInState].
 */
object FluidShareIn {
  /** Le azioni che l'engine sa leggere. */
  val Actions: Set<String> = setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE, Intent.ACTION_PROCESS_TEXT, Intent.ACTION_VIEW)

  /** F8.88 (E-57) · «Non si sa chi ha mandato l'intent»: `Process.INVALID_UID`. */
  const val UnknownCaller: Int = -1

  /**
   * R38 · M-149 · Tetto di lunghezza di serie per i testi arrivati in `EXTRA_TEXT` e `EXTRA_PROCESS_TEXT` (256 KiB di
   * caratteri): protegge l'app da testi giganti o malevoli passati da altre app.
   */
  const val MaxTextChars: Int = 256 * 1024

  /** R38 · M-149 · Tetto di lunghezza di serie per `EXTRA_SUBJECT` (4 KiB di caratteri). */
  const val MaxSubjectChars: Int = 4 * 1024

  /** R38 · M-149 · Tetto di lunghezza di serie per un URL condiviso (`ACTION_VIEW` o link in `EXTRA_TEXT`). */
  const val MaxUrlChars: Int = 8 * 1024

  /** R39 · E-157 · Quanti nomi al massimo porta [FluidIncoming.Unsupported.names] (i primi, nell'ordine dell'arrivo). */
  internal const val MaxRefusedNames: Int = 20

  /**
   * R38 · M-149 · Vero se [uri] non va mai aperto per questa app: schema diverso da `content://` (es. `file://`),
   * autorità mancante, o provider appartenente a questa stessa app non dichiarato in [FluidShareInPolicy.trustedAuthorities].
   * Comodo per chi legge [FluidIncoming.Files] e copia i file da sé invece di passare da [copy].
   */
  @JvmOverloads
  fun isUnsafeUri(context: Context, uri: Uri, policy: FluidShareInPolicy = FluidShareInPolicy()): Boolean =
    fluidUnsafeUri(context, policy)(uri)

  /**
   * Legge [intent]. Chiede al `ContentResolver` dell'altra app il tipo, il nome e il peso di ogni file: va su
   * `Dispatchers.IO`. Dalla [policy] prende solo le autorita' fidate dell'app stessa; i limiti li applica [copy].
   *
   * F8.156 (SEC-33) · Prima di interrogare il provider si verifica il permesso di **chi ha condiviso**:
   * - su Android 15 e oltre, il ComponentCaller associato all'intent decide. Un errore del controllo rifiuta l'Uri.
   * - con [callerUid] noto, basta un permesso sul suo UID. Se negato, servono una concessione esplicita e un provider
   *   dello stesso UID nell'utente corrente.
   * - con UID sconosciuto e senza ComponentCaller valgono solo le concessioni esplicite nel ClipData o nel dato
   *   di un «apri con», con FLAG_GRANT_READ_URI_PERMISSION.
   *
   * R38 (M-149) · Un Uri rifiutato (`file://`, provider dell'app stessa, o senza permesso di chi ha condiviso) resta
   * nella lista solo per mostrare cosa non è arrivato, sempre con [FluidIncomingFile.refused] e
   * [FluidIncomingFile.notGranted] a `true`: [copy] lo scarta come [FluidShareInProblem.UnsafeUri], e chi copia da sé
   * deve saltarlo sempre (e usare [isUnsafeUri] / [fluidUnsafeUri] prima di aprire qualsiasi Uri). Se nessuno passa,
   * restituisce [FluidIncoming.Unsupported] con `UnsafeUri`, e (R39, E-157) con [FluidIncoming.Unsupported.names]: i nomi
   * ripuliti presi dal solo testo degli indirizzi, senza interrogare nessun provider. Anche `EXTRA_TEXT`, `EXTRA_SUBJECT` ed `EXTRA_PROCESS_TEXT`
   * sono letti in modo protetto da extra di tipo errato o `Bundle` guasti, e limitati a [MaxTextChars] / [MaxSubjectChars].
   */
  suspend fun read(
    context: Context,
    intent: Intent?,
    policy: FluidShareInPolicy = FluidShareInPolicy(),
    callerUid: Int = fluidLaunchedFromUid(context),
  ): FluidIncoming {
    // Il caller di onNewIntent è disponibile solo durante il callback, prima di passare a Dispatchers.IO.
    val componentGrant = if (Build.VERSION.SDK_INT >= 35 && intent != null) {
      context.fluidActivity()?.let { fluidComponentCallerGrant(it, intent) }
    } else null
    return withContext(Dispatchers.IO) {
      val unsafe = fluidUnsafeUri(context, policy)
      val granted = componentGrant ?: fluidCallerGrant(intent, callerUid, ownsProvider = { uri, uid ->
        fluidCallerOwnsProvider(context.packageManager, uri, uid)
      }) { uri, uid ->
        context.checkUriPermission(uri, -1, uid, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val shape = fluidIncomingShape(intent, context.packageName, policy.trustedAuthorities, unsafe, granted)
      if (shape !is FluidIncoming.Files) return@withContext shape
      val resolver = context.contentResolver
      // Gli Uri scartati restano nella lista senza che si chiedano metadati al provider.
      FluidIncoming.Files(shape.files.map { if (it.refused || it.notGranted || unsafe(it.uri)) it else describe(resolver, it, intent?.type) }, shape.text, shape.viewed)
    }
  }

  /** Il tipo, il nome e il peso di [file] chiesti all'app che lo offre; quello che non dice resta nullo. */
  internal fun describe(resolver: ContentResolver, file: FluidIncomingFile, fallbackType: String?): FluidIncomingFile {
    val type = runCatching { resolver.getType(file.uri) }.getOrNull() ?: file.mimeType ?: fallbackType?.takeIf { '*' !in it }
    var name: String? = null
    var size: Long? = null
    runCatching {
      resolver.query(file.uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
          val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val s = c.getColumnIndex(OpenableColumns.SIZE)
          if (n >= 0 && !c.isNull(n)) name = c.getString(n)
          if (s >= 0 && !c.isNull(s)) size = c.getLong(s).takeIf { it >= 0 }
        }
      }
    }
    return FluidIncomingFile(file.uri, type, name ?: file.uri.lastPathSegment, size)
  }
}

/**
 * La forma di [intent] senza chiedere niente a nessuno: l'azione, gli extra e il `ClipData`. [ownPackage] serve a
 * rifiutare gli Uri dell'app stessa.
 */
internal fun fluidIncomingShape(
  intent: Intent?,
  ownPackage: String,
  trusted: Set<String> = emptySet(),
  unsafe: (Uri) -> Boolean = { it.scheme?.lowercase(Locale.ROOT) != "content" || fluidIsOwnUri(it, ownPackage, trusted) },
  granted: (Uri) -> Boolean = { true },
): FluidIncoming {
  if (intent == null || intent.action !in FluidShareIn.Actions) {
    return FluidIncoming.Unsupported(FluidShareInProblem.NotAShare, intent?.action.orEmpty())
  }
  val type = intent.type
  return when (intent.action) {
    Intent.ACTION_PROCESS_TEXT -> {
      val textExtra = fluidSafeTextExtra(intent, Intent.EXTRA_PROCESS_TEXT, FluidShareIn.MaxTextChars)
      if (textExtra == null) FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      else FluidIncoming.Text(
        text = textExtra.text,
        subject = null,
        selection = true,
        readOnly = runCatching { intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) }.getOrDefault(false),
      )
    }
    Intent.ACTION_VIEW -> {
      val data = runCatching { intent.data }.getOrNull() ?: return FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      when (data.scheme?.lowercase(Locale.ROOT)) {
        "http", "https" -> {
          val url = data.toString()
          if (url.length > FluidShareIn.MaxUrlChars) FluidIncoming.Unsupported(FluidShareInProblem.TooLarge)
          else FluidIncoming.Link(url, null)
        }
        "content" -> if (unsafe(data) || !granted(data)) FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, "", fluidRefusedNames(listOf(data)))
        else FluidIncoming.Files(listOf(FluidIncomingFile(data, type, null, null)), viewed = true)
        else -> FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, data.scheme.orEmpty(), fluidRefusedNames(listOf(data)))
      }
    }
    else -> {
      val uris = fluidStreamUris(intent)
      val textExtra = fluidSafeTextExtra(intent, Intent.EXTRA_TEXT, FluidShareIn.MaxTextChars)
      val subjectExtra = fluidSafeTextExtra(intent, Intent.EXTRA_SUBJECT, FluidShareIn.MaxSubjectChars)
      when {
        uris.isNotEmpty() -> {
          val refused = uris.filter(unsafe)
          // F8.88 (E-57) · Gli Uri che chi ha condiviso non poteva farci leggere.
          val denied = uris.filter { it !in refused && !granted(it) }
          // R2, R38 (M-149) · Tutti insicuri: niente da tenere. Alcuni: restano nella lista con `notGranted = true` e
          // `refused = true` cosi' sia `FluidShareIn.copy` sia chi copia da se' li scartano sempre, mentre la persona
          // legge quali non sono arrivati invece di vederli sparire.
          // R39 (E-157) · Con i nomi ripuliti dal solo testo degli indirizzi: mai una query a chi li ha mandati.
          if (refused.size + denied.size == uris.size) FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, uris.first().scheme.orEmpty(), fluidRefusedNames(uris))
          else FluidIncoming.Files(uris.map { uri ->
            when (uri) {
              in refused -> FluidIncomingFile(uri, null, uri.lastPathSegment, null, notGranted = true, refused = true)
              in denied -> FluidIncomingFile(uri, null, uri.lastPathSegment, null, notGranted = true, refused = true)
              else -> FluidIncomingFile(uri, type?.takeIf { t -> '*' !in t }, null, null, notGranted = false, refused = false)
            }
          }, textExtra?.text)
        }
        textExtra != null -> {
          val link = if (!textExtra.truncated) fluidLinkOf(textExtra.text)?.takeIf { it.length <= FluidShareIn.MaxUrlChars } else null
          link?.let { FluidIncoming.Link(it, subjectExtra?.text) } ?: FluidIncoming.Text(textExtra.text, subjectExtra?.text)
        }
        else -> FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      }
    }
  }
}

/**
 * R39 · E-157 · I nomi mostrabili degli indirizzi rifiutati in blocco ([FluidIncoming.Unsupported.names]): quelli che hanno
 * un nome, nell'ordine, i primi [FluidShareIn.MaxRefusedNames]. Vedi [fluidRefusedName].
 */
internal fun fluidRefusedNames(uris: List<Uri>): List<String> =
  uris.asSequence().mapNotNull(::fluidRefusedName).take(FluidShareIn.MaxRefusedNames).toList()

/**
 * R39 · E-157 · Il nome mostrabile di un indirizzo rifiutato, **solo** dal suo `lastPathSegment` (il testo dell'indirizzo, già
 * decodificato: `%2F` diventa `/`): mai una `query` al `ContentResolver`, mai un provider interrogato, mai un file aperto.
 * Ripulito come `fluidDisplayName` (controlli, cambi di direzione e a capo diventano `_`), senza percorsi (dopo l'ultimo `/` o
 * `\`), senza punti e spazi ai bordi, nei 255 byte di Android con l'estensione intera. Nullo se non c'è un nome (un
 * indirizzo senza percorso, `..`, solo spazi).
 */
internal fun fluidRefusedName(uri: Uri): String? {
  val segment = runCatching { uri.lastPathSegment }.getOrNull() ?: return null
  val last = segment.substringAfterLast('/').substringAfterLast('\\')
  val clean = fluidCleanControls(last).trim().trim('.', ' ')
  if (clean.isEmpty()) return null
  return fluidFitName(clean, FluidShareInNameMaxBytes)
}

/** R38 · M-149 · Un testo letto in modo protetto da un extra, con l'indicazione se è stato tagliato al tetto. */
internal class FluidSafeText(val text: String, val truncated: Boolean)

/**
 * R38 · M-149 · Legge un extra testuale senza mai lanciare su tipi sbagliati, `ClassCastException`,
 * `BadParcelableException` o `Bundle` corrotti, e limita la lunghezza a [maxChars] prima di materializzare stringhe
 * giganti, senza spezzare coppie surrogate UTF-16. Null se assente, guasto o solo spazi.
 */
internal fun fluidSafeTextExtra(intent: Intent, key: String, maxChars: Int): FluidSafeText? {
  val raw: CharSequence = runCatching {
    intent.getCharSequenceExtra(key) ?: intent.getStringExtra(key)
  }.getOrNull() ?: return null
  return runCatching {
    val length = raw.length
    val truncated = length > maxChars
    val end = if (truncated) fluidSafeCharBoundary(raw, maxChars) else length
    val text = raw.subSequence(0, end).toString()
    if (text.isBlank()) null else FluidSafeText(text, truncated)
  }.getOrNull()
}

/** R38 · M-149 · L'indice di taglio `<= maxChars` che non lascia un high surrogate spaiato in fondo. */
internal fun fluidSafeCharBoundary(text: CharSequence, maxChars: Int): Int {
  if (maxChars <= 0) return 0
  if (text.length <= maxChars) return text.length
  var end = maxChars
  if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
  return end
}

/** Gli Uri di `EXTRA_STREAM` (uno o una lista) e del `ClipData`, senza doppioni, nell'ordine. */
internal fun fluidStreamUris(intent: Intent): List<Uri> {
  val out = LinkedHashSet<Uri>()
  // R2 · Un intent di un'altra app puo' mettere in EXTRA_STREAM un oggetto che non e' un Uri: prima di Android 13 le
  // letture non controllano il tipo, e nemmeno quelle nuove controllano gli elementi di una lista non ancora letta da un
  // Parcel. Si leggono come oggetti qualsiasi e si tengono solo gli Uri: un tipo sbagliato non fa cadere la ricezione.
  if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
    // `List<*>`: gli elementi si guardano come oggetti qualsiasi, senza il cast che lancerebbe.
    val list: List<*>? = runCatching {
      if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, android.os.Parcelable::class.java)
      else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra<android.os.Parcelable>(Intent.EXTRA_STREAM)
    }.getOrNull()
    list?.forEach { item -> (item as? Uri)?.let(out::add) }
  } else {
    val one: Any? = runCatching {
      if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, android.os.Parcelable::class.java)
      else @Suppress("DEPRECATION") intent.getParcelableExtra<android.os.Parcelable>(Intent.EXTRA_STREAM)
    }.getOrNull()
    (one as? Uri)?.let(out::add)
  }
  runCatching { intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(out::add) } }
  return out.toList()
}

/** Il link di un testo che e' solo un link (anche con il titolo davanti, come lo manda Chrome: «Titolo https://…»). */
internal fun fluidLinkOf(text: String): String? {
  val trimmed = text.trim()
  val last = trimmed.substringAfterLast(' ').substringAfterLast('\n')
  val lower = last.lowercase(Locale.ROOT)
  if (!(lower.startsWith("https://") || lower.startsWith("http://")) || last.length < 10) return null
  // Un link in fondo a un testo lungo e' un testo con un link, non un link.
  val rest = trimmed.removeSuffix(last).trim()
  return if (rest.length <= 120 && '\n' !in rest) last else null
}

/**
 * R38 (M-149) · L'autorità di [uri] senza l'utente davanti (`10@media` → `media`), preservando le maiuscole/minuscole
 * originali perché `PackageManager.resolveContentProvider` su Android è case-sensitive. Null se assente o vuota.
 */
internal fun fluidRawAuthority(uri: Uri): String? =
  uri.encodedAuthority?.let { Uri.decode(it) }?.substringAfterLast('@')?.trim()?.takeIf { it.isNotEmpty() }

/**
 * F8.88 (E-57) · L'autorità di [uri] come la legge Android: senza l'utente davanti (`10@media` è `media` dell'utente
 * 10, `ContentProvider.getAuthorityWithoutUserId`), in minuscolo. Null se non c'è.
 */
internal fun fluidAuthority(uri: Uri): String? =
  fluidRawAuthority(uri)?.lowercase(Locale.ROOT)

/**
 * Vero se [uri] e' servito da questa app e non da un'autorita' dichiarata fidata ([trusted]): un'altra app non deve
 * poterle far copiare i suoi stessi file privati. Solo dal nome: il ripiego di [fluidUnsafeUri] quando il
 * `PackageManager` non dice di chi è il provider. F8.88 (E-57): l'autorità senza l'utente davanti.
 */
internal fun fluidIsOwnUri(uri: Uri, ownPackage: String, trusted: Set<String> = emptySet()): Boolean {
  val authority = fluidAuthority(uri) ?: return false
  if (trusted.any { it.lowercase(Locale.ROOT) == authority }) return false
  val own = ownPackage.lowercase(Locale.ROOT)
  return authority == own || authority.startsWith("$own.")
}

/**
 * Gli Uri che non si leggono mai, per questa app: non `content://`, o serviti da lei e non dichiarati fidati.
 *
 * F8.88 (E-57), R38 (M-149) · «Serviti da lei» lo dice il **proprietario vero** del provider, chiesto al
 * `PackageManager` con l'autorità senza `userId@` preservando il casing originale ([fluidRawAuthority], poiché
 * `resolveContentProvider` su Android è case-sensitive) con ripiego sul minuscolo: un provider di un'altra app con un
 * nome che comincia come il nostro pacchetto è suo, uno nostro con un nome qualsiasi è nostro. Il prefisso del
 * pacchetto resta solo quando il `PackageManager` non risponde (un provider che non vede), e allora rifiuta di più, mai
 * di meno. Pubblico per le app che copiano i file di [FluidIncoming.Files] da sé senza [FluidShareIn.copy].
 */
@JvmOverloads
fun fluidUnsafeUri(context: Context, policy: FluidShareInPolicy = FluidShareInPolicy()): (Uri) -> Boolean {
  val own = context.packageName
  val trusted = policy.trustedAuthorities.map { it.lowercase(Locale.ROOT) }.toSet()
  val pm = context.packageManager
  return { uri ->
    val rawAuthority = fluidRawAuthority(uri)
    val authority = rawAuthority?.lowercase(Locale.ROOT)
    when {
      uri.scheme?.lowercase(Locale.ROOT) != "content" -> true
      rawAuthority == null || authority == null -> true
      authority in trusted -> false
      else -> {
        val owner = runCatching {
          @Suppress("DEPRECATION")
          pm.resolveContentProvider(rawAuthority, 0)?.packageName
            ?: if (rawAuthority != authority) pm.resolveContentProvider(authority, 0)?.packageName else null
        }.getOrNull()
        if (owner != null) owner == own else fluidIsOwnUri(uri, own, policy.trustedAuthorities)
      }
    }
  }
}

/**
 * F8.88 (E-57) · L'UID dell'app che ha lanciato l'attività che riceve: `Activity.getLaunchedFromUid()` da Android 14
 * (API 34), quando [context] è (o avvolge) quell'attività. [FluidShareIn.UnknownCaller] prima di Android 14, fuori da
 * un'attività, o quando Android non lo dice (l'altra app non ha condiviso la sua identità con
 * `ActivityOptions.setShareIdentityEnabled`).
 */
fun fluidLaunchedFromUid(context: Context): Int {
  if (Build.VERSION.SDK_INT < 34) return FluidShareIn.UnknownCaller
  val activity = context.fluidActivity() ?: return FluidShareIn.UnknownCaller
  return runCatching { activity.launchedFromUid }.getOrDefault(FluidShareIn.UnknownCaller).takeIf { it >= 0 } ?: FluidShareIn.UnknownCaller
}

private fun Context.fluidActivity(): Activity? {
  var current = this
  while (current is ContextWrapper) {
    if (current is Activity) return current
    current = current.baseContext ?: return null
  }
  return null
}

@RequiresApi(35)
private fun fluidComponentCallerGrant(activity: Activity, intent: Intent): ((Uri) -> Boolean)? {
  val current = try {
    activity.currentCaller
  } catch (_: IllegalStateException) {
    null // Fuori da onNewIntent/onActivityResult.
  }
  // All'avvio getCaller() è getInitialCaller(). setIntent(intent, caller) conserva la nuova coppia.
  val stored = activity.caller
  val caller = if (intent === activity.intent) stored ?: current else current
  if (caller != null) {
    return { uri ->
      runCatching {
        caller.checkContentUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED
      }.getOrDefault(false)
    }
  }
  // setIntent(intent) azzera getCaller(). Il caller iniziale esiste ancora, ma non autorizza un intent senza coppia.
  val initial: ComponentCaller? = activity.initialCaller
  return if (stored != null || initial != null) ({ false }) else null
}

private fun fluidCallerOwnsProvider(pm: PackageManager, uri: Uri, callerUid: Int): Boolean {
  val authority = uri.authority ?: return false
  val separator = authority.lastIndexOf('@')
  // Android riserva 100.000 UID per utente. Si risolve il provider locale solo per l'utente di questo processo.
  if (separator >= 0 && authority.substring(0, separator).toIntOrNull() != Process.myUid() / 100_000) return false
  return runCatching {
    @Suppress("DEPRECATION")
    pm.resolveContentProvider(authority.substring(separator + 1), 0)?.applicationInfo?.uid == callerUid
  }.getOrDefault(false)
}

/** Il controllo sul mittente quando Android non offre un ComponentCaller. */
@JvmOverloads
internal fun fluidCallerGrant(
  intent: Intent?,
  callerUid: Int,
  ownsProvider: (Uri, Int) -> Boolean = { _, _ -> false },
  check: (Uri, Int) -> Int,
): (Uri) -> Boolean {
  if (intent == null) return { false }
  val explicit = fluidExplicitGrants(intent)
  if (callerUid < 0) return { it in explicit }
  return { uri ->
    when (runCatching { check(uri, callerUid) }.getOrNull()) {
      PackageManager.PERMISSION_GRANTED -> true
      PackageManager.PERMISSION_DENIED -> uri in explicit && ownsProvider(uri, callerUid)
      else -> false
    }
  }
}

/**
 * Gli Uri nel ClipData e il dato di un «apri con» quando l'intent porta il flag di lettura. Android può consegnare
 * flag e ClipData anche se il destinatario aveva già accesso al provider. L'EXTRA_STREAM da solo non conta.
 */
internal fun fluidExplicitGrants(intent: Intent): Set<Uri> {
  if (intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return emptySet()
  val out = LinkedHashSet<Uri>()
  runCatching { intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(out::add) } }
  if (intent.action == Intent.ACTION_VIEW) intent.data?.let(out::add)
  return out
}
