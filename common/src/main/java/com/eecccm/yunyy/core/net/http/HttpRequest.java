/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 * GPL-3.0-or-later，附「链接例外」；无担保，详见 <https://www.gnu.org/licenses/>。
 * Java 8 兼容层：复刻 java.net.http.HttpRequest 的 Builder 用法。
 */
package com.eecccm.yunyy.core.net.http;

import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

public final class HttpRequest {

   private final URI uri;
   private final String method;
   private final HttpHeaders headers;
   private final byte[] body;
   private final Duration timeout;

   private HttpRequest(Builder b) {
      this.uri = b.uri; this.method = b.method;
      this.headers = new HttpHeaders(b.headers);
      this.body = b.body; this.timeout = b.timeout;
   }

   public URI uri() { return uri; }
   public String method() { return method; }
   public HttpHeaders headers() { return headers; }
   public Optional<Duration> timeout() { return Optional.ofNullable(timeout); }
   public Optional<BodyPublisher> bodyPublisher() {
      return body == null ? Optional.<BodyPublisher>empty() : Optional.<BodyPublisher>of(new BytesPublisher(body));
   }
   byte[] bodyBytes() { return body; }

   public static Builder newBuilder(URI uri) { return new Builder(uri); }
   public static Builder newBuilder(String uri) { return new Builder(URI.create(uri)); }

   public interface BodyPublisher { byte[] bytes(); }

   public static final class BodyPublishers {
      private BodyPublishers() { }
      public static BodyPublisher ofString(String s) { return ofString(s, StandardCharsets.UTF_8); }
      public static BodyPublisher ofString(String s, Charset cs) { return new BytesPublisher(s.getBytes(cs)); }
      public static BodyPublisher noBody() { return new BytesPublisher(new byte[0]); }
   }

   private static final class BytesPublisher implements BodyPublisher {
      private final byte[] b;
      BytesPublisher(byte[] b) { this.b = b; }
      public byte[] bytes() { return b; }
   }

   public static final class Builder {
      private URI uri;
      private String method = "GET";
      private final LinkedHashMap<String, List<String>> headers = new LinkedHashMap<String, List<String>>();
      private byte[] body;
      private Duration timeout;
      Builder(URI uri) { this.uri = uri; }
      public Builder uri(URI u) { this.uri = u; return this; }
      public Builder header(String name, String value) {
         List<String> l = headers.get(name);
         if (l == null) { l = new ArrayList<String>(); headers.put(name, l); }
         l.add(value); return this;
      }
      public Builder setHeader(String name, String value) {
         List<String> l = new ArrayList<String>(); l.add(value); headers.put(name, l); return this;
      }
      public Builder timeout(Duration d) { this.timeout = d; return this; }
      public Builder GET() { this.method = "GET"; this.body = null; return this; }
      public Builder POST(BodyPublisher p) { this.method = "POST"; this.body = p.bytes(); return this; }
      public Builder method(String m, BodyPublisher p) { this.method = m; this.body = p.bytes(); return this; }
      public HttpRequest build() { return new HttpRequest(this); }
   }
}
