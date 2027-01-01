# 云音乐（yunyy）26.x 预构建产物

2027-01-01 定稿。**当前支持的 Minecraft 版本为 26 大版本**（26.1 / 26.1.1 / 26.1.2 / 26.2 / 26.3），本目录收录这 5 个版本 × **Fabric / Forge / NeoForge** 共 15 个加载器成品 jar，与 `work/out/` 下的同名文件逐字节一致。26 以下版本尚未测试，留待后续。

| 文件 | 适用 MC | 加载器 | 字节数 |
|---|---|---|---:|
| `yunyy-1.0.0+mc26.1-fabric.jar` | 26.1 | Fabric | 1,175,974 |
| `yunyy-1.0.0+mc26.1-forge.jar` | 26.1 | Forge | 1,224,789 |
| `yunyy-1.0.0+mc26.1-neoforge.jar` | 26.1 | NeoForge | 1,223,796 |
| `yunyy-1.0.0+mc26.1.1-fabric.jar` | 26.1.1 | Fabric | 1,175,976 |
| `yunyy-1.0.0+mc26.1.1-forge.jar` | 26.1.1 | Forge | 1,224,790 |
| `yunyy-1.0.0+mc26.1.1-neoforge.jar` | 26.1.1 | NeoForge | 1,223,797 |
| `yunyy-1.0.0+mc26.1.2-fabric.jar` | 26.1.2 | Fabric | 1,175,976 |
| `yunyy-1.0.0+mc26.1.2-forge.jar` | 26.1.2 | Forge | 1,224,790 |
| `yunyy-1.0.0+mc26.1.2-neoforge.jar` | 26.1.2 | NeoForge | 1,223,797 |
| `yunyy-1.0.0+mc26.2-fabric.jar` | 26.2 | Fabric | 1,175,974 |
| `yunyy-1.0.0+mc26.2-forge.jar` | 26.2 | Forge | 1,224,789 |
| `yunyy-1.0.0+mc26.2-neoforge.jar` | 26.2 | NeoForge | 1,223,796 |
| `yunyy-1.0.0+mc26.3-fabric.jar` | 26.3 | Fabric | 1,175,972 |
| `yunyy-1.0.0+mc26.3-forge.jar` | 26.3 | Forge | 1,224,788 |
| `yunyy-1.0.0+mc26.3-neoforge.jar` | 26.3 | NeoForge | 1,223,796 |

## 来源

- **编译**：云主机离线 `javac --release 25`（JDK 25，字节码主版本 69），源码为本仓库当前 `common + mccore + 对应加载器模块`（含跨版本按键兼容层 `MenuKeyCompat`）。
- **打包**：`work/tools/package_zhengli_*.py` 同源流程，`mods.toml` / `fabric.mod.json` 等元数据占位符全部展开；forge / neoforge 的 zxing、jlayer 已平铺进主 jar。
- **验收**：15/15 实机进世界并通过 登录 / 获取歌单 / 同步播放 / 临时清理 四类 `[VERIFY]` 日志检查，详见 `docs/REBUILD-AND-COMPAT-REPORT.md` 第 6.5 节。

## 校验

`SHA256SUMS-26x.txt` 是 15 个 jar 的 SHA-256 清单（与 `work/out/SHA256SUMS-26x.txt` 相同）：

```bash
cd dist/26.x
sha256sum -c SHA256SUMS-26x.txt
```

Windows 下可用 `certutil -hashfile <jar 文件名> SHA256` 与清单逐行对照。

## 安装

把对应版本的 `yunyy-1.0.0+mc<版本>-<加载器>.jar` 放进该 MC 版本实例的 `mods/` 目录（Fabric 还需放对应版本的 Fabric API）。

## 许可

GPL-3.0 + 链接例外（见仓库根目录 `LICENSE`），对应源码即本仓库。
