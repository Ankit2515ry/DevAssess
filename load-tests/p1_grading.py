#!/usr/bin/env python3
"""P1.4 Grading engine per stack, without the platform: dev/challenge.sh grade on each reference solution
(the starter with the reference files copied over it, as the validation does).

  python3 load-tests/p1_grading.py [runs]        default 5 graded runs per challenge

The first call per challenge may run the full validation first (5 reference runs, each with its own
engine time printed by the CLI). Those engine times are kept; the wall times are kept only for calls
where the validation was already cached, so each one is a single grading (plus about 1 s CLI start).
"""
import re
import shutil
import subprocess
import sys
import time

import perflib

OUT = perflib.out_dir("p1-grading")
CHALLENGES = [("todo-api-validation", "java"), ("orders-n-plus-one", "java"), ("ticket-booking-race", "java"),
              ("library-loans", "python"), ("rate-limiter", "node")]
REFERENCE_RUN = re.compile(r"reference, run \d+ of \d+: (\d+) tests pass, ([\d.]+) s")


def main():
    runs = int(sys.argv[1]) if len(sys.argv) > 1 else 5
    if perflib.running_services():
        print("Note: services are running; for clean numbers stop them first (dev/services.sh stop).")
    results = {}
    stamp = time.strftime("%Y%m%d-%H%M%S")
    for slug, stack in CHALLENGES:
        # Like the validation: the starter first, then the reference files on top (they are only the changes)
        source = perflib.ROOT / f"dev/challenges/{slug}/stacks/{stack}"
        folder = OUT / f"work-{stamp}" / slug
        shutil.copytree(source / "starter", folder)
        shutil.copytree(source / "reference", folder, dirs_exist_ok=True)
        graded, engine, attempts = [], [], []
        for attempt in range(1, runs + 3):
            if len(graded) >= runs:
                break
            t0 = time.perf_counter()
            done = subprocess.run(["dev/challenge.sh", "grade", slug, str(folder)], cwd=perflib.ROOT,
                                  capture_output=True, text=True)
            seconds = round(time.perf_counter() - t0, 2)
            text = done.stdout + done.stderr
            (OUT / f"{slug}-{attempt}.log").write_text(text)
            validated = REFERENCE_RUN.findall(text)
            engine += [float(s) for _, s in validated]
            score = re.search(r"Score: (\S+) of (\S+)", text)
            outcome = re.search(r"Result: (\S+)", text)
            entry = {"attempt": attempt, "exit": done.returncode, "wallSeconds": seconds,
                     "validatedNow": bool(validated), "result": outcome.group(1) if outcome else None,
                     "score": f"{score.group(1)} of {score.group(2)}" if score else None}
            attempts.append(entry)
            if done.returncode == 0 and not validated and entry["result"] == "COMPLETED":
                graded.append(seconds)                # a failed build ends early and would look faster
            print(f"{slug} attempt {attempt}: {seconds} s, result {entry['result']}, score {entry['score']}"
                  + (f", validation ran ({len(validated)} reference runs)" if validated else ""))
        results[slug] = {"stack": stack, "attempts": attempts,
                         "gradeWallSeconds": perflib.summary(graded, 2),
                         "referenceEngineSeconds": perflib.summary(engine, 2)}
    by_stack = {}
    for slug, r in results.items():
        values = [a["wallSeconds"] for a in r["attempts"]
                  if a["exit"] == 0 and not a["validatedNow"] and a["result"] == "COMPLETED"]
        by_stack.setdefault(r["stack"], []).extend(values)
    result = {"test": "P1.4 grading engine per stack", "env": perflib.env_record(),
              "command": "dev/challenge.sh grade <slug> <starter + reference files>",
              "challenges": results,
              "byStack": {stack: perflib.summary(values, 2) for stack, values in by_stack.items()}}
    path = perflib.write_json(perflib.RESULTS / "p1-4-grading.json", result)
    for stack, s in result["byStack"].items():
        print(f"{stack}: grade wall time {s}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
