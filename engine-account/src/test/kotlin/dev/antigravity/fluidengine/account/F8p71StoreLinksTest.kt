package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F8.71 (M-83, Pampa Mail): l'indirizzo da cui si scarica Pampa Store sta in un posto solo, e la fila di cosa aprire
 * (lo Store sulla sua pagina, lo Store com'è, la pagina) non va mai in crash. Nessuna rete: solo intent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p71StoreLinksTest {
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val pm = shadowOf(app.packageManager)
  private val store = "com.pampa.store"

  private fun storeOpen(section: String = AccountSections.ACCOUNT): Intent =
    Intent(AccountProtocol.ACTION_OPEN).setPackage(store).putExtra(AccountProtocol.EXTRA_SECTION, section)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  private fun installActivity(component: ComponentName, filter: IntentFilter) {
    pm.addActivityIfNotPresent(component)
    pm.addIntentFilterForActivity(component, filter)
  }

  private fun installStoreLauncher(): ComponentName {
    val main = ComponentName(store, "$store.MainActivity")
    installActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    return main
  }

  private fun installBrowser() = installActivity(
    ComponentName("browser.app", "browser.app.Browser"),
    IntentFilter(Intent.ACTION_VIEW).apply {
      addCategory(Intent.CATEGORY_DEFAULT)
      addCategory(Intent.CATEGORY_BROWSABLE)
      addDataScheme("https")
    },
  )

  @Test
  fun `l'indirizzo di serie e' la pagina dei rilasci di Pampa Store, aperta nel browser in un compito suo`() {
    assertEquals("https://github.com/Casual76/Pampa-store/releases/latest", PampaStoreLinks.DOWNLOAD_PAGE)
    val page = PampaStoreLinks.downloadPageIntent()
    assertEquals(Intent.ACTION_VIEW, page.action)
    assertEquals(PampaStoreLinks.DOWNLOAD_PAGE, page.dataString)
    assertTrue(page.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    assertNull("nessun pacchetto: lo apre il browser che la persona usa", page.`package`)
    // Il giorno di pampa-apps.com la pagina si passa (o si cambia la costante).
    assertEquals("https://pampa-apps.com/store", PampaStoreLinks.downloadPageIntent("https://pampa-apps.com/store").dataString)
  }

  @Test
  fun `senza Store resta solo la pagina, o niente se l'app ha un suo ripiego`() {
    assertEquals(listOf(PampaStoreLinks.DOWNLOAD_PAGE), PampaStoreLinks.intents(app, storeIntent = null).map { it.dataString })
    assertTrue(PampaStoreLinks.intents(app, storeIntent = null, downloadPage = null).isEmpty())
  }

  @Test
  fun `con lo Store la fila e' la sua pagina, lo Store com'e', la pagina da cui si scarica`() {
    val main = installStoreLauncher()
    val open = storeOpen()
    val intents = PampaStoreLinks.intents(app, open)
    assertEquals(3, intents.size)
    assertEquals(open, intents[0])
    assertEquals(main, intents[1].component)
    assertTrue(intents[1].flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    assertEquals(PampaStoreLinks.DOWNLOAD_PAGE, intents[2].dataString)
  }

  @Test
  fun `uno Store vecchio che non conosce OPEN si apre com'e', e se niente sa aprire il tocco non fa niente`() {
    shadowOf(app).checkActivities(true)
    // Niente sul telefono: nessun crash, false.
    assertFalse(PampaStoreLinks.open(app, PampaStoreLinks.intents(app, storeOpen())))
    assertNull(shadowOf(app).nextStartedActivity)

    // Lo Store c'è ma è vecchio: `OPEN` non lo conosce, si apre dalla sua attività principale.
    val main = installStoreLauncher()
    assertTrue(PampaStoreLinks.open(app, PampaStoreLinks.intents(app, storeOpen(AccountSections.SIGN_IN))))
    assertEquals(main, shadowOf(app).nextStartedActivity.component)
  }

  @Test
  fun `senza Store il tocco apre la pagina nel browser`() {
    shadowOf(app).checkActivities(true)
    installBrowser()
    assertTrue(PampaStoreLinks.open(app, PampaStoreLinks.intents(app, storeIntent = null)))
    val started = shadowOf(app).nextStartedActivity
    assertEquals(Intent.ACTION_VIEW, started.action)
    assertEquals(PampaStoreLinks.DOWNLOAD_PAGE, started.dataString)
  }
}
