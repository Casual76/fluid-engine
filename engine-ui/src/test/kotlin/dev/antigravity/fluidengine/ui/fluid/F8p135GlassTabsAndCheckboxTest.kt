package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.135 · Geometria pura, molle, RTL, contrasto e compatibilità sorgente di [FluidGlassTabs],
 * [FluidSelectionMark] rinnovato e [FluidCheckbox].
 */
class F8p135GlassTabsAndCheckboxTest {

  // -----------------------------------------------------------------------------------------------
  // FluidGlassTabs — geometria adattiva (non a tutta larghezza), interpolazione e RTL
  // -----------------------------------------------------------------------------------------------

  @Test
  fun `track width wraps content sum plus padding and spacing`() {
    val widths = intArrayOf(64, 108, 124, 58)
    val inset = 8
    val spacing = 8
    val (totalWidth, slots) = fluidGlassTabsLayoutSlots(widths, inset, spacing, rtl = false)

    val expected = inset * 2 + widths.sum() + (widths.size - 1) * spacing
    assertEquals(expected, totalWidth)
    assertEquals(4, slots.size)
    assertEquals(8f, slots[0].left, 0.001f)
    assertEquals(64f, slots[0].width, 0.001f)
    assertEquals(8f + 64f + 8f, slots[1].left, 0.001f)
    assertEquals(108f, slots[1].width, 0.001f)
    assertEquals(124f, slots[2].width, 0.001f)
    assertEquals(58f, slots[3].width, 0.001f)
    assertEquals(totalWidth - inset.toFloat(), slots[3].right, 0.001f)
  }

  @Test
  fun `rtl layout mirrors every slot center exactly across track width`() {
    val widths = intArrayOf(60, 140, 82)
    val inset = 8
    val spacing = 8
    val (ltrTotal, ltrSlots) = fluidGlassTabsLayoutSlots(widths, inset, spacing, rtl = false)
    val (rtlTotal, rtlSlots) = fluidGlassTabsLayoutSlots(widths, inset, spacing, rtl = true)

    assertEquals(ltrTotal, rtlTotal)
    for (i in widths.indices) {
      assertEquals(widths[i].toFloat(), rtlSlots[i].width, 0.001f)
      assertEquals(ltrTotal - ltrSlots[i].centerX, rtlSlots[i].centerX, 0.001f)
    }
    // In RTL l'opzione 0 sta a destra e gli indici crescono verso sinistra.
    assertTrue(rtlSlots[0].centerX > rtlSlots[1].centerX)
    assertTrue(rtlSlots[1].centerX > rtlSlots[2].centerX)
  }

  @Test
  fun `dynamic width interpolates continuously between narrow and wide tabs in LTR and RTL`() {
    val widths = intArrayOf(50, 150, 70)
    for (rtl in listOf(false, true)) {
      val (_, slots) = fluidGlassTabsLayoutSlots(widths, insetPx = 8, spacingPx = 8, rtl = rtl)

      // Esatta sui centri di ciascuna scheda.
      for (i in slots.indices) {
        assertEquals(slots[i].width, fluidGlassTabsInterpolateWidth(slots[i].centerX, slots), 0.01f)
      }

      // A metà strada fra scheda 0 (50 px) e scheda 1 (150 px) la larghezza è 100 px.
      val mid01 = (slots[0].centerX + slots[1].centerX) / 2f
      assertEquals(100f, fluidGlassTabsInterpolateWidth(mid01, slots), 0.05f)

      // A metà strada fra scheda 1 (150 px) e scheda 2 (70 px) la larghezza è 110 px.
      val mid12 = (slots[1].centerX + slots[2].centerX) / 2f
      assertEquals(110f, fluidGlassTabsInterpolateWidth(mid12, slots), 0.05f)
    }
  }

  @Test
  fun `clamp, nearest index and hit-testing work identically in LTR and RTL`() {
    val widths = intArrayOf(60, 120, 80)
    for (rtl in listOf(false, true)) {
      val (total, slots) = fluidGlassTabsLayoutSlots(widths, insetPx = 8, spacingPx = 8, rtl = rtl)
      val minCenter = minOf(slots.first().centerX, slots.last().centerX)
      val maxCenter = maxOf(slots.first().centerX, slots.last().centerX)

      assertEquals(minCenter, fluidGlassTabsClampCenterX(-50f, slots), 0.01f)
      assertEquals(maxCenter, fluidGlassTabsClampCenterX(total + 50f, slots), 0.01f)

      for (i in slots.indices) {
        assertEquals(i, fluidGlassTabsNearestIndex(slots[i].centerX, slots))
        assertTrue(fluidGlassTabsTouchOnPill(slots[i].centerX, slots[i].centerX, slots[i].width))
        assertFalse(fluidGlassTabsTouchOnPill(slots[i].centerX + slots[i].width, slots[i].centerX, slots[i].width))
      }
    }
  }

  @Test
  fun `swell scales and lens magnification respect reducedMotion`() {
    assertEquals(1f, fluidGlassTabsSwellScaleX(0f, reducedMotion = false), 0.0001f)
    assertEquals(1f, fluidGlassTabsSwellScaleY(0f, reducedMotion = false), 0.0001f)
    assertEquals(1f, fluidGlassTabsLensMagnification(0f, reducedMotion = false), 0.0001f)

    assertEquals(1.12f, fluidGlassTabsSwellScaleX(1f, reducedMotion = false), 0.0001f)
    assertEquals(1.30f, fluidGlassTabsSwellScaleY(1f, reducedMotion = false), 0.0001f)
    assertEquals(1.06f, fluidGlassTabsLensMagnification(1f, reducedMotion = false), 0.0001f)

    // Con movimento ridotto: nessun rigonfiamento né ingrandimento.
    assertEquals(1f, fluidGlassTabsSwellScaleX(1f, reducedMotion = true), 0.0001f)
    assertEquals(1f, fluidGlassTabsSwellScaleY(1f, reducedMotion = true), 0.0001f)
    assertEquals(1f, fluidGlassTabsLensMagnification(1f, reducedMotion = true), 0.0001f)
  }

  @Test
  fun `scroll target centers selected slot safely in LTR and RTL`() {
    val ltrTarget = fluidGlassTabsScrollTarget(
      slotCenterX = 450f,
      trackWidth = 600f,
      viewportWidth = 300f,
      maxScroll = 300,
      rtl = false,
    )
    assertEquals(300, ltrTarget)

    val rtlTarget = fluidGlassTabsScrollTarget(
      slotCenterX = 150f,
      trackWidth = 600f,
      viewportWidth = 300f,
      maxScroll = 300,
      rtl = true,
    )
    assertEquals(300, rtlTarget)
  }

  @Test
  fun `motion tokens match calibrated physics parameters`() {
    assertEquals(0.75f, FluidMotion.GlassTabsSlide.dampingRatio, 0.001f)
    assertEquals(196f, FluidMotion.GlassTabsSlide.stiffness, 0.1f)

    assertEquals(0.999f, FluidMotion.GlassTabsDrag.dampingRatio, 0.001f)
    assertEquals(1600f, FluidMotion.GlassTabsDrag.stiffness, 0.1f)

    assertEquals(0.6f, FluidMotion.GlassTabsPress.dampingRatio, 0.001f)
    assertEquals(256f, FluidMotion.GlassTabsPress.stiffness, 0.1f)

    assertEquals(FluidMotion.DampingChrome, FluidMotion.CheckboxFill.dampingRatio, 0.001f)
    assertEquals(324f, FluidMotion.CheckboxFill.stiffness, 0.1f)

    assertEquals(0.6f, FluidMotion.CheckboxPress.dampingRatio, 0.001f)
    assertEquals(256f, FluidMotion.CheckboxPress.stiffness, 0.1f)
  }

  // -----------------------------------------------------------------------------------------------
  // FluidSelectionMark & FluidCheckbox — contrasto >= 4,5:1, spunta fluida e rigonfiamento sobrio
  // -----------------------------------------------------------------------------------------------

  @Test
  fun `checkmark contrast is at least 4_5 to 1 on every Fluid accent and extreme color`() {
    val paletteColors = buildList {
      add(FluidDefaultBrand.light)
      add(FluidDefaultBrand.dark)
      fluidAccentPresetsOf(FluidLanguage.Italian).forEach {
        add(it.light)
        add(it.dark)
      }
      // Colori critici della gamma (chiari, medi, saturi, scuri).
      add(Color.White)
      add(Color.Black)
      add(Color(0xFFFFCC00))
      add(Color(0xFFFF9500))
      add(Color(0xFF34C759))
      add(Color(0xFF32ADE6))
      add(Color(0xFF00C7BE))
      add(Color(0xFFFF3B30))
      add(Color(0xFFAF52DE))
      add(Color(0xFF767676))
      add(Color(0xFFFFE082))
      add(Color(0xFF1B5E20))
    }

    for (fill in paletteColors) {
      for (glassCap in listOf(false, true)) {
        for (contrast in listOf(0f, 1f)) {
          val ink = fluidSelectionAccessibleCheckColor(
            fill = fill,
            preferred = Color.Unspecified,
            systemContrast = contrast,
            glassCapActive = glassCap,
          )
          val ratioRaw = fluidContrastRatio(ink.compositeOver(fill), fill)
          assertTrue(
            "Contrasto insufficiente su $fill (glassCap=$glassCap, sysContrast=$contrast): $ratioRaw",
            ratioRaw >= FluidSelectionMarkDefaults.CheckMinContrast,
          )
          if (glassCap) {
            val sheen = Color.White.copy(alpha = FluidSelectionMarkDefaults.GlassCapCheckAreaSheen).compositeOver(fill)
            val ratioSheen = fluidContrastRatio(ink.compositeOver(sheen), sheen)
            assertTrue(
              "Contrasto sotto velo vetro insufficiente su $fill: $ratioSheen",
              ratioSheen >= FluidSelectionMarkDefaults.CheckMinContrast,
            )
          }
        }
      }
    }
  }

  @Test
  fun `progressive checkmark stroke is monotonic and respects reducedMotion`() {
    assertEquals(0f, fluidSelectionStrokeProgress(0f, reducedMotion = false), 0.0001f)
    assertEquals(0f, fluidSelectionStrokeProgress(0.15f, reducedMotion = false), 0.0001f)
    val mid = fluidSelectionStrokeProgress(0.575f, reducedMotion = false)
    assertEquals(0.5f, mid, 0.01f)
    assertEquals(1f, fluidSelectionStrokeProgress(1f, reducedMotion = false), 0.0001f)

    // Monotonia su tutta la curva.
    var prev = 0f
    for (step in 0..100) {
      val cur = fluidSelectionStrokeProgress(step / 100f, reducedMotion = false)
      assertTrue(cur >= prev)
      prev = cur
    }

    // Movimento ridotto: scatto netto 0 -> 1.
    assertEquals(0f, fluidSelectionStrokeProgress(0.49f, reducedMotion = true), 0.0001f)
    assertEquals(1f, fluidSelectionStrokeProgress(0.50f, reducedMotion = true), 0.0001f)
  }

  @Test
  fun `checkbox press swell is sober and disabled under reducedMotion`() {
    assertEquals(1f, fluidSelectionPressScale(0f, reducedMotion = false), 0.0001f)
    val pressed = fluidSelectionPressScale(1f, reducedMotion = false)
    assertTrue("Rigonfiamento fuori fascia sobria (1.08..1.12): $pressed", pressed in 1.08f..1.12f)
    assertEquals(1f, fluidSelectionPressScale(1f, reducedMotion = true), 0.0001f)
  }

  // -----------------------------------------------------------------------------------------------
  // Compatibilità sorgente (compile-time) per FluidSegmentedControl e tutte le firme di SelectionMark
  // -----------------------------------------------------------------------------------------------

  @Suppress("unused")
  @Composable
  private fun compileCompatCheck() {
    // 1. FluidSegmentedControl invariato (tutta larghezza).
    FluidSegmentedControl(
      options = listOf("A", "B", "C"),
      selected = "A",
      onSelect = {},
      label = { it },
    )
    // 2. Firma storica a 7 parametri di FluidSelectionMark (posizionale e nominata).
    FluidSelectionMark(selected = true)
    FluidSelectionMark(
      selected = true,
      modifier = androidx.compose.ui.Modifier,
      size = 24.dp,
      onPhoto = true,
      tint = Color.White,
      contentDescription = "Scelto",
      number = 2,
    )
    // 3. Nuovo overload con shape + stati estesi.
    FluidSelectionMark(
      selected = true,
      shape = FluidSelectionMarkShape.Rounded,
      pressed = true,
      indeterminate = false,
      enabled = true,
    )
    // 4. Nuova casella interattiva FluidCheckbox.
    FluidCheckbox(
      checked = true,
      onCheckedChange = {},
      label = "Opzione",
      description = "Dettaglio",
    )
    // 5. Nuovo selettore adattivo FluidGlassTabs.
    FluidGlassTabs(
      options = listOf("Giorno", "Trimestre"),
      selected = "Giorno",
      onSelect = {},
      label = { it },
    )
  }
}
