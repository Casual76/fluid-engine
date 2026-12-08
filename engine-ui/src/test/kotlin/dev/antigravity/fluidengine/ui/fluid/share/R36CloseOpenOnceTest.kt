package dev.antigravity.fluidengine.ui.fluid.share

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R36 · CV-03b · «Apri nell'app predefinita» risolve l'intent **una volta**: la stessa risoluzione decide se chiamare
 * l'hook `onBeforeExternalLaunch` e cosa far partire (prima si risolveva due volte, e fra le due risposte poteva cambiare
 * qualcosa). Lo stesso per il ripiego sul selettore. Le letture del `PackageManager` si contano su un `Context` che le
 * registra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it")
class R36CloseOpenOnceTest {

  /** Conta le letture del `PackageManager` e registra gli avvii; se [refuseView], l'`ACTION_VIEW` è rifiutato. */
  private class CountingContext(
    base: Context,
    private val events: MutableList<String>,
    private val refuseView: Boolean = false,
  ) : ContextWrapper(base) {
    var packageManagerReads = 0
    val started = mutableListOf<Intent>()

    override fun getPackageManager(): PackageManager {
      packageManagerReads++
      return super.getPackageManager()
    }

    override fun startActivity(intent: Intent) {
      events += "start:${intent.action}"
      started += intent
      if (refuseView && intent.action == Intent.ACTION_VIEW) throw SecurityException("permesso sull'indirizzo")
    }
  }

  private val app: Application get() = RuntimeEnvironment.getApplication()
  private val uri = Uri.parse("content://dev.prova.file/documento.pdf")
  private val item get() = FluidShareItem.file(uri, "documento.pdf", "application/pdf")

  private fun installPdfReader() {
    val other = ComponentName("com.altra.lettore", "com.altra.lettore.PdfActivity")
    val pm = shadowOf(app.packageManager)
    pm.addActivityIfNotPresent(other)
    pm.addIntentFilterForActivity(
      other,
      IntentFilter(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("application/pdf")
      },
    )
  }

  /** Quante letture del `PackageManager` costa una risoluzione di [resolve], su un contesto nuovo. */
  private fun readsOf(resolve: (Context) -> Unit): Int {
    val ctx = CountingContext(app, mutableListOf())
    resolve(ctx)
    return ctx.packageManagerReads
  }

  @Test
  fun `CV-03b l'azione del foglio risolve una volta e lancia l'intent risolto subito dopo l'hook`() {
    installPdfReader()
    val view = FluidOpenWith.viewIntent(uri, item.mimeType, item.title)
    val oneResolution = readsOf { FluidOpenWith.defaultAppIntent(it, view, item.title) }
    val events = mutableListOf<String>()
    val ctx = CountingContext(app, events)
    val action = FluidShareActions.openInDefaultApp(context = ctx, onNoOtherApp = { events += "nessuna" })

    ctx.packageManagerReads = 0
    withFluidShareExternalLaunchHook({ events += "before" }) { action.onClick(item) }

    assertEquals(listOf("before", "start:${Intent.ACTION_VIEW}"), events)
    assertEquals("una sola risoluzione del PackageManager", oneResolution, ctx.packageManagerReads)
    val resolved = FluidOpenWith.defaultAppIntent(app, view, item.title)
    assertNotNull(resolved)
    val started = ctx.started.single()
    assertTrue("parte l'intent risolto: $started", resolved!!.filterEquals(started))
    assertEquals(resolved.component, started.component)
  }

  @Test
  fun `CV-03b il ripiego sul selettore risolve anche lui una volta`() {
    installPdfReader()
    val view = FluidOpenWith.viewIntent(uri, item.mimeType, item.title)
    val oneDefault = readsOf { FluidOpenWith.defaultAppIntent(it, view, item.title) }
    val oneChooser = readsOf { FluidOpenWith.chooserIntent(it, view, item.title) }
    val events = mutableListOf<String>()
    val ctx = CountingContext(app, events, refuseView = true)
    val action = FluidShareActions.openInDefaultApp(context = ctx, onNoOtherApp = { events += "nessuna" })

    ctx.packageManagerReads = 0
    withFluidShareExternalLaunchHook({ events += "before" }) { action.onClick(item) }

    assertEquals(
      listOf("before", "start:${Intent.ACTION_VIEW}", "before", "start:${Intent.ACTION_CHOOSER}"),
      events,
    )
    assertEquals("una risoluzione per l'app predefinita e una per il selettore", oneDefault + oneChooser, ctx.packageManagerReads)
  }

  @Test
  fun `CV-03b senza un'altra app niente hook, niente avvio e una sola lettura`() {
    val view = FluidOpenWith.viewIntent(uri, item.mimeType, item.title)
    val oneResolution = readsOf { FluidOpenWith.defaultAppIntent(it, view, item.title) }
    val events = mutableListOf<String>()
    val ctx = CountingContext(app, events)
    val action = FluidShareActions.openInDefaultApp(context = ctx, onNoOtherApp = { events += "nessuna" })

    ctx.packageManagerReads = 0
    withFluidShareExternalLaunchHook({ events += "before" }) { action.onClick(item) }

    assertEquals(listOf("nessuna"), events)
    assertEquals(oneResolution, ctx.packageManagerReads)
  }
}
