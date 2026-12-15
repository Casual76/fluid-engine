package dev.antigravity.fluidengine.editor.select

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R39 · E-153 (Pampa Archive, F11.1) · Le coordinate Maven delle librerie di `engine-editor-select` (MediaPipe, Protocol
 * Buffers, Guava, Flogger), uguali in italiano e in inglese. Il modello MagicTouch è un dato, non una libreria Maven: nessuna
 * coordinata.
 */
class R39E153EditorSelectMavenTest {
  private val expected = mapOf(
    "MediaPipe Tasks Vision" to listOf("com.google.mediapipe:tasks-vision", "com.google.mediapipe:tasks-core"),
    "Protocol Buffers (JavaLite)" to listOf("com.google.protobuf:protobuf-javalite"),
    "Guava" to listOf("com.google.guava:guava"),
    "Flogger" to listOf("com.google.flogger:flogger", "com.google.flogger:flogger-system-backend"),
  )

  @Test fun `le librerie Maven hanno le loro coordinate e il modello nessuna, in italiano`() {
    val byName = FluidEditorSelectLicensesItalian.associateBy { it.name }
    for ((name, coordinates) in expected) assertEquals(name, coordinates, byName.getValue(name).mavenCoordinates)
    assertNull(byName.getValue("MagicTouch (Interactive Segmenter)").maven)
  }

  @Test fun `l'inglese dice le stesse coordinate, voce per voce`() {
    assertEquals(FluidEditorSelectLicensesItalian.map { it.name }, FluidEditorSelectLicensesEnglish.map { it.name })
    assertEquals(FluidEditorSelectLicensesItalian.map { it.maven }, FluidEditorSelectLicensesEnglish.map { it.maven })
  }
}
