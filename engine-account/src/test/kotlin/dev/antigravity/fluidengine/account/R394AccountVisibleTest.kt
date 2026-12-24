package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/**
 * R39.4 · L'account chiuso, dal lato dell'app: `accountOpen` nella risposta di `state` diventa
 * [PampaAccountClient.accountVisible] e [PampaAccount.accountVisible]. [AccountState] non cambia mai.
 */
@OptIn(PampaAccountInternalApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R394AccountVisibleTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val config = AccountClientConfig(storePackage = "store.r394", devBuild = false)

  private companion object {
    const val CLOSED = """{"signedIn":false,"accountOpen":false}"""
    const val OPEN = """{"signedIn":false,"accountOpen":true}"""
    const val OLD = """{"signedIn":false}"""
    const val INSIDE = """{"signedIn":true,"accountId":"acc_1","displayName":"Ada","accountOpen":false}"""
  }

  /** La copia locale è una per JVM: ogni prova parte da un'app appena installata. */
  @Before fun freshInstall() {
    DataStoreAccountCache::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    PampaAccount.configure(config)
  }

  @After fun reset() = PampaAccount.configure(AccountClientConfig())

  private class MemoryCache : AccountCache {
    val map = HashMap<String, String>()
    override suspend fun read(key: String) = map[key]
    override suspend fun write(key: String, value: String?) {
      if (value == null) map.remove(key) else map[key] = value
    }
  }

  /** Uno Store che risponde [state]; [broken] sostituisce ogni risposta. */
  private class Wire(var state: String, var broken: CallResult? = null) : AccountTransport {
    override fun call(authority: String, method: String, request: kotlinx.serialization.json.JsonObject): CallResult =
      broken ?: CallResult.Ok(AccountProtocol.parse(if (method == AccountProtocol.METHOD_NEGOTIATE) """{"capabilities":["state"]}""" else state)!!)
  }

  private fun client(wire: Wire, cache: AccountCache? = null, installed: () -> Boolean = { true }) =
    PampaAccountClient({ if (installed()) StoreHost("com.pampa.store", "com.pampa.store.account", "2.0.0") else null }, wire, cache, elapsed = { 1_000L })

  @Test
  fun `solo un false vero con nessuno dentro nasconde, tutto il resto e' come prima`() = runBlocking {
    val cases = mapOf(
      CLOSED to false,
      OPEN to true,
      OLD to true,
      """{"signedIn":false,"accountOpen":null}""" to true,
      """{"signedIn":false,"accountOpen":"false"}""" to true,
      """{"signedIn":false,"accountOpen":0}""" to true,
      """{"signedIn":false,"accountOpen":{"value":false}}""" to true,
      INSIDE to true,
    )
    for ((json, visible) in cases) {
      val c = client(Wire(json))
      assertFalse("prima di sapere non si promette niente", c.accountVisible.value)
      val state = c.refresh()
      assertEquals(json, visible, c.accountVisible.value)
      if (json == INSIDE) assertEquals("Ada", (state as AccountState.SignedIn).profile.displayName) else assertEquals(json, AccountState.SignedOut, state)
    }
  }

  @Test
  fun `riaperto, si vede con un avviso e senza un cliente nuovo, e richiuso sparisce`() = runBlocking {
    val wire = Wire(CLOSED)
    val c = client(wire)
    c.refresh()
    assertFalse(c.accountVisible.value)
    wire.state = OPEN
    c.onChanged(listOf(AccountProtocol.What.STATE))
    assertTrue(c.accountVisible.value)
    wire.state = CLOSED
    c.onChanged(listOf(AccountProtocol.What.STATE))
    assertFalse(c.accountVisible.value)
    // Uno Store piu' vecchio al suo posto: si torna a prima.
    wire.state = OLD
    c.onChanged(emptyList())
    assertTrue(c.accountVisible.value)
  }

  @Test
  fun `la copia locale lo ricorda, un guasto non lo cambia, lo Store tolto lo dimentica`() = runBlocking {
    val cache = MemoryCache()
    client(Wire(CLOSED), cache).refresh()
    var installed = true
    val wire = Wire(CLOSED, broken = CallResult.Failed("occupato"))
    val c = client(wire, cache) { installed }
    c.restoreCache()
    assertEquals(AccountState.SignedOut, c.state.value)
    assertFalse("dalla copia locale, prima dello Store", c.accountVisible.value)
    c.refresh()
    assertFalse("una chiamata fallita non riporta l'invito", c.accountVisible.value)
    installed = false
    assertEquals(AccountState.NoStore, c.refresh())
    assertTrue("senza Store tutto come prima", c.accountVisible.value)
    // Una copia scritta prima della R39.4, senza il campo.
    val old = MemoryCache().apply { map["state"] = OLD }
    val upgraded = client(Wire(OLD), old)
    upgraded.restoreCache()
    assertTrue(upgraded.accountVisible.value)
  }

  @Test
  fun `chi esce con l'account chiuso non vede mai l'invito, neanche per un attimo`() = runBlocking {
    val wire = Wire(INSIDE)
    val c = client(wire)
    c.refresh()
    val seen = java.util.Collections.synchronizedList(ArrayList<Pair<AccountState, Boolean>>())
    val watcher = CoroutineScope(Dispatchers.Unconfined)
    watcher.launch { c.state.collect { seen += it to c.accountVisible.value } }
    wire.state = CLOSED
    c.refresh()
    watcher.cancel()
    assertEquals(AccountState.SignedOut to false, seen.last())
    assertFalse("$seen", AccountState.SignedOut to true in seen)
  }

  @Test
  fun `nel processo, senza Store si sa subito`() {
    assertTrue(PampaAccount.accountVisible(app).value)
    assertFalse(PampaAccount.accountHidden.value)
  }

  @Test
  fun `nel processo, al primo avvio in assoluto non si promette niente finche' lo Store non risponde`() = runBlocking {
    val store = install(OLD)
    val gate = store.block()
    val visible = PampaAccount.accountVisible(app)
    assertFalse("non si sa ancora", visible.value)
    assertFalse("e non si dice che e' chiuso", PampaAccount.accountHidden.value)
    gate.countDown()
    withTimeout(5_000) { visible.first { it } }
    assertEquals(AccountState.SignedOut, PampaAccount.state(app).value)
  }

  @Test
  fun `nel processo, il valore noto e' giusto dal primo fotogramma, chiuso e aperto`() = runBlocking {
    val store = install(CLOSED)
    for ((json, expected) in listOf(CLOSED to false, OPEN to true, CLOSED to false, INSIDE to true)) {
      store.state = json
      PampaAccount.configure(config)
      val now = PampaAccount.accountVisible(app)
      PampaAccount.refresh(app)
      assertEquals(json, expected, now.value)
      // Il processo riparte e lo Store non ha ancora risposto: il valore si legge subito, senza aspettare niente.
      val gate = store.block()
      PampaAccount.configure(config)
      val restarted = PampaAccount.accountVisible(app).value
      val hidden = PampaAccount.accountHidden.value
      gate.countDown()
      assertEquals("al primo fotogramma, $json", expected, restarted)
      assertEquals("al primo fotogramma, $json", !expected, hidden)
      // Il cliente di questo giro finisce prima che lo Store cambi ancora.
      PampaAccount.refresh(app)
    }
  }

  @Test
  fun `il file del suggerimento rovinato vale non si sa`() {
    install(OLD).block()
    app.getSharedPreferences("pampa_account_hint", Context.MODE_PRIVATE).edit().putString("accountVisible", "forse").commit()
    assertFalse(PampaAccount.accountVisible(app).value)
    assertFalse(PampaAccount.accountHidden.value)
  }

  private fun install(state: String): StoreProvider {
    val pm = shadowOf(app.packageManager)
    fun pkg(name: String) = ApplicationInfo().apply {
      packageName = name
      pm.installPackage(PackageInfo().also {
        it.packageName = name
        it.applicationInfo = this
        @Suppress("DEPRECATION")
        it.signatures = arrayOf(Signature("cafe"))
      })
    }
    pkg(app.packageName)
    val info = pkg(config.storePackage)
    val authority = config.storePackage + AccountProtocol.AUTHORITY_SUFFIX
    pm.addOrUpdateProvider(ProviderInfo().apply {
      name = StoreProvider::class.java.name
      packageName = config.storePackage
      this.authority = authority
      applicationInfo = info
      metaData = Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
    })
    return StoreProvider(state).also { ShadowContentResolver.registerProviderInternal(authority, it) }
  }

  private class StoreProvider(@Volatile var state: String) : ContentProvider() {
    @Volatile private var gate = CountDownLatch(0)

    /** Lo Store tace finché il cancello non si apre. */
    fun block() = CountDownLatch(1).also { gate = it }

    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
      gate.await(5, TimeUnit.SECONDS)
      putString(AccountProtocol.KEY_JSON, if (method == AccountProtocol.METHOD_NEGOTIATE) """{"capabilities":["state"]}""" else state)
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
  }
}
