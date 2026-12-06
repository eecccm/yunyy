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
package com.eecccm.yunyy.api.net;

/**
 * 模组自身的服务端/客户端通道抽象（P0 SPI，零 Minecraft 依赖）。
 *
 * <p>与同包的 {@link HttpTransport} 不同：{@code HttpTransport} 抽象的是对外部
 * HTTP 服务的请求；本接口抽象的是 yunyy 安装到游戏里之后，客户端与服务端之间
 * 的自定义通道（对应各代的 {@code SimpleChannel} / {@code CustomPacketPayload} /
 * FML 通道）。</p>
 *
 * <p>为何零 MC 依赖：各代网络 API 差异巨大（1.13 之前是 notch 包 + 数字 id，
 * 1.20.2+ 是 {@code CustomPacketPayload + StreamCodec}）。接口只用
 * {@code String} 通道名 + {@code byte[]} 载荷 + 函数式编解码器，MC 类型全部
 * 留在各代 adapter。core 只依赖本接口，永远不 import net.minecraft.*。</p>
 *
 * <p>注入模式参考 {@code mccore/client/ClientNet.java}：启动时由加载器 entrypoint
 * 调 {@link Provider#set(NetTransport)} 注入实现；未注入时 {@link Provider#get()}
 * 返回一个空实现，避免早期 UI 初始化时 NPE。</p>
 */
public interface NetTransport {

    /**
     * 注册一个通道的编解码器与接收处理器。
     *
     * @param channelId 通道标识（点分命名空间，如 {@code yunyy:play}）
     * @param codec     该通道载荷的编解码器
     * @param handler   收到载荷后的回调
     */
    void register(String channelId, PayloadCodec codec, PayloadHandler handler);

    /** 由客户端向服务端发送一条载荷。 */
    void sendToServer(String channelId, Object payload);

    /**
     * 由服务端向指定客户端发送一条载荷。
     *
     * <p>{@code target} 是"玩家标识"的不透明句柄：各代把它解析成自己的
     * {@code ServerPlayer} / {@code Player} 实例，core 侧只透传不解释。</p>
     */
    void sendToClient(String channelId, Object payload, Object target);

    /**
     * 由服务端向所有共享监听者广播一条载荷。
     *
     * <p>对应现有 ServerCore 遍历 SyncChannels.sharedListeners(server) 逐个发的模式；
     * core 逻辑下沉后不应再自己维护在线玩家集合，故把广播收进本接口，由各代 adapter
     * 解析出实际在线玩家并发送。无监听者时为空操作。</p>
     */
    void sendToAll(String channelId, Object payload);

    /** 该代是否支持"监听模式"（如 1.20.5+ 的 connection 监听通道）。 */
    boolean supportsListeningModes();

    /** 载荷编解码：各代据此把 POJO 与 {@code byte[]} 互相转换。 */
    interface PayloadCodec {
        byte[] encode(Object payload);

        Object decode(byte[] bytes);
    }

    /** 载荷接收回调。{@code peer} 标明消息来自哪一侧。 */
    interface PayloadHandler {
        void receive(Object payload, Peer peer);
    }

    /** 消息来源侧。 */
    enum Peer {
        CLIENT, SERVER
    }

    /** 注入点。线程安全，语义与 ClientNet 的 volatile 单例一致。 */
    final class Provider {
        private static final NetTransport NOOP = new NetTransport() {
            @Override
            public void register(String channelId, PayloadCodec codec, PayloadHandler handler) {
            }

            @Override
            public void sendToServer(String channelId, Object payload) {
            }

            @Override
            public void sendToClient(String channelId, Object payload, Object target) {
            }

            @Override
            public void sendToAll(String channelId, Object payload) {
            }

            @Override
            public boolean supportsListeningModes() {
                return false;
            }
        };
        private static volatile NetTransport impl = NOOP;

        private Provider() {
        }

        /** 未注入时返回空实现（所有发送均为空操作），不抛异常。 */
        public static NetTransport get() {
            return impl;
        }

        /** 由加载器 entrypoint 注入真实实现；传 null 复位为空实现。 */
        public static void set(NetTransport value) {
            impl = value == null ? NOOP : value;
        }

        /** 是否已注入真实实现，供 core 判断能力是否可用。 */
        public static boolean isAvailable() {
            return impl != NOOP;
        }
    }
}
