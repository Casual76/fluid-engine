package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidManifestoText
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.FluidStoryScope
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// F8.99 · Il visore di storie (FY-10 di Fluidify), l'aurora coi colori della storia (FY-11) e il testo «manifesto» (FY-12),
// nella pagina «Elementi nuovi»: quattro storie di prova, coi colori diversi, un numero enorme, un titolo lungo e un
// paragrafo lungo con un tasto in fondo. Le storie si aprono da sole all'ingresso della scena; chiuse, «Guarda le storie»
// le riapre. I colori delle storie sono dati, come quelli di Spotify nel Wrapped di Fluidify.

internal val F8p99Section = NewElementSection(
  pack = "F8.99",
  title = "Storie",
  scenes = listOf(
    NewElementScene(
      "storie", "Le storie",
      "Quattro storie di prova a tutto schermo, sopra la barra delle schede. Tocca a destra per andare avanti e a sinistra " +
        "per tornare, tieni premuto per fermare (le barre spariscono), trascina giù per chiudere. Sotto, lo sfondo vivo prende " +
        "i colori di ogni storia; i numeri e i titoli sono il testo «manifesto», che non esce mai dallo schermo.",
    ) { onBack -> F8p99StoriesScene(onBack) },
  ),
  detail = "Il visore di storie, l'aurora coi colori dati e il testo «manifesto»",
)

/** I tag dei test della scena. */
internal object F8p99Tags {
  const val Screen = "f8p99:schermata"
  const val Open = "f8p99:apri"
  const val Listen = "f8p99:ascolta"
}

/** Le storie di prova (le stesse delle prove): colori diversi, un numero enorme, un titolo lungo, un testo lungo. */
internal object F8p99Stories {
  val Night = Color(0xFF0B1E3F)
  val Lilac = Color(0xFFA1A2F7)
  val Green = Color(0xFF1ED760)
  val Lime = Color(0xFFCDF564)
  val Ink = Color(0xFF0A0A0A)
  val Blush = Color(0xFFFFD6E3)
  val Rose = Color(0xFFD81B60)
  val Coal = Color(0xFF121212)
  val Sun = Color(0xFFFFD60A)

  /** Le quattro storie; [onListen] è il tasto in fondo alla terza. */
  fun all(onListen: () -> Unit): List<FluidStory> = listOf(
    FluidStory(
      key = "anno",
      description = "Il tuo 2026 in musica. Un anno di canzoni, in quattro storie.",
      // La prima resta 15 s (le altre i 7 di serie): è quella che si guarda entrando, e il bilancio della scena
      // (`f8p99.bilancio`) misura così una storia sola, senza un passaggio a metà della posa.
      durationMillis = 15_000L,
      ground = Night,
      accent = Lilac,
    ) { Centered { Title("Il tuo 2026 in musica", "Un anno di canzoni, in quattro storie") } },
    FluidStory(
      key = "minuti",
      description = "Hai ascoltato 48.213 minuti, più del 92% di chi ascolta.",
      ground = Green,
      // L'accento colora lo sfondo vivo (aloni chiari sul verde); le parole sono nell'inchiostro, nero.
      accent = Lime,
      ink = Ink,
    ) {
      Centered {
        FluidManifestoText(
          "48.213",
          style = FluidTextStyles.manifestoNumeric,
          color = ink,
          maxLines = 1,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("minuti di ascolto, più del 92% di chi ascolta", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
      }
    },
    FluidStory(
      key = "canzoni",
      description = "Le canzoni che non hai mai smesso di ascoltare. In primavera una sola canzone ha riempito le tue mattine, " +
        "e d'estate hai scoperto tre artisti nuovi. Ascolta la playlist.",
      ground = Blush,
      accent = Rose,
      footer = {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
          FluidButton(text = "Ascolta la playlist", onClick = onListen, modifier = Modifier.testTag(F8p99Tags.Listen))
        }
      },
    ) {
      Centered {
        FluidManifestoText("Le canzoni che non hai mai smesso di ascoltare", style = FluidTextStyles.manifestoSmall, color = accent)
        Text(
          "In primavera una sola canzone ha riempito le tue mattine, e d'estate hai scoperto tre artisti nuovi: un anno lungo, " +
            "pieno di ritorni, con una playlist che è cresciuta con te mese dopo mese.",
          style = MaterialTheme.typography.bodyLarge,
        )
      }
    },
    FluidStory(
      key = "secondi",
      description = "1.234.567 secondi di musica. Grazie per aver ascoltato.",
      ground = Coal,
      accent = Sun,
    ) {
      Centered {
        FluidManifestoText(
          "1.234.567",
          style = FluidTextStyles.manifestoNumeric,
          color = accent,
          maxLines = 1,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("secondi di musica. Grazie per aver ascoltato.", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
      }
    },
  )
}

@Composable
private fun FluidStoryScope.Title(title: String, subtitle: String) {
  FluidManifestoText(title, style = FluidTextStyles.manifestoLarge, color = accent, modifier = Modifier.fillMaxWidth())
  Text(subtitle, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
  ) { content() }
}

@Composable
private fun F8p99StoriesScene(onBack: () -> Unit) {
  // Aperte all'ingresso della scena (e dopo una rotazione, se lo erano).
  var open by rememberSaveable { mutableStateOf(true) }
  var listened by rememberSaveable { mutableStateOf(0) }
  val state = rememberFluidStoriesState()
  val stories = remember { F8p99Stories.all(onListen = { listened++ }) }
  FluidScreen(title = "Storie", onBack = onBack, modifier = Modifier.testTag(F8p99Tags.Screen)) {
    item(key = "intro") {
      FluidSectionFootnote(
        "Le storie stanno sopra tutto, anche sopra la barra delle schede. Tocca a destra per andare avanti, a sinistra per " +
          "tornare; tieni premuto per fermare; trascina giù per chiudere. Con TalkBack non vanno avanti da sole.",
      )
    }
    item(key = "rows") {
      FluidListGroup {
        FluidListRow(
          title = "Guarda le storie",
          subtitle = if (listened == 0) "Quattro storie di prova" else "«Ascolta la playlist» toccato $listened volte",
          modifier = Modifier.testTag(F8p99Tags.Open),
          onClick = { open = true },
        )
      }
    }
  }
  FluidStories(
    visible = open,
    stories = stories,
    onDismissRequest = { open = false },
    state = state,
    title = "Wrapped 2026",
    hapticOnChange = true,
  )
}
