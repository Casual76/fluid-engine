package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composer
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.lang.reflect.Method
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-A4a · Prove JVM pure (matematica, semantica di selezione, RTL, layout 200%, ABI) per:
 * - FW-28 (`FluidCapsuleLabel`: capsula alta e stretta, parita' esatta quando `w >= h`);
 * - P-119 (`FluidTimeWheel`, `FluidDurationWheel`, `FluidWheelPicker`: firme ABI + stato scollegato);
 * - P-120 (`FluidChartSelection`: `accessibleIndex`, `clear()`, `FluidChartStrings.clearSelection` + ABI);
 * - P-121 (`fluidHorizontalBarX`: LTR identico al pixel, RTL specchiato);
 * - M-198 (`fluidHorizontalBarThicknessPx` e `fluidHorizontalBarsStackRows`).
 */
class R40A4aUiControlsPureTest {

  // ==============================================================================================================
  // FW-28 · capsuleCurveInset e capsuleWrappedPadding
  // ==============================================================================================================

  @Test
  fun `FW-28 margine identico a oggi per ogni capsula larga almeno quanto alta`() {
    val heights = listOf(40f, 48f, 54f, 74f, 92f, 120f)
    for (h in heights) {
      for (c in listOf(0f, 10f, h * 0.4f, h * 0.8f, h, h * 1.2f)) {
        val legacy = capsuleCurveInset(h, c)
        for (w in listOf(h, h + 1f, h * 2f, 400f, Float.POSITIVE_INFINITY)) {
          assertEquals("h=$h c=$c w=$w", legacy, capsuleCurveInset(h, c, w), 0f)
        }
        assertEquals(
          "wrapped h=$h c=$c",
          capsuleWrappedPadding(h, c, line = 23f, clearance = 2f),
          capsuleWrappedPadding(h, c, line = 23f, clearance = 2f, width = h * 1.5f),
          0f,
        )
      }
    }
  }

  @Test
  fun `FW-28 quando height supera width il raggio si ferma a width mezzi e il margine non esplode`() {
    val w = 211f
    val line = 46f
    val vertical = 15.5f
    val clearance = 2f
    // Contenuto tutto nella fascia diritta verticale (h - w = 389): la curva non entra.
    assertEquals(0f, capsuleCurveInset(height = 600f, contentHeight = 300f, width = w), 1e-4f)
    // Crescendo da 4 righe a 40 righe, il margine laterale resta costante e ben sotto meta' larghezza.
    val expected = capsuleWrappedPadding(height = 300f + 2f * vertical, contentHeight = 300f, line = line, clearance = clearance, width = w)
    for (lines in listOf(6, 10, 20, 40)) {
      val content = lines * line
      val capsule = content + 2f * vertical
      val pad = capsuleWrappedPadding(height = capsule, contentHeight = content, line = line, clearance = clearance, width = w)
      assertEquals("costante a $lines righe", expected, pad, 1e-3f)
      assertTrue("lascia spazio reale al testo: pad=$pad su w=$w", w - 2f * pad > 120f)
    }
    // Larghezza nulla o negativa: mai NaN.
    assertEquals(0f, capsuleCurveInset(height = 100f, contentHeight = 50f, width = 0f), 0f)
    assertEquals(0f, capsuleCurveInset(height = 100f, contentHeight = 50f, width = -10f), 0f)
  }

  // ==============================================================================================================
  // P-120 · FluidChartSelection (cursore con selectedIndex=null + clear) & FluidChartStrings ABI
  // ==============================================================================================================

  @Test
  fun `P-120 clearSelection esiste in italiano e inglese e conserva copie, componenti e costruttore R39`() {
    val it = FluidChartStrings()
    val en = FluidChartStrings.english()
    assertEquals("Togli la scelta", it.clearSelection)
    assertEquals("Clear selection", en.clearSelection)
    assertEquals(it, FluidChartStrings.of(FluidLanguage.Italian))
    assertEquals(en, FluidChartStrings.of(FluidLanguage.English))

    val custom = it.copy(clearSelection = "Deseleziona")
    assertEquals("Deseleziona", custom.clearSelection)
    assertEquals("Deseleziona", custom.component7())
    assertNotEquals(it, custom)

    // Costruttore a 6 argomenti e copy a 6 argomenti della R39 restano nel bytecode (ABI 0 rotture).
    val clazz = FluidChartStrings::class.java
    val s = String::class.java
    assertTrue(
      "costruttore 6-arg R39",
      clazz.declaredConstructors.any { it.parameterTypes.contentEquals(arrayOf(s, s, s, s, s, s)) },
    )
    assertTrue(
      "copy 6-arg R39",
      clazz.declaredMethods.any { it.name == "copy" && it.parameterTypes.contentEquals(arrayOf(s, s, s, s, s, s)) },
    )
    assertTrue("costruttore 0-arg R39", clazz.declaredConstructors.any { it.parameterTypes.isEmpty() })
  }

  @Test
  fun `P-120 selezione con selectedIndex null ricorda il cursore e offre clear anche con 1 voce`() {
    var cursor: Int? = null
    val committed = mutableListOf<Int?>()
    var taps = 0
    fun make(index: Int?, count: Int) = FluidChartSelection(
      index = index,
      commit = { committed += it },
      onTap = { taps++ },
      count = count,
      accessibleIndex = index ?: cursor,
      onAccessibleChange = { cursor = it },
    )

    // Con selectedIndex sempre null: 0 -> 1 -> 2 -> 1 -> clear (null).
    assertFalse(make(null, 3).canClear)
    make(null, 3).step(+1)
    assertEquals(0, cursor)
    assertTrue(make(null, 3).canClear)
    make(null, 3).step(+1)
    assertEquals(1, cursor)
    make(null, 3).step(+1)
    assertEquals(2, cursor)
    assertFalse("all'ultima voce non avanza", make(null, 3).canStep(+1))
    make(null, 3).step(-1)
    assertEquals(1, cursor)
    make(null, 3).clear()
    assertNull(cursor)
    assertEquals(listOf<Int?>(0, 1, 2, 1, null), committed)
    assertEquals("clear non suona Tap", 4, taps)

    // 1 sola voce: dopo step(+1) ha canClear = true e torna a null.
    committed.clear()
    make(null, 1).step(+1)
    val oneSelected = make(0, 1)
    assertFalse(oneSelected.canStep(+1))
    assertFalse(oneSelected.canStep(-1))
    assertTrue(oneSelected.canClear)
    oneSelected.clear()
    assertEquals(listOf<Int?>(0, null), committed)
  }

  @Test
  fun `P-120 tap fuori area con index null e cursore attivo azzera il cursore senza chiamare commit ne' Tap`() {
    var cursor: Int? = 2
    val committed = mutableListOf<Int?>()
    var taps = 0
    val selection = FluidChartSelection(
      index = null,
      commit = { committed += it },
      onTap = { taps++ },
      count = 4,
      accessibleIndex = cursor,
      onAccessibleChange = { cursor = it },
    )
    assertTrue("prima del tap fuori il cursore e' attivo", selection.canClear)
    selection.tap(null)
    assertNull("tap fuori area deve azzerare a11yCursor", cursor)
    assertTrue("nessun commit spurio quando index era gia' null", committed.isEmpty())
    assertEquals("nessun colpo aptico sul tap fuori", 0, taps)
  }

  // ==============================================================================================================
  // P-121 · fluidHorizontalBarX (LTR / RTL)
  // ==============================================================================================================

  @Test
  fun `P-121 fluidHorizontalBarX e' identico in LTR e specchiato in RTL`() {
    val width = 400f
    for (f in listOf(0f, 0.25f, 0.375f, 0.5f, 1f)) {
      assertEquals(f * width, fluidHorizontalBarX(f, width, rtl = false), 0f)
      assertEquals((1f - f) * width, fluidHorizontalBarX(f, width, rtl = true), 1e-4f)
    }
    assertEquals(0f, fluidHorizontalBarX(0f, width, rtl = false), 0f)
    assertEquals(width, fluidHorizontalBarX(0f, width, rtl = true), 0f)
    assertEquals(width, fluidHorizontalBarX(1f, width, rtl = false), 0f)
    assertEquals(0f, fluidHorizontalBarX(1f, width, rtl = true), 0f)
  }

  // ==============================================================================================================
  // M-198 · fluidHorizontalBarThicknessPx e fluidHorizontalBarsStackRows
  // ==============================================================================================================

  @Test
  fun `M-198 spessore del binario resta 20dp a 100 percento e cresce col testo misurato al 200 percento`() {
    // A 100% (density 2): 20dp = 40px, testo labelSmall ~26px + 8px aria = 34px <= 40px -> 40px.
    assertEquals(40f, fluidHorizontalBarThicknessPx(minThicknessPx = 40f, valueHeightPx = 26f, verticalMarginPx = 8f), 0f)
    // Al 200% (density 2): testo labelSmall ~56px + 8px aria = 64px > 40px -> 64px.
    assertEquals(64f, fluidHorizontalBarThicknessPx(minThicknessPx = 40f, valueHeightPx = 56f, verticalMarginPx = 8f), 0f)
  }

  @Test
  fun `M-198 layout impilato si attiva al 200 percento, su larghezze strette o se una parola non entra nella colonna`() {
    val density = 2f
    val inset = 8f * density
    val gap = 12f * density
    val minSideBySide = HorizontalBarsMinSideBySideWidth.value * density
    val wide = 344f * density // 360dp meno 16dp di margine
    val measure100: (String) -> Float = { it.length * 16f } // ~8dp a carattere

    // 100% su 344dp con parole normali -> affiancato.
    assertFalse(
      fluidHorizontalBarsStackRows(
        labels = listOf("Lavoro", "Casa", "Entrate"),
        availableWidthPx = wide,
        insetPx = inset,
        gapPx = gap,
        minSideBySideWidthPx = minSideBySide,
        fontScale = 1.0f,
        measureWord = measure100,
      ),
    )

    // 200% -> impilato.
    assertTrue(
      fluidHorizontalBarsStackRows(
        labels = listOf("Lavoro", "Casa"),
        availableWidthPx = wide,
        insetPx = inset,
        gapPx = gap,
        minSideBySideWidthPx = minSideBySide,
        fontScale = 2.0f,
        measureWord = measure100,
      ),
    )

    // Contenitore stretto (< 260dp) -> impilato anche al 100%.
    assertTrue(
      fluidHorizontalBarsStackRows(
        labels = listOf("A", "B"),
        availableWidthPx = 220f * density,
        insetPx = inset,
        gapPx = gap,
        minSideBySideWidthPx = minSideBySide,
        fontScale = 1.0f,
        measureWord = measure100,
      ),
    )

    // Una parola lunga che non entra nel 36% (~227px) -> impilato anche a 100% su 344dp.
    assertTrue(
      fluidHorizontalBarsStackRows(
        labels = listOf("Amministrazione", "Casa"),
        availableWidthPx = wide,
        insetPx = inset,
        gapPx = gap,
        minSideBySideWidthPx = minSideBySide,
        fontScale = 1.0f,
        measureWord = measure100,
      ),
    )
  }

  // ==============================================================================================================
  // P-119 · ABI delle ruote pubbliche + comportamento a stato scollegato
  // ==============================================================================================================

  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun composables(file: String, name: String): List<List<Class<*>>> =
    Class.forName("dev.antigravity.fluidengine.ui.fluid.$file").declaredMethods
      .filter { (it.name == name || it.name.startsWith("$name-")) && !it.name.endsWith("\$default") }
      .map(::realParams)

  @Test
  fun `P-119 le ruote pubbliche conservano le firme binarie precedenti accanto al nuovo parametro state`() {
    val time = composables("FluidWheelPresetsKt", "FluidTimeWheel")
    assertEquals("FluidTimeWheel: firma precedente + nuova con state", 2, time.size)
    val timeNew = time.maxBy { it.size }
    assertEquals(FluidTimeWheelState::class.java, timeNew.last())
    assertTrue("firma precedente FluidTimeWheel presente", timeNew.dropLast(1) in time)

    val duration = composables("FluidWheelPresetsKt", "FluidDurationWheel")
    assertEquals("FluidDurationWheel: firma precedente + nuova con state", 2, duration.size)
    val durationNew = duration.maxBy { it.size }
    assertEquals(FluidDurationWheelState::class.java, durationNew.last())
    assertTrue("firma precedente FluidDurationWheel presente", durationNew.dropLast(1) in duration)

    val picker = composables("FluidWheelPickerKt", "FluidWheelPicker")
    assertEquals("FluidWheelPicker: 2 overload precedenti + 2 nuovi con state", 4, picker.size)
    val multiNew = picker.filter { it.first() == List::class.java }.maxBy { it.size }
    assertEquals(FluidWheelPickerState::class.java, multiNew.last())
    assertTrue("firma precedente FluidWheelPicker(columns)", multiNew.dropLast(1) in picker)
    val singleNew = picker.filter { it.first() == Int::class.javaPrimitiveType }.maxBy { it.size }
    assertEquals(FluidWheelPickerState::class.java, singleNew.last())
    assertTrue("firma precedente FluidWheelPicker(count)", singleNew.dropLast(1) in picker)
  }

  @Test
  fun `P-119 stati delle ruote scollegati rispondono in modo sicuro senza eccezioni`() {
    val timeState = FluidTimeWheelState()
    assertFalse(timeState.turning)
    assertNull(timeState.time)
    assertNull(timeState.stop())
    val t = LocalTime.of(9, 15)
    assertEquals(t, timeState.showing(t))
    assertEquals(t, timeState.stop(t))

    val durationState = FluidDurationWheelState()
    assertFalse(durationState.turning)
    assertNull(durationState.seconds)
    assertNull(durationState.stop())
    assertEquals(90L, durationState.showing(90L))
    assertEquals(90L, durationState.stop(90L))

    val pickerState = FluidWheelPickerState()
    assertFalse(pickerState.turning)
    assertEquals(emptyList<Int>(), pickerState.indices)
    assertNull(pickerState.selectedIndex)
    assertEquals(emptyList<Int>(), pickerState.stop())
    assertEquals(3, pickerState.showing(0, 3))
    assertEquals(listOf(2, 4), pickerState.stop(listOf(2, 4)))
  }
}
