package dev.antigravity.fluidengine.viewer.archive

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import org.junit.Assert.assertEquals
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
 * F8.30 · E-04 di Pampa Archive, nell'archivio: «Apri con…» di una voce (o dell'archivio intero) non mostra l'app stessa,
 * e se nessun'altra app apre il file lo dice la pagina («Nessun'altra app apre questo file»), senza selettore vuoto.
 * L'indirizzo è già quello del `FileProvider` dell'archivio (che sul JVM di Windows non trova le sue radici).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p30ArchiveOpenWithTest {
  private val app: Application = RuntimeEnvironment.getApplication()
  private val own get() = ComponentName(app.packageName, "dev.prova.archivio.ApriZip")
  private val other = ComponentName("com.altra.zip", "com.altra.zip.Apri")
  private val uri: Uri = Uri.parse("content://dev.prova.fluidviewer.archive/voce/progetto.zip")

  private fun opensZip(component: ComponentName) {
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(component)
    pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply {
      addCategory(Intent.CATEGORY_DEFAULT)
      addDataType("application/zip")
    })
  }

  private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

  @Test fun `apri con dell'archivio - il selettore senza questa app`() {
    opensZip(own)
    opensZip(other)
    assertNull("nessun problema", archiveOpenWith(app, uri, "application/zip", "Apri con…"))
    val chooser = started().single()
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    @Suppress("DEPRECATION")
    val excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)?.map { it as ComponentName }.orEmpty()
    assertTrue("questa app è tolta: $excluded", own in excluded)
  }

  @Test fun `apri con dell'archivio senza altre app - l'avviso della pagina`() {
    opensZip(own)
    assertEquals(ArchiveProblem.NoApp, archiveOpenWith(app, uri, "application/zip", "Apri con…"))
    assertTrue("niente selettore vuoto", started().isEmpty())
    assertNull("l'avviso è quello della pagina, non un Toast", ShadowToast.getTextOfLatestToast())
    assertEquals("Nessun'altra app apre questo file", FluidArchiveStrings().noApp)
  }
}
