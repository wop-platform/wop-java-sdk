package com.wanlianyida.wop.config;

import com.wanlianyida.wop.WopError;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ConfigUrlUtils 校验消息、URL 归一化与路径拼接。 */
class ConfigUrlUtilsEdgeTest {

    private static WopError urlError(String value, String fieldName) {
        return assertThrows(WopError.class,
                () -> ConfigUrlUtils.validateGatewayUrl(value, fieldName));
    }

    private static WopError pathError(String path) {
        return assertThrows(WopError.class, () -> ConfigUrlUtils.validateApiPath(path));
    }

    @Test
    void gatewayUrlValidationMessages() {
        assertTrue(urlError(null, "serverRoot").getMessage().contains("serverRoot 不是合法 URL: null"));
        assertTrue(urlError("   ", "serverRoot").getMessage().contains("serverRoot 不是合法 URL"));
        assertTrue(urlError("not a url", "serverRoot").getMessage().contains("serverRoot 不是合法 URL"));
        assertTrue(urlError("https://", "serverRoot").getMessage().contains("serverRoot 不是合法 URL"));
        assertTrue(urlError("http://gw.example.com/gateway", "serverRoot").getMessage()
                .contains("serverRoot 须为 HTTPS 绝对 URL"));
        assertTrue(urlError("/gateway", "serverRoot").getMessage()
                .contains("serverRoot 须为 HTTPS 绝对 URL"));
        assertTrue(urlError("https://gw.example.com/gateway?q=1", "backupServerRoots[0]").getMessage()
                .contains("backupServerRoots[0] 不得含 query 或 fragment"));
        assertTrue(urlError("https://gw.example.com/gateway#f", "serverRoot").getMessage()
                .contains("serverRoot 不得含 query 或 fragment"));
        WopError userInfo = urlError("https://user:pw@gw.example.com:8443/gateway", "serverRoot");
        assertEquals("serverRoot 不得含 user-info: gw.example.com", userInfo.getMessage());
        assertFalse(userInfo.getMessage().contains("user:pw"), userInfo.getMessage());
        assertFalse(userInfo.getMessage().contains("pw"), userInfo.getMessage());
        assertEquals("backupServerRoots[0] 不得含 user-info: b.example.com",
                urlError("https://user:pw@b.example.com/gateway", "backupServerRoots[0]").getMessage());
        assertEquals("serverRoot 不得含 user-info", urlError("https://user:pw@", "serverRoot").getMessage());
        assertEquals("serverRoot 不得含 user-info: gw.example.com",
                urlError("https://:@gw.example.com/gateway", "serverRoot").getMessage());
        // 空 authority（host 为 null）→ 不是合法 URL
        assertTrue(urlError("https:///x", "serverRoot").getMessage().contains("serverRoot 不是合法 URL"));
        WopError httpUserInfo = urlError("http://user:pw@gw.example.com", "serverRoot");
        assertEquals("serverRoot 须为 HTTPS 绝对 URL: http://gw.example.com", httpUserInfo.getMessage());
        assertFalse(httpUserInfo.getMessage().contains("user:pw"), httpUserInfo.getMessage());
        WopError queryUserInfo = urlError("https://user:pw@gw.example.com?x=1", "serverRoot");
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com?x=1",
                queryUserInfo.getMessage());
        assertFalse(queryUserInfo.getMessage().contains("user:pw"), queryUserInfo.getMessage());
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com:8443/path?q=1#f",
                urlError("https://user:pw@gw.example.com:8443/path?q=1#f", "serverRoot").getMessage());
        assertEquals("serverRoot 须为 HTTPS 绝对 URL", urlError("http:/user:pw@gw.example.com", "serverRoot").getMessage());
        WopError unparseable = urlError("https://user:pw@gw example.com", "serverRoot");
        assertEquals("serverRoot 不是合法 URL", unparseable.getMessage());
        assertFalse(unparseable.getMessage().contains("user:pw"), unparseable.getMessage());
        assertEquals("serverRoot 须为 HTTPS 绝对 URL: http://gw.example.com/%41",
                urlError("http://gw.example.com/%41", "serverRoot").getMessage());
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com/gateway?q=1",
                urlError("https://@gw.example.com/gateway?q=1", "serverRoot").getMessage());
        assertEquals("serverRoot 不是合法 URL", urlError("https:user:pw@gw.example.com", "serverRoot").getMessage());
    }

    @Test
    void gatewayUrlWithoutAtSignEchoesOriginalAddress() {
        String[][] cases = {
                {"gw.example.com/gateway", "serverRoot 须为 HTTPS 绝对 URL: gw.example.com/gateway"},
                {"http:///x", "serverRoot 须为 HTTPS 绝对 URL: http:///x"},
                {"foo://", "serverRoot 不是合法 URL: foo://"},
                {"https://", "serverRoot 不是合法 URL: https://"},
                {"https:///gateway", "serverRoot 不是合法 URL: https:///gateway"},
                {"https://gw.example.com:abc/gateway", "serverRoot 不是合法 URL: https://gw.example.com:abc/gateway"},
                {"https://gw example.com/gateway", "serverRoot 不是合法 URL: https://gw example.com/gateway"},
                {"https://[::1/gateway", "serverRoot 不是合法 URL: https://[::1/gateway"},
                {"https://gw.example.com/pa th", "serverRoot 不是合法 URL: https://gw.example.com/pa th"},
        };
        for (String[] c : cases) {
            assertEquals(c[1], urlError(c[0], "serverRoot").getMessage(), c[0]);
        }
    }

    @Test
    void gatewayUrlWithAtSignReportsCategoryWithoutCredentials() {
        String[][] cases = {
                {"https:/user:pw@host", "serverRoot 不是合法 URL"},
                {"https:///user:pw@host", "serverRoot 不是合法 URL"},
                {"https:/:pw@gateway", "serverRoot 不是合法 URL"},
                {"https://@", "serverRoot 不是合法 URL"},
                {"https:/u:p@gateway?x=1", "serverRoot 不得含 query 或 fragment"},
                {"http:/user:pw@host", "serverRoot 须为 HTTPS 绝对 URL"},
                {"http:user:pw@host", "serverRoot 须为 HTTPS 绝对 URL"},
                {"HTTP:/u:p@gateway?x=1", "serverRoot 须为 HTTPS 绝对 URL"},
                {"/user:pw@host", "serverRoot 须为 HTTPS 绝对 URL"},
                {"@gw.example.com/gateway", "serverRoot 须为 HTTPS 绝对 URL"},
                {"http://u:p@?x=1", "serverRoot 须为 HTTPS 绝对 URL"},
                {"https://u:p@", "serverRoot 不得含 user-info"},
                {"https://user@", "serverRoot 不得含 user-info"},
                {"https://user:pw@gw_example.com/gateway", "serverRoot 不得含 user-info"},
                {"https://user:pw@gw.example.com:abc/gateway", "serverRoot 不得含 user-info"},
                {"https://user:pw@gw example.com", "serverRoot 不是合法 URL"},
                {"https://gw.example.com\\@evil.example.com/gateway", "serverRoot 不是合法 URL"},
        };
        for (String[] c : cases) {
            assertEquals(c[1], urlError(c[0], "serverRoot").getMessage(), c[0]);
        }
    }

    @Test
    void gatewayUrlNormalization() {
        assertEquals("https://gw.example.com/gateway",
                ConfigUrlUtils.validateGatewayUrl("HTTPS://GW.Example.COM/gateway", "serverRoot"));
        assertEquals("https://gw.example.com:8443/gateway",
                ConfigUrlUtils.validateGatewayUrl("https://gw.example.com:8443/gateway", "serverRoot"));
        assertEquals("https://gw.example.com",
                ConfigUrlUtils.validateGatewayUrl("https://gw.example.com", "serverRoot"));
        assertEquals("https://gw.example.com",
                ConfigUrlUtils.validateGatewayUrl("https://gw.example.com/", "serverRoot"));
        // 显式默认端口与省略等价：归一为省略形式（候选去重据此判定同一台网关）
        assertEquals("https://gw.example.com/gateway",
                ConfigUrlUtils.validateGatewayUrl("https://gw.example.com:443/gateway", "serverRoot"));
        // 空 user-info（"@" 存在但无凭证）→ 不视为携带凭证，正常归一化
        assertEquals("https://gw.example.com/gateway",
                ConfigUrlUtils.validateGatewayUrl("https://@gw.example.com/gateway", "serverRoot"));
    }

    @Test
    void gatewayUrlPreservesPercentEncodedPath() {
        assertEquals("https://h/a%2Fb", ConfigUrlUtils.validateGatewayUrl("https://h/a%2Fb", "serverRoot"));
        assertEquals("https://h/a%3Fb", ConfigUrlUtils.validateGatewayUrl("https://h/a%3Fb", "serverRoot"));
        assertEquals("https://host.com/Base%20Path",
                ConfigUrlUtils.validateGatewayUrl("https://Host.COM/Base%20Path", "serverRoot"));
        assertEquals("https://h/%E4%B8%AD", ConfigUrlUtils.validateGatewayUrl("https://h/%E4%B8%AD", "serverRoot"));
        assertEquals("https://h/%2a", ConfigUrlUtils.validateGatewayUrl("https://h/%2a", "serverRoot"));
        assertEquals("https://h/base", ConfigUrlUtils.validateGatewayUrl("https://h/base/", "serverRoot"));
        assertEquals("https://h/base%2F", ConfigUrlUtils.validateGatewayUrl("https://h/base%2F", "serverRoot"));
        assertEquals("https://h/%2F", ConfigUrlUtils.validateGatewayUrl("https://h/%2F", "serverRoot"));
        assertTrue(urlError("https://h/a%2Fb?x=1", "serverRoot").getMessage()
                .contains("serverRoot 不得含 query 或 fragment"));
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com/a%2Fb?x=1",
                urlError("https://user:pw@gw.example.com/a%2Fb?x=1", "serverRoot").getMessage());
        assertEquals("serverRoot 须为 HTTPS 绝对 URL: http://gw.example.com/%41",
                urlError("http://user:pw@gw.example.com/%41", "serverRoot").getMessage());
        assertEquals("serverRoot 须为 HTTPS 绝对 URL: //gw.example.com/a%2Fb?x=1",
                urlError("//user:pw@gw.example.com/a%2Fb?x=1", "serverRoot").getMessage());
        assertEquals("serverRoot 不得含 query 或 fragment: https://[::1]:8443/a%2Fb?x=1",
                urlError("https://user:pw@[::1]:8443/a%2Fb?x=1", "serverRoot").getMessage());
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com/x?q=1",
                urlError("https://user%40pw@gw.example.com/x?q=1", "serverRoot").getMessage());
        assertEquals("serverRoot 不得含 query 或 fragment: https://gw.example.com/path?",
                urlError("https://user:pw@gw.example.com/path?", "serverRoot").getMessage());
    }

    @Test
    void apiPathValidationMessages() {
        assertTrue(pathError(null).getMessage().contains("请求路径为空"));
        assertTrue(pathError("   ").getMessage().contains("请求路径为空"));
        assertTrue(pathError("gateway/x").getMessage().contains("path 须以 / 开头: gateway/x"));
        assertTrue(pathError("//gateway/x").getMessage().contains("path 不得 // 开头: //gateway/x"));
        assertTrue(pathError("/gateway/x?q=1").getMessage().contains("不得含 query 或 fragment"));
        assertTrue(pathError("/gateway/x#f").getMessage().contains("不得含 query 或 fragment"));
    }

    @Test
    void joinUrlComposesRootAndPath() {
        assertEquals("https://gw.example.com/gateway/p",
                ConfigUrlUtils.joinUrl("https://gw.example.com/gateway", "/p"));
        assertEquals("https://gw.example.com/gateway/p",
                ConfigUrlUtils.joinUrl("https://gw.example.com/gateway/", "/p"));
    }
}
