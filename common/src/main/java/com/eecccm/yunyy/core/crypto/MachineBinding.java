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



import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 设备码采集：把本机稳定标识规范化为 machineTag，供 {@link LocalVault} 混入密钥派生。
 *
 * <p>强绑定语义：machineTag 参与 encKey / aadKey 的 HKDF info，因此 root.secret 与数据文件
 * 被复制到其他设备后无法派生同一把密钥，解密在密码学层面失败，不存在"绕过上层判断"的路径。</p>
 *
 * <p>标识选择原则（用户决策）：只收稳定且不可轻易伪造的项，绝不收用户可改的项。
 * 已移除 {@code user.name} / {@code COMPUTERNAME} / {@code HOSTNAME}——这些改一次就丢登录态。
 * 保留项：</p>
 * <ul>
 *   <li>os.name / os.arch（同平台内稳定）；</li>
 *   <li>全部 up、非回环、非虚拟网卡的硬件地址中字典序最小者（换网卡即视为换设备）；</li>
 *   <li>Linux /etc/machine-id（存在才读）。</li>
 * </ul>
 *
 * <p>纯 Java 8，零第三方，不引用任何 net.minecraft 类，不创建子进程。</p>
 */
public final class MachineBinding {

    /** machineTag 缓存：设备码在一次进程生命周期内不变，避免每次加解密都枚举网卡。 */
    private static volatile String cachedTag = null;

    private MachineBinding() {
    }

    /**
     * 返回本机设备码（64 hex，SHA-256）。同一进程内多次调用返回同一值。
     *
     * <p>采集失败（无可用标识）时返回空串，由 {@link LocalVault} fail-closed 拒绝初始化。</p>
     */
    public static String machineTag() {
        String cached = cachedTag;
        if (cached != null) {
            return cached;
        }
        synchronized (MachineBinding.class) {
            if (cachedTag == null) {
                cachedTag = computeTag();
            }
            return cachedTag;
        }
    }

    private static String computeTag() {
        List<String> parts = new ArrayList<String>();
        addProp(parts, "os.name");
        addProp(parts, "os.arch");
        String mac = firstMac();
        if (mac != null && !mac.isEmpty()) {
            parts.add("mac:" + mac);
        }
        String machineId = readMachineId();
        if (machineId != null && !machineId.isEmpty()) {
            parts.add("machine-id:" + machineId);
        }
        if (parts.isEmpty()) {
            return "";   // 一个标识都拿不到：交给上层 fail-closed
        }
        Collections.sort(parts);
        StringBuilder joined = new StringBuilder();
        for (String s : parts) {
            if (joined.length() > 0) {
                joined.append('\0');
            }
            joined.append(s);
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(joined.toString().getBytes(StandardCharsets.UTF_8));
            return SecretCipher.bytesToHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 Java 8 强制实现，理论不可达。
            return "";
        }
    }

    /** 仅供测试：清空缓存，强制下次重新采集。 */
    static void resetCacheForTest() {
        cachedTag = null;
    }

    private static void addProp(List<String> parts, String key) {
        try {
            String v = System.getProperty(key, "");
            if (v != null && !v.trim().isEmpty()) {
                parts.add(key + ":" + v.trim().toLowerCase(Locale.ROOT));
            }
        } catch (SecurityException ignored) {
        }
    }

    private static String firstMac() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> en =
                  java.net.NetworkInterface.getNetworkInterfaces();
            String best = null;
            while (en != null && en.hasMoreElements()) {
                java.net.NetworkInterface ni = en.nextElement();
                if (ni.isLoopback() || ni.isVirtual() || !ni.isUp()) {
                    continue;
                }
                byte[] hw = ni.getHardwareAddress();
                if (hw == null || hw.length < 6) {
                    continue;
                }
                String hex = SecretCipher.bytesToHex(hw);
                if (best == null || hex.compareTo(best) < 0) {
                    best = hex;
                }
            }
            return best;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String readMachineId() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("linux")) {
            return null;
        }
        Path p = Paths.get("/etc/machine-id");
        if (!Files.isRegularFile(p)) {
            return null;
        }
        try {
            byte[] b = Files.readAllBytes(p);
            if (b.length > 256) {
                return null;
            }
            return new String(b, StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
        } catch (IOException ignored) {
            return null;
        }
    }
}
