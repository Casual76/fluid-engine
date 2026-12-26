package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineConfigCache
import dev.antigravity.fluidengine.storage.EngineFirstUseStore
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import java.io.File
import java.io.IOException
import java.lang.reflect.Modifier
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · E-321 · Il file del tema (`fluid_engine.preferences_pb`) rovinato, o che non si legge per un istante. Ogni app che
 * raccoglie `EngineSettingsStore.settings` alla prima schermata si chiudeva **a ogni apertura** (Fluid Keyboard,
 * `Irr20Test`; confermato da Pampa Sounds). Né `settings` né `sharedAppearance` lanciano verso chi li raccoglie.
 *
 * Sta in `engine-account` perché qui c'è Robolectric e la sorgente vera dell'aspetto comune.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395E321SettingsTest {
  @get:Rule val tmp = TemporaryFolder()
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val file get() = File(app.filesDir, "datastore/fluid_engine.preferences_pb")
  private val garbage = byteArrayOf(0x0a, 7, 0x0a) // dice di essere lungo 7 byte e ne ha uno

  @Before @After fun aNewProcess() {
    forgetEngineStore()
    DataStoreAccountCache::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    PampaAccount.configure(AccountClientConfig())
    EngineSharedAppearance.reset()
    app.getSharedPreferences("fluid_engine_settings_hint", Context.MODE_PRIVATE).edit().clear().commit()
  }

  /** Il deposito del tema è uno per processo: qui si dimentica, come in un processo nuovo. */
  private fun forgetEngineStore() {
    for (field in Class.forName("dev.antigravity.fluidengine.storage.EngineStoreKt").declaredFields) {
      if (!Modifier.isStatic(field.modifiers)) continue
      field.isAccessible = true
      val value = field.get(null) ?: continue
      if (value is androidx.datastore.core.DataStore<*>) field.set(null, null)
      if (value is kotlin.properties.ReadOnlyProperty<*, *>) {
        value.javaClass.declaredFields.firstOrNull { it.name == "INSTANCE" }?.apply { isAccessible = true }?.set(value, null)
      }
    }
  }

  /** I byte di un file del tema buono, con [mode]. */
  private fun healthy(mode: ThemeMode): ByteArray = runBlocking {
    val other = File(tmp.newFolder(), "altro.preferences_pb")
    val job = SupervisorJob()
    PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { other }
      .edit { it[stringPreferencesKey("theme_mode")] = mode.name }
    job.cancelAndJoin()
    other.readBytes()
  }

  private fun store() = EngineSettingsStore(app, null)

  @Test fun `settings - col file rovinato dà un valore, mette il file accanto e si riscrive`() = runBlocking {
    file.parentFile!!.mkdirs()
    file.writeBytes(garbage)
    val store = store()
    assertEquals(EngineSettings(), withTimeout(10_000) { store.settings.first() })
    val aside = file.parentFile!!.listFiles { f -> f.name.startsWith("fluid_engine.preferences_pb.rovinato-") }!!.single()
    assertArrayEquals(garbage, aside.readBytes())
    store.setThemeMode(ThemeMode.DARK)
    assertEquals(ThemeMode.DARK, store.settings.first().themeMode)
    assertNull(EngineConfigCache(app).cached.first())
    assertNull(EngineFirstUseStore(app).read("welcome"))
  }

  @Test fun `settings - col file rovinato riparte dall'ultimo tema buono`() = runBlocking {
    app.getSharedPreferences("fluid_engine_settings_hint", Context.MODE_PRIVATE).edit()
      .putInt("v", 1).putString("themeMode", ThemeMode.DARK.name).putBoolean("hapticsEnabled", false).commit()
    file.parentFile!!.mkdirs()
    file.writeBytes(garbage)
    val store = store()
    val shown = withTimeout(10_000) { store.settings.first() }
    assertEquals(ThemeMode.DARK, shown.themeMode)
    assertEquals(false, shown.hapticsEnabled)
    assertEquals(ThemeMode.DARK, withTimeout(10_000) { store.ownSettings.first() }.themeMode)
  }

  @Test fun `settings - un errore del disco non esce, e al ritorno del file torna il tema`() = runBlocking {
    // Al posto del file c'è una cartella: c'è, e non si legge.
    assertEquals(true, File(file, "dentro").mkdirs())
    val store = store()
    assertEquals("intanto un valore c'è", EngineSettings(), withTimeout(10_000) { store.settings.first() })
    assertNull(withTimeout(10_000) { EngineConfigCache(app).cached.first() })
    file.deleteRecursively()
    file.writeBytes(healthy(ThemeMode.DARK))
    assertEquals(ThemeMode.DARK, withTimeout(20_000) { store.settings.first { it.themeMode == ThemeMode.DARK } }.themeMode)
  }

  /** E-318 · DataStore rilegge il file a ogni scrittura: se in quel momento il disco inciampa, legge «vuoto». */
  @Test fun `una scelta salvata mentre il disco inciampa non riporta il resto a quello di serie`() = runBlocking {
    file.parentFile!!.mkdirs()
    file.writeBytes(healthy(ThemeMode.DARK))
    val store = store()
    assertEquals(ThemeMode.DARK, withTimeout(10_000) { store.settings.first { it.themeMode == ThemeMode.DARK } }.themeMode)
    val folder = file.parentFile!!
    val kept = File(folder.parentFile, "tenuta")
    fun recover() {
      if (!kept.exists()) return
      assertEquals(true, folder.delete())
      Files.move(kept.toPath(), folder.toPath())
    }
    // Un file al posto della cartella: il file del tema c'è, e chi lo cerca non lo sa dire.
    Files.move(folder.toPath(), kept.toPath())
    assertEquals(true, folder.createNewFile())
    val e = runCatching { store.update { recover(); it.copy(hapticsEnabled = false) } }.exceptionOrNull()
    recover()
    assertEquals("chi salva sa che non è riuscito: $e", true, e is IOException)
    forgetEngineStore()
    assertArrayEquals("il file è quello di prima", healthy(ThemeMode.DARK), file.readBytes())
  }

  @Test fun `sharedAppearance - con la copia dell'account rovinata non lancia e risponde`() = runBlocking {
    File(app.filesDir, "datastore").mkdirs()
    File(app.filesDir, "datastore/pampa_account.preferences_pb").writeBytes(garbage)
    val store = EngineSettingsStore(app) // la sorgente vera, `PampaSharedAppearance`
    assertNull("senza Store non c'è un aspetto comune", withTimeout(10_000) { store.sharedAppearance.first() })
    assertEquals(EngineSettings(), withTimeout(10_000) { store.settings.first() })
  }

  @Test fun `sharedAppearance - un errore del disco nella sorgente non esce, e si riprova`() =
    aSourceThatFailsOnce(IOException("il disco non risponde"))

  @Test fun `sharedAppearance - una sorgente rovinata non esce, e si riprova`() = aSourceThatFailsOnce(CorruptionException("rovinato"))

  // Una prova per errore: il file del tema si apre una volta sola per processo, e ogni prova ha la sua cartella.
  private fun aSourceThatFailsOnce(error: IOException) = runBlocking {
    var reads = 0
    val source = object : EngineSharedAppearance {
      override fun layer(context: Context): Flow<EngineAppearanceLayer?> = flow {
        if (reads++ == 0) throw error
        emit(EngineAppearanceLayer(themeMode = ThemeMode.DARK))
      }
      override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) = Unit
    }
    val store = EngineSettingsStore(app, source)
    assertNull("intanto: niente aspetto comune", withTimeout(10_000) { store.sharedAppearance.first() })
    assertEquals(ThemeMode.DARK, withTimeout(20_000) { store.sharedAppearance.first { it != null } }!!.themeMode)
    reads = 0
    assertEquals(ThemeMode.DARK, withTimeout(20_000) { store.settings.first { it.themeMode == ThemeMode.DARK } }.themeMode)
  }
}
