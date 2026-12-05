package com.eecccm.yunyy.api.net;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * HTTP 传输抽象。
 *
 * <p>存在的理由：{@code java.net.http.HttpClient} 是 Java 11 才有的 API，而本模组
 * 必须支持 Java 8（Minecraft 1.12.2 起）。core 层通过本接口发起请求，由各代适配层
 * 提供实现——Java 8 环境走 {@code HttpURLConnection}，Java 11+ 环境可复用 JDK 的
 * {@code HttpClient}。
 *
 * <p>约定：
 * <ul>
 *   <li>实现必须自带超时，不得无限阻塞调用线程。</li>
 *   <li>实现必须自行处理重定向（含跳转到内网地址的拒绝，见 SSRF 防护）。</li>
 *   <li>{@link Response#bodyStream()} 由调用方负责关闭。</li>
 * </ul>
 */
public interface HttpTransport {

    /**
     * 同步发起一次请求。
     *
     * @param request 请求描述
     * @return 响应；状态码非 2xx 也正常返回，由调用方判断
     * @throws IOException 连接失败、超时或读取失败
     */
    Response send(Request request) throws IOException;

    /** 单次请求描述。 */
    final class Request {
        private final String method;
        private final String url;
        private final Map<String, String> headers;
        private final byte[] body;
        private final int connectTimeoutMillis;
        private final int readTimeoutMillis;

        private Request(Builder b) {
            this.method = b.method;
            this.url = b.url;
            this.headers = b.headers;
            this.body = b.body;
            this.connectTimeoutMillis = b.connectTimeoutMillis;
            this.readTimeoutMillis = b.readTimeoutMillis;
        }

        public static Builder builder(String url) {
            return new Builder(url);
        }

        public String method() {
            return method;
        }

        public String url() {
            return url;
        }

        public Map<String, String> headers() {
            return headers;
        }

        public byte[] body() {
            return body;
        }

        public int connectTimeoutMillis() {
            return connectTimeoutMillis;
        }

        public int readTimeoutMillis() {
            return readTimeoutMillis;
        }

        /** 请求构造器。默认 10 秒连接超时、20 秒读取超时。 */
        public static final class Builder {
            private final String url;
            private String method = "GET";
            private Map<String, String> headers = new java.util.LinkedHashMap<String, String>();
            private byte[] body;
            private int connectTimeoutMillis = 10000;
            private int readTimeoutMillis = 20000;

            Builder(String url) {
                if (url == null) {
                    throw new IllegalArgumentException("url must not be null");
                }
                this.url = url;
            }

            public Builder method(String m) {
                this.method = m;
                return this;
            }

            public Builder header(String name, String value) {
                this.headers.put(name, value);
                return this;
            }

            public Builder headers(Map<String, String> all) {
                this.headers.putAll(all);
                return this;
            }

            public Builder body(byte[] data) {
                this.body = data;
                return this;
            }

            public Builder timeouts(int connectMillis, int readMillis) {
                this.connectTimeoutMillis = connectMillis;
                this.readTimeoutMillis = readMillis;
                return this;
            }

            public Request build() {
                return new Request(this);
            }
        }
    }

    /** 响应。 */
    interface Response {

        /** HTTP 状态码。 */
        int status();

        /** 响应头，键大小写不敏感。 */
        Map<String, List<String>> headers();

        /** 首个同名响应头的值，不存在返回 null。 */
        String header(String name);

        /**
         * 响应体流。调用方负责关闭。
         *
         * @return 可读流；无响应体时为空的 {@link InputStream}
         */
        InputStream bodyStream();

        /**
         * 一次性读完响应体并关闭。
         *
         * @param maxBytes 安全上限，超过抛 {@link IOException}，防止无界内存占用
         * @return 响应体字节
         */
        byte[] bodyBytes(int maxBytes) throws IOException;
    }
}
