package dev.antigravity.fluidglass.so1

import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I passi 2 e 3 nelle altre finestre e versioni: tablet, testo al 200%, tema scuro, Android 12 e 9. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class FinestreTest : BancoVero() {

  /** Il passo 2 di giorno e a [night], poi il passo 3 al sole e all'ombra. */
  private fun both(folder: String, night: Float = 20f) {
    show(Step.Sun); save("$folder/passo2.png")
    setHour(night); settle(); save("$folder/passo2-notte.png")
    ui { journey.go(Step.Shade, null, false) }; settle(); save("$folder/passo3.png")
    shadeAction(); watch(60, 8); settle(); save("$folder/passo3-ombra.png")
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun `tablet sdraiato`() = both("tablet-sdraiato")
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun `tablet in piedi`() = both("tablet-in-piedi")
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun `testo al 200 per cento in inglese`() = both("testo-200-inglese", night = 0f)
  @Test fun `tema scuro`() { settings = EngineSettings(themeMode = ThemeMode.DARK); both("tema-scuro") }
  @Test @Config(sdk = [32]) fun `android 12`() = both("android-12")
  @Test @Config(sdk = [28]) fun `android 9`() = both("android-9")
  /** Lo schermo diviso: alle 22:30 il sole passa sopra le cifre (vedi `CifreTest` e le richieste). */
  @Test @Config(qualifiers = "it-w360dp-h390dp-mdpi") fun `mezzo telefono`() = both("mezzo-telefono", night = 22.5f)
}
