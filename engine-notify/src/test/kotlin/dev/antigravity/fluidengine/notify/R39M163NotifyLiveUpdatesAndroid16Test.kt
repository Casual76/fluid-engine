package dev.antigravity.fluidengine.notify

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02), terzo punto, su Android 16 vero (sdk 36, JDK 21 come `FluidNotifyAndroid16Test`: il
 * nome con «Android16» fa saltare la prova dove non c'è un JDK 21, vedi `engine-notify/build.gradle`). Di serie la riga «Live
 * Update» delle impostazioni e il controllo «live» di «Le notifiche non arrivano?» ci sono; con `usesLiveUpdates = false` il
 * centro dice che i Live Update non ci sono, e non compaiono né l'una né l'altro.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "it")
class R39M163NotifyLiveUpdatesAndroid16Test {
  private lateinit var app: Application

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun hasLiveCheck(notify: FluidNotify): Boolean = notify.center.health.value.checks.any { it.id == "live" }

  @Test
  fun `di serie su Android 16 la riga e il controllo dei Live Update ci sono`() {
    val notify = FluidNotify.install(app, FluidNotifyConfig())
    notify.center.refresh()
    assertTrue("usesLiveUpdates vale true di serie", notify.config.usesLiveUpdates)
    assertTrue(notify.center.settings.value.live.supported)
    assertTrue("il controllo «live» della salute", hasLiveCheck(notify))
  }

  @Test
  fun `con usesLiveUpdates falso niente riga e niente controllo`() {
    val notify = FluidNotify.install(app, FluidNotifyConfig(usesLiveUpdates = false))
    notify.center.refresh()
    assertFalse(notify.config.usesLiveUpdates)
    assertFalse("la pagina mostra la riga solo se i Live Update sono supportati", notify.center.settings.value.live.supported)
    assertFalse("nemmeno allowed", notify.center.settings.value.live.allowed)
    assertFalse("niente controllo «live» in «Le notifiche non arrivano?»", hasLiveCheck(notify))
  }
}
