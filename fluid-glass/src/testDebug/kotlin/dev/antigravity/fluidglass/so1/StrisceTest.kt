package dev.antigravity.fluidglass.so1

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Le strisce dei passaggi 1>2, 2>3 e 3>4, le dodici ore del passo 2 e la targa che attraversa il confine. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class StrisceTest : BancoVero() {

  @Test fun `passaggio 1 a 2, avanti, indietro a meta' e preso in volo`() {
    show(Step.Drop)
    var frames = ArrayList<Bitmap>()
    ui { journey.next() }; film(72, 8, frames); sheet(frames, "passaggio-1-2-avanti.png")
    settle(); ui { journey.go(Step.Drop, null, false) }; settle()

    frames = ArrayList()
    ui { journey.next() }; film(24, 6, frames); ui { journey.commitBack() }; film(48, 7, frames); sheet(frames, "passaggio-1-2-indietro-a-meta.png")
    settle()

    frames = ArrayList()
    ui { journey.next() }; film(20, 7, frames)
    down(piece.center); film(2, 1, frames)
    for (i in 1..24) { move(track(7.5f + i * .25f)); frame(); if (i % 4 == 0) frames += shot() }
    up(); film(30, 7, frames); sheet(frames, "passaggio-1-2-preso-in-volo.png")
  }

  @Test fun `passaggio 2 a 3, avanti, indietro a meta' e anteprima annullata`() {
    show(Step.Sun)
    setHour(16.5f); settle()
    var frames = ArrayList<Bitmap>()
    ui { journey.next() }; film(72, 8, frames); sheet(frames, "passaggio-2-3-avanti.png")
    settle(); ui { journey.go(Step.Sun, null, false) }; settle()

    frames = ArrayList()
    ui { journey.next() }; film(36, 7, frames); ui { journey.commitBack() }; film(40, 5, frames); sheet(frames, "passaggio-2-3-indietro-a-meta.png")
    settle()
    ui { journey.next() }; settle()

    frames = ArrayList()
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frames += shot()
    for (i in 1..4) { ui { back.dispatchOnBackProgressed(BackEventCompat(i * 30f, 400f, i / 4f, BackEventCompat.EDGE_LEFT)) }; frame(); frames += shot() }
    ui { back.dispatchOnBackCancelled() }; film(32, 8, frames); sheet(frames, "passaggio-3-2-anteprima-annullata.png")
  }

  /** La scritta che se ne va tiene la sua misura: «All'ombra» non va a capo ne' si taglia. */
  @Test fun `passaggio 3 a 4 con la targa all'ombra`() {
    show(Step.Shade)
    shadeAction(); watch(70, 8); settle(); wake()
    val frames = ArrayList<Bitmap>()
    frames += shot()
    ui { journey.next() }; film(18, 3, frames); film(30, 10, frames); sheet(frames, "passaggio-3-4-da-ombra.png")
  }

  @Test fun `dodici ore del passo 2`() {
    show(Step.Sun)
    val frames = ArrayList<Bitmap>()
    for (hour in listOf(0f, 2f, 4.5f, 5.5f, 6f, 7f, 9f, 12f, 15f, 18.4f, 20f, 23.97f)) { setHour(hour); settle(); frames += look() }
    sheet(frames.subList(0, 6), "passo2-dodici-ore-a.png", 780); sheet(frames.subList(6, 12), "passo2-dodici-ore-b.png", 780)
  }

  @Test fun `la targa attraversa il confine sotto il dito`() {
    show(Step.Shade)
    val frames = ArrayList<Bitmap>()
    down(piece.center); frames += look()
    for (y in listOf(300f, 345f, 370f, 390f, 410f, 440f, 480f)) {
      // Il vetro legge lo sfondo sotto di se' e gira: gli si da' il tempo, disegnando.
      move(Offset(180f, y)); watch(40, 10); frames += shot()
    }
    up()
    sheet(frames, "passo3-targa-a-cavallo.png", 640)
  }
}
