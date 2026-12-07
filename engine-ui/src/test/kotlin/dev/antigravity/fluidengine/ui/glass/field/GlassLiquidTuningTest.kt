package dev.antigravity.fluidengine.ui.glass.field

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Le manopole del profilo (F1A.9): sono ciò con cui la sessione sul dispositivo fotografa le varianti delle
 * tavole di gusto, quindi devono dare **esattamente** i pezzi dei cataloghi, e senza manopole il profilo deve
 * restare quello di serie (le immagini di riferimento del banco sono quello).
 */
class GlassLiquidTuningTest {

  @Before
  @After
  fun noOverride() {
    installGlassLiquidProfileOverride(null)
  }

  private val shipped = GlassLiquidProfile.Shipped

  @Test
  fun withoutKnobsTheProfileIsTheShippedOne() {
    assertSame(shipped, GlassLiquidProfile.Default)
    val tuned = GlassLiquidTuning.apply(shipped, emptyMap())
    assertSame(shipped, tuned.profile)
    assertTrue(tuned.accepted.isEmpty())
    assertTrue(tuned.rejected.isEmpty())
  }

  @Test
  fun aVariantIsTheCataloguePieceAndNothingElse() {
    val tuned = GlassLiquidTuning.apply(shipped, mapOf("edge" to "ios26"))
    assertSame(GlassLiquidEdges.Ios26, tuned.profile.lightEdge)
    assertEquals(shipped.copy(lightEdge = GlassLiquidEdges.Ios26), tuned.profile)
    assertEquals(mapOf("edge" to "ios26"), tuned.accepted)

    val all = GlassLiquidTuning.apply(
      shipped,
      mapOf(
        "veil" to "ios26", "shadow" to "ios26", "round" to "apple", "frost" to "wide", "lens" to "strong",
        "large" to "two", "darkedge" to "wire", "darkveil" to "deeper",
      ),
    ).profile
    assertSame(GlassLiquidVeils.Ios26, all.lightVeil)
    assertSame(GlassLiquidShadows.Ios26, all.lightShadow)
    assertEquals(GlassLiquidProfile.SmallShadowLikeApple, all.smallShadow, 0f)
    assertSame(GlassLiquidFrosts.WideMixed, all.frost)
    assertSame(GlassLiquidLenses.Strong, all.lens)
    assertSame(GlassLiquidGrowths.TwoSteps, all.growth)
    assertSame(GlassLiquidEdges.DarkWire, all.darkEdge)
    assertSame(GlassLiquidVeils.DarkDeeper, all.darkVeil)
  }

  @Test
  fun theChoicesThatWereHardStayReachable() {
    // La smerigliatura: C e M si riguardano sul tablet accanto alla D di serie.
    assertSame(GlassLiquidFrosts.WideMixed, GlassLiquidTuning.apply(shipped, mapOf("frost" to "wide")).profile.frost)
    assertSame(GlassLiquidFrosts.Middle, GlassLiquidTuning.apply(shipped, mapOf("frost" to "mid")).profile.frost)
    assertSame(GlassLiquidFrosts.Ios26, GlassLiquidTuning.apply(shipped, mapOf("frost" to "ios26")).profile.frost)
    // Il bordo scuro: la B come era nella tavola, e il solo riflesso.
    assertSame(GlassLiquidEdges.DarkReflexAndWire, GlassLiquidTuning.apply(shipped, mapOf("darkedge" to "faint")).profile.darkEdge)
    assertSame(GlassLiquidEdges.DarkReflex, GlassLiquidTuning.apply(shipped, mapOf("darkedge" to "reflex")).profile.darkEdge)
    // L'ombra: le due varianti valgono sui due lati, ognuno con la sua alfa.
    val short = GlassLiquidTuning.apply(shipped, mapOf("shadow" to "ios27")).profile
    assertSame(GlassLiquidShadows.Ios27, short.lightShadow)
    assertSame(GlassLiquidShadows.Dark, short.darkShadow)
    // I grandi: il passo tarato sull'ombra corta.
    assertSame(GlassLiquidGrowths.Step, GlassLiquidTuning.apply(shipped, mapOf("large" to "step")).profile.growth)
    // Il velo scuro dei grandi uguale a quello dei piccoli, dopo che quello dei piccoli è stato scelto.
    val same = GlassLiquidTuning.apply(shipped, mapOf("darklarge" to "same", "darkveil" to "deeper")).profile
    assertSame(GlassLiquidVeils.DarkDeeper, same.darkLargeVeil)
    // Tutta la combinazione di prima, e le altre manopole la ritoccano qualunque sia l'ordine.
    val before = GlassLiquidTuning.apply(shipped, linkedMapOf("frost" to "wide", "profile" to "before")).profile
    assertEquals(GlassLiquidProfile.BeforeChoices.copy(frost = GlassLiquidFrosts.WideMixed), before)
  }

  @Test
  fun numbersApplyAfterVariantsWhateverTheOrder() {
    // Il numero arriva prima della variante, ma cambia il pezzo che la variante ha scelto.
    val tuned = GlassLiquidTuning.apply(shipped, linkedMapOf("rimAlpha" to "0,5", "edge" to "today"))
    assertEquals(GlassLiquidEdges.Today.copy(rim = GlassLiquidEdges.Today.rim.copy(alpha = 0.5f)), tuned.profile.lightEdge)
    assertEquals(mapOf("edge" to "today", "rimalpha" to "0.5"), tuned.accepted)
  }

  @Test
  fun eachNumberChangesItsField() {
    fun tune(key: String, value: String) = GlassLiquidTuning.apply(shipped, mapOf(key to value)).profile
    assertEquals(1.2.dp, tune("rimwidth", "1.2").lightEdge.rimWidth)
    assertEquals(1.2.dp, tune("rimwidth", "1.2").darkEdge.rimWidth)
    assertEquals(0.2f, tune("reflex", "0.2").lightEdge.reflexStrength, 0f)
    assertEquals(0.3f, tune("halo", "0.3").lightEdge.reflexHalo, 0f)
    assertEquals(0.6f, tune("veilalpha", "0.6").lightVeil.color.alpha, 0.5f / 255f)
    assertEquals(0f, tune("adapt", "0").lightVeil.adapt, 0f)
    assertEquals(24.dp, tune("blur", "24").frost.blur)
    assertEquals(0.12f, tune("mix", "0.12").frost.mix, 0f)
    assertEquals(1.25f, tune("bend", "1.25").lens.bend, 0f)
    val doubled = tune("shadowscale", "2")
    assertEquals(shipped.lightShadow.contactAlpha * 2f, doubled.lightShadow.contactAlpha, 1e-6f)
    assertEquals(shipped.lightShadow.ambientAlpha * 2f, doubled.lightShadow.ambientAlpha, 1e-6f)
    assertEquals(shipped.darkShadow.ambientAlpha * 2f, doubled.darkShadow.ambientAlpha, 1e-6f)
    assertEquals(shipped.lightShadow.ambientRadius, doubled.lightShadow.ambientRadius)
    assertEquals(Color.White.copy(alpha = 0.1f), tune("darkwire", "0.1").darkEdge.rim)
    assertEquals(0.2f, tune("darkreflex", "0.2").darkEdge.reflexStrength, 0f)
    assertEquals(0.4f, tune("darkveilalpha", "0.4").darkVeil.color.alpha, 0.5f / 255f)
    // S3: l'alfa del velo scuro dei grandi; il colore resta, il velo dei piccoli non si tocca.
    val deepLarge = tune("darklargealpha", "0.89")
    assertEquals(0.89f, deepLarge.darkLargeVeil.color.alpha, 0.5f / 255f)
    assertEquals(shipped.darkLargeVeil.color.copy(alpha = 1f), deepLarge.darkLargeVeil.color.copy(alpha = 1f))
    assertEquals(shipped.darkLargeVeil.copy(color = deepLarge.darkLargeVeil.color), deepLarge.darkLargeVeil)
    assertEquals(shipped.darkVeil, deepLarge.darkVeil)
    // Il vetro annidato: il velo sullo scuro (il numero che conta), sul chiaro, l'ombra sui due lati.
    assertEquals(0.5f, tune("nestedveil", "0.5").darkNesting.veil, 0f)
    assertEquals(shipped.lightNesting, tune("nestedveil", "0.5").lightNesting)
    assertEquals(0.6f, tune("nestedlightveil", "0.6").lightNesting.veil, 0f)
    assertEquals(shipped.darkNesting, tune("nestedlightveil", "0.6").darkNesting)
    val shadow = tune("nestedshadow", "0.25")
    assertEquals(0.25f, shadow.lightNesting.shadow, 0f)
    assertEquals(0.25f, shadow.darkNesting.shadow, 0f)
    assertEquals(shipped.darkNesting.veil, shadow.darkNesting.veil, 0f)
    // F8.134 / F8.134b: le manopole dell'estremo «Trasparente» e del dinamico su trama.
    assertSame(GlassLiquidPreferences.Legacy, GlassLiquidTuning.apply(shipped, mapOf("preference" to "legacy")).profile.preference)
    assertEquals(0.75f, tune("frostclear", "0.75").preference.frostClear, 0f)
    assertEquals(0.3f, tune("veilclear", "0.3").preference.veilClear, 0f)
    assertEquals(0.28f, tune("darkveilclear", "0.28").preference.darkVeilClear, 0f)
    assertEquals(0.85f, tune("largeveilclear", "0.85").preference.largeVeilClear, 0f)
    assertEquals(0.7f, tune("darklargeveilclear", "0.7").preference.darkLargeVeilClear, 0f)
    assertEquals(0.06f, tune("mixclear", "0.06").preference.mixClear, 0f)
    assertEquals(1.3f, tune("bendclear", "1.3").preference.bendClear, 0f)
    assertEquals(1.15f, tune("rimclear", "1.15").preference.rimClear, 0f)
    assertEquals(1.15f, tune("rimclear", "1.15").preference.darkRimClear, 0f)
    assertEquals(1.5f, tune("reflexclear", "1.5").preference.reflexClear, 0f)
    assertEquals(0.7f, tune("textveilclear", "0.7").preference.textVeilClear, 0f)
    assertEquals(0.8f, tune("darktextveilclear", "0.8").preference.darkTextVeilClear, 0f)
    assertEquals(0.4f, tune("textblurclear", "0.4").preference.textBlurClear, 0f)
    assertEquals(0.3f, tune("darktextshadeclear", "0.3").preference.darkTextShadeClear, 0f)
  }

  @Test
  fun theNestedGlassCanBeTurnedBackToTheSlabOnThePage() {
    // S1-ter, difetto 4: sul tablet si confronta la regola con la toppa grigia di prima.
    val off = GlassLiquidTuning.apply(shipped, mapOf("nested" to "off")).profile
    assertSame(GlassLiquidNestings.Unchanged, off.lightNesting)
    assertSame(GlassLiquidNestings.Unchanged, off.darkNesting)
    assertEquals(shipped.copy(lightNesting = GlassLiquidNestings.Unchanged, darkNesting = GlassLiquidNestings.Unchanged), off)
    val on = GlassLiquidTuning.apply(GlassLiquidProfile.BeforeChoices, mapOf("nested" to "on")).profile
    assertSame(GlassLiquidNestings.Light, on.lightNesting)
    assertSame(GlassLiquidNestings.Dark, on.darkNesting)
    // Di serie la regola c'è.
    assertSame(GlassLiquidNestings.Light, shipped.lightNesting)
    assertSame(GlassLiquidNestings.Dark, shipped.darkNesting)
    // Un numero ritocca la variante scelta, qualunque sia l'ordine.
    val tuned = GlassLiquidTuning.apply(shipped, linkedMapOf("nestedveil" to "0.5", "nested" to "off")).profile
    assertEquals(GlassLiquidNestings.Unchanged.copy(veil = 0.5f), tuned.darkNesting)
  }

  @Test
  fun whatIsNotRecognisedChangesNothingAndIsReported() {
    val tuned = GlassLiquidTuning.apply(
      shipped,
      mapOf("edge" to "ios25", "blur" to "200", "mix" to "molto", "colore" to "rosso", " Lens " to " LIGHT "),
    )
    assertEquals(shipped.copy(lens = GlassLiquidLenses.Light), tuned.profile)
    assertEquals(mapOf("lens" to "light"), tuned.accepted)
    assertEquals(setOf("edge", "blur", "mix", "colore"), tuned.rejected.keys)
  }

  @Test
  fun everyKnobIsListedWithItsValues() {
    val knobs = GlassLiquidTuning.knobs
    assertEquals(listOf("ios27", "ios26", "today"), knobs["edge"])
    assertEquals(listOf("r12", "r24", "wide", "mid", "ios26"), knobs["frost"])
    assertEquals(listOf("shipped", "before"), knobs["profile"])
    assertEquals(listOf("reflex", "wire", "faint", "today"), knobs["darkedge"])
    assertEquals(listOf("deep", "same"), knobs["darklarge"])
    assertEquals(listOf("on", "off"), knobs["nested"])
    assertEquals(listOf("0..1"), knobs["nestedveil"])
    assertEquals(listOf("0..1"), knobs["darklargealpha"])
    assertEquals(listOf("shipped", "legacy"), knobs["preference"])
    assertEquals(listOf("0..1"), knobs["veilclear"])
    assertEquals(listOf("0..1"), knobs["largeveilclear"])
    assertEquals(listOf("0..1"), knobs["frostclear"])
    assertEquals(listOf("0..1"), knobs["textveilclear"])
    assertEquals(listOf("0..1"), knobs["darktextveilclear"])
    assertEquals(listOf("0..1"), knobs["textblurclear"])
    assertEquals(listOf("0..1"), knobs["darktextshadeclear"])
    assertEquals(listOf("0..64"), knobs["blur"])
    // Ogni valore elencato si accetta: l'elenco è quello che la galleria mostra.
    for ((name, values) in knobs) {
      val value = values.first().substringBefore("..")
      assertEquals(name, mapOf(name to value), GlassLiquidTuning.apply(shipped, mapOf(name to value)).accepted)
    }
  }

  @Test
  fun theRecipeReadsTheInstalledProfile() {
    val tuned = GlassLiquidTuning.apply(shipped, mapOf("frost" to "r24", "edge" to "ios26")).profile
    installGlassLiquidProfileOverride(tuned)
    assertSame(tuned, GlassLiquidProfile.Default)
    // La ricetta che non nomina un profilo prende quello installato: è così che lo vede una superficie che nasce.
    val implicit = glassRecipe(role = GlassRole.Floating, widthDp = 156f, heightDp = 56f, darkSide = false)
    val explicit = glassRecipe(role = GlassRole.Floating, widthDp = 156f, heightDp = 56f, darkSide = false, profile = tuned)
    assertEquals(explicit.blurDp, implicit.blurDp, 0f)
    assertEquals(explicit.reflexStrength, implicit.reflexStrength, 0f)
    assertEquals(explicit.rimDark, implicit.rimDark)

    installGlassLiquidProfileOverride(null)
    assertSame(shipped, GlassLiquidProfile.Default)
  }
}
