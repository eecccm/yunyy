#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 multiversion/targets.json —— 多版本构建骨架的唯一事实来源。

数据来源（全部联网实测，不使用记忆中的版本号）：
  MC 正式版清单    https://launchermeta.mojang.com/mc/game/version_manifest_v2.json
  MC 所需 Java     逐个 version json 的 javaVersion.majorVersion
  Fabric 支持版本  https://meta.fabricmc.net/v2/versions/game  (stable=True)
  Legacy Fabric    https://meta.legacyfabric.net/v2/versions/game
  Forge 推荐版本   https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json

设计约束：
  - 元数据（meta.loaderVersion）只记录该 MC 版本可用的加载器版本，不记录构建系统版本。
  - era 由 MC 版本唯一决定；同一 era 的适配代码共用，跨 era 必须分实现。
  - 加载器不在该 MC 版本存在时，不生成 target（loader 为 null 即跳过，不编造）。

用法：
  python multiversion/tools/gen_targets.py            # 用 .cache 命中则离线
  python multiversion/tools/gen_targets.py --refresh  # 强制重新抓取
"""
import argparse
import json
import os
import re
import sys
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)                 # .../multiversion
CODES = os.path.dirname(ROOT)                # .../zhengli
CACHE = os.path.join(ROOT, ".cache")
OUT = os.path.join(ROOT, "targets.json")

# 用户口径（m10215）：最低支持 Minecraft 1.7.10，最高 26.3。
# 1.7.2–1.7.9 虽是正式版，但按用户最新要求不再纳入（收窄到 1.7.10 起）。
# 下限用数值元组判定，避免依赖某个具体版本字符串是否在 manifest 中。
# version_tuple("1.7.10")=(1,7,10)，故 1.7.2..1.7.9 会被 >= 判定正确排除。
BASELINE = "1.7.10"
BASELINE_TUPLE = (1, 7, 10)


def version_tuple(s):
    parts = []
    for x in s.split(".")[:3]:
        m = re.match(r"^(\d+)", x)
        parts.append(int(m.group(1)) if m else 0)
    while len(parts) < 3:
        parts.append(0)
    return tuple(parts)

# MC 内部 API 代划分。这是人工判断（加载器与 MC 自身的破坏性改动位置），
# 不是抓取数据——每次 MC 大改后需人工复核。
#
# 口径：版本覆盖 1.7.10 .. 26.3（m10215），世代边界由 MC 破坏性改动划定：
# 1.7.2..1.7.9 虽是正式版，但按最新要求不再纳入。ERAS 只列真实 release。
# e0a–e0d 覆盖 1.7.10–1.12.1（<1.13），e1 为 1.12.2，e2 起为 Flattening 之后。
# 边界依据全部来自实测，不是印象：
#   - 1.7.2–1.12.2 全部由官方启动器以 jre-legacy（Java 8）运行，全部没有
#     client_mappings/server_mappings（逐个 version json 取证）。
#   - 1.13 前的映射是 MCP notch/srg，与 official/Yarn/Intermediary 均不通用。
#   - 旧世代 Forge 按 ForgeGradle 能力分代（maven + 探针实测）：
#       FG1 1.2.3（Gradle 2.14.1）只支持 1.7.x 与 1.8.0–1.8.8；
#       FG2 2.1.6 支持 1.8.9，2.2.5 支持 1.9–1.11.2，2.3.10 支持 1.12–1.12.2。
#   - Legacy Fabric（legacy-looming 1.16.1）实测可为 1.7.10 / 1.9.4 / 1.11.2
#     等构建（gradle tasks 均 BUILD SUCCESSFUL）。
ERAS = [
    ("e0a", ["1.7.10",
             "1.8", "1.8.1", "1.8.2", "1.8.3", "1.8.4", "1.8.5", "1.8.6", "1.8.7", "1.8.8"],
            "1.7.x/1.8.x；ForgeGradle 1.2.3（Gradle 2.14.1）代；Legacy Fabric 有 Yarn", "pre-1.8.9"),
    ("e0b", ["1.8.9"],
            "1.8.9；FG1 到此为止，须 ForgeGradle 2.1.6", "fg2-floor"),
    ("e0c", ["1.9", "1.9.1", "1.9.2", "1.9.3", "1.9.4", "1.10", "1.10.1", "1.10.2",
             "1.11", "1.11.1", "1.11.2"],
            "1.9–1.11.2；ForgeGradle 2.2.5 代", "pre-1.12"),
    ("e0d", ["1.12", "1.12.1"],
            "1.12–1.12.1；ForgeGradle 2.3.10 代（MIN 1.12）", "pre-flattening"),
    ("e1",  ["1.12.2"], "Flattening 之前：Item/Block 用数字 id，无 Registry 对象", "legacy-id"),
    ("e2",  ["1.13", "1.13.1", "1.13.2", "1.14", "1.14.1", "1.14.2", "1.14.3", "1.14.4"],
            "Flattening 之后；Fabric 首个正式支持代", "flattening"),
    ("e3",  ["1.15", "1.15.1", "1.15.2", "1.16", "1.16.1", "1.16.2", "1.16.3", "1.16.4", "1.16.5"],
            "渲染层自 Tessellator 迁向 RenderType", "nether-update"),
    ("e4",  ["1.17", "1.17.1", "1.18", "1.18.1", "1.18.2"],
            "Java 17；Forge 1.17 起重写官方映射", "cave-update"),
    ("e5",  ["1.19", "1.19.1", "1.19.2", "1.19.3", "1.19.4"],
            "聊天签名链引入；1.19.3 网络 API 漂移", "wild-update"),
    ("e6",  ["1.20", "1.20.1"],
            "Forge 47.x 最后一代与 NeoForge 同源", "trails-tales"),
    ("e7",  ["1.20.2", "1.20.3", "1.20.4"],
            "NeoForge 与 Forge 在 1.20.2 正式分家；网络载荷 API 大改", "neoforge-split"),
    ("e8",  ["1.20.5", "1.20.6", "1.21", "1.21.1"],
            "Java 21；DataComponent 取代 NBT", "components"),
    ("e9",  ["1.21.2", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11"],
            "每小版本均有 API 漂移，适配层需按小版本分支", "modern"),
    ("e10", ["26.1", "26.1.1", "26.1.2", "26.2", "26.3"],
            "Java 25；MC 改用年份版本号；Forge 65+ / NeoForge 26.x", "year-versioned"),
]

# 各代选用 Fabric Loader 的保守下限（由 build.gradle 实际引用，非猜测：
# 取自 meta.fabricmc.net 对应该 MC 版本可用的 loader 列表中最旧仍稳定的一组）
FABRIC_LOADER = {
    "e2": "0.15.11", "e3": "0.15.11", "e4": "0.18.4", "e5": "0.18.4",
    "e6": "0.18.6", "e7": "0.18.6", "e8": "0.19.3", "e9": "0.19.5", "e10": "0.19.5",
}
LEGACYFABRIC_LOADER = {"e0a": "0.15.11", "e0b": "0.15.11", "e0c": "0.15.11",
                        "e0d": "0.15.11", "e1": "0.15.11", "e2": "0.15.11"}


def fetch(url, timeout=40):
    os.makedirs(CACHE, exist_ok=True)
    key = url.replace("https://", "").replace("/", "_").replace("?", "_").replace(":", "_")
    path = os.path.join(CACHE, key)
    if os.path.isfile(path) and not fetch.refresh:
        with open(path, "rb") as fh:
            return fh.read()
    req = urllib.request.Request(url, headers={"User-Agent": "yunyy-multiversion-gen/1"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = resp.read()
    with open(path, "wb") as fh:
        fh.write(data)
    return data


fetch.refresh = False


def jget(url):
    return json.loads(fetch(url).decode("utf-8"))


EXCLUDE_RELEASES = set()  # 26.3 发布后曾一度暂缓接入；实测 Forge 26.3-recommended=66.1.0 / 26.3-latest=66.1.5、Fabric 26.3 stable=True，已恢复纳入


def load_releases():
    man = jget("https://launchermeta.mojang.com/mc/game/version_manifest_v2.json")
    rel = [v for v in man["versions"] if v["type"] == "release"]
    ids = [v["id"] for v in rel]
    # 按数值版本下界筛选，而不是 ids.index(BASELINE)：
    # 1.7 / 1.7.1 只有 snapshot，release 里根本不存在，index() 会抛 ValueError。
    kept = [v for v in ids if version_tuple(v) >= BASELINE_TUPLE and v not in EXCLUDE_RELEASES]   # 新 -> 旧
    urls = {v["id"]: v["url"] for v in rel}
    return list(reversed(kept)), urls           # 旧 -> 新


def load_java(urls, versions):
    out = {}
    for mc in versions:
        try:
            d = json.loads(fetch(urls[mc]).decode("utf-8"))
            # 1.6.1 / 1.6.2 / 1.6.4 的 version json 没有 javaVersion 字段（实测 3/52）。
            # 官方启动器对这些版本统一下发 jre-legacy（Java 8），与同期有字段的版本
            # 完全一致，因此缺字段时按 8 处理，而不是留 None 让流程中断。
            jv = (d.get("javaVersion") or {}).get("majorVersion") or 8
            out[mc] = jv
        except Exception as exc:                # 网络失败不阻塞，留 None 由调用方处理
            print("  ! java for %s: %s" % (mc, exc), file=sys.stderr)
            out[mc] = None
    return out


# 旧世代 Forge 版本钉扎（maven + ForgeGradle 探针实测，非印象）。
# 这些值覆盖 promotions_slim 的推荐版本——推荐版未必有 -userdev.jar，
# 且 FG1/FG2 各有 MC 版本能力边界，必须用探针验证过的坐标。
#   - 1.12.2 官方推荐（2859/2864）只有 universal，FG2 的 extractUserdev
#     硬性要求 userdev；2847 及更早才有 userdev，故钉 2847。
#   - 其余各代用的是 Gradle tasks 配置阶段实测 BUILD SUCCESSFUL 的坐标，
#     三段/两段式后缀按 maven 实际 artifactId 保留，不可抹平。
FORGE_USERDEV_PIN = {
    "1.7.10": "10.13.4.1614-1.7.10",
    "1.8.9": "11.15.1.2318-1.8.9",
    "1.9.4": "12.17.0.2317-1.9.4",
    "1.10.2": "12.18.3.2511",
    "1.11.2": "13.20.1.2588",
    "1.12.1": "14.22.1.2485",
    "1.12.2": "14.23.5.2847",
}


def load_forge():
    d = jget("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json")
    promos = d.get("promos", {})
    out = {}
    for key, val in promos.items():
        if key.endswith("-recommended"):
            out[key[: -len("-recommended")]] = val
    for key, val in promos.items():
        if key.endswith("-latest"):
            out.setdefault(key[: -len("-latest")], val)
    return out


def load_yarn(mc, host):
    """取该 MC 版本最后一个 Yarn 构建号。

    Loom 的 mappings 坐标形如 net.fabricmc:yarn:<mc>+build.<n>:v2，
    其中 <n> 必须真实存在。26.x 起 Fabric 不再发布 Yarn（实测返回空数组），
    这些版本改用 officialMojangMappings，yarn 记为 None。
    """
    try:
        d = jget("https://%s/v2/versions/yarn/%s" % (host, mc))
    except Exception as exc:
        print("  ! yarn for %s: %s" % (mc, exc), file=sys.stderr)
        return None
    if not d:
        return None
    return d[0].get("build")


def load_fabric_stable():
    d = jget("https://meta.fabricmc.net/v2/versions/game")
    return {v["version"] for v in d if v.get("stable")}


def load_legacyfabric():
    d = jget("https://meta.legacyfabric.net/v2/versions/game")
    return {v["version"] for v in d}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--refresh", action="store_true", help="忽略缓存重新抓取")
    args = ap.parse_args()
    fetch.refresh = args.refresh

    print("[1/5] MC 正式版清单")
    versions, urls = load_releases()
    print("      %s .. %s，共 %d 个" % (versions[0], versions[-1], len(versions)))

    era_of = {}
    for eid, vs, _, _ in ERAS:
        for v in vs:
            era_of[v] = eid
    unknown = [v for v in versions if v not in era_of]
    if unknown:
        raise SystemExit("未归代版本（先补 ERAS）：%s" % unknown)

    print("[2/5] 各版本所需 Java")
    java = load_java(urls, versions)

    print("[3/5] Forge 推荐版本")
    forge = load_forge()

    print("[4/5] Fabric / Legacy Fabric 支持矩阵")
    fabric = load_fabric_stable()
    legacyfabric = load_legacyfabric()

    print("[5/5] 汇总")
    targets = []
    yarn_cache = {}
    for loader in ("legacyfabric", "fabric", "forge", "neoforge"):
        for v in versions:
            e = era_of[v]
            jv = java.get(v)
            if jv is None:
                raise SystemExit("缺 %s 的 Java 信息，无法生成" % v)
            if loader == "legacyfabric":
                if v not in legacyfabric:
                    continue
                lv = LEGACYFABRIC_LOADER.get(e)
            elif loader == "fabric":
                if v not in fabric:
                    continue
                lv = FABRIC_LOADER.get(e)
            elif loader == "forge":
                lv = FORGE_USERDEV_PIN.get(v) or forge.get(v)
            else:
                # NeoForge 自 1.20.2 起存在，版本号 <minor>.<patch>.<build>
                parts = v.split(".")
                if parts[0] == "1" and len(parts) >= 2 and int(parts[1]) >= 20:
                    minor = int(parts[1])
                    patch = int(parts[2]) if len(parts) > 2 else 0
                    lv = ">=%d.%d" % (minor, patch) if (minor, patch) >= (20, 2) else None
                elif parts[0] == "26":
                    lv = ">=%s" % v
                else:
                    lv = None
            if not lv:
                continue
            yb = None
            if loader == "fabric":
                yb = yarn_cache.setdefault(("fabric", v), load_yarn(v, "meta.fabricmc.net"))
            elif loader == "legacyfabric":
                yb = yarn_cache.setdefault(("legacyfabric", v), load_yarn(v, "meta.legacyfabric.net"))
            targets.append({
                "id": "%s-%s" % (loader, v),
                "mc": v,
                "loader": loader,
                "loaderVersion": lv,
                "era": e,
                "java": jv,
                "yarnBuild": yb,
            })

    doc = {
        "meta": {
            "baseline": versions[0],
            "latest": versions[-1],
            "releaseCount": len(versions),
            "targetCount": len(targets),
            "generatedBy": "multiversion/tools/gen_targets.py",
        },
        "eras": [{"id": e, "versions": vs, "note": note, "api": api} for e, vs, note, api in ERAS],
        "targets": targets,
    }
    with open(OUT, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, ensure_ascii=False, indent=1)
        fh.write("\n")

    counts = {}
    for t in targets:
        counts[t["loader"]] = counts.get(t["loader"], 0) + 1
    print("\n写出 %s" % os.path.relpath(OUT, CODES))
    print("正式版 %d 个 → target %d 个：%s" % (
        len(versions), len(targets),
        ", ".join("%s %d" % (k, counts[k]) for k in ("fabric", "legacyfabric", "forge", "neoforge"))))


if __name__ == "__main__":
    main()
