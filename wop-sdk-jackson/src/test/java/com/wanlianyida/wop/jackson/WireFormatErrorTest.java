package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Period;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;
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

    static final class PrivateFields {
        private final String name = "x";
    }

    static final class IgnoredProperty {
        @JsonIgnore
        public String name = "x";
    }

    @JsonIgnoreProperties({"name"})
    static final class IgnoredFieldByName {
        public String name = "x";
    }

    static final class IgnoredGetterWithField {
        private final int state = 1;

        @JsonIgnore
        public String getName() {
            return "x";
        }
    }

    static final class TransientField {
        private transient String name = "x";
    }

    static final class ErrorVector {
        final String id;
        final Supplier<Object> body;
        final String detail;

        ErrorVector(String id, Supplier<Object> body) {
            this(id, body, null);
        }

        ErrorVector(String id, Supplier<Object> body, String detail) {
            this.id = id;
            this.body = body;
            this.detail = detail;
        }

        @Override
        public String toString() {
            return id;
        }
    }

    static Stream<ErrorVector> errorVectors() {
        return Stream.concat(Stream.of(
                new ErrorVector("V12-map-double-NaN", () -> Collections.singletonMap("v", Double.NaN),
                        "非有限浮点数 NaN 不能编码为 JSON"),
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
                new ErrorVector("V12-number-DoubleAdder-NaN", () -> adder(Double.NaN)),
                new ErrorVector("V12-number-DoubleAdder-NegativeInfinity", () -> adder(Double.NEGATIVE_INFINITY)),
                new ErrorVector("V12-number-NaN", () -> new WireFormatTest.TextNumber("NaN")),
                new ErrorVector("V12-number-PositiveInfinity", () -> new WireFormatTest.TextNumber("Infinity")),
                new ErrorVector("V12-number-NegativeInfinity", () -> new WireFormatTest.TextNumber("-Infinity")),
                new ErrorVector("V12-key-Double-NaN", () -> Collections.singletonMap(Double.NaN, "x"),
                        "非有限浮点数 NaN 不能编码为 JSON"),
                new ErrorVector("V12-key-Double-PositiveInfinity",
                        () -> Collections.singletonMap(Double.POSITIVE_INFINITY, "x")),
                new ErrorVector("V12-key-Float-NaN", () -> Collections.singletonMap(Float.NaN, "x")),
                new ErrorVector("V12-key-Float-NegativeInfinity",
                        () -> Collections.singletonMap(Float.NEGATIVE_INFINITY, "x")),
                new ErrorVector("V12-key-runtime-type-NaN", () -> dynamicKey(Double.NaN)),
                new ErrorVector("V14-lambda", () -> (Runnable) () -> { }),
                new ErrorVector("V14-method-reference", () -> (Comparator<Integer>) Integer::compare),
                new ErrorVector("V14-proxy", () -> Proxy.newProxyInstance(WireFormatErrorTest.class.getClassLoader(),
                        new Class<?>[] {Named.class}, (proxy, method, args) -> "p")),
                new ErrorVector("V14-Writer", () -> new StringWriter()),
                new ErrorVector("V14-AutoCloseable-bean", Handle::new),
                new ErrorVector("V14-stream", () -> new ByteArrayInputStream(new byte[0])),
                new ErrorVector("V14-circular-array", WireFormatErrorTest::circularArray),
                new ErrorVector("V14-circular-bean", SelfRef::new),
                new ErrorVector("V14-circular-list", WireFormatErrorTest::circularList),
                new ErrorVector("V14-circular-map", WireFormatErrorTest::circularMap),
                new ErrorVector("V14-LocalTime", () -> LocalTime.of(17, 0)),
                new ErrorVector("V14-Duration", () -> Duration.ofSeconds(1)),
                new ErrorVector("V14-Period", () -> Period.ofDays(1)),
                new ErrorVector("V14-Year", () -> Year.of(2026)),
                new ErrorVector("V14-ZoneId", () -> ZoneId.of("Asia/Shanghai")),
                new ErrorVector("V14-ZoneOffset", () -> ZoneOffset.ofHours(8)),
                new ErrorVector("V14-Clock", () -> Clock.systemUTC()),
                new ErrorVector("V14-ChronoUnit", () -> ChronoUnit.SECONDS),
                new ErrorVector("V14-DateTimeFormatter", () -> DateTimeFormatter.ISO_DATE),
                new ErrorVector("V14-sql.Time", () -> new java.sql.Time(1797325200123L)),
                new ErrorVector("V14-key-LocalTime", () -> Collections.singletonMap(LocalTime.of(17, 0), 1),
                        "类型 java.time.LocalTime 不能编码为 JSON"),
                new ErrorVector("V14-key-Duration", () -> Collections.singletonMap(Duration.ofSeconds(1), 1)),
                new ErrorVector("V14-key-Period", () -> Collections.singletonMap(Period.ofDays(1), 1)),
                new ErrorVector("V14-key-Year", () -> Collections.singletonMap(Year.of(2026), 1)),
                new ErrorVector("V14-key-ChronoUnit", () -> Collections.singletonMap(ChronoUnit.SECONDS, 1)),
                new ErrorVector("V14-key-DateTimeFormatter", () -> Collections.singletonMap(DateTimeFormatter.ISO_DATE, 1)),
                new ErrorVector("V14-key-sql.Time", () -> Collections.singletonMap(new java.sql.Time(1797325200123L), 1)),
                new ErrorVector("V14-key-runtime-type-LocalTime", () -> dynamicKey(LocalTime.of(17, 0))),
                new ErrorVector("V14-sql.Date-year-0", () -> WireFormatTest.sqlDate(0, 1, 1),
                        "年份 0 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year--1", () -> WireFormatTest.sqlDate(-1, 12, 31),
                        "年份 -1 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-10000", () -> WireFormatTest.sqlDate(10000, 1, 1),
                        "年份 10000 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-0-field",
                        () -> new WireFormatTest.SqlDateField(WireFormatTest.sqlDate(0, 1, 1)),
                        "年份 0 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year--1-field",
                        () -> new WireFormatTest.SqlDateField(WireFormatTest.sqlDate(-1, 12, 31)),
                        "年份 -1 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-10000-field",
                        () -> new WireFormatTest.SqlDateField(WireFormatTest.sqlDate(10000, 1, 1)),
                        "年份 10000 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-0-key",
                        () -> Collections.singletonMap(WireFormatTest.sqlDate(0, 1, 1), 1),
                        "年份 0 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year--1-key",
                        () -> Collections.singletonMap(WireFormatTest.sqlDate(-1, 12, 31), 1),
                        "年份 -1 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-10000-key",
                        () -> Collections.singletonMap(WireFormatTest.sqlDate(10000, 1, 1), 1),
                        "年份 10000 超出 yyyy 范围"),
                new ErrorVector("V14-sql.Date-year-0-runtime-key",
                        () -> dynamicKey(WireFormatTest.sqlDate(0, 1, 1)),
                        "年份 0 超出 yyyy 范围"),
                new ErrorVector("V14-key-runtime-type-DoubleAdder-NaN", () -> dynamicKey(adder(Double.NaN)),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Object-DoubleAdder-NaN", () -> objectKey(adder(Double.NaN)),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Object-Number-NaN",
                        () -> objectKey(new WireFormatTest.TextNumber("NaN")),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Number-NaN",
                        () -> dynamicKey(new WireFormatTest.TextNumber("NaN")),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Number-Infinity",
                        () -> dynamicKey(new WireFormatTest.TextNumber("Infinity")),
                        "非 JSON 数字文本 Infinity 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Number-negInfinity",
                        () -> dynamicKey(new WireFormatTest.TextNumber("-Infinity")),
                        "非 JSON 数字文本 -Infinity 不能编码为 JSON"),
                new ErrorVector("V14-key-DoubleAdder-declared-NaN", () -> doubleAdderKey(adder(Double.NaN)),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-Number-declared-DoubleAdder-NaN", () -> numberKey(adder(Double.NaN)),
                        "非 JSON 数字文本 NaN 不能编码为 JSON"),
                new ErrorVector("V14-key-Number-declared-Infinity",
                        () -> numberKey(new WireFormatTest.TextNumber("Infinity")),
                        "非 JSON 数字文本 Infinity 不能编码为 JSON"),
                new ErrorVector("V14-key-Number-declared-invalid",
                        () -> numberKey(new WireFormatTest.TextNumber("1e")),
                        "非 JSON 数字文本 1e 不能编码为 JSON"),
                new ErrorVector("V14-key-lambda", () -> Collections.singletonMap((Runnable) () -> { }, 1)),
                new ErrorVector("V14-key-method-reference", () -> Collections.singletonMap((Comparator<Integer>) Integer::compare, 1)),
                new ErrorVector("V14-key-proxy", () -> Collections.singletonMap(Proxy.newProxyInstance(
                        WireFormatErrorTest.class.getClassLoader(), new Class<?>[] {Named.class},
                        (proxy, method, args) -> "p"), 1)),
                new ErrorVector("V14-key-Writer", () -> Collections.singletonMap(new StringWriter(), 1),
                        "类型 java.io.StringWriter 不能编码为 JSON"),
                new ErrorVector("V14-private-fields-without-getter", PrivateFields::new,
                        "类型 " + PrivateFields.class.getName() + " 不能编码为 JSON"),
                new ErrorVector("V14-private-fields-nested-list", () -> Collections.singletonList(new PrivateFields())),
                new ErrorVector("V14-private-fields-nested-map", () -> Collections.singletonMap("e", new PrivateFields())),
                new ErrorVector("V14-private-fields-nested-field", () -> new ObjectField(new PrivateFields())),
                new ErrorVector("V14-ignored-property", IgnoredProperty::new),
                new ErrorVector("V14-ignored-property-nested-map", () -> Collections.singletonMap("e", new IgnoredProperty())),
                new ErrorVector("V14-ignored-field-by-name", IgnoredFieldByName::new,
                        "类型 " + IgnoredFieldByName.class.getName() + " 不能编码为 JSON"),
                new ErrorVector("V14-ignored-getter-with-field", IgnoredGetterWithField::new,
                        "类型 " + IgnoredGetterWithField.class.getName() + " 不能编码为 JSON"),
                new ErrorVector("V14-transient-field", TransientField::new,
                        "类型 " + TransientField.class.getName() + " 不能编码为 JSON"),
                new ErrorVector("V14-Optional-value", () -> Optional.of("k"),
                        "类型 java.util.Optional 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Optional", () -> dynamicKey(Optional.of("k")),
                        "类型 java.util.Optional 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-Object-Optional", () -> objectKey(Optional.of("k")),
                        "类型 java.util.Optional 不能编码为 JSON"),
                new ErrorVector("V14-key-Optional-declared", () -> Collections.singletonMap(Optional.of("k"), 1),
                        "类型 java.util.Optional 不能编码为 JSON"),
                new ErrorVector("V14-key-Optional-empty", () -> dynamicKey(Optional.empty()),
                        "类型 java.util.Optional 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-OptionalInt", () -> dynamicKey(OptionalInt.of(1)),
                        "类型 java.util.OptionalInt 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-OptionalLong", () -> dynamicKey(OptionalLong.of(1L)),
                        "类型 java.util.OptionalLong 不能编码为 JSON"),
                new ErrorVector("V14-key-runtime-type-OptionalDouble", () -> dynamicKey(OptionalDouble.of(1.0)),
                        "类型 java.util.OptionalDouble 不能编码为 JSON"),
                new ErrorVector("V14-key-OptionalInt-declared", () -> Collections.singletonMap(OptionalInt.of(1), 1),
                        "类型 java.util.OptionalInt 不能编码为 JSON"),
                new ErrorVector("V14-key-bigdecimal-1E+10000",
                        () -> Collections.singletonMap(new BigDecimal("1E+10000"), 1),
                        "BigDecimal 的 scale -10000 超出 -9999 至 9999 范围"),
                new ErrorVector("V14-key-bigdecimal-1E-10000",
                        () -> Collections.singletonMap(new BigDecimal("1E-10000"), 1),
                        "BigDecimal 的 scale 10000 超出 -9999 至 9999 范围"),
                new ErrorVector("V14-key-runtime-type-bigdecimal-1E+10000",
                        () -> dynamicKey(new BigDecimal("1E+10000")),
                        "BigDecimal 的 scale -10000 超出 -9999 至 9999 范围"),
                new ErrorVector("V14-key-runtime-type-bigdecimal-1E-10000",
                        () -> dynamicKey(new BigDecimal("1E-10000")),
                        "BigDecimal 的 scale 10000 超出 -9999 至 9999 范围"),
                new ErrorVector("V14-Instant-rollover-year-10000", () -> Instant.parse("9999-12-31T16:00:00Z"),
                        "年份 10000 超出 yyyy 范围"),
                new ErrorVector("V14-ObjectMapper", ObjectMapper::new),
                new ErrorVector("year--1-LocalDateTime", () -> LocalDateTime.of(-1, 12, 15, 17, 0)),
                new ErrorVector("year--1-Instant", () -> Instant.parse("-0001-12-15T09:00:00Z")),
                new ErrorVector("year-0-LocalDate", () -> LocalDate.of(0, 12, 15)),
                new ErrorVector("year-10000-LocalDateTime", () -> LocalDateTime.of(10000, 1, 1, 0, 0)),
                new ErrorVector("year-10000-LocalDate", () -> LocalDate.of(10000, 1, 1)),
                new ErrorVector("year-10000-Instant", () -> Instant.parse("+10000-01-01T00:00:00Z")),
                new ErrorVector("bigdecimal-1E+10000", () -> new BigDecimal("1E+10000")),
                new ErrorVector("bigdecimal-1E-10000", () -> new BigDecimal("1E-10000")),
                new ErrorVector("number-char[]-NaN", () -> new WireFormatTest.CharArrayBody("NaN"))),
                Stream.of("", "-", "+1", ".5", "NaN", "Infinity", "-Infinity", "01", "1.", "1.x", "1e", "1e+", "1e+x",
                        "1x", "1e3x")
                        .map(text -> new ErrorVector("number-text[" + text + "]",
                                () -> new WireFormatTest.TextNumber(text),
                                "非 JSON 数字文本 " + text + " 不能编码为 JSON")));
    }

    private static Object circularArray() {
        Object[] array = new Object[1];
        array[0] = array;
        return array;
    }

    private static Object circularList() {
        List<Object> list = new ArrayList<>();
        list.add(list);
        return list;
    }

    private static Object circularMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("self", map);
        return map;
    }

    private static Map<Object, Integer> dynamicKey(Object key) {
        Map<Object, Integer> map = new LinkedHashMap<>();
        map.put(key, 1);
        return map;
    }

    private static DoubleAdder adder(double value) {
        DoubleAdder adder = new DoubleAdder();
        adder.add(value);
        return adder;
    }

    private static Map<Object, Object> objectKey(Object key) {
        Map<Object, Object> map = new LinkedHashMap<>();
        map.put(key, 1);
        return map;
    }

    private static Map<DoubleAdder, Integer> doubleAdderKey(DoubleAdder key) {
        Map<DoubleAdder, Integer> map = new LinkedHashMap<>();
        map.put(key, 1);
        return map;
    }

    private static Map<Number, Integer> numberKey(Number key) {
        Map<Number, Integer> map = new LinkedHashMap<>();
        map.put(key, 1);
        return map;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("errorVectors")
    void rejectsUnencodableBodiesBeforeSigningAndNetwork(ErrorVector vector) {
        int clockReads = counting.clockReads();
        int nonceReads = counting.nonceReads();
        int sends = SENDS.get();

        assertConfiguration(vector, assertThrows(WopError.class,
                () -> counting.client().buildRequest("POST", PATH, vector.body.get(), SecurityLevel.L0)));
        assertConfiguration(vector, assertThrows(WopError.class,
                () -> counting.client().execute("POST", PATH, vector.body.get(), SecurityLevel.L0)));
        assertConfiguration(vector, assertThrows(WopError.class,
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

    private static void assertConfiguration(ErrorVector vector, WopError error) {
        assertEquals(WopError.Category.configuration, error.category());
        assertTrue(error.getMessage().startsWith("请求 body 编码失败: "), error.getMessage());
        assertNotNull(error.getCause());
        if (vector.detail != null) {
            assertTrue(error.getMessage().contains(vector.detail), error.getMessage());
        }
    }
}
