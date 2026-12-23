#!/usr/bin/env python3
"""P1.2 Startup times.

  python3 load-tests/p1_startup.py containers [runs]   docker compose down, then up --wait (data volumes stay)
  python3 load-tests/p1_startup.py platform [runs]     dev/services.sh stop, then start: all 12 services from cold
  python3 load-tests/p1_startup.py single [runs]       each service stopped and started alone, the others running

Health is polled every 0.1 s on each service's own health port, so the times do not depend
on the 0.5 s waits inside dev/services.sh.
"""
import http.client
import re
import subprocess
import sys
import threading
import time

import perflib

OUT = perflib.out_dir("p1-startup")
STARTED = re.compile(r"Started (\w+) in ([\d.]+) seconds \(process running for ([\d.]+)\)")


def healthy(name):
    try:
        conn = http.client.HTTPConnection("127.0.0.1", perflib.HEALTH_PORT[name], timeout=1)
        conn.request("GET", "/actuator/health")
        ok = conn.getresponse().status == 200
        conn.close()
        return ok
    except OSError:
        return False


def watch(names, t0, stop):
    """Records the first moment each service answers its health check, relative to t0."""
    seen = {}
    while not stop.is_set() and len(seen) < len(names):
        for name in names:
            if name not in seen and healthy(name):
                seen[name] = round(time.perf_counter() - t0, 2)
        time.sleep(0.1)
    return seen


def started_line(name):
    try:
        text = (perflib.RUN / f"{name}.log").read_text(errors="replace")
    except OSError:
        return None
    found = STARTED.findall(text)
    if not found:
        return None
    _, started, running = found[-1]
    return {"springStartedIn": float(started), "jvmRunningFor": float(running)}


def services(*args):
    return subprocess.run(["dev/services.sh", *args], cwd=perflib.ROOT, capture_output=True, text=True)


def containers(runs):
    if perflib.running_services():
        sys.exit("Stop the services first (dev/services.sh stop): this test stops the containers.")
    results = []
    for run in range(1, runs + 1):
        subprocess.run(perflib.COMPOSE + ["down"], cwd=perflib.ROOT, capture_output=True)
        time.sleep(3)
        t0 = time.perf_counter()
        done = subprocess.run(perflib.COMPOSE + ["up", "-d", "--wait"], cwd=perflib.ROOT,
                              capture_output=True, text=True)
        seconds = round(time.perf_counter() - t0, 2)
        results.append({"run": run, "exit": done.returncode, "seconds": seconds})
        print(f"run {run}: containers up and healthy in {seconds} s (exit {done.returncode})")
    return {"test": "P1.2 container startup", "command": "docker compose -f dev/compose.yml up -d --wait",
            "runs": results, "summary": perflib.summary([r["seconds"] for r in results], 2)}


def platform(runs):
    names = perflib.BASE + perflib.CORE
    results = []
    for run in range(1, runs + 1):
        services("stop")
        time.sleep(5)
        stop = threading.Event()
        t0 = time.perf_counter()
        holder = {}
        watcher = threading.Thread(target=lambda: holder.update(watch(names, t0, stop)))
        with perflib.Sampler(OUT / f"platform-run{run}.csv") as sampler:
            watcher.start()
            done = services("start")
            total = round(time.perf_counter() - t0, 2)
            time.sleep(1)
            stop.set()
            watcher.join()
        rows = sampler.rows
        per_service = {}
        for name in names:
            per_service[name] = {"healthyAfter": holder.get(name), **(started_line(name) or {})}
        base_done = max(holder.get(n, 0) for n in perflib.BASE)
        host = perflib.resource_summary(rows).get("host:machine", {})
        results.append({"run": run, "exit": done.returncode, "allHealthySeconds": total,
                        "baseGroupSeconds": base_done, "coreGroupSeconds": round(total - base_done, 2),
                        "machineCpuMax": host.get("cpuMax"), "machineMemMaxMb": host.get("memMaxMb"),
                        "services": per_service})
        print(f"run {run}: all 12 healthy after {total} s (base {base_done} s, core group {total - base_done:.1f} s), "
              f"machine CPU peak {host.get('cpuMax')} (800 = all 8 CPUs)")
    by_service = {n: perflib.summary([r["services"][n]["springStartedIn"] for r in results
                                      if r["services"][n].get("springStartedIn")], 1) for n in names}
    return {"test": "P1.2 platform cold start", "command": "dev/services.sh start", "runs": results,
            "summary": perflib.summary([r["allHealthySeconds"] for r in results], 2),
            "springStartedInByService": by_service}


def single(runs):
    names = perflib.BASE + perflib.CORE
    missing = [n for n in names if n not in perflib.running_services()]
    if missing:
        sys.exit(f"Start the platform first (dev/services.sh start); not running: {missing}")
    results = {}
    for name in names:
        results[name] = []
        for run in range(1, runs + 1):
            services("stop", name)
            time.sleep(2)
            stop = threading.Event()
            t0 = time.perf_counter()
            holder = {}
            watcher = threading.Thread(target=lambda: holder.update(watch([name], t0, stop)))
            watcher.start()
            done = services("start", name)
            watcher.join(timeout=3)                  # services.sh may see "healthy" just before our next poll
            stop.set()
            watcher.join()
            results[name].append({"run": run, "exit": done.returncode, "healthyAfter": holder.get(name),
                                  **(started_line(name) or {})})
        values = [r["healthyAfter"] for r in results[name] if r["healthyAfter"]]
        print(f"{name}: healthy after {perflib.summary(values, 2)}")
    return {"test": "P1.2 one service started alone", "command": "dev/services.sh start <service>",
            "runs": results,
            "summary": {n: {"healthyAfter": perflib.summary([r["healthyAfter"] for r in v if r["healthyAfter"]], 2),
                            "springStartedIn": perflib.summary([r["springStartedIn"] for r in v
                                                                if r.get("springStartedIn")], 2)}
                        for n, v in results.items()}}


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else ""
    runs = int(sys.argv[2]) if len(sys.argv) > 2 else 3
    if mode not in ("containers", "platform", "single"):
        sys.exit(__doc__)
    env = perflib.env_record()
    result = {"containers": containers, "platform": platform, "single": single}[mode](runs)
    result["env"] = env
    path = perflib.write_json(perflib.RESULTS / f"p1-2-startup-{mode}.json", result)
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
