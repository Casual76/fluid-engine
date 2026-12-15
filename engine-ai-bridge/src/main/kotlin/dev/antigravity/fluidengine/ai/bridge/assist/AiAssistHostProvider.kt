package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.os.RemoteException
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.isToolHost
import dev.antigravity.fluidengine.ai.memory.AiMemoryProposalResult
import dev.antigravity.fluidengine.ai.memory.AiMemoryProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * L'ospite dell'assistenza, per PampAI: un `ContentProvider` «solo `call`» con autorita' `<applicationId>.ai.assist`,
 * `exported="true"` **senza `android:permission`** e il meta-data `dev.antigravity.fluidengine.ai.ASSIST_HOST` con
 * valore `4` (F9.13; `3` per un ospite senza i file; F8.63: `5` con le chat di testo). La sottoclasse da' l'[AiAssistHost] del processo (con l'esecutore, il
 * registro del consenso, la tabella e, per i file, [AiAssistFileHost]) e, se vuole, la memoria per i ricordi delle altre
 * app (`memory`, R3-S1b); il resto sta qui. F9.13: anche `assist_chat`, dopo lo stesso cancello. F8.64: anche `dictate`
 * (col canale di ritorno, come `assist_ask`), `dictate_status` e `dictate_cancel`; il meta-data resta `5` (la dettatura e'
 * una capacita' negoziata dentro il 5).
 *
 * **Il cancello**, a ogni chiamata e prima di leggere la richiesta, su ogni metodo (anche uno sconosciuto):
 * 1. la firma di chi chiama (`Binder.getCallingUid()`) e' quella dell'ospite ([compareSignatures]), altrimenti
 *    `SecurityException`, che l'app legge come `not_authorized`. F10.13: in un ospite **di sviluppo** vale anche un
 *    pacchetto dell'elenco [AiAssistPolicy.devSigners] con l'impronta giusta ([certificatesOf]);
 * 2. il pacchetto viene dal sistema ([packagesForUid]) e dev'essere uno solo: un'app non puo' dire di essere un'altra,
 *    e un uid condiviso non e' ammesso;
 * 3. poi la tabella, il blocco e il consenso, nell'[AiAssistHost].
 *
 * **Il canale di ritorno.** `assist_ask` porta nel `Bundle` un `IBinder` dell'app (`callback`): l'ospite ci manda gli
 * invii come transazioni a senso unico e, se muore (`linkToDeath`), ferma la domanda. In risposta da' un suo `Binder`
 * (`token`), che l'app osserva per sapere se PampAI muore a meta'. L'app tiene aperto il provider per tutta la domanda,
 * e il sistema tiene il processo di PampAI alla priorita' dell'app.
 *
 * **I ricordi delle altre app** (F9.3, R3-S1b): i metodi di `AiMemoryProtocol` passano dalla stessa porta, dopo lo stesso
 * cancello, se la sottoclasse da' la memoria ([memory]).
 *
 * **R38 · P-31a · la tabella dei metodi.** Dopo i metodi di sempre, [dispatchExtension]: `result_release` (il provider dei
 * risultati) e i metodi dei pezzi dell'ospite ([AiAssistHostPart.methods]: `image_edit`, `transcribe_*`, …), **dopo lo
 * stesso cancello**, col canale di ritorno e il gettone come `dictate`. Un metodo che nessuno sa resta «metodo sconosciuto».
 * Il meta-data resta `5`: le capacita' nuove si negoziano dentro il 5.
 */
abstract class AiAssistHostProvider : ContentProvider() {

  /** L'ospite del processo: lo stesso oggetto per ogni chiamata (le domande in corso vivono li'). */
  abstract fun host(): AiAssistHost

  /**
   * F8.148: l'archivio durevole delle conversazioni importate. Di serie la migrazione non e' disponibile.
   * L'implementazione va condivisa fra le chiamate come [host].
   */
  protected open fun chatImporter(): AiAssistChatImporter? = null

  final override fun onCreate(): Boolean = true

  final override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
    // Il cancello sta fuori dal try: la SecurityException arriva all'app com'e'.
    val uid = Binder.getCallingUid()
    val packageName = trustedCaller(uid)
    val raw = extras?.getString(AiAssistProtocol.KEY_JSON)
    // L'import controlla i limiti prima di analizzare il JSON.
    val request = if (method == AiAssistProtocol.METHOD_IMPORT || method == AiAssistProtocol.METHOD_NEGOTIATE) {
      null
    } else AiAssistProtocol.parse(raw)
    val out = Bundle()
    val response: JsonObject = try {
      val host = host()
      when (method) {
        AiAssistProtocol.METHOD_NEGOTIATE, AiAssistProtocol.METHOD_IMPORT ->
          dispatchImportOrNegotiate(method, host, packageName, raw, chatImporter())
        AiAssistProtocol.METHOD_SCOPE -> host.scope(caller(host, packageName, withTools = false), request)
        AiAssistProtocol.METHOD_ASK -> ask(host, caller(host, packageName, withTools = true), request, extras?.getBinder(AiAssistProtocol.KEY_CALLBACK), out)
        AiAssistProtocol.METHOD_POLL -> host.poll(caller(host, packageName, withTools = false), request)
        AiAssistProtocol.METHOD_CANCEL -> host.cancel(caller(host, packageName, withTools = false), request)
        AiAssistProtocol.METHOD_CHAT -> host.chat(caller(host, packageName, withTools = false), request)
        // F8.64 (K-01): la dettatura, dopo lo stesso cancello.
        AiAssistProtocol.METHOD_DICTATE -> dictate(host, caller(host, packageName, withTools = false), request, extras?.getBinder(AiAssistProtocol.KEY_CALLBACK), out)
        AiAssistProtocol.METHOD_DICTATE_STATUS -> host.dictationStatus(caller(host, packageName, withTools = false), request)
        AiAssistProtocol.METHOD_DICTATE_CANCEL -> host.cancelDictation(caller(host, packageName, withTools = false), request)
        in AiMemoryProtocol.Methods -> memoryCall(host, method, extras?.getString(AiAssistProtocol.KEY_JSON), packageName)
        // R38 · P-31a: result_release e i metodi dei pezzi, dopo lo stesso cancello.
        else -> extension(host, method, caller(host, packageName, withTools = false), request, extras?.getBinder(AiAssistProtocol.KEY_CALLBACK), out)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      // Mai il messaggio: potrebbe portare un dettaglio dell'esecutore.
      AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    }
    out.putString(AiAssistProtocol.KEY_JSON, response.toString())
    return out
  }

  /**
   * Il cancello: il pacchetto di chi chiama dal sistema, uno solo, e la sua firma. La firma dev'essere quella
   * dell'ospite; F10.13: **solo in un ospite di sviluppo** vale anche un pacchetto del suo elenco
   * ([AiAssistPolicy.devSigners]) con l'impronta del certificato giusta. Altrimenti `SecurityException`.
   */
  internal fun trustedCaller(uid: Int): String = AiAssistCallerGate.check(
    sameSignature = compareSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH,
    packages = packagesForUid(uid),
    policy = host().policy,
    certificates = ::certificatesOf,
  )

  /** F10.13: le impronte SHA-256 dei certificati di [packageName], dal sistema (a parte per le prove). */
  protected open fun certificatesOf(packageName: String): Set<String> =
    context?.packageManager?.let { AiAssistSigners.certificates(it, packageName) } ?: emptySet()

  private fun ask(host: AiAssistHost, caller: AiAssistCaller, request: JsonObject?, callback: IBinder?, out: Bundle): JsonObject {
    val listener = callback?.let { BinderListener(it) }
    return attach(host, host.ask(caller, request, listener), listener, out)
  }

  /** F8.64: una dettatura, con lo stesso canale di ritorno e lo stesso gettone di `assist_ask`. */
  private fun dictate(host: AiAssistHost, caller: AiAssistCaller, request: JsonObject?, callback: IBinder?, out: Bundle): JsonObject {
    val listener = callback?.let { BinderListener(it) }
    return attach(host, host.dictate(caller, request, listener), listener, out)
  }

  /** R38 · P-31a: un metodo della tabella, col canale di ritorno e il gettone se il pezzo apre un lavoro. */
  private fun extension(host: AiAssistHost, method: String, caller: AiAssistCaller, request: JsonObject?, callback: IBinder?, out: Bundle): JsonObject {
    val listener = callback?.let { BinderListener(it) }
    val outcome = dispatchExtension(method, host, caller, request, listener)
    // La correzione non ha una Session o una cronologia. Il riferimento forte resta al client
    // fino al callback o alla chiusura della connessione, che scollega il destinatario di morte.
    if (method == "correct_transcript" && outcome.response.string("type") == "started") {
      out.putBinder(AiAssistProtocol.KEY_TOKEN, Binder())
    }
    return attach(host, outcome, listener, out)
  }

  /** Il gettone dell'ospite per l'app e la morte dell'app osservata (una domanda o una dettatura accettata). */
  private fun attach(host: AiAssistHost, outcome: AiAssistHost.AskOutcome, listener: BinderListener?, out: Bundle): JsonObject {
    val session = outcome.session ?: return outcome.response
    val token = Binder()
    session.token = token
    out.putBinder(AiAssistProtocol.KEY_TOKEN, token)
    if (listener != null) {
      // R38 · P-31a: col pacchetto, cosi' la notizia arriva anche ai pezzi (una richiesta che non e' dell'ospite).
      val pkg = session.caller.packageName
      val alive = listener.watch { host.callerGone(session.id, pkg) }
      if (!alive) host.callerGone(session.id, pkg)
    }
    return outcome.response
  }

  /**
   * **I ricordi delle altre app** (F9.3, `AiMemoryProtocol`: `memory_propose`, `memory_answer`, `memory_undo`,
   * `memory_forget_mine`). Arrivano qui **dopo il cancello** (la firma, il pacchetto dal sistema) e **dopo il «no» di
   * F9.1**: a un'app che l'utente ha rifiutato o bloccato in «App che usano PampAI» l'ospite risponde `not_allowed` senza
   * chiamare qui (D5 di Alessio, R3-S1b). Il resto lo decide la memoria: la tabella delle app che propongono e i loro
   * argomenti, il blocco della memoria, i tetti. In PampAI:
   *
   * ```kotlin
   * override suspend fun memory(method: String, json: String, caller: AiAssistCaller): String =
   *   graph().memoryInbox.handle(method, json, AiMemoryCaller(caller.packageName, caller.label))   // engine-ai-memory
   * ```
   *
   * Torna il JSON dell'esito (`AiMemoryProposalResult`), o null (di serie): PampAI non ha la memoria, e i metodi
   * rispondono «metodo sconosciuto» come prima. [caller] e' verificato dal sistema e il suo nome viene dalla tabella di F9.1
   * (o dal sistema). Si chiama sul filo di Binder, al piu' per [MemoryTimeoutMillis].
   */
  protected open suspend fun memory(method: String, json: String, caller: AiAssistCaller): String? = null

  private fun memoryCall(host: AiAssistHost, method: String, json: String?, packageName: String): JsonObject {
    if (host.consents.appConsent(packageName) == AiAssistConsentState.Denied) return memoryResult(AiMemoryProposalResult.OutcomeNotAllowed)
    val caller = caller(host, packageName, withTools = false)
    var handled = true
    val answer = runBlocking {
      withTimeoutOrNull(MemoryTimeoutMillis) { memory(method, json ?: "{}", caller).also { if (it == null) handled = false } }
    }
    if (!handled) return BridgeProtocol.errorResponse("metodo sconosciuto: $method")
    val out = answer?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    return out ?: memoryResult(AiMemoryProposalResult.OutcomeInvalid)
  }

  private fun memoryResult(outcome: String): JsonObject = Json.parseToJsonElement(AiMemoryProposalResult(outcome).toJson()) as JsonObject

  private fun caller(host: AiAssistHost, packageName: String, withTools: Boolean): AiAssistCaller = AiAssistCaller(
    packageName = packageName,
    label = host.policy.entryFor(packageName)?.name ?: labelOf(packageName),
    toolsAuthority = if (withTools) runCatching { toolsAuthorityOf(packageName) }.getOrNull() else null,
  )

  /**
   * Il confronto delle firme come lo fa il `PackageManager`: [PackageManager.SIGNATURE_MATCH] se sono le stesse. A
   * parte perche' il `PackageManager` di Robolectric risponde sempre «uguali».
   */
  protected open fun compareSignatures(callingUid: Int, ownUid: Int): Int =
    context?.packageManager?.checkSignatures(callingUid, ownUid) ?: PackageManager.SIGNATURE_UNKNOWN_PACKAGE

  /** I pacchetti dell'uid che chiama, dal sistema. */
  protected open fun packagesForUid(uid: Int): Array<String>? = context?.packageManager?.getPackagesForUid(uid)

  /** Il nome di un'app che non e' in tabella (solo per i registri: un'app fuori tabella non passa). */
  protected open fun labelOf(packageName: String): String = runCatching {
    val pm = context!!.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
  }.getOrDefault(packageName)

  /** L'ospite dei tool dell'app che chiama (il provider col meta-data `TOOL_HOST` nel suo pacchetto), se c'e'. */
  @Suppress("DEPRECATION")
  protected open fun toolsAuthorityOf(packageName: String): String? {
    val pm = context?.packageManager ?: return null
    val info = pm.getPackageInfo(packageName, PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA)
    return info.providers?.firstOrNull { it.metaData.isToolHost() }?.authority?.substringBefore(';')
  }

  companion object {
    /** Smistamento dopo la verifica Android dell'UID. Condiviso con il trasporto JVM delle prove. */
    internal fun dispatchImportOrNegotiate(
      method: String,
      host: AiAssistHost,
      verifiedPackage: String,
      raw: String?,
      importer: AiAssistChatImporter?,
    ): JsonObject = when (method) {
      AiAssistProtocol.METHOD_IMPORT -> host.importChats(verifiedPackage, raw, importer)
      AiAssistProtocol.METHOD_NEGOTIATE -> host.negotiate(AiAssistProtocol.parse(raw), supportsImport = importer != null, verifiedPackage)
      else -> error("Metodo di importazione sconosciuto")
    }

    /**
     * R38 · P-31a · I metodi della tabella, dopo il cancello: `result_release` ([AiAssistHost.releaseResults]) e quelli dei
     * pezzi ([AiAssistHost.partMethod]); un metodo che nessuno sa risponde «metodo sconosciuto», come prima. Condiviso con
     * il trasporto JVM delle prove.
     */
    internal fun dispatchExtension(
      method: String,
      host: AiAssistHost,
      caller: AiAssistCaller,
      request: JsonObject?,
      listener: AiAssistListener?,
    ): AiAssistHost.AskOutcome = when (method) {
      AiAssistProtocol.METHOD_RESULT_RELEASE -> AiAssistHost.AskOutcome(host.releaseResults(caller, request), null)
      else -> host.partMethod(method)?.call(caller, request, listener)
        ?: AiAssistHost.AskOutcome(BridgeProtocol.errorResponse("metodo sconosciuto: $method"), null)
    }

    /** Quanto aspetta al piu' la memoria per un metodo dei ricordi: 10 s, a occhio (27/11/2026; una scrittura cifrata). */
    const val MemoryTimeoutMillis: Long = 10_000L
  }

  // Un provider «solo call»: le query non esistono.
  final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  final override fun getType(uri: Uri): String? = null
  final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/**
 * F9.13 · Chi apre gli indirizzi dei file, in PampAI: il proprietario del provider dal sistema
 * (`resolveContentProvider`), e l'indirizzo in sola lettura col descrittore, cosi' alla fine si controlla l'errore del
 * tubo (`checkError`: l'app ha chiuso con un errore, o e' morta a meta').
 */
class AiAssistContentFileReader(context: android.content.Context) : AiAssistFileReader {
  private val app = context.applicationContext

  @Suppress("DEPRECATION")
  override fun providerOwner(authority: String): String? =
    runCatching { app.packageManager.resolveContentProvider(authority, 0)?.packageName }.getOrNull()

  override fun open(uri: String): AiAssistIncoming {
    val pfd = app.contentResolver.openFileDescriptor(Uri.parse(uri), "r") ?: throw java.io.FileNotFoundException()
    val stream = java.io.FileInputStream(pfd.fileDescriptor)
    return object : AiAssistIncoming {
      override val stream: java.io.InputStream = stream
      override fun checkError() = pfd.checkError()
      override fun close() {
        runCatching { stream.close() }
        runCatching { pfd.close() }
      }
    }
  }
}

/**
 * Il cancello di [AiAssistHostProvider], senza Android (cosi' si prova sul PC): con la stessa firma il pacchetto del
 * chiamante, uno solo; con un'altra firma solo un pacchetto dell'elenco di sviluppo ([AiAssistPolicy.acceptsDevSigner],
 * F10.13), e solo in un ospite di sviluppo. Altrimenti `SecurityException`, che l'app legge come `not_authorized`.
 */
internal object AiAssistCallerGate {
  fun check(sameSignature: Boolean, packages: Array<String>?, policy: AiAssistPolicy, certificates: (String) -> Set<String>): String {
    if (sameSignature) return packages?.singleOrNull() ?: throw SecurityException("pacchetto del chiamante non univoco")
    val single = packages?.singleOrNull()
    if (single != null && policy.acceptsDevSigner(single, certificates(single))) return single
    throw SecurityException("chiamante con un'altra firma: PampAI risponde solo alle app firmate come lei")
  }
}

/** Il canale di ritorno visto dall'ospite: una transazione a senso unico per invio, e la morte dell'app. */
internal class BinderListener(private val binder: IBinder) : AiAssistListener {
  private var recipient: IBinder.DeathRecipient? = null

  override fun deliver(batch: String): Boolean {
    val data = Parcel.obtain()
    return try {
      data.writeInt(AiAssistProtocol.CALLBACK_MAGIC)
      data.writeString(batch)
      binder.transact(AiAssistProtocol.CODE_EVENTS, data, null, IBinder.FLAG_ONEWAY)
    } catch (e: RemoteException) {
      false
    } finally {
      data.recycle()
    }
  }

  /** Osserva la morte dell'app; falso se e' gia' morta. Nello stesso processo non c'e' niente da osservare. */
  fun watch(onDeath: () -> Unit): Boolean {
    val r = IBinder.DeathRecipient { onDeath() }
    return try {
      binder.linkToDeath(r, 0)
      recipient = r
      true
    } catch (e: RemoteException) {
      false
    }
  }

  override fun closed() {
    recipient?.let { runCatching { binder.unlinkToDeath(it, 0) } }
    recipient = null
  }
}
