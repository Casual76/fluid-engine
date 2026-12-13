package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDictationText
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPalette
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme

/** K-14 · La scena del testo dal vivo, con il proprio pacchetto nella pagina «Elementi nuovi». */
internal val LiveDictationScene = NewElementScene(
  "testo-dal-vivo", "Testo dal vivo", "Le parole dettate sopra la luce che si muove: toccale per inserirle così come sono.",
) { LiveDictationPage(it) }

internal val LiveDictationSection = NewElementSection(
  pack = "K-14",
  title = "Dettatura dal vivo",
  detail = "Le parole dette senza fondo sopra la luce, con alone del foglio e tocco «inserisci così com'è».",
  scenes = listOf(LiveDictationScene),
)

/** I tag delle prove. */
internal object LiveDictationTags {
  const val Zone = "testo-dal-vivo:zona"
  const val Inserted = "testo-dal-vivo:inserito"
}

/** La frase simulata: una parola ogni [LiveDictationScript.WordMillis], più di quattro righe, poi ricomincia. */
internal object LiveDictationScript {
  val Words = ("che tempo farà domani a Firenze, e se piove porto l'ombrello o prendo il tram fino alla stazione " +
    "di Santa Maria Novella prima delle otto e mezza").split(' ')
  const val WordMillis = 380L
  const val RestMillis = 2_400L

  /** Le parole dette a [millis] dall'inizio del giro: il riconoscitore dà il finale e la parola in corso. */
  fun at(millis: Long): String {
    val cycle = Words.size * WordMillis + RestMillis
    val t = millis % cycle
    val count = (t / WordMillis + 1).toInt().coerceAtMost(Words.size)
    return Words.take(count).joinToString(" ")
  }
}

@Composable
private fun LiveDictationPage(onBack: () -> Unit) {
  var reduced by rememberSaveable { mutableStateOf(false) }
  var dark by rememberSaveable { mutableStateOf(true) }
  var paused by rememberSaveable { mutableStateOf(false) }
  var inserted by rememberSaveable { mutableStateOf<String?>(null) }
  var take by remember { mutableIntStateOf(0) }
  val still = reduced || LocalFluidMotionPolicy.current.reducedMotion
  FluidScreen(title = "Testo dal vivo", subtitle = "Dettatura simulata, senza microfono", onBack = onBack) {
    item(key = "zona") {
      key(take) {
        val signal = remember { VoiceSignalClock() }
        var millis by remember { mutableLongStateOf(0L) }
        var visible by remember { mutableStateOf(false) }
        val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val playing = visible && state.isAtLeast(Lifecycle.State.STARTED) && !paused
        // Un orologio solo, quello dei fotogrammi: la frase e la luce vanno allo stesso passo, anche nelle prove.
        LaunchedEffect(playing) {
          if (!playing) return@LaunchedEffect
          var prev = withFrameNanos { it }
          while (true) {
            val now = withFrameNanos { it }
            val step = (now - prev).coerceIn(0L, 50_000_000L)
            signal.seconds += step * 1e-9
            millis += step / 1_000_000L
            prev = now
          }
        }
        val scheme = remember(dark) { fluidColorScheme(EngineSettings(), isDark = dark) }
        val sheet = scheme.surfaceContainerLowest
        // Si ricompone a ogni parola, non a ogni fotogramma.
        val text by remember { derivedStateOf { LiveDictationScript.at(millis) } }
        Box(
          Modifier.fillMaxWidth().padding(vertical = 14.dp).onVisibilityChanged(minFractionVisible = .01f) { visible = it },
          contentAlignment = Alignment.Center,
        ) {
          Box(
            Modifier.widthIn(max = 393.dp).fillMaxWidth().height(300.dp)
              .clip(ContinuousCornerShape(FluidRadius.Group)).background(sheet),
          ) {
            // La luce che si muove sotto le parole, come nella zona dei tasti in dettatura.
            FluidVoiceGlow(
              level = { if (still) .7f else .45f + .55f * signal.read() },
              modifier = Modifier.matchParentSize(),
              style = FluidVoiceGlowStyle(
                preset = FluidVoiceGlowPreset.Mobile, palette = FluidVoiceGlowPalette.Ocean,
                cornerRadius = FluidRadius.Group,
              ),
              darkTheme = dark, paused = paused, reducedMotion = still,
            ) {}
            FluidLiveDictationText(
              text = text,
              haloColor = sheet,
              onCommit = {
                inserted = text
                take++
              },
              colors = FluidLiveDictationDefaults.colors(ink = scheme.onSurface, accent = scheme.primary),
              reducedMotion = still,
              modifier = Modifier.fillMaxSize().testTag(LiveDictationTags.Zone),
            )
          }
        }
      }
    }
    item(key = "inserito") {
      FluidListGroup {
        FluidListRow(
          title = "Inserito così com'è",
          subtitle = inserted ?: "Tocca le parole per inserirle",
          modifier = Modifier.testTag(LiveDictationTags.Inserted),
        )
      }
    }
    item(key = "comandi") {
      FluidListGroup {
        FluidToggleRow(title = "Pausa", checked = paused, onCheckedChange = { paused = it })
        FluidListDivider()
        FluidListRow(title = "Ricomincia la frase", subtitle = "Una parola ogni 380 ms", onClick = {
          take++
          paused = false
        })
        FluidListDivider()
        FluidToggleRow(title = "Inverti chiaro e scuro", checked = !dark, onCheckedChange = { dark = !it })
        FluidListDivider()
        FluidToggleRow(title = "Riduci movimento", checked = reduced, onCheckedChange = { reduced = it })
      }
      FluidSectionFootnote(
        "Le parole stanno senza fondo sopra la luce: le tiene leggibili l'alone del colore del foglio. Le ultime quattro " +
          "righe restano in vista, la parola appena detta è colorata per 0,9 s.",
      )
    }
  }
}

/** Il livello simulato della voce: la stessa battuta in ciclo della scena «Voice Glow». */
private class VoiceSignalClock {
  private val syllables = floatArrayOf(0f, .15f, .9f, .56f, .82f, .1f, 0f, .24f, .98f, .75f, .02f, .4f,
    .95f, .45f, .11f, 0f, .22f, .88f, .36f, 0f, 0f, 0f, 0f, 0f)
  var seconds = 0.0
  fun read(): Float {
    val p = (seconds * 4 % syllables.size).toFloat()
    val i = p.toInt().coerceAtMost(syllables.lastIndex)
    return syllables[i] + (syllables[(i + 1) % syllables.size] - syllables[i]) * (p - i)
  }
}
