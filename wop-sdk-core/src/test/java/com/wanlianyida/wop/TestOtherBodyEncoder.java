package com.wanlianyida.wop;

/**
 * 第二个测试编码器：仅用于「多实现 fail-fast」态（与 {@link TestBodyEncoder} 同时注册）。
 */
public final class TestOtherBodyEncoder implements BodyEncoder {

    @Override
    public byte[] encode(Object body) {
        return new byte[]{'x'};
    }
}
