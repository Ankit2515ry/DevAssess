#!/usr/bin/env python3
"""Per-thread CPU of one process, every N seconds: thread_cpu.py <pid> <seconds_total> <interval> <out_file>.
Reads /proc/<pid>/task/*/stat (utime+stime) and prints the busiest threads, 100 = one CPU."""
import os
import sys
import time

pid, total, interval, out = int(sys.argv[1]), float(sys.argv[2]), float(sys.argv[3]), sys.argv[4]
tick = os.sysconf("SC_CLK_TCK")


def snapshot():
    data = {}
    for tid in os.listdir(f"/proc/{pid}/task"):
        try:
            with open(f"/proc/{pid}/task/{tid}/stat") as f:
                fields = f.read().rsplit(")", 1)[1].split()
            with open(f"/proc/{pid}/task/{tid}/comm") as f:
                name = f.read().strip()
        except OSError:
            continue
        data[tid] = (name, int(fields[11]) + int(fields[12]))   # utime, stime (fields 14 and 15)
    return data


end = time.time() + total
with open(out, "w") as log:
    before, t_before = snapshot(), time.time()
    while time.time() < end:
        time.sleep(interval)
        try:
            after, t_after = snapshot(), time.time()
        except FileNotFoundError:
            log.write("process gone\n")
            break
        dt = t_after - t_before
        busy = sorted(((100 * (after[t][1] - before.get(t, (None, after[t][1]))[1]) / tick / dt, after[t][0], t)
                       for t in after), reverse=True)
        total_cpu = sum(b[0] for b in busy)
        log.write(time.strftime("%H:%M:%S") + f" total {total_cpu:6.1f} | "
                  + "  ".join(f"{name}({tid}) {cpu:5.1f}" for cpu, name, tid in busy[:7]) + "\n")
        log.flush()
        before, t_before = after, t_after
