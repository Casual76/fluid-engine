package dev.antigravity.fluidglass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.sceneOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractsTest {
  private val windows = mapOf(
    "telefono" to Stage(IntSize(1080, 2340), Density(3f)), "tablet sdraiato" to Stage(IntSize(2560, 1600), Density(2.125f)), "tablet in piedi" to Stage(IntSize(1600, 2560), Density(2.125f)),
    "mezzo tablet" to Stage(IntSize(1270, 1600), Density(2.125f)), "testo al 200%" to Stage(IntSize(1080, 2340), Density(3f, 2f)),
  )

  @Test fun `le chiavi dei passi non cambiano mai`() {
    assertEquals(listOf("drop", "sun", "shade", "split", "draw", "throw", "place", "collect", "engine"), Step.entries.map { it.key })
    Step.entries.forEach { assertEquals(it, Step.of(it.key)) }
    assertEquals(listOf("duna", "cratere", "costa"), PlaceKeys)
    assertEquals(8, Step.Collect.number)
  }

  @Test fun `l'invito avvisa chi vuole sapere quando il dito si posa, e gli altri non se ne accorgono`() {
    var touches = 0
    assertNull(InviteGesture { Offset.Zero }.onTouch); assertNull(InviteGesture(false) { Offset.Zero }.onTouch)
    InviteGesture(onTouch = { touches++ }) { Offset(it, 0f) }.let { it.onTouch!!(); assertTrue(it.accompanies); assertEquals(Offset(1f, 0f), it.path(1f)) }
    assertEquals(1, touches)
  }

  @Test fun `la posa di ogni passo e' una funzione pura e sta dentro lo schermo`() {
    for ((name, stage) in windows) for (step in Step.entries) {
      val pose = sceneOf(step).pose(stage)
      assertEquals("$step", pose, sceneOf(step).pose(stage.copy()))
      if (step == Step.Collect) continue // Il luogo aperto e' piu' grande della finestra: e' il suo mestiere.
      pose.pieces.forEach { val f = it.frame; assertTrue("$step, $name: $f in ${stage.size}", f.left >= 0f && f.top >= 0f && f.right <= stage.size.width && f.bottom <= stage.size.height) }
    }
  }

  @Test fun `le barre di sistema non spostano la posa`() {
    val a = windows.getValue("telefono"); val b = a.copy(insets = IntRect(0, 120, 0, 144))
    Step.entries.forEach { assertEquals(sceneOf(it).pose(a), sceneOf(it).pose(b)) }
  }

  @Test fun `il testo grande segue la tabella di Android`() {
    assertEquals(44f, Stage.scaledType(44f, 1f), 0f); assertEquals(50.4f, Stage.scaledType(44f, 2f), .01f); assertEquals(47.2f, Stage.scaledType(44f, 1.5f), .01f)
    assertEquals(28f, Stage.scaledType(16f, 2f), .01f)
  }

  /** Le chiavi di `values/` e `values-it/` sono le stesse, tranne quelle che non si traducono. */
  @Test fun `italiano e inglese hanno le stesse frasi`() {
    fun keys(folder: String) = File("src/main/res/$folder").listFiles { f -> f.name.startsWith("strings") }!!.flatMap { f ->
      Regex("""<string name="(\w+)"([^>]*)>""").findAll(f.readText()).filter { "translatable=\"false\"" !in it.groupValues[2] }.map { it.groupValues[1] }
    }.toSortedSet()
    val english = keys("values"); assertTrue(english.size > 30); assertEquals(english, keys("values-it"))
  }
}
