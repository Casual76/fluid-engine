"""Regressioni di perf-glass e del riepilogo, senza dispositivi: python tools/qa/perf_glass_test.py."""

import csv
import importlib.util
import os
import shutil
import subprocess
import sys
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest


QA = Path(__file__).resolve().parent
def find_bash():
    if os.name != "nt":
        return shutil.which("bash")
    git = shutil.which("git")
    if git is not None:
        # Git Bash espone mingw64/bin/git.exe; PowerShell di solito cmd/git.exe.
        for root in Path(git).resolve().parents:
            bash = root / "bin" / "bash.exe"
            if bash.is_file():
                return bash
    raise FileNotFoundError("Git Bash non trovato. Serve Git for Windows nel PATH.")


SUMMARY = QA / "perf-summary.py"
spec = importlib.util.spec_from_file_location("perf_summary_fixture", SUMMARY)
fixture = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = fixture
spec.loader.exec_module(fixture)

BASH = find_bash()
SCENARIO = "menu-tasto"
# Sostituisce i confini con il dispositivo prima di eseguire il ciclo dello script.
FAKE_DRIVER = r"""
device_state() { printf 'resta_sveglio=1\n'; }
check_screen() { :; }
cool_down() { WAITED=0; THERMAL_BEFORE='0 29 290'; }
read_thermal() {
  if [ -f "$MOCK/riscaldato" ]; then
    rm "$MOCK/riscaldato"
    echo '0 40 290'
  else
    echo '0 29 290'
  fi
}
install_apk() { :; }
stop_background() { [ -z "$LOGCAT_PID" ] || wait "$LOGCAT_PID"; }
sleep() { :; }
fake_adb() { :; }  # usato solo dal lettore logcat in sottofondo
sh_dev() {
  case "$*" in
    "rm -f "*) printf 'shell %s\n' "$*" >> "$MOCK/cancellate" ;;
  esac
}
adb() {
  case "$*" in
    "shell perfetto "*)
      printf '%s\n' "${!#}" > "$MOCK/remota"
      echo 342 ;;
    "pull "*)
      case "$MOCK_PULL" in
        fallisce) echo parziale > "$3"; return 1 ;;
        vuoto) : > "$3" ;;
        passa) echo traccia > "$3" ;;
      esac ;;
    "shell rm "*) printf '%s\n' "$*" >> "$MOCK/cancellate" ;;
  esac
}
drive_measure() {
  echo corsa >> "$MOCK/pilota"
  if [ "$MOCK_HEAT" = 1 ] && [ "$(wc -l < "$MOCK/pilota")" -eq 1 ]; then
    touch "$MOCK/riscaldato"
  fi
}
dump() { printf 'Total frames rendered: 10\n50th percentile: 75ms\n' > "$2"; }
"""


class PerfGlassTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.out = self.root / "uscita"
        self.apk = self.root / "finto.apk"
        self.apk.touch()
        self.script = self.root / "perf-glass-fixture.sh"
        original = (QA / "perf-glass.sh").read_text(encoding="utf-8")
        marker = "# La sessione\n"
        setup, session = original.split(marker, 1)
        self.script.write_text(setup + FAKE_DRIVER + "\n" + marker + session, encoding="utf-8", newline="\n")
        self.env = dict(os.environ, ADB="fake_adb", MOCK=self.root.as_posix(),
                        MOCK_HEAT="0", MOCK_PULL="passa", PYTHONIOENCODING="utf-8")

    def capture(self, *flags, expected=0, tune=""):
        apk_spec = f"dopo={self.apk.as_posix()}"
        if tune:
            apk_spec += f",tune={tune}"
        result = subprocess.run(
            [BASH, self.script.as_posix(), "-s", "finto", "-o", self.out.as_posix(),
             "--apk", apk_spec, "--scenari", SCENARIO, "--giri", "1", *flags],
            env=self.env, capture_output=True, encoding="utf-8", errors="replace", timeout=240,
        )
        self.assertEqual(result.returncode, expected, result.stdout + result.stderr)
        return result.stdout + result.stderr

    def run_dir(self, suffix=""):
        return self.out / "corse" / f"1-{SCENARIO}-dopo{suffix}"

    def test_resume_keeps_existing_valid_retry(self):
        self.env["MOCK_HEAT"] = "1"
        self.capture()
        base, retry = self.run_dir(), self.run_dir("-t1")
        before = (base / "meta.txt").read_text(encoding="utf-8")
        self.assertIn("esito=calda", before)
        self.assertIn("esito=valida", (retry / "meta.txt").read_text(encoding="utf-8"))
        self.capture("--riprendi")
        self.assertEqual((self.root / "pilota").read_text().splitlines(), ["corsa", "corsa"])
        self.assertEqual((base / "meta.txt").read_text(encoding="utf-8"), before)

    def test_resume_rejects_rebuilt_apk_in_same_path(self):
        self.capture()
        header = self.out / "sessione.txt"
        meta = self.run_dir() / "meta.txt"
        old_header, old_meta = header.read_bytes(), meta.read_bytes()
        self.apk.write_bytes(b"nuovo apk finto")

        message = self.capture("--resume", expected=1)

        self.assertIn("identità", message)
        self.assertEqual(header.read_bytes(), old_header)
        self.assertEqual(meta.read_bytes(), old_meta)
        self.assertEqual((self.root / "pilota").read_text().splitlines(), ["corsa"])
        original_sha = sha256(b"").hexdigest().encode()
        self.assertIn(original_sha, old_header)
        self.assertIn(b"sha=" + original_sha, old_meta)

    def test_resume_rejects_changed_tune(self):
        self.capture()
        header = self.out / "sessione.txt"
        old_header = header.read_bytes()
        message = self.capture("--resume", tune="f727=barra", expected=1)
        self.assertIn("identità", message)
        self.assertEqual(header.read_bytes(), old_header)
        self.assertEqual((self.root / "pilota").read_text().splitlines(), ["corsa"])

    def test_summary_counts_the_first_valid_attempt_once(self):
        for suffix, ms, time in [("", 15, "2026-11-27 12:00:00"), ("-t1", 75, "2026-11-27 11:00:00")]:
            run = self.run_dir(suffix)
            run.mkdir(parents=True)
            (run / "meta.txt").write_text(
                f"giro=1\nscenario={SCENARIO}\napk=dopo\nesito=valida\nsondaggi=no\nfine={time}\n", encoding="utf-8",
            )
            (run / "fine.gfx").write_text(f"Total frames rendered: 10\n50th percentile: {ms}ms\n", encoding="utf-8")
        report = subprocess.check_output(
            [sys.executable, QA / "perf-summary.py", "sessione", self.out], env=self.env, encoding="utf-8",
        )
        self.assertIn("| p50 gfxinfo, ms (mediana) | 75 |", report)
        with (self.out / "corse.csv").open(encoding="utf-8", newline="") as stream:
            base, retry = list(csv.DictReader(stream))
        self.assertEqual((base["valida"], retry["valida"]), ("no", "si"))
        self.assertIn("duplicato", base["motivo"])

    def write_phase_run(self, label, ms, *, end="2026-11-27 12:00:00", suffix=""):
        run = self.out / "corse" / f"1-{SCENARIO}-{label}{suffix}"
        run.mkdir(parents=True)
        (run / "meta.txt").write_text(
            f"giro=1\nscenario={SCENARIO}\napk={label}\nesito=valida\nsondaggi=no\nfine={end}\n"
            "tema=chiaro\nformato=telefono\nprofilo=normale\navvio=caldo\n",
            encoding="utf-8",
        )
        start, period = 10_000_000_000, 8_333_333
        frames = [fixture._row(i + 1, start + i * period, ms) for i in range(6)]
        (run / "fine.gfx").write_text("\n".join([
            "Total frames rendered: 6", f"50th percentile: {ms}ms", "Window: app",
            "---PROFILEDATA---", fixture._HEADER, *frames, "---PROFILEDATA---",
        ]), encoding="utf-8")
        (run / "log.txt").write_text(
            f"SCENARIO INIZIO id={SCENARIO} ciclo=1/1 fase=apre t_ns={start}\n"
            f"SCENARIO POSA id={SCENARIO} ciclo=1/1 fase=apre t_ns={start + 10 * period}\n",
            encoding="utf-8",
        )
        return run.name

    def report(self, command, filename):
        args = [sys.executable, "-B", SUMMARY, command, self.out]
        if command == "fasi":
            args.extend(["--uscita", self.out])
        subprocess.run(args, env=self.env, check=True, capture_output=True, encoding="utf-8")
        with (self.out / filename).open(encoding="utf-8", newline="") as stream:
            return list(csv.DictReader(stream))

    def test_phases_keep_apks_separate_in_archived_headers(self):
        self.write_phase_run("prima", 15)
        self.write_phase_run("dopo", 40)
        header = self.out / "sessione.txt"
        for before_suffix in (" tune=-", ""):
            with self.subTest(before_suffix=before_suffix):
                header.write_text(
                    f"apk prima C:/con spazi/prima.apk dev.finto misure 1111111111111111{before_suffix}\n"
                    "apk dopo C:/con spazi/dopo.apk dev.finto misure 2222222222222222 tune=-\n",
                    encoding="utf-8",
                )
                groups = self.report("fasi", "gruppi.csv")
                self.assertCountEqual(
                    [(g["sha"], g["corse_previste"], g["app_n"]) for g in groups],
                    [("2222222222222222", "1", "6"), ("1111111111111111", "1", "6")],
                )
                self.assertEqual([g["tune"] for g in groups], ["-", "-"])

    def test_phases_separate_tunes_for_same_apk_and_mark_unknown_sha(self):
        for label in ("base", "variante", "sconosciuto"):
            self.write_phase_run(label, 15)
        sha = sha256(b"apk finto").hexdigest()
        (self.out / "sessione.txt").write_text(
            f"apk base apk-finto.apk dev.finto misure {sha} tune=-\n"
            f"apk variante con spazi.apk dev.finto misure {sha} tune=f727=barra+striscia\n"
            "apk sconosciuto .apk dev.finto misure incompleto tune=-\n",
            encoding="utf-8",
        )

        base, unknown, variant = self.report("fasi", "gruppi.csv")
        self.assertEqual((base["sha"], base["tune"]), (sha, "-"))
        self.assertEqual((variant["sha"], variant["tune"]), (sha, "f727=barra+striscia"))
        self.assertEqual(unknown["sha"], "")
        self.assertIn("metadati mancanti: sha", unknown["motivi_nv"])
        self.assertTrue(unknown["passo_p99_stato"].startswith("NV"))

    def test_phases_and_session_exclude_the_same_duplicate(self):
        late = self.write_phase_run("dopo", 40)
        early = self.write_phase_run("dopo", 15, end="2026-11-27 11:00:00", suffix="-t1")
        (self.out / "sessione.txt").write_text(
            "apk dopo dopo.apk dev.finto misure 2222222222222222\n", encoding="utf-8",
        )
        historical = {row["corsa"]: row for row in self.report("sessione", "corse.csv")}
        self.assertEqual(historical[early]["valida"], "si")
        self.assertIn("duplicato", historical[late]["motivo"])

        group, = self.report("fasi", "gruppi.csv")
        self.assertEqual(
            (group["corse_previste"], group["app_n"], float(group["app_max_ms"])), ("1", "6", 15.0),
        )
        with (self.out / "fasi.csv").open(encoding="utf-8", newline="") as stream:
            details = {row["corsa"]: row for row in csv.DictReader(stream)}
        self.assertIn(f"conservato {early}", details[late]["motivi_nv"])

    def test_failed_pull_preserves_remote_trace(self):
        self.env["MOCK_PULL"] = "fallisce"
        first = self.capture("--perfetto")
        remote = (self.root / "remota").read_text().strip()
        run = self.run_dir()
        meta = (run / "meta.txt").read_text(encoding="utf-8")
        self.assertIn(remote, first)
        self.assertIn(f"traccia_remota={remote}", meta)
        self.assertIn("traccia=NV", meta)
        self.assertIn("esito=valida", meta)  # i framestats restano disponibili
        self.assertFalse((self.root / "cancellate").exists())
        self.assertEqual(list(run.glob("*pftrace*")), [])
        self.capture("--perfetto", "--resume")
        self.assertFalse((self.root / "cancellate").exists())

    def test_empty_pull_preserves_remote_trace(self):
        self.env["MOCK_PULL"] = "vuoto"
        self.capture("--perfetto")
        run = self.run_dir()
        self.assertIn("traccia=NV", (run / "meta.txt").read_text(encoding="utf-8"))
        self.assertFalse((self.root / "cancellate").exists())
        self.assertEqual(list(run.glob("*pftrace*")), [])

    def test_successful_pull_moves_file_before_cleanup(self):
        self.capture("--perfetto")
        run = self.run_dir()
        remote = (self.root / "remota").read_text().strip()
        self.assertEqual((run / "trace.pftrace").read_text().strip(), "traccia")
        self.assertIn("traccia=ok", (run / "meta.txt").read_text(encoding="utf-8"))
        self.assertEqual((self.root / "cancellate").read_text().splitlines(), [f"shell rm -f {remote}"])


if __name__ == "__main__":
    unittest.main()
