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
package com.eecccm.yunyy.api.platform;

import java.nio.file.Path;

/**
 * 平台桥接 SPI（P0）：抽象"运行环境与文件系统位置"。
 *
 * <p>各代的 config 目录、游戏目录、客户端/服务端判定、模组版本读取都不同
 * （{@code FMLPaths} / Fabric {@code FabricLoader.getInstance().getConfigDir()} /
 * NeoForge 各自 API）。core 通过本接口拿路径与环境信息，零 MC 类型。</p>
 *
 * <p>路径用 JDK 的 {@link Path}，每个 adapter 把自己的目录 API 转成 Path。</p>
 */
public interface PlatformBridge {

    /**
     * 客户端还是服务端。未注入（NOOP）时返回 {@link Env#UNKNOWN}，
     * 调用方据此或 {@link Provider#isAvailable()} 判断平台信息是否可信。
     */
    Env environment();

    /**
     * 模组配置目录（保证已存在、可写）。
     * <p><b>契约</b>：仅在 {@link Provider#isAvailable()} 为 true 时非 null；
     * NOOP 返回 null。调用方必须先判可用性，切勿直接 {@code configDir().resolve(...)}。</p>
     */
    Path configDir();

    /**
     * 游戏实例根目录。契约同 {@link #configDir()}：NOOP 返回 null，
     * 调用方必须先判 {@link Provider#isAvailable()}。
     */
    Path gameDir();

    /** 当前加载器名称（"{@code fabric}" / "{@code forge}" / "{@code neoforge}" / "{@code legacyfabric}"）。 */
    String loaderName();

    /** 当前 MC 版本字符串。 */
    String minecraftVersion();

    /** 本模组的版本号。 */
    String modVersion();

    /** 是否处于开发环境（core 据此决定日志详略）。 */
    boolean isDevelopment();

    /** 运行环境。{@link #UNKNOWN} 表示平台未注入 / 无法判定，路径契约不可信。 */
    enum Env {
        CLIENT, SERVER, UNKNOWN
    }

    /**
     * 注入点，未注入时空实现。
     * <p>NOOP 策略：{@link #environment()} 返回 {@link Env#UNKNOWN}、
     * {@link #configDir()}/{@link #gameDir()} 返回 null、字符串能力返回
     * {@code "unknown"}。调用方应使用 {@link #isAvailable()} 或 {@code Env.UNKNOWN}
     * 判定平台信息可信，再取路径，避免把 {@code CLIENT} + null 路径当成可用状态。</p>
     */
    final class Provider {
        private static final PlatformBridge NOOP = new PlatformBridge() {
            @Override
            public Env environment() {
                return Env.UNKNOWN;
            }

            @Override
            public Path configDir() {
                return null;
            }

            @Override
            public Path gameDir() {
                return null;
            }

            @Override
            public String loaderName() {
                return "unknown";
            }

            @Override
            public String minecraftVersion() {
                return "unknown";
            }

            @Override
            public String modVersion() {
                return "unknown";
            }

            @Override
            public boolean isDevelopment() {
                return false;
            }
        };
        private static volatile PlatformBridge impl = NOOP;

        private Provider() {
        }

        public static PlatformBridge get() {
            return impl;
        }

        public static void set(PlatformBridge value) {
            impl = value == null ? NOOP : value;
        }

        /**
         * 平台实现是否已注入。core 在取 {@link #configDir()} / {@link #gameDir()}
         * 等路径之前应先判此值（或判 {@code environment() != Env.UNKNOWN}），
         * 否则可能拿到 null 路径。
         */
        public static boolean isAvailable() {
            return impl != NOOP;
        }
    }
}
