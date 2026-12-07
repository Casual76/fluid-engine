/*
 * FluidSweepShader — Shader AGSL nativo per l'onda rifrattiva e atmosferica di FluidSweep (F8.146b · Ondata C · P9).
 *
 * Implementazione originale nativa in AGSL (Android 13+, API 33+), registrata in `GlassShaderSources` e scaldata in
 * `GlassWarmUp` così da rispettare tutte le verifiche dell'engine (`ShaderSourceLintTest`, `GlassShaderFallbackTest`,
 * `glassbench.py check`). Ispirazione concettuale: onde di distorsione e luce diffusa su vetro liquido (vedi
 * `LICENSES/LiquidGlassWeb-F8146.md`); nessun codice web copiato.
 *
 * Progetto ottico (F8.146b — zero linee rigide, partenza fisica dal tasto premuto):
 *  - Per `originKind == 5` (`FromButton`), il fronte nasce esattamente dalla sagoma a capsula arrotondata (SDF)
 *    del tasto appena premuto (`originRect`, `originRadius`), emettendo un impulso luminoso soffice e un alone
 *    volumetrico attorno al tasto mentre la lente ottica cresce dolcemente verso l'esterno (zero singolarità o
 *    pieghe dentro il testo del tasto!);
 *  - Profilo gaussiano asimmetrico AMPISSIMO e vellutato (~32–40% della diagonale: fronte soffice `sigma = 0.14`,
 *    scia ariosa `sigma = 0.25` + lavaggio atmosferico `sigma = 0.34`), ZERO linee sottili e ZERO creste a lama;
 *  - Rifrazione ottica liquida reale + dispersione prismatica calibrata a 5 campioni incondizionati (`content.eval`),
 *    con frangia cromatica cristallina (mai testo sdoppiato!) e nitidezza integrale fuori dall'onda;
 *  - Caustiche leggere agganciate ai contrasti della UI sottostante e bagliore perimetrale diffuso stile vetro.
 *
 * Tutte le letture di `content.eval` avvengono in flusso incondizionato (regola A6/F4A contro divergenza dei quad 2×2).
 */
package dev.antigravity.fluidengine.ui.glass.field

import android.os.Build
import android.view.View
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader
import org.intellij.lang.annotations.Language

/**
 * Sorgente AGSL completa dell'onda rifrattiva e atmosferica di [dev.antigravity.fluidengine.ui.fluid.FluidSweepHost].
 *
 * Uniform:
 *  - `content`: il contenuto reale della pagina sotto l'onda;
 *  - `resolution`: taglia del layer in pixel (`width, height`);
 *  - `progress`: avanzamento dell'onda `0..1`;
 *  - `intensity`: inviluppo master `0..1` (rampa morbida in ingresso/uscita);
 *  - `originKind`: `0` Top, `1` Bottom, `2` Left (Start LTR / End RTL), `3` Right (End LTR / Start RTL),
 *    `4` Center (radiale da punto), `5` FromButton (nata dalla sagoma capsula del tasto premuto);
 *  - `originCenter`: centro normalizzato `0..1` per le origini radiali;
 *  - `originRect`: rettangolo normalizzato `(left, top, right, bottom)` del tasto premuto per `originKind == 5`;
 *  - `originRadius`: raggio normalizzato (`0..0.5` del lato corto) della capsula del tasto premuto;
 *  - `buttonPulse`: intensità `0..1` dell'impulso luminoso iniziale sul tasto premuto;
 *  - `refractionPx`: spostamento ottico di picco della lente liquida (px);
 *  - `dispersionPx`: ampiezza della dispersione cromatica prismatica calibrata (px);
 *  - `isDark`: `0.0` tema chiaro, `1.0` tema scuro;
 *  - `colorCore`, `colorMid`, `colorAhead`, `colorBehind`, `colorEdge`: colori RGB `0..1` della palette risolta.
 */
@Language("AGSL")
internal const val FluidSweepWaveShaderString = """
uniform shader content;
uniform float2 resolution;
uniform float progress;
uniform float intensity;
uniform float originKind;
uniform float2 originCenter;
uniform float4 originRect;
uniform float originRadius;
uniform float buttonPulse;
uniform float refractionPx;
uniform float dispersionPx;
uniform float isDark;
uniform float3 colorCore;
uniform float3 colorMid;
uniform float3 colorAhead;
uniform float3 colorBehind;
uniform float3 colorEdge;

float sweepRoundedBoxSd(float2 p, float2 halfExtent, float cornerRadius) {
    float2 q = abs(p) - max(halfExtent - float2(cornerRadius), float2(0.0));
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - cornerRadius;
}

half4 main(float2 coord) {
    float2 safeRes = max(resolution, float2(1.0));
    float2 uv = coord / safeRes;
    float minSide = max(min(safeRes.x, safeRes.y), 1.0);
    float aspectX = safeRes.x / safeRes.y;
    float aspectY = safeRes.y / safeRes.x;

    float signedDist = 0.0;
    float2 waveDir = float2(0.0, -1.0);
    float edgeMask = 0.0;
    float btnSdPx = 10000.0;
    float isRadialOrigin = 0.0;
    float warpSafety = 1.0;

    if (originKind < 0.5) {
        // Onda ampia e organica dall'alto verso il basso (zero righe rigide).
        float perp = uv.x * 2.0 - 1.0;
        float arch = 0.135 * (1.0 - perp * perp);
        float organic = 0.022 * sin(perp * 3.3 + progress * 4.2)
            + 0.012 * cos(perp * 5.4 - progress * 2.6);
        float frontPos = mix(-0.22, 1.32, progress);
        signedDist = (uv.y - arch + organic) - frontPos;
        float slopeX = 0.27 * perp * aspectY + 0.055 * cos(perp * 3.3 + progress * 4.2);
        waveDir = normalize(float2(slopeX, 1.0));
        edgeMask = pow(abs(perp), 2.2);
    } else if (originKind < 1.5) {
        // Onda ampia e organica dal basso verso l'alto.
        float perp = uv.x * 2.0 - 1.0;
        float arch = 0.135 * (1.0 - perp * perp);
        float organic = 0.022 * sin(perp * 3.3 + progress * 4.2)
            + 0.012 * cos(perp * 5.4 - progress * 2.6);
        float frontPos = mix(-0.22, 1.32, progress);
        signedDist = ((1.0 - uv.y) - arch + organic) - frontPos;
        float slopeX = 0.27 * perp * aspectY + 0.055 * cos(perp * 3.3 + progress * 4.2);
        waveDir = normalize(float2(slopeX, -1.0));
        edgeMask = pow(abs(perp), 2.2);
    } else if (originKind < 2.5) {
        // Onda ampia e organica da sinistra verso destra.
        float perp = uv.y * 2.0 - 1.0;
        float arch = 0.135 * (1.0 - perp * perp);
        float organic = 0.022 * sin(perp * 3.3 + progress * 4.2)
            + 0.012 * cos(perp * 5.4 - progress * 2.6);
        float frontPos = mix(-0.22, 1.32, progress);
        signedDist = (uv.x - arch + organic) - frontPos;
        float slopeY = 0.27 * perp * aspectX + 0.055 * cos(perp * 3.3 + progress * 4.2);
        waveDir = normalize(float2(1.0, slopeY));
        edgeMask = pow(abs(perp), 2.2);
    } else if (originKind < 3.5) {
        // Onda ampia e organica da destra verso sinistra.
        float perp = uv.y * 2.0 - 1.0;
        float arch = 0.135 * (1.0 - perp * perp);
        float organic = 0.022 * sin(perp * 3.3 + progress * 4.2)
            + 0.012 * cos(perp * 5.4 - progress * 2.6);
        float frontPos = mix(-0.22, 1.32, progress);
        signedDist = ((1.0 - uv.x) - arch + organic) - frontPos;
        float slopeY = 0.27 * perp * aspectX + 0.055 * cos(perp * 3.3 + progress * 4.2);
        waveDir = normalize(float2(-1.0, slopeY));
        edgeMask = pow(abs(perp), 2.2);
    } else if (originKind < 4.5) {
        // Onda radiale organica da punto normalizzato (`Center`).
        isRadialOrigin = 1.0;
        float2 originPx = originCenter * safeRes;
        float2 deltaPx = coord - originPx;
        float distPx = length(deltaPx);
        float2 farCorner = max(originPx, safeRes - originPx);
        float maxDistPx = max(length(farCorner), 1.0);
        float ang = atan(deltaPx.y, deltaPx.x);
        float organic = (0.017 * sin(ang * 3.0 + progress * 4.0)
            + 0.009 * cos(ang * 5.0 - progress * 2.6)) * smoothstep(0.02, 0.26, progress);
        float radial = distPx / maxDistPx;
        float frontPos = mix(-0.08, 1.28, progress);
        signedDist = (radial + organic) - frontPos;
        waveDir = distPx > 0.5 ? (deltaPx / distPx) : float2(0.0, -1.0);
        btnSdPx = distPx - minSide * 0.055;
        warpSafety = smoothstep(0.0, minSide * 0.08, distPx);
        float borderX = min(uv.x, 1.0 - uv.x);
        float borderY = min(uv.y, 1.0 - uv.y);
        edgeMask = 1.0 - smoothstep(0.0, 0.17, min(borderX, borderY));
    } else {
        // Onda fisica nata dalla sagoma a capsula del tasto premuto (`FromButton`).
        isRadialOrigin = 1.0;
        float2 rectMin = originRect.xy * safeRes;
        float2 rectMax = originRect.zw * safeRes;
        float2 btnCenter = 0.5 * (rectMin + rectMax);
        float2 rawHalf = 0.5 * (rectMax - rectMin);
        float validRect = step(2.0, rawHalf.x) * step(2.0, rawHalf.y);
        btnCenter = mix(originCenter * safeRes, btnCenter, validRect);
        float2 btnHalf = mix(float2(minSide * 0.18, minSide * 0.06), max(rawHalf, float2(2.0)), validRect);
        float btnShort = min(btnHalf.x, btnHalf.y);
        float btnCorner = clamp(originRadius, 0.0, 0.5) * 2.0 * btnShort;

        float2 dq = coord - btnCenter;
        btnSdPx = sweepRoundedBoxSd(dq, btnHalf, btnCorner);

        // La sagoma dell'onda nasce dalla capsula del tasto e si rilassa in un'onda radiale organica.
        float relax = smoothstep(0.04, 0.50, progress);
        float2 waveHalf = mix(btnHalf, float2(btnShort * 1.12), relax * 0.78);
        float waveCorner = min(btnCorner, min(waveHalf.x, waveHalf.y));
        float2 wq = abs(dq) - max(waveHalf - float2(waveCorner), float2(0.0));
        float waveSdPx = length(max(wq, float2(0.0))) + min(max(wq.x, wq.y), 0.0) - waveCorner;

        float2 farCorner = max(btnCenter, safeRes - btnCenter);
        float maxDistPx = max(length(farCorner) - btnShort, 1.0);
        float ang = atan(dq.y, dq.x);
        float organic = (0.017 * sin(ang * 3.0 + progress * 4.2)
            + 0.009 * cos(ang * 5.0 - progress * 2.8)) * smoothstep(0.03, 0.28, progress);
        float radial = max(waveSdPx, 0.0) / maxDistPx;
        float frontPos = mix(-0.06, 1.28, progress);
        signedDist = (radial + organic) - frontPos;

        // Normale analitica C1 fuori dalla capsula; sfumatura morbida dentro il tasto per zero pieghe sul testo.
        float2 gradVec = float2(dq.x >= 0.0 ? 1.0 : -1.0, dq.y >= 0.0 ? 1.0 : -1.0) * max(wq, float2(0.0));
        float gradLen = length(gradVec);
        float dqLen = length(dq);
        float2 fallbackDir = dqLen > 0.5 ? (dq / dqLen) : float2(0.0, -1.0);
        waveDir = gradLen > 0.5 ? (gradVec / gradLen) : fallbackDir;
        warpSafety = smoothstep(-btnShort * 0.10, btnShort * 0.85, btnSdPx);

        float borderX = min(uv.x, 1.0 - uv.x);
        float borderY = min(uv.y, 1.0 - uv.y);
        edgeMask = 1.0 - smoothstep(0.0, 0.17, min(borderX, borderY));
    }

    float env = clamp(intensity, 0.0, 1.0);
    float darkFactor = clamp(isDark, 0.0, 1.0);
    float tailFade = 1.0 - smoothstep(0.72, 1.0, progress);
    float pulse = clamp(buttonPulse, 0.0, 1.0) * isRadialOrigin;

    // Banda gaussiana asimmetrica AMPISSIMA e vellutata (~32–40% della diagonale, ZERO creste a lama).
    float sigma = mix(0.245, 0.138, smoothstep(-0.10, 0.10, signedDist));
    float u = signedDist / sigma;
    float broadBell = exp(-0.5 * u * u);

    // Lavaggio atmosferico ancora piu' largo che colora e illumina organicamente la scia.
    float atmoU = (signedDist + 0.10) / 0.33;
    float atmoWash = exp(-0.5 * atmoU * atmoU) * tailFade;

    // Frange prismatiche larghissime e soffuse (mai righe affiancate!).
    float aheadU = (signedDist - 0.085) / 0.155;
    float aheadAura = exp(-0.5 * aheadU * aheadU) * smoothstep(-0.14, 0.09, signedDist);

    float behindU = (signedDist + 0.115) / 0.225;
    float behindAura = exp(-0.5 * behindU * behindU) * smoothstep(0.11, -0.10, signedDist) * tailFade;

    // Impulso luminoso morbido che nasce direttamente dalla capsula del tasto premuto.
    float btnOutsideNorm = max(btnSdPx, 0.0) / (minSide * 0.28);
    float btnAura = exp(-1.55 * btnOutsideNorm * btnOutsideNorm) * pulse;
    float btnFaceMask = (1.0 - smoothstep(-2.0, 8.0, btnSdPx)) * pulse;
    float btnRimHalo = exp(-((btnSdPx / (minSide * 0.055)) * (btnSdPx / (minSide * 0.055)))) * pulse;

    // Rifrazione ottica liquida ampia: piega dolcemente card, testi e pulsanti senza pieghe al centro del tasto.
    float lensSlope = -u * broadBell * 1.44;
    float lensSwell = broadBell * 0.40;
    float2 perpDir = float2(-waveDir.y, waveDir.x);
    float ripplePhase = dot(uv, perpDir) * 6.5 + progress * 4.8;
    float2 organicShear = perpDir * (sin(ripplePhase) * broadBell * refractionPx * 0.11 * env * warpSafety);

    float mainDisp = (lensSlope + lensSwell) * refractionPx * env * warpSafety;
    float2 baseCoord = coord + waveDir * mainDisp + organicShear;

    // Dispersione cromatica prismatica calibrata a 5 tap incondizionati (regola A6/F4A): frangia setosa, zero testo doppio.
    float dispWave = pow(broadBell, 1.15) * env * warpSafety;
    float spread = dispWave * dispersionPx;

    float2 minCoord = float2(0.5);
    float2 maxCoord = max(safeRes - float2(0.5), minCoord);

    half4 tapR1 = content.eval(clamp(baseCoord + waveDir * spread, minCoord, maxCoord));
    half4 tapR2 = content.eval(clamp(baseCoord + waveDir * (spread * 0.42), minCoord, maxCoord));
    half4 tapG  = content.eval(clamp(baseCoord, minCoord, maxCoord));
    half4 tapB1 = content.eval(clamp(baseCoord - waveDir * (spread * 0.42), minCoord, maxCoord));
    half4 tapB2 = content.eval(clamp(baseCoord - waveDir * spread, minCoord, maxCoord));

    float3 refractedRgb = float3(
        float(tapR1.r) * 0.44 + float(tapR2.r) * 0.36 + float(tapG.r) * 0.20,
        float(tapR2.g) * 0.20 + float(tapG.g) * 0.60 + float(tapB1.g) * 0.20,
        float(tapG.b)  * 0.20 + float(tapB1.b) * 0.36 + float(tapB2.b) * 0.44
    );
    float baseAlpha = float(tapG.a);

    // Leggero arricchimento cromatico del contenuto attraversato dalla lente d'acqua/vetro.
    float luma = dot(refractedRgb, float3(0.2126, 0.7152, 0.0722));
    float satBoost = 1.0 + (0.22 * broadBell * env + 0.12 * btnAura);
    float3 enrichedRgb = clamp(mix(float3(luma), refractedRgb, satBoost), float3(0.0), float3(1.0));

    // Caustica sottile agganciata ai contrasti reali della UI attraversata dall'onda (mai una linea geometrica).
    float edgeContrast = length(float3(tapR1.rgb) - float3(tapB2.rgb));
    float caustic = clamp(edgeContrast * 0.90, 0.0, 1.0) * broadBell * env;

    // Alone perimetrale morbido stile Apple Intelligence / Siri quando l'onda sfiora i lati dello schermo.
    float edgeBell = exp(-0.5 * (signedDist / 0.23) * (signedDist / 0.23));
    float edgeGlow = edgeMask * edgeBell * tailFade;

    // Tema scuro: luce gioiello profonda, vellutata e satura (mai bianco slavato che brucia le card!).
    float softCore = broadBell * broadBell;
    float3 darkField = colorAhead * (aheadAura * 0.22)
        + colorMid * (broadBell * 0.24)
        + colorBehind * (behindAura * 0.24)
        + mix(colorMid, colorBehind, 0.55) * (atmoWash * 0.14)
        + mix(colorCore, colorAhead, 0.45) * (softCore * 0.10)
        + colorEdge * (edgeGlow * 0.22);
    float3 darkBtnField = mix(colorAhead, colorMid, 0.40) * (btnAura * 0.38)
        + mix(colorCore, colorAhead, 0.45) * (btnRimHalo * 0.26)
        + colorCore * (btnFaceMask * 0.14);
    float3 darkGlow = clamp(darkField * env + darkBtnField, float3(0.0), float3(0.48));
    float3 darkResult = float3(1.0) - (float3(1.0) - enrichedRgb) * (float3(1.0) - darkGlow);
    darkResult += mix(colorCore, colorAhead, 0.40) * (caustic * 0.22);

    // Tema chiaro: lavaggio cromatico luminoso e traslucido (acquerello di vetro) + caustiche leggere, testo leggibilissimo.
    float washWeightSum = aheadAura * 1.05 + broadBell * 0.95 + behindAura * 1.10
        + atmoWash * 0.70 + edgeGlow * 0.85 + btnAura * 1.15;
    float3 washColor = (colorAhead * (aheadAura * 1.05)
        + colorMid * (broadBell * 0.95)
        + colorBehind * (behindAura * 1.10)
        + mix(colorMid, colorBehind, 0.5) * (atmoWash * 0.70)
        + colorEdge * (edgeGlow * 0.85)
        + mix(colorCore, colorMid, 0.48) * (btnAura * 1.15))
        / max(washWeightSum, 0.001);

    float washAlpha = clamp(
        (aheadAura * 0.15 + broadBell * 0.19 + behindAura * 0.17 + atmoWash * 0.12 + edgeGlow * 0.18) * env
            + btnAura * 0.22,
        0.0,
        0.38
    );
    float3 lightWashed = mix(enrichedRgb, washColor, washAlpha);
    float sunlitLift = clamp((softCore * 0.10 + caustic * 0.18) * env + btnFaceMask * 0.16 + btnRimHalo * 0.14, 0.0, 0.28);
    float3 lightResult = mix(lightWashed, mix(colorCore, float3(1.0), 0.50), sunlitLift);

    float3 finalRgb = clamp(mix(lightResult, darkResult, darkFactor), float3(0.0), float3(1.0));
    return half4(half3(finalRgb), half(baseAlpha));
}
"""

/**
 * Sorgente registrata per la sonda [GlassFieldHealth] e il riscaldamento [GlassWarmUp].
 */
internal val FluidSweepWaveSource: GlassShaderSource =
  GlassShaderSource("FluidSweepWaveShaderString", FluidSweepWaveShaderString)

/**
 * Porta interna allo shader AGSL dell'onda di [dev.antigravity.fluidengine.ui.fluid.FluidSweepHost].
 * Passa sempre dal verdetto [GlassFieldHealth.usable] e da `obtainEngineShader`, così un dispositivo
 * sotto Android 13 o un driver che rifiuta lo shader ripiega senza eccezioni sul percorso Canvas.
 */
internal object FluidSweepShaderBridge {
  private val cache = RuntimeShaderCacheImpl()

  @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
  fun isUsable(): Boolean = GlassFieldHealth.usable(GlassShaderSources.SweepWave)

  fun obtain(): RuntimeShader? =
    cache.obtainEngineShader("FluidSweepWave", GlassShaderSources.SweepWave)

  fun requestWarmUp(view: View?) {
    GlassWarmUp.request(GlassWarmFamily.Sweep, view)
  }

  /** Scrive tutti gli uniform dello shader d'onda prima di fotografare il `RenderEffect`. */
  fun applyUniforms(
    shader: RuntimeShader,
    widthPx: Float,
    heightPx: Float,
    progress: Float,
    intensity: Float,
    originKind: Int,
    originCenterX: Float,
    originCenterY: Float,
    originRectLeft: Float = 0.2f,
    originRectTop: Float = 0.84f,
    originRectRight: Float = 0.8f,
    originRectBottom: Float = 0.92f,
    originRadius: Float = 0.5f,
    buttonPulse: Float = 0f,
    refractionPx: Float,
    dispersionPx: Float,
    isDark: Boolean,
    colorCore: Color,
    colorMid: Color,
    colorAhead: Color,
    colorBehind: Color,
    colorEdge: Color,
  ) {
    shader.setFloatUniform("resolution", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
    shader.setFloatUniform("progress", progress.coerceIn(0f, 1f))
    shader.setFloatUniform("intensity", intensity.coerceIn(0f, 1f))
    shader.setFloatUniform("originKind", originKind.toFloat())
    shader.setFloatUniform("originCenter", originCenterX.coerceIn(0f, 1f), originCenterY.coerceIn(0f, 1f))
    shader.setFloatUniform(
      "originRect",
      originRectLeft.coerceIn(0f, 1f),
      originRectTop.coerceIn(0f, 1f),
      originRectRight.coerceIn(0f, 1f),
      originRectBottom.coerceIn(0f, 1f),
    )
    shader.setFloatUniform("originRadius", originRadius.coerceIn(0f, 0.5f))
    shader.setFloatUniform("buttonPulse", buttonPulse.coerceIn(0f, 1f))
    shader.setFloatUniform("refractionPx", refractionPx.coerceAtLeast(0f))
    shader.setFloatUniform("dispersionPx", dispersionPx.coerceAtLeast(0f))
    shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
    shader.setFloatUniform("colorCore", colorCore.red, colorCore.green, colorCore.blue)
    shader.setFloatUniform("colorMid", colorMid.red, colorMid.green, colorMid.blue)
    shader.setFloatUniform("colorAhead", colorAhead.red, colorAhead.green, colorAhead.blue)
    shader.setFloatUniform("colorBehind", colorBehind.red, colorBehind.green, colorBehind.blue)
    shader.setFloatUniform("colorEdge", colorEdge.red, colorEdge.green, colorEdge.blue)
  }
}
