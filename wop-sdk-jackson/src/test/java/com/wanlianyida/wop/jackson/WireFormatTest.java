package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.wanlianyida.wop.BodyEncoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class WireFormatTest {

    private static final BodyEncoder ENCODER = new JacksonBodyEncoder();

    static final class Vector {
        final String id;
        final Object value;
        final String wire;

        Vector(String id, Object value, String wire) {
            this.id = id;
            this.value = value;
            this.wire = wire;
        }

        @Override
        public String toString() {
            return id;
        }
    }

    static Stream<Vector> wireVectors() {
        return Stream.of(
                new Vector("V1", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 0, ZoneOffset.ofHours(8)),
                        "\"2026-12-15 17:00:00\""),
                new Vector("V1-LocalDateTime", LocalDateTime.of(2026, 12, 15, 17, 0, 0),
                        "\"2026-12-15 17:00:00\""),
                new Vector("V1-ZonedDateTime", ZonedDateTime.of(2026, 12, 15, 17, 0, 0, 0, ZoneId.of("Asia/Shanghai")),
                        "\"2026-12-15 17:00:00\""),
                new Vector("V1-Date", Date.from(Instant.parse("2026-12-15T09:00:00Z")),
                        "\"2026-12-15 17:00:00\""),
                new Vector("V1-DateMillis", new Date(1797325200000L), "\"2026-12-15 17:00:00\""),
                new Vector("V2", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 123_000_000, ZoneOffset.ofHours(8)),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V2-Date", Date.from(Instant.parse("2026-12-15T09:00:00.123Z")),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V3", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789, ZoneOffset.ofHours(8)),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V3-LocalDateTime", LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V4", Instant.parse("2026-12-15T09:00:00Z"), "\"2026-12-15 17:00:00\""),
                new Vector("V5", OffsetDateTime.parse("2026-12-15T04:00:00-05:00"), "\"2026-12-15 17:00:00\""),
                new Vector("V5-ZonedDateTime", ZonedDateTime.parse("2026-12-15T04:00:00-05:00"),
                        "\"2026-12-15 17:00:00\""),
                new Vector("V6", Instant.parse("2026-12-15T20:00:00Z"), "\"2026-12-16 04:00:00\""),
                new Vector("V6-Date", Date.from(Instant.parse("2026-12-15T20:00:00Z")), "\"2026-12-16 04:00:00\""),
                new Vector("V7", LocalDate.of(2026, 12, 15), "\"2026-12-15\""),
                new Vector("V8", new BigDecimal("1.10"), "1.10"),
                new Vector("V9", new BigDecimal("0.0000001"), "0.0000001"),
                new Vector("V10", new BigDecimal("1E+21"), "1000000000000000000000"),
                new Vector("V10-negative-scale", new BigDecimal("1E+7"), "10000000"),
                new Vector("V11", 1234567890123456789L, "1234567890123456789"),
                new Vector("V11-BigInteger", new BigInteger("1234567890123456789"), "1234567890123456789"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("wireVectors")
    void encodesWireBytes(Vector vector) throws Exception {
        String json = encode(Collections.singletonMap("v", vector.value));

        assertEquals("{\"v\":" + vector.wire + "}", json);
    }

    static Stream<Arguments> floatVectors() {
        return Stream.of(
                Arguments.of("0.1", 0.1d),
                Arguments.of("-0.0", -0.0d),
                Arguments.of("1e300", 1e300d),
                Arguments.of("Double.MIN_VALUE", Double.MIN_VALUE),
                Arguments.of("0.1f", 0.1f));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("floatVectors")
    void binaryFloatRoundTrips(String id, Number value) throws Exception {
        JsonNode parsed = new ObjectMapper().readTree(encode(Collections.singletonMap("v", value))).get("v");

        if (value instanceof Double) {
            assertEquals(Double.doubleToLongBits(value.doubleValue()), Double.doubleToLongBits(parsed.doubleValue()), id);
        } else {
            assertEquals(Float.floatToIntBits(value.floatValue()), Float.floatToIntBits((float) parsed.doubleValue()), id);
        }
    }

    @Test
    void nullAndEmptyValuesStayFaithful() throws Exception {
        assertEquals("null", encode(null));
        assertEquals("{}", encode(Collections.emptyMap()));
        assertEquals("[]", encode(Collections.emptyList()));
        assertEquals("[]", encode(new Object[0]));
        assertEquals("{\"v\":null}", encode(Collections.singletonMap("v", null)));
        assertEquals("{\"a\":null}", encode(new NullField()));
    }

    @Test
    void beanWithPublicGetterIsEncoded() throws Exception {
        assertEquals("{\"name\":\"x\"}", encode(new PrivateFieldWithGetter()));
    }

    @Test
    void injectedMapperDecidesEmptyBeans() throws Exception {
        ObjectMapper lenient = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

        assertEquals("{}", new String(new JacksonBodyEncoder(lenient).encode(new EmptyBean()),
                StandardCharsets.UTF_8));
    }

    static final class EmptyBean {
    }

    static final class PrivateFieldWithGetter {
        private final String name = "x";

        public String getName() {
            return name;
        }
    }

    static final class NullField {
        public Object a = null;
    }

    static final class DeclaredBody {
        public LocalDateTime localDateTime = LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789);
        public LocalDate localDate = LocalDate.of(2026, 12, 15);
        public Instant instant = Instant.parse("2026-12-15T09:00:00Z");
        public OffsetDateTime offsetDateTime = OffsetDateTime.parse("2026-12-15T04:00:00-05:00");
        public ZonedDateTime zonedDateTime = ZonedDateTime.parse("2026-12-15T20:00:00Z");
        public Date date = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
        public BigDecimal decimal = new BigDecimal("1E+21");
        public double doubleValue = 0.1;
        public float floatValue = 0.1f;
        public long longValue = 1234567890123456789L;
        public List<LocalDate> dates = Arrays.asList(LocalDate.of(2026, 12, 15));
        public Map<String, LocalDateTime> times = Collections.singletonMap("t", LocalDateTime.of(2026, 12, 15, 17, 0));
    }

    @Test
    void declaredFieldsNestedInListAndMapUseWireFormat() throws Exception {
        String expected = "{"
                + "\"localDateTime\":\"2026-12-15 17:00:00.123\","
                + "\"localDate\":\"2026-12-15\","
                + "\"instant\":\"2026-12-15 17:00:00\","
                + "\"offsetDateTime\":\"2026-12-15 17:00:00\","
                + "\"zonedDateTime\":\"2026-12-16 04:00:00\","
                + "\"date\":\"2026-12-15 17:00:00.123\","
                + "\"decimal\":1000000000000000000000,"
                + "\"doubleValue\":0.1,"
                + "\"floatValue\":0.1,"
                + "\"longValue\":1234567890123456789,"
                + "\"dates\":[\"2026-12-15\"],"
                + "\"times\":{\"t\":\"2026-12-15 17:00:00\"}"
                + "}";

        assertEquals(expected, encode(new DeclaredBody()));
        assertEquals("[" + expected + "]", encode(Collections.singletonList(new DeclaredBody())));
        assertEquals("{\"item\":" + expected + "}", encode(Collections.singletonMap("item", new DeclaredBody())));
    }

    static final class AnnotatedDates {
        @JsonFormat(pattern = "yyyy-MM-dd")
        public Date pattern = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
        @JsonFormat(pattern = "yyyy/MM/dd HH:mm", timezone = "UTC")
        public Date patternUtc = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
        @JsonFormat(timezone = "UTC")
        public Date timezoneOnly = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
        @JsonFormat(shape = JsonFormat.Shape.NUMBER)
        public Date number = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
        @JsonFormat(shape = JsonFormat.Shape.STRING)
        public Date string = Date.from(Instant.parse("2026-12-15T09:00:00.123Z"));
    }

    @Test
    void jsonFormatOnDateKeepsWorking() throws Exception {
        String expected = "{"
                + "\"pattern\":\"2026-12-15\","
                + "\"patternUtc\":\"2026/12/15 09:00\","
                + "\"timezoneOnly\":\"2026-12-15 09:00:00.123\","
                + "\"number\":1797325200123,"
                + "\"string\":\"2026-12-15 17:00:00.123\""
                + "}";

        assertEquals(expected, encode(new AnnotatedDates()));
    }

    static final class AnnotatedTimes {
        @JsonFormat(pattern = "yyyy/MM/dd HH:mm:ss")
        public LocalDateTime localDateTime = LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789);
        @JsonFormat(shape = JsonFormat.Shape.NUMBER)
        public LocalDate localDate = LocalDate.of(2026, 12, 15);
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "UTC")
        public Instant instant = Instant.parse("2026-12-15T09:00:00Z");
        @JsonFormat(pattern = "yyyy/MM/dd HH:mm:ssXXX", timezone = "UTC")
        public OffsetDateTime offsetDateTime = OffsetDateTime.parse("2026-12-15T04:00:00-05:00");
        @JsonFormat(pattern = "yyyy/MM/dd")
        public ZonedDateTime zonedDateTime = ZonedDateTime.parse("2026-12-15T20:00:00Z");
    }

    @Test
    void jsonFormatOnJavaTimeIsIgnored() throws Exception {
        String expected = "{"
                + "\"localDateTime\":\"2026-12-15 17:00:00.123\","
                + "\"localDate\":\"2026-12-15\","
                + "\"instant\":\"2026-12-15 17:00:00\","
                + "\"offsetDateTime\":\"2026-12-15 17:00:00\","
                + "\"zonedDateTime\":\"2026-12-16 04:00:00\""
                + "}";

        assertEquals(expected, encode(new AnnotatedTimes()));
    }

    @Test
    void mapKeysUseWireFormat() throws Exception {
        Map<Object, Integer> keys = new LinkedHashMap<>();
        keys.put(new BigDecimal("1E+21"), 1);
        keys.put(new BigDecimal("0.0000001"), 2);
        keys.put(LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789), 3);
        keys.put(LocalDate.of(2026, 12, 15), 4);
        keys.put(Instant.parse("2026-12-15T09:00:00Z"), 5);
        keys.put(OffsetDateTime.parse("2026-12-15T04:00:00-05:00"), 6);
        keys.put(ZonedDateTime.parse("2026-12-15T20:00:00Z"), 7);
        keys.put(Date.from(Instant.parse("2026-12-15T09:00:00.123Z")), 8);

        String expected = "{"
                + "\"1000000000000000000000\":1,"
                + "\"0.0000001\":2,"
                + "\"2026-12-15 17:00:00.123\":3,"
                + "\"2026-12-15\":4,"
                + "\"2026-12-15 17:00:00\":5,"
                + "\"2026-12-15 17:00:00\":6,"
                + "\"2026-12-16 04:00:00\":7,"
                + "\"2026-12-15 17:00:00.123\":8"
                + "}";

        assertEquals(expected, encode(keys));
    }

    @Test
    void injectedMapperKeepsItsOwnEncoding() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("decimal", new BigDecimal("1E+7"));
        body.put("date", Date.from(Instant.parse("2026-12-15T09:00:00Z")));
        body.put("nan", Double.NaN);

        assertEquals("{\"decimal\":1E+7,\"date\":1797325200000,\"nan\":\"NaN\"}",
                new String(new JacksonBodyEncoder(new ObjectMapper()).encode(body), StandardCharsets.UTF_8));

        ObjectMapper custom = new ObjectMapper();
        SimpleModule module = new SimpleModule();
        JsonSerializer<LocalDateTime> iso = new StdSerializer<LocalDateTime>(LocalDateTime.class) {
            @Override
            public void serialize(LocalDateTime value, JsonGenerator generator, SerializerProvider provider)
                    throws IOException {
                generator.writeString(value.toString());
            }
        };
        module.addSerializer(LocalDateTime.class, iso);
        custom.registerModule(module);

        assertEquals("{\"t\":\"2026-12-15T17:00\"}",
                new String(new JacksonBodyEncoder(custom).encode(
                        Collections.singletonMap("t", LocalDateTime.of(2026, 12, 15, 17, 0))),
                        StandardCharsets.UTF_8));
    }

    @Test
    void concurrentEncodingKeepsDateFormatStable() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seconds", Date.from(Instant.parse("2026-12-15T09:00:00Z")));
        body.put("millis", Date.from(Instant.parse("2026-12-15T09:00:00.123Z")));
        body.put("annotated", new AnnotatedDates());
        String expected = encode(body);
        assertTrue(expected.contains("\"seconds\":\"2026-12-15 17:00:00\""), expected);
        assertTrue(expected.contains("\"millis\":\"2026-12-15 17:00:00.123\""), expected);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                results.add(pool.submit(() -> encode(body)));
            }
            for (Future<String> result : results) {
                assertEquals(expected, result.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void wireBytesIgnoreJvmDefaultLocaleAndTimeZone() throws Exception {
        Locale locale = Locale.getDefault();
        TimeZone zone = TimeZone.getDefault();
        try {
            Locale.setDefault(new Locale("ar", "SA"));
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
            JacksonBodyEncoder encoder = new JacksonBodyEncoder();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("t", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 123_000_000, ZoneOffset.ofHours(8)));
            body.put("d", Date.from(Instant.parse("2026-12-15T09:00:00Z")));
            body.put("l", LocalDate.of(2026, 12, 15));
            body.put("n", new BigDecimal("1E+21"));

            assertEquals("{\"t\":\"2026-12-15 17:00:00.123\",\"d\":\"2026-12-15 17:00:00\","
                    + "\"l\":\"2026-12-15\",\"n\":1000000000000000000000}",
                    new String(encoder.encode(body), StandardCharsets.UTF_8));
        } finally {
            Locale.setDefault(locale);
            TimeZone.setDefault(zone);
        }
    }

    private static String encode(Object body) throws Exception {
        return new String(ENCODER.encode(body), StandardCharsets.UTF_8);
    }
}
