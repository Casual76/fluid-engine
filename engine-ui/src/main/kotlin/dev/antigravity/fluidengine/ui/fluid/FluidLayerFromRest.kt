package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.DefaultCameraDistance
import androidx.compose.ui.graphics.DefaultShadowColor
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin

/**
 * R39.3 · E-155 (Pampa Archive) · Rimette il livello ai valori di riposo. Va chiamata in un blocco `graphicsLayer { }` che
 * legge uno **stato derivato** (`derivedStateOf`, per esempio l'avanzamento del titolo): prima tutte le letture, poi
 * questa, poi le proprietà del livello.
 *
 * Compose passa a tutti i blocchi **lo stesso** [GraphicsLayerScope]. Se uno stato derivato si ricalcola durante il blocco e
 * ci sono scritture in sospeso, Compose le applica lì (`Snapshot.notifyObjectsInitialized`) e aggiorna subito gli altri
 * livelli che le leggono: al ritorno il blocco trova nello scope le proprietà dell'ultimo di loro, e ogni proprietà che non
 * scrive resta quella. Nella barra di un host il riquadro del titolo prendeva così la scala e lo spostamento della copia
 * agganciata (il titolo ingrandito due volte e fuori posto) o l'opacità zero della copia nella lista (il titolo assente), e
 * restava così finché il blocco non si rieseguiva.
 */
internal fun GraphicsLayerScope.fluidLayerFromRest() {
  scaleX = 1f
  scaleY = 1f
  alpha = 1f
  translationX = 0f
  translationY = 0f
  shadowElevation = 0f
  ambientShadowColor = DefaultShadowColor
  spotShadowColor = DefaultShadowColor
  rotationX = 0f
  rotationY = 0f
  rotationZ = 0f
  cameraDistance = DefaultCameraDistance
  transformOrigin = TransformOrigin.Center
  shape = RectangleShape
  clip = false
  renderEffect = null
  blendMode = BlendMode.SrcOver
  colorFilter = null
  compositingStrategy = CompositingStrategy.Auto
}
