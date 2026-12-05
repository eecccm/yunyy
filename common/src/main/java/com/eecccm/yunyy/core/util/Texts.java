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

package com.eecccm.yunyy.core.util;

/**
 * 字符串辅助。
 *
 * <p>{@link String#repeat(int)} 是 Java 11 才加入的 API，而本模组需要能在
 * Java 8 的运行时（Minecraft 1.12.2 及更早版本）上加载，因此这里提供等价实现。
 */
public final class Texts {

    private Texts() {
    }

    /**
     * 把 {@code value} 重复 {@code times} 次。
     *
     * <p>语义与 {@link String#repeat(int)} 一致：{@code times} 为 0 时返回空串，
     * 为负数时抛出 {@link IllegalArgumentException}；{@code value} 为 {@code null}
     * 时按空串处理（调用点都在拼 UI 占位符，空串比空指针更安全）。
     *
     * @param value 待重复的字符串，可为 {@code null}
     * @param times 重复次数，不得为负
     * @return 重复后的字符串
     */
    public static String repeat(String value, int times) {
        if (times < 0) {
            throw new IllegalArgumentException("times 不能为负数：" + times);
        }
        if (value == null || value.isEmpty() || times == 0) {
            return "";
        }
        if (times == 1) {
            return value;
        }
        StringBuilder builder = new StringBuilder(value.length() * times);
        for (int i = 0; i < times; i++) {
            builder.append(value);
        }
        return builder.toString();
    }
}
