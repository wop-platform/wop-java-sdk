# wop-java-sdk

[![CI](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml/badge.svg)](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml) [![License: MIT](https://img.shields.io/github/license/wop-platform/wop-java-sdk)](LICENSE) [![Release](https://img.shields.io/github/v/release/wop-platform/wop-java-sdk)](https://github.com/wop-platform/wop-java-sdk/releases) [![Maven Central](https://img.shields.io/maven-central/v/com.wanlianyida/wop-java-sdk)](https://central.sonatype.com/artifact/com.wanlianyida/wop-java-sdk)
[![Java 8+](https://img.shields.io/badge/java-8%2B-orange?logo=openjdk&logoColor=white)](https://openjdk.org/) [![Coverage](https://img.shields.io/badge/coverage-100%25%20(gate)-yellow)](https://github.com/wop-platform/wop-java-sdk/actions/workflows/ci.yml) [![Gherkin](https://img.shields.io/badge/bdd-19%20scenarios-orange)](wop-sdk-core/src/test/resources/features/wop-sdk-usage.feature) ![CodeRabbit Pull Request Reviews](https://img.shields.io/coderabbit/prs/github/wop-platform/wop-java-sdk?utm_source=oss&utm_medium=github&utm_campaign=wop-platform%2Fwop-java-sdk&labelColor=171717&color=FF570A&link=https%3A%2F%2Fcoderabbit.ai&label=CodeRabbit+Reviews)


Official Java client for the WOP gateway merchant side: encapsulates the protocol
core (signing / digest / L2 digital envelope / verify & decrypt) so merchants can
integrate securely without understanding canonicalRequest, suite derivation or
wire byte formats.

- Protocol sources: [crypto-strategy-spec.md](https://github.com/wop-platform/wop-specs/blob/main/crypto/crypto-strategy-spec.md) (v0.4-draft) + [wop-sdk-spec.md](https://github.com/wop-platform/wop-specs/blob/main/docs/specs/wop-sdk-spec.md) (v1.0-ratified)
- Vector source of truth: [crypto-vectors.json](https://github.com/wop-platform/wop-specs/blob/main/crypto/crypto-vectors.json) (fetched at build time from the pinned commit SHA with sha256 verification; no copy kept in this repo)
- JDK 8+, Maven multi-module (`groupId: com.wanlianyida`, version 0.6.0-jdk15on.1; the unirest adapter requires Java 11+ at runtime — JDK 8 users should use the okhttp/jdkhttp adapters)
- Single runtime dependency: BouncyCastle (the only supported path for SM2/SM3/SM4); this release line uses `bcprov-jdk15on`

| Module | Description |
|--------|-------------|
| `wop-sdk-core` | Protocol core: suite parsing, canonicalRequest, `x-wop-sign` sign/verify, `x-wop-content-digest`, L2 digital envelope, F6 verification order, I7 error obfuscation; hosts the `Transport` abstraction |
| `wop-sdk-jackson` | Jackson `BodyEncoder` adapter: DTO / Map / List encoded to UTF-8 JSON (jackson-databind dependency is `provided`; bring your own version; the default mapper encodes decimals and date-times per the platform contract) |
| `wop-sdk-okhttp` | OkHttp adapter (okhttp dependency is `provided`; bring your own version) |
| `wop-sdk-jdkhttp` | `HttpURLConnection` adapter (zero extra dependencies, Java 8 floor; standard methods only — PATCH and other extension methods are rejected, see module javadoc) |
| `wop-sdk-unirest` | Kong Unirest 4.x adapter (unirest-java-core dependency is `provided`; bring your own version) |

Supported suites: `WOP-RSA2048-SHA256` / `WOP-RSA3072-SHA256` / `WOP-RSA4096-SHA256` / `WOP-SM2-SM3`.

> **Release line selection (important)**: the SDK ships two BouncyCastle lines, and they **must not coexist on one classpath** (`jdk15on` and `jdk18on` are distinct artifacts sharing the same packages).
>
> | Release line | Coordinates | Intended for |
> |---|---|---|
> | `jdk15on` (this branch) | `0.3.0-jdk15on.1` | Projects already using `bcprov-jdk15on` (≥1.65); no exclusions needed |
> | `jdk18on` (main) | `0.3.0` | Projects without BC, or already on `bcprov-jdk18on` |
>
> Pick with `mvn dependency:tree -Dincludes=org.bouncycastle`: if you see `bcprov-jdk15on`, use this line; otherwise use `main`. The `jdk15on` branch is no longer security-maintained (1.70 is the final release); new projects should prefer the `jdk18on` line.
>
> Both release lines share one coordinate space: Maven orders an unrecognized qualifier after the release version (`0.3.0-jdk15on.1 > 0.3.0`), so **users on either line can be pulled across by update tools**. Pin an exact version and configure Renovate/Dependabot as described in [docs/release-lines.md](docs/release-lines.md); see [SECURITY.md](SECURITY.md) for the security boundary.

> **JDK adapter memory profile (`wop-sdk-jdkhttp`)**: request bodies are sent through `HttpURLConnection`'s default buffering mode — in streaming mode the JDK discards 401/407 challenge response bodies (`getErrorStream()` is always null), so buffering is the only correct option — meaning peak memory during a send is roughly 2x the request body size; response reading still streams under the 11MB cap. For very large request bodies prefer the okhttp/unirest adapters.

## Quick Start

```xml
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-core</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>

<!-- Optional adapter (pick one): okhttp / unirest client dependencies are provided (bring your own; for unirest that is com.konghq:unirest-java-core) / jdkhttp has zero extra dependencies. The unirest adapter creates its own UnirestInstance by default — for long-running services, inject a shared instance via the constructor and close it on shutdown. Adapters register via META-INF/services and can be resolved through core's TransportFactory.discover() (ServiceLoader) — it requires exactly one adapter on the classpath; zero or multiple fail fast with a configuration error -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-okhttp</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
<!-- or -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-jdkhttp</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
<!-- or -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-unirest</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>

<!-- Optional: encoder needed only when passing a DTO as the body (jackson-databind dependency is provided; bring your own version).
     byte[] / String / null bodies do not need it -->
<dependency>
  <groupId>com.wanlianyida</groupId>
  <artifactId>wop-sdk-jackson</artifactId>
  <version>0.6.0-jdk15on.1</version>
</dependency>
```

```java
WopClient client = WopClient.builder()
        .appKey("app_001")
        .suite("WOP-RSA2048-SHA256")            // or WOP-RSA2048/4096-SHA256 / WOP-SM2-SM3
        .merchantPrivateKey(merchantPrivateKey)  // PEM or single-line Base64
        .platformPublicKey(platformPublicKey)
        .build();

// 1) Build the request (headers + wireBody, zero network IO)
byte[] body = "{\"orderId\":\"W1\"}".getBytes(StandardCharsets.UTF_8);
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", body, SecurityLevel.L0);

// 2) Send (consume the draft with your own stack, or use an official adapter)
Transport transport = new OkHttpTransport("https://gw.example.com");
// or resolve it via SPI (exactly one adapter on the classpath): TransportFactory.discover().create("https://gw.example.com")
TransportResponse response = transport.send(draft);

// 3) Verify the response (F6 order: signature -> digest recheck -> DEK unwrap
//    -> alg family compare -> bulk decrypt)
VerifyResult result = client.verifyResponse(response, draft);
if (result.ok()) {
    System.out.println(result.plaintextAsUtf8());
} else {
    System.out.println(result.message());   // signature/decrypt failures are vague (I7)
}
```

Per-request overrides: pass `WopRequestOptions.builder().appKey(...).serverRoot(...).build()` to
`execute(..., options)` / `buildRequest(..., options)` / `verifyCallback(..., options)`.

ISV sub-merchant identity (D-13): when calling business APIs on behalf of a sub-merchant, pass
`subMchId` per request (value = the sub-merchant's `plf_co_id`):

```java
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", body, SecurityLevel.L0,
        WopRequestOptions.builder().subMchId("PLF-SUB-001").build());
```

The SDK writes `x-wop-sub-mch-id` and includes it in the `x-wop-sign` signedHeaders (only leading/
trailing ASCII spaces are trimmed; printable ASCII only, no internal whitespace, ≤128 chars; control
characters such as tab/newline are rejected at build time even at the edges). **Gateway prerequisite**:
the gateway must run the ISV D-13 build with the gray gate open for the app; until then the header is
ignored by the gateway and the request runs under the app's own identity — do not enable it early.
Omitting it keeps the app's own identity: the header is absent and behavior is byte-identical to
earlier versions.

## Select an API environment or version

Merchants with access to the API can select one route per request.

- Choose `prod`, `gray`, or `draft` with `x-wop-api-env`. Example: `WopRequestOptions.builder().apiEnv(WopRequestOptions.ApiEnvironment.DRAFT).build()`.
- Choose a version number from 1 to 2147483647 with `x-wop-api-ver`. Use the API version number, not the database ID. Example: `WopRequestOptions.builder().apiVer(8).build()`.

The SDK adds the selected header after signing. Neither header is signed. Set other options first, then choose a route and call `build()`. Omit the route for default routing. The gateway URL and API path stay the same.

## Passing a DTO as the Body (no manual `getBytes`)

The `Object` overloads of `buildRequest` / `execute` normalize three ways: `null` means no body (D2);
`byte[]` and `String` go on the wire verbatim (String as UTF-8, **not** JSON-quoted); every other
object is encoded to UTF-8 JSON by the `BodyEncoder`, and both the digest and L2 encryption cover the
encoded bytes.

```java
// Discovered via ServiceLoader when wop-sdk-jackson is on the classpath
WopClient client = WopClient.builder()
        .appKey("app_001").suite("WOP-RSA2048-SHA256")
        .merchantPrivateKey(merchantPrivateKey).platformPublicKey(platformPublicKey)
        .bodyEncoder(new JacksonBodyEncoder())  // optional
        .build();

OrderCreateBody dto = new OrderCreateBody("W1", 100);
RequestDraft draft = client.buildRequest("POST", "/gateway/order/create", dto, SecurityLevel.L0);
```

### Default Encoding Rules

`new JacksonBodyEncoder()` uses the default mapper. The default mapper encodes the types in the table below per the
platform contract (wop-specs appendix O6).

| Type | Wire form |
|---|---|
| `BigDecimal` | JSON number with the original digits and no exponent: `1.10`, `0.0000001`; `1E+21` is written as `1000000000000000000000`. Plain writing is bounded by Jackson `StreamWriteConstraints` default scale range (-9999 to 9999): `1E+9999` and `1E-9999` pass, `1E+10000` and `1E-10000` fail to encode |
| `float` / `double` | Java's shortest round-trip form, unchanged, exponent allowed |
| `LocalDateTime`, `LocalDate`, `Instant`, `OffsetDateTime`, `ZonedDateTime`, `java.util.Date`, `Calendar`, `java.sql.Timestamp`, `java.sql.Date` | `yyyy-MM-dd HH:mm:ss`; a non-zero sub-second appends `.SSS` with finer digits truncated; values with a zone are converted to the +08:00 wall clock; `LocalDate` and `java.sql.Date` are `yyyy-MM-dd` (the +08:00 calendar day); years outside 1 to 9999 fail to encode |
| `NaN`, `+Infinity`, `-Infinity` (including `DoubleAdder` and custom `Number` text) | Encoding fails |
| lambdas, method references, dynamic proxies, `AutoCloseable` types, circular references, types in the `java.time` package not listed above (`LocalTime`, `Duration`, `Period`, `ChronoUnit`, ..., subpackages included), `java.sql.Time` | Encoding fails |
| Classes with no instance fields in the whole inheritance chain (zero-property classes, `new Object()`, anonymous empty classes, zero-component records, static fields or plain methods only, zero-field classes with `@JsonIgnore` methods or getters or `@JsonIgnoreProperties`) | `{}` |
| Classes with instance fields but no visible properties (all private with no getters, every property dropped by `@JsonIgnore` / `@JsonIgnoreProperties`, or `transient` fields) | Encoding fails |

- The date-time types and `BigDecimal` in the table above produce the same text when used as Map keys; the key path applies the same rejection rules as the value path (non-finite `Double` / `Float` keys and rejected types as keys fail to encode). `Number` subclasses used as keys are validated the same way: a `DoubleAdder` or custom `Number` whose `toString()` is not a JSON number (such as `NaN`) fails to encode; finite values output their numeric text. `Optional`, `OptionalInt`, `OptionalLong` and `OptionalDouble` fail to encode as values and as Map keys; `BigDecimal` keys validate the scale range like values (`1E+9999` and `1E-9999` pass, beyond ±9999 fails).
- The output of the types in the table does not depend on the JVM default time zone or locale.
- `null`, empty Maps and empty collections stay as they are (`null`, `{}`, `[]`).
- The date-time types above ignore `@JsonFormat`; inject your own mapper when you need another format.
- The content written by `@JsonRawValue` and custom serializers is the caller's responsibility; the default mapper does not validate it.

### Taking Over with a Custom Mapper

Inject your own mapper when you need other serialization settings. The SDK never changes the injected mapper; it decides
the wire bytes and which values fail to encode. For example, an injected `new ObjectMapper()` fails to encode
zero-property classes as Jackson does by default; only a mapper with `FAIL_ON_EMPTY_BEANS` disabled writes `{}`.

```java
ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());  // jackson-datatype-jsr310 is yours to provide
WopClient client = WopClient.builder()
        .appKey("app_001").suite("WOP-RSA2048-SHA256")
        .merchantPrivateKey(merchantPrivateKey).platformPublicKey(platformPublicKey)
        .bodyEncoder(new JacksonBodyEncoder(mapper))
        .build();
```

Encoding failures (circular references, non-serializable types, non-finite values, the rejected types above) throw `WopError`
(`category=configuration`, cause chain preserved) before signing and before any network IO. An object
body with no `BodyEncoder` on the classpath throws `WopError` naming the `wop-sdk-jackson` module;
the SDK never falls back to `toString()`.

`wop-sdk-jackson` is built and tested with Jackson 2.18.11; `jackson-databind` is yours to provide (`provided`). The default
encoding rules have three tiers by Jackson version:

- **2.16 and above**: full contract (passes every test on 2.16.1, 2.17.2, 2.19.4, 2.21.4 and 2.22.3; self-referencing containers are rejected by Jackson's nesting depth constraint (default 1000 levels) and throw `WopError`).
- **2.12 to 2.15**: self-referencing arrays / Lists / Maps and nesting deeper than the JVM stack throw `StackOverflowError` (not `WopError`; no 1000-level write constraint, the nesting limit depends on the JVM stack); the rest of the contract holds.
- **2.11 and below**: does not meet the contract; do not use the default encoder.

## Key Preparation (D12 distribution contract)

| Suite | Merchant private key | Platform public key |
|-------|----------------------|---------------------|
| RSA family | PKCS#8 DER (PEM `-----BEGIN PRIVATE KEY-----` or single-line Base64); length must match the suite (2048/3072/4096) | X.509 SPKI (PEM `-----BEGIN PUBLIC KEY-----` or single-line Base64) |
| SM2 family | d scalar, 32 bytes (Base64) or PKCS#8; curve fixed to sm2p256v1 | Uncompressed point `04‖X‖Y`, 65 bytes (Base64) or SPKI |

Key parsing fails fast at `build()`: illegal formats, length mismatch with the suite,
and cross-family material are all rejected with explicit exceptions.

## L0 / L2 Examples

```java
// L0 plaintext (signature + digest integrity only): the digest header is
// automatically absent when there is no body (D2)
RequestDraft get = client.buildRequest("GET", "/gateway/order/get", null, SecurityLevel.L0);

// L2 full-envelope: body -> AES-256-GCM/SM4-GCM ciphertext envelope; DEK wrapped
// with the platform public key via RSA-OAEP (explicit dual SHA-256 + empty label)
// or SM2 (C1C3C2); the digest is computed over the ciphertext carrier
RequestDraft pay = client.buildRequest("POST", "/gateway/pay", body, SecurityLevel.L2);
// pay.wireBody() is {"encrypted":"<base64url>"} - send it as the HTTP body

// Callback verification (URI = callback path)
VerifyResult callback = client.verifyCallback(headers, rawBody, "/merchant/callback");
```

## Vector Self-Test (conformance)

Golden vectors and the interop sample set are not copied into this repo: the
build fetches them from wop-specs at the commit SHA pinned in the pom
(`wopSpecsRef`), verifies each file's sha256, and mounts them onto the test
classpath — one source of truth, identical for local and CI builds (requires
access to raw.githubusercontent.com):

```bash
mvn verify
# Full test run (including the vector conformance suite) + JaCoCo line/branch = 100% gate
```

Vector coverage (byte-level assertions + all negative vectors): SHA-256/SM3 digests
and digest headers, AES-256-GCM/SM4-GCM with fixed key/IV, deterministic
RSA3072/4096 signatures, SM2 fixed-k signature (raw r‖s 64B), OAEP unwrap with the
MGF1-SHA-1 trap, SM2 C1C3C2 decryption with C1C2C3 rejection, DEK payloads, digest
header format rules (double space / uppercase hex / length / cross-family), and
strict unpadded base64url.

## Error Handling & Obfuscation (I7)

- **Outbound** (`buildRequest`): configuration/protocol format errors throw
  `WopError` (closed-set `category`, locally decidable before authentication); transport failures throw `WopSdkException`
- **Inbound** (`verifyResponse`/`verifyCallback`): always returns a `VerifyResult`,
  never throws
  - Explicit categories (integration self-help): sign/encrypt header format,
    unsupported suite, missing or mismatched digest, DEK alg vs suite family
    mismatch, ciphertext envelope format
  - **Vague categories** (oracle hardening): `signature verification failed` /
    `decryption failed` - no detail about tag mismatch, wrong key, etc.
- Anti-replay helpers (F9): each request gets a CSPRNG 32-char nonce and a
  millisecond timestamp; the validity window is enforced by the gateway

## License

MIT (see [LICENSE](LICENSE)).
