package dev.antigravity.fluidengine.aiui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.40, M-14 (richiesta di Pampa Mail, notata anche da Pampa Archive): il microfono lo dichiara chi usa la voce.
 *
 * Il manifesto unito delle prove di questo modulo porta quelli di tutte le sue dipendenze (engine-ai, engine-ui,
 * engine-foundation, ...): e' quello che riceve un'app che include l'IA, il ponte o «Chiedi ad Aria». Fino alla R14
 * `engine-ai` dichiarava RECORD_AUDIO e ogni app lo riceveva, anche senza voce.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p40VoicePermissionTest {

  @Test
  fun `l'IA e la sua interfaccia non portano il microfono nel manifesto unito`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val requested = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
      .requestedPermissions.orEmpty().toList()
    // Il manifesto letto e' davvero quello unito: VIBRATE arriva da engine-ui, una dipendenza.
    assertTrue("manca VIBRATE di engine-ui: non e' il manifesto unito ($requested)", Manifest.permission.VIBRATE in requested)
    assertFalse("RECORD_AUDIO arriva ancora con l'IA: $requested", Manifest.permission.RECORD_AUDIO in requested)
  }
}
