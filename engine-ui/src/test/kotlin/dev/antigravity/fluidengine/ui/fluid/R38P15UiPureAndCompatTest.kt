package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · Pacchetto 15 (`MG-12`, `MG-19`, `P-82`) · Prove pure e di compatibilità binaria JVM in `:engine-ui`.
 */
class R38P15UiPureAndCompatTest {

  @Test fun `MG-12 TouchTarget di FluidConnectionCapsuleDefaults e' 48 dp`() {
    assertEquals(48.dp, FluidConnectionCapsuleDefaults.TouchTarget)
  }

  @Test fun `MG-19 fluidTitleMorphHorizontal ancora il bordo destro in RTL e il sinistro in LTR senza salti`() {
    val screenW = 800f
    val pad = 16f
    val compactLeft = 340f
    val compactW = 120f
    val compactRight = compactLeft + compactW // 460

    // LTR: origine in alto a sinistra, a riposo sinistro = pad (16), a fine corsa tx = 0.
    val ltrRest = fluidTitleMorphHorizontal(false, pad, screenW, compactLeft, compactW, 0f)
    assertEquals(TransformOrigin(0f, 0f), ltrRest.origin)
    assertEquals(pad - compactLeft, ltrRest.translationX, 1e-4f)
    assertEquals(compactLeft, ltrRest.pivotScreenX, 1e-4f)

    val ltrMid = fluidTitleMorphHorizontal(false, pad, screenW, compactLeft, compactW, 0.5f)
    assertEquals((pad + compactLeft) / 2f - compactLeft, ltrMid.translationX, 1e-4f)

    val ltrDocked = fluidTitleMorphHorizontal(false, pad, screenW, compactLeft, compactW, 1f)
    assertEquals(0f, ltrDocked.translationX, 1e-4f)

    // RTL: origine in alto a destra, a riposo bordo destro = screenW - pad (784), a meta' intermedio, a fine corsa tx = 0.
    val rtlRest = fluidTitleMorphHorizontal(true, pad, screenW, compactLeft, compactW, 0f)
    assertEquals(TransformOrigin(1f, 0f), rtlRest.origin)
    assertEquals((screenW - pad) - compactRight, rtlRest.translationX, 1e-4f)
    assertEquals(compactRight, rtlRest.pivotScreenX, 1e-4f)
    assertEquals(screenW - pad, compactRight + rtlRest.translationX, 1e-4f)

    val rtlMid = fluidTitleMorphHorizontal(true, pad, screenW, compactLeft, compactW, 0.5f)
    val midRight = compactRight + rtlMid.translationX
    assertTrue("in RTL a meta' il bordo destro sta tra compactRight ($compactRight) e expandedRight (${screenW - pad}): $midRight",
      midRight > compactRight && midRight < screenW - pad)

    val rtlDocked = fluidTitleMorphHorizontal(true, pad, screenW, compactLeft, compactW, 1f)
    assertEquals(0f, rtlDocked.translationX, 1e-4f)
    assertEquals(compactRight, compactRight + rtlDocked.translationX, 1e-4f)
  }

  @Test fun `P-82 fluidInlineTitleWithSubtitleStyles conserva gli stili a 1x e li scala dentro 46 dp al 200 percento`() {
    val compact = TextStyle(fontSize = 21.sp, lineHeight = 25.sp)
    val sub = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)

    // A 1.0x (25 + 16 = 41 <= 44 dp): nessuna modifica.
    val (t1, s1) = fluidInlineTitleWithSubtitleStyles(compact, sub, fontScale = 1f)
    assertEquals(compact, t1)
    assertEquals(sub, s1)

    // A 2.0x (82 dp > 44 dp): scalati proporzionalmente per entrare nella riga da 46 dp con margine.
    val (t2, s2) = fluidInlineTitleWithSubtitleStyles(compact, sub, fontScale = 2f)
    val totalHeightDp = (t2.lineHeight.value + s2.lineHeight.value) * 2f
    assertTrue("al 200% titolo + sottotitolo stanno comodamente dentro 46 dp: $totalHeightDp", totalHeightDp <= 42f)
    assertTrue("il titolo resta più grande del sottotitolo", t2.fontSize.value > s2.fontSize.value)
  }

  @Test fun `P-82 FluidToolbarScope title espone 8 parametri e mantiene la firma binaria R37 a 6 parametri`() {
    val methods = FluidToolbarScope::class.java.declaredMethods
      .filter { it.name == "title" && !it.name.endsWith("\$default") }
      .map { it.parameterTypes.toList() }
    assertTrue("nuova firma a 8 parametri con inlineSubtitle e icon", methods.any { it.size == 8 })
    assertTrue("firma precedente a 6 parametri preservata con @Deprecated(HIDDEN)", methods.any { it.size == 6 })
  }
}
