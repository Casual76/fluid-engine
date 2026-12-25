package dev.antigravity.fluidglass.unione

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidglass.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Chi ha la 2.0.0 pubblica aggiorna senza accorgersi che l'app e' un'altra: la stessa icona al suo posto, e l'aspetto che aveva scelto. */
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

  /** Le chiavi e il file sono quelli scritti dalla 2.0.0 (`EngineStore.kt` al suo tag). */
  @Test fun `l'aspetto scelto nella 2 punto 0 resta`() = runBlocking {
    val job = Job(); val old = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { context.preferencesDataStoreFile("fluid_engine") }
    old.edit { it[stringPreferencesKey("theme_mode")] = "DARK"; it[booleanPreferencesKey("amoled_enabled")] = true; it[booleanPreferencesKey("haptics_enabled")] = false }
    job.cancelAndJoin()
    val now = EngineSettingsStore(context).settings.first()
    assertEquals("DARK", now.themeMode.name); assertTrue(now.amoledEnabled); assertFalse(now.hapticsEnabled)
  }
}
