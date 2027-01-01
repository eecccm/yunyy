package com.eecccm.yunyy.core.log;

/** 功能验证埋点：把各功能是否成功按统一格式写入 latest.log（复用 TraceLog 的 [yunyy/] 通道）。
 *  common/mccore 为跨加载器共享源码，不能引用 Minecraft 客户端类，故玩家名取启动参数
 *  --username 的值；换账号时改 PLAYER 或用 -Dyunyy.verify.player 覆盖。 */
public final class VerifyLog {
   public static final String PLAYER = System.getProperty("yunyy.verify.player", "eecccm");
   public static final String VENDOR = "酷狗音乐/酷狗音乐概念版";
   private VerifyLog() {}
   public static void ok(String action, String detail) {
      TraceLog.info("[VERIFY] \"{}\"使用\"{}\"成功{}-{}", PLAYER, VENDOR, action, detail);
   }
}
