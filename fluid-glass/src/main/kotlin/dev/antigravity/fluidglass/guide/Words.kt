package dev.antigravity.fluidglass.guide

import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Typeface
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.StageWords
import dev.antigravity.fluidglass.contract.Step
import kotlin.math.max
import kotlin.math.min

/** Quanto spazio serve al vetro, in altezza: tre luoghi che si toccano ancora bene col dito. */
private const val Enough = 150f
/** La frase non scende mai sotto una scritta da 24, ingrandita come vuole il telefono. */
private const val Least = 24f

/**
 * Le frasi del guscio misurate col loro carattere, nella lingua di [resources]. Di solito il corpo e' quello di sempre; dove fra i tasti e la frase
 * resterebbero meno di [Enough] dp cede la frase, fino a [Least].
 */
internal fun measureWords(resources: Resources, stage: Stage): StageWords {
  val phrase = Paint().apply { typeface = resources.getFont(R.font.gabarito_extrabold); letterSpacing = PhraseSpacing; textSize = 1000f }
  val number = Paint().apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textSize = 1000f }
  val count = (2..Step.Count).maxOf { number.measureText(resources.getString(R.string.step_count, it, Step.Count)) } / 1000f * 1.06f *
    Stage.scaledType(if (stage.landscape) 18f else 16f, stage.density.fontScale)

  fun at(size: Float): StageWords {
    /** Va a capo come lo scrive [PhraseLines]: riga per riga, parola per parola. */
    fun measure(text: String): StageWords.Phrase {
      var wide = 0f; var lines = 0
      for (row in text.split('\n')) {
        var line = 0f; lines++
        for (word in row.split(' ')) {
          val next = phrase.measureText(if (line == 0f) word else " $word") / 1000f * size
          if (line > 0f && line + next > stage.phraseWidth) { wide = max(wide, line); lines++; line = phrase.measureText(word) / 1000f * size } else line += next
        }
        wide = max(wide, line)
      }
      return StageWords.Phrase(min(wide, stage.phraseWidth), lines)
    }
    return StageWords(size, Step.entries.mapNotNull { step ->
      val all = (listOfNotNull(phraseOf(step)) + if (step == Step.Collect) listOf(R.string.step_collected) else emptyList()).map { measure(resources.getString(it)) }
      if (all.isEmpty()) null else step to StageWords.Phrase(all.maxOf { it.width }, all.maxOf { it.lines })
    }.toMap(), count)
  }

  var size = stage.fullPhrase; val least = min(size, Stage.scaledType(Least, stage.density.fontScale)); var words = at(size)
  while (!stage.landscape && size > least && Step.entries.minOf { stage.copy(words = words).free(it).height } < stage.px(Enough)) { size = max(least, size * .92f); words = at(size) }
  return words
}
