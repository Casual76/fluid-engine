package dev.antigravity.fluidengine.files

import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * R4 · W4 opus 12 (F8.18): il campo di ricerca di una cartella diceva «Cerca in In Fluid Glass», perché la cartella
 * dell'app si chiama alla maniera di «Su iPhone». Come in File di iOS, il campo dice «Cerca»: il titolo della pagina
 * dice già dove si cerca.
 */
class R4FileSearchPromptTest {
  @Test fun ilCampoNonRipeteLaPreposizione() {
    val doubled = Regex("""(?i)\b(in|su|da|nel|sul)\s+(in|su|da|nel|sul)\b""")
    val strings = FluidFileBrowserStrings()
    for (folder in listOf("In Fluid Glass", "Su iPhone", "Download", "Nel telefono")) {
      val prompt = strings.searchIn(folder)
      assertFalse("«$prompt»", doubled.containsMatchIn(prompt))
    }
  }
}
