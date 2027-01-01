# yunyy 多版本构建骨架

目标：一套源码，构建出 Minecraft **1.7.10 → 26.3 全部 76 个正式版**（`meta.releaseCount`；其中 68 个因 Fabric / Legacy Fabric / NeoForge 提供稳定加载器而生成 142 个多加载器构建目标，`meta.targetCount`，按加载器 fabric 48 / forge 56 / legacyfabric 16 / neoforge 22；1.9.1 / 1.9.2 / 1.9.3 / 1.10.1 / 1.11.1 为补丁版、1.13 / 1.13.1 无稳定 Fabric 加载器，均跳过）× Fabric / Forge / NeoForge / Legacy Fabric 的产物，最低 Java 8。

## 一、必须先接受的事实（决定了骨架形状）

**这不能是一个 Gradle 工程。**

各代构建工具链互斥，且各自绑死 Gradle 大版本。硬凑进一个工程的结果是：升 Gradle 则 1.12.2 编不动，降 Gradle 则 26.x 编不动。实测到的下界与上界：

| 代 | MC | 构建插件（实测抓取） | 必需 Gradle |
|----|----|----------------------|-------------|
| e0a | 1.7.10 | ForgeGradle 1.2.3 / legacy-looming 1.16.1 | 2.14.1 / 9.7.0 |
| e0b | 1.8–1.8.9 | ForgeGradle 2.1.6 / legacy-looming 1.16.1 | 4.10.3 / 9.7.0 |
| e0c | 1.8.9 系 | ForgeGradle 2.2.5 / legacy-looming 1.16.1 | 4.10.3 / 9.7.0 |
| e0d | 1.12–1.12.1 | ForgeGradle 2.3.10（无 legacyfabric） | 4.10.3 |
| e1 | 1.12.2 | ForgeGradle 2.3.10 / legacy-looming 1.16.1 | 4.10.3 / 9.7.0 |
| e2 | 1.13.2–1.14.4 | ForgeGradle 3.0.197 / fabric-loom-remap 1.19.4 / legacy-looming 1.16.1 | 4.10.3 / 9.8.2 / 9.7.0 |
| e3 | 1.15–1.16.5 | ForgeGradle [6.0,6.2) / fabric-loom-remap 1.19.4 | 8.10.2 / 9.8.2 |
| e4 | 1.17–1.18.2 | ForgeGradle [6.0,6.2) / fabric-loom 1.19.4 | 8.10.2 / 9.8.2 |
| e5 | 1.19–1.19.4 | ForgeGradle [6.0,6.2) / fabric-loom-remap 1.19.4 | 8.10.2 / 9.8.2 |
| e6 | 1.20–1.20.1 | ForgeGradle [6.0,6.2) / fabric-loom-remap 1.19.4 | 8.10.2 / 9.8.2 |
| e7 | 1.20.2–1.20.4 | ForgeGradle [6.0.16,6.2) / NeoForge moddev 2.0.148 / fabric-loom-remap 1.19.4 | 8.10.2 / 9.8.2 |
| e8 | 1.20.5–1.21.1 | ForgeGradle [7.0.3,8) / moddev 2.0.148 / loom-remap 1.19.4 | 9.8.2 |
| e9 | 1.21.2–1.21.11 | ForgeGradle [7.0.3,8) / moddev 2.0.148 / loom-remap 1.19.4 | 9.8.2 |
| e10 | 26.1–26.2 | ForgeGradle [7.0.17,8) / moddev 2.0.148 / fabric-loom 1.19.4 | 9.8.2 |
因此：**一个「代 × loader」组合 = 一个独立 Gradle 构建**（共 32 个扁平工程 `era-<代>-<loader>`，各自 settings.gradle、Gradle 版本、插件，零 Gradle 依赖，只共享上层 Java 源码）。
```
multiversion/                        ← 只放注册表与 32 个扁平构建工程
├── targets.json                     目标注册表（生成的，勿手改）
├── targets.yml                      人工维护的版本 / loader 清单（活文件）
├── tools/gen_targets.py             生成器：联网抓权威版本数据
├── api/                             纯 Java 的 SPI 接口层（multiversion/api）
├── core/                            core 层构建工程（multiversion/core，源码指向 ../../common）
├── era-e0a-forge/ … era-e10-neoforge/   ← 32 个扁平工程，「代 × loader」各一个
│   ├── settings.gradle
│   ├── build.gradle
│   ├── gradle.properties            gradleVersion / pluginVersion
│   └── （无本地源码副本，loader.gradle 的 sourceSets 直接引用上一层 common/api；e10-forge 另并入 mccore/forge 与 src/era）
├── tools/                           目标表/工程生成器与 Gradle 发行版（dist/、gradle-9.7.0/ 仅本机离线工具，不入库）
├── README.md
└── （无 adapter/：各代适配器尚未实现）
```

真源码与接口层位于上一层 `work/zhengli`：
`common/`（Java 8 基线，51 个类 + 5 个资源文件）与 `multiversion/api/`（6 个纯 Java 接口：AudioSink / HudLayer / HttpTransport / NetTransport / PlatformBridge / GuiPresenter）。


依赖方向严格单向：

```
era-<代>-<loader>  →  ../api  →  ../../common
```

`core` 与 `api` 永远不认识 Minecraft，也永远是 Java 8 级语法。

## 三、Java 版本策略

编译期：`--release` 取该 MC 版本所需的 Java（8 / 16 / 17 / 21 / 25）。
运行期：产物 class 文件版本必须等于玩家用的 JDK —— 这是**不能改**的硬约束。

```
core + api   →  --release 8      （一次编写，所有代复用）
era-<代>-<loader>  →  --release <代内编译目标下限>（e1–e3 = 8，e4 = 16，e5–e7 = 17，e8–e9 = 21，e10 = 25；逐版本实际 JDK 见 targets.json 的 java 字段）
loader 接线  →  同上（继承工程编译设置，不单独设 --release）
```

## 四、core 层 Java 8 化的阻断项（实测统计）

| 阻断项 | 起始 Java | common 命中 | 处理方式 |
|--------|-----------|-------------|----------|
| `java.net.http.*` | 11 | 6 文件 / 312 处 | **换成 api/HttpTransport**（最大工程量） |
| `String.isBlank()` | 11 | 11 文件 / 292 处 | 换 `trim().isEmpty()` |
| `Optional.isEmpty()` | 11 | 6 文件 / 30 处 | 换 `!isPresent()` |
| `record` | 16 | 13 文件 / 21 处 | 换普通类（或 e4+ 保留 record 分支） |
| `List/Map/Set.of` | 9 | 4 文件 / 10 处 | 换 `Collections.unmodifiableList(Arrays.asList(...))` |
| `instanceof` 模式匹配 | 16 | 1 文件 / 9 处 | 拆成 `if (x instanceof T) { T t = (T) x; ... }` |
| 箭头 `case ->` | 14 | 4 文件 / 4 处 | 换传统 `switch` |
| `Files.readString/writeString` | 11 | 2 文件 / 4 处 | 换 `new String(Files.readAllBytes(...), UTF_8)` |
| `Stream.toList()` | 16 | 2 文件 / 4 处 | 换 `.collect(Collectors.toList())` |

mccore 侧另有 `record` 26 处、箭头 switch 15 处、`isBlank` 38 处等，随适配层一起处理。

## 五、构建产物

命名：`yunyy-<version>+mc<mcversion>-<loader>.jar`

例：`yunyy-1.0.0+mc1.12.2-forge.jar`、`yunyy-1.0.0+mc26.2-neoforge.jar`

## 六、代际切换点（人工判断，需随 MC 大改复核）

见 `tools/gen_targets.py` 的 `ERAS` 常量与 `targets.json` 的 `eras` 字段。划分依据是**加载器 API 与 MC 自身 API 同时发生破坏性改动**的位置，不是版本号规律。

## 七、构建

```bash
# 单代单加载器（以 fabric 为例，换 loader 改目录名）
cd era-e10-fabric && ../tools/dist/gradle-9.8.2/bin/gradle build

# 单个目标
cd era-e10-fabric && ../tools/dist/gradle-9.8.2/bin/gradle build -PmcVersion=26.2

# 重新生成目标表（联网）
python multiversion/tools/gen_targets.py --refresh
```
