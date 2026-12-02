package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSettingsStore
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.72 (K-09.3 della Fluid Keyboard) · `EngineSettingsStore` non costa niente da costruire: non cerca la sorgente
 * dell'aspetto comune e non la avvia (con `engine-account`, il cliente di Pampa Store); lo fa la prima volta che si
 * raccolgono le impostazioni, fuori dal filo di chi raccoglie. E il tema comune arriva come prima.
 *
 * Sta in `engine-account` perché qui `ServiceLoader` trova la sorgente vera (`PampaSharedAppearance`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p72SettingsStartupTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @After fun reset() {
    EngineSharedAppearance.reset()
    PampaAccount.configure(AccountClientConfig())
  }

  /** Una sorgente che dice da quale filo è stata avviata. */
  private class Recording(private val layer: EngineAppearanceLayer?) : EngineSharedAppearance {
    val starts = CopyOnWriteArrayList<Thread>()
    override fun layer(context: Context): Flow<EngineAppearanceLayer?> {
      starts += Thread.currentThread()
      return flowOf(layer)
    }
    override suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?) = Unit
  }

  /** Il cliente di Pampa Store di questo processo, se è già partito (letto per riflessione: non c'è un'API per saperlo). */
  private fun pampaClient(): Any? =
    PampaAccount::class.java.getDeclaredField("client").apply { isAccessible = true }.get(PampaAccount)

  @Test fun ilCostruttoreNonAvviaLaSorgente() {
    val source = Recording(EngineAppearanceLayer(themeMode = ThemeMode.DARK))
    EngineSharedAppearance.install(source)
    EngineSettingsStore(app)
    assertTrue("il costruttore ha avviato la sorgente", source.starts.isEmpty())
  }

  @Test fun laSorgenteSiAvviaFuoriDalFiloDiChiRaccoglieEUnaVoltaSola() = runBlocking {
    val source = Recording(EngineAppearanceLayer(themeMode = ThemeMode.DARK))
    EngineSharedAppearance.install(source)
    val store = EngineSettingsStore(app)
    // Il tema comune arriva come prima.
    assertEquals(ThemeMode.DARK, store.settings.first().themeMode)
    assertEquals(1, source.starts.size)
    assertNotSame("avviata sul filo di chi raccoglie", Thread.currentThread(), source.starts.single())
    store.settings.first()
    store.sharedAppearance.first()
    assertEquals("avviata due volte", 1, source.starts.size)
  }

  @Test fun laSorgenteSiCercaQuandoServeNonQuandoSiCostruisce() = runBlocking {
    val early = Recording(EngineAppearanceLayer(themeMode = ThemeMode.LIGHT))
    val late = Recording(EngineAppearanceLayer(themeMode = ThemeMode.DARK))
    EngineSharedAppearance.install(early)
    val store = EngineSettingsStore(app)
    EngineSharedAppearance.install(late)
    assertEquals(ThemeMode.DARK, store.settings.first().themeMode)
    assertTrue(early.starts.isEmpty())
  }

  @Test fun costruireLoStoreNonFaPartireIlClienteDiPampaStore() {
    // La sorgente vera, trovata con ServiceLoader: con engine-account è PampaSharedAppearance.
    EngineSharedAppearance.reset()
    assertSame(PampaSharedAppearance::class.java, EngineSharedAppearance.current()?.javaClass)
    PampaAccount.configure(AccountClientConfig())
    EngineSettingsStore(app)
    assertNull("il costruttore ha fatto partire il cliente dello Store", pampaClient())
  }

  @Test fun conLaSorgenteVeraIlTemaDelloStoreArrivaComePrima() = runBlocking {
    val config = AccountClientConfig(storePackage = "store.production", devStorePackage = "store.development", devBuild = false)
    // Un accento che solo questo Store finto dice: le impostazioni dell'app e la copia locale delle prove di prima (lo
    // stesso DataStore per tutto il processo) non lo possono avere.
    val store = F8p72CountingStore.install(app, config.storePackage, mode = "dark", accent = "#0a0b0c")
    PampaAccount.configure(config)
    EngineSharedAppearance.reset()
    val settings = EngineSettingsStore(app)
    // Questa passa uguale sulla base e dopo: il tema dello Store arriva, con la sorgente trovata da sé.
    val first = withTimeout(10_000) { settings.settings.first { it.customAccentName == "#0a0b0c" } }
    assertEquals(ThemeMode.DARK, first.themeMode)
    assertTrue("lo Store non è stato interrogato", store.count(AccountProtocol.METHOD_APPEARANCE) >= 1)
  }
}
