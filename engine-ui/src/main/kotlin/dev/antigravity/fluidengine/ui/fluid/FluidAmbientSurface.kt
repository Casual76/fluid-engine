package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier

/**
 * Un fondale solo, sotto tutta la finestra.
 *
 * Serve a una cosa sola, e si vede appena manca: una finestra a piu' pannelli in cui ogni pannello
 * dipinge il proprio fondale si legge come tre telefoni appoggiati uno accanto all'altro, con due
 * cuciture verticali nel mezzo e tre colori che non c'entrano niente fra loro. Qui il fondale e' uno,
 * continuo da bordo a bordo, e i pannelli ci stanno **sopra**: la pagina e' una sola, divisa in
 * colonne, che e' quello che un'app da tablet e'.
 *
 * Funziona perche' il canvas viene registrato in un layer suo e offerto al sottoalbero come
 * [LocalFluidCanvasBackdrop]: ogni [FluidScreen] dentro lo trova, smette di dipingere il proprio
 * fondo opaco, e lo combina con la registrazione del proprio corpo. Il vetro della chrome continua
 * cosi' a rifrangere un'immagine opaca — fondale piu' contenuto — che e' la condizione che il
 * materiale ha sempre avuto.
 *
 * Passare `ambient = null` tiene il comportamento di prima: ogni schermata si dipinge il suo.
 *
 * F8.81: dentro una `FluidAdaptiveNavigation` con la barra laterale e il fondale della finestra
 * ([FluidNavigationSidebar.ambient]) non ne dipinge un secondo: vale quello della finestra, che continua sotto la barra.
 */
@Composable
fun FluidAmbientSurface(
  ambient: FluidAmbient?,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  // F8.81: dentro la barra laterale della navigazione adattiva col fondale della finestra (FluidNavigationSidebar.ambient)
  // il fondale c'è già, sotto la barra e sotto le pagine: un secondo, grande quanto i pannelli, farebbe la cucitura al bordo
  // della colonna. Il contenuto trova quello della finestra in LocalFluidCanvasBackdrop.
  if (ambient == null || LocalFluidWindowAmbient.current) {
    Box(modifier = modifier.fillMaxSize()) { content() }
    return
  }
  val canvas = rememberGlassBackdrop()
  Box(modifier = modifier.fillMaxSize()) {
    // F7.38: con uno sfondo vivo il vetro lo vede un passo su tre (vedi FluidAmbientSource).
    FluidAmbientSource(ambient, canvas)
    CompositionLocalProvider(
      LocalFluidCanvasBackdrop provides canvas,
      LocalFluidVividCanvas provides (ambient.live != null),
    ) { content() }
  }
}
