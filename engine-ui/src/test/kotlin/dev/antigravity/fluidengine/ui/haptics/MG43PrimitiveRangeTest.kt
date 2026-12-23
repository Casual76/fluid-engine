package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSystemVibrator

/** Un vibratore che dice di si' a ogni primitiva, anche a quelle che la sua versione di Android non conosce. */
@Implements(className = "android.os.SystemVibrator", isInAndroidSdk = false)
class YesToEverythingVibrator : ShadowSystemVibrator() {
  @Implementation
  fun arePrimitivesSupported(vararg ids: Int): BooleanArray = BooleanArray(ids.size) { true }
}

/**
 * MG-43 (MyCloud Gallery) · Su Android 11 `LOW_TICK` (8) non esiste ancora: arriva con Android 12. Un telefono puo' darla
 * per buona lo stesso, e `addPrimitive(8)` lancia: l'app si chiudeva alla prima vibrazione che la usa. Qui la composizione e'
 * quella vera di Android 11 e di Android 12, di finto c'e' solo la risposta del vibratore.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], shadows = [YesToEverythingVibrator::class])
class MG43PrimitiveRangeTest {
  private val constants = mutableListOf<HapticFeedbackType>()
  private val port = AndroidHapticPort(
    RuntimeEnvironment.getApplication(),
    object : HapticFeedback {
      override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        constants += hapticFeedbackType
      }
    },
  )
  private var now = 0L
  private val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })

  private fun play(event: FluidHapticEvent) {
    now += 1_000
    haptics.play(event)
  }

  @Test fun android11NonHaLowTickMaTieneLeAltre() {
    assertEquals(
      FluidHapticPatterns.primitivesUsed.toSet() - HapticPrimitive.LOW_TICK,
      port.supportedPrimitives(FluidHapticPatterns.primitivesUsed),
    )
  }

  @Test fun nessunEventoChiudeLAppSuAndroid11() {
    val broken = FluidHapticEvent.entries.mapNotNull { event ->
      runCatching { play(event) }.exceptionOrNull()?.let { "$event: ${it.message}" }
    }
    assertEquals("eventi che lanciano", emptyList<String>(), broken)
  }

  @Test fun ilTickDiAndroid11SuonaLaCostanteDiSistema() {
    play(FluidHapticEvent.Tick)
    assertEquals(listOf(FluidHapticPatterns.fallback(FluidHapticEvent.Tick)), constants)
    // Chi non usa LOW_TICK resta una composizione.
    assertTrue(haptics.usesComposition(FluidHapticEvent.KeyTap))
    assertFalse(haptics.usesComposition(FluidHapticEvent.Tick))
  }

  @Test fun unaPrimitivaSconosciutaNonLanciaETornaFalso() {
    assertFalse(port.vibrate(listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 1f)), attention = false))
    // Vale anche per una composizione vuota, che Android rifiuta.
    assertFalse(port.vibrate(emptyList(), attention = false))
  }

  @Test fun soloSottoAndroid12SiToglieLowTick() {
    val all = HapticPrimitive.all.toIntArray()
    assertEquals(HapticPrimitive.all - HapticPrimitive.LOW_TICK, hapticPrimitivesKnownTo(30, all).toList())
    for (sdk in listOf(31, 33, 35, 36)) assertEquals("Android $sdk", HapticPrimitive.all, hapticPrimitivesKnownTo(sdk, all).toList())
  }

  // Qui il vibratore finto non risponde (Android 12 chiede altrove): conta che la composizione vera accetti LOW_TICK e parta.
  @Config(sdk = [31])
  @Test fun daAndroid12LowTickParteComePrima() {
    assertTrue(port.vibrate(listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 1f)), attention = false))
    for (event in FluidHapticEvent.entries - FluidHapticPatterns.platformOnly) {
      assertTrue("$event", port.vibrate(FluidHapticPatterns.composition(event), attention = false))
    }
  }
}
