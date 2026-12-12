package dev.antigravity.fluidengine.ui.glass.field

import android.graphics.Canvas
import android.graphics.Paint
import androidx.annotation.RequiresApi
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.VoiceGlowFrame
import dev.antigravity.fluidengine.ui.fluid.VoiceGlowMotion
import dev.antigravity.fluidengine.ui.fluid.VoiceGlowSpec
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.asAndroidRuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader

/** Il programma è condiviso. Ogni registrazione scrive tutti gli uniform sul filo del disegno,
 * poi fotografa subito lo stato nel Canvas, anche se la posa precedente era di un'altra istanza. */
@RequiresApi(33)
internal class VoiceGlowShader {
  private val cache = RuntimeShaderCacheImpl()
  private val paint = Paint()

  fun draw(canvas: Canvas, f: VoiceGlowFrame): Boolean {
    if (!canvas.isHardwareAccelerated) return false
    val shader = cache.obtainEngineShader("VoiceGlow", GlassShaderSources.VoiceGlow) ?: return false
    f.uniforms { name, values -> shader.setFloatUniform(name, values) }
    paint.shader = shader.asAndroidRuntimeShader()
    canvas.drawRect(0f, f.host[1] - f.depth, f.host[0], f.host[1], paint)
    return true
  }

  fun warm(canvas: Canvas, side: Float) {
    val spec = VoiceGlowSpec(FluidVoiceGlowStyle(), dark = true)
    val motion = VoiceGlowMotion().apply { step(0.0, .7f, spec, reduced = true) }
    val frame = VoiceGlowFrame().apply { update(spec, motion, side, side, 1f) }
    check(draw(canvas, frame)) { GlassShaderSources.VoiceGlow.name }
  }
}

// Il pennello restituisce RGBA premoltiplicato. Il cono di luce diffusa è allargato
// analiticamente in funzione della sfocatura, evitando texture intermedie a piena risoluzione.
internal const val VoiceGlowShaderString = """
uniform float4 host;
uniform float4 beam;
uniform float4 bloom;
uniform float4 opacity;
uniform float4 spot;
uniform float4 band;
uniform float4 profile;
uniform float4 hook;
uniform float4 fringe;
uniform float4 warp;
uniform float4 lobes[7];
uniform float4 radii[7];
uniform float4 ink[11];

float sat(float x) { return clamp(x, 0.0, 1.0); }

float4 lay(float4 dst, float4 tint, float a) {
    return mix(dst, float4(tint.rgb, 1.0), sat(a * tint.a));
}

float cone(float2 p, float2 radius) {
    return max(0.0, 1.0 - length(p / max(radius, float2(0.001))));
}

float bell(float x) {
    float dx = x - beam.x;
    float sigma = profile.y * (1.0 + sign(dx)*profile.z);
    float base = exp(-pow(1.0 / sigma, profile.x));
    float t = min(1.0, abs(dx)/beam.z);
    float peak = (exp(-pow(t/sigma, profile.x)) - base) / (1.0 - base);
    float side = (dx < 0.0 ? beam.x : host.x - beam.x) + hook.w;
    float tail = sat((abs(dx)/max(0.001, side)-hook.y)/(1.0-hook.y));
    float arcX = max(0.0, host.z - min(x, host.x-x));
    float arc = host.z - sqrt(max(0.0, host.z*host.z - arcX*arcX));
    return band.x * (peak + hook.x*pow(tail, hook.z)) - band.y + arc*profile.w;
}

// Soglia ordinata su una griglia fissa. Il campione rimane ancorato al fondo anche al cambio di altezza.
float bayer2(float2 id) {
    float2 bits = mod(id, 2.0);
    return 2.0*abs(bits.x-bits.y) + bits.y;
}

// Il retino campiona una volta per cella. Il colore di un lobo arriva un po' più
// lontano della sua opacità, così non si formano cuciture tra i sette centri.
float4 dots(float2 p, float cell) {
    float2 grid = p/cell + float2(0.5*(ceil(host.x/cell)-host.x/cell), 0.0);
    float2 id = floor(grid);
    float2 local = fract(grid)-0.5;
    p -= cell*local;
    id.y = ceil(host.y/cell)-1.0-id.y;
    float threshold = (4.0*bayer2(id)+bayer2(floor(id/2.0))+0.5)/16.0;
    float x = 2.0*p.x/host.x-1.0;
    float2 dome = float2(1.0,1.0+warp.y*x*x);
    float2 maskRadius = max(beam.zw, float2(0.001));
    float dist = length(min(abs(p-beam.xy)*dome, maskRadius)/maskRadius);
    float mask = sat(max(1.0-dist/0.9, (1.0-dist)/1.1));
    float unlit = 1.0;
    float4 mixture = float4(0.0);
    for (int i=0; i<7; i++) {
        float2 r = radii[i].zw;
        // Al cambio di lato il raggio verticale può quasi annullarsi.
        // Limitiamo il numeratore prima della divisione, anche in precisione
        // ridotta. A cinque raggi il cono è spento e la gaussiana è trascurabile.
        float2 radius = max(r, float2(0.001));
        float2 delta = abs(p-lobes[i].xy)*dome;
        float2 v = min(delta, 5.0*radius)/radius;
        float a = ink[i].a * sat(r.y);
        unlit *= 1.0-0.92*a*sat(1.0-length(v));
        float2 t = v*((warp.z+0.02)/0.62);
        mixture += float4(ink[i].rgb,1.0)*(a*exp(-dot(t,t)));
    }
    float dy = p.y-bell(p.x);
    float3 z = (dy+float3(0.0,-0.55,0.55)*fringe.y)/max(0.9,band.z*0.10714);
    float ends = hook.x>0.0 ? 1.0 : sat((1.0-abs(p.x-beam.x)/beam.z)/0.36);
    // La stessa quota di luce pesa il colore e accende la cella. Nessuna
    // energia residua nella cresta se tutte le tinte sono trasparenti.
    // Anche per le frange la coda oltre cinque deviazioni non pesa
    // sul colore. Limitare prima del quadrato evita esponenti estremi.
    float4 z4 = clamp(float4(z.x,z.y,mix(z.x,z.y,0.35),z.z), -5.0, 5.0);
    float4 line = exp(-z4*z4)*float4(1.0,0.6,0.18,0.6)*(warp.w*ends);
    float peak = 0.0;
    for (int j=0; j<4; j++) {
        float4 tint = ink[7+j];
        float w = line[j]*tint.a;
        mixture += float4(tint.rgb,1.0)*(2.5*w);
        peak = max(peak,w);
    }
    float raw = mix((1.0-unlit)*mask*warp.x,1.0,peak);
    if (raw < 0.004 || mixture.a < 0.00001) return float4(0.0);
    float power = sat(1.15*pow(raw,0.65));
    float3 rgb = mixture.rgb/mixture.a;
    float luma = dot(rgb,float3(0.2126,0.7152,0.0722));
    rgb = clamp(mix(float3(luma),rgb,1.35),0.0,1.0);
    rgb = mix(rgb,float3(1.0),sat((power-0.7)/0.3)*0.6);
    float3 tint = floor(rgb*5.0+threshold)/5.0;
    float square = max(abs(local.x),abs(local.y));
    float pix = 1.0-smoothstep(0.34,0.43,square-0.085*peak);
    float on = smoothstep(-0.035,0.035,power-threshold*0.92-0.03);
    float glow = raw*(0.39+0.4*peak);
    return float4(tint,1.0)*mix(glow,1.0,pix*on);
}

half4 main(float2 xy) {
    float2 p = float2(xy.x, host.y-xy.y);
    float2 q = abs(xy-host.xy*0.5) - host.xy*0.5 + host.z;
    float inset = host.z - length(max(q, float2(0.0))) - min(0.0, max(q.x,q.y));
    float cover = sat(0.5 + inset/host.w);
    if (cover <= 0.0) return half4(0.0);

    if (fringe.w > 0.0) return half4(dots(p,fringe.w)*(cover*opacity.w));
    float2 d = p-beam.xy;
    float line = bell(p.x);
    float dy = p.y-line;
    float2 soft = p;
    if (dy < 0.0 && warp.x > 0.01) {
        float2 u = (p+warp.yz) / fringe.z;
        float ripple = 0.9*sin(u.y*0.16+u.x*0.025) + 0.35*sin(u.y*0.34-u.x*0.09);
        soft.x += ripple*warp.x*0.22*smoothstep(0.0, 2.0*fringe.z, -dy);
    }

    float4 inside = float4(0.0), rim = float4(0.0), blur = float4(0.0);
    float edge = sat(0.5 + (1.0-inset)/host.w);
    float dist = length(d/beam.zw);
    float mask = sat(max(1.0-dist*1.111111, (1.0-dist)*0.909091));
    float haloDist = length(d/bloom.xy);
    float haloMask = sat(max(1.0-haloDist/0.7, (1.0-haloDist)/1.3));
    float dark = bloom.w;

    for (int j=0; j<7; j++) {
        float4 l = lobes[6-j];
        float4 rad = radii[6-j];
        float4 c = ink[6-j];
        float2 delta = soft-l.xy;
        inside = lay(inside, c, 0.46*cone(delta,l.zw));
        rim = lay(rim, c, cone(p-l.xy+float2(0.0,2.0),rad.xy));
        float2 wide = rad.zw + 1.55*bloom.z;
        float2 v = delta/wide;
        float attenuation = rad.w / max(0.001, rad.w + 0.7*bloom.z);
        float body = exp(-3.3*dot(v,v))*attenuation;
        blur = lay(blur, c, body*(0.7+0.2*dark));
    }

    float nearSide = sat(min(p.x,host.x-p.x)/warp.w);
    float sides = 1.0-nearSide*sat(min(p.y,host.y-p.y)/warp.w);
    float innerMask = dist < 0.45 ? 1.0-dist/0.9 : min(0.725-0.5*dist,2.0*sat(1.0-dist));
    float shade = 1.0-smoothstep(1.0-9.0*fringe.z,1.0+9.0*fringe.z,inset);
    inside = lay(inside, float4(float3(dark), 1.0), shade*(0.08+0.02*dark));
    inside *= opacity.x*sides*max(innerMask,0.0);
    // La pillola è la campana senza code. Sul filo, luce puntuale e cromia
    // vanno compensate dopo la sovrapposizione delle sette tinte filtrate.
    float compact = hook.w == 0.0 ? 1.0 : 0.0;
    float hot = cone(d+float2(0.0,2.0),spot.xy);
    rim = lay(rim, float4(float3(dark),1.0), (0.55-0.09*dark)*hot*hot);
    float grey = dot(rim.rgb,float3(0.213,0.715,0.072));
    float chroma = mix(1.2+compact*0.35,0.96-compact*0.12,dark);
    rim.rgb = clamp(mix(float3(grey),rim.rgb,chroma)*(1.0+dark*(0.045+compact*0.16)),float3(0.0),float3(rim.a));
    rim *= edge*sat(mask*opacity.y);
    // Approssimazione della frazione del kernel ancora dentro la sagoma. Al
    // limite il blur ha solo mezzo supporto, anche sul velo bianco sotto la cresta.
    float boundary = smoothstep(-1.85,1.85,inset/bloom.z);
    blur *= haloMask*opacity.z*boundary;
    float4 light = rim + (1.0-rim.a)*inside;
    light = blur + (1.0-blur.a)*light;

    // Quattro creste sfalsate e una base larga. Le code si ritirano prima della raccolta.
    float fall = 1.0-smoothstep(0.64,1.0,abs(d.x)/beam.z);
    float alpha = band.w * mix(fall, 1.0, smoothstep(0.0,0.08,hook.x));
    alpha *= 1.0+compact*0.12*dark;
    float width = max(0.01, band.z);
    float4 offsets = float4(1.0,0.35,-1.0,0.0);
    float slope = (bell(p.x+fringe.x)-line);
    float4 v = (dy - offsets*(fringe.y-slope))/width;
    float4 ridge = exp(-v*v*9.0);
    light = lay(light, ink[7], alpha*0.3*exp(-dy*dy/(width*width)));
    light = lay(light, ink[8], alpha*ridge.x*0.82);
    light = lay(light, ink[9], alpha*ridge.y*0.45);
    light = lay(light, ink[10], alpha*ridge.z*0.82);
    light = lay(light, ink[7], alpha*ridge.w*0.77);
    if (dark < 0.5) {
        float wash = 1.0-smoothstep(0.36,0.84,length(d/spot.zw));
        float radius = 12.0*fringe.z;
        light = lay(light, float4(1.0), wash*(1.0-smoothstep(-radius,radius,dy))*sat(opacity.z*5.44)*smoothstep(-1.5,1.5,(inset-0.42*fringe.z-compact*0.95)/bloom.z));
    }
    return half4(light * (cover * opacity.w));
}
"""
