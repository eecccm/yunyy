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
package com.eecccm.yunyy.api.audio;

/**
 * 音频输出 SPI（P0）：抽象"把 PCM 送出去播 + 暂停/恢复/清理钩子"。
 *
 * <p>出声链路的纯逻辑（HTTP 流 → JLayer 解码 → 播放状态机）在 common 的
 * PlaybackEngine；真正输出到设备的部分各代不同：</p>
 * <ul>
 *   <li>现代 MC 走 OpenAL {@code Channel.attachBufferStream}；</li>
 *   <li>世界卸载时（原 TempCleanupMixin 拦 Library.cleanup）adapter 调
 *       {@link #closeAll()} 释放本 SPI 打开的所有句柄；单路 {@link #close(Object)}
 *       用于释放某一路输出。</li>
 * </ul>
 *
 * <p>注意：游戏暂停的"否决恢复"语义（原 SyncPauseMixin 拦 Channel.unpause，按
 * common 的 PlaybackEngine.isPaused() 决定是否 cancel）属 core 状态机与各代 mixin
 * 的内部职责，不走本接口；{@link #pause(Object)} 只表示 core 主动命令暂停，二者
 * 方向不同，切勿等同。</p>
 *
 * <p>参数一律用基本类型 / byte[] / Object 不透明句柄，零 MC / OpenAL 类型。</p>
 */
public interface AudioSink {

    /** 打开一路输出。sampleRate/channels 由解码器给出；handle 由 adapter 自解释。 */
    Object open(int sampleRate, int channels);

    /** 写入一段 PCM（16-bit 有符号小端交错）。 */
    void write(Object handle, byte[] pcm, int offset, int length);

    /** 播放/暂停/停止。 */
    void play(Object handle);

    void pause(Object handle);

    void stop(Object handle);

    /** 释放一路输出的所有本地句柄。 */
    void close(Object handle);

    /**
     * 释放本 SPI 打开的所有输出句柄（世界卸载 / Library.cleanup 时调用）。
     * 各 adapter 维护自己打开过的 handle 集合并逐个 close；无句柄时为空操作。
     */
    void closeAll();

    /** 设置音量，0.0–1.0。 */
    void setGain(Object handle, float gain);

    /**
     * 当前音量，供 core 的状态机回读；未打开返回 0。
     */
    float gain(Object handle);

    /** 是否支持"跟随游戏暂停自动暂停"（各代 mixin 能力不同）。 */
    boolean supportsGamePauseHook();

    /** 注入点，未注入时空实现（所有开流返回 null、操作空操作）。 */
    final class Provider {
        private static final AudioSink NOOP = new AudioSink() {
            @Override
            public Object open(int sampleRate, int channels) {
                return null;
            }

            @Override
            public void write(Object handle, byte[] pcm, int offset, int length) {
            }

            @Override
            public void play(Object handle) {
            }

            @Override
            public void pause(Object handle) {
            }

            @Override
            public void stop(Object handle) {
            }

            @Override
            public void close(Object handle) {
            }

            @Override
            public void closeAll() {
            }

            @Override
            public void setGain(Object handle, float gain) {
            }

            @Override
            public float gain(Object handle) {
                return 0f;
            }

            @Override
            public boolean supportsGamePauseHook() {
                return false;
            }
        };
        private static volatile AudioSink impl = NOOP;

        private Provider() {
        }

        public static AudioSink get() {
            return impl;
        }

        public static void set(AudioSink value) {
            impl = value == null ? NOOP : value;
        }

        public static boolean isAvailable() {
            return impl != NOOP;
        }
    }
}
