/*
 * LA GOCCIA A PEZZI (F9.15, registrata in F9.15b): i due programmi con cui si disegna un segno fatto di gocce di vetro
 * che si fondono e si staccano. Oggi li usa la Perla, il logo di Aria (`engine-ai-ui`, `FluidAriaMark`), attraverso la
 * porta pubblica `FluidGlassPearl`.
 *
 * Perché stanno qui, in `engine-ui`, e non accanto al componente. Fino a F9.15 stavano in `engine-ai-ui`, e la review
 * dedicata (Sol 6) ha trovato che così sfuggivano a tutto: il lint delle sorgenti e il banco leggono questa cartella, la
 * sonda prova le sorgenti di `GlassShaderSources`, il riscaldamento scalda le famiglie di `GlassWarmFamily`. Una
 * sorgente fuori da qui è una sorgente che nessun controllo vede, ed è così che la `flat` della 3.x è rimasta rifiutata
 * su ogni dispositivo per una settimana. La regola è «ogni sorgente AGSL dell'engine si registra, passa dal lint e, se è
 * nuova, si scalda»: qui la Perla la rispetta. In `engine-ai-ui` restano le pose, gli stati, i colori e il componente:
 * l'identità di Aria. Qui c'è solo la materia.
 *
 * Perché la goccia ha programmi suoi e non è una lastra di `glassSurface`. Non è una lastra: è un segno fatto di gocce
 * che si fondono, con un colore suo che scorre dentro, pezzi che girano, un foro e un bordo che ondeggia. La fusione è
 * quella dei menu liquidi (`SlabGroupRefractionShaderString` di Fluid-physics: lo stesso smooth minimum, il gradiente
 * accumulato nello stesso giro della distanza, niente differenze finite). È una deroga dichiarata a «nessuno shader di
 * vetro nuovo», come la famiglia di Fluid-physics: non tocca il materiale delle lastre.
 *
 * Perché due passate e non una. La goccia è «lo sfondo piegato, più la sua tinta, più le sue luci». La lente che piega
 * lo sfondo ha bisogno della cattura del vetro (`drawPlainBackdrop`), che può mancare: al primo fotogramma, quando il
 * tetto della memoria del vetro la nega, sotto Android 12. Se la goccia intera stesse in quella passata, senza cattura
 * non si vedrebbe niente. Così la lente ([GlassPearlLensShaderString]) disegna **solo** lo sfondo piegato dentro la
 * sagoma, e tutto il resto ([GlassPearlBodyShaderString]: tinta, luci, filo, ombra, alone) è un disegno diretto sopra,
 * che non legge niente: se la lente manca, la goccia è la stessa, tinta e senza rifrazione.
 *
 * Due sorgenti scritte perché restino quelle: la cache dei programmi è per processo e ha come chiave il testo, quindi
 * tutto ciò che cambia a ogni fotogramma passa dagli uniform. I nomi delle variabili sono scelti lontano dalle parole
 * riservate di SkSL (`flat`, `sample`, `half`, `input`…); `ShaderSourceLintTest` lo controlla, il banco le compila sul
 * PC (`glassbench.py check`) e il test strumentato sul dispositivo.
 */
package dev.antigravity.fluidengine.ui.glass.field

import org.intellij.lang.annotations.Language

/** Quanti pezzi fondono i due programmi della goccia: la misura dei loro array di uniform. */
internal const val GlassPearlPieces: Int = 8

/**
 * Il campo della goccia: distanza dal bordo (`d`), direzione (`g`), spessore (`th`), centro del pezzo più vicino
 * (`ctr`) e luce dei pezzi accesi (`lit` dentro, `litOut` fuori), in un giro solo sugli otto pezzi. Si aspetta `p`, il
 * punto in unità, e scrive quelle variabili.
 *
 * Un pezzo più piccolo di 0,004 unità si salta (`continue`): è così che una goccia con due pezzi costa due giri.
 */
private const val GlassPearlFieldBlock = """
    float d = 1.0e5;
    float2 g = float2(0.0);
    float th = 1.0;
    float2 ctr = float2(0.0);
    float lit = 0.0;
    float litOut = 0.0;
    for (int i = 0; i < $GlassPearlPieces; ++i) {
        float4 pc = uPc[i];
        float4 pr = uPr[i];
        float2 hs = pc.zw;
        float mh = min(hs.x, hs.y);
        if (mh < 0.004) continue;
        float r = min(pr.x, mh);
        float2 q = p - pc.xy;
        float2 cs = uRot[i];
        float2 l = float2(cs.x * q.x + cs.y * q.y, -cs.y * q.x + cs.x * q.y);
        float2 a = abs(l) - (hs - float2(r));
        float sd = length(max(a, 0.0)) + min(max(a.x, a.y), 0.0) - r;
        float2 lg;
        if (a.x > 0.0 || a.y > 0.0) {
            float2 m = max(a, 0.0);
            lg = sign(l) * m / max(length(m), 1.0e-5);
        } else {
            lg = sign(l) * (a.x > a.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
        }
        float thi = mh;
        if (i == 0) {
            // Il bordo del primo pezzo ondeggia: tre armoniche dell'angolo, ognuna con la sua ampiezza e la sua fase.
            float2 u1 = l / max(length(l), 1.0e-4);
            float2 e2 = float2(u1.x * u1.x - u1.y * u1.y, 2.0 * u1.x * u1.y);
            float2 e3 = float2(e2.x * u1.x - e2.y * u1.y, e2.y * u1.x + e2.x * u1.y);
            float2 e4 = float2(e2.x * e2.x - e2.y * e2.y, 2.0 * e2.x * e2.y);
            sd += dot(e2, uW2) + dot(e3, uW3) + dot(e4, uW4);
        }
        float ho = pr.z;
        if (ho > -mh) {
            // Il foro: la goccia diventa un anello.
            float inner = -(sd + mh - ho);
            float hh = clamp(0.5 + 0.5 * (inner - sd) / 0.05, 0.0, 1.0);
            sd = mix(sd, inner, hh) + 0.05 * hh * (1.0 - hh);
            lg = mix(lg, -lg, hh);
            thi = 0.5 * (mh - ho);
        }
        float2 wg = float2(cs.x * lg.x - cs.y * lg.y, cs.y * lg.x + cs.x * lg.y);
        lit += pr.w * (1.0 - smoothstep(-0.10, 0.03, sd));
        litOut += pr.w * exp(-max(sd, 0.0) / 0.11);
        // Lo stesso smooth minimum dei menu liquidi, col raggio di fusione del pezzo.
        float k = max(pr.y, 1.0e-4);
        float hb = clamp(0.5 + 0.5 * (sd - d) / k, 0.0, 1.0);
        d = mix(sd, d, hb) - k * hb * (1.0 - hb);
        g = mix(wg, g, hb);
        th = mix(thi, th, hb);
        ctr = mix(pc.xy, ctr, hb);
    }"""

private const val GlassPearlFieldUniforms = """
uniform float2 uCenter;
uniform float uUnit;
uniform float4 uPc[$GlassPearlPieces];
uniform float4 uPr[$GlassPearlPieces];
uniform float2 uRot[$GlassPearlPieces];
uniform float2 uW2;
uniform float2 uW3;
uniform float2 uW4;"""

/**
 * La goccia: tinta, luci, filo sul bordo, ombra e alone. Un disegno diretto (un pennello a shader su un rettangolo),
 * che non legge lo sfondo: esce **premoltiplicato**, da comporre sopra quello che c'è (la pagina, o lo sfondo piegato
 * dalla lente).
 *
 * - `uPc` centro e mezzo lato di ogni pezzo, `uPr` raggio, fusione, foro e luce, `uRot` coseno e seno: in unità (mezzo
 *   lato del segno), col centro in `uCenter` e `uUnit` pixel per unità;
 * - `uCA`, `uCB`, `uCC` i tre toni che scorrono dentro (`uFlow` la fase);
 * - `uLum` quanto è chiaro quello che c'è dietro, da 0 a 1: sul chiaro la tinta si fa più fonda e più coprente, sul
 *   buio la goccia è luminosa. È un numero solo per tutta la goccia (il lato del vetro o del tema attorno), non una
 *   lettura per pixel: la goccia non cambia tinta passando sopra una riga di testo. Chi disegna lo fa sfumare quando
 *   il lato gira (F9.15b);
 * - `uTint` quanto copre al centro; `uBevel`, `uDome` la fascia del bordo e la sua curva; `uDetail` quanto sono
 *   ricche le luci (da piccola poche); `uFiloW`, `uFilo` il filo di luce, in pixel e in forza; `uAlone` l'alone
 *   dietro il filo; `uEmis` la luce propria sul buio;
 * - `uSolid` quanto sono **bianchi e pieni** i pezzi accesi, da 0 a 1 (F9.15c). A zero un pezzo acceso è un chiarore
 *   del colore della goccia (sul chiaro lilla pallido, che stacca poco); a uno è bianco pieno fino quasi al bordo, e
 *   sul chiaro tiene un bordo del suo colore che lo stacca dal fondo. A zero il conto è quello di prima, alla lettera;
 * - fuori dalla sagoma: `uContact` un'ombra stretta al bordo, `uVeil` un velo largo, `uCast` **la luce che passa** (il
 *   colore della goccia posato dal lato opposto alla luce), `uGlow` l'alone tutto attorno. Ombre e luce cadono dalla
 *   parte opposta a `uLight` e si spostano con lei.
 */
@Language("AGSL")
internal const val GlassPearlBodyShaderString = """
$GlassPearlFieldUniforms
uniform float3 uCA;
uniform float3 uCB;
uniform float3 uCC;
uniform float2 uLight;
uniform float uFlow;
uniform float uLum;
uniform float uBevel;
uniform float uDome;
uniform float uTint;
uniform float uEmis;
uniform float uGlow;
uniform float uContact;
uniform float uVeil;
uniform float uCast;
uniform float uDetail;
uniform float uFiloW;
uniform float uFilo;
uniform float uAlone;
uniform float uSolid;

half4 main(float2 coord) {
    float2 p = (coord - uCenter) / uUnit;
$GlassPearlFieldBlock
    if (d > 0.75) return half4(0.0);
    float cov = clamp(0.5 - d * uUnit, 0.0, 1.0);
    float glen = length(g);
    float2 n = glen > 1.0e-4 ? g / glen : float2(0.0);

    // Il colore che scorre dentro, da un tono fondo a uno chiaro.
    float u = clamp(0.5 + dot(p, float2(0.34, 0.40)) + 0.24 * sin(p.x * 1.7 - p.y * 1.2 + uFlow)
        + 0.13 * sin(p.y * 2.4 + p.x * 0.6 - uFlow * 0.7), 0.0, 1.0);
    float3 tone = mix(mix(uCA, uCB, smoothstep(0.0, 0.55, u)), uCC, smoothstep(0.5, 1.0, u));

    float3 body = float3(0.0);
    float pass = 1.0;
    if (cov > 0.0) {
        float bevel = max(min(uBevel, th), 1.0e-3);
        float x = 1.0 - clamp(-d / bevel, 0.0, 1.0);
        float xd = pow(x, uDome);
        float3 nn = float3(n * xd, sqrt(max(1.0 - xd * xd, 0.0)));
        float rim = x * x;
        // La materia: tinta piu' fitta dove il vetro e' piu' spesso e sul chiaro, luce propria sul buio.
        float bright = uLum * uLum;
        float al = clamp(uTint + 0.34 * rim + 0.36 * bright, 0.0, 0.97);
        float3 deep = mix(uCA, uCB, 0.5) * 0.56;
        float3 tin = mix(tone, deep, 0.58 * bright) * mix(1.0, 0.86, bright);
        body = tin * al;
        pass = 1.0 - al;
        body += tone * (1.0 - uLum) * uEmis * (0.35 + 0.65 * (1.0 - rim));
        float ndl = dot(n, uLight);
        // L'ombra dello spessore, dal lato della luce.
        float shade = 1.0 - 0.22 * max(ndl, 0.0) * rim * uDetail;
        body *= shade;
        pass *= shade;
        // La luce raccolta dal lato opposto.
        float crescent = pow(max(-ndl, 0.0), 1.6) * smoothstep(0.30, 0.72, x) * (1.0 - smoothstep(0.80, 1.0, x));
        body += mix(tone, float3(1.0), 0.5) * crescent * 0.42 * uDetail * (1.0 - 0.55 * uLum);
        // Il riflesso che si muove con la luce.
        float3 ld = normalize(float3(uLight * 1.2, 0.5));
        float3 hv = normalize(ld + float3(0.0, 0.0, 1.0));
        float nh = max(dot(nn, hv), 0.0);
        body += float3(pow(nh, 110.0) * 0.8 + pow(nh, 12.0) * 0.05) * (0.45 + 0.55 * uDetail);
        // L'alone dietro la riga, a lobi: sui fianchi non c'e'.
        float lobe = exp(-max(-d, 0.0) / uAlone) * (pow(max(ndl, 0.0), 2.0) * 0.50 + pow(max(-ndl, 0.0), 2.0) * 0.22);
        body += float3(lobe) * (0.5 + 0.5 * uDetail);
        // Il filo di luce sul bordo: spesso sempre uguale, in pixel.
        float edge = -d * uUnit;
        float filo = (1.0 - smoothstep(0.3, uFiloW, edge)) * (0.2 + 0.8 * pow(abs(ndl), 1.4)) * (ndl > 0.0 ? 1.0 : 0.6);
        filo = clamp(filo * uFilo, 0.0, 1.0);
        body = mix(body, float3(1.0), filo);
        pass *= 1.0 - filo;
        // Le gocce accese. Con uSolid a zero sono un chiarore del colore della goccia, come sempre; con uSolid a uno
        // sono bianche piene fino quasi al bordo, e sul chiaro tengono un bordo del loro colore, che le stacca dal fondo.
        float lamp = clamp(lit * (1.0 + 1.4 * uSolid), 0.0, 1.0) * (0.85 - 0.6 * rim * (1.0 - 0.75 * uSolid)) * (1.0 - uSolid * uLum * smoothstep(0.45, 0.80, x));
        body = mix(body, mix(tone, float3(1.0), mix(0.80 - 0.5 * uLum, 1.0, uSolid)), lamp);
        pass *= 1.0 - lamp;
    }
    // Fuori dalla sagoma, tutto dalla stessa distanza dal bordo: niente sfocature e niente strati in piu'.
    // L'ombra cade dalla parte opposta alla luce, e si sposta con lei.
    float2 away = -uLight;
    // L'ombra stretta al bordo, e un velo largo e leggero.
    float shContact = (1.0 - smoothstep(-0.012, 0.085, d - dot(n, away * 0.03))) * uContact;
    float shVeil = (1.0 - smoothstep(-0.04, 0.46, d - dot(n, away * 0.10 + float2(0.0, 0.04)))) * uVeil;
    // La luce che passa: il colore della goccia si posa dal lato opposto alla luce, come sotto un vetro colorato.
    float through = exp(-max(d, 0.0) / 0.21) * pow(max(dot(n, away), 0.0), 1.6) * uCast;
    // L'alone tutto attorno (si vede sul buio), e quello dei pezzi accesi.
    float halo = exp(-max(d, 0.0) / 0.16) * uGlow + clamp(litOut, 0.0, 1.0) * 0.3;
    float3 dark = float3(0.02, 0.03, 0.08);
    float3 outRgb = mix(dark, tone * 0.4, 0.22) * (shContact + shVeil) + tone * (halo * 0.42 + through * 0.5);
    float outA = clamp(shContact + shVeil + halo * 0.30 + through * 0.2, 0.0, 1.0);

    float3 rgb = body * cov + outRgb * (1.0 - cov);
    float alpha = (1.0 - pass) * cov + outA * (1.0 - cov);
    // Premoltiplicato valido: dove una luce supera la copertura, la luce copre.
    alpha = clamp(max(alpha, max(rgb.r, max(rgb.g, rgb.b))), 0.0, 1.0);
    return half4(half3(min(rgb, float3(alpha))), half(alpha));
}"""

/**
 * La lente: lo sfondo piegato dentro la sagoma, e niente altro. È un effetto sulla cattura del vetro
 * (`uniform shader content`), montato con `drawPlainBackdrop`; fuori dalla sagoma è trasparente.
 *
 * Lo spostamento è quello delle lastre: zero oltre la fascia `uBevel` dal bordo, massimo sul bordo
 * (`(1 − √(1 − x²)) · uRefr`), lungo la direzione del bordo, più un leggero ingrandimento verso il centro del pezzo
 * (`uMag`). Con `uDisp` sopra zero i tre colori si leggono in tre punti: la frangia, solo da grande.
 *
 * La sagoma è rientrata di `uInset` pixel: il bordo netto lo disegna la goccia sopra, a piena risoluzione, e la lente
 * (che da molto grande lavora a scala ridotta) non deve mai sporgere da lì.
 */
@Language("AGSL")
internal const val GlassPearlLensShaderString = """
uniform shader content;
$GlassPearlFieldUniforms
uniform float4 uBox;
uniform float uBevel;
uniform float uRefr;
uniform float uMag;
uniform float uDisp;
uniform float uInset;

half4 main(float2 coord) {
    float2 p = (coord - uCenter) / uUnit;
    if (p.x < uBox.x || p.y < uBox.y || p.x > uBox.z || p.y > uBox.w) return half4(0.0);
$GlassPearlFieldBlock
    float cov = clamp(0.5 - d * uUnit - uInset, 0.0, 1.0);
    if (cov <= 0.0) return half4(0.0);
    float glen = length(g);
    float2 n = glen > 1.0e-4 ? g / glen : float2(0.0);
    float bevel = max(min(uBevel, th), 1.0e-3);
    float x = 1.0 - clamp(-d / bevel, 0.0, 1.0);
    float bend = (1.0 - sqrt(max(1.0 - x * x, 0.0))) * uRefr;
    float2 at = coord + (n * bend + (ctr - p) * uMag) * uUnit;
    half4 seen = content.eval(at);
    if (uDisp > 0.0) {
        float2 dv = n * (bend * uDisp * uUnit);
        seen.r = content.eval(at + dv).r;
        seen.b = content.eval(at - dv).b;
    }
    return seen * half(cov);
}"""
