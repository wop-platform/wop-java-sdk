package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class WireFormatTest {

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
                new Vector("V1-Calendar", calendar(), "\"2026-12-15 17:00:00\""),
                new Vector("V2", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 123_000_000, ZoneOffset.ofHours(8)),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V2-Date", Date.from(Instant.parse("2026-12-15T09:00:00.123Z")),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V2-sql.Timestamp", new Timestamp(1797325200123L), "\"2026-12-15 17:00:00.123\""),
                new Vector("V3", OffsetDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789, ZoneOffset.ofHours(8)),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V3-LocalDateTime", LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789),
                        "\"2026-12-15 17:00:00.123\""),
                new Vector("V3-nano-1", LocalDateTime.of(2026, 12, 15, 17, 0, 0, 1), "\"2026-12-15 17:00:00.000\""),
                new Vector("V3-nano-999999", LocalDateTime.of(2026, 12, 15, 17, 0, 0, 999_999),
                        "\"2026-12-15 17:00:00.000\""),
                new Vector("V3-nano-999999999", LocalDateTime.of(2026, 12, 15, 17, 0, 0, 999_999_999),
                        "\"2026-12-15 17:00:00.999\""),
                new Vector("V4", Instant.parse("2026-12-15T09:00:00Z"), "\"2026-12-15 17:00:00\""),
                new Vector("V5", OffsetDateTime.parse("2026-12-15T04:00:00-05:00"), "\"2026-12-15 17:00:00\""),
                new Vector("V5-offset+05:45", OffsetDateTime.parse("2026-12-15T19:15:00+05:45"),
                        "\"2026-12-15 21:30:00\""),
                new Vector("dst-before-spring-forward",
                        ZonedDateTime.of(2026, 3, 8, 1, 30, 0, 0, ZoneId.of("America/New_York")),
                        "\"2026-03-08 14:30:00\""),
                new Vector("dst-after-spring-forward",
                        ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, ZoneId.of("America/New_York")),
                        "\"2026-03-08 15:30:00\""),
                new Vector("dst-before-fall-back",
                        ZonedDateTime.ofInstant(Instant.parse("2026-11-01T05:30:00Z"), ZoneId.of("America/New_York")),
                        "\"2026-11-01 13:30:00\""),
                new Vector("dst-after-fall-back",
                        ZonedDateTime.ofInstant(Instant.parse("2026-11-01T06:30:00Z"), ZoneId.of("America/New_York")),
                        "\"2026-11-01 14:30:00\""),
                new Vector("V6", ZonedDateTime.parse("2026-12-15T20:00:00Z"), "\"2026-12-16 04:00:00\""),
                new Vector("V6-Date", Date.from(Instant.parse("2026-12-15T20:00:00Z")), "\"2026-12-16 04:00:00\""),
                new Vector("V6-sql.Date", new java.sql.Date(1797364800000L), "\"2026-12-16\""),
                new Vector("V7", LocalDate.of(2026, 12, 15), "\"2026-12-15\""),
                new Vector("V7-sql.Date-year-1", sqlDate(1, 1, 1), "\"0001-01-01\""),
                new Vector("V7-sql.Date-year-9999", sqlDate(9999, 12, 31), "\"9999-12-31\""),
                new Vector("V7-rollover-before", Instant.parse("9999-12-31T15:59:59Z"), "\"9999-12-31 23:59:59\""),
                new Vector("year-1", LocalDateTime.of(1, 1, 1, 0, 0), "\"0001-01-01 00:00:00\""),
                new Vector("year-9999", LocalDateTime.of(9999, 12, 31, 23, 59, 59), "\"9999-12-31 23:59:59\""),
                new Vector("V8", new BigDecimal("1.10"), "1.10"),
                new Vector("V9", new BigDecimal("0.0000001"), "0.0000001"),
                new Vector("V10", new BigDecimal("1E+21"), "1000000000000000000000"),
                new Vector("V10-negative-scale", new BigDecimal("1E+7"), "10000000"),
                new Vector("V11", 1234567890123456789L, "1234567890123456789"),
                new Vector("V11-BigInteger", new BigInteger("1234567890123456789"), "1234567890123456789"),
                new Vector("AtomicInteger", new AtomicInteger(7), "7"),
                new Vector("DoubleAdder-finite", adder(1.5), "1.5"),
                new Vector("number-text-0", new TextNumber("0"), "0"),
                new Vector("number-text--0", new TextNumber("-0"), "-0"),
                new Vector("number-text-12", new TextNumber("12"), "12"),
                new Vector("number-text-1.5", new TextNumber("1.5"), "1.5"),
                new Vector("number-text-0.5", new TextNumber("0.5"), "0.5"),
                new Vector("number-text-1.55", new TextNumber("1.55"), "1.55"),
                new Vector("number-text--1.5e3", new TextNumber("-1.5e3"), "-1.5e3"),
                new Vector("number-text-1E+7", new TextNumber("1E+7"), "1E+7"),
                new Vector("number-text-1e-3", new TextNumber("1e-3"), "1e-3"),
                new Vector("number-text-1e30", new TextNumber("1e30"), "1e30"),
                new Vector("number-text-min-double", new TextNumber("4.9E-324"), "4.9E-324"),
                new Vector("number-text-1.10", new TextNumber("1.10"), "1.10"),
                new Vector("number-text-0.0000001", new TextNumber("0.0000001"), "0.0000001"),
                new Vector("number-text-9", new TextNumber("9"), "9"));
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
    void classesWithoutInstanceFieldsEncodeAsEmptyObjects() throws Exception {
        assertEquals("{}", encode(new EmptyBean()));
        assertEquals("{}", encode(new Object()));
        assertEquals("{}", encode(new Object() { }));
        assertEquals("{}", encode(new OnlyStaticField()));
        assertEquals("{}", encode(new OnlyPlainMethod()));
        assertEquals("{}", encode(new IgnoreUnknownEmpty()));
        assertEquals("[{}]", encode(Collections.singletonList(new EmptyBean())));
        assertEquals("{\"e\":{}}", encode(Collections.singletonMap("e", new Object())));
        assertEquals("{\"nested\":{}}", encode(new NestedEmpty()));
        assertEquals("{\"a\":{},\"b\":{}}", encode(new TwoEmpty()));
        assertEquals("{\"k\":\"v\"}", encode(new AnyGetterOnly()));
        assertEquals("{}", encode(new IgnoredMethod()));
        assertEquals("{}", encode(new IgnoredGetter()));
        assertEquals("{}", encode(new IgnoredByName()));
        assertEquals("{}", encode(new EmptySub()));
    }

    @Test
    void injectedMapperDecidesEmptyBeans() throws Exception {
        ObjectMapper lenient = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

        assertEquals("{}", new String(new JacksonBodyEncoder(lenient).encode(new EmptyBean()),
                StandardCharsets.UTF_8));
        assertThrows(InvalidDefinitionException.class,
                () -> new JacksonBodyEncoder(new ObjectMapper()).encode(new EmptyBean()));
    }

    @Test
    void bigDecimalPlainScaleLimitIsPinned() throws Exception {
        String zeros = String.join("", Collections.nCopies(9999, "0"));

        assertEquals("1" + zeros, encode(new BigDecimal("1E+9999")));
        assertEquals("0." + zeros.substring(1) + "1", encode(new BigDecimal("1E-9999")));
    }

    @Test
    void bigDecimalKeyScaleLimitIsPinned() throws Exception {
        String zeros = String.join("", Collections.nCopies(9999, "0"));
        Map<Object, Integer> positive = new LinkedHashMap<>();
        positive.put(new BigDecimal("1E+9999"), 1);
        assertEquals("{\"1" + zeros + "\":1}", encode(positive));
        Map<Object, Integer> negative = new LinkedHashMap<>();
        negative.put(new BigDecimal("1E-9999"), 1);
        assertEquals("{\"0." + zeros.substring(1) + "1\":1}", encode(negative));
        Map<BigDecimal, Integer> declared = new LinkedHashMap<>();
        declared.put(new BigDecimal("-0.00"), 1);
        assertEquals("{\"0.00\":1}", encode(declared));
    }

    @Test
    void charArrayNumberTextIsWritten() throws Exception {
        assertEquals("{\"v\":1.10}", encode(new CharArrayBody("1.10")));
    }

    static final class EmptyBean {
    }

    static final class OnlyStaticField {
        static final String NAME = "x";
    }

    static final class OnlyPlainMethod {
        public void ping() {
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class IgnoreUnknownEmpty {
    }

    static final class AnyGetterOnly {
        private final Map<String, Object> values = new LinkedHashMap<>();

        AnyGetterOnly() {
            values.put("k", "v");
        }

        @JsonAnyGetter
        public Map<String, Object> getValues() {
            return values;
        }
    }

    static final class NestedEmpty {
        public final EmptyBean nested = new EmptyBean();
    }

    static final class TwoEmpty {
        public final EmptyBean a = new EmptyBean();
        public final Object b = new Object();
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

    static final class TextNumber extends Number {
        final String text;

        TextNumber(String text) {
            this.text = text;
        }

        @Override
        public String toString() {
            return text;
        }

        @Override
        public int intValue() {
            return 0;
        }

        @Override
        public long longValue() {
            return 0L;
        }

        @Override
        public float floatValue() {
            return 0f;
        }

        @Override
        public double doubleValue() {
            return 0d;
        }
    }

    public static final class CharArrayNumberSerializer extends StdSerializer<TextNumber> {
        public CharArrayNumberSerializer() {
            super(TextNumber.class);
        }

        @Override
        public void serialize(TextNumber value, JsonGenerator generator, SerializerProvider provider)
                throws IOException {
            char[] text = value.text.toCharArray();
            generator.writeNumber(text, 0, text.length);
        }
    }

    static final class CharArrayBody {
        @JsonSerialize(using = CharArrayNumberSerializer.class)
        public TextNumber v;

        CharArrayBody(String text) {
            v = new TextNumber(text);
        }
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
        @JsonFormat(locale = "en_US")
        public Date localeOnly = Date.from(Instant.parse("2026-12-15T09:00:00Z"));
        @JsonFormat(pattern = "yyyy/MM/dd")
        public java.sql.Date sqlDate = new java.sql.Date(1797364800000L);
        @JsonFormat(pattern = "HH:mm:ss")
        public Timestamp timestamp = new Timestamp(1797325200123L);
        @JsonFormat(shape = JsonFormat.Shape.NUMBER)
        public Calendar calendar = calendar();
    }

    @Test
    void jsonFormatOnDateFamilyIsIgnored() throws Exception {
        String expected = "{"
                + "\"pattern\":\"2026-12-15 17:00:00.123\","
                + "\"patternUtc\":\"2026-12-15 17:00:00.123\","
                + "\"timezoneOnly\":\"2026-12-15 17:00:00.123\","
                + "\"number\":\"2026-12-15 17:00:00.123\","
                + "\"string\":\"2026-12-15 17:00:00.123\","
                + "\"localeOnly\":\"2026-12-15 17:00:00\","
                + "\"sqlDate\":\"2026-12-16\","
                + "\"timestamp\":\"2026-12-15 17:00:00.123\","
                + "\"calendar\":\"2026-12-15 17:00:00\""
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
    void sqlDateYearsFollowContract() throws Exception {
        assertEquals("\"0001-01-01\"", encode(sqlDate(1, 1, 1)));
        assertEquals("\"9999-12-31\"", encode(sqlDate(9999, 12, 31)));
        assertEquals("{\"d\":\"0001-01-01\"}", encode(new SqlDateField(sqlDate(1, 1, 1))));
        assertEquals("{\"d\":\"9999-12-31\"}", encode(new SqlDateField(sqlDate(9999, 12, 31))));
    }

    @Test
    void numberSubclassKeysOutputNumericText() throws Exception {
        DoubleAdder adder = adder(5.5);
        Map<DoubleAdder, Integer> typed = new LinkedHashMap<>();
        typed.put(adder, 1);
        assertEquals("{\"5.5\":1}", encode(typed));
        Map<Number, Integer> numbers = new LinkedHashMap<>();
        numbers.put(adder, 1);
        numbers.put(new BigDecimal("1E+7"), 2);
        numbers.put(new AtomicInteger(7), 3);
        assertEquals("{\"5.5\":1,\"10000000\":2,\"7\":3}", encode(numbers));
    }

    @Test
    void mapKeysUseWireFormat() throws Exception {
        Map<Object, Integer> keys = new LinkedHashMap<>();
        keys.put("k", 0);
        keys.put(5, 1);
        keys.put(0.5d, 2);
        keys.put(0.25f, 3);
        keys.put(new BigDecimal("1E+21"), 4);
        keys.put(new BigDecimal("0.0000001"), 5);
        keys.put(LocalDateTime.of(2026, 12, 15, 17, 0, 0, 123_456_789), 6);
        keys.put(LocalDate.of(2026, 12, 15), 7);
        keys.put(Instant.parse("2026-12-15T09:00:00Z"), 8);
        keys.put(OffsetDateTime.parse("2026-12-15T04:00:00-05:00"), 9);
        keys.put(ZonedDateTime.parse("2026-12-15T20:00:00Z"), 10);
        keys.put(Date.from(Instant.parse("2026-12-15T09:00:00.123Z")), 11);
        keys.put(new Timestamp(1797325200000L), 12);
        keys.put(new java.sql.Date(1797364800000L), 13);
        keys.put(calendar(), 14);
        keys.put(sqlDate(1, 1, 1), 15);
        keys.put(sqlDate(9999, 12, 31), 16);
        keys.put(adder(5.5), 17);
        keys.put(new TextNumber("1.10"), 18);
        keys.put(new AtomicInteger(7), 19);

        String expected = "{"
                + "\"k\":0,"
                + "\"5\":1,"
                + "\"0.5\":2,"
                + "\"0.25\":3,"
                + "\"1000000000000000000000\":4,"
                + "\"0.0000001\":5,"
                + "\"2026-12-15 17:00:00.123\":6,"
                + "\"2026-12-15\":7,"
                + "\"2026-12-15 17:00:00\":8,"
                + "\"2026-12-15 17:00:00\":9,"
                + "\"2026-12-16 04:00:00\":10,"
                + "\"2026-12-15 17:00:00.123\":11,"
                + "\"2026-12-15 17:00:00\":12,"
                + "\"2026-12-16\":13,"
                + "\"2026-12-15 17:00:00\":14,"
                + "\"0001-01-01\":15,"
                + "\"9999-12-31\":16,"
                + "\"5.5\":17,"
                + "\"1.10\":18,"
                + "\"7\":19"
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

    private static final String STABLE_BODY = "{"
            + "\"seconds\":\"2026-12-15 17:00:00\","
            + "\"millis\":\"2026-12-15 17:00:00.123\","
            + "\"sqlDate\":\"2026-12-16\","
            + "\"calendar\":\"2026-12-15 17:00:00\","
            + "\"annotated\":{\"zero\":\"2026-12-15 17:00:00\",\"milli\":\"2026-12-15 17:00:00.123\","
            + "\"plainZero\":\"2026-12-15 17:00:00\"}"
            + "}";

    @Test
    void concurrentEncodingKeepsDateFormatStable() throws Exception {
        Map<String, Object> body = stableBody();

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                results.add(pool.submit(() -> encode(body)));
            }
            for (Future<String> result : results) {
                assertEquals(STABLE_BODY, result.get(30, TimeUnit.SECONDS));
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
            assertEquals(STABLE_BODY, new String(encoder.encode(stableBody()), StandardCharsets.UTF_8));
        } finally {
            Locale.setDefault(locale);
            TimeZone.setDefault(zone);
        }
    }

    private static Map<String, Object> stableBody() {
        LocaleOnlyDto annotated = new LocaleOnlyDto();
        annotated.zero = Date.from(Instant.parse("2026-12-15T09:00:00Z"));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("seconds", Date.from(Instant.parse("2026-12-15T09:00:00Z")));
        body.put("millis", Date.from(Instant.parse("2026-12-15T09:00:00.123Z")));
        body.put("sqlDate", new java.sql.Date(1797364800000L));
        body.put("calendar", calendar());
        body.put("annotated", annotated);
        return body;
    }

    static final class IgnoredMethod {
        @JsonIgnore
        public void close() {
        }
    }

    static final class IgnoredGetter {
        @JsonIgnore
        public String getName() {
            return "x";
        }
    }

    @JsonIgnoreProperties({"legacy"})
    static final class IgnoredByName {
    }

    @JsonIgnoreProperties({"legacy"})
    static class EmptyBase {
    }

    static final class EmptySub extends EmptyBase {
    }

    static final class SqlDateField {
        public java.sql.Date d;

        SqlDateField(java.sql.Date d) {
            this.d = d;
        }
    }

    static final class LocaleOnlyDto {
        @JsonFormat(locale = "en_US")
        public Date zero = new Date(1797325200000L);
        @JsonFormat(locale = "en_US")
        public Date milli = new Date(1797325200123L);
        public Date plainZero = new Date(1797325200000L);
    }

    @Test
    void localeOnlyJsonFormatKeepsContractWallClock() throws Exception {
        assertEquals("{\"zero\":\"2026-12-15 17:00:00\",\"milli\":\"2026-12-15 17:00:00.123\","
                + "\"plainZero\":\"2026-12-15 17:00:00\"}", encode(new LocaleOnlyDto()));
    }

    private static Calendar calendar() {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("America/New_York"), Locale.US);
        calendar.setTimeInMillis(1797325200000L);
        return calendar;
    }

    private static DoubleAdder adder(double value) {
        DoubleAdder adder = new DoubleAdder();
        adder.add(value);
        return adder;
    }

    static java.sql.Date sqlDate(int year, int month, int day) {
        return new java.sql.Date(LocalDate.of(year, month, day).atStartOfDay(java.time.ZoneOffset.UTC)
                .toInstant().toEpochMilli());
    }

    private static String encode(Object body) throws Exception {
        return new String(new JacksonBodyEncoder().encode(body), StandardCharsets.UTF_8);
    }
}
