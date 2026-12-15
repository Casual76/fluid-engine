package dev.antigravity.fluidengine.ui.glass.field

import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassOptics
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · FY-82 (Fluidify), scelta D-1 = A di Alessio: menu e fogli (`Modal`) più smerigliati, così dietro si vedono colori
 * e forme e non parole; la pillola `Floating` com'è; `Bar` e `Content` com'erano. Un solo valore interno la accende o la
 * spegne ([GlassLiquidProfile.modalFrost], di serie [GlassLiquidModalFrost]).
 *
 * Piena da 96 dp di lato corto in su (ogni pannello), niente sotto i 48 dp (un `Modal` grande come un tasto, come la
 * sagoma del menu che nasce da un tasto al primo fotogramma), e in mezzo il peso del velo dei grandi.
 *
 * Le regole sono della ricetta, che è pura: si provano sul JVM. La misura col vetro vero sta nel sample
 * (`R39FY82GlassLegibilityTest`).
 */
class R39FY82ModalFrostTest {

  private val shipped = GlassLiquidProfile.Default
  private val off = shipped.copy(modalFrost = 1f)

  private fun blur(role: GlassRole, w: Float, h: Float, optics: GlassOptics, profile: GlassLiquidProfile = shipped) =
    glassRecipe(role, w, h, darkSide = false, optics = optics, profile = profile).blurDp

  @Test
  fun iModalDiSerieHannoLaSmerigliaturaDichiarata() {
    assertEquals(2.6f, GlassLiquidModalFrost, 0f)
    assertEquals(GlassLiquidModalFrost, shipped.modalFrost, 0f)
    // Un pannello grande arriva ai 17,5 dp che il vetro di prima dichiarava per i `Modal`.
    assertEquals(4.5f * 2.6f * 1.5f, blur(GlassRole.Modal, 330f, 380f, GlassDefaults.panelOptics()), 1e-4f)
    // Tutte le ottiche di serie dei pannelli, da 96 dp di lato corto in su: 2,6 volte la ricetta con la scelta spenta.
    val panels = listOf(
      GlassDefaults.optics(GlassRole.Modal),
      GlassDefaults.panelOptics(),
      GlassDefaults.panelOptics(compact = true),
      GlassDefaults.panelOptics(overSharpPage = true),
      GlassDefaults.panelOptics(compact = true, overSharpPage = true),
    )
    for (optics in panels) {
      for ((w, h) in listOf(96f to 96f, 170f to 192f, 330f to 380f, 400f to 640f, 640f to 120f)) {
        val before = blur(GlassRole.Modal, w, h, optics, off)
        assertEquals("$optics a $w×$h", before * GlassLiquidModalFrost, blur(GlassRole.Modal, w, h, optics), 1e-4f)
      }
      // Un `Modal` grande come un tasto resta il vetro di prima.
      for (side in listOf(0f, 20f, 44f, 46f, 48f)) {
        assertEquals("$optics a $side", blur(GlassRole.Modal, side, side, optics, off), blur(GlassRole.Modal, side, side, optics), 0f)
      }
    }
  }

  @Test
  fun fra48E96DpSaleSenzaScalini() {
    // Fra un tasto e un pannello la smerigliatura in più sale col peso del velo dei grandi: sempre fra 1 e 2,6 volte,
    // mai in giù, e mezzo dp di lato non la sposta più di un soffio.
    val panel = GlassDefaults.panelOptics(compact = true)
    var lastRatio = 1f
    var side = 40f
    while (side <= 120f) {
      val ratio = blur(GlassRole.Modal, side, side, panel) / blur(GlassRole.Modal, side, side, panel, off)
      assertTrue("$side: $ratio", ratio in 1f..GlassLiquidModalFrost + 1e-5f)
      assertTrue("$side: scende ($lastRatio -> $ratio)", ratio >= lastRatio - 1e-6f)
      assertTrue("$side: scalino ($lastRatio -> $ratio)", ratio - lastRatio < 0.05f)
      assertEquals("$side", 1f + (GlassLiquidModalFrost - 1f) * glassLiquidLargeVeilGain(side), ratio, 1e-4f)
      lastRatio = ratio
      side += 0.5f
    }
    assertEquals(GlassLiquidModalFrost, lastRatio, 1e-4f)
  }

  @Test
  fun barraContenutoPillolaETastiNonCambiano() {
    val others = listOf(
      Triple(GlassRole.Bar, 360f to 62f, GlassDefaults.optics(GlassRole.Bar)),
      Triple(GlassRole.Floating, 156f to 56f, GlassDefaults.optics(GlassRole.Floating)),
      Triple(GlassRole.Content, 300f to 96f, GlassDefaults.optics(GlassRole.Content)),
      Triple(GlassRole.Content, 300f to 96f, GlassDefaults.stackedContentOptics()),
      Triple(GlassRole.Interactive, 44f to 44f, GlassDefaults.buttonOptics()),
      Triple(GlassRole.Interactive, 44f to 44f, GlassDefaults.optics(GlassRole.Interactive)),
    )
    for ((role, size, optics) in others) {
      for (dark in listOf(false, true)) {
        val a = glassRecipe(role, size.first, size.second, dark, optics = optics, profile = shipped)
        val b = glassRecipe(role, size.first, size.second, dark, optics = optics, profile = off)
        assertEquals("$role", b.blurDp, a.blurDp, 0f)
        assertEquals("$role", b.paddingDp, a.paddingDp, 0f)
        assertEquals("$role", b.captureScale, a.captureScale, 0f)
        assertEquals("$role", b.mix, a.mix, 0f)
      }
    }
  }

  @Test
  fun loScrimDeiModaliRestaAppenaSfocato() {
    // Lo scrim è `Modal` ma non è un pannello: spegne la regola della taglia (`sizeResponse` 0), e con lei la
    // smerigliatura in più. Ai tre livelli dello scrim (blurScale 1,5, 2, 2,6).
    for (scale in listOf(1.5f, 2f, 2.6f)) {
      val scrim = GlassDefaults.optics(GlassRole.Modal).copy(blurScale = scale, sizeResponse = 0f)
      assertEquals("scrim $scale", blur(GlassRole.Modal, 400f, 800f, scrim, off), blur(GlassRole.Modal, 400f, 800f, scrim), 0f)
    }
  }

  @Test
  fun ilViaggioDelMenuSegueIlPesoDeiGrandiENonLaMescola() {
    // Il menu che nasce da un tasto mescola l'ottica del tasto e quella del pannello lungo il viaggio, e passa alla
    // ricetta il peso del velo dei grandi guidato nel tempo (`PhysicsLargeVeil`). La smerigliatura in più segue quel
    // peso, non la mescola: dove la mescola salta (due forme uguali) non salta niente. A peso zero (il primo fotogramma,
    // sul tasto) è la ricetta di prima, a peso uno (il pannello fermo) quella piena.
    val button = GlassDefaults.buttonOptics()
    val panel = GlassDefaults.panelOptics(compact = true)
    fun travel(side: Float, optics: GlassOptics, weight: Float, profile: GlassLiquidProfile = shipped) =
      glassRecipe(GlassRole.Modal, side, side, darkSide = false, optics = optics, largeVeil = weight, profile = profile).blurDp
    for (side in listOf(46f, 60f, 120f, 240f, 400f)) {
      for (weight in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
        val atStart = travel(side, button, weight)
        assertEquals("$side, peso $weight", travel(side, button, weight, off) * (1f + (GlassLiquidModalFrost - 1f) * weight), atStart, 1e-4f)
        val steps = 40
        for (i in 0..steps) {
          val t = i / steps.toFloat()
          val mixed = panel.copy(
            blurScale = button.blurScale + (panel.blurScale - button.blurScale) * t,
            sizeResponse = button.sizeResponse + (panel.sizeResponse - button.sizeResponse) * t,
          )
          assertEquals("$side, peso $weight, t=$t", atStart, travel(side, mixed, weight), 0f)
        }
      }
      // A peso zero è il vetro di prima.
      assertEquals("$side", travel(side, button, 0f, off), travel(side, button, 0f), 0f)
    }
  }

  @Test
  fun laCatturaRestaAllaRisoluzioneDelRuolo() {
    // La smerigliatura in più non entra nella risoluzione della cattura: è quella decisa in composizione, uguale a ogni
    // taglia e uguale a prima (dalla parte sicura: una sfocatura più larga ne chiederebbe di meno).
    for (optics in listOf(GlassDefaults.optics(GlassRole.Modal), GlassDefaults.panelOptics(), GlassDefaults.buttonOptics())) {
      for ((w, h) in listOf(0f to 0f, 46f to 46f, 170f to 192f, 330f to 380f)) {
        val now = glassRecipe(GlassRole.Modal, w, h, darkSide = false, optics = optics, profile = shipped)
        val before = glassRecipe(GlassRole.Modal, w, h, darkSide = false, optics = optics, profile = off)
        assertEquals("$optics $w×$h", before.captureScale, now.captureScale, 0f)
        assertEquals("$optics $w×$h", glassLiquidCaptureScale(GlassRole.Modal, optics), now.captureScale, 0f)
      }
    }
  }

  @Test
  fun chiChiedeDiPiuOMenoRestaDallaSuaParte() {
    // Meno della soglia degli attenuatori: la stessa frazione, zero resta zero.
    val panel = GlassDefaults.panelOptics()
    assertEquals(0f, blur(GlassRole.Modal, 330f, 380f, panel.copy(blurScale = 0f)), 0f)
    // Più del ruolo: la più larga fra la richiesta e la serie nuova, mai meno di prima.
    val asked = panel.copy(blurScale = 7f)
    assertTrue(blur(GlassRole.Modal, 330f, 380f, asked) >= blur(GlassRole.Modal, 330f, 380f, asked, off))
    assertEquals(blur(GlassRole.Modal, 330f, 380f, panel), blur(GlassRole.Modal, 330f, 380f, asked), 1e-4f)
    val most = panel.copy(blurScale = 100f)
    assertEquals(
      blur(GlassRole.Modal, 330f, 380f, panel, off) * GlassLiquidFrostRequestMax,
      blur(GlassRole.Modal, 330f, 380f, most),
      1e-4f,
    )
  }

  @Test
  fun unSoloValoreLaSpegne() {
    // Con `modalFrost` a 1 la funzione del ruolo è l'attenuatore di prima, al bit, per ogni ruolo e ogni richiesta.
    var scale = 0f
    while (scale <= 12f) {
      for (role in GlassRole.entries) {
        val optics = GlassDefaults.optics(role).copy(blurScale = scale)
        assertEquals(
          "$role $scale",
          glassOpticsFrost(scale, glassLiquidRoleBlurScale(role)),
          glassLiquidRoleFrost(role, optics, off),
          0f,
        )
      }
      scale += 0.25f
    }
    // Il profilo di prima delle scelte non l'ha.
    assertEquals(1f, GlassLiquidProfile.BeforeChoices.modalFrost, 0f)
    // E il margine del pannello in viaggio la conta: copre la smerigliatura più larga.
    assertTrue(
      glassTravelPaddingDp(GlassRole.Modal, GlassDefaults.panelOptics(), GlassDefaults.buttonOptics()) >
        glassTravelPaddingDp(GlassRole.Modal, GlassDefaults.panelOptics(), GlassDefaults.buttonOptics(), profile = off),
    )
  }
}
