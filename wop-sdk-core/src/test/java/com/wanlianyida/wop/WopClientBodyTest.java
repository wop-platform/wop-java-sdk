package com.wanlianyida.wop;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanlianyida.wop.crypto.AlgorithmSuite;
import com.wanlianyida.wop.crypto.Codec;
import com.wanlianyida.wop.crypto.DekPayload;
import com.wanlianyida.wop.crypto.EncryptedEnvelope;
import com.wanlianyida.wop.crypto.EncryptHeader;
import com.wanlianyida.wop.crypto.KeyCodec;
import com.wanlianyida.wop.crypto.TestVectors;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WopClient Object body 契约（DTO / raw / none 归一）：编码发生在签名与网络 IO 之前，
 * digest 覆盖编码后的线上字节，L2 加密编码后的字节。
 */
class WopClientBodyTest {

    private static final String RSA_PRIV = TestVectors.keys("rsa3072").path("privatePkcs8B64").asText();
    private static final String RSA_PUB = TestVectors.keys("rsa3072").path("publicSpkiB64").asText();
    private static final String PATH = "/gateway/order/create";
    private static final String GET_PATH = "/gateway/order/get";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final BodyEncoder ENCODER = MAPPER::writeValueAsBytes;

    /** @JsonProperty 改名字段用非空值，确保断言不靠 null 填充制造假绿。 */
    static final class OrderBody {
        @JsonProperty("order_id")
        public final String orderId;
        public final int amount;

        OrderBody(String orderId, int amount) {
            this.orderId = orderId;
            this.amount = amount;
        }
    }

    @Test
    void dtoIsEncodedThenDigestAndJsonPayloadCoverEncodedBytes() throws Exception {
        OrderBody dto = new OrderBody("W1", 100);
        byte[] expected = MAPPER.writeValueAsBytes(dto);
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, dto, SecurityLevel.L0);

        assertArrayEquals(expected, draft.wireBody());
        assertEquals("sha-256 " + sha256Hex(expected), draft.headers().get("x-wop-content-digest"));
        assertEquals(MAPPER.valueToTree(dto), MAPPER.readTree(draft.wireBody()));
    }

    @Test
    void renamedJsonPropertyIsRespected() throws Exception {
        OrderBody dto = new OrderBody("W1", 100);
        String json = new String(ENCODER.encode(dto), StandardCharsets.UTF_8);

        assertTrue(json.contains("\"order_id\":\"W1\""), json);
        assertFalse(json.contains("\"orderId\""), json);
        assertArrayEquals(ENCODER.encode(dto),
                client(ENCODER).buildRequest("POST", PATH, dto, SecurityLevel.L0).wireBody());
    }

    @Test
    void stringBodyIsSentVerbatimWithoutJsonQuotes() throws Exception {
        String json = "{\"order_id\":\"W1\"}";
        byte[] expected = json.getBytes(StandardCharsets.UTF_8);
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, json, SecurityLevel.L0);

        assertArrayEquals(expected, draft.wireBody());
        assertFalse(draft.wireBody()[0] == '"', "字符串 body 不得被 JSON 引号包裹");
        assertEquals("sha-256 " + sha256Hex(expected), draft.headers().get("x-wop-content-digest"));
    }

    @Test
    void nonAsciiStringBodyIsSentAsUtf8Verbatim() throws Exception {
        String text = "{\"name\":\"张三\",\"tag\":\"🚚\"}";
        byte[] expected = text.getBytes(StandardCharsets.UTF_8);
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, text, SecurityLevel.L0);

        assertArrayEquals(expected, draft.wireBody());
        assertFalse(draft.wireBody()[0] == '"', "字符串 body 不得被 JSON 引号包裹");
        assertEquals("sha-256 " + sha256Hex(expected), draft.headers().get("x-wop-content-digest"));
    }

    @Test
    void objectOverloadSendsNonAsciiStringAsRawUtf8() throws Exception {
        String text = "{\"name\":\"张三\",\"tag\":\"🚚\"}";
        byte[] expected = text.getBytes(StandardCharsets.UTF_8);
        Object body = text;
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, body, SecurityLevel.L0);

        assertArrayEquals(expected, draft.wireBody());
        assertFalse(draft.wireBody()[0] == '"', "Object 重载对 String 也是原文，不得 JSON 引号包裹");
        assertEquals("sha-256 " + sha256Hex(expected), draft.headers().get("x-wop-content-digest"));
    }

    @Test
    void l2RejectsNullAndEmptyBodyAsConfiguration() {
        WopError nullEx = assertThrows(WopError.class,
                () -> client(ENCODER).buildRequest("POST", PATH, (Object) null, SecurityLevel.L2));
        assertEquals(WopError.Category.configuration, nullEx.category());
        WopError emptyEx = assertThrows(WopError.class,
                () -> client(ENCODER).buildRequest("POST", PATH, new byte[0], SecurityLevel.L2));
        assertEquals(WopError.Category.configuration, emptyEx.category());
    }

    @Test
    void nullAndEmptyBodiesCarryNoDigestHeader() {
        assertNoBody(client(ENCODER).buildRequest("GET", GET_PATH, (Object) null, SecurityLevel.L0));
        assertNoBody(client(ENCODER).buildRequest("POST", PATH, new byte[0], SecurityLevel.L0));
        assertNoBody(client(ENCODER).buildRequest("POST", PATH, "", SecurityLevel.L0));
    }

    @Test
    void byteArrayTypedAsObjectIsSentRaw() {
        byte[] raw = "{\"order_id\":\"W1\"}".getBytes(StandardCharsets.UTF_8);
        Object body = raw;
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, body, SecurityLevel.L0);

        assertArrayEquals(raw, draft.wireBody());
        assertNotNull(draft.headers().get("x-wop-content-digest"));
    }

    @Test
    void encoderFailureIsWrappedNamingTheCause() {
        BodyEncoder failing = body -> {
            throw new Exception("unserializable payload");
        };
        WopError ex = assertThrows(WopError.class,
                () -> client(failing).buildRequest("POST", PATH, new OrderBody("W1", 100), SecurityLevel.L0));

        assertEquals(WopError.Category.configuration, ex.category());
        assertTrue(ex.getMessage().contains("unserializable payload"), ex.getMessage());
        assertTrue(ex.getMessage().contains("编码失败"), ex.getMessage());
        assertNotNull(ex.getCause(), "原因链必须保留");
    }

    @Test
    void l2EncryptsEncodedJsonBytes() throws Exception {
        OrderBody dto = new OrderBody("W1", 100);
        byte[] expected = MAPPER.writeValueAsBytes(dto);
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, dto, SecurityLevel.L2);

        AlgorithmSuite suite = AlgorithmSuite.parse("WOP-RSA3072-SHA256");
        PrivateKey platformPrivate = KeyCodec.parsePrivateKey(RSA_PRIV, suite);
        EncryptHeader.Parsed encrypt = EncryptHeader.parse(draft.headers().get("x-wop-encrypt"));
        byte[] wrapped = Codec.b64UrlDecode(encrypt.dek());
        DekPayload dek = DekPayload.decode(
                new String(suite.keyEncrypt().decrypt(wrapped, platformPrivate), StandardCharsets.UTF_8));
        byte[] plain = suite.messageEncrypt().decrypt(
                EncryptedEnvelope.cipherOf(draft.wireBody()), dek.iv(), dek.key());

        assertArrayEquals(expected, plain);
        assertEquals("sha-256 " + sha256Hex(draft.wireBody()),
                draft.headers().get("x-wop-content-digest"));
    }

    @Test
    void executeObjectOverloadsNormalizeBeforeTransport() {
        WopClient executing = executingClient(ENCODER);
        assertFalse(executing.execute("POST", PATH, new OrderBody("W1", 100), SecurityLevel.L0).ok());
        assertFalse(executing.execute("GET", GET_PATH, (Object) null, SecurityLevel.L0,
                WopRequestOptions.none()).ok());
    }

    @Test
    void buildRequestObjectOverloadWithOptions() {
        RequestDraft draft = client(ENCODER).buildRequest("POST", PATH, new OrderBody("W1", 100),
                SecurityLevel.L0, WopRequestOptions.none());

        assertNotNull(draft.wireBody());
    }

    @Test
    void nullLiteralBindsByteArrayOverloadAtCompileTime() throws IOException {
        // 编译期绑定证明：嵌套类独立成 class 文件，其常量池只记录编译器最终选中的重载描述符
        String calls = classFile(OverloadCalls.class);
        assertTrue(calls.contains("Ljava/lang/String;Ljava/lang/String;[B"), calls);
        assertFalse(calls.contains("Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;"), calls);
    }

    /** 独立嵌套类：只放调用，便于按 class 字节断言重载绑定结果。 */
    static final class OverloadCalls {
        static RequestDraft buildWithNull(WopClient client) {
            return client.buildRequest("GET", GET_PATH, null, SecurityLevel.L0);
        }

        static RequestDraft buildWithByteArray(WopClient client, byte[] body) {
            return client.buildRequest("POST", PATH, body, SecurityLevel.L0);
        }

        static VerifyResult executeWithNull(WopClient client) {
            return client.execute("GET", GET_PATH, null, SecurityLevel.L0);
        }
    }

    private static void assertNoBody(RequestDraft draft) {
        assertNull(draft.wireBody());
        assertNull(draft.headers().get("x-wop-content-digest"));
    }

    private static WopClient client(BodyEncoder encoder) {
        return WopClient.builder()
                .appKey("app_001")
                .suite("WOP-RSA3072-SHA256")
                .merchantPrivateKey(RSA_PRIV)
                .platformPublicKey(RSA_PUB)
                .expiredSeconds(1800)
                .bodyEncoder(encoder)
                .build();
    }

    private static WopClient executingClient(BodyEncoder encoder) {
        return WopClient.builder()
                .appKey("app_001")
                .suite("WOP-RSA3072-SHA256")
                .merchantPrivateKey(RSA_PRIV)
                .platformPublicKey(RSA_PUB)
                .expiredSeconds(1800)
                .serverRoot("https://gw.example.com/gateway")
                .transport(new Transport() {
                    @Override
                    public boolean supportsTransportCall() {
                        return true;
                    }

                    @Override
                    public TransportResponse send(RequestDraft draft) {
                        return send(draft, TransportCall.empty());
                    }

                    @Override
                    public TransportResponse send(RequestDraft draft, TransportCall call) {
                        return new TransportResponse(200, Collections.emptyMap(), new byte[0]);
                    }
                })
                .bodyEncoder(encoder)
                .build();
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            int value = b & 0xff;
            if (value < 0x10) {
                hex.append('0');
            }
            hex.append(Integer.toHexString(value));
        }
        return hex.toString();
    }

    private static String classFile(Class<?> type) throws IOException {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
        }
    }
}
