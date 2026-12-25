package dev.antigravity.fluidengine.account.host

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountJson
import dev.antigravity.fluidengine.account.AccountPeopleMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.BackupInfo
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.PlacesAccess
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.host.custody.AppKeyPurpose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Dove lo Store trova i backup di un'app sul server (pacchetto 5, `BackupScheduler`). `null` se non lo sa (offline). */
fun interface BackupDirectory {
  suspend fun available(packageName: String): List<BackupInfo>?
}

/**
 * Il protocollo del provider dello Store, metodo per metodo (`b\api.md` § 5.3), senza Android: chi chiama è già
 * stato riconosciuto dal sistema ([caller] viene dall'UID del Binder, mai dall'app). Ogni risposta porta `protocol` e
 * `capabilities`.
 *
 * Le regole:
 * - `negotiate`, `state` e `appearance` rispondono a ogni app con la firma dello Store, anche fuori dalla tabella, e
 *   `appearance` anche senza account;
 * - `token`, `appKey` e i luoghi solo a chi è nella tabella ([AppPolicy]) e solo per ciò che è suo (K3, M9); R36 ·
 *   FW-12: un `token` o un `appKey` riuscito dice anche di quale account è (`accountId`, lo stesso di `state`);
 * - `google` risponde «non concesso» finché le concessioni non si accendono (scelta N6);
 * - F10.17 · ogni `chat.*` solo a chi ha la capacità che il metodo chiede ([AppPolicy.allowsCapability], controllata a
 *   ogni chiamata e prima di tutto il resto), e le capacità `chat*` si annunciano solo a lui.
 */
class AccountProtocolHandler(
  private val session: AccountSession,
  private val custody: CustodyService,
  private val policy: AppPolicy,
  private val places: PlacesStore,
  private val appearance: AppearanceStore,
  private val backups: BackupDirectory,
  private val storeVersion: String,
  /** C'è il codice di recupero, o un'altra porta fuori dal telefono? Lo sa lo Store (`GET /v1/account`). */
  private val hasRecovery: () -> Boolean = { false },
  /**
   * F10.6 · I metodi delle persone (`people.row`, `share.*`, `devices.send`), dati da `engine-people`. Senza, lo Store
   * non li annuncia e le app non mostrano la fila (P1). Rispondono solo alle app della tabella.
   */
  private val people: AccountPeopleMethods? = null,
  /**
   * F10.17 · I metodi della Chat (`chat.*`), che arrivano con M-20. Senza, lo Store non annuncia la Chat a nessuno e
   * Pampa Mail la mostra come funzione che non c'è.
   */
  private val chat: AccountChatMethods? = null,
  /**
   * R39.4 · L'Account Pampa è aperto a chi vuole entrare o crearne uno? Lo Store lo legge dal suo catalogo a ogni
   * risposta e le app, con `false`, nascondono gli inviti. Sta solo nello `state` di chi non è entrato
   * ([AccountProtocol.KEY_ACCOUNT_OPEN]). `null` (di serie): non lo si dice, e la risposta è quella di prima. Quando
   * cambia, lo Store manda l'avviso `state` ([AccountChangedBroadcaster]). Non è una difesa: `token`, `appKey` e gli altri
   * metodi non lo guardano.
   */
  private val accountOpen: () -> Boolean? = { null },
) {
  @Deprecated("La firma della R39.3, per i binari già compilati: usa il costruttore con accountOpen", level = DeprecationLevel.HIDDEN)
  constructor(
    session: AccountSession,
    custody: CustodyService,
    policy: AppPolicy,
    places: PlacesStore,
    appearance: AppearanceStore,
    backups: BackupDirectory,
    storeVersion: String,
    hasRecovery: () -> Boolean = { false },
    people: AccountPeopleMethods? = null,
    chat: AccountChatMethods? = null,
  ) : this(session, custody, policy, places, appearance, backups, storeVersion, hasRecovery, people, chat, { null })

  suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject {
    val body: JsonObject = when (method) {
      AccountProtocol.METHOD_NEGOTIATE -> buildJsonObject { put("store", storeVersion) }
      AccountProtocol.METHOD_STATE -> state(caller)
      AccountProtocol.METHOD_TOKEN -> token(caller, request)
      AccountProtocol.METHOD_GOOGLE -> notSignedIn() ?: fail("not_granted")
      AccountProtocol.METHOD_GRANTS -> buildJsonObject { putJsonArray("grants") {} }
      AccountProtocol.METHOD_APPEARANCE -> appearance.responseFor(caller)
      AccountProtocol.METHOD_SET_APPEARANCE -> setAppearance(caller, request)
      AccountProtocol.METHOD_APP_KEY -> appKey(caller, request)
      AccountProtocol.METHOD_PLACES_LIST -> placesList(caller)
      AccountProtocol.METHOD_PLACES_PUT -> placesWrite { places.put(caller, AccountJson.place(request!!["place"] as JsonObject)) }
      AccountProtocol.METHOD_PLACES_DELETE -> placesWrite { places.delete(caller, (request!!["id"] as JsonPrimitive).content) }
      AccountProtocol.METHOD_BACKUP_AVAILABLE -> backupAvailable(caller)
      AccountProtocol.METHOD_OPEN -> buildJsonObject { put("ok", true) }
      in PEOPLE_METHODS -> peopleCall(caller, method, request)
      else -> AccountChatCapabilities.forMethod(method)?.let { chatCall(caller, method, it, request) } ?: unknownMethod(method)
    }
    return JsonObject(body + mapOf(
      "protocol" to JsonPrimitive(AccountProtocol.PROTOCOL),
      "capabilities" to JsonArray(capabilitiesFor(caller).map(::JsonPrimitive)),
    ))
  }

  /**
   * Le capacità che si dicono a [caller]: quelle di ogni app, e quelle della Chat solo a chi le ha (F10.17). Il gestore
   * della Chat si interroga solo per lui: le altre app non pagano niente.
   */
  private fun capabilitiesFor(caller: String): List<String> {
    val common = if (people != null) AccountProtocol.CAPABILITIES + AccountProtocol.PEOPLE_CAPABILITIES else AccountProtocol.CAPABILITIES
    if (!policy.allowsCapability(caller, AccountChatCapabilities.CHAT)) return common
    val known = chat?.capabilities ?: return common
    return common + AccountChatCapabilities.ALL.filter { chatServes(known, it) && policy.allowsCapability(caller, it) }
  }

  /** Lo Store sa fare [capability]? Una figlia vale solo insieme alla base. */
  private fun chatServes(known: Set<String>, capability: String) = AccountChatCapabilities.CHAT in known && capability in known

  /**
   * F10.17 · Un metodo `chat.*`: prima la tabella delle app, a ogni chiamata (M-18), poi il gestore. Chi non ha la
   * capacità riceve `not_allowed` anche senza account e anche se lo Store la Chat non l'ha ancora.
   *
   * R39.5 · IA-1 · Con la sessione che non si legge il gestore non si chiede nemmeno: non avrebbe un account, direbbe
   * «nessuno è entrato» e Mail butterebbe il suo permesso. `unavailable` per Mail è un esito incerto, e riprova.
   */
  private suspend fun chatCall(caller: String, method: String, capability: String, request: JsonObject?): JsonObject {
    if (!policy.allowsCapability(caller, capability)) return fail("not_allowed")
    val handler = chat?.takeIf { chatServes(it.capabilities, capability) } ?: return unknownMethod(method)
    if (session.state.value is HostSession.Unreadable) return fail("unavailable")
    return handler.handle(caller, method, request)
  }

  /**
   * Il «no» da dare quando nessuno è dentro, o `null` se c'è qualcuno. R39.5 · IA-1 · Se la sessione non si legge la
   * risposta è `unavailable`, che le app conoscono dalla R37 come «riprova»: tengono quello che sapevano, non staccano la
   * sincronizzazione e non mostrano «Accedi».
   */
  private fun notSignedIn(): JsonObject? = when (session.state.value) {
    HostSession.SignedOut -> fail("signed_out")
    is HostSession.Unreadable -> fail("unavailable")
    is HostSession.SignedIn -> null
  }

  private fun state(caller: String): JsonObject = when (val s = session.state.value) {
    is HostSession.Unreadable -> fail("unavailable")
    is HostSession.SignedOut -> buildJsonObject {
      put("signedIn", false)
      if (session.lastRemoteExit > 0) put("remoteExitAt", session.lastRemoteExit)
      accountOpen()?.let { put(AccountProtocol.KEY_ACCOUNT_OPEN, it) }
    }
    is HostSession.SignedIn -> buildJsonObject {
      put("signedIn", true)
      put("accountId", s.accountId)
      put("displayName", s.displayName)
      put("initials", PampaAccountClient.initialsOf(s.displayName))
      put("sessionKind", s.kind.wire)
      put("recovery", hasRecovery())
      put("appConnected", policy.entryFor(caller) != null)
    }
  }

  /** L'account di adesso, o `null` senza nessuno dentro. */
  private fun signedInAccount(): String? = (session.state.value as? HostSession.SignedIn)?.accountId

  /**
   * R36 · FW-12 · L'account per cui è la risposta: quello letto prima del lavoro ([before]), se dopo è ancora lo stesso.
   * Se nel frattempo si è entrati con un altro account (o si è usciti), `null`: la risposta non dice di quale account è,
   * come uno Store di prima, piuttosto che dirne uno forse sbagliato.
   */
  private fun sameAccount(before: String?): String? = before?.takeIf { it == signedInAccount() }

  private suspend fun token(caller: String, request: JsonObject?): JsonObject {
    val audience = (request?.get("audience") as? JsonPrimitive)?.content ?: return fail("not_allowed")
    val scopes = (request["scopes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty()
    val before = signedInAccount()
    // F10.9 · R-08 · Il token che il server ha rifiutato all'app: se e' quello in cache, se ne chiede uno nuovo.
    val rejected = (request[AccountProtocol.KEY_REJECTED_TOKEN] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return when (val t = session.appToken(caller, audience, scopes, rejected)) {
      is TokenOutcome.Ok -> buildJsonObject {
        put("ok", true)
        put("token", t.token)
        put("expiresIn", t.expiresInSeconds)
        // R36 · FW-12 · Di quale account è il token: lo stesso `accountId` di `state`. Mai in un no.
        sameAccount(before)?.let { put("accountId", it) }
      }
      TokenOutcome.SignedOut -> fail("signed_out")
      TokenOutcome.NotAllowed -> fail("not_allowed")
      TokenOutcome.Disconnected -> fail("disconnected")
      TokenOutcome.Offline -> fail("offline")
      is TokenOutcome.Unavailable -> fail("unavailable")
    }
  }

  private fun appKey(caller: String, request: JsonObject?): JsonObject {
    notSignedIn()?.let { return it }
    val purpose = when ((request?.get("purpose") as? JsonPrimitive)?.content) {
      "app" -> AppKeyPurpose.APP
      "backup" -> AppKeyPurpose.BACKUP
      else -> return fail("not_allowed")
    }
    val before = signedInAccount()
    return when (val r = custody.appKey(caller, purpose)) {
      is AppKeyOutcome.Ok -> buildJsonObject {
        put("ok", true)
        put("current", r.keys.current)
        putJsonArray("keys") {
          for ((e, k) in r.keys.keys) addJsonObject { put("epoch", e); put("key", PampaBase64.encode(k)) }
        }
        // R36 · FW-12 · Di quale account sono le chiavi: lo stesso `accountId` di `state`. Mai in un no.
        sameAccount(before)?.let { put("accountId", it) }
      }
      AppKeyOutcome.NoE2e -> fail("no_e2e")
      AppKeyOutcome.Locked -> fail("locked")
      AppKeyOutcome.NeedsDoor -> fail("needs_door")
      AppKeyOutcome.NotAllowed -> fail("not_allowed")
    }
  }

  private fun setAppearance(caller: String, request: JsonObject?): JsonObject {
    val follow = (request?.get("followGlobal") as? JsonPrimitive)?.booleanOrNull ?: true
    val override = (request?.get("override") as? JsonObject)?.mapValues { (it.value as JsonPrimitive).content }
    appearance.setException(caller, follow, override)
    return appearance.responseFor(caller)
  }

  /**
   * I luoghi, se l'app ha il permesso. Altrimenti `not_allowed` con il perché (F10.8, scelta B8): `not_asked` (l'app
   * può aprire la richiesta dello Store, una volta), `denied` (l'utente ha detto no) o `never` (MyCloud Gallery, o
   * un'app fuori dalla tabella).
   */
  private suspend fun placesList(caller: String): JsonObject {
    // Il provider risponde "unavailable" se la lettura fallisce. Il permesso viene solo dalla scelta salvata.
    val access = places.accessFor(caller)
    if (access != PlacesAccess.READ && access != PlacesAccess.READ_WRITE) {
      return buildJsonObject { put("ok", false); put("reason", "not_allowed"); put("access", access.wire) }
    }
    val list = places.all()
    return buildJsonObject {
      put("ok", true)
      put("canWrite", access == PlacesAccess.READ_WRITE)
      put("access", access.wire)
      putJsonArray("places") { for (p in list) add(AccountJson.placeJson(p)) }
    }
  }

  private suspend fun placesWrite(write: suspend () -> Boolean): JsonObject =
    if (write()) buildJsonObject { put("ok", true) } else fail("not_allowed")

  private suspend fun backupAvailable(caller: String): JsonObject {
    if (policy.entryFor(caller)?.audiences?.get("sync")?.contains("sync.backup") != true) return buildJsonObject { putJsonArray("items") {} }
    val items = runCatching { backups.available(caller) }.getOrNull().orEmpty()
    return buildJsonObject {
      putJsonArray("items") {
        for (b in items) addJsonObject { put("n", b.n); put("createdAt", b.createdAt); put("size", b.size); put("epoch", b.epoch) }
      }
    }
  }

  /** Le persone: solo alle app della tabella (K3), e solo con qualcuno dentro. */
  private suspend fun peopleCall(caller: String, method: String, request: JsonObject?): JsonObject {
    val handler = people ?: return fail("no_people")
    notSignedIn()?.let { return it }
    if (policy.entryFor(caller) == null) return fail("not_allowed")
    return handler.handle(caller, method, request)
  }

  private fun fail(reason: String) = buildJsonObject { put("ok", false); put("reason", reason) }

  /**
   * Un metodo che questo Store non conosce. F8.126 (M-20, § 1.5) · Anche al primo livello `ok: false` e
   * `reason: "unknown_method"`, come i metodi della Chat; `error` resta per i clienti di prima, che leggono solo quello.
   */
  private fun unknownMethod(method: String) = buildJsonObject {
    put("ok", false)
    put("reason", "unknown_method")
    put("error", "metodo sconosciuto: $method")
  }

  private companion object {
    val PEOPLE_METHODS = setOf(
      AccountProtocol.METHOD_PEOPLE_ROW,
      AccountProtocol.METHOD_SHARE_SEND,
      AccountProtocol.METHOD_SHARE_RECEIVED,
      AccountProtocol.METHOD_SHARE_REPLY,
      AccountProtocol.METHOD_SHARE_HIDE,
      AccountProtocol.METHOD_DEVICES_SEND,
    )
  }
}

/**
 * Il provider firmato dello Store (`b\api.md` § 5.1 e § 5.2): autorità `<applicationId>.account`, meta-data
 * `dev.pampa.account.HOST = 1`, `exported="true"` **senza** `android:permission` (il permesso `signature` ha già dato
 * problemi al ponte dei tool). Il controllo è a ogni chiamata, ed è l'unico cancello:
 *
 * 1. la firma di chi chiama deve essere quella dello Store (`checkSignatures(callingUid, myUid)`), altrimenti
 *    `SecurityException`, che l'app legge come «Store assente» (M1);
 * 2. il pacchetto viene da `getPackagesForUid`, cioè dal sistema: un'app non può dire di essere un'altra. Un UID con
 *    più pacchetti (UID condiviso) non è ammesso;
 * 3. poi la tabella delle app, nel [AccountProtocolHandler].
 *
 * Lo Store ne fa una sottoclasse che dà il gestore ([handler]).
 */
abstract class AccountHostProvider : ContentProvider() {

  /** Il gestore dello Store, già collegato a sessione, custodia, luoghi e aspetto. */
  abstract fun handler(): AccountProtocolHandler

  /** Quanto può durare una chiamata (un token può aspettare la rete). */
  open val callTimeoutMillis: Long = 20_000L

  final override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
    val uid = Binder.getCallingUid()
    if (compareSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
      throw SecurityException("chiamante con un'altra firma: lo Store risponde solo alle app firmate come lui")
    }
    val packages = packagesForUid(uid)
    val caller = packages?.singleOrNull() ?: throw SecurityException("pacchetto del chiamante non univoco")
    val request = AccountProtocol.parse(extras?.getString(AccountProtocol.KEY_JSON))
    val response = try {
      runBlocking(Dispatchers.IO) { withTimeoutOrNull(callTimeoutMillis) { handler().handle(caller, method, request) } }
        ?: buildJsonObject { put("ok", false); put("reason", "unavailable") }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      buildJsonObject { put("ok", false); put("reason", "unavailable"); put("error", e.javaClass.simpleName) }
    }
    return Bundle().apply { putString(AccountProtocol.KEY_JSON, Json.encodeToString(JsonObject.serializer(), response)) }
  }

  /** Il confronto delle firme come lo fa il `PackageManager`; a parte perché Robolectric risponde sempre «uguali». */
  protected open fun compareSignatures(callingUid: Int, ownUid: Int): Int =
    context?.packageManager?.checkSignatures(callingUid, ownUid) ?: PackageManager.SIGNATURE_UNKNOWN_PACKAGE

  /** I pacchetti dell'UID che chiama, dal sistema. */
  protected open fun packagesForUid(uid: Int): Array<String>? = context?.packageManager?.getPackagesForUid(uid)

  final override fun onCreate(): Boolean = true
  final override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  final override fun getType(uri: Uri): String? = null
  final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  final override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
  final override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
