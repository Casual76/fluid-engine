package dev.antigravity.fluidglass.world

/*
 * La sabbia in due passate AGSL.
 *
 * 1. ALTEZZA: quanto e' alta la sabbia in ogni punto, scritta in un'immagine piccola (meta' o un terzo dei pixel).
 *    Rosso e verde portano l'altezza a 16 bit, il blu quanto affiora lo strato d'oro.
 * 2. LUCE: a piena risoluzione, legge quell'immagine e basta: pendenza, ombre portate, colori.
 *
 * Nella pagina di riferimento (`sabbia.js`) ogni pixel ricalcolava l'altezza dodici volte. Qui la calcola un quarto di volta.
 *
 * Il testo passa da [SandProgram], che tiene o toglie le righe fra `#se NOME` e `#fine` e sostituisce `@NOME@`. Lo legge anche
 * `fluid-glass/prova-sabbia/strumenti/banco.py`, che compila gli stessi testi con Skia sul PC: niente interpolazioni di Kotlin.
 *
 * Il disegno del passo 5 lo legge solo la sabbia che lo dice (`uS2.y`, [SandLook.drawable]): in un passaggio ce ne sono due, e l'altra non lo ha.
 *
 * Le misure sono dp. `ss` e' smoothstep scritta per esteso, perche' qui serve anche coi bordi al contrario.
 */

/** Quello che serve a tutte e due le passate: rumore, codice a 16 bit, lettere, rilievo dei luoghi, fronte. */
internal const val SandCommonAgsl = """
uniform shader rumore;
uniform float4 uS0a, uS1a, uS2a, uS3a, uS4a;
#se FRONTE
uniform float4 uS0b, uS1b, uS2b, uS3b, uS4b;
uniform float4 uFr;
#fine
uniform float2 uGamma, uCalma, uCalmaSu, uGiu;
uniform float uN, uKm, uVista;
// I vetri: in uP centro e mezzi lati; in uQ angolo, un posto libero, presenza, raggio dei solchi ad anello.
uniform float4 uP[8], uQ[8];
uniform float uK[28];
float ss(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0., 1.); return t * t * (3. - 2. * t); }
float3 rum(float2 p) { return float3(rumore.eval(p * 8. + .5).rgb); }
float sedici(float2 c) { return (c.x * 65280. + c.y * 255.) / 65535.; }
float rr(float2 p, float2 b, float r) { float2 q = abs(p) - b + r; return length(max(q, 0.)) + min(max(q.x, q.y), 0.) - r; }
// I vetri uniti, con un raggio per coppia in uK (il piu' grande in uKm): la distanza, e in w0 e w1 quanto conta ogni vetro.
// La formula e' GlassPairDistanceBlock dell'engine: l'ordine dei vetri non conta. Il gemello in Kotlin e' Bridges.field.
// Oltre uVista da ogni vetro la distanza non tocca piu' ne' solchi ne' luce: li' le coppie non si calcolano.
float unione(float2 p, out float4 w0, out float4 w1) {
  float a[8];
  float w[8];
  float d = 1e4, dopo = 1e4;
  for (int i = 0; i < 8; i++) a[i] = 1e4;
  for (int i = 0; i < 8; i++) {
    if (float(i) >= uN) break;
    a[i] = rr(p - uP[i].xy, uP[i].zw, uQ[i].x) + (1. - uQ[i].z) * 50.;
    dopo = min(dopo, max(a[i], d));
    d = min(d, a[i]);
  }
  float somma = 0., u = d;
  for (int i = 0; i < 8; i++) { w[i] = a[i] <= d ? 1e-12 : 0.; somma += w[i]; }
  if (dopo - d < uKm && d < uVista) {
    float coppie = 0., arco = 0.;
    for (int i = 1; i < 8; i++) {
      if (float(i) >= uN) break;
      for (int j = 0; j < 7; j++) {
        if (j >= i) break;
        float k = uK[i * (i - 1) / 2 + j];
        if (k > 0.) {
          float s = a[i] - a[j], v = max(1. - abs(s) / k, 0.), c = max(.25 * k * v * v - min(a[i], a[j]) + d, 0.);
          float g = c * c, h = .5 + .5 * clamp(s / k, -1., 1.);
          w[j] += g * h; w[i] += g * (1. - h); somma += g; arco += g * k;
          u = min(u, d - c); coppie += c > 0. ? 1. : 0.;
        }
      }
    }
    if (coppie > 1.) {
      float t[8];
      float m = 0., n = 0.;
      for (int i = 0; i < 8; i++) t[i] = a[i] - d;
      for (int i = 1; i < 8; i++) {
        if (float(i) >= uN) break;
        for (int j = 0; j < 7; j++) {
          if (j >= i) break;
          float k = uK[i * (i - 1) / 2 + j] / somma;
          t[i] -= k * w[j]; t[j] -= k * w[i];
        }
      }
      for (int i = 0; i < 8; i++) m += w[i] / somma * t[i];
      float passo = .4 * max(arco / somma, .001 * uKm);
      for (int i = 0; i < 8; i++) { w[i] *= exp(clamp((m - t[i]) / passo, -8., 8.)); n += w[i]; }
      somma = n;
    }
    float z = d;
    for (int i = 0; i < 8; i++) {
      if (float(i) >= uN) break;
      z += w[i] / somma * (a[i] - d);
      for (int j = 0; j < 7; j++) {
        if (j >= i) break;
        z -= uK[i * (i - 1) / 2 + j] * (w[i] / somma) * (w[j] / somma);
      }
    }
    u = min(u, z);
  }
  w0 = float4(w[0], w[1], w[2], w[3]) / somma;
  w1 = float4(w[4], w[5], w[6], w[7]) / somma;
  return u;
}
#se TITOLO
uniform shader titoloT;
uniform float4 uTR;
uniform float uTk;
float titolo(float2 p) {
  float2 q = clamp(p, uTR.xy + 1., uTR.xy + uTR.zw - 1.);
  return sedici(float2(titoloT.eval((q - uTR.xy) * uTk).rg)) * 256. - 64. + length(p - q) * .92;
}
#fine
#se CIFRE
uniform shader cifraA0, cifraA1, cifraB0, cifraB1;
uniform float4 uEl;
uniform float uTc, uScala;
uniform float2 uC, uDist;
float cella(float2 a, float2 b, float fuori) { return (sedici(a) * (1. - uTc) + sedici(b) * uTc) * 256. - 64. + fuori * .92; }
float cifre(float2 p) {
  float2 q = (p - uC) / uScala, H = float2(128., 158.);
  float2 qa = q + float2(uDist.x, 0.), ca = clamp(qa, -H, H), ta = ca * 1.1 + float2(143., 176.);
  float2 qb = q - float2(uDist.y, 0.), cb = clamp(qb, -H, H), tb = cb * 1.1 + float2(143., 176.);
  float a = cella(float2(cifraA0.eval(ta).rg), float2(cifraA1.eval(ta).rg), length(qa - ca));
  float b = cella(float2(cifraB0.eval(tb).rg), float2(cifraB1.eval(tb).rg), length(qb - cb));
  float k = clamp(((a + b) * .5 - 5.) * 1.15, .001, 60.), h = clamp(.5 + .5 * (b - a) / k, 0., 1.);
  return (mix(b, a, h) - k * h * (1. - h)) * uScala;
}
#fine
#se LUOGO
uniform shader rilievo;
uniform float4 uZR;
uniform float2 uZT;
uniform float uZk;
float3 quota(float2 p) { return float3(rilievo.eval(clamp((p - uZR.xy) / uZR.zw * uZT, float2(.5), uZT - .5)).rgb); }
#fine
#se TRACCIA
uniform shader traccia;
uniform float4 uTraR;
float2 tratto(float2 p) { float x = float(traccia.eval((p - uTraR.xy) * uTraR.zw).r) * 3.; return float2(x, ss(0., .35, x)); }
#fine
#se DUNA
uniform float4 uDu;
#fine
#se FRONTE
float fronte(float2 p) { return uFr.z - length(p - uFr.xy) - (rum(p * .045).r - .5) * 16. - (rum(p * .7).r - .5) * 1.4; }
#fine
"""

/** Passata 1. `xy` sono i pixel dell'immagine piccola. */
internal const val SandHeightAgsl = """
uniform float2 uTex, uOri;
#se ONDE
uniform float4 uOnde[6];
#fine
float solco(float f) { float c = .5 + .5 * cos(f * 6.2831853); return c * sqrt(c); }
// Distanza dal vetro, e fin dove arrivano i solchi ad anello.
float2 sassi(float2 p) {
  float4 w0, w1;
  float d = unione(p, w0, w1), R = 0.;
  for (int i = 0; i < 4; i++) R += w0[i] * uQ[i].w * uQ[i].z + w1[i] * uQ[i + 4].w * uQ[i + 4].z;
  return float2(d, uN > 0. ? R : 0.);
}
float gradini(float d, float lw, float prof) {
  float x = clamp(-d / lw, 0., 1.) * 2.;
  return -prof * min(ss(-.5, 1.1, -d) + floor(x) + ss(.70, 1., fract(x)), 3.) / 3.;
}
float2 scena(float2 v0, float giu, float4 A, float4 B, float4 C, float4 S3, float4 D) {
  // La sabbia puo' scorrere sotto la finestra (la fine): i vetri e le onde restano in coordinate di finestra.
  float2 p = v0 + float2(0., giu);
  float t = A.x, T = A.y, E = 0., h = 0., scavata = 0., quieta = 1.;
  float3 n1 = rum(p * .031);
  float2 w = n1.rb - .5, qc = p + w * 1.2, q = p + w * 3.2;
#se DUE
  q += (rum(p * .11).rg - .5) * 1.5;
  float forza = (.84 + .32 * rum(p * .02 + 3.).r) * 2.75;
  float grana = (rum(p.yx * .45 + 7.).r - .5) * .34;
#fine
#se UNO
  float forza = (.84 + .32 * n1.g) * 2.75, grana = 0.;
#fine
  float2 s = sassi(q - float2(0., giu));
#se LUOGO
  if (t > 3.5) {
    float3 zz = quota(qc);
    float z = sedici(zz.xy);
    if (D.y < .5) h = z * D.x + solco((q.y + .30 * q.x + 9. * sin(q.x * .03)) / 11.) * 1.3 * ss(.9, .5, z) * zz.z;
    else {
      float gz = zz.z * zz.z * uZk, ma = D.z > 0. ? ss(D.z + .003, D.z - .003, z) : 0.;
      float am = clamp(1. / max(gz * D.y * T * .9, .35), 0., 1.) * ss(0., .0016, gz);
      h = max(z, D.z) * D.x + (1. - ma) * (solco(z * D.y) * 2. * am + 2.5 * ss(D.z, D.z + .02, z))
        + ma * 1.5 * solco((D.z - z) * 34.) * ss(0., .012, D.z - z);
    }
    quieta = 0.;
  }
#fine
#se DUNA
  if (t > 2.5 && t < 3.5) {
    float a = q.x * uDu.z + uDu.w, y = uDu.x + uDu.y * sin(a), y1 = uDu.y * uDu.z * cos(a);
    float dn = (q.y - y) / sqrt(1. + y1 * y1);
    float rl = q.y - uDu.x - (y - uDu.x) * mix(.95, .35, ss(0., 160., abs(dn))) + 5. * sin(q.x * .021);
    float r = dn < 0. ? solco(rl / T) * ss(0., -26., dn) * B.x : solco(rl / (T * 1.3)) * ss(4., 70., dn) * B.x * .8;
    r = mix(r, solco(s.x / T - .5) * B.y, ss(1.6, -1.6, s.x - s.y) * ss(-3., 0., s.x));
    h = 34. * exp(dn < 0. ? dn / 150. : -dn / 46.) + r * forza;
    quieta = 0.;
  }
#fine
#se PIANA
  if (t < 2.5) {
    float ca = cos(A.z), sa = sin(A.z), d = s.x, R = s.y, dc = 1e4;
    float2 v = float2(ca * q.x + sa * q.y, -sa * q.x + ca * q.y);
    float bl = solco((v.y + A.w * (sin(v.x * .0105 + .6) * 26. + sin(v.x * .0217 + v.y * .004 + 2.) * 9.)) / T);
    float b = bl * mix(max(B.x, .95), B.x, ss(-3., 0., d)), an = solco(d / T - .5), fatto = 0.;
#se CIFRE
    if (t > 1.5) {
      dc = cifre(qc);
      float2 e = (qc - uEl.xy) / uEl.zw;
      float l = max(length(e), .05), dE = (l - 1.) * l / length(e / uEl.zw), db = -dE - 15.;
      float k = clamp(dc + db, 0., 40.) + .001, m = clamp(.5 + .5 * (dc - db) / k, 0., 1.), dm = mix(dc, db, m) - k * m * (1. - m);
      float a = dE > 0. ? solco((dE - 15.) / T - .5) * mix(1., .55, ss(20., 260., dE)) : solco(dm / T - .5) * ss(0., 2., dc);
      float filo = ss(5.2, 3.4, abs(dE));
      b = mix(a, -.55, ss(16.5, 13., abs(dE))) - filo * .7;
      E = filo * ss(2., 5., dc);
      quieta = 1. - min(E * 1.4, 1.);
    }
#fine
#se TITOLO
    if (t > .5 && t < 1.5) {
      dc = titolo(qc);
      float k = clamp(dc + d, 0., 46.) + .001, m = clamp(.5 + .5 * (dc - d) / k, 0., 1.), du = mix(dc, d, m) - k * m * (1. - m);
      float Rt = mix(C.w, R, m), zo = ss(1.6, -1.6, du - Rt) * ss(-3., 0., d), c = (du - Rt) / 3.2, ch = exp(-c * c) * .75;
      h = mix(mix(b, solco(du / T - .5) * B.y, zo), .87, ch * step(.5, Rt) * ss(-3., 0., d)) * forza;
      fatto = 1.;
    }
#fine
    if (fatto < .5) {
      float zo = ss(1.6, -1.6, d - R) * ss(-3., 0., d) * step(.5, R), c = (d - R) / 3.2;
      h = mix(mix(b, an * B.y, zo), .87 * B.y, exp(-c * c) * step(.5, R) * .75) * forza;
    }
    if (D.w > 0. && t < 1.5) {
      float vic = d < 0. ? 1. : ss(R * 1.02, R * .30, d) * step(.5, R);
      E = D.w * vic * ss(.46, .16, d < 0. ? bl : an);
    }
    if (dc < 3.) {
      h = mix(h, 1.6 * ss(3., 1., dc), ss(3., .5, dc));
      if (dc < .6) { h = mix(h, gradini(dc, C.x, B.w), ss(.6, -.4, dc)); scavata = 1.; }
    }
  }
#fine
#se TRACCIA
  if (C.y > .5) { float2 x = tratto(qc); if (x.x > .01) { h = mix(h, -B.w * x.x / 3., x.y); scavata = 1.; } }
#fine
  float sotto = ss(uCalma.x - uCalma.y, uCalma.x + uCalma.y, p.y), su = ss(uCalmaSu.x + uCalmaSu.y, uCalmaSu.x - uCalmaSu.y, p.y);
  if (t < 3.5) h = mix(h, h * S3.w, max(sotto, su * step(.5, s.x)) * (1. - scavata) * quieta);
  if (t < 1.5) E *= 1. - max(sotto, su);
  h += grana;
#se ONDE
  float on = 0.;
  for (int i = 0; i < 6; i++) {
    float4 O = uOnde[i];
    if (O.w <= 0.) continue;
    float d = length(v0 - O.xy), e = (d - O.z * 300.) / 34.;
    if (abs(e) < 2.4) {
      float am = O.w * exp(-e * e * 1.1 - O.z * 1.15) * ss(0., 14., d), cr = solco(e * 1.30507);
      h = mix(h, h * .2, min(am * 1.5, 1.) * step(1., s.x)) + am * cr * 8.;
      on = max(on, am * cr);
    }
  }
  if (t < .5) E = 1. - (1. - E) * (1. - .8 * min(on * 1.3, 1.));
#fine
  return float2(h, E);
}
half4 main(float2 xy) {
  float2 p = xy * uTex + uOri;
#se FRONTE
  float f = fronte(p), g = f / 7., k = (f - 16.) / 9.;
  float2 r = f > 0. ? scena(p, uGiu.y, uS0b, uS1b, uS2b, uS3b, uS4b) : scena(p, uGiu.x, uS0a, uS1a, uS2a, uS3a, uS4a);
  r.x += uFr.w * (6.5 * exp(-g * g) - 2. * exp(-k * k));
#fine
#se SOLA
  float2 r = scena(p, uGiu.x, uS0a, uS1a, uS2a, uS3a, uS4a);
#fine
  float v = floor(clamp((r.x - uGamma.x) / uGamma.y, 0., 1.) * 65535. + .5), hi = floor(v / 256.);
  return half4(half(hi / 255.), half((v - hi * 256.) / 255.), half(clamp(r.y, 0., 1.)), 1.);
}
"""

/** Passata 2. `altezza` e' l'immagine della passata 1, `grana` la grana fine gia' pronta alla densita' dello schermo. */
internal const val SandLightAgsl = """
uniform shader altezza, grana;
uniform float2 uTex, uOri, uPx, uOriPx, uSchermo;
uniform float4 uLim, uBox;
uniform float3 uCol0a, uCol1a, uCol2a, uCol3a, uCol4a, uCol5a, uCol6a;
#se FRONTE
uniform float3 uCol0b, uCol1b, uCol2b, uCol3b, uCol4b, uCol5b, uCol6b;
#fine
uniform float2 uPunto, uLc;
uniform float uLr, uOmV, uFumo;
float4 leggi(float2 p) { return float4(altezza.eval(clamp((p - uOri) / uTex, uLim.xy, uLim.zw))); }
float H(float2 p) { return sedici(leggi(p).rg) * uGamma.y + uGamma.x; }
float2 verso(float2 p, float4 P, float4 Q) {
  float2 r = p - P.xy, q = abs(r) - P.zw + Q.x, m = max(q, 0.);
  float l = length(m);
  return (l > 0. ? m / max(l, 1e-4) : (q.x > q.y ? float2(1., 0.) : float2(0., 1.))) * float2(r.x < 0. ? -1. : 1., r.y < 0. ? -1. : 1.);
}
// Distanza dal vetro e direzione che se ne allontana.
float3 sassi(float2 p) {
  float4 w0, w1;
  float d = unione(p, w0, w1);
  float2 g = float2(0.);
  for (int i = 0; i < 4; i++) g += w0[i] * verso(p, uP[i], uQ[i]) + w1[i] * verso(p, uP[i + 4], uQ[i + 4]);
  return float3(d, g);
}
float gradino(float d, float lw) {
  float x = clamp(-d / lw, 0., 1.) * 2.;
  return min(ss(-.5, 1.1, -d) + floor(x) + ss(.70, 1., fract(x)), 3.);
}
half4 main(float2 xy) {
  float2 p = xy * uPx + uOriPx;
  float4 A = uS0a, C = uS2a, S3 = uS3a, D = uS4a;
  float giu = uGiu.x;
  half3 base = half3(uCol0a), ombr = half3(uCol1a), s1 = half3(uCol2a), s2 = half3(uCol3a), fo = half3(uCol4a), lu = half3(uCol5a), ex = half3(uCol6a);
#se FRONTE
  if (fronte(p) > 0.) {
    giu = uGiu.y; A = uS0b; C = uS2b; S3 = uS3b; D = uS4b;
    base = half3(uCol0b); ombr = half3(uCol1b); s1 = half3(uCol2b); s2 = half3(uCol3b); fo = half3(uCol4b); lu = half3(uCol5b); ex = half3(uCol6b);
  }
#fine
  float t = A.x;
  float4 qui = leggi(p);
  float h = sedici(qui.rg) * uGamma.y + uGamma.x;
  float2 e = uTex * .5;
  float2 g = float2(H(p + float2(e.x, 0.)) - H(p - float2(e.x, 0.)), H(p + float2(0., e.y)) - H(p - float2(0., e.y))) / uTex;
  half3 gr = grana.eval(xy + uSchermo + float2(0., floor(giu / uPx.y + .5))).rgb;
  float vicino = uBox.z > 0. ? max(abs(p.x - uBox.x) - uBox.z, abs(p.y - uBox.y) - uBox.w) : 1e3;
  float3 S = float3(1e3, 0., 0.);
  if (vicino < 40.) S = sassi(p);
  g += (float2(gr.rg) - .5) * 2. * uFumo * (uOmV > 0. ? mix(1., .42, ss(2., -3., S.x)) : 1.);
  float2 l2 = S3.xy;
  if (S3.z > 0.) l2 = normalize(mix(l2, normalize(uPunto - p + .01), S3.z));
  float se = sin(C.z), ce = cos(C.z), su = se / ce;
  half3 n = half3(normalize(float3(-g, 1.))), l = half3(half2(l2 * ce), half(se));
  float om = 0.;
  for (int j = 1; j <= @OMBRE@; j++) {
    float i = float(j) * @PASSO_OMBRA@, r = .6 + i * i * .21;
    om = max(om, clamp((H(p + l2 * r) - h - r * su) / (.5 + r * .06), 0., 1.));
  }
  om = om * om * (3. - 2. * om);
  half3 B = base;
  float du = 0., X = 0., ma = 0., z = 0.;
#se SCRITTE
  float2 ps = p + float2(0., giu);
  float3 n1 = rum(ps * .031);
  float2 qc = ps + (n1.rb - .5) * 1.2;
#fine
#se DUNA
  if (t > 2.5 && t < 3.5) {
    float a = p.x * uDu.z + uDu.w, y1 = uDu.y * uDu.z * cos(a);
    du = ss(-.8, .8, (p.y - uDu.x - uDu.y * sin(a)) / sqrt(1. + y1 * y1));
    if (du < .5) ombr = s2;
  }
#fine
#se TITOLO
  if (t > .5 && t < 1.5) { float dc = titolo(qc); if (dc < .6) X = gradino(dc, C.x); }
#fine
#se CIFRE
  if (t > 1.5 && t < 2.5) { float dc = cifre(qc); if (dc < .6) X = gradino(dc, C.x); }
#fine
#se TRACCIA
  if (C.y > .5) { float x = tratto(qc).x; if (x > .01) X = x; }
#fine
  half3 rap = ombr / max(base, half3(.02));
  if (t < 2.5) B = mix(B, t > 1.5 ? s2 : s1, half(qui.b * step(X, .01)));
  if (X > 0.) B = X < 1. ? mix(base, s1, half(ss(.35, .65, X))) : X < 2. ? mix(s1, s2, half(ss(.35, .65, X - 1.))) : mix(s2, fo, half(ss(.35, .65, X - 2.)));
#se LUOGO
  if (t > 3.5) {
    z = sedici(quota(qc).xy);
    ma = D.z > 0. ? ss(D.z + .003, D.z - .003, z) : 0.;
    float y = clamp((z - D.z) / (1. - D.z), 0., 1.);
    B = y < .5 ? mix(base, s1, half(ss(0., .5, y))) : mix(s1, s2, half(ss(.5, 1., y)));
    B = mix(B, mix(ex, fo, half(ss(0., .17, D.z - z))), half(ma));
  }
#fine
  half cal = half(max(ss(uCalma.x - uCalma.y, uCalma.x + uCalma.y, p.y + giu), ss(uCalmaSu.x + uCalmaSu.y, uCalmaSu.x - uCalmaSu.y, p.y + giu)));
  half mica = half(step(.998, gr.b));
  B *= mix(half(.93) + half(.14) * gr.b, half(1.), cal * half(.6));
#se DUE
  B *= half(.95 + .10 * rum((p + float2(0., giu)) * .05).r);
#fine
  half luce = half(1. - om) * half(1. - du);
  half k = max(dot(n, l), half(0.)) / l.z * luce;
  half3 a2 = half3(normalize(float3(-l2.y * .9 - l2.x * .5, l2.x * .9 - l2.y * .5, 1.1)));
  half ak = max(dot(n, a2), half(0.)) / a2.z, sh = 0., cau = 0.;
  if (uOmV > 0. && S.x < 40. && S.x > -2.) {
    float4 w0, w1;
    float d1 = unione(p + l2 * (6. + uOmV * 14.), w0, w1), fuori = ss(-2., 1.5, S.x), c = (d1 + 9.) / 2.7;
    sh = half(ss(7., -13., d1) * fuori);
    cau = half(exp(-c * c) * ss(.45, 1., dot(normalize(S.yz + 1e-4), -l2)) * fuori);
  }
  half ov = half(uOmV);
  k *= half(1.) - half(.80) * sh * ov;
  half3 c = mix(B * rap * (half(.60) + half(.46) * ak), B, min(k, half(1.)));
  c += B * lu * (max(k - half(1.), half(0.)) * half(.62) * (half(1.) - sh) * (half(1.) - half(.75) * cal));
  c += mix(B, lu, half(.35)) * (cau * half(.95) * half(1. - du) * ov * ov);
#se LUOGO
  if (ma > 0.) { float w = D.z - z; c += half(.42 * ss(0., .003, w) * ss(.013, .006, w)) * min(k + half(.3), half(1.)); }
#fine
  c += lu * (mica * half(.30) * min(k, half(1.)) * (half(1.) - cal));
  c *= half(mix(1.04, .91, ss(.1, 1.6, length((p - uLc) / uLr))));
  c = mix(c, half(.78) + half(.22) * (half(1.) - exp(-(c - half(.78)) / half(.22))), step(half3(.78), c));
  return half4(pow(clamp(c, half3(0.), half3(1.)), half3(1. / 2.2)) + (gr.b - half(.5)) / half(255.), 1.);
}
"""
