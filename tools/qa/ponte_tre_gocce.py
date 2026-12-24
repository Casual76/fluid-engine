"""La tabella di ponte-tre-gocce.sh: per ogni numero di gocce, il programma di prima («oggi») contro il raggio per coppia («a»).

Legge `<gocce>-<legge>-<giro>.log` (le righe RIS della pagina «Misure») e `.freq` (secondi e Hz della GPU, un campione per
riga). Ogni numero e' la mediana dei giri. «Lavoro» e' il tempo della GPU per la frequenza mediana, in milioni di cicli per
fotogramma: e' la colonna che decide, perche' con meno lavoro la GPU gira piu' piano e il tempo da solo inganna.
"""
import glob
import os
import re
import sys
from statistics import median


def read(path):
    text = open(path, encoding="utf-8", errors="replace").read()
    law = re.search(r"law=(\S+) pairs=(\S+)", text)
    rows = [line for line in text.splitlines() if "RIS " in line]
    pick = lambda name, stat: [float(m.group(1)) for r in rows if (m := re.search(rf"{name} [^|]*{stat}=([\d.]+)", r))]
    over = [float(m.group(1)) for r in rows if (m := re.search(r"over_pct=([\d.]+)", r))]
    frames = [int(m.group(1)) for r in rows if (m := re.search(r"frames=(\d+)", r))]
    if not rows or not law:
        return None
    hz = []
    freq = path[:-4] + ".freq"
    if os.path.exists(freq):
        for line in open(freq, encoding="utf-8", errors="replace"):
            part = line.split()
            if len(part) == 2 and part[1].isdigit():
                hz.append(int(part[1]) / 1e6)
    # I primi secondi sono avvio e attesa: la frequenza che conta e' quella delle finestre di misura.
    mhz = median(hz[len(hz) // 3:]) if len(hz) > 30 else float("nan")
    gpu = median(pick("gpu_ms", "p50"))
    return dict(law=law.group(1), pairs=law.group(2), gpu=gpu, gpu90=median(pick("gpu_ms", "p90")), total90=median(pick("total_ms", "p90")),
                render=median(pick("render_ms", "p50")), over=median(over), frames=min(frames), mhz=mhz, work=gpu * mhz / 1000)


def main(folder):
    runs = {}
    for path in sorted(glob.glob(os.path.join(folder, "*-*-*.log"))):
        drops, law, _ = os.path.basename(path)[:-4].split("-")
        run = read(path)
        if run is None or run["law"] != law:
            print(f"scartata {os.path.basename(path)}: incompleta o col programma sbagliato", file=sys.stderr)
            continue
        if law == "a" and run["pairs"] != "ok":
            print(f"ATTENZIONE {os.path.basename(path)}: programma a coppie {run['pairs']}", file=sys.stderr)
        runs.setdefault((int(drops), law), []).append(run)
    print("| Gocce | Programma | Giri | GPU p50 ms | GPU p90 ms | MHz | Lavoro (Mcicli) | RenderThread p50 ms | Totale p90 ms | Oltre il tempo % |")
    print("|---|---|---|---|---|---|---|---|---|---|")
    verdicts = []
    for drops in sorted({d for d, _ in runs}):
        for law in ("oggi", "a"):
            all_ = runs.get((drops, law), [])
            if not all_:
                continue
            m = {k: median(r[k] for r in all_) for k in ("gpu", "gpu90", "mhz", "work", "render", "total90", "over")}
            print(f"| {drops} | {law} | {len(all_)} | {m['gpu']:.2f} | {m['gpu90']:.2f} | {m['mhz']:.0f} | {m['work']:.2f} | {m['render']:.2f} "
                  f"| {m['total90']:.2f} | {m['over']:.1f} |")
        a, b = runs.get((drops, "oggi")), runs.get((drops, "a"))
        if a and b:
            was, now = median(r["work"] for r in a), median(r["work"] for r in b)
            pairs = [y["work"] - x["work"] for x, y in zip(a, b)]
            verdicts.append(f"- {drops} gocce: lavoro {100 * (now / was - 1):+.0f}%, piu' alto in {sum(p > 0 for p in pairs)} giri su {len(pairs)}")
    print("\n" + "\n".join(verdicts))


if __name__ == "__main__":
    main(sys.argv[1])
