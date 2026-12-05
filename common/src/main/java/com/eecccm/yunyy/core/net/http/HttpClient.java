/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 * GPL-3.0-or-later，附「链接例外」；无担保，详见 <https://www.gnu.org/licenses/>。
 * Java 8 兼容层：以 HttpURLConnection 复刻 java.net.http.HttpClient 的 send 语义。
 * 关键点：永不启用自动重定向（业务侧 SafeHttpClient 做受控重定向，自动重定向会绕过 SSRF 校验）。
 */
package com.eecccm.yunyy.core.net.http;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public final class HttpClient {

   public enum Version { HTTP_1_1, HTTP_2 }
   public enum Redirect { NEVER, NORMAL, ALWAYS }

   private final Duration connectTimeout;
   private final Redirect redirect;
   private final Version version;
   private final ProxySelector proxySelector;
   /** 响应体上限（字节）。readAll 超过即抛 IOException，避免先读满堆再判大小。 */
   private final int maxBodyBytes;

   private HttpClient(Builder b) {
      this.connectTimeout = b.connectTimeout; this.redirect = b.redirect;
      this.version = b.version; this.proxySelector = b.proxySelector;
      this.maxBodyBytes = b.maxBodyBytes;
   }

   public static Builder newBuilder() { return new Builder(); }
   public static HttpClient newHttpClient() { return new Builder().build(); }
   public Version version() { return version; }

   public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
         throws IOException, InterruptedException {
      URL url = request.uri().toURL();
      Proxy proxy = selectProxy(request.uri());
      HttpURLConnection conn = (proxy == null)
            ? (HttpURLConnection) url.openConnection()
            : (HttpURLConnection) url.openConnection(proxy);
      try {
         conn.setInstanceFollowRedirects(false);
         if (connectTimeout != null) {
            conn.setConnectTimeout((int) connectTimeout.toMillis());
         }
         if (request.timeout().isPresent()) {
            conn.setReadTimeout((int) request.timeout().get().toMillis());
         }
         conn.setRequestMethod(request.method());
         for (Map.Entry<String, List<String>> e : request.headers().map().entrySet()) {
            for (String v : e.getValue()) {
               conn.addRequestProperty(e.getKey(), v);
            }
         }
         byte[] body = request.bodyBytes();
         if (body != null) {
            conn.setDoOutput(true);
            OutputStream os = conn.getOutputStream();
            try { os.write(body); } finally { os.close(); }
         }
         int status = conn.getResponseCode();
         HttpHeaders headers = new HttpHeaders(conn.getHeaderFields());
         InputStream in;
         try { in = conn.getInputStream(); }
         catch (IOException ex) { in = conn.getErrorStream(); }
         if (in == null) { in = new ByteArrayInputStream(new byte[0]); }
         byte[] bytes = readAll(in, maxBodyBytes);
         Charset cs = charsetOf(headers);
         T parsed = handler.apply(bytes, cs);
         return new HttpResponse.SimpleResponse<T>(status, request, headers, parsed, request.uri(), version);
      } finally {
         conn.disconnect();
      }
   }

   private Proxy selectProxy(java.net.URI uri) {
      if (proxySelector == null) { return null; }
      for (Proxy p : proxySelector.select(uri)) {
         if (p != null && p.type() != Proxy.Type.DIRECT) { return p; }
      }
      return null;
   }

   private static Charset charsetOf(HttpHeaders headers) {
      String ct = headers.firstValue("Content-Type").orElse("");
      int i = ct.toLowerCase().indexOf("charset=");
      if (i >= 0) {
         String name = ct.substring(i + 8).trim();
         int semi = name.indexOf(';');
         if (semi >= 0) { name = name.substring(0, semi).trim(); }
         name = name.replace("\"", "").replace("'", "").trim();
         if (!name.isEmpty()) {
            try { return Charset.forName(name); } catch (Exception ignored) { }
         }
      }
      return StandardCharsets.UTF_8;
   }

   private static byte[] readAll(InputStream in, int max) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try {
         byte[] buf = new byte[8192]; int n; int total = 0;
         while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > max) { throw new IOException("response body too large"); }
            out.write(buf, 0, n);
         }
      } finally { in.close(); }
      return out.toByteArray();
   }

   public static final class Builder {
      private Duration connectTimeout;
      private Redirect redirect = Redirect.NEVER;
      private Version version = Version.HTTP_1_1;
      private ProxySelector proxySelector;
      /** 默认 16MB，与旧行为一致；业务侧可下调。 */
      private int maxBodyBytes = 16 * 1024 * 1024;
      Builder() { }
      public Builder connectTimeout(Duration d) { this.connectTimeout = d; return this; }
      public Builder followRedirects(Redirect r) { this.redirect = r; return this; }
      public Builder version(Version v) { this.version = v; return this; }
      public Builder proxy(ProxySelector s) { this.proxySelector = s; return this; }
      public Builder maxBodyBytes(int bytes) { this.maxBodyBytes = bytes; return this; }
      public HttpClient build() { return new HttpClient(this); }
   }
}
