package dev.antigravity.fluidengine.viewer

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F8.30 · E-04 di Pampa Archive: «Apri con…» e «Condividi» di serie del menu del file del visore non mostrano mai l'app
 * stessa. L'app di prova apre i PDF e li riceve da una condivisione, come l'archivio; «com.altra.lettore» fa lo stesso.
 *
 * Sulla base (`192ed2c`) il selettore partiva senza `EXTRA_EXCLUDE_COMPONENTS`, e partiva anche quando nessun'altra app
 * apriva il file: le tre prove sono rosse lì (con le due funzioni rese `internal`, l'unica differenza per farle girare).
 * Le voci partono da un'attività, come nel visore (`LocalContext`): il menu del file non aggiunge `FLAG_ACTIVITY_NEW_TASK`.
 */
@RunWith(RobolectricTestRunner::class)
// F8.53: la prova legge le parole italiane di serie; Robolectric di serie è in en-US, dove ora sono inglesi.
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p30ViewerOpenWithTest {
  private val app: Application = RuntimeEnvironment.getApplication()
  private val activity: Activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }
  private val own get() = ComponentName(app.packageName, "dev.prova.archivio.VisorePdf")
  private val other = ComponentName("com.altra.lettore", "com.altra.lettore.LettorePdf")
  private val uri: Uri = Uri.parse("content://dev.prova.archivio.file/quaderno.pdf")
  private val file = FluidViewerFile(uri, "Quaderno.pdf", "application/pdf", sizeBytes = 120_000L)

  private fun handles(component: ComponentName, action: String) {
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(component)
    pm.addIntentFilterForActivity(component, IntentFilter(action).apply {
      addCategory(Intent.CATEGORY_DEFAULT)
      addDataType("application/pdf")
    })
  }

  private fun started(): List<Intent> = generateSequence { shadowOf(activity).nextStartedActivity }.toList()

  @Suppress("DEPRECATION")
  private fun excluded(chooser: Intent): List<ComponentName> =
    chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)?.map { it as ComponentName }.orEmpty()

  @Suppress("DEPRECATION")
  private fun inner(chooser: Intent): Intent = chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!

  @Test fun `apri con del visore - il selettore senza questa app`() {
    handles(own, Intent.ACTION_VIEW)
    handles(other, Intent.ACTION_VIEW)
    fluidOpenViewerFileWith(activity, file, uri)
    val chooser = started().single()
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    assertTrue("questa app è tolta: ${excluded(chooser)}", own in excluded(chooser))
    assertFalse("l'altra app resta", other in excluded(chooser))
    assertEquals(Intent.ACTION_VIEW, inner(chooser).action)
    assertEquals(uri, inner(chooser).data)
    assertTrue("col permesso di lettura", inner(chooser).flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  @Test fun `apri con del visore senza altre app - l'avviso e nessun selettore`() {
    handles(own, Intent.ACTION_VIEW)
    fluidOpenViewerFileWith(activity, file, uri)
    assertTrue("niente selettore vuoto: ${started().map { it.action }}", started().isEmpty())
    assertEquals("Nessun'altra app apre questo file", ShadowToast.getTextOfLatestToast())
  }

  @Test fun `condividi del visore - il selettore senza questa app`() {
    handles(own, Intent.ACTION_SEND)
    handles(other, Intent.ACTION_SEND)
    fluidShareViewerFile(activity, file, uri)
    val chooser = started().single()
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    assertTrue("questa app è tolta: ${excluded(chooser)}", own in excluded(chooser))
    assertFalse("l'altra app resta", other in excluded(chooser))
    assertEquals(Intent.ACTION_SEND, inner(chooser).action)
    assertTrue("col permesso di lettura", inner(chooser).flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }
}
