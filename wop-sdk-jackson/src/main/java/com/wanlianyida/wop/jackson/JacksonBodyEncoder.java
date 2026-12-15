package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanlianyida.wop.BodyEncoder;

/**
 * {@link BodyEncoder} 的 Jackson 实现：DTO / Map / List / 数组编码为 UTF-8 JSON 字节。
 * <p>
 * 无参构造的编码结果与商户手写 {@code mapper.writeValueAsBytes(body)} 同字节；自定义序列化配置用
 * {@link #JacksonBodyEncoder(ObjectMapper)} 注入 mapper。
 */
public final class JacksonBodyEncoder implements BodyEncoder {

    private final ObjectMapper mapper;

    /** 以默认配置的 ObjectMapper 构造。 */
    public JacksonBodyEncoder() {
        this(new ObjectMapper());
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
