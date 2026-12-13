// I numeri attesi vengono da `shape` e `follow` di voiceDriver.ts (Voice Glow, Libraries.dev, commit
// 9194b0e215390773abbc753da506b35a081ad501, Copyright (c) 2026 Jakub Antalik, MIT: LICENSES/LibrariesDev-VoiceGlow.md),
// eseguite con node sul segnale qui sotto e sul passo del ciclo `frame` dell'originale (dt limitato a 50 ms).
package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.floor
import kotlin.math.sin

/**
 * K-12 · L'inviluppo del fascio della tastiera contro l'originale: un segnale che respira con pause, fotogrammi a 60 e a
 * 30 Hz e uno da 100 ms. Tre casi: il livello già normalizzato coi valori di serie; l'audio analizzato (l'originale fa
 * RMS × 5 × 3,1, qui `sensitivity` 15,5 sullo stesso RMS); soglia, attacco e rilascio scelti dall'app.
 */
class K12VoiceGlowEnvelopeTest {
  private fun signal(n: Int): Double = if (floor(n / 25.0).toInt() % 4 == 3) 0.0 else .5 + .45 * sin(n * .11)
  private fun step(n: Int): Double = if (n == 100) .1 else if (n % 17 == 0) 1.0 / 30 else 1.0 / 60

  private fun run(style: FluidVoiceGlowStyle, input: (Int) -> Float, level: FloatArray, energy: FloatArray, band: FloatArray?) {
    val spec = VoiceGlowSpec(style, true)
    val m = VoiceGlowMotion()
    var k = 0
    for (n in 1..240) {
      m.step(step(n), input(n), spec)
      if (n % 20 != 0) continue
      assertEquals("livello al fotogramma $n", level[k], m.level, 2e-5f)
      assertEquals("energia al fotogramma $n", energy[k], m.energy, 2e-5f)
      if (band != null) assertEquals("banda al fotogramma $n", band[k], m.bands[1], 2e-5f)
      k++
    }
  }

  @Test fun normalizedLevelWithTheDefaults() = run(
    FluidVoiceGlowStyle(), { signal(it).toFloat() },
    floatArrayOf(0.6387214f, 0.6751817f, 0.6550196f, 0.7368185f, 0.4778347f, 0.6295169f, 0.8482618f, 0.6945132f, 0.6264236f, 0.4443443f, 0.4324134f, 0.7156574f),
    floatArrayOf(0.6845811f, 0.7262971f, 0.7157102f, 0.7840185f, 0.5640353f, 0.6801102f, 0.8635643f, 0.7138275f, 0.6377501f, 0.4487501f, 0.4324134f, 0.7181282f),
    floatArrayOf(0.6173263f, 0.5770153f, 0.5845230f, 0.6148669f, 0.4203557f, 0.5339030f, 0.7694746f, 0.6145556f, 0.5795278f, 0.4324098f, 0.4233457f, 0.6378362f),
  )

  @Test fun analysedAudioWithTheOriginalGain() = run(
    FluidVoiceGlowStyle(sensitivity = 5f * 3.1f), { (.08 * signal(it)).toFloat() },
    floatArrayOf(0.6546688f, 0.7171866f, 0.7104373f, 0.7695484f, 0.5007110f, 0.6772631f, 0.8850256f, 0.7403393f, 0.6778176f, 0.4811780f, 0.4836505f, 0.7651400f),
    floatArrayOf(0.6985041f, 0.7616918f, 0.7613785f, 0.8108785f, 0.5831352f, 0.7213362f, 0.8966206f, 0.7567562f, 0.6875858f, 0.4852917f, 0.4836505f, 0.7671808f),
    null,
  )

  @Test fun thresholdAttackAndReleaseChosenByTheApp() = run(
    FluidVoiceGlowStyle(threshold = .12f, attackMillis = 90, releaseMillis = 1600, idle = 0f), { signal(it).toFloat() },
    floatArrayOf(0.9569035f, 0.8720217f, 0.8003635f, 0.9119131f, 0.7176352f, 0.8372464f, 0.9670645f, 0.8272579f, 0.7534752f, 0.6368887f, 0.5555418f, 0.9248623f),
    floatArrayOf(0.9569035f, 0.8720217f, 0.8003635f, 0.9119131f, 0.7176352f, 0.8372464f, 0.9670645f, 0.8272579f, 0.7534752f, 0.6368887f, 0.5555418f, 0.9248623f),
    floatArrayOf(0.9221694f, 0.8193459f, 0.7399045f, 0.7106580f, 0.5770091f, 0.7487533f, 0.9362967f, 0.7960002f, 0.7198016f, 0.6269772f, 0.5717149f, 0.8736190f),
  )
}
