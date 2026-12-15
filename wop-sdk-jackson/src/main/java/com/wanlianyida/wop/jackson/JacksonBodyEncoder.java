package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanlianyida.wop.BodyEncoder;

/**
 * {@link BodyEncoder} 的 Jackson 实现：DTO / Map / List / 数组编码为 UTF-8 JSON 字节。
 * <p>
 * 无参构造使用 {@code new ObjectMapper()}（与商户手写 {@code mapper.writeValueAsBytes(dto)} 同字节）；
 * 需要自定义序列化配置时用 {@link #JacksonBodyEncoder(ObjectMapper)} 传入自己的 mapper，
 * 再经 {@code WopClient.Builder.bodyEncoder} 注入。
 * <p>
 * 经 {@code META-INF/services/com.wanlianyida.wop.BodyEncoder} 注册，classpath 恰一个实现时
 * {@link BodyEncoder#discover()} 直接取用。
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
