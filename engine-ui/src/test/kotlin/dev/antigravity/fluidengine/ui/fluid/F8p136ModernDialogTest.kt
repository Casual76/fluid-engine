package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.theme.resolveFluidColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifiche pure del dialogo moderno (4.0, F8.136 / F8.136b):
 * - geometria concentrica perfetta (`r_outer = padding + r_button = 38 dp`);
 * - larghezza adattiva compatta (`320 dp`) vs contenuto (`420 dp`) e margine schermo (`16 dp`);
 * - impilamento automatico per 3+ tasti, etichette lunghe/200% e `FluidConfirmationDialog`,
 *   con ordine azione principale in alto e Annulla in fondo;
 * - contrasto >= 4,5:1 garantito su `Normal`, `Preferred` e `Destructive` sul riempimento piatto
 *   a tinta unita, per ogni preset e tema (chiaro, scuro, AMOLED, alto contrasto, accenti estremi);
 * - riempimento neutro identico fra `Normal` e `Destructive` (zero tinta rosa, solo testo rosso) e
 *   bordicino perimetrale vetroso sottile (`~0,75–1,35 dp`) con ombra sussurrata;
 * - token e traiettorie di animazione (`0,92 → 1,0` molla morbida, `1,0 → 0,97` in `150 ms`).
 */
class F8p136ModernDialogTest {

  @Test
  fun `gli angoli del pannello e delle capsule sono perfettamente concentrici a 38 e 24 dp`() {
    assertEquals(14.dp, FluidAlertDefaults.ButtonPadding)
    assertEquals(48.dp, FluidAlertDefaults.ButtonMinHeight)
    assertEquals(24.dp, FluidAlertDefaults.ButtonCornerRadius)
    assertEquals(38.dp, FluidAlertDefaults.OuterCornerRadius)
    assertEquals(
      FluidAlertDefaults.ButtonPadding + FluidAlertDefaults.ButtonCornerRadius,
      FluidAlertDefaults.OuterCornerRadius,
    )
    assertEquals(FluidRadius.Sheet, FluidAlertDefaults.OuterCornerRadius)

    // Verifica tramite l'aritmetica concentrica dell'engine: capsula a 14 px dai bordi di un pannello 320x210 con r=38.
    val panelSize = Size(320f, 210f)
    val outer = FluidCornerRadii.all(FluidAlertDefaults.OuterCornerRadius.value)
    val inset = FluidAlertDefaults.ButtonPadding.value
    val buttonH = FluidAlertDefaults.ButtonMinHeight.value
    val leftCapsule = Rect(inset, panelSize.height - inset - buttonH, 155f, panelSize.height - inset)
    val rightCapsule = Rect(165f, panelSize.height - inset - buttonH, panelSize.width - inset, panelSize.height - inset)
    val leftRadii = concentricCornerRadii(outer, panelSize, leftCapsule, minimumPx = FluidAlertDefaults.ButtonCornerRadius.value)
    val rightRadii = concentricCornerRadii(outer, panelSize, rightCapsule, minimumPx = FluidAlertDefaults.ButtonCornerRadius.value)

    assertEquals(24f, leftRadii.bottomLeft, 1e-3f)
    assertEquals(24f, rightRadii.bottomRight, 1e-3f)
  }

  @Test
  fun `larghezza del dialogo compatta a 320 dp, fino a 420 dp con contenuto, mai oltre i margini schermo`() {
    assertEquals(320.dp, fluidAlertMaxWidth(hasContent = false))
    assertEquals(420.dp, fluidAlertMaxWidth(hasContent = true))

    // Telefono stretto (340 dp): lascia 16 dp per lato -> 308 dp.
    assertEquals(308.dp, fluidAlertResolvedWidth(340.dp, hasContent = false))
    assertEquals(308.dp, fluidAlertResolvedWidth(340.dp, hasContent = true))

    // Telefono standard (411 dp): compatto 320 dp, con contenuto 379 dp.
    assertEquals(320.dp, fluidAlertResolvedWidth(411.dp, hasContent = false))
    assertEquals(379.dp, fluidAlertResolvedWidth(411.dp, hasContent = true))

    // Tablet (800 dp): compatto 320 dp, con contenuto 420 dp.
    assertEquals(320.dp, fluidAlertResolvedWidth(800.dp, hasContent = false))
    assertEquals(420.dp, fluidAlertResolvedWidth(800.dp, hasContent = true))
  }

  @Test
  fun `disposizione azioni affianca 2 scelte corte e impila 1, 3+, etichette lunghe o conferme`() {
    assertTrue(fluidAlertShouldStackActions(actionCount = 1, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(120)))
    assertFalse(fluidAlertShouldStackActions(actionCount = 2, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(160, 180)))
    assertTrue(fluidAlertShouldStackActions(actionCount = 2, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(160, 310)))
    assertTrue(fluidAlertShouldStackActions(actionCount = 2, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(281, 120)))
    assertTrue(fluidAlertShouldStackActions(actionCount = 2, forceStack = true, slotWidthPx = 280, intrinsicWidthsPx = listOf(100, 100)))
    assertTrue(fluidAlertShouldStackActions(actionCount = 2, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(100, 100), fontScale = 2.0f))
    assertFalse(fluidAlertShouldStackActions(actionCount = 2, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(100, 100), fontScale = 1.3f))
    assertTrue(fluidAlertShouldStackActions(actionCount = 3, forceStack = false, slotWidthPx = 280, intrinsicWidthsPx = listOf(100, 100, 100)))
  }

  @Test
  fun `quando 2 azioni si impilano automaticamente la scelta principale va in alto e Annulla in fondo`() {
    val cancelAndDelete = listOf(
      FluidAlertAction("Annulla", {}),
      FluidAlertAction("Elimina", {}, emphasis = FluidAlertAction.Emphasis.Destructive),
    )
    assertEquals(listOf(1, 0), fluidAlertStackedOrder(cancelAndDelete, forceStack = false))

    val cancelAndSave = listOf(
      FluidAlertAction("Annulla", {}),
      FluidAlertAction("Salva", {}, emphasis = FluidAlertAction.Emphasis.Preferred),
    )
    assertEquals(listOf(1, 0), fluidAlertStackedOrder(cancelAndSave, forceStack = false))

    // Se l'azione in evidenza è già prima, l'ordine resta [0, 1].
    val saveAndCancel = listOf(
      FluidAlertAction("Salva", {}, emphasis = FluidAlertAction.Emphasis.Preferred),
      FluidAlertAction("Annulla", {}),
    )
    assertEquals(listOf(0, 1), fluidAlertStackedOrder(saveAndCancel, forceStack = false))

    // Conferma (`forceStack = true`) e 3+ azioni mantengono l'ordine dichiarato.
    assertEquals(listOf(0, 1), fluidAlertStackedOrder(cancelAndDelete, forceStack = true))
    val three = listOf(
      FluidAlertAction("Salva", {}, emphasis = FluidAlertAction.Emphasis.Preferred),
      FluidAlertAction("Non salvare", {}, emphasis = FluidAlertAction.Emphasis.Destructive),
      FluidAlertAction("Annulla", {}),
    )
    assertEquals(listOf(0, 1, 2), fluidAlertStackedOrder(three, forceStack = false))
  }

  @Test
  fun `tutti e tre gli stili garantiscono contrasto almeno 4,5 a 1 su ogni preset, tema e accento estremo`() {
    val cases = buildColorCases()
    val emphases = FluidAlertAction.Emphasis.entries

    cases.forEach { case ->
      listOf(false, true).forEach { highContrast ->
        emphases.forEach { emphasis ->
          val palette = fluidAlertButtonPalette(
            emphasis = emphasis,
            scheme = case.scheme,
            darkSide = case.darkSide,
            highContrast = highContrast,
            enabled = true,
          )
          val panelGround = fluidAlertPanelGround(case.scheme, case.darkSide)
          val effectiveSurfaces = listOf(
            "fill/panel" to palette.fill.compositeOver(panelGround),
            "fill/surfaceHigh" to palette.fill.compositeOver(case.scheme.surfaceContainerHigh),
          )
          effectiveSurfaces.forEach { (surfaceName, bg) ->
            val ratio = fluidContrastRatio(palette.labelColor, bg)
            assertTrue(
              "${case.label} hc=$highContrast $emphasis ($surfaceName): contrasto=$ratio < 4.5 (ink=${palette.labelColor}, bg=$bg)",
              ratio >= FluidAlertDefaults.MinLabelContrast,
            )
          }
        }
      }
    }
  }

  @Test
  fun `il tasto primario su blu di sistema resta blu con scritta bianca leggibile`() {
    val fluidLight = resolveFluidColorScheme(
      settings = EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "fluid"),
      isDark = false,
    )
    val palette = fluidAlertButtonPalette(
      emphasis = FluidAlertAction.Emphasis.Preferred,
      scheme = fluidLight,
      darkSide = false,
    )
    assertEquals(Color.White, palette.labelColor)
    assertEquals(1f, palette.fill.alpha, 1e-4f)
    assertTrue("il canale blu resta dominante", palette.fill.blue > palette.fill.red && palette.fill.blue > palette.fill.green)
    assertTrue(fluidContrastRatio(palette.labelColor, palette.fill) >= FluidAlertDefaults.MinLabelContrast)
  }

  @Test
  fun `i tasti usano tinta unita piatta, neutro identico su distruttivo, bordicino vetroso sottile e disabilitazione pulita`() {
    val light = resolveFluidColorScheme(settings = EngineSettings(accentMode = AccentMode.BRAND), isDark = false)
    val dark = resolveFluidColorScheme(settings = EngineSettings(accentMode = AccentMode.BRAND), isDark = true)

    listOf(false to light, true to dark).forEach { (isDark, scheme) ->
      // F8.136b: Normal e Destructive condividono esattamente riempimento neutro opaco, bordicino e ombra (zero rosa!).
      val normalQuiet = fluidAlertButtonPalette(FluidAlertAction.Emphasis.Normal, scheme, darkSide = isDark)
      val destructive = fluidAlertButtonPalette(FluidAlertAction.Emphasis.Destructive, scheme, darkSide = isDark)
      assertEquals("dark=$isDark: riempimento neutro opaco a tinta unita", 1f, normalQuiet.fill.alpha, 1e-4f)
      assertEquals("dark=$isDark: Destructive ha lo stesso riempimento piatto di Normal", normalQuiet.fill, destructive.fill)
      assertEquals("dark=$isDark: Destructive ha lo stesso bordicino base di Normal", normalQuiet.rimBase, destructive.rimBase)
      assertEquals("dark=$isDark: Destructive ha lo stesso riflesso perimetrale di Normal", normalQuiet.rimSpecularPeak, destructive.rimSpecularPeak)
      assertEquals("dark=$isDark: Destructive ha la stessa ombra di Normal", normalQuiet.contactShadow, destructive.contactShadow)
      assertNotEquals("dark=$isDark: Destructive cambia solo il colore dell'etichetta", normalQuiet.labelColor, destructive.labelColor)
      assertTrue("dark=$isDark: etichetta Destructive resta rossa", destructive.labelColor.red > destructive.labelColor.green && destructive.labelColor.red > destructive.labelColor.blue)

      FluidAlertAction.Emphasis.entries.forEach { emphasis ->
        val normal = fluidAlertButtonPalette(emphasis, scheme, darkSide = isDark, highContrast = false, enabled = true)
        val hc = fluidAlertButtonPalette(emphasis, scheme, darkSide = isDark, highContrast = true, enabled = true)
        val disabled = fluidAlertButtonPalette(emphasis, scheme, darkSide = isDark, highContrast = false, enabled = false)

        // Bordicino vetroso perimetrale sottile e sussurrato (confinato al bordo ~0,75–1,35 dp).
        assertTrue("$emphasis dark=$isDark: rimBase presente", normal.rimBase.alpha > 0f)
        assertTrue("$emphasis dark=$isDark: rimBase sottile", normal.rimBaseWidthDp in 0.7f..1.0f)
        assertTrue("$emphasis dark=$isDark: rimSpecular sottile", normal.rimSpecularWidthDp in 0.9f..1.25f)
        assertTrue("$emphasis dark=$isDark: picco NO > quiete NE/SO", normal.rimSpecularPeak.alpha > normal.rimSpecularQuiet.alpha)
        assertTrue("$emphasis dark=$isDark: picco SE > quiete NE/SO", normal.rimSpecularCounter.alpha > normal.rimSpecularQuiet.alpha)
        assertTrue("$emphasis dark=$isDark: bordicino piu' marcato in alto contrasto", hc.rimBaseWidthDp > normal.rimBaseWidthDp)
        assertTrue("$emphasis dark=$isDark: specular piu' marcato in alto contrasto", hc.rimSpecularWidthDp > normal.rimSpecularWidthDp)

        // Ombra appena sussurrata (mai aureola pesante).
        assertTrue("$emphasis dark=$isDark: ombra di contatto delicata", normal.contactShadow.alpha in 0.02f..0.20f)
        assertTrue("$emphasis dark=$isDark: sfocatura ombra contenuta", normal.shadowBlurDp <= 3.0f)

        if (emphasis == FluidAlertAction.Emphasis.Preferred) {
          assertTrue("Preferred ha lieve alone colorato", normal.ambientShadow.alpha in 0.05f..0.20f)
          assertEquals("Preferred disabilitato spegne l'alone", 0f, disabled.ambientShadow.alpha, 1e-4f)
        } else {
          assertEquals(0f, normal.ambientShadow.alpha, 1e-4f)
        }
        // Disabilitato: attenuato direttamente sui colori ma resta visibile (compatibile F8.85).
        assertTrue("label disabilitata resta visibile", disabled.labelColor.alpha >= 0.40f)
        assertTrue("label disabilitata attenuata", disabled.labelColor.alpha < normal.labelColor.alpha)
      }
    }
  }

  @Test
  fun `animazioni allineate alla reference glass-dialog entrata 200 ms ease-out e molla 600 ms, uscita 150 ms separata per scrim`() {
    assertEquals(0.92f, FluidMotion.DialogEnterScale, 1e-4f)
    assertEquals(0.97f, FluidMotion.DialogExitScale, 1e-4f)
    assertEquals(0.625f, FluidMotion.DialogExitProgress, 1e-4f)
    assertEquals(200, FluidMotion.DialogFadeInMillis)
    assertEquals(150, FluidMotion.DialogExitMillis)
    assertTrue("uscita piu' rapida dell'entrata", FluidMotion.DialogExitMillis < FluidMotion.DialogFadeInMillis)
    assertEquals(150, FluidMotion.DialogButtonPressMillis)
    assertEquals(0.97f, FluidMotion.DialogButtonPressedScale, 1e-4f)
    assertEquals(androidx.compose.animation.core.EaseOut, FluidMotion.DialogEaseOut)

    // Continuità scala nello spazio unificato 0,92 -> 1,0: nessun salto se interrotto a metà apertura o al colmo.
    assertEquals(0.92f, fluidAlertEnterScaleAt(0f), 1e-4f)
    assertEquals(0.97f, fluidAlertEnterScaleAt(FluidMotion.DialogExitProgress), 1e-4f)
    assertEquals(1.0f, fluidAlertEnterScaleAt(1f), 1e-4f)

    // Verifica traiettoria della molla d'entrata (omega=16, zeta=0.6) contro i campioni ogni 30 ms di glass-dialog.tsx.
    val enterVec = FluidMotion.dialogEnter().vectorize(Float.VectorConverter)
    val referenceSamples30ms = listOf(
      0f, 0.094f, 0.303f, 0.54f, 0.752f, 0.914f, 1.02f, 1.076f, 1.094f, 1.089f,
      1.07f, 1.048f, 1.027f, 1.011f, 1f, 0.993f, 0.991f, 0.991f, 0.993f, 0.995f,
    )
    referenceSamples30ms.forEachIndexed { idx, expected ->
      val actual = enterVec.getValueFromNanos(
        idx * 30_000_000L,
        AnimationVector1D(0f),
        AnimationVector1D(1f),
        AnimationVector1D(0f),
      ).value
      assertEquals("molla d'entrata a t=${idx * 30} ms", expected, actual, 0.004f)
    }
    val enterScales = (0..100).map { step ->
      val progress = enterVec.getValueFromNanos(
        step * 10_000_000L,
        AnimationVector1D(0f),
        AnimationVector1D(1f),
        AnimationVector1D(0f),
      ).value
      fluidAlertEnterScaleAt(progress)
    }
    assertEquals(0.92f, enterScales.first(), 1e-4f)
    val peak = enterScales.max()
    assertTrue("picco oltrepasso morbido atteso tra 1.004 e 1.015, ottenuto $peak", peak in 1.004f..1.015f)
    assertEquals(1.0f, enterScales.last(), 2e-3f)

    // Entrata opacità pannello e scrim: 200 ms CSS ease-out (0, 0, 0.58, 1) — salita dolce (~0.13 a 16 ms, ~0.25 a 32 ms).
    val fadeInVec = FluidMotion.dialogFadeIn().vectorize(Float.VectorConverter)
    val scrimInVec = FluidMotion.dialogScrimEnter().vectorize(Float.VectorConverter)
    assertEquals(200_000_000L, fadeInVec.getDurationNanos(AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)))
    assertEquals(200_000_000L, scrimInVec.getDurationNanos(AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)))
    val fadeIn16 = fadeInVec.getValueFromNanos(16_000_000L, AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)).value
    val fadeIn32 = fadeInVec.getValueFromNanos(32_000_000L, AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)).value
    assertEquals("entrata 200ms ease-out a 16ms (~0.13, non expo-out 0.43)", 0.130f, fadeIn16, 0.02f)
    assertEquals("entrata 200ms ease-out a 32ms (~0.25, non expo-out 0.69)", 0.251f, fadeIn32, 0.02f)
    assertEquals(fadeIn32, scrimInVec.getValueFromNanos(32_000_000L, AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)).value, 1e-4f)

    // Uscita pannello 1,0 -> 0,97 in 150 ms cubic-bezier(0.23, 1, 0.32, 1).
    val exitVec = FluidMotion.dialogExit().vectorize(Float.VectorConverter)
    assertEquals(150_000_000L, exitVec.getDurationNanos(AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)))
    assertEquals(1.0f, fluidAlertExitScaleAt(1f), 1e-4f)
    assertEquals(0.97f, fluidAlertExitScaleAt(0f), 1e-4f)
    val panelExit32 = exitVec.getValueFromNanos(32_000_000L, AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)).value
    val panelExit64 = exitVec.getValueFromNanos(64_000_000L, AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)).value
    assertEquals("uscita pannello a 32ms (~0.29)", 0.290f, panelExit32, 0.02f)

    // Uscita scrim separata: 150 ms CSS ease-out (0, 0, 0.58, 1) — resta al ~67% a 32ms e ~40% a 64ms (zero scatto!).
    val scrimOutVec = FluidMotion.dialogScrimExit().vectorize(Float.VectorConverter)
    assertEquals(150_000_000L, scrimOutVec.getDurationNanos(AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)))
    val scrimExit32 = scrimOutVec.getValueFromNanos(32_000_000L, AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)).value
    val scrimExit64 = scrimOutVec.getValueFromNanos(64_000_000L, AnimationVector1D(1f), AnimationVector1D(0f), AnimationVector1D(0f)).value
    assertEquals("uscita scrim ease-out a 32ms (~0.67)", 0.673f, scrimExit32, 0.02f)
    assertEquals("uscita scrim ease-out a 64ms (~0.40)", 0.398f, scrimExit64, 0.02f)
    assertTrue("lo scrim sfuma piu' gradualmente del pannello a 32ms", scrimExit32 > panelExit32 + 0.30f)
    assertTrue("lo scrim sfuma piu' gradualmente del pannello a 64ms", scrimExit64 > panelExit64 + 0.25f)

    // Pressione tasto: 150 ms CSS ease-out.
    val pressVec = FluidMotion.dialogButtonPress().vectorize(Float.VectorConverter)
    assertEquals(150_000_000L, pressVec.getDurationNanos(AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)))
    val press32 = pressVec.getValueFromNanos(32_000_000L, AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)).value
    assertEquals("pressione tasto 150ms ease-out a 32ms (~0.33)", 0.327f, press32, 0.02f)
  }

  @Test
  fun `f8p136c il vetro dell avviso resta a intensita piena e sfuma in alpha con cancello di confine`() {
    assertEquals(1f, FluidAlertFullIntensity(), 1e-6f)
    assertEquals(0f, fluidAlertSurfaceAlpha(-0.2f), 1e-6f)
    assertEquals(0f, fluidAlertSurfaceAlpha(Float.NaN), 1e-6f)
    assertEquals(0.35f, fluidAlertSurfaceAlpha(0.35f), 1e-6f)
    assertEquals(1f, fluidAlertSurfaceAlpha(1.2f), 1e-6f)

    assertFalse("sotto soglia il nodo non disegna (evita lampi)", fluidAlertSurfaceVisible(0f))
    assertFalse("alla soglia esatta il nodo resta spento", fluidAlertSurfaceVisible(0.004f))
    assertFalse("NaN non disegna", fluidAlertSurfaceVisible(Float.NaN))
    assertTrue("sopra soglia il pannello finito disegna e sfuma in alpha", fluidAlertSurfaceVisible(0.005f))
    assertTrue("da aperto il pannello e' pienamente visibile", fluidAlertSurfaceVisible(1f))
  }

  @Test
  fun `compatibilita sorgente di tutte le firme pubbliche di FluidAlert e FluidConfirmationDialog`() {
    // Controllo di compilazione sulle 3 firme preesistenti + nuova firma con icona + FluidConfirmationDialog + FluidAlertAction.
    val action = FluidAlertAction(
      label = "Ok",
      onClick = {},
      emphasis = FluidAlertAction.Emphasis.Preferred,
      enabled = true,
    )
    assertEquals(
      listOf(FluidAlertAction.Emphasis.Normal, FluidAlertAction.Emphasis.Preferred, FluidAlertAction.Emphasis.Destructive),
      FluidAlertAction.Emphasis.entries,
    )
    assertEquals("Ok", action.copy(enabled = false).label)

    @Suppress("UNUSED_VARIABLE")
    val checkSignatures: @Composable (ImageVector?, FluidTransitionSource?) -> Unit = { icon, source ->
      FluidAlert(
        onDismissRequest = {},
        title = "Titolo",
        message = "Messaggio",
        actions = listOf(action),
      )
      FluidAlert(
        onDismissRequest = {},
        title = "Titolo",
        message = "Messaggio",
        actions = listOf(action),
        inHost = false,
        source = source,
      ) {}
      FluidAlert(
        onDismissRequest = {},
        title = "Titolo",
        icon = icon,
        message = "Messaggio",
        actions = listOf(action),
      )
      FluidAlert(
        item = "voce",
        onDismissRequest = {},
        title = { it },
        message = { it },
        actions = { listOf(action) },
      )
      FluidConfirmationDialog(
        visible = false,
        onDismissRequest = {},
        source = source,
        title = "Conferma",
        actions = listOf(action),
      )
      FluidConfirmationDialog(
        item = "voce",
        onDismissRequest = {},
        source = source,
        title = { it },
        actions = { listOf(action) },
      )
    }
    assertTrue(true)
  }

  private data class ColorCase(val label: String, val scheme: ColorScheme, val darkSide: Boolean)

  private fun buildColorCases(): List<ColorCase> {
    val settings = listOf(
      "brand" to EngineSettings(accentMode = AccentMode.BRAND),
      "fluid" to EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "fluid"),
      "ember" to EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ember"),
      "ocean" to EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "ocean"),
      "jade" to EngineSettings(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "jade"),
      "amoled" to EngineSettings(themeMode = ThemeMode.AMOLED, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = "fluid"),
    )
    val baseCases = settings.flatMap { (name, s) ->
      if (s.themeMode == ThemeMode.AMOLED) {
        listOf(ColorCase("$name/dark", resolveFluidColorScheme(settings = s, isDark = true), true))
      } else {
        listOf(
          ColorCase("$name/light", resolveFluidColorScheme(settings = s, isDark = false), false),
          ColorCase("$name/dark", resolveFluidColorScheme(settings = s, isDark = true), true),
        )
      }
    }

    // Accenti estremi di stress: blu iOS #007AFF, grigio medio #777777, giallo brillante #FFE000, verde iOS, viola.
    val lightBase = resolveFluidColorScheme(settings = EngineSettings(accentMode = AccentMode.BRAND), isDark = false)
    val darkBase = resolveFluidColorScheme(settings = EngineSettings(accentMode = AccentMode.BRAND), isDark = true)
    val stressAccents = listOf(
      "iosBlue" to Color(0xFF007AFF),
      "midGrey" to Color(0xFF777777),
      "brightYellow" to Color(0xFFFFE000),
      "iosGreen" to Color(0xFF34C759),
      "iosPurple" to Color(0xFFAF52DE),
    )
    val stressCases = stressAccents.flatMap { (name, accent) ->
      listOf(
        ColorCase("stress-$name/light-whiteOnPrimary", lightBase.copy(primary = accent, onPrimary = Color.White), false),
        ColorCase("stress-$name/light-blackOnPrimary", lightBase.copy(primary = accent, onPrimary = Color.Black), false),
        ColorCase("stress-$name/dark-whiteOnPrimary", darkBase.copy(primary = accent, onPrimary = Color.White), true),
        ColorCase("stress-$name/dark-blackOnPrimary", darkBase.copy(primary = accent, onPrimary = Color.Black), true),
      )
    }
    return baseCases + stressCases
  }
}
