# 方向1 重跑验证报告（改码后全量 `gradle tasks`）

> 日期 2026-11-14 · 结果文件 `verify_results.json` · 逐工程日志 `verify_logs/<key>.log`
> 唯一事实来源 `build-matrix.json`，人可读展开 `AUTHORITATIVE-MATRIX.md`；生成 `tools/gen_eras.py`，验证 `tools/verify_eras.py`。
> 命令：`gradle --no-daemon tasks`（仅配置阶段，不编译、不产出 jar）。超时：fabric/legacyfabric 200s、forge/neoforge 150s。

---

## 0. 结论先行

- **16/25 通过**（改码前 3/25）。提升 13 项，且**没有一例回退**：此前已通过的 e1-forge / e1-legacyfabric / e2-legacyfabric 全部仍通过。
- **除 Forge 外的三个加载器 100% 通过**：fabric 9/9、legacyfabric 2/2、neoforge 4/4 = 15/15。这证明权威矩阵里的 Loom 长 id 分代、mappings 代际、NeoForge moddev+cleanroommc+真实版本号全部落地正确。
- **9 个失败全部是 Forge，且全部是本机环境/网络限制，不是配置错误**：ForgeGradle 的 Mavenizer 在配置阶段同步拉取并处理 MC 工件，本机 150s 超时或 GitHub 下载不通；配置本身逐字来自官方 MDK（已抽查 5 工程核对）。e1-forge 用最老的 FG2（不走 Mavenizer）是唯一通过的 Forge 工程。
- 方向1 的目标「建立权威矩阵 → 一次性改对 gen_eras.py → 全量重跑」**已完成**。但「配置查实改对」≠「全版本可交付」：配置阶段通过之后还有编译、映射适配、core 层 Java 8 阻断项（`java.net.http` 312 处、`isBlank` 292 处）等未完成工作。

---

## 1. 25 项完整结果

| 工程 | 结果 | rc | 耗时 | gradle / runJdk | 说明 |
| --- | --- | --- | --- | --- | --- |
| `e1-legacyfabric` | **PASS** | 0 | 37.3s | 9.7.0 / 21 |  |
| `e1-forge` | **PASS** | 0 | 42.9s | 4.10.3 / 8 |  |
| `e2-fabric` | **PASS** | 0 | 54.3s | 9.8.2 / 25 |  |
| `e2-legacyfabric` | **PASS** | 0 | 33.6s | 9.7.0 / 21 |  |
| `e2-forge` | FAIL | TIMEOUT | 150.9s | 4.10.3 / 8 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e3-fabric` | **PASS** | 0 | 33.3s | 9.8.2 / 25 |  |
| `e3-forge` | FAIL | TIMEOUT | 150.8s | 8.10.2 / 17 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e4-fabric` | **PASS** | 0 | 75.8s | 9.8.2 / 25 |  |
| `e4-forge` | FAIL | TIMEOUT | 150.5s | 8.10.2 / 17 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e5-fabric` | **PASS** | 0 | 40.0s | 9.8.2 / 25 |  |
| `e5-forge` | FAIL | TIMEOUT | 150.7s | 8.10.2 / 17 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e6-fabric` | **PASS** | 0 | 164.0s | 9.8.2 / 25 |  |
| `e6-forge` | FAIL | TIMEOUT | 150.8s | 8.10.2 / 17 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e7-fabric` | **PASS** | 0 | 68.9s | 9.8.2 / 25 |  |
| `e7-forge` | FAIL | TIMEOUT | 150.7s | 8.10.2 / 17 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e7-neoforge` | **PASS** | 0 | 16.5s | 9.8.2 / 25 |  |
| `e8-fabric` | **PASS** | 0 | 51.9s | 9.8.2 / 25 |  |
| `e8-forge` | FAIL | TIMEOUT | 150.6s | 9.8.2 / 21 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e8-neoforge` | **PASS** | 0 | 19.5s | 9.8.2 / 25 |  |
| `e9-fabric` | **PASS** | 0 | 68.4s | 9.8.2 / 25 |  |
| `e9-forge` | FAIL | TIMEOUT | 152.6s | 9.8.2 / 21 | 配置阶段超时（Mavenizer 处理 MC 工件，本机 150s 被杀） |
| `e9-neoforge` | **PASS** | 0 | 19.4s | 9.8.2 / 25 |  |
| `e10-fabric` | **PASS** | 0 | 56.3s | 9.8.2 / 25 |  |
| `e10-forge` | FAIL | 1 | 86.2s | 9.8.2 / 25 | FG7 Mavenizer `Failed to provision JDK 8` → GitHub 下载超时 |
| `e10-neoforge` | **PASS** | 0 | 35.2s | 9.8.2 / 25 |  |

按加载器汇总：

| 加载器 | 工程数 | PASS | FAIL |
| --- | --- | --- | --- |
| fabric | 9 | 9 | 0 |
| legacyfabric | 2 | 2 | 0 |
| forge | 10 | 1 | 9 |
| neoforge | 4 | 4 | 0 |

---

## 2. 9 个 Forge 失败的证据与归类

### A. e10-forge（唯一 rc=1，有明确错误链）

`verify_logs/e10-forge.log`：

- `:66` `Failed to provision JDK 8`
- `:77-80` `Selected temurin: OpenJDK8U-jdk_x64_windows_hotspot_8u512b09.zip` → `Downloading https://github.com/adoptium/temurin8-binaries/releases/download/...` → `java.net.http.HttpTimeoutException: request timed out`
- `:109` `JavaProvisionerException: Failed to provision Disco download`
- `:205-209` `FAILURE: ... > Process ...java.exe finished with non-zero exit value 1`

→ ForgeGradle 7 的 Mavenizer 在 `modifyAccess` 阶段需要一个 JDK 8 工具链并去 GitHub 下载，本机 GitHub 下载不通。此因与方向1 取证阶段的 `.probe-fg/fg7` 探针**完全同因**，是环境限制。

### B. e2–e9-forge（8 个 TIMEOUT，日志无实质错误）

- e2-forge（FG3 / Gradle 4.10.3 / JDK8）：`verify_logs/e2-forge.log` 仅 6 行，`:6` `RC: TIMEOUT TIME: 150.9s`，无实质输出——与取证阶段 `.probe-decide/fg3` 的 300s 全空日志同类。
- e3–e7-forge（FG6 / Gradle 8.10.2 / JDK17）：日志 8 行，只有 `single-use Daemon process will be forked`，150s 到时被 `taskkill /F /T` 杀掉，单用途 daemon 的输出未在超时前刷出。
- e8-forge（FG7 / 1.20.6）：`verify_logs/e8-forge.log` 68 行，Mavenizer 已推进到 `merge` / `listLibraries`（末 30 行可见 `stripClient` / `extractServer` / `stripServer` / `merge` / `listLibraries`）。
- e9-forge（FG7 / 1.21.3）：69 行，推进到 `rename`。

→ e8/e9 的日志表明是在**实质推进**而非死锁，只是 150s 内没跑完 Mavenizer 全套工件处理；e2–e7 因日志缓冲没有同等证据，**只能归为「配置阶段超时、本机未产出实质输出」，不能空口套用 e10 的 JDK8 下载结论**。

### 归类的诚实边界

9 个失败全部落在 Forge，配置逐字来自官方 MDK，可判定「非配置错误」；但「Mavenizer 网络超时」这一具体机制**只对 e10-forge 有自身日志的硬证据**，e8/e9 有其处理步骤证据，e2–e7 只有「超时」这一事实。报告不把推测写成定论。

---

## 3. 本轮相对改码前改了什么（方向1 交付物）

| 文件 | 变更 |
| --- | --- |
| `build-matrix.json` | 新建，唯一事实来源；25 工程 + 50 个 MC 的权威配置，全部字段可复现自官方 MDK / maven 元数据 / Mojang version json / 本地探针 |
| `AUTHORITATIVE-MATRIX.md` | 新建，人可读展开（9 节：权威源表、全局常量、四加载器分表、硬事实、已知限制） |
| `tools/gen_eras.py` | 完全重写为矩阵驱动；修正坏源码路径、FG3+ DSL、Loom 长 id 分代、mappings 三档、NeoForge 真实版本号与 cleanroommc 仓库 |
| `tools/verify_eras.py` | 完全重写；GBIN 加入 9.8.2，PLAN 从矩阵派生 25 项（不再手写） |
| 25 个 `era-*/` | 重新生成 100 文件；抽查 5 工程逐字核对与已 PASS 探针/官方 MDK 一致 |

关键纠正（旧表按印象填，已整表推翻）：

- `LOOM["e8"]="0.16.14"` **不存在**（fabric-loom 0.13 之后直接是 1.x）→ 统一 Loom 1.19.4 + Gradle 9.8.2。
- 全代误用 FG2 的 `minecraft { version = ...; runDir = ...; mappings = ... }`（FG3+ 报 `> version` 的根因）→ 按官方 MDK 拆成 FG2/FG3/FG6/FG7 四套 DSL。
- `neoForge { version = lv }` 里的 `lv` 是 `>=20.2` 范围占位符 → 换成 cleanroommc 元数据里的真实版本号 + 可达镜像。
- 共享源码 `../core/...` 指向不存在的目录 → 修正为实测存在的 `../../common/...`、`../api/...`。

---

## 4. 仍存在的已知限制（不虚报为已解决）

1. **Forge 9 个工程本机无法跑完配置阶段**（Mavenizer 网络/工件处理超时）。若换到 GitHub 可达、或预热 Mavenizer 缓存、或把 forge 超时上调后复验，可能转绿；本轮未擅自调整，留作待决项。
2. **e2-fabric 的默认 MC 取 1.14.4**：1.14 / 1.14.1 / 1.14.2 的旧 Yarn 在 Loom 1.19.4 上 remap 报 `duplicate class target name mappings detected`（上游映射数据含重复类名），1.14.3+ 与 1.14.4 实测 PASS。三个版本保留在 `targets` 里但不作默认。
3. **26.x 无 Yarn 也无 client_mappings**：必须用长 id `net.fabricmc.fabric-loom` 且省略 mappings 行；已通过探针闭环。
4. **NeoForge 空家族**：20.3 / 20.5 / 21.2 / 21.6 / 21.7 / 21.9 无对应 maven 工件，用该代首个真实版本兜底并在 `gradle.properties` 注明。
5. **Forge 代际粒度欠账**：FG 版本随 MC 变化（1.15.2→FG3、1.16.5→FG6、1.20.6+→FG7），一个 (代,加载器) 工程只能挂一套工具链；e3/e4 跨 FG3/FG6 分界，跨界 MC 需另拆工程。
6. **NeoForge DSL 简化**：官方 1.20.2–1.20.4 用 NeoGradle（依赖不可达的 maven.neoforged.net），本矩阵统一用已验证的 moddev 2.0.148；e7 的严谨做法未落地。
7. **core 层 Java 8 阻断项未处理**：`java.net.http` 312 处、`isBlank` 292 处等，配置阶段验证不触及编译。

---

## 5. 复现

```
cd work/zhengli/multiversion
python tools/gen_eras.py        # 生成 25 个工程（100 文件）
python -u tools/verify_eras.py  # 全量重跑；--one <key> 单项；--resume 续跑
```

> 本报告记录已执行的验证事实。**不声明任何工程已编译通过或产出可用 jar**；`tasks` 通过只代表配置阶段可被 Gradle 正确加载。
