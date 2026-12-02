package dev.antigravity.fluidengine.viewer.graphics

import java.util.Locale

internal data class FontGlyphGroup(val label: String, val characters: String)

internal data class FontPreview(
  val hero: String,
  val sentence: String,
  val groups: List<FontGlyphGroup>,
  val scripts: List<String>,
  val languages: List<String>,
)

private const val Uppercase = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
private const val Lowercase = "abcdefghijklmnopqrstuvwxyz"
private const val Greek = "αβγδεζηθικλμνξοπρστυφχψω"
private const val Cyrillic = "абвгдежзийклмнопрстуфхцчшщъыьэюя"
private const val Hebrew = "אבגדהוזחטיךכלםמןנסעףפץצקרשת"
private const val Arabic = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي"

private fun scriptSamples(words: FluidGraphicsFontStrings) = listOf(
  FontGlyphGroup(words.greek, Greek),
  FontGlyphGroup(words.cyrillic, Cyrillic),
  FontGlyphGroup(words.hebrew, Hebrew),
  FontGlyphGroup(words.arabic, Arabic),
  FontGlyphGroup(words.devanagari, "अआइईउऊएकगचजटडतदनपबभमयरलवशसह"),
  FontGlyphGroup(words.kana, "あいうえおかきくけこさしすせそアイウエオカキクケコ"),
  FontGlyphGroup(words.han, "一二三十山水日月人文天地中大小"),
  FontGlyphGroup(words.hangul, "가나다라마바사아자차카타파하한글"),
)

/** La frase in lettere latine è quella delle parole ([FluidGraphicsFontStrings.latinSentence]); poi quelle delle altre scritture. */
private val otherSentences = listOf(
  "Τα γράμματα ζωντανεύουν",
  "Съешь ещё этих мягких булок",
  "אותיות יוצרות צורות",
  "الحروف ترسم كلمات",
  "अक्षर मिलकर शब्द बनाते हैं",
  "文字を組み合わせる",
  "文字描绘世界",
  "글자로 그림을 그려요",
)

/** Base letters checked in the Unicode map. The probes do not infer shaping or full language support. */
private fun languageAlphabets(words: FluidGraphicsFontStrings) = listOf(
  words.englishLanguage to Lowercase,
  words.italianLanguage to Lowercase + "àèéìòóù",
  words.frenchLanguage to Lowercase + "àâæçéèêëîïôœùûüÿ",
  words.spanishLanguage to Lowercase + "áéíñóúü",
  words.germanLanguage to Lowercase + "äöüß",
  words.portugueseLanguage to Lowercase + "áàâãçéêíóôõú",
  words.polishLanguage to Lowercase + "ąćęłńóśźż",
  words.greekLanguage to Greek + "ςάέήίόύώϊϋ",
  words.russianLanguage to Cyrillic + "ё",
  words.ukrainianLanguage to Cyrillic.filterNot { it in "ъыэ" } + "ґєії",
)

internal fun fontPreview(cmap: FontCmap?, words: FluidGraphicsFontStrings = FluidGraphicsStrings.current.fonts): FontPreview {
  fun available(group: FontGlyphGroup) = group.copy(characters = group.characters.filter { cmap != null && it.code in cmap })
  fun covers(text: String) = cmap != null && text.all { it.isWhitespace() || it.code in cmap }

  val latin = listOf(FontGlyphGroup(words.uppercase, Uppercase), FontGlyphGroup(words.lowercase, Lowercase)).map(::available)
  val scripts = scriptSamples(words).map(::available).filter { it.characters.isNotEmpty() }
  val letters = latin + scripts
  val groups = (letters + listOf(
    available(FontGlyphGroup(words.digits, "0123456789")),
    available(FontGlyphGroup(words.symbols, ".,:;!?-+()&@#%='/€")),
  )).filter { it.characters.isNotEmpty() }
  val hero = if (covers("Aa")) "Aa" else groups.firstOrNull()?.characters.orEmpty().take(2)
  val sentence = (listOf(words.latinSentence) + otherSentences).firstOrNull(::covers)
    ?: (letters.firstOrNull { it.characters.isNotEmpty() } ?: groups.firstOrNull())?.characters.orEmpty()
      .take(24).chunked(5).joinToString(" ")
  val detectedScripts = buildList {
    if (latin.any { it.characters.isNotEmpty() }) add(words.latin)
    addAll(scripts.map { it.label })
  }
  val languages = languageAlphabets(words).filter { (_, letters) ->
    covers(letters + letters.uppercase(Locale.ROOT))
  }.map { it.first }
  return FontPreview(hero, sentence, groups, detectedScripts, languages)
}
