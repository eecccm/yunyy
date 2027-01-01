# P0 完成报告：版本收窄至 1.7.10 + 五个 SPI 接口定义

> 状态：P0 完成（2026-12-05）。本轮**纯新增** api 层接口 + 版本元数据收窄，**未改动任何既有产品代码**，未 commit。
> 用户指令（m10215）：「全面修改最低支持我的世界 1.7.10 版本，最高支持目前的最高版本（26.3）。立项：按 UNIFIED-CORE-BUILD-PLAN.md 开始 P0，定义 NetTransport/GuiPresenter/AudioSink/HudLayer/PlatformBridge 五个 SPI 接口（纯新增 api 层，不动现有代码），每步跑六档编译」。

## 一、结论先行

1. **两件事都完成**：版本下限从 1.7.2 收窄到 **1.7.10**（上限 26.3 不变）；P0 的 **5 个 SPI 接口**全部定义在 api 层，零 Minecraft 依赖、Java 8 语法。
2. **"每步六档"是真验证**：六档脚本原先只编 common，已扩展为同时编译 common + api；源数从 49 逐个 +1 到 54，证明每个新接口都真实进入了六档编译，不是空跑。
3. **每步六档全绿**：5 个接口逐个落盘、逐个验证，final 54 源 six 档 errors=0/warnings=0 ALL CLEAN。
4. **版本收窄已贯通**：targets.json（76 版/142 target）、build-matrix.json（32 工程/69 mc fact）、32 个 era 工程文件三处一致，e0a 两工程配置阶段冒烟通过。
5. **实话实说**：这是 P0（接口定义），P1–P6（逻辑上移、adapter 实现、自动打包）**未开工**；这些 SPI 目前**尚未接入**任何现有代码，低版本 jar 仍未编译、未逐版 remap/运行时验证。

## 二、版本收窄清单（1.7.2 → 1.7.10）

| 项 | 收窄前 | 收窄后 | 证据 |
|---|---|---|---|
| 最低正式版 | 1.7.2 | **1.7.10** | targets.json meta.baseline |
| 正式版数 | 84 | **76** | meta.releaseCount |
| target 数 | 151 | **142** | meta.targetCount |
| 按加载器 | forge57/legacy24/fabric48/neoforge22 | forge56/legacy16/fabric48/neoforge22 | targets.json 统计 |
| 最高正式版 | 26.3 | 26.3（不变） | meta.latest |

删掉的 9 个 target：`legacyfabric-1.7.2`…`legacyfabric-1.7.9`（8 个）+ `forge-1.7.2`（1 个）。
删掉的 8 个 mc fact：1.7.2–1.7.9（build-matrix.json）。
改动文件：`multiversion/tools/gen_targets.py`（BASELINE/BASELINE_TUPLE/ERAS 注释与 e0a 版本表）、`targets.json`、`build-matrix.json`、重生成 32 个 era 工程（`era-e0a-legacyfabric/gradle.properties` 的 targets 行已无 1.7.2–1.7.9）。
一致性核对：targets 的 32 个 (era,loader) 组合与 build-matrix 的 32 工程一一对应（MISSING=[] EXTRA=[]）。
备份：`gen_targets.pre1710.bak.py` / `targets.pre1710.bak.json` / `build-matrix.pre1710.bak.json`（均可回滚）。

## 三、六档脚本扩展（"每步六档"的前提）

`tools/verify_release.py` 原第 23 行写死 `ROOT = .../common/src/main/java`，SRCS 只 glob common。P0 的 SPI 放 `multiversion/api/src/main/java`，若不动脚本，新接口根本不进编译，"每步六档"会变成假验证。

改法（纯脚本、不改产品代码）：
- 源根改为 `COMMON` + `API` 两个，`SRCS = common 源 + api 源`；
- 两层零外部依赖（common 仅 gson、api 仅 java.*）、包名不重叠（`com.eecccm.yunyy.core.*` vs `com.eecccm.yunyy.api.*`），共用最小 classpath（gson jar）与输出目录即可；
- docstring 记录扩展理由。

## 四、五个 SPI 接口（逐文件）

全部位于 `zhengli/multiversion/api/src/main/java/com/eecccm/yunyy/api/`，GPL-3.0 + 链接例外头、`com.eecccm.yunyy.api.*` 包、零 `net.minecraft.*` import、Java 8 语法。统一模式：`volatile` 单例 + `Provider.get()/set()/isAvailable()` + 未注入时 `NOOP` 空实现（防早期 UI 初始化 NPE，参考现有 `mccore/client/ClientNet.java` 的雏形）。

| 接口 | 路径/行数 | 抽象内容 | 关键类型 |
|---|---|---|---|
| NetTransport | `net/NetTransport.java` / 120 | 模组自身服务端↔客户端通道（区别于外部 HTTP 的 HttpTransport） | `register/sendToServer/sendToClient/supportsListeningModes` + `PayloadCodec`/`PayloadHandler`/`Peer` |
| GuiPresenter | `ui/GuiPresenter.java` / 195 | 界面数据与按钮意图（只抽象数据，不抽象渲染） | `Action`/`Node`(TEXT/LABEL/BUTTON/INPUT/LIST/CONTAINER)/`ViewModel` |
| AudioSink | `audio/AudioSink.java` / 123 | PCM 输出 + 暂停/清理钩子 | `open/write/play/pause/stop/close/setGain/gain`，handle 为不透明 `Object` |
| HudLayer | `hud/HudLayer.java` / 91 | HUD 叠加层显示/更新/隐藏 | `show(id,text,Anchor)/hide/clear/isSupported` + `Anchor` 六方位 |
| PlatformBridge | `platform/PlatformBridge.java` / 115 | 运行环境与文件系统位置 | `environment/configDir/gameDir/loaderName/minecraftVersion/modVersion/isDevelopment` + `Env`，路径用 `java.nio.file.Path` |

设计取舍：
- **零 MC 类型**：通道名用 `String`、载荷用 `Object`+`byte[]`、玩家/音频句柄用不透明 `Object`、路径用 `Path`——MC 类型全部留给各代 adapter。
- **GuiPresenter 不抽象渲染**：各代 Screen 渲染模型差异极大（1.13 前后、1.20 的 GuiGraphicsExtractor），接口只承载数据树与动作意图，渲染按代写（对齐方案 §七的降级策略）。
- **AudioSink 对齐出声链路**：`pause`/`close` 承担原两个 mixin（SyncPauseMixin→Channel.unpause、TempCleanupMixin→Library.cleanup）的语义，adapter 注册 mixin 后回调本接口。

## 五、验证结果

每一步（新增一个 SPI 后）均跑 `python tools/verify_release.py`：

| 步骤 | 源数 | real JDK8 | --release 8 | 11 | 17 | 21 | 25 | 结论 |
|---|---:|---|---|---|---|---|---|---|
| 扩展脚本后基线 | 49 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |
| +NetTransport | 50 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |
| +GuiPresenter | 51 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |
| +AudioSink | 52 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |
| +HudLayer | 53 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |
| +PlatformBridge | 54 | PASS | PASS | PASS | PASS | PASS | PASS | ALL CLEAN |

每档 `EXIT=0 / errors=0 / code-warnings=0 / path-warnings=0`；non-allowed imports（非 java/javax/com.eecccm/com.google.gson）= 0。源数逐个 +1 是"每个接口确实进了六档编译"的直接证据。

骨架冒烟（版本收窄后）：`verify_eras.py --one e0a-legacyfabric` → PASS 21.4s；`--one e0a-forge` → PASS 16.0s。

最终复验：54 源 ALL CLEAN；targets meta = baseline 1.7.10 / latest 26.3 / releaseCount 76 / targetCount 142；api 目录 6 个 java（含骨架期 HttpTransport），MC import 总数 0。

## 六、诚实边界

1. P0 只是**接口定义**：5 个 SPI 目前**没有任何实现类**，也未接入 common/mccore/加载器现有代码——本轮严格"纯新增、不动现有代码"。
2. P1–P6 **未开工**：逻辑上移（~1367 行）、Packet 数据上移、各代 adapter、自动打包都还没做。
3. **低版本 jar 仍未编译/未逐版 remap/未运行时验证**：32 个 era 工程只是配置阶段全绿；本轮 e0a 冒烟也只到配置阶段。
4. 7 个版本四加载器都不覆盖（1.9.1/1.9.2/1.9.3/1.10.1/1.11.1/1.13/1.13.1）；1.7.9 yarn 上游 404 且跨版本 donor remap 冲突已证不可行——即使做完 SPI 也无法覆盖。收窄到 1.7.10 后，1.7.2–1.7.9 已不再列入支持集合。
5. 产物 `.class` 版本仍随当版 MC（26.2=Java 25），"Java 8 核心"指源码可移植性，不是所有产物都是 Java 8 字节码。
6. 骨架期 `HttpTransport.java` 无 GPL 头、无 Provider（历史遗留），本轮未改它；5 个新接口均带完整 GPL 头与 Provider。
7. 本轮改动**未 commit**（git 写操作需用户明确指令，只推 gitee.com/eecccm/yunyy.git）。

## 七、复现命令

```bash
# 六档编译（common + api，每档 real JDK8 + --release 8/11/17/21/25）
python tools/verify_release.py

# 版本收窄后重生成
python zhengli/multiversion/tools/gen_targets.py
python zhengli/multiversion/tools/gen_eras.py

# 骨架配置阶段冒烟
python zhengli/multiversion/tools/verify_eras.py --one e0a-legacyfabric
python zhengli/multiversion/tools/verify_eras.py --one e0a-forge
```
