package com.wanlianyida.wop;

/**
 * 请求 body 编码 SPI：把 DTO / Map / List 等对象编码为线上报文字节。
 * <p>
 * 商户经 {@link WopClient} 的 Object 重载传入对象 body 时，SDK 调用本编码器得到
 * 线上字节，digest 覆盖编码结果；编码失败在签名与任何网络 IO 之前抛出。
 * 编码器由 classpath 上的适配器模块提供（{@code wop-sdk-jackson}），或经
 * {@link WopClient.Builder#bodyEncoder} 显式指定。
 * <p>
 * 实现可以是无状态的，也可捕获商户自己的序列化配置（如自定义 ObjectMapper）。
 */
@FunctionalInterface
public interface BodyEncoder {

    /**
     * 编码对象 body；返回值即线上报文字节（不得再二次编码）。
     *
     * @param body 非 null 的业务对象（DTO / Map / List / 数组等）
     * @return 线上报文字节；空数组按无 body 处理（D2）
     * @throws Exception 编码失败（循环引用、不可序列化类型等）；SDK 包装为
     *                   {@link WopSdkException} 并保留原因
     */
    byte[] encode(Object body) throws Exception;
}
