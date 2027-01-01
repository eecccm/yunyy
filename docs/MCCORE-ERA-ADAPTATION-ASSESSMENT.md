# mccore 按代适配工作量评估

> 状态：评估报告（2026-12-05），本轮不改任何代码、不下载实例。
> 依据：磁盘实物逐字取证 + `minecraft-forge-modding` 技能的权威代际断裂点。

## 一、结论先行

1. **"下载实例逐版测试"现在做不了**：`work/out/` 只有 26.2 三端 jar；4 个低版本（1.7.10/1.8/1.9.4/1.12.2）本体虽已下载、profiles 实例已是标准空壳，但**没有对应版本的 yunyy jar**。没有 jar 就没有可测对象——这是先决缺口，不是下载能解决的。
2. **一份 mccore 源码无法跨所有代际**：mccore 58 文件 / 9120 行，232 条 `net.minecraft` import 深度绑定 **1.20.5+ 现代 API**（`CustomPacketPayload`/`StreamCodec` 是 1.20.2+ 才有，`GuiGraphicsExtractor` 是 26.x 新类）。按 Forge 官方四代际断裂点，1.17 前连映射体系都不同（MCP/SRG vs official），一份字节码物理上不可能同时链接。
3. **真正可跨代复用的是 common 层**：common 48 文件 / 12448 行、零 `net.minecraft` 依赖、零重量级第三方依赖（仅 gson），已用真实 JDK8 + JDK25 `--release 8/11/17/21/25` 六档编译全绿。**这 12448 行是唯一能"一份代码走全版本"的资产**，mccore 必须按代重写适配层。
4. **适配工作量集中在三处**：网络包（约 22 个 `*Packet.java` + `PacketCodecs`，`CustomPacketPayload`→旧 `SimpleChannel` 系）、GUI（约 16 个 `*Screen`/overlay，`GuiGraphicsExtractor`→旧 `GuiGraphics`/`PoseStack`）、2 个 mixin（注入目标 `Channel.unpause`/`Library.cleanup` 是 org.lwjgl.openal 现代类）。
5. **建议策略**：按 Forge 技能的策略三——"按代际分支 + 共享最小核心（common）"，从**已有权威构建骨架的 32 个 era 工程**出发逐代适配，而不是下载空壳实例。

## 二、为什么现在下载实例也测不了

| 环节 | 现状 | 缺口 |
|---|---|---|
| 低版本游戏本体 | 已下载：`meta/versions/` 下 1.7.10(5.1MB)/1.8(7.6MB)/1.9.4(8.5MB)/1.12.2(9.9MB) client.jar+json 齐全，Mojang CDN HEAD 200 通 | 无（游戏本体齐） |
| profiles 实例目录 | 4 个标准空壳（axolotl_config.json + .axolotl + 标准子目录），mods 空 | 缺 4 个 natives classifier（lwjgl/jinput/twitch） |
| **yunyy jar** | `work/out/` 只有 26.2 三端 jar（fabric 1172614 / forge 1220416 / neoforge 1219788） | **低版本 jar 全部未编译打包——核心阻塞** |
| mccore/加载器层 | 只适配 26.2（1.20.5+ API） | 未按代适配，低版本 MC API 不兼容 |

结论：下载实例是"最后一公里"，缺的是"先造出能在该版本加载的 jar"。

## 三、mccore 层 API 依赖面（逐字取证）

58 文件 / 9120 行，232 条 `net.minecraft` import，按类分组（次数）：

| MC 类 | import 数 | 引入代际 | 适配难度 |
|---|---:|---|---|
| `net.minecraft.network.chat.Component` | 27 | 1.19+（旧为 `IChatComponent`/`TextComponent`） | 中 |
| `net.minecraft.network.protocol.common.custom.CustomPacketPayload` | 22 | **1.20.2+** | 高（网络栈重写） |
| `CustomPacketPayload.Type` | 21 | **1.20.2+** | 高 |
| `net.minecraft.network.RegistryFriendlyByteBuf` | 20 | **1.20.5+** (`FriendlyByteBuf`→`RegistryFriendlyByteBuf`) | 高 |
| `net.minecraft.network.codec.StreamCodec` | 20 | **1.20.2+** | 高 |
| `net.minecraft.client.gui.GuiGraphicsExtractor` | 18 | **26.x 新类** | 高（GUI 渲染管线重写） |
| `net.minecraft.client.gui.screens.Screen` | 16 | 各代均有但签名大变 | 中高 |
| `net.minecraft.client.gui.components.Button` | 14 | 各代均有，构造器/回调变 | 中 |
| `net.minecraft.network.codec.ByteBufCodecs` | 13 | **1.20.2+** | 高 |
| `net.minecraft.client.Minecraft` | 11 | 各代均有，字段访问变 | 中 |
| `EditBox` 5 / `Identifier` 5 / `MutableComponent` 4 / `ServerPlayer` 3 / `LocalPlayer` 3 / `MouseButtonEvent` 2 / `AbstractSliderButton` 2 / `Font` 2 / `DeltaTracker` 2 / `FormattedCharSequence` 2 / `MinecraftServer` 2 / `DynamicTexture` 2 / `Style` 2 / permissions/commands 各 1 | — | 多为现代 API，个别可回溯 | 中 |

**文件级热点**（import 数）：`GainDevice` 8、`NowPlayingOverlay` 7、`CookiePasteScreen` 7、`PasswordSignInScreen` 7、`ServerCore` 7、`QrSignInScreen` 6、`LayoutStudioScreen` 6、`PlaylistBrowserScreen` 6、`AccessControl` 6；19 个 `net/*Packet.java` 各 4-5 条（全是网络 API）。

**两个 mixin（注入目标为 org.lwjgl.openal 现代类）**：
- `SyncPauseMixin` → `@Mixin(Channel.class)` / `method="unpause"`（`Channel` = OpenAL 现代音频通道）
- `TempCleanupMixin` → `@Mixin(Library.class)` / `method="cleanup"`（`Library` = OpenAL 现代类）

## 四、Forge 四代际断裂点（权威，决定适配分界）

| 代际 | MC 版本 | 构建插件 | 开发/生产映射 | 生命周期/网络/注册 |
|---|---|---|---|---|
| **A Legacy** | ≤1.12.2 | FG 1.x/2.x | MCP / SRG | `@EventHandler` 三阶段、`GameRegistry`、网络 1.13 前的 register 包、`mcmod.info`、Mixin 不内置 |
| **B** | 1.13–1.16.5 | FG 3.x/4.x | stable/snapshot → SRG | 扁平化+ModLauncher、并行四 setup 事件、`DeferredRegister`、网络 1.13 重写为 `SimpleChannel`、Mixin 1.15.2/1.16.1 起内置 |
| **C** | 1.17–1.20.1 | FG 5.x/6.x | `official` → reobf SRG | official 映射、AT 用 official/SRG、Mixin 需显式 `--mixin`+Manifest `MixinConfigs` |
| **D** | 1.20.2+ | FG 7.x / ModDevGradle | `official` → official 趋势 | `CustomPacketPayload`/`StreamCodec`、JPMS 合并 sourceset、网络/命令/GUI 全现代化 |

**关键结论**：mccore 现用的 `CustomPacketPayload`/`StreamCodec`/`RegistryFriendlyByteBuf` 是**代际 D（1.20.2+）专属**，其中 `RegistryFriendlyByteBuf` 更是 1.20.5+；`GuiGraphicsExtractor` 是 26.x 新增。要下沉到 A/B/C，网络层与 GUI 层必须**逐代重写**，不是改几个 import 能解决。

## 五、按代适配工作量估算

> 估算口径：common 12448 行零 MC 依赖直接复用；mccore 9120 行按"网络层/ GUI 层/核心逻辑"拆分。工作量以"人日"粗估，含编码+该代实机冒烟，不含构建骨架（已有 32 工程）。

| 目标代 | 版本范围 | 网络层（22 Packet + Codecs，约 2000 行） | GUI 层（16 Screen/overlay，约 3000 行） | 核心逻辑（ServerCore/SoloPlayback 等，约 4000 行） | Mixin×2 | 合计估计 |
|---|---|---|---|---|---|---|
| **D 现役** | 1.20.5–26.3 | 已适配（0） | 已适配（0） | 已适配（0） | 已适配（0） | **已完成**（26.2 已冒烟通过） |
| **C** | 1.17–1.20.1 | 重写 `CustomPacketPayload`→`SimpleChannel`/`FriendlyByteBuf`（约重写 2000 行） | `GuiGraphicsExtractor`→`GuiGraphics`/`PoseStack`，Screen 签名适配（约重写 2500 行） | 大部分可移植，改 `Identifier`→`ResourceLocation`、Component 构造、命令 API（约改 800 行） | 换 OpenAL 目标类/注入点 | **约 8–12 人日** |
| **B** | 1.13–1.16.5 | 同上 + stable/snapshot 映射 + 并行 setup 的 `enqueueWork`（约 2000 行） | 同上，Mixin 1.15.2+ 才内置（1.13/1.14 需外挂，GUI 另调） | `ResourceLocation`/Component/`IChatComponent` 回溯 + 注册改 `DeferredRegister`（约 1000 行） | 1.13/1.14 无内置 Mixin，注入方案另计 | **约 12–18 人日** |
| **A Legacy** | 1.7.2–1.12.2 | `SimpleChannel`→FML 插件通道/`FMLIndexedMessageToMessageCodec`（约 2000 行） | `Screen`→`GuiScreen`、`GuiGraphics`→draw 方法，全重写（约 3000 行） | `@EventHandler` 三阶段、`GameRegistry`、大量 API 回溯（约 1500 行） | Mixin 不内置，需 coremod/ASM 或放弃 | **约 18–25 人日** |
| **Fabric** | 1.14+ | 沿用 `CustomPacketPayload`（Fabric API 同代），改动小 | `GuiGraphicsExtractor` 适配 | 基本可移植 | mixin 直接可用 | **约 2–4 人日/代** |
| **NeoForge** | 1.20.2+ | 与 D 同 API，payload 流略有别 | 基本可移植 | 基本可移植 | 直接可用 | **约 1–2 人日/代** |

**合计**：把 mccore 下沉覆盖 A/B/C 三代 Forge，粗估 **38–55 人日**；Fabric/NeoForge 各代增量较小。**这是一项独立的大工程，不是"顺手下载实例测一下"能完成的。**

## 六、建议路径（不改代码，供决策）

1. **先明确目标代优先级**：用户此前口径是"≥1.7 全正式版"，但 mccore 只适配到 D 代 26.2。建议先定"哪个代最想要"（例：先做 C 代 1.20.1 覆盖最多玩家，还是先做 A 代 Legacy 覆盖 1.7.10/1.12.2 真实实例）。
2. **从 32 era 构建骨架出发，不从不完整实例**：骨架已验证 32/32 配置阶段可加载，是比空壳 profiles 更可靠的起点。
3. **每代独立分支 + 共享 common**：common 12448 行纯逻辑直接复用，只重写 mccore 适配层与 loader 入口，避免污染 26.2 已稳定产物。
4. **先做 1 个代做标杆**：建议选 C 代 1.20.1（玩家基数大、API 回溯可控），跑通"适配→编译→打包→真实实例冒烟"全链，再复制到其他代。
5. **7 个无加载器覆盖版本**（1.9.1/1.9.2/1.9.3/1.10.1/1.11.1/1.13/1.13.1）与 **1.7.9 yarn 缺口**（上游 404、跨版本 donor remap 冲突已证不可行）：即使做了适配也无法覆盖，需如实标注。

## 七、诚实边界

- 本报告是**基于 import 面与代码量的静态估算**，未实际改动任何 mccore 代码、未编译任何低版本 jar、未启动任何低版本游戏。
- 人日数字是粗估，实际工作量需在具体代编码中校准；尤其 A Legacy 的 Mixin 注入（无内置 Mixin）存在方案不确定性。
- 本轮所有数据来自磁盘实物（`zhengli/{common,mccore,fabric,forge,neoforge}/src/main/java`）与 `minecraft-forge-modding` 技能权威断裂点，未沿用旧记忆结论。
