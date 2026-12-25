#!/usr/bin/env bash
# ponte-tre-gocce.sh: quanto costa il raggio per coppia dei gruppi `restFused` (R40 · E2).
#
# Gocce fuse, una trascinata: 3, 5 e 8, ognuna col programma di prima («oggi») e con quello nuovo («a»), sullo stesso APK.
# I due bracci si alternano a ogni giro. Fra un braccio e l'altro cambia una proprieta' di sistema
# (`log.tag.FluidR40NoPairs`), che l'app legge all'avvio e che lo script rimette a posto alla fine.
#
# Uso (da Git Bash, dalla radice del repository, schermo sbloccato e nessuno streaming dello schermo acceso):
#   bash tools/qa/ponte-tre-gocce.sh -s R52X50DKRBW -o D:/fluid-engine-archivio/r40/ponte-tre-gocce/tablet \
#     [--apk <galleria-bench.apk>] [--giri 3] [--gocce "3 5 8"] [--pelle 35] [--pacchetto <nome>]
#
# Dura circa 25 secondi per misura: 18 misure con i valori di serie, circa 8 minuti piu' il raffreddamento.
# Alla fine stampa la tabella e la scrive in <cartella>/tabella.md. Per rifarla dai dati: --solo-tabella.
#
# Il tempo della GPU da solo inganna: con poco lavoro l'Adreno abbassa la frequenza. Si legge la frequenza ogni ~100 ms e la
# colonna che decide e' il lavoro, tempo per frequenza (milioni di cicli per fotogramma).
set -u
export MSYS_NO_PATHCONV=1

SERIAL="${ANDROID_SERIAL:-}"; OUT=""; APK=""; ROUNDS=3; DROPS="3 5 8"; SKIN=35; PKG=dev.antigravity.fluidglass.bench; TABLE=0
while [ $# -gt 0 ]; do
  case "$1" in
    -s) SERIAL="$2"; shift 2 ;;
    -o) OUT="$2"; shift 2 ;;
    --apk) APK="$2"; shift 2 ;;
    --giri) ROUNDS="$2"; shift 2 ;;
    --gocce) DROPS="$2"; shift 2 ;;
    --pelle) SKIN="$2"; shift 2 ;;
    --pacchetto) PKG="$2"; shift 2 ;;
    --solo-tabella) TABLE=1; shift ;;
    -h|--help) sed -n '2,19p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "opzione sconosciuta: $1" >&2; exit 1 ;;
  esac
done
[ -n "$OUT" ] || { echo "manca la cartella (-o)" >&2; exit 1; }
HERE="$(cd "$(dirname "$0")" && pwd)"
command -v cygpath > /dev/null 2>&1 && HERE="$(cygpath -m "$HERE")"
table() { python "$HERE/ponte_tre_gocce.py" "$OUT" | tee "$OUT/tabella.md"; }
if [ "$TABLE" = 1 ]; then table; exit; fi

ADB="${ADB:-adb}"
[ -x "${LOCALAPPDATA:-}/Android/Sdk/platform-tools/adb.exe" ] && ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
[ -n "$SERIAL" ] || { echo "manca il seriale (-s)" >&2; exit 1; }
dev() { "$ADB" -s "$SERIAL" "$@"; }
ask() { dev shell "$@" | tr -d '\r'; }
PROP=log.tag.FluidR40NoPairs
FREQ=/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq
ACT=dev.antigravity.fluidengine.sample.GalleryActivity

mkdir -p "$OUT"
[ "$(dev get-state 2>/dev/null | tr -d '\r')" = device ] || { echo "dispositivo $SERIAL non raggiungibile" >&2; exit 1; }
if ask dumpsys window policy | grep -Eq '^[[:space:]]*(showing=true|mIsShowing=true)|screenState=SCREEN_STATE_OFF'; then
  echo "schermo bloccato o spento: va sbloccato a mano" >&2; exit 3
fi
[ -z "$APK" ] || dev install --user 0 -r -t -d "$APK" || exit 1
ask pm path "$PKG" | grep -q '^package:' || { echo "manca $PKG: installarla o passare --apk" >&2; exit 1; }
# Qualunque cosa succeda, la proprieta' torna com'e' per tutti e la galleria si chiude.
finish() { ask setprop $PROP INFO; [ -n "${FG_APRI:-}" ] || ask am force-stop "$PKG"; }
trap finish EXIT

{ date '+%F %T'; ask getprop ro.product.model; ask wm size; ask wm density; ask dumpsys package "$PKG" | grep -E 'versionName|lastUpdateTime'
  echo "streaming dello schermo acceso: $(ask ps -A -o ARGS | grep -c '[s]crcpy')"; } | tee "$OUT/dispositivo.txt"

skin() { ask dumpsys thermalservice | grep -m1 -E 'mName=SKIN|mType=3' | sed -E 's/.*mValue=([0-9.]+).*/\1/'; }
cool() {
  local t n=0
  while [ $n -lt 45 ]; do
    t="$(skin)"; [ -n "$t" ] || return 0
    awk -v a="$t" -v b="$SKIN" 'BEGIN { exit !(a <= b) }' && return 0
    [ $n = 0 ] && echo "  pelle a $t gradi: aspetto $SKIN"
    sleep 20; n=$((n + 1))
  done
  echo "  ancora caldo dopo 15 minuti: misuro lo stesso" >&2
}

one() {
  local law="$1" drops="$2" round="$3" name level
  name="$OUT/$drops-$law-$round"
  [ "$law" = oggi ] && level=VERBOSE || level=INFO
  cool
  ask setprop $PROP $level
  dev logcat -c
  local extras=(--es gallery.page measure --es measure.scene physics --es measure.journey drops --es measure.pieces "$drops" --es measure.warmup 5 --es measure.runs 2)
  # Con FG_APRI l'app la apre quel comando («<comando> <pacchetto> <extra...>», per esempio agent-device): se non ci riesce ci si ferma.
  if [ -n "${FG_APRI:-}" ]; then $FG_APRI "$PKG" "${extras[@]}" || exit 1; else ask am start -S -W -n "$PKG/$ACT" "${extras[@]}" > /dev/null; fi
  # La frequenza si campiona sul dispositivo, con l'ora: ~200 letture, finche' dura la misura.
  dev shell "i=0; while [ \$i -lt 230 ]; do echo \$(cat /proc/uptime | cut -d' ' -f1) \$(cat $FREQ); i=\$((i+1)); sleep 0.1; done" \
    | tr -d '\r' > "$name.freq" &
  local sampler=$! n=0
  while [ $n -lt 60 ]; do
    dev logcat -d -s FluidMisure:I | tr -d '\r' > "$name.log"
    grep -q 'FluidMisure: FINE' "$name.log" && break
    sleep 1; n=$((n + 1))
  done
  # Che cosa si stava misurando: una misura strana si spiega guardandola.
  dev exec-out screencap -p > "$name.png"
  wait $sampler
  echo "pelle $(skin)" >> "$name.log"
  grep -o 'law=[^ ]* pairs=[^ ]*' "$name.log" | head -1 | sed "s/^/  $drops gocce, giro $round: /"
  grep -q "law=$law " "$name.log" || echo "  ATTENZIONE: la galleria non dice law=$law, questa misura non vale" >&2
}

for round in $(seq 1 "$ROUNDS"); do
  for drops in $DROPS; do
    if [ $((round % 2)) = 1 ]; then one oggi "$drops" "$round"; one a "$drops" "$round"; else one a "$drops" "$round"; one oggi "$drops" "$round"; fi
  done
done
table
