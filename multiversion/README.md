# yunyy 多版本构建骨架

目标：一套源码，构建出 Minecraft **1.12.2 → 26.3 全部 52 个正式版** × Fabric / Forge / NeoForge / Legacy Fabric 的产物，最低 Java 8。

## 一、必须先接受的事实（决定了骨架形状）

**这不能是一个 Gradle 工程。**

各代构建工具链互斥，且各自绑死 Gradle 大版本。硬凑进一个工程的结果是：升 Gradle 则 1.12.2 编不动，降 Gradle 则 26.x 编不动。实测到的下界与上界：

| 代 | 代表 MC | 构建插件 | 插件可用版本（实测抓取） | 必需 Gradle |
|----|---------|----------|--------------------------|-------------|
| e1 | 1.12.2 | ForgeGradle | 2.3.7 / 2.3.8 / 2.3.9 / 2.3.10 | 4.10.x |
| e2 | 1.13.2–1.14.4 | ForgeGradle 3.x | 3.0.13 … 3.0.197 | 5.6.x |
| e3 | 1.15–1.16.5 | ForgeGradle 4.x / Loom 0.5–0.6 | 4.1.0 … 4.1.16 | 6.9.x |
| e4 | 1.17–1.18.2 | ForgeGradle 5.x / Loom 0.7–0.9 | 5.0.0 … 5.1.77 | 7.6.x |
| e5 | 1.19–1.19.4 | ForgeGradle 5.x / Loom 0.10–0.12 | 5.1.x | 7.6.x |
| e6 | 1.20–1.20.1 | ForgeGradle 5.x / Loom 0.12–0.13 | 5.1.x | 8.x |
| e7 | 1.20.2–1.20.4 | ForgeGradle 6.x / ModDevGradle | 6.0.0 … 6.0.54 | 8.x |
| e8 | 1.20.5–1.21.1 | ForgeGradle 6.x / MDG 1.x | 6.0.x | 8.x |
| e9 | 1.21.2–1.21.11 | ForgeGradle 6.x / MDG 2.x / Loom 1.x | 6.0.x | 8.14 / 9.x |
| e10 | 26.1–26.3 | ForgeGradle 6.x / MDG 2.x / Loom 1.11 | 6.0.54 | 9.7 |

因此：**一个代（era）= 一个独立的 Gradle 构建**，各自 `settings.gradle`、各自 Gradle 版本、各自插件。代与代之间零 Gradle 依赖，只共享 Java 源码。

## 二、三层结构

```
multiversion/
├── targets.json              目标注册表（生成的，勿手改）
├── tools/gen_targets.py      生成器：联网抓权威版本数据
├── core/                     ← Java 8 源码基线，零 MC 依赖
│   └── src/main/java/com/eecccm/yunyy/core/...
├── api/                      ← 跨代接口层（纯 Java，零 MC 依赖）
│   ├── Player.java           播放器抽象
│   ├── HttpTransport.java    HTTP 抽象（替换 java.net.http）
│   └── ...
├── era-e1/  … era-e10/       ← 每代一个独立 Gradle 构建
│   ├── settings.gradle
│   ├── gradle.properties     gradleVersion / pluginVersion
│   ├── fabric/ forge/ neoforge/ legacyfabric/   ← 该代存在的加载器子工程
│   └── adapter/              该代的 API 适配实现
└── README.md
```

依赖方向严格单向：

```
era-*/<loader>  →  era-*/adapter  →  api  →  core
```

`core` 与 `api` 永远不认识 Minecraft，也永远是 Java 8 级语法。

## 三、Java 版本策略

编译期：`--release` 取该 MC 版本所需的 Java（8 / 16 / 17 / 21 / 25）。
运行期：产物 class 文件版本必须等于玩家用的 JDK —— 这是**不能改**的硬约束。

```
core + api   →  --release 8      （一次编写，所有代复用）
era adapter  →  --release <该代> （e1–e3 = 8，e4–e7 = 17，e8–e9 = 21，e10 = 25）
loader 接线  →  同 adapter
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
# 单代全加载器
cd era-e10 && ../../tools/dist/gradle-9.7.0/bin/gradle buildAll

# 单个目标
cd era-e10 && ../../tools/dist/gradle-9.7.0/bin/gradle :fabric:build -PmcVersion=26.2

# 重新生成目标表（联网）
python multiversion/tools/gen_targets.py --refresh
```
