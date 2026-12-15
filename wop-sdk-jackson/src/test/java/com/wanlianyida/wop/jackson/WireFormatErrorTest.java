package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.wanlianyida.wop.CountingClient;
import com.wanlianyida.wop.RequestDraft;
import com.wanlianyida.wop.SecurityLevel;
import com.wanlianyida.wop.Transport;
import com.wanlianyida.wop.TransportCall;
import com.wanlianyida.wop.TransportResponse;
import com.wanlianyida.wop.WopClient;
import com.wanlianyida.wop.WopError;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class WireFormatErrorTest {

    private static final String PATH = "/gateway/order/create";
    private static final AtomicInteger SENDS = new AtomicInteger();
    private static CountingClient counting;
    private static WopClient spied;

    @BeforeAll
    static void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        String privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        String publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        counting = new CountingClient("WOP-RSA2048-SHA256", privateKey, publicKey);
        spied = WopClient.builder()
                .appKey("app_001")
                .suite("WOP-RSA2048-SHA256")
                .merchantPrivateKey(privateKey)
                .platformPublicKey(publicKey)
                .expiredSeconds(1800)
                .serverRoot("https://gateway.example.com")
                .transport(new Transport() {
                    @Override
                    public TransportResponse send(RequestDraft draft) {
                        SENDS.incrementAndGet();
                        return new TransportResponse(200, Collections.emptyMap(), new byte[0]);
                    }

                    @Override
                    public TransportResponse send(RequestDraft draft, TransportCall call) {
                        return send(draft);
                    }

                    @Override
                    public boolean supportsTransportCall() {
                        return true;
                    }
                })
                .build();
    }

    static final class DoubleField {
        public double v;

        DoubleField(double v) {
            this.v = v;
        }
    }

    static final class FloatField {
        public float v;

        FloatField(float v) {
            this.v = v;
        }
    }

    static final class ObjectField {
        public Object v;

        ObjectField(Object v) {
            this.v = v;
        }
    }

    static final class SelfRef {
        public SelfRef self = this;
    }

    static final class Handle implements AutoCloseable {
        public String name = "x";

        @Override
        public void close() {
        }
    }

    interface Named {
        String getName();
    }

    static final class EmptyBean {
    }

    static final class PrivateFields {
        private final String name = "x";
    }

    static final class ErrorVector {
        final String id;
        final Supplier<Object> body;

        ErrorVector(String id, Supplier<Object> body) {
            this.id = id;
            this.body = body;
        }

        @Override
        public String toString() {
            return id;
        }
    }

    static Stream<ErrorVector> errorVectors() {
        return Stream.of(
                new ErrorVector("V12-map-double-NaN", () -> Collections.singletonMap("v", Double.NaN)),
                new ErrorVector("V12-map-double-PositiveInfinity",
                        () -> Collections.singletonMap("v", Double.POSITIVE_INFINITY)),
                new ErrorVector("V12-map-double-NegativeInfinity",
                        () -> Collections.singletonMap("v", Double.NEGATIVE_INFINITY)),
                new ErrorVector("V12-map-float-NaN", () -> Collections.singletonMap("v", Float.NaN)),
                new ErrorVector("V12-map-float-PositiveInfinity",
                        () -> Collections.singletonMap("v", Float.POSITIVE_INFINITY)),
                new ErrorVector("V12-map-float-NegativeInfinity",
                        () -> Collections.singletonMap("v", Float.NEGATIVE_INFINITY)),
                new ErrorVector("V12-field-double-NaN", () -> new DoubleField(Double.NaN)),
                new ErrorVector("V12-field-double-PositiveInfinity", () -> new DoubleField(Double.POSITIVE_INFINITY)),
                new ErrorVector("V12-field-float-NaN", () -> new FloatField(Float.NaN)),
                new ErrorVector("V12-field-float-NegativeInfinity", () -> new FloatField(Float.NEGATIVE_INFINITY)),
                new ErrorVector("V12-field-Object-NaN", () -> new ObjectField(Double.NaN)),
                new ErrorVector("V12-root-NaN", () -> Double.NaN),
                new ErrorVector("V12-array-NaN", () -> new Object[] {1.0d, Double.NaN}),
                new ErrorVector("V12-jsonNode-NaN", () -> JsonNodeFactory.instance.objectNode().put("x", Double.NaN)),
                new ErrorVector("V14-lambda", () -> (Runnable) () -> { }),
                new ErrorVector("V14-method-reference", () -> (Comparator<Integer>) Integer::compare),
                new ErrorVector("V14-proxy", () -> Proxy.newProxyInstance(WireFormatErrorTest.class.getClassLoader(),
                        new Class<?>[] {Named.class}, (proxy, method, args) -> "p")),
                new ErrorVector("V14-Writer", () -> new StringWriter()),
                new ErrorVector("V14-AutoCloseable-bean", Handle::new),
                new ErrorVector("V14-stream", () -> new ByteArrayInputStream(new byte[0])),
                new ErrorVector("V14-circular-array", WireFormatErrorTest::circularArray),
                new ErrorVector("V14-circular-bean", SelfRef::new),
                new ErrorVector("V14-LocalTime", () -> LocalTime.of(17, 0)),
                new ErrorVector("V14-Duration", () -> Duration.ofSeconds(1)),
                new ErrorVector("V14-empty-dto", EmptyBean::new),
                new ErrorVector("V14-private-fields-without-getter", PrivateFields::new),
                new ErrorVector("V14-Object", Object::new));
    }

    private static Object circularArray() {
        Object[] array = new Object[1];
        array[0] = array;
        return array;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("errorVectors")
    void rejectsUnencodableBodiesBeforeSigningAndNetwork(ErrorVector vector) {
        int clockReads = counting.clockReads();
        int nonceReads = counting.nonceReads();
        int sends = SENDS.get();

        assertConfiguration(assertThrows(WopError.class,
                () -> counting.client().buildRequest("POST", PATH, vector.body.get(), SecurityLevel.L0)));
        assertConfiguration(assertThrows(WopError.class,
                () -> counting.client().execute("POST", PATH, vector.body.get(), SecurityLevel.L0)));
        assertConfiguration(assertThrows(WopError.class,
                () -> spied.execute("POST", PATH, vector.body.get(), SecurityLevel.L0)));

        assertEquals(clockReads, counting.clockReads());
        assertEquals(nonceReads, counting.nonceReads());
        assertEquals(sends, SENDS.get());
    }

    @Test
    void validBodyPassesSigningAndReachesTransport() {
        int clockReads = counting.clockReads();
        int nonceReads = counting.nonceReads();
        int sends = SENDS.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", new BigDecimal("1.10"));

        RequestDraft draft = counting.client().buildRequest("POST", PATH, body, SecurityLevel.L0);

        assertEquals("{\"amount\":1.10}", new String(draft.wireBody(), StandardCharsets.UTF_8));
        assertEquals(clockReads + 1, counting.clockReads());
        assertEquals(nonceReads + 1, counting.nonceReads());
        spied.execute("POST", PATH, body, SecurityLevel.L0);
        assertEquals(sends + 1, SENDS.get());
    }

    private static void assertConfiguration(WopError error) {
        assertEquals(WopError.Category.configuration, error.category());
        assertTrue(error.getMessage().startsWith("请求 body 编码失败: "), error.getMessage());
        assertNotNull(error.getCause());
    }
}
