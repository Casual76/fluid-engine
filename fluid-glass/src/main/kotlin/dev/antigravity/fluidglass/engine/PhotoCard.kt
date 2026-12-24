package dev.antigravity.fluidglass.engine

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNested
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSurfaceSide
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.GuideMaterial
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.StepScope
import dev.antigravity.fluidglass.control.HourControl
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.guide.DarkInk
import dev.antigravity.fluidglass.guide.Gabarito
import dev.antigravity.fluidglass.places.placeName
import dev.antigravity.fluidglass.world.SandPalette
import dev.antigravity.fluidglass.world.SandPlace
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin

/**
 * La foto, in alto nella fine: il luogo (lo disegna la sabbia dentro il vetro-guida), il suo nome, le foto posate, il comando appena
 * costruito e il tasto per scattare. Il riquadro e' esattamente la scheda del vetro-guida.
 *
 * Il passaggio 8 → fine e' qui: il comando parte da dove stava nel passo 8, sopra la goccia, e si posa sulla scheda con la stessa molla
 * del vetro; il tasto nasce dal suo fianco.
 */
@Composable
internal fun StepScope.PhotoCard(
  geometry: FineGeometry, card: Rect, photos: List<Photo>, flash: Animatable<Float, *>, onShoot: () -> Unit, modifier: Modifier = Modifier,
) {
  val s = stage
  val two = geometry.twoColumns
  val measurer = rememberTextMeasurer()
  val name = stringResource(placeName(story.place))
  val nameStyle = TextStyle(Color.White, s.type(if (two) 34f else 28f), fontFamily = Gabarito, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.02f).em, lineHeight = 1f.em)
  val timeStyle = TextStyle(DarkInk, s.type(12f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
  val thumb = max(s.px(if (two) 64f else 54f), measurer.measure("00:00", timeStyle).size.width + s.px(12f))
  // Il nome non si copre: si mostrano solo le foto che gli stanno accanto, al massimo tre (quattro con due colonne).
  val nameWidth = measurer.measure(name, nameStyle).size.width
  val fit = ((card.width - nameWidth - s.px(18f) - s.px(16f) - s.px(8f)) / (thumb + s.px(8f))).toInt()
  val shown = fit.coerceIn(1, maxPhotos(geometry, s.largeText))

  val inset = s.px(if (two) 18f else 14f)
  val tall = s.px(if (two) 68f else 64f)
  val stacked = s.largeText
  val controlTo = Rect(
    Offset(inset, card.height - inset - tall),
    Size(if (stacked) card.width - 2 * inset else card.width - 2 * inset - tall - s.px(10f), tall),
  )
  val shutterTo = Rect(Offset(card.width - inset - tall, card.height - inset - tall - if (stacked) tall + s.px(12f) else 0f), Size(tall, tall))

  val corner = s.px(FineGeometry.CardCorner)
  val still = LocalFluidMotionPolicy.current.reducedMotion
  Box(
    modifier.drawBehind {
      // Sugli Android senza shader la sabbia non sa fare il velo: si scurisce qui, col colore dell'ombra di quel luogo.
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        val c = SandPalette.veil(SandPlace.of(story.place), story.hour)
        val shade = Color(c[0].coerceIn(0f, 1f).pow(1f / 2.2f), c[1].coerceIn(0f, 1f).pow(1f / 2.2f), c[2].coerceIn(0f, 1f).pow(1f / 2.2f))
        val a = presence
        // Come il velo della sabbia: pieno nel primo quarto, poi sfuma. Sfumando da subito il nome stava a 2,9:1.
        val top = (s.px(FineGeometry.NameVeil) / size.height).coerceIn(.01f, .49f)
        val name = shade.copy(alpha = FineGeometry.NameShade * a)
        drawRoundRect(Brush.verticalGradient(0f to name, top * .25f to name, top to shade.copy(alpha = 0f), 1f to shade.copy(alpha = 0f)), cornerRadius = CornerRadius(corner))
        drawRoundRect(Brush.verticalGradient(0f to Color.Transparent, (1f - s.px(if (two) 130f else 120f) / size.height).coerceIn(.5f, .99f) to Color.Transparent, 1f to shade.copy(alpha = .6f * a)), cornerRadius = CornerRadius(corner))
      }
    },
  ) {
    BasicText(
      name,
      Modifier.padding(start = with(s.density) { s.px(18f).toDp() }, top = with(s.density) { s.px(16f).toDp() })
        .width(with(s.density) { (card.width - s.px(36f) - shown * (thumb + s.px(8f))).coerceAtLeast(s.px(60f)).toDp() })
        .arriving(),
      nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )

    Row(
      Modifier.align(Alignment.TopEnd).padding(top = with(s.density) { s.px(16f).toDp() }, end = with(s.density) { s.px(16f).toDp() }).arriving(),
      horizontalArrangement = Arrangement.spacedBy(with(s.density) { s.px(8f).toDp() }),
    ) {
      val visible = photos.takeLast(shown)
      visible.forEachIndexed { index, photo ->
        key(photo.id) {
          val dx = card.width / 2f - (card.width - s.px(16f) - (visible.size - index) * (thumb + s.px(8f)) + s.px(8f) + thumb / 2f)
          val dy = card.height / 2f - s.px(16f) - thumb * .8f
          Polaroid(photo, thumb, timeStyle, Offset(dx, dy), still)
        }
      }
    }

    // Il lampo dello scatto: un velo bianco che se ne va in un terzo di secondo.
    Box(Modifier.align(Alignment.Center).size(with(s.density) { card.width.toDp() }, with(s.density) { card.height.toDp() }).drawBehind {
      val a = flash.value
      if (a > .01f) drawRoundRect(Color.White, cornerRadius = CornerRadius(corner), alpha = a * .85f)
    })

    // Il comando e il tasto sono vetri loro: fuori dal contenitore dei pannelli, che leggerebbe il luogo scuro e scurirebbe tutto.
    // Senza la lente (Android 12 e prima) o col vetro pieno (trasparenza ridotta, contrasto alto) sarebbe chiaro, e l'ora bianca sparirebbe.
    val solid = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || currentFluidReduceTransparency() ||
      LocalFluidSystemContrast.current > FluidSystemContrast.Standard
    OnPhoto(solid) { FluidGlassNested {
      Control(
        Modifier.layout { measurable, _ ->
          val from = controlAtCollect(s).translate(-card.topLeft)
          val e = travel(sinceArrival)
          val at = Rect(androidx.compose.ui.geometry.lerp(from.topLeft, controlTo.topLeft, e), androidx.compose.ui.geometry.lerp(from.size, controlTo.size, e))
          val placeable = measurable.measure(Constraints.fixed(at.width.roundToInt().coerceAtLeast(0), at.height.roundToInt().coerceAtLeast(0)))
          layout(0, 0) { placeable.place(at.left.roundToInt(), at.top.roundToInt()) }
        }.graphicsLayer {
          alpha = if (isActive) rise(0f, .12f, sinceArrival) else presence
          compositingStrategy = CompositingStrategy.ModulateAlpha
        },
      )

      val label = stringResource(R.string.fine_shoot)
      Box(
        Modifier.layout { measurable, _ ->
          val from = controlAtCollect(s).translate(-card.topLeft)
          val e = travel(sinceArrival)
          val born = Rect(Offset(from.right - tall, from.center.y - tall / 2f), Size(tall, tall))
          val at = androidx.compose.ui.geometry.lerp(born.topLeft, shutterTo.topLeft, e)
          val placeable = measurable.measure(Constraints.fixed(tall.roundToInt(), tall.roundToInt()))
          layout(0, 0) { placeable.place(at.x.roundToInt(), at.y.roundToInt()) }
        }.graphicsLayer {
          alpha = if (isActive) rise(.18f, .5f, sinceArrival) else presence
          compositingStrategy = CompositingStrategy.ModulateAlpha
        }
          .fluidPressable(onClick = onShoot, role = Role.Button)
          .fluidGlass(FluidGlass.Clear, CircleShape)
          .semantics { contentDescription = label },
      ) {
        Box(Modifier.matchParentSize().drawBehind { drawCircle(Color.White, size.minDimension / 2f - s.px(9f)) })
      }
    } }
  }
}

/** Sopra la foto, che e' scura: con [solid] il tema di chi sta qui e' quello scuro, con l'accento dell'app. */
@Composable
private fun OnPhoto(solid: Boolean, content: @Composable () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val dark = remember(scheme) { darkColorScheme(primary = scheme.primary, onPrimary = scheme.onPrimary, surface = Color(0xFF1C1512)) }
  CompositionLocalProvider(LocalFluidSurfaceSide provides if (solid) true else LocalFluidSurfaceSide.current) {
    MaterialTheme(colorScheme = if (solid) dark else scheme, content = content)
  }
}

/** Il comando legge l'ora qui e non nella scheda: trascinandolo si ricompone solo lui, non le foto e il tasto, a ogni fotogramma. */
@Composable
private fun StepScope.Control(modifier: Modifier) = HourControl(story.hour, { story.hour = it; input.hour = it }, modifier)

@Composable
private fun StepScope.Polaroid(photo: Photo, width: Float, time: TextStyle, from: Offset, still: Boolean) {
  val s = stage
  val landed = remember { Animatable(if (still) 1f else 0f) }
  LaunchedEffect(Unit) { landed.animateTo(1f, tween(420, easing = LinearEasing)) }
  val clock = clockText(photo.hour)
  val said = stringResource(R.string.fine_photo, clock)
  val side = width - s.px(8f)
  Column(
    Modifier.width(with(s.density) { width.toDp() })
      .graphicsLayer {
        val e = landed.value.let { it * it * (3f - 2f * it) }
        val zoom = 2.1f + (1f - 2.1f) * e
        transformOrigin = TransformOrigin.Center
        scaleX = zoom; scaleY = zoom
        translationX = from.x * (1f - e); translationY = from.y * (1f - e)
        alpha = min(1f, landed.value * 4f)
      }
      .shadow(with(s.density) { s.px(6f).toDp() }, RoundedCornerShape(with(s.density) { s.px(11f).toDp() }))
      .background(Color.White, RoundedCornerShape(with(s.density) { s.px(11f).toDp() }))
      .padding(with(s.density) { s.px(4f).toDp() })
      .clearAndSetSemantics { contentDescription = said },
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Image(
      photo.image, null,
      Modifier.size(with(s.density) { side.toDp() }).clip(RoundedCornerShape(with(s.density) { s.px(8f).toDp() })),
      contentScale = ContentScale.Crop,
    )
    BasicText(clock, Modifier.padding(top = with(s.density) { s.px(2f).toDp() }), time, maxLines = 1)
  }
}

/** Quante foto si possono posare sulla scheda, al massimo: tre, quattro col tablet sdraiato, una col testo grande. */
internal fun maxPhotos(geometry: FineGeometry, largeText: Boolean): Int = if (largeText) 1 else if (geometry.twoColumns) 4 else 3

/** Dove stava il comando nel passo 8 (dalla pagina di riferimento), in pixel della finestra: da li' arriva nella fine. */
internal fun controlAtCollect(stage: Stage): Rect {
  val radius = if (stage.landscape) stage.height * .27f else min(stage.width * .434f, stage.height * .235f)
  val middle = stage.height * if (stage.landscape) .375f else .415f
  // La goccia del passo 8, stretta quanto serve nelle finestre piccole, e il comando sotto di lei (`CollectScene`).
  val drop = stage.fit(Step.Collect, GuidePose(listOf(stage.circle(stage.width / 2f, middle, radius)), GuideMaterial.Place, blend = 0.dp)).pieces.single().frame
  val r = drop.width / 2f / stage.unit
  val w = stage.px(r * 1.51f); val h = stage.px(max(48f, r * .385f))
  val center = drop.center.y + stage.px(r * .54f)
  return Rect(Offset((stage.size.width - w) / 2f, center - h / 2f), Size(w, h))
}

/** La molla del passaggio (risposta 0,52 s, smorzamento 0,80, come il vetro-guida), da 0 a 1. */
internal fun travel(seconds: Float): Float {
  if (seconds >= StepScope.Settled) return 1f
  val t = seconds.coerceAtLeast(0f)
  val w = (2.0 * Math.PI / .52).toFloat(); val z = .80f
  val wd = w * sqrt(1f - z * z)
  return 1f - exp(-z * w * t) * (cos(wd * t) + z * w / wd * sin(wd * t))
}

/** La curva morbida fra due istanti. */
internal fun rise(from: Float, to: Float, seconds: Float): Float {
  val t = ((seconds - from) / (to - from)).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}
