package com.wanlianyida.wop.config;

import com.wanlianyida.wop.WopError;

import java.net.URI;
import java.net.URISyntaxException;

/** §7.7 path 语法与网关 URL 校验（K20/K23）。 */
public final class ConfigUrlUtils {

    private ConfigUrlUtils() {
    }

    /** K20：HTTPS 绝对 URL，拒绝 query/fragment，加载时 trim 尾部 /。 */
    public static String validateGatewayUrl(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw WopError.configuration(fieldName + " 不是合法 URL");
        }
        String trimmed = value.trim();
        URI parsed;
        try {
            parsed = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw WopError.configuration(fieldName + " 不是合法 URL", e);
        }
        if (parsed.getScheme() == null || !"https".equalsIgnoreCase(parsed.getScheme())) {
            throw WopError.configuration(fieldName + " 须为 HTTPS 绝对 URL"
                    + echoWithoutUserInfo(parsed, trimmed));
        }
        if (parsed.getQuery() != null || parsed.getFragment() != null) {
            throw WopError.configuration(fieldName + " 不得含 query 或 fragment"
                    + echoWithoutUserInfo(parsed, trimmed));
        }
        String rawUserInfo = rawUserInfo(parsed);
        if (rawUserInfo != null && !rawUserInfo.isEmpty()) {
            String host = parsed.getHost();
            throw WopError.configuration(fieldName + " 不得含 user-info"
                    + (host == null || host.isEmpty() ? "" : ": " + host));
        }
        if (parsed.getHost() == null) {
            throw WopError.configuration(fieldName + " 不是合法 URL");
        }
        StringBuilder normalized = new StringBuilder("https://");
        normalized.append(parsed.getHost().toLowerCase(java.util.Locale.ROOT));
        // 显式默认端口（https:443）与省略等价，归一为省略形式（URI 无 getDefaultPort）
        if (parsed.getPort() > 0 && parsed.getPort() != 443) {
            normalized.append(':').append(parsed.getPort());
        }
        normalized.append(parsed.getPath());
        String result = normalized.toString();
        if (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String echoWithoutUserInfo(URI parsed, String trimmed) {
        if (rawUserInfo(parsed) == null) {
            return ": " + trimmed;
        }
        if (parsed.getHost() == null || parsed.getHost().isEmpty()) {
            return "";
        }
        try {
            URI stripped = new URI(parsed.getScheme(), null, parsed.getHost(), parsed.getPort(),
                    parsed.getPath(), parsed.getQuery(), parsed.getFragment());
            return ": " + stripped;
        } catch (URISyntaxException e) {
            return "";
        }
    }

    private static String rawUserInfo(URI parsed) {
        String authority = parsed.getRawAuthority();
        if (authority == null) {
            return null;
        }
        int at = authority.lastIndexOf('@');
        return at < 0 ? null : authority.substring(0, at);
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
