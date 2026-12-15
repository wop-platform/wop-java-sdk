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

`BigDecimal` 的平铺受 Jackson `StreamWriteConstraints` 默认 scale 范围（-9999 至 9999）限制：
`1E+9999` 与 `1E-9999` 各输出约一万位数字；`1E+10000` 与 `1E-10000` 抛错，经 `WopClient` 包成配置类错误。
Jackson 2.16.1 与 2.18.11 实测相同。

### NaN 与 Infinity 在生成器层拒绝

不关闭 `QUOTE_NON_NUMERIC_NUMBERS`：关闭后 Jackson 在生成器里写出裸 `NaN` / `Infinity`（非法 JSON），不抛错。
`WireFormat` 以 `JsonFactory` 子类给生成器包一层 `JsonGeneratorDelegate`：
`writeNumber(double)` 与 `writeNumber(float)` 遇到非有限值抛 `IllegalArgumentException`；
`writeNumber(String)` 与 `writeNumber(char[], int, int)` 按 RFC 8259 数字文法校验文本，不是 JSON 数字就抛错。
`Number` 的其他子类（`DoubleAdder`、自定义 `Number`）经 Jackson 的 `NumberSerializer` 落在文本入口。
Jackson 按引用链把异常包成 `JsonMappingException`。生成器是全部写路径的汇合点：POJO、Map、根值与
`JsonNode` 里的非有限值在同一处被拒绝。

`@JsonRawValue`、`writeRawValue` 与自定义序列化器直接写原始字节，属于调用方显式接管，不校验；
注解与自定义序列化器输出的内容由调用方负责。

### 日期时间：自写文本序列化器

`LocalDateTime`、`LocalDate`、`Instant`、`OffsetDateTime`、`ZonedDateTime` 由模块内的文本序列化器输出：
亚秒为 0 用 `yyyy-MM-dd HH:mm:ss`，否则用 `yyyy-MM-dd HH:mm:ss.SSS`；`LocalDate` 用 `yyyy-MM-dd`。
`java.util.Date`、`Calendar`、`java.sql.Timestamp` 经毫秒值输出同一形态；`java.sql.Date` 输出按 +08:00 的日历日，
形态 `yyyy-MM-dd`；`java.sql.Time` 只有时间，与 `LocalTime` 同等拒绝。全部序列化器不实现 `createContextual`，
这些类型上的 `@JsonFormat` 一律不生效；需要自定义格式时注入自定义 mapper。

`java.util.Date` 曾沿用 Jackson 自带的 `DateTimeSerializer` 加自定义 `DateFormat`。实测 `@JsonFormat(locale = "en_US")`
让 Jackson 按 `toPattern()` 重建 `SimpleDateFormat`，新实例带回 JVM 默认时区：带注解的字段墙钟差 8 小时，
零毫秒还多出 `.000`。自写序列化器后 `@JsonFormat` 在 `Date` 家族上一律不生效。`java.sql.Date` 也不再走
Jackson 自带序列化器的 `toString()`（按 JVM 默认时区），改按 +08:00 的日历日。

时区取固定的 +08:00（`GMT+08:00`），不取 `Asia/Shanghai`：后者在 1986 至 1991 年有夏令时，
`1988-06-15T09:00:00Z` 的墙钟是 18:00，不是契约的 17:00。`DateTimeFormatter` 固定 `Locale.ROOT`，
线上字节不随 JVM 默认时区与地区变化。年份不在 1 至 9999 的值拒绝编码：`yyyy` 是 year-of-era，
不设防时 `LocalDateTime.of(-1, 12, 15, 17, 0)` 输出 `0002-12-15 17:00:00`。`java.sql.Date` 经 `date()`
的同一判定：换算到 +08:00 后年份不在 1 至 9999 的值位置与键位置都拒绝。

`java.time` 包中的其余类型（`LocalTime`、`Duration`、`Period`、`Year`、`ZoneId`、`ZoneOffset`、`Clock`、
`DateTimeFormatter`、`ChronoUnit` 等，含子包与枚举）没有契约形态，值位置与键位置都拒绝编码。

### Map 键

`String`、`Integer`、`BigDecimal` 与上述日期时间类型作键时，输出与值位置相同的文本。键路径与值路径共用
同一套拒绝规则：`BeanSerializerModifier.modifyKeySerializer` 与 `modifySerializer` 对同一组类型返回拒绝序列化器。
`Double` 与 `Float` 键按有限值校验，非有限值拒绝。`Number` 子类（`DoubleAdder`、自定义 `Number` 等）作键时
`toString()` 按 RFC 8259 数字文法校验，不是 JSON 数字就拒绝，有限值输出数字文本。`Optional`、`OptionalInt`、
`OptionalLong`、`OptionalDouble` 作键（动态键与声明键类型）与值位置同样拒绝。`BigDecimal` 键与值位置同样校验
scale 范围：超出 ±9999 拒绝，`1E+9999` 与 `1E-9999` 放行，`-0.00` 输出 `0.00`。

### 零属性类输出 `{}`，丢数据的类拒绝

关闭 `FAIL_ON_EMPTY_BEANS`。判定只看继承链上是否存在非 static、非 synthetic 的实例字段。
继承链上没有任何实例字段的类输出 `{}`：零属性的类、`new Object()`、匿名空类、零分量的 record、仅 static 字段或
普通方法的类，以及带 `@JsonIgnore` 方法、`@JsonIgnore` getter 或 `@JsonIgnoreProperties` 的零字段类。
有实例字段但没有任何可见属性的类拒绝编码：全 private 且无 getter，属性被 `@JsonIgnore` 或 `@JsonIgnoreProperties`
丢弃，`transient` 字段；这类类会静默丢掉数据。判定在 `BeanSerializerModifier.updateBuilder`：
`builder.hasProperties()` 与 `builder.getAnyGetter()` 皆为空时调用 `hasInstanceFields`。带 `@JsonAnyGetter`
的类放行。Jackson 标记为不可序列化的自身类型（`ToEmptyObjectSerializer`）拒绝编码。`null`、空 Map、空数组保持原样。

### 闭包、动态代理与资源

Jackson 2.18 把 lambda、方法引用与动态代理序列化成零属性的 bean（`{}`）或调用其 getter 得到的对象，不报错。
`WireFormat` 以 `BeanSerializerModifier` 判断三类：合成类（lambda 与方法引用，`Class.isSynthetic` 在
JDK 8、17、21、27 上均成立）、`Proxy.isProxyClass` 与 `AutoCloseable`。它们的值位置与键位置序列化器都换成
抛错的序列化器。

**不做**：

- 不引入 `jackson-datatype-jsr310`，`jackson-databind` 保持 `provided`。
- 不解码响应：`verifyResponse` / `verifyCallback` 仍只接受原始字节与字符串。
- 不改动注入的 `ObjectMapper`。

### Jackson 版本

| Jackson | 默认 mapper |
|---|---|
| 2.16 及以上 | 满足 O6 完整契约；自引用数组 / List / Map 由 Jackson 2.16 的嵌套深度约束（默认 1000 层）拒绝，包成配置类错误 |
| 2.12 至 2.15 | 自引用数组 / List / Map 与超出 JVM 栈深的嵌套抛 `StackOverflowError`（不是 `WopError`；无 1000 层写约束，嵌套上限依赖 JVM 栈），其余满足完整契约 |
| 2.11 及以下 | 不满足，不要用默认编码器：自引用容器抛 `StackOverflowError`；2.9 与 2.10 没有 `writeNumber(char[], int, int)`，`char[]` 路径抛 `AbstractMethodError` |

## 证据

### 1. 线上字节（`WireFormatTest`）

```bash
mvn -B -ntp -pl wop-sdk-core,wop-sdk-jackson verify
```

`WireFormatTest` 按跨语言向量 V1–V14 断言编码后的字节，期望值写死在用例里：V1–V7 日期时间（五个 java.time
类型、`java.util.Date`、`Calendar`、`java.sql.Date`、`java.sql.Timestamp`，含 `java.sql.Date` 年份 1 与 9999 边界
的值位置、字段与键位置，`9999-12-31T15:59:59Z` 换算到 `9999-12-31 23:59:59`），V8–V10 十进制，V11 整数，V13 二进制浮点往返读回相等。另断言：声明类型的字段、
嵌套在 List / Map 内的值、Map 键与键位置的拒绝规则、`Number` 子类作键的有限值输出（`DoubleAdder`、`AtomicInteger`、`BigDecimal`，含声明键类型 `Map<DoubleAdder, Integer>`、`Map<Number, Integer>`）、`BigDecimal` 键 scale 上界 `1E+9999` 与 `1E-9999` 通过（`-0.00` 输出 `0.00`）、零字段类带 `@JsonIgnore` 方法 / `@JsonIgnore` getter / `@JsonIgnoreProperties` 输出 `{}`、
`Date` 家族与 java.time 类型忽略 `@JsonFormat`（含 `locale`、`pattern`、`timezone`、`shape=NUMBER` 与 `STRING`）、
零属性类与匿名空类输出 `{}`、带 `@JsonAnyGetter` 的类正常输出、private 字段配 public getter 的 bean 正常输出、
注入的 mapper 保持原行为（含关闭 `FAIL_ON_EMPTY_BEANS` 后零属性的类输出 `{}`）、并发编码输出一致、
JVM 默认时区与地区不影响结果、年份 -1 / 0 / 10000 拒绝、`BigDecimal` 平铺上界 `1E+9999` 与 `1E-9999` 通过、
纳秒 1 至 999999 截断为 `.000`、`+05:45` 偏移与夏令时切换日。
零分量的 record 由 JDK 17 单独探针实测输出 `{}`：`maven.compiler.release=8` 无法在测试源码写 record。

### 2. 构造期报错（`WireFormatErrorTest`）

`WireFormatErrorTest` 把 V12（`NaN`、±Inf；double / float；Map 值、字段、根值、数组、`JsonNode`；
`DoubleAdder`；自定义 `Number` 文本；`char[]` 数字文本；键 `Double` / `Float` 非有限值）与 V14（`java.sql.Date`
年份 0 / -1 / 10000 的值位置、嵌套字段与键位置；`Number` 子类作键的 `NaN` / `±Infinity` / 非法文本（`Map<Object, Object>`
动态键、`Map<DoubleAdder, Integer>`、`Map<Number, Integer>`）；`Optional` / `OptionalInt` / `OptionalLong` / `OptionalDouble` 作键；`BigDecimal` 键 `1E+10000` / `1E-10000`（声明键与动态键）；`9999-12-31T16:00:00Z` 换算后年份 10000；lambda、
方法引用、动态代理、资源、`ObjectMapper::new`、循环引用与自引用数组 / List / Map、未注册的 java.time 类型
值位置与键位置、`java.sql.Time`、全 private 字段的类、有实例字段但被 `@JsonIgnore` 或 `@JsonIgnoreProperties` 丢弃属性的类、`transient` 字段的类）
逐条送进 `buildRequest` 与 `execute`，断言 `category == configuration`，并以计数时钟、计数 nonce 与计数
Transport 证明未读取签名所需的时钟与 nonce、未发送请求。对照用例证明合法 body 会读取时钟与 nonce 并到达 Transport。

`wop-sdk-core` 537 条用例、`wop-sdk-jackson` 205 条用例全过；两模块 JaCoCo 行与分支覆盖率均为 1.00。
同一条 `verify` 在 JDK 8、17、21 上各跑一遍，结果相同。

### 3. Jackson 版本矩阵

对 `WireFormatTest`、`WireFormatErrorTest`、`JacksonBodyEncoderTest` 共 205 条用例，以
`-Djackson.version=<版本>` 实跑：

| 版本 | 结果 |
|---|---|
| 2.16.1、2.17.2、2.18.11、2.19.4、2.21.4、2.22.3 | 205/205 通过 |
| 2.12.7、2.13.5、2.14.2、2.15.4 | 202/205：自引用数组、List、Map 抛 `StackOverflowError` |
| 2.11.4 | 201/205：上述 3 条加 `injectedMapperIsUsed`（用例使用 2.12 才有的 `PropertyNamingStrategies`） |
| 2.10.5、2.9.10.6 | 199/205：上述 3 条加 `number-char[]-NaN`（缺 `writeNumber(char[], int, int)`）、`charArrayNumberTextIsWritten`、`injectedMapperIsUsed` |

### 4. 变异门禁

```bash
mvn -B -ntp -pl wop-sdk-jackson test-compile org.pitest:pitest-maven:mutationCoverage
```

`WireFormat` 与 `JacksonBodyEncoder` 共 133 个变异体全部击杀。用例每次编码新建默认 mapper：
PIT 在同一 JVM 内热替换类，共享的静态 mapper 会缓存旧序列化器，让变异体存活。
