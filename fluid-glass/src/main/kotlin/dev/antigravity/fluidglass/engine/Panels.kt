package dev.antigravity.fluidglass.engine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidGlassPanel
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.DarkInk
import dev.antigravity.fluidglass.guide.Gabarito

// I pezzi comuni della fine: i pannelli di vetro, le scritte sulla sabbia e quelle sui pannelli.

/** Un dp della sabbia in dp di Android. */
internal fun Stage.dp(value: Float): Dp = with(density) { px(value).toDp() }

/** La forma di un pannello. */
internal fun Stage.round(radius: Float): Shape = RoundedCornerShape(dp(radius))

/**
 * La pellicola dei pannelli della fine. Stanno su sabbia chiara anche col tema scuro, e il velo che il materiale sceglie da se' li fa
 * grigi: col tema scuro le scritte non si leggevano. Qui e' detta: crema sul chiaro, bruna e fitta sullo scuro. Col contrasto alzato
 * l'engine mette la sua pellicola piena, e resta quella.
 */
@Composable
private fun panelTint(): GlassTint {
  val engine = GlassDefaults.contentTint()
  if (engine.mode != GlassTintMode.Neutral) return engine
  return if (GlassDefaults.isDarkSurface()) GlassTint(Color(0xD6241B15), Color(0xF5241B15), Color.White.copy(alpha = .18f))
  else GlassTint(Color(0x99FFF8E8), Color(0xF7FFF8E8), Color.Black.copy(alpha = .12f))
}

/**
 * Un pannello di vetro del contenitore della fine. E' un **grande**: non gira col fondo ma segue il tema, sul chiaro chiaro e sul tema
 * scuro scuro (e' come il tema arriva nella fine, design 7).
 */
@Composable
internal fun Modifier.panel(shape: Shape): Modifier =
  fluidGlassPanel(currentGlassBackdrop(), panelTint(), shape, GlassRole.Content, large = true)

/** Un pannello che si tocca, tutto intero. */
@Composable
internal fun Modifier.pressablePanel(shape: Shape, onClick: () -> Unit): Modifier =
  fluidPressable(onClick = onClick, role = Role.Button, focusShape = shape).panel(shape)

/** Una scritta sulla sabbia: scura, come tutte quelle della fine. */
internal fun Stage.sandStyle(size: Float, weight: FontWeight = FontWeight.Medium, line: Float = 1.4f): TextStyle =
  TextStyle(DarkInk, type(size), weight, lineHeight = type(size * line))

/** Un titolo scavato nel carattere del percorso. */
internal fun Stage.headingStyle(size: Float): TextStyle =
  TextStyle(DarkInk, type(size), FontWeight.ExtraBold, fontFamily = Gabarito, letterSpacing = (-.028f).em, lineHeight = type(size * 1.05f))

/** Una scritta su un pannello: del colore che l'engine sceglie per quel vetro. */
@Composable
internal fun PanelText(
  text: String, stage: Stage, size: Float, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Medium, color: Color = Color.Unspecified,
) = BasicText(
  text, modifier,
  TextStyle(if (color == Color.Unspecified) LocalContentColor.current else color, stage.type(size), weight, lineHeight = stage.type(size * 1.42f), fontFamily = MaterialTheme.typography.bodyLarge.fontFamily),
)

/** La frase per tutti e le app dove il vetro c'e' gia'. */
@Composable
internal fun GainWords(stage: Stage, gain: String, apps: String, mark: Modifier, modifier: Modifier = Modifier) = Column(modifier) {
  val family = MaterialTheme.typography.bodyLarge.fontFamily
  BasicText(gain, mark, stage.sandStyle(19f, FontWeight.Bold, 1.3f).copy(fontFamily = family))
  BasicText(apps, Modifier.padding(top = stage.dp(8f)).then(mark), stage.sandStyle(16f, FontWeight.Medium, 1.4f).copy(fontFamily = family))
}

/** «Scarica Pampa Store»: che cosa si scarica e a che cosa serve. Con due colonne la spiegazione sta accanto. */
@Composable
internal fun StoreButton(stage: Stage, title: String, line: String, wide: Boolean, onOpen: () -> Unit, mark: Modifier, modifier: Modifier = Modifier) {
  val shape = stage.round(30f)
  val family = MaterialTheme.typography.bodyLarge.fontFamily
  if (wide) Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(stage.dp(250f)).heightIn(min = stage.dp(64f)).pressablePanel(shape, onOpen).padding(horizontal = stage.dp(22f), vertical = stage.dp(10f)), Alignment.CenterStart) {
      PanelText(title, stage, 19f, weight = FontWeight.Bold)
    }
    BasicText(line, Modifier.padding(start = stage.dp(22f)).then(mark), stage.sandStyle(16f).copy(fontFamily = family))
  } else Column(
    modifier.heightIn(min = stage.dp(64f)).pressablePanel(shape, onOpen).padding(horizontal = stage.dp(22f), vertical = stage.dp(16f)),
    verticalArrangement = Arrangement.Center,
  ) {
    PanelText(title, stage, 17.5f, weight = FontWeight.Bold)
    PanelText(line, stage, 14f)
  }
}

/** Un titolo di sezione sulla sabbia, che il lettore di schermo sa essere un titolo. */
@Composable
internal fun Heading(stage: Stage, text: String, size: Float, modifier: Modifier = Modifier) =
  BasicText(text, modifier.semantics { heading() }, stage.headingStyle(size))

/** GitHub e Documentazione: due pannelli affiancati, uno sotto l'altro col testo grande. */
@Composable
internal fun LinkButtons(stage: Stage, github: String, docs: String, height: Float, onGithub: () -> Unit, onDocs: () -> Unit, modifier: Modifier = Modifier) {
  val shape = stage.round(30f)
  @Composable fun One(text: String, onClick: () -> Unit, one: Modifier) =
    Box(one.heightIn(min = stage.dp(height)).pressablePanel(shape, onClick).padding(horizontal = stage.dp(12f), vertical = stage.dp(10f)), Alignment.Center) {
      PanelText(text, stage, 17f, weight = FontWeight.Bold)
    }
  // Affiancati si dividono la riga secondo quanto sono lunghi: a meta' e meta' «Documentazione» andava a capo a meta' parola.
  val measurer = rememberTextMeasurer()
  val word = TextStyle(fontSize = stage.type(17f), fontWeight = FontWeight.Bold, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
  fun share(text: String) = measurer.measure(text, word).size.width + stage.px(40f)
  if (stage.largeText) Column(modifier, verticalArrangement = Arrangement.spacedBy(stage.dp(12f))) {
    One(github, onGithub, Modifier.fillMaxWidth()); One(docs, onDocs, Modifier.fillMaxWidth())
  } else Row(modifier, horizontalArrangement = Arrangement.spacedBy(stage.dp(14f))) {
    One(github, onGithub, Modifier.weight(share(github))); One(docs, onDocs, Modifier.weight(share(docs)))
  }
}
