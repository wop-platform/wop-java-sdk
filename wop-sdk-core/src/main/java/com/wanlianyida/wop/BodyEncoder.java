package com.wanlianyida.wop;

import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * 请求 body 编码 SPI：把 DTO / Map / List 等对象编码为线上报文字节。
 * <p>
 * 商户经 {@link WopClient} 的 Object 重载传入对象 body 时，SDK 调用本编码器得到
 * 线上字节，digest 覆盖编码结果；编码失败在签名与任何网络 IO 之前抛出。
 * 编码器由 classpath 上的适配器模块提供（{@code wop-sdk-jackson}），或经
 * {@link WopClient.Builder#bodyEncoder} 显式指定。
 * <p>
 * 实现可以是无状态的，也可捕获商户自己的序列化配置（如自定义 ObjectMapper）。
 * 依赖方向为 适配器 → core，故发现走 ServiceLoader：适配器模块经
 * {@code META-INF/services/com.wanlianyida.wop.BodyEncoder} 注册实现。
 */
@FunctionalInterface
public interface BodyEncoder {

    /**
     * 编码对象 body；返回值即线上报文字节（不得再二次编码）。
     *
     * @param body 非 null 的业务对象（DTO / Map / List / 数组等）
     * @return 线上报文字节；空数组按无 body 处理（D2）
     * @throws Exception 编码失败（循环引用、不可序列化类型等）；SDK 包装为
     *                   {@link WopError}（category=configuration）并保留原因
     */
    byte[] encode(Object body) throws Exception;

    /**
     * 发现 classpath 上的 BodyEncoder（线程上下文 ClassLoader 优先，回退本类 ClassLoader，
     * 与 {@link TransportFactory#discover()} 同一 classpath 读取约定）。
     */
    static BodyEncoder discover() {
        ClassLoader tccl = Thread.currentThread().getContextClassLoader();
        if (tccl != null) {
            try {
                return discover(tccl);
            } catch (WopError e) {
                if (!e.getMessage().startsWith("classpath 未发现 BodyEncoder")) {
                    throw e;
                }
            }
        }
        return discover(BodyEncoder.class.getClassLoader());
    }

    /**
     * 显式 ClassLoader 版本（测试与隔离类加载环境使用）：恰一即用，零个与多个均 fail-fast。
     */
    static BodyEncoder discover(ClassLoader classLoader) {
        List<BodyEncoder> found = new ArrayList<>();
        try {
            for (BodyEncoder encoder : ServiceLoader.load(BodyEncoder.class, classLoader)) {
                found.add(encoder);
            }
        } catch (ServiceConfigurationError e) {
            Throwable cause = e.getCause();
            String detail = cause == null ? "" : "（原因：" + cause + "）";
            throw WopError.configuration("BodyEncoder SPI 注册项加载失败: " + e.getMessage() + detail
                    + "；若使用 wop-sdk-jackson 请自行引入 jackson-databind", e);
        }
        if (found.isEmpty()) {
            throw WopError.configuration("classpath 未发现 BodyEncoder（查找方式：META-INF/services/"
                    + BodyEncoder.class.getName() + "）；请引入 wop-sdk-jackson 模块");
        }
        if (found.size() == 1) {
            return found.get(0);
        }
        List<String> names = new ArrayList<>();
        for (BodyEncoder encoder : found) {
            names.add(encoder.getClass().getName());
        }
        throw WopError.configuration("classpath 存在多个 BodyEncoder（" + String.join(", ", names)
                + "）；请经 WopClient.Builder.bodyEncoder 显式指定");
    }
}
