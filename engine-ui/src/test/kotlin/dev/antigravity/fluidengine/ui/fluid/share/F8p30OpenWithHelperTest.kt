package dev.antigravity.fluidengine.ui.fluid.share

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F8.30 · [FluidOpenWith] da solo: «Apri con…» senza questa app, l'avviso dell'app al posto del `Toast`, gli intent puri
 * per chi li fa partire da sé. Prove nuove (sulla base l'oggetto non c'era); le rosse sulla base sono in
 * [F8p30OpenWithTest].
 */
@RunWith(RobolectricTestRunner::class)
// F8.53 · L'avviso di serie segue la lingua del telefono: le prove leggono l'italiano.
@Config(sdk = [35], qualifiers = "it")
class F8p30OpenWithHelperTest {
  private val app: Application = RuntimeEnvironment.getApplication()
  private val own get() = ComponentName(app.packageName, "dev.prova.archivio.VisorePdf")
  private val other = ComponentName("com.altra.lettore", "com.altra.lettore.LettorePdf")
  private val uri: Uri = Uri.parse("content://dev.prova.archivio.file/quaderno.pdf")
  private val item = FluidShareItem.file(uri, "Quaderno.pdf", "application/pdf")

  private fun pdfFilter() = IntentFilter(Intent.ACTION_VIEW).apply {
    addCategory(Intent.CATEGORY_DEFAULT)
    addDataType("application/pdf")
  }

  /** [component] apre i PDF. */
  private fun opensPdf(component: ComponentName) {
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(component)
    pm.addIntentFilterForActivity(component, pdfFilter())
  }

  private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

  @Suppress("DEPRECATION")
  private fun excluded(chooser: Intent): List<ComponentName> =
    chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)?.map { it as ComponentName }.orEmpty()

  @Suppress("DEPRECATION")
  private fun inner(chooser: Intent): Intent = chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!

  private fun assertChooserWithoutOwnApp(intent: Intent) {
    assertEquals("il selettore di Android, non l'ACTION_VIEW: ${intent.action}", Intent.ACTION_CHOOSER, intent.action)
    assertTrue("questa app è tolta dal selettore: ${excluded(intent)}", own in excluded(intent))
    assertFalse("l'altra app resta: ${excluded(intent)}", other in excluded(intent))
    val view = inner(intent)
    assertEquals(Intent.ACTION_VIEW, view.action)
    assertEquals(uri, view.data)
    assertEquals("application/pdf", view.type)
    assertTrue("col permesso di lettura", view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  @Test fun `apri con - il selettore senza questa app`() {
    opensPdf(own)
    opensPdf(other)
    val result = FluidOpenWith.openWith(app, uri, "application/pdf", "Quaderno.pdf")
    assertEquals(FluidOpenResult.Chooser, result)
    assertChooserWithoutOwnApp(started().single())
  }

  @Test fun `apri con senza altre app - l'avviso dell'app al posto del selettore`() {
    opensPdf(own)
    var notices = 0
    val result = FluidOpenWith.openWith(app, uri, "application/pdf", "Quaderno.pdf", onNoOtherApp = { notices++ })
    assertEquals(FluidOpenResult.NoOtherApp, result)
    assertEquals(1, notices)
    assertTrue("niente selettore vuoto", started().isEmpty())
    assertNull("l'avviso è quello dell'app, non il Toast", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `gli intent puri - l'ACTION_VIEW di prima e quello senza questa app`() {
    opensPdf(own)
    val view = FluidShareActions.defaultAppIntent(item)!!
    assertEquals(Intent.ACTION_VIEW, view.action)
    assertEquals("application/pdf", view.type)
    assertEquals(uri, view.clipData!!.getItemAt(0).uri)
    assertNull("solo questa app: nessun intent", FluidShareActions.defaultAppIntent(app, item))
    assertNull("nessun selettore vuoto", FluidOpenWith.chooserIntent(app, view))
    opensPdf(other)
    // Nessuna scelta «Sempre»: come sul telefono, Android risponde col suo selettore (Robolectric lo imita solo se glielo
    // si chiede; se no darebbe la prima candidata).
    shadowOf(app.packageManager).setShouldShowActivityChooser(true)
    val chooser = FluidShareActions.defaultAppIntent(app, item)
    assertNotNull(chooser)
    assertChooserWithoutOwnApp(chooser!!)
    assertEquals(listOf(other), FluidOpenWith.otherApps(app, view))
    assertEquals(listOf(own), FluidOpenWith.ownComponents(app, view))
    assertNull("un testo non ha un file", FluidShareActions.defaultAppIntent(app, FluidShareItem.text("ciao")))
  }

  @Test fun `F8p30b - la notifica dell'avviso, col nome del file e senza`() {
    val withName = FluidOpenWith.noOtherAppNotification(detail = "Quaderno.pdf")
    assertEquals(FluidOpenWith.NoOtherAppNotificationId, withName.id)
    assertEquals("Quaderno.pdf", withName.title)
    assertEquals("Nessun'altra app apre questo file", withName.message)
    assertEquals(dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone.Info, withName.tone)
    val plain = FluidOpenWith.noOtherAppNotification("Nessun'altra app riceve questi file")
    assertEquals("", plain.title)
    assertEquals("Nessun'altra app riceve questi file", plain.message)
  }

  @Test fun `F8p30b - il Condividi toglie le attivita' di questa app con la stessa regola`() {
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(own)
    pm.addIntentFilterForActivity(own, IntentFilter(Intent.ACTION_SEND).apply {
      addCategory(Intent.CATEGORY_DEFAULT)
      addDataType("application/pdf")
    })
    val chooser = FluidShareIntents.chooser(app, item)
    assertEquals(listOf(own), excluded(chooser))
    assertEquals(FluidOpenWith.ownComponents(app, FluidShareIntents.send(item)), excluded(chooser))
  }
}
