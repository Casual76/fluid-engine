package dev.antigravity.fluidengine.ui.fluid.action

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildPlanePlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prove JVM pure di F8.143 ([FluidDropletActionButton] + overload retrocompatibile di [FluidActionButton]):
 *  - geometria a riposo (`Idle` / `Failed`), ponte liquido smooth-minimum nel campo SDF reale, fusione unica
 *    (`Working` / `Succeeded`) in LTR e RTL su tutte e tre le taglie;
 *  - respiro sobrio su `Succeeded` contenuto dentro il margine del palco senza distorsioni;
 *  - macchina di fase, `resetApplied`, aptica coerente e semantica TalkBack (`contentDescription` + `stateDescription`);
 *  - verifica di compilazione delle firme preesistenti di [FluidActionButton] accanto al nuovo overload `droplet`.
 */
class F8p143DropletActionButtonTest {

  private fun evaluateField(
    labelWidthPx: Float,
    metrics: FluidDropletActionMetrics,
    density: Float,
    merge: Float,
    splitting: Boolean,
    x: Float,
    y: Float,
    swell: Float = 0f,
    rtl: Boolean = false,
  ): Float {
    val bleed = 72f
    val geo = fluidDropletActionGeometry(
      labelWidthPx = labelWidthPx,
      metrics = metrics,
      density = density,
      merge = merge,
      splitting = splitting,
      swell = swell,
      rtl = rtl,
    )
    val plane = geo.toPlaneShape(
      offsetX = bleed,
      offsetY = bleed,
      nominalBlendPx = metrics.nominalBlend.value * density,
      touch = null,
      motion = 0f,
    )
    val renderPlan = PhysicsRenderPlan()
    buildPlanePlan(renderPlan, plane)
    val fieldPlan = GlassFieldPlan()
    physicsFieldPlan(renderPlan, scale = 1f, out = fieldPlan, neckPinch = PhysicsPlaneNeckPinch)
    val sample = GlassFieldSample()
    GlassFieldGeometry.field(
      count = fieldPlan.count,
      rects = fieldPlan.rects,
      radii = fieldPlan.radii,
      blend = fieldPlan.blend,
      smooth = fieldPlan.smooth,
      x = x + bleed,
      y = y + bleed,
      out = sample,
    )
    return sample.distance
  }

  @Test
  fun `a riposo corpo e goccia sono due pezzi distinti separati dal varco`() {
    val density = 3f
    for (size in FluidGlassSize.entries) {
      val metrics = FluidDropletActionMetrics.of(size)
      val geo = fluidDropletActionGeometry(
        labelWidthPx = 210f,
        metrics = metrics,
        density = density,
        merge = 0f,
        splitting = false,
      )
      assertFalse("$size non è fuso a riposo", geo.singleMergedSlab)
      assertTrue("$size è a riposo", geo.isResting)
      assertEquals("$size collo spento a riposo", -1f, geo.neck, 0f)
      val expectedGap = metrics.apartGap.value * density
      assertEquals("$size varco esatto fra corpo e goccia", expectedGap, geo.dropletRect.left - geo.bodyRect.right, 0.01f)
      assertEquals("$size goccia circolare", geo.height, geo.dropletRect.width, 0.01f)
      assertEquals("$size goccia alta come il corpo", geo.height, geo.dropletRect.height, 0.01f)

      // Nel campo SDF reale il punto medio del varco è fuori dal vetro (d > 0): nessuna fusione a riposo.
      val midGapX = (geo.bodyRect.right + geo.dropletRect.left) / 2f
      val midGapD = evaluateField(210f, metrics, density, merge = 0f, splitting = false, x = midGapX, y = geo.height / 2f)
      assertTrue("$size varco aperto a riposo nel campo SDF (d=$midGapD)", midGapD > 0f)
    }
  }

  @Test
  fun `durante la fusione si forma un ponte liquido continuo senza rigonfiare i fianchi`() {
    val density = 3f
    val metrics = FluidDropletActionMetrics.of(FluidGlassSize.Regular)
    val geo = fluidDropletActionGeometry(
      labelWidthPx = 210f,
      metrics = metrics,
      density = density,
      merge = 0.22f,
      splitting = false,
    )
    assertFalse("a metà fusione usa due pezzi", geo.singleMergedSlab)
    assertFalse("a metà fusione non è a riposo", geo.isResting)
    assertTrue("collo attivo a metà fusione (${geo.neck})", geo.neck > 0.8f)

    // Il varco fra i due rettangoli esiste ancora, ma lo smooth-minimum li unisce nel punto di mezzo (d < 0)!
    assertTrue("i rettangoli hanno ancora un varco geometrico", geo.dropletRect.left > geo.bodyRect.right)
    val midX = (geo.bodyRect.right + geo.dropletRect.left) / 2f
    val bridgeD = evaluateField(210f, metrics, density, merge = 0.22f, splitting = false, x = midX, y = geo.height / 2f)
    assertTrue("il ponte liquido SDF chiude il varco al centro (d=$bridgeD)", bridgeD < 0f)

    // Il ponte resta contenuto nel filo dei lobi: 2 px sopra il bordo superiore deve restare fuori dal vetro (d > 0).
    val aboveTopD = evaluateField(210f, metrics, density, merge = 0.22f, splitting = false, x = midX, y = -2f)
    assertTrue("il ponte non rigonfia oltre il bordo superiore (d=$aboveTopD)", aboveTopD > 0f)
  }

  @Test
  fun `a fusione completata resta una singola lastra pulita e centrata`() {
    val density = 3f
    val metrics = FluidDropletActionMetrics.of(FluidGlassSize.Regular)
    val apart = fluidDropletActionGeometry(210f, metrics, density, merge = 0f, splitting = false)
    val merged = fluidDropletActionGeometry(210f, metrics, density, merge = 1f, splitting = false)

    assertTrue("fuso in una singola lastra", merged.singleMergedSlab)
    assertTrue("a riposo da fuso", merged.isResting)
    assertEquals("larghezza corpo = larghezza totale", merged.outerWidth, merged.bodyRect.width, 0.01f)
    assertTrue("la capsula fusa è più compatta del corpo+varco+goccia", merged.outerWidth < apart.outerWidth)
    assertTrue("l'icona sta dentro la capsula fusa", merged.iconCenterX > merged.labelLeft && merged.iconCenterX < merged.outerWidth)

    val plane = merged.toPlaneShape(0f, 0f, metrics.nominalBlend.value * density, touch = null, motion = 0f)
    assertEquals("una sola lastra nello shader a regime", 1, plane.slabs.size)
  }

  @Test
  fun `in separazione il collo si assottiglia e si spezza prima dell'atterraggio elastico`() {
    // Durante lo split il collo tiene il ponte all'uscita, poi si strozza fra 0,24 e 0,06 ed è -1 a riposo e in overshoot.
    assertEquals(1f, fluidDropletActionNeck(0.50f, splitting = true), 0.001f)
    val midPinch = fluidDropletActionNeck(0.15f, splitting = true)
    assertTrue("a 0,15 in separazione il collo si sta strozzando ($midPinch)", midPinch in -0.5f..0.5f)
    assertEquals(-1f, fluidDropletActionNeck(0.05f, splitting = true), 0.001f)
    assertEquals(-1f, fluidDropletActionNeck(0f, splitting = true), 0.001f)
    assertEquals(-1f, fluidDropletActionNeck(-0.04f, splitting = true), 0.001f)
  }

  @Test
  fun `in RTL corpo e goccia sono specchiati esattamente`() {
    val density = 2f
    val metrics = FluidDropletActionMetrics.of(FluidGlassSize.Regular)
    val ltr = fluidDropletActionGeometry(140f, metrics, density, merge = 0f, splitting = false, rtl = false)
    val rtl = fluidDropletActionGeometry(140f, metrics, density, merge = 0f, splitting = false, rtl = true)

    assertEquals(ltr.outerWidth, rtl.outerWidth, 0.01f)
    assertTrue("in LTR la goccia è a destra del corpo", ltr.dropletRect.left > ltr.bodyRect.right)
    assertTrue("in RTL la goccia è a sinistra del corpo", rtl.dropletRect.right < rtl.bodyRect.left)
    assertEquals("distanza specchiata", ltr.dropletRect.left - ltr.bodyRect.right, rtl.bodyRect.left - rtl.dropletRect.right, 0.01f)
    assertEquals("icona specchiata", ltr.outerWidth - ltr.iconCenterX, rtl.iconCenterX, 0.01f)
  }

  @Test
  fun `il respiro su Succeeded è sobrio e contenuto nel margine del palco`() {
    val density = 3f
    val metrics = FluidDropletActionMetrics.of(FluidGlassSize.Large)
    val rest = fluidDropletActionGeometry(180f, metrics, density, merge = 1f, splitting = false, swell = 0f)
    val peak = fluidDropletActionGeometry(180f, metrics, density, merge = 1f, splitting = false, swell = 1f)

    assertTrue("il vetro si espande lievemente su Succeeded", peak.bodyRect.height > rest.bodyRect.height)
    val growthRatio = (peak.bodyRect.height - rest.bodyRect.height) / rest.bodyRect.height
    assertTrue("respiro sobrio entro l'8% ($growthRatio)", growthRatio in 0.04f..0.08f)
    assertTrue("respiro del contenuto coerente (${peak.contentScale})", peak.contentScale in 1.02f..1.05f)
    val bleedPx = FluidDropletActionProfile.StageBleedMin.value * density
    assertTrue("ampio margine nel palco senza tagli", peak.swellPx < bleedPx * 0.25f)
  }

  @Test
  fun `macchina di fase, reset, aptica e semantica TalkBack`() {
    assertEquals(FluidDropletActionPhase.Idle, fluidDropletActionPhase(FluidActionState.Idle, resetApplied = false))
    assertEquals(FluidDropletActionPhase.Working, fluidDropletActionPhase(FluidActionState.Working(), resetApplied = false))
    assertEquals(FluidDropletActionPhase.Succeeded, fluidDropletActionPhase(FluidActionState.Succeeded, resetApplied = false))
    assertEquals(FluidDropletActionPhase.Failed, fluidDropletActionPhase(FluidActionState.Failed, resetApplied = false))
    assertEquals(FluidDropletActionPhase.Idle, fluidDropletActionPhase(FluidActionState.Succeeded, resetApplied = true))
    assertEquals(FluidDropletActionPhase.Idle, fluidDropletActionPhase(FluidActionState.Failed, resetApplied = true))

    assertFalse(FluidDropletActionPhase.Idle.isMerged)
    assertTrue(FluidDropletActionPhase.Working.isMerged)
    assertTrue(FluidDropletActionPhase.Succeeded.isMerged)
    assertFalse(FluidDropletActionPhase.Failed.isMerged)

    assertTrue(FluidDropletActionPhase.Idle.acceptsTap)
    assertFalse(FluidDropletActionPhase.Working.acceptsTap)
    assertFalse(FluidDropletActionPhase.Succeeded.acceptsTap)
    assertTrue(FluidDropletActionPhase.Failed.acceptsTap)

    assertNull(fluidDropletActionHaptic(FluidDropletActionPhase.Idle, FluidDropletActionPhase.Working))
    assertEquals(FluidHapticEvent.Success, fluidDropletActionHaptic(FluidDropletActionPhase.Working, FluidDropletActionPhase.Succeeded))
    assertEquals(FluidHapticEvent.Error, fluidDropletActionHaptic(FluidDropletActionPhase.Working, FluidDropletActionPhase.Failed))
    assertEquals(FluidHapticEvent.Close, fluidDropletActionHaptic(FluidDropletActionPhase.Working, FluidDropletActionPhase.Cancelled))
    assertNull(fluidDropletActionHaptic(FluidDropletActionPhase.Succeeded, FluidDropletActionPhase.Succeeded))

    val itLabels = FluidActionLabels()
    val (idleName, idleStatus) = fluidDropletActionSemantics(
      FluidDropletActionPhase.Idle, "Pubblica", "Pubblicazione…", "Pubblicato", "Riprova", null, itLabels, null, false,
    )
    assertEquals("Pubblica", idleName)
    assertNull(idleStatus)

    val (workName, workStatus) = fluidDropletActionSemantics(
      FluidDropletActionPhase.Working, "Pubblica", "Pubblicazione…", "Pubblicato", "Riprova", null, itLabels, 0.52f, false,
    )
    assertEquals("Pubblicazione…", workName)
    assertEquals("50%", workStatus)

    val (_, pausedStatus) = fluidDropletActionSemantics(
      FluidDropletActionPhase.Working, "Pubblica", "Pubblicazione…", "Pubblicato", "Riprova", null, itLabels, 0.42f, true,
    )
    assertEquals("In pausa, 42%", pausedStatus)

    val (sameLabelWork, fallbackWorkStatus) = fluidDropletActionSemantics(
      FluidDropletActionPhase.Working, "Pubblica", "Pubblica", "Pubblica", "Pubblica", null, itLabels, null, false,
    )
    assertEquals("Pubblica", sameLabelWork)
    assertEquals(itLabels.send.working, fallbackWorkStatus)
  }

  @Test
  fun `le firme preesistenti di FluidActionButton compilano intatte accanto al nuovo overload droplet`() {
    // Prova a tempo di compilazione: le forme esistenti non hanno ambiguità con il nuovo overload.
    assertTrue(FluidDropletActionProfile.CheckDrawMs in 400..540)
    assertEquals(250f, FluidDropletActionProfile.LabelSwapMs, 0f)
  }
}

@Composable
@Suppress("unused")
private fun CompatCheckDropletActionCalls(
  state: FluidActionState,
  backdrop: GlassBackdropState,
) {
  // Tutte le firme preesistenti di FluidActionButton devono compilare invariate.
  FluidActionButton(FluidActionPreset.Send, state, onClick = {})
  FluidActionButton(FluidActionPreset.Save, state, onClick = {}, label = "Salva")
  FluidActionButton(
    FluidActionPreset.Save, state, {}, Modifier, "Salva", true,
    FluidGlassButtonStyle.Prominent, FluidGlassSize.Regular, backdrop, null,
  )
  // Nuovo overload retrocompatibile droplet = true / false.
  FluidActionButton(
    preset = FluidActionPreset.Send,
    state = state,
    onClick = {},
    label = "Pubblica",
    droplet = true,
    pendingLabel = "Pubblicazione…",
    successLabel = "Pubblicato",
    errorLabel = "Riprova",
    dropletIcon = FluidIcons.Send,
    resetAfterMillis = 2_000L,
    resetKey = 0,
    style = FluidGlassButtonStyle.Prominent,
    size = FluidGlassSize.Regular,
    backdrop = backdrop,
  )
  // Componibili diretti FluidDropletActionButton (testo e preset).
  FluidDropletActionButton(
    label = "Pubblica",
    state = state,
    onClick = {},
    pendingLabel = "Pubblicazione…",
    successLabel = "Pubblicato",
    errorLabel = "Errore · Riprova",
    resetAfterMillis = 1_500L,
    resetKey = "k0",
    style = FluidGlassButtonStyle.Glass,
    size = FluidGlassSize.Large,
    backdrop = backdrop,
  )
  FluidDropletActionButton(
    preset = FluidActionPreset.Download,
    state = state,
    onClick = {},
    style = FluidGlassButtonStyle.Filled(Color.Black, Color.White),
    size = FluidGlassSize.Compact,
    backdrop = backdrop,
  )
}
