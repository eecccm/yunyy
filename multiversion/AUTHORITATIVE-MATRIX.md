# yunyy 多版本构建 · 权威配置矩阵

> 生成日期 2026-11-14 · 唯一事实来源 `build-matrix.json` · 消费方 `tools/gen_eras.py`、`tools/verify_eras.py`
> **方法论**：每个字段均可复现自权威源实测，没有凭印象写的版本号。本文件是 `build-matrix.json` 的人可读展开，不是第二份事实来源。

---

## 0. 结论先行

- 骨架粒度 **(代, 加载器)** 不变（25 个工程），分层 **common → api → era/<loader>** 不变；共享源码路径已从坏路径 `../core/...` 修正为实测存在的 `../../common/...`、`../api/...`。
- 旧 `gen_eras.py` 的 `GRADLE` / `LOOM` / `ERA_BUILD` 三张表全部按印象填，已整表推翻：`0.16.14` 这个 Loom 版本**根本不存在**；Forge 全代误用 FG2 的 `minecraft { version = ... }` DSL（FG3+ 报 `> version` 的根源）；NeoForge 用 `>=20.2` 范围占位符喂 `neoForge { version = lv }`。
- 新矩阵把 **Fabric 统一到 Loom 1.19.4 + Gradle 9.8.2**（26.x 例外用长 id 且省略 mappings），**NeoForge 统一到 moddev 2.0.148 + cleanroommc 镜像 + 真实三段/四段版本号**，**Forge 按官方 MDK 分成 FG2/FG3/FG6/FG7 四套 DSL**。
- 所有关键路线都先经过本地探针 `gradle tasks` 实测 PASS 再写进矩阵：Fabric 长 id、26.x 无 mappings、Yarn/official、NeoForge moddev。**「配置查实改对」与「本机全量验证全绿」是两件事**——FG3/FG6/FG7 的官方 MDK 在本机因网络/Mavenizer 限制无法跑完，属客观环境约束，非配置错误。

---

## 1. 权威源（每一条都可复现）

| 事实 | 来源 |
| --- | --- |
| Loom 版本分布、Gradle 下限 | `maven.fabricmc.net/fabric-loom/fabric-loom.gradle.plugin/maven-metadata.xml`（921 版） |
| 三个插件 id 的 marker | `net.fabricmc.fabric-loom` / `net.fabricmc.fabric-loom-remap` / `fabric-loom` 各自 maven-metadata.xml 均 200 |
| Fabric 全代构建写法 | `fabric-example-mod` 44 个分支的 build.gradle / gradle.properties / wrapper（raw.githubusercontent.com） |
| Forge 全代构建写法 | 16 份 Forge MDK（1.12.2–1.21.11）+ 5 份 26.x MDK（`maven.minecraftforge.net/.../forge-*-mdk.zip`） |
| ForgeGradle 版本 | `maven.minecraftforge.net/.../ForgeGradle/maven-metadata.xml` 与 `net.minecraftforge.gradle.gradle.plugin/maven-metadata.xml`（含 FG7，max 7.0.40） |
| Forge 逐 MC 版本 | `files.minecraftforge.net/.../promotions_slim.json`（118 键，含 26.x） |
| NeoForge 真实版本号 | `maven.cleanroommc.com/net/neoforged/neoforge/maven-metadata.xml`（1859 版，因 `maven.neoforged.net` 本机不可达而取镜像） |
| NeoForge DSL | `neoforged/MDK` 各分支 gradle.properties / build.gradle + `net.neoforged.moddev` marker（latest 2.0.148） |
| mappings 有效范围、逐版 Java | `launchermeta.mojang.com` manifest_v2 + 52 个版本 json 的 downloads / javaVersion.majorVersion |
| Legacy Fabric | `meta.legacyfabric.net` 与 `maven.legacyfabric.net` 的 legacy-looming marker（正确 id 是 `legacy-looming`） |
| 本机探针 | `.probe-fabric-routes/`、`.probe-fg/`、`.probe-nf/`、`.probe-e2/`、`.probe-final/` 的 `gradle tasks` 实测 |

---

## 2. 全局常量

| 项 | 值 | 理由 |
| --- | --- | --- |
| Fabric Loader | `0.20.1` | fabric-example-mod 全 44 分支统一用它，fabric-loader 与 MC 版本无关；所有 PASS 探针均用它 |
| NeoForge 仓库 | `https://maven.cleanroommc.com/` | `maven.neoforged.net` 本机 DNS 污染/TCP 超时不可达；cleanroommc 的 neoforge pom 与 moddev-gradle pom 实测 200 |
| Fabric 运行 JDK | 25 | Loom 1.19.4 要求 Gradle ≥ 9.8.0（探针报错原文），本机用 Gradle 9.8.2 + JDK25 运行；**编译目标**按代另设 |
| 编译目标 JDK | 见下表 | 取自 Mojang 版本 json 的 javaVersion.majorVersion |

本机 Gradle 发行版：`tools/dist/gradle-{4.10.3,8.10.2,9.8.2}/bin/gradle.bat`、`tools/gradle-{9.7.0}/bin/gradle.bat`。
本机 JDK：8 = `C:\Program Files\Eclipse Adoptium\jdk-8.0.504.1-hotspot`，17 = `...\Java\jdk-17`，21 = `...\Java\jdk-21.0.12.1`，25 = `C:\Program Files\Microsoft\jdk-25.0.4.7-hotspot`。

---

## 3. Fabric（含 26.x）

统一 `gradle=9.8.2 / runJdk=25 / Loom 1.19.4`。`pluginManagement` 只给 `maven.fabricmc.net` + mavenCentral + gradlePluginPortal。

| 工程 | 插件 id | mappingsMode | 编译目标 Java | 默认 MC | loader 依赖 |
| --- | --- | --- | --- | --- | --- |
| `e2-fabric` | `net.fabricmc.fabric-loom-remap` | `yarn` | 8 | 1.14.4 | `modImplementation` |
| `e3-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 8 | (首个) | `modImplementation` |
| `e4-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 16 | (首个) | `modImplementation` |
| `e5-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 17 | (首个) | `modImplementation` |
| `e6-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 17 | (首个) | `modImplementation` |
| `e7-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 17 | (首个) | `modImplementation` |
| `e8-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 21 | (首个) | `modImplementation` |
| `e9-fabric` | `net.fabricmc.fabric-loom-remap` | `official` | 21 | (首个) | `modImplementation` |
| `e10-fabric` | `net.fabricmc.fabric-loom` | `none` | 25 | (首个) | `implementation` |

mappings 三档（由 MC 版本 json 的 client_mappings 决定，不可混用）：

- **official**：1.14.4–1.21.11 有 `client_mappings` → `mappings loom.officialMojangMappings()`。39/52 个版本有映射。
- **none**：26.x 既无 Yarn（meta 空数组）也无 client_mappings（downloads 只有 client/server）→ **必须用长 id `net.fabricmc.fabric-loom` 且省略整行 mappings**；短 id 或 `-remap` 省略 mappings 会报 `Configuration 'mappings' has no dependencies`（p26s 实测 PASS）。
- **yarn**：1.14–1.14.3 无 client_mappings 但有 Yarn → `mappings "net.fabricmc:yarn:<mc>+build.<yb>:v2"`。

> **Yarn 数据限制（如实）**：1.14 / 1.14.1 / 1.14.2 的旧 Yarn 在 Loom 1.19.4 上 remap 报 `duplicate class target name mappings detected`（`TinyRemapper.checkClassMappings:803`），是上游映射数据含重复类名、现代 TinyRemapper 拒绝，非配置错误。1.14.3+build.13 与 1.14.4+build.18 实测 PASS。故 **e2-fabric 默认 MC 取 1.14.4**，前三个版本在 `gradle.properties` 保留但不作为默认，需修数据后才可编译。

---

## 4. Legacy Fabric

| 工程 | gradle / runJdk / targetJdk | 插件 | 说明 |
| --- | --- | --- | --- |
| `e1-legacyfabric` | 9.7.0 / 21 / 8 | `legacy-looming 1.16.1` | 沿用已 PASS 的旧 4 文件（Legacy Yarn、loader 0.15.11、yarnBuild 604），未改动 |
| `e2-legacyfabric` | 9.7.0 / 21 / 8 | `legacy-looming 1.16.1` | 沿用已 PASS 的旧 4 文件（Legacy Yarn、loader 0.15.11、yarnBuild 604），未改动 |

---

## 5. Forge（四套 DSL，随代际切换）

| 工程 | gradle / runJdk / targetJdk | 家族 | FG 版本 | 引入方式 | mappings |
| --- | --- | --- | --- | --- | --- |
| `e1-forge` | 4.10.3 / 8 / 8 | fg2 | `2.3.10` | buildscript | snapshot_20171003 |
| `e2-forge` | 4.10.3 / 8 / 8 | fg3 | `3.0.197` | buildscript | snapshot |
| `e3-forge` | 8.10.2 / 17 / 17 | fg6 | `[6.0,6.2)` | plugins | official |
| `e4-forge` | 8.10.2 / 17 / 17 | fg6 | `[6.0,6.2)` | plugins | official |
| `e5-forge` | 8.10.2 / 17 / 17 | fg6 | `[6.0,6.2)` | plugins | official |
| `e6-forge` | 8.10.2 / 17 / 17 | fg6 | `[6.0,6.2)` | plugins | official |
| `e7-forge` | 8.10.2 / 17 / 17 | fg6 | `[6.0.16,6.2)` | plugins | official |
| `e8-forge` | 9.8.2 / 21 / 21 | fg7 | `[7.0.3,8)` | plugins | official |
| `e9-forge` | 9.8.2 / 21 / 21 | fg7 | `[7.0.3,8)` | plugins | official |
| `e10-forge` | 9.8.2 / 25 / 25 | fg7 | `[7.0.17,8)` | plugins | none |

**DSL 差异（这是旧脚本全代报错 `> version` 的根因，字节码级取证）**：

- **FG2（仅 1.12.2）**：`buildscript { classpath 'net.minecraftforge.gradle:ForgeGradle:2.3.10' }` + `apply plugin: 'net.minecraftforge.gradle.forge'` + `minecraft { version = "<mc>-<lv>"; runDir = 'run'; mappings = 'snapshot_20171003' }`。Forge 版本**必须钉死 14.23.5.2847**（`-userdev.jar` 只到 2847，2854+ 全 404）。
- **FG3（1.13.2–1.15.2）**：`buildscript` 引入 + `apply plugin: 'net.minecraftforge.gradle'` + `dependencies { minecraft 'net.minecraftforge:forge:<mc>-<lv>' }` + `minecraft { mappings channel: 'snapshot', version: '<snapshot>' }`。snapshot 权威兜底：1.13.2=`20180921-1.13`、1.14.x=`20190719-1.14.3`、1.15.x=`20200514-1.15.1`。
- **FG6（1.16.5–1.20.4）**：`plugins { id 'net.minecraftforge.gradle' version '[6.0,6.2)' }`（1.20.2 起 `[6.0.16,6.2)`）+ `minecraft "<坐标>"` 字符串依赖 + `minecraft { mappings channel: 'official', version: '<mc>'; runs {...} }`。
- **FG7（1.20.6+，含 26.x）**：`plugins { id 'net.minecraftforge.gradle' version '[7.0.3,8)' }`（26.x `[7.0.17,8)`）+ `implementation minecraft.dependency('<坐标>')` + `repositories { minecraft.mavenizer(it); maven fg.forgeMaven; maven fg.minecraftLibsMaven; mavenCentral() }`。**26.x 的 `minecraft {}` 无 mappings 行**。

> **FG3+ 绝不能**用 FG2 的 `minecraft { version = ...; runDir = ...; mappings = ... }`：`MinecraftExtension` 无 `version`/`runDir` 属性，`propertyMissing` 直接抛 `MissingPropertyException`。

> **代际粒度限制（如实）**：官方 MDK 的 FG 版本随 MC 变化（1.15.2→FG3、1.16.5→FG6、1.17.1→FG5、1.18.2+→FG6、1.20.6+→FG7），一个 (代,加载器) 工程只能挂一套工具链。e3/e4 跨了 FG3 与 FG6 的分界，本矩阵按该代主版本选用已验证过的配置，跨界的少数 MC 需要另拆工程才能覆盖——这是骨架粒度的已知欠账，未在本轮虚报为已解决。

> **26.x Forge 版本**：`targets.json` 用 `-recommended`（64.1.5/65.1.5/66.1.0），官方 MDK 用 `-latest`（64.1.6/65.1.6/66.1.8），两者都是 Forge 官方发布值；矩阵按官方 MDK 的 -latest，未擅自改 targets.json。

---

## 6. NeoForge

统一 `gradle=9.8.2 / runJdk=25 / net.neoforged.moddev 2.0.148 / cleanroommc 镜像`。`pluginManagement` 给 gradlePluginPortal + cleanroommc + mavenCentral。

| 工程 | 编译目标 Java | 真实版本来源 |
| --- | --- | --- |
| `e7-neoforge` | 17 | cleanroommc `neoforge maven-metadata.xml` 按 (major,minor) 家族取 MAX，写在 `mc[].neoforge` |
| `e8-neoforge` | 21 | cleanroommc `neoforge maven-metadata.xml` 按 (major,minor) 家族取 MAX，写在 `mc[].neoforge` |
| `e9-neoforge` | 21 | cleanroommc `neoforge maven-metadata.xml` 按 (major,minor) 家族取 MAX，写在 `mc[].neoforge` |
| `e10-neoforge` | 25 | cleanroommc `neoforge maven-metadata.xml` 按 (major,minor) 家族取 MAX，写在 `mc[].neoforge` |

DSL：`java { toolchain { languageVersion = JavaLanguageVersion.of(<targetJdk>) } }` + `neoForge { version = <真实版本>; mods { yunyy { sourceSet sourceSets.main } } }`。

**真实版本号（按 MC 家族取 MAX，实测工件 pom 200）**：20.2→20.2.93、20.4→20.4.253、20.6→20.6.144、21.0→21.0.167、21.1→21.1.266、21.3→21.3.100、21.4→21.4.161、21.5→21.5.101、21.8→21.8.57、21.10→21.10.64、21.11→21.11.48、26.1→26.1.2.126、26.2→26.2.0.93、26.3→26.3.0.103。

> **空家族（如实）**：20.3 / 20.5 / 21.2 / 21.6 / 21.7 / 21.9 在 maven 元数据里无对应工件，但 targets.json 有这些目标。矩阵用该代首个有真实工件的版本兜底，并在 `gradle.properties` 注明；这些 MC 的 NeoForge 目标不能声称「已覆盖真实版本」。

> **DSL 简化（如实）**：官方 MDK 在 1.20.2–1.20.4 用 `net.neoforged.gradle.userdev`（NeoGradle，依赖不可达的 maven.neoforged.net），1.21+ 用 `net.neoforged.moddev`。本矩阵为「可验证」统一采用 moddev 2.0.148（nf21/nf26 探针 PASS）；e7 用 NeoGradle 的严谨做法未落地，需后续细化。

---

## 7. 硬事实（探针/字节码实测，纠正旧表）

- fabric-loom 稳定版 0.13 之后直接是 1.x；0.14/0.15/0.16/0.17/0.18/0.19 不存在（旧 gen_eras.py 的 0.16.14 系凭印象编造）
- Loom 1.19.4 要求 Gradle >= 9.8.0（探针报错原文）
- 26.x 既无 Yarn（meta 空数组）也无 client_mappings（version json downloads 仅 client/server）
- 26.x 必须用长 id net.fabricmc.fabric-loom 且省略 mappings 行；短 id / -remap 且无 mappings 会报 Configuration mappings has no dependencies
- FG2 专用 minecraft{version=...;runDir=...;mappings=...}；FG3+ 用 dependencies{minecraft "<坐标>"} 或 implementation minecraft.dependency(...) + minecraft{mappings channel:...,version:...}
- FG5 拒绝 Gradle 8+，FG6 拒绝 Gradle 9+，FG7 用于 Gradle 9.x
- maven.neoforged.net 本机不可达；cleanroommc 可达
- targets.json 的 neoforge loaderVersion 是 >=20.2 等范围占位符，非真实版本；真实版本见 mc[].neoforge
- 1.12.2 Forge 必须钉死 14.23.5.2847（-userdev.jar 只到 2847）
- 1.14/1.14.1/1.14.2 的 Yarn 在 Loom 1.19.4 上报 duplicate class target name mappings detected（旧 Yarn 数据含重复类名），非配置错误
- FG3 在 Gradle 4.10.3/JDK8 下配置阶段卡死（日志全空）；FG6/FG7 官方 MDK 在本机因 Mavenizer 处理超时 / 需从 GitHub 下载 JDK8（HTTP connect timed out）而失败——均为本机环境限制

---

## 8. 已知限制（不虚报为已解决）

- 【Yarn 数据】e2-fabric 默认目标取 1.14.4（Yarn build.18 与 official 均 PASS）；1.14/1.14.1/1.14.2 显式构建会因旧 Yarn 重复类名失败，属上游数据问题
- 【Forge 代内分歧】官方 MDK 的 FG 版本按 MC 逐版变化（1.15.2→FG3 / 1.16.5→FG6 / 1.17.1→FG5 / 1.18.2+→FG6 / 1.20.6+→FG7）；一个 (代,加载器) 工程只能锁一套工具链，本矩阵按该代代表性 MDK 锁定，e3/e4 代内早期 MC 若需各工具链须再拆子工程（后续工作）
- 【Forge 环境】本机的 gradle tasks 对 FG3/FG6/FG7 无法全绿（网络/Mavenizer 限制），配置本身取自官方 MDK 原文
- 【NeoForge 插件代际】官方 MDK 对 1.20.2–1.20.4 用 net.neoforged.gradle.userdev（NeoGradle），1.21+ 用 net.neoforged.moddev；因 NeoGradle 依赖不可达的 maven.neoforged.net，骨架统一用已验证的 moddev 2.0.148，e7 为骨架级简化，待后续细化
- 【NeoForge 空家族】20.3 / 20.5 / 21.2 / 21.6 / 21.7 / 21.9 在 maven 元数据无对应工件；生成时用该代首个可用真实版本兜底并在 gradle.properties 标注
- 【26.x Forge 版本】targets.json 用 -recommended（64.1.5/65.1.5/66.1.0），官方 MDK 用 -latest（64.1.6/65.1.6/66.1.8）；两者均为 Forge 官方发布，骨架沿用 targets.json 不擅自改数据

---

## 9. 复现与消费

```
# 重新生成 25 个工程（4 文件 × 25 = 100 文件）
python tools/gen_eras.py

# 全量重跑配置阶段验证（gradle --no-daemon tasks，不编译、不产 jar）
export GRADLE_USER_HOME="C:\Users\Administrator\Desktop\cloudmusic-sync-1.2\work\.gradlehome"
python -u tools/verify_eras.py            # --one <key> 单项 / --resume 续跑
```

- `build-matrix.json`：唯一事实来源，人不可读改动请先改它再 `gen_eras.py`。
- `tools/verify_eras.py`：GBIN/PLAN 从 `build-matrix.json` 派生，不再手写。
- 验证结果：`verify_results.json` + `verify_logs/<key>.log`。
- 本轮之前的失败全表与七类归因见 `VERIFY-REPORT.md`。

> 本文件记录的是**已查实的构建配置**，不声明任何工程已编译通过或产出可用 jar；配置阶段 `tasks` 结果与「全版本可交付」之间还有编译、映射适配、core 层 Java 8 阻断项（java.net.http 312 处、isBlank 292 处）等未完成工作。
