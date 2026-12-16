package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanlianyida.wop.BodyEncoder;

/**
 * {@link BodyEncoder} 的 Jackson 实现：DTO / Map / List / 数组编码为 UTF-8 JSON 字节。
 * <p>
 * 无参构造的 mapper 按平台线上格式编码十进制与日期时间，NaN、Infinity 与无法编码的值抛错；
 * 需要其他序列化配置时用 {@link #JacksonBodyEncoder(ObjectMapper)} 注入 mapper。
 */
public final class JacksonBodyEncoder implements BodyEncoder {

    private final ObjectMapper mapper;

    /** 以平台线上格式的默认 ObjectMapper 构造。 */
    public JacksonBodyEncoder() {
        this(WireFormat.defaultMapper());
    }

    /** 以商户自己的 mapper 构造（自定义命名策略、模块、日期格式等）。 */
    public JacksonBodyEncoder(ObjectMapper mapper) {
        if (mapper == null) {
            throw new IllegalArgumentException("mapper 为空");
        }
        this.mapper = mapper;
    }

    @Override
    public byte[] encode(Object body) throws Exception {
        return mapper.writeValueAsBytes(body);
    }
}
