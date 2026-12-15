package com.wanlianyida.wop;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 测试编码器：经 core 测试 classpath 的 META-INF/services 注册（与
 * {@link TestAlphaTransportFactory} 同一手法），使「恰一即用」与 TCCL 回退态可测。
 */
public final class TestBodyEncoder implements BodyEncoder {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public byte[] encode(Object body) throws Exception {
        return MAPPER.writeValueAsBytes(body);
    }
}
