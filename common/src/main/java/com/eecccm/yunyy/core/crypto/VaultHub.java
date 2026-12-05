/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 *
 * 本程序是自由软件：你可以根据自由软件基金会发布的 GNU 通用公共许可证
 * （版本 3，或（按你的选择）任何更高版本）的条款重新分发和/或修改它。
 *
 * 本程序分发的目的是希望它有用，但没有任何担保；甚至没有适销性或
 * 特定用途适用性的隐含担保。详见 GNU 通用公共许可证。
 *
 * 你应当已经收到一份 GNU 通用公共许可证的副本；如果没有，请见
 * <https://www.gnu.org/licenses/>。
 *
 * 附加许可（依据 GPL-3.0 第 7 条）：本模组适用“链接例外”，允许本模组与
 * Minecraft 及 Forge / Fabric / NeoForge 等运行时链接，而无需使这些运行时
 * 或任何组合作品整体受到 GPL 约束。GPL-3.0 仅约束本模组自身代码。
 */

package com.eecccm.yunyy.core.crypto;



import com.eecccm.yunyy.core.account.FileSecurity;
import com.eecccm.yunyy.core.path.StorageLocations;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;

/**
 * 保险箱共享入口（强绑定版）：持有唯一 {@link LocalVault} 实例、提供原子写、
 * 并用 probe 文件在启动时验证「本机设备码能否解开本机数据」。
 *
 * <p>为何必须单例：LocalVault.open 对 root.secret 同目录的 .vault.lock 持独占锁，
 * 同一进程只能 open 一次；VendorRegistry 与 AccountSessionStore 必须共享同一实例。</p>
 *
 * <p>强绑定语义（用户决策）：密钥由 root.secret 与 machineTag 共同派生。
 * root.secret / probe / 会话文件被复制到其他设备后，因 machineTag 不同而无法解密——
 * 这是密码学层面的失败，不存在「绕过上层判断」的路径。</p>
 *
 * <p>启动流程：</p>
 * <ol>
 *   <li>打开 vault（root.secret 存在则读，否则新建随机）；</li>
 *   <li>probe.ynv 存在 → 尝试解密；成功则本机匹配；失败则判定设备码不匹配；</li>
 *   <li>probe.ynv 不存在 → 全新安装，或从无 probe 的旧版本升级；</li>
 *   <li>判定为不匹配 / 旧数据 → <b>彻底重置</b>：删除会话文件、probe、root.secret，
 *       重建随机 root，写新 probe；用户重新登录即可。</li>
 * </ol>
 *
 * <p>纯 Java 8，零第三方，不引用任何 net.minecraft 类，不创建子进程。</p>
 */
public final class VaultHub {

    /** 测试可注入的 config 目录；null 表示用游戏真实 configDir。仅测试用，产品不设置。 */
    private static volatile Path testConfigDir = null;
    private static volatile LocalVault vault = null;

    /** 上次 initialize 是否检测到设备码不匹配并重置了数据（供 UI 提示用户重新登录）。 */
    private static volatile boolean resetOnLastInit = false;
    /** 上次重置的具体原因（lang key 后缀）；空串表示未重置。 */
    private static volatile String resetReasonKey = "";

    /** probe 文件：用当前 vault 加密的固定明文，用来验证本机设备码能否解开本机数据。 */
    private static final String PROBE_FILE = "probe.ynv";
    private static final String PROBE_PLAIN = "yunyy/vault/probe/v1";
    private static final String PROBE_PURPOSE = "probe";
    private static final String PROBE_RECORD = "vault.probe";

    private VaultHub() {
    }

    /** 生产入口：返回唯一的 LocalVault 实例，首次调用完成初始化与 probe 校验。 */
    public static synchronized LocalVault instance() throws IOException, GeneralSecurityException {
        if (vault == null) {
            Path dir = testConfigDir != null ? testConfigDir : StorageLocations.configDir();
            initialize(dir);
        }
        return vault;
    }

    /** 原子写：委托 {@link LocalVault#atomicWrite}，两份实现共用同一套临时文件 + fsync + ATOMIC_MOVE 语义。 */
    public static void atomicWrite(Path target, byte[] data) throws IOException {
        LocalVault.atomicWrite(target, data);
    }

    /** 关闭唯一实例（应用退出时调用，幂等）。 */
    public static synchronized void close() {
        if (vault != null) {
            vault.close();
            vault = null;
        }
    }

    /** 仅测试：把单例指向临时 config 目录并重新初始化。 */
    static synchronized void resetForTest(Path dir) throws IOException, GeneralSecurityException {
        close();
        resetOnLastInit = false;
        resetReasonKey = "";
        testConfigDir = dir;
        initialize(dir);
    }

    /**
     * 上次启动是否检测到设备码不匹配并已重置数据（true 表示用户需要重新登录）。
     *
     * <p>注意：本方法不参与「是否允许加载凭证」的门禁判断——数据已在 initialize 时被删除，
     * 上层 load() 正常走「文件不存在 → 未登录」路径即可。本方法仅供 UI 提示使用。</p>
     */
    public static synchronized boolean isPendingRelogin() {
        return resetOnLastInit;
    }

    /**
     * 上次重置的具体原因（供 UI 显示）：{@code device_mismatch} / {@code probe_tampered} /
     * {@code legacy_data}；空串表示未重置。
     */
    public static synchronized String resetReasonKey() {
        return resetReasonKey;
    }

    // ---- 内部 ----

    private static void initialize(Path dir) throws IOException, GeneralSecurityException {
        Path vaultDir = dir.resolve("vault");
        Path rootFile = vaultDir.resolve("root.secret");
        Path probeFile = vaultDir.resolve(PROBE_FILE);
        Path lockFile = vaultDir.resolve(".vault.lock");
        Path accountFile = dir.resolve("yunyy-account.properties");
        Path providersFile = dir.resolve("yunyy-providers.properties");

        Files.createDirectories(vaultDir);
        FileSecurity.hardenDirectory(vaultDir);
        resetOnLastInit = false;
        resetReasonKey = "";

        LocalVault v = LocalVault.open(rootFile);

        boolean needReset = false;
        boolean needWriteProbe = false;

        if (Files.isRegularFile(probeFile)) {
            try {
                String blob = new String(Files.readAllBytes(probeFile), StandardCharsets.UTF_8).trim();
                String plain = v.decrypt(blob, PROBE_PURPOSE, PROBE_RECORD);
                if (!PROBE_PLAIN.equals(plain)) {
                    needReset = true;
                    resetReasonKey = "probe_tampered";
                }
            } catch (Exception e) {
                // 解密失败：设备码不匹配，或 probe 被篡改 → 按 Q4 彻底重置
                needReset = true;
                resetReasonKey = "device_mismatch";
            }
        } else {
            // 无 probe：全新安装，或从无 probe 的旧版本升级（旧数据密钥派生不同，必定解不开）。
            // 用户已决策「现有用户数据直接丢弃」，故旧会话文件一律删除。
            needReset = Files.isRegularFile(accountFile) || Files.isRegularFile(providersFile);
            if (needReset) {
                resetReasonKey = "legacy_data";
            }
            needWriteProbe = true;
        }

        if (needReset) {
            try { v.close(); } catch (Exception ignored) { }
            deleteQuietly(accountFile);
            deleteQuietly(providersFile);
            deleteQuietly(probeFile);
            deleteQuietly(rootFile);
            deleteQuietly(lockFile);
            v = LocalVault.open(rootFile);   // 新建随机 root
            needWriteProbe = true;
            resetOnLastInit = true;
        }

        if (needWriteProbe) {
            try {
                String blob = v.encrypt(PROBE_PLAIN, PROBE_PURPOSE, PROBE_RECORD);
                atomicWrite(probeFile, blob.getBytes(StandardCharsets.UTF_8));
                FileSecurity.hardenFile(probeFile);
            } catch (GeneralSecurityException e) {
                v.close();
                throw e;
            }
        }

        vault = v;
    }

    private static void deleteQuietly(Path p) {
        try {
            Files.deleteIfExists(p);
        } catch (IOException ignored) {
        }
    }
}
