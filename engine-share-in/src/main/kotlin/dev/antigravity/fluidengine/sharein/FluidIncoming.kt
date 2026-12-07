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
 * F8.88 (E-57) · [notGranted] vero se chi ha condiviso non ha dato il permesso di leggerlo (o non si è potuto
 * verificare): l'Uri resta nella lista per dire che non è arrivato, ma non si interroga e non si apre mai.
 */
@Immutable
class FluidIncomingFile internal constructor(
  val uri: Uri,
  val mimeType: String?,
  val name: String?,
  val sizeBytes: Long?,
  val notGranted: Boolean,
) {
  constructor(uri: Uri, mimeType: String?, name: String?, sizeBytes: Long?) : this(uri, mimeType, name, sizeBytes, notGranted = false)

  override fun toString(): String = "FluidIncomingFile($name, $mimeType, $sizeBytes B${if (notGranted) ", senza permesso" else ""})"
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
   * sono la strada per far leggere all'app file che non deve dare.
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

  /** Dei file, con il testo che li accompagna se c'e'. [viewed] vero per «apri con» (`VIEW`). */
  class Files(val files: List<FluidIncomingFile>, val text: String? = null, val viewed: Boolean = false) : FluidIncoming()

  /** Niente da tenere, e perche'. */
  class Unsupported(val problem: FluidShareInProblem, val detail: String = "") : FluidIncoming()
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
   * Un Uri che non passa resta nella lista con [FluidIncomingFile.notGranted] e la copia lo scarta come
   * [FluidShareInProblem.UnsafeUri]; se nessuno passa, [FluidIncoming.Unsupported] con `UnsafeUri`.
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
      FluidIncoming.Files(shape.files.map { if (it.notGranted || unsafe(it.uri)) it else describe(resolver, it, intent?.type) }, shape.text, shape.viewed)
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
      val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
      if (text.isNullOrBlank()) FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      else FluidIncoming.Text(text, subject = null, selection = true,
        readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false))
    }
    Intent.ACTION_VIEW -> {
      val data = intent.data ?: return FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      when (data.scheme?.lowercase(Locale.ROOT)) {
        "http", "https" -> FluidIncoming.Link(data.toString(), null)
        "content" -> if (unsafe(data) || !granted(data)) FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri)
        else FluidIncoming.Files(listOf(FluidIncomingFile(data, type, null, null)), viewed = true)
        else -> FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, data.scheme.orEmpty())
      }
    }
    else -> {
      val uris = fluidStreamUris(intent)
      val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
      val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
      when {
        uris.isNotEmpty() -> {
          val refused = uris.filter(unsafe)
          // F8.88 (E-57) · Gli Uri che chi ha condiviso non poteva farci leggere.
          val denied = uris.filter { it !in refused && !granted(it) }
          // R2 · Tutti insicuri: niente da tenere. Alcuni: restano nella lista, e la copia li rifiuta col motivo
          // (`UnsafeUri`), cosi' la persona legge quali non sono arrivati invece di vederli sparire.
          if (refused.size + denied.size == uris.size) FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, uris.first().scheme.orEmpty())
          else FluidIncoming.Files(uris.map { uri ->
            when (uri) {
              in refused -> FluidIncomingFile(uri, null, uri.lastPathSegment, null)
              in denied -> FluidIncomingFile(uri, null, uri.lastPathSegment, null, notGranted = true)
              else -> FluidIncomingFile(uri, type?.takeIf { t -> '*' !in t }, null, null)
            }
          }, text)
        }
        text != null -> fluidLinkOf(text)?.let { FluidIncoming.Link(it, subject) } ?: FluidIncoming.Text(text, subject)
        else -> FluidIncoming.Unsupported(FluidShareInProblem.Empty)
      }
    }
  }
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
 * F8.88 (E-57) · L'autorità di [uri] come la legge Android: senza l'utente davanti (`10@media` è `media` dell'utente
 * 10, `ContentProvider.getAuthorityWithoutUserId`), in minuscolo. Null se non c'è.
 */
internal fun fluidAuthority(uri: Uri): String? =
  uri.encodedAuthority?.let { Uri.decode(it) }?.substringAfterLast('@')?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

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
 * F8.88 (E-57) · «Serviti da lei» lo dice il **proprietario vero** del provider, chiesto al `PackageManager` con
 * l'autorità normalizzata come la legge Android (senza `userId@`, [fluidAuthority]): un provider di un'altra app con un
 * nome che comincia come il nostro pacchetto è suo, uno nostro con un nome qualsiasi è nostro. Il prefisso del pacchetto
 * resta solo quando il `PackageManager` non risponde (un provider che non vede), e allora rifiuta di più, mai di meno.
 */
internal fun fluidUnsafeUri(context: Context, policy: FluidShareInPolicy): (Uri) -> Boolean {
  val own = context.packageName
  val trusted = policy.trustedAuthorities.map { it.lowercase(Locale.ROOT) }.toSet()
  val pm = context.packageManager
  return { uri ->
    val authority = fluidAuthority(uri)
    when {
      uri.scheme?.lowercase(Locale.ROOT) != "content" -> true
      authority == null -> true
      authority in trusted -> false
      else -> {
        val owner = runCatching {
          @Suppress("DEPRECATION")
          pm.resolveContentProvider(authority, 0)?.packageName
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
