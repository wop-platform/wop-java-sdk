package com.wanlianyida.wop;

import com.wanlianyida.wop.crypto.TestVectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BodyEncoder SPI 发现三态（镜像 {@link TransportFactory} 的发现契约）：恰一即用、
 * 零/多 fail-fast、注册项损坏包装为 {@link WopError}（category=configuration）；以及 WopClient 的
 * 惰性发现路径（Builder 未注入编码器时按 TCCL 发现并缓存）。
 * <p>
 * core 测试 classpath 经 META-INF/services 恰注册一个测试编码器（{@link TestBodyEncoder}）
 * 构造「恰一」态；「零」态用 parent=null 的隔离 URLClassLoader；「多」态与损坏态用
 * 临时 services 目录叠加测试 classpath（同名注册由 ServiceLoader 去重）。
 */
class BodyEncoderDiscoveryTest {

    private static final String RSA_PRIV = TestVectors.keys("rsa3072").path("privatePkcs8B64").asText();
    private static final String RSA_PUB = TestVectors.keys("rsa3072").path("publicSpkiB64").asText();
    private static final String PATH = "/gateway/order/create";

    @Test
    void singleEncoderIsUsedDirectly() throws Exception {
        BodyEncoder encoder = BodyEncoder.discover(BodyEncoderDiscoveryTest.class.getClassLoader());
        assertInstanceOf(TestBodyEncoder.class, encoder);
        assertArrayEquals("{\"a\":1}".getBytes(StandardCharsets.UTF_8),
                encoder.encode(Collections.singletonMap("a", 1)));
    }

    @Test
    void noArgDiscoverUsesContextClassLoader() {
        assertInstanceOf(TestBodyEncoder.class, BodyEncoder.discover());
    }

    @Test
    void nullContextClassLoaderFallsBackToOwnLoader() {
        Thread current = Thread.currentThread();
        ClassLoader original = current.getContextClassLoader();
        current.setContextClassLoader(null);
        try {
            assertInstanceOf(TestBodyEncoder.class, BodyEncoder.discover());
        } finally {
            current.setContextClassLoader(original);
        }
    }

    @Test
    void zeroEncodersInContextLoaderFallsBackToOwnLoader() throws IOException {
        Thread current = Thread.currentThread();
        ClassLoader original = current.getContextClassLoader();
        try (URLClassLoader isolated = isolatedCoreOnly()) {
            current.setContextClassLoader(isolated);
            // TCCL 零态 → 回退本类 loader（测试 classpath 恰一个注册）→ 取到测试编码器
            assertInstanceOf(TestBodyEncoder.class, BodyEncoder.discover());
        } finally {
            current.setContextClassLoader(original);
        }
    }

    @Test
    void zeroEncodersFailFastWithLookupHint() throws IOException {
        try (URLClassLoader isolated = isolatedCoreOnly()) {
            WopError ex = assertThrows(WopError.class, () -> BodyEncoder.discover(isolated));
            assertEquals(WopError.Category.configuration, ex.category());
            assertTrue(ex.getMessage().startsWith("classpath 未发现 BodyEncoder"), ex.getMessage());
            assertTrue(ex.getMessage().contains("wop-sdk-jackson"), ex.getMessage());
            assertTrue(ex.getMessage().contains("META-INF/services/com.wanlianyida.wop.BodyEncoder"),
                    ex.getMessage());
        }
    }

    @Test
    void multipleEncodersFailFastListingClasses(@TempDir Path tempDir) throws IOException {
        writeServices(tempDir, TestBodyEncoder.class.getName() + "\n" + TestOtherBodyEncoder.class.getName());
        try (URLClassLoader loader = overlay(tempDir)) {
            WopError ex = assertThrows(WopError.class, () -> BodyEncoder.discover(loader));
            assertEquals(WopError.Category.configuration, ex.category());
            assertTrue(ex.getMessage().contains("多个 BodyEncoder"), ex.getMessage());
            assertTrue(ex.getMessage().contains("bodyEncoder"), ex.getMessage());
        }
    }

    @Test
    void ambiguousContextLoaderErrorIsNotMaskedByFallback(@TempDir Path tempDir) throws IOException {
        writeServices(tempDir, TestBodyEncoder.class.getName() + "\n" + TestOtherBodyEncoder.class.getName());
        Thread current = Thread.currentThread();
        ClassLoader original = current.getContextClassLoader();
        try (URLClassLoader loader = overlay(tempDir)) {
            current.setContextClassLoader(loader);
            // 多实现是配置错误，必须原样上抛，不被零态回退逻辑掩盖
            WopError ex = assertThrows(WopError.class, BodyEncoder::discover);
            assertEquals(WopError.Category.configuration, ex.category());
            assertTrue(ex.getMessage().contains("多个 BodyEncoder"), ex.getMessage());
        } finally {
            current.setContextClassLoader(original);
        }
    }

    @Test
    void brokenRegistrationIsWrapped(@TempDir Path tempDir) throws IOException {
        writeServices(tempDir, "com.wanlianyida.wop.NoSuchEncoder");
        try (URLClassLoader loader = overlay(tempDir)) {
            WopError ex = assertThrows(WopError.class, () -> BodyEncoder.discover(loader));
            assertEquals(WopError.Category.configuration, ex.category());
            assertTrue(ex.getMessage().contains("BodyEncoder SPI 注册项加载失败"), ex.getMessage());
            assertNotNull(ex.getCause(), "注册项异常必须保留为原因");
        }
    }

    @Test
    void missingProviderDependencyIsNamedInMessage(@TempDir Path tempDir) throws IOException {
        writeServices(tempDir, MissingDependencyBodyEncoder.class.getName());
        try (URLClassLoader loader = overlay(tempDir)) {
            WopError ex = assertThrows(WopError.class, () -> BodyEncoder.discover(loader));
            assertEquals(WopError.Category.configuration, ex.category());
            assertTrue(ex.getMessage().contains("BodyEncoder SPI 注册项加载失败"), ex.getMessage());
            assertTrue(ex.getMessage().contains("NoClassDefFoundError"), ex.getMessage());
            assertTrue(ex.getMessage().contains("com/fasterxml/jackson/databind/ObjectMapper"),
                    ex.getMessage());
            assertTrue(ex.getMessage().contains("jackson-databind"), ex.getMessage());
            assertNotNull(ex.getCause(), "底层异常必须保留为原因");
        }
    }

    @Test
    void clientDiscoversEncoderLazilyAndReusesIt() {
        WopClient client = clientWithoutEncoder();
        byte[] first = client.buildRequest("POST", PATH, Collections.singletonMap("a", 1),
                SecurityLevel.L0).wireBody();
        byte[] second = client.buildRequest("POST", PATH, Collections.singletonMap("a", 1),
                SecurityLevel.L0).wireBody();

        assertArrayEquals("{\"a\":1}".getBytes(StandardCharsets.UTF_8), first);
        assertArrayEquals(first, second);
    }

    private static WopClient clientWithoutEncoder() {
        return WopClient.builder()
                .appKey("app_001")
                .suite("WOP-RSA3072-SHA256")
                .merchantPrivateKey(RSA_PRIV)
                .platformPublicKey(RSA_PUB)
                .expiredSeconds(1800)
                .build();
    }

    private static URLClassLoader isolatedCoreOnly() {
        URL coreClasses = BodyEncoder.class.getProtectionDomain().getCodeSource().getLocation();
        return new URLClassLoader(new URL[]{coreClasses}, null);
    }

    private static URLClassLoader overlay(Path tempDir) throws IOException {
        return new URLClassLoader(new URL[]{tempDir.toUri().toURL()},
                BodyEncoderDiscoveryTest.class.getClassLoader());
    }

    private static void writeServices(Path dir, String content) throws IOException {
        Path services = dir.resolve("META-INF/services");
        Files.createDirectories(services);
        Files.write(services.resolve(BodyEncoder.class.getName()), content.getBytes(StandardCharsets.UTF_8));
    }
}
