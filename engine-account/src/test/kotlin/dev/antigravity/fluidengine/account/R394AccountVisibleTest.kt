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

  /**
   * La copia locale non invita nessuno. Fino al primo giro della R39.4 qui si chiedeva il contrario (la copia senza
   * `accountOpen` valeva «aperto»): era sbagliato. Quella copia l'ha scritta l'app di prima con lo Store di prima, e il
   * giorno dell'aggiornamento lo Store può aver già chiuso. Un campo che manca vuol dire «come prima» solo in una risposta viva.
   */
  @Test
  fun `la copia locale non invita, neanche senza il campo o aperta, finche' lo Store non risponde`() = runBlocking {
    val unavailable = CallResult.Ok(AccountProtocol.parse("""{"ok":false,"reason":"unavailable"}""")!!)
    for (copy in listOf(OLD, OPEN, CLOSED)) {
      val cache = MemoryCache().apply { map["state"] = copy }
      val wire = Wire(CLOSED, broken = unavailable)
      val c = client(wire, cache)
      c.restoreCache()
      assertEquals(copy, AccountState.SignedOut, c.state.value)
      assertFalse("dalla copia $copy", c.accountVisible.value)
      c.refresh()
      assertFalse("lo Store non sa rispondere, $copy", c.accountVisible.value)
      wire.broken = CallResult.Failed("occupato")
      c.refresh()
      assertFalse("una chiamata fallita, $copy", c.accountVisible.value)
      wire.broken = null
      c.refresh()
      assertFalse("chiuso dal vivo, $copy", c.accountVisible.value)
      wire.state = OLD
      c.refresh()
      assertTrue("uno Store che non lo dice, dal vivo: come prima", c.accountVisible.value)
      wire.broken = unavailable
      c.refresh()
      assertTrue("la conferma viva resta", c.accountVisible.value)
    }
  }

  @Test
  fun `la copia locale di chi e' dentro lo tiene dentro, e lo Store tolto si vede`() = runBlocking {
    val cache = MemoryCache().apply { map["state"] = INSIDE }
    var installed = true
    val wire = Wire(CLOSED, broken = CallResult.Ok(AccountProtocol.parse("""{"ok":false,"reason":"unavailable"}""")!!))
    val c = client(wire, cache) { installed }
    c.restoreCache()
    assertEquals("Ada", (c.state.value as AccountState.SignedIn).profile.displayName)
    assertTrue(c.accountVisible.value)
    c.refresh()
    assertEquals("Ada", (c.state.value as AccountState.SignedIn).profile.displayName)
    assertTrue(c.accountVisible.value)
    installed = false
    assertEquals(AccountState.NoStore, c.refresh())
    assertTrue("senza Store tutto come prima", c.accountVisible.value)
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
    assertTrue("e una riga con lo stato dell'app aspetta anche lei", PampaAccount.accountHidden.value)
    gate.countDown()
    withTimeout(5_000) { visible.first { it } }
    assertEquals(AccountState.SignedOut, PampaAccount.state(app).value)
    assertFalse(PampaAccount.accountHidden.value)
  }

  @Test
  fun `nel processo, il primo fotogramma - dentro col suo nome, fuori mai un invito, neanche se era aperto`() = runBlocking {
    val store = install(CLOSED)
    for (json in listOf(CLOSED, OPEN, OLD, INSIDE, OPEN)) {
      val inside = json == INSIDE
      store.state = json
      PampaAccount.configure(config)
      val live = PampaAccount.accountVisible(app)
      PampaAccount.refresh(app)
      assertEquals("dal vivo, $json", json != CLOSED, live.value)
      // Il processo riparte e lo Store non ha ancora risposto: quello che si legge subito, senza aspettare niente.
      val gate = store.block()
      PampaAccount.configure(config)
      val state = PampaAccount.state(app).value
      val visible = PampaAccount.accountVisible(app).value
      val hidden = PampaAccount.accountHidden.value
      gate.countDown()
      assertEquals("al primo fotogramma, $json", inside, visible)
      assertEquals("al primo fotogramma, $json", !inside, hidden)
      if (inside) assertEquals("acc_1" to "Ada", (state as AccountState.SignedIn).profile.let { it.id to it.displayName })
      // Il cliente di questo giro finisce prima che lo Store cambi ancora.
      PampaAccount.refresh(app)
    }
  }

  /** Tutte le coppie (stato, visibile) che un'app può vedere mentre il processo riparte, dalla prima all'ultima. */
  private fun watchRestart(until: (AccountState, Boolean) -> Boolean): List<Pair<AccountState, Boolean>> = runBlocking {
    PampaAccount.configure(config)
    val seen = java.util.Collections.synchronizedList(ArrayList<Pair<AccountState, Boolean>>())
    val visible = PampaAccount.accountVisible(app)
    val state = PampaAccount.state(app)
    val watcher = CoroutineScope(Dispatchers.Unconfined)
    watcher.launch { state.collect { seen += it to visible.value } }
    watcher.launch { visible.collect { seen += state.value to it } }
    withTimeout(5_000) { while (!until(state.value, visible.value)) kotlinx.coroutines.delay(2) }
    PampaAccount.refresh(app)
    watcher.cancel()
    seen.toList()
  }

  @Test
  fun `nel processo, lo Store tolto a processo spento non fa comparire l'invito della copia vecchia`() {
    // La copia di chi era fuori: scritta dall'app di prima (senza il file sincrono) e da questa.
    for (upgraded in listOf(true, false)) {
      install(OLD)
      runBlocking { PampaAccount.refresh(app) }
      if (upgraded) forgetHint()
      shadowOf(app.packageManager).removePackage(config.storePackage)
      val seen = watchRestart { state, visible -> state is AccountState.NoStore && visible }
      assertFalse("l'invito non c'e' mai, $upgraded: $seen", AccountState.SignedOut to true in seen)
      if (upgraded) assertEquals("senza Store si sa subito", AccountState.NoStore to true, seen.first())
      assertEquals(AccountState.NoStore to true, seen.last())
    }
  }

  @Test
  fun `nel processo, chi aggiorna l'app ed e' dentro non vede il comando per scaricare lo Store`() {
    install(INSIDE)
    runBlocking { PampaAccount.refresh(app) }
    forgetHint()
    val seen = watchRestart { state, visible -> state is AccountState.SignedIn && visible }
    assertFalse("$seen", seen.any { (state, visible) -> visible && state !is AccountState.SignedIn })
  }

  @Test
  fun `chi esce non lascia il suo nome nel file del primo fotogramma`() = runBlocking {
    val store = install(INSIDE)
    PampaAccount.refresh(app)
    val file = app.getSharedPreferences("pampa_account_hint", Context.MODE_PRIVATE)
    assertTrue("Ada" in file.all.values)
    store.state = CLOSED
    PampaAccount.refresh(app)
    assertEquals(mapOf("inside" to false), file.all)
  }

  @Test
  fun `il file del primo fotogramma rovinato vale non si sa`() {
    install(OLD).block()
    app.getSharedPreferences("pampa_account_hint", Context.MODE_PRIVATE).edit().putString("inside", "forse").commit()
    assertFalse(PampaAccount.accountVisible(app).value)
    assertEquals(AccountState.NoStore, PampaAccount.state(app).value)
  }

  /** L'app di prima della R39.4 non scriveva questo file: c'è solo la copia su DataStore. */
  private fun forgetHint() {
    app.getSharedPreferences("pampa_account_hint", Context.MODE_PRIVATE).edit().clear().commit()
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
