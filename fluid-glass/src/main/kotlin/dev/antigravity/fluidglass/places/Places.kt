package dev.antigravity.fluidglass.places

import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.PlaceView

// SEGNAPOSTO di OP1: la cartella e' di OP4. I due nomi pubblici li usa anche SO3 nella fine: restano.

/** Come si chiama un luogo dei [PlaceKeys]. */
fun placeName(key: String): Int = when (key) { PlaceKeys[0] -> R.string.place_dune; PlaceKeys[1] -> R.string.place_crater; else -> R.string.place_coast }

/** Il luogo [key] dentro un pezzo di vetro: stesso riquadro, stesso angolo. */
fun placeIn(piece: FluidForm.Slab, key: String, hour: Float, alpha: Float = 1f): PlaceView =
  PlaceView(key, hour, Rect(piece.frame.left, piece.frame.top, piece.frame.right, piece.frame.bottom), piece.cornerRadii.topLeft, alpha)
