package com.wanlianyida.wop.unirest;

import com.wanlianyida.wop.FailoverTransport;
import com.wanlianyida.wop.RequestDraft;
import com.wanlianyida.wop.WopSdkException;
import com.wanlianyida.wop.config.HttpClientSettings;
import com.wanlianyida.wop.config.WopRequestContext;
import com.wanlianyida.wop.config.WopSdkConfig;
import kong.unirest.core.Client;
import kong.unirest.core.Config;
import kong.unirest.core.HttpRequest;
import kong.unirest.core.UnirestException;
import kong.unirest.core.UnirestInstance;
import org.junit.jupiter.api.Test;
import java.net.SocketTimeoutException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * §7.3 failover × Unirest 适配器（伪 Client，无网络）：JDK 连接超时切备用网关，
 * 普通超时不切；阶段打标贯穿 {@link FailoverTransport} 判定。
 */
class UnirestFailoverSwitchTest {
    private static final String PRIMARY = "https://primary.example.com/gw";
    private static final String BACKUP = "https://backup.example.com/gw";

    private static WopRequestContext context() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(3072);
            KeyPair pair = kpg.generateKeyPair();
            WopSdkConfig cfg = new WopSdkConfig.Builder()
                    .appKey("app_001")
                    .suite("WOP-RSA3072-SHA256")
                    .merchantPrivateKey(Base64.getEncoder().encodeToString(
                            pair.getPrivate().getEncoded()))
                    .platformPublicKey(Base64.getEncoder().encodeToString(
                            pair.getPublic().getEncoded()))
                    .serverRoot(PRIMARY)
                    .backupServerRoots(BACKUP)
                    .expiredSeconds(1800L)
                    .httpClient(new HttpClientSettings(10_000, 30_000, 3))
                    .build();
            return WopRequestContext.resolve(cfg, com.wanlianyida.wop.WopRequestOptions.none());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 伪 Client：primary 抛 primaryFailure，backup 抛 backupFailure，记录每次请求 URL。 */
    private static UnirestTransport transport(Throwable primaryFailure, Throwable backupFailure,
                                              List<String> urls, AtomicInteger requests) {
        Client fakeClient = (Client) java.lang.reflect.Proxy.newProxyInstance(
                Client.class.getClassLoader(), new Class<?>[]{Client.class},
                (proxy, method, args) -> {
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    if ("toString".equals(method.getName())) {
                        return "fakeClient";
                    }
                    if ("getClient".equals(method.getName())) {
                        return null;
                    }
                    if ("request".equals(method.getName()) && method.getParameterCount() == 3) {
                        requests.incrementAndGet();
                        String url = ((HttpRequest) args[0]).getUrl();
                        urls.add(url);
                        throw url.contains("primary")
                                ? new UnirestException(primaryFailure)
                                : new UnirestException(backupFailure);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return new UnirestTransport(null, new UnirestInstance(new Config().httpClient(fakeClient)));
    }

    private static RequestDraft draft() {
        return new RequestDraft("POST", "/p", new LinkedHashMap<String, String>(), null);
    }

    @Test
    void jdkConnectTimeoutSwitchesToBackup() {
        List<String> urls = new ArrayList<>();
        AtomicInteger requests = new AtomicInteger();
        UnirestTransport transport = transport(
                new java.net.http.HttpConnectTimeoutException("connect timed out"),
                new SocketTimeoutException("Read timed out"), urls, requests);
        WopRequestContext ctx = context();
        WopSdkException ex = assertThrows(WopSdkException.class,
                () -> new FailoverTransport(transport, ctx).send(draft(), ctx.toTransportCall()));
        assertEquals(2, requests.get(), "连接超时后须切备用网关");
        assertTrue(urls.get(0).startsWith("https://primary.example.com"), urls.get(0));
        assertTrue(urls.get(1).startsWith("https://backup.example.com"), urls.get(1));
        assertEquals(WopSdkException.Phase.SENT, ex.phase());
    }

    @Test
    void plainHttpTimeoutDoesNotSwitch() {
        List<String> urls = new ArrayList<>();
        AtomicInteger requests = new AtomicInteger();
        UnirestTransport transport = transport(
                new java.net.http.HttpTimeoutException("request timed out"),
                new SocketTimeoutException("Read timed out"), urls, requests);
        WopRequestContext ctx = context();
        WopSdkException ex = assertThrows(WopSdkException.class,
                () -> new FailoverTransport(transport, ctx).send(draft(), ctx.toTransportCall()));
        assertEquals(1, requests.get(), "读/请求超时不切备用");
        assertTrue(urls.get(0).startsWith("https://primary.example.com"), urls.get(0));
        assertEquals(WopSdkException.Phase.SENT, ex.phase());
    }
}
