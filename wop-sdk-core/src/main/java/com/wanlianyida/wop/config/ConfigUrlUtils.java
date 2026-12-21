package com.wanlianyida.wop.config;

import com.wanlianyida.wop.WopError;

import java.net.URI;
import java.net.URISyntaxException;

/** §7.7 path 语法与网关 URL 校验（K20/K23）。 */
public final class ConfigUrlUtils {

    private ConfigUrlUtils() {
    }

    /** K20：HTTPS 绝对 URL，拒绝 query/fragment，加载时 trim 尾部 /；原串含 @ 可能夹带凭据，解析不出 host 时不回显。 */
    public static String validateGatewayUrl(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw WopError.configuration(fieldName + " 不是合法 URL: " + value);
        }
        String trimmed = value.trim();
        String plainEcho = trimmed.indexOf('@') < 0 ? ": " + trimmed : "";
        URI parsed;
        String userInfo;
        try {
            parsed = new URI(trimmed);
            String authority = parsed.getRawAuthority();
            int at = authority == null ? -1 : authority.lastIndexOf('@');
            userInfo = at < 0 ? null : authority.substring(0, at);
            boolean notHttps = parsed.getScheme() == null || !"https".equalsIgnoreCase(parsed.getScheme());
            boolean hasQueryOrFragment = parsed.getQuery() != null || parsed.getFragment() != null;
            if (notHttps || hasQueryOrFragment) {
                String echo = plainEcho;
                if (parsed.getHost() != null) {
                    if (userInfo == null) {
                        echo = ": " + trimmed;
                    } else {
                        String scheme = parsed.getScheme();
                        echo = ": " + (scheme == null ? "//" : scheme + "://")
                                + authority.substring(at + 1)
                                + parsed.getRawPath()
                                + (parsed.getRawQuery() == null ? "" : "?" + parsed.getRawQuery())
                                + (parsed.getRawFragment() == null ? "" : "#" + parsed.getRawFragment());
                    }
                }
                throw WopError.configuration(fieldName
                        + (notHttps ? " 须为 HTTPS 绝对 URL" : " 不得含 query 或 fragment") + echo);
            }
        } catch (URISyntaxException e) {
            throw WopError.configuration(fieldName + " 不是合法 URL" + plainEcho);
        }
        if (userInfo != null && !userInfo.isEmpty()) {
            String host = parsed.getHost();
            throw WopError.configuration(fieldName + " 不得含 user-info"
                    + (host == null ? "" : ": " + host));
        }
        if (parsed.getHost() == null) {
            throw WopError.configuration(fieldName + " 不是合法 URL" + plainEcho);
        }
        StringBuilder normalized = new StringBuilder("https://");
        normalized.append(parsed.getHost().toLowerCase(java.util.Locale.ROOT));
        // 显式默认端口（https:443）与省略等价，归一为省略形式（URI 无 getDefaultPort）
        if (parsed.getPort() > 0 && parsed.getPort() != 443) {
            normalized.append(':').append(parsed.getPort());
        }
        normalized.append(parsed.getRawPath());
        String result = normalized.toString();
        if (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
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
