# wop-java-sdk

[![CI](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml/badge.svg)](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml) [![License: MIT](https://img.shields.io/github/license/wop-platform/wop-java-sdk)](LICENSE) [![Release](https://img.shields.io/github/v/release/wop-platform/wop-java-sdk)](https://github.com/wop-platform/wop-java-sdk/releases) [![Maven Central](https://img.shields.io/maven-central/v/com.wanlianyida/wop-java-sdk)](https://central.sonatype.com/artifact/com.wanlianyida/wop-java-sdk)
[![Java 8+](https://img.shields.io/badge/java-8%2B-orange?logo=openjdk&logoColor=white)](https://openjdk.org/) [![Coverage](https://img.shields.io/badge/coverage-100%25%20(gate)-yellow)](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml) [![Gherkin](https://img.shields.io/badge/bdd-19%20scenarios-orange)](wop-sdk-core/src/test/resources/features/wop-sdk-usage.feature) ![CodeRabbit Pull Request Reviews](https://img.shields.io/coderabbit/prs/github/wop-platform/wop-java-sdk?utm_source=oss&utm_medium=github&utm_campaign=wop-platform%2Fwop-java-sdk&labelColor=171717&color=FF570A&link=https%3A%2F%2Fcoderabbit.ai&label=CodeRabbit+Reviews)


> **WOP · 万联易达开放平台** 官方 Java SDK —— 协议与黄金向量真源：[wop-specs](https://github.com/wop-platform/wop-specs)

WOP 网关商户侧官方 Java 客户端：封装协议核心（签名 / 摘要 / L2 数字信封 / 验签解密），
商户无需理解 canonicalRequest、套件推导与线上字节格式即可安全对接。

- 协议真源：[crypto-strategy-spec.md](https://github.com/wop-platform/wop-specs/blob/main/crypto/crypto-strategy-spec.md)（v0.4-draft）+ [wop-sdk-spec.md](https://github.com/wop-platform/wop-specs/blob/main/docs/specs/wop-sdk-spec.md)（v1.0-ratified）
- 向量真源：[crypto-vectors.json](https://github.com/wop-platform/wop-specs/blob/main/crypto/crypto-vectors.json)（构建期按 commit SHA 钉版拉取 + sha256 校验，本仓不保留副本）
- JDK 8+，Maven 多模块（`groupId: com.wanlianyida`，版本 0.6.0-jdk15on.1；unirest 适配器运行时要求 Java 11+，JDK 8 用户请用 okhttp/jdkhttp 适配器）
- 运行时依赖仅 BouncyCastle（国密 SM2/SM3/SM4 唯一路径）；本发行线使用 `bcprov-jdk15on`

| 模块 | 说明 |
|------|------|
| `wop-sdk-core` | 协议核心：套件解析、canonicalRequest、`x-wop-sign` 加验签、`x-wop-content-digest`、L2 数字信封、F6 校验顺序、I7 错误模糊化；含 `Transport` 抽象 |
| `wop-sdk-jackson` | Jackson `BodyEncoder` 适配器：DTO / Map / List 编码为 UTF-8 JSON（jackson-databind 依赖 `provided`，商户自带版本；默认 mapper 按平台契约编码十进制与日期时间） |
| `wop-sdk-okhttp` | OkHttp 适配器（okhttp 依赖 `provided`，商户自带版本） |
| `wop-sdk-jdkhttp` | `HttpURLConnection` 适配器（零额外依赖、Java 8 floor；仅标准方法集，PATCH 等扩展方法见模块 javadoc） |
| `wop-sdk-unirest` | Kong Unirest 4.x 适配器（unirest-java-core 依赖 `provided`，商户自带版本；运行时要求 Java 11+，上游 4.x 字节码 major 55） |

支持套件：`WOP-RSA2048-SHA256` / `WOP-RSA3072-SHA256` / `WOP-RSA4096-SHA256` / `WOP-SM2-SM3`。

> **发行线选择（重要）**：SDK 提供两条 BouncyCastle 依赖线，二者**不可同时出现在同一 classpath**（`jdk15on` 与 `jdk18on` 是不同 artifact、同名包）。
>
> | 发行线 | 坐标版本 | 适用项目 |
> |---|---|---|
> | `jdk15on`（本分支） | `0.3.0-jdk15on.1` | 已有 `bcprov-jdk15on`（≥1.65）的老项目，无需排除任何依赖 |
> | `jdk18on`（main） | `0.3.0` | 无 BC 依赖、或已使用 `bcprov-jdk18on` 的项目 |
>
> 选择规则：运行 `mvn dependency:tree -Dincludes=org.bouncycastle`，看到 `bcprov-jdk15on` 就用本发行线，否则用 `main` 发行线。`jdk15on` 分支已停止安全维护（1.70 为最后一版），新项目优先选择 `jdk18on` 线。
>
> 使用本发行线请**锁定精确版本**：`0.3.0-jdk15on.1` 在 Maven 排序中低于 18on 线的 `0.3.0`，Renovate/Dependabot 会提示跨线升级，接受后会重新引入两个 BC jar。完整的升级限制配置与维护约定见 [docs/release-lines.md](docs/release-lines.md)，安全边界见 [SECURITY.md](SECURITY.md)。

> **JDK 适配器内存画像（`wop-sdk-jdkhttp`）**：请求体经 `HttpURLConnection` 默认缓冲模式发送——streaming 模式遇 401/407 挑战会丢弃错误响应体（`getErrorStream()` 恒 null），缓冲是唯一正确解——发送期间峰值内存约为请求体字节数的 2 倍；响应侧仍为 11MB 流式读取。超大请求体场景建议改用 okhttp/unirest 适配器。

## 配置层一站式接入（wop-sdk-config-spec）

商户可通过 JSON 配置文件 + `defaultClient().execute(...)` 一行完成签名、HTTP 发送与验签解密。

```xml
<!-- core + 传输模块之一（通常 jdkhttp） -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-jdkhttp</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
```

`config/wopSdkConfig.json`（外置部署，勿提交密钥）示例字段：`appKey`、`suite`、双钥、`serverRoot`、
可选 `backupServerRoots` 与 `httpClient`（`connectTimeout` / `readTimeout` / `maxRetryCount`）。

Failover 候选为 `[serverRoot] ++ backupServerRoots`（去重保序）。仅连接阶段失败（DNS 不可达 /
连接拒绝 / 路由不可达 / 连接超时）切下一台，读超时与任何 HTTP 状态码都不重试；上限
`1 + min(maxRetryCount, 候选数 - 1)`。自定义 Transport 仅实现单参 `send` 时降级为单次投递。

```bash
export WOP_SDK_CONFIG=/etc/wop/wopSdkConfig.json
# 或 JVM 优先级更高：
java -Dwop.sdk.config.file=/etc/wop/wopSdkConfig.json -jar app.jar
# 多传输模块共存时显式指定：
java -Dwop.transport=jdkhttp -jar app.jar
```

```java
import com.wanlianyida.wop.VerifyResult;
import com.wanlianyida.wop.WopClient;
import com.wanlianyida.wop.SecurityLevel;

VerifyResult result = WopClient.defaultClient().execute(
        "POST", "/gateway/order/create", body, SecurityLevel.L0);
// 非 2xx → WopGatewayResponseException（含 statusCode/body）
// 密钥轮换：WopSdkConfigLoader.clearCache(); WopClient.resetDefault();
```

程序化构造（与 JSON 校验等价）：

```java
WopClient client = WopClient.builder()
        .appKey("app_001").suite("WOP-RSA2048-SHA256")
        .merchantPrivateKey(merchantPrivateKey).platformPublicKey(platformPublicKey)
        .serverRoot("https://gw.example.com/gateway")
        .build();
```

请求级覆盖：`WopRequestOptions.builder().appKey(...).serverRoot(...).build()` 传入
`execute(..., options)` / `buildRequest(..., options)` / `verifyCallback(..., options)`。

**破坏性变更（网关地址拒绝文案）**：`serverRoot`、`backupServerRoots` 各项与请求级覆盖的 `serverRoot` 被拒时，
`WopError` 消息不再回显凭据（JSON 配置与程序化构造同口径）：含 userinfo 的地址报 `<字段> 不得含 user-info`，
只带 host（解析不出 host 时不带）；非 HTTPS、含 query/fragment 的地址回显时剥离 userinfo；原串含 `@` 但解析不出
host 的地址（如 `https:/user:pw@host`）只报类别、不回显地址；不含 `@` 的地址仍回显原值。

ISV 子商户身份（D-13）：代子商户调用业务 API 时，按请求传 `subMchId`（值 = 子商户 `plf_co_id`）：

```java
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", body, SecurityLevel.L0,
        WopRequestOptions.builder().subMchId("PLF-SUB-001").build());
```

SDK 自动写入 `x-wop-sub-mch-id` 并纳入 `x-wop-sign` 的 signedHeaders（仅首尾 ASCII 空格会被
trim；可打印 ASCII、无内部空白、≤128 字符，控制字符含 tab/换行即便在首尾也在构造期拒绝）。
**网关前置**：需网关已部署 ISV D-13 版本且该应用灰度放行，才会按子商户身份鉴权；在此之前携带
该头会被网关忽略（按应用自身身份执行），请勿在网关就绪前启用。
不传 = 应用自身身份，头缺席，行为与旧版逐字节一致。

> **Unirest 适配器（K9）**：`connectTimeout` 为实例级，请求级 connect 覆盖不生效；`readTimeout` 可按请求设置。

## 快速开始（分步 API）

```xml
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-core</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>

<!-- 可选适配器（三选一）：okhttp / unirest 的客户端依赖 scope=provided（商户自带版本，unirest 即 com.konghq:unirest-java-core） / jdkhttp 零额外依赖。unirest 适配器默认自建 UnirestInstance，长期运行建议经构造器注入复用单例并统一关闭。适配器经 META-INF/services 注册，可由 core 的 TransportFactory.discover()（ServiceLoader）解析——要求 classpath 恰一适配器，零/多均以配置错误 fail-fast -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-okhttp</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
<!-- 或 -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-jdkhttp</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
<!-- 或 -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-unirest</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>

<!-- 可选：body 传 DTO 对象时需要的编码器（jackson-databind 依赖 scope=provided，商户自带版本）。
     byte[] / String / null body 不需要它 -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-jackson</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
```

```java
WopClient client = WopClient.builder()
        .appKey("app_001")
        .suite("WOP-RSA2048-SHA256")            // 或 WOP-RSA3072/4096-SHA256 / WOP-SM2-SM3
        .merchantPrivateKey(merchantPrivateKey)  // PEM 或 Base64 单行
        .platformPublicKey(platformPublicKey)
        .build();

// 1) 构造请求（headers + wireBody，零网络 IO）
byte[] body = "{\"orderId\":\"W1\"}".getBytes(StandardCharsets.UTF_8);
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", body, SecurityLevel.L0);

// 2) 发送（自带 HTTP 栈时直接消费 draft；否则用官方适配器）
Transport transport = new OkHttpTransport("https://gw.example.com");
// 或免导入经 SPI 发现（classpath 恰一适配器）：TransportFactory.discover().create("https://gw.example.com")
TransportResponse response = transport.send(draft);

// 3) 校验响应（F6 顺序：验签 → digest 复核 → DEK 解包 → alg 族比对 → bulk 解密）
VerifyResult result = client.verifyResponse(response, draft);
if (result.ok()) {
    System.out.println(result.plaintextAsUtf8());
} else {
    System.out.println(result.message());   // 验签/解密失败对外模糊（I7）
}
```

## 指定 API 环境或版本

已获 API 授权的商户可为单次请求选择以下一项。

- 按环境调用时，`x-wop-api-env` 可选 `prod`、`gray`、`draft`。例如 `WopRequestOptions.builder().apiEnv(WopRequestOptions.ApiEnvironment.DRAFT).build()`。
- 按版本调用时，`x-wop-api-ver` 使用 API 业务版本号（1 至 2147483647），请勿填写版本记录 ID。例如 `WopRequestOptions.builder().apiVer(8).build()`。

SDK 在签名完成后追加所选请求头，两个头均不参与签名。先设置其他请求选项，选择路由后调用 `build()`。省略路由时沿用默认路由。网关地址和 API 路径保持不变。

## body 传 DTO（无需手写 `getBytes`）

`buildRequest` / `execute` 的 Object 重载按三类归一：`null` 为无 body（D2）；
`byte[]` 与 `String` 按原文发送（String 走 UTF-8，**不**加 JSON 引号）；其余对象交给
`BodyEncoder` 编码为 UTF-8 JSON，digest 与 L2 加密覆盖编码后的字节。

```java
// classpath 上有 wop-sdk-jackson 时经 ServiceLoader 自动发现
WopClient client = WopClient.builder()
        .appKey("app_001").suite("WOP-RSA2048-SHA256")
        .merchantPrivateKey(merchantPrivateKey).platformPublicKey(platformPublicKey)
        .bodyEncoder(new JacksonBodyEncoder())  // 可选
        .build();

OrderCreateBody dto = new OrderCreateBody("W1", 100);
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", dto, SecurityLevel.L0);
```

### 默认编码规则

`new JacksonBodyEncoder()` 使用默认 mapper。默认 mapper 按平台契约（wop-specs 附录 O6）编码下表各类型。

| 类型 | 线上形态 |
|---|---|
| `BigDecimal` | 原 digits 的 JSON number，不带指数：`1.10`、`0.0000001`；`1E+21` 输出 `1000000000000000000000`。平铺受 Jackson `StreamWriteConstraints` 默认 scale 范围（-9999 至 9999）限制：`1E+9999` 与 `1E-9999` 通过，`1E+10000` 与 `1E-10000` 编码失败 |
| `float` / `double` | Java 最短往返表示，不改写，可以带指数 |
| `LocalDateTime`、`LocalDate`、`Instant`、`OffsetDateTime`、`ZonedDateTime`、`java.util.Date`、`Calendar`、`java.sql.Timestamp`、`java.sql.Date` | `yyyy-MM-dd HH:mm:ss`；亚秒非零时追加 `.SSS`，更细部分截断；带时区的值换算到 +08:00 墙钟；`LocalDate` 与 `java.sql.Date` 为 `yyyy-MM-dd`（按 +08:00 日历日）；年份不在 1 至 9999 编码失败 |
| `NaN`、`+Infinity`、`-Infinity`（含 `DoubleAdder` 与自定义 `Number` 的文本） | 编码失败 |
| lambda、方法引用、动态代理、`AutoCloseable` 类型、循环引用、`java.time` 包中上表以外的类型（`LocalTime`、`Duration`、`Period`、`ChronoUnit` 等，含子包）、`java.sql.Time` | 编码失败 |
| 继承链上没有任何实例字段的类（零属性的类、`new Object()`、匿名空类、零分量的 record、仅 static 字段或普通方法、带 `@JsonIgnore` 方法或 getter 与 `@JsonIgnoreProperties` 的零字段类） | `{}` |
| 有实例字段但没有任何可见属性的类（全是 private 且没有 getter，属性全被 `@JsonIgnore` / `@JsonIgnoreProperties` 丢弃，或 `transient` 字段） | 编码失败 |

- 上表的日期时间类型与 `BigDecimal` 作 Map 键时输出同一文本；键位置与值位置遵守同一套拒绝规则（非有限的 `Double` / `Float` 键、拒绝类型作键都编码失败）。`Number` 子类作键同样校验：`DoubleAdder`、自定义 `Number` 的 `toString()` 不是 JSON 数字（如 `NaN`）就编码失败，有限值照常输出数字文本。`Optional`、`OptionalInt`、`OptionalLong`、`OptionalDouble` 在值位置与 Map 键位置都编码失败；`BigDecimal` 键与值位置同样校验 scale 范围（`1E+9999`、`1E-9999` 放行，超出 ±9999 编码失败）。
- 上表类型的输出不随 JVM 默认时区与地区变化。
- `null`、空 Map、空集合保持原样（`null`、`{}`、`[]`）。
- 上表的日期时间类型忽略 `@JsonFormat`；需要自定义格式时注入自己的 mapper。
- `@JsonRawValue` 与自定义序列化器输出的内容由调用方负责，默认 mapper 不校验。

### 自定义 mapper 接管

需要其他序列化配置时注入自己的 mapper。SDK 不改动注入的 mapper；线上字节与哪些值编码失败由该 mapper 决定。
例如注入 `new ObjectMapper()` 时，零属性的类按 Jackson 默认行为编码失败；注入关闭 `FAIL_ON_EMPTY_BEANS`
的 mapper 才输出 `{}`。

```java
ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());  // jackson-datatype-jsr310 由商户自带
WopClient client = WopClient.builder()
        .appKey("app_001").suite("WOP-RSA2048-SHA256")
        .merchantPrivateKey(merchantPrivateKey).platformPublicKey(platformPublicKey)
        .bodyEncoder(new JacksonBodyEncoder(mapper))
        .build();
```

编码失败（循环引用、不可序列化类型、非有限值、上表拒绝类型）在签名与任何网络 IO 之前抛 `WopError`
（`category=configuration`，保留原因链）；classpath 无 `BodyEncoder` 且 body 为对象时同样抛 `WopError`
并指明需引入 `wop-sdk-jackson`，绝不回退 `toString()`。

`wop-sdk-jackson` 以 Jackson 2.18.11 构建与测试，`jackson-databind` 由商户自带（`provided`）。默认编码规则按 Jackson 版本分三档：

- **2.16 及以上**：满足完整契约（2.16.1、2.17.2、2.19.4、2.21.4、2.22.3 全部通过；自引用容器由 Jackson 的嵌套深度约束（默认 1000 层）拒绝，抛 `WopError`）。
- **2.12 至 2.15**：自引用数组 / List / Map 与超出 JVM 栈深的嵌套抛 `StackOverflowError`（不是 `WopError`；无 1000 层写约束，嵌套上限依赖 JVM 栈），其余满足完整契约。
- **2.11 及以下**：不满足，不要使用默认编码器。

## 密钥准备（D12 分发契约）

| 套件 | 商户私钥 | 平台公钥 |
|------|----------|----------|
| RSA 族 | PKCS#8 DER（PEM `-----BEGIN PRIVATE KEY-----` 或 Base64 单行）；长度须与套件一致（2048/3072/4096） | X.509 SPKI（PEM `-----BEGIN PUBLIC KEY-----` 或 Base64 单行） |
| SM2 族 | d 标量 32 字节（Base64）或 PKCS#8；曲线固定 sm2p256v1 | 未压缩点 `04‖X‖Y` 65 字节（Base64）或 SPKI |

密钥解析在 `build()` 时 fail-fast：格式非法、长度与套件不符、跨族材料均以明确异常拒绝。

## L0 / L2 示例

```java
// L0 明文（仅签名 + 摘要完整性）：无 body 时 digest 头自动缺席（D2）
RequestDraft get = client.buildRequest("GET", "/gateway/order/get", null, SecurityLevel.L0);

// L2 全文数字信封：body → AES-256-GCM/SM4-GCM 密文信封；DEK 用平台公钥
// RSA-OAEP（显式双 SHA-256 + 空 label）/ SM2（C1C3C2）包装；digest 对密文载体计算
RequestDraft pay = client.buildRequest("POST", "/gateway/pay", body, SecurityLevel.L2);
// pay.wireBody() 即 {"encrypted":"<base64url>"}，直接作为 HTTP body 发送

// 回调校验（URI 取回调 path）
VerifyResult callback = client.verifyCallback(headers, rawBody, "/merchant/callback");
```

## 向量自测（conformance）

黄金向量与 interop 样本集不落副本：构建期按 wop-specs commit SHA（pom `wopSpecsRef` 钉版）
从 raw.githubusercontent.com 拉取并逐字节 sha256 校验，再挂入测试 classpath——
真源唯一，本地与 CI 消费同一来源（构建需可访问该域名）：

```bash
mvn verify
# 全量测试（含向量 conformance 套件）+ JaCoCo 行/分支 100% 门禁
```

向量覆盖面（字节级断言 + 全负向量）：SHA-256/SM3 摘要与 digest 头、AES-256-GCM/SM4-GCM
固定 key/IV 密文、RSA2048/3072/4096 确定性签名、SM2 固定 k 签名（r‖s 64B）、OAEP 解包与
MGF1-SHA-1 陷阱、SM2 C1C3C2 解密与 C1C2C3 拒收、DEK 载荷、digest 头格式规则（双空格/
大写 hex/长度/跨族）、严格无填充 base64url。

## 错误处理与模糊化（I7）

- **出向**（`buildRequest`）：配置/协议格式错误抛 `WopError`（闭集 `category`，鉴权前可判定）；传输失败抛 `WopSdkException`
- **入向**（`verifyResponse`/`verifyCallback`）：统一返回 `VerifyResult`，永不抛异常
  - 明确类（帮助集成自查）：签名头/加密指令格式、套件不支持、digest 缺失或不匹配、DEK alg 与套件族不符、密文载体格式
  - **模糊类**（防 oracle）：`签名验证失败` / `解密失败`——不区分 tag 失败、密钥不符等细节
- 防重放辅助（F9）：每次请求 CSPRNG 生成 32 位 nonce 与毫秒时间戳；时间窗校验由网关执行

## 🧩 WOP 生态导航 | Ecosystem

| 类别 | 组件 |
|------|------|
| 协议与向量真源 | [wop-specs](https://github.com/wop-platform/wop-specs) —— crypto-strategy-spec · wop-sdk-spec · 黄金测试向量 |
| 官方 SDK（六语言） | [Java](https://github.com/wop-platform/wop-java-sdk) · [Go](https://github.com/wop-platform/wop-go-sdk) · [Python](https://github.com/wop-platform/wop-python-sdk) · [PHP](https://github.com/wop-platform/wop-php-sdk) · [.NET](https://github.com/wop-platform/wop-dotnet-sdk) · [TypeScript](https://github.com/wop-platform/wop-typescript-sdk) |
| 浏览器工作台 | [wop-web-tools](https://github.com/wop-platform/wop-web-tools) —— 密钥生成 · 报文联调 · 国密 · 六语言代码片段 |
| Agent 技能包 | [wop-skills](https://github.com/wop-platform/wop-skills) —— 零代码调用 · 联调对拍 · 62 错误码排错 |
| 平台服务（企业内部） | 统一接入网关 · 核心逻辑服务 · 回调服务 · 开发者门户 · 文档中心 |

## 许可证

MIT（见 [LICENSE](LICENSE)）。
