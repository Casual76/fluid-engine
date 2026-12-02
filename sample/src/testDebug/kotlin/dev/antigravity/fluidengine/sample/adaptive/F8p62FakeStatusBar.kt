package dev.antigravity.fluidengine.sample.adaptive

import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * La barra di stato finta delle prove di F8.62, **ferma**: [px] in cima, in ogni inset che arriva alla vista di Compose.
 *
 * Consegnarla una volta sola alla vista di Compose (come fa `FluidAdaptiveStatusBarTest`) non basta qui: il campo nella
 * barra chiede alla finestra di non spostarsi con la tastiera (`FluidFieldKeepsWindow`) e Robolectric, in un momento che
 * cambia da una corsa all'altra, consegna di nuovo gli inset della sua finestra, che la barra di stato non l'ha. Così il
 * contenitore della vista di Compose riscrive ogni consegna (la barra di stato a [px]) e la passa ai figli; e la si
 * consegna subito una volta. Sul telefono vero gli inset di nuovo consegnati la barra di stato la hanno già.
 */
internal fun installFakeStatusBar(compose: View, px: Int = 48) {
  val parent = compose.parent as? ViewGroup ?: error("la vista di Compose non ha un contenitore")
  fun withBar(insets: WindowInsetsCompat): WindowInsetsCompat = WindowInsetsCompat.Builder(insets)
    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
    .setVisible(WindowInsetsCompat.Type.statusBars(), true)
    .build()
  ViewCompat.setOnApplyWindowInsetsListener(parent) { group, insets ->
    val forced = withBar(insets)
    val children = group as ViewGroup
    for (i in 0 until children.childCount) ViewCompat.dispatchApplyWindowInsets(children.getChildAt(i), forced)
    WindowInsetsCompat.CONSUMED
  }
  ViewCompat.dispatchApplyWindowInsets(compose, withBar(WindowInsetsCompat.Builder().build()))
}
