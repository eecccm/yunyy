# 26.2 三端重建 + 26.3 按键跨版本兼容修复报告

> 日期：2026-12-31　范围：`zhengli` 主工程（common / mccore / fabric / forge / neoforge）+ `multiversion/api`（仅核对）+ `work/offline_build.py`、`work/tools/package_*.py`
> 状态：2027-01-01 已按用户指令在本地提交（未推送任何远端）；未改动任何游戏实例目录。

## 一、结论先行

| # | 发现的不足 | 处理 |
|---|---|---|
| 1 | `forge/.../YunyyForgeClient.java` 在 12-26 被改成只用 26.3 的按键 API（`Type.KEYBOARD` / `isKeyDown(int)`），且整文件中文变成乱码 → 26.2 编译直接 2 个错误 | **已修**：乱码恢复为 UTF-8，按键逻辑抽到跨版本兼容层 `MenuKeyCompat` |
| 2 | fabric / neoforge 客户端仍是 26.2 专有写法（`Type.KEYSYM,85` + `GLFW.glfwGetKey(win,85)`），在 26.3 编译会失败 | **已修**：两端同样改走 `MenuKeyCompat` |
| 3 | `work/out/` 三端 26.2 成品 jar 是 12-05 的，早于 12-12 / 12-21 / 12-26 的源码改动（AccountSessionStore、SecretCipher、Redactor、TraceLog、新文件 SafeParse / YunyyFileLog / VerifyLog、KugouGateway、QQMusicGateway、PlaybackEngine、GainDevice、两个 Mixin、YunyyForgeClient） | **已修**：用当前源码重新离线编译并打包三端 26.2 jar（旧 jar 自动改名 `.20261231-*.bak` 留底） |
| 4 | `work/offline_build.py` 只支持 forge / neoforge 且 MC 构件路径写死 26.2，不支持 fabric、不清理旧 `.class`、不能隔离 26.3 输出目录 | **已修**：按 `(加载器, 版本目录)` 自动解析构件，新增 fabric 分支、清空输出目录、`YUNYY_OUT` 隔离 |
| 5 | 文档与实际不一致：`multiversion/README.md` 写「75 个正式版 / 139 个目标」「无 core/、无 api/」、gradle 路径多写一层 `../`；主 README 构建段仍引用旧 `mkfargs.py zhengli common` 流程，文档索引缺 P0 三篇 | **已修**：按 `targets.json` 现状（76 版 / 142 目标 / fabric 48、forge 56、legacyfabric 16、neoforge 22）与真实脚本更新 |

## 二、根因与修复细节

### 2.1 26.3 按键 API 改名（实测两个 Forge 构件）

| 项 | 26.1 / 26.2（forge 26.2-65.1.5） | 26.3（forge 26.3-66.1.5） |
|---|---|---|
| `InputConstants.Type` 枚举 | `KEYSYM`、`SCANCODE`、`MOUSE` | `KEYBOARD`、`MOUSE` |
| U 键键码 | `KEYSYM` 85（探针：`getOrCreate(85).getName() = key.keyboard.u`） | `KEYBOARD` 24（探针：`getOrCreate(24).getName() = key.keyboard.u`；85 是 keypad multiply） |
| 原始按键状态 | `isKeyDown(Window, int)` | `isKeyDown(int)` |
| 两版共有 | `KeyMapping(String, int, Category)`（26.2 字节码内部委托 `Type.KEYSYM`，26.3 委托 `Type.KEYBOARD`）、`InputConstants.getKey(String)`、`Minecraft.getWindow()` | 同左 |

修复方式：新增 `mccore/src/main/java/com/eecccm/yunyy/mccore/client/MenuKeyCompat.java`

- `menuKeyCode()`：反射探测 `InputConstants.Type` 是否存在字段 `KEYBOARD` → 有则 24，否则 85；
- `isKeyDown(Minecraft)`：遍历 `InputConstants` 的 `isKeyDown` 方法，`(int)` 走 26.3 分支，`(Window,int)` 走 26.1/26.2 分支，异常按未按下处理；
- 三个加载器入口统一：`new KeyMapping("key.yunyy.open_menu", MenuKeyCompat.menuKeyCode(), KEY_CATEGORY)`，兜底改为 `MenuKeyCompat.isKeyDown(client)`，删掉各自对 `InputConstants.Type.KEYSYM` 与 `org.lwjgl.glfw.GLFW.glfwGetKey` 的直接引用；
- `forge/.../YunyyForgeClient.java` 的文件头、注释全部还原为正常 UTF-8（原乱码成因：PowerShell 5.1 默认 GBK 写文件把 UTF-8 中文二次编码；本轮用 Write 工具直接落 UTF-8 无 BOM）。

### 2.2 离线构建脚本 `work/offline_build.py`

- `loader_classpath(module, verdir)` 按加载器解析：
  - fabric：`cpall2/0-mc.jar` + version json 全部库（含 fabric-loader / sponge-mixin）+ `work/.fabricapi/*.jar`（44 个拆分包）；
  - forge：`net/minecraftforge/forge/<verdir>/forge-<verdir>-client.jar`；
  - neoforge：`minecraft-client-patched-<nfver>.jar` + `neoforge-<nfver>-universal.jar`；
- 每次编译前清空 `classes_check/<module>`（仅限 `work/classes_check` 之下），避免已删类的 `.class` 残留进 jar；
- `YUNYY_OUT` 可将非主目标（26.3）编译到独立目录（本轮用 `work/classes_check/forge_26.3`）。

## 三、验证结果

### 3.1 编译（JDK 25，`javac --release 25 -Xlint:all -encoding UTF-8`）

| 目标 | 版本目录 | 源文件 | 结果 | 警告 | 输出类数 |
|---|---|---:|---|---:|---:|
| fabric 26.2 | `26.2-0.20.1` | 116 | EXIT=0，0 错误 | 9（全部来自 gson / 0-mc.jar 类文件注解） | 171 |
| neoforge 26.2 | `26.2-26.2.0.90` | 114 | EXIT=0，0 错误 | 4（同上 + 1 条无关 `daedalus .lzma` 路径提示） | 169 |
| forge 26.2 | `26.2-65.1.5` | 114 | EXIT=0，0 错误 | 22（同上） | 169 |
| forge 26.3（新增验证） | `26.3-66.1.5` | 114 | EXIT=0，0 错误 | 24（同上 + 26.3 版本 json 缺失的 natives 坐标提示） | 169 |

修复前 `offline_build.py forge 26.2-65.1.5` 复现 2 个错误（已消失）：
`new KeyMapping(..., InputConstants.Type.KEYBOARD, 24, ...)` → `符号: 变量 KEYBOARD 位置: 类 Type`；
`InputConstants.isKeyDown(24)` → `无法将方法 isKeyDown应用到给定类型（需要: Window,int）`。

### 3.2 产物（`work/out/`，2026-12-31 20:26，旧同名 jar 已改名备份）

| 文件 | 字节 | 类数 | SHA-256 |
|---|---:|---:|---|
| `yunyy-1.0.0+mc26.2-fabric.jar` | 1,175,974 | 171（+ `META-INF/jars` 2 个嵌套库） | `0b61506fa0b95205fb322e9a2af5b2e6c8c542465dfbf2c783a65468cad702dc` |
| `yunyy-1.0.0+mc26.2-forge.jar` | 1,224,592 | 531（含平铺 zxing / jlayer） | `bd92a5eb0846794b9852329a90831e4100286b10142618ead8ad61bc3d36c6c3` |
| `yunyy-1.0.0+mc26.2-neoforge.jar` | 1,223,767 | 531 | `c388c1bc2843d284c09a9f1d326658d2c41ae0594d582afa50c5b62092af783b` |

打包脚本自检均通过：`missing=NONE`、`违禁条目=none`（无 `META-INF/jars/**` 与 `fabric.mod.json` 残留于 forge/neoforge）、`mods.toml` 占位符全部展开。
回读验证：三端 jar 均含 `com/eecccm/yunyy/mccore/client/MenuKeyCompat.class`；`javap -c` 显示 `YunyyForgeClient` 已改为调用 `MenuKeyCompat.menuKeyCode()` 与 `MenuKeyCompat.isKeyDown(Minecraft)`，不再直接引用 `InputConstants`。

### 3.3 common + api 六档

本轮未改 `common/` 与 `multiversion/api/` 源码；本会话早前实跑 `python tools/verify_release.py`（57 源，真实 JDK 8 + `--release` 8/11/17/21/25）全部 PASS、0 warning。

## 四、仍存在的缺口（未在本轮处理）

1. **P1–P6 未开工**（`UNIFIED-CORE-BUILD-PLAN.md`）：SPI 逻辑上移、Packet 数据上移、各代 adapter、自动打包；5 个 SPI 仍无实现类。
2. **32 个 era 工程仅配置阶段全绿**：e10-forge 曾由 Gradle 产出完整包（12-26，但该包是按 26.3 源码编译的旧版本，需要时可用本轮源码重跑 era-e10-forge）；其余 era 只有 core+api 骨架包或没有产物；低版本未做 mccore/adapter 适配。
3. ~~**NeoForge 26.3 未编译验证**~~ → **已由云端补齐**（见第六节）：本机仍没有 26.3 的 NeoForge 构件，云端用「MC 26.3 官方客户端 + NeoForge 26.3.0.103 universal + 安装器声明的 27 个 FML 依赖」完成编译，三端 26.3 产物已取回 `work/out/`。
4. **Fabric 26.2 的 Gradle / Loom 路径仍不可用**（上游无 Yarn 26.x 映射），依赖 `offline_build.py`。
5. **游戏实例 `mods/` 目录里的 jar 仍是旧版**（Forge 实例 12-12、NeoForge / Fabric 实例 11-15），本轮只产出到 `work/out/`，未部署、未重启实机冒烟。
6. **Git**：`zhengli` 工作区仍未提交（本轮新增/修改的文件都在工作区）；仓库内还留有 `*.bak*`、`multiversion/tools/dist/`、`gradle-9.7.0/`、`era-e10-forge/_backup_*`、`postbuild_fix.py`、`src/era` 等未跟踪内容 —— 需按用户确认后的整理方案处理。

## 五、复现命令（均在 `work/` 下执行）

```bash
python offline_build.py fabric   26.2-0.20.1
python offline_build.py neoforge 26.2-26.2.0.90
python offline_build.py forge    26.2-65.1.5
YUNYY_OUT=classes_check/forge_26.3 python offline_build.py forge 26.3-66.1.5

python tools/package_zhengli_loaders.py   # forge + neoforge
python tools/package_zhengli_fabric.py    # fabric
python tools/verify_release.py            # common + api 六档
```

## 六、云端 26.3 三端编译验证（2026-12-31 晚，云主机 vm，Linux x86_64 2 核 3.9 GiB）

> 规则（已写入长期偏好）：本工程及类似项目的**编译与各种测试放到云主机（vm）**，本机 Windows 只做「实机运行」。

### 6.1 云主机环境准备（全部在 `/home/user/yunyy-cloud/`）

| 组件 | 来源 | 说明 |
|---|---|---|
| JDK 25 | Adoptium API → GitHub（`jdk-25.0.5.1+2`，Temurin LTS，141,362,230 字节） | 云主机原只有 OpenJDK 11（无 javac） |
| MC 26.3 客户端 + 114 个库 | Mojang `piston-meta` 的 `26.3.json` → `piston-data` / `libraries.minecraft.net` | `mc/0-mc.jar` + `mc/libs/**`，115/115 全部成功 |
| NeoForge 26.3.0.103 | `maven.neoforged.net` 在云主机稳定 503（envoy upstream timeout），改走 **BMCLAPI 镜像** `bmclapi2.bangbang93.com/maven/` | `neoforge-26.3.0.103-universal.jar` + installer |
| NeoForge 运行时依赖 27 个 | 安装器内 `version.json`（fancymodloader 12.0.12、bus 8.0.5、accesstransformers 11.0.2、sponge-mixin 0.17.4 等） | BMCLAPI 优先，缺的回退 Maven Central |
| Forge 26.3-66.1.5 客户端 | 安装器 `data/client.lzma` + `binarypatcher 1.3.4` 手动对 `0-mc.jar` 打补丁 | 产物 SHA-1 `5204a74b2c71ae37aa872bffe09ce73971747d23`，与 `install_profile.json` 的 `PATCHED_SHA` 一致 |
| Forge 运行时依赖 39 个 | Forge 安装器 `version.json`（eventbus 7.0.6、fmlcore、modlauncher 10.2.6 等） | `maven.minecraftforge.net` 直连可达 |
| Fabric loader 0.19.5 + Fabric API 0.170.0+26.3 | `maven.fabricmc.net` | Fabric API 拆出 45 个模块 jar |

脚本：`mc_fetch.py`（MC 库）、`nf_libs_fetch.py`（NeoForge 依赖）、`cloud_build.py`（等价 `offline_build.py`，按模块拼 classpath 调 `javac --release 25 -Xlint:all -encoding UTF-8`）、`cloud_package.py`（等价 `work/tools/package_zhengli_loaders.py` + `package_zhengli_fabric.py`，jar 名按 `gradle.properties` 里的 `minecraft_version` 取 26.3，且拒绝覆盖已存在文件）。

> 与本地 26.2 的差异：NeoForge 没有用 `minecraft-client-patched`（该构件是本地启动器生成的，不在 Maven 上），而是用 **官方未混淆 26.3 客户端 jar + universal jar + FML 依赖**；Forge 用 binarypatcher 生成的补丁客户端 jar（与安装器产物哈希一致）。离线 javac 只校验编译期符号，运行时仍以实机为准。

### 6.2 编译结果

| 目标 | 源文件 | 结果 | 警告 | 输出类数 |
|---|---:|---|---:|---:|
| neoforge 26.3 | 114 | EXIT=0，0 错误 | 5（`Contract` / `joml` 类文件注解，来自第三方 jar） | 169 |
| fabric 26.3 | 116 | EXIT=0，0 错误 | 5（同上） | 171 |
| forge 26.3 | 114 | EXIT=0，0 错误 | 11（同上） | 169 |

### 6.3 产物（`work/out/`，由云端取回，SHA-256 与云主机一致）

| 文件 | 字节 | 类数 | SHA-256 |
|---|---:|---:|---|
| `yunyy-1.0.0+mc26.3-fabric.jar` | 1,175,972 | 171 | `044838a763d6758a1e20a5144be21fbede8976a28d1d3de5836506486d25f71c` |
| `yunyy-1.0.0+mc26.3-forge.jar` | 1,224,590 | 531 | `46364f9721be6c08e9466dec6810ca9354c91b644155ed3c29f25e3522b0834f` |
| `yunyy-1.0.0+mc26.3-neoforge.jar` | 1,223,766 | 531 | `39ddb99438e960c9ee3756d4fcfc27dd1b03016dbf61eaa7b6044db3c8276b69` |

- 校验清单：`work/out/SHA256SUMS-26.3.txt`（已按最终 26.3 三包重写，见 6.5；上表哈希为 2026-12-31 首次云端构建记录，之后云端按占位符模板统一重出的最终 26.3 三包为 fabric `4708a43f…`、forge `46336d4f…`、neoforge `7bcf6bcb…`）。
- 打包自检：三端 `missing=NONE`、`违禁条目=none`（forge/neoforge 无 `META-INF/jars/**`）、`mods.toml` 占位符全部展开。
- 回读：`javap -c` 确认三端 jar 的客户端入口分别调用 `MenuKeyCompat.menuKeyCode()/isKeyDown(Minecraft)`；字节码主版本 69（Java 25），forge/neoforge 平铺的 zxing（52）/jlayer（50）保持原版本。

### 6.4 尚未做（留待后续）

- ~~26.3 **实机运行**~~：已于 2027-01-01 完成，见 6.5（26.3 的 fabric / neoforge 在 D 盘实机，forge 在 C 盘实机）。
- 26.3 的 Gradle / ModDevGradle / ForgeGradle 全流程构建：云主机访问 `maven.neoforged.net` 503，本次未走 Gradle，仍用离线 javac 校验。

### 6.5 实机试运行 15/15 通过（2027-01-01）

- **范围**：26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3 × fabric / forge / neoforge，共 15 个 jar，均为 `work/out/` 里的最终产物。
- **方式**：本机只做实机运行（编译/打包在云主机完成，未 push 到任何远端）。
  - C 盘原有 4 个实例直接启动：26.2-Fabric(loader 0.20.0)、26.2-NeoForge 26.2.0.90、26.2-Forge 65.1.4、26.3-Forge 66.1.5。
  - 其余 11 个目标在 `D:\MC26` 全新安装（原版 26.1/26.1.1/26.1.2/26.3 + Fabric loader 0.20.1/API、Forge 62.0.9/63.0.2/64.1.5、NeoForge 26.1.0.19-beta/26.1.1.15-beta/26.1.2.126/26.3.0.103），用 `work/tools/mc26_d_setup.py` 安装、`mc26_d_launch.py` 以 `--quickPlaySingleplayer <存档>` 直接进世界；26.1.x 用 26.2「测试」存档并把 level.dat 的 DataVersion/Version 回写为 4786/4788/4790（`mc26_d_prepare.py`），26.3 用「New World」存档。11 个实例都放进 `yunyy` jar（Fabric 另带对应版本 Fabric API）并复制可用 `config/`（酷狗凭据复用登录）。
  - 每个实例里由用户手动完成：账号登录校验 → 打开歌单 → 导入 1 首到个人播放并起播 → 退出游戏。
- **判定**：`work/tools/mc26_d_summary.py` 对 15 份 `work/tools/launch_*.log` 逐份检查，同时满足「进入过世界 + 4 类 `[VERIFY]`（登录 / 获取歌单-STD / 同步播放-playurl v5 / 临时清理-TempCleanupMixin）+ 出现 `Stopping!` 正常退出」才记通过，结果 `ALL_OK = True`。
- **清理**：`D:\MC26`（约 2.0 GB）测试完成后已整体删除，磁盘剩余 40.7 GB。
- **产物校验**：`work/out/SHA256SUMS-26.3.txt` 已按最终 26.3 三包重写（fabric `4708a43f…`、forge `46336d4f…`、neoforge `7bcf6bcb…`），与 `SHA256SUMS-26x.txt` 一致。

| MC | 加载器 | 日志文件 | 进世界 | 登录 | 歌单 | 同步播放 | 清理 | 正常退出 |
|---|---|---|---|---|---|---|---|---|
| 26.1 | fabric | `launch_26.1-0.20.1.log` | 09:30:32 | 09:30:47 | 09:30:50 | 09:30:52 | 09:30:55 | 是 |
| 26.1.1 | fabric | `launch_26.1.1-0.20.1.log` | 09:35:52 | 09:36:04 | 09:36:07 | 09:36:10 | 09:36:13 | 是 |
| 26.1.2 | fabric | `launch_26.1.2-0.20.1.log` | 09:37:03 | 09:37:15 | 09:37:19 | 09:37:21 | 09:37:44 | 是 |
| 26.2 | fabric | `launch_26.2-0.20.0.log` | 21:19:09 | 21:19:27 | 21:19:30 | 21:19:35 | 21:19:41 | 是 |
| 26.3 | fabric | `launch_26.3-0.20.1.log` | 09:38:31 | 09:38:45 | 09:38:48 | 09:38:50/09:38:59 | 09:39:35 | 是 |
| 26.1 | forge | `launch_26.1-forge-62.0.9.log` | 09:40:09 | 09:40:20 | 09:40:25 | 09:40:27 | 09:40:53 | 是 |
| 26.1.1 | forge | `launch_26.1.1-forge-63.0.2.log` | 09:41:34 | 09:41:48 | 09:41:52 | 09:41:55 | 09:42:20 | 是 |
| 26.1.2 | forge | `launch_26.1.2-forge-64.1.5.log` | 09:42:56 | 09:43:08 | 09:43:10 | 09:43:12 | 09:43:24 | 是 |
| 26.2 | forge | `launch_26.2-65.1.4.log` | 21:21:26 | 21:22:05 | 21:22:08 | 21:22:09 | 21:22:14 | 是 |
| 26.3 | forge | `launch_26.3-66.1.5.log` | 08:56:00 | 08:56:55 | 08:56:59 | 08:57:01 | 08:57:12 | 是 |
| 26.1 | neoforge | `launch_neoforge-26.1.0.19-beta.log` | 09:44:02 | 09:44:18 | 09:44:23 | 09:44:24 | 09:44:30 | 是 |
| 26.1.1 | neoforge | `launch_neoforge-26.1.1.15-beta.log` | 09:45:12 | 09:45:26 | 09:45:30 | 09:45:31 | 09:45:34 | 是 |
| 26.1.2 | neoforge | `launch_neoforge-26.1.2.126.log` | 09:46:15 | 09:46:31 | 09:46:35 | 09:46:36 | 09:46:42 | 是 |
| 26.2 | neoforge | `launch_26.2-26.2.0.90.log` | 21:20:23 | 21:20:37 | 21:20:40 | 21:20:42 | 21:20:47 | 是 |
| 26.3 | neoforge | `launch_neoforge-26.3.0.103.log` | 09:47:29 | 09:47:40 | 09:47:43 | 09:47:46 | 09:48:02 | 是 |

> 26.2 三份日志为 2026-12-31 21:19–21:22（C 盘实例）；26.3 forge 为 2027-01-01 08:56（C 盘实例）；其余 11 份为 2027-01-01 09:30–09:48（D 盘实例，日志里时间戳为当天时刻）。

