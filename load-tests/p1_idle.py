#!/usr/bin/env python3
"""P1.3 Idle footprint: memory and CPU of every service JVM and container with no traffic.

  python3 load-tests/p1_idle.py [settle_seconds] [measure_seconds]     defaults: 120 and 300
"""
import sys
import time

import perflib

OUT = perflib.out_dir("p1-idle")


def main():
    settle = int(sys.argv[1]) if len(sys.argv) > 1 else 120
    seconds = int(sys.argv[2]) if len(sys.argv) > 2 else 300
    running = perflib.running_services()
    if not running:
        sys.exit("Nothing is running. Start the platform first: dev/services.sh start")
    print(f"{len(running)} services running; waiting {settle} s for them to settle, then measuring {seconds} s")
    time.sleep(settle)
    with perflib.Sampler(OUT / "idle.csv") as sampler:
        time.sleep(seconds)
    resources = perflib.resource_summary(sampler.rows)
    jvms = {k[4:]: v for k, v in resources.items() if k.startswith("jvm:")}
    boxes = {k[10:]: v for k, v in resources.items() if k.startswith("container:")}
    host = resources["host:machine"]
    result = {
        "test": "P1.3 idle footprint", "env": perflib.env_record(), "settleSeconds": settle,
        "measureSeconds": seconds,
        "jvmRssTotalMb": sum(v["memAvgMb"] for v in jvms.values()),
        "jvmCpuTotalAvg": round(sum(v["cpuAvg"] for v in jvms.values()), 1),
        "containerMemTotalMb": sum(v["memAvgMb"] for v in boxes.values()),
        "containerCpuTotalAvg": round(sum(v["cpuAvg"] for v in boxes.values()), 1),
        "machine": host, "jvms": jvms, "containers": boxes,
        "note": "CPU 100 = one logical CPU busy. Container memory excludes inactive page cache, like docker stats.",
    }
    path = perflib.write_json(perflib.RESULTS / "p1-3-idle.json", result)
    print(f"JVMs: {len(jvms)}, RSS total {result['jvmRssTotalMb']} MB, CPU {result['jvmCpuTotalAvg']} (100 = 1 CPU)")
    for name, v in sorted(jvms.items(), key=lambda kv: -kv[1]["memAvgMb"]):
        print(f"  {name:22} RSS {v['memAvgMb']:5} MB  CPU avg {v['cpuAvg']:5}")
    print(f"Containers: {len(boxes)}, memory total {result['containerMemTotalMb']} MB")
    for name, v in sorted(boxes.items(), key=lambda kv: -kv[1]["memAvgMb"]):
        print(f"  {name:30} mem {v['memAvgMb']:5} MB  CPU avg {v['cpuAvg']:5}")
    print(f"Machine: memory used {host['memAvgMb']} MB, swap {host['swapMaxMb']} MB, CPU avg {host['cpuAvg']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
