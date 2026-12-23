#!/usr/bin/env python3
"""P3.1 Session start from cold: practice session -> sandbox READY -> stream 'ready' -> first terminal output.

  python3 load-tests/p3_session_start.py [java_runs] [python_runs] [node_runs]     defaults: 10 5 5

Each session is ended, and its sandbox destroyed, before the next one starts. The design's SLO is
"usable within 25 s" for 95% of cold starts (08 §3); "usable" here = the first terminal output.
"""
import sys
import time

import perflib
import sessions

OUT = perflib.out_dir("p3-session-start")
SLO_SECONDS = 25


def main():
    plan = {"java": int(sys.argv[1]) if len(sys.argv) > 1 else 10,
            "python": int(sys.argv[2]) if len(sys.argv) > 2 else 5,
            "node": int(sys.argv[3]) if len(sys.argv) > 3 else 5}
    api = perflib.Api()
    busy = sessions.open_sessions(api)
    if busy:
        sys.exit("Open sessions hold the sandbox; end them first in the web page: "
                 + ", ".join(f"{s['challengeSlug']} ({s['status']})" for s in busy))
    runs = []
    with perflib.Sampler(OUT / "resources.csv") as sampler:
        for stack, count in plan.items():
            for run in range(1, count + 1):
                session, t0, created = sessions.start_practice(api, stack)
                sid = session["id"]
                entry = {"stack": stack, "run": run, "createdSeconds": round(created, 3), "states": {}}
                try:
                    states, final = sessions.wait_ready(api, sid, t0)
                    entry.update(states=states, final=final)
                    if final == "READY":
                        ws, stream = sessions.open_stream(api, sid)
                        entry["streamReadySeconds"] = round(time.perf_counter() - t0, 3)
                        entry["stream"] = stream
                        opened = time.perf_counter()
                        first = sessions.open_terminal(ws)        # seconds from term.open to the first output
                        entry["firstTerminalOutputSeconds"] = round(opened - t0 + first, 3) if first else None
                        ws.close()
                except Exception as error:                # keep the run as failed, still end the session
                    entry["error"] = repr(error)[:300]
                finally:
                    entry["end"] = sessions.end_session(api, sid)
                runs.append(entry)
                print(f"{stack} run {run}: READY after {entry['states'].get('READY')} s, terminal output after "
                      f"{entry.get('firstTerminalOutputSeconds')} s (states {entry['states']}); "
                      f"ended in {entry['end']['seconds']} s"
                      f"{'' if entry['end']['status'] == 204 and entry['end']['attempts'] == 1 else ' (end answered ' + entry['end']['answer'] + ' after ' + str(entry['end']['attempts']) + ' tries)'}"
                      f"{'; error ' + entry['error'] if 'error' in entry else ''}")
                time.sleep(3)
    by_stack = {}
    for stack in plan:
        ok = [r for r in runs if r["stack"] == stack and r.get("firstTerminalOutputSeconds")]
        usable = [r["firstTerminalOutputSeconds"] for r in ok]
        by_stack[stack] = {
            "runs": len([r for r in runs if r["stack"] == stack]), "succeeded": len(ok),
            "readySeconds": perflib.summary([r["states"]["READY"] for r in ok], 2),
            "usableSeconds": perflib.summary(usable, 2),
            "withinSlo": round(sum(1 for u in usable if u <= SLO_SECONDS) / len(usable), 3) if usable else None,
        }
    result = {"test": "P3.1 session start (cold)", "env": perflib.env_record(), "sloSeconds": SLO_SECONDS,
              "byStack": by_stack, "runs": runs, "resources": perflib.resource_summary(sampler.rows)}
    path = perflib.write_json(perflib.RESULTS / "p3-1-session-start.json", result)
    for stack, s in by_stack.items():
        print(f"{stack}: usable {s['usableSeconds']}, within {SLO_SECONDS} s: {s['withinSlo']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
