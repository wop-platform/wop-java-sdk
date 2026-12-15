package com.wanlianyida.wop.jackson;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanlianyida.wop.BodyEncoder;
import com.wanlianyida.wop.RequestDraft;
import com.wanlianyida.wop.SecurityLevel;
import com.wanlianyida.wop.WopClient;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JacksonBodyEncoder 契约：默认 mapper 与手写 {@code writeValueAsBytes} 同字节、
 * 尊重 {@code @JsonProperty} 改名、SPI 注册可被 {@link BodyEncoder#discover()} 发现，
 * 并端到端进入 WopClient 的 digest 链路。
 */
class JacksonBodyEncoderTest {

    /** @JsonProperty 改名字段用非空值，断言不靠 null 填充制造假绿。 */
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
    void defaultMapperEncodesToUtf8Json() throws Exception {
        OrderBody dto = new OrderBody("W1", 100);
        byte[] encoded = new JacksonBodyEncoder().encode(dto);

        assertArrayEquals(new ObjectMapper().writeValueAsBytes(dto), encoded);
        assertEquals(new ObjectMapper().readTree(new ObjectMapper().writeValueAsBytes(dto)),
                new ObjectMapper().readTree(encoded));
    }

    @Test
    void renamedJsonPropertyIsRespected() throws Exception {
        String json = new String(new JacksonBodyEncoder().encode(new OrderBody("W1", 100)),
                StandardCharsets.UTF_8);

        assertTrue(json.contains("\"order_id\":\"W1\""), json);
        assertTrue(!json.contains("\"orderId\""), json);
    }

    /** 无注解 POJO：命名策略只作用于属性名，Map 的键不受策略影响。 */
    static final class CamelBody {
        public final String orderId;

        CamelBody(String orderId) {
            this.orderId = orderId;
        }
    }

    @Test
    void injectedMapperIsUsed() throws Exception {
        ObjectMapper custom = new ObjectMapper();
        custom.setPropertyNamingStrategy(com.fasterxml.jackson.databind.PropertyNamingStrategies.SNAKE_CASE);

        String json = new String(new JacksonBodyEncoder(custom).encode(new CamelBody("W1")),
                StandardCharsets.UTF_8);
        assertEquals("{\"order_id\":\"W1\"}", json);
    }

    @Test
    void nullMapperIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new JacksonBodyEncoder(null));
    }

    @Test
    void spiDiscoveryFindsJacksonEncoder() {
        assertInstanceOf(JacksonBodyEncoder.class, BodyEncoder.discover());
    }

    @Test
    void dtoBodyReachesDigestThroughClient() throws Exception {
        OrderBody dto = new OrderBody("W1", 100);
        byte[] expected = new JacksonBodyEncoder().encode(dto);
        RequestDraft draft = client().buildRequest("POST", "/gateway/order/create", dto, SecurityLevel.L0);

        assertArrayEquals(expected, draft.wireBody());
        assertEquals("sha-256 " + sha256Hex(expected), draft.headers().get("x-wop-content-digest"));
    }

    private static WopClient client() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        KeyPair pair = generator.generateKeyPair();
        return WopClient.builder()
                .appKey("app_001")
                .suite("WOP-RSA3072-SHA256")
                .merchantPrivateKey(Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()))
                .platformPublicKey(Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()))
                .expiredSeconds(1800)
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
}
