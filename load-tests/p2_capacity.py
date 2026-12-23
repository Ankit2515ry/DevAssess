#!/usr/bin/env python3
"""P2.1 and P2.2 API capacity through edge-gateway, with Gatling (open model, Poisson arrivals).

The general limit is 20 requests per second per user, and all requests come from one user, so first
restart edge-gateway with the limit raised (only for this test):
  dev/services.sh stop edge-gateway
  SPRING_APPLICATION_JSON='{"devassess":{"rate-limit":{"general":{"replenish":100000,"burst":200000}}}}' \\
      dev/services.sh start edge-gateway

  python3 load-tests/p2_capacity.py knee <workload> [rate ...]          60 s steps until the SLO breaks
  python3 load-tests/p2_capacity.py repeat <workload> <rate> [runs] [seconds]
workload: catalog, me, sessions or mix (half catalog, a quarter each of the others).
Gatling runs on CPUs 6 and 7 (taskset); its own CPU use is recorded to show it was not the bottleneck.
"""
import http.client
import json
import re
import subprocess
import sys
import time
from pathlib import Path

import perflib

OUT = perflib.out_dir("p2-capacity")
SLO_MS, MAX_ERROR_RATE = 200, 0.001
SERVICES = {"catalog": ("challenge-service", 8081, "/api/v1/challenges"),
            "me": ("identity-service", 9001, "/api/v1/me"),
            "sessions": ("assessment-service", 8082, "/api/v1/me/sessions")}
WORKLOADS = {"catalog": ["catalog"], "me": ["me"], "sessions": ["sessions"], "mix": ["catalog", "me", "sessions"]}
# Finer near 400-600 req/s, where the first catalog run broke (the gateway ran out of heap at 600).
DEFAULT_STEPS = [25, 50, 100, 200, 300, 400, 450, 500, 550, 600, 700, 800, 1000]


def not_actuator(labels):
    return not labels.get("uri", "").startswith("/actuator")


def gatling_pid():
    """The forked Gatling JVM (it has our -Xmx512m); not the Maven JVM that started it."""
    for pid in perflib.sh("pgrep -f gatling").split():
        try:
            cmdline = Path(f"/proc/{pid}/cmdline").read_bytes().replace(b"\0", b" ").decode()
        except OSError:
            continue
        if "-Xmx512m" in cmdline and "plexus" not in cmdline:
            return {"gatling": int(pid)}
    return {}


def check_raised_limit():
    """Stops the script unless the gateway runs with the raised limit (see the top of this script)."""
    probe = perflib.limit_probe()
    if probe.get(429):
        sys.exit("The gateway still has the normal limit (got 429). Restart edge-gateway with the raised "
                 "limit first; see the top of this script.")
    if probe.get(503):
        print(f"The probe got 503 {probe}: the circuit breaker opened, which is common just after a restart. "
              "Waiting 12 s for it to close.", flush=True)
        time.sleep(12)
    elif probe.get(200) != sum(probe.values()):
        sys.exit(f"The gateway did not answer as expected {probe}. Is it running, and are you signed in "
                 "(dev/api.sh login)?")


def rate_value(text):
    rate = float(text)
    return int(rate) if rate.is_integer() else rate


def warm_up(workload, rate, stamp):
    """60 s of load whose numbers are thrown away, so the JIT compiler has done its work before a step near
    the limit. A freshly started (cold) gateway broke at 450 req/s, which a warm one handled."""
    print(f"Warm-up: {rate}/s for 60 s (not recorded)")
    run_once(workload, rate, 5, 55, f"warmup-{workload}-{stamp}")
    time.sleep(5)


def answers(port, path, timeout=5):
    """HTTP status, or None if nothing answers within the timeout."""
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=timeout)
        conn.request("GET", path, headers={"Accept": "application/json"})
        status = conn.getresponse().status
        conn.close()
        return status
    except OSError:
        return None


def gateway_after():
    """After an overload the gateway can be left unable to serve (it ran out of heap in the 600/s catalog step),
    so every step records whether both of its ports still answer. The API path needs no sign-in to answer 401."""
    time.sleep(2)
    return {"health9080": answers(9080, "/actuator/health"), "api8080": answers(8080, "/api/v1/me")}


# Gatling 3.17 keeps its numbers only in the HTML report (js/stats.js is page code). index.html has one
# table row per group and request: <tr id=... data-parent=...>, the name, then cells col-2 ... col-14.
ROW = re.compile(r'<tr id="([^"]+)"(?: data-parent="([^"]*)")?\s*>(.*?)</tr>', re.S)
NAME = re.compile(r'class="ellipsed-name">([^<]*)<')
CELL = re.compile(r'<td class="value [^"]*col-(\d+)">([^<]*)</td>')
COLUMNS = {2: "count", 4: "ko", 7: "minMs", 8: "p50Ms", 9: "p75Ms", 10: "p95Ms", 11: "p99Ms", 12: "maxMs",
           13: "meanMs", 14: "stdDevMs"}


def number(text):
    text = text.strip().replace(",", "")
    return None if text in ("", "-") else float(text)


def parse_report(folder: Path, duration):
    """The 'measure' group (all measured requests) and each measured request. Gatling's own count/s is
    averaged over the whole run, settling included, so throughput here is completed requests / duration."""
    rows = []
    for row_id, parent, body in ROW.findall((folder / "index.html").read_text()):
        name = NAME.search(body)
        cells = {int(c): number(v) for c, v in CELL.findall(body)}
        stats = {key: cells.get(col) for col, key in COLUMNS.items()}
        stats["count"], stats["ko"] = int(stats["count"] or 0), int(stats["ko"] or 0)
        stats["errorRate"] = round(stats["ko"] / stats["count"], 5) if stats["count"] else None
        stats["rps"] = round(stats["count"] / duration, 1)
        rows.append((row_id, parent, name.group(1) if name else None, stats))
    def group(wanted):
        return next(((row_id, s) for row_id, parent, name, s in rows
                     if row_id.startswith("group_") and name == wanted), (None, None))

    measure, settle = group("measure"), group("settle")
    requests = {name: s for row_id, parent, name, s in rows if measure[0] and parent == measure[0]}
    return measure[1], requests, settle[1]


def breaker_delta(before, after, breakers):
    """Calls the gateway's circuit breakers saw during the run (successful, failed, ignored, refused while open)."""
    def diff(metric, **labels):
        return round(perflib.total(after, metric, **labels) - perflib.total(before, metric, **labels))
    return {b: {**{kind: diff("resilience4j_circuitbreaker_calls_seconds_count", name=b, kind=kind)
                   for kind in ("successful", "failed", "ignored")},
                "notPermitted": diff("resilience4j_circuitbreaker_not_permitted_calls_total", name=b)}
            for b in breakers}


def run_once(workload, rate, settle, duration, label):
    names = WORKLOADS[workload]
    before_gw = perflib.scrape(9080)
    before_svc = {n: perflib.scrape(SERVICES[n][1]) for n in names}
    log_path = OUT / f"{label}.log"
    command = ["taskset", "-c", "6,7", "./mvnw", "-B", "-f", "load-tests/gatling/pom.xml", "gatling:test",
               f"-Dworkload={workload}", f"-Drate={rate}", f"-Dsettle={settle}", f"-Dduration={duration}",
               f"-DcookieFile={perflib.RUN / 'session-cookie'}"]
    report, started = None, None
    with perflib.Sampler(OUT / f"{label}.csv", extra_pids=gatling_pid) as sampler, log_path.open("w") as log:
        t0 = time.time()
        process = subprocess.Popen(command, cwd=perflib.ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                   text=True)
        running = None
        for line in process.stdout:
            log.write(line)
            if running is None and "Running simulation" in line:
                running = time.time() - t0
            # Gatling prints progress every 5 s ("... 5s elapsed"); the first one dates the simulation start.
            elapsed = re.search(r"\s(\d+)s elapsed", line)
            if started is None and elapsed:
                started = time.time() - t0 - int(elapsed.group(1))
            found = re.search(r"file://(\S+)/index\.html", line)
            if found:
                report = Path(found.group(1))
        code = process.wait()
    after_gw = perflib.scrape(9080)
    after_svc = {n: perflib.scrape(SERVICES[n][1]) for n in names}
    if code != 0 or report is None:
        raise SystemExit(f"Gatling failed (exit {code}); see {log_path.relative_to(perflib.ROOT)}")
    started = started if started is not None else running
    overall, requests, settled = parse_report(report, duration)
    perflib.write_json(OUT / f"{label}-gateway-metrics.json", {"before": before_gw, "after": after_gw})
    window = ((started or 0) + settle, (started or 0) + settle + duration)
    resources = perflib.resource_summary(sampler.rows, *window)
    gat = resources.get("jvm:gatling", {})
    # A gateway that ran out of heap no longer answers, so after_gw is empty and its deltas would be nonsense.
    gateway_read = bool(before_gw and after_gw)
    server = {"edge-gateway": perflib.http_delta(before_gw, after_gw, not_actuator, method="GET")
              if gateway_read else None}
    for n in names:
        service, _, uri = SERVICES[n]
        server[service] = perflib.http_delta(before_svc[n], after_svc[n], method="GET", uri=uri)
    result = {
        "workload": workload, "offeredRate": rate, "settleSeconds": settle, "measureSeconds": duration,
        "measured": overall, "requests": requests, "server": server,
        # The settle phase is not measured, but its errors are kept: at 400/s the catalog's breaker opened
        # there for 10 s (4,079 answers 503) while the measured minute had none.
        "settle": {k: settled[k] for k in ("count", "ko", "errorRate")} if settled else None,
        "breakers": breaker_delta(before_gw, after_gw, [SERVICES[n][0] for n in names]) if gateway_read else None,
        "inFlightLittlesLaw": round(overall["rps"] * overall["meanMs"] / 1000, 2) if overall else None,
        "meetsSlo": bool(overall and overall["p95Ms"] <= SLO_MS and overall["errorRate"] <= MAX_ERROR_RATE),
        "generatorCpuAvg": gat.get("cpuAvg"), "generatorCpuMax": gat.get("cpuMax"),
        "generatorOk": gat.get("cpuAvg") is not None and gat["cpuAvg"] < 160,
        "resources": resources, "report": str(report.relative_to(perflib.ROOT)),
        "gatewayAfter": gateway_after(),
    }
    m = overall
    gateway_mean = server["edge-gateway"]["meanMs"] if server["edge-gateway"] else "unknown (no answer)"
    print(f"{label}: offered {rate}/s -> {m['rps']}/s, p50 {m['p50Ms']} p95 {m['p95Ms']} p99 {m['p99Ms']} "
          f"max {m['maxMs']} ms, errors {m['ko']}/{m['count']}, gateway mean {gateway_mean} ms, "
          f"Gatling CPU {gat.get('cpuAvg')} (limit 160){'' if result['meetsSlo'] else '  << SLO broken'}")
    if result["settle"] and result["settle"]["ko"]:
        print(f"  settle phase: {result['settle']['ko']} of {result['settle']['count']} failed; "
              f"breakers {result['breakers']}")
    if result["gatewayAfter"]["api8080"] is None:
        print("edge-gateway no longer answers on port 8080 (see dev/.run/edge-gateway.log). Restart it before "
              "the next test.")
    return result


def main():
    if len(sys.argv) < 3 or sys.argv[1] not in ("knee", "repeat") or sys.argv[2] not in WORKLOADS:
        sys.exit(__doc__)
    mode, workload = sys.argv[1], sys.argv[2]
    check_raised_limit()
    env = perflib.env_record()
    stamp = time.strftime("%Y%m%d-%H%M%S")
    if mode == "knee":
        steps = [rate_value(x) for x in sys.argv[3:]] or DEFAULT_STEPS
        if steps[0] > 100:
            warm_up(workload, min(200, steps[0] / 2), stamp)
        runs = []
        for rate in steps:
            runs.append(run_once(workload, rate, 15, 60, f"knee-{workload}-{int(rate)}-{stamp}"))
            if not runs[-1]["meetsSlo"]:
                break
            time.sleep(5)
        # Steps of earlier runs of this workload are kept unless this run measured the same rate again,
        # so a coarse run (25 ... 600) can be refined later (450 500 550) without losing it.
        path = perflib.RESULTS / f"p2-1-knee-{workload}.json"
        earlier = json.loads(path.read_text())["steps"] if path.exists() else []
        measured = {r["offeredRate"] for r in runs}
        steps_all = sorted([s for s in earlier if s["offeredRate"] not in measured] + runs,
                           key=lambda s: s["offeredRate"])
        failing = [s["offeredRate"] for s in steps_all if not s["meetsSlo"]]
        first_failing = min(failing) if failing else None
        passing = [s["offeredRate"] for s in steps_all
                   if s["meetsSlo"] and (first_failing is None or s["offeredRate"] < first_failing)]
        result = {"test": "P2.1 API capacity, step test", "env": env, "workload": workload, "sloMs": SLO_MS,
                  "maxErrorRate": MAX_ERROR_RATE, "steps": steps_all,
                  "kneeRate": max(passing) if passing else None, "firstFailingRate": first_failing}
        path = perflib.write_json(path, result)
        print(f"Highest step within the SLO: {result['kneeRate']}/s; first failing step: {result['firstFailingRate']}")
    else:
        rate = rate_value(sys.argv[3])
        count = int(sys.argv[4]) if len(sys.argv) > 4 else 3
        seconds = int(sys.argv[5]) if len(sys.argv) > 5 else 120
        warm_up(workload, min(200, rate / 2), stamp)
        runs = []
        for i in range(count):
            runs.append(run_once(workload, rate, 15, seconds, f"repeat-{workload}-{int(rate)}-{i + 1}-{stamp}"))
            time.sleep(5)
        keys = ("rps", "p50Ms", "p95Ms", "p99Ms", "maxMs", "errorRate")
        result = {"test": "P2.1 API capacity, repeated runs", "env": env, "workload": workload,
                  "offeredRate": rate, "runs": runs,
                  "median": {k: perflib.median([r["measured"][k] for r in runs]) for k in keys},
                  "spread": {k: [min(r["measured"][k] for r in runs), max(r["measured"][k] for r in runs)]
                             for k in keys},
                  "gatewayMeanMsMedian": perflib.median([r["server"]["edge-gateway"]["meanMs"] for r in runs
                                                         if r["server"]["edge-gateway"]]),
                  "serviceMeanMsMedian": {s: perflib.median([r["server"][s]["meanMs"] for r in runs])
                                          for s in runs[0]["server"] if s != "edge-gateway"}}
        path = perflib.write_json(perflib.RESULTS / f"p2-1-repeat-{workload}-{int(rate)}.json", result)
        print(f"Median of {count} runs: {result['median']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
