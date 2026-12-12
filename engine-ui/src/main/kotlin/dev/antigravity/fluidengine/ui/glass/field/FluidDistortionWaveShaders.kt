// Fluid Engine. Modello ottico di Distortion Waves, Jakub Antalik (MIT).
// Vedi LICENSES/LibrariesDev-DistortionWaves.md. Un campo comune per due RenderNode e la luce sopra di loro.
package dev.antigravity.fluidengine.ui.glass.field

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal const val DistortionWaveField = """
uniform float4 page;    // larghezza e altezza in punti, pixel/punto, tempo in secondi
uniform float4 pose;    // origine, coseno e seno
uniform float4 crest;   // semisegmento, raggio, compressione, curvatura
uniform float held;     // raggio del nucleo radiale, zero sulle capsule

float gaussian(float v) { return exp(-v*v); }

// xy = normale sullo schermo, z = distanza in punti, w = inverso del modulo del gradiente.
// Calcoliamo anche la coordinata lungo la cresta per il colore e l'attenuazione sull'avatar.
float4 frontAt(float2 v, out float along, out float gain) {
    float2 tangent = pose.zw;
    float2 axis = float2(-tangent.y, tangent.x);
    float x = dot(tangent, v);
    float y = dot(axis, v);
    float lateral = max(0.0, abs(x)*crest.z - crest.x) * sign(x);
    float extent = max(length(float2(lateral,y)), 0.001);
    float2 slope = float2(lateral*crest.z,y);
    float inv = extent / max(length(slope), 0.001);
    float2 normal = (tangent*slope.x + axis*y) * (inv / extent);
    float2 phase;
    if (held > 0.0) {
        along = dot(v,v) < 0.000001 ? 0.0 : atan(y,x);
        phase = along * float2(2.0,3.0);
        gain = smoothstep(0.9*held,1.8*held,length(v));
    } else {
        along = x * 0.0068;
        phase = x * crest.z * float2(0.0058,0.01218);
        gain = 1.0;
    }
    phase += float2(1.1,-1.5)*page.w + float2(0.0,1.7);
    float bend = dot(sin(phase),float2(0.62,0.38));
    return float4(normal, (extent-crest.y)*inv + crest.w*bend, inv);
}
"""

/**
 * Le copie gaussiane native arrivano qui con maskRange.y > 0 e ricevono il loro peso.
 * L'ultimo passaggio rifrange il composito. side positivo ritaglia la prima vista davanti alla seconda.
 */
@Language("AGSL")
internal const val DistortionWaveLensShaderString = """
$DistortionWaveField
uniform shader content;
uniform float4 optics;    // alzata, larghezza, dispersione, attrazione
uniform float4 softness;  // sigma massimo attuale, davanti, dietro, semilarghezza dello scambio
uniform float2 maskRange;
uniform float side;

half4 readPoint(float2 pt) {
    return content.eval(clamp(pt*page.z, float2(0.5), page.xy*page.z-0.5));
}

half4 main(float2 pixel) {
    float2 p = pixel / page.z;
    float2 delta = p - pose.xy;
    float along, gain;
    float4 f = frontAt(delta, along, gain);
    float d = f.z;
    if (maskRange.y > 0.0) {
        float sigma = gain*softness.x*gaussian(d/(d > 0.0 ? softness.y : softness.z));
        float w = smoothstep(maskRange.x, maskRange.y, sigma);
        return w > 0.0 ? content.eval(pixel)*half(w) : half4(0.0);
    }
    if (side < 0.0 && d > softness.w + 6.0) return half4(0.0);
    float visibility = side > 0.0 ? smoothstep(-softness.w, softness.w, d) : 1.0;
    if (visibility <= 0.0) return half4(0.0);
    if (gain <= 0.0) return content.eval(pixel)*half(visibility);

    float reach = optics.y * (d > 0.0 ? 0.85 : 1.5);
    float2 push = f.xy * (gain * optics.x * gaussian(d/reach));
    float r = max(1.0,length(delta));
    float2 pull = delta * (gain * optics.w / r);
    float2 uv = p + pull*exp(-r/900.0) - push;
    float2 spread = optics.z * (push - pull*exp(-r/240.0));
    half4 mid = readPoint(uv);
    if (dot(spread,spread) < 0.0625) return mid * half(visibility);

    // Cinque posizioni. Le coppie speculari ripartiscono lo spettro con somma unitaria per canale.
    half4 a = readPoint(uv-spread);
    half4 b = readPoint(uv-0.5*spread);
    half4 c = readPoint(uv+0.5*spread);
    half4 e = readPoint(uv+spread);
    half2 rb = half2(a.r,e.b)*0.571 + half2(b.r,c.b)*0.343 + mid.rb*0.086;
    half green = mid.g*0.588 + (b.g+c.g)*0.206;
    half alpha = (a.a+b.a+mid.a+c.a+e.a)*0.2;
    return half4(min(half3(rb.x,green,rb.y),half3(alpha)),alpha)*half(visibility);
}
"""

/** Una sola passata di colore indipendente dai due contenuti. Dopo la corsa rimane solo il perimetro. */
@Language("AGSL")
internal const val DistortionWaveLightShaderString = """
$GlassFieldSlabBlock
$DistortionWaveField
uniform float4 band;      // davanti, dietro, luminosità, fondo chiaro
uniform float4 border;    // raggio, smoothing, spessore, variabilità
uniform float4 wipe;      // raggi delle due cancellazioni, morbidezza, intensità
uniform float4 stroke;    // spessore, opacità, schiarita, pulsazione
uniform float3 humps[7];
uniform float3 tones[10];
uniform float toneCount;
uniform float3 warm;
uniform float3 cool;

float3 dye(float t) {
    float u = fract(t)*toneCount;
    float3 lo = tones[0];
    float3 hi = tones[1];
    // Accessi costanti anche su AGSL 13. L'ultimo stop ripete il primo.
    for (int i=1; i<9; i++) {
        if (u >= float(i)) {
            lo = tones[i];
            hi = tones[i+1];
        }
    }
    return mix(lo,hi,smoothstep(0.0,1.0,fract(u)));
}

float3 displayRgb(float3 lab) {
    float3 roots = lab.x + lab.y * float3(0.39633778,-0.10556135,-0.08948418)
                         + lab.z * float3(0.21580376,-0.06385417,-1.29148555);
    float3 lms = roots*roots*roots;
    float3 rgb = clamp(float3(dot(lms,float3(4.076742,-3.307712,0.230970)),
                              dot(lms,float3(-1.268438,2.609757,-0.341319)),
                              dot(lms,float3(-0.004196,-0.703419,1.707615))),0.0,1.0);
    return mix(12.92*rgb,1.055*pow(rgb,float3(0.41666667))-0.055,step(float3(0.0031308),rgb));
}

// Un solo quarto dal centro in alto al centro a destra, riflesso negli altri tre.
float2 perimeter(float2 v, float2 h, float radius) {
    float2 leg = h-radius;
    float2 u = abs(v)-leg;
    float quarter = leg.x + leg.y + 1.57079633*radius;
    float s;
    if (min(u.x,u.y) > 0.0) s = leg.x + radius*atan(u.x,u.y);
    else s = u.x > u.y ? quarter-abs(v.y) : abs(v.x);
    if (v.y > 0.0) s = 2.0*quarter-s;
    if (v.x < 0.0) s = 4.0*quarter-s;
    return float2(s,4.0*quarter);
}

half4 main(float2 pixel) {
    float2 p = pixel/page.z;
    float2 h = page.xy*0.5;
    float2 v = p-h;
    float limit = max(border.z*(2.2+4.18*border.w), stroke.x*0.5+0.75);
    if (band.z <= 0.0 && min(h.x-abs(v.x),h.y-abs(v.y)) > limit+border.x) return half4(0.0);
    float inset = max(0.0,-glassSlab(v,h,float4(border.x),border.y).x);
    if (inset >= limit && band.z <= 0.0) return half4(0.0);

    float s, gain;
    float4 field = frontAt(p-pose.xy,s,gain);
    float d = field.z;
    float t = page.w;
    float body = 0.0;
    float rim = 0.0;
    float line = 0.0;
    float pulse = 0.5;
    if (d < band.x && band.z > 0.0) {
        if (d < 0.0) {
            float2 k = held > 0.0 ? float2(2.0,1.0) : float2(1.3,0.6);
            float lobe = sin(s*k.x+1.4*t)*cos(s*k.y-0.7*t+1.2);
            body = pow(max(0.0,1.0+d/(band.y*(0.95+0.35*lobe))),2.3);
        } else {
            float u = 1.0-d/band.x;
            body = u*u*u*(10.0+u*(6.0*u-15.0));
        }
        body *= gain*band.z*(0.6+0.4*exp(-inset/140.0));
    }
    if (wipe.w > 0.0 && inset < limit && d < 0.5*band.x) {
        float2 path = perimeter(v,h,border.x);
        float mass = 0.08;
        for (int i=0; i<7; i++) {
            float3 hill = humps[i];
            float delta = (path.x-hill.x)/path.y;
            mass += hill.z*gaussian((fract(delta+0.5)-0.5)*path.y/max(0.001,hill.y));
        }
        float breadth = max(0.04,1.0+border.w*(mass/1.0498-1.0));
        pulse = 0.5+0.5*sin(3.4*t-12.5663706*path.x/path.y);
        float level = wipe.w*(1.0-smoothstep(-0.7*band.x,0.5*band.x,d));
        float2 left = smoothstep(float2(-wipe.z),float2(wipe.z),d+(crest.y-wipe.xy)*field.w);
        float glimmer = stroke.w*(1.0-pulse);
        if (border.z > 0.0) rim = level*left.x*(1.0-0.3*glimmer)*gaussian(inset/(breadth*border.z));
        if (stroke.x > 0.0) {
            float hair = 1.0-smoothstep(0.5*stroke.x,0.5*stroke.x+0.75,inset);
            line = hair*stroke.y*level*left.y*(1.0-0.45*glimmer)*(0.5+0.5*smoothstep(0.1,1.5,breadth));
        }
    }
    float veil = (body+rim-body*rim)*(1.0-line);
    float alpha = veil+line;
    if (alpha < 0.0005) return half4(0.0);
    float3 tint = float3(0.0);
    if (body > 0.0) {
        float shift = held > 0.0 ? s*0.15915494 : s*0.2+0.05*sin(dot(p-pose.xy,float2(-pose.w,pose.z))*0.009+t);
        tint = dye(shift+0.62+0.13*t+0.0015*d);
        tint = mix(tint,warm,0.5*gaussian((d-30.0)/50.0));
        tint = mix(tint,cool,0.5*gaussian((d+84.0)/72.0));
        tint.yz *= 1.22;
        tint = mix(tint,float3(0.99,0.0,0.0),0.7*(1.0-band.w)*gaussian((d+8.0)/26.0));
    }
    float3 ink = float3(0.0);
    if (rim+line > 0.0) {
        float turn = atan(v.y/page.y,v.x/page.x)*0.15915494;
        float3 fringe = dye(turn+t*(0.12+0.25*stroke.w)+0.0012*inset);
        fringe.yz *= 1.1;
        tint = mix(tint,fringe,rim/max(0.00001,rim+body));
        if (line > 0.0) ink = mix(displayRgb(fringe),float3(1.0-0.95*band.w),stroke.z*(0.5+0.5*pulse));
    }
    float grain = (fract(52.9829189*fract(dot(pixel,float2(0.06711056,0.00583715))))-0.5)/127.5;
    return half4(clamp(displayRgb(tint)*veil+ink*line+grain,0.0,alpha),alpha);
}
"""
