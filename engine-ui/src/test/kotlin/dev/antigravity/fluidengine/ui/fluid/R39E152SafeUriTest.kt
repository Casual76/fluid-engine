package dev.antigravity.fluidengine.ui.fluid

import android.content.ActivityNotFoundException
import androidx.compose.ui.platform.UriHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * R39 · E-152 (Pampa Archive, F11.1) · La parte pura di «aprire un collegamento senza che l'app si chiuda»:
 * [FluidSafeUri.open] prende le eccezioni di `openUri` e dice se ce l'ha fatta; non prende mai un `Error`.
 *
 * Il tocco sulla riga, su «Sorgenti» e sul link del Markdown, con l'avviso che compare e le sue parole in italiano e in inglese
 * (le risorse della libreria si leggono solo nel sample), è in `:sample` (`R39E152SafeUriUiTest`, `R39E152OnOpenFailedUiTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39E152SafeUriTest {

  /** Un gestore che fa quello che fa Compose 1.11 su Android: nessuna app → `IllegalArgumentException` con la causa. */
  private class Refusing(private val failure: () -> Throwable) : UriHandler {
    val asked = mutableListOf<String>()
    override fun openUri(uri: String) {
      asked += uri
      throw failure()
    }
  }

  private class Accepting : UriHandler {
    val opened = mutableListOf<String>()
    override fun openUri(uri: String) {
      opened += uri
    }
  }

  @Test fun `un indirizzo che si apre torna vero e arriva al gestore intero`() {
    val handler = Accepting()
    assertTrue(FluidSafeUri.open(handler, "https://example.org/pagina?x=1#y"))
    assertEquals(listOf("https://example.org/pagina?x=1#y"), handler.opened)
  }

  @Test fun `nessuna app lo apre, Compose lo trasforma in IllegalArgumentException, torna falso`() {
    val handler = Refusing {
      IllegalArgumentException("Can't open 'git@github.com:esempio/progetto.git'.", ActivityNotFoundException("No Activity found"))
    }
    assertFalse(FluidSafeUri.open(handler, "git@github.com:esempio/progetto.git"))
    assertEquals(listOf("git@github.com:esempio/progetto.git"), handler.asked)
  }

  @Test fun `anche l'ActivityNotFoundException nuda torna falso`() {
    assertFalse(FluidSafeUri.open(Refusing { ActivityNotFoundException("No Activity found") }, "geo:0,0"))
  }

  @Test fun `il rifiuto di sistema e gli altri errori di esecuzione tornano falso`() {
    assertFalse(FluidSafeUri.open(Refusing { SecurityException("not exported") }, "content://esempio/x"))
    assertFalse(FluidSafeUri.open(Refusing { IllegalStateException("senza attivita'") }, "https://example.org"))
    assertFalse(FluidSafeUri.open(Refusing { UnsupportedOperationException() }, "tel:123"))
  }

  @Test fun `un Error non si prende mai, e' un guasto vero e non un indirizzo che non si apre`() {
    try {
      FluidSafeUri.open(Refusing { AssertionError("guasto") }, "https://example.org")
      fail("l'Error doveva passare")
    } catch (expected: AssertionError) {
      assertEquals("guasto", expected.message)
    }
  }

  @Test fun `l'avviso e' una notifica informativa senza titolo e con un identificativo fisso`() {
    val notice = FluidSafeUri.notification("Nessuna app apre questo collegamento")
    assertEquals(FluidSafeUri.NoticeId, notice.id)
    assertEquals("fluid-safe-uri:nessuna-app", notice.id)
    assertEquals("", notice.title)
    assertEquals("Nessuna app apre questo collegamento", notice.message)
    assertEquals(FluidNotificationTone.Info, notice.tone)
    assertTrue(notice.actions.isEmpty())
  }

  @Test fun `il Toast del ripiego dice le parole e non lancia`() {
    ShadowToast.reset()
    FluidSafeUri.showToast(RuntimeEnvironment.getApplication(), "Nessuna app apre questo collegamento")
    assertEquals("Nessuna app apre questo collegamento", ShadowToast.getTextOfLatestToast())
    assertEquals(1, ShadowToast.shownToastCount())
  }
}
