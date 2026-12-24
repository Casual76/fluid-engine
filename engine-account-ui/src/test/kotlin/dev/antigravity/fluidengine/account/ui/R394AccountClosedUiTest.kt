package dev.antigravity.fluidengine.account.ui

import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountClientConfig
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountSections
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.PampaPeople
import dev.antigravity.fluidengine.account.SharedItem
import dev.antigravity.fluidengine.account.testing.FakeAccountStore
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver

/**
 * R39.4 · L'account chiuso in un'app, dal provider dello Store ai componenti: la riga sparisce e torna da sola, la voce di
 * menu diventa «Pampa Store», chi è dentro non se ne accorge, uno Store che non dice niente lascia tutto come prima. Lo
 * Store è `FakeAccountStore` dietro un `ContentProvider`, il cliente quello vero del processo ([PampaAccount]).
 *
 * Le catture della pagina delle impostazioni finiscono in `build/reports/r394-account/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h640dp-xhdpi")
class R394AccountClosedUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app: Application = ApplicationProvider.getApplicationContext()
  private val store = FakeAccountStore()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    // La copia locale è una per JVM: ogni prova parte da un'app appena installata.
    Class.forName("dev.antigravity.fluidengine.account.DataStoreAccountCache").getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    installStore()
    restartProcess()
    store.onNotice = { what -> runBlocking { PampaAccount.client(app).onChanged(what) } }
  }

  @After fun stop() {
    PampaAccount.configure(AccountClientConfig())
    FluidGlassDiagnostics.resetForTesting()
  }

  /** Il cliente del processo riparte da zero; la copia locale resta, come sul telefono. */
  private fun restartProcess() = PampaAccount.configure(AccountClientConfig(devBuild = false))

  /** Lo Store ha già risposto almeno una volta. */
  private fun known(open: Boolean?) {
    store.accountOpen = open
    runBlocking { PampaAccount.refresh(app) }
  }

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) { content() }
    }
    compose.waitForIdle()
  }

  /** Senza badare alle maiuscole: `FluidSectionHeader` disegna i titoli tutti maiuscoli. */
  private fun shows(text: String) = compose.onAllNodesWithText(text, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun awaitShown(text: String, shown: Boolean) = compose.waitUntil(5_000) { shows(text) == shown }

  /** Le Impostazioni come le scrive un'app: il titolo e il gruppo interi sotto la condizione. */
  @Composable
  private fun Settings() {
    val showAccount by PampaAccount.accountVisible(LocalContext.current).collectAsState()
    SettingsPage(showAccount)
  }

  @Composable
  private fun SettingsPage(showAccount: Boolean) {
    FluidScreen(title = "Impostazioni") {
      if (showAccount) {
        item(key = "account-title") { FluidSectionHeader(title = "Il tuo account") }
        item(key = "account") { FluidListGroup { PampaAccountRow() } }
      }
      item(key = "look-title") { FluidSectionHeader(title = "Aspetto") }
      item(key = "look") {
        FluidListGroup {
          FluidListRow(title = "Tema", subtitle = "Chiaro", onClick = {})
          FluidListDivider()
          FluidListRow(title = "Lingua", subtitle = "Italiano", onClick = {})
        }
      }
    }
  }

  private fun capture(name: String) {
    compose.waitForIdle()
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, Rect(0, 0, decor.width, decor.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    val dir = File("build/reports/r394-account").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun `impostazioni - chiuso niente account, riaperto torna da solo, dentro il nome`() {
    known(open = false)
    show { Settings() }
    for (word in REST) assertTrue("il resto della pagina c'e': $word", shows(word))
    for (word in listOf("Il tuo account", "Account Pampa", INVITE)) assertFalse(word, shows(word))
    capture("1-chiuso")

    // Lo Store riapre e manda l'avviso: niente riavvio, la stessa pagina.
    store.accountOpen = true
    store.notify(AccountProtocol.What.STATE)
    awaitShown(INVITE, true)
    assertTrue(shows("Il tuo account"))
    capture("2-aperto")

    // Entrati, e poi lo Store richiude: chi e' dentro non se ne accorge.
    store.signIn("acc_1", "Ada Lovelace")
    store.accountOpen = false
    store.notify(AccountProtocol.What.STATE)
    awaitShown("Ada Lovelace", true)
    assertFalse(shows(INVITE))
    assertTrue(shows("Il tuo account"))
    capture("3-dentro")

    // Uscire con l'account chiuso: l'invito non torna.
    store.signOut()
    awaitShown("Il tuo account", false)
    assertFalse(shows(INVITE))
  }

  /**
   * Il controllo di quella qui sopra: le stesse voci **senza** `accountVisible`, lette nello stesso istante. La pagina
   * chiusa ha lo stesso contenuto, e i titoli di sezione ci sono già: si scrivono in maiuscolo, quindi cercarli come li
   * scrive l'app non li trova (era la caduta del primo lotto).
   */
  @Test
  fun `controllo - la pagina chiusa e' quella senza account, non una pagina vuota`() {
    known(open = false)
    var guarded by mutableStateOf(false)
    show { if (guarded) Settings() else SettingsPage(showAccount = false) }
    fun texts() = REST.associateWith { compose.onAllNodesWithText(it, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().map { n -> n.boundsInRoot } }
    val control = texts()
    for ((word, bounds) in control) assertEquals("senza accountVisible, subito: $word", 1, bounds.size)
    assertEquals("come lo scrive l'app non si trova", 0, compose.onAllNodesWithText("Aspetto", useUnmergedTree = true).fetchSemanticsNodes().size)
    assertEquals("il titolo e' maiuscolo", 1, compose.onAllNodesWithText("ASPETTO", useUnmergedTree = true).fetchSemanticsNodes().size)
    guarded = true
    compose.waitForIdle()
    assertEquals("con accountVisible, subito: le stesse voci negli stessi posti", control, texts())
  }

  @Test
  fun `uno Store che non dice niente lascia la riga di sempre`() {
    known(open = null)
    show { Settings() }
    awaitShown(INVITE, true)
    assertTrue(shows("Account Pampa"))
  }

  @Test
  fun `la riga da sola sparisce anche senza la condizione dell'app, collegata e con lo stato dell'app`() {
    known(open = false)
    show {
      Column(Modifier.fillMaxWidth()) {
        FluidListGroup(Modifier.testTag("collegata"), glass = true) { PampaAccountRow() }
        FluidListGroup(Modifier.testTag("stato dell'app")) {
          val state by PampaAccount.state(LocalContext.current).collectAsState()
          PampaAccountRow(state, onAction = {})
        }
      }
    }
    assertFalse(shows("Account Pampa"))
    for (group in listOf("collegata", "stato dell'app")) {
      assertEquals("$group: il gruppo vuoto non occupa posto", 0, compose.onNodeWithTag(group).fetchSemanticsNode().size.height)
    }
    store.accountOpen = true
    store.notify(AccountProtocol.What.STATE)
    compose.waitUntil(5_000) { compose.onAllNodesWithText(INVITE, useUnmergedTree = true).fetchSemanticsNodes().size == 2 }
  }

  @Test
  fun `al riavvio la condizione e' giusta dal primo fotogramma`() {
    for (open in listOf(false, true)) {
      known(open)
      restartProcess()
      val first = PampaAccount.accountVisible(app).value
      assertEquals("aperto: $open", open, first)
      known(open)
    }
  }

  @Test
  fun `la voce di menu - chiuso e' Pampa Store e apre lo Store com'e', riaperto e' l'invito`() {
    known(open = false)
    lateinit var linked: () -> FluidContextAction
    lateinit var given: () -> FluidContextAction
    var custom: PampaAccountAction? = null
    show {
      linked = rememberPampaAccountMenuAction()
      given = rememberPampaAccountMenuAction(state = PampaAccount.state(LocalContext.current), onAction = { custom = it }, startsSection = true)
    }
    for (entry in listOf(linked(), given())) {
      assertEquals("Pampa Store", entry.label)
      assertNull("nessuna parola su accessi o account", entry.subtitle)
      compose.runOnIdle { entry.onClick() }
      val started = shadowOf(compose.activity).nextStartedActivity
      assertEquals(Intent.ACTION_MAIN, started?.action)
      assertEquals(FakeAccountStore.PACKAGE, started?.component?.packageName)
    }
    assertNull("non e' un'azione dell'account", custom)
    assertTrue(given().startsSection)

    store.accountOpen = true
    store.notify(AccountProtocol.What.STATE)
    compose.waitUntil(5_000) { linked().subtitle == INVITE && given().subtitle == INVITE }
    compose.runOnIdle { linked().onClick() }
    val started = shadowOf(compose.activity).nextStartedActivity
    assertEquals(AccountProtocol.ACTION_OPEN, started?.action)
    assertEquals(AccountSections.SIGN_IN, started?.getStringExtra(AccountProtocol.EXTRA_SECTION))
    compose.runOnIdle { given().onClick() }
    assertEquals(PampaAccountAction.SIGN_IN, custom)

    store.accountOpen = false
    store.signIn("acc_1", "Ada Lovelace")
    compose.waitUntil(5_000) { linked().label == "Ada Lovelace" && given().label == "Ada Lovelace" }
  }

  @Test
  fun `uno stato dato dentro si vede sempre, e un'anteprima senza cliente resta com'e'`() {
    show {
      Column {
        PampaAccountRow(AccountState.SignedOut, onAction = {})
      }
    }
    assertTrue("nessuno ha ancora cercato lo Store", shows(INVITE))
    known(open = false)
    awaitShown(INVITE, false)
  }

  @Test
  fun `chi e' dentro si vede da chiuso anche con lo stato dell'app`() {
    known(open = false)
    val ada = AccountState.SignedIn(AccountProfile("acc_1", "Ada Lovelace", "AL", recovery = true))
    show { PampaAccountRow(ada, onAction = {}) }
    assertTrue(shows("Ada Lovelace"))
  }

  /** Chiesto da Weather: il foglio di condivisione vero, con la fila delle persone vera, e «Condivisi con te» sotto. */
  @Test
  fun `condividere - chiuso e nessuno dentro niente persone, dentro la fila c'e'`() {
    known(open = false)
    var item by mutableStateOf<FluidShareItem?>(null)
    show {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          val context = LocalContext.current
          val received by produceState(emptyList<SharedItem>(), item) { value = PampaPeople.received(context) }
          FluidSharedWithYou(received, onOpen = {})
          FluidShareSheet(item = item, onDismissRequest = { item = null }) { _, _ -> FluidPeopleRow(rememberPampaPeopleRow(), onPick = {}) }
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
    item = FluidShareItem.text("Domani 21 gradi", title = "Previsioni di Vienna")
    awaitShown("Previsioni di Vienna", true)
    // Tutte e due le domande sono arrivate allo Store: il vuoto e' la sua risposta, non un'attesa.
    compose.waitUntil(5_000) { peopleCalls.containsAll(listOf(AccountProtocol.METHOD_PEOPLE_ROW, AccountProtocol.METHOD_SHARE_RECEIVED)) }
    compose.waitForIdle()
    for (word in listOf("I tuoi dispositivi", "Grace Hopper", "Condivisi con te", INVITE)) assertFalse(word, shows(word))

    item = null
    awaitShown("Previsioni di Vienna", false)
    store.signIn("acc_1", "Ada Lovelace")
    item = FluidShareItem.text("Domani 21 gradi", title = "Previsioni di Vienna")
    awaitShown("I tuoi dispositivi", true)
    awaitShown("Condivisi con te", true)
    assertTrue(shows("Grace Hopper"))
  }

  /** I metodi delle persone arrivati allo Store. */
  private val peopleCalls: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())

  private fun installStore() {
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
    val info = pkg(FakeAccountStore.PACKAGE)
    @Suppress("DEPRECATION")
    pm.getInternalMutablePackageInfo(app.packageName).signatures = arrayOf(Signature("cafe"))
    val main = ComponentName(FakeAccountStore.PACKAGE, "${FakeAccountStore.PACKAGE}.MainActivity")
    pm.addActivityIfNotPresent(main)
    pm.addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    val authority = FakeAccountStore.PACKAGE + AccountProtocol.AUTHORITY_SUFFIX
    pm.addOrUpdateProvider(ProviderInfo().apply {
      name = StoreProvider::class.java.name
      packageName = FakeAccountStore.PACKAGE
      this.authority = authority
      applicationInfo = info
      metaData = Bundle().apply { putInt(AccountProtocol.META_HOST, 1) }
    })
    ShadowContentResolver.registerProviderInternal(authority, StoreProvider(store, peopleCalls))
  }

  /** Lo Store finto dietro il provider. Le persone le aggiunge qui, con la regola dello Store vero: `signed_out` a chi non è entrato. */
  private class StoreProvider(private val store: FakeAccountStore, private val peopleCalls: MutableList<String>) : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
      val request = AccountProtocol.parse(extras?.getString(AccountProtocol.KEY_JSON)) ?: return null
      val reply = (store.call("", method, request) as? CallResult.Ok ?: return null).json.toString()
      return Bundle().apply { putString(AccountProtocol.KEY_JSON, people(method) ?: reply.replace("\"open\"]", "\"open\",\"people\",\"share\",\"devices\"]")) }
    }

    private fun people(method: String): String? {
      val grace = """{"id":"p1","kind":"person","name":"Grace Hopper"}"""
      val reply = when (method) {
        AccountProtocol.METHOD_PEOPLE_ROW -> """{"ok":true,"row":[{"id":"d","kind":"devices","name":""},$grace]}"""
        AccountProtocol.METHOD_SHARE_RECEIVED -> """{"ok":true,"items":[{"id":"i1","from":$grace,"kind":"copy","title":"Vienna","at":1000}]}"""
        else -> return null
      }
      return (if (store.accountId == null) """{"ok":false,"reason":"signed_out"}""" else reply).also { peopleCalls += method }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
  }

  private companion object {
    const val INVITE = "Accedi con Pampa Store"

    /** Quello che nella pagina resta sempre: un titolo di sezione, e le righe con i loro sottotitoli. */
    val REST = listOf("Aspetto", "Tema", "Chiaro", "Lingua", "Italiano")
  }
}
