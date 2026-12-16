/*
 * Copyright 2025 Kyant — Apache License, Version 2.0.
 *
 * Vendored from Kyant0/AndroidLiquidGlass ("backdrop" v2.0.0, io.github.kyant0:backdrop),
 * commit b18eb0ff12c616546a68c72e7d0097f1ab286c87.
 *   https://github.com/Kyant0/AndroidLiquidGlass
 *
 * Changes made by the Fluid Engine (Antigravity), see LICENSES/AndroidLiquidGlass.md:
 *   - the Kotlin Multiplatform expect/actual pairs were merged into this single Android
 *     source set, so `expect`/`actual` are gone and the Android bodies are the only ones;
 *   - the package was renamed com.kyant.backdrop -> dev.antigravity.fluidengine.ui.glass.backdrop;
 *   - support for io.github.kyant0:shapes' RoundedRectangularShape was dropped from the lens
 *     effect, so the vendored sources pull in no dependency the engine does not already have;
 *   - the lens asks the compiler's verdict on its source before building it, and degrades when the
 *     device refuses it (entry 15 of LICENSES/AndroidLiquidGlass.md).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.antigravity.fluidengine.ui.glass.backdrop.effects

import androidx.annotation.FloatRange
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import dev.antigravity.fluidengine.ui.fluid.GlassRenderQuality
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScope
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources

fun BackdropEffectScope.lens(
    @FloatRange(from = 0.0) refractionHeight: Float,
    @FloatRange(from = 0.0) refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Boolean = false
) {
    if (refractionHeight <= 0f || refractionAmount <= 0f) return
    // Fluid Engine addition (F7.26f): il gradino più basso è il glassmorphism, sfocatura e vividezza senza lente.
    val detail = (this as? GlassRenderQuality)?.opticalDetail ?: 1f
    if (detail == 0f) return
    // Fluid Engine change: the API-level guard became the verdict of this lens's own source. On a device
    // whose compiler refuses it, the lens takes the branch it already has below API 33 — no refraction,
    // padding untouched, blur and vibrancy kept — instead of throwing from inside the draw on every glass
    // screen. One process-wide compile the first time (the one the lens then draws with), one read after.
    // The two early returns swapped places so a surface without refraction never compiles a lens.
    val disperse = chromaticAberration && (this as? GlassRenderQuality)?.limitDecorations != true
    val source =
        if (!disperse) GlassShaderSources.RoundedRectRefraction
        else GlassShaderSources.RoundedRectRefractionWithDispersion
    if (!GlassFieldHealth.usable(source)) return

    if (padding > 0f) {
        padding = (padding - refractionHeight).fastCoerceAtLeast(0f)
    }

    val cornerRadii = cornerRadii
    val effect =
        if (cornerRadii != null) {
            val shader =
                obtainRuntimeShader(
                    if (!disperse) "Refraction" else "RefractionWithDispersion",
                    source.text
                )
            shader.apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("offset", -padding, -padding)
                setFloatUniform("cornerRadii", cornerRadii)
                setFloatUniform("refractionHeight", refractionHeight)
                setFloatUniform("refractionAmount", -refractionAmount * detail)
                setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
                if (disperse) {
                    setFloatUniform("chromaticAberration", 1f)
                }
            }
            RuntimeShaderEffect(shader, "content")
        } else {
            // Fluid Engine change: upstream throws here. A design system that ships to several apps
            // has to degrade instead — a screen that hands glass an unusual shape should lose its
            // refraction, not the process. Blur and vibrancy, already in `renderEffect`, survive.
            return
        }
    effect(effect)
}

private val ZeroCornerRadii = floatArrayOf(0f, 0f, 0f, 0f)

private val BackdropEffectScope.cornerRadii: FloatArray?
    get() = when (val shape = shape) {
        // Fluid Engine change: a plain rectangle is a rounded rectangle whose radii are zero, and
        // the signed-distance field describes it exactly. Upstream has no case for it, so an
        // edge-to-edge bar — the most ordinary pane of glass there is — fell through to the throw.
        RectangleShape -> ZeroCornerRadii

        is AbsoluteRoundedCornerShape -> {
            val size = size
            val maxRadius = size.minDimension / 2f
            val topLeft = shape.topStart.toPx(size, this)
            val topRight = shape.topEnd.toPx(size, this)
            val bottomRight = shape.bottomEnd.toPx(size, this)
            val bottomLeft = shape.bottomStart.toPx(size, this)
            floatArrayOf(
                topLeft.fastCoerceAtMost(maxRadius),
                topRight.fastCoerceAtMost(maxRadius),
                bottomRight.fastCoerceAtMost(maxRadius),
                bottomLeft.fastCoerceAtMost(maxRadius)
            )
        }

        is CornerBasedShape -> {
            val size = size
            val maxRadius = size.minDimension / 2f
            val isLtr = layoutDirection == LayoutDirection.Ltr
            val topLeft =
                if (isLtr) shape.topStart.toPx(size, this)
                else shape.topEnd.toPx(size, this)
            val topRight =
                if (isLtr) shape.topEnd.toPx(size, this)
                else shape.topStart.toPx(size, this)
            val bottomRight =
                if (isLtr) shape.bottomEnd.toPx(size, this)
                else shape.bottomStart.toPx(size, this)
            val bottomLeft =
                if (isLtr) shape.bottomStart.toPx(size, this)
                else shape.bottomEnd.toPx(size, this)
            floatArrayOf(
                topLeft.fastCoerceAtMost(maxRadius),
                topRight.fastCoerceAtMost(maxRadius),
                bottomRight.fastCoerceAtMost(maxRadius),
                bottomLeft.fastCoerceAtMost(maxRadius)
            )
        }

        else -> null
    }
