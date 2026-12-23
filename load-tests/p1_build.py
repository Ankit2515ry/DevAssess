#!/usr/bin/env python3
"""P1.1 Build and test metrics: Maven verify, frontend tests and build, bundle size, lines of code.

  python3 load-tests/p1_build.py               runs ./mvnw verify itself, then the frontend
  python3 load-tests/p1_build.py --skip-maven  uses load-tests/out/p1-build/timing.json from an earlier run
"""
import gzip
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

import perflib

OUT = perflib.out_dir("p1-build")


def run_maven():
    start = time.time()
    with (OUT / "maven.log").open("w") as log:
        code = subprocess.run(["./mvnw", "verify"], cwd=perflib.ROOT, stdout=log, stderr=subprocess.STDOUT).returncode
    timing = {"exit": code, "start": start, "end": time.time()}
    perflib.write_json(OUT / "timing.json", timing)
    return timing


def junit_totals(start):
    """Sums the JUnit XML reports written by this build (newer than its start)."""
    totals = {}
    for kind in ("surefire", "failsafe"):
        t = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "seconds": 0.0, "suites": 0}
        for report in perflib.ROOT.glob(f"**/target/{kind}-reports/TEST-*.xml"):
            if "node_modules" in report.parts or report.stat().st_mtime < start:
                continue
            suite = ET.parse(report).getroot()
            t["suites"] += 1
            for key in ("tests", "failures", "errors", "skipped"):
                t[key] += int(suite.get(key, 0))
            t["seconds"] += float(suite.get("time", 0) or 0)
        t["seconds"] = round(t["seconds"], 1)
        totals["unit (surefire)" if kind == "surefire" else "integration (failsafe)"] = t
    return totals


def reactor_modules():
    text = (OUT / "maven.log").read_text(errors="replace")
    modules = re.findall(r"\[INFO\] (\S.*?) \.+ (SUCCESS|FAILURE|SKIPPED) \[\s*([\d:.]+ ?\w*)\]", text)
    return [{"module": m, "result": r, "time": t} for m, r, t in modules]


def frontend():
    folder = perflib.ROOT / "frontend"
    report = OUT / "vitest.json"
    start = time.time()
    test = subprocess.run(["npm", "test", "--", "--reporter=json", f"--outputFile={report}"], cwd=folder,
                          capture_output=True, text=True)
    test_seconds = time.time() - start
    start = time.time()
    build = subprocess.run(["npm", "run", "build"], cwd=folder, capture_output=True, text=True)
    build_seconds = time.time() - start
    (OUT / "vite-build.log").write_text(build.stdout + build.stderr)
    result = {"testExit": test.returncode, "testSeconds": round(test_seconds, 1),
              "buildExit": build.returncode, "buildSeconds": round(build_seconds, 1)}
    if report.exists():
        data = json.loads(report.read_text())
        result.update({k: data.get(k) for k in ("numTotalTests", "numPassedTests", "numFailedTests",
                                                "numPendingTests", "numTotalTestSuites")})
    assets = []
    for f in sorted((folder / "dist" / "assets").glob("*")):
        raw = f.read_bytes()
        assets.append({"file": f.name, "kb": round(len(raw) / 1024, 1),
                       "gzipKb": round(len(gzip.compress(raw, 6)) / 1024, 1)})
    code = [a for a in assets if a["file"].endswith((".js", ".css"))]
    # What the browser fetches for the first page: the files index.html names (script, stylesheet,
    # modulepreload). Everything else, such as the code editor, is loaded later by React.lazy.
    index = folder / "dist" / "index.html"
    named = set(re.findall(r'(?:src|href)="/assets/([^"]+\.(?:js|css))"', index.read_text())) if index.exists() else set()
    first = [a for a in code if a["file"] in named]
    result["bundle"] = {"files": len(assets), "jsCssKb": round(sum(a["kb"] for a in code), 1),
                        "jsCssGzipKb": round(sum(a["gzipKb"] for a in code), 1),
                        "firstLoad": {"files": first, "kb": round(sum(a["kb"] for a in first), 1),
                                      "gzipKb": round(sum(a["gzipKb"] for a in first), 1)},
                        "largest": sorted(code, key=lambda a: -a["kb"])[:5]}
    return result


def lines_of_code():
    files = perflib.sh("git ls-files").splitlines()

    def count(pred):
        n_files = n_lines = 0
        for name in files:
            if pred(name):
                path = perflib.ROOT / name
                if path.is_file():
                    n_files += 1
                    n_lines += path.read_bytes().count(b"\n")
        return {"files": n_files, "lines": n_lines}

    return {
        "javaMain": count(lambda f: f.endswith(".java") and "/src/test/" not in f and "/dev/challenges/" not in f
                          and not f.startswith("dev/challenges/")),
        "javaTest": count(lambda f: f.endswith(".java") and "/src/test/" in f and not f.startswith("dev/challenges/")),
        "frontendMain": count(lambda f: f.startswith("frontend/src/") and f.endswith((".ts", ".tsx"))
                              and ".test." not in f),
        "frontendTest": count(lambda f: f.startswith("frontend/src/") and ".test." in f),
        "sqlMigrations": count(lambda f: "/db/migration/" in f and f.endswith(".sql")),
        "challengeContent": count(lambda f: f.startswith("dev/challenges/")),
        "note": "physical lines, including blank lines and comments",
    }


def main():
    if "--skip-maven" in sys.argv:
        timing = json.loads((OUT / "timing.json").read_text())
    else:
        timing = run_maven()
    result = {
        "test": "P1.1 build and tests",
        "env": perflib.env_record(),
        "maven": {"command": "./mvnw verify", "exit": timing["exit"],
                  "wallMinutes": round((timing["end"] - timing["start"]) / 60, 2),
                  "tests": junit_totals(timing["start"]), "modules": reactor_modules()},
        "frontend": frontend(),
        "linesOfCode": lines_of_code(),
    }
    maven = result["maven"]
    maven["moduleCount"] = len(maven["modules"])
    maven["testsTotal"] = sum(t["tests"] for t in maven["tests"].values())
    maven["testsFailedOrErrored"] = sum(t["failures"] + t["errors"] for t in maven["tests"].values())
    path = perflib.write_json(perflib.RESULTS / "p1-1-build.json", result)
    f = result["frontend"]
    print(f"Maven: exit {timing['exit']}, {maven['wallMinutes']} min, {maven['moduleCount']} modules, "
          f"{maven['testsTotal']} tests, {maven['testsFailedOrErrored']} failed")
    for kind, t in maven["tests"].items():
        print(f"  {kind}: {t['tests']} tests in {t['suites']} classes, {t['skipped']} skipped")
    print(f"Frontend: {f.get('numTotalTests')} tests (exit {f['testExit']}), build exit {f['buildExit']} "
          f"in {f['buildSeconds']} s, JS+CSS {f['bundle']['jsCssKb']} KB ({f['bundle']['jsCssGzipKb']} KB gzip)")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
