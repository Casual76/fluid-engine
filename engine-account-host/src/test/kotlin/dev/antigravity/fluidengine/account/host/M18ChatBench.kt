package dev.antigravity.fluidengine.account.host

import android.content.pm.PackageManager
import android.os.Bundle
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountPeopleMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockWebServer
import org.robolectric.shadows.ShadowBinder

/** F10.17 (M-18) · Il banco delle prove della Chat: lo Store finto col provider vero, e i metodi del contratto. */

internal const val MAIL = "dev.pampa.mail"

/** Un'app firmata come lo Store ma che nella tabella non c'è. */
internal const val SIGNED_STRANGER = "dev.pampa.nuova"

/** Tutti i metodi `chat.*` del contratto (§ 1.5), divisi per la capacità che chiedono. */
internal val CHAT_METHODS: Map<String, List<String>> = mapOf(
  AccountChatCapabilities.CHAT to listOf("hello", "settings", "contacts", "pull", "ack", "alert", "send", "read", "attach", "detach", "wipe.done").map { "chat.$it" },
  AccountChatCapabilities.FILES to listOf("prepare", "commit", "cancel", "fetch", "open", "done", "status").map { "chat.file.$it" },
  AccountChatCapabilities.GROUPS to listOf("create", "invite", "qr", "join", "pending", "approve", "remove", "admin", "protect", "rename", "leave").map { "chat.group.$it" },
  AccountChatCapabilities.LIVE to listOf("chat.typing", "chat.live"),
  AccountChatCapabilities.SEAL to listOf("begin", "enter", "open", "forget", "remove").map { "chat.seal.$it" },
  AccountChatCapabilities.BACKUP to listOf("put", "commit", "list", "get").map { "chat.backup.$it" },
)

/** Quelli del contratto, più tre che nessuno conosce: anche quelli passano dal controllo. */
internal val EVERY_CHAT_CALL: List<String> = CHAT_METHODS.values.flatten() + listOf("chat.nuovo", "chat.file.nuovo", "chat.")

/** Il gestore della Chat finto (quello vero è di M-20): segna chi è arrivato, e risponde quello che gli si dice. */
internal class FakeChat(private val known: Set<String> = AccountChatCapabilities.ALL.toSet()) : AccountChatMethods {
  val calls = CopyOnWriteArrayList<Pair<String, String>>()
  /** Quante volte lo Store gli ha chiesto cosa sa fare. */
  val asked = AtomicInteger()
  override val capabilities: Set<String>
    get() {
      asked.incrementAndGet()
      return known
    }
  @Volatile var reply: suspend () -> JsonObject = { buildJsonObject { put("ok", true); put("from", "chat") } }

  override suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject {
    calls += caller to method
    return reply()
  }
}

/**
 * Lo Store: sessione, custodia, luoghi, aspetto e il provider firmato vero. Chi chiama si sceglie col nome del
 * pacchetto ([uidOf]): il provider lo ritrova dal sistema, come sul telefono. Le app di [otherSignature] hanno un'altra
 * firma.
 */
internal class M18Store(
  root: File,
  val chat: AccountChatMethods? = null,
  val people: AccountPeopleMethods? = null,
  devBuild: Boolean = false,
  private val timeoutMillis: Long = 20_000L,
) {
  val fake = FakeAccountHttp()
  val web = MockWebServer().apply { dispatcher = fake; start() }
  private val base = web.url("/").toString().trimEnd('/')
  private val client = AccountServerClient(base, "1.10.0")
  val vault = MemoryCustodyVault()
  private val dir = File(root, "store-${System.nanoTime()}").apply { mkdirs() }
  val keyring = CustodyKeyring(vault, File(dir, "chiavi"))
  private val deviceKey = SoftwareDeviceKey()
  val policy = AppPolicy(devBuild = devBuild)
  val session = AccountSession(client, base, SessionStore(vault, File(dir, "s")), deviceKey, TokenCache({ 0L }), keyring, policy) { }
  val custody = CustodyService(client, session, keyring, policy, { fake.accountId })
  val places = PlacesStore(vault, File(dir, "luoghi"), policy)
  val appearance = AppearanceStore(File(dir, "aspetto"))

  fun handlerWith(chat: AccountChatMethods?) =
    AccountProtocolHandler(session, custody, policy, places, appearance, { emptyList() }, "1.10.0", people = people, chat = chat)

  val handler = handlerWith(chat)

  private val uids = LinkedHashMap<String, Int>()
  private val otherSignature = mutableSetOf<Int>()
  private val shared = HashMap<Int, Array<String>>()

  fun uidOf(packageName: String): Int = uids.getOrPut(packageName) { 10_001 + uids.size }

  fun withOtherSignature(packageName: String): Int = uidOf(packageName).also { otherSignature += it }

  fun sharedUid(vararg packages: String): Int = uidOf(packages.joinToString("+")).also { shared[it] = arrayOf(*packages) }

  val provider = object : AccountHostProvider() {
    override fun handler() = this@M18Store.handler
    override val callTimeoutMillis: Long get() = timeoutMillis
    override fun compareSignatures(callingUid: Int, ownUid: Int) =
      if (callingUid in otherSignature) PackageManager.SIGNATURE_NO_MATCH else PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String>? =
      shared[uid] ?: uids.entries.firstOrNull { it.value == uid }?.let { arrayOf(it.key) }
  }

  fun signIn() = session.adopt(fake.login(deviceKey.publicJwk), "Alessio Pampaloni", "com.pampa.store")

  /** La risposta del provider, col testo com'è uscito dal Binder. */
  fun rawCall(uid: Int, method: String, request: JsonObject? = null): String {
    ShadowBinder.setCallingUid(uid)
    val extras = Bundle().apply { if (request != null) putString(AccountProtocol.KEY_JSON, request.toString()) }
    return provider.call(method, null, extras).getString(AccountProtocol.KEY_JSON)!!
  }

  fun call(packageName: String, method: String, request: JsonObject? = null): JsonObject =
    Json.parseToJsonElement(rawCall(uidOf(packageName), method, request)) as JsonObject

  /** Il cliente vero di `engine-account` per quest'app. */
  fun clientFor(packageName: String) = PampaAccountClient(
    { StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0") },
    { _, method, request ->
      try {
        CallResult.Ok(Json.parseToJsonElement(rawCall(uidOf(packageName), method, request)) as JsonObject)
      } catch (_: SecurityException) {
        CallResult.Denied
      }
    },
  )

  fun close() = web.shutdown()
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.content

internal fun JsonObject.capabilityList(): List<String> = (this["capabilities"] as JsonArray).map { (it as JsonPrimitive).content }
