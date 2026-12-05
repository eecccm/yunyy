/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 * GPL-3.0-or-later，附「链接例外」：允许与 Minecraft / Forge / Fabric / NeoForge 链接。
 * 本程序无任何担保；详见 <https://www.gnu.org/licenses/>。
 *
 * Java 8 兼容层：用自定义包复刻 java.net.http（Java 11+）的 API 子集。
 */
package com.eecccm.yunyy.core.net.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** 大小写不敏感的 HTTP 头集合；凭证头剥离与 Set-Cookie 收集依赖此语义。 */
public final class HttpHeaders {

   private final Map<String, List<String>> map;

   public HttpHeaders(Map<String, List<String>> source) {
      TreeMap<String, List<String>> merged = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
      if (source != null) {
         for (Map.Entry<String, List<String>> e : source.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
               continue;
            }
            List<String> bucket = merged.get(e.getKey());
            if (bucket == null) {
               bucket = new ArrayList<String>();
               merged.put(e.getKey(), bucket);
            }
            bucket.addAll(e.getValue());
         }
      }
      TreeMap<String, List<String>> frozen = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
      for (Map.Entry<String, List<String>> e : merged.entrySet()) {
         frozen.put(e.getKey(), Collections.unmodifiableList(e.getValue()));
      }
      this.map = Collections.unmodifiableMap(frozen);
   }

   public Map<String, List<String>> map() { return map; }

   public Optional<String> firstValue(String name) {
      List<String> values = name == null ? null : map.get(name);
      return values == null || values.isEmpty() ? Optional.<String>empty() : Optional.of(values.get(0));
   }

   public List<String> allValues(String name) {
      List<String> values = name == null ? null : map.get(name);
      return values == null ? Collections.<String>emptyList() : values;
   }
}
