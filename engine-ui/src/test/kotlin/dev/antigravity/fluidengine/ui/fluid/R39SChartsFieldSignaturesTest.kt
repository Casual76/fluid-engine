package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · R39-S (M-175, M-176, M-177, M-172) · **Nessuna firma pubblica dei grafici e del campo di testo si perde.**
 *
 * L'elenco qui sotto e' `javap -s -public` di `2f13ea06d` (la base della R39) per le classi di `FluidCharts.kt`,
 * `FluidChartMath.kt`, `FluidChartScrub.kt` e `FluidTextField.kt`: ogni metodo e costruttore col suo descrittore JVM. Il test
 * guarda con la riflessione che **ognuno** esista ancora, identico, nelle classi di oggi: si possono **aggiungere** firme (il
 * nodo unico, le parole, la scelta che si sposta), mai toglierne o cambiarne una. Le app compilano l'engine dai sorgenti, ma
 * un'app gia' compilata contro la 3.x continua a funzionare solo se la firma binaria e' la stessa.
 *
 * Quando la 4.x aggiunge un parametro, la firma di prima va tenuta (`@JvmOverloads` o un ponte `@Deprecated(HIDDEN)`), e questo
 * elenco **non si tocca**: si aggiunge una riga solo per cio' che e' nuovo e pubblico e non deve piu' sparire.
 */
class R39SChartsFieldSignaturesTest {

  private fun descriptor(type: Class<*>): String = when {
    type == Void.TYPE -> "V"
    type == java.lang.Boolean.TYPE -> "Z"
    type == java.lang.Byte.TYPE -> "B"
    type == java.lang.Character.TYPE -> "C"
    type == java.lang.Short.TYPE -> "S"
    type == java.lang.Integer.TYPE -> "I"
    type == java.lang.Long.TYPE -> "J"
    type == java.lang.Float.TYPE -> "F"
    type == java.lang.Double.TYPE -> "D"
    type.isArray -> "[" + descriptor(type.componentType)
    else -> "L" + type.name.replace('.', '/') + ";"
  }

  private fun current(className: String): Set<String> {
    val type = Class.forName("dev.antigravity.fluidengine.ui.fluid.$className")
    val methods = type.declaredMethods.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }.map {
      "$className#${it.name}(" + it.parameterTypes.joinToString("") { p -> descriptor(p) } + ")" + descriptor(it.returnType)
    }
    val constructors = type.declaredConstructors.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }.map {
      "$className#<init>(" + it.parameterTypes.joinToString("") { p -> descriptor(p) } + ")V"
    }
    return (methods + constructors).toSet()
  }

  @Test
  fun `ogni firma pubblica della base c'e' ancora identica`() {
    val missing = mutableListOf<String>()
    val cache = HashMap<String, Set<String>>()
    for (line in BASE.lines().filter { it.isNotBlank() }) {
      val className = line.substringBefore('#')
      val now = cache.getOrPut(className) { current(className) }
      if (line !in now) missing += line
    }
    assertTrue("firme perse (${missing.size}):\n" + missing.joinToString("\n"), missing.isEmpty())
  }

  @Test
  fun `l'elenco della base non e' vuoto e copre le classi dei grafici e del campo`() {
    val classes = BASE.lines().filter { it.isNotBlank() }.map { it.substringBefore('#') }.toSet()
    assertTrue("FluidChartsKt" in classes && "FluidTextFieldKt" in classes && "FluidChartSelection" in classes)
    assertEquals("le righe lette", 287, BASE.lines().count { it.isNotBlank() })
  }

  @Test
  fun `la selezione tiene il costruttore a tre argomenti e i testi la firma di prima`() {
    // Cambiati nel corpo ma non nella firma binaria: `@JvmOverloads` tiene la forma di prima accanto a quella con il parametro nuovo.
    val selection = current("FluidChartSelection")
    assertTrue(
      selection.contains("FluidChartSelection#<init>(Ljava/lang/Integer;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function0;)V"),
    )
    assertTrue("e quello nuovo, con il numero delle voci", selection.any { it.endsWith("Lkotlin/jvm/functions/Function0;I)V") })
  }

  private companion object {
    val BASE = """
FluidBarGroup#<init>(Ljava/lang/String;Ljava/util/List;)V
FluidBarGroup#getLabel()Ljava/lang/String;
FluidBarGroup#getValues()Ljava/util/List;
FluidBarGroup#component1()Ljava/lang/String;
FluidBarGroup#component2()Ljava/util/List;
FluidBarGroup#copy(Ljava/lang/String;Ljava/util/List;)Ldev/antigravity/fluidengine/ui/fluid/FluidBarGroup;
FluidBarGroup#copy${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidBarGroup;Ljava/lang/String;Ljava/util/List;ILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidBarGroup;
FluidBarGroup#toString()Ljava/lang/String;
FluidBarGroup#hashCode()I
FluidBarGroup#equals(Ljava/lang/Object;)Z
FluidChartBand#<init>(Ljava/util/List;Ljava/util/List;JFILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartBand#getLower()Ljava/util/List;
FluidChartBand#getUpper()Ljava/util/List;
FluidChartBand#getColor-0d7_KjU()J
FluidChartBand#getAlpha()F
FluidChartBand#component1()Ljava/util/List;
FluidChartBand#component2()Ljava/util/List;
FluidChartBand#component3-0d7_KjU()J
FluidChartBand#component4()F
FluidChartBand#copy-9LQNqLg(Ljava/util/List;Ljava/util/List;JF)Ldev/antigravity/fluidengine/ui/fluid/FluidChartBand;
FluidChartBand#copy-9LQNqLg${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidChartBand;Ljava/util/List;Ljava/util/List;JFILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartBand;
FluidChartBand#toString()Ljava/lang/String;
FluidChartBand#hashCode()I
FluidChartBand#equals(Ljava/lang/Object;)Z
FluidChartBand#<init>(Ljava/util/List;Ljava/util/List;JFLkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartDefaults#getDonutMaxSize-D9Ej5fM()F
FluidChartDefaults#getPlotHeight-D9Ej5fM()F
FluidChartDefaults#getMaxBarThickness-D9Ej5fM()F
FluidChartDefaults#getSegmentGap-D9Ej5fM()F
FluidChartDefaults#getSelectGrow-D9Ej5fM()F
FluidChartDefaults#getHorizontalBarThickness-D9Ej5fM()F
FluidChartDefaults#getMessageMinHeight-D9Ej5fM()F
FluidChartDiagnostics#getPlotCompositions()I
FluidChartDiagnostics#setPlotCompositions${'$'}engine_ui_debug(I)V
FluidChartDiagnostics#getPlotDraws()I
FluidChartDiagnostics#setPlotDraws${'$'}engine_ui_debug(I)V
FluidChartDiagnostics#getScrubDraws()I
FluidChartDiagnostics#setScrubDraws${'$'}engine_ui_debug(I)V
FluidChartDiagnostics#getCapsuleCompositions()I
FluidChartDiagnostics#setCapsuleCompositions${'$'}engine_ui_debug(I)V
FluidChartDiagnostics#resetForTesting()V
FluidChartEntry#<init>(Ljava/lang/String;FJILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartEntry#getLabel()Ljava/lang/String;
FluidChartEntry#getValue()F
FluidChartEntry#getColor-0d7_KjU()J
FluidChartEntry#component1()Ljava/lang/String;
FluidChartEntry#component2()F
FluidChartEntry#component3-0d7_KjU()J
FluidChartEntry#copy-mxwnekA(Ljava/lang/String;FJ)Ldev/antigravity/fluidengine/ui/fluid/FluidChartEntry;
FluidChartEntry#copy-mxwnekA${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidChartEntry;Ljava/lang/String;FJILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartEntry;
FluidChartEntry#toString()Ljava/lang/String;
FluidChartEntry#hashCode()I
FluidChartEntry#equals(Ljava/lang/Object;)Z
FluidChartEntry#<init>(Ljava/lang/String;FJLkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartLegendItem#<init>(Ljava/lang/String;JLjava/lang/String;ILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartLegendItem#getLabel()Ljava/lang/String;
FluidChartLegendItem#getColor-0d7_KjU()J
FluidChartLegendItem#getDetail()Ljava/lang/String;
FluidChartLegendItem#component1()Ljava/lang/String;
FluidChartLegendItem#component2-0d7_KjU()J
FluidChartLegendItem#component3()Ljava/lang/String;
FluidChartLegendItem#copy-bw27NRU(Ljava/lang/String;JLjava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartLegendItem;
FluidChartLegendItem#copy-bw27NRU${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidChartLegendItem;Ljava/lang/String;JLjava/lang/String;ILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartLegendItem;
FluidChartLegendItem#toString()Ljava/lang/String;
FluidChartLegendItem#hashCode()I
FluidChartLegendItem#equals(Ljava/lang/Object;)Z
FluidChartLegendItem#<init>(Ljava/lang/String;JLjava/lang/String;Lkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartMathKt#fluidDonutLayout(Ljava/util/List;Ljava/lang/Float;Ldev/antigravity/fluidengine/ui/fluid/FluidChartSumPolicy;FILjava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidDonutLayout;
FluidChartMathKt#fluidDonutLayout${'$'}default(Ljava/util/List;Ljava/lang/Float;Ldev/antigravity/fluidengine/ui/fluid/FluidChartSumPolicy;FILjava/lang/String;ILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidDonutLayout;
FluidChartMathKt#fluidRoundedPercents(Ljava/util/List;I)Ljava/util/List;
FluidChartMathKt#fluidRoundedPercents${'$'}default(Ljava/util/List;IILjava/lang/Object;)Ljava/util/List;
FluidChartMathKt#fluidPercentTexts(Ljava/util/List;Ljava/util/Locale;I)Ljava/util/List;
FluidChartMathKt#fluidPercentTexts${'$'}default(Ljava/util/List;Ljava/util/Locale;IILjava/lang/Object;)Ljava/util/List;
FluidChartMathKt#fluidFormatNumber(DLjava/util/Locale;D)Ljava/lang/String;
FluidChartMathKt#fluidFormatNumber${'$'}default(DLjava/util/Locale;DILjava/lang/Object;)Ljava/lang/String;
FluidChartMathKt#fluidNiceScale(DDIZ)Ldev/antigravity/fluidengine/ui/fluid/FluidNiceScale;
FluidChartMathKt#fluidNiceScale${'$'}default(DDIZILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidNiceScale;
FluidChartMathKt#fluidFixedScale(DDI)Ldev/antigravity/fluidengine/ui/fluid/FluidNiceScale;
FluidChartMathKt#fluidFixedScale${'$'}default(DDIILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidNiceScale;
FluidChartMathKt#fluidTickBudget(FF)I
FluidChartMathKt#fluidLabelStride(ILkotlin/jvm/functions/Function1;)I
FluidChartMathKt#fluidBarSpans(FIZFFF)Ljava/util/List;
FluidChartMathKt#fluidBarSpans${'$'}default(FIZFFFILjava/lang/Object;)Ljava/util/List;
FluidChartMathKt#fluidStackEdges(Ljava/util/List;)Ljava/util/List;
FluidChartMathKt#fluidBarScale(Ljava/util/List;IZLjava/lang/Float;I)Lkotlin/Pair;
FluidChartMathKt#fluidLineRuns(Ljava/util/List;)Ljava/util/List;
FluidChartMathKt#fluidMonotoneTangents([F[F)[F
FluidChartMathKt#fluidSlotCenter(IIFF)F
FluidChartMathKt#fluidSlotAt(FIFF)I
FluidChartMathKt#fluidDonutAngles(Ljava/util/List;F)Ljava/util/List;
FluidChartMathKt#fluidDonutHit(FFFFFLjava/util/List;)I
FluidChartMathKt#fluidArcBounds(FFFFFF)[F
FluidChartMathKt#fluidDonutRingFraction(F)F
FluidChartMathKt#fluidSeriesPaletteIndex(II)I
FluidChartMathKt#fluidChartFormat(Ljava/util/Locale;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;
FluidChartRangeHighlight#values()[Ldev/antigravity/fluidengine/ui/fluid/FluidChartRangeHighlight;
FluidChartRangeHighlight#valueOf(Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartRangeHighlight;
FluidChartRangeHighlight#getEntries()Lkotlin/enums/EnumEntries;
FluidChartScrubKt#fluidChartSignColors-bw27NRU(Landroidx/compose/material3/ColorScheme;JZ)Lkotlin/Pair;
FluidChartScrubKt#rememberFluidChartSignColors(Landroidx/compose/runtime/Composer;I)Lkotlin/Pair;
FluidChartScrubKt#fluidChartSign(Ljava/lang/Float;Ljava/lang/Float;)I
FluidChartScrubKt#fluidChartScrubRange(II)Lkotlin/ranges/IntRange;
FluidChartScrubKt#fluidChartDeltaText(FFLkotlin/jvm/functions/Function1;Ljava/util/Locale;Ldev/antigravity/fluidengine/ui/fluid/FluidDataLabels;)Ljava/lang/String;
FluidChartScrubKt#fluidChartScrubIndex(FLdev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;)I
FluidChartScrubKt#fluidChartGesture(Landroidx/compose/ui/input/pointer/PointerInputScope;Lkotlin/jvm/functions/Function0;Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubber;Lkotlin/jvm/functions/Function1;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;
FluidChartScrubKt#fluidChartRangeFade(Landroidx/compose/ui/Modifier;Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubState;Ldev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubModel;)Landroidx/compose/ui/Modifier;
FluidChartScrubKt#FluidChartScrubLayer-wBJOh4Y(Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubState;Ldev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubModel;Landroidx/compose/ui/Modifier;JJLandroidx/compose/runtime/Composer;II)V
FluidChartScrubKt#FluidChartScrubCapsule-WMdw5o4(Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubState;Ldev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubModel;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;FJJLandroidx/compose/runtime/Composer;II)V
FluidChartScrubModel#<init>(Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function2;Ljava/lang/String;Ldev/antigravity/fluidengine/ui/fluid/FluidDataLabels;Ljava/util/Locale;ZZ)V
FluidChartScrubModel#<init>(Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function2;Ljava/lang/String;Ldev/antigravity/fluidengine/ui/fluid/FluidDataLabels;Ljava/util/Locale;ZZILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartScrubModel#getXLabels()Ljava/util/List;
FluidChartScrubModel#getSeriesLabels()Ljava/util/List;
FluidChartScrubModel#getValues()Ljava/util/List;
FluidChartScrubModel#getColors()Ljava/util/List;
FluidChartScrubModel#getFormat()Lkotlin/jvm/functions/Function1;
FluidChartScrubModel#getDelta()Lkotlin/jvm/functions/Function2;
FluidChartScrubModel#getNoValue()Ljava/lang/String;
FluidChartScrubModel#getLabels()Ldev/antigravity/fluidengine/ui/fluid/FluidDataLabels;
FluidChartScrubModel#getLocale()Ljava/util/Locale;
FluidChartScrubModel#getDots()Z
FluidChartScrubModel#getSigned()Z
FluidChartScrubModel#getCount()I
FluidChartScrubModel#pointY(Ldev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;II)Ljava/lang/Float;
FluidChartScrubModel#top(Ldev/antigravity/fluidengine/ui/fluid/FluidCartesianPlan;I)F
FluidChartScrubModel#text(II)Lkotlin/Pair;
FluidChartScrubModel#parts(II)Lkotlin/Pair;
FluidChartScrubModel#rangeSign(II)I
FluidChartScrubModel#seriesSign(III)I
FluidChartScrubPart#<init>(Ljava/lang/String;I)V
FluidChartScrubPart#getText()Ljava/lang/String;
FluidChartScrubPart#getSign()I
FluidChartScrubPart#equals(Ljava/lang/Object;)Z
FluidChartScrubPart#hashCode()I
FluidChartScrubState#<init>()V
FluidChartScrubState#getFirst()I
FluidChartScrubState#getSecond()I
FluidChartScrubState#getActive()Z
FluidChartScrubState#set(II)V
FluidChartScrubber#<init>(Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubState;)V
FluidChartScrubber#getState()Ldev/antigravity/fluidengine/ui/fluid/FluidChartScrubState;
FluidChartScrubber#getHaptics()Ldev/antigravity/fluidengine/ui/haptics/FluidHaptics;
FluidChartScrubber#setHaptics(Ldev/antigravity/fluidengine/ui/haptics/FluidHaptics;)V
FluidChartScrubber#getOnScrub()Lkotlin/jvm/functions/Function1;
FluidChartScrubber#setOnScrub(Lkotlin/jvm/functions/Function1;)V
FluidChartScrubber#begin()V
FluidChartScrubber#move(IIJ)V
FluidChartScrubber#end()V
FluidChartSelection#<init>(Ljava/lang/Integer;Lkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function0;)V
FluidChartSelection#getIndex()Ljava/lang/Integer;
FluidChartSelection#tap(Ljava/lang/Integer;)V
FluidChartSeries#<init>(Ljava/lang/String;JILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartSeries#getLabel()Ljava/lang/String;
FluidChartSeries#getColor-0d7_KjU()J
FluidChartSeries#component1()Ljava/lang/String;
FluidChartSeries#component2-0d7_KjU()J
FluidChartSeries#copy-4WTKRHQ(Ljava/lang/String;J)Ldev/antigravity/fluidengine/ui/fluid/FluidChartSeries;
FluidChartSeries#copy-4WTKRHQ${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidChartSeries;Ljava/lang/String;JILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartSeries;
FluidChartSeries#toString()Ljava/lang/String;
FluidChartSeries#hashCode()I
FluidChartSeries#equals(Ljava/lang/Object;)Z
FluidChartSeries#<init>(Ljava/lang/String;JLkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidChartSumPolicy#values()[Ldev/antigravity/fluidengine/ui/fluid/FluidChartSumPolicy;
FluidChartSumPolicy#valueOf(Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartSumPolicy;
FluidChartSumPolicy#getEntries()Lkotlin/enums/EnumEntries;
FluidChartText#<init>(Ljava/lang/String;Ljava/util/List;)V
FluidChartText#getSummary()Ljava/lang/String;
FluidChartText#getItems()Ljava/util/List;
FluidChartTouchDefaults#getRuleWidth-D9Ej5fM()F
FluidChartTouchDefaults#getDotRadius-D9Ej5fM()F
FluidChartTouchDefaults#getDotHalo-D9Ej5fM()F
FluidChartTouchDefaults#getRiseLight-0d7_KjU()J
FluidChartTouchDefaults#getRiseDark-0d7_KjU()J
FluidChartTouchDefaults#getFallLight-0d7_KjU()J
FluidChartTouchDefaults#getFallDark-0d7_KjU()J
FluidChartTouchDefaults#getCapsuleGap-D9Ej5fM()F
FluidChartTouchDefaults#getCapsulePaddingHorizontal-D9Ej5fM()F
FluidChartTouchDefaults#getCapsulePaddingVertical-D9Ej5fM()F
FluidChartsKt#getLocalFluidChartLocale()Landroidx/compose/runtime/ProvidableCompositionLocal;
FluidChartsKt#fluidChartLocale(Landroidx/compose/runtime/Composer;I)Ljava/util/Locale;
FluidChartsKt#fluidChartSurfaces-4WTKRHQ(Landroidx/compose/material3/ColorScheme;J)Ljava/util/List;
FluidChartsKt#fluidChartColors-9LQNqLg(Ljava/util/List;Landroidx/compose/material3/ColorScheme;JZ)Ljava/util/List;
FluidChartsKt#rememberFluidChartColors(Ljava/util/List;Landroidx/compose/runtime/Composer;I)Ljava/util/List;
FluidChartsKt#fluidChartMutedText-4WTKRHQ(Landroidx/compose/material3/ColorScheme;J)J
FluidChartsKt#rememberFluidChartMuted(Landroidx/compose/runtime/Composer;I)J
FluidChartsKt#rememberFluidChartNeutral(Landroidx/compose/runtime/Composer;I)J
FluidChartsKt#rememberFluidChartSelection(ILjava/lang/Integer;Lkotlin/jvm/functions/Function1;Landroidx/compose/runtime/Composer;I)Ldev/antigravity/fluidengine/ui/fluid/FluidChartSelection;
FluidChartsKt#fluidChartEnterStart(ZZZ)F
FluidChartsKt#fluidChartEnterStart${'$'}default(ZZZILjava/lang/Object;)F
FluidChartsKt#rememberFluidChartEnter(Landroidx/compose/runtime/Composer;I)Landroidx/compose/runtime/State;
FluidChartsKt#rememberFluidChartEmphasis(Ljava/lang/Integer;Landroidx/compose/runtime/Composer;I)Lkotlin/Pair;
FluidChartsKt#FluidChartMessage(Ljava/lang/String;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;Lkotlin/jvm/functions/Function0;Landroidx/compose/runtime/Composer;II)V
FluidChartsKt#FluidChartSkeleton-uFdPcIQ(Landroidx/compose/ui/Modifier;FLjava/lang/String;Landroidx/compose/runtime/Composer;II)V
FluidChartsKt#FluidChartLegend(Ljava/util/List;Landroidx/compose/ui/Modifier;ZLjava/lang/Integer;Lkotlin/jvm/functions/Function1;ZLandroidx/compose/runtime/Composer;II)V
FluidChartsKt#FluidChartLegend(Ljava/util/List;Landroidx/compose/ui/Modifier;Ljava/lang/Integer;Lkotlin/jvm/functions/Function1;ZLandroidx/compose/runtime/Composer;II)V
FluidChartsKt#fluidDonutText(Ljava/util/List;Ljava/util/List;Ljava/util/List;Ldev/antigravity/fluidengine/ui/fluid/FluidLabels;Ljava/util/Locale;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartText;
FluidChartsKt#fluidBarsText(Ljava/util/List;Ljava/util/List;Ljava/util/List;ZLkotlin/Pair;Ljava/lang/String;Ldev/antigravity/fluidengine/ui/fluid/FluidLabels;Ljava/util/Locale;Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartText;
FluidChartsKt#fluidLineText(Ljava/util/List;Ljava/util/List;Ljava/util/List;Lkotlin/Pair;Ljava/lang/String;Ldev/antigravity/fluidengine/ui/fluid/FluidLabels;Ljava/util/Locale;Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidChartText;
FluidChartsKt#FluidDonutChart(Ljava/util/List;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Float;Ldev/antigravity/fluidengine/ui/fluid/FluidChartSumPolicy;FILkotlin/jvm/functions/Function1;ZLjava/lang/Integer;Lkotlin/jvm/functions/Function1;Ljava/lang/String;Ljava/lang/String;Landroidx/compose/runtime/Composer;III)V
FluidChartsKt#FluidBarChart-WMpiP2s(Ljava/util/List;Ljava/util/List;Landroidx/compose/ui/Modifier;ZZLkotlin/jvm/functions/Function1;Ljava/lang/Float;Ljava/lang/String;ZFLjava/lang/Integer;Lkotlin/jvm/functions/Function1;Ljava/lang/String;Ljava/lang/String;ZLkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function2;Ldev/antigravity/fluidengine/ui/fluid/FluidChartRangeHighlight;Landroidx/compose/runtime/Composer;III)V
FluidChartsKt#FluidLineChart-EpjYtEs(Ljava/util/List;Ljava/util/List;Ljava/util/List;Landroidx/compose/ui/Modifier;ZZLkotlin/jvm/functions/Function1;Ljava/lang/String;ZFLjava/lang/Integer;Lkotlin/jvm/functions/Function1;Ljava/lang/String;Ljava/lang/String;ZLkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function2;Ldev/antigravity/fluidengine/ui/fluid/FluidChartRangeHighlight;Ljava/util/List;Landroidx/compose/runtime/Composer;III)V
FluidChartsKt#FluidLineChart-WMpiP2s(Ljava/util/List;Ljava/util/List;Ljava/util/List;Landroidx/compose/ui/Modifier;ZZLkotlin/jvm/functions/Function1;Ljava/lang/String;ZFLjava/lang/Integer;Lkotlin/jvm/functions/Function1;Ljava/lang/String;Ljava/lang/String;ZLkotlin/jvm/functions/Function1;Lkotlin/jvm/functions/Function2;Ldev/antigravity/fluidengine/ui/fluid/FluidChartRangeHighlight;Landroidx/compose/runtime/Composer;III)V
FluidChartsKt#fluidBandRuns(Ljava/util/List;Ljava/util/List;I)Ljava/util/List;
FluidChartsKt#fluidBandValues(Ljava/util/List;I)Ljava/util/List;
FluidChartsKt#fluidBandFill-4WTKRHQ(Ldev/antigravity/fluidengine/ui/fluid/FluidChartBand;J)J
FluidDonutProblem#values()[Ldev/antigravity/fluidengine/ui/fluid/FluidDonutProblem;
FluidDonutProblem#valueOf(Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidDonutProblem;
FluidDonutProblem#getEntries()Lkotlin/enums/EnumEntries;
FluidDonutSlice#getLabel()Ljava/lang/String;
FluidDonutSlice#getValue()F
FluidDonutSlice#getFraction()F
FluidDonutSlice#getColor-0d7_KjU()J
FluidDonutSlice#getSourceIndices()Ljava/util/List;
FluidDonutSlice#isOther()Z
FluidDonutSlice#component1()Ljava/lang/String;
FluidDonutSlice#component2()F
FluidDonutSlice#component3()F
FluidDonutSlice#component4-0d7_KjU()J
FluidDonutSlice#component5()Ljava/util/List;
FluidDonutSlice#component6()Z
FluidDonutSlice#copy-Bx497Mc(Ljava/lang/String;FFJLjava/util/List;Z)Ldev/antigravity/fluidengine/ui/fluid/FluidDonutSlice;
FluidDonutSlice#copy-Bx497Mc${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidDonutSlice;Ljava/lang/String;FFJLjava/util/List;ZILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidDonutSlice;
FluidDonutSlice#toString()Ljava/lang/String;
FluidDonutSlice#hashCode()I
FluidDonutSlice#equals(Ljava/lang/Object;)Z
FluidDonutSlice#<init>(Ljava/lang/String;FFJLjava/util/List;ZLkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidTextFieldDefaults#getMinHeight-D9Ej5fM()F
FluidTextFieldDefaults#getMultilineRadius-D9Ej5fM()F
FluidTextFieldDefaults#getMaxDropletDiameter-D9Ej5fM()F
FluidTextFieldDropletGeometry#<init>(Landroidx/compose/ui/geometry/Rect;Landroidx/compose/ui/geometry/Rect;FFFFZFZFF)V
FluidTextFieldDropletGeometry#<init>(Landroidx/compose/ui/geometry/Rect;Landroidx/compose/ui/geometry/Rect;FFFFZFZFFILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidTextFieldDropletGeometry#getBodyRect()Landroidx/compose/ui/geometry/Rect;
FluidTextFieldDropletGeometry#getDropletRect()Landroidx/compose/ui/geometry/Rect;
FluidTextFieldDropletGeometry#getBodyWidthPx()F
FluidTextFieldDropletGeometry#getDropletDiameterPx()F
FluidTextFieldDropletGeometry#getGapPx()F
FluidTextFieldDropletGeometry#getApartPx()F
FluidTextFieldDropletGeometry#getSingleMergedSlab()Z
FluidTextFieldDropletGeometry#getNeck()F
FluidTextFieldDropletGeometry#isResting()Z
FluidTextFieldDropletGeometry#getDropletScale()F
FluidTextFieldDropletGeometry#getDropletKickPx()F
FluidTextFieldDropletGeometry#toPlaneShape(FFFLdev/antigravity/fluidengine/ui/fluidphysics/PhysicsPlaneTouch;F)Ldev/antigravity/fluidengine/ui/fluidphysics/PhysicsPlaneShape;
FluidTextFieldDropletGeometry#toPlaneShape${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;FFFLdev/antigravity/fluidengine/ui/fluidphysics/PhysicsPlaneTouch;FILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluidphysics/PhysicsPlaneShape;
FluidTextFieldDropletGeometry#component1()Landroidx/compose/ui/geometry/Rect;
FluidTextFieldDropletGeometry#component2()Landroidx/compose/ui/geometry/Rect;
FluidTextFieldDropletGeometry#component3()F
FluidTextFieldDropletGeometry#component4()F
FluidTextFieldDropletGeometry#component5()F
FluidTextFieldDropletGeometry#component6()F
FluidTextFieldDropletGeometry#component7()Z
FluidTextFieldDropletGeometry#component8()F
FluidTextFieldDropletGeometry#component9()Z
FluidTextFieldDropletGeometry#component10()F
FluidTextFieldDropletGeometry#component11()F
FluidTextFieldDropletGeometry#copy(Landroidx/compose/ui/geometry/Rect;Landroidx/compose/ui/geometry/Rect;FFFFZFZFF)Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;
FluidTextFieldDropletGeometry#copy${'$'}default(Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;Landroidx/compose/ui/geometry/Rect;Landroidx/compose/ui/geometry/Rect;FFFFZFZFFILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;
FluidTextFieldDropletGeometry#toString()Ljava/lang/String;
FluidTextFieldDropletGeometry#hashCode()I
FluidTextFieldDropletGeometry#equals(Ljava/lang/Object;)Z
FluidTextFieldErrorStyle#values()[Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;
FluidTextFieldErrorStyle#valueOf(Ljava/lang/String;)Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;
FluidTextFieldErrorStyle#getEntries()Lkotlin/enums/EnumEntries;
FluidTextFieldExtras#<init>(Landroidx/compose/ui/autofill/ContentType;Landroidx/compose/runtime/MutableState;Landroidx/compose/ui/Modifier;Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;)V
FluidTextFieldExtras#<init>(Landroidx/compose/ui/autofill/ContentType;Landroidx/compose/runtime/MutableState;Landroidx/compose/ui/Modifier;Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;ILkotlin/jvm/internal/DefaultConstructorMarker;)V
FluidTextFieldExtras#getContentType()Landroidx/compose/ui/autofill/ContentType;
FluidTextFieldExtras#getRevealed()Landroidx/compose/runtime/MutableState;
FluidTextFieldExtras#getFieldModifier()Landroidx/compose/ui/Modifier;
FluidTextFieldExtras#getLeadingWide()Lkotlin/jvm/functions/Function2;
FluidTextFieldExtras#getTrailingWide()Lkotlin/jvm/functions/Function2;
FluidTextFieldExtras#getSupporting()Lkotlin/jvm/functions/Function2;
FluidTextFieldExtras#<init>()V
FluidTextFieldKt#FluidTextField-SHFjUCw(Ljava/lang/String;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;ZZZILdev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Landroidx/compose/runtime/Composer;IIII)V
FluidTextFieldKt#FluidTextField-Bks3BAE(Ljava/lang/String;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Landroidx/compose/runtime/Composer;III)V
FluidTextFieldKt#FluidTextFieldText-uVNusow(Ljava/lang/String;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldExtras;ZZZILdev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Landroidx/compose/runtime/Composer;IIII)V
FluidTextFieldKt#FluidTextField-SHFjUCw(Landroidx/compose/ui/text/input/TextFieldValue;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;ZZZILdev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Landroidx/compose/runtime/Composer;IIII)V
FluidTextFieldKt#FluidTextField-Bks3BAE(Landroidx/compose/ui/text/input/TextFieldValue;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Landroidx/compose/runtime/Composer;III)V
FluidTextFieldKt#fluidTextFieldResolveGlass(ZZLdev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;)Lkotlin/Pair;
FluidTextFieldKt#fluidTextFieldWellColor(ZLandroidx/compose/runtime/Composer;I)J
FluidTextFieldKt#fluidTextFieldDropletGeometry(FFFFZZ)Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;
FluidTextFieldKt#fluidTextFieldDropletGeometry${'$'}default(FFFFZZILjava/lang/Object;)Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldDropletGeometry;
FluidTextFieldKt#fluidTextFieldNominalBlendPx(FF)F
FluidTextFieldKt#FluidTextFieldCore-uVNusow(Landroidx/compose/ui/text/input/TextFieldValue;Lkotlin/jvm/functions/Function1;Landroidx/compose/ui/Modifier;Ljava/lang/String;Ljava/lang/String;ZZZIIZLjava/lang/String;FLandroidx/compose/foundation/text/KeyboardOptions;Landroidx/compose/foundation/text/KeyboardActions;Landroidx/compose/ui/text/input/VisualTransformation;ZZLkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Ldev/antigravity/fluidengine/ui/fluid/FluidTextFieldExtras;ZZZILdev/antigravity/fluidengine/ui/fluid/FluidTextFieldErrorStyle;Ldev/antigravity/fluidengine/ui/fluid/GlassBackdropState;Landroidx/compose/runtime/Composer;IIII)V
FluidTextFieldKt#getFluidFieldTrailingSize()F
FluidTextFieldKt#getFluidTextFieldHorizontalPadding()F
FluidTextFieldKt#getFluidTextFieldVerticalPadding()F
FluidTextFieldKt#fluidQuietFillAlpha(Z)F
FluidTextFieldKt#getFluidSecretKeyboardOptions()Landroidx/compose/foundation/text/KeyboardOptions;
""".trimIndent()
  }
}
