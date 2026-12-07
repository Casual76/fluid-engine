package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupOrientation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupText
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroups
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FormatBold
import dev.antigravity.fluidengine.ui.fluid.icons.FormatItalic
import dev.antigravity.fluidengine.ui.fluid.icons.FormatUnderlined
import dev.antigravity.fluidengine.ui.fluid.icons.Pause
import dev.antigravity.fluidengine.ui.fluid.icons.PlayArrow
import dev.antigravity.fluidengine.ui.fluid.icons.Redo
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.icons.Tune
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode

// F8.137 · Tasti di vetro 0-lag & Gruppi di tasti (Ondata A · P2):
// vetrina interattiva con tasti a latenza 0 e scambio etichetta 250 ms, gruppi in corpo di vetro unico
// (orizzontale pillola, verticale impilato con angoli concentrici, gruppi annidati con gap 8 dp, separatori
// a mezza altezza, reveal icona→parola) e capsula flottante con risposta coesa.

internal val F8p137Section = NewElementSection(
  pack = "F8.137",
  title = "Tasti 0-lag e gruppi di vetro",
  scenes = listOf(
    NewElementScene(
      id = "tasti-vetro-gruppi",
      title = "Tasti 0-lag e FluidGlassButtonGroup",
      detail = "Risposta al frame 0 con fisica elastica, scambio etichetta 250 ms, gruppi orizzontali e verticali " +
        "con angoli concentrici, separatori, gruppi annidati e reveal icona→parola.",
    ) { onBack -> F8p137ButtonsAndGroupsScene(onBack) },
  ),
  detail = "Tasti di vetro a latenza zero e gruppi in un unico corpo di vetro condiviso",
)

internal object F8p137Tags {
  const val SwapButton = "f8p137:swap-button"
  const val HorizontalGroup = "f8p137:horizontal-group"
  const val RevealGroup = "f8p137:reveal-group"
  const val VerticalGroup = "f8p137:vertical-group"
  const val NestedGroups = "f8p137:nested-groups"
  const val Capsule = "f8p137:capsule"
}

@Composable
internal fun F8p137ButtonsAndGroupsScene(onBack: () -> Unit) {
  var saved by remember { mutableStateOf(false) }
  var playing by remember { mutableStateOf(false) }
  var bold by remember { mutableStateOf(true) }
  var italic by remember { mutableStateOf(false) }
  var underline by remember { mutableStateOf(false) }
  var zoomPercent by remember { mutableIntStateOf(100) }
  var activeReveal by remember { mutableIntStateOf(0) }
  var verticalSelected by remember { mutableIntStateOf(0) }
  val dark = GlassDefaults.isDarkSurface()

  FluidScreen(
    title = "Tasti 0-lag e gruppi",
    subtitle = "F8.137 · un solo corpo di vetro, zero vetro-su-vetro",
    onBack = onBack,
    toolbar = { title(FluidToolbarTitleMode.Inline) },
  ) {
    item(key = "palco") {
      val stageBackdrop = rememberGlassBackdrop()
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(620.dp),
      ) {
        F8p137BackdropPattern(
          modifier = Modifier.fillMaxSize().glassBackdropSource(stageBackdrop),
          dark = dark,
        )
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
          ) {
            FluidSectionHeader(title = "Tasti singoli 0-lag + scambio 250 ms")
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FluidGlassButton(
                text = if (saved) "Salvato" else "Salva",
                onClick = { saved = !saved },
                modifier = Modifier.testTag(F8p137Tags.SwapButton),
                backdrop = stageBackdrop,
                leading = { FluidIcon(if (saved) FluidIcons.Check else FluidIcons.Save, null) },
              )
              FluidGlassButton(
                text = if (playing) "Pausa" else "Riproduci",
                onClick = { playing = !playing },
                backdrop = stageBackdrop,
                style = FluidGlassButtonStyle.Prominent,
                leading = { FluidIcon(if (playing) FluidIcons.Pause else FluidIcons.PlayArrow, null) },
              )
              FluidGlassIconButton(
                onClick = { zoomPercent = if (zoomPercent >= 150) 75 else zoomPercent + 25 },
                backdrop = stageBackdrop,
              ) {
                FluidIcon(FluidIcons.Add, "Aumenta zoom")
              }
            }

            FluidSectionHeader(title = "Gruppo orizzontale + separatori + testo")
            FluidGlassButtonGroup(
              modifier = Modifier.testTag(F8p137Tags.HorizontalGroup),
              backdrop = stageBackdrop,
              label = "Formattazione",
            ) {
              FluidGlassButtonGroupItem(
                icon = FluidIcons.FormatBold,
                contentDescription = "Grassetto",
                selected = bold,
                onClick = { bold = !bold },
              )
              FluidGlassButtonGroupItem(
                icon = FluidIcons.FormatItalic,
                contentDescription = "Corsivo",
                selected = italic,
                onClick = { italic = !italic },
              )
              FluidGlassButtonGroupItem(
                icon = FluidIcons.FormatUnderlined,
                contentDescription = "Sottolineato",
                selected = underline,
                onClick = { underline = !underline },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupText(text = "$zoomPercent%")
            }

            FluidSectionHeader(title = "Reveal fluido icona→parola")
            FluidGlassButtonGroup(
              modifier = Modifier.testTag(F8p137Tags.RevealGroup),
              backdrop = stageBackdrop,
              label = "Azioni con reveal",
            ) {
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Edit,
                contentDescription = "Modifica",
                reveal = "Modifica",
                selected = activeReveal == 0,
                onClick = { activeReveal = 0 },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Share,
                contentDescription = "Condividi",
                reveal = "Condividi",
                selected = activeReveal == 1,
                onClick = { activeReveal = 1 },
              )
              FluidGlassButtonGroupSeparator()
              FluidGlassButtonGroupItem(
                icon = FluidIcons.Favorite,
                contentDescription = "Preferito",
                reveal = "Preferito",
                selected = activeReveal == 2,
                onClick = { activeReveal = 2 },
              )
            }

            FluidSectionHeader(title = "Verticale concentrico e gruppi annidati")
            Row(
              horizontalArrangement = Arrangement.spacedBy(16.dp),
              verticalAlignment = Alignment.Top,
            ) {
              FluidGlassButtonGroup(
                modifier = Modifier.testTag(F8p137Tags.VerticalGroup),
                backdrop = stageBackdrop,
                orientation = FluidGlassButtonGroupOrientation.Vertical,
                label = "Strumenti verticali",
              ) {
                FluidGlassButtonGroupItem(
                  text = "Cerca",
                  leading = { FluidIcon(FluidIcons.Search, null) },
                  selected = verticalSelected == 0,
                  onClick = { verticalSelected = 0 },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  text = "Regola",
                  leading = { FluidIcon(FluidIcons.Tune, null) },
                  selected = verticalSelected == 1,
                  onClick = { verticalSelected = 1 },
                )
                FluidGlassButtonGroupSeparator()
                FluidGlassButtonGroupItem(
                  text = "Opzioni",
                  leading = { FluidIcon(FluidIcons.Settings, null) },
                  selected = verticalSelected == 2,
                  onClick = { verticalSelected = 2 },
                )
              }

              Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FluidGlassButtonGroups(
                  modifier = Modifier.testTag(F8p137Tags.NestedGroups),
                  backdrop = stageBackdrop,
                ) {
                  FluidGlassButtonGroup(label = "Cronologia") {
                    FluidGlassButtonGroupItem(FluidIcons.Undo, "Annulla", onClick = {})
                    FluidGlassButtonGroupSeparator()
                    FluidGlassButtonGroupItem(FluidIcons.Redo, "Ripeti", onClick = {})
                  }
                  FluidGlassButtonGroup(label = "Eliminazione") {
                    FluidGlassButtonGroupItem(
                      icon = FluidIcons.Delete,
                      contentDescription = "Elimina",
                      destructive = true,
                      onClick = {},
                    )
                  }
                }

                FluidFloatingCapsule(
                  modifier = Modifier.testTag(F8p137Tags.Capsule),
                  backdrop = stageBackdrop,
                ) {
                  FluidCapsuleAction(FluidIcons.Star, "Stella", onClick = {}, selected = saved)
                  FluidGlassButtonGroupSeparator()
                  FluidCapsuleAction(FluidIcons.Share, "Condividi", onClick = {})
                  FluidCapsuleAction(FluidIcons.Delete, "Elimina", destructive = true, onClick = {})
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun F8p137BackdropPattern(modifier: Modifier, dark: Boolean) {
  val colors = if (dark) {
    listOf(Color(0xFF0E182B), Color(0xFF1F3557), Color(0xFF2D1E42), Color(0xFF12262A))
  } else {
    listOf(Color(0xFF4A90E2), Color(0xFF7B61FF), Color(0xFFF39C6B), Color(0xFF2BB3A3))
  }
  Canvas(modifier.background(Brush.linearGradient(colors))) {
    val step = 36.dp.toPx()
    val lineColor = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.22f)
    var x = 0f
    while (x < size.width) {
      drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
      x += step
    }
    var y = 0f
    while (y < size.height) {
      drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
      y += step
    }
    drawCircle(
      color = if (dark) Color(0xFF4CC9F0).copy(alpha = 0.28f) else Color(0xFFFFE066).copy(alpha = 0.45f),
      radius = size.minDimension * 0.32f,
      center = Offset(size.width * 0.26f, size.height * 0.26f),
    )
    drawCircle(
      color = if (dark) Color(0xFFF72585).copy(alpha = 0.24f) else Color(0xFFFF6B9D).copy(alpha = 0.36f),
      radius = size.minDimension * 0.36f,
      center = Offset(size.width * 0.78f, size.height * 0.66f),
    )
  }
}
