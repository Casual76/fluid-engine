// I numeri di riferimento di questo file vengono da Voice Glow di Libraries.dev (commit
// 9194b0e215390773abbc753da506b35a081ad501), Copyright (c) 2026 Jakub Antalik, licenza MIT: LICENSES/LibrariesDev-VoiceGlow.md.
package dev.antigravity.fluidengine.aiui.voice

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.antigravity.fluidengine.aiui.halo.FluidHaloColours
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
import dev.antigravity.fluidengine.ui.fluid.FluidComposerSlots
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowColors
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowLook
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPalette
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowSweep
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier as Mod

class K12DictationGlowLogicTest {
  @Test fun edgesPlaceTheBeamOnTheRightSideInBothDirections() {
    assertEquals(DictationGlowPose(400, 240, 0, 0, 0f, false), dictationGlowPose(FluidDictationGlowEdge.Bottom, false, 400, 240))
    assertEquals(DictationGlowPose(400, 240, 0, 0, 0f, true), dictationGlowPose(FluidDictationGlowEdge.Top, true, 400, 240))
    // Il bordo basso del fascio ruotato di 90° in senso orario guarda a sinistra.
    assertEquals(DictationGlowPose(240, 400, 80, -80, 90f, false), dictationGlowPose(FluidDictationGlowEdge.Start, false, 400, 240))
    assertEquals(DictationGlowPose(240, 400, 80, -80, -90f, false), dictationGlowPose(FluidDictationGlowEdge.End, false, 400, 240))
    assertEquals(-90f, dictationGlowPose(FluidDictationGlowEdge.Start, true, 400, 240).rotation)
    assertEquals(90f, dictationGlowPose(FluidDictationGlowEdge.End, true, 400, 240).rotation)
    // Il centro del fascio ruotato coincide col centro del contenuto.
    for (edge in FluidDictationGlowEdge.entries) {
      val p = dictationGlowPose(edge, false, 360, 200)
      assertEquals(180f, p.x + p.width / 2f, .5f)
      assertEquals(100f, p.y + p.height / 2f, .5f)
    }
  }

  private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

  private fun FluidVoiceGlowColors.all() =
    listOf(center, left, right, outerLeft, outerRight, farLeft, farRight, core, above, mid, below).map(::hex)

  @Test fun ariaIsTheDefaultPaletteOfD109AndTheOriginalsAreAllThere() {
    // D-109 della Fluid Keyboard, prototipo T14.2: sette colori dal centro verso fuori, poi centro, sopra, in mezzo, sotto.
    val aria = FluidDictationGlowColours.Aria
    assertEquals(
      listOf("#5A7DFF", "#9A6BFF", "#2FD6C3", "#5AA9FF", "#B07FFF", "#3F63FF", "#35E0B8", "#FFFFFF", "#B48CFF", "#4FF0D0", "#5C8CFF"),
      aria.dark.all(),
    )
    assertEquals(
      listOf("#2F55F0", "#7B4DF0", "#12B3A1", "#3D8EF0", "#9466F0", "#2948E0", "#10BD9E", "#8C7BFF", "#B08CFF", "#6CC0FF", "#2FD9B0"),
      aria.light.all(),
    )
    assertFalse(aria.staticColors)
    assertEquals(
      listOf("Colorful", "Mono", "Ocean", "Sunset", "Forest", "Candy", "Ice", "Gold"),
      FluidDictationGlowColours.Originals.map { it.palette.name },
    )
    assertTrue(FluidDictationGlowColours.Originals.all { it.dark == FluidVoiceGlowColors() && it.light == it.dark && !it.staticColors })
    val halo = FluidHaloColours.aurora()
    val pearl = FluidDictationGlowColours.fromHalo(halo)
    assertEquals(halo.accent, pearl.dark.center)
    assertEquals(halo.tertiary, pearl.dark.left)
    assertEquals(halo.secondary, pearl.dark.right)
    assertEquals(Color.Unspecified, pearl.dark.core)
    assertEquals(pearl.dark, pearl.light)
    assertTrue(pearl.staticColors)
  }

  @Test fun coloursReplaceOnlyPaletteTintsAndRotationForTheTheme() {
    val style = FluidVoiceGlowStyle(
      preset = FluidVoiceGlowPreset.Mobile, palette = FluidVoiceGlowPalette.Gold, threshold = .1f, attackMillis = 90,
      reach = 2f, strength = .5f, staticColors = true,
    )
    val aria = FluidDictationGlowColours.Aria
    assertEquals(style.copy(palette = FluidVoiceGlowPalette.Colorful, colors = aria.dark, staticColors = false), aria.applyTo(style, true))
    assertEquals(style.copy(palette = FluidVoiceGlowPalette.Colorful, colors = aria.light, staticColors = false), aria.applyTo(style, false))
  }

  @Test fun defaultsAreThoseOfD109() {
    // D-109 della Fluid Keyboard, prototipo T14.2: il preset mobile dell'originale (scale 1,25, reach 3, spread 0,45,
    // flow 60, bend 70, banda 1,8/1,7, offset 50, distortion 0,62, strength 1: le misure le prova K12D109DefaultsTest in
    // engine-ui), attack 0,325 s, release 0,86 s, idle 0,18, respiro 5,2 s, e il fascio dell'elaborazione del prototipo.
    val style = FluidDictationGlowDefaults.Style
    assertEquals(FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile, sweep = FluidVoiceGlowSweep()), style)
    assertEquals(FluidVoiceGlowLook.Glow, style.look)
    assertEquals(1f, style.scale)
    assertEquals(.015f, style.threshold)
    assertEquals(325, style.attackMillis)
    assertEquals(860, style.releaseMillis)
    assertEquals(.18f, style.idle)
    assertEquals(FluidVoiceGlowSweep(450, 1800, .78f, .62f), style.sweep)
    assertEquals(FluidVoiceGlowPreset.Pill, FluidDictationGlowDefaults.FieldStyle.preset)
    assertEquals(style.sweep, FluidDictationGlowDefaults.FieldStyle.sweep)
    // Il livello del fascio arriva già fra 0 e 1 (come `level` nell'originale, che non applica il guadagno).
    assertEquals(1f, style.sensitivity)
    assertTrue(style.cornerRadius == Dp.Unspecified)
    // sensitivity 3,1 e threshold 0,015 valgono per il livello dal microfono, dopo il guadagno di base 5.
    val meter = FluidVoiceMeter(48_000)
    assertEquals(3.1f, meter.sensitivity)
    assertEquals(.015f, meter.threshold)
    assertEquals(325, meter.attackMillis)
    assertEquals(860, meter.releaseMillis)
    assertEquals(5f, FluidVoiceMeter.BaseGain)
    assertEquals(1024, FluidVoiceMeter.Window)
  }

  @Test fun withComposerHaloKeepsEveryOtherField() {
    val ctor = FluidSearchSpec::class.java.constructors.filter { !it.isSynthetic && it.parameterCount < 30 }
      .maxBy { it.parameterCount }
    // Se FluidSearchSpec cresce, withComposerHalo deve portare anche il campo nuovo.
    assertEquals(24, ctor.parameterCount)
    val halo = object : FluidComposerHalo {}
    val before = FluidSearchSpec(
      query = "ciao", onQueryChange = {}, prompt = "Chiedi", maxLines = 4, active = true,
      composer = FluidComposerSlots(halo = object : FluidComposerHalo {}), onCloseClick = {},
    )
    val after = before.withComposerHalo(halo)
    assertNotSame(before, after)
    assertSame(halo, after.composer?.halo)
    for (getter in FluidSearchSpec::class.java.methods.filter { it.name.startsWith("get") && it.parameterCount == 0 }) {
      if (getter.name == "getComposer" || getter.name == "getClass") continue
      assertEquals(getter.name, getter.invoke(before), getter.invoke(after))
    }
    val plain = FluidSearchSpec(query = "", onQueryChange = {})
    assertSame(plain, plain.withComposerHalo(halo))
  }

  @Test fun publicSurfaceIsSmallAndStable() {
    val kt = Class.forName("dev.antigravity.fluidengine.aiui.voice.FluidDictationGlowKt")
    val publics = kt.declaredMethods.filter { Mod.isPublic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
    val ceilingGlow = publics.single { it.startsWith("FluidDictationGlow-") }
    // `dictationGlowPose` è internal: nel bytecode le funzioni internal di primo livello restano pubbliche.
    assertEquals(
      setOf(ceilingGlow, "rememberFluidDictationGlowHalo", "withComposerHalo"),
      publics - "dictationGlowPose",
    )
    // Compatibilita' binaria: la firma K-12 senza `ceiling` resta nel bytecode (@Deprecated(HIDDEN) → ACC_SYNTHETIC).
    val legacyGlow = kt.declaredMethods.single { it.name == "FluidDictationGlow" }
    assertTrue("la firma legacy deve essere pubblica e synthetic (@Deprecated(HIDDEN))", Mod.isPublic(legacyGlow.modifiers) && legacyGlow.isSynthetic)
    val bool = java.lang.Boolean.TYPE
    val legacyTypes = listOf(Function0::class.java, androidx.compose.ui.Modifier::class.java, bool, bool, bool,
      FluidDictationGlowColours::class.java, FluidDictationGlowEdge::class.java, FluidVoiceGlowStyle::class.java,
      FluidDictationGlowLayer::class.java, bool, bool, kotlin.jvm.functions.Function3::class.java)
    assertEquals(legacyTypes, legacyGlow.parameterTypes.take(12))
    assertEquals(16, legacyGlow.parameterCount)
    // La firma nuova K-14 (P7) aggiunge `ceiling: Dp` (unboxed `float` su JVM) prima di `content`.
    val newGlow = kt.declaredMethods.single { it.name == ceilingGlow }
    assertEquals(
      legacyTypes.take(11) + listOf(java.lang.Float.TYPE, kotlin.jvm.functions.Function3::class.java),
      newGlow.parameterTypes.take(13),
    )
    assertEquals(64f, FluidDictationGlowDefaults.CeilingFade.value, 0f)
    val halo = kt.declaredMethods.single { it.name == "rememberFluidDictationGlowHalo" }
    assertEquals(FluidDictationGlowHalo::class.java, halo.returnType)
    assertTrue(FluidComposerHalo::class.java.isAssignableFrom(FluidDictationGlowHalo::class.java))
    assertEquals(listOf("Bottom", "Top", "Start", "End"), FluidDictationGlowEdge.entries.map { it.name })
    assertEquals(listOf("Over", "Under"), FluidDictationGlowLayer.entries.map { it.name })
    // Nessun tipo della grafica di piattaforma nelle firme pubbliche: lo shader resta dentro engine-ui.
    val leaked = (kt.declaredMethods.toList() + FluidVoiceMeter::class.java.methods + FluidDictationGlowColours::class.java.methods)
      .filter { Mod.isPublic(it.modifiers) }
      .flatMap { it.parameterTypes.toList() + it.returnType }
      .filter { it.name.startsWith("android.graphics") }
    assertTrue(leaked.toString(), leaked.isEmpty())
    val meter = FluidVoiceMeter::class.java
    assertEquals(setOf("write", "reset", "getRms", "getDrive", "getLevel", "getSampleRate", "getSensitivity",
      "getThreshold", "getAttackMillis", "getReleaseMillis", "write\$default"),
      meter.declaredMethods.filter { Mod.isPublic(it.modifiers) }.map { it.name }.toSet())
  }
}
