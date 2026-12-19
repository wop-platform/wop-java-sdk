package com.wanlianyida.wop.config;

import com.wanlianyida.wop.RequestDraft;
import com.wanlianyida.wop.SecurityLevel;
import com.wanlianyida.wop.Transport;
import com.wanlianyida.wop.TransportResponse;
import com.wanlianyida.wop.WopClient;
import com.wanlianyida.wop.WopError;
import com.wanlianyida.wop.WopRequestOptions;
import com.wanlianyida.wop.crypto.TestVectors;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewayUrlCredentialEchoTest {

    private static final String SUITE = "WOP-RSA3072-SHA256";
    private static final String RSA_PRIV = TestVectors.keys("rsa3072").path("privatePkcs8B64").asText();
    private static final String RSA_PUB = TestVectors.keys("rsa3072").path("publicSpkiB64").asText();
    private static final String PRIMARY = "https://gw.example.com/gateway";
    private static final String BACKUP = "https://b.example.com/gateway";
    private static final String USER = "cred-user";
    private static final String PASSWORD = "cred-pass";

    private static final String[] CREDENTIAL_BEARING_MALFORMED = {
            "https:/" + USER + ":" + PASSWORD + "@host",
            "https:///" + USER + ":" + PASSWORD + "@host",
            "https:/:" + PASSWORD + "@gateway",
            "https:/" + USER + ":" + PASSWORD + "@gateway?x=1",
            "http:/" + USER + ":" + PASSWORD + "@host",
            "http:" + USER + ":" + PASSWORD + "@host",
            "HTTP:/" + USER + ":" + PASSWORD + "@gateway?x=1",
            "/" + USER + ":" + PASSWORD + "@host",
            "https://" + USER + ":" + PASSWORD + "@gw.example.com:abc/gateway",
            "https://" + USER + ":" + PASSWORD + "@",
            "https://" + USER + "@",
            "https://" + USER + ":" + PASSWORD + "@:8443",
            "https://" + USER + ":" + PASSWORD + "@gw_example.com/gateway",
    };

    private static WopClient.Builder clientBuilder() {
        return WopClient.builder().appKey("app_001").suite(SUITE)
                .merchantPrivateKey(RSA_PRIV).platformPublicKey(RSA_PUB);
    }

    private static String configJson(String serverRoot, String backupServerRootsJson) {
        return "{\"appKey\":\"app_001\",\"suite\":\"" + SUITE + "\",\"merchantPrivateKey\":\"" + RSA_PRIV
                + "\",\"platformPublicKey\":\"" + RSA_PUB + "\",\"serverRoot\":\"" + serverRoot + "\","
                + "\"backupServerRoots\":[" + backupServerRootsJson + "]}";
    }

    private static String rejectionMessage(String url, String fieldName) {
        return assertThrows(WopError.class,
                () -> ConfigUrlUtils.validateGatewayUrl(url, fieldName)).getMessage();
    }

    private static void assertCredentialFree(String url, String fieldName, WopError e) {
        assertEquals(rejectionMessage(url, fieldName), e.getMessage(), url);
        assertFalse(e.getMessage().contains(USER), e.getMessage());
        assertFalse(e.getMessage().contains(PASSWORD), e.getMessage());
    }

    @Test
    void configBuilderRejectsCredentialBearingMalformedUrl() {
        for (String url : CREDENTIAL_BEARING_MALFORMED) {
            WopError e = assertThrows(WopError.class, () -> new WopSdkConfig.Builder()
                    .appKey("app_001").suite(SUITE).merchantPrivateKey(RSA_PRIV).platformPublicKey(RSA_PUB)
                    .serverRoot(url).build(), url);
            assertCredentialFree(url, "serverRoot", e);
        }
    }

    @Test
    void clientBuilderRejectsCredentialBearingMalformedUrl() {
        for (String url : CREDENTIAL_BEARING_MALFORMED) {
            WopError e = assertThrows(WopError.class, () -> clientBuilder().serverRoot(url).build(), url);
            assertCredentialFree(url, "serverRoot", e);
        }
    }

    @Test
    void clientBuilderRejectsCredentialBearingMalformedBackupUrl() {
        for (String url : CREDENTIAL_BEARING_MALFORMED) {
            WopError e = assertThrows(WopError.class,
                    () -> clientBuilder().serverRoot(PRIMARY).backupServerRoots(url).build(), url);
            assertCredentialFree(url, "backupServerRoots[0]", e);
        }
    }

    @Test
    void jsonLoadingRejectsCredentialBearingMalformedUrl() {
        for (String url : CREDENTIAL_BEARING_MALFORMED) {
            String single = assertThrows(WopError.class,
                    () -> ConfigJsonParser.parse(configJson(url, "")), url).getMessage();
            assertEquals(rejectionMessage(url, "serverRoot"), single, url);
            String second = assertThrows(WopError.class,
                    () -> ConfigJsonParser.parse(configJson(PRIMARY, "\"" + BACKUP + "\",\"" + url + "\"")), url)
                    .getMessage();
            assertEquals(rejectionMessage(url, "backupServerRoots[1]"), second, url);
            assertFalse(single.contains(USER) || single.contains(PASSWORD), single);
            assertFalse(second.contains(USER) || second.contains(PASSWORD), second);
        }
    }

    @Test
    void requestOverrideRejectsCredentialBearingMalformedUrlWithoutDelivery() {
        AtomicInteger deliveries = new AtomicInteger();
        WopClient client = clientBuilder().serverRoot(PRIMARY).transport(draft -> {
            deliveries.incrementAndGet();
            return new TransportResponse(200, Collections.emptyMap(), new byte[0]);
        }).build();
        for (String url : CREDENTIAL_BEARING_MALFORMED) {
            WopRequestOptions options = WopRequestOptions.builder().serverRoot(url).build();
            WopError built = assertThrows(WopError.class, () -> client.buildRequest(
                    "POST", "/gateway/probe", new byte[0], SecurityLevel.L0, options), url);
            assertCredentialFree(url, "serverRoot", built);
            WopError executed = assertThrows(WopError.class, () -> client.execute(
                    "POST", "/gateway/probe", new byte[0], SecurityLevel.L0, options), url);
            assertEquals(built.getMessage(), executed.getMessage());
            assertEquals(0, deliveries.get(), url);
        }
        client.execute("POST", "/gateway/probe", new byte[0], SecurityLevel.L0,
                WopRequestOptions.builder().serverRoot(BACKUP).build());
        assertEquals(1, deliveries.get());
    }
}
