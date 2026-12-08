package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.AnnotatedString
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.fluidContainerBackdropScope
import dev.antigravity.fluidengine.ui.theme.fluidListRowAlignedSlotY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36-F · Test TDD per FY-58 (fondali in contenitori opachi/vetro + FluidTextField),
 * FY-57 (FluidNotificationCard durante moto IME) e Mail (`FluidListRow.trailingAlignment`).
 */
class R36FFy58Fy57AndRowTest {

  private fun dummyBackdrop(): GlassBackdropState = GlassBackdropState(
    backdrop = emptyBackdrop(),
    layerBackdrop = null,
    blurRadius = DefaultGlassBlurRadius,
  )

  @Test
  fun `FY-58 contenitore opaco azzera i fondali ereditati impedendo l'effetto raggi X`() {
    val canvas = dummyBackdrop()
    val chrome = dummyBackdrop()

    val opaqueScope = fluidContainerBackdropScope(
      onGlass = false,
      canvasBackdrop = canvas,
      glassBackdrop = chrome,
    )
    assertFalse(opaqueScope.canvasIsGlass)
    assertNull("una card o gruppo opaco non deve esporre il canvas dietro di se'", opaqueScope.canvasBackdrop)
    assertNull("una card o gruppo opaco non deve esporre il chrome backdrop dietro di se'", opaqueScope.glassBackdrop)

    val glassScope = fluidContainerBackdropScope(
      onGlass = true,
      canvasBackdrop = canvas,
      glassBackdrop = chrome,
    )
    assertTrue("un contenitore di vetro segnala canvasIsGlass = true", glassScope.canvasIsGlass)
    assertSame(canvas, glassScope.canvasBackdrop)
    assertSame(chrome, glassScope.glassBackdrop)
  }

  @Test
  fun `FY-58 FluidTextField usa il vero vetro solo fuori da pannelli di vetro e con fondale reale disponibile`() {
    val canvas = dummyBackdrop()
    val chrome = dummyBackdrop()
    val explicit = dummyBackdrop()

    // Dentro un contenitore opaco (canvas e chrome azzerati): pozzo opaco, mai vetro a raggi X.
    val insideOpaque = fluidTextFieldResolveGlass(
      glass = true,
      onGlass = false,
      explicitBackdrop = null,
      canvasBackdrop = null,
      chromeBackdrop = null,
    )
    assertFalse("senza fondale in scope FluidTextField resta pozzo opaco", insideOpaque.first)
    assertNull(insideOpaque.second)

    // Dentro un contenitore di vetro (`onGlass = true`): mai vetro-su-vetro.
    val insideGlass = fluidTextFieldResolveGlass(
      glass = true,
      onGlass = true,
      explicitBackdrop = null,
      canvasBackdrop = canvas,
      chromeBackdrop = chrome,
    )
    assertFalse("sopra un pannello di vetro FluidTextField non disegna vetro-su-vetro", insideGlass.first)

    // Libero su pagina ambientale: usa vero vetro liquido sul canvas.
    val onAmbient = fluidTextFieldResolveGlass(
      glass = true,
      onGlass = false,
      explicitBackdrop = null,
      canvasBackdrop = canvas,
      chromeBackdrop = null,
    )
    assertTrue(onAmbient.first)
    assertSame(canvas, onAmbient.second)

    // Libero con LocalGlassBackdrop fornito (es. chrome o test F8.142): usa vero vetro sul chrome backdrop.
    val onChrome = fluidTextFieldResolveGlass(
      glass = true,
      onGlass = false,
      explicitBackdrop = null,
      canvasBackdrop = null,
      chromeBackdrop = chrome,
    )
    assertTrue(onChrome.first)
    assertSame(chrome, onChrome.second)

    // Backdrop esplicito ha priorita'; `glass = false` forza sempre pozzo opaco.
    val withExplicit = fluidTextFieldResolveGlass(
      glass = true,
      onGlass = false,
      explicitBackdrop = explicit,
      canvasBackdrop = canvas,
      chromeBackdrop = chrome,
    )
    assertTrue(withExplicit.first)
    assertSame(explicit, withExplicit.second)

    val disabledGlass = fluidTextFieldResolveGlass(
      glass = false,
      onGlass = false,
      explicitBackdrop = explicit,
      canvasBackdrop = canvas,
      chromeBackdrop = chrome,
    )
    assertFalse(disabledGlass.first)
  }

  @Test
  fun `FY-57 FluidNotificationCard disattiva animateContentSize durante moto IME e cambio automatico compatto`() {
    // Tastiera ferma.
    assertFalse(fluidNotificationImeMoving(imeBottomPx = 0, previousImeBottomPx = 0, imeSourceBottomPx = 0, imeTargetBottomPx = 0))
    assertFalse(fluidNotificationImeMoving(imeBottomPx = 820, previousImeBottomPx = 820, imeSourceBottomPx = 820, imeTargetBottomPx = 820))

    // Tastiera in movimento (animazione di piattaforma o salto frame).
    assertTrue(fluidNotificationImeMoving(imeBottomPx = 240, previousImeBottomPx = 120, imeSourceBottomPx = 0, imeTargetBottomPx = 820))
    assertTrue(fluidNotificationImeMoving(imeBottomPx = 820, previousImeBottomPx = 820, imeSourceBottomPx = 0, imeTargetBottomPx = 820))
    assertTrue(fluidNotificationImeMoving(imeBottomPx = 820, previousImeBottomPx = 0, imeSourceBottomPx = 820, imeTargetBottomPx = 820))

    // Durante moto IME -> snap immediato (niente animateContentSize da ~0.5 s).
    assertFalse(
      fluidNotificationShouldAnimateSize(
        reducedMotion = false,
        expanded = false,
        compactChanged = false,
        imeMoving = true,
      ),
    )

    // Cambio automatico esteso <-> compatto (non espanso a mano) -> snap immediato.
    assertFalse(
      fluidNotificationShouldAnimateSize(
        reducedMotion = false,
        expanded = false,
        compactChanged = true,
        imeMoving = false,
      ),
    )

    // Espansione manuale a tastiera ferma -> conserva la molla morbida.
    assertTrue(
      fluidNotificationShouldAnimateSize(
        reducedMotion = false,
        expanded = true,
        compactChanged = true,
        imeMoving = false,
      ),
    )

    // Movimento ridotto -> mai animato.
    assertFalse(
      fluidNotificationShouldAnimateSize(
        reducedMotion = true,
        expanded = true,
        compactChanged = false,
        imeMoving = false,
      ),
    )
  }

  @Test
  fun `Mail fluidListRowAlignedSlotY allinea Top, Center e Bottom rispetto al titolo e alla riga`() {
    val titleTop = 14
    val rowHeight = 94
    val slotHeight = 20

    assertEquals("Top allinea al bordo del titolo", 14, fluidListRowAlignedSlotY(titleTop, rowHeight, slotHeight, Alignment.Top))
    assertEquals(
      "Center centra fra titolo e fondo riga",
      14 + (80 - 20) / 2,
      fluidListRowAlignedSlotY(titleTop, rowHeight, slotHeight, Alignment.CenterVertically),
    )
    assertEquals(
      "Bottom allinea al fondo della riga",
      94 - 20,
      fluidListRowAlignedSlotY(titleTop, rowHeight, slotHeight, Alignment.Bottom),
    )
  }
}

/** Verifica di compatibilita' sorgente per tutti e 3 gli overload pubblici di [FluidListRow]. */
@Composable
@Suppress("unused")
private fun R36FFluidListRowCompatCompileCheck() {
  FluidListRow(title = "Mittente", subtitle = "Oggetto\nAnteprima", onClick = {})
  FluidListRow(title = "Mittente", subtitle = "Oggetto", trailingAlignment = Alignment.Top, onClick = {})
  FluidListRow(title = AnnotatedString("Mittente"), subtitle = "Oggetto", onClick = {})
  FluidListRow(title = AnnotatedString("Mittente"), subtitle = "Oggetto", trailingAlignment = Alignment.Top, onClick = {})
  FluidListRow(title = AnnotatedString("Mittente"), subtitle = AnnotatedString("Oggetto"), onClick = {})
  FluidListRow(title = AnnotatedString("Mittente"), subtitle = AnnotatedString("Oggetto"), trailingAlignment = Alignment.Bottom, onClick = {})
}
