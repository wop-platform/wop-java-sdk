package com.wanlianyida.wop;

/** 构造期抛 NoClassDefFoundError，模拟 wop-sdk-jackson 缺 jackson-databind 的加载失败。 */
public final class MissingDependencyBodyEncoder implements BodyEncoder {

    public MissingDependencyBodyEncoder() {
        throw new NoClassDefFoundError("com/fasterxml/jackson/databind/ObjectMapper");
    }

    @Override
    public byte[] encode(Object body) {
        return new byte[0];
    }
}
