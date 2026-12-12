package com.wanlianyida.wop.config;

import com.wanlianyida.wop.WopError;

import java.net.URI;
import java.net.URISyntaxException;

/** §7.7 path 语法与网关 URL 校验（K20/K23）。 */
public final class ConfigUrlUtils {

    private ConfigUrlUtils() {
    }

    /** K20：HTTPS 绝对 URL（回环主机允许 http），拒绝 query/fragment，加载时 trim 尾部 /。 */
    public static String validateGatewayUrl(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw WopError.configuration(fieldName + " 不是合法 URL: " + value);
        }
        String trimmed = value.trim();
        URI parsed;
        try {
            parsed = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw WopError.configuration(fieldName + " 不是合法 URL: " + trimmed, e);
        }
        String scheme = parsed.getScheme() == null ? "" : parsed.getScheme().toLowerCase(java.util.Locale.ROOT);
        String host = parsed.getHost();
        boolean plainLoopback = "http".equals(scheme) && isLoopbackHost(host);
        if (!"https".equals(scheme) && !plainLoopback) {
            throw WopError.configuration(
                    fieldName + " 须为 HTTPS 绝对 URL（仅 localhost / 127.0.0.1 / [::1] 允许 http）: " + trimmed);
        }
        if (parsed.getQuery() != null || parsed.getFragment() != null) {
            throw WopError.configuration(fieldName + " 不得含 query 或 fragment: " + trimmed);
        }
        if (parsed.getUserInfo() != null && !parsed.getUserInfo().isEmpty()) {
            throw WopError.configuration(fieldName + " 不得含 user-info: " + trimmed);
        }
        if (parsed.getHost() == null) {
            throw WopError.configuration(fieldName + " 不是合法 URL: " + trimmed);
        }
        StringBuilder normalized = new StringBuilder(scheme).append("://");
        normalized.append(parsed.getHost().toLowerCase(java.util.Locale.ROOT));
        if (parsed.getPort() > 0) {
            normalized.append(':').append(parsed.getPort());
        }
        normalized.append(parsed.getPath());
        String result = normalized.toString();
        if (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 回环判据：{@code http} 明文唯一的放行条件。
     * <p>
     * 只认 {@code localhost}、{@code 127.0.0.1}、{@code [::1]} 三个规范写法。按字面量比对而非
     * 解析地址：不做 DNS（放行与否若取决于域名解析结果，安全边界就随运行环境漂移），也不吃
     * {@code 127.1}、{@code 127.0.0.2}、八进制等变体——放行面越小，越不会把生产流量误导向明文。
     * 等价写法（{@code [0:0:0:0:0:0:0:1]} 等）由调用方按标准形态书写，各 SDK 归一化行为一致。
     */
    private static boolean isLoopbackHost(String host) {
        if (host == null) {
            return false;
        }
        String bare = host.replace("[", "").replace("]", "");
        return "localhost".equalsIgnoreCase(bare) || "127.0.0.1".equals(bare) || "::1".equals(bare);
    }

    /** §7.7 API path 语法校验。 */
    public static void validateApiPath(String path) {
        if (path == null || path.trim().isEmpty()) {
            throw WopError.configuration("请求路径为空");
        }
        if (!path.startsWith("/")) {
            throw WopError.configuration("path 须以 / 开头: " + path);
        }
        if (path.startsWith("//")) {
            throw WopError.configuration("path 不得 // 开头: " + path);
        }
        if (path.indexOf('?') >= 0 || path.indexOf('#') >= 0) {
            throw WopError.configuration("path 不得含 query 或 fragment: " + path);
        }
    }

    /** §7.7 字符串拼接 serverRoot + path（K23）。 */
    public static String joinUrl(String serverRoot, String path) {
        validateApiPath(path);
        String root = serverRoot.endsWith("/") ? serverRoot.substring(0, serverRoot.length() - 1) : serverRoot;
        return root + '/' + path.substring(1);
    }
}
