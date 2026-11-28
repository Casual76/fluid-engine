"""Regressioni di perf-glass e del riepilogo, senza dispositivi: python tools/qa/perf_glass_test.py."""

import csv
import os
from pathlib import Path
import shutil
import subprocess
import sys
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

    def capture(self, *flags):
        result = subprocess.run(
            [BASH, self.script.as_posix(), "-s", "finto", "-o", self.out.as_posix(),
             "--apk", f"dopo={self.apk.as_posix()}", "--scenari", SCENARIO, "--giri", "1", *flags],
            env=self.env, capture_output=True, encoding="utf-8", errors="replace", timeout=240,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        return result.stdout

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
