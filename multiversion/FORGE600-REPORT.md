# Forge 9 工程 600s 复验报告（2026-11-14）

> 本报告只记录**已执行的验证事实**。不代表任何工程已编译通过或产出可用 jar；
> `gradle --no-daemon tasks` 通过只代表配置阶段可被 Gradle 正确加载。

## 1. 结论先行

用户问：9 个 Forge 工程的失败「是否只是 Mavenizer 超时」？

**答案：5 个是，4 个不是。**

| 分类 | 工程 | 数量 | 判定 |
|---|---|---|---|
| A 纯 Mavenizer 冷启动超时 | e3/e4/e5/e6/e7-forge | 5 | **是** —— 600s + 热缓存后全部 PASS（20.2–154.1s，均 < 600s） |
| B 非超时：AT zipfs 只读 | e8/e9/e10-forge | 3 | **不是** —— 10–23s 快速失败于 `java.nio.file.ReadOnlyFileSystemException` |
| C 非超时：FG3 启动挂起 | e2-forge | 1 | **不是** —— 600s 零输出挂起，与超时性质无关 |

- 上一轮（150s 超时）：16/25 PASS，9 个 FAIL 全是 Forge。
- 本轮把 Forge 超时上调到 600s 后，其中 5 个翻绿 → **累计 21/25 PASS**；剩余 4 个 FAIL = e2/e8/e9/e10-forge。
- 这修正了 `REVERIFY-REPORT.md` 里「9 个 Forge 失败全归为环境限制」的粗略归类：其中 5 个是**可以通过加长超时/预热缓存解决**的，另外 4 个是不同根因。

## 2. 环境与执行方式

- 超时：`tools/verify_eras.py` 的 `TMO["forge"]` 由 150 → **600**；新增 `--forge600` 模式，只重跑 9 个 Forge 工程，产物写独立目录 `verify_logs_600/` 与 `verify_results_forge600.json`，**不覆盖上一轮证据**。
- 命令：`python -u zhengli/multiversion/tools/verify_eras.py --forge600`（后台 job `bash-65d1fceb7ba34956`，status completed，exit 0）。
- 工作目录仍是 danger-full-access；`GRADLE_USER_HOME=work/.gradlehome`；各代 Gradle/JDK 来自 `build-matrix.json`。
- **GitHub 可达性取证**（第二项任务的前提，实测）：
  - Python urllib HEAD `github.com/.../OpenJDK8U-jdk_x64_windows_hotspot_8u512b09.zip` → 302（Location 指向 `release-assets.githubusercontent.com`），跟随重定向后 200 / 106490535 B。
  - Java `java.net.http` HEAD `github.com` → 4/4 返回 302（`OK`），`api.github.com` 200；`release-assets.githubusercontent.com` 时通时断（3 轮里第 3 轮 `HttpConnectTimeoutException`）。
  - 系统代理 `127.0.0.1:7890` 未监听、`ProxyEnable=0`，显式走它反而 `ConnectException`。
  - **关键**：上一轮 e10-forge 报 `Failed to provision JDK 8` 时下载的 JDK8 zip 已在缓存中且完整 —— 实测 `106490535 B`、sha256 `20f248ddd600f900cd9b235d50d54cdb27e7b750f140d381176a7612c53663cd` 与 `.zip.json` 的 `checksum` **完全一致**，解压出的 `java.exe -version` = `1.8.0_512`。所以本轮 Mavenizer 无需重新下载，JDK8 不再是阻塞点。

## 3. 9 项完整结果（与 150s 轮对比）

| 工程 | Gradle / JDK | 150s 轮 | 600s 轮 | 耗时 | 说明 |
|---|---|---|---|---|---|
| e2-forge | 4.10.3 / 8 | TIMEOUT 150.9s | **TIMEOUT 600.4s** | 600.4s | 日志 229 B，仅 CMD/JDK/GRADLE 头 + RC 行，零实质输出 |
| e3-forge | 8.10.2 / 17 | TIMEOUT 150.8s | **PASS** | 80.4s | |
| e4-forge | 8.10.2 / 17 | TIMEOUT 150.5s | **PASS** | 82.8s | |
| e5-forge | 8.10.2 / 17 | TIMEOUT 150.7s | **PASS** | 52.5s | |
| e6-forge | 8.10.2 / 17 | TIMEOUT 150.8s | **PASS** | 20.2s | |
| e7-forge | 8.10.2 / 17 | TIMEOUT 150.7s | **PASS** | 154.1s | 仅比旧超时多 4.1s，最直接的「差一点就过」证据 |
| e8-forge | 9.8.2 / 21 | TIMEOUT 150.6s | **FAIL rc=1** | 23.4s | `modifyAccess` / AT zipfs 只读 |
| e9-forge | 9.8.2 / 21 | TIMEOUT 152.6s | **FAIL rc=1** | 22.1s | 同 e8 |
| e10-forge | 9.8.2 / 25 | FAIL rc=1 86.2s（JDK8 下载超时） | **FAIL rc=1** | 10.0s | 错误性质已变：不再是下载超时 |

A 类 5 个全部在 600s 内跑完并 `BUILD SUCCESSFUL`；e7 的 154.1s 说明 150s 超时只是恰好卡在临界点，Mavenizer 冷启动（下载 MC/Forge 工件、strip/merge/rename 全套）确实需要更久。**假设成立。**

## 4. B 类根因（结论性，字节码 + 四 JDK 对照）

e8/e9/e10 的错误链（`verify_logs_600/e10-forge.log:82-86`、各 `modifyAccess.log:14-15`）：

```
Caused by: java.lang.RuntimeException: Failed to execute task `modifyAccess`
Caused by: java.lang.IllegalStateException: Failed to run Access Transformer (exit code 1)
  ... at net.minecraftforge.mcmaven.impl.repo.forge.Patcher.modifyAccess(Patcher.java:477)
modifyAccess.log:
  Exception in thread "main" java.nio.file.ReadOnlyFileSystemException
    at com.sun.nio.zipfs.ZipFileSystem.checkWritable(ZipFileSystem.java:162)
    at com.sun.nio.zipfs.ZipFileSystem.createDirectory(ZipFileSystem.java:431)
    at net.minecraftforge.accesstransformer.TransformerProcessor.processJar(:130)
```

- AT 子进程使用的 Java（三个工程的 `modifyAccess.log:1` 均为）：
  `.gradlehome/caches/minecraftforge/forgegradle/mavenizer/caches/OpenJDK8U-jdk_x64_windows_hotspot_8u512b09/bin/java.exe` —— 即 **Mavenizer 自行下载的 1.8.0_512**，不是本机 PATH 上的 1.8.0_504。
- AT 的 `TransformerProcessor$1` 反编译确认：传给 `FileSystems.newFileSystem` 的 env 只有 `{"create":"true"}`；zipfs 是否只读由 JDK 对目标路径的 `Files.isWritable()` 判定决定。
- **四 JDK 精确对照**（同一目标 `modifyAccess.jar` / 同一目录）：

| JDK | `Files.isWritable(dir)` | `File.canWrite` | zipfs `isReadOnly` | 建目录 |
|---|---|---|---|---|
| 1.8.0_504（Program Files） | true | true | false | OK |
| **1.8.0_512（Mavenizer 自下载）** | **false** | true | **true** | **ReadOnlyFileSystemException** |
| 17.0.12 | true | true | false | OK |
| 25.0.4 | true | true | false | OK |

  1.8.0_512 对**所有**测试目录（work 根、`.gradlehome`、`mavenizer/caches`、AT 工作目录）都报 `dirWritable=false / zipfsRO=true`；普通文件写入仍 OK。→ **不是文件坏、不是残留 jar、不是 DSH 沙箱令牌**（同一令牌下其他三个 JDK 全部 true）。
- 排除「22 字节残留空 jar」假设：删除残留后用 1.8.0_512 打开**全新路径** `create=true`，仍 `fs.isReadOnly=true`。残留 `modifyAccess.jar` 只是合法的 22 字节空 zip（`50 4b 05 06 ...`），不是诱因。
- ACL / 最可能机制（**推断，未逐字节证明 JDK 内部访问掩码**）：work 根存在继承的 Deny ACE
  `Everyone:(CI)(DENY)(DC)`，SDDL `D:AI(D;CIID;DT;;;WD)...`（`WD`=Everyone、`DT`=DeleteSubdirectoriesAndFiles）。逐层 `icacls` 证实它从 `work/` 一路继承到 AT 工作目录。1.8.0_512 的 NIO2 `Files.isWritable()` 在探测写权限时把被该 Deny ACE 阻挡的访问位算入掩码，因而返回 false；8u504/17/25 不受影响。
- 与 `e1-legacyfabric` 早先的 `ReadOnlyFileSystemException` **同源症状、不同根因**：那次是 DSH 受限令牌让 `Files.isWritable()` 误判（放宽到 danger-full-access 即好）；这次发生在已经 danger-full-access 的会话里，且只影响特定 JDK 版本。

## 5. C 类根因（e2-forge）

- 600s 仍零输出挂起，`verify_logs_600/e2-forge.log` 全文仅 6 行（CMD/JDK/GRADLE 头 + `RC: TIMEOUT TIME: 600.4s`）。
- 与 `.probe-decide/fg3`（Gradle 4.10.3 + JDK8 + ForgeGradle 3.0.197，300s 日志全空）同类；DSL 逐字来自官方 1.13.2 MDK（`minecraft "<坐标>"` + `mappings channel:'snapshot'`）。
- 判定：**FG3 在本机 Gradle 4.10.3/JDK8 组合下启动阶段挂起**，不是 Mavenizer 超时，也不是配置错误。属本机老工具链环境限制。

## 6. 未做的修复（按「必须完全理解再修」，停在拍板点）

1. **B 类 3 个**：最干净的方向是让 Mavenizer 的 AT 用系统 1.8.0_504 而非自下载 1.8.0_512，或调整 work 根继承的 `Everyone:(DENY)(DC)`。但后者很可能是 DSH 沙箱/CC Safety Net 的有意约束（SDDL 里有异常 SID `S-1-4-620859376-...` 的 Allow 项），**未经确认不擅自改 ACL**。本轮只做验证，未改动任何 ACL、未替换 JDK、未改 `build-matrix.json`。
2. **C 类 1 个**：需要换 Gradle/FG 组合或明确标注「本机不可验证」，本轮未动。
3. 本轮唯一代码改动是 `tools/verify_eras.py` 的 `TMO["forge"]=600` 与新增 `--forge600` 模式；`gen_eras.py` 与 25 个工程文件**未改动**。

## 7. 复现

```bash
cd C:/Users/Administrator/Desktop/cloudmusic-sync-1.2/work
python -u zhengli/multiversion/tools/verify_eras.py --forge600
# 日志：zhengli/multiversion/verify_logs_600/
# 汇总：zhengli/multiversion/verify_results_forge600.json
# AT 子进程日志举例：
# .gradlehome/caches/minecraftforge/forgegradle/mavenizer/caches/forge/.global/mcp/26.1-20260326.105027/forge/1341d761a0fa57ba6478cf53fad65f7da0063788/modifyAccess.log
```
