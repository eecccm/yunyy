# 本地凭证加密/解密方案设计提示词

> 用途：交给其他 AI 产出 yunyy 本地凭证加密/解密方案（设计文档 + Java 骨架 + 迁移 + 测试向量）。
> 本文件为任务提示词原文，未作改动；状态：待执行（方案尚未实现）。

---

# 任务：为 Minecraft 模组「云音乐(yunyy)」设计一套本地凭证加密/解密方案

## 一、你的身份与目标

你是密码工程方向的资深 Java 工程师。请为下列项目设计一套可落地的、纯 JDK 实现的本地敏感数据加密方案，产出一份设计文档 + 可直接编译的 Java 源码骨架 + 迁移算法 + 测试向量。

不要写"建议使用某某库"，本项目不允许引入任何第三方依赖。
不要写安全套话，凡是你无法保证的，明确写进「残余风险」。
不要假装纯 JDK 能访问系统密钥库——它不能，请正视这一点并给出取舍。

## 二、项目上下文

- 语言：Java 25（`--release 25`），源码编码 UTF-8，缩进 3 个空格，注释与标识符用中文说明 + 英文类名
- 构建：离线 javac + 手工打包，无 Gradle 依赖解析；运行时只用 JDK 标准库
- 形态：Minecraft 26.2 模组，同一份 common 层代码被 Fabric / Forge / NeoForge 三个加载器共用，运行在客户端（Windows / Linux / macOS 桌面）
- 分层：`common`（纯 JDK，不接触任何 MC 类）→ `mccore`（接触 MC）→ 三个加载器模块。**加密代码必须放在 common 层，不得引用任何 Minecraft 类**
- 现有密码原语类：`com.eecccm.yunyy.core.crypto.SecretCipher`（纯 JDK，见第三节）
- 现有文件权限收紧工具：`com.eecccm.yunyy.core.account.FileSecurity`
  - `hardenFile(Path)`：POSIX 设 `rw-------`；Windows 用 `AclFileAttributeView` 收紧到 Owner
  - `hardenDirectory(Path)`

## 三、现有实现（必须完整理解后再说方案）

### 3.1 密钥

- 密钥文件：`<游戏配置目录>/yunyy-account.key`，内容是 32 或 64 个十六进制字符的**纯文本**（32 hex = 16 字节，64 hex = 32 字节）
- 生成：`SecureRandom` 生成 64 hex，写入后 `FileSecurity.hardenFile` + `hardenDirectory`
- 读取：长度必须恰好 32 或 64，否则视为损坏 → 重新生成并覆盖
- **同一把密钥被两个类各自独立加载**：
  - `VendorRegistry.LOCAL_KEY`（平台会话/设备指纹）
  - `AccountSessionStore.DEVICE_KEY`（账号凭证）
  两者指向同一个文件，各自实现一份 `loadKey()`，无锁

### 3.2 主加密格式（AES-GCM）

```java
// 加密：key = hexToBytes(keyHex)（32 hex→16 字节；64 hex→32 字节）
byte[] iv = new byte[12]; new SecureRandom().nextBytes(iv);
Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
c.init(ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
byte[] ct = c.doFinal(plain.getBytes(UTF_8));      // ct 含 16 字节 tag
// 输出：Base64(iv ‖ ct)
```
解密时校验 `all.length >= 12 + 16 = 28`，否则抛 `IllegalArgumentException("invalid gcm blob")`。
**没有 AAD，没有版本字节，没有算法标识。**

### 3.3 旧格式（需向后兼容并迁移）

1. **AES-ECB**：`AES/ECB/PKCS5Padding`，`hex 密文`。坑：它的 key 直接取 `keyString.getBytes(UTF_8)`，也就是十六进制**字符串的 ASCII 字节**——64 hex 的密钥会变成 64 字节，不是合法 AES 密钥，`InvalidKeyException`。所以这条回退路径**只对 32 hex 的旧密钥有效**，对新生成的 64 hex 密钥实际是坏的。
2. **明文**：更早版本直接写 `xxx.credential` / `xxx.fp_mid` 明文键。

### 3.4 平台协议专用（不要动，仅作区分说明）

- 酷狗云歌单：随机 6 位小写 key，`md5Hex(key)` 得 32 hex 字符，**取前 16 个字符当 AES key、后 16 个字符当 IV，都按 ASCII 字节用**，`AES/CBC/PKCS5Padding`
- 酷狗设备注册：RSA/ECB/PKCS1Padding + 上述 CBC 组合
- 这些是**对端协议强制的**，不属于本地存储加密范围，方案中请明确划出边界

### 3.5 落盘的数据

文件 A：`<配置>/yunyy-providers.properties`（Java `Properties` 格式）
```
active=<netease|kugou|qq>
vipcheck=<on|off>
vipcheck.schema=2
<tag>.credentialEnc=<上面 3.2 的 Base64>
kugou.fp_midEnc / fp_guidEnc / fp_macEnc / fp_webglEnc=<上面 3.2 的 Base64>
（旧版本遗留：<tag>.credential、kugou.fp_mid 等明文键）
```
其中 `<tag>` 是 `netease` / `kugou` / `qq`；`<tag>.credentialEnc` 解密后是一串 `key=value;key=value` 文本，含登录 token、userid、昵称、dfid。

文件 B：`<配置>/yunyy-account.properties`（另一个类写，结构类似，存账号凭证）

文件 C：`<配置>/yunyy-account.key`（第三节的密钥，同一目录）

写入方式：每次 `persist()` 都**从空的 Properties 重新构建整份文件**再整体覆盖写（非原子写，无临时文件、无 fsync、无文件锁）。

### 3.6 已知弱点（你必须逐条回应，给出解决或明确接受的理由）

- **W1 密钥与密文同目录同权限**：把整个配置目录拷贝走（备份、云同步、分享整合包）就同时拿到密钥和密文，加密只剩"肉眼不可读"。
- **W2 无 AAD / 无记录绑定**：`credentialEnc` 和 `fp_midEnc` 的密文可以互相调换位置，解密照样成功，程序会把指纹当凭证用。
- **W3 无版本/算法标识**：靠"先试 GCM 失败再试 ECB"猜测，新格式无法演进。
- **W4 降级路径**：任何能写配置文件的人都可以把密文换成 ECB 密文，走回退分支。
- **W5 密钥双写竞态**：两个类各自 `loadKey()`，都可能判定"文件损坏/缺失"然后各自生成新密钥并覆盖，先写者的密文永久打不开。
- **W6 无原子写**：写入过程中崩溃 → 文件截断 → 全部凭证丢失，且 `load()` 静默吞异常。
- **W7 密钥常驻为不可擦除的 `String`**：无法 zeroize，可被 heap dump 捕获。
- **W8 无轮换**：密钥泄露后没有任何换钥手段。
- **W9 解密失败即静默降级为空串**：`decryptProperty` 失败返回 `""`，上层把它当"没登录"，随后 `persist()` 用空值覆盖原文件 → **一次密钥不匹配就永久销毁凭证**。

## 四、威胁模型（必须严守这个边界）

**必须防住：**
- 用户把配置目录拷到另一台机器 / 分享给他人 / 上传网盘 → 不应直接还原出 token
- 备份文件、崩溃转储中的配置文件被第三方读到 → 不应是明文
- 攻击者只能写配置文件（不能执行代码）时，不能借此伪造出"可信设备指纹"或提权

**不承诺防住（请在设计文档里明确写出来）：**
- 以同一 OS 用户身份执行任意代码（读内存、读密钥文件、hook JVM）
- 调试器 / heap dump / 恶意模组同进程
- 用户在明文状态下主动导出

## 五、硬约束

1. **纯 JDK 25**，零第三方依赖，不得调用 native 库、不得 `ProcessBuilder` 调外部命令
2. **不要求用户输入任何密码/口令**（必须开箱即用，不能引入"每次启动输密码"）
3. 跨平台：Windows / Linux / macOS 三端同一套代码；允许"平台能力不同则降级"，但降级必须**显式记录**，不能静默
4. 加密代码放 `common` 层，不得引用 Minecraft 类
5. **不得破坏现有登录态**：老用户升级后，旧 GCM / 旧 ECB / 旧明文数据必须能自动迁移到新格式
6. **绝不能因为解密失败而销毁数据**（对应 W9）：失败时保留原文件、记录原因、以"未登录"降级，绝不覆盖写空
7. 性能：解密只在启动与切换账号时发生，单次 < 50 ms 可接受；不需要流式加密
8. 数据量极小（每份文件 < 8 KB），不要设计过度工程的分块方案

## 六、你的判断空间（这些地方我要你的取舍理由）

- 是否引入"机器绑定"（把主机名 / 用户名 / 网卡 MAC / OS 信息混入 KDF），以提高"拷走配置目录"的成本？代价是什么（换机器、改主机名、多实例共享配置会失效）？怎么做到"绑定失效时可恢复而不是数据永久不可读"？
- 纯 JDK 拿不到 DPAPI / Keychain / libsecret。如果要利用系统能力，只有"可选反射/可选外部进程"两条路，都与硬约束 1 冲突。请明确：**放弃系统密钥库、把密钥文件与密文彻底分离（不同目录、不同权限）** 是否是可接受的最优解，还是你有更好的纯 JDK 办法。
- 密钥派生：直接用密钥文件内容作 AES 密钥，还是用 HKDF 派生按用途分离的子密钥（例如 credential 用一条、fingerprint 用一条、AAD 用一条）？
- 信封格式：建议设计一个带魔数 + 版本 + 算法 ID + KDF ID + AAD 的自描述格式，并给出精确的字节布局。

## 七、交付物（缺一不可）

### 7.1 设计文档
1. 威胁模型与安全目标（对照第四节逐条说明"防住/不防"）
2. 密钥层次：根密钥放在哪、如何派生、每个用途的子密钥怎么隔离
3. **信封格式的精确字节布局**（逐字节说明，给出字段表：偏移/长度/含义/取值）
4. AAD 绑定策略：用什么绑定到"哪个文件的哪个键"，防止 W2 的密文调换
5. 版本与算法演进策略（解决 W3/W4）
6. 迁移算法：旧 GCM → 新格式、旧 ECB → 新格式、旧明文 → 新格式，各自的判定顺序与失败处理
7. 并发与原子性：单一密钥属主、文件锁（`FileChannel.lock`）、临时文件 + `ATOMIC_MOVE` 写入（解决 W5/W6）
8. 密钥轮换流程（解决 W8）
9. 失败矩阵：每种失败（密钥缺失/密钥损坏/密文损坏/版本未知/AAD 不匹配）分别做什么，绝不做什么
10. **残余风险清单**：诚实列出这套方案防不住什么

### 7.2 Java 源码骨架
- 类名建议 `LocalVault`，包 `com.eecccm.yunyy.core.crypto`
- 至少包含这些方法签名（可按你的设计调整，但要说明为什么调）：
  ```java
  public static LocalVault open(Path keyFile, Path... dataFiles)   // 打开/初始化，含迁移
  public String encrypt(String plain, String purpose, String recordId)  // purpose/recordId 进 AAD
  public String decrypt(String blob, String purpose, String recordId)   // AAD 不匹配必须失败
  public void rotateKey()                                          // 换钥并重加密全部已知记录
  public static String describeFailure()                           // 供 UI/日志显示的原因
  ```
- 实现要能直接 `javac --release 25` 通过；不得引用任何本项目以外的类（`FileSecurity` 除外）

### 7.3 测试向量
给出至少 6 组：(输入明文, purpose, recordId, 密钥) → 期望的密文/或期望抛出的异常类型，包含：
- 正常往返
- 篡改一个字节（应失败、不得返回部分明文）
- **AAD 不匹配**（把 fingerprint 的密文喂给 credential，应失败）
- 旧 ECB 密文迁移成功
- 旧明文迁移成功
- 密钥错误（应失败且不得覆盖原文件）

### 7.4 集成改造清单
列出本方案落地时需要改动的现有方法（逐条给出：文件 → 方法 → 改成什么），至少覆盖：
- `SecretCipher` 里哪些方法保留、哪些标记 deprecated、哪些删除
- `VendorRegistry.loadKey()` / `load()` / `persist()` / `decryptProperty()` / `encrypt()`
- `AccountSessionStore.loadKey()` / `load()` / 写盘路径
- 如何消除"两个类各自加载同一把密钥"（W5）

## 八、验收标准（自查，逐条打勾）

- [ ] 把整个配置目录拷到另一台机器，token 无法直接还原（或不写机器绑定时，明确说明为何接受）
- [ ] 把 `fp_midEnc` 的密文塞进 `credentialEnc`，解密必然失败
- [ ] 密钥文件缺失时，程序不覆盖已有的密文文件
- [ ] 解密失败时，原文件字节完全不变（可用 sha256 对比证明）
- [ ] 老用户的旧 GCM / 旧 ECB / 旧明文数据自动迁移成功，登录态不丢
- [ ] 两个类并发启动不会生成两把密钥互相覆盖
- [ ] 写入过程中强杀进程，配置文件要么是旧的完整内容、要么是新的完整内容，不会截断
- [ ] 全流程无第三方依赖，`javac --release 25` 零 error
- [ ] 设计文档里没有"应该""建议"这类含糊表述，每条结论都有对应的代码或格式定义

## 九、禁止事项

- 不要输出"可以使用 AES 加密"这种级别的空泛内容
- 不要引入 BouncyCastle、JNA、JCE 之外的任何库
- 不要设计需要用户输入口令的方案
- 不要声称纯 JDK 能访问 Windows DPAPI / macOS Keychain / libsecret
- 不要为了让 checklist 好看而虚构"已验证"结论——没验证的写"待验证"

## 十、输出格式

1. 先给「结论摘要」：你主张的方案骨架，5 条以内
2. 再给「设计文档」全文
3. 再给「Java 源码」完整可编译版本
4. 再给「测试向量」表格
5. 最后给「集成改造清单」+「残余风险」
