# 云音乐（yunyy）

在《我的世界》里直接听歌的模组：网易云音乐、酷狗音乐（含概念版）、QQ 音乐三平台点歌、歌单与账号状态，可全服同步聆听，也可自由独享。凭证经 AES-256-GCM 加密并与本机设备码强绑定（换机失效，需重新登录）。

- 模组 ID：`yunyy`
- 版本：1.0.0
- 当前支持：Minecraft **26 大版本**（26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3）× Fabric / Forge / NeoForge，共 15 个目标，均已实机试运行通过；成品见 `dist/26.x/`
- 作者：eecccm
- 主协议：GPL-3.0 + 链接例外（详见「来源与许可」）
- 加载器：Fabric / Forge / NeoForge（另有 Legacy Fabric 等跨版本构建骨架）

> 本模组由 eecccm 与 AI 协作开发，部分内容由 AI 辅助生成。

## 来源与许可

yunyy 是基于 doorbi 的 **cloudmusic-sync（云听歌，MIT 许可）** 重构与扩展而来，并非完全独立实现。部分 UI、播放、网络 payload 与平台网关代码派生自该上游项目。

- 上游：`cloudmusic-sync`，Copyright (c) doorbi，MIT License。
- 本项目的派生与扩展：Copyright (c) eecccm。

为履行上游 MIT 许可「保留版权声明与许可全文」的义务，本仓库随附：

- `LICENSE` — 本项目主许可：GPL-3.0 + 链接例外（依据 GPL-3.0 第 7 条）。
- `LICENSE-MIT` — 上游 MIT 许可全文及双版权声明。

MIT → GPL 为单向兼容：上游 MIT 代码可在保留其版权声明的前提下并入 GPL 项目，因此本项目整体按 GPL-3.0 + 链接例外分发，同时完整保留 doorbi 的 MIT 版权声明。派生源文件的文件头均标注 `Based on cloudmusic-sync © doorbi (MIT)`；Phase 0–4 新增的本地凭证安全相关类为本项目原创，不适用该标注。

链接例外允许本模组与 Minecraft 及 Forge / Fabric / NeoForge 运行时链接，而无需使这些运行时或组合作品整体受 GPL 约束；GPL-3.0 仅约束本模组自身代码。凡修改后分发，须以相同许可开源修改部分并保留原许可与版权声明。

## 功能特性

- **多平台点歌**：网易云音乐、酷狗音乐（标准版与概念版共用一套接入，参数自动区分）、QQ 音乐，搜索即点即播；支持 `/music wyy 歌曲名`、`/music kg 歌曲名`、`/music qq 歌曲名`。
- **歌单导入**：登录账号后拉取自己的歌单，一键加入播放队列。
- **账号状态**：查看账号有效性与 VIP 等级；酷狗支持账号密码 / 扫码 / Cookie 导入，网易云与 QQ 音乐支持扫码 / Cookie 导入。
- **三种歌词**：原文 / 翻译 / 音译三段式显示，可自由开关；歌词与播放信息 HUD 的位置、大小可调整，支持拖动与预设布局。
- **自由听歌**：顺序、列表循环、单曲循环、随机四种播放模式；游客模式（出站请求不携带登录凭证，仅播免费公开歌曲）；「个人聆听」独自收听。
- **全服同步 / 个人聆听**：服务端玩家共同聆听同一首歌，带时间戳校准保证节奏一致；也可切换个人模式。
- **服务端可控**：队列上限、点歌冷却由服主配置；管理员拥有清空队列、切换播放模式等权限。
- **开箱即用**：模组自包含，不依赖任何外部软件。

## 本地凭证安全

账号凭证、Cookie、设备指纹等敏感数据保存在配置目录，不经明文落盘：

- **单一属主保险箱**：`core/crypto` 下的 `LocalVault` 以 `vault/root.secret` 为根密钥，经 HKDF 派生加密密钥与 AAD 密钥，采用 AES-256-GCM 与自描述信封（`YNV1`），带完整性校验、常量时间比较、原子写与文件锁；解密失败只抛异常、不改写原文件。
- **强制设备绑定**：`MachineBinding` 采集本机稳定标识（os.name / os.arch / MAC / machine-id）生成设备码，与 `root.secret` 一并参与 HKDF 派生 `encKey`/`aadKey`。`root.secret` 与数据文件被复制到其他设备后无法派生同一把密钥，解密在密码学层面失败；启动时用 `probe.ynv` 验证本机设备码能否解开数据，不匹配则按「彻底重置」删除会话与 root.secret 并重建。

上述机制已通过三端 javac 编译与 `LocalVault` 13 条加密测试向量验证。

## 支持环境

| 项目 | 说明 |
| --- | --- |
| 当前支持版本 | **Minecraft 26 大版本**：26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3 × Fabric / Forge / NeoForge，共 15 个目标，全部完成云端编包与本机实机试运行（进世界 → 登录 → 拉取歌单 → 同步播放 → 正常退出，逐项日志核验，见 `docs/REBUILD-AND-COMPAT-REPORT.md` 6.5 节）；成品 jar 见 `dist/26.x/` |
| Fabric | Fabric Loader 0.20.0（26.2）/ 0.20.1（26.1、26.1.1、26.1.2、26.3）+ 对应版本 Fabric API（26.1 → 0.145.1+26.1、26.1.1 → 0.145.4+26.1.1、26.1.2 → 0.155.5+26.1.2、26.2 → 0.161.0+26.2、26.3 → 0.170.0+26.3） |
| Forge | 26.1-62.0.9 / 26.1.1-63.0.2 / 26.1.2-64.1.5 / 26.2-65.1.4 / 26.3-66.1.5 |
| NeoForge | 26.1.0.19-beta / 26.1.1.15-beta / 26.1.2.126 / 26.2.0.90 / 26.3.0.103 |
| Java | 主构建 JDK 25（MC 26.x 运行时要求）；`common` 核心层已降至 Java 8 字节码目标 |
| 跨版本骨架 | `multiversion/` 下按 (代, 加载器) 组织的 32 个工程，覆盖 1.7.10 起正式版 |

上表 15 个目标均已实机启动验证通过（三加载器 × 五个 26.x 版本）。**26 以下版本目前只做到跨版本骨架的 Gradle 配置阶段验证，尚未逐版编译与实机测试，留待后续。**

## 安装

1. 安装对应加载器与匹配的 Minecraft 版本。
2. 下载与你加载器对应的 yunyy jar。
3. 将 jar 放入游戏目录的 `mods` 文件夹。
4. 启动游戏，模组即生效。

## 使用

- 按 **U 键**，或聊天框输入 **`/music`**，打开云音乐主界面。
- 点歌：`/music wyy 歌曲名` / `/music kg 歌曲名` / `/music qq 歌曲名`。

检测到设备码不匹配（换机 / 重装系统 / 更换主网卡）时，模组会清空本地凭证文件（`vault/root.secret`、`vault/probe.ynv`、会话 properties）并重建随机根密钥，用户需要重新登录；这是强绑定的固有取舍。

## 配置

模组在配置目录生成 `yunyy-*.properties` 系列文件，用于调节音量、HUD 布局、歌词显示、音频代理等。一般无需手动修改；如需个性化，参照文件内注释调整。本地凭证安全相关文件集中在配置目录的 `vault/` 子目录，请勿手工编辑或删除其中的密钥文件。

## 构建

本项目采用离线可复现的工具链（不依赖网络抓取即可校验与构建，以下命令均在 `work/` 目录执行）：

```bash
# ① common + multiversion/api 六档编译（真实 JDK 8 + --release 8/11/17/21/25）
python tools/verify_release.py

# ② 三端加载器 26.2 离线编译（JDK 25 + 本机 PCL 实例运行库，源码 = common + mccore + 加载器）
python offline_build.py fabric   26.2-0.20.1
python offline_build.py forge    26.2-65.1.5
python offline_build.py neoforge 26.2-26.2.0.90
# 最高支持版本 26.3（用 YUNYY_OUT 隔离输出目录，避免覆盖 26.2 的 classes_check/<loader>）
# YUNYY_OUT=<隔离目录> python offline_build.py forge 26.3-66.1.5

# ③ 打包 26.2 三端 jar 到 work/out/（旧同名 jar 自动改名为 .<时间戳>.bak 留底）
python tools/package_zhengli_loaders.py   # forge / neoforge
python tools/package_zhengli_fabric.py    # fabric
```

跨版本骨架在 `zhengli/multiversion/` 下，由 `multiversion/tools/gen_targets.py`（版本事实来源）与 `multiversion/tools/gen_eras.py`（工程生成）维护，`multiversion/tools/verify_eras.py` 负责配置阶段验证。各 era 工程使用与其加载器代际匹配的 Gradle / JDK；具体矩阵见 `multiversion/build-matrix.json` 与 `multiversion/AUTHORITATIVE-MATRIX.md`。

主源码的加载器模块也可由仓库的 Gradle 工程构建（要求 JDK 25），各加载器版本坐标集中在 `gradle.properties`；其中 Fabric 26.2 因上游缺少 Yarn 26.x 映射，本机改走上面的 `offline_build.py` 离线编译路径。

### 预构建产物

`dist/26.x/` 收录 26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3 × Fabric / Forge / NeoForge 共 15 个成品 jar 与 `SHA256SUMS-26x.txt`（2027-01-01 定稿，15/15 已实机试运行通过，见 `docs/REBUILD-AND-COMPAT-REPORT.md` 6.5 节）；装法与校验见 `dist/26.x/README.md`。

## 模块结构

```
yunyy/
├── common/       # 纯 JDK 核心层：HTTP / JSON / 加密 / 配置 / 队列 / 歌词解析 / 平台网关（不依赖 Minecraft，目标 Java 8）
├── mccore/       # MC 耦合共享层：GUI / HUD / 播放 / 网络 / 服务端状态机 / 权限判定（不依赖加载器）
├── fabric/       # Fabric 入口 + 网络 / HUD 适配
├── forge/        # Forge 入口 + 网络 / HUD 适配
├── neoforge/     # NeoForge 入口 + 网络 / HUD 适配
└── multiversion/ # 跨版本构建骨架：按 (代, 加载器) 组织的工程矩阵
```

依赖方向严格单向：`加载器模块 → mccore → common`。`common` 层零 Minecraft 依赖，是跨版本复用的基础。

## 版本移植

分层架构为跨版本移植而设计：

- **common 层**：零 MC 依赖、目标 Java 8，任何正式版可直接复用，无需改动。
- **mccore 层**：只依赖 Minecraft 稳定 API，同一大版本线内基本零改动；跨 API 断代只调整本层封装点。
- **加载器模块**：薄适配层，Forge / NeoForge / Fabric 各自独立；Legacy Fabric 用于 1.14 以前的版本。

`multiversion/` 按 (代, 加载器) 生成 32 个工程，覆盖 ≥1.7 的正式版；骨架验证为 Gradle 配置阶段（证明构建配置可加载），不等同于逐版编译成品或运行时验证。个别版本（如 1.7.9）因上游 Legacy Yarn 映射缺失，跨版本映射实测不可行，已如实标注为本机不可验证。

## 文档索引

`zhengli/docs/` 下保存了本模组的设计与验收文档：

- `P0-SPI-COMPLETION-REPORT.md` — P0 完成报告：版本下限收窄至 1.7.10 + 五个 SPI 接口定义（P1–P6 未开工）。
- `UNIFIED-CORE-BUILD-PLAN.md` — 统一核心跨版本构建方案（P0–P6 五阶段）。
- `MCCORE-ERA-ADAPTATION-ASSESSMENT.md` — mccore 层跨代适配评估。
- `REBUILD-AND-COMPAT-REPORT.md` — 26.2 三端源码重建、26.3 按键 API 跨版本兼容、26.x 全 15 目标云端编包与本机实机验证记录。
- `ENCRYPTION-DESIGN-PROMPT.md` — 本地凭证加密方案设计提示词（历史设计稿，当前实现为强绑定版，以源码注释为准）。
- `MOD-INTRO.md` — 模组简介。
- `LOWER-VERSION-VALIDATION.md` — 跨版本骨架与低版本映射验证分析。
- `必看.docx` — 使用须知。

## 许可

- 本项目主许可：**GPL-3.0 + 链接例外**（`LICENSE`）。
- 上游派生部分：**MIT**，Copyright (c) doorbi（`LICENSE-MIT`）。

详见本文开头「来源与许可」小节。
