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
package com.eecccm.yunyy.api.ui;

import java.util.List;

/**
 * 界面呈现 SPI（P0）：只抽象"显示什么数据、用户点了哪个按钮"，不抽象渲染。
 *
 * <p>这是 P0/P3 评审时的"降级策略"落地：各代 Screen 的渲染模型差异极大
 * （1.13 前后、1.20 的 GuiGraphicsExtractor 都是断裂点），强行抽象渲染会把
 * 接口做成"最小公分母"反而更难用。故本接口只承载 UI 的**数据模型与意图**：</p>
 * <ul>
 *   <li>{@link ViewModel} 是一棵纯数据树（文本、按钮、输入框、列表），零 MC 类型；</li>
 *   <li>core 只负责产出 ViewModel 与响应 {@link Action}；</li>
 *   <li>各代 adapter 把 ViewModel 渲染成自己的 Screen，把点击转成 Action 回传。</li>
 * </ul>
 *
 * <p>这样"界面逻辑"只写一份（core），"界面渲染"按代写（adapter），符合一套核心的目标。</p>
 */
public interface GuiPresenter {

    /** 把当前状态渲染成一棵数据树，交给 adapter 显示（首次打开 / 整树刷新）。 */
    void present(ViewModel viewModel);

    /**
     * 节点级增量更新：只刷新 id 命中的节点，不改其它控件状态。
     *
     * <p>用于歌词滚动、播放进度等高频局部刷新。整树 present() 会重建所有控件，
     * 用户正在 INPUT 里输入 Cookie / 凭证时可能丢失焦点与已输入内容，故高频更新
     * 必须走本方法。adapter 按 node.id() 定位控件并更新其 text/value；
     * 找不到该 id 时忽略（不同代控件树可能有差异）。</p>
     */
    void update(String nodeId, String text);

    /** adapter 在用户交互后回传一个动作。 */
    void onAction(Action action);

    /** 关闭当前界面（由 core 触发，adapter 执行关闭）。 */
    void close();

    /**
     * 界面动作：携带一个字符串类型、来源节点 id 与若干不透明参数。
     *
     * <p>sourceNodeId 用于把 INPUT 的当前值、LIST 的选中项等回传到正确的控件
     * （core 侧按 node.id() 区分来源）。旧构造保留兼容，此时 sourceNodeId 为 null。</p>
     */
    final class Action {
        private final String type;
        private final String sourceNodeId;
        private final Object[] args;

        /** 兼容旧调用：无来源节点 id。 */
        public Action(String type, Object... args) {
            this(type, null, args);
        }

        /** 私有全参构造器，仅供静态工厂使用。 */
        private Action(String type, String sourceNodeId, Object[] args) {
            if (type == null) {
                throw new IllegalArgumentException("action type is null");
            }
            this.type = type;
            this.sourceNodeId = sourceNodeId;
            this.args = args == null ? new Object[0] : args.clone();
        }

        /**
         * 带来源节点 id 的工厂：INPUT/LIST 等控件回传时用它标明来源。
         *
         * <p>用静态工厂而非 public 重载构造器，避免 {@code new Action("t", "abc")}
         * 因 varargs 重载而把 "abc" 误判成 sourceNodeId 的行为歧义——类外只可见
         * 单构造器，全参构造器为 private。</p>
         */
        public static Action withSource(String type, String sourceNodeId, Object... args) {
            return new Action(type, sourceNodeId, args);
        }

        public String type() {
            return type;
        }

        /** 触发该动作的节点 id；可能为 null（旧构造或未标明来源）。 */
        public String sourceNodeId() {
            return sourceNodeId;
        }

        public Object arg(int index) {
            return index >= 0 && index < args.length ? args[index] : null;
        }

        public int argCount() {
            return args.length;
        }
    }

    /** 视图模型节点。type 决定 adapter 用哪种控件渲染。 */
    final class Node {
        public enum Type {
            TEXT, LABEL, BUTTON, INPUT, LIST, CONTAINER
        }

        private final Type type;
        private final String id;
        private final String text;
        private final boolean editable;
        private final List<Node> children;

        private Node(Type type, String id, String text, boolean editable, List<Node> children) {
            this.type = type;
            this.id = id;
            this.text = text;
            this.editable = editable;
            this.children = children;
        }

        public static Node text(String id, String text) {
            return new Node(Type.TEXT, id, text, false, null);
        }

        public static Node label(String id, String text) {
            return new Node(Type.LABEL, id, text, false, null);
        }

        public static Node button(String id, String text) {
            return new Node(Type.BUTTON, id, text, false, null);
        }

        /** 输入框。editable=false 时 adapter 应渲染为只读（用于展示恢复/凭证等敏感串）。 */
        public static Node input(String id, String text, boolean editable) {
            return new Node(Type.INPUT, id, text, editable, null);
        }

        public static Node list(String id, List<Node> items) {
            return new Node(Type.LIST, id, null, false, items);
        }

        public static Node container(String id, List<Node> children) {
            return new Node(Type.CONTAINER, id, null, false, children);
        }

        public Type type() {
            return type;
        }

        public String id() {
            return id;
        }

        public String text() {
            return text;
        }

        public boolean editable() {
            return editable;
        }

        public List<Node> children() {
            return children == null ? java.util.Collections.<Node>emptyList()
                                    : java.util.Collections.unmodifiableList(children);
        }
    }

    /** 一棵视图树的根。 */
    final class ViewModel {
        private final String screenId;
        private final Node root;

        public ViewModel(String screenId, Node root) {
            if (screenId == null || root == null) {
                throw new IllegalArgumentException("screenId/root is null");
            }
            this.screenId = screenId;
            this.root = root;
        }

        public String screenId() {
            return screenId;
        }

        public Node root() {
            return root;
        }
    }

    /** 注入点，未注入时空实现。 */
    final class Provider {
        private static final GuiPresenter NOOP = new GuiPresenter() {
            @Override
            public void present(ViewModel viewModel) {
            }

            @Override
            public void update(String nodeId, String text) {
            }

            @Override
            public void onAction(Action action) {
            }

            @Override
            public void close() {
            }
        };
        private static volatile GuiPresenter impl = NOOP;

        private Provider() {
        }

        public static GuiPresenter get() {
            return impl;
        }

        public static void set(GuiPresenter value) {
            impl = value == null ? NOOP : value;
        }

        public static boolean isAvailable() {
            return impl != NOOP;
        }
    }
}
