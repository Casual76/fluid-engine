package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · I tipi dei chip che `hideChipMarkers` toglie dal testo: quelli di serie (`FluidMarkdownOptions.DefaultChipTypes`, gli
 * stessi di `ChipParser.KnownTypes` in `engine-ai`, che questo modulo non conosce) e quelli che l'app aggiunge con
 * `FluidMarkdownOptions.chipTypes`. Un tipo dell'app vale con e senza i due punti, uno dell'engine solo `promemoria` senza. Senza
 * dichiararli, i tipi dell'app restano testo.
 */
class R38MdChipTypesTest {
  private val app = FluidMarkdownOptions.DefaultChipTypes + setOf("radar", "page")

  private fun t(text: String) = FluidMdInline.Text(text)

  private fun inlines(text: String, options: FluidMarkdownOptions) = FluidMarkdownParser.inlines(text, options)

  @Test
  fun `i tipi di serie sono quelli del prompt di PampAI piu' segue, e promemoria non ha valore`() {
    assertEquals(setOf("apri", "url", "conversazione", "luogo", "impostazioni", "promemoria", "segue"), FluidMarkdownOptions.DefaultChipTypes)
    assertEquals(setOf("promemoria"), FluidMarkdownOptions.DefaultValuelessChipTypes)
    assertEquals(FluidMarkdownOptions.DefaultChipTypes, FluidMarkdownOptions().chipTypes)
    assertEquals(FluidMarkdownOptions.DefaultChipTypes, FluidMarkdownOptions(hideChipMarkers = true).chipTypes)
  }

  @Test
  fun `un tipo dell'app dichiarato si toglie, con e senza i due punti`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = app)
    assertEquals(listOf(t("a  b  c  d  e")), inlines("a [[radar]] b [[page:voti]] c [[radar:Bologna]] d [[luogo:nome]] e", options))
  }

  @Test
  fun `lo stesso tipo senza chipTypes resta testo`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true)
    val text = "a [[radar]] b [[page:voti]] c [[radar:Bologna]] d"
    assertEquals(listOf(t(text)), inlines(text, options))
  }

  @Test
  fun `l'elenco e tutto quello che l'app riconosce`() {
    val only = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = setOf("radar"))
    assertEquals(listOf(t("a  b [[apri:x]] c [[promemoria]]")), inlines("a [[radar]] b [[apri:x]] c [[promemoria]]", only))
    val none = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = emptySet())
    assertEquals(listOf(t("a [[radar]] b [[apri:x]]")), inlines("a [[radar]] b [[apri:x]]", none))
  }

  @Test
  fun `i nomi si leggono senza badare alle maiuscole e agli spazi, e i segni speciali non sono espressioni`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = setOf(" Radar ", "a.b", "", "con:due", "con[quadra"))
    assertEquals(listOf(t("a  b  c [[axb:y]]")), inlines("a [[RADAR]] b [[a.b:x]] c [[axb:y]]", options))
  }

  @Test
  fun `un tipo dell'app dentro il codice resta, come gli altri`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = app)
    assertEquals(
      listOf(t("Usa "), FluidMdInline.Code("[[radar]]"), t(" e ")),
      inlines("Usa `[[radar]]` e [[page:voti]]", options),
    )
    val blocks = FluidMarkdownParser.parse("```\n[[radar]]\n```\n\n[[radar]]", options)
    assertEquals(FluidMdBlock.CodeBlock(null, "[[radar]]", closed = true), blocks.first())
  }

  @Test
  fun `plainText segue i tipi delle opzioni`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = app)
    assertEquals("Piove.", FluidMarkdownParser.plainText("Piove. [[radar]] [[page:voti]]", options = options).trim())
    assertEquals(
      "Piove. [[radar]] [[page:voti]]",
      FluidMarkdownParser.plainText("Piove. [[radar]] [[page:voti]]", options = FluidMarkdownOptions(hideChipMarkers = true)),
    )
  }

  @Test
  fun `un valore vuoto non e un marcatore per i tipi che vogliono un valore, e uno senza valore si`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true)
    val text = "a [[apri:]] b [[apri:   ]] c [[url:]] d [[segue:]]"
    assertEquals(listOf(t(text)), inlines(text, options))
    assertEquals(listOf(t("a  b  c")), inlines("a [[promemoria:]] b [[promemoria: ]] c", options))
  }

  @Test
  fun `un marcatore dentro un altro non lascia avanzi, ma un guscio scritto da solo resta`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true)
    assertEquals(listOf(t("a ")), inlines("a [[apri:[[segue:[[url:x]]]]]]", options))
    assertEquals(listOf(t("a [[apri:]] ")), inlines("a [[apri:]] [[apri:[[url:x]]]]", options))
  }

  @Test
  fun `un tipo di serie che l'app ripassa resta col suo comportamento, e un elenco vuoto spegne tutto`() {
    val options = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = FluidMarkdownOptions.DefaultChipTypes + setOf("apri", "url", "radar"))
    assertEquals(
      listOf(t("a [[apri]] b [[url]] c  d  e  f  g [[url:]]")),
      inlines("a [[apri]] b [[url]] c [[promemoria]] d [[radar]] e [[apri:x]] f [[radar:y]] g [[url:]]", options),
    )
    val none = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = emptySet())
    assertEquals(listOf(t("a [[apri:x]] b [[segue:y]] c [[promemoria]]")), inlines("a [[apri:x]] b [[segue:y]] c [[promemoria]]", none))
  }

  // --- Le firme di R37 restano ------------------------------------------------------------------------------------------

  @Test
  fun `le firme di R37 di FluidMarkdownOptions restano nel bytecode`() {
    val cls = FluidMarkdownOptions::class.java
    val int = Int::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val r37 = listOf(bool, String::class.java)
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 })
    assertTrue(
      cls.declaredConstructors.any {
        val p = it.parameterTypes.toList()
        p.size == r37.size + 2 && p.take(r37.size) == r37 && p[r37.size] == int && p.last().simpleName == "DefaultConstructorMarker"
      },
    )
    assertTrue(cls.declaredConstructors.any { it.parameterTypes.toList() == r37 + Set::class.java })
    val copy = cls.declaredMethods.single { it.name == "copy" && it.parameterTypes.toList() == r37 }
    assertTrue(cls.declaredMethods.any { it.name == "copy\$default" && it.parameterTypes.toList() == listOf(cls) + r37 + listOf(int, Any::class.java) })
    for (n in 1..2) assertTrue("component$n", cls.declaredMethods.any { it.name == "component$n" && it.parameterCount == 0 })
    // La `copy` di R37, dal bytecode, tiene i tipi della richiesta di partenza.
    val custom = FluidMarkdownOptions(hideChipMarkers = true, chipTypes = setOf("radar"))
    val copied = copy.invoke(custom, false, "\\n") as FluidMarkdownOptions
    assertFalse(copied.hideChipMarkers)
    assertEquals("\\n", copied.softBreak)
    assertEquals(setOf("radar"), copied.chipTypes)
    // Il costruttore di R37, dal bytecode, ha i tipi di serie.
    val old = cls.declaredConstructors.single { it.parameterTypes.toList() == r37 }
    assertEquals(FluidMarkdownOptions.DefaultChipTypes, (old.newInstance(true, " ") as FluidMarkdownOptions).chipTypes)
  }
}
