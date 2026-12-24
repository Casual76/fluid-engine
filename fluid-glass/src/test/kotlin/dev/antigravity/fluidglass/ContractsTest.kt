package dev.antigravity.fluidglass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidglass.contract.GuidePose
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.StageWords
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.steps.sceneOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

  @Test fun `il titolo sta intero sullo schermo, anche nelle finestre divise`() {
    val split = mapOf("mezzo telefono" to Stage(IntSize(360, 390), Density(1f)), "mezzo tablet in piedi" to Stage(IntSize(602, 753), Density(1f)), "telefono piccolo al 200%" to Stage(IntSize(360, 640), Density(1f, 2f)))
    for ((name, stage) in windows + split) {
      val sand = stage.sand; val first = sand.titleLines.first()
      assertTrue("$name: comincia a ${first.baseline - .693f * first.size}", first.baseline - .693f * first.size >= 32f)
      assertTrue("$name: finisce a ${sand.titleEnd} di ${sand.width}", sand.titleEnd <= sand.width - sand.margin + .1f)
    }
    // Nelle finestre disegnate comanda la larghezza, come prima.
    assertEquals(312f / 2.249f, windows.getValue("telefono").sand.titleSize, .01f); assertEquals(336f, windows.getValue("telefono").sand.titleEnd, .01f)
  }

  /** Tutte le finestre delle foto, a testo normale e al 200%. Le scritte qui sono a stima: con quelle vere guarda `PercorsoTest`. */
  private val everywhere = listOf(360 to 780, 1205 to 753, 753 to 1205, 360 to 390, 602 to 753).flatMap { (w, h) -> listOf(1f, 2f).map { scale ->
    val stage = Stage(IntSize(w, h), Density(1f, scale))
    val size = if (h == 390 && scale == 2f) 36f else stage.phraseSize
    // Nelle due lingue solo queste due frasi vanno su tre righe, col testo grande.
    fun lines(step: Step) = if (scale == 2f && !stage.landscape && (step == Step.Shade || step == Step.Draw)) 3 else 2
    "$w x $h, testo $scale" to stage.copy(words = StageWords(size, Step.entries.dropLast(1).associateWith { StageWords.Phrase(minOf(stage.phraseWidth, size * if (it == Step.Sun) 3.7f else 6f), lines(it)) }, 46f * scale))
  } }

  @Test fun `nessuna posa tocca i tasti, il numero o la frase, in nessuna finestra`() {
    val wrong = ArrayList<String>()
    for ((name, stage) in everywhere) {
      for (step in Step.entries.filter { it != Step.Collect }) sceneOf(step).pose(stage).pieces.forEachIndexed { i, p -> stage.taken(step).forEach { if (Stage.distance(p, it) < 0f) wrong += "$name, $step: il pezzo $i $p tocca $it" } }
      stage.sand.let { s -> repeat(96) { val a = it * kotlin.math.PI.toFloat() / 48f; val sun = stage.circle(s.orbitX + kotlin.math.cos(a) * s.orbitA, s.orbitY + kotlin.math.sin(a) * s.orbitB, s.sunRadius)
        stage.taken(Step.Sun).forEach { t -> if (Stage.distance(sun, t) < 0f) wrong += "$name: il sole a $it tocca $t" } } }
      if (stage.sunny.height < 48f || stage.shady.height < 48f) wrong += "$name: al sole ${stage.sunny.height}, all'ombra ${stage.shady.height}"
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  @Test fun `una posa che ci sta non cambia, una che non ci sta si stringe quanto basta`() {
    val phone = Stage(IntSize(360, 780), Density(1f)); val free = GuidePose(listOf(phone.circle(180f, 300f, 50f)), blend = 0.dp)
    assertSame(free, phone.fit(Step.Split, free))
    val split = Stage(IntSize(360, 390), Density(1f)); val room = split.free(Step.Split)
    // In gruppo: le distanze si stringono come le misure, quindi chi si toccava si tocca ancora.
    val group = GuidePose(listOf(split.circle(140f, 120f, 90f), split.circle(260f, 170f, 70f)), blend = 22.dp); val held = split.fit(Step.Split, group)
    val k = held.pieces[0].frame.width / 180f; assertTrue("$k", k < 1f); assertEquals(22f * k, held.blend.value, .01f)
    assertEquals(130f * k, (held.pieces[1].frame.center - held.pieces[0].frame.center).getDistance(), .1f)
    held.pieces.forEach { assertTrue("${it.frame} fuori da $room", it.frame.top >= room.top - .1f && it.frame.bottom <= room.bottom + .1f) }
    // Separate: ognuna tiene il suo bordo.
    val three = GuidePose(listOf(split.circle(72f, 100f, 48f), split.circle(288f, 185f, 48f), split.circle(72f, 270f, 48f)), blend = 0.dp); val spread = split.fit(Step.Place, three)
    assertEquals(24f, spread.pieces[0].frame.left, .1f); assertEquals(336f, spread.pieces[1].frame.right, .1f)
    assertEquals(split.free(Step.Place).top, spread.pieces[0].frame.top, .1f); assertEquals(split.free(Step.Place).bottom, spread.pieces[2].frame.bottom, .1f)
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
