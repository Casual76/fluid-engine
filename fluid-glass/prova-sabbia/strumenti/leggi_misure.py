"""Che cosa dicono davvero i tempi del banco.

  python leggi_misure.py <sabbia-ORA.csv> <velocita.txt> <MHz massimi> [logcat.txt]

`GPU_DURATION` non e' il lavoro della scheda grafica: comprende anche l'attesa di un fotogramma fermo in coda, che puo' valere un periodo intero
(8,3 ms) e restare per secondi. Per questo la stessa scena da' 6 in un giro e 15 in un altro. Qui si danno due tetti, tutti e due riportati alla
velocita' massima, e si prende il piu' basso:

  coda   il livello piu' basso a cui la scena resta per un quarto di secondo con la velocita' ferma: li' in coda non c'era niente;
  ritmo  se escono tutti i fotogrammi, la scheda non puo' aver lavorato piu' di un periodo per ciascuno, alla velocita' media di quel caso.

Sono tetti, non misure: il lavoro vero sta sotto, e lo dice solo la prova di carico (`sabbia-ORA-carico.csv`).

L'aggancio fra fotogrammi e velocita' usa le colonne `inizio` e `fine` del banco. Le corse piu' vecchie non le hanno: si usa il registro, dove la riga
di una scena esce 2,3 secondi DOPO il suo ultimo fotogramma.
"""
import collections, csv, datetime, re, sys
import numpy as np

ATTESA = 2.3

def tabella(f):
    r = [l.rstrip("\n").split(";") for l in open(f, encoding="utf-8") if ";" in l and l[0] != "#"]
    h = next(x for x in r if x[0] == "giro"); return [dict(zip(h, x)) for x in r if len(x) > 10 and x[0] != "giro"]

def fotogrammi(f):
    g = collections.OrderedDict()
    for r in csv.DictReader(open(f, encoding="utf-8"), delimiter=";"): g.setdefault((r["giro"], r["caso"]), []).append((int(r["vsync_ns"]) / 1e9, float(r["gpu_ms"])))
    return {k: np.array(v) for k, v in g.items()}

def scarto(tab, foto, registro, V):
    """Secondi da aggiungere al vsync per avere l'orologio della shell."""
    s = [float(r["fine"]) - foto[(r["giro"], r["caso"])][-1, 0] for r in tab if r.get("fine") and (r["giro"], r["caso"]) in foto]
    if s: return float(np.median(s))
    anno = datetime.datetime.fromtimestamp(V[0, 0]).year
    for l in open(registro, encoding="utf-8", errors="replace"):
        m = re.match(r"(\d\d)-(\d\d) (\d\d):(\d\d):(\d\d\.\d+).*SabbiaMisura: ([^;#]+);([^;]+);(?!NON)", l)
        if m and (m[6], m[7]) in foto:
            o = datetime.datetime(anno, *(int(m[i]) for i in range(1, 5))).timestamp() + float(m[5]) - foto[(m[6], m[7])][-1, 0] - ATTESA
            # il registro puo' tenere piu' corse: vale quella in cui le scene cadono dentro i campioni della velocita'
            if sum(V[0, 0] < v[0, 0] + o and v[-1, 0] + o < V[-1, 0] for v in foto.values()) >= max(3, .2 * len(foto)): s.append(o)
    if not s: sys.exit("nessun aggancio fra fotogrammi e velocita'")
    return float(np.median([x for x in s if x - min(s) < .5]))

def main(f, vel, massimo, registro=None):
    V = np.array([[float(x) for x in l.split()] for l in open(vel) if len(l.split()) == 2]); V[:, 1] /= 1e6; massimo = float(massimo)
    tab = {(r["giro"], r["caso"]): r for r in tabella(f)}; foto = fotogrammi(f.replace(".csv", "-fotogrammi.csv")); o = scarto(tab.values(), foto, registro, V)
    print("%-22s %-16s %7s %6s | %6s %6s | %6s  %s" % ("giro", "caso", "grezza", "MHz", "coda", "ritmo", "TETTO", "persi"))
    for k, v in foto.items():
        v = v[v[:, 1] > 0]; t = v[:, 0] + o; w = (V[:, 0] >= t[0]) & (V[:, 0] <= t[-1])
        if t[0] < V[0, 0] or t[-1] > V[-1, 0] or not w.any(): continue
        i = np.clip(np.searchsorted(V[:, 0], t), 1, len(V) - 1); i = np.where(t - V[i - 1, 0] < V[i, 0] - t, i - 1, i); r = v[:, 1] * V[i, 1] / massimo; L = []
        for j in range(0, len(t) - 30, 10):
            q = V[(V[:, 0] > t[j] - .35) & (V[:, 0] < t[j + 29] + .2), 1]
            if len(q) and q.max() - q.min() < 5: L.append(np.median(r[j:j + 30]))
        coda = min(L) if L else np.inf; ritmo = V[w, 1].mean() / massimo * (t[-1] - t[0]) / (len(t) - 1) * 1000
        print("%-22s %-16s %7.1f %6.0f | %6.2f %6.2f | %6.2f  %s" % (k[0][:22], k[1], np.median(v[:, 1]), V[w, 1].mean(), coda, ritmo, min(coda, ritmo), tab.get(k, {}).get("saltati", "?")))

if __name__ == "__main__": main(*sys.argv[1:])
