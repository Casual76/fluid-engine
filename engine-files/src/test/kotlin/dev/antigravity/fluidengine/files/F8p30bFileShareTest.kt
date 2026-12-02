package dev.antigravity.fluidengine.files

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
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * F8.30b · «Condividi» di serie di [FluidFileBrowser] (uno o più file scelti) non mostra mai l'app stessa, con la regola
 * di `FluidOpenWith`: le attività dell'app che ricevono una condivisione sono tolte dal foglio di Android
 * (`EXTRA_EXCLUDE_COMPONENTS`), e se nessun'altra app riceve i file non si apre un foglio vuoto.
 *
 * L'app di prova riceve i file (come l'archivio, che li salva), e «com.altra.chat» pure. Sulla base (F8.30, albero
 * `72a839e`) il foglio partiva senza esclusioni, e partiva anche quando solo l'app stessa riceveva i file: le tre prove
 * sono rosse lì.
 */
@RunWith(RobolectricTestRunner::class)
// F8.53: l'avviso di serie segue la lingua delle risorse; la prova legge quello italiano.
@Config(sdk = [35], qualifiers = "it")
class F8p30bFileShareTest {
  private val app: Application = RuntimeEnvironment.getApplication()
  private val own get() = ComponentName(app.packageName, "dev.prova.archivio.SalvaNellArchivio")
  private val other = ComponentName("com.altra.chat", "com.altra.chat.Manda")

  private val items = listOf(
    FluidFileItem("a", "Fattura.pdf", mimeType = "application/pdf", uri = Uri.parse("content://dev.prova.archivio.file/fattura.pdf")),
    FluidFileItem("b", "Ricevuta.pdf", mimeType = "application/pdf", uri = Uri.parse("content://dev.prova.archivio.file/ricevuta.pdf")),
  )

  /** [component] riceve una condivisione di uno e di più file, di ogni tipo. */
  private fun receives(component: ComponentName) {
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(component)
    for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
      pm.addIntentFilterForActivity(component, IntentFilter(action).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("*/*")
      })
    }
  }

  private fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()

  @Suppress("DEPRECATION")
  private fun excluded(chooser: Intent): List<ComponentName> =
    chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)?.map { it as ComponentName }.orEmpty()

  @Suppress("DEPRECATION")
  private fun inner(chooser: Intent): Intent = chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!

  @Test fun `condividi due file - il foglio senza questa app`() {
    receives(own)
    receives(other)
    shareItems(app, items)
    val chooser = started().single()
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    assertTrue("questa app è tolta: ${excluded(chooser)}", own in excluded(chooser))
    assertFalse("l'altra app resta", other in excluded(chooser))
    val send = inner(chooser)
    assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
    assertEquals("tutti e due i file nel ClipData", 2, send.clipData!!.itemCount)
    assertTrue("col permesso di lettura", send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
  }

  @Test fun `condividi un file - il foglio senza questa app, col suo tipo`() {
    receives(own)
    receives(other)
    shareItems(app, items.take(1))
    val chooser = started().single()
    assertTrue("questa app è tolta: ${excluded(chooser)}", own in excluded(chooser))
    val send = inner(chooser)
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("application/pdf", send.type)
  }

  @Test fun `nessun'altra app riceve i file - nessun foglio e l'avviso`() {
    receives(own)
    shareItems(app, items)
    assertTrue("niente foglio vuoto: ${started().map { it.action }}", started().isEmpty())
    assertEquals("Nessun'altra app riceve questi file", ShadowToast.getTextOfLatestToast())
  }
}
