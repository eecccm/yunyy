# 低版本逐版 mappings 解析 + 运行时验证报告（取证 + 诚实边界，未部署/未改源码）

> 状态：第④项取证报告。未改任何源码/配置/实例，未 commit。
> 范围：≥1.7 正式版中的低版本段（e0a 1.7.x、e0b 1.8.9、e0c 1.9–1.11.2、e0d 1.12–1.12.1、e1 1.12.2）。

## 一、结论先行

- **逐版 mappings 字段解析：已做，发现 1 个真实缺口**（legacyfabric-1.7.9 无 yarn build），其余字段齐全。
- **真实的逐版 remap / 编译：未做**——骨架工程只跑过 `gradle tasks`（配置阶段），从未跑 `build`，mappings 能否实际下载 + 反混淆 + remap 未验证。
- **运行时验证：未做，且有硬阻塞**——本机确有低版本真实实例，但**全部未部署 yunyy jar**（只有 OptiFine），现有打包产物只有 26.2 三加载器；要验证必须把 jar 部署进真实游戏实例（危险动作），未经授权不做，如实标注。

## 二、逐版 mappings 字段解析（离线可定，带证据）

### 2.1 低版本 target 分布（`targets.json`）
| era | MC | target 数 | 加载器 |
|---|---|---|---|
| e0a | 1.7.2–1.8.8 | 22 | forge, legacyfabric |
| e0b | 1.8.9 | 2 | forge, legacyfabric |
| e0c | 1.9–1.11.2 | 9 | forge, legacyfabric |
| e0d | 1.12–1.12.1 | 2 | forge |
| e1 | 1.12.2 | 2 | forge, legacyfabric |

### 2.2 Legacy Fabric Yarn build 覆盖（23 个低版本 target）
- 22 个有 `yarnBuild`（1.7.10=603，1.8.6=603，其余=604）。
- **缺口：`legacyfabric-1.7.9` 的 `yarnBuild = None`**。
  - 游戏支持：`legacyfabric-game.json` 76 条中含 `1.7.9` → Legacy Fabric 游戏侧支持。
  - 但联网查 `https://maven.legacyfabric.net/net/legacyfabric/yarn/1.7.9/maven-metadata.xml` → **HTTP 404**，即该版本无可用 Legacy Yarn 映射 artifact。
  - 结论：`1.7.9` 是「游戏支持但映射不可得」，与 `targets.json` 里 `yarnBuild=None` 的现状一致，数据诚实反映了物理缺口，无需改动。

### 2.3 Forge mappings 代际（工程配置，来自 `build-matrix.json`）
| 工程 | FG | mappings | defaultMc |
|---|---|---|---|
| e0a-forge | 1.2.3 / Gradle 2.14.1 | 无（FG1 UserExtension 无 mappings，探针 PASS） | 1.7.10 |
| e0b-forge | 2.1.6 | snapshot_20151107 | 1.8.9 |
| e0c-forge | 2.2.5 | snapshot_20160531 | 1.9.4 |
| e0d-forge | 2.3.10 | snapshot_20170624 | 1.12.1 |
| e1-forge | 2.3.10 | snapshot_20171003 | 1.12.2 |

每个工程的 defaultMc 都是配置阶段 `gradle tasks` 实测 PASS 的版本；逐版本 mappings 号（如 1.9.4 是否真用 snapshot_20160531 可解）未逐一验证。

## 三、逐版 remap / 编译：未做（诚实边界）

- 32 个工程的验证全部是 `gradle tasks`（配置阶段），证据见 `MULTIVERSION-1.7-REPORT.md`、`verify_results*.json`。
- 真正编译需跑 `gradle build` / `compileJava`，会触发 mappings 下载、MC jar 反混淆、remap、字节码编译——在 1.7–1.12 老工具链上耗时极长且高度依赖网络（此前 e2 单个依赖树解析就需 100s+）。
- 本次不做逐版 build，不宣称任何低版本「能编译出可用 jar」。

## 四、运行时验证：未做（硬阻塞，需授权）

### 4.1 本机确有低版本真实实例（`MC/MC/profiles/`）
`1.7.10-Forge 10.13.4.1614`、`1.8-Forge 11.14.4.1577`、`1.9.4-Forge_12.17.0.2317-LiteLoader`、`1.12.2-Forge 14.23.5.2864`、`1.16.5-Fabric 0.20.1`、`1.16.5-Forge 36.2.42`。

### 4.2 但全部未部署 yunyy jar
| 实例 | mods 目录内容 | yunyy jar |
|---|---|---|
| 1.7.10-Forge | OptiFine 1.7.10 | 无 |
| 1.8-Forge | 空 | 无 |
| 1.9.4-Forge | 空 | 无 |
| 1.12.2-Forge | 空 | 无 |
| 1.16.5-Fabric | optifabric + OptiFine | 无 |
| 1.16.5-Forge | OptiFine | 无 |

现有打包产物仅 `work/out/` 下 3 个 26.2 jar（fabric/forge/neoforge）。→ 低版本运行时验证需要：① 把 mccore/loader 层针对该版本真正编译打包成 jar（尚未做过，见第三节）；② 把 jar 部署进真实游戏实例并启动（改动用户游戏环境，属危险动作）。

### 4.3 决定
**不擅自部署 jar、不擅自启动低版本游戏实例。** 运行时验证结论：26.2 三加载器已实测通过（b109 等历史证据）；低版本运行时**未验证**，如实标注，不虚报。

## 五、若要继续运行时验证（需用户明确授权）

1. 选一个目标版本（建议 1.12.2-Forge，工具链最成熟），跑 `gradle build` 产出 jar（耗时 + 网络）。
2. 部署 jar 到该实例的 mods 目录（需授权；可先备份）。
3. 用 `launch_instance.py` 或官方启动器启动，观察日志与播放链路。
4. 逐版本重复；每版可能遇到 API 断裂点（mccore 55 文件 `import net.minecraft`，映射名随代际变化）。

## 六、边界声明

- 未改源码、未改 targets.json/build-matrix.json、未改任何游戏实例、未 commit。
- 逐版 mappings 的「字段解析」已完成；「实际 remap/编译」与「运行时验证」未做并已说明理由。
- 1.7.9 映射缺口是查证到的事实，不是推测。
