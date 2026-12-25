"""La sabbia sul PC, senza telefono e senza Gradle.

Prende gli shader da `world/SandShaders.kt`, li compila con Skia (lo stesso compilatore di Android) e li disegna in software con
gli ingressi che la pagina di riferimento dichiara per ogni scena. Serve a tre cose: sapere se gli shader compilano in tutte le
combinazioni, mettere la resa accanto alle immagini di riferimento, produrre le immagini per Android 12 e precedenti.

  python banco.py compila
  python banco.py immagini <alto|largo> [nomi...]
  python banco.py resa <valori.json> <uscita.png> <scena> [densita] [chiave=valore ...]     scala=0.75 altezza=3 ombre=5 rumore=1 pietre=0

Python: quello del banco del vetro (`tools/glassbench/requirements.txt`), piu' scipy.
"""
import itertools, json, math, os, re, sys
from pathlib import Path
import numpy as np
import skia

QUI = Path(__file__).resolve().parent
MONDO = QUI.parents[1] / "src/main/kotlin/dev/antigravity/fluidglass/world"
TESTI = {}
for f in ("SandShaders.kt",):
    for n, t in re.findall(r'const val (\w+) = """(.*?)"""', (MONDO / f).read_text(encoding="utf-8"), re.S):
        TESTI[n] = t
TIPI = {0: "NUDA", 1: "TITOLO", 2: "CIFRE", 3: "DUNA", 4: "LUOGO"}


def bandiere(tipi, fronte=False, traccia=False, onde=False, livelli=2):
    b = {TIPI[t] for t in tipi} | {"FRONTE" if fronte else "SOLA", "DUE" if livelli == 2 else "UNO"}
    if any(t < 3 for t in tipi): b.add("PIANA")
    if traccia: b.add("TRACCIA")
    if onde: b.add("ONDE")
    if b & {"TITOLO", "CIFRE", "TRACCIA", "LUOGO"}: b.add("SCRITTE")
    return b


def componi(testo, b, ombre=9):
    """Il gemello di SandProgram.compose."""
    out, pila = [], []
    for r in testo.split("\n"):
        if r.startswith("#se "): pila.append(r[4:].strip() in b)
        elif r == "#fine": pila.pop()
        elif all(pila): out.append(r)
    assert not pila
    return "\n".join(out).replace("@OMBRE@", str(ombre)).replace("@PASSO_OMBRA@", "%.4f" % (9 / ombre))


class Programma:
    def __init__(self, parte, b, ombre=9):
        self.src = componi(TESTI["SandCommonAgsl"] + TESTI[parte], b, ombre)
        self.e = skia.RuntimeEffect.MakeForShader(self.src)
        self.uni = [(t, n, int(k or 1)) for t, n, k in re.findall(r"(float[234]?) (\w+)(?:\[(\d+)\])?", ";".join(
            ("%s %s" % (t, n.strip())) for t, l in re.findall(r"^uniform (float[234]?) ([^;]+);", self.src, re.M) for n in l.split(",")))]
        assert [x[1] for x in self.uni] == [x.name for x in self.e.uniforms()]
        self.figli = [n.strip() for l in re.findall(r"^uniform shader ([^;]+);", self.src, re.M) for n in l.split(",")]

    def shader(self, v, figli):
        o = b""
        for t, n, k in self.uni:
            c = int(t[5:] or 1)  # SkRuntimeEffect non lascia vuoti fra un uniform e l'altro
            a = np.asarray(v[n], dtype=np.float32).ravel(); assert a.size == c * k, (n, a.size, c * k)
            o += a.tobytes()
        kids = skia.VectorRuntimeEffectChildPtr([skia.RuntimeEffectChildPtr(figli[n]) for n in self.figli])
        s = self.e.makeShader(skia.Data.MakeWithCopy(o), skia.SpanRuntimeEffectChildPtr(kids)); assert s
        return s


# --- le tabelle, gemelle di SandTables.kt
def _fract(x): return x - np.floor(x)
def _hash(x, y):
    qx, qy, qz = _fract(x * .1031), _fract(y * .1031), _fract(x * .1031)
    d = qx * (qy + 33.33) + qy * (qz + 33.33) + qz * (qx + 33.33)
    return _fract((qx + d + qy + d) * (qz + d))
def _fade(f): return f * f * f * (f * (f * 6 - 15) + 10)
def _vn(x, y, giro):
    i, j = np.floor(x), np.floor(y); u, v = _fade(x - i), _fade(y - j)
    h = lambda a, b: _hash(np.mod(a, giro[0]), np.mod(b, giro[1]))
    return (h(i, j) * (1 - u) + h(i + 1, j) * u) * (1 - v) + (h(i, j + 1) * (1 - u) + h(i + 1, j + 1) * u) * v
def _img(rgb):
    a = np.concatenate([np.clip(np.round(rgb * 255), 0, 255), np.full(rgb.shape[:2] + (1,), 255.)], -1).astype(np.uint8)
    return skia.Image.fromarray(a.copy(), skia.kRGBA_8888_ColorType)
def _sh(img, lin=True, rip=False):
    m = skia.TileMode.kRepeat if rip else skia.TileMode.kClamp
    return img.makeShader(m, m, skia.SamplingOptions(skia.FilterMode.kLinear if lin else skia.FilterMode.kNearest))

def rumore():
    g = np.arange(512) / 8.; x, y = np.meshgrid(g, g)
    return _sh(_img(np.stack([_vn(x + o, y + o, (64, 64)) for o in (0, 9, 4)], -1)), rip=True)

def grana(d, fumo=.42):
    """Pendenza della grana in rosso e verde (0,5 = piatto), chiaro-scuro e mica nel blu. Un pixel dello schermo, un punto."""
    N = 512; celle = max(1, round(1.3 * N / d)); f = celle / (N / d); e = .42
    a = np.arange(N) / d; x, y = np.meshgrid(a, a); v = lambda dx, dy: _vn((x + dx) * f, (y + dy) * f, (celle, celle))
    v0 = v(0, 0); r = np.random.default_rng(7); passo = max(1., d * .42); k = np.floor(np.arange(N) / passo).astype(int); m = k[-1] + 1
    caso = lambda: r.random((m, m))[np.ix_(k, k)]
    forza = min(1., max(.4, d * .6))
    gx = (v(e, 0) - v0) * .20 / e / .42 + (caso() - .5) * forza; gy = (v(0, e) - v0) * .20 / e / .42 + (caso() - .5) * forza
    b = caso() * 254 / 255.; b[caso() > .9978] = 1.
    return _sh(_img(np.stack([.5 + gx / 2, .5 + gy / 2, b], -1)), lin=False, rip=True)

def sedici(v, lo, span):
    q = np.round(np.clip((v - lo) / span, 0, 1) * 65535); hi = np.floor(q / 256)
    return hi / 255, (q - hi * 256) / 255

def distanza(disegna, w, h, u, morbido=1.):
    from scipy.ndimage import distance_transform_edt as edt, gaussian_filter as ga
    S = 4; s = skia.Surface(w * S, h * S); c = s.getCanvas(); c.clear(skia.ColorBLACK); c.scale(S / u, S / u); disegna(c)
    m = s.makeImageSnapshot().toarray()[..., 0] > 127
    f = (edt(~m) - edt(m)) / S; f = f.reshape(h, S, w, S).mean((1, 3)) * u
    for sg, da, al in ((3 / u, 8, 26), (7 / u, 26, 70)):
        t = np.clip((f - da) / (al - da), 0, 1); t = t * t * (3 - 2 * t); f = f * (1 - t) + ga(f, sg * morbido, mode="nearest") * t
    a, b = sedici(f, -64, 256); return _sh(_img(np.stack([a, b, a * 0], -1)))

def _path(p):
    out = skia.Path(); x = y = 0; 
    for c, a in re.findall(r"([MLHVQCZ])([^MLHVQCZ]*)", p):
        n = [float(v) for v in re.findall(r"-?[\d.]+", a)]
        if c == "Z": out.close(); continue
        if c == "H":
            for v in n: x = v; out.lineTo(x, y)
            continue
        if c == "V":
            for v in n: y = v; out.lineTo(x, y)
            continue
        k = {"M": 2, "L": 2, "Q": 4, "C": 6}[c]
        for i in range(0, len(n), k):
            q = n[i:i + k]
            if c == "M" and i == 0: out.moveTo(*q)
            elif c in "ML": out.lineTo(*q)
            elif c == "Q": out.quadTo(*q)
            else: out.cubicTo(*q)
            x, y = q[-2:]
    return out

BIANCO = skia.Paint(Color=skia.ColorWHITE, AntiAlias=True)
def cifra(i, C):
    q, o = C[str(i)], C["8"]; u = 260 / 286; k = 210 / (o["b"][3] - o["b"][1]); cx = (q["b"][0] + q["b"][2]) / 2; cy = (o["b"][1] + o["b"][3]) / 2
    def dis(c): c.translate(130, 160); c.scale(k, -k); c.translate(-cx, -cy); c.drawPath(_path(q["p"]), BIANCO)
    return distanza(dis, 286, 352, u, 1.3)
def larg(i, C): return (C[str(i)]["b"][2] - C[str(i)]["b"][0]) * 210 / (C["8"]["b"][3] - C["8"]["b"][1])


def _ss(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
def _rm(x, y, o=4):
    def v(x, y):
        h = lambda a, b: _fract(np.sin(a * 127.1 + b * 311.7) * 43758.5453)
        i, j = np.floor(x), np.floor(y); f, g = x - i, y - j; u, w = f * f * (3 - 2 * f), g * g * (3 - 2 * g)
        return (h(i, j) * (1 - u) + h(i + 1, j) * u) * (1 - w) + (h(i, j + 1) * (1 - u) + h(i + 1, j + 1) * u) * w
    s = t = 0; a = .5
    for _ in range(o): s = s + a * v(x, y); t += a; x, y, a = x * 2.03 + 7.1, y * 2.03 + 3.7, a * .5
    return s / t
def forma(nome, X, Y):
    if nome == "duna":
        Y = Y + .30 * X; v = (Y + 34 * np.sin(X * .0165 + .4) + 13 * np.sin(X * .037 + Y * .006 + 1.7)) / 168 + 40.32; i = np.floor(v); f = v - i
        s = np.where(f < .7, np.power(np.clip(f / .7, 0, 1), 1.7), np.power(np.clip(1 - (f - .7) / .3, 0, 1), 1.15)); return .06 + .9 * s * (.70 + .30 * np.sin(i * 2.4 + X * .011 + .8))
    if nome == "cratere":
        a = np.arctan2(Y, X); r = np.hypot(X, Y) * (1 + .05 * np.sin(a * 3 + .6) + .035 * np.sin(a * 5 + 2) + .05 * (_rm(X * .03 + 9, Y * .03) - .5)); R = 112
        g = _rm(np.cos(a) * 5.2 + 7, np.sin(a) * 5.2 + 3, 3) - .5; c = np.hypot(X - 20, Y + 16); l = .2 - .18 * _ss(R * .70, R * .2, r)
        dentro = np.maximum(l, .2 + .34 * np.power(np.maximum(0, 1 - c / 25), 1.3) - .02); riva = .2 + .8 * np.power(_ss(R * .68, R * 1.02, r), .8); u = (r - R) / R
        return np.where(r < R * .70, dentro, np.where(r < R, riva, .30 + .70 * np.exp(-u * 2.3) * (1 + g * .85 * _ss(0, .35, u)) + .10 * (_rm(X * .012 + 3, Y * .012, 3) - .5)))
    k = X * .8 - Y * .6; d = X * .60 + Y * .80 + 40 * np.sin(k * .0165 + .5) + 17 * np.sin(k * .041 + 1.9) + 20 * (_rm(X * .02 + 4, Y * .02 + 1) - .5)
    d = np.maximum(d, (62 - np.hypot(X + 58, (Y + 92) * 1.25) * 1.35) * .9)
    return np.where(d < 0, .3 + np.maximum(-.29, d / 420), .32 + .62 * _ss(0, 250, d) + .16 * _ss(0, 60, d) * (_rm(X * .018, Y * .018) - .25))
def rilievo(nome, tab):
    """L'altezza del luogo gia' ammorbidita (B-spline) al doppio della griglia della pagina; nel blu l'aiuto della passata 1."""
    from scipy.ndimage import map_coordinates
    w, h = (1205, 753) if tab else (360, 780); pas = 2.6 if tab else 1.7; m = 14; W, H = round((w + 2 * m) / pas), round((h + 2 * m) / pas); k = 1.55 if tab else 1; cy = h * (.45 if tab else .42)
    x, y = np.meshgrid((np.arange(W) + .5) * pas - m - w / 2, (np.arange(H) + .5) * pas - m - cy); z = np.clip(forma(nome, x / k, y / k), 0, 1)
    j, i = np.meshgrid((np.arange(2 * H) + .5) / 2 - .5, (np.arange(2 * W) + .5) / 2 - .5, indexing="ij"); f = map_coordinates(z, [j, i], order=3, prefilter=False, mode="nearest")
    dy, dx = np.gradient(f, (h + 2 * m) / (2 * H), (w + 2 * m) / (2 * W))
    aiuto = (dy + .2 * dx + .0006 >= 0) * 1. if nome == "duna" else np.sqrt(np.clip(np.hypot(dx, dy) / .08, 0, 1))
    a, b = sedici(f, 0, 1); return _sh(_img(np.stack([a, b, aiuto], -1))), (2 * W, 2 * H), w + 2 * m


def pacca(s):
    # uS2.y: la sabbia in cui si disegna col dito (SandLook.drawable). Nei valori della pagina e' l'unica coi solchi ogni 30 dp.
    l = s.get("luce", [-.67, -.74]); m = math.hypot(*l); g = s.get
    return dict(uS0=[g("tipo", 0), g("passo", 18), g("ang", -.3), g("onda", 1)], uS1=[g("base", 1), g("anello", 1), g("cresta", 1.5), g("prof", 10)],
                uS2=[g("lw", 8), int(g("passo", 18) == 30), g("el", .72), g("an", 50)], uS3=[l[0] / m, l[1] / m, g("punto", 0), g("calma", .3)], uS4=[g("za", 0), g("zl", 0), g("mare", 0), g("vivo", 0)])

_mem = {}
def una(k, f):
    if k not in _mem: _mem[k] = f()
    return _mem[k]

def rendi(v, d, altezza=2, ombre=9, livelli=2, pietre=True, cifre_json=None, titolo_json=None, luogo=None, senza_scritte=False):
    A, B, fr = v["A"], v.get("B") or v["A"], v.get("fr"); w, h = v["w"], v["h"]; W, Hh = round(w * d), round(h * d); tab = w > h
    A, B = dict(A), dict(B)
    if senza_scritte:
        for s in (A, B): s["tipo"] = 0 if s["tipo"] in (1, 2) else s["tipo"]
    tipi = {A["tipo"]} | ({B["tipo"]} if fr else set()); tr = bool(v["tratti"]) and 0 in tipi and pietre; on = bool(v["onde"])
    b = bandiere(tipi, bool(fr), tr, on, livelli); P1, P2 = Programma("SandHeightAgsl", b), Programma("SandLightAgsl", b, ombre)
    u = {k + "a": x for k, x in pacca(A).items()} | {k + "b": x for k, x in pacca(B).items()}
    for i in range(7): u[f"uCol{i}a"], u[f"uCol{i}b"] = A["col"][i], B["col"][i]
    alto = max(tipi) == 4; u["uGamma"] = [-16, 28 + max(A.get("za", 0), B.get("za", 0)) if alto else 72]
    sa = [q for q in v["sassi"] if pietre][:8]; u["uN"] = len(sa); p, q = np.zeros((8, 4)), np.zeros((8, 4))
    for i, s in enumerate(sa): p[i] = [s["x"], s["y"], s["w"] / 2, s["h"] / 2]; q[i] = [s["r"], s["b"], s["f"], s["anelli"]]
    # La pagina da' un raggio a ogni pezzo; gli shader ne vogliono uno per coppia: con al piu' due pezzi vicini e' lo stesso.
    k = np.zeros(28)
    for i, s in enumerate(sa): k[i * (i - 1) // 2:i * (i + 1) // 2] = s["b"]
    u["uP"], u["uQ"], u["uK"], u["uKm"], u["uVista"] = p, q, k, k.max(), 1e5
    if sa:
        x0, y0 = (p[:len(sa), :2] - p[:len(sa), 2:]).min(0); x1, y1 = (p[:len(sa), :2] + p[:len(sa), 2:]).max(0); u["uBox"] = [(x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2, (y1 - y0) / 2]
    else: u["uBox"] = [0] * 4
    u["uGiu"] = [0, 0]; u["uFr"] = fr or [0] * 4; u["uCalma"] = v.get("calma") or [1e5, 1]; u["uCalmaSu"] = v.get("calmaSu") or [-1e5, 1]; u["uDu"] = v.get("du") or [300, 60, .0145, 0]; u["uEl"] = v.get("ell") or [0, 0, 100, 100]
    on_ = np.zeros((6, 4)); 
    for i, o in enumerate(v["onde"][-6:]): on_[i] = o
    u["uOnde"] = on_; u["uPunto"] = v.get("punto") or [0, 0]; u["uLc"], u["uLr"], u["uOmV"], u["uFumo"] = v["lc"], v["lr"], v["ombra"] if pietre else 0, v.get("grana") or .42
    fg = dict(rumore=una("rumore", rumore), grana=una("grana%s" % d, lambda: grana(d)))
    if 1 in tipi:
        t = v["tit"]; R = t["R"]; uu = .8; T = json.load(open(titolo_json))
        def dis(c):
            for r in t["righe"]: c.save(); c.translate(r["x"], r["y"]); c.scale(r["px"] / 1000, r["px"] / 1000); c.drawPath(_path(T[r["t"]]["p"]), BIANCO); c.restore()
        fg["titoloT"] = distanza(dis, round(R[2] / uu), round(R[3] / uu), uu); u["uTR"], u["uTk"] = R, 1 / uu
    if 2 in tipi:
        C = json.load(open(cifre_json)); f = v["cifre"]; hh = f["h"] % 24; H0 = int(hh); H1 = (H0 + 1) % 24; t = float(_ss(.66, 1, hh - H0)); L = lambda a, b: larg(a, C) * (1 - t) + larg(b, C) * t
        a0, a1, b0, b1 = H0 // 10, H1 // 10, H0 % 10, H1 % 10; la, lb = L(a0, a1), L(b0, b1)
        for n, i in zip(("cifraA0", "cifraA1", "cifraB0", "cifraB1"), (a0, a1, b0, b1)): fg[n] = una("c%d" % i, lambda: cifra(i, C))
        u["uTc"], u["uScala"], u["uC"], tot = t, f["scala"], f["c"], (la + f["aria"] + lb) / 2; u["uDist"] = [tot - la / 2, tot - lb / 2]
    if 4 in tipi:
        S = A if A["tipo"] == 4 else B; s, zt, largo = una("ril%s%d" % (luogo, tab), lambda: rilievo(luogo, tab)); fg["rilievo"] = s; u["uZR"], u["uZT"], u["uZk"] = S["zr"], zt, .08 * largo / S["zr"][2]
    if tr:
        k = 1.5; s = skia.Surface(round(w * k), round(h * k)); c = s.getCanvas(); c.clear(skia.ColorBLACK); c.scale(k, k); g = 1.2 if tab else 1
        for lw, col in ((46, 0x55), (32, 0xAA), (17, 0xFF)):
            pt = skia.Paint(Color=skia.Color(col, col, col), AntiAlias=True, Style=skia.Paint.kStroke_Style, StrokeWidth=lw * g, StrokeCap=skia.Paint.kRound_Cap, StrokeJoin=skia.Paint.kRound_Join)
            for T in v["tratti"]:
                pa = skia.Path(); pa.moveTo(*T[0]); [pa.lineTo(*z) for z in T[1:]]; c.drawPath(pa, pt)
        fg["traccia"] = _sh(s.makeImageSnapshot()); u["uTraR"] = [0, 0, k, k]
    # passata 1: un margine di 20 dp attorno, cosi' le ombre ai bordi trovano la sabbia
    tx = altezza / d; mg = math.ceil(20 / tx); aw, ah = math.ceil(W / altezza) + 2 * mg, math.ceil(Hh / altezza) + 2 * mg
    u["uTex"], u["uOri"] = [tx, tx], [-mg * tx, -mg * tx]
    info = lambda a, b: skia.ImageInfo.Make(a, b, skia.kRGBA_8888_ColorType, skia.kPremul_AlphaType)
    s1 = skia.Surface.MakeRaster(info(aw, ah)); s1.getCanvas().drawPaint(skia.Paint(Shader=P1.shader(u, fg), BlendMode=skia.BlendMode.kSrc, Dither=False))
    fg["altezza"] = _sh(s1.makeImageSnapshot()); u["uLim"] = [.5, .5, aw - .5, ah - .5]; u["uPx"], u["uOriPx"], u["uSchermo"] = [1 / d, 1 / d], [0, 0], [0, 0]
    s2 = skia.Surface.MakeRaster(info(W, Hh)); s2.getCanvas().drawPaint(skia.Paint(Shader=P2.shader(u, fg), BlendMode=skia.BlendMode.kSrc, Dither=False))
    return s2.makeImageSnapshot()


# le immagini per Android 12 e precedenti: nome in assets/sabbia -> scena della pagina
PASSI = {"drop": "tocca", "shade": "ombra", "split": "stacca", "draw": "disegna", "throw": "lancia", "place": "scegli", "engine": "fine", "ore": "porta"}

def immagine(voci, nome, largo):
    from PIL import Image
    v = dict(voci[(PASSI.get(nome) or nome) + str(int(largo))]); v["tratti"] = []; v["onde"] = []
    if nome == "ore":  # una sabbia grigia: l'ora la colora l'app
        v["A"] = v["B"] = dict(v["A"], luce=[-.67, -.74], col=[[1, 1, 1], [0, 0, 0]] + [[.5] * 3] * 3 + [[0, 0, 0]] + [[1, 1, 1]])
    im = rendi(v, 904 / 1205 if largo else 1.5, pietre=False, senza_scritte=True, luogo=nome.split("-")[0])
    return Image.fromarray(im.toarray(colorType=skia.kRGBA_8888_ColorType)).convert("RGB")
if __name__ == "__main__":
    if sys.argv[1] == "compila":
        n = 0
        for tipi in [{t} for t in range(5)] + [set(c) for c in itertools.combinations(range(5), 2)] + [set(range(5))]:
            for fr, tr, on, li in itertools.product((0, 1), (0, 1), (0, 1), (1, 2)):
                for p in ("SandHeightAgsl", "SandLightAgsl"): Programma(p, bandiere(tipi, fr, tr, on, li), 9 if li == 2 else 5); n += 1
        print("compilati", n)
    elif sys.argv[1] == "immagini":
        # python banco.py immagini <alto|largo> [nomi...]
        voci = json.load(open(QUI / "valori-immagini.json")); largo = sys.argv[2] == "largo"; dove = QUI.parents[1] / "src/main/assets/sabbia"; dove.mkdir(parents=True, exist_ok=True)
        for n in sys.argv[3:] or list(PASSI) + ["%s-%s" % (l, o) for l in ("duna", "cratere", "costa") for o in ("mattino", "sera", "notte")]:
            f = dove / ("%s-%s.webp" % (n, sys.argv[2])); immagine(voci, n, largo).save(f, quality=72, method=6); print(f.name, f.stat().st_size // 1024, "KB")
    elif sys.argv[1] == "resa":
        _, _, val, out, nome, *r = sys.argv; d = float(r[0]) if r else 3.; op = dict(x.split("=") for x in r[1:]); v = json.load(open(val))[nome]; R = Path(val).parent
        k = float(op.get("scala", 1)); im = rendi(v, d * k, int(op.get("altezza", 2)), int(op.get("ombre", 9)), int(op.get("rumore", 2)), op.get("pietre", "1") == "1", R / "cifre.json", R / "titolo.json", re.sub(r"\d+$", "", nome))
        if k != 1:  # come sul dispositivo: calcolata piu' piccola, ingrandita dalla scheda grafica con una sfumatura lineare
            g = skia.Surface(round(v["w"] * d), round(v["h"] * d)); g.getCanvas().scale(1 / k, 1 / k)
            g.getCanvas().drawImage(im, 0, 0, skia.SamplingOptions(skia.FilterMode.kLinear)); im = g.makeImageSnapshot()
        im.save(out, skia.kPNG); print(nome, im.width(), im.height())
