package dev.antigravity.fluidglass.engine

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.world.SandImages
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Una foto scattata nella fine. [id] e' diverso a ogni scatto, anche alla stessa ora. */
@Immutable
internal data class Photo(val id: Int, val hour: Float, val image: ImageBitmap)

/**
 * Le foto: piccole (150 px), prese dalla resa del luogo cosi' com'e' in quell'ora, ritagliata attorno al punto dove cade lo sguardo.
 *
 * La resa e' quella **gia' pronta** che l'app porta per Android 12 e precedenti (`assets/sabbia`, tre ore per luogo che si mescolano),
 * prodotta dagli stessi shader: non si chiede un fotogramma alla scheda grafica e si calcola fuori dal filo principale.
 */
internal class PhotoMaker(assets: AssetManager) {
  private val images = SandImages(assets)
  /** `SandImages` tiene pennelli e riquadri suoi: uno scatto alla volta. */
  private val one = Mutex()

  suspend fun shoot(stage: Stage, place: String, hour: Float): Bitmap = withContext(Dispatchers.Default) { one.withLock { draw(stage, place, hour) } }

  private fun draw(stage: Stage, place: String, hour: Float): Bitmap {
    val photo = Bitmap.createBitmap(Side, Side, Bitmap.Config.ARGB_8888)
    val w = stage.size.width.toFloat(); val h = stage.size.height.toFloat()
    val cut = min(w, h) * .92f; val k = Side / cut
    val eye = if (stage.landscape) .45f else .42f
    val canvas = Canvas(photo)
    canvas.scale(k, k)
    canvas.translate(-(w - cut) / 2f, -(h * eye - cut / 2f))
    images.draw(canvas, stage.sand, Step.Engine, Step.Engine, null, Only(PlaceFrame(listOf(PlaceView(place, hour, Rect(0f, 0f, w, h), 0f)))))
    return photo
  }

  /** Solo il luogo: niente vetri, solchi o onde. */
  private class Only(override val place: PlaceFrame) : WorldInput {
    override val stones = emptyList<Stone>()
    override val hour = 12f
    override val light: Offset? = null
    override val ripples = emptyList<Ripple>()
    override val trace: ImageBitmap? = null
    override val scroll = 0f
  }

  companion object {
    const val Side = 150
    fun wrap(bitmap: Bitmap): ImageBitmap = bitmap.asImageBitmap()
  }
}
