package dev.antigravity.fluidengine.ui.glass.field

import android.graphics.BlendMode
import android.graphics.RenderEffect as NativeEffect
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.antigravity.fluidengine.ui.fluid.DistortionWaveCover
import dev.antigravity.fluidengine.ui.fluid.DistortionWaveFrame
import dev.antigravity.fluidengine.ui.fluid.DistortionWaveGeometry
import dev.antigravity.fluidengine.ui.fluid.DistortionWaveParticle
import dev.antigravity.fluidengine.ui.fluid.DistortionWaveRim
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWavePalette
import dev.antigravity.fluidengine.ui.fluid.FluidDistortionWaveStyle
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.asComposeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader

internal fun distortionWaveWarmFrame(side: Int) = DistortionWaveGeometry(
  FluidDistortionWaveStyle(), Size(side.toFloat(), side.toFloat()), 1f, null, null, side * 0.1f, false,
).frame(0.2f)

internal fun distortionWaveSupported() = GlassFieldHealth.usable(GlassShaderSources.DistortionLens) &&
  GlassFieldHealth.usable(GlassShaderSources.DistortionLight)

/** Solo dati locali alle dimensioni correnti. Lo shader condiviso si scrive appena prima di fotografarlo. */
internal class DistortionWaveRenderer(private val g: DistortionWaveGeometry) {
  private val style = g.style
  private val cache = RuntimeShaderCacheImpl()
  private val rim = DistortionWaveRim(g)
  private val stops = style.palette.count
  private val colors = style.palette.colors(g.light)
  private val loop = FloatArray(30) { colors[it % (stops * 3)] }
  private val sparks by lazy(LazyThreadSafetyMode.NONE) {
    Array(style.particleCount) { DistortionWaveParticle(it + 1, g) }
  }
  private val ink = if (g.light) Color(0xFF0D0D0D) else Color.White
  private val blur = style.blur * if (g.light) 0.35f else 1f

  private fun RuntimeShader.front(f: DistortionWaveFrame) {
    setFloatUniform("page", g.size.width, g.size.height, g.unit, f.seconds)
    setFloatUniform("pose", f.origin.x, f.origin.y, f.cosTilt, f.sinTilt)
    setFloatUniform("crest", f.spine, f.radius, f.squash, f.swell)
    setFloatUniform("held", if (g.ring) g.edge else 0f)
  }

  fun bindLens(shader: RuntimeShader, f: DistortionWaveFrame, side: Float) = with(shader) {
    front(f)
    setFloatUniform("optics", style.amplitude * f.energy, style.lensWidth, style.aberration, f.gravity)
    setFloatUniform("softness", f.energy * blur, style.blurAhead, style.blurBehind * if (g.light) 0.5f else 1f, DistortionWaveCover)
    setFloatUniform("maskRange", 0f, 0f)
    setFloatUniform("side", side)
  }

  fun bindLight(shader: RuntimeShader, f: DistortionWaveFrame) = with(shader) {
    front(f)
    setFloatUniform("band", style.lead, style.tail, f.glow * style.strength * g.intensity, if (g.light) 1f else 0f)
    setFloatUniform("border", g.corner, g.smoothing, style.rimWidth, style.rimUnevenness)
    setFloatUniform("wipe", f.clear, f.hairClear, style.rimSoftness, f.rim)
    val opacity = if (g.light && style.palette === FluidDistortionWavePalette.Mono) 0f else style.hairlineOpacity * g.intensity
    setFloatUniform("stroke", style.hairlineWidth / g.thin, opacity, style.hairlineWhite, style.rimPulse)
    setFloatUniform("humps", rim.at(f.seconds))
    setFloatUniform("tones", loop)
    setFloatUniform("toneCount", stops.toFloat())
    val i = stops * 3
    setFloatUniform("warm", colors[i], colors[i + 1], colors[i + 2])
    setFloatUniform("cool", colors[i + 3], colors[i + 4], colors[i + 5])
  }

  fun draw(scope: DrawScope, frame: DistortionWaveFrame) = with(scope) {
    if (frame.rim > 0f || frame.glow > 0f) {
      val shader = cache.obtainEngineShader("DistortionLight", GlassShaderSources.DistortionLight) ?: return
      bindLight(shader, frame)
      drawRect(ShaderBrush(shader.asComposeShader()))
    }
    if (frame.flying * 1000 < style.particleLifeMillis && (frame.flying > 0f || style.gatherDots > 0f)) {
      for (dot in sparks) {
        val alpha = dot.place(frame)
        if (alpha > 0.002f) drawCircle(ink, dot.radiusPx, dot.position * g.unit, alpha)
      }
    }
  }

  /** Due livelli gaussiani come nella demo. La maschera varia nello spazio, il raggio della copia resta fisso.
   * Android fotografa gli uniform ad ogni createRuntimeShaderEffect. La stessa catena a monte può quindi
   * servire i due layer, ognuno con il suo contenuto. Scaduta l'energia non c'è più nessun filtro. */
  @RequiresApi(33)
  inner class Lens {
    private val sharp = NativeEffect.createOffsetEffect(0f, 0f)
    private val near = minOf(blur, 7f)
    private fun gaussian(sigma: Float): NativeEffect {
      // Android converte il raggio in sigma con sigma = 0,57735 * r + 0,5.
      val radius = ((sigma * g.unit - 0.5f) * 1.73205f).coerceIn(0.01f, 160f)
      return NativeEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
    }
    private val soft by lazy(LazyThreadSafetyMode.NONE) { gaussian(near) }
    private val deep by lazy(LazyThreadSafetyMode.NONE) { gaussian(blur) }
    private var last: DistortionWaveFrame? = null
    private var stack: NativeEffect? = null

    fun effect(f: DistortionWaveFrame, side: Float): RenderEffect? {
      if (f.energy <= 0f && f.gravity <= 0f && side == 0f) return null
      val shader = cache.obtainEngineShader("DistortionLens", GlassShaderSources.DistortionLens) ?: return null
      bindLens(shader, f, side)
      fun snapshot() = RuntimeShaderEffect(shader, "content").asAndroidRenderEffect()
      val lens = snapshot()
      if (blur * g.unit * f.energy < 0.1f) return lens.asComposeRenderEffect()
      if (last !== f) {
        fun add(base: NativeEffect, copy: NativeEffect, low: Float, high: Float): NativeEffect {
          shader.setFloatUniform("maskRange", low, high)
          val weighted = NativeEffect.createChainEffect(snapshot(), copy)
          return NativeEffect.createBlendModeEffect(base, weighted, BlendMode.SRC_OVER)
        }
        val first = add(sharp, soft, 0f, near)
        stack = if (blur * f.energy > near) add(first, deep, near, blur) else first
        last = f
      }
      return NativeEffect.createChainEffect(lens, checkNotNull(stack)).asComposeRenderEffect()
    }
  }
}
