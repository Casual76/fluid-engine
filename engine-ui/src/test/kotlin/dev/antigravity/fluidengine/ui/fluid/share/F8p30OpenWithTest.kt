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
 * F8.30 · E-04 di Pampa Archive: «Apri nell'app predefinita» e «Apri con…» non riaprono mai l'app stessa.
 *
 * L'app di prova fa da visore dei PDF (un'attività sua con `ACTION_VIEW` su `application/pdf`), come l'archivio che ne è
 * il predefinito; un'altra app («com.altra.lettore») apre anch'essa i PDF. Sulla base (`192ed2c`) «Apri nell'app
 * predefinita» mandava l'`ACTION_VIEW` com'era: con l'app stessa come predefinita, Android riapriva l'app; senza altre
 * app, un intent a vuoto. Le prove della predefinita che è questa app, della scelta che non c'è, della sola app e di
 * nessuna app sono rosse sulla base.
 */
@RunWith(RobolectricTestRunner::class)
// F8.53 · Le parole di serie («Apri nell'app predefinita», l'avviso) seguono la lingua del telefono: le prove leggono
// l'italiano.
@Config(sdk = [35], qualifiers = "it")
class F8p30OpenWithTest {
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

  /** [component] è l'app scelta «Sempre» per i PDF. */
  private fun always(component: ComponentName) {
    @Suppress("DEPRECATION")
    app.packageManager.addPreferredActivity(pdfFilter(), IntentFilter.MATCH_CATEGORY_TYPE, arrayOf(own, other), component)
  }

  private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

  private fun openInDefault() = FluidShareActions.openInDefaultApp(app).onClick(item)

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

  @Test fun `la predefinita e' questa app - si apre il selettore senza di lei`() {
    opensPdf(own)
    opensPdf(other)
    always(own)
    openInDefault()
    val intents = started()
    assertEquals("un intent solo: ${intents.map { it.action }}", 1, intents.size)
    assertChooserWithoutOwnApp(intents.single())
  }

  @Test fun `nessuna scelta e questa app fra le candidate - il selettore senza di lei`() {
    opensPdf(own)
    opensPdf(other)
    shadowOf(app.packageManager).setShouldShowActivityChooser(true)
    openInDefault()
    val intents = started()
    assertEquals("un intent solo: ${intents.map { it.action }}", 1, intents.size)
    assertChooserWithoutOwnApp(intents.single())
  }

  @Test fun `solo questa app apre il file - nessun intent e l'avviso`() {
    opensPdf(own)
    openInDefault()
    assertEquals("niente intent a vuoto", emptyList<String?>(), started().map { it.action })
    assertEquals("Nessun'altra app apre questo file", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `nessuna app apre il file - nessun intent e l'avviso`() {
    openInDefault()
    assertEquals("niente intent a vuoto", emptyList<String?>(), started().map { it.action })
    assertEquals("Nessun'altra app apre questo file", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `la predefinita e' un'altra app - va da lei`() {
    opensPdf(own)
    opensPdf(other)
    always(other)
    openInDefault()
    val view = started().single()
    assertEquals(Intent.ACTION_VIEW, view.action)
    assertEquals(uri, view.data)
    assertTrue("col permesso di lettura", view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    val target = view.component ?: app.packageManager.resolveActivity(view, 0)?.activityInfo?.let { ComponentName(it.packageName, it.name) }
    assertEquals("l'app scelta «Sempre»", other, target)
  }

  @Test fun `questa app non apre il tipo - Android fa come sempre`() {
    opensPdf(other)
    openInDefault()
    val view = started().single()
    assertEquals("l'ACTION_VIEW com'era: l'app di serie, o Android chiede con «Sempre»", Intent.ACTION_VIEW, view.action)
    assertNull("nessuna app imposta", view.component)
    assertEquals(uri, view.data)
    assertNull("nessun avviso", ShadowToast.getTextOfLatestToast())
  }
}
