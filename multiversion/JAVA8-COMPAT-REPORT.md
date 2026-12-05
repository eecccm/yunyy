# 源码跨版本兼容改造报告（Java 8 基线）

> 目标（用户 m02639）：「确保源码可以完全兼容任何正式版的我的世界（1.0 到 26.3）」
> 本文件只记录**实测**结果与**物理边界**，不含推测。

---

## 一、结论先行

### 1.1 物理上做不到的部分（硬边界，不可绕过）

「一份源码覆盖 1.0–26.3 全部正式版的全部加载器」物理上不成立，原因有两条，均有权威数据支撑：

1. **加载器覆盖不全**。1.0–1.7.10 属于 ModLoader / 早期 Forge 时代，Fabric 最早支持 1.14，NeoForge 从 1.20.2 起，Legacy Fabric 覆盖 1.8.x–1.13.2。这段历史区间**不存在现代加载器形态**，任何「跨版本源码」都无从挂载。
2. **映射体系断层**。1.13 之前是 MCP notch/srg 命名，1.14+ 才有 Yarn / official Mojang 映射，26.x 连 Yarn 都没有。同一份含 `import net.minecraft.*` 的源码，不可能同时匹配 notch 名与 official 名。

证据：
- `multiversion/.cache/authoritative/mojang-manifest-v2.json`：103 个 release，1.0–1.12.2 全部 `jre-legacy` / Java 8，且**全部没有 client_mappings**。
- `multiversion/.cache/authoritative/fabric-game.json` / `fabric-intermediary.json`：各 535 条，最早 1.14。
- `multiversion/.cache/authoritative/legacyfabric-game.json`：76 条，最早到 1.8.x。
- `multiversion/.cache/authoritative/fabric-yarn.json`：3412 条，最新 1.21.11+build.6；26.x 无条目。

### 1.2 真实做到的部分（已完成并有编译证据）

**把「不依赖 Minecraft 的那一层」降到 Java 8 字节码，使其能在任意正式版 MC 的 JVM（Java 8–25）上加载。**

| 层 | 文件数 | net.minecraft 依赖 | Java 8 兼容 |
|---|---|---|---|
| `common` | 44 | **0** | ✅ 六档全部通过（含真实 JDK 8 javac） |
| `mccore` | 58 | 55 文件 / 232 处 | ✅ 语言级通过（`-source 8 -target 8`） |
| `fabric` / `forge` / `neoforge` | 6 / 4 / 4 | 4 / 4 / 3 文件 | ✅ 语言级通过；字节码必须跟随当版 MC |

`common` 层零 `net.minecraft` 依赖、第三方只有 gson 4 个类，因此它是唯一可以「一份源码喂所有版本」的层——这正是分层架构（`README.md:81`「分层架构为跨版本移植而设计」）的价值所在。

---

## 二、改动内容

### 2.1 新增：`java.net.http` 的 Java 8 兼容实现（4 个类）

路径：`common/src/main/java/com/eecccm/yunyy/core/net/http/`

| 文件 | 作用 |
|---|---|
| `HttpClient.java` | 基于 `HttpURLConnection` 的实现；`Version`/`Redirect` 枚举；`Builder` 支持 `connectTimeout`/`followRedirects`/`version`/`proxy` |
| `HttpRequest.java` | 请求构建器；`BodyPublishers.ofString`/`noBody` |
| `HttpResponse.java` | 响应接口 + `BodyHandlers.ofByteArray`/`ofString` + `SimpleResponse` |
| `HttpHeaders.java` | 大小写不敏感的 header 容器（`firstValue`/`allValues`/`map`） |

设计要点：
- 包名用 `com.eecccm.yunyy.core.net.http`，**不占用 `java.net.http` 命名空间**，避免与 JDK 9+ 内置模块冲突。
- `setInstanceFollowRedirects(false)` 强制关闭自动重定向——业务层的 `SafeHttpClient` 做受控重定向并逐跳校验 SSRF，自动重定向会绕过这层防护。

### 2.2 新增：两个 Java 8 等价工具类

- `common/.../core/util/Futures.java` — `failed(Throwable)` 等价于 Java 9 的 `CompletableFuture.failedFuture`。
- `common/.../core/util/Texts.java` — `repeat(String, int)` 等价于 Java 11 的 `String.repeat`。

### 2.3 语法与 API 降级（工具化执行，非手工逐个改）

工具：`multiversion/tools/downgrade_java8.py`（接受源根目录参数，幂等，`--dry` 可预演）

| 原构造 | Java 版本 | 替换为 |
|---|---|---|
| `record` | 16 | `final class` + 显式构造器 + 访问器 + equals/hashCode/toString |
| 箭头 `case ->` / `switch` 表达式 | 14 | 传统 `switch` + `break` |
| `instanceof X var` | 16 | `instanceof X` + 显式强转（**不自动改，打印人工清单**） |
| `.isBlank()` | 11 | `.codePoints().allMatch(__cp -> Character.isWhitespace(__cp))` |
| `.toList()` | 16 | `.collect(Collectors.toList())` |
| `List/Set/Map.of(...)` | 9 | `Collections.unmodifiable*` + `Arrays.asList` |
| `List/Set.copyOf(x)` | 10 | `Collections.unmodifiable*` + `new ArrayList/LinkedHashSet<>(x)` |
| `Files.readString/writeString` | 11 | `Files.readAllBytes` + `new String` / `Files.write` |
| `URLEncoder.encode(s, Charset)` | 10 | `SecretCipher.urlEncode(s)`（复用既有封装） |
| `String.formatted` | 15 | `String.format` |
| `String.repeat` | 11 | `Texts.repeat` |
| `CompletableFuture.failedFuture` | 9 | `Futures.failed` |
| `ProxySelector.of(addr)` | 9 | 匿名 `ProxySelector` 子类 |
| `List.getFirst/getLast` | 21 | `get(0)` / `get(size()-1)` |
| `java.net.http.*` | 11 | `core.net.http.*`（自研兼容层） |

工具**故意不自动处理**的两类（自动改写会猜测语义，属于不可接受的猜测式修改）：
1. `instanceof` 模式匹配 → 打印 `!! MANUAL`，人工改写。
2. 嵌套在方法调用参数里的 `switch` 表达式 → 打印 `!! MANUAL`，人工改写。

### 2.4 改动规模

`git status --porcelain` 共 **72 个文件**改动（22 个 common、38 个 mccore、3 个加载器层、新增 6 个文件、2 个语言文件、ARCHITECTURE.md）。

---

## 三、验证矩阵（实测）

### 3.1 common 层：六档零错误零警告

工具：`multiversion/tools/verify_release.py`（最小 classpath，仅 gson）

| 编译档 | 结果 |
|---|---|
| 真实 JDK 8 javac（1.8.0_504，无 `--release`） | ✅ EXIT=0 errors=0 |
| JDK 25 `--release 8` | ✅ EXIT=0 errors=0 |
| JDK 25 `--release 11` | ✅ EXIT=0 errors=0 |
| JDK 25 `--release 17` | ✅ EXIT=0 errors=0 |
| JDK 25 `--release 21` | ✅ EXIT=0 errors=0 |
| JDK 25 `--release 25` | ✅ EXIT=0 errors=0 |

`SUMMARY: ALL CLEAN  errors_total=0  code_warnings_total=0`

> 真实 JDK 8 javac 是最强证据：它只能读 Java 8 字节码、只能用 Java 8 API，能通过即证明 common 完全符合 Java 8 语言与 API 约束。

### 3.2 mccore + 加载器层：语言级通过

| 验证 | 命令 | 结果 |
|---|---|---|
| 原构建链未回归 | `common,mccore` `--release 25` | ✅ EXIT=0 error-lines=0 |
| 原构建链未回归 | `common,mccore,fabric` `--release 25` | ✅ EXIT=0 error-lines=0 |
| 语言级 Java 8 | `common,mccore` `-source 8 -target 8` | ✅ EXIT=0 error-lines=0 |

> **为何 mccore 用 `-source 8 -target 8` 而不是 `--release 8`**：`--release 8` 会同时限制平台 API 为 Java 8，而 mccore 必须引用 MC 的 class（`cpall2/0-mc.jar` 是 class version 69）。更关键的是实测发现：**MC 自己的类就是 record**——`net/minecraft/client/input/MouseButtonEvent.class` 的常量池里含 `java/lang/Record`，其父类为 `java.lang.Record`。而 `java.lang.Record` 是 Java 16 才有的类，`--release 8` 的符号表里没有它，于是报「无法访问Record」。这个错误**不是本项目代码的问题**，是 MC 版本本身的语言要求。因此对 mccore 的合理验证是「源码语言级能过 Java 8」(`-source 8`)，字节码版本必须跟随当版 MC。

### 3.3 加载器层 37 条错误的性质（已证伪为既有问题）

编译 `common,mccore,fabric,forge,neoforge` `--release 25` 得 37 条错误，全部落在 forge（35）与 neoforge（2）。

**对照实验**：从 `git archive HEAD` 提取**未改动的** forge/neoforge 源码，与当前 common/mccore 一起编译，得到**完全相同的 37 条错误、完全相同的 4 个出错文件**（`IDENTICAL: True`）。

根因：`cpall2/` 里 Forge 工件最高只到 `1.20.1-47.4.23`，而项目代码用的是 26.2 的 Forge API（`CustomPayloadEvent`/`ChannelBuilder`/`PayloadFlow` 等 1.20.2+ 才有的类）。**这与本次降级改动无关，是既有问题**。

---

## 四、坐标边界（诚实标注）

| 范围 | 状态 |
|---|---|
| `common` 层跑在 1.0–26.3 任意 JVM | ✅ 已证明（Java 8 字节码） |
| `mccore` 层源码语言级 | ✅ 已证明（`-source 8`） |
| `mccore` 层字节码 | ⚠️ 必须跟随当版 MC（26.x = class 69 / Java 25） |
| `mccore` 层引用 MC 的 record 类（如 `MouseButtonEvent`） | ⚠️ 该版本 MC 要求 Java 16+，无法在 Java 8 运行时使用 |
| 1.0–1.12.1 的加载器挂载 | ❌ 该区间无现代加载器形态（ModLoader/早期 Forge） |
| 1.13 之前的映射匹配 | ❌ MCP notch/srg 与 official/Yarn 不通用 |
| forge/neoforge 层编译 | ⚠️ 本机 cpall2 缺 26.2 工件，既有问题 |

---

## 五、复现命令

```bash
cd C:/Users/Administrator/Desktop/cloudmusic-sync-1.2/work

# common 六档（含真实 JDK 8）
python tools/verify_release.py

# 原构建链回归
python tools/mkfargs.py zhengli common,mccore,fabric
python tools/runjavac.py tools/args_zhengli_common_mccore_fabric.txt

# 语言级 Java 8（mccore）
python tools/runjavac.py tools/args_mccore_src8.txt

# 降级工具（幂等，--dry 预演）
python zhengli/multiversion/tools/downgrade_java8.py zhengli/mccore/src/main/java --dry
```

---

## 六、未做的事（等用户决定）

1. **未 commit**。所有改动都在工作区，未提交。
2. **未修 forge/neoforge 的 37 条错误**——需要补齐 26.2 的 Forge/NeoForge 工件到 `cpall2/`，属于独立任务。
3. **未处理 1.0–1.12.1 加载器**——该区间无现代加载器，需要另立「历史版本适配」任务。
4. **未验证运行时**（只做编译级验证，未进游戏实测）。
