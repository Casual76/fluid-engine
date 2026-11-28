package dev.antigravity.fluidengine.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · Il lettore Markdown e i blocchi di codice (`review\R4\w3\sol.md` n. 7). Come in CommonMark («Fenced code
 * blocks»), il recinto si chiude solo con una riga che dopo i segni ha soltanto spazi o tab: una riga `~~~bash` dentro un
 * blocco aperto con `~~~` è testo, non la chiusura.
 */
class FluidRichTextR4Test {
  private fun lines(markdown: String) = FluidRichTextMarkdown.read(markdown).text.split('\n')

  @Test fun unaRigaConTestoDopoLeTildeResta_nelBlocco() {
    val doc = FluidRichTextMarkdown.read("~~~\n~~~bash\necho **ciao**\n~~~\n**dopo**")
    assertEquals(listOf("~~~bash", "echo **ciao**", "dopo"), doc.text.split('\n'))
    assertFalse("il codice resta testo", doc.formatAt(doc.text.indexOf("ciao")).bold)
    assertTrue("dopo il blocco la formattazione torna", doc.formatAt(doc.text.indexOf("dopo")).bold)
  }

  @Test fun ancheConGliAccentiGravi() {
    assertEquals(listOf("```kotlin", "val x = 1", "fine"), lines("```\n```kotlin\nval x = 1\n```\nfine"))
  }

  @Test fun unRecintoPiùLungoConTestoDopoNonChiude() {
    assertEquals(listOf("~~~~~ no", "~~~~ ~", "fuori"), lines("~~~~\n~~~~~ no\n~~~~ ~\n~~~~\nfuori"))
  }

  @Test fun spaziETabDopoIlRecintoChiudono() {
    assertEquals(listOf("dentro", "fuori"), lines("~~~\ndentro\n~~~~  \t \nfuori"))
    assertEquals(listOf("dentro", "fuori"), lines("```\ndentro\n   ```\nfuori"))
  }
}
