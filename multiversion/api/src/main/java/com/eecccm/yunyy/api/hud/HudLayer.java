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
package com.eecccm.yunyy.api.hud;

/**
 * HUD 叠加层 SPI（P0）：抽象"在游戏画面上显示/更新/隐藏一行状态"。
 *
 * <p>歌词 HUD、正在播放提示等当前由三加载器各自实现（渲染 API 差异大）。
 * core 只产出要显示的文本与锚点参数，adapter 负责注册到各代的 HUD 渲染管线
 * 并按锚点绘制。</p>
 *
 * <p>只传字符串和数字，不传 MC 的 DrawContext / PoseStack / Font 等类型。</p>
 */
public interface HudLayer {

    /** 显示/更新一个 HUD 元素。同名 id 视为更新而非新增。 */
    void show(String id, String text, Anchor anchor);

    /** 隐藏一个 HUD 元素。 */
    void hide(String id);

    /** 清空所有由本层注册的 HUD 元素。 */
    void clear();

    /** 该代是否支持 HUD 叠加（如极老版本可能无 HUD 事件）。 */
    boolean isSupported();

    /** 屏幕锚点：adapter 据此换算成实际像素位置。 */
    enum Anchor {
        TOP_LEFT,
        TOP_CENTER,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_CENTER,
        BOTTOM_RIGHT
    }

    /** 注入点，未注入时空实现。 */
    final class Provider {
        private static final HudLayer NOOP = new HudLayer() {
            @Override
            public void show(String id, String text, Anchor anchor) {
            }

            @Override
            public void hide(String id) {
            }

            @Override
            public void clear() {
            }

            @Override
            public boolean isSupported() {
                return false;
            }
        };
        private static volatile HudLayer impl = NOOP;

        private Provider() {
        }

        public static HudLayer get() {
            return impl;
        }

        public static void set(HudLayer value) {
            impl = value == null ? NOOP : value;
        }

        public static boolean isAvailable() {
            return impl != NOOP;
        }
    }
}
