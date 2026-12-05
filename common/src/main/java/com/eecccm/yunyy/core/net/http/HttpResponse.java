/*
 * 云音乐（yunyy）— Minecraft 模组
 * Copyright (C) 2026 eecccm
 * 本文件由 eecccm 与 AI 协作完成，部分内容经由 AI 辅助生成。
 * GPL-3.0-or-later，附「链接例外」；无担保，详见 <https://www.gnu.org/licenses/>。
 * Java 8 兼容层：复刻 java.net.http.HttpResponse<T> 的接口与 BodyHandlers。
 */
package com.eecccm.yunyy.core.net.http;

import java.net.URI;
import java.nio.charset.Charset;
import java.util.Optional;
import javax.net.ssl.SSLSession;

public interface HttpResponse<T> {

   int statusCode();
   HttpRequest request();
   Optional<HttpResponse<T>> previousResponse();
   HttpHeaders headers();
   T body();
   Optional<SSLSession> sslSession();
   URI uri();
   HttpClient.Version version();

   /** 业务只把 BodyHandlers 的产物传给 HttpClient.send，不自行实现，故内部签名可简化。 */
   interface BodyHandler<T> {
      T apply(byte[] bytes, Charset charset);
   }

   final class BodyHandlers {
      private BodyHandlers() { }
      public static BodyHandler<byte[]> ofByteArray() {
         return new BodyHandler<byte[]>() {
            public byte[] apply(byte[] bytes, Charset charset) { return bytes; }
         };
      }
      public static BodyHandler<String> ofString() {
         return new BodyHandler<String>() {
            public String apply(byte[] bytes, Charset charset) {
               return new String(bytes, charset == null ? Charset.forName("UTF-8") : charset);
            }
         };
      }
      public static BodyHandler<String> ofString(final Charset cs) {
         return new BodyHandler<String>() {
            public String apply(byte[] bytes, Charset charset) { return new String(bytes, cs); }
         };
      }
   }

   final class SimpleResponse<T> implements HttpResponse<T> {
      private final int statusCode;
      private final HttpRequest request;
      private final HttpHeaders headers;
      private final T body;
      private final URI uri;
      private final HttpClient.Version version;

      public SimpleResponse(int statusCode, HttpRequest request, HttpHeaders headers,
                            T body, URI uri, HttpClient.Version version) {
         this.statusCode = statusCode; this.request = request; this.headers = headers;
         this.body = body; this.uri = uri; this.version = version;
      }
      public int statusCode() { return statusCode; }
      public HttpRequest request() { return request; }
      public Optional<HttpResponse<T>> previousResponse() { return Optional.empty(); }
      public HttpHeaders headers() { return headers; }
      public T body() { return body; }
      public Optional<SSLSession> sslSession() { return Optional.empty(); }
      public URI uri() { return uri; }
      public HttpClient.Version version() { return version; }
   }
}
