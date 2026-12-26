package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * R39.5 · E-321 · Il lavoro d'avvio della diagnostica scrive la sua coda. Col telefono pieno la scrittura falliva, e
 * l'errore, senza nessuno che lo raccogliesse, chiudeva l'app a ogni apertura: proprio chi deve raccontare i crash.
 */
@RunWith(RobolectricTestRunner::class)
class R395DiagnosticsDiskTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val directory = File(context.cacheDir, "diagnostica-r395")

  @After fun tearDown() {
    FluidDiagnostics.resetForTesting()
    directory.deleteRecursively()
  }

  @Test fun `una coda che non si scrive non chiude l'app`() {
    directory.deleteRecursively()
    directory.writeText("qui non si può fare una cartella: ogni scrittura della coda fallisce")
    val diagnostics = FluidDiagnostics.create(
      context,
      FluidDiagnosticsConfig(appName = "Prova", endpoint = null, crashes = false, systemExits = false, frames = false),
      transport = { _, _ -> 200 },
      clock = { 1_795_702_800_000L },
      io = Dispatchers.IO,
      directory = directory,
    )
    val escaped = AtomicReference<Throwable?>()
    val before = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, error -> escaped.compareAndSet(null, error) }
    try {
      val tried = CountDownLatch(1)
      diagnostics.launchBackground {
        try {
          diagnostics.queue.append(FluidDiagnosticsRecord.crash(diagnostics.source, 1L, FluidCrash.describe(IllegalStateException(), mainThread = true)))
        } finally {
          tried.countDown() // da qui l'errore, se nessuno lo raccoglie, esce subito
        }
      }
      assertTrue(tried.await(10, TimeUnit.SECONDS))
      val until = System.nanoTime() + 2_000_000_000L
      while (escaped.get() == null && System.nanoTime() < until) Thread.sleep(20)
      assertNull("l'errore è uscito: Android chiude l'app", escaped.get())
      // E i lavori dopo partono ancora.
      val after = CountDownLatch(1)
      diagnostics.launchBackground { after.countDown() }
      assertTrue(after.await(10, TimeUnit.SECONDS))
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(before)
    }
  }
}
