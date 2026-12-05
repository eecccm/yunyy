#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""实施方案A后重验 B 类 3 个 Forge 工程（e8/e9/e10-forge），日志/结果写独立目录，不覆盖旧证据。"""
import os
import sys
import json

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import verify_eras as V

TARGETS = ["e8-forge", "e9-forge", "e10-forge"]

logdir = os.path.join(V.MV, "verify_logs_forge_at_fix")
os.makedirs(logdir, exist_ok=True)
rpath = os.path.join(V.MV, "verify_results_forge_at_fix.json")
spec = dict((p[0], p) for p in V.PLAN)

results = []
for n in TARGETS:
    r = V.run_one(*spec[n], logdir=logdir)
    results.append(r)
    with open(rpath, "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    print("[%s] %-22s gradle=%-7s jdk=%-2s %6ss  %s" % (
        "PASS" if r["ok"] else "FAIL", r["name"], r["gradle"], r["jdk"],
        r["seconds"], (r["reason"] or "")[:130]), flush=True)

print()
print("==== forge AT-fix verify: %d/%d PASS ====" %
      (sum(1 for r in results if r["ok"]), len(results)), flush=True)
