# ADR: DTO 请求体经 BodyEncoder SPI 编码，core 保持零第三方依赖

- 状态: Accepted
- 基线: `89162ab`
- 范围: `wop-sdk-core/src/main/java/com/wanlianyida/wop/BodyEncoder.java`（新增）、
  `WopClient.java` 的 Object 重载与 `Builder.bodyEncoder`、新模块 `wop-sdk-jackson/`

## 背景与裁决

商户此前必须自己把 DTO 序列化成 `byte[]` 再传给 `buildRequest` / `execute`，
手写 `getBytes` 与 JSON 序列化既重复又容易与 digest 口径错位。

**裁决**：core 新增函数式接口 `BodyEncoder`（`byte[] encode(Object) throws Exception`），
`WopClient` 增加 4 个 Object 重载，body 按三类归一——`null` 为无 body（D2）、
`byte[]` 与 `String` 按原文上线（String 走 UTF-8，不加 JSON 引号）、其余对象交 `BodyEncoder`
编码为 UTF-8 JSON。编码结果即线上报文字节，digest 与 L2 加密均覆盖该字节序列。
`BodyEncoder` 实现可无状态，也可捕获商户自己的 `ObjectMapper`（自定义命名策略、模块、
日期格式等），经 `Builder.bodyEncoder` 注入。

**不做**：

- 不在 core 内手写 JSON 序列化器，也不把 jackson 加为 core 的编译或运行依赖。
  core 的运行时依赖仍是 BouncyCastle 一项；JSON 编码能力经 SPI + 适配器模块引入。
- 不改 `verifyResponse` / `verifyCallback`，响应侧仍只接受原始字节与字符串，不做 DTO 解码。
- 不改既有 `byte[]` 重载的签名与行为，`null` 字面量与 `byte[]` 实参仍绑定 `byte[]` 重载。

### 摘要对象仍是线上原始报文字节

本裁决不改变 [ADR-0001](0001-comment-decisions-all.md) 已冻结的口径：摘要对象是线上原始报文字节
（`9020feaa4f64`、`8a88267124cb`），不是业务对象序列化结果；空 body 归一为无 body
（`726a08381888`），digest 头缺席。DTO 路径只是把「序列化」这一步从商户搬到 SDK，
序列化产物照样是线上字节，故 digest 覆盖它，与既有 `byte[]` 调用方逐字节同源。

### 发现方式与失败语义

`BodyEncoder.discover()` 走 `ServiceLoader`，与 `TransportFactory` 同一形态（线程上下文
ClassLoader 优先，零 factory 时回退定义类加载器；恰一即用，零个与多个均 fail-fast）。
适配器 → core 是唯一合法依赖方向，故 core 不能反向 `new` 适配器实现。

- classpath 无 `BodyEncoder` 而 body 为对象：抛既有 `WopError`（`category=configuration`），消息指明需引入
  `wop-sdk-jackson` 模块；绝不回退 `toString()`（会静默产出错误报文）。
- 编码失败（循环引用、不可序列化类型）：在签名与任何网络 IO 之前抛 `WopError`（`category=configuration`）并保留原因。
- 多个 `BodyEncoder` 并存：fail-fast 并列出全部实现类名，逃生口是 `Builder.bodyEncoder` 显式指定。

出向本地错误统一用 `WopError` 而非 `WopSdkException`：`WopError.Category` 是跨语言闭集，商户按
`category` 编程；同构先例是 `TransportFactory` 的 SPI 发现失败。`WopSdkException` 仍只用于传输层。

`WopClient` 在 `Builder` 未注入编码器时惰性发现并缓存（`volatile` 字段），
因此不带编码器构造的 client 在 classpath 后续出现适配器时仍可用。

### 跨语言口径

不做跨语言 JSON 字节相等承诺，也不新增跨语言黄金向量：各语言用各自标准 JSON 编码器，
摘要与签名覆盖的是各自编码后的字节，协议层只要求同一请求内自洽。
十进制与日期时间的线上形态由 [ADR-0004](0004-encoding-fidelity.md) 改为跨语言契约，本节对其不再适用。

## 证据

### 1. 归一与摘要（`wop-sdk-core`）

```bash
mvn -B -ntp -pl wop-sdk-core verify
```

`WopClientBodyTest` 断言：DTO 的 `wireBody()` 等于编码器输出；`x-wop-content-digest` 等于
测试内用 `MessageDigest` 独立算出的 SHA-256（不复用 SDK 的 digest 助手）；`wireBody()` 反解
JSON 等于输入对象；`@JsonProperty` 改名字段（非空值）生效；String 原文无引号；
`null` / 空 `byte[]` / 空 String 无 digest 头；L2 解密明文等于 JSON 字节；
`null` 字面量在编译期绑定 `byte[]` 重载（扫描调用点 class 文件的方法描述符）。

### 2. 发现与隔离（`BodyEncoderDiscoveryTest`）

用独立 `URLClassLoader` 构造零实现、单实现、多实现、损坏注册四种 classpath，
断言零实现报错文案含 `wop-sdk-jackson`、多实现列出全部类名、损坏注册保留原因为 cause，
四态均断言 `category == configuration`。

### 3. Jackson 适配器（`wop-sdk-jackson`）

```bash
mvn -B -ntp -pl wop-sdk-jackson verify
```

`JacksonBodyEncoderTest` 断言：无参构造与商户手写 `mapper.writeValueAsBytes(dto)` 同字节
（[ADR-0004](0004-encoding-fidelity.md) 之后限 String / int 字段的 DTO）；
`@JsonProperty` 改名生效；注入自定义命名策略的 mapper 生效；`null` mapper 被拒；
SPI 注册可被 `BodyEncoder.discover()` 发现；DTO 经 `WopClient` 后 digest 等于测试内独立算出的 SHA-256。
