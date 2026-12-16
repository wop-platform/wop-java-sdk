package com.wanlianyida.wop.unirest;

import com.wanlianyida.wop.RequestDraft;
import com.wanlianyida.wop.Transport;
import com.wanlianyida.wop.TransportCall;
import com.wanlianyida.wop.TransportResponse;
import com.wanlianyida.wop.WopSdkException;
import com.wanlianyida.wop.config.ConfigUrlUtils;
import kong.unirest.core.Config;
import kong.unirest.core.Header;
import kong.unirest.core.Headers;
import kong.unirest.core.HttpRequest;
import kong.unirest.core.HttpRequestWithBody;
import kong.unirest.core.RawResponse;
import kong.unirest.core.UnirestException;
import kong.unirest.core.UnirestInstance;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Unirest 4.x（{@code kong.unirest.core}）Transport 适配器（薄封装：draft → unirest 请求 → TransportResponse）。
 * <p>
 * unirest 依赖 scope=provided（商户自带版本）；baseUrl 为空时要求 draft.path 为绝对 URL。
 * 响应体经 {@link RawResponse#getContent()} 流式限量读取（thenConsume），不使用 {@code asBytes()} 全量缓冲。
 * <p>
 * K9：{@code connectTimeout} 为 {@link UnirestInstance} 实例级，请求级 {@link com.wanlianyida.wop.TransportCall}
 * 的 connect 覆盖不生效；{@code readTimeout} 可按请求 {@code requestTimeout} 设置。
 */
public final class UnirestTransport implements Transport {

    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(UnirestTransport.class.getName());

    /** 响应体读取上限（10MB 线上体上限 + 信封膨胀余量，防失控读，D5 精神）。 */
    public static final int MAX_RESPONSE_BYTES = 11 << 20;

    private static final String OCTET_STREAM = "application/octet-stream";

    private final UnirestInstance unirest;
    private final String baseUrl;

    public UnirestTransport() {
        this(null);
    }

    public UnirestTransport(String baseUrl) {
        this(baseUrl, new UnirestInstance(new Config()
                // §7.4.1：Unirest 默认 followRedirects=true，跟随会改写已签名语义
                .followRedirects(false)
                .connectTimeout(10_000)
                // 停发 Accept-Encoding:gzip 协商——JavaResponse.getContent() 对 gzip 响应透明解压，
                // 解压后长度≠声明 Content-Length（压缩大小），截断校验会误杀所有 gzip 响应
                .requestCompression(false)));
    }

    public UnirestTransport(String baseUrl, UnirestInstance unirest) {
        this.baseUrl = trimBaseUrl(baseUrl);
        this.unirest = unirest;
    }

    @Override
    public boolean supportsTransportCall() {
        return true;
    }

    @Override
    public TransportResponse send(RequestDraft draft) {
        return send(draft, TransportCall.empty());
    }

    @Override
    public TransportResponse send(RequestDraft draft, TransportCall call) {
        // K9：connectTimeout 属实例级，请求级覆盖在此静默忽略。不能抛错——Failover
        // 每轮都经 TransportCall 下发该值，抛错会让所有请求在到达网关前失败。
        if (call != null && call.connectTimeoutMillis() > 0) {
            LOG.log(java.util.logging.Level.FINE,
                    "Unirest connectTimeout 为实例级，忽略请求级覆盖 " + call.connectTimeoutMillis() + "ms");
        }
        HttpRequestWithBody request = unirest.request(draft.method(), resolve(draft, call));
        if (call != null && call.readTimeoutMillis() > 0) {
            request = request.requestTimeout(call.readTimeoutMillis());
        }
        draft.headers().forEach(request::header);
        byte[] wire = draft.wireBody();
        // body 存在于 body() 返回的 RequestBodyEntity（包装对象）中，后续执行必须走该引用
        HttpRequest<?> executable = request;
        if (wire != null && !"GET".equals(draft.method()) && !"HEAD".equals(draft.method())) {
            if (!draft.headers().containsKey("content-type")) {
                request.contentType(OCTET_STREAM);
            }
            executable = request.body(wire);
        }

        AtomicInteger status = new AtomicInteger();
        AtomicReference<Headers> respHeaders = new AtomicReference<>();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        AtomicBoolean overflow = new AtomicBoolean();
        // consumer 内不能抛：JavaClient.transformBody 会把 RuntimeException 吞成 BasicResponse 永不传播，
        // 头部校验错误与读流错误同样存引用，thenConsume 返回后统一抛出
        AtomicReference<IOException> readError = new AtomicReference<>();
        AtomicReference<String> headerError = new AtomicReference<>();
        AtomicLong declared = new AtomicLong(-1);
        try {
            executable.thenConsume(raw -> {
                status.set(raw.getStatus());
                respHeaders.set(raw.getHeaders());
                // 声明长度先验（读体之前）：畸形/负值/重复不一致是头部协议违规，无条件拒绝；
                // 超限预检须有体语义（HEAD/1xx/204/205/304 的 CL 描述对应 GET 表示长度，
                // RFC 9110 §6.4/§9.3.2）。拒绝时跳过读体（省掉上限+1 块的网络读取）
                try {
                    declared.set(parseDeclaredLength(respHeaders.get()));
                } catch (WopSdkException e) {
                    headerError.set(e.getMessage());
                    closeQuietly(raw);
                    return;
                }
                if (declared.get() > MAX_RESPONSE_BYTES
                        && bodyExpected(draft.method(), status.get())) {
                    headerError.set("Unirest 响应体声明 " + declared.get()
                            + " 字节，超过 " + MAX_RESPONSE_BYTES + " 上限");
                    closeQuietly(raw);
                    return;
                }
                readBodyLimited(raw, buffer, overflow, readError);
            });
        } catch (UnirestException e) {
            throw new WopSdkException("Unirest 传输失败: " + e.getMessage(), e, phaseOf(e));
        }
        String earlyRejection = headerError.get();
        if (earlyRejection != null) {
            throw new WopSdkException(earlyRejection);
        }
        IOException streamFailure = readError.get();
        if (streamFailure != null) {
            throw new WopSdkException("Unirest 传输失败: " + streamFailure.getMessage(), streamFailure);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        for (Header h : respHeaders.get().all()) {
            headers.put(h.getName().toLowerCase(), h.getValue());
        }
        if (overflow.get()) {
            throw new WopSdkException("Unirest 响应体超过 " + MAX_RESPONSE_BYTES + " 字节上限");
        }
        boolean expectBody = bodyExpected(draft.method(), status.get());
        // JDK HttpClient 对传输中断连静默返回已读字节，此处按声明长度校验防截断体混入上层
        if (expectBody && declared.get() >= 0 && buffer.size() != declared.get()) {
            throw new WopSdkException("Unirest 响应体截断: Content-Length 声明 "
                    + declared.get() + "，实收 " + buffer.size());
        }
        return new TransportResponse(status.get(), headers, buffer.toByteArray());
    }

    /** 解析声明长度：收集全部 Content-Length 头，值不一致（RFC 9110 §8.6 歧义）或语法畸形
     * 抛 {@link WopSdkException}；无声明返回 -1。 */
    private static long parseDeclaredLength(Headers respHeaders) {
        long declared = -1;
        boolean seen = false;
        for (Header h : respHeaders.all()) {
            if (!"content-length".equals(h.getName().toLowerCase())) {
                continue;
            }
            long value = parseNonNegativeLength(h.getValue());
            if (seen && value != declared) {
                throw new WopSdkException("Unirest 响应 Content-Length 重复且不一致: "
                        + declared + " 与 " + value);
            }
            declared = value;
            seen = true;
        }
        return declared;
    }

    /** Content-Length 语法解析（RFC 9110 §8.6 仅 1*DIGIT）：带符号（如 "+5"）、负值、非数字、
     * 空值或超出 long 表示范围均属畸形，抛 {@link WopSdkException}（保持传输边界异常语义）。 */
    private static long parseNonNegativeLength(String raw) {
        String normalized = raw.trim();
        if (!normalized.chars().allMatch(c -> c >= '0' && c <= '9')) {
            throw new WopSdkException("Unirest 响应 Content-Length 畸形: '" + normalized + "'");
        }
        try {
            return Long.parseLong(normalized);
        } catch (NumberFormatException e) {
            // 空值或 20 位以上纯数字超出 long 范围，按畸形落界
            throw new WopSdkException("Unirest 响应 Content-Length 畸形: '" + normalized + "'");
        }
    }

    /** 先验拒绝路径的防御性关闭：不读体仅关流（释放底层连接），关闭失败不影响既定错误。 */
    private static void closeQuietly(RawResponse raw) {
        try {
            InputStream stream = raw.getContent();
            if (stream != null) {
                stream.close();
            }
        } catch (IOException | RuntimeException ignored) {
            // 先验错误已记录，关闭异常不改变结果
        }
    }

    /** 语义上是否应有响应体：HEAD 无体；1xx/204/205/304 无体（RFC 9110 §6.4）。 */
    private static boolean bodyExpected(String method, int status) {
        if ("HEAD".equals(method)) {
            return false;
        }
        return status >= 200 && status != 204 && status != 205 && status != 304;
    }

    /** 流式读取响应体：逐块计数，超 {@link #MAX_RESPONSE_BYTES} 置位并中止（不做整体缓冲）。无实体（null 流）按空 body 处理。
     * 读流 {@link IOException} 存入 {@code readError} 不抛出——抛出会被 JavaClient.transformBody 吞掉（见 send 内注释）。 */
    private static void readBodyLimited(RawResponse raw, ByteArrayOutputStream buffer, AtomicBoolean overflow,
            AtomicReference<IOException> readError) {
        InputStream stream = raw.getContent();
        if (stream == null) {
            return;
        }
        try {
            byte[] chunk = new byte[8192];
            int read;
            while ((read = stream.read(chunk)) != -1) {
                if (buffer.size() + read > MAX_RESPONSE_BYTES) {
                    overflow.set(true);
                    return;
                }
                buffer.write(chunk, 0, read);
            }
        } catch (IOException e) {
            readError.set(e);
        } finally {
            try {
                stream.close();
            } catch (IOException ignored) {
                // 关闭失败不影响已读结果
            }
        }
    }

    private String resolve(RequestDraft draft, TransportCall call) {
        if (call != null && call.serverRoot() != null && !call.serverRoot().isEmpty()) {
            return ConfigUrlUtils.joinUrl(call.serverRoot(), draft.path());
        }
        String path = draft.path();
        if (path.startsWith("http")) {
            return path;
        }
        if (baseUrl == null) {
            throw new WopSdkException("path 非绝对 URL 且未配置 baseUrl: " + path);
        }
        return baseUrl + (path.startsWith("/") ? path : "/" + path);
    }

    private static String trimBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return null;
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /**
     * 按异常链判定传输阶段（§7.3/K4）：连接被拒/DNS 失败/连接超时 → CONNECT，其余 → SENT。
     * <p>
     * {@code java.net.http} 后端：连接超时抛 {@link java.net.http.HttpConnectTimeoutException}
     * （{@link java.net.http.HttpTimeoutException} 子类）；读/请求超时为普通
     * {@link java.net.http.HttpTimeoutException}，一律不重试。
     */
    private static WopSdkException.Phase phaseOf(UnirestException e) {
        return phaseOfCause(e);
    }

    /** cause 链上出现连接阶段异常（含 JDK 连接超时）即 CONNECT；普通超时不在此列。 */
    static WopSdkException.Phase phaseOfCause(Throwable e) {
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof java.net.ConnectException
                    || cause instanceof java.net.UnknownHostException
                    || cause instanceof java.net.NoRouteToHostException
                    || cause instanceof java.net.http.HttpConnectTimeoutException) {
                return WopSdkException.Phase.CONNECT;
            }
            cause = cause.getCause();
        }
        return WopSdkException.Phase.SENT;
    }
}
