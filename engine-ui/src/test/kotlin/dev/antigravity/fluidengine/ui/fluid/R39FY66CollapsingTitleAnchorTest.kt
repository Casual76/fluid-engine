package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/**
 * R39 · **FY-66** (Fluidify) · L'avviso di debug di `FluidCollapsingTitle` quando la sua copia nella lista non sta
 * sull'ancora di `rememberFluidTitleCollapse`: la regola (oltre 2 dp su un asse), il testo (in dp, con che cosa
 * controllare) e «una volta sola per titolo». Che il controllo ci sia solo nelle build di debug lo prova
 * `R39FY66CollapsingTitleWarningTest` nel sample, sul titolo vero.
 */
@RunWith(RobolectricTestRunner::class)
class R39FY66CollapsingTitleAnchorTest {
  @Before fun start() {
    FluidCollapsingTitleDiagnostics.resetForTesting()
    ShadowLog.clear()
  }

  @After fun stop() = FluidCollapsingTitleDiagnostics.resetForTesting()

  @Test fun `entro la tolleranza non avvisa, oltre su un asse sì`() {
    val tolerance = 2f * 3f // 2 dp a 3x
    val anchor = Offset(48f, 300f)
    assertEquals(2.dp, FluidCollapsingTitleAnchorTolerance)
    assertFalse(fluidCollapsingTitleOffAnchor(anchor, anchor, tolerance))
    assertFalse(fluidCollapsingTitleOffAnchor(Offset(54f, 294f), anchor, tolerance))
    assertTrue("6,5 px a sinistra", fluidCollapsingTitleOffAnchor(Offset(41.5f, 300f), anchor, tolerance))
    assertTrue("in basso di 60 px (la cima del contentPadding diversa)", fluidCollapsingTitleOffAnchor(Offset(48f, 360f), anchor, tolerance))
    assertFalse("senza misure non avvisa", fluidCollapsingTitleOffAnchor(Offset(Float.NaN, 300f), anchor, tolerance))
  }

  @Test fun `il testo dice dove sta, dove dovrebbe stare, in dp, e che cosa controllare`() {
    val message = fluidCollapsingTitleAnchorMessage("Statistiche", Offset(72f, 330f), Offset(48f, 270f), density = 3f)
    assertTrue(message, message.contains("«Statistiche»"))
    assertTrue(message, message.contains("(24, 110) dp"))
    assertTrue(message, message.contains("(16, 90) dp"))
    assertTrue(message, message.contains("horizontalPadding") && message.contains("topBarHeight"))
  }

  @Test fun `una volta sola per titolo, nel log con il suo tag`() {
    assertTrue(FluidCollapsingTitleDiagnostics.warnOnce("Statistiche", "primo"))
    assertFalse(FluidCollapsingTitleDiagnostics.warnOnce("Statistiche", "secondo"))
    assertTrue(FluidCollapsingTitleDiagnostics.warnOnce("Cerca", "terzo"))
    assertEquals(2, FluidCollapsingTitleDiagnostics.warnings)
    val logs = ShadowLog.getLogsForTag(FluidCollapsingTitleDiagnostics.LogTag).map { it.msg }
    assertEquals(listOf("primo", "terzo"), logs)
    assertEquals(android.util.Log.WARN, ShadowLog.getLogsForTag(FluidCollapsingTitleDiagnostics.LogTag).first().type)
  }
}
