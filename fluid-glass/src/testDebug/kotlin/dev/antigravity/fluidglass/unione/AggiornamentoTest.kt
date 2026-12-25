package dev.antigravity.fluidglass.unione

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidglass.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Chi ha la 2.0.0 pubblica aggiorna e trova l'icona dov'era. Altro da tenere non c'e': la 2.0.0 salvava solo le forme disegnate nel Playground, che qui non c'e' piu'. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AggiornamentoTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test fun `l'app si apre col nome della 2 punto 0, e una volta sola`() {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
    @Suppress("DEPRECATION") val doors = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL).map { it.activityInfo }
    // Il nome letto dal manifesto della 2.0.0 pubblicata (versionCode 12).
    assertEquals(listOf("dev.antigravity.fluidengine.sample.GalleryActivity"), doors.map { it.name })
    assertEquals(MainActivity::class.java.name, doors.single().targetActivity)
  }
}
