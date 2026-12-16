package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.util.JsonGeneratorDelegate;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanSerializerBuilder;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.function.Function;

final class WireFormat {

    private static final ZoneOffset ZONE_ID = ZoneOffset.ofHours(8);
    private static final int MAX_BIG_DECIMAL_SCALE = 9999;
    private static final String EMPTY_OBJECT_SERIALIZER =
            "com.fasterxml.jackson.databind.ser.std.ToEmptyObjectSerializer";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private static final DateTimeFormatter MILLI = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);

    private static final JsonSerializer<Object> UNENCODABLE = new JsonSerializer<Object>() {
        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) {
            throw new IllegalArgumentException("类型 " + value.getClass().getName() + " 不能编码为 JSON");
        }
    };

    private static final JsonSerializer<Object> FINITE_KEY = new JsonSerializer<Object>() {
        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
            double number = ((Number) value).doubleValue();
            if (!Double.isFinite(number)) {
                throw nonFinite(number);
            }
            generator.writeFieldName(value.toString());
        }
    };

    private static final JsonSerializer<Object> NUMBER_KEY = new JsonSerializer<Object>() {
        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
            String text = value.toString();
            requireJsonNumber(text);
            generator.writeFieldName(text);
        }
    };

    private static final JsonSerializer<Object> BIGDECIMAL_KEY = new JsonSerializer<Object>() {
        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) throws IOException {
            BigDecimal decimal = (BigDecimal) value;
            int scale = decimal.scale();
            if (scale < -MAX_BIG_DECIMAL_SCALE || scale > MAX_BIG_DECIMAL_SCALE) {
                throw new IllegalArgumentException("BigDecimal 的 scale " + scale + " 超出 -9999 至 9999 范围");
            }
            generator.writeFieldName(decimal.toPlainString());
        }
    };

    private WireFormat() {
    }

    static ObjectMapper defaultMapper() {
        ObjectMapper mapper = new ObjectMapper(new FiniteJsonFactory());
        mapper.configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);
        mapper.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);
        mapper.registerModule(module());
        return mapper;
    }

    private static Module module() {
        SimpleModule module = new SimpleModule();
        register(module, LocalDateTime.class, WireFormat::dateTime);
        register(module, LocalDate.class, WireFormat::date);
        register(module, Instant.class, WireFormat::instant);
        register(module, OffsetDateTime.class, t -> instant(t.toInstant()));
        register(module, ZonedDateTime.class, t -> instant(t.toInstant()));
        register(module, Date.class, t -> instant(t.getTime()));
        register(module, java.sql.Date.class,
                t -> date(Instant.ofEpochMilli(t.getTime()).atZone(ZONE_ID).toLocalDate()));
        register(module, Calendar.class, t -> instant(t.getTimeInMillis()));
        module.addSerializer(java.sql.Time.class, UNENCODABLE);
        module.addKeySerializer(java.sql.Time.class, UNENCODABLE);
        module.addKeySerializer(BigDecimal.class, BIGDECIMAL_KEY);
        module.setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public BeanSerializerBuilder updateBuilder(SerializationConfig config, BeanDescription beanDesc,
                                                       BeanSerializerBuilder builder) {
                Class<?> type = beanDesc.getBeanClass();
                if (builder.hasProperties() || builder.getAnyGetter() != null || !hasInstanceFields(type)) {
                    return builder;
                }
                return new BeanSerializerBuilder(beanDesc) {
                    @Override
                    public JsonSerializer<?> build() {
                        return UNENCODABLE;
                    }
                };
            }

            @Override
            public JsonSerializer<?> modifySerializer(SerializationConfig config, BeanDescription beanDesc,
                                                      JsonSerializer<?> serializer) {
                return isRejected(beanDesc.getBeanClass(), serializer) ? UNENCODABLE : serializer;
            }

            @Override
            public JsonSerializer<?> modifyKeySerializer(SerializationConfig config, JavaType keyType,
                                                         BeanDescription beanDesc, JsonSerializer<?> serializer) {
                Class<?> type = keyType.getRawClass();
                if (isRejected(type, serializer)) {
                    return UNENCODABLE;
                }
                if (serializer instanceof TextSerializer || serializer == BIGDECIMAL_KEY) {
                    return serializer;
                }
                if (type == Double.class || type == Float.class) {
                    return FINITE_KEY;
                }
                return Number.class.isAssignableFrom(type) ? NUMBER_KEY : serializer;
            }
        });
        return module;
    }

    private static boolean isRejected(Class<?> type, JsonSerializer<?> serializer) {
        return EMPTY_OBJECT_SERIALIZER.equals(serializer.getClass().getName())
                || isUnencodable(type)
                || isOptional(type)
                || (isJavaTime(type) && !(serializer instanceof TextSerializer));
    }

    private static boolean isUnencodable(Class<?> type) {
        return type.isSynthetic() || Proxy.isProxyClass(type) || AutoCloseable.class.isAssignableFrom(type);
    }

    private static boolean isJavaTime(Class<?> type) {
        return type.getName().startsWith("java.time.");
    }

    private static boolean isOptional(Class<?> type) {
        return type.getName().startsWith("java.util.Optional");
    }

    private static boolean hasInstanceFields(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static <T> void register(SimpleModule module, Class<T> type, Function<T, String> text) {
        module.addSerializer(type, new TextSerializer<>(type, text, false));
        module.addKeySerializer(type, new TextSerializer<>(type, text, true));
    }

    private static String date(LocalDate date) {
        checkYear(date.getYear());
        return DATE.format(date);
    }

    private static String dateTime(LocalDateTime time) {
        checkYear(time.getYear());
        return (time.getNano() == 0 ? SECOND : MILLI).format(time);
    }

    private static void checkYear(int year) {
        if (year < 1 || year > 9999) {
            throw new IllegalArgumentException("年份 " + year + " 超出 yyyy 范围");
        }
    }

    private static String instant(Instant instant) {
        return dateTime(LocalDateTime.ofInstant(instant, ZONE_ID));
    }

    private static String instant(long epochMilli) {
        return instant(Instant.ofEpochMilli(epochMilli));
    }

    private static IllegalArgumentException nonFinite(double value) {
        return new IllegalArgumentException("非有限浮点数 " + value + " 不能编码为 JSON");
    }

    private static final class TextSerializer<T> extends StdSerializer<T> {
        private final Function<T, String> text;
        private final boolean key;

        TextSerializer(Class<T> type, Function<T, String> text, boolean key) {
            super(type);
            this.text = text;
            this.key = key;
        }

        @Override
        public void serialize(T value, JsonGenerator generator, SerializerProvider provider) throws IOException {
            if (key) {
                generator.writeFieldName(text.apply(value));
            } else {
                generator.writeString(text.apply(value));
            }
        }
    }

    private static final class FiniteJsonFactory extends JsonFactory {
        @Override
        public JsonGenerator createGenerator(OutputStream out, JsonEncoding encoding) throws IOException {
            return new FiniteJsonGenerator(super.createGenerator(out, encoding));
        }
    }

    private static final class FiniteJsonGenerator extends JsonGeneratorDelegate {
        FiniteJsonGenerator(JsonGenerator delegate) {
            super(delegate);
        }

        @Override
        public void writeNumber(double value) throws IOException {
            if (!Double.isFinite(value)) {
                throw nonFinite(value);
            }
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(float value) throws IOException {
            if (!Float.isFinite(value)) {
                throw nonFinite(value);
            }
            super.writeNumber(value);
        }

        @Override
        public void writeNumber(String encodedValue) throws IOException {
            requireJsonNumber(encodedValue);
            super.writeNumber(encodedValue);
        }

        @Override
        public void writeNumber(char[] encodedValueBuffer, int offset, int length) throws IOException {
            requireJsonNumber(new String(encodedValueBuffer, offset, length));
            super.writeNumber(encodedValueBuffer, offset, length);
        }
    }

    private static void requireJsonNumber(String text) {
        if (!isJsonNumber(text)) {
            throw new IllegalArgumentException("非 JSON 数字文本 " + text + " 不能编码为 JSON");
        }
    }

    private static boolean isJsonNumber(String text) {
        int length = text.length();
        int i = 0;
        if (i < length && text.charAt(i) == '-') {
            i++;
        }
        if (i >= length) {
            return false;
        }
        char first = text.charAt(i);
        if (first == '0') {
            i++;
        } else if (first >= '1' && first <= '9') {
            i++;
            while (i < length && isDigit(text.charAt(i))) {
                i++;
            }
        } else {
            return false;
        }
        if (i < length && text.charAt(i) == '.') {
            i++;
            if (i >= length || !isDigit(text.charAt(i))) {
                return false;
            }
            while (i < length && isDigit(text.charAt(i))) {
                i++;
            }
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            i++;
            if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            if (i >= length || !isDigit(text.charAt(i))) {
                return false;
            }
            while (i < length && isDigit(text.charAt(i))) {
                i++;
            }
        }
        return i == length;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
