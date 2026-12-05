# -*- coding: utf-8 -*-
"""批量验证 25 个 (代,加载器) 工程能否被 Gradle 配置加载。
只跑 `gradle --no-daemon tasks`（配置阶段），不编译、不打包。

PLAN 不再手写，直接来自 build-matrix.json（唯一事实来源），避免版本漂移。
用法: python -u verify_eras.py --one e1-legacyfabric | --all | --resume
产物: verify_logs/<name>.log 逐工程日志；verify_results.json 汇总。

注意(2026-11-14): 不能用 subprocess.run(capture_output=True, timeout=..)。
Gradle 会派生孙进程(GradleDaemon)继承管道写端，超时后 Python 卡在
communicate() 等 EOF，连 except TimeoutExpired 都返回不了。改为输出重定向
到日志文件 + Popen.wait(timeout) + 超时 taskkill /F /T 杀整棵进程树。
"""
import subprocess, os, json, sys, time
try:
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

WORK = r"C:\Users\Administrator\Desktop\cloudmusic-sync-1.2\work"
MV   = os.path.join(WORK, "zhengli", "multiversion")
GH   = os.path.join(WORK, ".gradlehome")
LOGDIR = os.path.join(MV, "verify_logs")
TASKKILL = r"C:\Windows\System32\taskkill.exe"

GBIN = {
 "2.14.1": WORK + r"\tools\dist\gradle-2.14.1\bin\gradle.bat",
 "4.10.3": WORK + r"\tools\dist\gradle-4.10.3\bin\gradle.bat",
 "5.6.4":  WORK + r"\tools\dist\gradle-5.6.4\bin\gradle.bat",
 "6.9.4":  WORK + r"\tools\dist\gradle-6.9.4\bin\gradle.bat",
 "7.6.4":  WORK + r"\tools\dist\gradle-7.6.4\bin\gradle.bat",
 "8.10.2": WORK + r"\tools\dist\gradle-8.10.2\bin\gradle.bat",
 "8.14.2": WORK + r"\tools\gradle-8.14.2\bin\gradle.bat",
 "9.7.0":  WORK + r"\tools\gradle-9.7.0\bin\gradle.bat",
 "9.8.2":  WORK + r"\tools\dist\gradle-9.8.2\bin\gradle.bat",
}
JDK = {
 8:  r"C:\Program Files\Eclipse Adoptium\jdk-8.0.504.1-hotspot",
 16: r"C:\Program Files\Java\jdk-16.0.2",
 17: r"C:\Program Files\Java\jdk-17",
 21: r"C:\Program Files\Java\jdk-21.0.12.1",
 25: r"C:\Program Files\Microsoft\jdk-25.0.4.7-hotspot",
}
# 单工程超时秒：Forge 已知受本机 Mavenizer/网络限制会挂起，给较短窗口；
# 其余按探针实测（fabric 30-115s、neoforge 34-40s、legacyfabric 37-111s）留足。
TMO = {"fabric": 200, "legacyfabric": 200, "forge": 600, "neoforge": 150}

def build_plan():
    mat = json.load(open(os.path.join(MV, "build-matrix.json"), encoding="utf-8"))
    plan = []
    for key, spec in mat["projects"].items():
        plan.append((key, spec["gradle"], spec["runJdk"], TMO[spec["kind"]]))
    return sorted(plan, key=lambda p: p[0])

PLAN = build_plan()
SMOKE = [("e1-legacyfabric", "9.7.0", 21, 200)]

def failure_reason(out):
    if "BUILD SUCCESSFUL" in out:
        return ""
    i = out.find("* What went wrong:")
    if i >= 0:
        seg = out[i+len("* What went wrong:"):]
        j = seg.find("* Try:")
        if j >= 0: seg = seg[:j]
        return " ".join(seg.split())[:500]
    i = out.find("FAILURE:")
    if i >= 0:
        return " ".join(out[i:i+400].split())[:500]
    return " ".join(out[-400:].split())[:500]

def run_one(name, gv, jdk, tmo, logdir=None):
    gbin = GBIN[gv]
    d = os.path.join(MV, name) if name.startswith("era-") else os.path.join(MV, "era-" + name)
    env = os.environ.copy()
    env["JAVA_HOME"] = JDK[jdk]
    env["GRADLE_USER_HOME"] = GH
    cmd = ["cmd", "/c", gbin, "--no-daemon", "tasks"]
    ld = logdir or LOGDIR
    os.makedirs(ld, exist_ok=True)
    logpath = os.path.join(ld, name + ".log")
    t0 = time.time()
    rc = "?"
    killed = False
    with open(logpath, "wb") as f:
        f.write(("CMD: " + " ".join(cmd) + "\nJDK: %s\nGRADLE: %s\n\n" % (JDK[jdk], gv)).encode("utf-8", "replace"))
        f.flush()
        p = subprocess.Popen(cmd, cwd=d, env=env, stdout=f,
                             stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL)
        try:
            rc = p.wait(timeout=tmo)
        except subprocess.TimeoutExpired:
            rc = "TIMEOUT"
            killed = True
            try:
                subprocess.run([TASKKILL, "/F", "/T", "/PID", str(p.pid)],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                               timeout=30)
            except Exception:
                pass
            try:
                p.wait(timeout=25)
            except Exception:
                pass
    dt = round(time.time() - t0, 1)
    with open(logpath, "rb") as f:
        out = f.read().decode("latin-1", "replace")
    if killed:
        out += "\n[VERIFIER] TIMEOUT after %ss; process tree killed via taskkill /F /T\n" % tmo
    ok = "BUILD SUCCESSFUL" in out
    with open(logpath, "ab") as f:
        f.write(("\nRC: %s TIME: %ss\n" % (rc, dt)).encode("ascii", "replace"))
    return dict(name=name, gradle=gv, jdk=jdk, ok=ok, rc=rc, seconds=dt,
                reason="" if ok else failure_reason(out))

def load_done():
    p = os.path.join(MV, "verify_results.json")
    if not os.path.exists(p):
        return []
    try:
        return json.load(open(p, encoding="utf-8"))
    except Exception:
        return []

def main():
    os.makedirs(LOGDIR, exist_ok=True)
    if "--one" in sys.argv:
        n = sys.argv[sys.argv.index("--one")+1]
        spec = dict((p[0], p) for p in PLAN + SMOKE)
        print(json.dumps(run_one(*spec[n]), ensure_ascii=False, indent=2), flush=True)
        return
    if "--forge600" in sys.argv:
        # Re-run the 9 Forge projects that failed the 16/25 pass, with the
        # raised 600s timeout. Separate dirs preserve prior evidence.
        FORGE600 = ["e2-forge", "e3-forge", "e4-forge", "e5-forge", "e6-forge",
                    "e7-forge", "e8-forge", "e9-forge", "e10-forge"]
        logdir = os.path.join(MV, "verify_logs_600")
        os.makedirs(logdir, exist_ok=True)
        rpath = os.path.join(MV, "verify_results_forge600.json")
        targets = [p for p in PLAN if p[0] in FORGE600]
        results = []
        for p in targets:
            r = run_one(*p, logdir=logdir)
            results.append(r)
            print("[%s] %-22s gradle=%-7s jdk=%-2s %6ss  %s" %
                  ("PASS" if r["ok"] else "FAIL", r["name"], r["gradle"], r["jdk"],
                   r["seconds"], (r["reason"] or "")[:110]), flush=True)
            with open(rpath, "w", encoding="utf-8") as f:
                json.dump(results, f, ensure_ascii=False, indent=2)
        print()
        print("==== Forge 600s recheck: %d/%d PASS ====" %
              (sum(1 for r in results if r["ok"]), len(results)), flush=True)
        return
    resume = "--resume" in sys.argv
    results = load_done() if resume else []
    done = set(r["name"] for r in results if r.get("rc") != "TIMEOUT")
    for p in PLAN:
        if p[0] in done:
            print("[SKIP] %-22s (已有结果)" % p[0], flush=True)
            continue
        r = run_one(*p)
        results.append(r)
        print("[%s] %-22s gradle=%-7s jdk=%-2s %6ss  %s" %
              ("PASS" if r["ok"] else "FAIL", r["name"], r["gradle"], r["jdk"],
               r["seconds"], (r["reason"] or "")[:110]), flush=True)
        with open(os.path.join(MV, "verify_results.json"), "w", encoding="utf-8") as f:
            json.dump(results, f, ensure_ascii=False, indent=2)
    npass = sum(1 for r in results if r["ok"])
    print("\n==== 汇总: %d/%d PASS ====" % (npass, len(results)), flush=True)

if __name__ == "__main__":
    main()
