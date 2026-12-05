#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""只验证 >=1.7 口径新增的 7 个 e0 工程，日志/结果写独立目录，不覆盖旧证据。"""
import os
import sys
import json

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import verify_eras as V

E0 = [
    "e0a-legacyfabric", "e0a-forge",
    "e0b-legacyfabric", "e0b-forge",
    "e0c-legacyfabric", "e0c-forge",
    "e0d-forge",
]

logdir = os.path.join(V.MV, "verify_logs_e0")
os.makedirs(logdir, exist_ok=True)
rpath = os.path.join(V.MV, "verify_results_e0.json")
spec = dict((p[0], p) for p in V.PLAN)

results = []
for n in E0:
    r = V.run_one(*spec[n], logdir=logdir)
    results.append(r)
    with open(rpath, "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    print("[%s] %-22s gradle=%-7s jdk=%-2s %6ss  %s" % (
        "PASS" if r["ok"] else "FAIL", r["name"], r["gradle"], r["jdk"],
        r["seconds"], (r["reason"] or "")[:130]), flush=True)

print()
print("==== e0 verify: %d/%d PASS ====" %
      (sum(1 for r in results if r["ok"]), len(results)), flush=True)
