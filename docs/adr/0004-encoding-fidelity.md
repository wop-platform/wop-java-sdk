# ADR: 默认 mapper 按平台线上格式编码十进制与日期时间，不可编码的值在构造期报错

- 状态: Accepted
- 基线: `2135bee`
- 范围: `wop-sdk-jackson/src/main/java/com/wanlianyida/wop/jackson/WireFormat.java`（新增）、
  `JacksonBodyEncoder.java` 的无参构造
- 取代: [ADR-0003](0003-dto-body-encoder-spi.md) 的「跨语言口径」一节

## 背景与裁决

无参 `JacksonBodyEncoder` 此前用裸 `ObjectMapper`，十进制与日期时间按 Jackson 默认行为上线：
`BigDecimal("0.0000001")` 输出 `1E-7`，`java.util.Date` 输出毫秒时间戳，java.time 类型直接抛错，
`NaN` 与 `Infinity` 被写成字符串，lambda 被写成 `{}`。wop-specs 附录 O6 为六语言 SDK 定下同一条契约。

**裁决**：只改「请求体对象 → JSON 字节」这一条编码路径。无参构造的 mapper 集中由 `WireFormat` 构造；
`JacksonBodyEncoder(ObjectMapper)` 与其余类型的行为不变。编码失败的值经 `WopClient.wireBytes`
包成 `WopError`（`category=configuration`），发生在签名与网络 IO 之前。

### 十进制与二进制浮点

`BigDecimal` 打开 `WRITE_BIGDECIMAL_AS_PLAIN`，输出原 digits 的 JSON number。Map 键没有生成器特性可用，
`WireFormat` 注册键序列化器输出 `toPlainString()`。`float` / `double` 不设任何特性，保持 Java 的最短往返表示。

### NaN 与 Infinity 在生成器层拒绝

不关闭 `QUOTE_NON_NUMERIC_NUMBERS`：关闭后 Jackson 在生成器里写出裸 `NaN` / `Infinity`（非法 JSON），不抛错。
`WireFormat` 以 `JsonFactory` 子类给生成器包一层 `JsonGeneratorDelegate`，`writeNumber(double)` 与
`writeNumber(float)` 遇到非有限值抛 `IllegalArgumentException`，Jackson 按引用链包成 `JsonMappingException`。
生成器是全部写路径的汇合点：POJO、Map、根值与 `JsonNode` 里的非有限值在同一处被拒绝。

### 日期时间：java.time 文本序列化器与 java.util.Date 的 DateFormat

`LocalDateTime`、`LocalDate`、`Instant`、`OffsetDateTime`、`ZonedDateTime` 由模块内的文本序列化器输出：
亚秒为 0 用 `yyyy-MM-dd HH:mm:ss`，否则 `yyyy-MM-dd HH:mm:ss.SSS`；`LocalDate` 用 `yyyy-MM-dd`。
序列化器不实现 `createContextual`，这五个类型上的 `@JsonFormat` 不生效；需要自定义格式时注入自定义 mapper。
其余 java.time 类型没有契约形态，保持 Jackson 原生的报错。

`java.util.Date` 不自写序列化器，走 Jackson 自带的 `DateTimeSerializer`：默认 mapper 关
`WRITE_DATES_AS_TIMESTAMPS` 并设 `DateFormat`，`@JsonFormat` 的 `pattern`、`timezone`、`shape` 照常生效。
`DateFormat` 取 `SimpleDateFormat` 子类，因为 Jackson 的 contextual 路径按 `SimpleDateFormat` 处理
（克隆，或按 `toPattern()` 重建）。它只重写 `format`，用不可变的 `DateTimeFormatter` 产出文本，
不触碰 `SimpleDateFormat` 的可变状态，因此线程安全。代价：`Date` 上只声明 `locale` 的 `@JsonFormat`
按 `toPattern()` 重建，输出恒带 `.SSS`。

时区取固定的 +08:00（`GMT+08:00`），不取 `Asia/Shanghai`：后者在 1986 至 1991 年有夏令时，
`1988-06-15T09:00:00Z` 的墙钟是 18:00，不是契约的 17:00。`DateTimeFormatter` 固定 `Locale.ROOT`，
线上字节不随 JVM 默认时区与地区变化。

### 闭包、动态代理与资源

Jackson 2.18 把 lambda、方法引用与动态代理序列化成零属性的 bean（`{}`）或调用其 getter 得到的对象，不报错。
`WireFormat` 以 `BeanSerializerModifier` 判断三类：合成类（lambda 与方法引用，`Class.isSynthetic` 在
JDK 8、17、21、27 上均成立）、`Proxy.isProxyClass` 与 `AutoCloseable`，把它们的 bean 序列化器换成抛错的序列化器。
普通 bean 保持 Jackson 原生的 `FAIL_ON_EMPTY_BEANS` 报错，与 rc.1 相同：零属性的类、只有 private 字段且没有
getter 的类都抛 `InvalidDefinitionException`。需要输出 `{}` 的调用方注入关闭该特性的自定义 mapper。
`null`、空 Map、空数组保持原样。

**不做**：

- 不引入 `jackson-datatype-jsr310`，`jackson-databind` 保持 `provided`。
- 不解码响应：`verifyResponse` / `verifyCallback` 仍只接受原始字节与字符串。
- 不改动注入的 `ObjectMapper`。

## 证据

### 1. 线上字节（`WireFormatTest`）

```bash
mvn -B -ntp -pl wop-sdk-core,wop-sdk-jackson verify
```

`WireFormatTest` 按跨语言向量 V1–V14 断言编码后的字节，期望值写死在用例里：V1–V7 日期时间（五个 java.time
类型与 `java.util.Date`），V8–V10 十进制，V11 整数，V13 二进制浮点往返读回相等。另断言：声明类型的字段、
嵌套在 List / Map 内的值、Map 键、`Date` 上的 `@JsonFormat`（`pattern`、`timezone`、`shape=NUMBER`、
`shape=STRING`）、java.time 类型忽略 `@JsonFormat`、注入的 mapper 保持原行为（含关闭 `FAIL_ON_EMPTY_BEANS` 后
零属性的类输出 `{}`）、private 字段配 public getter 的 bean 正常输出、并发编码输出一致、JVM 默认时区与地区不影响结果。

### 2. 构造期报错（`WireFormatErrorTest`）

`WireFormatErrorTest` 把 V12（`NaN`、±Inf；double / float；Map 值、字段、根值、数组、`JsonNode`）与 V14
（lambda、方法引用、动态代理、资源、循环引用、`LocalTime`、`Duration`、零属性的类、只有 private 字段的类、`Object`）逐条送进 `buildRequest` 与 `execute`，
断言 `category == configuration`，并以计数时钟、计数 nonce 与计数 Transport 证明未读取签名所需的时钟与
nonce、未发送请求。对照用例证明合法 body 会读取时钟与 nonce 并到达 Transport。

`wop-sdk-core` 537 条用例、`wop-sdk-jackson` 67 条用例全过；两模块 JaCoCo 行与分支覆盖率均为 1.00。
同一条 `verify` 在 JDK 8、17、21 上各跑一遍，结果相同。

### 3. Jackson 版本

```bash
mvn -B -ntp -pl wop-sdk-core,wop-sdk-jackson test -Djacoco.skip=true -Djackson.version=<版本> \
    -Dtest='WireFormatTest,WireFormatErrorTest,JacksonBodyEncoderTest' -Dsurefire.failIfNoSpecifiedTests=false
```

本仓以 pom 声明的 2.18.11 构建与测试。同一组 67 条用例在其他版本上的结果：

| Jackson | 结果 |
|---|---|
| 2.16.1、2.17.2、2.19.4、2.21.4、2.22.3 | 67 条全过 |
| 2.13.5、2.14.2、2.15.4 | 66 条通过；自引用数组抛 `StackOverflowError` |
| 2.9.10.6、2.10.5、2.11.4 | `LocalTime` 与 `Duration` 被写成 bean；自引用数组抛 `StackOverflowError`；`JacksonBodyEncoderTest` 另因缺少 `PropertyNamingStrategies` 报错 |

默认编码规则的下限因此是 Jackson 2.16。
