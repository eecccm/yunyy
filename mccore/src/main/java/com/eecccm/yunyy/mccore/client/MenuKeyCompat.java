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

package com.eecccm.yunyy.mccore.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;

/**
 * 菜单键（默认 U）跨版本兼容层。
 *
 * <p>MC 26.1 / 26.2：{@code InputConstants.Type.KEYSYM}，GLFW 键码 85 = U，
 * 原始按键状态接口为 {@code InputConstants.isKeyDown(Window, int)}。
 * <br>MC 26.3 起：枚举改名 {@code InputConstants.Type.KEYBOARD}，键码表改为 24 = U，
 * 原始按键状态接口为 {@code InputConstants.isKeyDown(int)}。
 *
 * <p>两版共有 {@code KeyMapping(String, int, Category)} 构造器（26.2 内部委托 KEYSYM、
 * 26.3 内部委托 KEYBOARD），因此调用方只需用 {@link #menuKeyCode()} 取本版本键码，
 * 并用 {@link #isKeyDown(Minecraft)} 做原始按键兜底，同一份源码即可同时编译 26.1 / 26.2 / 26.3。
 */
public final class MenuKeyCompat {
   private static final int CODE_LEGACY = 85;
   private static final int CODE_26_3 = 24;
   private static final int MENU_KEY_CODE = detectMenuKeyCode();

   private MenuKeyCompat() {
   }

   /** 当前运行版本下 U 键的键码：26.3+ 返回 24，26.1/26.2 返回 85。 */
   public static int menuKeyCode() {
      return MENU_KEY_CODE;
   }

   private static int detectMenuKeyCode() {
      try {
         InputConstants.Type.class.getField("KEYBOARD");
         return CODE_26_3;
      } catch (NoSuchFieldException e) {
         return CODE_LEGACY;
      }
   }

   /** 读取 U 键的原始按下状态；反射异常按「未按下」处理，不影响其他按键逻辑。 */
   public static boolean isKeyDown(Minecraft client) {
      for (Method m : InputConstants.class.getMethods()) {
         if (!"isKeyDown".equals(m.getName())) {
            continue;
         }
         Class<?>[] p = m.getParameterTypes();
         try {
            if (p.length == 1 && p[0] == int.class) {
               return ((Boolean) m.invoke(null, Integer.valueOf(MENU_KEY_CODE))).booleanValue();
            }
            if (p.length == 2 && p[1] == int.class) {
               return ((Boolean) m.invoke(null, client.getWindow(), Integer.valueOf(MENU_KEY_CODE))).booleanValue();
            }
         } catch (Exception ignored) {
         }
      }
      return false;
   }
}
