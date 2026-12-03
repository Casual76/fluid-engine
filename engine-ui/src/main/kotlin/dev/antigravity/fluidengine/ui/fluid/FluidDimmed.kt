package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

/**
 * La sfumatura di un controllo disattivato, **senza un livello di disegno suo** (F8.85).
 *
 * Sta al posto di `Modifier.alpha(if (enabled) 1f else …)`. Quello mette, da disattivato, un livello (`graphicsLayer`) in
 * modo `Auto`; dentro una `FluidScreen` — il cui corpo è registrato per il vetro delle barre — il primo disegno dopo che
 * il controllo si disattiva, e in diversi controlli anche dopo un cambio di tema da disattivato, usciva **vuoto** (o ne
 * mancava un pezzo): il controllo spariva per un fotogramma. È il difetto trovato da F8.80 per le righe delle impostazioni
 * ([fluidDimmedRow]).
 *
 * Qui non nasce nessun livello: da disattivato il disegno del controllo sta fra un `saveLayer` con l'opacità e il suo
 * `restore`, nella stessa registrazione della pagina. Si unisce tutto prima di sbiadire e si ferma ai bordi, come con
 * `Modifier.alpha`: **l'aspetto da disattivato è quello di prima** (il pomello non lascia intravedere la pista, la scritta
 * non si mescola col fondo del pulsante). Da attivo non c'è niente: il controllo si disegna com'era.
 */
internal fun Modifier.fluidDimmed(enabled: Boolean, disabledAlpha: Float): Modifier =
  if (enabled) {
    this
  } else {
    drawWithCache {
      val bounds = size.toRect()
      val paint = Paint().apply { alpha = disabledAlpha }
      onDrawWithContent {
        drawIntoCanvas { canvas ->
          canvas.saveLayer(bounds, paint)
          drawContent()
          canvas.restore()
        }
      }
    }
  }
