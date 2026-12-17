package dev.antigravity.fluidengine.sample

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Prove multilingue del sample. Ogni scenario dichiara le sue lingue e usa il ripiego per le altre. */
class R39SampleResourcesTest {
  private val debug = File("src/debug/res")
  private val engine = File("../engine-ui/src/main/res/values")

  // Il tipo fa parte della chiave. Una stringa omonima non basta per un plurale.
  private fun keys(file: File): Set<String> {
    val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
    return (0 until nodes.length).mapNotNull { index ->
      val element = nodes.item(index) as? Element ?: return@mapNotNull null
      "${element.tagName}/${element.getAttribute("name")}"
    }.toSet().also { assertTrue("Nessuna risorsa in $file", it.isNotEmpty()) }
  }

  @Test fun leTreTraduzioniDiProvaSonoComplete() {
    for (name in listOf("f8p98_prova.xml", "f8p98_segnala.xml")) {
      val english = keys(debug.resolve("values/$name"))
      for (language in listOf("it", "de", "tr")) {
        assertEquals("$language · $name", english, keys(debug.resolve("values-$language/$name")))
      }
    }
  }

  @Test fun leTraduzioniParzialiHannoSempreUnaBase() {
    val appearance = keys(debug.resolve("values-fr/f8p117_appearance.xml"))
    val defaults = keys(debug.resolve("values/f8p117_appearance.xml"))
    assertEquals(emptySet<String>(), defaults - appearance)
    assertEquals(emptySet<String>(), appearance - keys(engine.resolve("fluid_appearance.xml")))
    val labels = keys(engine.resolve("fluid_labels.xml"))
    for (language in listOf("fr", "pt")) {
      val translated = keys(debug.resolve("values-$language/f8p119_labels.xml"))
      assertEquals(language, emptySet<String>(), translated - labels)
    }
  }
}
