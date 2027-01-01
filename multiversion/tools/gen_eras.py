#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按 build-matrix.json（权威配置矩阵）+ targets.json 生成各「代 × 加载器」工程。

粒度为什么是 (代, 加载器)：构建插件对 Gradle 主版本有硬性要求，同一代内不同
加载器要求不同（e1 Forge 要 Gradle 4.10，e1 Legacy Fabric 要 Gradle 8+），
无法共存于一个 settings.gradle。

唯一事实来源：build-matrix.json —— 全部版本号/DSL 来自官方 MDK、maven 元数据、
Mojang version json 与本机探针实测，不含凭印象填写的值。详见 AUTHORITATIVE-MATRIX.md。

用法： python gen_eras.py [--era e10] [--check]
"""
import argparse
import json
import os
import shutil

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
TARGETS = os.path.join(ROOT, "targets.json")
MATRIX = os.path.join(ROOT, "build-matrix.json")

with open(MATRIX, encoding="utf-8") as fh:
    MAT = json.load(fh)
with open(TARGETS, encoding="utf-8") as fh:
    DOC = json.load(fh)

P = MAT["projects"]          # (代,加载器) -> 规格
MCF = MAT["mc"]              # MC 版本 -> 事实
FABRIC_LOADER = MAT["meta"]["fabricLoader"]
NEOFORGE_REPO = MAT["meta"]["neoforgeRepo"]

LOADER_ORDER = ["fabric", "legacyfabric", "forge", "neoforge"]


def prop_key(mc):
    return mc.replace(".", "_")


# ---------------------------------------------------------------------------
# Groovy 片段（用 Python 单引号/三单引号，避免与 Groovy 的 ${} 冲突）
# ---------------------------------------------------------------------------
RESOLVE = '''
// 按 mcVersion 查逐版本参数表；表无此项时回退 gradle.properties 全局默认。
def mc = project.findProperty('mcVersion')
def mcKey = mc.toString().replace('.', '_')
def lv = project.findProperty("mcv_${mcKey}_loaderVersion")
if (lv == null) { lv = project.findProperty('loaderVersion') }
def yb = project.findProperty("mcv_${mcKey}_yarnBuild")
if (yb == null) { yb = project.findProperty('yarnBuild') }
def nf = project.findProperty("mcv_${mcKey}_neoforgeVersion")
if (nf == null) { nf = project.findProperty('neoforgeVersion') }
def snap = project.findProperty("mcv_${mcKey}_forgeSnapshot")
if (snap == null) { snap = project.findProperty('forgeSnapshot') }
'''

SHARED_SOURCES = '''
// 共享源码：core 恒定 Java 8，被每个 (代,加载器) 工程直接引用（配置阶段不编译）。
sourceSets {
    main {
        java {
            srcDir rootProject.ext.sharedCoreSrc
            srcDir rootProject.ext.sharedApiSrc
            srcDir 'src/era/java'
        }
        resources {
            srcDir rootProject.ext.sharedCoreRes
        }
    }
}
'''


# ---------------------------------------------------------------------------
# gradle.properties
# ---------------------------------------------------------------------------
def default_target(ldr, mcs, spec):
    """返回 (默认 mc, 默认 target dict)。"""
    if ldr == "neoforge":
        # 该代首个「有真实 NeoForge 工件」的 MC 作默认，保证可直接加载。
        for t in mcs:
            if MCF.get(t["mc"], {}).get("neoforge"):
                return t["mc"], t
    # 各加载器都可用 defaultMc 钉住「配置阶段探针 PASS」的版本，
    # 避免默认落到该 era 最小版本（如 e0a 默认应是 1.7.10 而非 1.7.2）。
    dm = None
    for key in ("fabric", "forge", "legacyfabric"):
        dm = spec.get(key, {}).get("defaultMc")
        if dm:
            break
    if dm:
        for t in mcs:
            if t["mc"] == dm:
                return dm, t
    return mcs[0]["mc"], mcs[0]


def loader_props(eid, ldr, mcs, spec):
    dmc, dt = default_target(ldr, mcs, spec)
    default_nf = MCF.get(dmc, {}).get("neoforge")
    default_snap = MCF.get(dmc, {}).get("forgeSnapshot")
    L = [
        "# yunyy %s / %s  (由 gen_eras.py 生成，唯一事实来源 build-matrix.json)" % (eid, ldr),
        "targets=%s" % ",".join(t["mc"] for t in mcs),
        "",
        "# 默认目标：不传 -P 时使用，保证工程可直接被 Gradle 加载",
        "mcVersion=%s" % dmc,
        "loaderVersion=%s" % dt["loaderVersion"],
    ]
    if dt.get("yarnBuild"):
        L.append("yarnBuild=%s" % dt["yarnBuild"])
    if ldr == "neoforge" and default_nf:
        L.append("neoforgeVersion=%s" % default_nf)
    fgfam = spec.get("forge", {}).get("family")
    if fgfam == "fg3" and default_snap:
        L.append("forgeSnapshot=%s" % default_snap)
    L += ["", "# 逐版本参数表"]
    for t in mcs:
        k = prop_key(t["mc"])
        L.append("mcv_%s_loaderVersion=%s" % (k, t["loaderVersion"]))
        if t.get("yarnBuild"):
            L.append("mcv_%s_yarnBuild=%s" % (k, t["yarnBuild"]))
        if ldr == "neoforge":
            nf = MCF.get(t["mc"], {}).get("neoforge") or default_nf
            if nf:
                L.append("mcv_%s_neoforgeVersion=%s" % (k, nf))
        if fgfam == "fg3":
            s = MCF.get(t["mc"], {}).get("forgeSnapshot") or default_snap
            if s:
                L.append("mcv_%s_forgeSnapshot=%s" % (k, s))
    L.append("")
    return "\n".join(L)


# ---------------------------------------------------------------------------
# build.gradle 顶部：plugins{} 或 buildscript{}
# ---------------------------------------------------------------------------
def head_block(spec):
    kind = spec["kind"]
    if kind == "forge":
        fg = spec["forge"]
        if fg["style"] == "buildscript":     # FG2 / FG3
            return "\n".join([
                "buildscript {",
                "    repositories {",
                "        maven { url = 'https://maven.minecraftforge.net/' }",
                "        mavenCentral()",
                "    }",
                "    dependencies {",
                "        classpath 'net.minecraftforge.gradle:ForgeGradle:%s'" % fg["version"],
                "    }",
                "}", "", ""])
        # FG6 / FG7 用 plugins{}，版本号为官方 MDK 的区间
        return "\n".join([
            "plugins {",
            "    id 'java'",
            "    id 'net.minecraftforge.gradle' version '%s'" % fg["version"],
            "}", "", ""])
    # fabric / legacyfabric / neoforge
    pid, pver = spec["plugin"]["id"], spec["plugin"]["version"]
    lines = ["plugins {"]
    if kind == "neoforge":                 # ModDevGradle 官方 MDK 显式 apply java
        lines.append("    id 'java'")
    lines.append("    id '%s' version '%s'" % (pid, pver))
    lines += ["}", "", ""]
    return "\n".join(lines)


# ---------------------------------------------------------------------------
# build.gradle 主体
# ---------------------------------------------------------------------------
def root_build(eid, ldr, spec):
    gv = spec["gradle"]
    gmaj, gmin = [int(x) for x in gv.split(".")[:2]]
    L = [
        "// yunyy 多版本骨架 · %s / %s  (由 gen_eras.py 生成)" % (eid, ldr),
        "// Gradle %s / 运行 JDK %d / 编译目标 Java %d" % (gv, spec["runJdk"], spec["targetJdk"]),
        "",
        "group = 'com.eecccm.yunyy'",
        "version = '1.0.0'",
        "",
        "ext {",
        "    sharedCoreSrc = file('../../common/src/main/java')",
        "    sharedCoreRes = file('../../common/src/main/resources')",
        "    sharedApiSrc  = file('../api/src/main/java')",
        "}",
        "",
        "repositories {",
        "    mavenCentral()",
    ]
    kind = spec["kind"]
    if kind in ("fabric", "legacyfabric"):
        L.append("    maven { url = 'https://maven.fabricmc.net/' }")
    if kind == "legacyfabric":
        L.append("    maven { url = 'https://maven.legacyfabric.net/' }")
    if kind == "forge":
        L.append("    maven { url = 'https://maven.minecraftforge.net/' }")
    if kind == "neoforge":
        L.append("    maven { url = '%s' }" % NEOFORGE_REPO)
    L += ["}", ""]
    if (gmaj, gmin) >= (6, 6):
        L += ["tasks.withType(JavaCompile).configureEach {",
              "    options.encoding = 'UTF-8'",
              "    options.release = %d" % spec["targetJdk"],
              "}", ""]
    else:
        # Gradle 4.10 上 options.release 不存在，且 sourceCompatibility 需先 apply java。
        # Gradle 2.14.1（FG1 专用）无 configureEach API，须用 .all，否则
        # "Could not find method configureEach() for arguments on task set"。
        task_each = ".all" if (gmaj, gmin) < (4, 9) else ".configureEach"
        L += ["apply plugin: 'java'", "",
              "sourceCompatibility = JavaVersion.VERSION_1_8",
              "targetCompatibility = JavaVersion.VERSION_1_8", "",
              "tasks.withType(JavaCompile)%s {" % task_each,
              "    options.encoding = 'UTF-8'",
              "}", ""]
    return "\n".join(L)


# ---------------------------------------------------------------------------
# loader.gradle：加载器专属 DSL
# ---------------------------------------------------------------------------
def loader_build(eid, ldr, spec):
    b = P["%s-%s" % (eid, ldr)]
    kind = spec["kind"]
    L = ["// yunyy %s / %s  (由 gen_eras.py 生成)" % (eid, ldr),
         "// 覆盖的 MC 版本见 gradle.properties 的 targets 项。", ""]

    if kind == "fabric":
        fab = spec["fabric"]
        mode = fab["mappingsMode"]
        L += [RESOLVE, "dependencies {",
              '    minecraft "com.mojang:minecraft:${mc}"']
        if mode == "yarn":
            L.append('    mappings "net.fabricmc:yarn:${mc}+build.${yb}:v2"')
        elif mode == "official":
            L.append("    mappings loom.officialMojangMappings()")
        # mode == none (26.x)：不写 mappings 行（长 id net.fabricmc.fabric-loom 已验证）
        L.append('    %s "net.fabricmc:fabric-loader:%s"' % (fab["loaderDep"], FABRIC_LOADER))
        L += ["}", ""]

    elif kind == "legacyfabric":
        # 与已验证通过的 e1/e2-legacyfabric 完全一致（legacy-looming 1.16.1）。
        L += ["// Legacy Fabric：legacy-looming 扩展 Loom 到 1.14 以前，映射用 Legacy Yarn。",
              RESOLVE, "dependencies {",
              '    minecraft "com.mojang:minecraft:${mc}"',
              '    mappings "net.legacyfabric:yarn:${mc}+build.${yb}:v2"',
              '    modImplementation "net.fabricmc:fabric-loader:${lv}"',
              "}", ""]

    elif kind == "forge":
        fg = spec["forge"]
        fam = fg["family"]
        if fam == "fg1":
            # FG1.2.3 + Gradle 2.14.1（探针 PASS：1.7.10-10.13.4.1614-1.7.10）。
            # plugin id 是 forge；UserExtension 有 runDir 但无 mappings，故不写 mappings 行。
            L += ["apply plugin: 'forge'", "", RESOLVE,
                  "minecraft {",
                  '    version = "${mc}-${lv}"',
                  "    runDir = 'run'",
                  "}", ""]
        elif fam == "fg2":
            # mappings 按 spec 走（e0b/c/d 各代不同），不再硬编码 20171003。
            snap = fg.get("mappings") or "snapshot_20171003"
            L += ["apply plugin: 'net.minecraftforge.gradle.forge'", "", RESOLVE,
                  "minecraft {",
                  '    version = "${mc}-${lv}"',
                  "    runDir = 'run'",
                  "    mappings = '%s'" % snap,
                  "}", ""]
        elif fam == "fg3":
            L += ["apply plugin: 'net.minecraftforge.gradle'", "", RESOLVE,
                  "dependencies {",
                  '    minecraft "net.minecraftforge:forge:${mc}-${lv}"',
                  "}",
                  "minecraft {",
                  "    mappings channel: 'snapshot', version: (snap ?: '20180921-1.13').toString()",
                  "}", ""]
        elif fam == "fg6":
            L += [RESOLVE,
                  "dependencies {",
                  '    minecraft "net.minecraftforge:forge:${mc}-${lv}"',
                  "}",
                  "minecraft {",
                  "    mappings channel: 'official', version: mc.toString()",
                  "}", ""]
        elif fam == "fg7":
            # 官方 FG7 MDK 原文（1.21.11 / 26.x 的 repositories 块）
            L += [RESOLVE,
                  "repositories {",
                  "    minecraft.mavenizer(it)",
                  "    maven fg.forgeMaven",
                  "    maven fg.minecraftLibsMaven",
                  "    mavenCentral()",
                  "}",
                  "dependencies {",
                  '    implementation minecraft.dependency("net.minecraftforge:forge:${mc}-${lv}")',
                  "}"]
            if fg["mappings"] == "official":
                L += ["minecraft {",
                      "    mappings channel: 'official', version: mc.toString()",
                      "}", ""]
            else:  # 26.x：官方 MDK 的 minecraft{} 只有 runs、无 mappings
                L += ["minecraft { }", ""]

    elif kind == "neoforge":
        L += [RESOLVE,
              "java { toolchain { languageVersion = JavaLanguageVersion.of(%d) } }" % spec["targetJdk"],
              "neoForge {",
              "    version = nf.toString()",
              "    mods {",
              "        yunyy { sourceSet sourceSets.main }",
              "    }",
              "}", ""]

    L += [SHARED_SOURCES]
    return "\n".join(L)


# ---------------------------------------------------------------------------
# settings.gradle
# ---------------------------------------------------------------------------
def settings_gradle(eid, ldr, spec):
    kind = spec["kind"]
    fam = spec.get("forge", {}).get("family")
    need_pm = kind in ("fabric", "legacyfabric", "neoforge") or fam in ("fg6", "fg7")
    lines = []
    if need_pm:
        # 顺序照抄已 PASS 的探针 settings.gradle / 官方 MDK，避免解析优先级漂移。
        FORGE = "        maven { url = 'https://maven.minecraftforge.net/' }"
        FABMC = "        maven { url = 'https://maven.fabricmc.net/' }"
        LEGACY = "        maven { url = 'https://maven.legacyfabric.net/' }"
        CLEAN = "        maven { url = '%s' }" % NEOFORGE_REPO
        CENTRAL = "        mavenCentral()"
        PORTAL = "        gradlePluginPortal()"
        if kind == "fabric":
            repos = [FABMC, CENTRAL, PORTAL]                     # fabric-example-mod / 探针
        elif kind == "legacyfabric":
            repos = [LEGACY, FABMC, CENTRAL, PORTAL]             # 已 PASS 的 e1/e2 旧文件
        elif kind == "neoforge":
            repos = [PORTAL, CLEAN, CENTRAL]                     # nf21 / nf26 探针
        else:                                                    # fg6 / fg7
            repos = [PORTAL, FORGE]                              # FG6 官方 MDK
        lines += ["// 插件标记仓库：只声明本加载器需要的源，避免撞不可达主机。",
                  "pluginManagement {", "    repositories {"] + repos + ["    }", "}", ""]
    lines += ["rootProject.name = 'yunyy-mv-%s-%s'" % (eid, ldr), "",
              "// 粒度是 (代,加载器)：同代不同加载器的 Gradle 主版本要求互斥。", ""]
    return "\n".join(lines)


# ---------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--era")
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()

    targets = DOC["targets"]
    count = 0
    for era in DOC["eras"]:
        eid = era["id"]
        if args.era and args.era != eid:
            continue
        mine = [t for t in targets if t["era"] == eid]
        loaders = sorted({t["loader"] for t in mine},
                         key=lambda x: LOADER_ORDER.index(x) if x in LOADER_ORDER else 99)
        for ldr in loaders:
            key = "%s-%s" % (eid, ldr)
            spec = P[key]
            mcs = [t for t in mine if t["loader"] == ldr]
            proj = os.path.join(ROOT, "era-" + key)
            files = {
                "settings.gradle": settings_gradle(eid, ldr, spec),
                "gradle.properties": loader_props(eid, ldr, mcs, spec),
                "build.gradle": head_block(spec) + root_build(eid, ldr, spec)
                                + "\napply from: 'loader.gradle'\n",
                "loader.gradle": loader_build(eid, ldr, spec),
            }
            if args.check:
                print("%-22s %2d 目标  gradle %-7s runJdk %-2d targetJdk %-2d %s" % (
                    "era-" + key, len(mcs), spec["gradle"], spec["runJdk"],
                    spec["targetJdk"], spec["kind"]))
                continue
            if os.path.isdir(proj):
                shutil.rmtree(proj)
            os.makedirs(proj, exist_ok=True)
            for rel, content in files.items():
                with open(os.path.join(proj, rel), "w", encoding="utf-8", newline="\n") as fh:
                    fh.write(content)
                count += 1
            print("%-22s %2d 目标  gradle %-7s runJdk %-2d targetJdk %-2d %s" % (
                "era-" + key, len(mcs), spec["gradle"], spec["runJdk"],
                spec["targetJdk"], spec["kind"]))
    print("\n%s %d 个文件" % ("校验" if args.check else "生成", count))


if __name__ == "__main__":
    main()
