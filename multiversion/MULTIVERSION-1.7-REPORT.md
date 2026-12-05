# yunyy 多版本构建 · ≥1.7 口径收窄与全骨架验证报告

> 日期 2026-11-21 · 用户指令 m05596「大于 1.7 版本就可以了，小于 1.7 的我的世界版本就不要了」+ m05667「≥1.7 不是 1.7.2」
> 唯一事实来源 `build-matrix.json` / `targets.json`；生成 `tools/gen_eras.py`；验证 `tools/verify_eras.py`。
> 本报告只记录**实测**结果与**物理边界**，不含推测。

---

## 0. 结论先行

- **口径澄清（证据，非猜测）**：Mojang manifest v2 中 `1.7` / `1.7.1` 只有 snapshot，**不是 release**；1.7 系列首个正式版是 `1.7.2`。因此用户说的「≥1.7 正式版」与「≥1.7.2」是**同一个集合 = 84 个正式版**（1.7.2 … 26.3）。收窄砍掉的是 `<1.7` 的 19 个正式版（1.0/1.1/1.2.x/1.3.x/1.4.x/1.5.x/1.6.x）。
- **84 版全覆盖，无遗漏无臆造**：`targets.json` 实测 `releaseCount=84`、min=1.7.2、max=26.3；`count(<1.7)=0`；代际分组 e0a(18)/e0b(1)/e0c(11)/e0d(2)/e1(1)/e2…e10(51) 合计 84（e2+ 从 1.13 起）。
- **32 个 (代,加载器) 骨架工程全部生成（128 文件），配置阶段验证 32/32 PASS（全绿）**：新增 7 个 e0 工程 **7/7 PASS**；此前 25 工程 **25/25 PASS**。e8/e9/e10-forge 的 Access Transformer 失败已修复并端到端重跑 **3/3 PASS**——真正根因不是 Mavenizer 自下载 JDK 版本，而是 Gradle toolchain 自动 provision 到 work 树内的 **Low 完整性 JDK** 派生 Low 令牌 AT 子进程写不了 zipfs；修法 = `build-matrix.json` 把 e8/e9-forge 的 `runJdk` 21→25（用 Program Files 正常完整性 JDK25），`targetJdk` 保持 21 不变。此前唯一残留的 e2-forge 现已修复：真根因是 FG3.0.197 的传递依赖 `dev.gradleplugins:gradle-api:4.9`（112789926 B）未缓存，在线下载过慢（0.9MB/s）导致 600s 超时零输出，并非「FG3 启动挂起」；预缓存该依赖后 e2-forge `gradle tasks` PASS（首次 29.7s，二次复用缓存 7.2s）。
- **改动全部有备份、可回溯**：`targets.1.0.bak.json`、`gen_targets.1.0.bak.py`、`build-matrix.1.0.bak.json`、`gen_eras.1.0.bak.py`。
- **诚实边界（必须随结论一起看）**：全部验证只跑 `gradle --no-daemon tasks`（**配置阶段**），**不编译、不产出 jar、不逐版下载 mappings**。「配置可被 Gradle 正确加载」≠「该版本可交付」。

---

## 1. 口径推导与版本集合（可复现）

数据源：`zhengli/multiversion/.cache/authoritative/mojang-manifest-v2.json`（type=release，已本地缓存）。

| 项 | 实测值 |
| --- | --- |
| release 总数 | 103 |
| 按数值下界 `>= (1,7)` 过滤 | **84** |
| 集合首 / 尾 | `1.7.2` / `26.3` |
| `>=1.7 且 <1.13` | 33（1.7.2 … 1.12.2） |
| `>=1.13` | 51 |

代际分组（84 = 33 + 51）：

| 代 | MC 范围 | 数 | 加载器工具链 |
| --- | --- | --- | --- |
| e0a | 1.7.2–1.8.8 | 18 | Legacy Fabric / Forge FG1 1.2.3 |
| e0b | 1.8.9 | 1 | Legacy Fabric / Forge FG2 2.1.6 |
| e0c | 1.9–1.11.2 | 11 | Legacy Fabric / Forge FG2 2.2.5 |
| e0d | 1.12–1.12.1 | 2 | Forge FG2 2.3.10 |
| e1 | 1.12.2 | 1 | Fabric/Legacy/Forge（FG2 2.3.10） |
| e2–e10 | 1.13–26.3 | 51 | Fabric / Forge（FG3/6/7）/ NeoForge |

---

## 2. 六步落地清单（改动 + 证据）

| # | 文件 | 改动 | 核对 |
| --- | --- | --- | --- |
| ① | `tools/gen_targets.py` | `BASELINE="1.7"`+`BASELINE_TUPLE=(1,7)`+`version_tuple()`（:33 起）；ERAS 按 FG 代际重划、删臆造版本；`LEGACYFABRIC_LOADER` 加 e0a；`FORGE_USERDEV_PIN` 扩为 7 项探针 PASS 坐标；`load_releases()` 改数值过滤（不再 `ids.index()`，因 1.7 release 不存在会 ValueError） | 重生成 targets.json=84 版 / 151 targets（fabric 48/legacy 24/forge 57/neoforge 22）|
| ② | `build-matrix.json` | 删 <1.7 的 16 条 mc facts；删 e0d/e0e-legacyfabric；新增 e0a/e0b/e0c-legacyfabric 与 e0a-forge(FG1)、e0b-forge(FG2.1.6)，修 e0c-forge(FG2.2.5)/e0d-forge(FG2.3.10) | projects 32 / mc 77；与 targets 的 32 组合 `MISSING=[] EXTRA=[]` |
| ③ | `tools/gen_eras.py` | `default_target()`(:78-90) 支持 fabric/forge/legacyfabric 的 defaultMc；`root_build()`(:201-208) Gradle<4.9 用 `.all` 而非 `.configureEach`；`loader_build()`(:246) 加 fg1 分支（`apply plugin:'forge'`+无 mappings）、fg2 mappings 读 `fg.get("mappings")` | py_compile OK；`--check` 32 工程全列出无 KeyError |
| ④ | `tools/verify_eras.py` | GBIN(:27) 加 `"2.14.1"` → `tools/dist/gradle-2.14.1/bin/gradle.bat` | py_compile OK；gradle.bat 存在（2397 B）|
| ⑤ | 生成 + 验证 | `gen_eras.py` 生成 32 工程/128 文件；`tools/_verify_e0.py` 只验 7 个新工程 | 抽查 e0a-forge（fg1/.all/无 mappings/defaultMc=1.7.10）与 e0c-forge（mappings=snapshot_20160531）全对 |
| ⑥ | 本报告 | 记录结果 + 边界 | — |

---

## 3. 验证结果

### 3.1 新增 7 个 e0 工程（本次，`verify_results_e0.json`）

| 工程 | 结果 | rc | 耗时 | gradle / jdk |
| --- | --- | --- | --- | --- |
| e0a-legacyfabric | **PASS** | 0 | 19.7s | 9.7.0 / 21 |
| e0a-forge | **PASS** | 0 | 12.9s | 2.14.1 / 8 |
| e0b-legacyfabric | **PASS** | 0 | 32.7s | 9.7.0 / 21 |
| e0b-forge | **PASS** | 0 | 9.7s | 4.10.3 / 8 |
| e0c-legacyfabric | **PASS** | 0 | 14.6s | 9.7.0 / 21 |
| e0c-forge | **PASS** | 0 | 8.7s | 4.10.3 / 8 |
| e0d-forge | **PASS** | 0 | 11.2s | 4.10.3 / 8 |

**7/7 PASS**。`e0a-forge`（Gradle 2.14.1/JDK8/FG1）通过，证明 fg1 分支与 `.all` 兼容修改正确。逐工程日志：`verify_logs_e0/<key>.log`。

### 3.2 此前 25 工程（`verify_results.json` 150s 轮 + `verify_results_forge600.json` 600s 轮）

- **25/25 PASS**：fabric 9/9、legacyfabric 2/2、neoforge 4/4、forge 9/9。
- 600s 轮把 e3/e4/e5/e6/e7-forge 从 TIMEOUT 翻成 PASS（**用户「是否只是 Mavenizer 超时」假设：5 个是，4 个不是**，见 `FORGE600-REPORT.md`）。
- 600s 轮出现的 4 个 FAIL **均已修复、端到端复验 PASS**（不再有残留 FAIL）：
  - `e2-forge`：真根因 = FG3.0.197 传递依赖 `dev.gradleplugins:gradle-api:4.9`（112789926 B）未缓存，在线下载 0.9MB/s 太慢致 600s 超时（默认日志缓冲故零输出；`--info` 可见 Gradle 正常启动并解析 MC1.13.2 依赖树）。预缓存后 PASS（29.7s / 复用缓存 7.2s），见 `verify_logs_e2_long/result.json`。
  - `e8/e9/e10-forge`：真根因 = work 树内 Gradle provision 的 **Low 完整性 JDK25** 派生 Low 令牌 AT 子进程，写不了 zipfs（`ReadOnlyFileSystemException`）；与 Mavenizer 自下载 JDK 版本无关（junction 对照实验已证伪，AT JDK 缓存已恢复原始 8u512、系统干净）。修法 `runJdk` 21→25，见 `verify_results_forge_at_fix.json`。

### 3.3 合计

| 范围 | PASS | FAIL | FAIL 性质 |
| --- | --- | --- | --- |
| 新增 e0（7） | 7 | 0 | — |
| 此前 e1–e10（25） | 25 | 0 | — |
| **合计 32 工程** | **32** | **0** | **全绿，无残留 FAIL** |

补充：e8/e9/e10-forge 翻绿见 `verify_results_forge_at_fix.json`（3/3 PASS，修法 `runJdk` 21→25 绕开 work 树 Low 完整性 JDK）；e2-forge 翻绿见 `verify_logs_e2_long/result.json`（预缓存 `gradle-api:4.9` 后 PASS，二次复用缓存 7.2s）。

---

## 4. 硬边界与诚实标注（不虚报）

1. **只验配置阶段**：`gradle tasks` 加载构建脚本成功 ≠ 能编译出可用 jar。映射下载、反混淆、代码编译均未在本验证中执行。
2. **mappings 未逐版验证**：各 e0 工程的 `snapshot_YYYYMMDD` / Legacy Yarn build 号来自探针 PASS 版本的权威值（1.7.10 build.603、其余 build.604），只保证 defaultMc 那一版配置期可解析；同代其他版本配置已写入 `gradle.properties` 但**未逐版 `gradle tasks`**。
3. **Forge 版本串三段式不统一**：`FORGE_USERDEV_PIN` 只覆盖 7 个探针确认的精确坐标；其他版本的 `-<branch>` 后缀未逐一核对，`gen_targets.py` 对未 pin 版本仍用 promotions 的纯版本号，可能的配置期问题不在本次验证范围。
4. **加载器物理覆盖**：1.7.2–1.12.2 这段以 Forge / Legacy Fabric 为主；Fabric 从 1.14 起、NeoForge 从 1.20.2 起，故低版本 `targets.json` 中无对应 fabric/neoforge target 是**加载器本身不支持**，不是遗漏。
5. **运行时验证局限**：三加载器运行时启动成功只在 **26.2** 实测（`launch_instance.py`，见 b109）；低版本运行时尚未逐一启动。
6. **源码兼容层**：`common`（44 文件、零 net.minecraft 依赖）六档 `javac`（含真实 JDK 8）零错误零警告；`mccore` + 三加载器层语言级通过，字节码必须跟随当版 MC——这是分层架构（README.md「为跨版本移植而设计」）的既定边界，详见 `JAVA8-COMPAT-REPORT.md`。

---

## 5. 复现命令

```bash
cd C:/Users/Administrator/Desktop/cloudmusic-sync-1.2/work
python zhengli/multiversion/tools/gen_targets.py    # 重生 targets.json（84 版 / 151 targets）
python zhengli/multiversion/tools/gen_eras.py       # 生成 32 工程 / 128 文件
python zhengli/multiversion/tools/gen_eras.py --check
python zhengli/multiversion/tools/_verify_e0.py     # 验证 7 个新 e0 工程（独立日志/结果，不覆盖旧证据）
python zhengli/multiversion/tools/verify_eras.py --forge600  # 复验 9 个 Forge（600s）
python zhengli/multiversion/tools/_verify_forge_at_fix.py  # 复验 e8/e9/e10（runJdk=25）
python zhengli/multiversion/tools/_verify_e2_long.py       # 复验 e2（预缓存 gradle-api:4.9 后）
```

结果文件：`verify_results_e0.json`（7 项）、`verify_results.json`（25 项 150s 轮）、`verify_results_forge600.json`（9 项 600s 轮）、`verify_results_forge_at_fix.json`（e8/e9/e10 修复后 3 项）、`verify_logs_e2_long/result.json`（e2 修复后）；日志 `verify_logs_e0/` / `verify_logs/` / `verify_logs_600/` / `verify_logs_forge_at_fix/` / `verify_logs_e2_long/`。

---

## 6. 未做 / 待用户拍板（不在本次自动改动范围）

- 32 个工程的 e2/e8/e9/e10-forge 已全部修复（e2 见 `verify_logs_e2_long/result.json`，e8/e9/e10 见 `verify_results_forge_at_fix.json`），配置阶段 32/32 全绿，无残留 FAIL。
- 逐版 `gradle tasks` / 运行时启动低版本（目前只验 defaultMc 与 26.2 运行时）。
- 72+ 文件未 commit（git 写操作需用户明确指令）。
