package com.eecccm.yunyy.core.util;

/** 安静数值解析：溢出/非法格式返回缺省值，避免未捕获 NumberFormatException。 */
public final class SafeParse {
   private SafeParse() {}
   public static long parseLong(String s, long def) {
      try { return Long.parseLong(s); } catch (NumberFormatException e) { return def; }
   }
   public static int parseInt(String s, int def) {
      try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
   }
   public static double parseDouble(String s, double def) {
      try { return Double.parseDouble(s); } catch (NumberFormatException e) { return def; }
   }
}
