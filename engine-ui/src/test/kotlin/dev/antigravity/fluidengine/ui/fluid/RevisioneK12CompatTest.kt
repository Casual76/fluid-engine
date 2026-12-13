package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertTrue
import org.junit.Test

/** Prova della revisione (temporanea): le firme JVM di FluidVoiceGlowStyle che un'app compilata sulla 3.1.3 chiama. */
class RevisioneK12CompatTest {
  @Test fun theOldSignaturesOfTheStyleAreStillThere() {
    val c = FluidVoiceGlowStyle::class.java
    val ctors = c.declaredConstructors.map { k -> "${java.lang.reflect.Modifier.toString(k.modifiers)} <init>(${k.parameterTypes.joinToString { it.simpleName }})" }
    val copies = c.declaredMethods.filter { it.name.startsWith("copy") }.map { m -> "${m.name}(${m.parameterTypes.joinToString { it.simpleName }})" }
    ctors.forEach { println("R3 costruttore: $it") }
    copies.forEach { println("R3 copy: $it") }
    // Alla 3.1.3 lo stile aveva 17 campi: il costruttore pubblico sintetico (Dp è una value class) ha 17 + marker,
    // quello coi valori di serie 17 + maschera + marker.
    val marker = "DefaultConstructorMarker"
    val k = c.declaredConstructors.map { it.parameterTypes.map { t -> t.simpleName } }
    assertTrue("manca <init>(17 campi, marker): $ctors", k.any { it.size == 18 && it.last() == marker && it[16] == "boolean" })
    assertTrue("manca <init>(17 campi, int, marker): $ctors", k.any { it.size == 19 && it.last() == marker && it[17] == "int" && it[16] == "boolean" })
    assertTrue("manca copy di 17 campi: $copies", c.declaredMethods.any { it.name.startsWith("copy") && !it.name.contains("default") && it.parameterCount == 17 })
  }
}
