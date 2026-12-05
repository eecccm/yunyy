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

package com.eecccm.yunyy.core.geom;

/**
 * HUD 元素某次渲染得到的屏幕矩形，供调试拖动模式做命中检测与边界吸附。
 *
 * @param x      左上角横坐标（屏幕像素）
 * @param y      左上角纵坐标（屏幕像素）
 * @param width  宽度
 * @param height 高度
 */
public final class HudBox {
   private final int x;
   private final int y;
   private final int width;
   private final int height;

   public HudBox(int x, int y, int width, int height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
   }

   public int x() {
      return x;
   }
   public int y() {
      return y;
   }
   public int width() {
      return width;
   }
   public int height() {
      return height;
   }

   @Override
   public boolean equals(Object other) {
      if (this == other) {
         return true;
      }
      if (other == null || getClass() != other.getClass()) {
         return false;
      }
      HudBox that = (HudBox) other;
      return x == that.x && y == that.y && width == that.width && height == that.height;
   }

   @Override
   public int hashCode() {
      return java.util.Objects.hash(x, y, width, height);
   }

   @Override
   public String toString() {
      return "HudBox(" + "x=" + x + ", " + "y=" + y + ", " + "width=" + width + ", " + "height=" + height + ")";
   }


   /** 是否命中给定屏幕坐标。 */
   public boolean contains(int px, int py) {
      return px >= x && px <= x + width && py >= y && py <= y + height;
   }
}
