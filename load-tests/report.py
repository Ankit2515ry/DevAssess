#!/usr/bin/env python3
"""Writes docs/performance/RESULTS.md from the JSON files in docs/performance/results/.

  python3 load-tests/report.py

Every number in RESULTS.md comes from a results file; nothing is typed by hand.
"""
import json

import perflib

OUT = perflib.ROOT / "docs" / "performance" / "RESULTS.md"


def load(name):
    path = perflib.RESULTS / name
    return json.loads(path.read_text()) if path.exists() else None


def table(header, rows):
    lines = ["| " + " | ".join(header) + " |", "|" + "---|" * len(header)]
    lines += ["| " + " | ".join("" if v is None else str(v) for v in row) + " |" for row in rows]
    return "\n".join(lines)


def pct(summary, *keys):
    return " / ".join(str(summary.get(k, "")) for k in keys) if summary else ""


def section_env(lines):
    data = load("p1-3-idle.json") or load("p1-1-build.json")
    if not data:
        return
    e = data["env"]
    lines += ["## Environment", "", table(["Item", "Value"], [
        ["CPU", f"{e['cpuModel']}, {e['logicalCpus']} logical CPUs in WSL2"],
        ["Memory", f"{e['memTotalGiB']} GiB, swap {e['swapTotalGiB']} GiB"],
        ["GPU", e["gpu"]], ["OS", f"{e['os']}, kernel {e['kernel']}"],
        ["Java / Docker / Python", f"{e['java']} / {e['docker']} / {e['python']}"],
        ["Service JVMs", e["serviceJvmFlags"]], ["Commit", e["gitCommit"]]]), ""]


def section_p1(lines):
    b = load("p1-1-build.json")
    if b:
        m, f, loc = b["maven"], b["frontend"], b["linesOfCode"]
        t = m["tests"]
        lines += ["## P1.1 Build and tests", "", table(["Measure", "Value"], [
            ["`./mvnw verify`", f"exit {m['exit']}, {m['wallMinutes']} min, {m['moduleCount']} modules"],
            ["Unit tests (Surefire)", f"{t['unit (surefire)']['tests']} in {t['unit (surefire)']['suites']} classes"],
            ["Integration tests (Failsafe, Testcontainers)",
             f"{t['integration (failsafe)']['tests']} in {t['integration (failsafe)']['suites']} classes"],
            ["Failed or errored", m["testsFailedOrErrored"]],
            ["Frontend tests (Vitest)", f"{f.get('numTotalTests')} (exit {f['testExit']})"],
            ["Frontend production build", f"{f['buildSeconds']} s; all JS+CSS {f['bundle']['jsCssKb']} KiB "
                                          f"({f['bundle']['jsCssGzipKb']} KiB gzip), mostly the code editor"],
            *([["First page load (files index.html names)",
                f"{f['bundle']['firstLoad']['kb']} KiB ({f['bundle']['firstLoad']['gzipKb']} KiB gzip) in "
                f"{len(f['bundle']['firstLoad']['files'])} files; the code editor loads later (React.lazy)"]]
              if f['bundle'].get('firstLoad') else []),
            ["Java lines (main / test)", f"{loc['javaMain']['lines']} in {loc['javaMain']['files']} files / "
                                         f"{loc['javaTest']['lines']} in {loc['javaTest']['files']} files"],
            ["TypeScript lines (main / test)", f"{loc['frontendMain']['lines']} / {loc['frontendTest']['lines']}"]]), ""]
    c = load("p1-2-startup-containers.json")
    p = load("p1-2-startup-platform.json")
    s = load("p1-2-startup-single.json")
    if c or p:
        lines += ["## P1.2 Startup", ""]
        if c:
            lines += [f"Infrastructure (6 containers, `up -d --wait`): {pct(c['summary'], 'min', 'p50', 'max')} s "
                      f"(min / median / max of {c['summary']['n']}).", ""]
        if p:
            lines += [f"Whole platform (12 services, `dev/services.sh start`): {pct(p['summary'], 'min', 'p50', 'max')} s "
                      f"to all healthy (min / median / max of {p['summary']['n']}); machine CPU peak "
                      f"{max(r['machineCpuMax'] for r in p['runs'])} of 800.", ""]
            rows = []
            for name, together in p["springStartedInByService"].items():
                alone = s["summary"][name]["springStartedIn"] if s else {}
                healthy = s["summary"][name]["healthyAfter"] if s else {}
                rows.append([name, together.get("p50"), alone.get("p50"), healthy.get("p50"),
                             round(together["p50"] / alone["p50"], 1) if alone.get("p50") and together.get("p50") else None])
            lines += [table(["Service", "Spring start, all together (s, median)", "Spring start, alone (s, median)",
                             "Healthy after, alone (s, median)", "Slower together"], rows), ""]
    i = load("p1-3-idle.json")
    if i:
        rows = [[n, v["memAvgMb"], v["cpuAvg"]] for n, v in sorted(i["jvms"].items(), key=lambda kv: -kv[1]["memAvgMb"])]
        rows += [[n, v["memAvgMb"], v["cpuAvg"]] for n, v in sorted(i["containers"].items(), key=lambda kv: -kv[1]["memAvgMb"])]
        lines += ["## P1.3 Idle footprint", "",
                  f"{len(i['jvms'])} JVMs: {i['jvmRssTotalMb']} MB RSS together; {len(i['containers'])} containers: "
                  f"{i['containerMemTotalMb']} MB. Machine: {i['machine']['memAvgMb']} MB in use, CPU "
                  f"{i['machine']['cpuAvg']} (100 = one CPU), measured for {i['measureSeconds']} s after "
                  f"{i['settleSeconds']} s of settling.", "",
                  table(["Process", "Memory (MB, average)", "CPU (100 = one CPU, average)"], rows), ""]
    g = load("p1-4-grading.json")
    if g:
        rows = [[slug, r["stack"], r["gradeWallSeconds"].get("n"), pct(r["gradeWallSeconds"], "min", "p50", "max"),
                 r["attempts"][-1]["score"]] for slug, r in g["challenges"].items()]
        lines += ["## P1.4 Grading engine (no platform)", "",
                  "`dev/challenge.sh grade` on the starter plus the reference files; wall time includes about 1 s "
                  "for the CLI's JVM to start.", "",
                  table(["Challenge", "Stack", "Runs", "Seconds (min / median / max)", "Score"], rows), ""]
    o = load("p1-5-ollama.json")
    if o:
        rows = [[name, w["promptTokens"].get("p50"), w["outputTokens"].get("p50"),
                 pct(w["clientFirstTextMs"], "p50", "p95"), pct(w["clientTotalMs"], "p50", "p95"),
                 w["outputTokensPerSecond"].get("p50")] for name, w in o["warm"].items()]
        m = o["loadedModels"][0] if o["loadedModels"] else {}
        lines += ["## P1.5 The tutor's model alone", "",
                  f"Ollama {o['ollamaVersion']}, {o['model']}, {o['settings']}. Loaded size {m.get('sizeMb')} MB, "
                  f"{m.get('vramMb')} MB of it in GPU memory ({m.get('gpuShare')}); GPU memory peak "
                  f"{o['gpuMemoryPeakMb']} MB. Cold first question: model load {o['cold']['loadMs']} ms, first text "
                  f"after {o['cold']['clientFirstTextMs']} ms.", "",
                  table(["Prompt (10 runs each)", "Prompt tokens", "Output tokens", "First text ms (p50 / p95)",
                         "Total ms (p50 / p95)", "Output tokens/s (median)"], rows), ""]
    l = load("p1-6-signin-limiter.json")
    if l:
        lines += ["## P1.6 Sign-in limit", "",
                  f"40 requests without a cookie: " + ", ".join(f"{c} × {n}" for c, n in l['statuses'].items()) + f"; first 429 at request {l['first429AtRequest']} "
                  f"(expected {l['expectedFirst429']}). Redirect ms (p50 / max): {pct(l['redirectMs'], 'p50', 'max')}; "
                  f"429 ms (p50 / max): {pct(l['rejectedMs'], 'p50', 'max')}.", ""]


def settle_errors(run):
    settle = run.get("settle")
    return f"{settle['ko']}/{settle['count']}" if settle else "–"


def breaker_trouble(run):
    breakers = run.get("breakers")
    if not breakers:
        return "–"
    return f"{sum(b['failed'] for b in breakers.values())} / {sum(b['notPermitted'] for b in breakers.values())}"


def alive_after(run):
    after = run.get("gatewayAfter")
    if not after:
        return "–"
    return "yes" if after.get("api8080") is not None and after.get("health9080") == 200 else "**no**"


def section_p2(lines):
    knees = sorted(perflib.RESULTS.glob("p2-1-knee-*.json"))
    if knees:
        lines += ["## P2.1 API capacity (Gatling, open model, 60 s per step)", ""]
        for path in knees:
            k = json.loads(path.read_text())
            rows = [[r["offeredRate"], r["measured"]["rps"], r["measured"]["p50Ms"], r["measured"]["p95Ms"],
                     r["measured"]["p99Ms"], r["measured"]["maxMs"], f"{r['measured']['ko']}/{r['measured']['count']}",
                     settle_errors(r), breaker_trouble(r),
                     r["server"]["edge-gateway"]["meanMs"] if r["server"]["edge-gateway"] else "–",
                     r["inFlightLittlesLaw"], r["generatorCpuAvg"], alive_after(r),
                     "yes" if r["meetsSlo"] else "no"] for r in k["steps"]]
            lines += [f"### {k['workload']}: highest step within the SLO = {k['kneeRate']} req/s", "",
                      table(["Offered req/s", "Achieved req/s", "p50 ms", "p95 ms", "p99 ms", "max ms",
                             "Errors (measured minute)", "Errors (15 s settle)", "Breaker failed / refused",
                             "Gateway mean ms (server, whole run)", "In flight", "Gatling CPU",
                             "Gateway answers after", "Meets SLO"], rows), "",
                      "Gatling's numbers cover the measured minute; the server's cover the whole run, settle "
                      "included. \"Gateway answers after\": both of its ports still answered 2 s after the step "
                      "(– = not recorded for that step).", ""]
    for path in sorted(perflib.RESULTS.glob("p2-1-repeat-*.json")):
        r = json.loads(path.read_text())
        rows = [[i + 1, x["measured"]["rps"], x["measured"]["p50Ms"], x["measured"]["p95Ms"], x["measured"]["p99Ms"],
                 x["measured"]["maxMs"], x["measured"]["errorRate"], x["server"]["edge-gateway"]["meanMs"],
                 x["generatorCpuAvg"]] for i, x in enumerate(r["runs"])]
        lines += [f"### Repeated: {r['workload']} at {r['offeredRate']} req/s", "",
                  table(["Run", "req/s", "p50 ms", "p95 ms", "p99 ms", "max ms", "Error rate", "Gateway mean ms",
                         "Gatling CPU"], rows), "",
                  f"Median: {r['median']}. Server averages (median of runs): gateway {r['gatewayMeanMsMedian']} ms, "
                  f"services {r['serviceMeanMsMedian']}.", ""]
    lim = load("p2-3-limiter.json")
    if lim:
        lines += ["## P2.3 Per-user rate limit", "",
                  f"{lim['offeredRate']} req/s for {lim['seconds']} s from one user: {lim['statuses']}. Accepted "
                  f"{lim['acceptedTotal']} (at most {lim['theoreticalMaxAccepted']} allowed); first second "
                  f"{lim['acceptedFirstSecond']}, then {lim['acceptedPerSecondSteady']} per second. 200 ms "
                  f"(p50 / p95): {pct(lim['acceptedMs'], 'p50', 'p95')}; 429 ms (p50 / p95): "
                  f"{pct(lim['rejectedMs'], 'p50', 'p95')}.", ""]
    br = load("p2-4-breaker.json")
    if br:
        lines += ["## P2.4 Circuit breaker", "",
                  f"{br['offeredRate']} req/s for {br['seconds']} s; challenge-service stopped and started again. "
                  f"Statuses: {br['statuses']}. Marks (s): {br['marks']}. Breaker states: {br['breakerStates']}.", "",
                  table(["Measure", "Value"], [
                      ["First error after the stop (s)", br["firstErrorAfterStopSeconds"]],
                      ["Breaker open after the stop (s)", br["breakerOpenedAfterStopSeconds"]],
                      ["Failed calls before it opened", br["failedCallsBeforeOpen"]],
                      ["503 while open, ms (p50 / p95 / max)", pct(br["fallbackWhileOpenMs"], "p50", "p95", "max")],
                      ["Start command to healthy (s)", br["startToHealthySeconds"]],
                      ["Healthy to first 200 (s)", br["healthyToFirstOkSeconds"]],
                      ["200 before the stop, ms (p50 / p95)", pct(br["beforeStopMs"], "p50", "p95")]]), ""]


def section_p3(lines):
    s = load("p3-1-session-start.json")
    if s:
        rows = [[st, v["succeeded"], pct(v["readySeconds"], "p50", "p95", "max"),
                 pct(v["usableSeconds"], "p50", "p95", "max"), v["withinSlo"]] for st, v in s["byStack"].items()]
        lines += ["## P3.1 Session start (cold)", "",
                  table(["Stack", "Runs", "Sandbox READY s (p50 / p95 / max)", "Terminal output s (p50 / p95 / max)",
                         f"Within {s['sloSeconds']} s"], rows), ""]
    terms = sorted(perflib.RESULTS.glob("p3-2-terminal-*.json"))
    if terms:
        rows = []
        for path in terms:
            t = json.loads(path.read_text())
            rows.append([t["label"], "ping (stream-gateway)", pct(t["pingMs"], "p50", "p95", "p99", "max"),
                         t["pingUnderSlo"], t["pingMs"]["n"]])
            rows.append([t["label"], "keystroke echo (sandbox shell)", pct(t["echoMs"], "p50", "p95", "p99", "max"),
                         t["echoUnderSlo"], t["echoMs"]["n"]])
        lines += ["## P3.2 Terminal round trip", "",
                  table(["Condition", "Round trip", "ms (p50 / p95 / p99 / max)", "Share under 100 ms", "Samples"], rows), ""]
    v = load("p3-3-visible-tests.json")
    if v:
        rows = [[st, pct(x.get("seconds", {}), "n", "p50", "p95", "max")] for st, x in v["byStack"].items()]
        lines += ["## P3.3 Visible tests", "", table(["Stack", "Runs / p50 / p95 / max (s)"], rows), ""]
    sub = load("p3-4-submission.json")
    if sub:
        lines += ["## P3.4 Submission end to end", "", f"{sub['challenge']}.", "", table(["Measure", "s (n / p50 / p95 / max)"], [
            ["Client: submit to graded event", pct(sub["clientSeconds"], "n", "p50", "p95", "max")],
            ["Database: submitted to graded", pct(sub["databaseEndToEndSeconds"], "n", "p50", "p95", "max")],
            ["Waiting before the grader (snapshot, Kafka, queue)", pct(sub["waitBeforeGraderSeconds"], "n", "p50", "p95", "max")],
            ["Grading", pct(sub["gradingSeconds"], "n", "p50", "p95", "max")]]), "",
                  "Saving the result can't be timed from the database: it is written in the same transaction as the "
                  "attempt's end, so both get the same timestamp.", "",
                  f"Accepted (HTTP answer) ms: {pct(sub['acceptedMs'], 'p50', 'p95')}; within {sub['sloSeconds']} s: "
                  f"{sub['withinSlo']}.", ""]
        free = [x for x in sub.get("bulkheadFreeWhileStreamOpen", []) if x is not None]
        if free:
            lines += [f"Free places in the gateway's `submission-events` bulkhead (25 at most) while the one events "
                      f"stream was open: {sorted(set(free))} (24 = an open stream holds a place).", ""]
    h = load("p3-4b-submission-history.json")
    if h:
        lines += ["### Earlier submissions in the database (manual tests)", "",
                  f"{h['submissions']} submissions {h['statuses']}. End to end (graded once), s (n / p50 / p95 / max): "
                  + (pct(h['endToEndSeconds'], 'n', 'p50', 'p95', 'max') if h['endToEndSeconds'].get('n')
                     else "none, because all of them were graded again later")
                  + f"; grading: {pct(h['gradingSeconds'], 'n', 'p50', 'p95', 'max')}.", ""]
    t = load("p3-5-tutor.json")
    if t:
        rows = [[k, x["answers"], pct(x["firstTextSeconds"], "p50", "p95"), pct(x["totalSeconds"], "p50", "p95"),
                 x["filesRead"].get("mean"), x["outputTokensPerSecond"].get("p50")] for k, x in t["byKind"].items()]
        gpu = t.get("gpu") or {}
        lines += ["## P3.5 AI tutor end to end", "",
                  f"{t['answered']} of {t['questions']} questions answered. GPU memory peak {gpu.get('memMaxMb')} MB.", "",
                  table(["Kind", "Answers", "First text s (p50 / p95)", "Total s (p50 / p95)", "Files read (mean)",
                         "Output tokens/s (median)"], rows), ""]


def main():
    lines = ["# Performance results (generated)", "",
             "Written by `python3 load-tests/report.py` from `docs/performance/results/*.json`. Do not edit by hand.",
             "Single laptop, load generator on the same machine, loopback network, no TLS.", ""]
    section_env(lines)
    section_p1(lines)
    section_p2(lines)
    section_p3(lines)
    OUT.write_text("\n".join(lines) + "\n")
    print(f"Wrote {OUT.relative_to(perflib.ROOT)} ({len(lines)} lines)")


if __name__ == "__main__":
    main()
