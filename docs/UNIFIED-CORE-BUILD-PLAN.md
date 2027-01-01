# 一套核心代码 + 自动打出全版本/加载器包 —— 落地方案

> 状态：方案（2026-12-05），本轮不改任何代码、不出包。
> 用户目标原话（m09986）：「要用同一套代码支持所有版本和加载器」；已确认口径 = 一套核心 + 自动打包。
> 依据：磁盘实物逐字取证 + `minecraft-forge-modding` 技能权威代际断裂点。

## 一、结论先行

1. **这条路可达**，而且是业界标准（Architectury / ForgeGradle + Loom 多目标都这么做）：你只维护**一套核心逻辑 + 一组接口**，构建工具自动产出 84 版本 × Fabric/Forge/NeoForge/Legacy 的安装包。
2. **现在的代码已经有一半底子**：common 层 12448 行零 MC 依赖、天生全版本通用；32 个 era 构建工程已存在且配置阶段 32/32 全绿——自动打包的"骨架"已经搭好。
3. **问题只在一处**：mccore 层 9120 行把"纯逻辑"和"对接游戏的接口实现"混在一起，导致它只能在 26.2 上编译。解决办法 = **把纯逻辑上移 common，把游戏对接抽象成接口，每个代/加载器只写一份接口实现**。
4. **这样能省掉绝大部分重复**：核心业务逻辑只维护一份；每个代/加载器要写的是"接口实现"（网络编解码、GUI 渲染、音频钩子），比现在整块 mccore 小得多。
5. **但要说实话**：接口实现仍然要按代写（1.12 的网络接口和 1.20 的根本不是一回事），"一套代码"指的是**一套核心 + 一套构建流程**，不是"一个 jar 通吃"。这是物理边界，不是努力程度问题。

## 二、现有代码的真实分层（取证）

| 层 | 文件数 | 行数 | MC 依赖 | 现状 |
|---|---:|---:|---|---|
| common | 48 | 12448 | 0（仅 gson） | ✅ 六档编译全绿，天生全版本通用 |
| mccore | 58 | 9120 | 232 条 import，深绑 1.20.5+ | ❌ 只能在 26.2 编译，是唯一障碍 |
| fabric | 6 | 379 | 10 条 | 薄适配层（已经是好架构） |
| forge | 4 | 452 | 30 条 | 薄适配层 |
| neoforge | 4 | 413 | 8 条 | 薄适配层 |

**关键洞察**：加载器层已经很薄（各 400 行左右），说明项目本来就是"核心厚、适配薄"的正确结构。**唯一要做的，是把 mccore 里混进去的纯逻辑再往 common 挪一层，并给 mccore 定义清晰接口。**

## 三、现成的抽象雏形（不用从零造）

- `mccore/client/ClientNet.java:22` 已是 SPI：定义 `Impl` 接口，各加载器在客户端初始化时注入自己的实现，未注入时用 `UNBOUND` 空实现兜底防 NPE。这是"接口 + 多加载器实现"的现成范例。
- `multiversion/api/net/HttpTransport.java` 已是 Java 8 HTTP 抽象（当前只有这一个文件，可扩充为完整 SPI 集合）。
- 32 个 `era-e<N>-<loader>/` 构建工程 + `build-matrix.json` + `gen_eras.py` + `verify_eras.py` = 自动打包骨架，配置阶段已 32/32 全绿。

## 四、目标架构（四层）

```
common（纯逻辑，零 MC 依赖，Java 8）        ← 只维护一份，全版本通用
   │
api（SPI 接口集合，零 MC 依赖）              ← 只维护一份，定义"游戏能帮我做什么"
   │
adapter-<代>（SPI 实现，每代/加载器一份）    ← 按代写，网络编解码 / GUI 渲染 / 音频钩子
   │
构建工具（已有 32 工程）自动打包             ← 产出全版本 × 加载器 jar
```

### 4.1 哪些纯逻辑要上移 common（取证：低 MC 依赖文件）

| 文件 | 行数 | 当前 MC import | 上移处理 |
|---|---:|---|---|
| `client/PlaybackEngine.java` | 666 | 2（Minecraft / Component） | 主体是 HTTP 流 + JLayer 解码 + 播放状态机，纯逻辑；把 2 处 MC 调用改成接口回调后整类上移 |
| `client/PlayQueue.java` | 189 | 1（Component） | 队列纯数据，Component 换接口 |
| `client/ClientPacketHandlers.java` | 167 | 2（Minecraft / Component） | 上行/下行处理逻辑上移，UI 回调走接口 |
| `client/SyncSnapshot.java` | 102 | 1（Component） | 状态快照纯数据 |
| `util/ErrorMessages.java` | 113 | 2（Component / MutableComponent） | 错误信息映射，改返回 String 由适配层转 Component |
| `util/DisplayNames.java` | 102 | 2（同上） | 同上 |
| `util/PacketIds.java` | 28 | 1（Identifier） | ID 常量，改 String，适配层转 Identifier |

以上约 1367 行可上移为纯逻辑（一次上移，全版本复用）。

### 4.2 要定义哪些 SPI 接口（基于实测 API 面）

| SPI 接口 | 抽象什么 | 各代实现内容 | 现有对应 |
|---|---|---|---|
| `NetTransport` | 网络注册 + 收发 + 包编解码 | 用各代 `SimpleChannel`/`CustomPacketPayload`/FML 插件通道 | `ClientNet` 雏形 |
| `GuiPresenter` | 界面数据 + 按钮行为（显示什么） | 各代把数据渲染成 `Screen`/`GuiScreen` | 需新建 |
| `AudioSink` | 音频输出 + 暂停/清理钩子 | 各代接 OpenAL `Channel`/SoundManager | 出声链路 + 2 mixin |
| `HudLayer` | HUD 叠加层 | 各代 HUD 注册 API | 已有三加载器各自实现 |
| `PlatformBridge` | 服务端/客户端环境、路径、注册 | 各代 `FMLPaths`/Fabric 环境等 | 部分在加载器层 |

**关键设计**：22 个 `*Packet.java` 的**数据部分**（如 `PlayPacket` 的 songId/title/artist/audioUrl/coverUrl/startAtMillis/serverSentAtMillis/durationMillis/provider 共 9 字段）与网络 API 无关，可全部上移 common 当纯 POJO；只有 `implements CustomPacketPayload` + `StreamCodec` 编解码那几行留在各代 adapter。这样**包结构全版本共用，只写编解码**。

### 4.3 自动打包怎么做（已有骨架）

`build-matrix.json` 已登记 32 个 (代,加载器) 工程及其 Gradle/JDK/插件/映射配置，`gen_eras.py` 已能一键生成 32 工程，`verify_eras.py` 已能批量验证。扩展点：
- 每个工程增加一步"编译 common + api + 对应 adapter → 打 jar"；
- 统一产物命名 `yunyy-1.0.0+mc<版本>-<加载器>.jar`；
- 一个脚本循环 32 工程产出 32 个目标包，覆盖 84 版本（一包可服务一个代内多版本时复用）。

## 五、分阶段路线（每阶段可独立验收）

| 阶段 | 内容 | 产出 | 验收 |
|---|---|---|---|
| P0 | 定义 SPI 接口集合（api 层），保持零 MC 依赖 | api 层接口 | 六档编译全绿 |
| P1 | 低依赖纯逻辑上移 common（4.1 表 7 文件 ~1367 行） | common 增厚，MC import 归零 | 六档编译全绿 + 行为不变 |
| P2 | 22 个 Packet 数据上移 common，编解码留 adapter | 纯 POJO 包结构 | 六档编译全绿 |
| P3 | 把现有 mccore 改造成代 D（26.2）的 adapter | adapter-d 实现 | 26.2 打包 + 真实冒烟通过 |
| P4 | 按代写 adapter-c（1.17–1.20.1） | adapter-c | 1.20.1 真实实例冒烟 |
| P5 | adapter-b / adapter-a（旧代）+ Legacy Fabric | 各代实现 | 各代实机冒烟 |
| P6 | 构建脚本串起 32 工程自动打包 | 一键产出全版本包 | 32 包全生成 + 抽检可加载 |

## 六、工作量重估（对比"按代各写各的"）

| 方案 | 核心维护 | 每代重复 | 总估 |
|---|---|---|---|
| 按代各写各的（上一版报告） | 无共享 | 每代重写 mccore 9120 行 | 38–55 人日 |
| **一套核心 + SPI + 自动打包（本方案）** | common 12448 + api + 上移 1367 行，只写一次 | 每代只写 adapter（网络编解码 + GUI 渲染 + 音频钩子，约 2000–3000 行/代） | SPI 设计 + 上移约 8–12 人日；每代 adapter 约 6–10 人日；全代约 40–60 人日，但**核心只维护一份，后续加版本成本大幅下降** |

说明：一次性覆盖全部代的总人日与"各写各的"相近，但**长期维护成本显著更低**——这才是"一套核心代码"的真正价值。若只做 1–2 个代，本方案的前期 SPI 投入（8–12 人日）需要摊薄，未必比直接适配快。

## 七、诚实边界与风险

- 本方案是**静态分析 + 现有代码取证**得出的架构设计，未实际写任何 SPI 接口、未上移任何文件、未编译任何低版本 jar。
- "一套核心"不等于"零适配"：网络/GUI/音频三处的代际差异是客观存在的，接口实现仍要按代写。
- GUI 抽象（`GuiPresenter`）成本最高——各代 Screen 的渲染模型差异大（尤其 1.13 前后），可能需要"接口只抽象数据、渲染完全按代写"的降级策略，具体在 P0/P3 评审时定。
- 7 个版本三方加载器都不覆盖（1.9.1/1.9.2/1.9.3/1.10.1/1.11.1/1.13/1.13.1），1.7.9 yarn 上游 404 且跨版本 donor remap 冲突已证不可行——即使做完 SPI 也无法覆盖，需如实标注。
- 产物.class 版本仍随当版 MC（26.2=Java25 不可改），"Java 8 核心"指源码可移植性，不是所有产物都是 Java 8 字节码。

## 八、待拍板

1. **是否按本方案立项**（一套核心 + SPI + 自动打包），还是先只做一个代验证 ROI？
2. 若立项，P0（定义 SPI 接口）是否可以立即开工——这一步纯新增、不动现有代码、风险最低。
3. GUI 抽象深度：接口只抽象"数据+行为"还是也尝试抽象"渲染"（前者稳、后者省但难）。
