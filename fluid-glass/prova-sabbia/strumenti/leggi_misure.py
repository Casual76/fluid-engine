"""Che cosa dicono davvero i tempi del banco.

  python leggi_misure.py <sabbia-ORA.csv> <velocita.txt> <MHz massimi> [logcat.txt]     le corse normali
  python leggi_misure.py carico <sabbia-ORA-carico.csv> <velocita.txt> <MHz massimi>    la prova di carico

`GPU_DURATION` non e' il lavoro della scheda grafica: comprende anche l'attesa di un fotogramma fermo in coda, che puo' valere un periodo intero
(8,3 ms) e restare per secondi. Per questo la stessa scena da' 6 in un giro e 15 in un altro. Qui si danno due tetti, tutti e due riportati alla
velocita' massima, e si prende il piu' basso:

  coda   il livello piu' basso a cui la scena resta per un quarto di secondo con la velocita' ferma: li' in coda non c'era niente;
  ritmo  se escono tutti i fotogrammi, la scheda non puo' aver lavorato piu' di un periodo per ciascuno, alla velocita' media di quel caso.

Sono tetti, non misure: il lavoro vero sta sotto. Con due avvertenze:

- dove il lavoro cambia durante la scena (l'entrata e la raccolta) «coda» sceglie il momento piu' leggero, quindi li' vale solo «ritmo»;
- a velocita' bassa il riporto puo' restare corto: sul Tab S9 «7 luoghi» e «8 comando» danno il 13% meno del fondo della prova di carico.

La prova di carico NON si legge dalla colonna `lavoro_ms`. Quella sottrae due tempi come se la scheda andasse sempre al massimo e lavorasse senza
pause: sul Tab S9 invece sotto carico scende (fino a 475 MHz su 719), e i fotogrammi aspettano il battito dello schermo. Una differenza fra due tempi
cosi' puo' sbagliare del doppio, nei due versi. Qui ogni passo, con la velocita' letta in quel momento, da' due limiti per una scena:

  tetto  se tutto il tempo fosse lavoro:              passo * velocita' / volte
  fondo  se la scheda avesse aspettato un battito:    (passo - 8,33) * velocita' / volte

e si tiene il fondo piu' alto e il tetto piu' basso dei due passi. Se il fondo supera il tetto, per quella scena il modello non regge: la differenza
dice di quanto. «peggio» e' il tetto piu' alto dei due passi: il numero da usare quando il modello non regge. Il riporto alla velocita' massima e' una proporzione semplice, la memoria non la segue del tutto.

L'aggancio fra fotogrammi e velocita' usa le colonne `inizio` e `fine` del banco. Le corse piu' vecchie non le hanno: si usa il registro, dove la riga
di una scena esce 2,3 secondi DOPO il suo ultimo fotogramma.
"""
import collections, csv, datetime, re, sys
import numpy as np

ATTESA = 2.3
CAMBIANO = ("7 si entra", "8 si raccoglie")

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

def campioni(vel):
    V = np.array([[float(x) for x in l.split()] for l in open(vel) if len(l.split()) == 2]); V[:, 1] /= 1e6; return V

def carico(f, vel, massimo, battito=1000 / 120):
    V = campioni(vel); massimo = float(massimo)
    print("%-20s %-16s | %5s - %5s | %6s | %s" % ("giro", "caso", "fondo", "tetto", "peggio", "volte: passo, MHz medi (minimi-massimi)"))
    for r in csv.DictReader(open(f, encoding="utf-8"), delimiter=";"):
        L = []; note = []
        for k, p, a, b in ((r["volte"], r["passo_ms"], r["inizio_1"], r["fine_1"]), (r["volte_2"], r["passo_2_ms"], r["inizio_2"], r["fine_2"])):
            q = V[(V[:, 0] >= float(a)) & (V[:, 0] <= float(b)), 1]; k, p = int(k), float(p)
            if not len(q): sys.exit("nessuna velocita' per %s, %s" % (r["giro"], r["caso"]))
            v = q.mean() / massimo; L.append(((p - battito) * v / k, p * v / k)); note.append("%d: %.1f ms, %.0f (%.0f-%.0f)" % (k, p, q.mean(), q.min(), q.max()))
        fondo, tetto, peggio = max(x[0] for x in L), min(x[1] for x in L), max(x[1] for x in L)
        print("%-20s %-16s | %5.2f - %5.2f | %6.2f | %s%s" % (r["giro"].replace("carico ", ""), r["caso"], fondo, tetto, peggio, "   ".join(note), "   NON REGGE di %.2f" % (fondo - tetto) if fondo > tetto else ""))

def main(f, vel, massimo, registro=None):
    V = campioni(vel); massimo = float(massimo)
    tab = {(r["giro"], r["caso"]): r for r in tabella(f)}; foto = fotogrammi(f.replace(".csv", "-fotogrammi.csv")); o = scarto(tab.values(), foto, registro, V)
    print("%-22s %-16s %7s %6s | %6s %6s | %6s  %s" % ("giro", "caso", "grezza", "MHz", "coda", "ritmo", "TETTO", "persi"))
    for k, v in foto.items():
        v = v[v[:, 1] > 0]; t = v[:, 0] + o; w = (V[:, 0] >= t[0]) & (V[:, 0] <= t[-1])
        if t[0] < V[0, 0] or t[-1] > V[-1, 0] or not w.any(): continue
        i = np.clip(np.searchsorted(V[:, 0], t), 1, len(V) - 1); i = np.where(t - V[i - 1, 0] < V[i, 0] - t, i - 1, i); r = v[:, 1] * V[i, 1] / massimo; L = []
        for j in range(0, len(t) - 30, 10):
            q = V[(V[:, 0] > t[j] - .35) & (V[:, 0] < t[j + 29] + .2), 1]
            if len(q) and q.max() - q.min() < 5: L.append(np.median(r[j:j + 30]))
        coda = min(L) if L and not k[1].startswith(CAMBIANO) else np.inf; ritmo = V[w, 1].mean() / massimo * (t[-1] - t[0]) / (len(t) - 1) * 1000
        print("%-22s %-16s %7.1f %6.0f | %6.2f %6.2f | %6.2f  %s" % (k[0][:22], k[1], np.median(v[:, 1]), V[w, 1].mean(), coda, ritmo, min(coda, ritmo), tab.get(k, {}).get("saltati", "?")) + ("  in coda" if np.median(v[:, 1]) > 8 else "") + ("  CALORE stato %s" % c if (c := tab.get(k, {}).get("stato_dopo", "0")) != "0" else ""))

if __name__ == "__main__": carico(*sys.argv[2:]) if sys.argv[1] == "carico" else main(*sys.argv[1:])
