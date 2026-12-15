package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.util.JsonGeneratorDelegate;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.text.FieldPosition;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Function;

final class WireFormat {

    private static final TimeZone ZONE = TimeZone.getTimeZone("GMT+08:00");

    private static final ZoneId ZONE_ID = ZONE.toZoneId();

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private static final DateTimeFormatter MILLI = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);

    private static final JsonSerializer<Object> UNENCODABLE = new JsonSerializer<Object>() {
        @Override
        public void serialize(Object value, JsonGenerator generator, SerializerProvider provider) {
            throw new IllegalArgumentException("类型 " + value.getClass().getName() + " 不能编码为 JSON");
        }
    };

    private WireFormat() {
    }

    static ObjectMapper defaultMapper() {
        ObjectMapper mapper = new ObjectMapper(new FiniteJsonFactory());
        mapper.configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        mapper.setTimeZone(ZONE);
        mapper.setDateFormat(new WireDateFormat());
        mapper.registerModule(module());
        return mapper;
    }

    private static Module module() {
        SimpleModule module = new SimpleModule();
        register(module, LocalDateTime.class, WireFormat::dateTime);
        register(module, LocalDate.class, DATE::format);
        register(module, Instant.class, WireFormat::instant);
        register(module, OffsetDateTime.class, t -> instant(t.toInstant()));
        register(module, ZonedDateTime.class, t -> instant(t.toInstant()));
        module.addKeySerializer(Date.class, new TextSerializer<>(Date.class, d -> instant(d.getTime()), true));
        module.addKeySerializer(BigDecimal.class, new TextSerializer<>(BigDecimal.class, BigDecimal::toPlainString, true));
        module.setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public JsonSerializer<?> modifySerializer(SerializationConfig config, BeanDescription beanDesc,
                                                      JsonSerializer<?> serializer) {
                return isUnencodable(beanDesc.getBeanClass()) ? UNENCODABLE : serializer;
            }
        });
        return module;
    }

    private static boolean isUnencodable(Class<?> type) {
        return type.isSynthetic() || Proxy.isProxyClass(type) || AutoCloseable.class.isAssignableFrom(type);
    }

    private static <T> void register(SimpleModule module, Class<T> type, Function<T, String> text) {
        module.addSerializer(type, new TextSerializer<>(type, text, false));
        module.addKeySerializer(type, new TextSerializer<>(type, text, true));
    }

    private static String dateTime(LocalDateTime time) {
        return (time.getNano() == 0 ? SECOND : MILLI).format(time);
    }

    private static String instant(Instant instant) {
        return instant(instant, ZONE_ID);
    }

    private static String instant(Instant instant, ZoneId zone) {
        return dateTime(LocalDateTime.ofInstant(instant, zone));
    }

    private static String instant(long epochMilli) {
        return instant(Instant.ofEpochMilli(epochMilli));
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

        private static IllegalArgumentException nonFinite(double value) {
            return new IllegalArgumentException("非有限浮点数 " + value + " 不能编码为 JSON");
        }
    }

    private static final class WireDateFormat extends SimpleDateFormat {
        WireDateFormat() {
            super("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT);
        }

        @Override
        public StringBuffer format(Date date, StringBuffer toAppendTo, FieldPosition fieldPosition) {
            return toAppendTo.append(instant(date.toInstant(), getTimeZone().toZoneId()));
        }
    }
}
