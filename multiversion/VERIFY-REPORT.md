# yunyy 多版本骨架 · 配置阶段验证报告

> 生成时间：2026-11-14 14:03（Asia/Shanghai）
> 验证命令：`gradle --no-daemon tasks`（仅配置阶段，不编译、不产出 mod jar）
> 结果明细：`verify_results.json`；逐工程日志：`verify_logs/<name>.log`
> 说明：本报告记录「已执行」的验证事实，不代表任何修复已生效。

## 一、结论

25 个 `(代,加载器)` 工程中，配置阶段通过 **3 个**（e1-forge / e1-legacyfabric / e2-legacyfabric），失败 **22 个**。
失败**全部**集中在「工具链版本 / 生成器 DSL / 环境可达性 / 数据源」四类，**没有一例是 `(代,加载器)` 工程粒度或分层结构的错误**——骨架的结构决策已由 e1-forge(ForgeGradle 2.x) 与两个 legacyfabric(fabric-loom 1.16) 的通过得到验证。

但本轮同时暴露两个动摇骨架可信度的问题，必须先讲清（见第四节）：工具链版本矩阵系「按印象挑选」未经权威取证；26.x 既无 Yarn 也无 Mojang 官方映射，`loom.officialMojangMappings()` 对它无效。

## 二、完整结果（25 项）

| 工程 | 结果 | rc | 耗时 | 失败摘要 |
|---|---|---|---|---|
| e1-forge | PASS | 0 | 7s | tasks --all 26 任务；setupDecompWorkspace 另已 5m55s 通过 |
| e1-legacyfabric | PASS | 0 | 37s | fabric-loom 1.16.3 + legacy-looming 1.16.1 |
| e2-fabric | FAIL | 1 | 94.6s | A problem occurred configuring root project 'yunyy-mv-e2-fabric'. > Failed to provide co |
| e2-forge | FAIL | TIMEOUT | 240.4s | no-daemon tasks JDK: C:\Program Files\Eclipse Adoptium\jdk-8.0.504.1-hotspot GRADLE: 5.6 |
| e2-legacyfabric | PASS | 0 | 111.3s |  |
| e3-fabric | FAIL | 1 | 56.7s | A problem occurred configuring root project 'yunyy-mv-e3-fabric'. > Failed to provide co |
| e3-forge | FAIL | 1 | 95.1s | A problem occurred evaluating script. > version |
| e4-fabric | FAIL | 1 | 71.0s | A problem occurred configuring root project 'yunyy-mv-e4-fabric'. > Failed to notify pro |
| e4-forge | FAIL | 1 | 60.8s | A problem occurred evaluating script. > version |
| e5-fabric | FAIL | 1 | 113.3s | A problem occurred configuring root project 'yunyy-mv-e5-fabric'. > Could not resolve al |
| e5-forge | FAIL | 1 | 19.0s | A problem occurred evaluating script. > version |
| e6-fabric | FAIL | 1 | 169.3s | A problem occurred configuring root project 'yunyy-mv-e6-fabric'. > Failed to setup Mine |
| e6-forge | FAIL | 1 | 58.9s | A problem occurred evaluating script. > Failed to apply plugin 'net.minecraftforge.gradl |
| e7-fabric | FAIL | 1 | 196.6s | Gradle build daemon has been stopped: since the JVM garbage collector is thrashing |
| e7-forge | FAIL | 1 | 50.8s | A problem occurred evaluating script. > version |
| e7-neoforge | FAIL | TIMEOUT | 120.7s | C:\Program Files\Java\jdk-17 GRADLE: 8.10.2 To honour the JVM settings for this build a  |
| e8-fabric | FAIL | 1 | 24.5s | Plugin [id: 'fabric-loom', version: '0.16.14'] was not found in any of the following sou |
| e8-forge | FAIL | 1 | 26.7s | A problem occurred evaluating script. > version |
| e8-neoforge | FAIL | TIMEOUT | 120.8s | ram Files\Java\jdk-21.0.12.1 GRADLE: 8.10.2 To honour the JVM settings for this build a  |
| e9-fabric | FAIL | 1 | 100.4s | An exception occurred applying plugin request [id: 'fabric-loom', version: '1.7.4'] > Fa |
| e9-forge | FAIL | 1 | 70.3s | A problem occurred evaluating script. > version |
| e9-neoforge | FAIL | TIMEOUT | 120.5s | ram Files\Java\jdk-21.0.12.1 GRADLE: 8.14.2 To honour the JVM settings for this build a  |
| e10-fabric | FAIL | 1 | 68.6s | A problem occurred configuring root project 'yunyy-mv-e10-fabric'. > Failed to setup Min |
| e10-forge | FAIL | 1 | 21.4s | A problem occurred evaluating script. > Failed to apply plugin 'net.minecraftforge.gradl |
| e10-neoforge | FAIL | TIMEOUT | 120.8s | Microsoft\jdk-25.0.4.7-hotspot GRADLE: 9.7.0 To honour the JVM settings for this build a |

## 三、失败分类（按根因，带原文证据）

### A. ForgeGradle 3+ 的 DSL 系统性错误（e3/e4/e5/e7/e8/e9-forge）
- 报错原文：`A problem occurred evaluating script. > version`（e3-forge `loader.gradle line: 17`，另有 `Missing 'minecraft' dependency entry.`）。
- 根因：`tools/gen_eras.py` 的 `loader_build()` 中 forge 分支（约 243-256 行）**对所有代际都生成 e1 的 FG2.x 旧 DSL** `minecraft { version = "${mc}-${lv}"; runDir = 'run'; mappings = '...' }`。
- 字节码取证：FG3/4/5 的 `net.minecraftforge.gradle.common.util.MinecraftExtension` 只有 `getProject()/runs()/propertyMissing()/setMappings()/mappings(String,String)/mappings(Map)/getMappingChannel()` 等方法，**无 `version`、无 `runDir`**；`propertyMissing(String,Object)` 在 value 非 Closure 时直接 `throw new MissingPropertyException(name)` → 即 `> version` 的由来。
- 官方 MDK 权威写法（已下载验证）：`1.17.1-37.1.1`(FG5.1, Gradle 7.2) 与 `1.20.1-47.2.0`(FG6, Gradle 8.1.1) 均为 `dependencies { minecraft "net.minecraftforge:forge:${mc}-${lv}" }` + `minecraft { mappings channel: 'official', version: '${mc}' }`。
- 修复方向：按 FG 主版本分流 DSL；e1 保持旧写法，e2+ 改用 MDK 写法。注意 e2 首个目标 1.13.2 的 version json **无 client_mappings**（官方映射自 1.14.4 起），该代须用 MCP `stable`/`snapshot`，不能照抄 official。

### B. ForgeGradle 与 Gradle 版本不匹配（e6/e10-forge）
- e6 原文：`Found Gradle version Gradle 8.10.2. Versions Gradle 8.0 and newer are not supported. Use ForgeGradle 6 or newer for Gradle 8.0+ support.`（配置表 e6 用 FG `5.+` 却配 Gradle 8.10.2，自相矛盾）。
- e10 原文：`Found Gradle version Gradle 9.7.0. Versions Gradle 9.0 and newer are not supported yet.`（FG6 不支持 Gradle 9.x）。
- 修复方向：e6~e9 的 FG 统一到 6.x 配 Gradle 8.x；e10 的 Gradle 需从 9.7 降到 FG6 支持的上限，或该代 Forge 暂标「不可配置」。ForgeGradle 稳定版实测：FG5 最高 5.1.77、FG6 最高 6.0.54。

### C. Loom 版本号凭印象填错（e8-fabric）
- 原文：`Plugin [id: 'fabric-loom', version: '0.16.14'] was not found`。
- 取证：`maven.fabricmc.net/fabric-loom/fabric-loom.gradle.plugin/maven-metadata.xml` 实测 921 个版本，**0.16.x 根本不存在**（只有 1.6.x）。稳定版真实分布：0.4~0.13 与 1.0~1.19（最高 1.19.4）。
- 修复方向：换成对 1.20.5 + Gradle 8.10.2 真实可用的 Loom 版本，且必须先查证再写。

### D. 老 Loom 工具链 bug（e2/e3/e4/e5/e6/e7/e9-fabric）
- e2/e3：`Expected BEGIN_OBJECT but was STRING`。字节码取证：Loom 0.5.43/0.6.59 的 `DownloadUtil.downloadIfChanged` 主动 `setRequestProperty("Accept-Encoding","gzip")` 却无 `GZIPInputStream` 直接落盘；现 `launchermeta.mojang.com` 对带 AE:gzip 的请求返回压缩体 → gson 见乱码首字符非 `{`。**已预填** `.gradlehome/caches/fabric-loom/version_manifest.json`（纯文本 210787 B、mtime=2030 触发 304 分支）修复，但批量 job 在预填前启动，需重跑才体现。
- e4(1.17)：`ArrayIndexOutOfBoundsException: Index -1 out of bounds for length 2` @ `net.fabricmc.stitch...JarMerger.lambda$merge$2`（老 ASM 处理 1.17 字节码）。
- e5(1.19)：`io.netty:netty-transport-native-epoll:4.1.77.Final has more than one client module definitions.`
- e6(1.20)：`Failed to setup Minecraft, java.lang.RuntimeException: Failed to remap minecraft`。
- e7(1.20.2)：`Gradle build daemon has been stopped: since the JVM garbage collector is thrashing`（内存）。
- e9(1.21.2 + Gradle 8.14.2)：`'org.gradle.api.problems.ProblemReporter ...Problems.forNamespace(String)'`（Loom 1.7.4 与 Gradle 8.14 的 API 不兼容）。
- 共性：LOOM 表里 e2~e9 挑的都是**当代最早期的 Loom**，各自踩了不同时期的已知 bug。修复方向是把每代 Loom 抬到「该 MC 版本 + 该 Gradle」组合真实可用的版本，而非逐 bug 打补丁。

### E. e10-fabric 设计前提错误（26.x 无任何映射）
- 原文：`Failed to find official mojang mappings for 26.1`。
- 取证：`launchermeta.mojang.com` version json 中 26.1/26.2 的 `downloads` 只有 `client`/`server`，**无 `client_mappings`/`server_mappings`**；1.21.11 与 1.14.4 都有。`meta.fabricmc.net/v2/versions/yarn/26.x` 也为空数组。
- 结论：26.x **既无 Yarn 也无 Mojang 官方映射**，`loom.officialMojangMappings()` 对它无效。这不是版本号能修的，是骨架把「26.x 用 official 映射」当成已知事实的认知错误，需单独调研 26.x 的映射机制或决策是否支持该代。

### F. NeoForge 不可达 + 占位符（e7/e8/e9/e10-neoforge）
- 全部 TIMEOUT 120s，日志只有 JVM fork 提示。`maven.neoforged.net` 本机 DNS 污染（173.252.88.67 / IPv6 face:b00c）TCP 超时，是已记录的环境限制。
- 数据质量：`targets.json` 里 neoforge 的 `loaderVersion` 是 `'>=20.2'` / `'>=21.2'` / `'>=26.1'` 这类**范围占位符**，不是真实版本号，不能直接喂给 `neoForge { version = lv }`。

### G. e2-forge TIMEOUT（FG `3.+` 动态版本）
- 240s 超时，日志仅 `To honour the JVM settings...`。Gradle 5.6.4/JDK8 解析 `ForgeGradle:3.+` 动态版本疑似卡住；应钉死已缓存的 `3.0.197`。

## 四、动摇骨架的两个问题（需先决策，不宜盲改）

1. **工具链版本矩阵未经权威取证**：`gen_eras.py` 的 `GRADLE`/`LOOM`/`ERA_BUILD`(ForgeGradle/mappings) 表是按印象挑选的，本轮 22 个失败里至少 C、D、B 三类直接源于此（0.16.14 是硬证据）。继续逐个试错凑版本号，等于重复「先改了再说」。
2. **26.x 映射缺失**：e10 的 fabric/forge 都建立在「有 official 映射」的前提上，实测不成立。

另：`verify_eras.py` 的 Windows 进程树死锁已修复（`Popen`+日志文件+`taskkill /F /T`，`--resume` 可用），Loom gzip 缓存预填已落地但需重跑老 Loom 工程才生效。

## 五、下一步方向（待确认）

- 方向 1（推荐）：先从官方 MDK + maven 元数据建立「每个 `(代,加载器)` 的权威构建配置矩阵」（Loom 版本 × MC × Gradle、ForgeGradle × Gradle、mappings 代际、neoforge 真实版本号），再一次性改对 `gen_eras.py` 并全量重跑。符合「必须完全理解相关知识再进行修复」，但取证工作量大。
- 方向 2：先打通一个垂直切片（如 e1-forge 或单代 fabric），把「配置 → 编译 → 产物」全链路跑通，再横向铺开；能更早暴露 core 层 Java 8 阻断项（`java.net.http` 312 处 / `isBlank` 292 处）与 mccore 的 26.2 映射名依赖。
- 方向 3：单独决策 26.x 是否纳入——若无任何公开映射，需调研 Mojang 26.x 新机制或明确放弃该代。

